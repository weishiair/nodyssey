package io.github.nodyssey.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.nodyssey.data.UserNoteEntry
import io.github.nodyssey.data.UserNoteGroup
import io.github.nodyssey.data.UserNoteGroupTone
import io.github.nodyssey.data.UserNoteGroupWriteResult
import io.github.nodyssey.data.UserNoteStore
import io.github.nodyssey.ui.resources.Res
import io.github.nodyssey.ui.resources.action_cancel
import io.github.nodyssey.ui.resources.user_note_dialog_hint
import io.github.nodyssey.ui.resources.user_note_dialog_title
import io.github.nodyssey.ui.resources.user_note_save
import io.github.nodyssey.ui.resources.user_notes_clear_action
import io.github.nodyssey.ui.resources.user_notes_group_add
import io.github.nodyssey.ui.resources.user_notes_group_create_inline
import io.github.nodyssey.ui.resources.user_notes_group_error_blank
import io.github.nodyssey.ui.resources.user_notes_group_error_duplicate
import io.github.nodyssey.ui.resources.user_notes_group_label
import io.github.nodyssey.ui.resources.user_notes_group_name_hint
import io.github.nodyssey.ui.resources.user_notes_tone_error
import io.github.nodyssey.ui.resources.user_notes_tone_neutral
import io.github.nodyssey.ui.resources.user_notes_tone_primary
import io.github.nodyssey.ui.resources.user_notes_tone_success
import io.github.nodyssey.ui.resources.user_notes_tone_tertiary
import io.github.nodyssey.ui.resources.user_notes_tone_warning
import io.github.nodyssey.ui.resources.user_notes_uid_fallback
import io.github.nodyssey.ui.resources.user_notes_ungrouped
import io.github.plaza.designsys.component.PlazaFieldDefaults
import io.github.plaza.designsys.component.PlazaIcon
import io.github.plaza.designsys.component.TonalTag
import io.github.plaza.designsys.theme.LocalPlazaExtraColors
import io.github.plaza.designsys.theme.Spacing
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * 备注 as every screen sees it: the notes and groups themselves, and a way to open the one editor.
 *
 * A `CompositionLocal` for the reason [io.github.nodyssey.ui.richtext.LocalReportFormat] is one: a
 * name turns up on the feed, in search, on every floor, in messages and on a profile, and none of
 * those screens decides anything about notes. Threading maps through ViewModels would give each a
 * dependency whose only job is to be passed on.
 */
@Immutable
class UserNotes(
    val allEntries: List<UserNoteEntry>,
    val allGroups: List<UserNoteGroup>,
    private val onEdit: (uid: Long, name: String) -> Unit,
) {
    private val entriesByUid: Map<Long, UserNoteEntry> = allEntries.associateBy(UserNoteEntry::uid)
    private val groupsById: Map<Long, UserNoteGroup> = allGroups.associateBy(UserNoteGroup::id)

    constructor(
        notes: Map<Long, String>,
        onEdit: (uid: Long, name: String) -> Unit,
    ) : this(
        allEntries = notes.entries.map { (uid, text) -> UserNoteEntry(uid = uid, note = text) },
        allGroups = emptyList(),
        onEdit = onEdit,
    )

    fun noteFor(uid: Long?): String? = uid?.let(entriesByUid::get)?.note

    fun entryFor(uid: Long?): UserNoteEntry? = uid?.let(entriesByUid::get)

    fun groupFor(uid: Long?): UserNoteGroup? = entryFor(uid)?.groupId?.let(groupsById::get)

    fun toneFor(uid: Long?): UserNoteGroupTone = groupFor(uid)?.tone ?: UserNoteGroupTone.NEUTRAL

    /** Opens the editor for [uid]; [name] is shown in the dialog and cached on save when non-blank. */
    fun edit(
        uid: Long,
        name: String,
    ) = onEdit(uid, name)
}

val LocalUserNotes = staticCompositionLocalOf { UserNotes(emptyMap()) { _, _ -> } }

/** Semantic container + ink colours for a group tone, adapting to every `:designsys` palette. */
@Composable
fun userNoteToneColors(tone: UserNoteGroupTone): Pair<Color, Color> {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    return when (tone) {
        UserNoteGroupTone.NEUTRAL -> scheme.secondaryContainer to scheme.onSecondaryContainer
        UserNoteGroupTone.PRIMARY -> scheme.primaryContainer to scheme.onPrimaryContainer
        UserNoteGroupTone.SUCCESS -> extra.successContainer to extra.onSuccessContainer
        UserNoteGroupTone.WARNING -> extra.warningContainer to extra.onWarningContainer
        UserNoteGroupTone.ERROR -> scheme.errorContainer to scheme.onErrorContainer
        UserNoteGroupTone.TERTIARY -> scheme.tertiaryContainer to scheme.onTertiaryContainer
    }
}

