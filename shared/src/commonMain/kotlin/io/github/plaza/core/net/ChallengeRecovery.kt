package io.github.plaza.core.net

import io.github.plaza.core.AppClock
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.random.Random

/**
 * Marks every attempt one read makes, so the failure record it leaves can be told from another
 * read's — even of the same address. Never sent: the diagnostics interceptor strips it before the
 * request leaves, and the web view is handed the request without it.
 */
const val REQUEST_ID_HEADER = "X-Nodyssey-Request-Id"

/**
 * A web view the reader never sees, opened on a refused address to let the browser do what only a
 * browser can: run Cloudflare's challenge, or the site's own check — which installs the site's
 * Service Worker, the "network manager" that signs every request a page of the site sends — and keep
 * what either leaves behind in the jar and the worker both stacks can reach.
 */
interface ChallengeSolver {
    /**
     * @param fetch when true, the web view also fetches [request] itself — its address and its headers,
     *   a computed `x-dynamic-sign` among them — from inside a page of the site, so the answer has
     *   passed through the site's worker; the native stack can never carry that.
     */
    suspend fun solve(request: HttpRequest, fetch: Boolean): ChallengeSolution
}

sealed interface ChallengeSolution {
    /** @property fetched the address fetched by the web view itself, when asked to. */
    data class Solved(val fetched: HttpResponse?) : ChallengeSolution

    /** The page loaded but never turned usable before the deadline — the reader's to finish in view. */
    data object NotSolved : ChallengeSolution

    /** The web view never reached the site at all: a poisoned DNS answer, a dead route. */
    data object Unreachable : ChallengeSolution
}

/** How far [ChallengeRecoveringTransport] got, for the network check's failure record. */
enum class RecoveryStep {
    SOLVED_NATIVE_RETRY,
    SOLVED_WEB_FETCH,
    SOLVED_STILL_BLOCKED,
    NOT_SOLVED,
    WEB_UNREACHABLE,
    SKIPPED_COOLDOWN,
}

/**
 * Turns a refused read into content without a tap whenever a browser could have.
 *
 * Cloudflare's challenge takes up to three steps, each only when the one before it left the wall
 * standing: the hidden web view loads the refused page; the request is sent again on the native
 * stack with whatever the web view left in the jar; and if that is *still* a wall, the web view
 * fetches the address itself and that answer is used — a native retry that comes back blocked never
 * beats a page the browser already read. The site's own check goes straight to the last step: what
 * it wants is the site's Service Worker signing the request, which no native retry can supply.
 *
 * Once the web view has had to fetch, reads go to it first for [PREFER_WEB_MILLIS], and always while
 * [webFirst] says so (设置's 网页兼容模式); a web view that cannot help hands the request back to
 * the native stack, so nothing here makes a read fail that would have succeeded.
 *
 * Reads only: a `GET` without a body. A refused write is not repeated by anything here. One recovery
 * at a time, and none for [COOLDOWN_MILLIS] after one failed: a feed that fans out into a dozen
 * requests must not open a dozen web views at a wall none of them can climb.
 */
