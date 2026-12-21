package linen.ui.theme

import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import linen.ui.motion.MotionSpeedPreset
import linen.ui.motion.rememberEffectiveMotionSpeed
import kotlin.math.PI
import kotlin.math.roundToInt

val LocalReducedMotion = staticCompositionLocalOf { false }

@Composable
@ReadOnlyComposable
fun rememberReducedMotion(): Boolean = LocalReducedMotion.current

@Composable
internal fun observeReducedMotionState(): Boolean {
    val context = LocalContext.current

    fun readReduced(): Boolean = runCatching {
        Settings.Global.getFloat(
            context.contentResolver,
            Settings.Global.ANIMATOR_DURATION_SCALE,
            1f,
        ) == 0f
    }.getOrDefault(false)

    var reduced by remember(context) { mutableStateOf(readReduced()) }

    DisposableEffect(context) {
        val resolver = context.contentResolver
        val uri = Settings.Global.getUriFor(Settings.Global.ANIMATOR_DURATION_SCALE)
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                reduced = readReduced()
            }
        }
        runCatching { resolver.registerContentObserver(uri, false, observer) }
        // Re-read after registration to close the TOCTOU window with system animation toggles.
        reduced = readReduced()
        onDispose { runCatching { resolver.unregisterContentObserver(observer) } }
    }

    return reduced
}

/**
 * LinenUI 系统级物理动效 Token 中枢（双轨体系：Spatial 空间弹簧 + Effects 视觉特效）。
 *
 * - 空间动画统一用「感知周期 response + 阻尼比」建模，避免页面散落 stiffness 魔数；
 * - 三档速度只缩放响应周期（不线性乘刚度），并给高速档轻微加阻尼；
 * - 按压反馈采用非对称策略：按下高刚度响应且慢速档钳制 <= 1.06x 防发粘，松手回弹完整跟随三档倍率；
 * - 特效（透明度 / 颜色 / 遮罩）与空间弹簧解耦，时长锚定在配对空间周期 T 的 35%–50%，早于位移干净收尾；
 * - 所有 SpringSpec 显式给出 120Hz 友好的 visibilityThreshold，消除尾帧硬截断微跳；
 * - 系统级「移除动画」由调用方通过 `rememberReducedMotion()` 降级为 `snap()` / 轻量淡入淡出，不占用用户档位。
 */
object LinenMotion {

    // ===== 120Hz 尾帧阈值 =====
    const val NORMALIZED_VISIBILITY = 0.0005f
    /** 透明度 / 颜色弹簧专用阈值：提前收掉肉眼不可见的亚像素级长尾 */
    const val EFFECT_VISIBILITY = 0.0015f
    const val PIXEL_VISIBILITY = 0.5f
    const val DEGREE_VISIBILITY = 0.1f
    val DP_VISIBILITY: Dp = 0.25.dp
    val INT_OFFSET_VISIBILITY = IntOffset(1, 1)
    val INT_SIZE_VISIBILITY = IntSize(1, 1)

    // ===== 非对称按压基准 =====
    /** 按压下沉态：T = 0.15s (k ≈ 1755), d = 0.95，高刚度紧致无过冲；慢速档钳制 <= 1.06x 防发粘。 */
    const val PRESS_DOWN_BASE_RESPONSE = 0.15f
    const val PRESS_DOWN_BASE_DAMPING = 0.95f
    const val PRESS_DOWN_MAX_TIME_SCALE = 1.06f

    // ===== 视觉特效曲线与基准常量 =====
    /** 强调型减速：前段更早到位，尾部更少线性拖尾。 */
    val EffectsEnterEasing: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    /** 强调型加速：退场更干脆。 */
    val EffectsExitEasing: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

    const val EFFECTS_ENTER_BASE_MS = 160
    const val EFFECTS_EXIT_BASE_MS = 86
    const val REDUCED_MOTION_FADE_MS = 150
    const val STAGGER_STEP_MS = 25
    const val CONFETTI_MS = 1500

