package linen.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Canvas as ComposeCanvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageBitmapConfig
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.CanvasDrawScope
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import linen.ui.motion.MotionSpeedPreset
import linen.ui.motion.rememberEffectiveMotionSpeed
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.LocalColorScheme
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * 告知 3-Tab 主页面底层是否启用了圣诞夹心飘雪层：
 * 为 `true` 时，主页面根容器将背景设为透明，让背景主雪层在暖纸底与白色卡片间隙之间自然穿行，绝不压住卡片文字。
 */
val LocalChristmasSnowBackdropActive = staticCompositionLocalOf { false }

enum class ChristmasSnowLayer {
    /** 位于暖纸画布与白色卡片之间：承载全部细雪点、柔光绒雪、香槟金菱星与极细六角雪花，完全不遮字。 */
    BACKGROUND,
    /** 位于最顶层悬浮底栏之上：仅 4 颗极柔失焦大雪点 + 浅色模式底部深绿胶囊区间 3 颗纯白反差微粒。 */
    FOREGROUND,
}

/**
 * 双层夹心飘雪共享时钟与微风场控制器：
 * - 前/背景两层共用同一帧循环与同一风场状态，杜绝重复驱动；
 * - 切 Tab 横向滑动时自动给共享微风场施加柔和反向惯性推力；
 * - 停留在高密度「课表」页时适度收敛网格主体区密度，顶部留白区保留完整雪幕氛围。
 */
@Stable
class ChristmasSnowController internal constructor() {
    var isActive by mutableFloatStateOf(0f)
        internal set
    var elapsedSeconds by mutableFloatStateOf(0f)
        internal set
    var windOffsetDp by mutableFloatStateOf(0f)
        internal set
    var scheduleCalmFactor by mutableFloatStateOf(0f)
        internal set
}

@Composable
fun rememberChristmasSnowController(
    enabled: Boolean,
    horizontalPageProvider: () -> Float,
    scheduleTabIndex: Int = 1,
): ChristmasSnowController {
    val reducedMotion = rememberReducedMotion()
    val speedPreset = rememberEffectiveMotionSpeed()
    val lifecycleOwner = LocalLifecycleOwner.current
    val controller = remember { ChristmasSnowController() }
    val active = enabled && !reducedMotion
    SideEffect {
        controller.isActive = if (active) 1f else 0f
    }

    val speedFactor = when (speedPreset) {
        MotionSpeedPreset.SNAPPY -> 1.15f
        MotionSpeedPreset.SMOOTH -> 1.0f
        MotionSpeedPreset.ELEGANT -> 0.78f
    }

    LaunchedEffect(active, lifecycleOwner, speedFactor) {
        if (!active) return@LaunchedEffect
        var lastPage = horizontalPageProvider()
        var windVelocityDp = 0f
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var lastFrameNanos = withFrameNanos { it }
            while (true) {
                val frameNanos = withFrameNanos { it }
                val dt = ((frameNanos - lastFrameNanos).coerceIn(0L, 50_000_000L) / 1_000_000_000f)
                lastFrameNanos = frameNanos

                controller.elapsedSeconds += dt * speedFactor

                // 切 Tab 横向滑动给风场注入柔和反向惯性推力，随后空气阻尼柔缓回稳
                val currentPage = horizontalPageProvider()
                val pageDelta = (currentPage - lastPage).coerceIn(-1.2f, 1.2f)
                lastPage = currentPage
                if (abs(pageDelta) > 0.0005f) {
                    windVelocityDp = (windVelocityDp - pageDelta * 310f).coerceIn(-260f, 260f)
                }
                windVelocityDp *= exp(-2.6f * dt)
                controller.windOffsetDp += windVelocityDp * dt

                val distToSchedule = abs(currentPage - scheduleTabIndex.toFloat())
                controller.scheduleCalmFactor = (1f - distToSchedule).coerceIn(0f, 1f)
            }
        }
    }

    return controller
}

/**
 * 圣诞双层夹心 120Hz 绒雪渲染层（定稿版）：
 * - 离线预烘焙 8 张 `ImageBitmap` 纹理（单色中心最实→边缘 0 绒雪，零水环、零每帧分配、零 Offscreen FBO）；
 * - 深色模式前景层绝不绘制锐利小白点或具象雪花，仅保留 4 颗极柔失焦大雪点，文字零噪点；
 * - 浅色模式背景存在感温和上调 ~22%，并在底部深墨绿底栏区间限定 3 颗纯白反差微粒轻掠。
 */
