package com.material.reminder.ui

import android.content.SharedPreferences
import android.util.Log
import com.material.reminder.data.AutoDeleteWindow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.material.reminder.data.RemindMeRepository
import com.material.reminder.data.Reminder
import com.material.reminder.data.ReminderList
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
        val deleted: List<Reminder> = emptyList(),
        val lists: List<ReminderList> = emptyList(),
        val query: String = "",
        val showCompleted: Boolean = false,
        /** Deleted-section toggle; mutually exclusive with [showCompleted]. */
        val showDeleted: Boolean = false,
        /** Ticked but not yet written — show checked, keep in place. */
        val pendingDone: Set<Long> = emptySet(),
        /** Playing the shrink-out; row leaves the section when the write lands. */
        val exiting: Set<Long> = emptySet(),
        /** Grew in this session — replay the grow-in if the section recomposes. */
        val justCompleted: Set<Long> = emptySet(),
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
    )

    private val filters = MutableStateFlow(Filters())
    private val motion = MutableStateFlow(Motion())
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
                repo.trashExpiredCompleted(window.cutoffMs(System.currentTimeMillis()))
            }
        }
    }

    /**
     * Filtering is client-side on purpose: family-sized datasets, zero query plumbing.
     * Per-group scoping became navigation (the detail screen filters by its own id), so
     * the only filters left here are search + the completed toggle.
     */
    val state: StateFlow<UiState> = combine(
        combine(
            repo.observeUpcoming(),
            repo.observeCompleted(),
            repo.observeLists(),
            filters,
            motion,
        ) { upcoming, completed, lists, f, mo ->
            UiState(
                upcoming = upcoming.filter { r ->
                    f.query.isBlank() ||
                        r.title.contains(f.query, ignoreCase = true) ||
                        r.notes.contains(f.query, ignoreCase = true)
                },
                completed = completed,
                lists = lists,
                query = f.query,
                showCompleted = f.showCompleted,
                showDeleted = f.showDeleted,
                pendingDone = mo.pending,
                exiting = mo.exiting,
                justCompleted = mo.justDone,
            )
        },
        // combine tops out at five typed flows; the Deleted list rides on the outside.
        repo.observeDeleted(),
    ) { base, deleted -> base.copy(deleted = deleted) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch { repo.ensureDefaultList(); repo.healScheduledHost() }
    }

    fun setQuery(value: String) = filters.update { it.copy(query = value) }
    /** Opening one bottom section collapses the other (they never stack open). */
    fun toggleCompleted() = filters.update { f ->
        val open = !f.showCompleted
        f.copy(showCompleted = open, showDeleted = if (open) false else f.showDeleted)
    }
    fun toggleDeleted() = filters.update { f ->
        val open = !f.showDeleted
        f.copy(showDeleted = open, showCompleted = if (open) false else f.showCompleted)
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
    fun delete(id: Long) = guard("delete") { repo.delete(id) }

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
