package io.github.nodyssey.ui.settings.theme

import kotlinx.datetime.DateTimeUnit
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

// First match wins. Spring Festival and Lantern Festival precede Valentine's Day,
// and Mid-Autumn takes its own day out of the National Day week.
internal enum class Holiday(val days: Int = 1) {
    NEW_YEAR(3),
    SPRING_FESTIVAL(8),
    LANTERN,
    VALENTINE,
    DRAGON_BOAT,
    QIXI,
    MID_AUTUMN,
    NATIONAL_DAY(7),
    HALLOWEEN,
    CHRISTMAS(3),
}

internal data class HolidayPeriod(
    val holiday: Holiday,
    val start: LocalDate,
    val endInclusive: LocalDate,
)

internal fun holidayOn(date: LocalDate): HolidayPeriod? =
    Holiday.entries.firstNotNullOfOrNull { holiday ->
        holiday.periodIn(date.year)?.takeIf { date in it.start..it.endInclusive }
    }

internal fun Holiday.periodIn(year: Int): HolidayPeriod? {
    val start = when (this) {
        Holiday.NEW_YEAR -> LocalDate(year, 1, 1)
        Holiday.SPRING_FESTIVAL -> lunarDate(year) { newYear - 1 }
        Holiday.LANTERN -> lunarDate(year) { newYear + 14 }
        Holiday.VALENTINE -> LocalDate(year, 2, 14)
        Holiday.DRAGON_BOAT -> lunarDate(year) { dragonBoat }
        Holiday.QIXI -> lunarDate(year) { qixi }
        Holiday.MID_AUTUMN -> lunarDate(year) { midAutumn }
        Holiday.NATIONAL_DAY -> LocalDate(year, 10, 1)
        Holiday.HALLOWEEN -> LocalDate(year, 10, 31)
        Holiday.CHRISTMAS -> LocalDate(year, 12, 24)
    } ?: return null
    return HolidayPeriod(this, start, start.plus(days - 1, DateTimeUnit.DAY))
}

private inline fun lunarDate(year: Int, dayOfYear: LunarYear.() -> Int): LocalDate? {
    val dates = lunarYears.getOrNull(year - FIRST_LUNAR_YEAR) ?: return null
    return LocalDate(year, 1, 1).plus(dates.dayOfYear() - 1, DateTimeUnit.DAY)
}

private class LunarYear(val newYear: Int, val dragonBoat: Int, val qixi: Int, val midAutumn: Int)