@Composable
fun ChristmasSnowField(
    controller: ChristmasSnowController,
    layer: ChristmasSnowLayer,
    modifier: Modifier = Modifier,
) {
    if (controller.isActive < 0.5f) return

    val colors = LocalLinenColors.current
    val scheme = LocalColorScheme.current
    val density = LocalDensity.current
    val isDark = colors.isDark
    val sprites = remember(isDark, scheme, density.density) {
        bakeSnowSpriteAtlas(isDark = isDark, scheme = scheme, density = density)
    }
    val particles = remember(layer) {
        when (layer) {
            ChristmasSnowLayer.BACKGROUND -> buildBackgroundParticles()
            ChristmasSnowLayer.FOREGROUND -> buildForegroundParticles()
        }
    }

    Canvas(modifier = modifier) {
        val t = controller.elapsedSeconds
        val pxPerDp = density.density
        val windImpulse = controller.windOffsetDp * pxPerDp
        val scheduleCalm = controller.scheduleCalmFactor
        val w = size.width
        val h = size.height
        if (w <= 1f || h <= 1f) return@Canvas

        val pad = 28.dp.toPx()
        val curtainPad = 20.dp.toPx()
        val spanH = h + pad * 2f
        val topFadeDist = 48.dp.toPx()
        val bottomFadeDist = 84.dp.toPx()
        val dockBandTopY = h - 128.dp.toPx()
        val dockFadeInSpan = 34.dp.toPx()
        val headerCurtainHeight = 142.dp.toPx()
        val headerCurtainFadeOutTop = 94.dp.toPx()
        val headerCurtainSpan = headerCurtainHeight + curtainPad
        val headerTopFadeIn = 46.dp.toPx()
        val headerBandLimit = 140.dp.toPx()
        val microBottomFade = 22.dp.toPx()

        // 共享全局长周期微风场（约 10.5 秒主波 + 4.8 秒次波，呈现柔和斜飘的冬夜空气感）
        val globalBreezePx = (sin(t * 0.60f) * 28f + sin(t * 1.31f + 1.4f) * 11f) * pxPerDp
        // 浅色背景层整体存在感温和提升 ~22%，扫一眼即可感知冬日下雪而不显脏吵
        val lightBackdropBoost = if (!isDark && layer == ChristmasSnowLayer.BACKGROUND) 1.22f else 1.0f

        for (i in particles.indices) {
            val p = particles[i]

            // 深色模式跳过前景锐利纯白微粒，彻底避免落入暗卡文字区被误认为标点噪点
            if (isDark && p.kind == SnowSpriteKind.PURE_WHITE_MICRO) continue
            // 浅色课表顶栏轻雪幕：仅在浅色 + 课表页活跃时平滑浮现，零触碰课程区
            if (p.headerCurtainOnly && (isDark || scheduleCalm <= 0.01f)) continue

            val fallSpeedPx = p.fallSpeedDp * pxPerDp
            val y = if (p.headerCurtainOnly) {
                ((p.startY * headerCurtainSpan + t * fallSpeedPx) % headerCurtainSpan) - curtainPad
            } else {
                ((p.startY * spanH + t * fallSpeedPx) % spanH) - pad
            }

            // 浅色前景纯白微粒限定在底部深墨绿胶囊区间内渐现，绝不触碰中部课程卡片
            val dockZoneFade = if (p.kind == SnowSpriteKind.PURE_WHITE_MICRO) {
                if (y <= dockBandTopY) continue
                ((y - dockBandTopY) / dockFadeInSpan).coerceIn(0f, 1f)
            } else {
                1f
            }

            // 课表页适度降噪（网格主体区略降密度，顶部留白区保持完整雪幕感）
            val inTopHeaderBand = y < headerBandLimit
            val scheduleWeight = when {
                p.headerCurtainOnly -> scheduleCalm
                layer == ChristmasSnowLayer.BACKGROUND && p.calmOnSchedule && !inTopHeaderBand ->
                    (1f - scheduleCalm * 0.48f).coerceIn(0.52f, 1f)
                else -> 1f
            }

            val localSwayPx = sin(t * p.swayFreq + p.phase) * p.swayAmpDp * pxPerDp
            val breezeShift = (globalBreezePx + windImpulse) * p.depth
            val x = ((p.startX * w + localSwayPx + breezeShift) % w + w) % w

            // 逐粒子上下柔和渐隐（底部纯白微粒在最底缘 22dp 淡出；顶栏轻雪幕在进入课程网格前淡出）
            val edgeFade = if (p.headerCurtainOnly) {
                val topIn = ((y + curtainPad) / headerTopFadeIn).coerceIn(0f, 1f)
                val bottomOut = if (y > headerCurtainFadeOutTop) {
                    ((headerCurtainHeight - y) / (headerCurtainHeight - headerCurtainFadeOutTop)).coerceIn(0f, 1f)
                } else {
                    1f
                }
                topIn * bottomOut
            } else {
                val effectiveBottomFade = if (p.kind == SnowSpriteKind.PURE_WHITE_MICRO) microBottomFade else bottomFadeDist
                when {
                    y < topFadeDist -> ((y + pad) / (topFadeDist + pad)).coerceIn(0f, 1f)
                    y > h - effectiveBottomFade -> ((h - y) / effectiveBottomFade).coerceIn(0f, 1f)
                    else -> 1f
                }
            }
            val twinkle = if (p.kind == SnowSpriteKind.GOLD_STAR_GLINT) {
                0.72f + 0.28f * sin(t * 2.1f + p.phase)
            } else {
                1f
            }
            val alpha = (p.baseAlpha * lightBackdropBoost * edgeFade * dockZoneFade * scheduleWeight * twinkle)
                .coerceIn(0f, 1f)
            if (alpha <= 0.008f) continue

            val sprite = sprites.forKind(p.kind)
            val drawDiameterPx = (p.sizeDp * pxPerDp).roundToInt().coerceAtLeast(2)
            val half = drawDiameterPx / 2

            if (p.isCrystal) {
                val spinDeg = p.spinDegPerSec * t + p.phase * 57.3f
                // 伪 3D 空气翻飞：scaleX 在 [0.42f, 1.0f] 间平滑呼吸
                val tumbleScaleX = 0.42f + 0.58f * abs(cos(t * p.tumbleFreq + p.phase))
                withTransform({
                    translate(left = x, top = y)
                    rotate(degrees = spinDeg, pivot = Offset.Zero)
                    scale(scaleX = tumbleScaleX, scaleY = 1f, pivot = Offset.Zero)
                }) {
                    drawImage(
                        image = sprite,
                        dstOffset = IntOffset(-half, -half),
                        dstSize = IntSize(drawDiameterPx, drawDiameterPx),
                        alpha = alpha,
                    )
                }
            } else {
                drawImage(
                    image = sprite,
                    dstOffset = IntOffset(x.roundToInt() - half, y.roundToInt() - half),
                    dstSize = IntSize(drawDiameterPx, drawDiameterPx),
                    alpha = alpha,
                )
            }
        }
    }
}

