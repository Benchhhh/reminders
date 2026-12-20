package com.material.reminder.ui

import android.content.SharedPreferences
import android.util.Log
import com.material.reminder.data.AutoDeleteWindow
import com.material.reminder.data.AutoClearDeletedWindow
import com.material.reminder.data.ClearScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.material.reminder.data.RemindMeRepository
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
import com.material.reminder.data.tagList
import com.material.reminder.ui.settings.AccessibilityPrefs
import com.material.reminder.ui.settings.BarStyle
import com.material.reminder.ui.settings.HomeView
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RemindersViewModel(
    private val repo: RemindMeRepository,
    private val prefs: SharedPreferences,
) : ViewModel() {

    data class UiState(
        val upcoming: List<Reminder> = emptyList(),
        val completed: List<Reminder> = emptyList(),
        /** Recently deleted first (bounded feed — see RemindMeRepository.observeDeleted). */
        val deleted: List<Reminder> = emptyList(),
        val lists: List<ReminderList> = emptyList(),
        val query: String = "",
        val showCompleted: Boolean = false,
        /** Completed and Deleted share one button group; at most one is open. */
        val showDeleted: Boolean = false,
        /** Ticked but not yet written — show checked, keep in place. */
        val pendingDone: Set<Long> = emptySet(),
        /** Playing the shrink-out; row leaves the section when the write lands. */
        val exiting: Set<Long> = emptySet(),
        /** Grew in this session — replay the grow-in if the section recomposes. */
        val justCompleted: Set<Long> = emptySet(),
        /**
         * Ids that already flew out during the current Completed open. The Completed
         * cascade plays once per open, so a remount (page nav, app background,
         * re-scroll) renders the rows settled instead of replaying the slide.
         */
        val completedCascade: MutableSet<Long> = mutableSetOf(),
        /** When the Completed section last opened; null = never. Rows composed after
         *  the cascade has passed don't replay it — they render settled where they are. */
        val completedOpenedAtMs: Long? = null,
        /** Same one-shot cascade machinery for the Deleted section. */
        val deletedCascade: MutableSet<Long> = mutableSetOf(),
        val deletedOpenedAtMs: Long? = null,
        /** Every tag across the three feeds, alphabetical (first spelling wins).
         *  Powers the search chip bar; empty = no tags exist anywhere. */
        val allTags: List<String> = emptyList(),
        /** Tags of LIVE reminders only (upcoming + completed, tombstones excluded),
         *  alphabetical. Powers the editor's quick-add chip row: a tag that survives
         *  only on a deleted row is no longer offered, matching "no reminder uses
         *  it" from the user's point of view. */
        val liveTags: List<String> = emptyList(),
        /** Selected chip filters (lower-cased); only meaningful while query is non-blank. */
        val selectedTags: Set<String> = emptySet(),
        /** Completed/Deleted rows matching the search — the pills appear in search
         *  mode only when one of these is non-empty. */
        val completedMatches: List<Reminder> = emptyList(),
        val deletedMatches: List<Reminder> = emptyList(),
        /** Total search hits across Upcoming + Completed + Deleted (mirrors excluded). */
        val searchCount: Int = 0,
    )

    private data class Motion(
        val pending: Set<Long> = emptySet(),
        val exiting: Set<Long> = emptySet(),
        val justDone: Set<Long> = emptySet(),
    )

    private data class Filters(
        val query: String = "",
        val showCompleted: Boolean = false,
        val showDeleted: Boolean = false,
        /** Tag chips selected in search mode; lower-cased keys. */
        val tags: Set<String> = emptySet(),
    )

    private val filters = MutableStateFlow(Filters())
    private val motion = MutableStateFlow(Motion())
    private val completedCascade = mutableSetOf<Long>()
    @Volatile private var completedOpenedAtMs: Long? = null
    private val deletedCascade = mutableSetOf<Long>()
    @Volatile private var deletedOpenedAtMs: Long? = null
    private val motionJobs = mutableMapOf<Long, Job>()

    // — user settings (persisted) -------------------------------------------

    /** Look of the "Today" bar; stored by enum name, unknown values fall back. */
    private val barStyleFlow = MutableStateFlow(
        runCatching {
            // New installs start on the plain line; Wavy stays opt-in via Settings.
            BarStyle.valueOf(prefs.getString(KEY_BAR_STYLE, BarStyle.Line.name) ?: BarStyle.Line.name)
        }.getOrDefault(BarStyle.Line),
    )
    val barStyle: StateFlow<BarStyle> = barStyleFlow

    fun setBarStyle(style: BarStyle) {
        prefs.edit().putString(KEY_BAR_STYLE, style.name).apply()
        barStyleFlow.value = style
    }

    /** Home section mode; stored by enum name, unknown values fall back to Adaptive. */
    private val homeViewFlow = MutableStateFlow(
        runCatching {
            HomeView.valueOf(
                prefs.getString(KEY_HOME_VIEW, HomeView.Adaptive.name) ?: HomeView.Adaptive.name
            )
        }.getOrDefault(HomeView.Adaptive),
    )
    val homeView: StateFlow<HomeView> = homeViewFlow

    fun setHomeView(view: HomeView) {
        prefs.edit().putString(KEY_HOME_VIEW, view.name).apply()
        homeViewFlow.value = view
    }

    /** Home bottom bar: classic FAB + search pill, or the inline search/add group. */
    private val inlineBarFlow = MutableStateFlow(prefs.getBoolean(KEY_INLINE_BAR, false))
    val inlineBar: StateFlow<Boolean> = inlineBarFlow

    fun setInlineBar(on: Boolean) {
        prefs.edit().putBoolean(KEY_INLINE_BAR, on).apply()
        inlineBarFlow.value = on
    }

    private val accessibilityFlow = MutableStateFlow(
        AccessibilityPrefs(
            leftHanded = prefs.getBoolean(KEY_LEFT_HANDED, false),
            shapeIds = prefs.getBoolean(KEY_SHAPE_IDS, false),
        ),
    )
    val accessibility: StateFlow<AccessibilityPrefs> = accessibilityFlow

    fun setLeftHanded(on: Boolean) {
        prefs.edit().putBoolean(KEY_LEFT_HANDED, on).apply()
        accessibilityFlow.value = accessibilityFlow.value.copy(leftHanded = on)
    }

    fun setShapeIds(on: Boolean) {
        prefs.edit().putBoolean(KEY_SHAPE_IDS, on).apply()
        accessibilityFlow.value = accessibilityFlow.value.copy(shapeIds = on)
    }

    /** Auto-delete window for completed reminders; stored by enum name, falls back to OFF. */
    private val autoDeleteFlow = MutableStateFlow(
        AutoDeleteWindow.fromName(prefs.getString(AutoDeleteWindow.PREF_KEY, null)),
    )
    val autoDelete: StateFlow<AutoDeleteWindow> = autoDeleteFlow

    fun setAutoDelete(window: AutoDeleteWindow) {
        prefs.edit().putString(AutoDeleteWindow.PREF_KEY, window.name).apply()
        autoDeleteFlow.value = window
        if (window.days > 0) {
            // Sweep right away so rows already past the new window vanish without
            // waiting for the periodic worker.
            viewModelScope.launch {
                repo.pruneExpiredCompleted(window.cutoffMs(System.currentTimeMillis()))
            }
        }
    }

    /** Auto-clear window for the Deleted list; stored by enum name, falls back to OFF. */
    private val autoClearDeletedFlow = MutableStateFlow(
        AutoClearDeletedWindow.fromName(prefs.getString(AutoClearDeletedWindow.PREF_KEY, null)),
    )
    val autoClearDeleted: StateFlow<AutoClearDeletedWindow> = autoClearDeletedFlow

    fun setAutoClearDeleted(window: AutoClearDeletedWindow) {
        prefs.edit().putString(AutoClearDeletedWindow.PREF_KEY, window.name).apply()
        autoClearDeletedFlow.value = window
        if (window.days > 0) {
            // Same immediate-sweep behavior as setAutoDelete.
            viewModelScope.launch {
                repo.pruneExpiredDeleted(window.cutoffMs(System.currentTimeMillis()))
            }
        }
    }

    /** Manual "Clear lists" action (Settings → General): Completed / Deleted / Both. */
    fun clearLists(scope: ClearScope) {
        guard("clearLists") { repo.clearLists(scope) }
    }

    /**
     * Filtering is client-side on purpose: family-sized datasets, zero query plumbing.
     * Per-group scoping became navigation (the detail screen filters by its own id), so
     * the only filters left here are search + the completed toggle.
     */
    val state: StateFlow<UiState> = combine(
        repo.observeUpcoming(),
        // combine caps at five sources: fold the two section feeds into a pair.
        combine(repo.observeCompleted(), repo.observeDeleted()) { done, gone -> done to gone },
        repo.observeLists(),
        filters,
        motion,
    ) { upcoming, sections, lists, f, mo ->
        // Search match: query over title/notes/tags, ANDed with the selected tag chips.
        // Chips only exist while a query is typed, so an empty query never filters by tag.
        fun matches(r: Reminder): Boolean {
            if (f.query.isBlank()) return true
            val q = f.query
            val tags = r.tagList()
            val qOk = r.title.contains(q, ignoreCase = true) ||
                r.notes.contains(q, ignoreCase = true) ||
                tags.any { it.contains(q, ignoreCase = true) }
            val tOk = f.tags.isEmpty() || f.tags.all { t -> tags.any { it.equals(t, ignoreCase = true) } }
            return qOk && tOk
        }
        val done = sections.first
        val gone = sections.second
        val upcomingMatches = upcoming.filter { it.mirrorOf == null && matches(it) }
        val completedMatches = done.filter(::matches)
        val deletedMatches = gone.filter(::matches)
        // Two views of the tag inventory: every feed (search chips) and live-only
        // (editor suggestions). Tags are not a table of their own — they live inside
        // row text, so one disappears from both the moment no feeding row holds it.
        val liveSpellings = LinkedHashMap<String, String>()
        val goneSpellings = LinkedHashMap<String, String>()
        for (r in upcoming + done) {
            for (t in r.tagList()) liveSpellings.putIfAbsent(t.lowercase(), t)
        }
        for (r in gone) {
            for (t in r.tagList()) goneSpellings.putIfAbsent(t.lowercase(), t)
        }
        val allTags = (liveSpellings + goneSpellings).entries.sortedBy { it.key }.map { it.value }
        val liveTags = liveSpellings.entries.sortedBy { it.key }.map { it.value }
        UiState(
            upcoming = upcoming.filter { matches(it) },
            completed = sections.first,
            deleted = sections.second,
            lists = lists,
            query = f.query,
            showCompleted = f.showCompleted,
            showDeleted = f.showDeleted,
            pendingDone = mo.pending,
            exiting = mo.exiting,
            justCompleted = mo.justDone,
            completedCascade = this@RemindersViewModel.completedCascade,
            completedOpenedAtMs = this@RemindersViewModel.completedOpenedAtMs,
            deletedCascade = this@RemindersViewModel.deletedCascade,
            deletedOpenedAtMs = this@RemindersViewModel.deletedOpenedAtMs,
            allTags = allTags,
            liveTags = liveTags,
            selectedTags = f.tags,
            completedMatches = completedMatches,
            deletedMatches = deletedMatches,
            searchCount = upcomingMatches.size + completedMatches.size + deletedMatches.size,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch { repo.ensureDefaultList(); repo.healScheduledHost() }
    }

    fun setQuery(value: String) = filters.update {
        // Tag chips live inside search mode; leaving search drops the selection.
        if (value.isBlank()) it.copy(query = value, tags = emptySet())
        else it.copy(query = value)
    }

    /** Toggle one search chip filter (case-insensitive key; display spelling is the tag's). */
    fun toggleTag(tag: String) = filters.update { f ->
        val key = tag.lowercase()
        f.copy(tags = if (key in f.tags) f.tags - key else f.tags + key)
    }
    fun toggleCompleted() = filters.update { f ->
        // Opening restarts the one-shot cascade; the timestamp lets rows that
        // first compose afterwards (scrolled into view) settle instead of replay.
        if (!f.showCompleted) {
            completedCascade.clear()
            completedOpenedAtMs = System.currentTimeMillis()
        }
        // One button group, one open section (requirement): opening Completed
        // closes Deleted outright — its rows just vanish from the list.
        f.copy(showCompleted = !f.showCompleted, showDeleted = false)
    }
    fun toggleDeleted() = filters.update { f ->
        if (!f.showDeleted) {
            deletedCascade.clear()
            deletedOpenedAtMs = System.currentTimeMillis()
        }
        f.copy(showDeleted = !f.showDeleted, showCompleted = false)
    }

    // region completion choreography

    /** Tick: optimistic check, hold [COMPLETE_HOLD_MS], shrink out, then the write lands
     *  (for repeating reminders the write swaps in the next occurrence, see complete).
     *  A failed write must never strand the flags or the job slot — the checkbox would
     *  stay checked forever with nothing in flight. */
    fun complete(id: Long) {
        if (motionJobs.containsKey(id)) return
        motion.update { it.copy(pending = it.pending + id) }
        motionJobs[id] = viewModelScope.launch {
            try {
                delay(COMPLETE_HOLD_MS)
                motion.update { it.copy(exiting = it.exiting + id) }
                delay(EXIT_MS)
                repo.complete(id)
                motion.update { m ->
                    m.copy(pending = m.pending - id, exiting = m.exiting - id, justDone = m.justDone + id)
                }
                // The slide-in must play exactly once — when the row lands. Expire the
                // token after the spring settles, so re-expanding the section shows the
                // rows parked, not flying in again.
                delay(ENTER_SETTLE_MS)
                motion.update { m -> m.copy(justDone = m.justDone - id) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "complete($id) failed", t)
                motion.update { m -> m.copy(pending = m.pending - id, exiting = m.exiting - id) }
            } finally {
                motionJobs.remove(id)
            }
        }
    }

    /** Untick: cancels an in-flight completion, or slides a completed row back to upcoming. */
    fun uncheck(id: Long) {
        motionJobs.remove(id)?.let { job ->
            job.cancel()
            motion.update { m ->
                m.copy(pending = m.pending - id, exiting = m.exiting - id, justDone = m.justDone - id)
            }
            // The completion write may already have landed before the cancel —
            // once the cancelled job has settled, undo it if the row is completed.
            // (restore() no-ops for rows that are not done.)
            viewModelScope.launch {
                try {
                    job.join()
                    repo.restore(id)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (t: Throwable) {
                    Log.e(TAG, "uncheck($id) restore failed", t)
                }
            }
            return
        }
        motionJobs[id] = viewModelScope.launch {
            try {
                motion.update { m -> m.copy(exiting = m.exiting + id, justDone = m.justDone - id) }
                delay(EXIT_MS)
                repo.restore(id)
                // Land with the slide-in from the left, mirroring the completion direction.
                motion.update { m -> m.copy(exiting = m.exiting - id, justDone = m.justDone + id) }
                delay(ENTER_SETTLE_MS)
                motion.update { m -> m.copy(justDone = m.justDone - id) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "uncheck($id) failed", t)
                motion.update { m -> m.copy(exiting = m.exiting - id) }
            } finally {
                motionJobs.remove(id)
            }
        }
    }

    // endregion

    /** Editor entry point: resolves "Scheduled" previews to the series they mirror. */
    suspend fun editTarget(id: Long): Reminder? = repo.editTarget(id)

    /** Fire-and-forget writes get one shared guard: a DB failure logs instead of
     *  silently vanishing (the scope's default handler would otherwise crash). */
    private fun guard(op: String, block: suspend () -> Unit): Job =
        viewModelScope.launch {
            try {
                block()
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "$op failed", t)
            }
        }

    fun save(reminder: Reminder) = guard("save") { repo.save(reminder) }
    /** Every user-facing delete is soft: the row lands in Deleted, restorable. */
    fun delete(id: Long) = guard("delete") { repo.softDelete(id) }

    /** Restore from the Deleted section — same exit→land choreography as uncheck:
     *  the row slides out of Deleted and flies into whichever section it returns to
     *  (Completed if it was checked off, otherwise its list, where it originally was). */
    fun undelete(id: Long) {
        if (motionJobs.containsKey(id)) return
        motionJobs[id] = viewModelScope.launch {
            try {
                motion.update { m -> m.copy(exiting = m.exiting + id, justDone = m.justDone - id) }
                delay(EXIT_MS)
                repo.undelete(id)
                motion.update { m -> m.copy(exiting = m.exiting - id, justDone = m.justDone + id) }
                delay(ENTER_SETTLE_MS)
                motion.update { m -> m.copy(justDone = m.justDone - id) }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Log.e(TAG, "undelete($id) failed", t)
                motion.update { m -> m.copy(exiting = m.exiting - id) }
            } finally {
                motionJobs.remove(id)
            }
        }
    }

    /** suspends to return the new row id: callers navigate to the list they just made. */
    suspend fun createList(name: String, colorIndex: Int): Long = repo.createList(name, colorIndex)

    fun editList(id: Long, name: String, colorIndex: Int) =
        guard("editList") { repo.editList(id, name, colorIndex) }

    fun duplicateList(id: Long) = guard("duplicateList") { repo.duplicateList(id) }

    fun togglePin(list: ReminderList) = guard("togglePin") { repo.setPinned(list.id, !list.pinned) }

    fun reorderLists(orderedIds: List<Long>) = guard("reorderLists") { repo.reorderLists(orderedIds) }

    fun deleteList(list: ReminderList) = guard("deleteList") { repo.deleteList(list) }

    private companion object {
        const val TAG = "RemindersViewModel"
        const val COMPLETE_HOLD_MS = 2_000L
        const val EXIT_MS = 400L
        // Settle time of the slide-in spring (damping 0.75, stiffness 420).
        const val ENTER_SETTLE_MS = 700L
        const val KEY_BAR_STYLE = "bar_style"
        const val KEY_HOME_VIEW = "home_view"
        const val KEY_INLINE_BAR = "inline_bar"
        const val KEY_LEFT_HANDED = "left_handed"
        const val KEY_SHAPE_IDS = "shape_ids"
    }
}
