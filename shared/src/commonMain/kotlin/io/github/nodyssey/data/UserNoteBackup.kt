package io.github.nodyssey.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * 备注管理 › 备份: groups and noted members as one self-contained JSON document the user can save
 * to a file or copy to another device.
 */
@Serializable
internal data class UserNoteBackup(
    /** Required discriminator so 导入 rejects unrelated JSON on the clipboard or in a picked file. */
    @SerialName("nodyssey_user_notes") val version: Int,
    val site: String? = null,
    val exportedAtMillis: Long? = null,
    val groups: List<Group> = emptyList(),
    val notes: List<Note> = emptyList(),
) {
    @Serializable
    data class Group(
        val name: String,
        val tone: String = UserNoteGroupTone.NEUTRAL.name,
    )

    @Serializable
    data class Note(
        val uid: Long,
        val userName: String? = null,
        val note: String,
        val group: String? = null,
        val updatedAtMillis: Long? = null,
    )

    companion object {
        const val VERSION = 1

        private val json =
            Json {
                ignoreUnknownKeys = true
                encodeDefaults = true
                prettyPrint = true
            }

        fun encode(backup: UserNoteBackup): String = json.encodeToString(serializer(), backup)

        /** Null when [text] is not a backup written by this app. */
        fun decode(text: String): UserNoteBackup? =
            runCatching { json.decodeFromString(serializer(), text.trim()) }
                .getOrNull()
                ?.takeIf { it.version in 1..VERSION }
    }
}

/** What 导入 merged into the local note store. */
data class UserNoteImportResult(
    val importedNotes: Int,
    val importedGroups: Int,
)

/** Outcome of validating and merging a user notes JSON backup. */
sealed interface UserNoteBackupImportOutcome {
    data class Imported(val result: UserNoteImportResult) : UserNoteBackupImportOutcome

    data object InvalidBackup : UserNoteBackupImportOutcome

    data class SiteMismatch(val backupSite: String) : UserNoteBackupImportOutcome
}
