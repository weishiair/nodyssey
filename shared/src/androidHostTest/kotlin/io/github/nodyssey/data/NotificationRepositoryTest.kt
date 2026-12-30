package io.github.nodyssey.data

import io.github.nodyssey.core.net.JsonApi
import io.github.nodyssey.data.settings.SettingsRepository
import io.github.nodyssey.data.settings.UserSettings
import io.github.nodyssey.notifications.pollSiteNotifications
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.test.assertFailsWith

@OptIn(ExperimentalCoroutinesApi::class)
class NotificationRepositoryTest {
    @Test
    fun `quiet and disabled channels advance the baseline without announcing old arrivals`() =
        runTest {
            val responses = mutableMapOf(UNREAD_COUNT to """{"message":3,"reply":1}""")
            val repository = NotificationRepository(FakeJsonSource(responses))
            val store = SettingsRepository(testPreferenceStore(backgroundScope))
            val enabled = UserSettings(notificationsEnabled = true)
            assertTrue(repository.pollSiteNotifications(store, enabled, quiet = true).isEmpty())

            responses[UNREAD_COUNT] = """{"message":4,"reply":2,"atMe":1}"""
            responses[REPLY_LIST] = """{"replyList":[{"id":7,"comment_id":42,"post_id":1,"floor_id":3,"viewed":0}]}"""
            responses[AT_LIST] = """{"atList":[{"id":1,"comment_id":42,"post_id":1,"viewed":0}]}"""
            assertEquals(
                mapOf(NotificationTab.INTERACTIONS to 1),
                repository.pollSiteNotifications(store, enabled.copy(notifyMessages = false), quiet = false),
            )

            responses[UNREAD_COUNT] = """{"message":5,"reply":2,"atMe":1}"""
            assertEquals(
                mapOf(NotificationTab.MESSAGES to 1),
                repository.pollSiteNotifications(store, enabled, quiet = false),
            )
        }

    @Test
    fun `a network failure loading overlap leaves the previous counts for retry`() =
        runTest {
            val store = SettingsRepository(testPreferenceStore(backgroundScope))
            val previous = NotificationCounts(replies = 2, mentions = 1, messages = 3, overlap = 1)
            store.setNotificationSeenCounts(previous)
            val repository = NotificationRepository(failingOverlapSource(SiteError.Network))

            val failure = assertFailsWith<SiteException> {
                repository.pollSiteNotifications(store, UserSettings(notificationsEnabled = true), quiet = false)
            }

            assertEquals(SiteError.Network, failure.error)
            assertEquals(previous, store.notificationSeenCounts())
        }

    @Test
    fun `a challenge loading overlap keeps known pairs and records the new totals`() =
        runTest {
            val store = SettingsRepository(testPreferenceStore(backgroundScope))
            store.setNotificationSeenCounts(NotificationCounts(replies = 2, mentions = 1, messages = 3, overlap = 1))
            val repository = NotificationRepository(failingOverlapSource(SiteError.Cloudflare(REPLY_LIST)))

            val arrivals = repository.pollSiteNotifications(store, UserSettings(notificationsEnabled = true), quiet = false)

            assertEquals(mapOf(NotificationTab.INTERACTIONS to 3, NotificationTab.MESSAGES to 1), arrivals)
            assertEquals(NotificationCounts(replies = 4, mentions = 2, messages = 4, overlap = 1), store.notificationSeenCounts())
        }

    private fun failingOverlapSource(error: SiteError) =
        FakeJsonSource(
            mapOf(UNREAD_COUNT to """{"reply":4,"atMe":2,"message":4}""", AT_LIST to """{"atList":[]}"""),
            replyError = error,
        )

    @Test
    fun `parses unread counts`() =
        runTest {
            val source = FakeJsonSource(mapOf(UNREAD_COUNT to """{"reply":2,"atMe":1,"all":3}"""))
            val repository = NotificationRepository(source)

            val counts = repository.refreshCounts()

            assertEquals(2, counts.replies)
            assertEquals(1, counts.mentions)
            assertEquals(3, counts.all)
            // The badge everyone else reads is the same value, not a copy the caller has to pass on.
            assertEquals(counts, repository.counts.value)
        }

