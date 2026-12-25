package io.github.nodyssey.ui.usernotes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import io.github.nodyssey.core.ActiveSite
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.SearchRepository
import io.github.nodyssey.data.UserNoteBackupImportOutcome
import io.github.nodyssey.data.UserNoteEntry
import io.github.nodyssey.data.UserNoteGroup
import io.github.nodyssey.data.UserNoteGroupTone
import io.github.nodyssey.data.UserNoteGroupWriteResult
import io.github.nodyssey.data.UserNoteImportResult
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.data.UserSearchResult
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.di.AppContainer
import io.github.nodyssey.ui.postlist.toSiteError
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.runCatchingExceptCancellation
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Filter chip selection on 用户备注 when in flat filter view. */
sealed interface UserNoteFilter {
    data object All : UserNoteFilter

    data class Group(val groupId: Long) : UserNoteFilter

    data object Ungrouped : UserNoteFilter
}

/** One collapsible section shown in 好友式折叠分组 view. */
data class UserNoteGroupSection(
    val key: String,
    val group: UserNoteGroup?,
    val entries: List<UserNoteEntry>,
)

/** Outcome of importing a JSON backup in the backup sheet. */
sealed interface UserNoteImportOutcome {
    data object Idle : UserNoteImportOutcome

    data object InvalidBackup : UserNoteImportOutcome

    data class SiteMismatch(val backupSite: String) : UserNoteImportOutcome

    data class Done(val result: UserNoteImportResult) : UserNoteImportOutcome
}

data class UserNotesUiState(
    val entries: List<UserNoteEntry> = emptyList(),
    val groups: List<UserNoteGroup> = emptyList(),
    val query: String = "",
    val filter: UserNoteFilter = UserNoteFilter.All,
    val isGroupedView: Boolean = false,
    val collapsedSectionKeys: Set<String> = emptySet(),
    val addQuery: String = "",
    val isSearchingUsers: Boolean = false,
    val searchResults: List<UserSearchResult> = emptyList(),
    val searchError: SiteError? = null,
    val hasSearchedUsers: Boolean = false,
    val importOutcome: UserNoteImportOutcome = UserNoteImportOutcome.Idle,
) {
    val groupById: Map<Long, UserNoteGroup>
        get() = groups.associateBy(UserNoteGroup::id)

    val filteredEntries: List<UserNoteEntry>
        get() = filterUserNotes(entries = entries, groupsById = groupById, query = query, filter = filter)

    val groupedSections: List<UserNoteGroupSection>
        get() = buildUserNoteSections(entries = entries, groups = groups, query = query)

    val ungroupedCount: Int
        get() = entries.count { it.groupId == null || it.groupId !in groupById }

    fun countInGroup(groupId: Long): Int = entries.count { it.groupId == groupId }
}

/** Filters noted members by search query (note, username, group name, UID) and selected filter chip. */
internal fun filterUserNotes(
    entries: List<UserNoteEntry>,
    groupsById: Map<Long, UserNoteGroup>,
    query: String,
    filter: UserNoteFilter,
): List<UserNoteEntry> {
    val trimmed = query.trim()
    return entries.filter { entry ->
        val resolvedGroup = entry.groupId?.let(groupsById::get)
        val matchesFilter =
            when (filter) {
                UserNoteFilter.All -> true
                UserNoteFilter.Ungrouped -> resolvedGroup == null
                is UserNoteFilter.Group -> resolvedGroup?.id == filter.groupId
            }
        matchesFilter && entryMatchesQuery(entry, resolvedGroup, trimmed)
    }
}

/** Builds sections for collapsible friend-style group view; hides empty sections while searching. */
internal fun buildUserNoteSections(
    entries: List<UserNoteEntry>,
    groups: List<UserNoteGroup>,
    query: String,
): List<UserNoteGroupSection> {
    val trimmed = query.trim()
    val groupsById = groups.associateBy(UserNoteGroup::id)
    val matched = entries.filter { entryMatchesQuery(it, it.groupId?.let(groupsById::get), trimmed) }
    val byGroupId = matched.groupBy { entry -> entry.groupId?.takeIf { it in groupsById } }
    val sections =
        buildList {
            groups.forEach { group ->
                val items = byGroupId[group.id].orEmpty()
                if (trimmed.isEmpty() || items.isNotEmpty()) {
                    add(UserNoteGroupSection(key = "group-${group.id}", group = group, entries = items))
                }
            }
            val ungrouped = byGroupId[null].orEmpty()
            if (ungrouped.isNotEmpty() || (trimmed.isEmpty() && groups.isEmpty())) {
                add(UserNoteGroupSection(key = UNGROUPED_SECTION_KEY, group = null, entries = ungrouped))
            }
        }
    return sections
}

private fun entryMatchesQuery(
    entry: UserNoteEntry,
    group: UserNoteGroup?,
    trimmedQuery: String,
): Boolean {
    if (trimmedQuery.isEmpty()) return true
    return entry.note.contains(trimmedQuery, ignoreCase = true) ||
        entry.displayName?.contains(trimmedQuery, ignoreCase = true) == true ||
        entry.uid.toString().contains(trimmedQuery) ||
        group?.name?.contains(trimmedQuery, ignoreCase = true) == true
}

internal const val UNGROUPED_SECTION_KEY = "ungrouped"

