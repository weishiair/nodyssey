package io.github.nodyssey.data

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.data.local.CacheSessionEntity
import io.github.nodyssey.data.local.CollectedPostMetaEntity
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.nodyssey.data.local.ReadingHistoryAccountEntity
import io.github.nodyssey.data.local.SelfProfileEntity
import io.github.nodyssey.data.session.FakeSessionCookieStore
import io.github.nodyssey.data.session.SessionRepository
import io.github.plaza.core.net.SessionCookies
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class SessionCacheReconciliationTest {
    private lateinit var database: NodeSeekDatabase
    private lateinit var cookies: FakeSessionCookieStore
    private lateinit var session: SessionRepository
    private lateinit var accounts: ReadingHistoryAccounts
    private lateinit var repository: OfflineFirstPostRepository
    private lateinit var positions: RoomReadingPositionStore
    private val clock = MutableClock()

    @Before
    fun setUp() {
        database = inMemoryDatabase()
        cookies = FakeSessionCookieStore()
        session = SessionRepository(SessionCookies(NodeSeekSite.CONFIG, cookies))
        accounts = ReadingHistoryAccounts(database) { session.state.value }
        repository = OfflineFirstPostRepository(database, FakePostRemoteDataSource(), clock, historyAccounts = accounts)
        positions = RoomReadingPositionStore(database.readingPositionDao(), clock, accounts)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun `renewing cf_clearance keeps cached thread, reading history, position and collections while expiring freshness`() = runTest {
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-a")
        cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=first")
        val initial = session.sync()
        repository.prepareSession(initial, initial = true)
        accounts.identify(initial.fingerprint, 71L)

        repository.refreshThread(postId = 42L, page = 1)
        repository.markThreadRead(postId = 42L)
        positions.setReadingPosition(42L, ReadingPosition(page = 2, floor = "#15"))
        database.collectedPostMetaDao().upsert(
            listOf(CollectedPostMetaEntity(postId = 42L, title = "saved", updatedAtMillis = clock.nowMillis())),
        )
        assertTrue(repository.isThreadFresh(42L))

        cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=second")
        val renewed = session.sync()
        assertEquals(initial.fingerprint, renewed.fingerprint)
        assertTrue(renewed.hasNewClearanceSince(initial))

        val cleared = repository.prepareSession(renewed, initial = false)

        assertFalse(cleared)
        assertNotNull(repository.thread(42L).first())
        assertEquals(listOf(42L), repository.readHistory().first().map { it.postId })
        assertEquals(ReadingPosition(page = 2, floor = "#15"), positions.readingPosition(42L))
        assertEquals(1, database.collectedPostMetaDao().observeAll().first().size)
        assertEquals("uid:71", accounts.currentOwner())
        assertFalse("freshness should be withdrawn so the next read refreshes", repository.isThreadFresh(42L))
    }

    @Test
    fun `signed-out clearance renewal expires cached freshness without losing history`() = runTest {
        val initial = session.sync()
        repository.prepareSession(initial, initial = true)
        repository.refreshThread(postId = 42L, page = 1)
        assertTrue(repository.isThreadFresh(42L))

        cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=guest-pass")
        val renewed = session.sync()
        val cleared = repository.prepareSession(renewed, initial = false)

        assertFalse(cleared)
        assertNotNull(repository.thread(42L).first())
        assertFalse(repository.isThreadFresh(42L))
    }

    @Test
    fun `upgrading from legacy clearance-inclusive fingerprint preserves cache and reading history in place`() = runTest {
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-a")
        cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=legacy-pass")
        val upgraded = session.sync()
        val legacyFp = requireNotNull(upgraded.legacyFingerprint)
        assertTrue(legacyFp != upgraded.fingerprint)

        // Simulate a v22 database upgraded to v23 with fingerprintVersion = 0 and legacy fingerprint.
        database.cacheSessionDao().upsert(
            CacheSessionEntity(authenticated = true, fingerprint = legacyFp, fingerprintVersion = 0),
        )
        database.profileDao().replace(
            SelfProfileEntity(
                sessionFingerprint = legacyFp,
                uid = 71L,
                name = "reader",
                avatarUrl = "",
                rank = null,
                createdAt = null,
                chickenCount = null,
                starCount = null,
                streakDays = null,
                bio = null,
                readme = null,
                topicCount = null,
                commentCount = null,
                cachedAtMillis = clock.nowMillis(),
            ),
        )
        database.readingHistoryAccountDao().setActive(
            ReadingHistoryAccountEntity(ownerKey = "uid:71", authenticated = true, fingerprint = legacyFp),
        )
        repository.refreshThread(postId = 42L, page = 1)
        database.readMarkDao().upsert(
            io.github.nodyssey.data.local.ReadMarkEntity(
                postId = 42L,
                lastReadAtMillis = clock.nowMillis(),
                lastSeenCommentCount = 5,
                title = "legacy thread",
            ),
        )
        database.readingPositionDao().upsert(
            io.github.nodyssey.data.local.ReadingPositionEntity(
                postId = 42L,
                page = 3,
                floor = "#22",
                updatedAtMillis = clock.nowMillis(),
            ),
        )
        database.collectedPostMetaDao().upsert(
            listOf(CollectedPostMetaEntity(postId = 42L, title = "saved", updatedAtMillis = clock.nowMillis())),
        )

        val cleared = repository.prepareSession(upgraded, initial = true)

        assertFalse(cleared)
        assertNotNull(repository.thread(42L).first())
        assertEquals(listOf(42L), repository.readHistory().first().map { it.postId })
        assertEquals(ReadingPosition(page = 3, floor = "#22"), positions.readingPosition(42L))
        assertEquals(1, database.collectedPostMetaDao().observeAll().first().size)
        assertEquals("uid:71", accounts.currentOwner())
        assertEquals(upgraded.fingerprint, database.readingHistoryAccountDao().active()?.fingerprint)
        assertEquals(71L, database.profileDao().find(upgraded.fingerprint)?.uid)
        assertNull(database.profileDao().find(legacyFp))
        val cacheSession = database.cacheSessionDao().find()
        assertEquals(upgraded.fingerprint, cacheSession?.fingerprint)
        assertEquals(CacheSessionEntity.CURRENT_VERSION, cacheSession?.fingerprintVersion)
    }

    @Test
    fun `switching accounts clears authenticated post cache and switches history owner`() = runTest {
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-a")
        val accountA = session.sync()
        repository.prepareSession(accountA, initial = true)
        accounts.identify(accountA.fingerprint, 71L)
        repository.refreshThread(postId = 42L, page = 1)
        repository.markThreadRead(postId = 42L)
        database.collectedPostMetaDao().upsert(
            listOf(CollectedPostMetaEntity(postId = 42L, title = "a-collection", updatedAtMillis = clock.nowMillis())),
        )

        cookies.setCookie(NodeSeekSite.BASE_URL, "session=account-b")
        val accountB = session.sync()
        val cleared = repository.prepareSession(accountB, initial = false)

        assertTrue(cleared)
        assertNull(repository.thread(42L).first())
        assertTrue(database.collectedPostMetaDao().observeAll().first().isEmpty())
        assertTrue(repository.readHistory().first().isEmpty())
        assertEquals("session:${accountB.fingerprint}", accounts.currentOwner())
    }

    @Test
    fun `bare-domain session cannot claim ownership of a legacy primary-origin cache`() = runTest {
        cookies.setCookie(NodeSeekSite.BASE_URL, "session=primary")
        cookies.setCookie(NodeSeekSite.BASE_URL, "cf_clearance=pass")
        val primary = session.sync()
        val legacyFp = requireNotNull(primary.legacyFingerprint)

        database.cacheSessionDao().upsert(
            CacheSessionEntity(authenticated = true, fingerprint = legacyFp, fingerprintVersion = 0),
        )
        repository.refreshThread(postId = 42L, page = 1)

        cookies.removeAll()
        cookies.setCookie("https://nodeseek.com", "session=primary")
        cookies.setCookie("https://nodeseek.com", "cf_clearance=pass")
        val bare = session.sync()
        assertNull(bare.legacyFingerprint)

        val cleared = repository.prepareSession(bare, initial = true)

        assertTrue(cleared)
        assertNull(repository.thread(42L).first())
    }
}