    /** 系统「移除动画」等瞬切场景兜底弹簧（调用方应优先使用 snap() / snapTo）。 */
    val Snap: SpringSpec<Float> = spring(
        dampingRatio = 1f,
        stiffness = 1000f,
        visibilityThreshold = NORMALIZED_VISIBILITY,
    )

    // ===== 三档非对称物理缩放 =====
    data class SpeedSpec(
        val preset: MotionSpeedPreset,
        val timeScale: Float,
        val dampingDelta: Float,
        val effectsScale: Float,
    )

    fun speedSpec(preset: MotionSpeedPreset): SpeedSpec = when (preset) {
        MotionSpeedPreset.SNAPPY -> SpeedSpec(preset, timeScale = 0.78f, dampingDelta = 0.03f, effectsScale = 0.80f)
        MotionSpeedPreset.SMOOTH -> SpeedSpec(preset, timeScale = 1.00f, dampingDelta = 0.00f, effectsScale = 1.00f)
        MotionSpeedPreset.ELEGANT -> SpeedSpec(preset, timeScale = 1.18f, dampingDelta = 0.01f, effectsScale = 1.12f)
    }

    /** iOS / HarmonyOS 同款感知周期换算：stiffness = (2π / T)²。 */
    fun responseToStiffness(responseSeconds: Float): Float {
        val omega = (2.0 * PI / responseSeconds.coerceAtLeast(0.05f)).toFloat()
        return omega * omega
    }

    fun effectiveResponse(baseResponse: Float, preset: MotionSpeedPreset): Float =
        baseResponse * speedSpec(preset).timeScale

    fun effectiveDamping(baseDamping: Float, preset: MotionSpeedPreset): Float =
        (baseDamping + speedSpec(preset).dampingDelta).coerceIn(0.68f, 1f)

    fun effectiveEffectsScale(preset: MotionSpeedPreset): Float = speedSpec(preset).effectsScale

    /** 按下阶段倍率上限钳制（ELEGANT 1.18x → 1.06x），防止按压发粘。 */
    fun effectivePressDownResponse(preset: MotionSpeedPreset): Float =
        PRESS_DOWN_BASE_RESPONSE * speedSpec(preset).timeScale.coerceAtMost(PRESS_DOWN_MAX_TIME_SCALE)

    // ===== 空间物理弹簧（SMOOTH 1.00x 基准，k = (2π / T)²） =====
    enum class Spatial(
        val baseResponse: Float,
        val baseDamping: Float,
    ) {
        /** 拖拽 / 预测性返回跟手 / 按压回弹：T = 0.18s (k ≈ 1218), d = 0.88。 */
        Interactive(0.18f, 0.88f),

        /** 开关滑块、图标微表情、弹窗入场、今日圆点：T = 0.24s (k ≈ 685), d = 0.84。 */
        Micro(0.24f, 0.84f),

        /** 底栏胶囊落位、分段滑块、悬浮返回胶囊：T = 0.31s (k ≈ 411), d = 0.86。 */
        Compact(0.31f, 0.86f),

        /** 顶层 3-Tab 相邻翻页耦合吸附：T = 0.33s (k ≈ 362), d = 0.98，高阻尼零回弹。 */
        PagerSnap(0.33f, 0.98f),

        /** BottomSheet 入场、相邻翻日/翻周、跨周入场、折叠面板：T = 0.36s (k ≈ 305), d = 0.95。 */
        Surface(0.36f, 0.95f),

        /** 全屏容器展开：T = 0.285s (SMOOTH k ≈ 486), d = 1.00，临界阻尼高响应零回弹、前 100ms 六成位移。 */
        ContainerEnter(0.285f, 1.00f),

        /** 全屏容器缩回 / Sheet 退场 / 弹窗收起：T = 0.335s (SMOOTH k ≈ 352), d = 1.00，临界阻尼柔和落位保留余韵。 */
        ContainerExit(0.335f, 1.00f),
    }

