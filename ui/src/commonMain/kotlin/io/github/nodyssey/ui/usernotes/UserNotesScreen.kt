package io.github.nodyssey.ui.usernotes

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SheetValue
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.UserNoteEntry
import io.github.nodyssey.data.UserNoteGroup
import io.github.nodyssey.data.UserNoteGroupTone
import io.github.nodyssey.data.UserNoteGroupWriteResult
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.ui.common.LocalUserNotes
import io.github.nodyssey.ui.common.PlazaSheet
import io.github.nodyssey.ui.common.UserNoteTag
import io.github.nodyssey.ui.common.describedAsLoading
import io.github.nodyssey.ui.common.rememberTextFilePicker
import io.github.nodyssey.ui.common.rememberTextFileSaver
import io.github.nodyssey.ui.common.shortMessage
import io.github.nodyssey.ui.common.siteErrorRecovery
import io.github.nodyssey.ui.common.userNoteToneAccentColor
import io.github.nodyssey.ui.common.userNoteToneColors
import io.github.nodyssey.ui.common.userNoteToneLabel
import io.github.nodyssey.ui.composer.replySheetKeyboardPadding
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.action_delete
import io.github.nodyssey.ui.resources.action_save
import io.github.nodyssey.ui.resources.action_search
import io.github.nodyssey.ui.resources.search_clear_query
import io.github.nodyssey.ui.resources.user_notes_add
import io.github.nodyssey.ui.resources.user_notes_add_by_uid
import io.github.nodyssey.ui.resources.user_notes_add_empty
import io.github.nodyssey.ui.resources.user_notes_add_hint
import io.github.nodyssey.ui.resources.user_notes_add_subtitle
import io.github.nodyssey.ui.resources.user_notes_add_title
import io.github.nodyssey.ui.resources.user_notes_backup_action
import io.github.nodyssey.ui.resources.user_notes_backup_copied
import io.github.nodyssey.ui.resources.user_notes_backup_copy
import io.github.nodyssey.ui.resources.user_notes_backup_empty_export
import io.github.nodyssey.ui.resources.user_notes_backup_export_section
import io.github.nodyssey.ui.resources.user_notes_backup_file_unreadable
import io.github.nodyssey.ui.resources.user_notes_backup_import_action
import io.github.nodyssey.ui.resources.user_notes_backup_import_note
import io.github.nodyssey.ui.resources.user_notes_backup_import_section
import io.github.nodyssey.ui.resources.user_notes_backup_imported
import io.github.nodyssey.ui.resources.user_notes_backup_invalid
import io.github.nodyssey.ui.resources.user_notes_backup_paste_hint
import io.github.nodyssey.ui.resources.user_notes_backup_pick_file
import io.github.nodyssey.ui.resources.user_notes_backup_save_failed
import io.github.nodyssey.ui.resources.user_notes_backup_save_file
import io.github.nodyssey.ui.resources.user_notes_backup_saved
import io.github.nodyssey.ui.resources.user_notes_backup_site_mismatch
import io.github.nodyssey.ui.resources.user_notes_backup_subtitle
import io.github.nodyssey.ui.resources.user_notes_backup_title
import io.github.nodyssey.ui.resources.user_notes_edit_action
import io.github.nodyssey.ui.resources.user_notes_empty_body
import io.github.nodyssey.ui.resources.user_notes_empty_title
import io.github.nodyssey.ui.resources.user_notes_filter_all
import io.github.nodyssey.ui.resources.user_notes_filter_group
import io.github.nodyssey.ui.resources.user_notes_group_add
import io.github.nodyssey.ui.resources.user_notes_group_delete
import io.github.nodyssey.ui.resources.user_notes_group_delete_body
import io.github.nodyssey.ui.resources.user_notes_group_delete_confirm
import io.github.nodyssey.ui.resources.user_notes_group_edit_title
import io.github.nodyssey.ui.resources.user_notes_group_empty
import io.github.nodyssey.ui.resources.user_notes_group_empty_list
import io.github.nodyssey.ui.resources.user_notes_group_error_blank
import io.github.nodyssey.ui.resources.user_notes_group_error_duplicate
import io.github.nodyssey.ui.resources.user_notes_group_manage_subtitle
import io.github.nodyssey.ui.resources.user_notes_group_manage_title
import io.github.nodyssey.ui.resources.user_notes_group_member_count
import io.github.nodyssey.ui.resources.user_notes_group_name_hint
import io.github.nodyssey.ui.resources.user_notes_group_tone_label
import io.github.nodyssey.ui.resources.user_notes_manage_groups
import io.github.nodyssey.ui.resources.user_notes_message_action
import io.github.nodyssey.ui.resources.user_notes_search_empty
import io.github.nodyssey.ui.resources.user_notes_search_hint
import io.github.nodyssey.ui.resources.user_notes_title
import io.github.nodyssey.ui.resources.user_notes_uid_fallback
import io.github.nodyssey.ui.resources.user_notes_ungrouped
import io.github.nodyssey.ui.resources.user_notes_view_filter
import io.github.nodyssey.ui.resources.user_notes_view_grouped
import io.github.plaza.designsys.component.AdaptiveTopBar
import io.github.plaza.designsys.component.GlassAction
import io.github.plaza.designsys.component.GroupedListItem
import io.github.plaza.designsys.component.LayerCard
import io.github.plaza.designsys.component.LayerPageGutter
import io.github.plaza.designsys.component.PlazaExtendedFab
import io.github.plaza.designsys.component.PlazaFieldDefaults
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.PlazaIcons
import io.github.plaza.designsys.component.PlazaSnackbarHost
import io.github.plaza.designsys.component.PlazaSpinner
import io.github.plaza.designsys.component.SectionLabel
import io.github.plaza.designsys.component.StatusView
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.component.TopBarAction
import io.github.plaza.designsys.component.UserAvatar
import io.github.plaza.designsys.component.listAvatarSize
import io.github.plaza.designsys.component.rememberClipboardCopy
import io.github.plaza.designsys.component.rememberOneHandAppBarState
import io.github.plaza.designsys.component.rememberReadingFlingBehavior
import io.github.plaza.designsys.theme.Spacing
import io.github.plaza.designsys.theme.StatusShapes
import io.github.plaza.designsys.theme.TABULAR_FIGURES
import io.github.plaza.designsys.theme.nativeControls
import io.github.plaza.designsys.theme.readableWidth
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UserNotesRoute(
    viewModel: UserNotesViewModel,
    onBack: () -> Unit,
    onOpenUser: (Long) -> Unit,
    onMessageUser: (Long, String) -> Unit,
    onSignIn: () -> Unit,
    onVerify: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val userNotes = LocalUserNotes.current
    val scope = rememberCoroutineScope()
    val copy = rememberClipboardCopy()

    var groupsSheetOpen by rememberSaveable { mutableStateOf(false) }
    var addSheetOpen by rememberSaveable { mutableStateOf(false) }
    var backupSheetOpen by rememberSaveable { mutableStateOf(false) }

    val savedMessage = stringResource(Res.string.user_notes_backup_saved)
    val saveFailedMessage = stringResource(Res.string.user_notes_backup_save_failed)
    val copiedMessage = stringResource(Res.string.user_notes_backup_copied)
    val saveBackupFile =
        rememberTextFileSaver(
            fileName = BACKUP_FILE_NAME,
            text = viewModel::exportBackupJson,
            onSaved = { ok ->
                scope.launch {
                    snackbarHostState.showSnackbar(if (ok) savedMessage else saveFailedMessage)
                }
            },
        )

    val appBarState = rememberOneHandAppBarState()
    val toggleLabel =
        stringResource(
            if (state.isGroupedView) Res.string.user_notes_view_filter else Res.string.user_notes_view_grouped,
        )
    val manageGroupsLabel = stringResource(Res.string.user_notes_manage_groups)
    val backupLabel = stringResource(Res.string.user_notes_backup_action)

    Scaffold(
        modifier = modifier.nestedScroll(appBarState.nestedScrollConnection),
        snackbarHost = { PlazaSnackbarHost(snackbarHostState) },
        topBar = {
            AdaptiveTopBar(
                title = stringResource(Res.string.user_notes_title),
                state = appBarState,
                onBack = onBack,
                actions =
                listOf(
                    TopBarAction(
                        glass =
                        GlassAction(
                            label = toggleLabel,
                            onClick = viewModel::toggleViewMode,
                            symbol = if (state.isGroupedView) "line.3.horizontal.decrease.circle" else "list.bullet.indent",
                        ),
                        icon = if (state.isGroupedView) PlazaIcons.FormatListBulleted else PlazaIcons.Apps,
                    ),
                    TopBarAction(
                        glass =
                        GlassAction(
                            label = manageGroupsLabel,
                            onClick = { groupsSheetOpen = true },
                            symbol = "folder",
                        ),
                        icon = PlazaIcons.FolderOpen,
                    ),
                    TopBarAction(
                        glass =
                        GlassAction(
                            label = backupLabel,
                            onClick = {
                                viewModel.resetImportOutcome()
                                backupSheetOpen = true
                            },
                            symbol = "square.and.arrow.up",
                        ),
                        icon = PlazaIcons.Download,
                    ),
                ),
            )
        },
        floatingActionButton = {
            PlazaExtendedFab(
                text = stringResource(Res.string.user_notes_add),
                icon = Icons.Default.Add,
                nativeSymbol = "plus",
                onClick = {
                    viewModel.resetAddUserSheet()
                    addSheetOpen = true
                },
            )
        },
    ) { padding ->
        Column(
            modifier =
            Modifier
                .padding(padding)
                .fillMaxSize()
                .readableWidth(),
        ) {
            if (state.entries.isEmpty() && state.groups.isEmpty() && state.query.isBlank()) {
                StatusView(
                    icon = PlazaIcons.Label,
                    shape = StatusShapes.Empty,
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                    iconColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    title = stringResource(Res.string.user_notes_empty_title),
                    description = stringResource(Res.string.user_notes_empty_body),
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                SearchBarRow(
                    query = state.query,
                    onQueryChange = viewModel::updateQuery,
                    modifier = Modifier.padding(horizontal = LayerPageGutter, vertical = Spacing.sm),
                )
                if (!state.isGroupedView) {
                    FilterChipStrip(
                        state = state,
                        onSelectFilter = viewModel::selectFilter,
                    )
                    FlatUserNotesList(
                        state = state,
                        onOpenUser = onOpenUser,
                        onMessageUser = onMessageUser,
                        onEditUser = { entry -> userNotes.edit(entry.uid, entry.displayName.orEmpty()) },
                        modifier = Modifier.weight(1f),
                    )
                } else {
                    GroupedUserNotesList(
                        state = state,
                        onToggleSection = viewModel::toggleSectionCollapsed,
                        onOpenUser = onOpenUser,
                        onMessageUser = onMessageUser,
                        onEditUser = { entry -> userNotes.edit(entry.uid, entry.displayName.orEmpty()) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    if (groupsSheetOpen) {
        ManageGroupsSheet(
            groups = state.groups,
            countInGroup = state::countInGroup,
            onCreateGroup = viewModel::createGroup,
            onUpdateGroup = viewModel::updateGroup,
            onDeleteGroup = viewModel::deleteGroup,
            onDismiss = { groupsSheetOpen = false },
        )
    }

    if (addSheetOpen) {
        AddUserNoteSheet(
            state = state,
            onQueryChange = viewModel::updateAddQuery,
            onSearch = viewModel::searchUsers,
            onPickUser = { uid, name ->
                addSheetOpen = false
                userNotes.edit(uid, name)
            },
            onSignIn = {
                addSheetOpen = false
                onSignIn()
            },
            onVerify = { url ->
                addSheetOpen = false
                onVerify(url)
            },
            onDismiss = { addSheetOpen = false },
        )
    }

    if (backupSheetOpen) {
        UserNotesBackupSheet(
            canExport = state.entries.isNotEmpty() || state.groups.isNotEmpty(),
            importOutcome = state.importOutcome,
            onSaveFile = saveBackupFile,
            onCopyJson = {
                scope.launch {
                    val json = viewModel.exportBackupJson()
                    copy("user-notes-backup", json, copiedMessage)
                }
            },
            onImportJson = viewModel::importBackupJson,
            onDismiss = {
                backupSheetOpen = false
                viewModel.resetImportOutcome()
            },
        )
    }
}

@Composable
private fun SearchBarRow(
    query: String,
    onQueryChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        singleLine = true,
        placeholder = { Text(stringResource(Res.string.user_notes_search_hint)) },
        leadingIcon = {
            PlazaIcon(
                Icons.Default.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        trailingIcon =
        if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    PlazaIcon(Icons.Default.Close, contentDescription = stringResource(Res.string.search_clear_query))
                }
            }
        } else {
            null
        },
        shape = PlazaFieldDefaults.shape,
        colors = PlazaFieldDefaults.colors(),
        modifier = modifier.fillMaxWidth(),
    )
}

@Composable
private fun FilterChipStrip(
    state: UserNotesUiState,
    onSelectFilter: (UserNoteFilter) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = LayerPageGutter, vertical = Spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        item(key = "filter-all") {
            val selected = state.filter == UserNoteFilter.All
            FilterChip(
                selected = selected,
                onClick = { onSelectFilter(UserNoteFilter.All) },
                label = { Text(stringResource(Res.string.user_notes_filter_all, state.entries.size)) },
                leadingIcon =
                if (selected) {
                    { PlazaIcon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
        items(state.groups, key = { "filter-group-${it.id}" }) { group ->
            val selected = state.filter == UserNoteFilter.Group(group.id)
            val dotColor = userNoteToneAccentColor(group.tone)
            FilterChip(
                selected = selected,
                onClick = { onSelectFilter(UserNoteFilter.Group(group.id)) },
                label = { Text(stringResource(Res.string.user_notes_filter_group, group.name, state.countInGroup(group.id))) },
                leadingIcon = {
                    if (selected) {
                        PlazaIcon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                    } else {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                    }
                },
            )
        }
        item(key = "filter-ungrouped") {
            val selected = state.filter == UserNoteFilter.Ungrouped
            val dotColor = userNoteToneAccentColor(UserNoteGroupTone.NEUTRAL)
            FilterChip(
                selected = selected,
                onClick = { onSelectFilter(UserNoteFilter.Ungrouped) },
                label = {
                    Text(
                        stringResource(
                            Res.string.user_notes_filter_group,
                            stringResource(Res.string.user_notes_ungrouped),
                            state.ungroupedCount,
                        ),
                    )
                },
                leadingIcon = {
                    if (selected) {
                        PlazaIcon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize))
                    } else {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                    }
                },
            )
        }
    }
}

@Composable
private fun FlatUserNotesList(
    state: UserNotesUiState,
    onOpenUser: (Long) -> Unit,
    onMessageUser: (Long, String) -> Unit,
    onEditUser: (UserNoteEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val items = state.filteredEntries
    if (items.isEmpty()) {
        Box(modifier = modifier.fillMaxSize().padding(Spacing.xl), contentAlignment = Alignment.Center) {
            Text(
                text =
                stringResource(
                    if (state.query.isNotBlank()) Res.string.user_notes_search_empty else Res.string.user_notes_group_empty,
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    val groupsById = state.groupById
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        flingBehavior = rememberReadingFlingBehavior(),
        contentPadding =
        PaddingValues(
            start = LayerPageGutter,
            end = LayerPageGutter,
            top = Spacing.sm,
            bottom = FAB_CLEARANCE,
        ),
    ) {
        itemsIndexed(items, key = { _, entry -> entry.uid }) { index, entry ->
            UserNoteRow(
                entry = entry,
                group = entry.groupId?.let(groupsById::get),
                showGroupName = state.filter == UserNoteFilter.All,
                first = index == 0,
                last = index == items.lastIndex,
                onOpen = { onOpenUser(entry.uid) },
                onMessage = { onMessageUser(entry.uid, entry.displayName.orEmpty()) },
                onEdit = { onEditUser(entry) },
            )
        }
    }
}

@Composable
private fun GroupedUserNotesList(
    state: UserNotesUiState,
    onToggleSection: (String) -> Unit,
    onOpenUser: (Long) -> Unit,
    onMessageUser: (Long, String) -> Unit,
    onEditUser: (UserNoteEntry) -> Unit,
    modifier: Modifier = Modifier,
) {
    val sections = state.groupedSections
    val isSearching = state.query.isNotBlank()
    if (sections.isEmpty() || (isSearching && sections.all { it.entries.isEmpty() })) {
        Box(modifier = modifier.fillMaxSize().padding(Spacing.xl), contentAlignment = Alignment.Center) {
            Text(
                text = stringResource(Res.string.user_notes_search_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        return
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        flingBehavior = rememberReadingFlingBehavior(),
        contentPadding =
        PaddingValues(
            start = LayerPageGutter,
            end = LayerPageGutter,
            top = Spacing.xs,
            bottom = FAB_CLEARANCE,
        ),
    ) {
        sections.forEach { section ->
            val collapsed = !isSearching && section.key in state.collapsedSectionKeys
            item(key = "header-${section.key}") {
                val tone = section.group?.tone ?: UserNoteGroupTone.NEUTRAL
                val dotColor = userNoteToneAccentColor(tone)
                val title = section.group?.name ?: stringResource(Res.string.user_notes_ungrouped)
                Row(
                    modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = Spacing.md, bottom = Spacing.xs)
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onToggleSection(section.key) }
                        .padding(horizontal = Spacing.sm, vertical = Spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                ) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(dotColor))
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Text(
                        text = stringResource(Res.string.user_notes_group_member_count, section.entries.size),
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    PlazaIcon(
                        if (collapsed) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            if (!collapsed) {
                if (section.entries.isEmpty()) {
                    item(key = "empty-${section.key}") {
                        GroupedListItem(
                            first = true,
                            last = true,
                            headlineContent = {
                                Text(
                                    stringResource(Res.string.user_notes_group_empty),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            },
                        )
                    }
                } else {
                    itemsIndexed(section.entries, key = { _, entry -> "${section.key}-${entry.uid}" }) { index, entry ->
                        UserNoteRow(
                            entry = entry,
                            group = section.group,
                            showGroupName = false,
                            first = index == 0,
                            last = index == section.entries.lastIndex,
                            onOpen = { onOpenUser(entry.uid) },
                            onMessage = { onMessageUser(entry.uid, entry.displayName.orEmpty()) },
                            onEdit = { onEditUser(entry) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun UserNoteRow(
    entry: UserNoteEntry,
    group: UserNoteGroup?,
    showGroupName: Boolean,
    first: Boolean,
    last: Boolean,
    onOpen: () -> Unit,
    onMessage: () -> Unit,
    onEdit: () -> Unit,
) {
    val fallbackName = stringResource(Res.string.user_notes_uid_fallback, entry.uid)
    val displayName = entry.displayName ?: fallbackName
    val tone = group?.tone ?: UserNoteGroupTone.NEUTRAL
    val (containerColor, contentColor) = userNoteToneColors(tone)
    GroupedListItem(
        first = first,
        last = last,
        onClick = onOpen,
        leadingContent = {
            UserAvatar(
                url = NodeSeekSite.avatarUrl(entry.uid),
                name = displayName,
                size = listAvatarSize(),
            )
        },
        headlineContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = displayName,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (entry.displayName != null) {
                    Text(
                        text = "#${entry.uid}",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = TABULAR_FIGURES),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        },
        supportingContent = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                TonalTag(
                    text = entry.note,
                    containerColor = containerColor,
                    contentColor = contentColor,
                )
                if (showGroupName && group != null) {
                    Text(
                        text = group.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        trailingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onMessage) {
                    PlazaIcon(
                        PlazaIcons.ChatBubble,
                        contentDescription = stringResource(Res.string.user_notes_message_action, displayName),
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(onClick = onEdit) {
                    PlazaIcon(
                        Icons.Default.Edit,
                        contentDescription = stringResource(Res.string.user_notes_edit_action, displayName),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ManageGroupsSheet(
    groups: List<UserNoteGroup>,
    countInGroup: (Long) -> Int,
    onCreateGroup: suspend (String, UserNoteGroupTone) -> UserNoteGroupWriteResult,
    onUpdateGroup: suspend (Long, String, UserNoteGroupTone) -> UserNoteGroupWriteResult,
    onDeleteGroup: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    var nameInput by rememberSaveable { mutableStateOf("") }
    var toneName by rememberSaveable { mutableStateOf(UserNoteGroupTone.PRIMARY.name) }
    var createError by remember { mutableStateOf<StringResource?>(null) }
    var isCreating by remember { mutableStateOf(false) }
    var editingGroup by remember { mutableStateOf<UserNoteGroup?>(null) }
    var deletingGroup by remember { mutableStateOf<UserNoteGroup?>(null) }
    val selectedTone = UserNoteGroupTone.fromName(toneName)
    val scope = rememberCoroutineScope()

    PlazaSheet(
        onDismiss = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
        title = stringResource(Res.string.user_notes_group_manage_title),
        subtitle = stringResource(Res.string.user_notes_group_manage_subtitle),
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding()
                .then(if (nativeControls) Modifier.replySheetKeyboardPadding() else Modifier.imePadding()),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            LayerCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                OutlinedTextField(
                    value = nameInput,
                    onValueChange = {
                        nameInput = it.take(UserNoteStore.MAX_GROUP_NAME_LENGTH)
                        createError = null
                    },
                    singleLine = true,
                    placeholder = { Text(stringResource(Res.string.user_notes_group_name_hint)) },
                    isError = createError != null,
                    supportingText = createError?.let { res -> { Text(stringResource(res)) } },
                    trailingIcon = {
                        TextButton(
                            onClick = {
                                if (isCreating) return@TextButton
                                isCreating = true
                                scope.launch {
                                    try {
                                        when (onCreateGroup(nameInput, selectedTone)) {
                                            is UserNoteGroupWriteResult.Saved -> {
                                                nameInput = ""
                                                createError = null
                                            }

                                            UserNoteGroupWriteResult.BlankName ->
                                                createError = Res.string.user_notes_group_error_blank

                                            UserNoteGroupWriteResult.DuplicateName ->
                                                createError = Res.string.user_notes_group_error_duplicate
                                        }
                                    } finally {
                                        isCreating = false
                                    }
                                }
                            },
                            enabled = nameInput.isNotBlank() && !isCreating,
                        ) {
                            Text(stringResource(Res.string.user_notes_group_add))
                        }
                    },
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(Res.string.user_notes_group_tone_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    UserNoteGroupTone.entries.forEach { tone ->
                        val dotColor = userNoteToneAccentColor(tone)
                        FilterChip(
                            selected = tone == selectedTone,
                            onClick = { toneName = tone.name },
                            label = { Text(stringResource(userNoteToneLabel(tone))) },
                            leadingIcon = {
                                Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor))
                            },
                        )
                    }
                }
            }

            if (groups.isEmpty()) {
                Text(
                    text = stringResource(Res.string.user_notes_group_empty_list),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Spacing.xs),
                )
            } else {
                Column {
                    groups.forEachIndexed { index, group ->
                        val (containerColor, contentColor) = userNoteToneColors(group.tone)
                        GroupedListItem(
                            first = index == 0,
                            last = index == groups.lastIndex,
                            headlineContent = {
                                TonalTag(
                                    text = group.name,
                                    containerColor = containerColor,
                                    contentColor = contentColor,
                                )
                            },
                            supportingContent = {
                                Text(stringResource(Res.string.user_notes_group_member_count, countInGroup(group.id)))
                            },
                            trailingContent = {
                                Row {
                                    IconButton(onClick = { editingGroup = group }) {
                                        PlazaIcon(
                                            Icons.Default.Edit,
                                            contentDescription = stringResource(Res.string.user_notes_group_edit_title),
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(onClick = { deletingGroup = group }) {
                                        PlazaIcon(
                                            Icons.Default.Delete,
                                            contentDescription = stringResource(Res.string.user_notes_group_delete),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
            }
        }
    }

    editingGroup?.let { target ->
        EditGroupDialog(
            group = target,
            onSave = { name, tone -> onUpdateGroup(target.id, name, tone) },
            onDismiss = { editingGroup = null },
        )
    }

    deletingGroup?.let { target ->
        AlertDialog(
            onDismissRequest = { deletingGroup = null },
            title = { Text(stringResource(Res.string.user_notes_group_delete_confirm, target.name)) },
            text = { Text(stringResource(Res.string.user_notes_group_delete_body, countInGroup(target.id))) },
            confirmButton = {
                TextButton(
                    onClick = {
                        val id = target.id
                        deletingGroup = null
                        onDeleteGroup(id)
                    },
                ) {
                    Text(stringResource(Res.string.action_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingGroup = null }) {
                    Text(stringResource(Res.string.action_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EditGroupDialog(
    group: UserNoteGroup,
    onSave: suspend (String, UserNoteGroupTone) -> UserNoteGroupWriteResult,
    onDismiss: () -> Unit,
) {
    var name by rememberSaveable(group.id) { mutableStateOf(group.name) }
    var toneName by rememberSaveable(group.id) { mutableStateOf(group.tone.name) }
    var error by remember { mutableStateOf<StringResource?>(null) }
    var isSaving by remember { mutableStateOf(false) }
    val tone = UserNoteGroupTone.fromName(toneName)
    val scope = rememberCoroutineScope()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.user_notes_group_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(Spacing.md)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it.take(UserNoteStore.MAX_GROUP_NAME_LENGTH)
                        error = null
                    },
                    singleLine = true,
                    placeholder = { Text(stringResource(Res.string.user_notes_group_name_hint)) },
                    isError = error != null,
                    supportingText = error?.let { res -> { Text(stringResource(res)) } },
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth(),
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                    verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                ) {
                    UserNoteGroupTone.entries.forEach { option ->
                        val dotColor = userNoteToneAccentColor(option)
                        FilterChip(
                            selected = option == tone,
                            onClick = { toneName = option.name },
                            label = { Text(stringResource(userNoteToneLabel(option))) },
                            leadingIcon = { Box(Modifier.size(8.dp).clip(CircleShape).background(dotColor)) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    if (isSaving) return@TextButton
                    isSaving = true
                    scope.launch {
                        try {
                            when (onSave(name, tone)) {
                                is UserNoteGroupWriteResult.Saved -> onDismiss()
                                UserNoteGroupWriteResult.BlankName -> error = Res.string.user_notes_group_error_blank
                                UserNoteGroupWriteResult.DuplicateName -> error = Res.string.user_notes_group_error_duplicate
                            }
                        } finally {
                            isSaving = false
                        }
                    }
                },
                enabled = !isSaving,
            ) {
                Text(stringResource(Res.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(Res.string.action_cancel)) }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddUserNoteSheet(
    state: UserNotesUiState,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPickUser: (Long, String) -> Unit,
    onSignIn: () -> Unit,
    onVerify: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val trimmed = state.addQuery.trim()
    val numericUid = trimmed.toLongOrNull()?.takeIf { it > 0L }

    PlazaSheet(
        onDismiss = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
        title = stringResource(Res.string.user_notes_add_title),
        subtitle = stringResource(Res.string.user_notes_add_subtitle),
    ) {
        Column(
            modifier =
            Modifier
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding()
                .then(if (nativeControls) Modifier.replySheetKeyboardPadding() else Modifier.imePadding()),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            OutlinedTextField(
                value = state.addQuery,
                onValueChange = onQueryChange,
                singleLine = true,
                label = { Text(stringResource(Res.string.user_notes_add_hint)) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                trailingIcon = {
                    TextButton(onClick = onSearch, enabled = trimmed.isNotEmpty() && !state.isSearchingUsers) {
                        Text(stringResource(Res.string.action_search))
                    }
                },
                shape = PlazaFieldDefaults.shape,
                colors = PlazaFieldDefaults.colors(),
                modifier = Modifier.fillMaxWidth(),
            )

            if (numericUid != null) {
                FilledTonalButton(
                    onClick = { onPickUser(numericUid, "") },
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.user_notes_add_by_uid, numericUid))
                }
            }

            when {
                state.isSearchingUsers ->
                    PlazaSpinner(Modifier.align(Alignment.CenterHorizontally).describedAsLoading())

                state.errorOrNull() != null -> {
                    val error = checkNotNull(state.searchError)
                    val recovery =
                        siteErrorRecovery(
                            error = error,
                            onVerify = onVerify,
                            onSignIn = onSignIn,
                            onRetry = onSearch,
                        )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            error.shortMessage(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.weight(1f),
                        )
                        recovery?.let {
                            TextButton(onClick = it.onClick) {
                                Text(it.label, style = MaterialTheme.typography.labelLarge)
                            }
                        }
                    }
                }

                state.hasSearchedUsers && state.searchResults.isEmpty() && numericUid == null ->
                    Text(
                        stringResource(Res.string.user_notes_add_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                else ->
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                        modifier = Modifier.heightIn(max = 320.dp),
                    ) {
                        items(state.searchResults, key = { it.uid }) { user ->
                            Row(
                                modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .clickable { onPickUser(user.uid, user.name) }
                                    .padding(vertical = Spacing.sm),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                UserAvatar(url = user.avatarUrl, name = user.name, size = listAvatarSize())
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = user.name,
                                        style = MaterialTheme.typography.bodyLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    UserNoteTag(user.uid, Modifier.weight(1f, fill = false))
                                }
                            }
                        }
                    }
            }
        }
    }
}

private fun UserNotesUiState.errorOrNull() = searchError

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun UserNotesBackupSheet(
    canExport: Boolean,
    importOutcome: UserNoteImportOutcome,
    onSaveFile: (() -> Unit)?,
    onCopyJson: () -> Unit,
    onImportJson: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var pasteText by rememberSaveable { mutableStateOf("") }
    var fileUnreadable by rememberSaveable { mutableStateOf(false) }
    val pickFile =
        rememberTextFilePicker { picked ->
            fileUnreadable = picked == null
            if (picked != null) onImportJson(picked)
        }

    PlazaSheet(
        onDismiss = onDismiss,
        sheetState = rememberBottomSheetState(initialValue = SheetValue.Hidden),
        title = stringResource(Res.string.user_notes_backup_title),
        subtitle = stringResource(Res.string.user_notes_backup_subtitle),
    ) {
        Column(
            modifier =
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = Spacing.lg)
                .padding(bottom = Spacing.xl)
                .navigationBarsPadding()
                .then(if (nativeControls) Modifier.replySheetKeyboardPadding() else Modifier.imePadding()),
            verticalArrangement = Arrangement.spacedBy(Spacing.md),
        ) {
            SectionLabel(stringResource(Res.string.user_notes_backup_export_section))
            LayerCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (onSaveFile != null) {
                    FilledTonalButton(
                        onClick = onSaveFile,
                        enabled = canExport,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        PlazaIcon(PlazaIcons.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(Res.string.user_notes_backup_save_file))
                    }
                }
                OutlinedButton(
                    onClick = onCopyJson,
                    enabled = canExport,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    PlazaIcon(PlazaIcons.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(Spacing.sm))
                    Text(stringResource(Res.string.user_notes_backup_copy))
                }
                if (!canExport) {
                    Text(
                        text = stringResource(Res.string.user_notes_backup_empty_export),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            SectionLabel(stringResource(Res.string.user_notes_backup_import_section))
            LayerCard(modifier = Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(Spacing.sm)) {
                if (pickFile != null) {
                    OutlinedButton(
                        onClick = pickFile,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        PlazaIcon(PlazaIcons.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(Spacing.sm))
                        Text(stringResource(Res.string.user_notes_backup_pick_file))
                    }
                }
                if (fileUnreadable) {
                    Text(
                        text = stringResource(Res.string.user_notes_backup_file_unreadable),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
                val importErrorText =
                    when (importOutcome) {
                        UserNoteImportOutcome.InvalidBackup -> stringResource(Res.string.user_notes_backup_invalid)

                        is UserNoteImportOutcome.SiteMismatch ->
                            stringResource(Res.string.user_notes_backup_site_mismatch, importOutcome.backupSite)

                        else -> null
                    }
                OutlinedTextField(
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    placeholder = { Text(stringResource(Res.string.user_notes_backup_paste_hint)) },
                    isError = importErrorText != null,
                    supportingText = importErrorText?.let { message -> { Text(message) } },
                    maxLines = 5,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                )
                FilledTonalButton(
                    onClick = { onImportJson(pasteText) },
                    enabled = pasteText.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(Res.string.user_notes_backup_import_action))
                }
                if (importOutcome is UserNoteImportOutcome.Done) {
                    Text(
                        text =
                        stringResource(
                            Res.string.user_notes_backup_imported,
                            importOutcome.result.importedNotes,
                            importOutcome.result.importedGroups,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
                Text(
                    text = stringResource(Res.string.user_notes_backup_import_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private val FAB_CLEARANCE = 96.dp

/** Suggested file name when saving a notes backup; 导入 parses content, never the file name. */
private const val BACKUP_FILE_NAME = "nodyssey-user-notes.json"