/** Accent dot colour used inside filter chips and group headers so each tone reads clearly. */
@Composable
fun userNoteToneAccentColor(tone: UserNoteGroupTone): Color {
    val scheme = MaterialTheme.colorScheme
    val extra = LocalPlazaExtraColors.current
    return when (tone) {
        UserNoteGroupTone.NEUTRAL -> scheme.onSurfaceVariant
        UserNoteGroupTone.PRIMARY -> scheme.primary
        UserNoteGroupTone.SUCCESS -> extra.success
        UserNoteGroupTone.WARNING -> extra.warning
        UserNoteGroupTone.ERROR -> scheme.error
        UserNoteGroupTone.TERTIARY -> scheme.tertiary
    }
}

fun userNoteToneLabel(tone: UserNoteGroupTone): StringResource =
    when (tone) {
        UserNoteGroupTone.NEUTRAL -> Res.string.user_notes_tone_neutral
        UserNoteGroupTone.PRIMARY -> Res.string.user_notes_tone_primary
        UserNoteGroupTone.SUCCESS -> Res.string.user_notes_tone_success
        UserNoteGroupTone.WARNING -> Res.string.user_notes_tone_warning
        UserNoteGroupTone.ERROR -> Res.string.user_notes_tone_error
        UserNoteGroupTone.TERTIARY -> Res.string.user_notes_tone_tertiary
    }