    fun spatialSpring(
        token: Spatial,
        preset: MotionSpeedPreset,
        visibilityThreshold: Float = NORMALIZED_VISIBILITY,
    ): SpringSpec<Float> = spring(
        dampingRatio = effectiveDamping(token.baseDamping, preset),
        stiffness = responseToStiffness(effectiveResponse(token.baseResponse, preset)),
        visibilityThreshold = visibilityThreshold,
    )

    /** 空间动画规范：返回对应物理弹簧；系统「移除动画」降级由调用方选择 `snap()`。 */
    fun spatialSpec(
        token: Spatial,
        preset: MotionSpeedPreset,
        visibilityThreshold: Float = NORMALIZED_VISIBILITY,
    ): FiniteAnimationSpec<Float> = spatialSpring(token, preset, visibilityThreshold)

    fun spatialSpringDp(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): SpringSpec<Dp> = spring(
        dampingRatio = effectiveDamping(token.baseDamping, preset),
        stiffness = responseToStiffness(effectiveResponse(token.baseResponse, preset)),
        visibilityThreshold = DP_VISIBILITY,
    )

    fun spatialSpecDp(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): FiniteAnimationSpec<Dp> = spatialSpringDp(token, preset)

    fun spatialSpecIntOffset(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): FiniteAnimationSpec<IntOffset> = spring(
        dampingRatio = effectiveDamping(token.baseDamping, preset),
        stiffness = responseToStiffness(effectiveResponse(token.baseResponse, preset)),
        visibilityThreshold = INT_OFFSET_VISIBILITY,
    )

    fun spatialSpecIntSize(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = effectiveDamping(token.baseDamping, preset),
        stiffness = responseToStiffness(effectiveResponse(token.baseResponse, preset)),
        visibilityThreshold = INT_SIZE_VISIBILITY,
    )

    /** 像素级位移弹簧（拖拽/位移）。 */
    fun pixelSpring(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): SpringSpec<Float> = spatialSpring(token, preset, PIXEL_VISIBILITY)

    fun pixelSpec(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): FiniteAnimationSpec<Float> = spatialSpec(token, preset, PIXEL_VISIBILITY)

    fun angleSpec(
        token: Spatial,
        preset: MotionSpeedPreset,
    ): FiniteAnimationSpec<Float> = spatialSpec(token, preset, DEGREE_VISIBILITY)

    // ===== 非对称按压反馈（按下高刚度钳制 <= 1.06x，松手完整跟随三档） =====

    /** 按下蓄力弹簧：高刚度干脆响应，慢速档倍率上限 1.06x 防止发粘。 */
    fun interactivePressDown(
        preset: MotionSpeedPreset,
        visibilityThreshold: Float = NORMALIZED_VISIBILITY,
    ): SpringSpec<Float> = spring(
        dampingRatio = effectiveDamping(PRESS_DOWN_BASE_DAMPING, preset),
        stiffness = responseToStiffness(effectivePressDownResponse(preset)),
        visibilityThreshold = visibilityThreshold,
    )

    fun interactivePressDownSpec(
        preset: MotionSpeedPreset,
        visibilityThreshold: Float = NORMALIZED_VISIBILITY,
    ): FiniteAnimationSpec<Float> = interactivePressDown(preset, visibilityThreshold)

    /** 松手回弹弹簧：完整跟随三档速度倍率。 */
    fun interactiveRelease(
        preset: MotionSpeedPreset,
        visibilityThreshold: Float = NORMALIZED_VISIBILITY,
    ): SpringSpec<Float> = spatialSpring(Spatial.Interactive, preset, visibilityThreshold)

