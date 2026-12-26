package linen.ui.motion

import android.os.Build
import android.view.RoundedCorner
import androidx.compose.animation.core.SpringSpec
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import linen.ui.theme.LinenMotion
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * 全局动效速度档位（按快 → 慢单调排列）：
 * - [SNAPPY] 迅捷（0.78x 周期）：紧致利落的快响应物理弹簧；
 * - [SMOOTH] 丝滑（默认，1.00x 周期）：ColorOS 流体基准手感；
 * - [ELEGANT] 优雅（1.18x 周期）：更舒缓、从容但不拖沓的收尾。
 *
 * 系统级「移除动画」不占用用户档位，统一由 `LocalReducedMotion` 单独承载并降级为轻量淡入淡出。
 */
enum class MotionSpeedPreset(val label: String) {
    SNAPPY("快"),
    SMOOTH("标准"),
    ELEGANT("慢"),
}

/**
 * 与 [MotionSpeedPreset] 一一对应的物理弹簧与节奏配置，确保所有档位均由物理刚度驱动而非线性拉长 Tween。
 */
@Immutable
data class MotionSpeedProfile(
    val preset: MotionSpeedPreset,
    val boundsSpring: SpringSpec<Float>,
    /** 收起弹簧：柔和起步、略从容收尾（近临界阻尼） */
    val closeSpring: SpringSpec<Float>,
    /** 展开方向正向爆发初速度（progress/s），需满足 v0² < stiffness 保证零过冲 */
    val openInitialVelocity: Float,
    val predictiveCancelSpring: SpringSpec<Float>,
    val predictiveCommitSpring: SpringSpec<Float>,
    val tabExpandSpring: SpringSpec<Float>,
    val tabPagerScrollMs: Int,
    /** 起飞同瞬间并发启动的底层静默平滑滚动时长（ms），与容器展开弹簧并行 */
    val silentScrollMs: Int,
    val segmentedLeadMs: Int,
    val segmentedTrailMs: Int,
    val fadeDurationMs: Int,
    val isContainerTransformEnabled: Boolean,
    val isDepthBlurEnabled: Boolean,
)

val LocalMotionSpeedPreset = staticCompositionLocalOf { MotionSpeedPreset.SMOOTH }

/**
 * 读取用户当前选择的动效速度档位。
 * 系统级「移除动画 / 减弱动态效果」请通过 `rememberReducedMotion()` 单独判断并降级。
 */
@Composable
@ReadOnlyComposable
fun rememberEffectiveMotionSpeed(): MotionSpeedPreset = LocalMotionSpeedPreset.current

/**
 * ColorOS 级「原位共享容器变形 + 景深退场 + 2D 预测性返回」物理曲线与视觉参数中心。
 * 所有插值函数均为纯函数，便于直接做单元测试与零重组绘制阶段读取。
 */
object ContainerMotionTokens {

    /** 系统移除动画降级轻量淡入淡出时长（ms） */
    /** 全屏容器无障碍纯淡入淡出时长（刻意快于通用微组件 150ms，保持切页利落） */
    const val REDUCED_MOTION_FADE_MS = 120

    /** 收起弹簧尾帧阈值：收细至 0.003 完整保留最后 5% 落回源槽位的柔和减速尾段 */
    const val CLOSE_VISIBILITY_THRESHOLD = 0.003f

