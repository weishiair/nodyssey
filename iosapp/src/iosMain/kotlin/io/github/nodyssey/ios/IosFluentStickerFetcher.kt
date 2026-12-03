package io.github.nodyssey.ios

import coil3.decode.DataSource
import coil3.disk.DiskCache
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.intercept.Interceptor
import coil3.request.CachePolicy
import coil3.request.ImageResult
import coil3.request.SuccessResult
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

internal class IosFluentStickerFetcher(
    private val scope: CoroutineScope,
    private val fetchMovie: suspend (String) -> AppleEchResponse?,
) : Interceptor {
    private data class Movie(val url: String) {
        val cacheKey = "fluent-sticker:$url"
    }

    private data class Request(val movie: Movie, val disk: CachePolicy, val network: CachePolicy)

    private val mutex = Mutex()
    private val inFlight = mutableMapOf<Request, Deferred<ImageFetchResult?>>()
    private val fetcher = Fetcher.Factory<Movie> { movie, options, imageLoader ->
        val request = Request(movie, options.diskCachePolicy, options.networkCachePolicy)
        Fetcher { fetchShared(request, imageLoader.diskCache) ?: throw IOException("Fluent sticker movie unavailable") }
    }

    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val url = NodeSeekSite.fluentStickerAnimatedMovUrl(chain.request.data.toString()) ?: return chain.proceed()
        val movie = Movie(url)
        // Coil checks memory before fetching. A cached PNG must not hide the movie when Wi-Fi returns.
        val movieRequest =
            chain.request.newBuilder()
                .data(movie)
                .memoryCacheKey(movie.cacheKey)
                .fetcherFactory(fetcher)
                .build()
        val result = chain.withRequest(movieRequest).proceed()
        if (result is SuccessResult) return result.copy(request = chain.request)
        return chain.proceed()
    }

    private suspend fun fetchShared(request: Request, cache: DiskCache?): ImageFetchResult? {
        val work = mutex.withLock {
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
        val cacheKey = request.movie.cacheKey
        if (cache != null && request.disk.readEnabled) {
            val cachedImage = try {
                cache.openSnapshot(cacheKey)?.use { cache.fileSystem.read(it.data) { readByteArray() } }
                    ?.let { decodeFluentSticker(it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
            if (cachedImage != null) return ImageFetchResult(cachedImage, isSampled = false, dataSource = DataSource.DISK)
        }
        if (!request.network.readEnabled) return null
        val response = fetchMovie(request.movie.url) ?: return null
        if (response.code != 200) return null
        val image = decodeFluentSticker(response.body) ?: return null
        if (cache != null && request.disk.writeEnabled) {
            try {
                cache.openEditor(cacheKey)?.let { editor ->
                    try {
                        cache.fileSystem.write(editor.data) { write(response.body) }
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
        return ImageFetchResult(image, isSampled = false, dataSource = DataSource.NETWORK)
    }
}