    fun interactiveReleaseSpec(
        preset: MotionSpeedPreset,
        visibilityThreshold: Float = NORMALIZED_VISIBILITY,
    ): FiniteAnimationSpec<Float> = spatialSpec(Spatial.Interactive, preset, visibilityThreshold)

    /**
     * 长按上下文菜单聚焦时，源卡片解除按压压制后的轻快微弹回弹：
     * 响应与 [Spatial.Micro] 对齐，阻尼比 `0.78f` 提供极克制过冲且不超出聚光挖洞边缘。
     */
    fun menuAnchorRebound(preset: MotionSpeedPreset): SpringSpec<Float> = spring(
        dampingRatio = 0.78f,
        stiffness = responseToStiffness(effectiveResponse(Spatial.Micro.baseResponse, preset)),
        visibilityThreshold = NORMALIZED_VISIBILITY,
    )

    /** 果冻跟手释放回弹：damping 0.68、基础响应 0.24s（随三档速度缩放），Q 弹收敛不晃悠。 */
    const val JELLY_REBOUND_DAMPING = 0.68f
    const val JELLY_REBOUND_BASE_RESPONSE = 0.24f

    fun jellyRebound(preset: MotionSpeedPreset): SpringSpec<Float> = spring(
        dampingRatio = JELLY_REBOUND_DAMPING,
        stiffness = responseToStiffness(effectiveResponse(JELLY_REBOUND_BASE_RESPONSE, preset)),
        visibilityThreshold = NORMALIZED_VISIBILITY,
    )

    // ===== 特效轨道（透明度 / 遮罩 / 颜色） =====

    object Effects {
        /**
         * 耦合配对空间弹簧周期 T 的 35%–50% 计算特效时长，确保淡入淡出早于位移收尾。
         */
        fun coupledDurationMs(
            spatial: Spatial,
            preset: MotionSpeedPreset,
            ratio: Float,
        ): Int {
            val clampedRatio = ratio.coerceIn(0.35f, 0.50f)
            val baseMs = (spatial.baseResponse * 1000f * clampedRatio).roundToInt()
            return (baseMs * effectiveEffectsScale(preset)).roundToInt()
        }

        fun enterSpec(
            preset: MotionSpeedPreset,
            spatial: Spatial = Spatial.Compact,
            ratio: Float = 0.42f,
            delayMillis: Int = 0,
        ): FiniteAnimationSpec<Float> {
            val scaledDelay = (delayMillis * effectiveEffectsScale(preset)).roundToInt()
            return tween(
                durationMillis = coupledDurationMs(spatial, preset, ratio),
                delayMillis = scaledDelay,
                easing = EffectsEnterEasing,
            )
        }

        fun exitSpec(
            preset: MotionSpeedPreset,
            spatial: Spatial = Spatial.Compact,
            ratio: Float = 0.36f,
        ): FiniteAnimationSpec<Float> = tween(
            durationMillis = coupledDurationMs(spatial, preset, ratio),
            easing = EffectsExitEasing,
        )

        fun colorSpec(
            preset: MotionSpeedPreset,
            spatial: Spatial = Spatial.Compact,
            ratio: Float = 0.42f,
        ): FiniteAnimationSpec<Color> = tween(
            durationMillis = coupledDurationMs(spatial, preset, ratio),
            easing = EffectsEnterEasing,
        )

        fun colorTween(
            preset: MotionSpeedPreset,
            baseMs: Int = EFFECTS_ENTER_BASE_MS,
        ): FiniteAnimationSpec<Color> = tween(
            durationMillis = effectsEnterMs(preset, baseMs),
            easing = EffectsEnterEasing,
        )
    }

    // ===== 顶层特效时长换算 =====
    fun effectsEnterMs(preset: MotionSpeedPreset, baseMs: Int = EFFECTS_ENTER_BASE_MS): Int =
        (baseMs * effectiveEffectsScale(preset)).roundToInt()

