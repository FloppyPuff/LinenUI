package linen.ui.gallery

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import linen.ui.components.LinenFilterChipRow
import linen.ui.components.LinenGroupedCard
import linen.ui.components.LinenPill
import linen.ui.components.LinenPillTone
import linen.ui.components.LinenPrimaryButton
import linen.ui.components.LinenSearchBar
import linen.ui.components.LinenSecondaryButton
import linen.ui.components.LinenSliderRow
import linen.ui.components.LinenStatusBadge
import linen.ui.components.LinenStatusBadgeTone
import linen.ui.components.LinenSwitchRow
import linen.ui.components.LinenLineIcons
import linen.ui.theme.LinenCobaltTheme
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.LinenThemeMode
import linen.ui.theme.LocalLinenColors

@Composable
private fun LinenComponentPreviewSurface(
    colorScheme: LinenColorScheme,
    themeMode: LinenThemeMode,
) {
    LinenCobaltTheme(
        themeMode = themeMode,
        colorScheme = colorScheme,
        glassBlurEnabled = false,
        updateSystemBars = false,
    ) {
        val colors = LocalLinenColors.current
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.paper)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "${colorScheme.label} · ${if (colors.isDark) "深色" else "浅色"}",
                    style = LinenCobaltTypography.sectionHead,
                    color = colors.ink,
                )
                LinenStatusBadge(text = "120Hz", tone = LinenStatusBadgeTone.ACTIVE)
            }

            LinenSearchBar(query = "", onQueryChange = {})

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                LinenPill(text = "默认", tone = LinenPillTone.NEUTRAL)
                LinenPill(text = "强调", tone = LinenPillTone.COBALT)
                LinenPill(text = "成功", tone = LinenPillTone.SUCCESS)
                LinenPill(text = "警告", tone = LinenPillTone.DANGER)
            }

            LinenFilterChipRow(
                options = listOf("全部", "组件", "动效", "玻璃"),
                selectedIndices = setOf(1),
                onToggle = {},
            )

            LinenGroupedCard {
                LinenSwitchRow(
                    icon = LinenLineIcons.Palette,
                    label = "系统级主题开关",
                    checked = true,
                    onCheckedChange = {},
                )
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.cardDivider,
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                LinenSliderRow(
                    label = "透明度",
                    value = 0.72f,
                    valueRange = 0f..1f,
                    valueText = "72%",
                    onValueChange = {},
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LinenSecondaryButton(
                    text = "取消",
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
                LinenPrimaryButton(
                    text = "确定",
                    onClick = {},
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Preview(name = "Classic Light", showBackground = true, widthDp = 390)
@Composable
private fun PreviewClassicLight() {
    LinenComponentPreviewSurface(LinenColorScheme.CLASSIC, LinenThemeMode.LIGHT)
}

@Preview(
    name = "Classic Dark",
    showBackground = true,
    widthDp = 390,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PreviewClassicDark() {
    LinenComponentPreviewSurface(LinenColorScheme.CLASSIC, LinenThemeMode.DARK)
}

@Preview(name = "Christmas Light", showBackground = true, widthDp = 390)
@Composable
private fun PreviewChristmasLight() {
    LinenComponentPreviewSurface(LinenColorScheme.CHRISTMAS, LinenThemeMode.LIGHT)
}

@Preview(
    name = "Christmas Dark",
    showBackground = true,
    widthDp = 390,
    uiMode = Configuration.UI_MODE_NIGHT_YES,
)
@Composable
private fun PreviewChristmasDark() {
    LinenComponentPreviewSurface(LinenColorScheme.CHRISTMAS, LinenThemeMode.DARK)
}

@Preview(name = "Classic Light (fontScale 1.5x)", showBackground = true, widthDp = 390, fontScale = 1.5f)
@Composable
private fun PreviewClassicLargeFont() {
    LinenComponentPreviewSurface(LinenColorScheme.CLASSIC, LinenThemeMode.LIGHT)
}
