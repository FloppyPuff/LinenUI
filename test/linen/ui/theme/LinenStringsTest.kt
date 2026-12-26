package linen.ui.theme

import linen.ui.motion.MotionSpeedPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinenStringsTest {

    @Test
    fun `chinese and english string tables populate all required labels`() {
        listOf(LinenStrings.Chinese, LinenStrings.English).forEach { strings ->
            assertTrue(strings.back.isNotBlank())
            assertTrue(strings.scrollToTop.isNotBlank())
            assertTrue(strings.cancel.isNotBlank())
            assertTrue(strings.confirm.isNotBlank())
            assertTrue(strings.today.isNotBlank())
            assertTrue(strings.closeDialog.isNotBlank())
            assertTrue(strings.clearInput.isNotBlank())
            assertTrue(strings.clearSearch.isNotBlank())
            assertTrue(strings.searchPlaceholder.isNotBlank())
            assertTrue(strings.colorSchemeClassic.isNotBlank())
            assertTrue(strings.colorSchemeChristmas.isNotBlank())
            assertTrue(strings.motionSpeedSnappy.isNotBlank())
            assertTrue(strings.motionSpeedSmooth.isNotBlank())
            assertTrue(strings.motionSpeedElegant.isNotBlank())
            assertTrue(strings.previousMonth.isNotBlank())
            assertTrue(strings.nextMonth.isNotBlank())
            assertTrue(strings.previousYear.isNotBlank())
            assertTrue(strings.nextYear.isNotBlank())
            assertEquals(7, strings.weekdayShortLabels.size)
            assertEquals(7, strings.weekdayFullLabels.size)
        }
    }

    @Test
    fun `formatters produce expected localized strings and clamp weekday index`() {
        val zh = LinenStrings.Chinese
        assertEquals("2026年12月", zh.formatYearMonth(2026, 12))
        assertEquals("2026年12月22日", zh.formatFullDate(2026, 12, 22))
        assertEquals("2026年12月22日 星期二 今天", zh.formatDateDescription(2026, 12, 22, zh.weekdayFullLabel(2), true))
        assertEquals("移除 标签", zh.formatRemoveLabel("标签"))
        assertEquals("减小音量", zh.formatDecreaseLabel("音量"))
        assertEquals("增大音量", zh.formatIncreaseLabel("音量"))
        assertEquals("星期一", zh.weekdayFullLabel(0))
        assertEquals("星期日", zh.weekdayFullLabel(9))

        val en = LinenStrings.English
        assertEquals("Dec 2026", en.formatYearMonth(2026, 12))
        assertEquals("Dec 22, 2026", en.formatFullDate(2026, 12, 22))
        assertEquals("Tuesday, Dec 22, 2026 Today", en.formatDateDescription(2026, 12, 22, en.weekdayFullLabel(2), true))
        assertEquals("Remove Tag", en.formatRemoveLabel("Tag"))
        assertEquals("Decrease Volume", en.formatDecreaseLabel("Volume"))
        assertEquals("Increase Volume", en.formatIncreaseLabel("Volume"))

        assertEquals("经典", zh.colorSchemeLabel(LinenColorScheme.CLASSIC))
        assertEquals("圣诞", zh.colorSchemeLabel(LinenColorScheme.CHRISTMAS))
        assertEquals("Classic", en.colorSchemeLabel(LinenColorScheme.CLASSIC))
        assertEquals("Christmas", en.colorSchemeLabel(LinenColorScheme.CHRISTMAS))

        assertEquals("快", zh.motionSpeedLabel(MotionSpeedPreset.SNAPPY))
        assertEquals("标准", zh.motionSpeedLabel(MotionSpeedPreset.SMOOTH))
        assertEquals("慢", zh.motionSpeedLabel(MotionSpeedPreset.ELEGANT))
        assertEquals("Snappy", en.motionSpeedLabel(MotionSpeedPreset.SNAPPY))
        assertEquals("Smooth", en.motionSpeedLabel(MotionSpeedPreset.SMOOTH))
        assertEquals("Elegant", en.motionSpeedLabel(MotionSpeedPreset.ELEGANT))
    }

    @Test
    fun `weekdayFullLabel handles empty list safely`() {
        val empty = LinenStrings(weekdayFullLabels = emptyList())
        assertEquals("", empty.weekdayFullLabel(1))
        assertEquals("", empty.weekdayFullLabel(7))
    }
}