    fun effectsExitMs(preset: MotionSpeedPreset, baseMs: Int = EFFECTS_EXIT_BASE_MS): Int =
        (baseMs * effectiveEffectsScale(preset)).roundToInt()
}

// ===== 全局复用过渡助手（自动联动三档速度 + 系统「移除动画」降级，消除页面重复样板） =====

/** 颜色平滑过渡：跟随三档动画速度，减弱动态效果时退化为 snap()。 */
@Composable
fun animateLinenColorAsState(
    targetValue: Color,
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Micro,
    label: String = "linenColor",
): State<Color> {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return animateColorAsState(
        targetValue = targetValue,
        animationSpec = if (reduced) snap() else LinenMotion.Effects.colorSpec(speed, spatial),
        label = label,
    )
}

/** 尺寸弹性过渡规范：用于 animateContentSize / SizeTransform。 */
@Composable
fun rememberLinenSizeSpec(
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Compact,
): FiniteAnimationSpec<IntSize> {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return remember(speed, reduced, spatial) {
        if (reduced) snap() else LinenMotion.spatialSpecIntSize(spatial, speed)
    }
}

/** 纯淡入过渡（降级时采用 REDUCED_MOTION_FADE_MS）。 */
@Composable
fun linenFadeEnter(
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Micro,
    delayMillis: Int = 0,
): EnterTransition {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return fadeIn(
        if (reduced) tween(LinenMotion.REDUCED_MOTION_FADE_MS)
        else LinenMotion.Effects.enterSpec(speed, spatial, delayMillis = delayMillis),
    )
}

/** 纯淡出过渡。 */
@Composable
fun linenFadeExit(
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Micro,
): ExitTransition {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return fadeOut(
        if (reduced) tween(LinenMotion.REDUCED_MOTION_FADE_MS)
        else LinenMotion.Effects.exitSpec(speed, spatial),
    )
}

/** 轻缩放 + 淡入过渡（用于徽标、浮层、空白格预选块等）。 */
@Composable
fun linenScaleFadeEnter(
    initialScale: Float = 0.88f,
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Micro,
    delayMillis: Int = 0,
): EnterTransition {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return if (reduced) {
        fadeIn(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
    } else {
        fadeIn(LinenMotion.Effects.enterSpec(speed, spatial, delayMillis = delayMillis)) +
            scaleIn(initialScale = initialScale, animationSpec = LinenMotion.spatialSpec(spatial, speed))
    }
}

/** 轻缩放 + 淡出过渡。 */
@Composable
fun linenScaleFadeExit(
    targetScale: Float = 0.88f,
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Micro,
): ExitTransition {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return if (reduced) {
        fadeOut(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
    } else {
        fadeOut(LinenMotion.Effects.exitSpec(speed, spatial)) +
            scaleOut(targetScale = targetScale, animationSpec = LinenMotion.spatialSpec(spatial, speed))
    }
}

/** 纵向弹性展开 + 淡入（用于条件表单项、卡片扩展区）。 */
@Composable
fun linenExpandEnter(
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.Surface,
): EnterTransition {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return if (reduced) {
        fadeIn(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
    } else {
        expandVertically(LinenMotion.spatialSpecIntSize(spatial, speed)) +
            fadeIn(LinenMotion.Effects.enterSpec(speed, spatial))
    }
}

/** 纵向弹性收起 + 淡出。 */
@Composable
fun linenShrinkExit(
    spatial: LinenMotion.Spatial = LinenMotion.Spatial.ContainerExit,
): ExitTransition {
    val speed = rememberEffectiveMotionSpeed()
    val reduced = rememberReducedMotion()
    return if (reduced) {
        fadeOut(tween(LinenMotion.REDUCED_MOTION_FADE_MS))
    } else {
        shrinkVertically(LinenMotion.spatialSpecIntSize(spatial, speed)) +
            fadeOut(LinenMotion.Effects.exitSpec(speed, spatial))
    }
}
