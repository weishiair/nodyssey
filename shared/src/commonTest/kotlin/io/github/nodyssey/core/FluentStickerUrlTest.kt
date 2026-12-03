package io.github.nodyssey.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class FluentStickerUrlTest {
    @Test
    fun onlyNumericFluentPreviewsOnTheActiveSiteHaveMovies() {
        val previous = ActiveSite.current
        try {
            for (site in Site.entries) {
                ActiveSite.install(site)
                for (host in site.hosts) {
                    val origin = "http://$host:8080"
                    val sticker = "$origin/static/image/sticker"
                    assertEquals("$sticker/emoji/022.mov", NodeSeekSite.fluentStickerAnimatedMovUrl("$sticker/emoji/022.png?v=1"))
                    assertNull(NodeSeekSite.fluentStickerAnimatedMovUrl("$sticker/ac/01.png"))
                    assertNull(NodeSeekSite.fluentStickerAnimatedMovUrl("$sticker/emoji/x.png"))
                }
            }
            assertNull(NodeSeekSite.fluentStickerAnimatedMovUrl("https://outside.example/static/image/sticker/emoji/22.png"))
        } finally {
            ActiveSite.install(previous)
        }
    }
}
