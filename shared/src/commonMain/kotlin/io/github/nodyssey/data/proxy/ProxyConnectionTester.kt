package io.github.nodyssey.data.proxy

/** Tests the validated draft in isolation, without changing saved settings or the live route. */
interface ProxyConnectionTester {
    suspend fun test(config: ProxyConfig): Result<Unit>

    /**
     * What the failure [test] returned actually was, in the vocabulary below.
     *
     * On the tester rather than as an extension on `Throwable`, which is what it was until step D1:
     * the classification reads the exception *types* a particular client throws, and the screen that
     * shows the answer no longer has one.
     */
    fun classify(failure: Throwable): ProxyConnectionFailure
}

/** A connection-test failure reduced to distinctions that point at different network layers. */
data class ProxyConnectionFailure(
    val kind: Kind,
    /** The concrete cause stays visible so a screenshot is useful even for an unclassified failure. */
    val exceptionName: String,
) {
    enum class Kind {
        DNS,
        TIMEOUT,
        CONNECTION,
        SOCKS_AUTHENTICATION,
        TLS,
        OTHER,
    }
}