class ChallengeRecoveringTransport(
    private val delegate: HttpTransport,
    private val solver: ChallengeSolver,
    config: SiteConfig,
    private val clock: AppClock,
    /** 安全检查时用内置网页代为加载 — off by default, the reader's to turn on; off, this is [delegate]. */
    private val enabled: () -> Boolean = { true },
    private val webFirst: () -> Boolean = { false },
    /** Handed the read as sent, its [REQUEST_ID_HEADER] included — what its failure record was keyed on. */
    private val report: (request: HttpRequest, step: RecoveryStep) -> Unit = { _, _ -> },
) : HttpTransport {
    private val detector = ChallengeDetector(config.markers)
    private val mutex = Mutex()
    private var lastFailure = Long.MIN_VALUE / 2
    private var lastSuccess = Long.MIN_VALUE / 2
    private var preferWebUntil = Long.MIN_VALUE / 2
    private var webDownUntil = Long.MIN_VALUE / 2

    override suspend fun execute(request: HttpRequest, onUploadProgress: UploadProgress?): HttpResponse {
        if (!enabled()) return delegate.execute(request, onUploadProgress)
        // One id for every attempt this read makes, so its failure record is the one a note lands on.
        // Random rather than counted: reads arrive on many threads at once, and a shared counter
        // would need a lock for a value nothing but the diagnostics ever reads.
        val tagged = request.copy(headers = request.headers + (REQUEST_ID_HEADER to Random.nextLong().toULong().toString(16)))
        val readOnly = request.method == "GET" && request.body == null
        if (readOnly && (webFirst() || clock.nowMillis() < preferWebUntil)) {
            // Under the lock and checked again inside it: a read queued behind one that just failed
            // must see the cooldown that failure set, not the open door it saw when it arrived.
            mutex.withLock { if (webAllowed(clock.nowMillis())) webFetch(request) else null }?.let { return it }
        }
        val first = delegate.execute(tagged, onUploadProgress)
        val wall = wallOf(first, request.url)
        if (!readOnly || wall == null) return first
        return mutex.withLock {
            val now = clock.nowMillis()
            // Another request may have cleared the wall while this one waited for the lock.
            if (now - lastSuccess < SHARED_MILLIS) {
                if (wall is SiteError.SecurityCheck && webAllowed(now)) webFetch(request)?.let { return@withLock it }
                val again = delegate.execute(tagged)
                if (wallOf(again, request.url) == null) return@withLock again
            }
            // [webAllowed], not the failure clock alone: a web-first read that just came back empty
            // set the web view's own sit-out, and the native fallback must not reopen it.
            if (!webAllowed(now)) {
                report(tagged, RecoveryStep.SKIPPED_COOLDOWN)
                return@withLock first
            }
            if (wall is SiteError.SecurityCheck) return@withLock recoverThroughWeb(request, tagged, first, first)
            when (solver.solve(request, fetch = false)) {
                is ChallengeSolution.Solved -> Unit
                ChallengeSolution.NotSolved -> return@withLock failed(tagged, RecoveryStep.NOT_SOLVED, first)
                ChallengeSolution.Unreachable -> return@withLock failed(tagged, RecoveryStep.WEB_UNREACHABLE, first)
            }
            lastSuccess = clock.nowMillis()
            val retried = delegate.execute(tagged)
            if (wallOf(retried, request.url) == null) {
                report(tagged, RecoveryStep.SOLVED_NATIVE_RETRY)
                return@withLock retried
            }
            recoverThroughWeb(request, tagged, first, retried)
        }
    }

    /** [request] goes to the web view untagged — the id never leaves the device; [tagged] is for the record. */
    private suspend fun recoverThroughWeb(request: HttpRequest, tagged: HttpRequest, first: HttpResponse, fallback: HttpResponse): HttpResponse {
        val solution = solver.solve(request, fetch = true)
        val fetched = (solution as? ChallengeSolution.Solved)?.fetched?.takeIf { usable(it, request.url) }
        return when {
            fetched != null -> {
                lastSuccess = clock.nowMillis()
                preferWebUntil = clock.nowMillis() + PREFER_WEB_MILLIS
                report(tagged, RecoveryStep.SOLVED_WEB_FETCH)
                fetched
            }

            // Nothing usable came back: as much a failure as a page that never cleared, and the
            // cooldown is what keeps the next read from loading the hidden page all over again.
            solution is ChallengeSolution.Solved -> {
                lastFailure = clock.nowMillis()
                report(tagged, RecoveryStep.SOLVED_STILL_BLOCKED)
                fallback
            }

            solution == ChallengeSolution.Unreachable -> failed(tagged, RecoveryStep.WEB_UNREACHABLE, first)

            else -> failed(tagged, RecoveryStep.NOT_SOLVED, first)
        }
    }

    /**
     * The web-first read. Null sends the read on to the native stack; a web view that could not load
     * the site, or brought back nothing usable, sits out [WEB_DOWN_MILLIS].
     */
    private suspend fun webFetch(request: HttpRequest): HttpResponse? {
        val fetched = (solver.solve(request, fetch = true) as? ChallengeSolution.Solved)?.fetched?.takeIf { usable(it, request.url) }
        if (fetched == null) webDownUntil = clock.nowMillis() + WEB_DOWN_MILLIS
        return fetched
    }

    /** Every way into the web view waits out the same cooldown a failed recovery set, and its own. */
    private fun webAllowed(now: Long): Boolean = now >= webDownUntil && now - lastFailure >= COOLDOWN_MILLIS

    /** No wall and no server error: a 5xx the page fetched is the native stack's to try, not an answer. */
    private fun usable(response: HttpResponse, url: String): Boolean = response.code < 500 && wallOf(response, url) == null

    private fun failed(tagged: HttpRequest, step: RecoveryStep, first: HttpResponse): HttpResponse {
        lastFailure = clock.nowMillis()
        report(tagged, step)
        return first
    }

    private fun wallOf(response: HttpResponse, url: String): SiteError? =
        when (val error = detector.detect(response.body, response.code, response.headers, url)) {
            is SiteError.Cloudflare, is SiteError.SecurityCheck -> error
            else -> null
        }

    private companion object {
        const val COOLDOWN_MILLIS = 60_000L
        const val SHARED_MILLIS = 30_000L
        const val PREFER_WEB_MILLIS = 5 * 60_000L
        const val WEB_DOWN_MILLIS = 60_000L
    }
}