    @Test
    fun `parses reply list and floor target`() =
        runTest {
            val path = "/api/notification/reply-to-me/list?page=1"
            val source =
                FakeJsonSource(
                    mapOf(
                        path to
                            """
                            {"data":{"replyList":[{
                              "comment_id":42,
                              "post_id":703863,
                              "floor_id":12,
                              "commenter_name":"nssk",
                              "content":"还没有这个功能",
                              "post_title":"求教如何改用户名",
                              "created_at":"5分钟前",
                              "viewed":0
                            }]}}
                            """.trimIndent(),
                    ),
                )

            val item = NotificationRepository(source).notifications(NotificationCategory.REPLIES).single()

            assertEquals(703863L, item.postId)
            assertEquals("#12", item.floor)
            assertEquals("nssk", item.actorName)
            assertTrue(item.isUnread)
        }

    @Test
    fun `keeps both the parsed instant and the server wording`() =
        runTest {
            val path = "/api/notification/at-me/list?page=1"
            val source =
                FakeJsonSource(
                    mapOf(
                        path to
                            """
                            {"atList":[{"id":1,"member_id":12,"username":"nssk",
                              "post_title":"求教如何改用户名","created_at":"2026-07-26 09:56:03"}]}
                            """.trimIndent(),
                    ),
                )

            val item = NotificationRepository(source).notifications(NotificationCategory.MENTIONS).single()

            assertEquals("2026-07-26 09:56:03", item.createdAtText)
            assertEquals(
                io.github.plaza.core.TimeFormat.parseTimestamp("2026-07-26 09:56:03"),
                item.createdAtMillis,
            )
            assertEquals("https://www.nodeseek.com/avatar/12.png", item.avatarUrl)
        }

    /** 全部已读 used to be local-only, so the badge came back on the next refresh. */
    @Test
    fun `mark all read posts to the group's own endpoint`() =
        runTest {
            val source = FakeJsonSource(mapOf(UNREAD_COUNT to """{"reply":0,"atMe":0}"""))

            NotificationRepository(source).markAllRead(NotificationCategory.MENTIONS)

            assertEquals(listOf("/api/notification/at-me/markViewed?all=true"), source.postedPaths)
        }

    /**
     * Bug: opening a notification greyed the row out and left the badge alone, so the number that
     * sent the user there outlived being acted on.
     */
    @Test
    fun `opening one notification clears it server-side and re-reads the badge`() =
        runTest {
            val source = FakeJsonSource(mapOf(UNREAD_COUNT to """{"reply":0,"atMe":1}"""))
            val repository = NotificationRepository(source)

            repository.markViewed(
                listOf(NotificationSource(NotificationCategory.MENTIONS, viewedId = 42L, isUnread = true)),
            )

            assertEquals(listOf("/api/notification/at-me/markViewed"), source.postedPaths)
            assertEquals(listOf("""{"atMe":[42]}"""), source.postedBodies)
            // …and the answer to `unread-count` is what the badge ends up showing.
            assertEquals(1, repository.counts.value.mentions)
        }

    /** Each group names its id array differently; there is no shared `ids` spelling. */
    @Test
    fun `each group posts its own field name`() =
        runTest {
            assertEquals("""{"atMe":[1]}""", markViewedBody(NotificationCategory.MENTIONS, listOf(1L)))
            assertEquals("""{"replys":[1]}""", markViewedBody(NotificationCategory.REPLIES, listOf(1L)))
            assertEquals("""{"messages":[1]}""", markViewedBody(NotificationCategory.MESSAGES, listOf(1L)))
        }

    /** The row id `markViewed` wants is `id`, which on the reply endpoint is not `comment_id`. */
    @Test
    fun `keeps the row id the mark-viewed call needs`() =
        runTest {
            val path = "/api/notification/reply-to-me/list?page=1"
            val source =
                FakeJsonSource(mapOf(path to """{"replyList":[{"id":7,"comment_id":42,"post_id":1}]}"""))

            val item = NotificationRepository(source).notifications(NotificationCategory.REPLIES).single()

            assertEquals("42", item.id)
            assertEquals(42L, item.commentId)
            assertEquals(7L, item.sources.single().viewedId)
        }