private enum class SnowSpriteKind {
    SOFT_PUFF,
    FINE_DOT,
    PURE_WHITE_MICRO,
    FOREGROUND_BOKEH,
    GOLD_STAR_GLINT,
    CRYSTAL_A,
    CRYSTAL_B,
    CRYSTAL_C,
}

private class SnowSpriteAtlas(
    val softPuff: ImageBitmap,
    val fineDot: ImageBitmap,
    val pureWhiteMicro: ImageBitmap,
    val foregroundBokeh: ImageBitmap,
    val goldStarGlint: ImageBitmap,
    val crystalA: ImageBitmap,
    val crystalB: ImageBitmap,
    val crystalC: ImageBitmap,
) {
    fun forKind(kind: SnowSpriteKind): ImageBitmap = when (kind) {
        SnowSpriteKind.SOFT_PUFF -> softPuff
        SnowSpriteKind.FINE_DOT -> fineDot
        SnowSpriteKind.PURE_WHITE_MICRO -> pureWhiteMicro
        SnowSpriteKind.FOREGROUND_BOKEH -> foregroundBokeh
        SnowSpriteKind.GOLD_STAR_GLINT -> goldStarGlint
        SnowSpriteKind.CRYSTAL_A -> crystalA
        SnowSpriteKind.CRYSTAL_B -> crystalB
        SnowSpriteKind.CRYSTAL_C -> crystalC
    }
}

