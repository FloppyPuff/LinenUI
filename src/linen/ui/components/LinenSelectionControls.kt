package linen.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.DisplayFontFamily
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltSpacing
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.animateLinenColorAsState
import linen.ui.theme.rememberReducedMotion

/**
 * 连续圆角复选框（`LinenCheckbox`）：内置矢量对勾描边绘制动画。
 */
@Composable
fun LinenCheckbox(
    checked: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 22.dp,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val speed = rememberEffectiveMotionSpeed()
    val shape = ContinuousRoundedCornerShape(7.dp)

    val bgColor by animateLinenColorAsState(
        targetValue = when {
            checked && enabled -> colors.cobaltFill
            checked -> colors.tertiary
            else -> Color.Transparent
        },
        spatial = LinenMotion.Spatial.Micro,
        label = "checkboxBg",
    )
    val borderColor by animateLinenColorAsState(
        targetValue = when {
            checked -> bgColor
            enabled -> colors.tertiary.copy(alpha = 0.65f)
            else -> colors.hairline
        },
        spatial = LinenMotion.Spatial.Micro,
        label = "checkboxBorder",
    )
    val checkProgress by animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else LinenMotion.spatialSpring(LinenMotion.Spatial.Micro, speed),
        label = "checkTrim",
    )
    val checkColor = colors.onCobalt
    val fullPath = remember { Path() }
    val segmentPath = remember { Path() }
    val pathMeasure = remember { PathMeasure() }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(bgColor, shape)
            .border(1.5.dp, borderColor, shape),
        contentAlignment = Alignment.Center,
    ) {
        if (checkProgress > 0.02f) {
            Canvas(modifier = Modifier.size(size * 0.64f)) {
                fullPath.reset()
                fullPath.moveTo(this.size.width * 0.14f, this.size.height * 0.52f)
                fullPath.lineTo(this.size.width * 0.42f, this.size.height * 0.78f)
                fullPath.lineTo(this.size.width * 0.88f, this.size.height * 0.24f)

                pathMeasure.setPath(fullPath, false)
                segmentPath.reset()
                pathMeasure.getSegment(
                    startDistance = 0f,
                    stopDistance = pathMeasure.length * checkProgress.coerceIn(0f, 1f),
                    destination = segmentPath,
                    startWithMoveTo = true,
                )
                drawPath(
                    path = segmentPath,
                    color = checkColor,
                    style = Stroke(
                        width = 2.dp.toPx(),
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    ),
                )
            }
        }
    }
}

/**
 * 整行可点复选框行（`LinenCheckboxRow`）：完整 `toggleable(Role.Checkbox)` 无障碍语义。
 */
@Composable
fun LinenCheckboxRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    enabled: Boolean = true,
    hapticOnToggle: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = LinenCobaltSpacing.rowHeight)
            .linenPressHighlight(interactionSource)
            .toggleable(
                value = checked,
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.Checkbox,
                onValueChange = { next ->
                    if (hapticOnToggle) haptics.tick()
                    onCheckedChange(next)
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinenCheckbox(checked = checked, enabled = enabled)
        Spacer(Modifier.width(12.dp))
        Row(
            modifier = Modifier.weight(1f),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                color = if (enabled) colors.ink else colors.tertiary,
                style = LinenCobaltTypography.rowLabel,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!subtitle.isNullOrBlank()) {
                Spacer(Modifier.width(8.dp))
                Text(
                    text = subtitle,
                    color = colors.tertiary,
                    style = LinenCobaltTypography.rowSub,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * 圆点单选框（`LinenRadioButton`）。
 */
@Composable
fun LinenRadioButton(
    selected: Boolean,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    size: Dp = 22.dp,
) {
    val colors = LocalLinenColors.current
    val reducedMotion = rememberReducedMotion()
    val speed = rememberEffectiveMotionSpeed()
    val ringColor by animateLinenColorAsState(
        targetValue = when {
            selected && enabled -> colors.cobalt
            selected -> colors.tertiary
            enabled -> colors.tertiary.copy(alpha = 0.65f)
            else -> colors.hairline
        },
        spatial = LinenMotion.Spatial.Micro,
        label = "radioRing",
    )
    val dotScale by animateFloatAsState(
        targetValue = if (selected) 1f else 0f,
        animationSpec = if (reducedMotion) snap() else LinenMotion.spatialSpring(LinenMotion.Spatial.Micro, speed),
        label = "radioDot",
    )

    Box(
        modifier = modifier
            .size(size)
            .border(1.75.dp, ringColor, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (dotScale > 0.02f) {
            Canvas(modifier = Modifier.size(size * 0.50f)) {
                drawCircle(
                    color = ringColor,
                    radius = (this.size.minDimension / 2f) * dotScale.coerceIn(0f, 1.12f),
                )
            }
        }
    }
}

/**
 * 整行可点单选行（`LinenRadioRow`）：完整 `selectable(Role.RadioButton)` 无障碍语义。
 */
@Composable
fun LinenRadioRow(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingText: String? = null,
    enabled: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val haptics = LocalLinenHaptics.current
    val interactionSource = remember { MutableInteractionSource() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = LinenCobaltSpacing.rowHeight)
            .linenPressHighlight(interactionSource)
            .selectable(
                selected = selected,
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptics.segmentTick()
                    onClick()
                },
            )
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            color = if (enabled) colors.ink else colors.tertiary,
            style = LinenCobaltTypography.rowLabel,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!trailingText.isNullOrBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingText,
                color = colors.tertiary,
                style = LinenCobaltTypography.rowSub,
                maxLines = 1,
            )
        }
        Spacer(Modifier.width(12.dp))
        LinenRadioButton(selected = selected, enabled = enabled)
    }
}

/**
 * 提示小红点（`LinenBadgeDot`）。
 */
@Composable
fun LinenBadgeDot(
    modifier: Modifier = Modifier,
    size: Dp = 8.dp,
    color: Color = Color.Unspecified,
) {
    val colors = LocalLinenColors.current
    val resolved = if (color != Color.Unspecified) color else colors.danger
    Box(
        modifier = modifier
            .size(size)
            .background(resolved, CircleShape),
    )
}

/**
 * 数字未读角标气泡（`LinenCountBadge`）：等宽数字，超限自动展示 `99+`。
 */
@Composable
fun LinenCountBadge(
    count: Int,
    modifier: Modifier = Modifier,
    maxCount: Int = 99,
    containerColor: Color = Color.Unspecified,
    contentColor: Color = Color.Unspecified,
) {
    if (count <= 0) return
    val colors = LocalLinenColors.current
    val bg = if (containerColor != Color.Unspecified) containerColor else colors.danger
    val fg = if (contentColor != Color.Unspecified) contentColor else Color.White
    val text = if (count > maxCount) "$maxCount+" else count.toString()

    Box(
        modifier = modifier
            .defaultMinSize(minWidth = 20.dp, minHeight = 20.dp)
            .clip(LinenCobaltRadius.PillShape)
            .background(bg, LinenCobaltRadius.PillShape)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            color = fg,
            fontFamily = DisplayFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            style = LinenCobaltTypography.countPill,
            maxLines = 1,
        )
    }
}