    /**
     * The merge: one comment, both groups, one row that clears both.
     *
     * This is what the 通知 tab is: the site's 回复 button writes `@name #7` into every reply it
     * sends, so the same comment raises a row in each list and reading them separately means reading
     * it twice.
     */
    @Test
    fun `a comment in both groups becomes one row carrying both`() =
        runTest {
            val source =
                FakeJsonSource(
                    mapOf(
                        REPLY_LIST to
                            """{"replyList":[{"id":7,"comment_id":42,"post_id":1,"floor_id":3,
                               "content":"还没有这个功能","created_at":"2026-07-26 09:56:03","viewed":0}]}""",
                        AT_LIST to
                            """{"atList":[{"id":1,"comment_id":42,"post_id":1,
                               "created_at":"2026-07-26 09:56:03","viewed":0}]}""",
                        UNREAD_COUNT to """{"reply":1,"atMe":1}""",
                    ),
                )
            val repository = NotificationRepository(source)
            repository.refreshCounts()

            val item = repository.interactions().single()

            assertEquals("42", item.id)
            assertTrue(item.isReply)
            assertTrue(item.isMention)
            // The reply row is the one kept, so the floor — and therefore the tap target — survives.
            assertEquals("#3", item.floor)
            assertEquals(
                listOf(7L, 1L),
                item.sources.map { it.viewedId },
            )
            // Two unread rows, one thing to read: the badge counts the row, not the rows.
            assertEquals(1, repository.counts.value.interactions)
        }

    /** Two different comments are two rows, however alike the endpoints' own row ids happen to be. */
    @Test
    fun `rows naming different comments stay apart`() =
        runTest {
            val source =
                FakeJsonSource(
                    mapOf(
                        REPLY_LIST to
                            """{"replyList":[{"id":1,"comment_id":42,"post_id":1,
                               "created_at":"2026-07-26 09:56:03"}]}""",
                        AT_LIST to
                            """{"atList":[{"id":1,"comment_id":43,"post_id":1,
                               "created_at":"2026-07-26 10:56:03"}]}""",
                    ),
                )

            val items = NotificationRepository(source).interactions()

            assertEquals(listOf("43", "42"), items.map { it.id })
        }

    /** A row that names no comment cannot be identified, so it is shown rather than folded blind. */
    @Test
    fun `rows with nothing to identify them are left alone`() =
        runTest {
            val source =
                FakeJsonSource(
                    mapOf(
                        REPLY_LIST to """{"replyList":[{"id":1,"post_id":1}]}""",
                        AT_LIST to """{"atList":[{"id":1,"post_id":1}]}""",
                    ),
                )

            val items = NotificationRepository(source).interactions()

            assertEquals(2, items.size)
            // …and their display keys still differ, or the list they share would collide on them.
            assertEquals(2, items.map { it.id }.toSet().size)
        }

    /** The badge has to move in the same frame as the row, not a round trip later. */
    @Test
    fun `noting a read drops the badge before the network answers`() =
        runTest {
            val source = FakeJsonSource(mapOf(UNREAD_COUNT to """{"reply":0,"atMe":3,"message":2}"""))
            val repository = NotificationRepository(source)
            repository.refreshCounts()

            repository.noteRead(NotificationCategory.MESSAGES, 2)

            assertEquals(0, repository.counts.value.messages)
            assertEquals(3, repository.counts.value.mentions)
        }

    @Test
    fun `viewed notification is not unread`() =
        runTest {
            val path = "/api/notification/at-me/list?page=1"
            val source = FakeJsonSource(mapOf(path to """{"list":[{"id":1,"viewed":true}]}"""))

            val item = NotificationRepository(source).notifications(NotificationCategory.MENTIONS).single()

            assertFalse(item.isUnread)
        }

