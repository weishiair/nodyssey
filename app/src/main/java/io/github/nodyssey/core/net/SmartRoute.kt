package io.github.nodyssey.core.net

import android.content.SharedPreferences
import androidx.core.content.edit
import io.github.nodyssey.core.Site
import io.github.nodyssey.data.dns.isIpLiteral
import io.github.plaza.core.AppClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.merge
import okhttp3.Call
import okhttp3.Connection
import okhttp3.Dns
import okhttp3.EventListener
import okhttp3.HttpUrl.Companion.toHttpUrl
import okio.ByteString
import okio.ByteString.Companion.decodeBase64
import java.io.IOException
import java.net.InetAddress
import java.net.Proxy
import java.net.UnknownHostException
import java.util.concurrent.atomic.AtomicBoolean

/** Race DNS, not HTTP requests. OkHttp's fast fallback connects the candidates and reports the winner. */
internal class SmartRoute(
    private val scope: CoroutineScope,
    private val preferences: SharedPreferences,
    private val clock: AppClock,
    private val network: () -> Long?,
    private val resolver: (DohResolverSpec) -> Dns?,
) : EventListener.Factory {
    class Selection(val records: List<Dns.Record>, val source: String, val cached: Boolean)

    class MissingEchConfig : UnknownHostException("No matching ECH records for $HOST")

    private data class Answer(
        val addresses: List<InetAddress>,
        val ech: ByteString,
        val timestamp: Long,
        val source: String,
    ) {
        fun records() = addresses.map { Dns.Record.IpAddress(HOST, it) } + Dns.Record.ServiceMetadata(HOST, echConfigList = ech)
    }

    private class Flight(val result: Deferred<Result<Answer>>) {
        var readers = 0
    }

    private var key: String? = null
    private var answer: Answer? = null
    private var flight: Flight? = null
    private var rejected: String? = null

    @Synchronized
    fun reset() {
        key = null
        rejected = null
        answer = null
        flight?.result?.cancel()
        flight = null
    }

    suspend fun resolve(specs: List<DohResolverSpec>): Selection {
        val pending = synchronized(this) {
            val handle = network()
            val context = "$handle:${specs.first().includeIPv6}:${specs.first().url}"
            if (key != context) {
                reset()
                key = context
                if (handle != null) answer = restore(context)
            }
            val cached = answer
            if (cached != null && clock.nowMillis() - cached.timestamp in 0 until MAX_AGE) {
                return Selection(cached.records(), cached.source, cached = true)
            }
            answer = null
            val previousFailure = rejected
            val query = flight ?: Flight(scope.async { race(specs, previousFailure) }).also { flight = it }
            query.readers++
            query
        }
        try {
            val result = pending.result.await().getOrThrow()
            synchronized(this) {
                if (flight === pending) {
                    rejected = null
                    answer = result
                    flight = null
                }
            }
            return Selection(result.records(), result.source, cached = false)
        } finally {
            synchronized(this) {
                pending.readers--
                if (pending.readers == 0 && flight === pending) {
                    pending.result.cancel()
                    flight = null
                }
            }
        }
    }

    private suspend fun race(specs: List<DohResolverSpec>, previousFailure: String?): Result<Answer> {
        val sawAddresses = AtomicBoolean()
        val winner = specs.map { spec ->
            flow {
                // Give the other source a head start if the faster one just returned an unusable route.
                if (spec.url == previousFailure) delay(250)
                // A new resolver per race prevents the previous network's DNS cache restoring a rejected key.
                val dns = resolver(spec) ?: return@flow
                val records = try {
                    dns.newCall(Dns.Request(HOST)).awaitRecords()
                } catch (_: IOException) {
                    return@flow
                }
                sawAddresses.set(true)
                val service = records.filterIsInstance<Dns.Record.ServiceMetadata>()
                    .firstOrNull { it.port == 443 && (it.echConfigList?.size ?: 0) > 0 } ?: return@flow
                val addresses = records.filterIsInstance<Dns.Record.IpAddress>()
                    .filter { it.hostname == service.hostname }.map { it.address }.distinct()
                if (addresses.isEmpty()) return@flow
                // Keep both families in the shortlist even if all A records arrived before AAAA.
                val families = addresses.distinctBy { it.javaClass }
                val candidates = (families + (addresses - families.toSet())).take(3)
                emit(Answer(candidates, requireNotNull(service.echConfigList), clock.nowMillis(), spec.url))
            }
        }.merge().firstOrNull()
        if (winner != null) return Result.success(winner)
        if (sawAddresses.get()) return Result.failure(MissingEchConfig())
        return Result.failure(UnknownHostException("No matching IP and ECH records for $HOST"))
    }

    override fun create(call: Call): EventListener {
        val url = call.request().url
        if (url.host != HOST || !url.isHttps || url.port != 443) return EventListener.NONE
        return object : EventListener() {
            private var candidate: Answer? = null

            override fun dnsEnd(call: Call, domainName: String, inetAddressList: List<InetAddress>) {
                candidate = synchronized(this@SmartRoute) {
                    answer?.takeIf { domainName == HOST && it.addresses == inetAddressList }
                }
            }

            override fun connectionAcquired(call: Call, connection: Connection) {
                val route = connection.route()
                val selected = candidate ?: return
                if (route.proxy.type() != Proxy.Type.DIRECT || route.address.url.host != HOST || route.echConfigList != selected.ech) return
                connected(selected, route.socketAddress.address)
            }

            // connectFailed also fires for losers in a successful race. Only discard a failed call's own generation.
            override fun callFailed(call: Call, ioe: IOException) {
                if (!call.isCanceled()) candidate?.let(::failed)
            }
        }
    }

    @Synchronized
    private fun connected(selected: Answer, address: InetAddress) {
        if (answer !== selected || address !in selected.addresses) return
        val ordered = listOf(address) + (selected.addresses - address)
        answer = selected.copy(addresses = ordered)
        preferences.edit {
            putString("key", key)
            putString("source", selected.source)
            putLong("timestamp", selected.timestamp)
            putString("ips", ordered.joinToString(",") { requireNotNull(it.hostAddress) })
            putString("ech", selected.ech.base64())
        }
    }

    @Synchronized
    private fun failed(selected: Answer) {
        if (answer !== selected) return
        rejected = selected.source
        answer = null
        preferences.edit { clear() }
    }

    private fun restore(context: String): Answer? {
        if (preferences.getString("key", null) != context) return null
        val addresses = preferences.getString("ips", null)?.split(',') ?: return null
        if (!addresses.all(::isIpLiteral)) return null
        val ech = preferences.getString("ech", null)?.decodeBase64()?.takeIf { it.size > 0 } ?: return null
        val source = preferences.getString("source", null) ?: return null
        return Answer(addresses.map(InetAddress::getByName), ech, preferences.getLong("timestamp", 0), source)
    }

    companion object {
        val HOST = Site.NODESEEK.origin.toHttpUrl().host
        private const val MAX_AGE = 30 * 60_000L
    }
}
