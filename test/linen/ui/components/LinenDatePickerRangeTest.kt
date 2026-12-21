package linen.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class LinenDatePickerRangeTest {

    @Test
    fun `isDateInSelectableRange enforces inclusive min and max bounds`() {
        val min = LocalDate.of(2026, 12, 10)
        val max = LocalDate.of(2026, 12, 20)

        assertFalse(isDateInSelectableRange(LocalDate.of(2026, 12, 9), min, max))
        assertTrue(isDateInSelectableRange(min, min, max))
        assertTrue(isDateInSelectableRange(LocalDate.of(2026, 12, 15), min, max))
        assertTrue(isDateInSelectableRange(max, min, max))
        assertFalse(isDateInSelectableRange(LocalDate.of(2026, 12, 21), min, max))
        assertTrue(isDateInSelectableRange(LocalDate.of(2020, 1, 1), null, null))
        assertTrue(isDateInSelectableRange(LocalDate.of(2026, 12, 1), null, max))
        assertFalse(isDateInSelectableRange(LocalDate.of(2026, 12, 21), null, max))
    }
}
