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
    fun `same background padding does not extend an underline across trailing spaces`() {
        val decoded = AnsiDecoder.decode("\u001B[4;47;30m标签\u001B[0m\u001B[47m  \u001B[0m.")

        val result = buildTerminalAnnotatedString(decoded.text, decoded.spans)

        assertEquals(
            listOf(0 until 2, 2 until 4),
            result.spanStyles.map { it.start until it.end },
        )
    }
}
