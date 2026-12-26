package linen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import linen.ui.motion.MotionSpeedPreset

private val EnglishMonthShortNames: List<String> = listOf(
    "Jan", "Feb", "Mar", "Apr", "May", "Jun",
    "Jul", "Aug", "Sep", "Oct", "Nov", "Dec",
)

private fun englishMonthShort(month: Int): String =
    EnglishMonthShortNames.getOrElse((month - 1).coerceIn(0, 11)) { "$month" }

/**
 * LinenUI 公共界面文案表（支持多语言宿主通过 [LocalLinenStrings] 全局覆写，默认简体中文）。
 */
@Immutable
data class LinenStrings(
    val back: String = "返回",
    val scrollToTop: String = "回到顶部",
    val cancel: String = "取消",
    val confirm: String = "确定",
    val today: String = "今天",
    val closeDialog: String = "关闭弹窗",
    val clearInput: String = "清除输入",
    val clearSearch: String = "清空搜索",
    val searchPlaceholder: String = "搜索…",
    val colorSchemeClassic: String = "经典",
    val colorSchemeChristmas: String = "圣诞",
    val motionSpeedSnappy: String = "快",
    val motionSpeedSmooth: String = "标准",
    val motionSpeedElegant: String = "慢",
    val retry: String = "重试",
    val showPassword: String = "显示密码",
    val hidePassword: String = "隐藏密码",
    val previousMonth: String = "上个月",
    val nextMonth: String = "下个月",
    val previousYear: String = "上一年",
    val nextYear: String = "下一年",
    val weekdayShortLabels: List<String> = listOf("一", "二", "三", "四", "五", "六", "日"),
    val weekdayFullLabels: List<String> = listOf("星期一", "星期二", "星期三", "星期四", "星期五", "星期六", "星期日"),
    val formatYear: (year: Int) -> String = { year -> "${year}年" },
    val formatMonth: (month: Int) -> String = { month -> "${month}月" },
    val formatYearMonth: (year: Int, month: Int) -> String = { year, month -> "${year}年${month}月" },
    val formatFullDate: (year: Int, month: Int, day: Int) -> String = { year, month, day -> "${year}年${month}月${day}日" },
    val formatDateDescription: (year: Int, month: Int, day: Int, weekdayLabel: String, isToday: Boolean) -> String =
        { year, month, day, weekdayLabel, isToday ->
            buildString {
                append("${year}年${month}月${day}日 ")
                append(weekdayLabel)
                if (isToday) append(" 今天")
            }
        },
    val formatRemoveLabel: (label: String) -> String = { label -> "移除 $label" },
    val formatDecreaseLabel: (label: String) -> String = { label -> "减小$label" },
    val formatIncreaseLabel: (label: String) -> String = { label -> "增大$label" },
) {
    fun weekdayFullLabel(isoDayOfWeek: Int): String =
        if (weekdayFullLabels.isEmpty()) "" else weekdayFullLabels[(isoDayOfWeek - 1).coerceIn(0, weekdayFullLabels.lastIndex)]

    fun colorSchemeLabel(scheme: LinenColorScheme): String = when (scheme) {
        LinenColorScheme.CLASSIC -> colorSchemeClassic
        LinenColorScheme.CHRISTMAS -> colorSchemeChristmas
    }

    fun motionSpeedLabel(preset: MotionSpeedPreset): String = when (preset) {
        MotionSpeedPreset.SNAPPY -> motionSpeedSnappy
        MotionSpeedPreset.SMOOTH -> motionSpeedSmooth
        MotionSpeedPreset.ELEGANT -> motionSpeedElegant
    }

    companion object {
        val Chinese: LinenStrings = LinenStrings()

        val English: LinenStrings = LinenStrings(
            back = "Back",
            scrollToTop = "Scroll to top",
            cancel = "Cancel",
            confirm = "Confirm",
            today = "Today",
            closeDialog = "Close dialog",
            clearInput = "Clear input",
            clearSearch = "Clear search",
            searchPlaceholder = "Search…",
            colorSchemeClassic = "Classic",
            colorSchemeChristmas = "Christmas",
            motionSpeedSnappy = "Snappy",
            motionSpeedSmooth = "Smooth",
            motionSpeedElegant = "Elegant",
            retry = "Retry",
            showPassword = "Show password",
            hidePassword = "Hide password",
            previousMonth = "Previous month",
            nextMonth = "Next month",
            previousYear = "Previous year",
            nextYear = "Next year",
            weekdayShortLabels = listOf("M", "T", "W", "T", "F", "S", "S"),
            weekdayFullLabels = listOf("Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"),
            formatYear = { year -> "$year" },
            formatMonth = { month -> englishMonthShort(month) },
            formatYearMonth = { year, month -> "${englishMonthShort(month)} $year" },
            formatFullDate = { year, month, day -> "${englishMonthShort(month)} $day, $year" },
            formatDateDescription = { year, month, day, weekdayLabel, isToday ->
                buildString {
                    append("$weekdayLabel, ${englishMonthShort(month)} $day, $year")
                    if (isToday) append(" Today")
                }
            },
            formatRemoveLabel = { label -> "Remove $label" },
            formatDecreaseLabel = { label -> "Decrease $label" },
            formatIncreaseLabel = { label -> "Increase $label" },
        )
    }
}

/** 全局 UI 文案 CompositionLocal，默认简体中文；英文宿主可直接提供 [LinenStrings.English]。 */
val LocalLinenStrings = staticCompositionLocalOf { LinenStrings.Chinese }
