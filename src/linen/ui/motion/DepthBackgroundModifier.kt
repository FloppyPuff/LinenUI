package linen.ui.motion

import android.os.Build
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput

private val DepthScrimLight = Color(0xFF0F1115)
private val DepthScrimDark = Color(0xFF000000)

/**
 * 单节点实例级模糊效果缓存：
 * Z=0 与 Z=1 在双层栈并发退场时各自持有独立实例，按量化后的 `blurPx` 复用 `BlurEffect`，
 * 避免每帧重复分配 RenderEffect 对象，静止态（`blurPx < 0.5f`）立即返回 `null` 释放 GPU 资源。
 */
private class DepthBlurCache {
    private var lastHalfDp: Int = 0
    private var lastDensity: Float = -1f
    private var cachedEffect: RenderEffect? = null

    fun resolve(blurDp: Float, density: Float): RenderEffect? {
        if (!blurDp.isFinite() || !density.isFinite() || density <= 0f) {
            clear()
            return null
        }
        // 0.5dp 量化（较 0.25dp 减半全屏 BlurEffect 创建次数）并校验 density 防 DPI 切换复用错像素
        val halfDp = (blurDp * 2f).toInt().coerceAtLeast(0)
        val blurPx = (halfDp / 2f) * density
        if (halfDp == 0 || blurPx < 0.5f) {
            clear()
            return null
        }
        val existing = cachedEffect
        if (existing != null && lastHalfDp == halfDp && lastDensity == density) {
            return existing
        }
        val created = BlurEffect(blurPx, blurPx, TileMode.Clamp)
        lastHalfDp = halfDp
        lastDensity = density
        cachedEffect = created
        return created
    }

    fun clear() {
        lastHalfDp = 0
        lastDensity = -1f
        cachedEffect = null
    }
}

/**
 * 根级母页与悬浮底栏同步景深退场修饰符（120Hz 零重组，仅负责缩放 + 实时高斯模糊）：
 * - 压暗遮罩已剥离至独立 100% 全屏 [DepthScrimOverlay]，杜绝底层缩放时四周露白边与硬边矩形灰块；
 * - Android 12+（API 31+）在浅色/深色双模式下均启用 `0..18dp`（`0.25dp` 量化）实时高斯模糊 + `TileMode.Clamp`；
 * - 静止态（`p <= 0.001f`）、减弱动态效果或上层完全静止遮蔽期严格置 `renderEffect = null`，零常驻离屏开销。
 */
@Composable
fun Modifier.depthBackgroundTransition(
    depthProgressProvider: () -> Float,
    reducedMotion: Boolean,
    isOccludedProvider: () -> Boolean = { false },
): Modifier {
    val blurCache = remember { DepthBlurCache() }
    DisposableEffect(blurCache) {
        onDispose { blurCache.clear() }
    }
    return this.graphicsLayer {
        val p = depthProgressProvider().coerceIn(0f, 1f)
        if (p <= 0.001f || reducedMotion || isOccludedProvider()) {
            scaleX = 1f
            scaleY = 1f
            blurCache.clear()
            renderEffect = null
            return@graphicsLayer
        }
        val scale = ContainerMotionTokens.computeDepthScale(p)
        scaleX = scale
        scaleY = scale

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val blurDp = ContainerMotionTokens.computeDepthBlurDp(p)
            renderEffect = blurCache.resolve(blurDp = blurDp, density = density)
        } else {
            blurCache.clear()
            renderEffect = null
        }
    }
}

/**
 * 100% 铺满全屏的独立景深压暗层（零缩放、零触摸拦截、零重组）：
 * - 放置于 Z=0 与 Z=1 之间及 Z=1 与 Z=2 之间，确保压暗层始终覆盖整屏，绝不随底层深度缩放露出白边；
 * - `p <= 0.001f`、`reducedMotion` 或上层全屏静止遮蔽时直接跳过绘制，零过度绘制开销。
 */
@Composable
fun DepthScrimOverlay(
    depthProgressProvider: () -> Float,
    isDark: Boolean,
    reducedMotion: Boolean,
    isOccludedProvider: () -> Boolean = { false },
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                if (reducedMotion || isOccludedProvider()) return@drawBehind
                val p = depthProgressProvider().coerceIn(0f, 1f)
                if (p <= 0.001f) return@drawBehind
                val scrimAlpha = ContainerMotionTokens.computeDepthScrimAlpha(p, isDark)
                if (scrimAlpha > 0.001f) {
                    drawRect(
                        color = (if (isDark) DepthScrimDark else DepthScrimLight).copy(alpha = scrimAlpha),
                    )
                }
            },
    )
}

/**
 * 底层母页触摸隔离修饰符：
 * - 展开与高位收起阶段拦截底层母页及底栏的触摸事件，杜绝穿透误触；
 * - 收起态立即放行，允许用户高频连点抢占新卡片或新设置项。
 */
fun Modifier.blockUnderlyingTouches(
    shouldBlockProvider: () -> Boolean,
): Modifier = this.pointerInput(Unit) {
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent(PointerEventPass.Initial)
            if (shouldBlockProvider()) {
                event.changes.forEach { change ->
                    if (!change.isConsumed) {
                        change.consume()
                    }
                }
            }
        }
    }
}
