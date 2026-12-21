package linen.ui.navigation

/**
 * 将底栏连续进度映射为 `HorizontalPager.requestScrollToPage(page, offsetFraction)` 的安全入参：
 * - [progress] 允许越界（橡皮筋区），先钳制到 `[0, pageCount - 1]`；
 * - [page] 取最近整页，[offsetFraction] 严格落在 `HorizontalPager` 要求的 `[-0.5f, 0.5f]`；
 * - 合法区间内满足还原公式 `page + offsetFraction == clampedProgress`。
 */
internal fun mapContinuousProgressToPager(
    progress: Float,
    pageCount: Int,
): Pair<Int, Float> {
    if (pageCount <= 1 || progress.isNaN()) return 0 to 0f
    val clamped = progress.coerceIn(0f, (pageCount - 1).toFloat())
    val page = clamped.toInt().let { floorPage ->
        // 半页处向上取整，与 Kotlin roundToInt 保持一致，避免临界抖动
        if (clamped - floorPage >= 0.5f) floorPage + 1 else floorPage
    }.coerceIn(0, pageCount - 1)
    val offsetFraction = (clamped - page).coerceIn(-0.5f, 0.5f)
    return page to offsetFraction
}
