package io.github.nodyssey.data.imagehost

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImageHostOriginTest {
    @Test
    fun `matches same origin across case, default port and path differences`() {
        assertTrue(sameImageHostOrigin("https://img.example.com", "https://IMG.example.com:443/api/v1"))
        assertTrue(sameImageHostOrigin("http://img.example.com:80/a", "http://img.example.com/b"))
    }

    @Test
    fun `rejects scheme, host, port or userinfo changes`() {
        assertFalse(sameImageHostOrigin("https://old.example.com", "https://new.example.com"))
        assertFalse(sameImageHostOrigin("https://old.example.com", "http://old.example.com"))
        assertFalse(sameImageHostOrigin("https://old.example.com", "https://old.example.com:8443"))
        assertFalse(sameImageHostOrigin("https://old.example.com", "https://user@old.example.com"))
        assertFalse(sameImageHostOrigin("https://user@old.example.com", "https://old.example.com"))
        assertFalse(sameImageHostOrigin("ftp://old.example.com", "ftp://old.example.com"))
        assertFalse(sameImageHostOrigin("not a url", "https://old.example.com"))
        assertTrue("https://old.example.com/upload%20path".hasImageHostOrigin())
        assertTrue("http://192.168.1.9:8080/upload".hasImageHostOrigin())
        assertTrue("http://localhost:8080/upload".hasImageHostOrigin())
        assertFalse("https://old.example.com/upload%".hasImageHostOrigin())
        assertFalse("https://user:pass@old.example.com/upload".hasImageHostOrigin())
        assertFalse("ftp://old.example.com/upload".hasImageHostOrigin())
        assertEquals(
            ConfigProblem.BAD_SITE_URL,
            ImageHostConfig(ImageHostProvider.CUSTOM, siteUrl = "https://user:pass@old.example.com/upload").problem(),
        )
    }
}