    @Test
    fun `a stale refreshCounts started before a conversation read cannot restore the badge`() =
        runTest {
            val staleGate = CompletableDeferred<Unit>()
            var calls = 0
            val source =
                object : JsonApi {
                    override suspend fun getJson(path: String, referer: String): String {
                        calls++
                        return when (calls) {
                            1 -> """{"message":1}"""

                            2 -> {
                                staleGate.await()
                                """{"message":1}"""
                            }

                            else -> """{"message":0}"""
                        }
                    }

                    override suspend fun postJson(path: String, body: String, referer: String): String =
                        """{"success":true}"""
                }
            val repository = NotificationRepository(source)
            repository.refreshCounts()
            assertEquals(1, repository.counts.value.messages)

            val stale = async { repository.refreshCounts() }
            runCurrent()
            repository.beginConversationRead(uid = 5230L, optimisticCount = 1, lastMessageId = 100L)
            assertEquals(0, repository.counts.value.messages)

            staleGate.complete(Unit)
            stale.await()
            assertEquals(0, repository.counts.value.messages)

            repository.refreshCounts()
            assertEquals(0, repository.counts.value.messages)
        }

    @Test
    fun `an earlier refreshCounts finishing after a newer one cannot roll counts back`() =
        runTest {
            val firstGate = CompletableDeferred<Unit>()
            val secondGate = CompletableDeferred<Unit>()
            var calls = 0
            val source =
                object : JsonApi {
                    override suspend fun getJson(path: String, referer: String): String {
                        calls++
                        return if (calls == 1) {
                            firstGate.await()
                            """{"message":2}"""
                        } else {
                            secondGate.await()
                            """{"message":0}"""
                        }
                    }

                    override suspend fun postJson(path: String, body: String, referer: String): String =
                        """{"success":true}"""
                }
            val repository = NotificationRepository(source)
            val first = async { repository.refreshCounts() }
            runCurrent()
            val second = async { repository.refreshCounts() }
            runCurrent()

            secondGate.complete(Unit)
            second.await()
            assertEquals(0, repository.counts.value.messages)

            firstGate.complete(Unit)
            first.await()
            assertEquals(0, repository.counts.value.messages)
        }

    @Test
    fun `opening from the list and then marking the thread read deducts the badge once`() =
        runTest {
            val source = FakeJsonSource(mapOf(UNREAD_COUNT to """{"message":2}"""))
            val repository = NotificationRepository(source)
            repository.refreshCounts()

            repository.beginConversationRead(uid = 5230L, optimisticCount = 1, lastMessageId = 10L)
            // Rapid duplicate open must not deduct a second time.
            repository.beginConversationRead(uid = 5230L, optimisticCount = 1, lastMessageId = 10L)
            assertEquals(1, repository.counts.value.messages)

            val claim =
                requireNotNull(
                    repository.beginConversationMarkRead(
                        uid = 5230L,
                        messageIds = listOf(10L),
                        lastMessageId = 10L,
                    ),
                )
            assertTrue(claim.callId > 0L)
            // One other conversation is still unread, so the badge must stay at 1.
            assertEquals(1, repository.counts.value.messages)

            // Failing the server write restores the deducted count.
            repository.failConversationRead(uid = 5230L, callId = claim.callId)
            assertEquals(2, repository.counts.value.messages)

            // A single conversation with multiple unread messages deducts only the remaining delta.
            repository.beginConversationRead(uid = 5230L, optimisticCount = 1, lastMessageId = 20L)
            assertEquals(1, repository.counts.value.messages)
            val multiClaim =
                requireNotNull(
                    repository.beginConversationMarkRead(
                        uid = 5230L,
                        messageIds = listOf(19L, 20L),
                        lastMessageId = 20L,
                    ),
                )
            assertTrue(multiClaim.callId > claim.callId)
            assertEquals(0, repository.counts.value.messages)
        }

