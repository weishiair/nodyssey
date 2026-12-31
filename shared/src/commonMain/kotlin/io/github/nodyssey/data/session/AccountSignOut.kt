package io.github.nodyssey.data.session

import io.github.nodyssey.data.NotificationCounts
import io.github.nodyssey.data.OfflineLibrary
import io.github.nodyssey.data.PostRepository
import io.github.nodyssey.data.ProfileRepository
import io.github.nodyssey.data.composer.CommentComposerRepository
import io.github.nodyssey.data.composer.PostComposerRepository
import io.github.nodyssey.data.mail.MailRepository
import io.github.nodyssey.data.settings.SettingsRepository

/**
 * The one sign-out. Both screens that offer it call this rather than each keeping its own list of
 * stores to clear — see [DefaultAccountSignOut] for the list and why it lives in one place.
 */
fun interface AccountSignOut {
    suspend fun signOut()
}

/**
 * Everything sign-out takes with it, in one place.
 *
 * One place, because the list is what kept drifting: the post cache learned to clear itself when
 * sessions were first modelled, and then the offline library, the two draft stores and the poll
 * worker's seen counts were each added later — none of which came back to extend the two screens
 * that sign out. The rule they were breaking is already written on [PostRepository.clearSessionData]:
 * logout must fail closed, because nothing can prove which stored rows came from a signed-in page.
 * A new store that holds the account's data gets a line *here*, and both sign-out buttons have it.
 *
 * Order matters at both ends. Authenticated content goes first, cookies last: other tabs keep their
 * Navigation 3 entries alive, so clearing cookies alone would leave their already-rendered private
 * rows readable. And [SessionRepository.signOut] is what publishes the signed-out state, so
 * everything the next account must not see has to be gone before it runs.
 * Browsing history is switched to a separate guest history; the identified account's records stay
 * parked by UID, inaccessible through the active tables until that same account signs in again.
 */
class DefaultAccountSignOut(
    private val posts: PostRepository,
    private val profiles: ProfileRepository,
    /** Downloaded thread bodies and images — fetched signed in, readable signed out otherwise. */
    private val offline: OfflineLibrary,
    private val postDrafts: PostComposerRepository,
    private val commentDrafts: CommentComposerRepository,
    /** Owns the poll worker's seen counts; stale ones would swallow the next account's first unread. */
    private val settings: SettingsRepository,
    private val session: SessionRepository,
    private val mail: MailRepository,
) : AccountSignOut {
    override suspend fun signOut() {
        mail.disconnect()
        clearAccountContent(
            posts,
            profiles,
            offline,
            settings,
            clearDrafts = {
                postDrafts.deleteDraft()
                commentDrafts.deleteAllDrafts()
            },
            clearMessages = settings.messageDrafts::clear,
        )
        session.signOut()
    }
}

/** The same content boundary for logout and switching; switching archives drafts first. */
internal suspend fun clearAccountContent(
    posts: PostRepository,
    profiles: ProfileRepository,
    offline: OfflineLibrary,
    settings: SettingsRepository,
    clearDrafts: suspend () -> Unit,
    clearMessages: suspend () -> Unit,
    evictDownloads: Boolean = true,
) {
    posts.clearSessionData()
    profiles.clearCachedProfile()
    if (evictDownloads) offline.clearAll()
    clearDrafts()
    clearMessages()
    settings.setNotificationSeenCounts(NotificationCounts())
    settings.resetHolidayPreferences()
}
