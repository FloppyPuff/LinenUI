package linen.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.animateLinenColorAsState
import linen.ui.theme.rememberReducedMotion
import java.time.LocalDate
import java.time.YearMonth
import kotlin.math.roundToInt

private const val CALENDAR_GRID_CELL_COUNT = 42
private val CalendarDayCellShape = ContinuousRoundedCornerShape(11.dp)

/**
 * 生成以周一为首列的 6 行月历日期（固定 42 格，含前后月补位日期）。
 * 固定 6 行可避免切换月份时弹窗高度跳动。
 */
internal fun buildMonthCalendarDates(yearMonth: YearMonth): List<LocalDate> {
    val firstOfMonth = yearMonth.atDay(1)
    val leadingOffset = firstOfMonth.dayOfWeek.value - 1 // DayOfWeek.MONDAY.value == 1
    val gridStart = firstOfMonth.minusDays(leadingOffset.toLong())
    return List(CALENDAR_GRID_CELL_COUNT) { index ->
        gridStart.plusDays(index.toLong())
    }
}

/**
 * Linen Cobalt 风格日期选择弹窗：
 * - 复用 [LinenModalDialog] 的统一 24dp 连续圆角卡片、遮罩与进出场动效；
 * - 周一为首列的 6×7 月历网格，选中日期为钴蓝连续圆角块，今日为柔紫底 + 细描边；
 * - 点击月份标题切换「年 / 月份」快速选择，支持跨年、跨月与一键回到今天；
 * - 与时间滚轮弹窗一致，保持取消 / 确定双按钮与触感反馈。
 */
/** 纯 JVM 可测的日期可选范围判定。 */
internal fun isDateInSelectableRange(
    date: LocalDate,
    minDate: LocalDate?,
    maxDate: LocalDate?,
): Boolean {
    if (minDate != null && date.isBefore(minDate)) return false
    if (maxDate != null && date.isAfter(maxDate)) return false
    return true
}

@Composable
fun LinenDatePickerDialog(
    visible: Boolean,
    title: String,
    initialDate: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    minDate: LocalDate? = null,
    maxDate: LocalDate? = null,
) {
    val haptics = LocalLinenHaptics.current
    val strings = LocalLinenStrings.current
    var selectedDate by remember { mutableStateOf(initialDate) }
    var displayedMonth by remember { mutableStateOf(YearMonth.from(initialDate)) }
    var showMonthYearPicker by remember { mutableStateOf(false) }
    var today by remember { mutableStateOf(LocalDate.now()) }

    val hasValidRange = minDate == null || maxDate == null || !minDate.isAfter(maxDate)
    val canConfirm = hasValidRange && isDateInSelectableRange(selectedDate, minDate, maxDate)

    LaunchedEffect(visible) {
        if (visible) {
            today = LocalDate.now()
            val clamped = when {
                !hasValidRange -> initialDate
                minDate != null && initialDate.isBefore(minDate) -> minDate
                maxDate != null && initialDate.isAfter(maxDate) -> maxDate
                else -> initialDate
            }
            selectedDate = clamped
            displayedMonth = YearMonth.from(clamped)
            showMonthYearPicker = false
        }
    }

    LinenModalDialog(
        visible = visible,
        onDismissRequest = onDismiss,
        title = title,
        dismissButton = {
            LinenSecondaryButton(
                text = strings.cancel,
                hapticOnClick = false,
                onClick = {
                    haptics.click()
                    onDismiss()
                },
            )
        },
        confirmButton = {
            LinenPrimaryButton(
                text = strings.confirm,
                enabled = canConfirm,
                hapticOnClick = false,
                onClick = {
                    haptics.confirm()
                    onConfirm(selectedDate)
                },
            )
        },
    ) {
        LinenDatePickerBody(
            displayedMonth = displayedMonth,
            selectedDate = selectedDate,
            today = today,
            minDate = minDate,
            maxDate = maxDate,
            showMonthYearPicker = showMonthYearPicker,
            onToggleMonthYearPicker = {
                showMonthYearPicker = !showMonthYearPicker
            },
            onShiftMonth = { delta ->
                displayedMonth = displayedMonth.plusMonths(delta)
            },
            onShiftYear = { delta ->
                displayedMonth = displayedMonth.plusYears(delta)
            },
            onSelectMonth = { month ->
                displayedMonth = YearMonth.of(displayedMonth.year, month)
                showMonthYearPicker = false
            },
            onSelectDate = { date ->
                selectedDate = date
                val targetMonth = YearMonth.from(date)
                if (targetMonth != displayedMonth) {
                    displayedMonth = targetMonth
                }
            },
            onJumpToday = {
                if (isDateInSelectableRange(today, minDate, maxDate)) {
                    selectedDate = today
                    displayedMonth = YearMonth.from(today)
                    showMonthYearPicker = false
                } else {
                    haptics.reject()
                }
            },
        )
    }
}

