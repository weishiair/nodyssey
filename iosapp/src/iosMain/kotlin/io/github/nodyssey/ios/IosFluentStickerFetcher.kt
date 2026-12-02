package io.github.nodyssey.ios

import coil3.ImageLoader
import coil3.Uri
import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.request.CachePolicy
import coil3.request.Options
import io.github.nodyssey.core.NodeSeekSite
import io.github.plaza.core.net.AppleEchResponse
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okio.IOException
import okio.use

/** A null result asks Coil to try its next Uri fetcher with the original PNG request. */
internal class IosFluentStickerFetcher(
    private val scope: CoroutineScope,
    private val fetchMovie: suspend (String) -> AppleEchResponse?,
) : Fetcher.Factory<Uri> {
    private data class Request(val url: String, val disk: CachePolicy, val network: CachePolicy)

    private val mutex = Mutex()
    private val inFlight = mutableMapOf<Request, Deferred<ImageFetchResult?>>()
    private val unavailable = mutableSetOf<String>()

    override fun create(data: Uri, options: Options, imageLoader: ImageLoader): Fetcher? {
        val url = NodeSeekSite.fluentStickerAnimatedMovUrl(data.toString()) ?: return null
        val request = Request(url, options.diskCachePolicy, options.networkCachePolicy)
        return Fetcher { fetchShared(request, imageLoader.diskCache) }
    }

    private suspend fun fetchShared(request: Request, cache: DiskCache?): ImageFetchResult? {
        val work = mutex.withLock {
            if (request.url in unavailable) return null
            inFlight.getOrPut(request) {
                // The application owns the shared decode. One comment scrolling away must not
                // cancel the work another visible copy of the sticker is waiting for.
                scope.async(Dispatchers.Default) {
                    try {
                        load(request, cache)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        null
                    } finally {
                        withContext(NonCancellable) {
                            mutex.withLock { inFlight.remove(request) }
                        }
                    }
                }
            }
        }
        return work.await()
    }

    private suspend fun load(request: Request, cache: DiskCache?): ImageFetchResult? {
        val cached = if (request.disk.readEnabled) {
            cache?.openSnapshot(request.url)?.use { cache.fileSystem.read(it.data) { readByteArray() } }
        } else {
            null
        }
        val bytes = cached ?: run {
            if (!request.network.readEnabled) return null
            val response = fetchMovie(request.url) ?: return null
            if (response.code == 404) mutex.withLock { unavailable.add(request.url) }
            if (response.code != 200) return null
            response.body
        }

        if (bytes.isEmpty()) {
            if (cached != null && request.disk.writeEnabled) cache?.remove(request.url)
            return null
        }
        val image = decodeFluentSticker(bytes)
        if (image == null) {
            mutex.withLock { unavailable.add(request.url) }
            if (cached != null && request.disk.writeEnabled) cache?.remove(request.url)
            return null
        }
        if (cached == null && cache != null && request.disk.writeEnabled) {
            try {
                cache.openEditor(request.url)?.let { editor ->
                    try {
                        cache.fileSystem.write(editor.data) { write(bytes) }
                        editor.commit()
                    } catch (failure: Exception) {
                        editor.abort()
                        throw failure
                    }
                }
            } catch (_: IOException) {
                // The decoded image is usable even if the cache partition is full.
            }
        }
        val source = if (cached == null) DataSource.NETWORK else DataSource.DISK
        return ImageFetchResult(image, isSampled = false, dataSource = source)
    }
}
