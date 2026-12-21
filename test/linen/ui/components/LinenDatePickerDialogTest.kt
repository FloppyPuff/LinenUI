package linen.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class LinenDatePickerDialogTest {

    @Test
    fun december2026_startsOnMondayWithFixed42CellGrid() {
        val dates = buildMonthCalendarDates(YearMonth.of(2026, 12))
        assertEquals(42, dates.size)
        assertEquals(LocalDate.of(2026, 11, 30), dates.first())
        assertEquals(LocalDate.of(2026, 12, 1), dates[1])
        assertEquals(LocalDate.of(2026, 12, 31), dates[31])
        assertEquals(LocalDate.of(2027, 1, 10), dates.last())
    }

    @Test
    fun leapFebruary2024_contains29DaysAndTrailingMarchDates() {
        val dates = buildMonthCalendarDates(YearMonth.of(2024, 2))
        assertEquals(42, dates.size)
        assertEquals(LocalDate.of(2024, 1, 29), dates.first())
        assertEquals(LocalDate.of(2024, 2, 1), dates[3])
        assertEquals(LocalDate.of(2024, 2, 29), dates[31])
        assertEquals(LocalDate.of(2024, 3, 10), dates.last())
    }

    @Test
    fun monthStartingOnMonday_startsAtFirstDay() {
        val dates = buildMonthCalendarDates(YearMonth.of(2021, 2))
        assertEquals(LocalDate.of(2021, 2, 1), dates.first())
        assertEquals(LocalDate.of(2021, 2, 28), dates[27])
        assertEquals(LocalDate.of(2021, 3, 14), dates.last())
    }
}