private class SnowParticle(
    val startX: Float,
    val startY: Float,
    val depth: Float,
    val sizeDp: Float,
    val fallSpeedDp: Float,
    val swayAmpDp: Float,
    val swayFreq: Float,
    val phase: Float,
    val baseAlpha: Float,
    val kind: SnowSpriteKind,
    val isCrystal: Boolean,
    val spinDegPerSec: Float,
    val tumbleFreq: Float,
    val calmOnSchedule: Boolean,
    val headerCurtainOnly: Boolean = false,
)

private fun buildBackgroundParticles(): List<SnowParticle> {
    val random = Random(0x2026C417)
    // 52 颗背景主雪 + 6 颗浅色课表顶栏轻雪幕（全员位于卡片之下，绝不压文字）：
    // - 30 颗细碎雪点（2.4~4.0dp）
    // - 14 颗中景松软绒雪（5.0~8.2dp）
    // - 4 颗锐利香槟金四角菱星（✦，4.6~6.2dp）
    // - 4 朵极细差异化六角雪花彩蛋（11.2~14.6dp）
    // - 6 颗浅色课表页顶部留白区专用轻雪幕（进入网格前自动淡出）
    return List(58) { idx ->
        when {
            idx < 30 -> {
                val depth = 0.20f + random.nextFloat() * 0.30f
                SnowParticle(
                    startX = random.nextFloat(),
                    startY = random.nextFloat(),
                    depth = depth,
                    sizeDp = 2.4f + depth * 3.6f,
                    fallSpeedDp = 11f + depth * 22f,
                    swayAmpDp = 6f + depth * 16f,
                    swayFreq = 0.36f + random.nextFloat() * 0.36f,
                    phase = random.nextFloat() * (2f * PI.toFloat()),
                    baseAlpha = 0.32f + depth * 0.40f,
                    kind = SnowSpriteKind.FINE_DOT,
                    isCrystal = false,
                    spinDegPerSec = 0f,
                    tumbleFreq = 0f,
                    calmOnSchedule = idx % 3 == 0,
                )
            }
            idx < 44 -> {
                val depth = 0.46f + random.nextFloat() * 0.30f
                SnowParticle(
                    startX = random.nextFloat(),
                    startY = random.nextFloat(),
                    depth = depth,
                    sizeDp = 5.0f + depth * 4.2f,
                    fallSpeedDp = 16f + depth * 24f,
                    swayAmpDp = 10f + depth * 20f,
                    swayFreq = 0.42f + random.nextFloat() * 0.36f,
                    phase = random.nextFloat() * (2f * PI.toFloat()),
                    baseAlpha = 0.36f + depth * 0.30f,
                    kind = SnowSpriteKind.SOFT_PUFF,
                    isCrystal = false,
                    spinDegPerSec = 0f,
                    tumbleFreq = 0f,
                    calmOnSchedule = idx % 2 == 1,
                )
            }
            idx < 48 -> {
                val depth = 0.42f + random.nextFloat() * 0.32f
                SnowParticle(
                    startX = random.nextFloat(),
                    startY = random.nextFloat(),
                    depth = depth,
                    sizeDp = 4.6f + random.nextFloat() * 1.6f,
                    fallSpeedDp = 13f + depth * 18f,
                    swayAmpDp = 8f + depth * 14f,
                    swayFreq = 0.40f + random.nextFloat() * 0.30f,
                    phase = random.nextFloat() * (2f * PI.toFloat()),
                    baseAlpha = 0.48f + depth * 0.24f,
                    kind = SnowSpriteKind.GOLD_STAR_GLINT,
                    isCrystal = false,
                    spinDegPerSec = 0f,
                    tumbleFreq = 0f,
                    calmOnSchedule = idx % 2 == 0,
                )
            }
            idx < 52 -> {
                val depth = 0.56f + random.nextFloat() * 0.26f
                val crystalKind = when ((idx - 48) % 3) {
                    0 -> SnowSpriteKind.CRYSTAL_A
                    1 -> SnowSpriteKind.CRYSTAL_B
                    else -> SnowSpriteKind.CRYSTAL_C
                }
                SnowParticle(
                    startX = (idx - 48 + 0.18f + random.nextFloat() * 0.64f) / 4f,
                    startY = random.nextFloat(),
                    depth = depth,
                    sizeDp = 11.2f + random.nextFloat() * 3.4f,
                    fallSpeedDp = 18f + depth * 18f,
                    swayAmpDp = 13f + depth * 18f,
                    swayFreq = 0.44f + random.nextFloat() * 0.30f,
                    phase = random.nextFloat() * (2f * PI.toFloat()),
                    baseAlpha = 0.46f + depth * 0.22f,
                    kind = crystalKind,
                    isCrystal = true,
                    spinDegPerSec = (if (idx % 2 == 0) 1f else -1f) * (10f + random.nextFloat() * 12f),
                    tumbleFreq = 0.64f + random.nextFloat() * 0.42f,
                    calmOnSchedule = idx == 51,
                )
            }
            else -> {
                // 浅色课表页顶部周次与星期留白区轻雪幕（5 颗细雪 + 1 颗香槟金菱星）
                val slot = idx - 52
                val depth = 0.36f + random.nextFloat() * 0.28f
                val isStar = slot == 4
                SnowParticle(
                    startX = (slot + 0.15f + random.nextFloat() * 0.70f) / 6f,
                    startY = random.nextFloat(),
                    depth = depth,
                    sizeDp = if (isStar) 5.0f else 2.8f + random.nextFloat() * 2.2f,
                    fallSpeedDp = 12f + depth * 14f,
                    swayAmpDp = 8f + depth * 12f,
                    swayFreq = 0.42f + random.nextFloat() * 0.28f,
                    phase = random.nextFloat() * (2f * PI.toFloat()),
                    baseAlpha = if (isStar) 0.52f else 0.44f + depth * 0.24f,
                    kind = if (isStar) SnowSpriteKind.GOLD_STAR_GLINT else SnowSpriteKind.FINE_DOT,
                    isCrystal = false,
                    spinDegPerSec = 0f,
                    tumbleFreq = 0f,
                    calmOnSchedule = false,
                    headerCurtainOnly = true,
                )
            }
        }
    }
}

