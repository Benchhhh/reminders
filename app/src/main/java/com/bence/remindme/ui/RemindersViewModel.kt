package com.bence.remindme.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bence.remindme.data.RemindMeRepository
import com.bence.remindme.data.Reminder
import com.bence.remindme.data.ReminderList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class RemindersViewModel(private val repo: RemindMeRepository) : ViewModel() {

    data class UiState(
        val upcoming: List<Reminder> = emptyList(),
        val completed: List<Reminder> = emptyList(),
        val lists: List<ReminderList> = emptyList(),
        val query: String = "",
        val showCompleted: Boolean = false,
    )

    private data class Filters(val query: String = "", val showCompleted: Boolean = false)

    private val filters = MutableStateFlow(Filters())

    /**
     * Filtering is client-side on purpose: family-sized datasets, zero query plumbing.
     * Per-group scoping became navigation (the detail screen filters by its own id), so
     * the only filters left here are search + the completed toggle.
     */
    val state: StateFlow<UiState> = combine(
        repo.observeUpcoming(),
        repo.observeCompleted(),
        repo.observeLists(),
        filters,
    ) { upcoming, completed, lists, f ->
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
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UiState())

    init {
        viewModelScope.launch { repo.ensureDefaultList() }
    }

    fun setQuery(value: String) = filters.update { it.copy(query = value) }
    fun toggleCompleted() = filters.update { it.copy(showCompleted = !it.showCompleted) }

    fun save(reminder: Reminder) = viewModelScope.launch { repo.save(reminder) }
    fun complete(id: Long) = viewModelScope.launch { repo.complete(id) }
    fun delete(id: Long) = viewModelScope.launch { repo.delete(id) }

    fun createList(name: String, colorIndex: Int, onCreated: (Long) -> Unit) =
        viewModelScope.launch { onCreated(repo.createList(name, colorIndex)) }
}
