package io.github.nodyssey.ui.settings.theme

import kotlinx.datetime.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HolidayCalendarTest {
    @Test
    fun `Christmas covers the evening before and the day after Christmas`() {
        val christmas = HolidayPeriod(Holiday.CHRISTMAS, LocalDate(2026, 12, 24), LocalDate(2026, 12, 26))
        assertNull(holidayOn(LocalDate(2026, 12, 23)))
        assertEquals(christmas, holidayOn(LocalDate(2026, 12, 24)))
        assertEquals(christmas, holidayOn(LocalDate(2026, 12, 26)))
        assertNull(holidayOn(LocalDate(2026, 12, 27)))
    }

    @Test
    fun `Spring Festival starts on the last day of a short lunar month and ends on day seven`() {
        val spring = HolidayPeriod(Holiday.SPRING_FESTIVAL, LocalDate(2027, 2, 5), LocalDate(2027, 2, 12))
        assertNull(holidayOn(LocalDate(2027, 2, 4)))
        assertEquals(spring, holidayOn(LocalDate(2027, 2, 5)))
        assertEquals(spring, holidayOn(LocalDate(2027, 2, 12)))
        assertNull(holidayOn(LocalDate(2027, 2, 13)))
        assertEquals(Holiday.VALENTINE, holidayOn(LocalDate(2027, 2, 14))?.holiday)
        assertEquals(Holiday.LANTERN, holidayOn(LocalDate(2027, 2, 20))?.holiday)
    }

    @Test
    fun `lunar festivals win overlaps and National Day resumes the next day`() {
        assertEquals(Holiday.SPRING_FESTIVAL, holidayOn(LocalDate(2024, 2, 14))?.holiday)
        assertEquals(Holiday.LANTERN, holidayOn(LocalDate(2014, 2, 14))?.holiday)
        assertEquals(Holiday.NATIONAL_DAY, holidayOn(LocalDate(2028, 10, 2))?.holiday)
        assertEquals(Holiday.MID_AUTUMN, holidayOn(LocalDate(2028, 10, 3))?.holiday)
        assertEquals(Holiday.NATIONAL_DAY, holidayOn(LocalDate(2028, 10, 4))?.holiday)
        assertNull(holidayOn(LocalDate(2028, 10, 8)))
    }

    @Test
    fun `leap fifth month does not repeat Dragon Boat or move Qixi a month early`() {
        assertEquals(Holiday.DRAGON_BOAT, holidayOn(LocalDate(2028, 5, 28))?.holiday)
        assertNull(holidayOn(LocalDate(2028, 6, 27)))
        assertEquals(Holiday.QIXI, holidayOn(LocalDate(2028, 8, 26))?.holiday)
    }

    @Test
    fun `fixed dates still work beyond the last lunar year`() {
        assertEquals(Holiday.MID_AUTUMN, holidayOn(LocalDate(2100, 9, 18))?.holiday)
        assertNull(Holiday.MID_AUTUMN.periodIn(2101))
        assertEquals(Holiday.NEW_YEAR, holidayOn(LocalDate(2101, 1, 3))?.holiday)
        assertNull(holidayOn(LocalDate(2101, 1, 4)))
    }
}
