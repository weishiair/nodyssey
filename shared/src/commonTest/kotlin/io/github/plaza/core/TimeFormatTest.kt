package io.github.plaza.core

import kotlinx.datetime.TimeZone
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TimeFormatTest {
    private val zone = TimeZone.of("Asia/Shanghai")

    /** 10:22 +08:00 — the wall clock every board draws in its status bar. Elapsed time floors. */
    private val now = TimeFormat.parseTimestamp("2026-07-26 10:22:03", zone)!!

    @Test
    fun `parses the timestamp formats the endpoints actually send`() {
        assertEquals(
            TimeFormat.parseTimestamp("2026-07-26T09:56:03", zone),
            TimeFormat.parseTimestamp("2026-07-26 09:56:03", zone),
        )
        assertEquals(1_774_000_000_000L, TimeFormat.parseTimestamp("1774000000", zone))
        assertEquals(1_774_000_000_000L, TimeFormat.parseTimestamp("1774000000000", zone))
    }

    @Test
    fun `pre-rendered server wording is not a timestamp`() {
        assertNull(TimeFormat.parseTimestamp("5分钟前", zone))
        assertNull(TimeFormat.parseTimestamp("", zone))
        assertNull(TimeFormat.parseTimestamp(null, zone))
        // Short numbers are ids, not seconds since the epoch.
        assertNull(TimeFormat.parseTimestamp("42", zone))
    }

    @Test
    fun `relative label matches board 7d`() {
        assertEquals(TimeFormat.Age(26, TimeFormat.AgeUnit.MINUTE), TimeFormat.relative(at("2026-07-26 09:56:03"), now, zone))
        assertEquals(TimeFormat.Age(2, TimeFormat.AgeUnit.HOUR), TimeFormat.relative(at("2026-07-26 08:02:45"), now, zone))
        assertEquals(TimeFormat.Age(1, TimeFormat.AgeUnit.DAY), TimeFormat.relative(at("2026-07-25 18:09:50"), now, zone))
        assertEquals(TimeFormat.Age(3, TimeFormat.AgeUnit.DAY), TimeFormat.relative(at("2026-07-23 21:14:36"), now, zone))
        assertEquals(TimeFormat.CalendarStamp(null, 7, 15), TimeFormat.relative(at("2026-07-15 20:33:28"), now, zone))
        assertEquals(TimeFormat.CalendarStamp(2025, 7, 15), TimeFormat.relative(at("2025-07-15 20:33:28"), now, zone))
    }

    @Test
    fun `the first minute has no completed minutes and future stamps have no age`() {
        assertEquals(TimeFormat.Age(0, TimeFormat.AgeUnit.SECOND), TimeFormat.relative(now - 59_999, now, zone))
        assertEquals(TimeFormat.Age(1, TimeFormat.AgeUnit.MINUTE), TimeFormat.relative(now - 60_000, now, zone))
        assertNull(TimeFormat.relative(now + 1, now, zone))
    }

    /** An hours-old message from yesterday reads as 昨天, never as "20 小时前". */
    @Test
    fun `relative label crosses midnight by calendar day`() {
        assertEquals(TimeFormat.Age(1, TimeFormat.AgeUnit.DAY), TimeFormat.relative(at("2026-07-25 23:30:00"), now, zone))
    }

    @Test
    fun `conversation stamp degrades from clock to weekday to date`() {
        assertEquals("10:18", TimeFormat.conversationStamp(at("2026-07-26 10:18:00"), now, zone))
        assertEquals("昨天", TimeFormat.conversationStamp(at("2026-07-25 10:18:00"), now, zone))
        assertEquals("周三", TimeFormat.conversationStamp(at("2026-07-22 10:18:00"), now, zone))
        assertEquals("7月18日", TimeFormat.conversationStamp(at("2026-07-18 10:18:00"), now, zone))
    }

    @Test
    fun `message divider names the day`() {
        assertEquals("今天 09:41", TimeFormat.messageDivider(at("2026-07-26 09:41:00"), now, zone))
        assertEquals("昨天 09:41", TimeFormat.messageDivider(at("2026-07-25 09:41:00"), now, zone))
        assertEquals("7月18日 09:41", TimeFormat.messageDivider(at("2026-07-18 09:41:00"), now, zone))
    }

    @Test
    fun `site stamps read to their largest unit`() {
        assertEquals(TimeFormat.Age(3, TimeFormat.AgeUnit.HOUR), TimeFormat.siteAge("3h 27min ago"))
        assertEquals(TimeFormat.Age(48, TimeFormat.AgeUnit.MINUTE), TimeFormat.siteAge("48min ago"))
        assertEquals(TimeFormat.Age(24, TimeFormat.AgeUnit.SECOND), TimeFormat.siteAge("24s ago"))
        assertEquals(TimeFormat.Age(2, TimeFormat.AgeUnit.DAY), TimeFormat.siteAge("2days ago"))
        assertEquals(TimeFormat.Age(1, TimeFormat.AgeUnit.DAY), TimeFormat.siteAge("1day ago"))
        assertEquals(TimeFormat.Age(5, TimeFormat.AgeUnit.MINUTE), TimeFormat.siteAge("5min"))
        assertEquals(TimeFormat.Age(4, TimeFormat.AgeUnit.MONTH), TimeFormat.siteAge(" 4mo ago "))
    }

    @Test
    fun `anything else is not a site stamp`() {
        assertNull(TimeFormat.siteAge("2026-04-28 13:30:38"))
        assertNull(TimeFormat.siteAge("edited"))
        assertNull(TimeFormat.siteAge("5分钟前"))
        assertNull(TimeFormat.siteAge("3 apples ago"))
        assertNull(TimeFormat.siteAge(""))
    }

    private fun at(value: String): Long = TimeFormat.parseTimestamp(value, zone)!!
}
