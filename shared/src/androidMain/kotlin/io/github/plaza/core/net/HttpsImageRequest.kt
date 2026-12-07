package io.github.plaza.core.net

import okhttp3.Request

/** Like a browser on an HTTPS page, upgrade embedded images before Android rejects cleartext. */
fun Request.withHttpsImageUrl(): Request {
    if (url.isHttps) return this
    return newBuilder().url(url.newBuilder().scheme("https").build()).build()
}