@Composable
private fun LinenDatePickerBody(
    displayedMonth: YearMonth,
    selectedDate: LocalDate,
    today: LocalDate,
    minDate: LocalDate?,
    maxDate: LocalDate?,
    showMonthYearPicker: Boolean,
    onToggleMonthYearPicker: () -> Unit,
    onShiftMonth: (Long) -> Unit,
    onShiftYear: (Long) -> Unit,
    onSelectMonth: (Int) -> Unit,
    onSelectDate: (LocalDate) -> Unit,
    onJumpToday: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val reducedMotion = rememberReducedMotion()

    AnimatedContent(
        targetState = showMonthYearPicker,
        transitionSpec = {
            if (reducedMotion) {
                fadeIn(tween(LinenMotion.REDUCED_MOTION_FADE_MS)) togetherWith
                    fadeOut(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
            } else {
                (fadeIn(LinenMotion.Effects.enterSpec(effectiveSpeed, LinenMotion.Spatial.Compact)) +
                    scaleIn(
                        initialScale = 0.96f,
                        animationSpec = LinenMotion.spatialSpec(LinenMotion.Spatial.Compact, effectiveSpeed),
                    )) togetherWith
                    (fadeOut(LinenMotion.Effects.exitSpec(effectiveSpeed, LinenMotion.Spatial.Compact)) +
                        scaleOut(
                            targetScale = 0.96f,
                            animationSpec = LinenMotion.spatialSpec(LinenMotion.Spatial.Compact, effectiveSpeed),
                        )) using SizeTransform(clip = false) { _, _ ->
                    LinenMotion.spatialSpecIntSize(LinenMotion.Spatial.Compact, effectiveSpeed)
                }
            }
        },
        modifier = Modifier.fillMaxWidth(),
        label = "datePickerModeSwap",
    ) { pickerMode ->
        Column(modifier = Modifier.fillMaxWidth()) {
        if (pickerMode) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CalendarNavButton(
                    icon = LinenLineIcons.ChevronLeft,
                    contentDescription = strings.previousYear,
                    onClick = { onShiftYear(-1L) },
                )
                Spacer(Modifier.width(8.dp))
                AnimatedContent(
                    targetState = displayedMonth.year,
                    transitionSpec = {
                        if (reducedMotion) {
                            fadeIn(tween(LinenMotion.REDUCED_MOTION_FADE_MS)) togetherWith
                                fadeOut(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
                        } else {
                            val dir = if (targetState >= initialState) 1 else -1
                            (slideInHorizontally(
                                initialOffsetX = { (it * 0.24f * dir).roundToInt() },
                                animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
                            ) + fadeIn(LinenMotion.Effects.enterSpec(effectiveSpeed, LinenMotion.Spatial.Compact))) togetherWith
                                (slideOutHorizontally(
                                    targetOffsetX = { (-it * 0.24f * dir).roundToInt() },
                                    animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
                                ) + fadeOut(LinenMotion.Effects.exitSpec(effectiveSpeed, LinenMotion.Spatial.Compact)))
                        }
                    },
                    modifier = Modifier.weight(1f),
                    label = "datePickerYearHeader",
                ) { year ->
                    Text(
                        text = strings.formatYear(year),
                        color = colors.ink,
                        style = LinenCobaltTypography.optionTitle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.width(8.dp))
                CalendarNavButton(
                    icon = LinenLineIcons.ChevronRight,
                    contentDescription = strings.nextYear,
                    onClick = { onShiftYear(1L) },
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (row in 0 until 4) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (col in 0 until 3) {
                            val month = row * 3 + col + 1
                            val isSelected = selectedDate.year == displayedMonth.year &&
                                selectedDate.monthValue == month
                            val isCurrentMonth = today.year == displayedMonth.year &&
                                today.monthValue == month
                            val interaction = remember { MutableInteractionSource() }
                            val bg by animateLinenColorAsState(
                                when {
                                    isSelected -> colors.cobaltFill
                                    isCurrentMonth -> colors.cobaltSoft
                                    else -> colors.fieldFill
                                },
                                label = "monthCellBg_$month",
                            )
                            val fg by animateLinenColorAsState(
                                when {
                                    isSelected -> colors.onCobalt
                                    isCurrentMonth -> colors.cobalt
                                    else -> colors.ink
                                },
                                label = "monthCellFg_$month",
                            )
                            val border by animateLinenColorAsState(
                                when {
                                    isSelected -> colors.cobaltFill
                                    isCurrentMonth -> colors.cobaltRest
                                    else -> colors.hairline
                                },
                                label = "monthCellBorder_$month",
                            )
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(40.dp)
                                    .linenPressScale(interaction, pressedScale = 0.95f)
                                    .background(bg, LinenCobaltRadius.FieldShape)
                                    .border(0.75.dp, border, LinenCobaltRadius.FieldShape)
                                    .semantics { selected = isSelected }
                                    .clickable(
                                        interactionSource = interaction,
                                        indication = null,
                                        role = Role.RadioButton,
                                    ) {
                                        haptics.tick()
                                        onSelectMonth(month)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = strings.formatMonth(month),
                                    color = fg,
                                    style = LinenCobaltTypography.optionTitle.copy(
                                        fontSize = 14.sp,
                                        fontWeight = if (isSelected || isCurrentMonth) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Medium
                                        },
                                    ),
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CalendarNavButton(
                    icon = LinenLineIcons.ChevronLeft,
                    contentDescription = strings.previousMonth,
                    onClick = { onShiftMonth(-1L) },
                )
                Spacer(Modifier.width(1.dp))
                val headerInteraction = remember { MutableInteractionSource() }
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .linenPressScale(headerInteraction, pressedScale = 0.97f)
                        .clip(LinenCobaltRadius.FieldShape)
                        .background(colors.fieldFill)
                        .clickable(
                            interactionSource = headerInteraction,
                            indication = null,
                            role = Role.Button,
                        ) {
                            haptics.click()
                            onToggleMonthYearPicker()
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AnimatedContent(
                        targetState = displayedMonth,
                        transitionSpec = {
                            if (reducedMotion) {
                                fadeIn(tween(LinenMotion.REDUCED_MOTION_FADE_MS)) togetherWith
                                    fadeOut(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
                            } else {
                                val dir = if (targetState >= initialState) 1 else -1
                                (slideInHorizontally(
                                    initialOffsetX = { (it * 0.22f * dir).roundToInt() },
                                    animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
                                ) + fadeIn(LinenMotion.Effects.enterSpec(effectiveSpeed, LinenMotion.Spatial.Compact))) togetherWith
                                    (slideOutHorizontally(
                                        targetOffsetX = { (-it * 0.22f * dir).roundToInt() },
                                        animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
                                    ) + fadeOut(LinenMotion.Effects.exitSpec(effectiveSpeed, LinenMotion.Spatial.Compact)))
                            }
                        },
                        label = "datePickerMonthTitle",
                    ) { monthState ->
                        Text(
                            text = strings.formatYearMonth(monthState.year, monthState.monthValue),
                            color = colors.ink,
                            style = LinenCobaltTypography.optionTitle,
                            maxLines = 1,
                        )
                    }
                    Spacer(Modifier.width(4.dp))
                    Icon(
                        imageVector = LinenLineIcons.ChevronDown,
                        contentDescription = null,
                        tint = colors.secondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
                Spacer(Modifier.width(1.dp))
                CalendarNavButton(
                    icon = LinenLineIcons.ChevronRight,
                    contentDescription = strings.nextMonth,
                    onClick = { onShiftMonth(1L) },
                )
            }

            Spacer(Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                strings.weekdayShortLabels.forEach { label ->
                    Text(
                        text = label,
                        color = colors.tertiary,
                        style = LinenCobaltTypography.caption.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                        ),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(Modifier.height(2.dp))

            AnimatedContent(
                targetState = displayedMonth,
                transitionSpec = {
                    if (reducedMotion) {
                        fadeIn(tween(LinenMotion.REDUCED_MOTION_FADE_MS)) togetherWith
                            fadeOut(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
                    } else {
                        val dir = if (targetState >= initialState) 1 else -1
                        (slideInHorizontally(
                            initialOffsetX = { (it * 0.24f * dir).roundToInt() },
                            animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
                        ) + fadeIn(LinenMotion.Effects.enterSpec(effectiveSpeed, LinenMotion.Spatial.Compact))) togetherWith
                            (slideOutHorizontally(
                                targetOffsetX = { (-it * 0.24f * dir).roundToInt() },
                                animationSpec = LinenMotion.spatialSpecIntOffset(LinenMotion.Spatial.Compact, effectiveSpeed),
                            ) + fadeOut(LinenMotion.Effects.exitSpec(effectiveSpeed, LinenMotion.Spatial.Compact)))
                    }
                },
                label = "datePickerMonthGrid",
            ) { monthState ->
                val gridDates = remember(monthState) { buildMonthCalendarDates(monthState) }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    for (row in 0 until 6) {
                        Row(modifier = Modifier.fillMaxWidth()) {
                            for (col in 0 until 7) {
                                val date = gridDates[row * 7 + col]
                                val enabled = isDateInSelectableRange(date, minDate, maxDate)
                                CalendarDayCell(
                                    date = date,
                                    inDisplayedMonth = date.year == monthState.year &&
                                        date.monthValue == monthState.monthValue,
                                    selected = date == selectedDate,
                                    today = date == today,
                                    weekend = date.dayOfWeek.value >= 6,
                                    enabled = enabled,
                                    onClick = { onSelectDate(date) },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${strings.formatFullDate(selectedDate.year, selectedDate.monthValue, selectedDate.dayOfMonth)} · " +
                        strings.weekdayFullLabel(selectedDate.dayOfWeek.value),
                    color = colors.ink,
                    style = LinenCobaltTypography.rowSub.copy(fontWeight = FontWeight.Medium),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(8.dp))
                LinenPill(
                    text = strings.today,
                    tone = LinenPillTone.COBALT,
                    onClick = {
                        haptics.tick()
                        onJumpToday()
                    },
                )
            }
        }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    inDisplayedMonth: Boolean,
    selected: Boolean,
    today: Boolean,
    weekend: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    val interaction = remember { MutableInteractionSource() }
    val todayInMonth = today && inDisplayedMonth
    val bg by animateLinenColorAsState(
        when {
            selected -> colors.cobaltFill
            todayInMonth -> colors.cobaltSoft
            else -> Color.Transparent
        },
        label = "dayCellBg",
    )
    val border = when {
        selected -> Color.Transparent
        todayInMonth -> colors.cobaltRest
        else -> Color.Transparent
    }
    val textColor by animateLinenColorAsState(
        when {
            selected -> colors.onCobalt
            !enabled -> colors.tertiary.copy(alpha = 0.28f)
            !inDisplayedMonth -> colors.tertiary.copy(alpha = 0.42f)
            todayInMonth -> colors.cobalt
            weekend -> colors.secondary
            else -> colors.ink
        },
        label = "dayCellFg",
    )
    val fontWeight = if (selected || todayInMonth) FontWeight.SemiBold else FontWeight.Medium

    Box(
        modifier = modifier
            .height(48.dp)
            .semantics {
                this.selected = selected
                this.contentDescription = strings.formatDateDescription(
                    date.year,
                    date.monthValue,
                    date.dayOfMonth,
                    strings.weekdayFullLabel(date.dayOfWeek.value),
                    todayInMonth,
                )
            }
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptics.tick()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .linenPressScale(interaction, pressedScale = 0.90f, enabled = enabled)
                .background(bg, CalendarDayCellShape)
                .then(
                    if (border != Color.Transparent) {
                        Modifier.border(0.75.dp, border, CalendarDayCellShape)
                    } else {
                        Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                color = textColor,
                fontFamily = DisplayFontFamily,
                fontSize = 14.sp,
                lineHeight = 18.sp,
                fontWeight = fontWeight,
                style = LinenCobaltTypography.countPill.copy(
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    fontWeight = fontWeight,
                ),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun CalendarNavButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .clickable(
                interactionSource = interaction,
                indication = null,
                role = Role.Button,
            ) {
                haptics.click()
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .linenPressScale(interaction, pressedScale = 0.90f)
                .clip(CircleShape)
                .background(colors.fieldFill)
                .border(0.75.dp, colors.hairline, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = colors.ink,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