// kotlinx-datetime has no Chinese calendar. Store Gregorian day-of-year values for
// lunar 1/1, 5/5, 7/7 and 8/15, generated with .NET ChineseLunisolarCalendar (1901–2100).
// For each month m use ToDateTime(year, m, day, 0, 0, 0, 0).DayOfYear, incrementing m
// first when GetLeapMonth(year) is in 1..m. A leap month never repeats a festival.
private const val FIRST_LUNAR_YEAR = 1901
private val lunarYears =
    listOf(
        LunarYear(50, 171, 232, 270), // 1901
        LunarYear(39, 161, 222, 259), // 1902
        LunarYear(29, 151, 241, 278), // 1903
        LunarYear(47, 170, 230, 268), // 1904
        LunarYear(35, 158, 219, 256), // 1905
        LunarYear(25, 177, 238, 275), // 1906
        LunarYear(44, 166, 227, 265), // 1907
        LunarYear(33, 155, 216, 254), // 1908
        LunarYear(22, 173, 234, 271), // 1909
        LunarYear(41, 162, 223, 261), // 1910
        LunarYear(30, 152, 242, 279), // 1911
        LunarYear(49, 171, 232, 269), // 1912
        LunarYear(37, 160, 220, 258), // 1913
        LunarYear(26, 149, 239, 277), // 1914
        LunarYear(45, 168, 229, 266), // 1915
        LunarYear(34, 157, 218, 256), // 1916
        LunarYear(23, 174, 236, 273), // 1917
        LunarYear(42, 164, 225, 262), // 1918
        LunarYear(32, 153, 214, 281), // 1919
        LunarYear(51, 172, 233, 270), // 1920
        LunarYear(39, 161, 222, 259), // 1921
        LunarYear(28, 151, 241, 278), // 1922
        LunarYear(47, 169, 230, 268), // 1923
        LunarYear(36, 158, 220, 257), // 1924
        LunarYear(24, 176, 237, 275), // 1925
        LunarYear(44, 165, 226, 264), // 1926
        LunarYear(33, 155, 216, 253), // 1927
        LunarYear(23, 174, 234, 272), // 1928
        LunarYear(41, 162, 223, 260), // 1929
        LunarYear(30, 152, 242, 279), // 1930
        LunarYear(48, 171, 232, 269), // 1931
        LunarYear(37, 160, 221, 259), // 1932
        LunarYear(26, 148, 239, 277), // 1933
        LunarYear(45, 167, 228, 266), // 1934
        LunarYear(35, 156, 217, 255), // 1935
        LunarYear(24, 175, 236, 274), // 1936
        LunarYear(42, 164, 224, 262), // 1937
        LunarYear(31, 153, 214, 281), // 1938
        LunarYear(50, 172, 233, 270), // 1939
        LunarYear(39, 162, 223, 260), // 1940
        LunarYear(27, 150, 241, 278), // 1941
        LunarYear(46, 169, 230, 267), // 1942
        LunarYear(36, 158, 219, 257), // 1943
        LunarYear(25, 177, 238, 275), // 1944
        LunarYear(44, 165, 226, 263), // 1945
        LunarYear(33, 155, 215, 253), // 1946
        LunarYear(22, 174, 234, 272), // 1947
        LunarYear(41, 163, 224, 261), // 1948
        LunarYear(29, 152, 213, 279), // 1949
        LunarYear(48, 170, 232, 269), // 1950
        LunarYear(37, 160, 221, 258), // 1951
        LunarYear(27, 149, 239, 277), // 1952
        LunarYear(45, 166, 228, 265), // 1953
        LunarYear(34, 156, 217, 254), // 1954
        LunarYear(24, 175, 236, 273), // 1955
        LunarYear(43, 165, 225, 263), // 1956
        LunarYear(31, 153, 214, 251), // 1957
        LunarYear(49, 172, 233, 270), // 1958
        LunarYear(39, 161, 222, 260), // 1959
        LunarYear(28, 150, 241, 279), // 1960
        LunarYear(46, 168, 229, 267), // 1961
        LunarYear(36, 157, 218, 256), // 1962
        LunarYear(25, 176, 237, 275), // 1963
        LunarYear(44, 166, 227, 264), // 1964
        LunarYear(33, 155, 215, 253), // 1965
        LunarYear(21, 174, 234, 272), // 1966
        LunarYear(40, 163, 224, 261), // 1967
        LunarYear(30, 152, 213, 280), // 1968
        LunarYear(48, 170, 231, 269), // 1969
        LunarYear(37, 159, 220, 258), // 1970
        LunarYear(27, 148, 239, 276), // 1971
        LunarYear(46, 167, 228, 266), // 1972
        LunarYear(34, 156, 217, 254), // 1973
        LunarYear(23, 175, 236, 273), // 1974
        LunarYear(42, 165, 225, 263), // 1975
        LunarYear(31, 154, 215, 252), // 1976
        LunarYear(49, 172, 233, 270), // 1977
        LunarYear(38, 161, 222, 260), // 1978
        LunarYear(28, 150, 241, 278), // 1979
        LunarYear(47, 169, 230, 267), // 1980
        LunarYear(36, 157, 218, 255), // 1981
        LunarYear(25, 176, 237, 274), // 1982
        LunarYear(44, 166, 227, 264), // 1983
        LunarYear(33, 156, 216, 254), // 1984
        LunarYear(51, 173, 234, 272), // 1985
        LunarYear(40, 162, 224, 261), // 1986
        LunarYear(29, 151, 242, 280), // 1987
        LunarYear(48, 170, 231, 269), // 1988
        LunarYear(37, 159, 220, 257), // 1989
        LunarYear(27, 148, 238, 276), // 1990
        LunarYear(46, 167, 228, 265), // 1991
        LunarYear(35, 157, 218, 255), // 1992
        LunarYear(23, 175, 236, 273), // 1993
        LunarYear(41, 164, 225, 263), // 1994
        LunarYear(31, 153, 214, 252), // 1995
        LunarYear(50, 172, 233, 271), // 1996
        LunarYear(38, 160, 221, 259), // 1997
        LunarYear(28, 150, 240, 278), // 1998
        LunarYear(47, 169, 229, 267), // 1999
        LunarYear(36, 158, 219, 256), // 2000
        LunarYear(24, 176, 237, 274), // 2001
        LunarYear(43, 166, 227, 264), // 2002
        LunarYear(32, 155, 216, 254), // 2003
        LunarYear(22, 174, 235, 272), // 2004
        LunarYear(40, 162, 223, 261), // 2005
        LunarYear(29, 151, 212, 279), // 2006
        LunarYear(49, 170, 231, 268), // 2007
        LunarYear(38, 160, 220, 258), // 2008
        LunarYear(26, 148, 238, 276), // 2009
        LunarYear(45, 167, 228, 265), // 2010
        LunarYear(34, 157, 218, 255), // 2011
        LunarYear(23, 175, 236, 274), // 2012
        LunarYear(41, 163, 225, 262), // 2013
        LunarYear(31, 153, 214, 251), // 2014
        LunarYear(50, 171, 232, 270), // 2015
        LunarYear(39, 161, 222, 259), // 2016
        LunarYear(28, 150, 240, 277), // 2017
        LunarYear(47, 169, 229, 267), // 2018
        LunarYear(36, 158, 219, 256), // 2019
        LunarYear(25, 177, 238, 275), // 2020
        LunarYear(43, 165, 226, 264), // 2021
        LunarYear(32, 154, 216, 253), // 2022
        LunarYear(22, 173, 234, 272), // 2023
        LunarYear(41, 162, 223, 261), // 2024
        LunarYear(29, 151, 241, 279), // 2025
        LunarYear(48, 170, 231, 268), // 2026
        LunarYear(37, 160, 220, 258), // 2027
        LunarYear(26, 149, 239, 277), // 2028
        LunarYear(44, 167, 228, 265), // 2029
        LunarYear(34, 156, 217, 255), // 2030
        LunarYear(23, 175, 236, 274), // 2031
        LunarYear(42, 164, 225, 263), // 2032
        LunarYear(31, 152, 213, 251), // 2033
        LunarYear(50, 171, 232, 270), // 2034
        LunarYear(39, 161, 222, 259), // 2035
        LunarYear(28, 151, 241, 278), // 2036
        LunarYear(46, 169, 229, 267), // 2037
        LunarYear(35, 158, 219, 256), // 2038
        LunarYear(24, 147, 238, 275), // 2039
        LunarYear(43, 166, 227, 264), // 2040
        LunarYear(32, 154, 215, 253), // 2041
        LunarYear(22, 173, 234, 271), // 2042
        LunarYear(41, 162, 223, 260), // 2043
        LunarYear(30, 152, 213, 279), // 2044
        LunarYear(48, 170, 231, 268), // 2045
        LunarYear(37, 159, 220, 258), // 2046
        LunarYear(26, 149, 239, 277), // 2047
        LunarYear(45, 167, 229, 266), // 2048
        LunarYear(33, 155, 217, 254), // 2049
        LunarYear(23, 174, 235, 273), // 2050
        LunarYear(42, 164, 224, 262), // 2051
        LunarYear(32, 153, 214, 251), // 2052
        LunarYear(50, 171, 232, 269), // 2053
        LunarYear(39, 161, 222, 259), // 2054
        LunarYear(28, 150, 241, 278), // 2055
        LunarYear(46, 169, 230, 268), // 2056
        LunarYear(35, 157, 218, 256), // 2057
        LunarYear(24, 176, 237, 275), // 2058
        LunarYear(43, 165, 226, 264), // 2059
        LunarYear(33, 155, 215, 253), // 2060
        LunarYear(21, 173, 233, 271), // 2061
        LunarYear(40, 162, 223, 260), // 2062
        LunarYear(29, 152, 213, 279), // 2063
        LunarYear(48, 171, 232, 269), // 2064
        LunarYear(36, 159, 220, 258), // 2065
        LunarYear(26, 148, 239, 276), // 2066
        LunarYear(45, 167, 228, 266), // 2067
        LunarYear(34, 156, 217, 255), // 2068
        LunarYear(23, 174, 235, 272), // 2069
        LunarYear(42, 164, 224, 262), // 2070
        LunarYear(31, 153, 214, 251), // 2071
        LunarYear(50, 172, 233, 270), // 2072
        LunarYear(38, 161, 222, 259), // 2073
        LunarYear(27, 150, 240, 278), // 2074
        LunarYear(46, 168, 230, 267), // 2075
        LunarYear(36, 158, 219, 256), // 2076
        LunarYear(24, 175, 236, 274), // 2077
        LunarYear(43, 165, 226, 263), // 2078
        LunarYear(33, 155, 215, 253), // 2079
        LunarYear(22, 174, 234, 272), // 2080
        LunarYear(40, 162, 223, 260), // 2081
        LunarYear(29, 152, 212, 279), // 2082
        LunarYear(48, 170, 231, 269), // 2083
        LunarYear(37, 159, 221, 258), // 2084
        LunarYear(26, 147, 238, 276), // 2085
        LunarYear(45, 166, 227, 265), // 2086
        LunarYear(34, 156, 217, 254), // 2087
        LunarYear(24, 175, 236, 273), // 2088
        LunarYear(41, 164, 224, 261), // 2089
        LunarYear(30, 153, 214, 251), // 2090
        LunarYear(49, 172, 233, 270), // 2091
        LunarYear(38, 161, 222, 260), // 2092
        LunarYear(27, 149, 240, 278), // 2093
        LunarYear(46, 168, 229, 267), // 2094
        LunarYear(36, 157, 218, 256), // 2095
        LunarYear(25, 176, 237, 274), // 2096
        LunarYear(43, 165, 225, 263), // 2097
        LunarYear(32, 155, 215, 252), // 2098
        LunarYear(21, 174, 234, 272), // 2099
        LunarYear(40, 163, 224, 261), // 2100
    )
