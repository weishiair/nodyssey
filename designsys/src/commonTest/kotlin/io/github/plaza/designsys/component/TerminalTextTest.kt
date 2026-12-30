package io.github.plaza.designsys.component

import io.github.plaza.core.ansi.AnsiDecoder
import kotlin.test.Test
import kotlin.test.assertEquals

class TerminalTextTest {
    @Test
    fun `resetting SGR before same background padding keeps one fill without absorbing the next value`() {
        val decoded = AnsiDecoder.decode("\u001B[1;47;30m利用率5%\u001B[0m\u001B[47m   \u001B[31m42\u001B[0m")

        val result = buildTerminalAnnotatedString(decoded.text, decoded.spans)

        assertEquals(decoded.text, result.text)
        assertEquals(
            listOf(0 until 8, 8 until 10),
            result.spanStyles.map { it.start until it.end },
        )
    }

    @Test
    fun `same background padding before a line break merges with the real report line without crossing into the next line`() {
        val raw =
            "          \u001B[1m\u001B[47m\u001B[30m ╚═ 1核心, 1线程, 2396.396MHz, 利用率5%" +
                "\u001B[0m\u001B[47m               \u001B[0m\n" +
                "\u001B[36m缓存：    \u001B[32mL1d 64 KiB\u001B[0m"
        val decoded = AnsiDecoder.decode(raw)

        val result = buildTerminalAnnotatedString(decoded.text, decoded.spans)

        val firstLineEnd = decoded.text.indexOf('\n') + 1
        assertEquals(10 until firstLineEnd, result.spanStyles.first().let { it.start until it.end })
        assertEquals(3, result.spanStyles.size)
        assertEquals("缓存：    ", decoded.text.substring(result.spanStyles[1].start, result.spanStyles[1].end))
    }

    @Test
    fun `same background padding does not extend an underline across trailing spaces or a line break`() {
        val decoded = AnsiDecoder.decode("\u001B[4;47;30m标签\u001B[0m\u001B[47m  \u001B[0m\n\u001B[36m下\u001B[0m")

        val result = buildTerminalAnnotatedString(decoded.text, decoded.spans)

        assertEquals(
            listOf(0 until 2, 2 until 5, 5 until 6),
            result.spanStyles.map { it.start until it.end },
        )
    }
}