    @Test
    fun `refreshCounts during an in-flight read keeps the badge deducted and failure does not double-add`() =
        runTest {
            val source = FakeJsonSource(mapOf(UNREAD_COUNT to """{"message":2}"""))
            val repository = NotificationRepository(source)
            repository.refreshCounts()
            assertEquals(2, repository.counts.value.messages)

            val claim =
                requireNotNull(
                    repository.beginConversationMarkRead(
                        uid = 5230L,
                        messageIds = listOf(100L),
                        lastMessageId = 100L,
                    ),
                )
            assertEquals(1, repository.counts.value.messages)

            // A count refresh runs before POST markViewed completes and still sees 2 on the server.
            repository.refreshCounts()
            assertEquals(1, repository.counts.value.messages)

            // Failing the write restores the exact baseline (2), never double-adding to 3.
            repository.failConversationRead(uid = 5230L, callId = claim.callId)
            assertEquals(2, repository.counts.value.messages)

            // Same guarantee for mark-all: mid-flight refresh keeps 0, failure restores 2 (not 4).
            repository.beginMarkAllMessagesRead()
            assertEquals(0, repository.counts.value.messages)
            repository.refreshCounts()
            assertEquals(0, repository.counts.value.messages)
            repository.failMarkAllMessagesRead()
            assertEquals(2, repository.counts.value.messages)
        }

    @Test
    fun `server-first markViewed with concurrent refreshCounts does not double-subtract messages`() =
        runTest {
            var countJson = """{"reply":0,"atMe":0,"message":2}"""
            val source =
                object : JsonApi {
                    override suspend fun getJson(path: String, referer: String): String = countJson

                    override suspend fun postJson(path: String, body: String, referer: String): String =
                        """{"success":true}"""
                }
            val repository = NotificationRepository(source)
            repository.refreshCounts()
            assertEquals(2, repository.counts.value.messages)

            val claim =
                requireNotNull(
                    repository.beginConversationMarkRead(
                        uid = 5230L,
                        messageIds = listOf(100L),
                        lastMessageId = 100L,
                    ),
                )
            assertEquals(1, repository.counts.value.messages)

            // Server has already persisted POST markViewed (messages dropped 2 -> 1) and a new
            // reply arrived, while the client has not received the POST response yet.
            countJson = """{"reply":1,"atMe":0,"message":1}"""
            repository.refreshCounts()
            assertEquals(1, repository.counts.value.replies)
            assertEquals(1, repository.counts.value.messages)

            // Client now receives the POST ack: messages must stay 1, never double-deducted to 0.
            repository.confirmConversationRead(uid = 5230L, lastMessageId = 100L, callId = claim.callId)
            assertEquals(1, repository.counts.value.messages)

            // A follow-up refresh once no DM write is in flight still settles on 1.
            repository.refreshCounts()
            assertEquals(1, repository.counts.value.messages)
        }

    @Test
    fun `when two markRead calls overlap for one conversation a failed message is not confirmed read`() {
        val repository = NotificationRepository(FakeJsonSource(emptyMap()))
        val msg100 =
            MessageConversation(
                uid = 5230L,
                userName = "nssk",
                avatarUrl = null,
                snippet = emptyList(),
                isSnippetMine = false,
                updatedAtMillis = 1_000L,
                updatedAtText = null,
                unreadCount = 1,
                isSystem = false,
                latestMessageId = 100L,
            )
        val msg101 = msg100.copy(latestMessageId = 101L, updatedAtMillis = 2_000L)

        // Newer call (101) fails while older call (100) succeeds afterwards.
        val call100 =
            requireNotNull(
                repository.beginConversationMarkRead(
                    uid = 5230L,
                    messageIds = listOf(100L),
                    lastMessageId = 100L,
                    lastTimestampMillis = 1_000L,
                ),
            )
        val call101 =
            requireNotNull(
                repository.beginConversationMarkRead(
                    uid = 5230L,
                    messageIds = listOf(101L),
                    lastMessageId = 101L,
                    lastTimestampMillis = 2_000L,
                ),
            )
        repository.failConversationRead(uid = 5230L, callId = call101.callId)
        // Even while call100 is still in flight, failed message 101 must not stay suppressed.
        assertEquals(
            1,
            repository.conversationReads.value.reconcile(listOf(msg101), repository.conversationReads.value.version).single().unreadCount,
        )
        repository.confirmConversationRead(uid = 5230L, lastMessageId = 100L, lastTimestampMillis = 1_000L, callId = call100.callId)
        assertEquals(
            1,
            repository.conversationReads.value.reconcile(listOf(msg101), repository.conversationReads.value.version).single().unreadCount,
        )

        // Reverse order: older call (200) fails while newer call (201) succeeds afterwards.
        val msg201 = msg100.copy(latestMessageId = 201L, updatedAtMillis = 4_000L)
        val second200 =
            requireNotNull(
                repository.beginConversationMarkRead(
                    uid = 5230L,
                    messageIds = listOf(200L),
                    lastMessageId = 200L,
                    lastTimestampMillis = 3_000L,
                ),
            )
        val second201 =
            requireNotNull(
                repository.beginConversationMarkRead(
                    uid = 5230L,
                    messageIds = listOf(201L),
                    lastMessageId = 201L,
                    lastTimestampMillis = 4_000L,
                ),
            )
        repository.failConversationRead(uid = 5230L, callId = second200.callId)
        repository.confirmConversationRead(uid = 5230L, lastMessageId = 201L, lastTimestampMillis = 4_000L, callId = second201.callId)
        assertEquals(
            1,
            repository.conversationReads.value.reconcile(listOf(msg201), repository.conversationReads.value.version).single().unreadCount,
        )
    }

