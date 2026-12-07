package io.github.plaza.core.net

import io.github.nodyssey.core.NodeSeekSite
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class ChallengeRecoveringTransportTest {
    private val url = "https://www.nodeseek.com/post-1-1"
    private val wall = HttpResponse(403, url, mapOf("cf-mitigated" to "challenge"), "<html>Just a moment...</html>")
    private val page = HttpResponse(200, url, emptyMap(), "<html><div id=\"nsk-body\">ok</div></html>")

    private class Scripted(vararg answers: HttpResponse) : HttpTransport {
        val queue = ArrayDeque(answers.toList())
        var calls = 0
        override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
            calls++
            return queue.removeFirst()
        }
    }

    private val check = HttpResponse(403, url, mapOf("server" to "cloudflare", "server-timing" to "cfEdge;dur=372,cfOrigin;dur=0"), "<!DOCTYPE html><html><body><div id=\"app\"></div></body></html>")

    private class Solver(
        private val solves: Boolean,
        private val fetched: HttpResponse? = null,
        private val unreachable: Boolean = false,
    ) : ChallengeSolver {
        val asked = mutableListOf<Boolean>()
        val requests = mutableListOf<HttpRequest>()
        override suspend fun solve(request: HttpRequest, fetch: Boolean): ChallengeSolution {
            asked += fetch
            requests += request
            return when {
                unreachable -> ChallengeSolution.Unreachable
                solves -> ChallengeSolution.Solved(if (fetch) fetched else null)
                else -> ChallengeSolution.NotSolved
            }
        }
    }

    private var now = 1_000_000L

    private fun transport(
        delegate: HttpTransport,
        solver: ChallengeSolver,
        steps: MutableList<RecoveryStep>,
        webFirst: () -> Boolean = { false },
        enabled: () -> Boolean = { true },
    ) = ChallengeRecoveringTransport(delegate, solver, NodeSeekSite.CONFIG, { now }, enabled, webFirst) { _, step -> steps += step }

    @Test
    fun `a native retry after the web view clears the wall is used`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val result = transport(Scripted(wall, page), Solver(true), steps).execute(HttpRequest(url))
        assertEquals(200, result.code)
        assertEquals(listOf(RecoveryStep.SOLVED_NATIVE_RETRY), steps)
    }

    @Test
    fun `a native retry that is still walled loses to the web view's own fetch`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val solver = Solver(true, fetched = page)
        val result = transport(Scripted(wall, wall), solver, steps).execute(HttpRequest(url))
        assertEquals(page, result)
        assertEquals(listOf(false, true), solver.asked)
        assertEquals(listOf(RecoveryStep.SOLVED_WEB_FETCH), steps)
    }

    @Test
    fun `an unsolved wall is returned as it came and cools the next one down`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val delegate = Scripted(wall, wall)
        val subject = transport(delegate, Solver(false), steps)
        assertEquals(wall, subject.execute(HttpRequest(url)))
        assertEquals(wall, subject.execute(HttpRequest(url)))
        assertEquals(listOf(RecoveryStep.NOT_SOLVED, RecoveryStep.SKIPPED_COOLDOWN), steps)
    }

    @Test
    fun `writes are never repeated`() = runTest {
        val delegate = Scripted(wall)
        val solver = Solver(true, page)
        val result = transport(delegate, solver, mutableListOf()).execute(HttpRequest(url, "POST", body = HttpBody.Empty))
        assertEquals(wall, result)
        assertEquals(1, delegate.calls)
        assertEquals(emptyList(), solver.asked)
    }

    @Test
    fun `the site's check goes straight to the web view's fetch and later reads go there first`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val delegate = Scripted(check)
        val solver = Solver(true, fetched = page)
        val subject = transport(delegate, solver, steps)
        assertEquals(page, subject.execute(HttpRequest(url)))
        assertEquals(page, subject.execute(HttpRequest(url)))
        assertEquals(1, delegate.calls)
        assertEquals(listOf(true, true), solver.asked)
        assertEquals(listOf(RecoveryStep.SOLVED_WEB_FETCH), steps)
    }

    @Test
    fun `the web-first window closes and reads go native again`() = runTest {
        val delegate = Scripted(check, page)
        val solver = Solver(true, fetched = page)
        val subject = transport(delegate, solver, mutableListOf())
        subject.execute(HttpRequest(url))
        now += 6 * 60_000L
        assertEquals(page, subject.execute(HttpRequest(url)))
        assertEquals(listOf(true), solver.asked)
        assertEquals(2, delegate.calls)
    }

    @Test
    fun `compatibility mode reads through the web view and falls back to native when it cannot`() = runTest {
        val delegate = Scripted(page)
        val solver = Solver(false)
        assertEquals(page, transport(delegate, solver, mutableListOf(), webFirst = { true }).execute(HttpRequest(url)))
        assertEquals(listOf(true), solver.asked)
        assertEquals(1, delegate.calls)
    }

    @Test
    fun `a web view that cannot reach the site is reported as such`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val result = transport(Scripted(check), Solver(false, unreachable = true), steps).execute(HttpRequest(url))
        assertEquals(check, result)
        assertEquals(listOf(RecoveryStep.WEB_UNREACHABLE), steps)
    }

    @Test
    fun `compatibility mode stops waiting on a web view that cannot load the site`() = runTest {
        val delegate = Scripted(page, page)
        val solver = Solver(false, unreachable = true)
        val subject = transport(delegate, solver, mutableListOf(), webFirst = { true })
        assertEquals(page, subject.execute(HttpRequest(url)))
        assertEquals(page, subject.execute(HttpRequest(url)))
        assertEquals(listOf(true), solver.asked)
    }

    @Test
    fun `with the switch off nothing reaches the web view`() = runTest {
        val solver = Solver(true, fetched = page)
        val subject = transport(Scripted(wall), solver, mutableListOf(), webFirst = { true }, enabled = { false })
        assertEquals(wall, subject.execute(HttpRequest(url)))
        assertEquals(emptyList(), solver.asked)
    }

    @Test
    fun `the web view receives the whole request including its headers`() = runTest {
        val solver = Solver(true, fetched = page)
        val request = HttpRequest(url, headers = mapOf("x-dynamic-sign" to "s", "X-Requested-With" to "XMLHttpRequest"))
        transport(Scripted(page), solver, mutableListOf(), webFirst = { true }).execute(request)
        assertEquals(request, solver.requests.single())
    }

    @Test
    fun `a server error from the web view falls back to the native read`() = runTest {
        val broken = HttpResponse(502, url, emptyMap(), "<html>bad gateway</html>")
        val subject = transport(Scripted(page), Solver(true, fetched = broken), mutableListOf(), webFirst = { true })
        assertEquals(page, subject.execute(HttpRequest(url)))
    }

    @Test
    fun `a recovery that brings nothing usable back cools down`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val solver = Solver(true, fetched = check)
        val subject = transport(Scripted(check, check), solver, steps)
        subject.execute(HttpRequest(url))
        subject.execute(HttpRequest(url))
        assertEquals(listOf(RecoveryStep.SOLVED_STILL_BLOCKED, RecoveryStep.SKIPPED_COOLDOWN), steps)
        assertEquals(listOf(true), solver.asked)
    }

    @Test
    fun `a web-first read waits out the cooldown a failed recovery set`() = runTest {
        val solver = Solver(false)
        var webFirst = false
        val subject = transport(Scripted(wall, wall), solver, mutableListOf(), webFirst = { webFirst })
        subject.execute(HttpRequest(url))
        webFirst = true
        subject.execute(HttpRequest(url))
        assertEquals(listOf(false), solver.asked)
    }

    @Test
    fun `the native fallback after an empty web-first read does not reopen the web view`() = runTest {
        val steps = mutableListOf<RecoveryStep>()
        val solver = Solver(true, fetched = check)
        val subject = transport(Scripted(check), solver, steps, webFirst = { true })
        assertEquals(check, subject.execute(HttpRequest(url)))
        assertEquals(listOf(true), solver.asked)
        assertEquals(listOf(RecoveryStep.SKIPPED_COOLDOWN), steps)
    }

    @Test
    fun `a queued web-first read checks the cooldown again before it starts`() = runTest {
        val release = CompletableDeferred<Unit>()
        var asked = 0
        val solver = object : ChallengeSolver {
            override suspend fun solve(request: HttpRequest, fetch: Boolean): ChallengeSolution {
                asked++
                release.await()
                return ChallengeSolution.Unreachable
            }
        }
        val subject = transport(Scripted(page, page), solver, mutableListOf(), webFirst = { true })
        val first = async { subject.execute(HttpRequest(url)) }
        val second = async { subject.execute(HttpRequest(url)) }
        runCurrent()
        release.complete(Unit)
        assertEquals(page, first.await())
        assertEquals(page, second.await())
        assertEquals(1, asked)
    }
}
