package linen.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenMotion
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.animateLinenColorAsState

/**
 * 过滤 / 标签胶囊芯片（`LinenChip`）：
 * - 统一 `PillShape`、平滑底色/描边/前景色动画与零分配按压反馈；
 * - 支持可选前缀图标、删除/关闭动作与无障碍 `selected` 语义。
 */
@Composable
fun LinenChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    leadingIcon: ImageVector? = null,
    onRemove: (() -> Unit)? = null,
    enabled: Boolean = true,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    val interaction = remember { MutableInteractionSource() }
    val shape = LinenCobaltRadius.PillShape
    val onCard = LocalOnCardSurface.current

    val targetBg = when {
        !enabled -> colors.well.copy(alpha = 0.55f)
        selected -> colors.cardActionAccentBg
        onCard -> colors.cardActionNeutralBg
        else -> colors.card
    }
    val targetBorder = when {
        !enabled -> Color.Transparent
        !LocalGlassButtonsEnabled.current -> Color.Transparent
        selected && colors.isDark -> colors.cobalt.copy(alpha = 0.20f)
        selected -> colors.cobaltRest.copy(alpha = 0.60f)
        colors.isDark -> Color.White.copy(alpha = 0.07f)
        else -> Color.Black.copy(alpha = 0.075f)
    }
    val targetFg = when {
        !enabled -> colors.tertiary
        selected -> colors.cardActionAccentFg
        else -> colors.ink
    }

    val bg by animateLinenColorAsState(targetBg, LinenMotion.Spatial.Micro, label = "chipBg")
    val border by animateLinenColorAsState(targetBorder, LinenMotion.Spatial.Micro, label = "chipBorder")
    val fg by animateLinenColorAsState(targetFg, LinenMotion.Spatial.Micro, label = "chipFg")

    Row(
        modifier = modifier
            .heightIn(min = 34.dp)
            .linenPressScale(interaction, pressedScale = 0.96f, enabled = enabled)
            .clip(shape)
            .background(bg, shape)
            .then(
                if (border != Color.Transparent) {
                    Modifier.border(if (colors.isDark) 0.5.dp else 0.55.dp, border, shape)
                } else {
                    Modifier
                },
            )
            .toggleable(
                value = selected,
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                role = Role.Checkbox,
                onValueChange = {
                    haptics.segmentTick()
                    onClick()
                },
            )
            .padding(
                start = if (leadingIcon != null) 10.dp else 13.dp,
                end = if (onRemove != null) 8.dp else 13.dp,
                top = 6.dp,
                bottom = 6.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(5.dp))
        }
        Text(
            text = label,
            color = fg,
            style = LinenCobaltTypography.countPill.copy(
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (onRemove != null) {
            Spacer(Modifier.width(5.dp))
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .clip(shape)
                    .background(fg.copy(alpha = 0.12f))
                    .clickable(enabled = enabled, role = Role.Button) {
                        haptics.tick()
                        onRemove()
                    }
                    .semantics { contentDescription = strings.formatRemoveLabel(label) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = LinenLineIcons.Close,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(10.dp),
                )
            }
        }
    }
}

/**
 * 横向可滚动过滤芯片条（`LinenFilterChipRow`）。
 */
@Composable
fun LinenFilterChipRow(
    options: List<String>,
    selectedIndices: Set<Int>,
    onToggle: (Int) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 0.dp),
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(contentPadding),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        options.forEachIndexed { index, label ->
            LinenChip(
                label = label,
                selected = index in selectedIndices,
                onClick = { onToggle(index) },
            )
        }
    }
}