    @Test
    fun `a second failed markAllMessagesRead does not undo an earlier confirmed markAllMessagesRead`() {
        val repository = NotificationRepository(FakeJsonSource(emptyMap()))
        val oldRow =
            MessageConversation(
                uid = 5230L,
                userName = "nssk",
                avatarUrl = null,
                snippet = emptyList(),
                isSnippetMine = false,
                updatedAtMillis = 1_000L,
                updatedAtText = null,
                unreadCount = 1,
                isSystem = false,
                latestMessageId = 100L,
            )
        val beforeFirstVersion = repository.conversationReads.value.version

        repository.beginMarkAllMessagesRead()
        repository.confirmMarkAllMessagesRead()
        val afterFirstVersion = repository.conversationReads.value.version
        assertEquals(0, repository.conversationReads.value.reconcile(listOf(oldRow), beforeFirstVersion).single().unreadCount)

        val newerRow = oldRow.copy(uid = 5231L, latestMessageId = 101L, updatedAtMillis = 2_000L)
        assertEquals(1, repository.conversationReads.value.reconcile(listOf(newerRow), afterFirstVersion).single().unreadCount)

        // Second mark-all starts and fails: rows from before the first confirmed mark-all must
        // remain read, while rows fetched after it honestly return to unread.
        repository.beginMarkAllMessagesRead()
        assertEquals(0, repository.conversationReads.value.reconcile(listOf(newerRow), afterFirstVersion).single().unreadCount)
        repository.failMarkAllMessagesRead()

        assertEquals(0, repository.conversationReads.value.reconcile(listOf(oldRow), beforeFirstVersion).single().unreadCount)
        assertEquals(1, repository.conversationReads.value.reconcile(listOf(newerRow), afterFirstVersion).single().unreadCount)
    }