private fun buildForegroundParticles(): List<SnowParticle> {
    val random = Random(0x2026F0B4)
    // 7 颗前景层（零具象雪花、深色模式零锐利白点，绝不与卡片文字打架）：
    // - 3 颗浅色底部深绿胶囊专属纯白反差微粒（2.6~3.6dp，仅在底栏区间渐现）；
    // - 4 颗大尺寸极柔羽化失焦雪点（11.5~16dp，alpha = 0.14~0.21）。
    return List(7) { idx ->
        if (idx < 3) {
            val depth = 0.86f + random.nextFloat() * 0.14f
            SnowParticle(
                // 集中在底栏悬浮胶囊水平宽度范围内（0.24 ~ 0.76）
                startX = 0.24f + (idx + 0.15f + random.nextFloat() * 0.70f) * (0.52f / 3f),
                startY = random.nextFloat(),
                depth = depth,
                sizeDp = 2.6f + random.nextFloat() * 1.0f,
                fallSpeedDp = 26f + depth * 18f,
                swayAmpDp = 8f + depth * 10f,
                swayFreq = 0.46f + random.nextFloat() * 0.30f,
                phase = random.nextFloat() * (2f * PI.toFloat()),
                baseAlpha = 0.82f + random.nextFloat() * 0.12f,
                kind = SnowSpriteKind.PURE_WHITE_MICRO,
                isCrystal = false,
                spinDegPerSec = 0f,
                tumbleFreq = 0f,
                calmOnSchedule = false,
            )
        } else {
            val depth = 0.85f + random.nextFloat() * 0.15f
            SnowParticle(
                startX = ((idx - 3) + 0.15f + random.nextFloat() * 0.70f) / 4f,
                startY = random.nextFloat(),
                depth = depth,
                sizeDp = 11.5f + random.nextFloat() * 4.8f,
                fallSpeedDp = 32f + depth * 20f,
                swayAmpDp = 14f + depth * 14f,
                swayFreq = 0.48f + random.nextFloat() * 0.32f,
                phase = random.nextFloat() * (2f * PI.toFloat()),
                baseAlpha = 0.14f + random.nextFloat() * 0.07f,
                kind = SnowSpriteKind.FOREGROUND_BOKEH,
                isCrystal = false,
                spinDegPerSec = 0f,
                tumbleFreq = 0f,
                calmOnSchedule = false,
            )
        }
    }
}