/** Provides [LocalUserNotes] from [store] to [content], and hosts the editor dialog they open. */
@Composable
fun ProvideUserNotes(
    store: UserNoteStore,
    content: @Composable () -> Unit,
) {
    val entries by store.entries.collectAsStateWithLifecycle(initialValue = emptyList())
    val groups by store.groups.collectAsStateWithLifecycle(initialValue = emptyList())
    // Two saveable primitives rather than one pair, so the open dialog survives a configuration
    // change on every platform's saver without a custom one.
    var editingUid by rememberSaveable { mutableStateOf<Long?>(null) }
    var editingName by rememberSaveable { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val userNotes =
        remember(entries, groups) {
            UserNotes(entries, groups) { uid, name ->
                editingName = name
                editingUid = uid
            }
        }
    CompositionLocalProvider(LocalUserNotes provides userNotes) {
        content()
    }
    editingUid?.let { uid ->
        val existing = userNotes.entryFor(uid)
        val displayTitleName =
            editingName.trim().takeIf(String::isNotEmpty)
                ?: existing?.displayName
                ?: stringResource(Res.string.user_notes_uid_fallback, uid)
        UserNoteDialog(
            name = displayTitleName,
            initial = existing?.note.orEmpty(),
            initialGroupId = existing?.groupId,
            groups = groups,
            hasExisting = existing != null,
            onCreateGroup = { groupName, tone -> store.createGroup(groupName, tone) },
            onSave = { note, groupId ->
                val capturedName = editingName.trim().takeIf(String::isNotEmpty)
                editingUid = null
                scope.launch {
                    store.saveNote(
                        uid = uid,
                        note = note,
                        userName = capturedName,
                        groupId = groupId,
                    )
                }
            },
            onClear = {
                editingUid = null
                scope.launch { store.deleteNote(uid) }
            },
            onDismiss = { editingUid = null },
        )
    }
}

/** The reader's note for [uid] as a tag beside the name, coloured by its group, or nothing when absent. */
@Composable
fun UserNoteTag(
    uid: Long?,
    modifier: Modifier = Modifier,
) {
    val notes = LocalUserNotes.current
    val note = notes.noteFor(uid) ?: return
    val (container, content) = userNoteToneColors(notes.toneFor(uid))
    TonalTag(
        text = note,
        containerColor = container,
        contentColor = content,
        modifier = modifier,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserNoteDialog(
    name: String,
    initial: String,
    initialGroupId: Long?,
    groups: List<UserNoteGroup>,
    hasExisting: Boolean,
    onCreateGroup: suspend (String, UserNoteGroupTone) -> UserNoteGroupWriteResult,
    onSave: (String, Long?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf(initial) }
    var selectedGroupId by rememberSaveable { mutableStateOf(initialGroupId) }
    var creatingGroup by rememberSaveable { mutableStateOf(false) }
    var isCreatingGroup by remember { mutableStateOf(false) }
    var newGroupName by rememberSaveable { mutableStateOf("") }
    var newGroupToneName by rememberSaveable { mutableStateOf(UserNoteGroupTone.PRIMARY.name) }
    var groupError by remember { mutableStateOf<StringResource?>(null) }
    val newGroupTone = UserNoteGroupTone.fromName(newGroupToneName)
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.user_note_dialog_title, name)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
            ) {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it.take(UserNoteStore.MAX_NOTE_LENGTH) },
                    placeholder = { Text(stringResource(Res.string.user_note_dialog_hint)) },
                    singleLine = true,
                    shape = PlazaFieldDefaults.shape,
                    colors = PlazaFieldDefaults.colors(),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus),
                )
                Column(verticalArrangement = Arrangement.spacedBy(Spacing.xs)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = stringResource(Res.string.user_notes_group_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        TextButton(
                            onClick = {
                                creatingGroup = !creatingGroup
                                groupError = null
                            },
                        ) {
                            PlazaIcon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(Spacing.xs))
                            Text(stringResource(Res.string.user_notes_group_create_inline))
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                        verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                    ) {
                        FilterChip(
                            selected = selectedGroupId == null,
                            onClick = { selectedGroupId = null },
                            label = { Text(stringResource(Res.string.user_notes_ungrouped)) },
                            leadingIcon =
                            if (selectedGroupId == null) {
                                { PlazaIcon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(FilterChipDefaults.IconSize)) }
                            } else {
                                null
                            },
                        )
                        groups.forEach { group ->
                            val selected = selectedGroupId == group.id
                            val dotColor = userNoteToneAccentColor(group.tone)
                            FilterChip(
                                selected = selected,
                                onClick = { selectedGroupId = group.id },
                                label = { Text(group.name) },
                                leadingIcon = {
                                    if (selected) {
                                        PlazaIcon(
                                            Icons.Default.Check,
                                            contentDescription = null,
                                            modifier = Modifier.size(FilterChipDefaults.IconSize),
                                        )
                                    } else {
                                        Box(
                                            Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(dotColor),
                                        )
                                    }
                                },
                            )
                        }
                    }
                }
                if (creatingGroup) {
                    Surface(
                        shape = MaterialTheme.shapes.medium,
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth().padding(Spacing.md),
                            verticalArrangement = Arrangement.spacedBy(Spacing.sm),
                        ) {
                            OutlinedTextField(
                                value = newGroupName,
                                onValueChange = {
                                    newGroupName = it.take(UserNoteStore.MAX_GROUP_NAME_LENGTH)
                                    groupError = null
                                },
                                singleLine = true,
                                placeholder = { Text(stringResource(Res.string.user_notes_group_name_hint)) },
                                isError = groupError != null,
                                supportingText = groupError?.let { res -> { Text(stringResource(res)) } },
                                shape = PlazaFieldDefaults.shape,
                                colors = PlazaFieldDefaults.colors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(Spacing.xs),
                                verticalArrangement = Arrangement.spacedBy(Spacing.xs),
                            ) {
                                UserNoteGroupTone.entries.forEach { tone ->
                                    val dotColor = userNoteToneAccentColor(tone)
                                    val picked = tone == newGroupTone
                                    FilterChip(
                                        selected = picked,
                                        onClick = { newGroupToneName = tone.name },
                                        label = { Text(stringResource(userNoteToneLabel(tone))) },
                                        leadingIcon = {
                                            Box(
                                                Modifier
                                                    .size(8.dp)
                                                    .clip(CircleShape)
                                                    .background(dotColor),
                                            )
                                        },
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = {
                                        if (isCreatingGroup) return@TextButton
                                        isCreatingGroup = true
                                        scope.launch {
                                            try {
                                                when (val result = onCreateGroup(newGroupName, newGroupTone)) {
                                                    is UserNoteGroupWriteResult.Saved -> {
                                                        selectedGroupId = result.group.id
                                                        newGroupName = ""
                                                        creatingGroup = false
                                                        groupError = null
                                                    }

                                                    UserNoteGroupWriteResult.BlankName ->
                                                        groupError = Res.string.user_notes_group_error_blank

                                                    UserNoteGroupWriteResult.DuplicateName ->
                                                        groupError = Res.string.user_notes_group_error_duplicate
                                                }
                                            } finally {
                                                isCreatingGroup = false
                                            }
                                        }
                                    },
                                    enabled = !isCreatingGroup,
                                ) {
                                    Text(stringResource(Res.string.user_notes_group_add))
                                }
                            }
                        }
                    }
                }
                if (hasExisting) {
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                        TextButton(onClick = onClear) {
                            Text(
                                text = stringResource(Res.string.user_notes_clear_action),
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(text, selectedGroupId) }) {
                Text(stringResource(Res.string.user_note_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_cancel))
            }
        },
    )
}