    @Test
    fun `confirmMarkAllMessagesRead retains still-in-flight single-conversation reads`() =
        runTest {
            var countJson = """{"message":1}"""
            val source =
                object : JsonApi {
                    override suspend fun getJson(path: String, referer: String): String = countJson

                    override suspend fun postJson(path: String, body: String, referer: String): String =
                        """{"success":true}"""
                }
            val row200 =
                MessageConversation(
                    uid = 7L,
                    userName = "nssk",
                    avatarUrl = null,
                    snippet = emptyList(),
                    isSnippetMine = false,
                    updatedAtMillis = 2_000L,
                    updatedAtText = null,
                    unreadCount = 1,
                    isSystem = false,
                    latestMessageId = 200L,
                )

            // Part A: a conversation read started after beginMarkAllMessagesRead must stay tracked
            // across confirmMarkAllMessagesRead (deduped, protected from refresh, and confirmable).
            val postRepo = NotificationRepository(source)
            postRepo.refreshCounts()
            val markAllId = postRepo.beginMarkAllMessagesRead()
            val postClaim =
                requireNotNull(
                    postRepo.beginConversationMarkRead(
                        uid = 7L,
                        messageIds = listOf(200L),
                        lastMessageId = 200L,
                        lastTimestampMillis = 2_000L,
                    ),
                )
            postRepo.confirmMarkAllMessagesRead(markAllId)

            assertEquals(null, postRepo.beginConversationMarkRead(uid = 7L, messageIds = listOf(200L)))
            countJson = """{"message":1}"""
            postRepo.refreshCounts()
            assertEquals(0, postRepo.counts.value.messages)
            assertEquals(
                0,
                postRepo.conversationReads.value.reconcile(listOf(row200), postRepo.conversationReads.value.version).single().unreadCount,
            )

            postRepo.confirmConversationRead(
                uid = 7L,
                lastMessageId = 200L,
                lastTimestampMillis = 2_000L,
                callId = postClaim.callId,
            )
            assertEquals(
                0,
                postRepo.conversationReads.value.reconcile(listOf(row200), postRepo.conversationReads.value.version).single().unreadCount,
            )
            assertEquals(null, postRepo.beginConversationMarkRead(uid = 7L, messageIds = listOf(200L)))

            // Part B: a conversation read started before beginMarkAllMessagesRead stays deduped
            // while in flight, and confirming it later must not subtract from a newer message's count.
            countJson = """{"message":2}"""
            val preRepo = NotificationRepository(source)
            preRepo.refreshCounts()
            val preClaim =
                requireNotNull(
                    preRepo.beginConversationMarkRead(
                        uid = 5L,
                        messageIds = listOf(100L),
                        lastMessageId = 100L,
                        lastTimestampMillis = 1_000L,
                    ),
                )
            val preMarkAllId = preRepo.beginMarkAllMessagesRead()
            preRepo.confirmMarkAllMessagesRead(preMarkAllId)

            assertEquals(null, preRepo.beginConversationMarkRead(uid = 5L, messageIds = listOf(100L)))
            countJson = """{"message":1}"""
            preRepo.refreshCounts()
            assertEquals(1, preRepo.counts.value.messages)
            preRepo.confirmConversationRead(
                uid = 5L,
                lastMessageId = 100L,
                lastTimestampMillis = 1_000L,
                callId = preClaim.callId,
            )
            assertEquals(1, preRepo.counts.value.messages)

            // Part C: if a post-mark-all single read later fails, its red badge and count recover.
            val failRepo = NotificationRepository(source)
            val failMarkAllId = failRepo.beginMarkAllMessagesRead()
            val failClaim =
                requireNotNull(
                    failRepo.beginConversationMarkRead(
                        uid = 7L,
                        messageIds = listOf(200L),
                        lastMessageId = 200L,
                        lastTimestampMillis = 2_000L,
                    ),
                )
            failRepo.confirmMarkAllMessagesRead(failMarkAllId)
            failRepo.failConversationRead(uid = 7L, callId = failClaim.callId)
            assertEquals(
                1,
                failRepo.conversationReads.value.reconcile(listOf(row200), failRepo.conversationReads.value.version).single().unreadCount,
            )
            countJson = """{"message":1}"""
            failRepo.refreshCounts()
            assertEquals(1, failRepo.counts.value.messages)
        }

    @Test
    fun `reading a private message while interactions load does not discard interaction overlap`() =
        runTest {
            val interactionsGate = CompletableDeferred<Unit>()
            val source =
                object : JsonApi {
                    override suspend fun getJson(path: String, referer: String): String =
                        when (path) {
                            UNREAD_COUNT -> """{"reply":1,"atMe":1,"message":1}"""

                            REPLY_LIST -> {
                                interactionsGate.await()
                                """{"replyList":[{"id":7,"comment_id":42,"post_id":1,"floor_id":3,"viewed":0}]}"""
                            }

                            AT_LIST ->
                                """{"atList":[{"id":1,"comment_id":42,"post_id":1,"viewed":0}]}"""

                            else -> error("Unexpected path $path")
                        }

                    override suspend fun postJson(path: String, body: String, referer: String): String =
                        """{"success":true}"""
                }
            val repository = NotificationRepository(source)
            repository.refreshCounts()
            assertEquals(2, repository.counts.value.interactions)

            val interactionsLoad = async { repository.interactions() }
            runCurrent()

            // Opening a private message must not cause the in-flight interactions load to drop overlap.
            repository.beginConversationRead(uid = 5230L, optimisticCount = 1, lastMessageId = 100L)
            assertEquals(0, repository.counts.value.messages)

            interactionsGate.complete(Unit)
            interactionsLoad.await()

            assertEquals(1, repository.counts.value.overlap)
            assertEquals(1, repository.counts.value.interactions)
            assertEquals(0, repository.counts.value.messages)
        }

