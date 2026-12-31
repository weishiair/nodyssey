package io.github.nodyssey.data

import io.github.nodyssey.core.NodeSeekSite
import io.github.nodyssey.core.html.Fixtures
import io.github.nodyssey.core.net.JsonSource
import io.github.nodyssey.core.net.NodeSeekJsonClient
import io.github.nodyssey.data.local.NodeSeekDatabase
import io.github.plaza.core.AppClock
import io.github.plaza.core.AppDispatchers
import io.github.plaza.core.net.HtmlSource
import io.github.plaza.core.net.RecordingTransport
import io.github.plaza.core.net.SiteError
import io.github.plaza.core.net.SiteException
import io.github.plaza.core.net.SiteHtmlClient
import io.github.plaza.core.net.httpResponse
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ProfileRepositoryTest {
    private lateinit var database: NodeSeekDatabase

    @Before
    fun setUp() {
        database = inMemoryDatabase()
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `loads the current user and refreshes values from the account endpoint`() =
        runTest {
            val jsonSource =
                FakeProfileJsonSource(
                    response =
                    """
                    {"data":{"member_id":31037,"member_name":"缭雾","rank":2,
                    "coin":305,"stardust":7,"created_at":"2025-04-27T14:29:22.000Z"}}
                    """.trimIndent(),
                )
            val repository =
                NetworkProfileRepository(
                    htmlSource = FakeProfileHtmlSource(Fixtures.load("page-1.html")),
                    jsonSource = jsonSource,
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )

            val profile = repository.profile()

            assertEquals(31037L, profile.uid)
            assertEquals("缭雾", profile.name)
            assertEquals(2, profile.rank)
            assertEquals(305, profile.chickenCount)
            assertEquals(7, profile.starCount)
            assertEquals("https://www.nodeseek.com/avatar/31037.png", profile.avatarUrl)
            assertEquals(NodeSeekJsonClient.accountInfoPath(31037), jsonSource.requestedPath)
        }

    @Test
    fun `keeps bootstrap values when the account endpoint is temporarily unavailable`() =
        runTest {
            val repository =
                NetworkProfileRepository(
                    htmlSource = FakeProfileHtmlSource(Fixtures.load("page-1.html")),
                    jsonSource =
                    FakeProfileJsonSource(
                        error = SiteException(SiteError.Http(500)),
                    ),
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )

            val profile = repository.profile()

            assertEquals(31037L, profile.uid)
            assertEquals("缭雾", profile.name)
            assertEquals(1, profile.rank)
            assertEquals(292, profile.chickenCount)
            assertEquals(2, profile.starCount)
        }

    @Test
    fun `a permission error in a feed title does not hide the signed in profile`() =
        runTest {
            val repository = NetworkProfileRepository(
                htmlSource = SiteHtmlClient(
                    transport = RecordingTransport(
                        httpResponse(
                            body = Fixtures.load("feed-permission-discussion.html"),
                            // The answer has to come from the site. A page from anywhere else is
                            // classified as the site refusing to serve one — see `SiteHtmlClient`,
                            // where the anonymous `/search` 302 is what taught it to look.
                            url = NodeSeekSite.BASE_URL + "/",
                        ),
                    ),
                    dispatchers = AppDispatchers(io = Dispatchers.Unconfined, default = Dispatchers.Unconfined),
                    config = NodeSeekSite.CONFIG,
                ),
                jsonSource = FakeProfileJsonSource(error = SiteException(SiteError.Http(500))),
                profileDao = database.profileDao(),
                currentSessionFingerprint = { 7 },
                isSignedIn = { true },
                clock = AppClock { 0L },
            )

            val profile = repository.profile(refresh = true)

            assertEquals(42L, profile.uid)
            assertEquals("Example", profile.name)
            assertEquals(42L, repository.observeProfile(7).first()?.uid)
        }

    /** The profile-area screens each ask on entry; a minute-long cache keeps that to one fetch. */
    @Test
    fun `serves repeat profile calls from the cache until refreshed`() =
        runTest {
            val htmlSource = FakeProfileHtmlSource(Fixtures.load("page-1.html"))
            val repository =
                NetworkProfileRepository(
                    htmlSource = htmlSource,
                    jsonSource = FakeProfileJsonSource(error = SiteException(SiteError.Http(500))),
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )

            repository.profile()
            repository.profile()
            assertEquals(1, htmlSource.callCount)

            repository.profile(refresh = true)
            assertEquals(2, htmlSource.callCount)
        }

    @Test
    fun `restores the signed in profile from Room without a network request`() =
        runTest {
            val firstSource = FakeProfileHtmlSource(Fixtures.load("page-1.html"))
            val firstRepository =
                NetworkProfileRepository(
                    htmlSource = firstSource,
                    jsonSource = FakeProfileJsonSource(error = SiteException(SiteError.Http(500))),
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )
            firstRepository.refreshProfile(sessionFingerprint = 7)

            val restoredSource = FakeProfileHtmlSource("")
            val restoredRepository =
                NetworkProfileRepository(
                    htmlSource = restoredSource,
                    jsonSource = FakeProfileJsonSource(error = AssertionError("must not run")),
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )

            val restored = restoredRepository.observeProfile(sessionFingerprint = 7).first()

            assertEquals("缭雾", restored?.name)
            assertEquals(0, restoredSource.callCount)
        }

    @Test
    fun `does not expose a profile to a different session fingerprint`() =
        runTest {
            val repository =
                NetworkProfileRepository(
                    htmlSource = FakeProfileHtmlSource(Fixtures.load("page-1.html")),
                    jsonSource = FakeProfileJsonSource(error = SiteException(SiteError.Http(500))),
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )
            repository.refreshProfile(sessionFingerprint = 7)

            assertNull(repository.observeProfile(sessionFingerprint = 8).first())

            repository.clearCachedProfile()
            assertNull(repository.observeProfile(sessionFingerprint = 7).first())
        }

    /** Without the flag the endpoint omits `readme`, and every space page fell back to the empty state. */
    @Test
    fun `asks the account endpoint to include another user's readme`() =
        runTest {
            val jsonSource =
                FakeProfileJsonSource(
                    response = """{"data":{"member_id":42,"member_name":"某人","readme":"# 你好"}}""",
                )
            val repository =
                NetworkProfileRepository(
                    htmlSource = FakeProfileHtmlSource(""),
                    jsonSource = jsonSource,
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                )

            val profile = repository.profile(uid = 42)

            assertEquals("# 你好", profile.readme)
            assertEquals("/api/account/getInfo/42?readme=1", jsonSource.requestedPath)
        }

    @Test
    fun `public account roles retain display labels and discard invisible or duplicate entries`() =
        runTest {
            val repository = NetworkProfileRepository(
                htmlSource = FakeProfileHtmlSource(""),
                jsonSource = FakeProfileJsonSource(response = Fixtures.load("synthetic-profile-roles.json")),
                profileDao = database.profileDao(),
                currentSessionFingerprint = { 7 },
                isSignedIn = { true },
                clock = AppClock { 0L },
            )

            val profile = repository.profile(uid = 42)

            assertEquals(listOf("Dev", "临时禁言"), profile.badges)
        }

    /**
     * The two ways the front page comes back naming nobody, which used to be one.
     *
     * A reader with no session needs the sign-in wall. A reader who is *holding* one has already done
     * that — reporting this to them as 需要登录 returned them to the screen they had just come from,
     * which is what a successful sign-in looked like when the request behind this went out anonymous.
     */
    @Test
    fun `an anonymous page with no session asks the reader to sign in`() =
        runTest {
            val error = anonymousPageError(signedIn = false)

            assertEquals(SiteError.LoginRequired, error)
        }

    @Test
    fun `an anonymous page while holding a session is a session the site did not honour`() =
        runTest {
            val error = anonymousPageError(signedIn = true)

            assertEquals(SiteError.SessionUnrecognised, error)
        }

    /**
     * The shape a stale cookie or a transient anonymous answer produces: a valid bootstrap with no
     * user object.
     *
     * It arrives as Unparsable from the profile parser, but the page is the site's guest front
     * page, so it maps through the same signed-in/signed-out split rather than the redesign card.
     */
    @Test
    fun `a guest bootstrap page classifies by whether a session is held instead of the redesign card`() =
        runTest {
            assertEquals(SiteError.SessionUnrecognised, pageError(page = GUEST_PAGE, signedIn = true))
            assertEquals(SiteError.LoginRequired, pageError(page = GUEST_PAGE, signedIn = false))
        }

    @Test
    fun `verifySignedInProfile does not mutate cached rows, selfUid, selfIsAdmin, or account ownership`() =
        runTest {
            val identified = mutableListOf<Pair<Int, Long>>()
            var html = Fixtures.load("page-1.html")
            val repository =
                NetworkProfileRepository(
                    htmlSource = object : HtmlSource {
                        override suspend fun getHtml(path: String): String = html
                        override suspend fun resolveRedirect(path: String): String? = null
                    },
                    jsonSource = FakeProfileJsonSource(error = SiteException(SiteError.Http(500))),
                    profileDao = database.profileDao(),
                    currentSessionFingerprint = { 7 },
                    isSignedIn = { true },
                    clock = AppClock { 0L },
                    onAccountIdentified = { fp, uid -> identified += fp to uid },
                )

            repository.refreshProfile(sessionFingerprint = 7)
            assertEquals(31037L, repository.selfUid.value)
            assertEquals(false, repository.selfIsAdmin)
            assertEquals(listOf(7 to 31037L), identified)

            // Candidate cookies belong to a different account with admin role.
            val otherBootstrap =
                """{"user":{"member_id":99999,"member_name":"其他账号","roles":[{"name":"admin"}]}}"""
            html =
                """<html><body><script id="temp-script">${kotlin.io.encoding.Base64.encode(otherBootstrap.encodeToByteArray())}</script></body></html>"""

            val candidate = repository.verifySignedInProfile()

            assertEquals(99999L, candidate.uid)
            assertEquals("其他账号", candidate.name)
            assertEquals(listOf(7 to 31037L), identified)
            assertEquals(31037L, repository.selfUid.value)
            assertEquals(false, repository.selfIsAdmin)
            assertEquals(31037L, repository.observeProfile(7).first()?.uid)
        }

    @Test
    fun `a login refusal from the HTML layer while holding a session reports an unrecognised session`() =
        runTest {
            assertEquals(SiteError.SessionUnrecognised, htmlFailureError(SiteError.LoginRequired, signedIn = true))
            assertEquals(SiteError.LoginRequired, htmlFailureError(SiteError.LoginRequired, signedIn = false))
        }

    private suspend fun anonymousPageError(signedIn: Boolean): SiteError =
        pageError(ANONYMOUS_PAGE, signedIn)

    private suspend fun pageError(
        page: String,
        signedIn: Boolean,
    ): SiteError {
        val repository =
            NetworkProfileRepository(
                // Parses, and names no account — the signed-out front page, which is also what a
                // request that went out without the cookie is answered with.
                htmlSource = FakeProfileHtmlSource(page),
                jsonSource = FakeProfileJsonSource(response = "{}"),
                profileDao = database.profileDao(),
                currentSessionFingerprint = { 7 },
                isSignedIn = { signedIn },
                clock = AppClock { 0L },
            )
        return runCatching { repository.profile() }
            .exceptionOrNull()
            .let { it as SiteException }
            .error
    }

    private suspend fun htmlFailureError(
        error: SiteError,
        signedIn: Boolean,
    ): SiteError {
        val repository =
            NetworkProfileRepository(
                htmlSource = FakeProfileHtmlSource(response = "", error = SiteException(error)),
                jsonSource = FakeProfileJsonSource(response = "{}"),
                profileDao = database.profileDao(),
                currentSessionFingerprint = { 7 },
                isSignedIn = { signedIn },
                clock = AppClock { 0L },
            )
        return runCatching { repository.profile() }
            .exceptionOrNull()
            .let { it as SiteException }
            .error
    }

    private companion object {
        /** A front page whose bootstrap blob parses and carries no `uid`. */
        const val ANONYMOUS_PAGE =
            """<html><body><script>window.__config__ = {"user":{}}</script></body></html>"""

        /** `{"user":null}` — the guest front page's bootstrap, which is valid but names nobody. */
        const val GUEST_PAGE =
            """<html><body><script id="temp-script">eyJ1c2VyIjpudWxsfQ==</script></body></html>"""
    }
}

private class FakeProfileHtmlSource(
    private val response: String,
    private val error: Throwable? = null,
) : HtmlSource {
    var callCount = 0
        private set

    override suspend fun getHtml(path: String): String {
        callCount++
        error?.let { throw it }
        return response
    }

    override suspend fun resolveRedirect(path: String): String? = null
}

private class FakeProfileJsonSource(
    private val response: String? = null,
    private val error: Throwable? = null,
) : JsonSource {
    var requestedPath: String? = null
        private set

    override suspend fun getJson(path: String, referer: String): String {
        requestedPath = path
        error?.let { throw it }
        return requireNotNull(response)
    }
}