class UserNotesViewModel(
    private val store: UserNoteStore,
    private val settings: SettingsRepository,
    private val search: SearchRepository,
    private val profiles: ProfileRepository,
    private val site: Site = ActiveSite.current,
) : ViewModel() {
    private val _uiState = MutableStateFlow(UserNotesUiState())
    val uiState: StateFlow<UserNotesUiState> = _uiState.asStateFlow()
    private var searchJob: Job? = null

    init {
        combine(
            store.entries,
            store.groups,
            settings.userNotesGroupedView,
        ) { entries, groups, groupedView ->
            Triple(entries, groups, groupedView)
        }.onEach { (entries, groups, groupedView) ->
            _uiState.update { state ->
                val groupIds = groups.mapTo(mutableSetOf()) { it.id }
                val validFilter =
                    when (val current = state.filter) {
                        is UserNoteFilter.Group -> if (current.groupId in groupIds) current else UserNoteFilter.All
                        else -> current
                    }
                state.copy(
                    entries = entries,
                    groups = groups,
                    filter = validFilter,
                    isGroupedView = groupedView,
                )
            }
        }.launchIn(viewModelScope)

        viewModelScope.launch {
            store.backfillMissingUserNames { uid ->
                runCatchingExceptCancellation { profiles.profile(uid).name }.getOrNull()
            }
        }
    }

    fun updateQuery(query: String) {
        _uiState.update { it.copy(query = query) }
    }

    fun selectFilter(filter: UserNoteFilter) {
        _uiState.update { it.copy(filter = filter) }
    }

    fun toggleViewMode() {
        val next = !_uiState.value.isGroupedView
        _uiState.update { it.copy(isGroupedView = next) }
        viewModelScope.launch { settings.setUserNotesGroupedView(next) }
    }

    fun toggleSectionCollapsed(sectionKey: String) {
        _uiState.update { state ->
            val next =
                if (sectionKey in state.collapsedSectionKeys) {
                    state.collapsedSectionKeys - sectionKey
                } else {
                    state.collapsedSectionKeys + sectionKey
                }
            state.copy(collapsedSectionKeys = next)
        }
    }

    suspend fun createGroup(
        name: String,
        tone: UserNoteGroupTone,
    ): UserNoteGroupWriteResult = store.createGroup(name, tone)

    suspend fun updateGroup(
        id: Long,
        name: String,
        tone: UserNoteGroupTone,
    ): UserNoteGroupWriteResult = store.updateGroup(id, name, tone)

    fun deleteGroup(id: Long) {
        viewModelScope.launch { store.deleteGroup(id) }
    }

    fun updateAddQuery(query: String) {
        val trimmedChanged = query.trim() != _uiState.value.addQuery.trim()
        if (trimmedChanged) {
            searchJob?.cancel()
            searchJob = null
        }
        _uiState.update { state ->
            if (trimmedChanged) {
                state.copy(
                    addQuery = query,
                    isSearchingUsers = false,
                    searchResults = emptyList(),
                    searchError = null,
                    hasSearchedUsers = false,
                )
            } else {
                state.copy(addQuery = query)
            }
        }
    }

    fun searchUsers() {
        val query = _uiState.value.addQuery.trim()
        if (query.isEmpty()) return
        searchJob?.cancel()
        searchJob =
            viewModelScope.launch {
                _uiState.update { it.copy(isSearchingUsers = true, searchError = null, searchResults = emptyList()) }
                runCatchingExceptCancellation { search.searchUsers(query) }
                    .onSuccess { results ->
                        if (_uiState.value.addQuery.trim() != query) return@launch
                        _uiState.update {
                            it.copy(
                                isSearchingUsers = false,
                                searchResults = results,
                                searchError = null,
                                hasSearchedUsers = true,
                            )
                        }
                    }.onFailure { error ->
                        if (_uiState.value.addQuery.trim() != query) return@launch
                        _uiState.update {
                            it.copy(
                                isSearchingUsers = false,
                                searchError = error.toSiteError(),
                                hasSearchedUsers = true,
                            )
                        }
                    }
            }
    }

    fun resetAddUserSheet() {
        searchJob?.cancel()
        _uiState.update {
            it.copy(
                addQuery = "",
                isSearchingUsers = false,
                searchResults = emptyList(),
                searchError = null,
                hasSearchedUsers = false,
            )
        }
    }

    suspend fun exportBackupJson(): String = store.exportBackup(site.name.lowercase())

    fun importBackupJson(raw: String) {
        viewModelScope.launch {
            val outcome =
                when (val result = store.importBackup(raw, expectedSiteSlug = site.name.lowercase())) {
                    is UserNoteBackupImportOutcome.Imported -> UserNoteImportOutcome.Done(result.result)

                    UserNoteBackupImportOutcome.InvalidBackup -> UserNoteImportOutcome.InvalidBackup

                    is UserNoteBackupImportOutcome.SiteMismatch -> {
                        val displaySite =
                            Site.entries.firstOrNull { it.name.equals(result.backupSite, ignoreCase = true) }?.displayName
                                ?: result.backupSite
                        UserNoteImportOutcome.SiteMismatch(displaySite)
                    }
                }
            _uiState.update { it.copy(importOutcome = outcome) }
        }
    }

    fun resetImportOutcome() {
        _uiState.update { it.copy(importOutcome = UserNoteImportOutcome.Idle) }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    UserNotesViewModel(
                        store = container.userNoteStore,
                        settings = container.settingsRepository,
                        search = container.searchRepository,
                        profiles = container.profileRepository,
                    )
                }
            }
    }
}