    private val ElegantProfile = MotionSpeedProfile(
        preset = MotionSpeedPreset.ELEGANT,
        boundsSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.ELEGANT),
        closeSpring = LinenMotion.spatialSpring(
            LinenMotion.Spatial.ContainerExit,
            MotionSpeedPreset.ELEGANT,
            visibilityThreshold = CLOSE_VISIBILITY_THRESHOLD,
        ),
        openInitialVelocity = 1.37f,
        predictiveCancelSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.ELEGANT),
        predictiveCommitSpring = LinenMotion.spatialSpring(
            LinenMotion.Spatial.ContainerExit,
            MotionSpeedPreset.ELEGANT,
            visibilityThreshold = CLOSE_VISIBILITY_THRESHOLD,
        ),
        tabExpandSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Compact, MotionSpeedPreset.ELEGANT),
        tabPagerScrollMs = 380,
        silentScrollMs = 360,
        segmentedLeadMs = 340,
        segmentedTrailMs = 460,
        fadeDurationMs = REDUCED_MOTION_FADE_MS,
        isContainerTransformEnabled = true,
        isDepthBlurEnabled = true,
    )

    private val SmoothProfile = MotionSpeedProfile(
        preset = MotionSpeedPreset.SMOOTH,
        boundsSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.SMOOTH),
        closeSpring = LinenMotion.spatialSpring(
            LinenMotion.Spatial.ContainerExit,
            MotionSpeedPreset.SMOOTH,
            visibilityThreshold = CLOSE_VISIBILITY_THRESHOLD,
        ),
        openInitialVelocity = 1.95f,
        predictiveCancelSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.SMOOTH),
        predictiveCommitSpring = LinenMotion.spatialSpring(
            LinenMotion.Spatial.ContainerExit,
            MotionSpeedPreset.SMOOTH,
            visibilityThreshold = CLOSE_VISIBILITY_THRESHOLD,
        ),
        tabExpandSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Compact, MotionSpeedPreset.SMOOTH),
        tabPagerScrollMs = 320,
        silentScrollMs = 300,
        segmentedLeadMs = 280,
        segmentedTrailMs = 380,
        fadeDurationMs = REDUCED_MOTION_FADE_MS,
        isContainerTransformEnabled = true,
        isDepthBlurEnabled = true,
    )

    private val SnappyProfile = MotionSpeedProfile(
        preset = MotionSpeedPreset.SNAPPY,
        boundsSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.SNAPPY),
        closeSpring = LinenMotion.spatialSpring(
            LinenMotion.Spatial.ContainerExit,
            MotionSpeedPreset.SNAPPY,
            visibilityThreshold = CLOSE_VISIBILITY_THRESHOLD,
        ),
        openInitialVelocity = 2.30f,
        predictiveCancelSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.ContainerEnter, MotionSpeedPreset.SNAPPY),
        predictiveCommitSpring = LinenMotion.spatialSpring(
            LinenMotion.Spatial.ContainerExit,
            MotionSpeedPreset.SNAPPY,
            visibilityThreshold = CLOSE_VISIBILITY_THRESHOLD,
        ),
        tabExpandSpring = LinenMotion.spatialSpring(LinenMotion.Spatial.Compact, MotionSpeedPreset.SNAPPY),
        tabPagerScrollMs = 240,
        silentScrollMs = 240,
        segmentedLeadMs = 220,
        segmentedTrailMs = 300,
        fadeDurationMs = REDUCED_MOTION_FADE_MS,
        isContainerTransformEnabled = true,
        isDepthBlurEnabled = true,
    )

    /** 系统「移除动画」降级配置：跳过容器形变、位移与高斯模糊，仅保留轻量淡入淡出。 */
    private val ReducedMotionProfile = MotionSpeedProfile(
        preset = MotionSpeedPreset.SMOOTH,
        boundsSpring = LinenMotion.Snap,
        closeSpring = LinenMotion.Snap,
        openInitialVelocity = 0f,
        predictiveCancelSpring = LinenMotion.Snap,
        predictiveCommitSpring = LinenMotion.Snap,
        tabExpandSpring = LinenMotion.Snap,
        tabPagerScrollMs = 0,
        silentScrollMs = 0,
        segmentedLeadMs = 0,
        segmentedTrailMs = 0,
        fadeDurationMs = REDUCED_MOTION_FADE_MS,
        isContainerTransformEnabled = false,
        isDepthBlurEnabled = false,
    )

    fun profileFor(preset: MotionSpeedPreset): MotionSpeedProfile = when (preset) {
        MotionSpeedPreset.ELEGANT -> ElegantProfile
        MotionSpeedPreset.SMOOTH -> SmoothProfile
        MotionSpeedPreset.SNAPPY -> SnappyProfile
    }

    /** 按当前档位与系统「移除动画」开关解析物理配置。 */
    fun profileFor(preset: MotionSpeedPreset, reducedMotion: Boolean): MotionSpeedProfile =
        if (reducedMotion) ReducedMotionProfile else profileFor(preset)

    /** 默认容器边界弹簧（指向新默认「标准」档） */
    val BoundsSpring: SpringSpec<Float> get() = SmoothProfile.boundsSpring

    /** 底层母页与悬浮底栏最大退场缩放（ColorOS 轻微景深） */
    const val DEPTH_MIN_SCALE = 0.945f

    /** Android 12+ 底层母页最大实时高斯模糊半径（dp） */
    const val DEPTH_MAX_BLUR_DP = 18f

    /** 浅色 / 深色模式底层轻度压暗遮罩上限 */
    const val DEPTH_SCRIM_ALPHA_LIGHT = 0.10f
    const val DEPTH_SCRIM_ALPHA_DARK = 0.32f

    /** 容器飞行中段饱满悬浮大圆角（dp） */
    const val MID_FLIGHT_CORNER_DP = 28f

    /** 收起末段容器实体底板保持 100% 完全不透明的下限阈值（progress >= 0.06f 严格全不透明） */
    const val SURFACE_OPAQUE_FLOOR = 0.06f

    /** 展开方向外框/圆角提前贴边的起点与完全贴边进度（C1 Hermite，轻压缩末段：0.88 -> 0.985） */
    const val EDGE_SETTLE_ANCHOR_PROGRESS = 0.88f
    const val EDGE_SETTLE_PROGRESS = 0.985f

    /** 收起末段虚线非本周卡实体底板的淡出区间（0.14f -> 0f） */
    const val DASHED_SURFACE_FADE_START = 0.14f

    /** 底部悬浮底栏外阴影 / 描边向上安全距（dp），仅在裁切时统一扣减一次 */
    const val BOTTOM_BAR_SHADOW_SAFETY_DP = 5f

    /** 静默滚动落位时安全视口上下预留的呼吸留白（dp） */
    const val SILENT_REVEAL_BREATHING_DP = 12f

    /** 展开壳体快速浮现结束点（亚像素羽化，0 -> 1 在 1.5% 内完成） */
    const val CONTAINER_ALPHA_IN_END = 0.015f

    /** 收起壳体末端羽化区间：2.5% 开始，0% 完全透明 */
    const val CONTAINER_ALPHA_OUT_END = 0.025f
    const val CONTAINER_ALPHA_OUT_START = 0.00f

    /** 源控件交接：展开先实心垫底 1.5% 再退；收起 4.5% -> 2.5% 先实心垫底 */
    const val SOURCE_HOLD_END = 0.015f
    const val SOURCE_FADE_OUT_END = 0.035f
    const val SOURCE_FADE_IN_START = 0.045f
    const val SOURCE_FADE_IN_END = 0.025f

    /**
     * 转场容器整体 alpha（壳体 + 内部快照）：
     * 与源控件严格不交叉：展开在前 1.5% 内拉满，收起在源控件实心后才从 2.5% 淡出。
     */
    fun computeContainerAlpha(progress: Float, isClosing: Boolean): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (!isClosing) {
            easeInOutSmooth(inverseLerp(0f, CONTAINER_ALPHA_IN_END, p))
        } else {
            easeInOutSmooth(inverseLerp(CONTAINER_ALPHA_OUT_START, CONTAINER_ALPHA_OUT_END, p))
        }
    }

    /**
     * 底层真实源控件 alpha：先垫底实心、后让容器淡出，避免 PD 合成总 alpha 低于 1。
     */
    fun computeSourceControlAlpha(progress: Float, isClosing: Boolean): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (!isClosing) {
            if (p <= SOURCE_HOLD_END) {
                1f
            } else {
                1f - easeInOutSmooth(inverseLerp(SOURCE_HOLD_END, SOURCE_FADE_OUT_END, p))
            }
        } else {
            1f - easeInOutSmooth(inverseLerp(SOURCE_FADE_IN_END, SOURCE_FADE_IN_START, p))
        }
    }

    /** 返程收敛阈值：低于该进度时容器外框/内容与源卡片逐像素对齐，随后同一帧原子交接 */
    const val SOURCE_CONVERGENCE_PROGRESS = 0.008f

    /**
     * 场景 A（今日横卡片 / 设置通栏行）双内容 Crossfade：
     * 全部绑定同一空间进度 p，无独立计时器，中途折返严格可逆。
     * - 源内容：`1 - p / 0.26`
     * - 目标内容：`(p - 0.16) / 0.36`
     */
    const val SCENE_A_SOURCE_FADE_END = 0.26f
    const val SCENE_A_TARGET_FADE_START = 0.16f
    const val SCENE_A_TARGET_FADE_END = 0.52f

    /**
     * 场景 B（课表窄竖格 / 顶部 + 按钮）：
     * - 源内容低进度快速淡出：`1 - p / 0.22`
     * - 目标内容：`(p - 0.18) / (0.55 - 0.18)`
     * - 目标内容最小缩放：`lerp(0.84, 1.0, p)`，禁止再按容器宽度比例微缩
     * - 容器底板混色：`lerp(sourceBg, targetSurface, (p / 0.45).coerceIn(0,1))`
     */
    const val SCENE_B_SOURCE_FADE_END = 0.22f
    const val SCENE_B_TARGET_FADE_START = 0.18f
    const val SCENE_B_TARGET_FADE_END = 0.55f
    const val SCENE_B_MIN_TARGET_SCALE = 0.84f
    const val SCENE_B_BACKGROUND_BLEND_END = 0.45f

    /** 源卡片快照几何接近度门控（仅非锚点兜底路径保留） */
    const val SOURCE_GEOMETRY_FULL_EXCESS = 0.10f
    const val SOURCE_GEOMETRY_FADE_EXCESS = 1.20f

    /** 全宽卡片去程底边柔和羽化：容器高度达到目标高度 88% 时完全消退，72% 以下保持全强 */
    const val BOTTOM_EDGE_FEATHER_FULL_RATIO = 0.72f
    const val BOTTOM_EDGE_FEATHER_END_RATIO = 0.88f

    /** 场景 A 源内容 / 目标内容透明度（展开与收起共用同一 p 纯函数） */
    fun computeFadeThroughSourceAlpha(
        progress: Float,
        @Suppress("UNUSED_PARAMETER") isClosing: Boolean,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        return (1f - p / SCENE_A_SOURCE_FADE_END).coerceIn(0f, 1f)
    }

    fun computeFadeThroughTargetAlpha(
        progress: Float,
        @Suppress("UNUSED_PARAMETER") isClosing: Boolean,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        val span = (SCENE_A_TARGET_FADE_END - SCENE_A_TARGET_FADE_START).coerceAtLeast(0.0001f)
        return ((p - SCENE_A_TARGET_FADE_START) / span).coerceIn(0f, 1f)
    }

    /** 场景 B 源快照透明度：低进度段 0..0.22 快速淡出 / 重现 */
    fun computeSceneBSourceAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return (1f - p / SCENE_B_SOURCE_FADE_END).coerceIn(0f, 1f)
    }

    /** 场景 B 目标详情内容透明度：0.18..0.55 错峰淡入 / 淡出 */
    fun computeSceneBTargetAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val span = (SCENE_B_TARGET_FADE_END - SCENE_B_TARGET_FADE_START).coerceAtLeast(0.0001f)
        return ((p - SCENE_B_TARGET_FADE_START) / span).coerceIn(0f, 1f)
    }

    /** 场景 B 目标内容缩放：lerp(0.84, 1.0, p)，避免窄竖格内微缩蚂蚁字 */
    fun computeSceneBTargetScale(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return lerp(SCENE_B_MIN_TARGET_SCALE, 1f, p)
    }

    /** 场景 B 底板颜色融合进度：p / 0.45，夹紧 0..1 */
    fun computeSceneBBackgroundBlend(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        return (p / SCENE_B_BACKGROUND_BLEND_END).coerceIn(0f, 1f)
    }

    /**
     * 源快照几何接近度门控（轻量级极端比例保护）：
     * 容器相对源卡片放大余量 <=10% 完全显示、>=120% 完全隐藏，中间平滑过渡；
     * 与 0.28..0.03 的返程淡入曲线配合，确保源卡片在缩回原位前已清晰浮现且无异常嵌套。
     */
    fun computeSourceGeometryRevealGate(
        containerWidthPx: Float,
        containerHeightPx: Float,
        sourceWidthPx: Float,
        sourceHeightPx: Float,
        fullExcess: Float = SOURCE_GEOMETRY_FULL_EXCESS,
        fadeExcess: Float = SOURCE_GEOMETRY_FADE_EXCESS,
    ): Float {
        if (sourceWidthPx <= 1f || sourceHeightPx <= 1f) return 1f
        val widthExcess = containerWidthPx / sourceWidthPx - 1f
        val heightExcess = containerHeightPx / sourceHeightPx - 1f
        val excess = maxOf(widthExcess, heightExcess, 0f)
        if (excess <= fullExcess) return 1f
        if (excess >= fadeExcess) return 0f
        return 1f - easeInOutSmooth(inverseLerp(fullExcess, fadeExcess, excess))
    }

    /**
     * 全宽卡片去程底部羽化遮罩强度：
     * 容器高度 >= 目标高度 88% 时为 0（完全消退），<=72% 时为 1，中间平滑过渡，
     * 让被容器圆角底边裁到的详情内容柔和溶入底色，避免横腰硬切文字。
     */
    fun computeBottomEdgeFeatherAlpha(
        containerHeightPx: Float,
        targetHeightPx: Float,
    ): Float {
        if (targetHeightPx <= 1f) return 0f
        val ratio = containerHeightPx / targetHeightPx
        if (ratio >= BOTTOM_EDGE_FEATHER_END_RATIO) return 0f
        if (ratio <= BOTTOM_EDGE_FEATHER_FULL_RATIO) return 1f
        return 1f - easeInOutSmooth(
            inverseLerp(
                BOTTOM_EDGE_FEATHER_FULL_RATIO,
                BOTTOM_EDGE_FEATHER_END_RATIO,
                ratio,
            ),
        )
    }

    /**
     * 收起方向视觉进度重映射：
     * 将原始飞行进度 [SOURCE_CONVERGENCE_PROGRESS=0.008, 1f] 连续映射到 [0f, 1f]，
     * 保证底色插值、阴影/高光、内容淡变、景深 Blur 与 Scrim 在收敛交接点精确归零，
     * 消除 finishDismiss 最后一帧的微灰/微糊阶跃。
     */
    fun computeClosingVisualProgress(rawProgress: Float): Float {
        val p = rawProgress.coerceIn(0f, 1f)
        val eps = SOURCE_CONVERGENCE_PROGRESS
        val span = 1f - eps
        if (span <= 0.0001f) return p
        return ((p - eps) / span).coerceIn(0f, 1f)
    }

    /**
     * 统一景深主曲线：与容器 Bounds 共用同一 flightProgress，但改用感知非线性曲线：
     * - 展开：`raw -> ((raw - 0.08) / 0.84).clamp(0,1).pow(1.45)`，启动死区防止背景抢跑发糊；
     * - 收起：`raw -> ((raw - 0.10) / 0.90).clamp(0,1).pow(1.50)`，与落位同步恢复清晰；
     * - 方向翻转 / 预测返回通过 anchorProgress / anchorDepth 归一化保持连续，不产生跳变或反跳。
     */
    fun computeUnifiedDepthProgress(
        progress: Float,
        isClosing: Boolean,
        anchorProgress: Float,
        anchorDepth: Float,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        val aP = anchorProgress.coerceIn(0f, 1f)
        val aD = anchorDepth.coerceIn(0f, 1f)
        return if (!isClosing) {
            val fStart = computeDepthOpenCurve(aP)
            val fNow = computeDepthOpenCurve(p)
            when {
                aP <= 0.001f && aD <= 0.001f -> fNow
                aP <= 0.001f -> (aD + (1f - aD) * fNow).coerceIn(0f, 1f)
                1f - fStart <= 0.001f -> {
                    if (aP >= 0.999f) {
                        1f
                    } else {
                        val endP = minOf(1f, aP + 0.30f)
                        val u = ((p - aP) / (endP - aP)).coerceIn(0f, 1f)
                        (aD + (1f - aD) * easeInOutSmooth(u)).coerceIn(0f, 1f)
                    }
                }
                else -> (aD + (1f - aD) * ((fNow - fStart) / (1f - fStart))).coerceIn(0f, 1f)
            }
        } else {
            val fStart = computeDepthCloseCurve(aP)
            val fNow = computeDepthCloseCurve(p)
            when {
                aP <= 0.001f -> 0f
                fStart <= 0.001f ->
                    (aD * easeInOutSmooth((p / aP).coerceIn(0f, 1f))).coerceIn(0f, 1f)
                else -> (aD * (fNow / fStart)).coerceIn(0f, 1f)
            }
        }
    }

    /**
     * 分角圆角插值：四角各自从源槽位实际圆角（含设置分组项 16dp / 0dp 四角）随进度 p 平滑插值至屏幕物理大圆角；
     * 不再强行在中途跳到 28dp 饱满大圆角，且始终受当前容器短边一半约束，避免设置行收起时被压成突兀胶囊。
     */
    fun computeContainerCornerRadiiDp(
        sourceRadii: CornerRadiiDp,
        screenCornerDp: Float,
        progress: Float,
        @Suppress("UNUSED_PARAMETER") sourceRect: Rect,
        @Suppress("UNUSED_PARAMETER") targetRect: Rect,
        currentRect: Rect,
        density: Float = 1f,
    ): CornerRadiiDp {
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return sourceRadii
        if (p >= 1f) return CornerRadiiDp.all(screenCornerDp)

        val invDensity = 1f / density.coerceAtLeast(0.01f)
        val curMinor = (minOf(currentRect.width, currentRect.height) * invDensity).coerceAtLeast(0f)
        val maxCorner = curMinor / 2f
        val eased = easeInOutSmooth(p)

        fun resolveCorner(sourceDp: Float): Float {
            val base = sourceDp.coerceAtLeast(0f)
            return lerp(base, screenCornerDp, eased).coerceIn(0f, maxCorner)
        }

        return CornerRadiiDp(
            topStartDp = resolveCorner(sourceRadii.topStartDp),
            topEndDp = resolveCorner(sourceRadii.topEndDp),
            bottomEndDp = resolveCorner(sourceRadii.bottomEndDp),
            bottomStartDp = resolveCorner(sourceRadii.bottomStartDp),
        )
    }

    /** 预测性返回最大缩窗比例与 2D 位移系数 */
    const val PREDICTIVE_MIN_SCALE = 0.88f
    const val PREDICTIVE_MAX_X_FRACTION = 0.085f
    const val PREDICTIVE_MAX_Y_FRACTION = 0.08f

    /**
     * 飞行容器实体底板透明度：
     * - 非虚线卡在存在有效锚点时，对 `p >= 0f` 全程死锁 `1f` 绝对不透明（避免 `p = 0f` 首帧门控或收起末段透出底层相邻卡片）；
     * - 虚线卡在 `p >= 0.06f` 或内容可见时保持 `1f`，极末段平滑交接；
     * - 无有效锚点降级时（如删除/漂移），随进度平滑淡出。
     */
    fun computeContainerSurfaceAlpha(
        progress: Float,
        hasValidAnchor: Boolean,
        contentVisible: Boolean = false,
        isDashedCard: Boolean = false,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        if (!hasValidAnchor) return p
        if (!isDashedCard) return 1f
        if (p >= SURFACE_OPAQUE_FLOOR || contentVisible) return 1f
        return (p / SURFACE_OPAQUE_FLOOR).coerceIn(0f, 1f)
    }

    /**
     * 小容器状态下的目标页顶部状态栏内边距向上抵消偏移（px，非正值）：
     * - 满屏贴顶（`containerTopPx <= 0f` 或 `progress >= 1f`）返回 `0f`，完整保留全屏状态栏避让；
     * - 容器缩在状态栏下方（`containerTopPx > 0f`）时，返回 `-min(containerTopPx, statusBarHeightPx) * (1f - progress)`，
     *   消除目标页自带 `statusBarsPadding()` 造成的标题栏下沉压行现象。
     */
    fun computeTargetTopInsetCompensationPx(
        containerTopPx: Float,
        statusBarHeightPx: Float,
        progress: Float,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        if (containerTopPx <= 0f || statusBarHeightPx <= 0f || p >= 1f) return 0f
        return -minOf(containerTopPx, statusBarHeightPx) * (1f - p)
    }

    /**
     * 展开方向外框 / 圆角的提前贴边映射：
     * - `0f -> 0.88f` 严格恒等，完整保留前中段从容舒展的节奏；
     * - `0.88f -> 0.985f` 用 C1 连续 Hermite（起点斜率 1、终点斜率 0）轻压缩末段拖尾；
     * - `>= 0.985f` 恒为 `1f`，外框与底部圆角已完全贴合全屏。
     * 仅用于展开方向；收起 / 预测性返回由控制器按当前实际绘制进度无缝衔接，绝不允许闪缩。
     */
    fun computeContainerBoundsProgress(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        if (p <= EDGE_SETTLE_ANCHOR_PROGRESS) return p
        if (p >= EDGE_SETTLE_PROGRESS) return 1f
        val span = EDGE_SETTLE_PROGRESS - EDGE_SETTLE_ANCHOR_PROGRESS
        val u = ((p - EDGE_SETTLE_ANCHOR_PROGRESS) / span).coerceIn(0f, 1f)
        val h00 = 2f * u * u * u - 3f * u * u + 1f
        val h10 = u * u * u - 2f * u * u + u
        val h01 = -2f * u * u * u + 3f * u * u
        return (h00 * EDGE_SETTLE_ANCHOR_PROGRESS + h10 * span + h01).coerceIn(0f, 1f)
    }

    /**
     * 实体底板颜色在「源控件真实底色」与「目标全屏页面底色」之间的混合进度（按色差等级分流）：
     * - 低色差同色系源（`!isHighContrast`）：展开 `smoothstep(0.00 -> 0.30)`、收起 `smoothstep(0.16 -> 0.68)`，
     *   让彩色课程块在落入网格前提前恢复原本淡彩底色，避免白卡落地跳色；
     * - 高反差反色源（`isHighContrast`）：展开 `smoothstep(0.08 -> 0.26)`、收起 `smoothstep(0.24 -> 0.36)`，
     *   压缩并延后切色窗，紧贴源胶囊切黑完成段，避免中灰大胶囊期提前暴露深色主体。
     */
    fun computeSurfaceColorBlendProgress(
        progress: Float,
        isClosing: Boolean,
        isHighContrast: Boolean = true,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (!isClosing) {
            val start = if (isHighContrast) 0.08f else 0.00f
            val end = if (isHighContrast) 0.26f else 0.30f
            easeInOutSmooth(inverseLerp(start, end, p))
        } else {
            val start = if (isHighContrast) 0.24f else 0.16f
            val end = if (isHighContrast) 0.36f else 0.68f
            easeInOutSmooth(inverseLerp(start, end, p))
        }
    }

    /**
     * 虚线非本周卡收起末段实体底板淡出系数：
     * - `p >= 0.14f` 恒为 `1f`，目标页退场前绝不透底；
     * - `0.14f -> 0f` 用 smoothstep 从 `1f` 平滑降到 `0f`，与源卡片快照同步交回虚线框。
     */
    fun computeDashedSurfaceFillAlpha(progress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        if (p >= DASHED_SURFACE_FADE_START) return 1f
        val t = (p / DASHED_SURFACE_FADE_START).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    /**
     * 源快照内容透明度（按色差等级分流，消除纯零空白死区与中段纯色空壳）：
     * - 展开（EaseOut）：高反差 `0.00 -> 0.19`，低色差 `0.00 -> 0.24`，由 `1 -> 0`；
     * - 收起：
     *   - 高反差 `0.34 -> 0.18`（EaseOut 快速浮现，紧贴底色切黑完成段，杜绝中灰期双层套娃）；
     *   - 低色差 `0.50 -> 0.20`（smoothstep，前移 0.06 在目标退至 ~10%–15% 时顺滑接棒，消除 1 帧纯色空壳）。
     */
    fun computeSourceContentAlpha(
        progress: Float,
        isClosing: Boolean,
        isHighContrast: Boolean = true,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (!isClosing) {
            val end = if (isHighContrast) 0.19f else 0.24f
            1f - easeOutPower(inverseLerp(0f, end, p), 2f)
        } else if (isHighContrast) {
            val fadeInT = (1f - inverseLerp(0.18f, 0.34f, p)).coerceIn(0f, 1f)
            easeOutPower(fadeInT, 2f)
        } else {
            1f - easeInOutSmooth(inverseLerp(0.20f, 0.50f, p))
        }
    }

    /**
     * 目标页内容透明度（按色差等级分流，低透明度区柔和接力）：
     * - 展开（EaseOutCubic）：高反差 `0.18 -> 0.54`，低色差 `0.14 -> 0.56`，由 `0 -> 1`；
     * - 收起（smoothstep）：高反差 `0.90 -> 0.315`（紧接 `0.34 -> 0.18` 源胶囊入场，零空帧），低色差 `0.90 -> 0.34`，由 `1 -> 0`。
     */
    fun computeTargetContentAlpha(
        progress: Float,
        isClosing: Boolean,
        isHighContrast: Boolean = true,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (!isClosing) {
            val start = if (isHighContrast) 0.18f else 0.14f
            val end = if (isHighContrast) 0.54f else 0.56f
            easeOutPower(inverseLerp(start, end, p), 3f)
        } else {
            val start = if (isHighContrast) 0.315f else 0.34f
            easeInOutSmooth(inverseLerp(start, 0.90f, p))
        }
    }

    /**
     * 源卡片快照在飞行容器内的严格等比防放大缩放因子：
     * - 最大缩放恒不超过 `1.0f`，彻底杜绝 7 列窄课表卡片在较宽飞行容器中被放大成 1.5–2.5x 巨型字体；
     * - 容器宽于源卡片时保持 `1.0f` 原字号居中锚定，周边空白由实体同色底板自然填充；
     * - 仅当容器窄于源卡片宽度时才等比缩入（底部被视口裁切的卡片高度变小时仍保持 1.0f，由外层圆角框自然裁切）。
     */
    fun computeSourceSnapshotScale(
        containerWidthPx: Float,
        sourceWidthPx: Float,
        maxScale: Float = 1f,
    ): Float {
        if (sourceWidthPx <= 1f) return 1f
        return (containerWidthPx / sourceWidthPx).coerceIn(0.01f, maxScale.coerceAtLeast(0.01f))
    }

    /**
     * 高反差全胶囊/圆形源（如 `+ 添加课程`）收起中段的等比居中铺满缩放因子：
     * - 按 `max(curW / srcW, curH / srcH)` 等比放大至完整覆盖当前容器四边（外层由圆角 `clipPath` 精准裁切），
     *   彻底消除“外层中灰大胶囊 + 内部小一号深色源胶囊”的双层套娃边界；
     * - 随着容器缩回源尺寸，平滑单调回到 `1.0f`，文字保持 1:1 等比无拉伸。
     */
    fun computeHighContrastPillSnapshotScale(
        containerWidthPx: Float,
        containerHeightPx: Float,
        sourceWidthPx: Float,
        sourceHeightPx: Float,
    ): Float {
        if (sourceWidthPx <= 1f || sourceHeightPx <= 1f) return 1f
        val coverScale = maxOf(containerWidthPx / sourceWidthPx, containerHeightPx / sourceHeightPx)
        return coverScale.coerceIn(0.01f, 2.2f)
    }

    /** 判断源锚点是否为圆形/全胶囊源（与 `computeContainerCornerRadiusDp` 使用完全一致的 `0.42f` 比例阈值） */
    fun isPillOrCircleSource(
        sourceCornerDp: Float,
        sourceWidthPx: Float,
        sourceHeightPx: Float,
        density: Float,
    ): Boolean {
        val safeMinorDp = (minOf(sourceWidthPx, sourceHeightPx) / density.coerceAtLeast(0.01f)).coerceAtLeast(1f)
        return sourceCornerDp >= safeMinorDp * 0.42f
    }

    /**
     * 目标页完全遮蔽底层画布后，把被顶部表头 / 底部悬浮底栏遮挡的卡片完整推入安全可视区所需的静默滚动增量（px）。
     * 语义与 `scrollState.scrollTo(value + delta)` 一致：正值表示内容上移（卡片向上滚入），负值表示向下回滚。
     * - 卡片已完整落在预留呼吸留白后的安全区内：返回 `0f`，绝不无谓滚动；
     * - 超长连堂卡（高度 >= 安全区高度）：优先把顶边对齐到 `safeTop + breathingMarginPx`，保证顶部不压表头；
     * - 底部被遮挡：取最小正增量，并钳制滚动后顶边不越过安全顶边；
     * - 顶部被遮挡：取最小负增量，把顶边拉回安全区。
     */
    fun computeSilentRevealScrollDeltaPx(
        rawBounds: Rect,
        safeViewport: Rect,
        breathingMarginPx: Float,
    ): Float {
        if (rawBounds.width <= 1f || rawBounds.height <= 1f) return 0f
        val margin = breathingMarginPx.coerceAtLeast(0f)
        val safeTop = safeViewport.top + margin
        val safeBottom = safeViewport.bottom - margin
        val safeHeight = safeBottom - safeTop
        if (safeHeight <= 1f) return 0f
        val delta = when {
            rawBounds.height >= safeHeight -> rawBounds.top - safeTop
            rawBounds.bottom > safeBottom -> minOf(rawBounds.bottom - safeBottom, rawBounds.top - safeTop)
            rawBounds.top < safeTop -> rawBounds.top - safeTop
            else -> 0f
        }
        return if (abs(delta) < 0.5f) 0f else delta
    }

    /** 展开方向视觉防穿模掩膜：完全收束保持到该进度，随后 smoothstep 释放 */
    const val OVERLAY_CLIP_RELEASE_START = 0.05f
    const val OVERLAY_CLIP_RELEASE_END = 0.22f

    /** 收起方向视觉防穿模掩膜：该进度以下重新收束，0.24f 以上完全释放 */
    const val OVERLAY_CLIP_ENGAGE_START = 0.24f
    const val OVERLAY_CLIP_ENGAGE_END = 0.04f

    /**
     * 飞行容器垂直视觉防穿模掩膜释放进度：
     * - `1f` = 完全不裁切；`0f` = 完全收束到「表头下沿 .. 悬浮底栏上沿」的视觉安全边界；
     * - 展开方向 `p <= 0.05f` 保持收束（卡片从底栏/表头背后滑出，绝不压在清晰 Tab 栏上），
     *   `0.05f -> 0.22f` smoothstep 释放（此时底栏已被景深模糊，视觉自然）；
     * - 收起方向 `p >= 0.24f` 完全释放，`0.24f -> 0.04f` smoothstep 收紧：
     *   静默滚动已完整落位的卡片目标在掩膜内侧，天然零裁切；未落位/超长卡自然滑回底栏背后。
     */
    fun computeOverlayVerticalClipProgress(progress: Float, isClosing: Boolean): Float {
        val p = progress.coerceIn(0f, 1f)
        return if (!isClosing) {
            when {
                p <= OVERLAY_CLIP_RELEASE_START -> 0f
                p >= OVERLAY_CLIP_RELEASE_END -> 1f
                else -> easeInOutSmooth(
                    (p - OVERLAY_CLIP_RELEASE_START) /
                        (OVERLAY_CLIP_RELEASE_END - OVERLAY_CLIP_RELEASE_START),
                )
            }
        } else {
            when {
                p >= OVERLAY_CLIP_ENGAGE_START -> 1f
                p <= OVERLAY_CLIP_ENGAGE_END -> 0f
                else -> easeInOutSmooth(
                    (p - OVERLAY_CLIP_ENGAGE_END) /
                        (OVERLAY_CLIP_ENGAGE_START - OVERLAY_CLIP_ENGAGE_END),
                )
            }
        }
    }

    // ===== 宽高双轴非对称进度 =====

    /** 展开方向宽度领先量（t=0.35 时宽度进度 ≈ 0.396） */
    const val OPEN_WIDTH_LEAD = 0.05f

    /** 收起方向高度领先量（t=0.5 时高度进度 ≈ 0.56） */
    const val CLOSE_HEIGHT_LEAD = 0.06f

    /**
     * 轴进度领先映射：`t + lead * 4t(1-t)`，两端严格 0/1、全区间单调，
     * 峰值领先量落在 t=0.5（4t(1-t) 的最大值），不会把进度推过 1。
     */
    fun computeAxisLeadProgress(t: Float, lead: Float): Float {
        val p = t.coerceIn(0f, 1f)
        return (p + lead * 4f * p * (1f - p)).coerceIn(0f, 1f)
    }

    /** 轴解耦矩形插值：左右边缘随宽度进度，上下边缘随高度进度，中心 X/Y 自然各随其轴 */
    fun lerpRectAxis(start: Rect, end: Rect, widthProgress: Float, heightProgress: Float): Rect {
        val pw = widthProgress.coerceIn(0f, 1f)
        val ph = heightProgress.coerceIn(0f, 1f)
        return Rect(
            left = lerp(start.left, end.left, pw),
            top = lerp(start.top, end.top, ph),
            right = lerp(start.right, end.right, pw),
            bottom = lerp(start.bottom, end.bottom, ph),
        )
    }

    // ===== 背景景深感知曲线（启动/落地死区 + 幂次爬升/释放，与容器视觉面积同步） =====

    const val DEPTH_OPEN_DEAD_ZONE = 0.08f
    const val DEPTH_OPEN_SPAN = 0.84f
    const val DEPTH_OPEN_POWER = 1.45f
    const val DEPTH_CLOSE_DEAD_ZONE = 0.10f
    const val DEPTH_CLOSE_SPAN = 0.90f
    const val DEPTH_CLOSE_POWER = 1.50f

    /** 展开：0..0.08 保持 0（按钮起飞前背景不抢跑发糊），随后向 1 幂次柔和爬升。 */
    fun computeDepthOpenCurve(progress: Float): Float {
        val raw = ((progress.coerceIn(0f, 1f) - DEPTH_OPEN_DEAD_ZONE) / DEPTH_OPEN_SPAN)
            .coerceIn(0f, 1f)
        return raw.pow(DEPTH_OPEN_POWER)
    }

    /** 收起：0.10 以下彻底清零，0.10..1.0 按 1.50 次幂与容器落位同步恢复清晰。 */
    fun computeDepthCloseCurve(progress: Float): Float {
        val raw = ((progress.coerceIn(0f, 1f) - DEPTH_CLOSE_DEAD_ZONE) / DEPTH_CLOSE_SPAN)
            .coerceIn(0f, 1f)
        return raw.pow(DEPTH_CLOSE_POWER)
    }

    /**
     * 方向反转连续性锚点归一化：
     * - 展开：从 `anchorDepth` 连续升到 1；`anchorP >= 0.55f` 时 `fOpen(anchorP) == 1f`，
     *   改走镜像平滑分支（`smoothstep(anchorP, anchorP+0.30f, p)`），彻底杜绝 0/0 NaN；
     * - 收起：从 `anchorDepth` 连续降到 0；极早打断（`fClose(anchorP) ~ 0`）时按剩余行程清完。
     */
    fun computeAnchoredDepthProgress(
        progress: Float,
        isClosing: Boolean,
        anchorProgress: Float,
        anchorDepth: Float,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        val aD = anchorDepth.coerceIn(0f, 1f)
        val aP = anchorProgress.coerceIn(0f, 1f)
        return if (!isClosing) {
            val fStart = computeDepthOpenCurve(aP)
            val fNow = computeDepthOpenCurve(p)
            when {
                aP <= 0.001f && aD <= 0.001f -> fNow
                aP <= 0.001f -> (aD + (1f - aD) * fNow).coerceIn(0f, 1f)
                1f - fStart <= 0.001f -> {
                    if (aP >= 0.999f) {
                        1f
                    } else {
                        val endP = minOf(1f, aP + 0.30f)
                        val u = ((p - aP) / (endP - aP)).coerceIn(0f, 1f)
                        (aD + (1f - aD) * easeInOutSmooth(u)).coerceIn(0f, 1f)
                    }
                }
                else -> (aD + (1f - aD) * ((fNow - fStart) / (1f - fStart)).coerceIn(0f, 1f))
                    .coerceIn(0f, 1f)
            }
        } else {
            val fStart = computeDepthCloseCurve(aP)
            val fNow = computeDepthCloseCurve(p)
            when {
                aP <= 0.001f -> 0f
                fStart <= 0.001f -> (aD * easeInOutSmooth((p / aP).coerceIn(0f, 1f))).coerceIn(0f, 1f)
                else -> (aD * (fNow / fStart)).coerceIn(0f, 1f)
            }
        }
    }

    // ===== 详情页底部操作栏展开错峰显现 =====

    const val FOOTER_ENTER_START = 0.32f
    const val FOOTER_ENTER_END = 0.72f

    /**
     * 底栏仅在展开入场阶段 `0.32 -> 0.72` 做微幅错峰淡入；
     * 静止态及普通收起 / 预测性拖拽 / 提交收起态统一保持 1f，由宿主 targetContentAlpha
     * 对整页内容统一淡出，杜绝底栏提前变灰并被 targetSnapshotLayer 定格。
     */
    fun computeFooterProgress(
        progress: Float,
        predictiveProgress: Float,
        isPredictiveCommitClosing: Boolean = false,
        isClosing: Boolean = false,
    ): Float {
        if (isClosing || isPredictiveCommitClosing || predictiveProgress > 0.001f) return 1f
        val p = progress.coerceIn(0f, 1f)
        return easeInOutSmooth(inverseLerp(FOOTER_ENTER_START, FOOTER_ENTER_END, p))
    }

    // ===== 飞行中段轮廓线与浅色微投影 =====

    const val FLIGHT_RIM_PEAK_ALPHA = 0.10f
    const val LIGHT_FLIGHT_RIM_PEAK_ALPHA = 0.06f
    const val LIGHT_FLIGHT_SHADOW_PEAK_ALPHA = 0.025f

    /**
     * 深色飞行描边透明度：`p ∈ [0.10, 0.90]` 中段峰值 0.10，两端平滑归零；
     * 预测性侧滑缩窗期（p 恒为 1）用 `pBack` 补一条轮廓，避免黑底浮窗丢失受光边缘。
     */
    fun computeFlightRimAlpha(progress: Float, predictiveProgress: Float): Float {
        val p = progress.coerceIn(0f, 1f)
        val back = predictiveProgress.coerceIn(0f, 1f)
        val rampIn = easeInOutSmooth(((p - 0.10f) / 0.40f).coerceIn(0f, 1f))
        val rampOut = 1f - easeInOutSmooth(((p - 0.50f) / 0.40f).coerceIn(0f, 1f))
        val base = FLIGHT_RIM_PEAK_ALPHA * rampIn * rampOut
        val backBoost = FLIGHT_RIM_PEAK_ALPHA * easeInOutSmooth(((back - 0.02f) / 0.18f).coerceIn(0f, 1f))
        return maxOf(base, backBoost).coerceIn(0f, FLIGHT_RIM_PEAK_ALPHA)
    }

    /** 归一化飞行边缘强调强度（`0f..1f`）：在 `p=0` 与 `p=1 && pBack=0` 时严格归零 */
    fun computeFlightRimStrength(progress: Float, predictiveProgress: Float): Float =
        (computeFlightRimAlpha(progress, predictiveProgress) / FLIGHT_RIM_PEAK_ALPHA).coerceIn(0f, 1f)

    /** 浅色模式极细内缩轮廓线透明度（峰值 `0.06f`） */
    fun computeLightFlightRimAlpha(progress: Float, predictiveProgress: Float): Float =
        LIGHT_FLIGHT_RIM_PEAK_ALPHA * computeFlightRimStrength(progress, predictiveProgress)

    /** 浅色模式极轻环境投影总透明度（峰值 `0.025f`，层级主要由背景景深微缩与模糊承担） */
    fun computeLightFlightShadowAlpha(progress: Float, predictiveProgress: Float): Float =
        LIGHT_FLIGHT_SHADOW_PEAK_ALPHA * computeFlightRimStrength(progress, predictiveProgress)

    /**
     * 预测性返回提交初速换算：
     * 手势正向推进时 `predictiveVelocity > 0`，需取反并乘以 `0.35f` 收敛至 `[-2.2f, 0f]`，
     * 保留轻微惯性顺滑感并与点击返回键的节奏接近；回拉或停稳时归 `0f`。
     */
    fun computePredictiveReleaseVelocity(predictiveVelocityPerSec: Float): Float {
        if (predictiveVelocityPerSec <= 0f) return 0f
        return (-predictiveVelocityPerSec * 0.35f).coerceIn(-2.2f, 0f)
    }

    /**
     * 预测性拖拽实时悬窗矩形（拖拽绘制帧与松手提交回退计算共用同一纯函数，保证 < 0.5px 零跳变）：
     * - 满屏侧滑（`flightProgress >= 0.99f`）：直接返回 2D 缩窗 `backRect`；
     * - 展开半途侧滑（`flightProgress < 0.99f` 且 `dragStartRect != null`）：按双轴领先公式从 `dragStartRect` 混合至 `backRect`。
     */
    fun computePredictiveDragRect(
        predictiveProgress: Float,
        swipeEdge: Int,
        touchYDeltaPx: Float,
        rootWidthPx: Float,
        rootHeightPx: Float,
        flightBoundsProgress: Float,
        openingAxisProgress: Float,
        dragStartRect: Rect?,
    ): Rect {
        val backRect = computePredictiveBackRect(
            progress = predictiveProgress,
            swipeEdge = swipeEdge,
            touchYDeltaPx = touchYDeltaPx,
            rootWidthPx = rootWidthPx,
            rootHeightPx = rootHeightPx,
        )
        val validDragStart = dragStartRect != null &&
            dragStartRect.width > 1f &&
            dragStartRect.height > 1f
        return if (
            predictiveProgress <= 0.001f ||
            flightBoundsProgress >= 0.98f ||
            !validDragStart
        ) {
            backRect
        } else {
            lerpRectAxis(
                start = dragStartRect,
                end = backRect,
                widthProgress = computeAxisLeadProgress(openingAxisProgress, OPEN_WIDTH_LEAD),
                heightProgress = openingAxisProgress,
            )
        }
    }

    /**
     * 计算源锚点与可视滚动视口 / 悬浮底栏安全区的有效可见交集矩形：
     * - 防止位于课表底部、部分被悬浮底栏遮挡的卡片在收起末段戳穿并盖住悬浮底栏；
     * - 若卡片完全被底栏或滚动视口遮挡（有效宽/高过小），返回 `null` 触发安全原位微缩淡出。
     */
    fun clipAnchorToVisibleBounds(
        rawBounds: Rect,
        viewportClipRect: Rect?,
        bottomOccludingTopPx: Float?,
        minVisibleDimensionPx: Float = 20f,
        bottomInsetPx: Float = 0f,
    ): Rect? {
        if (rawBounds.width <= 1f || rawBounds.height <= 1f) return null
        var left = rawBounds.left
        var top = rawBounds.top
        var right = rawBounds.right
        var bottom = rawBounds.bottom

        if (viewportClipRect != null) {
            left = maxOf(left, viewportClipRect.left)
            top = maxOf(top, viewportClipRect.top)
            right = minOf(right, viewportClipRect.right)
            bottom = minOf(bottom, viewportClipRect.bottom)
        }
        if (bottomOccludingTopPx != null && bottomOccludingTopPx > 0f) {
            // 统一在此处扣减底栏外阴影安全距，采集端只上报纯净 bar top，严禁两处重复扣减
            val safeTop = (bottomOccludingTopPx - bottomInsetPx).coerceAtLeast(0f)
            bottom = minOf(bottom, safeTop)
        }

        if (right - left < minVisibleDimensionPx || bottom - top < minVisibleDimensionPx) {
            return null
        }
        return Rect(left = left, top = top, right = right, bottom = bottom)
    }

    /**
     * 飞行圆角曲线（含物理屏幕圆角与容器短边约束）：
     * - 预测性返回拖拽：从屏幕圆角平滑抬升至受当前容器高度约束的克制浮窗圆角；
     * - 预测性提交：从松手瞬间圆角顺滑收敛至源槽位实际圆角；
     * - 常规展开 / 收起：从源槽位实际圆角直接平滑插值至屏幕物理大圆角，
     *   不做 `28dp` 强跳变；若容器高度较小时，圆角始终不超过当前高度一半（消除设置行扁胶囊感）。
     */
    fun computeFlightCornerRadiusDp(
        progress: Float,
        sourceCornerDp: Float,
        screenCornerDp: Float,
        predictiveProgress: Float = 0f,
        commitStartCornerDp: Float? = null,
        containerHeightPx: Float = 0f,
        density: Float = 1f,
    ): Float {
        val p = progress.coerceIn(0f, 1f)
        val backP = predictiveProgress.coerceIn(0f, 1f)
        val maxByHeight = if (containerHeightPx > 1f && density > 0f) {
            (containerHeightPx / density) * 0.5f
        } else {
            Float.MAX_VALUE
        }
        val baseCorner = when {
            backP > 0.0001f -> {
                val floatingCorner = minOf(
                    MID_FLIGHT_CORNER_DP,
                    maxByHeight,
                ).coerceAtLeast(minOf(screenCornerDp, maxByHeight))
                val easedBack = easeOutPower(backP, 1.5f)
                lerp(screenCornerDp, floatingCorner, easedBack)
            }
            commitStartCornerDp != null -> {
                // progress 从 1f（松手浮窗态）落向 0f（源卡片态）
                val eased = easeOutPower(1f - p, 1.25f)
                lerp(commitStartCornerDp, sourceCornerDp, eased)
            }
            else -> {
                val eased = easeInOutSmooth(p)
                lerp(sourceCornerDp, screenCornerDp, eased)
            }
        }
        return baseCorner.coerceIn(0f, maxByHeight)
    }

    /** 底层画布缩退比例：`1.0f -> 0.945f`（effectiveProgress 已由感知景深曲线重映射） */
    fun computeDepthScale(effectiveProgress: Float): Float {
        val p = effectiveProgress.coerceIn(0f, 1f)
        return lerp(1f, DEPTH_MIN_SCALE, p)
    }

    /** 底层实时高斯模糊半径（按 `0.25.dp` 量化步进，静止态严格归 `0f` 以释放 RenderEffect） */
    fun computeDepthBlurDp(effectiveProgress: Float): Float {
        val p = effectiveProgress.coerceIn(0f, 1f)
        if (p <= 0.005f) return 0f
        val raw = p * DEPTH_MAX_BLUR_DP
        return (raw * 4f).roundToInt() / 4f
    }

    /** 底层浅/深色自适应压暗遮罩透明度 */
    fun computeDepthScrimAlpha(effectiveProgress: Float, isDark: Boolean): Float {
        val p = effectiveProgress.coerceIn(0f, 1f)
        val maxAlpha = if (isDark) DEPTH_SCRIM_ALPHA_DARK else DEPTH_SCRIM_ALPHA_LIGHT
        return p * maxAlpha
    }

    /** 容器落地阴影强度：`0.04 -> 0.22` 平滑归零，避免源按钮外圈灰晕。 */
    fun computeLandingShadowFade(progress: Float): Float =
        easeInOutSmooth(inverseLerp(0.04f, 0.22f, progress.coerceIn(0f, 1f)))

    /**
     * 普通返回 / 快速侧滑提交的景深锚点：
     * 静止全屏态必须从 1f 起步；只有已经跟手减轻过模糊的预测性提交才继承当前 effectiveDepth。
     */
    fun computeCloseDepthAnchor(
        progress: Float,
        predictiveProgress: Float,
        currentEffectiveDepth: Float,
        blurEnabled: Boolean,
    ): Float {
        if (!blurEnabled) return 0f
        return if (progress >= 0.999f && predictiveProgress <= 0.001f) {
            1f
        } else {
            currentEffectiveDepth.coerceIn(0f, 1f)
        }
    }

    /**
     * 2D 预测性返回悬浮缩窗坐标计算（ColorOS 手感）：
     * - 随 `progress` 缩放至 `0.88f`；
     * - 沿侧滑反方向微移（左侧滑向右微移、右侧滑向左微移）；
     * - 结合手指纵向位移 `touchYDeltaPx` 施加软阻尼跟手偏移。
     */
    fun computePredictiveBackRect(
        progress: Float,
        swipeEdge: Int,
        touchYDeltaPx: Float,
        rootWidthPx: Float,
        rootHeightPx: Float,
    ): Rect {
        if (rootWidthPx <= 0f || rootHeightPx <= 0f) return Rect.Zero
        val p = progress.coerceIn(0f, 1f)
        if (p <= 0f) return Rect(0f, 0f, rootWidthPx, rootHeightPx)
        val eased = easeOutPower(p, 1.55f)
        val scale = lerp(1f, PREDICTIVE_MIN_SCALE, eased)
        val w = rootWidthPx * scale
        val h = rootHeightPx * scale

        // BackEventCompat.EDGE_LEFT == 0 -> 向右微移；EDGE_RIGHT == 1 -> 向左微移
        val xDirection = if (swipeEdge == 0) 1f else -1f
        val shiftX = xDirection * eased * rootWidthPx * PREDICTIVE_MAX_X_FRACTION

        // 软阻尼橡胶绳纵向跟手：小幅度跟手灵敏，大幅度渐进限幅至 ±8% 屏高
        val maxShiftY = rootHeightPx * PREDICTIVE_MAX_Y_FRACTION
        val dampedY = if (maxShiftY > 0f) {
            val absDelta = abs(touchYDeltaPx)
            val norm = absDelta / (absDelta + maxShiftY * 1.6f)
            sign(touchYDeltaPx) * norm * maxShiftY * eased.coerceAtLeast(0.25f)
        } else {
            0f
        }

        val left = (rootWidthPx - w) / 2f + shiftX
        val top = (rootHeightPx - h) / 2f + dampedY
        return Rect(left = left, top = top, right = left + w, bottom = top + h)
    }

    /** 线性插值两个矩形（驱动源卡片 <-> 目标全屏/悬浮窗的零重组边界变换） */
    fun lerpRect(start: Rect, end: Rect, fraction: Float): Rect {
        val f = fraction.coerceIn(0f, 1f)
        return Rect(
            left = lerp(start.left, end.left, f),
            top = lerp(start.top, end.top, f),
            right = lerp(start.right, end.right, f),
            bottom = lerp(start.bottom, end.bottom, f),
        )
    }

    /**
     * 几何（对数）比例映射（含高缩放比轴收敛补偿）：
     * - `scaleFactor <= 2.34` 时指数约 `0.97`；
     * - 课表卡高度（`~5x–7x`）与设置单行 / `+ 添加课程` 胶囊高度（`16x–20x`）平滑提升至最高 `+0.28`，
     *   在收起低进度段压实高度，消除设置单行与课表卡的下方空底尾巴；
     * - 端点 `p=0/1` 严格精确，全区间单调连续。
     */
    fun computeGeometricAxisProgress(srcSize: Float, dstSize: Float, p: Float): Float {
        val clampedP = p.coerceIn(0f, 1f)
        if (clampedP <= 0f) return 0f
        if (clampedP >= 1f) return 1f
        if (srcSize <= 1f || dstSize <= 1f || abs(dstSize - srcSize) < 1f) {
            return clampedP
        }
        val ratio = (dstSize / srcSize).coerceAtLeast(0.01f)
        val scaleFactor = maxOf(srcSize, dstSize) / minOf(srcSize, dstSize)
        val ratioBoost = ((ln(scaleFactor.coerceAtLeast(1f)) - 0.85f) / 2.2f)
            .coerceIn(0f, 1f) * 0.28f
        val pShape = clampedP.pow(0.97f + ratioBoost)
        val currentSize = srcSize * ratio.pow(pShape)
        return ((currentSize - srcSize) / (dstSize - srcSize)).coerceIn(0f, 1f)
    }

    /**
     * 容器外框几何分轴插值：0 严格 sourceRect，1 严格 fullScreenRect。
     * 宽/高分别用对数比例反推进度，末端自动贴合源控件真实宽高比。
     */
    fun computeContainerRect(sourceRect: Rect, fullScreenRect: Rect, progress: Float): Rect {
        val px = computeGeometricAxisProgress(sourceRect.width, fullScreenRect.width, progress)
        val py = computeGeometricAxisProgress(sourceRect.height, fullScreenRect.height, progress)
        return Rect(
            left = lerp(sourceRect.left, fullScreenRect.left, px),
            top = lerp(sourceRect.top, fullScreenRect.top, py),
            right = lerp(sourceRect.right, fullScreenRect.right, px),
            bottom = lerp(sourceRect.bottom, fullScreenRect.bottom, py),
        )
    }

    /** 标量圆角插值：源槽位实际圆角 → 屏幕圆角平滑插值，且不超过当前容器短边一半 */
    fun computeContainerCornerRadiusDp(
        sourceCornerDp: Float,
        screenCornerDp: Float,
        progress: Float,
        @Suppress("UNUSED_PARAMETER") sourceRect: Rect,
        @Suppress("UNUSED_PARAMETER") targetRect: Rect,
        currentRect: Rect,
        density: Float = 1f,
    ): Float {
        val clampedP = progress.coerceIn(0f, 1f)
        if (clampedP <= 0f) return sourceCornerDp.coerceAtLeast(0f)
        if (clampedP >= 1f) return screenCornerDp.coerceAtLeast(0f)
        val invDensity = 1f / density.coerceAtLeast(0.01f)
        val curMinor = (minOf(currentRect.width, currentRect.height) * invDensity).coerceAtLeast(0f)
        val halfMinorDp = curMinor / 2f
        return lerp(sourceCornerDp.coerceAtLeast(0f), screenCornerDp, easeInOutSmooth(clampedP))
            .coerceIn(0f, halfMinorDp)
    }

    private fun lerp(start: Float, end: Float, fraction: Float): Float =
        start + (end - start) * fraction

    private fun inverseLerp(start: Float, end: Float, value: Float): Float {
        if (end <= start) return if (value >= end) 1f else 0f
        return ((value - start) / (end - start)).coerceIn(0f, 1f)
    }

    private fun easeOutPower(t: Float, power: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return 1f - (1f - c).pow(power)
    }

    private fun easeInOutSmooth(t: Float): Float {
        val c = t.coerceIn(0f, 1f)
        return c * c * (3f - 2f * c)
    }
}

