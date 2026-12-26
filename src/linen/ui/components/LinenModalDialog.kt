package linen.ui.components

import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.rememberTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenMotion
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.rememberReducedMotion

/**
 * Linen Cobalt 通用模态对话框。
 *
 * 动效与质感（双轨 LinenMotion）：
 * - 打开时卡片以 [LinenMotion.Spatial.Micro] 从 0.93x + 10dp 位移自然落位，遮罩/透明度走 [LinenMotion.Effects]；
 * - 关闭时空间以 [LinenMotion.Spatial.ContainerExit] 干脆收起，遮罩与内容在 35%–45% 周期内提前淡净；
 * - 系统移除动画全量退化为 `snap()`，即刻显隐不卡半透明。
 */
@Composable
fun LinenModalDialog(
    visible: Boolean,
    onDismissRequest: () -> Unit,
    title: String,
    modifier: Modifier = Modifier,
    dismissOnBackAndOutside: Boolean = true,
    dismissButton: (@Composable () -> Unit)? = null,
    confirmButton: @Composable () -> Unit,
    content: @Composable () -> Unit,
) {
    // 冷启动未打开过弹窗时直接短路，避免预建 updateTransition 与 5 路动画状态槽
    var hasEverOpened by remember { mutableStateOf(visible) }
    if (visible && !hasEverOpened) {
        hasEverOpened = true
    }
    if (!hasEverOpened) return

    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val effectiveSpeed = rememberEffectiveMotionSpeed()
    val motionOff = rememberReducedMotion()
    // 始终从 false 起步：首次打开也能完整播放进场动画（updateTransition 首次组合会直接落在终点）
    val transitionState = remember { MutableTransitionState(false) }
    transitionState.targetState = visible
    val transition = rememberTransition(transitionState, label = "linenModalDialog")

    val scrimAlphaState = transition.animateFloat(
        transitionSpec = {
            if (motionOff) {
                snap()
            } else if (targetState) {
                LinenMotion.Effects.enterSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.Micro,
                    ratio = 0.48f,
                )
            } else {
                LinenMotion.Effects.exitSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.ContainerExit,
                    ratio = 0.38f,
                )
            }
        },
        label = "dialogScrimAlpha",
    ) { shown -> if (shown) 1f else 0f }

    val cardScaleState = transition.animateFloat(
        transitionSpec = {
            if (motionOff) {
                snap()
            } else if (targetState) {
                LinenMotion.spatialSpec(LinenMotion.Spatial.Micro, effectiveSpeed)
            } else {
                LinenMotion.spatialSpec(LinenMotion.Spatial.ContainerExit, effectiveSpeed)
            }
        },
        label = "dialogCardScale",
    ) { shown -> if (shown || motionOff) 1f else 0.88f }

    val cardOffsetDpState = transition.animateFloat(
        transitionSpec = {
            if (motionOff) {
                snap()
            } else if (targetState) {
                LinenMotion.spatialSpec(
                    token = LinenMotion.Spatial.Micro,
                    preset = effectiveSpeed,
                    visibilityThreshold = LinenMotion.DP_VISIBILITY.value,
                )
            } else {
                LinenMotion.spatialSpec(
                    token = LinenMotion.Spatial.ContainerExit,
                    preset = effectiveSpeed,
                    visibilityThreshold = LinenMotion.DP_VISIBILITY.value,
                )
            }
        },
        label = "dialogCardOffsetY",
    ) { shown -> if (shown || motionOff) 0f else 16f }

    val cardAlphaState = transition.animateFloat(
        transitionSpec = {
            if (motionOff) {
                snap()
            } else if (targetState) {
                LinenMotion.Effects.enterSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.Micro,
                    ratio = 0.45f,
                )
            } else {
                LinenMotion.Effects.exitSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.ContainerExit,
                    ratio = 0.36f,
                )
            }
        },
        label = "dialogCardAlpha",
    ) { shown -> if (shown) 1f else 0f }

    val bodyAlphaState = transition.animateFloat(
        transitionSpec = {
            if (motionOff) {
                snap()
            } else if (targetState) {
                LinenMotion.Effects.enterSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.Micro,
                    ratio = 0.45f,

                )
            } else {
                LinenMotion.Effects.exitSpec(
                    preset = effectiveSpeed,
                    spatial = LinenMotion.Spatial.ContainerExit,
                    ratio = 0.35f,
                )
            }
        },
        label = "dialogBodyAlpha",
    ) { shown -> if (shown) 1f else 0f }

    val shouldMount by remember(visible) {
        derivedStateOf {
            visible || !transitionState.isIdle || transitionState.currentState ||
                scrimAlphaState.value > 0.005f || cardAlphaState.value > 0.005f
        }
    }
    if (!shouldMount) return

    val titleFocusRequester = remember { FocusRequester() }
    val cardSnapshotLayer = rememberGraphicsLayer()
    var cardSnapshotSize by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current
    LaunchedEffect(visible) {
        if (visible) {
            runCatching { titleFocusRequester.requestFocus() }
        }
    }

    BackHandler(enabled = visible) {
        if (dismissOnBackAndOutside) {
            onDismissRequest()
        }
    }

    val fallbackScrimOpacity = if (colors.isDark) 0.52f else 0.28f
    val glassScrimOpacity = if (colors.isDark) 0.38f else 0.16f
    val dialogContainerColor = colors.card
    val dialogBackdrop = LocalGlassBackdrop.current
    val useGlassDialog = dialogBackdrop != null &&
        LocalGlassBlurEnabled.current &&
        !motionOff &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

    Box(
        modifier = modifier
            .fillMaxSize()
            // 高于共享 BottomSheet 的 zIndex(40f)，确保从抽屉内打开的弹窗始终浮在最上层
            .zIndex(50f)
            .linenGlassScrim(
                backdrop = dialogBackdrop,
                blurRadiusDp = 22.dp,
                scrimColor = Color.Black,
                scrimMaxAlpha = glassScrimOpacity,
                fallbackScrimMaxAlpha = fallbackScrimOpacity,
                activeAlphaProvider = { scrimAlphaState.value },
            ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (visible) {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = strings.closeDialog,
                            onClick = { if (dismissOnBackAndOutside) onDismissRequest() },
                        )
                    } else {
                        Modifier
                    },
                )
                .systemBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (visible) {
                Column(
                    modifier = Modifier
                        .widthIn(max = 340.dp)
                        .fillMaxWidth()
                        .graphicsLayer {
                            val s = cardScaleState.value
                            scaleX = s
                            scaleY = s
                            translationY = cardOffsetDpState.value.dp.toPx()
                            alpha = cardAlphaState.value
                        }
                        .onSizeChanged { cardSnapshotSize = it }
                        .then(
                            if (useGlassDialog) {
                                Modifier.linenGlassSurface(
                                    shape = LinenCobaltRadius.DialogShape,
                                    preset = LinenGlassPreset.DIALOG,
                                    backdrop = dialogBackdrop,
                                    elevation = 20.dp,
                                    tintColor = dialogContainerColor,
                                )
                            } else {
                                Modifier
                                    .clip(LinenCobaltRadius.DialogShape)
                                    .background(dialogContainerColor)
                            },
                        )
                        .drawWithContent {
                            cardSnapshotLayer.record {
                                this@drawWithContent.drawContent()
                            }
                            drawLayer(cardSnapshotLayer)
                        }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Main)
                                down.consume()
                            }
                        }
                        .semantics { paneTitle = title }
                        .padding(24.dp),
                ) {
                    Text(
                        text = title,
                        color = colors.ink,
                        style = LinenCobaltTypography.cardTitle,
                        modifier = Modifier
                            .focusRequester(titleFocusRequester)
                            .focusable(),
                    )
                    Spacer(Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f, fill = false)
                            .verticalScroll(rememberScrollState())
                            .graphicsLayer { alpha = bodyAlphaState.value },
                    ) {
                        CompositionLocalProvider(
                            LocalOnCardSurface provides true,
                            LocalGlassBackdrop provides null,
                        ) {
                            content()
                        }
                    }
                    Spacer(Modifier.height(20.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = bodyAlphaState.value },
                        horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CompositionLocalProvider(
                            LocalOnCardSurface provides true,
                            LocalGlassBackdrop provides null,
                        ) {
                            if (dismissButton != null) {
                                dismissButton()
                                Spacer(Modifier.width(8.dp))
                            }
                            confirmButton()
                        }
                    }
                }
            } else if (cardSnapshotSize.width > 0 && cardSnapshotSize.height > 0) {
                val cardWidthDp = with(density) { cardSnapshotSize.width.toDp() }
                val cardHeightDp = with(density) { cardSnapshotSize.height.toDp() }
                Box(
                    modifier = Modifier
                        .size(cardWidthDp, cardHeightDp)
                        .graphicsLayer {
                            val s = cardScaleState.value
                            scaleX = s
                            scaleY = s
                            translationY = cardOffsetDpState.value.dp.toPx()
                            alpha = cardAlphaState.value
                        }
                        // 快照只含前景内容，退场时必须补回卡片底色，整体一起淡出，避免文字/数字悬空残影
                        .clip(LinenCobaltRadius.DialogShape)
                        .background(dialogContainerColor)
                        .drawBehind { drawLayer(cardSnapshotLayer) },
                )
            }
        }
    }
}
