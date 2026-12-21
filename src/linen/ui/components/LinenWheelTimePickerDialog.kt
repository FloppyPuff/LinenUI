package linen.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import kotlin.math.abs

private val WHEEL_ITEM_HEIGHT = 48.dp
private const val VISIBLE_ROWS = 3

/**
 * 极简三行双滚轮时间选择弹窗（小时 00..23 / 分钟 00..59）。
 *
 * 视觉与手感：
 * - 中间行由两条极细 `hairline` 横线框定，当前项清晰深色、上下相邻项柔和浅灰；
 * - 支持循环惯性吸附滚动、点击上下相邻项自动滚动落位，每次跨格触发 `TICK` 触感。
 */
@Composable
fun LinenWheelTimePickerDialog(
    visible: Boolean,
    title: String,
    initialHour: Int,
    initialMinute: Int,
    onDismiss: () -> Unit,
    onConfirm: (hour: Int, minute: Int) -> Unit,
) {
    val haptics = LocalLinenHaptics.current
    var selectedHour by remember(visible) { mutableIntStateOf(initialHour.coerceIn(0, 23)) }
    var selectedMinute by remember(visible) { mutableIntStateOf(initialMinute.coerceIn(0, 59)) }

    LinenModalDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        dismissButton = {
            LinenSecondaryButton(
                text = "取消",
                hapticOnClick = false,
                onClick = {
                    haptics.click()
                    onDismiss()
                },
            )
        },
        confirmButton = {
            LinenPrimaryButton(
                text = "确定",
                hapticOnClick = false,
                onClick = {
                    haptics.confirm()
                    onConfirm(selectedHour, selectedMinute)
                },
            )
        },
    ) {
        if (visible) {
            DualWheelTimeBody(
                initialHour = initialHour.coerceIn(0, 23),
                initialMinute = initialMinute.coerceIn(0, 59),
                onHourChange = { selectedHour = it },
                onMinuteChange = { selectedMinute = it },
            )
        }
    }
}

@Composable
private fun DualWheelTimeBody(
    initialHour: Int,
    initialMinute: Int,
    onHourChange: (Int) -> Unit,
    onMinuteChange: (Int) -> Unit,
) {
    val colors = LocalLinenColors.current
    val dividerColor = colors.hairline.copy(alpha = if (colors.isDark) 0.72f else 0.85f)
    val wheelHeight = WHEEL_ITEM_HEIGHT * VISIBLE_ROWS

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(wheelHeight)
            .drawBehind {
                val stroke = 0.75.dp.toPx()
                val topY = WHEEL_ITEM_HEIGHT.toPx()
                val bottomY = topY * 2f
                drawLine(
                    color = dividerColor,
                    start = Offset(0f, topY),
                    end = Offset(size.width, topY),
                    strokeWidth = stroke,
                )
                drawLine(
                    color = dividerColor,
                    start = Offset(0f, bottomY),
                    end = Offset(size.width, bottomY),
                    strokeWidth = stroke,
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CyclicNumberWheel(
                count = 24,
                initialValue = initialHour,
                onValueChange = onHourChange,
                modifier = Modifier.width(88.dp),
            )
            CyclicNumberWheel(
                count = 60,
                initialValue = initialMinute,
                onValueChange = onMinuteChange,
                modifier = Modifier.width(88.dp),
            )
        }
    }
}

@Composable
private fun CyclicNumberWheel(
    count: Int,
    initialValue: Int,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val scope = rememberCoroutineScope()

    // 使用足够大的循环列表将初始值定位在正中，支持顺滑无限循环滚动
    val totalVirtualItems = count * 400
    val startIndex = remember(count, initialValue) {
        val midBase = (totalVirtualItems / 2) - ((totalVirtualItems / 2) % count)
        midBase + initialValue.coerceIn(0, count - 1)
    }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = startIndex)
    val snapFling = rememberSnapFlingBehavior(lazyListState = listState)

    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val centeredIndex by remember(startIndex) {
        derivedStateOf {
            val layoutInfo = listState.layoutInfo
            val viewportCenter = (layoutInfo.viewportStartOffset + layoutInfo.viewportEndOffset) / 2
            layoutInfo.visibleItemsInfo
                .minByOrNull { item -> abs((item.offset + item.size / 2) - viewportCenter) }
                ?.index ?: startIndex
        }
    }

    LaunchedEffect(listState, count) {
        snapshotFlow { centeredIndex % count }
            .distinctUntilChanged()
            .drop(1)
            .collect { value ->
                haptics.tick()
                currentOnValueChange(value)
            }
    }

    LazyColumn(
        state = listState,
        flingBehavior = snapFling,
        contentPadding = PaddingValues(vertical = WHEEL_ITEM_HEIGHT),
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier.height(WHEEL_ITEM_HEIGHT * VISIBLE_ROWS),
    ) {
        items(count = totalVirtualItems, key = { it }) { index ->
            val value = index % count
            val isCentered = index == centeredIndex
            val distance = abs(index - centeredIndex).coerceAtMost(2)
            val textColor = if (isCentered) colors.ink else colors.tertiary
            val targetAlpha = when (distance) {
                0 -> 1f
                1 -> 0.68f
                else -> 0.30f
            }
            val targetScale = if (isCentered) 1f else 0.86f

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(WHEEL_ITEM_HEIGHT)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        if (!isCentered) {
                            scope.launch { listState.animateScrollToItem(index) }
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = value.toString().padStart(2, '0'),
                    color = textColor,
                    fontFamily = DisplayFontFamily,
                    fontSize = 23.sp,
                    fontWeight = if (isCentered) FontWeight.SemiBold else FontWeight.Normal,
                    style = LinenCobaltTypography.statFigure.copy(
                        fontSize = 23.sp,
                        lineHeight = 28.sp,
                    ),
                    modifier = Modifier.graphicsLayer {
                        alpha = targetAlpha
                        scaleX = targetScale
                        scaleY = targetScale
                    },
                )
            }
        }
    }
}
