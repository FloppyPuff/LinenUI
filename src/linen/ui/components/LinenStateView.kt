package linen.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import linen.ui.motion.motionAnchor
import linen.ui.motion.motionPressScale
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings

/**
 * 系统级空状态视图（`LinenEmptyState`）：
 * - 居中柔和微光图标徽章 + 克制标题与描述 + 可选胶囊主按钮；
 * - 传入 [actionAnchorKey] 时自动挂接 `motionAnchor` + `motionPressScale`，无缝接力容器变形展开创建页。
 */
@Composable
fun LinenEmptyState(
    icon: ImageVector,
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    actionAnchorKey: String? = null,
    compact: Boolean = false,
) {
    val colors = LocalLinenColors.current
    val shape = ContinuousRoundedCornerShape(if (compact) 20.dp else 24.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (compact) {
                    Modifier
                        .linenBentoCardSurface(shape = shape, elevation = 10.dp)
                        .padding(horizontal = 20.dp, vertical = 28.dp)
                } else {
                    Modifier.padding(horizontal = 28.dp, vertical = 48.dp)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(LocalOnCardSurface provides (compact || LocalOnCardSurface.current)) {
        Box(
            modifier = Modifier
                .size(if (compact) 48.dp else 60.dp)
                .background(colors.well, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.secondary,
                modifier = Modifier.size(if (compact) 22.dp else 26.dp),
            )
        }
        Spacer(Modifier.height(if (compact) 12.dp else 16.dp))
        Text(
            text = title,
            color = colors.ink,
            style = LinenCobaltTypography.cardTitle.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = description,
                color = colors.secondary,
                style = LinenCobaltTypography.body,
                textAlign = TextAlign.Center,
            )
        }
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Spacer(Modifier.height(if (compact) 16.dp else 20.dp))
            val btnModifier = if (actionAnchorKey != null) {
                Modifier
                    .motionAnchor(
                        key = actionAnchorKey,
                        cornerRadiusDp = 999f,
                        surfaceColor = colors.invertedBg,
                        accentColor = colors.cobalt,
                    )
                    .motionPressScale(pressedScale = 0.96f)
            } else {
                Modifier
            }
            LinenPrimaryButton(
                text = actionLabel,
                style = LinenPrimaryButtonStyle.PILL,
                onClick = onActionClick,
                modifier = btnModifier,
            )
        }
        }
    }
}

/**
 * 系统级错误状态视图（`LinenErrorState`）：柔和警示圆徽 + 可读错误说明 + 重试操作。
 */
@Composable
fun LinenErrorState(
    title: String,
    modifier: Modifier = Modifier,
    description: String? = null,
    retryLabel: String? = null,
    onRetry: (() -> Unit)? = null,
    compact: Boolean = false,
) {
    val colors = LocalLinenColors.current
    val resolvedRetryLabel = retryLabel ?: LocalLinenStrings.current.retry
    val shape = ContinuousRoundedCornerShape(if (compact) 20.dp else 24.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (compact) {
                    Modifier
                        .linenBentoCardSurface(shape = shape, elevation = 10.dp)
                        .padding(horizontal = 20.dp, vertical = 28.dp)
                } else {
                    Modifier.padding(horizontal = 28.dp, vertical = 48.dp)
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CompositionLocalProvider(LocalOnCardSurface provides (compact || LocalOnCardSurface.current)) {
        Box(
            modifier = Modifier
                .size(if (compact) 48.dp else 60.dp)
                .background(colors.dangerSoft, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = LinenLineIcons.AlertCircle,
                contentDescription = null,
                tint = colors.danger,
                modifier = Modifier.size(if (compact) 22.dp else 26.dp),
            )
        }
        Spacer(Modifier.height(if (compact) 12.dp else 16.dp))
        Text(
            text = title,
            color = colors.ink,
            style = LinenCobaltTypography.cardTitle.copy(fontWeight = FontWeight.SemiBold),
            textAlign = TextAlign.Center,
        )
        if (!description.isNullOrBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = description,
                color = colors.secondary,
                style = LinenCobaltTypography.body,
                textAlign = TextAlign.Center,
            )
        }
        if (onRetry != null) {
            Spacer(Modifier.height(if (compact) 16.dp else 20.dp))
            LinenSecondaryButton(
                text = resolvedRetryLabel,
                onClick = onRetry,
            )
        }
        }
    }
}