    @Test
    fun `a count refresh keeps a known pair only while both groups still have unread items`() =
        runTest {
            val responses =
                mutableMapOf(
                    UNREAD_COUNT to """{"reply":1,"atMe":1}""",
                    REPLY_LIST to """{"replyList":[{"id":7,"comment_id":42,"post_id":1,"viewed":0}]}""",
                    AT_LIST to """{"atList":[{"id":1,"comment_id":42,"post_id":1,"viewed":0}]}""",
                )
            val repository = NotificationRepository(FakeJsonSource(responses))
            repository.refreshCounts()
            repository.interactions()
            assertEquals(1, repository.refreshCounts().interactions)

            // The paired comment was read elsewhere, and a different reply arrived.
            responses[UNREAD_COUNT] = """{"reply":1,"atMe":0}"""
            assertEquals(1, repository.refreshCounts().interactions)
            assertEquals(0, repository.counts.value.overlap)

            responses[UNREAD_COUNT] = """{"reply":1,"atMe":1}"""
            assertEquals(2, repository.refreshCounts().interactions)
        }

    @Test
    fun `reconciling conversations suppresses stale reads while still surfacing newer messages`() {
        val repository = NotificationRepository(FakeJsonSource(emptyMap()))
        val row =
            MessageConversation(
                uid = 5230L,
                userName = "nssk",
                avatarUrl = null,
                snippet = emptyList(),
                isSnippetMine = false,
                updatedAtMillis = 1_000L,
                updatedAtText = null,
                unreadCount = 1,
                isSystem = false,
                latestMessageId = 100L,
            )
        val startVersion = repository.conversationReads.value.version

        repository.beginConversationRead(uid = 5230L, optimisticCount = 1, lastMessageId = 100L, lastTimestampMillis = 1_000L)
        assertEquals(0, repository.conversationReads.value.reconcile(listOf(row), startVersion).single().unreadCount)

        // Abandoning before the thread loaded restores the unread row.
        repository.abandonConversationRead(5230L)
        assertEquals(1, repository.conversationReads.value.reconcile(listOf(row), startVersion).single().unreadCount)

        repository.confirmConversationRead(uid = 5230L, lastMessageId = 100L, lastTimestampMillis = 1_000L)
        val postConfirmVersion = repository.conversationReads.value.version
        // Same message id still suppressed even if a server read replica lags.
        assertEquals(0, repository.conversationReads.value.reconcile(listOf(row), postConfirmVersion).single().unreadCount)
        // A genuinely newer message id must raise the unread badge again.
        val newer = row.copy(latestMessageId = 101L, updatedAtMillis = 2_000L)
        assertEquals(1, repository.conversationReads.value.reconcile(listOf(newer), postConfirmVersion).single().unreadCount)
    }
}

private const val UNREAD_COUNT = "/api/notification/unread-count"
private const val REPLY_LIST = "/api/notification/reply-to-me/list?page=1"
private const val AT_LIST = "/api/notification/at-me/list?page=1"

private class FakeJsonSource(
    private val responses: Map<String, String>,
    private val replyError: SiteError? = null,
) : JsonApi {
    val postedPaths = mutableListOf<String>()
    val postedBodies = mutableListOf<String>()

    override suspend fun getJson(path: String, referer: String): String {
        if (path == REPLY_LIST && replyError != null) throw SiteException(replyError)
        return requireNotNull(responses[path]) { "No response for $path" }
    }

    override suspend fun postJson(path: String, body: String, referer: String): String {
        postedPaths += path
        postedBodies += body
        return """{"success":true}"""
    }
}