/** 离屏预烘焙全套单色中心密实绒雪、锐利星芒与 3 种极细雪花贴图，供 120Hz `Canvas` 零分配复用。 */
private fun bakeSnowSpriteAtlas(
    isDark: Boolean,
    scheme: LinenColorScheme,
    density: Density,
): SnowSpriteAtlas {
    val drawScope = CanvasDrawScope()

    fun bake(px: Int, block: androidx.compose.ui.graphics.drawscope.DrawScope.() -> Unit): ImageBitmap {
        val bmp = ImageBitmap(px, px, ImageBitmapConfig.Argb8888)
        val canvas = ComposeCanvas(bmp)
        drawScope.draw(
            density = density,
            layoutDirection = LayoutDirection.Ltr,
            canvas = canvas,
            size = Size(px.toFloat(), px.toFloat()),
            block = block,
        )
        return bmp
    }

    val puffPx = (24.dp.value * density.density).roundToInt().coerceIn(40, 72)
    val dotPx = (12.dp.value * density.density).roundToInt().coerceIn(20, 36)
    val starPx = (16.dp.value * density.density).roundToInt().coerceIn(28, 48)
    val crystalPx = (26.dp.value * density.density).roundToInt().coerceIn(56, 96)

    // 1. 中景松软绒雪：单色中心最实 -> 50% 衰减 -> 边缘 0，按三套色票自动适配浅色画布可见性
    val puffTone = when {
        isDark -> Color(0xFFF6FAFF)
        scheme == LinenColorScheme.SOFT_BENTO -> Color(0xFF9496C6)
        scheme == LinenColorScheme.PURE_MONO -> Color(0xFF8DA3BD)
        else -> Color(0xFF91ABC8)
    }
    val softPuff = bake(puffPx) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to puffTone.copy(alpha = if (isDark) 0.92f else 0.84f),
                    0.45f to puffTone.copy(alpha = if (isDark) 0.48f else 0.42f),
                    0.78f to puffTone.copy(alpha = if (isDark) 0.12f else 0.10f),
                    1.00f to Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }

    // 2. 远景细碎小雪点：中心最实单调柔滑衰减
    val fineTone = when {
        isDark -> Color(0xFFFFFFFF)
        scheme == LinenColorScheme.SOFT_BENTO -> Color(0xFF9193C4)
        scheme == LinenColorScheme.PURE_MONO -> Color(0xFF87A0BC)
        else -> Color(0xFF94ADC9)
    }
    val fineDot = bake(dotPx) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to fineTone.copy(alpha = if (isDark) 0.96f else 0.90f),
                    0.52f to fineTone.copy(alpha = if (isDark) 0.56f else 0.50f),
                    0.85f to fineTone.copy(alpha = if (isDark) 0.14f else 0.12f),
                    1.00f to Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }

    // 3. 浅色底部高亮微粒
    val pureWhiteMicro = bake(dotPx) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFFFFF),
                    0.58f to Color(0xFFFFFFFF).copy(alpha = 0.90f),
                    0.86f to Color(0xFFFFFFFF).copy(alpha = 0.26f),
                    1.00f to Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }

    // 4. 前景近景失焦大柔雪：单色纯白羽化，零锐利边缘
    val foregroundBokeh = bake(puffPx) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension / 2f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.00f to Color(0xFFFFFFFF).copy(alpha = 0.95f),
                    0.42f to Color(0xFFFFFFFF).copy(alpha = 0.50f),
                    0.76f to Color(0xFFFFFFFF).copy(alpha = 0.10f),
                    1.00f to Color.Transparent,
                ),
                center = c,
                radius = r,
            ),
            radius = r,
            center = c,
        )
    }

    // 5. 极小锐利四角菱星（✦）：随配色方案自适应星芒色温
    val goldStarGlint = bake(starPx) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.minDimension * 0.45f
        val waist = r * 0.20f
        val starPath = Path().apply {
            moveTo(cx, cy - r)
            quadraticTo(cx + waist * 0.45f, cy - waist * 0.45f, cx + r, cy)
            quadraticTo(cx + waist * 0.45f, cy + waist * 0.45f, cx, cy + r)
            quadraticTo(cx - waist * 0.45f, cy + waist * 0.45f, cx - r, cy)
            quadraticTo(cx - waist * 0.45f, cy - waist * 0.45f, cx, cy - r)
            close()
        }
        val starColor = when (scheme) {
            LinenColorScheme.SOFT_BENTO -> if (isDark) Color(0xFFD5C8FF) else Color(0xFF9A86E8)
            LinenColorScheme.PURE_MONO -> if (isDark) Color(0xFFBBD6FF) else Color(0xFF6B9CE6)
            LinenColorScheme.CHRISTMAS -> if (isDark) Color(0xFFF3D58D) else Color(0xFFC99D49)
        }
        drawPath(path = starPath, color = starColor)
        drawCircle(color = Color(0xFFFFFDF5), radius = waist * 0.72f, center = Offset(cx, cy))
    }

    // 6. 3 种 1dp 极细差异化六角冰晶雪花
    val crystalTint = when {
        isDark -> Color(0xFFF2F7FF)
        scheme == LinenColorScheme.SOFT_BENTO -> Color(0xFF8386BC)
        scheme == LinenColorScheme.PURE_MONO -> Color(0xFF7994B2)
        else -> Color(0xFF86A0BE)
    }
    val crystalCore = if (isDark) Color(0xFFFFFFFF) else crystalTint

    fun bakeCrystal(variant: Int): ImageBitmap = bake(crystalPx) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.43f
        val stroke = (size.minDimension * 0.042f).coerceAtLeast(1.2f)
        for (spoke in 0 until 6) {
            val rad = spoke * 60.0 * PI / 180.0
            val cosA = cos(rad).toFloat()
            val sinA = sin(rad).toFloat()
            drawLine(
                color = crystalTint,
                start = c,
                end = Offset(c.x + cosA * r, c.y + sinA * r),
                strokeWidth = stroke,
                cap = StrokeCap.Round,
            )
            when (variant) {
                0 -> {
                    val bx = c.x + cosA * r * 0.58f
                    val by = c.y + sinA * r * 0.58f
                    val bl = r * 0.30f
                    drawLine(crystalTint, Offset(bx, by), Offset(bx + cos(rad + 0.75).toFloat() * bl, by + sin(rad + 0.75).toFloat() * bl), stroke * 0.85f, StrokeCap.Round)
                    drawLine(crystalTint, Offset(bx, by), Offset(bx + cos(rad - 0.75).toFloat() * bl, by + sin(rad - 0.75).toFloat() * bl), stroke * 0.85f, StrokeCap.Round)
                }
                1 -> {
                    for (frac in floatArrayOf(0.44f, 0.72f)) {
                        val bx = c.x + cosA * r * frac
                        val by = c.y + sinA * r * frac
                        val bl = if (frac < 0.5f) r * 0.28f else r * 0.20f
                        drawLine(crystalTint, Offset(bx, by), Offset(bx + cos(rad + 0.72).toFloat() * bl, by + sin(rad + 0.72).toFloat() * bl), stroke * 0.80f, StrokeCap.Round)
                        drawLine(crystalTint, Offset(bx, by), Offset(bx + cos(rad - 0.72).toFloat() * bl, by + sin(rad - 0.72).toFloat() * bl), stroke * 0.80f, StrokeCap.Round)
                    }
                }
                else -> {
                    val bx = c.x + cosA * r * 0.50f
                    val by = c.y + sinA * r * 0.50f
                    val bl = r * 0.22f
                    drawLine(crystalTint, Offset(bx, by), Offset(bx + cos(rad + 0.85).toFloat() * bl, by + sin(rad + 0.85).toFloat() * bl), stroke * 0.80f, StrokeCap.Round)
                    drawLine(crystalTint, Offset(bx, by), Offset(bx + cos(rad - 0.85).toFloat() * bl, by + sin(rad - 0.85).toFloat() * bl), stroke * 0.80f, StrokeCap.Round)
                    drawCircle(crystalTint, radius = stroke * 0.92f, center = Offset(c.x + cosA * r, c.y + sinA * r))
                }
            }
        }
        drawCircle(crystalCore, radius = stroke * 0.85f, center = c)
    }

    return SnowSpriteAtlas(
        softPuff = softPuff,
        fineDot = fineDot,
        pureWhiteMicro = pureWhiteMicro,
        foregroundBokeh = foregroundBokeh,
        goldStarGlint = goldStarGlint,
        crystalA = bakeCrystal(0),
        crystalB = bakeCrystal(1),
        crystalC = bakeCrystal(2),
    )
}