/**
 * 四角独立圆角半径（dp）：支持分组卡片首/末行等非对称源形状（仅上圆角或仅下圆角）。
 * 过渡期间四角分别从源卡片真实圆角插值到目标全屏屏幕圆角，严禁折叠成单一 cornerRadius。
 */
@Immutable
data class CornerRadiiDp(
    val topStartDp: Float,
    val topEndDp: Float,
    val bottomEndDp: Float,
    val bottomStartDp: Float,
) {
    companion object {
        fun all(radiusDp: Float): CornerRadiiDp =
            CornerRadiiDp(radiusDp, radiusDp, radiusDp, radiusDp)
    }
}

/**
 * 读取设备真实物理屏幕圆角（API 31+ `WindowInsets.getRoundedCorner`），
 * 确保全屏收敛态与侧滑起手态的圆角丝滑衔接；低版本或直屏安全回退为 `0f`。
 */
@Composable
fun rememberScreenCornerRadiusDp(): Float {
    val view = LocalView.current
    val density = LocalDensity.current

    fun readRadiusDp(): Float {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return 0f
        val insets = view.rootWindowInsets ?: return 0f
        val tl = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0
        val tr = insets.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0
        val radiusPx = maxOf(tl, tr)
        return if (radiusPx > 0) with(density) { radiusPx.toDp().value }.coerceIn(0f, 48f) else 0f
    }

    var radiusDp by remember(view, density) { mutableFloatStateOf(readRadiusDp()) }
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        DisposableEffect(view, density) {
            val attachListener = object : android.view.View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: android.view.View) {
                    radiusDp = readRadiusDp()
                }
                override fun onViewDetachedFromWindow(v: android.view.View) = Unit
            }
            // 使用 addOnLayoutChangeListener 而非覆盖 Compose 的 OnApplyWindowInsetsListener，兼容折叠屏/分屏/旋转圆角变化
            val layoutListener = android.view.View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                val latest = readRadiusDp()
                if (latest != radiusDp) radiusDp = latest
            }
            view.addOnAttachStateChangeListener(attachListener)
            view.addOnLayoutChangeListener(layoutListener)
            radiusDp = readRadiusDp()
            onDispose {
                view.removeOnAttachStateChangeListener(attachListener)
                view.removeOnLayoutChangeListener(layoutListener)
            }
        }
    }
    return radiusDp
}
