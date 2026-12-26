package linen.ui.haptics

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import java.lang.ref.WeakReference

enum class LinenHapticType {
    TICK,
    SEGMENT,
    CLICK,
    CONFIRM,
    REJECT,
    MENU_OPEN,
    HOVER_TICK,
}

@Stable
class LinenHapticController internal constructor(
    private val context: Context?,
    enabled: Boolean,
    view: View? = null,
) {
    @Volatile
    internal var isEnabled: Boolean = enabled
    private var viewRef: WeakReference<View>? = view?.let { WeakReference(it) }

    internal fun update(enabled: Boolean, view: View?) {
        isEnabled = enabled
        val cur = viewRef?.get()
        if (cur !== view) {
            viewRef = view?.let { WeakReference(it) }
        }
    }

    fun perform(type: LinenHapticType) {
        if (isEnabled && context != null) {
            LinenHaptics.trigger(context, type)
        }
    }

    fun tick() = perform(LinenHapticType.TICK)
    fun click() = perform(LinenHapticType.CLICK)
    fun confirm() = perform(LinenHapticType.CONFIRM)
    fun reject() = perform(LinenHapticType.REJECT)

    /** 分段滑块每次切换时的清脆刻度反馈（走统一 Vibrator 通道，确保各家 ROM 稳定可感知）。 */
    fun segmentTick() = perform(LinenHapticType.SEGMENT)

    /** 长按上下文菜单弹出时的确认级 Pop 触感：高版本优先系统 CONFIRM，低版本回退 LONG_PRESS。 */
    fun menuOpen() {
        if (isEnabled && context != null) {
            LinenHaptics.triggerMenuOpen(context, viewRef?.get())
        }
    }

    /** 一指扫选切换菜单行时的极轻线性马达刻度触感（LOW_TICK/TICK 优先，系统 CLOCK_TICK 兜底）。 */
    fun hoverTick() {
        if (isEnabled && context != null) {
            LinenHaptics.triggerHoverTick(context, viewRef?.get())
        }
    }
}

val LocalLinenHaptics = staticCompositionLocalOf {
    LinenHapticController(context = null, enabled = false)
}

@Composable
fun rememberLinenHapticController(enabled: Boolean = true): LinenHapticController {
    val appContext = LocalContext.current.applicationContext
    val view = LocalView.current
    // 切换触感开关不再重建 Controller 实例，避免触发 staticCompositionLocalOf 全树 100% 重组
    return remember(appContext) {
        LinenHapticController(context = appContext, enabled = enabled, view = view)
    }.also { controller ->
        controller.update(enabled = enabled, view = view)
    }
}

/**
 * 全局四档精细触感引擎（TICK / CLICK / CONFIRM / REJECT）
 * - 同时兼容应用内 Compose 交互与桌面小组件 BroadcastReceiver 场景；
 * - 严格遵守应用内开关、系统触摸振动开关与系统省电模式约束；
 * - 按设备能力优先使用 Android 11+/12+ Primitive 组合波形，低版本自动降级。
 */
object LinenHaptics {

    private const val POLICY_CACHE_TTL_MS = 2_000L

    @Volatile private var cachedVibratorResolved = false
    @Volatile private var cachedVibrator: Vibrator? = null
    @Volatile private var cachedHasVibrator = false

    @Volatile private var cachedPolicyTimestampMs = 0L
    @Volatile private var cachedPolicyAllowed = true

    private val cachedEffects = arrayOfNulls<VibrationEffect>(LinenHapticType.entries.size)
    private val effectsLock = Any()
    private val cooldownPolicy = HapticCooldownPolicy()

    @Volatile private var hoverPrimitiveResolved = false
    @Volatile private var cachedHoverPrimitive: VibrationEffect? = null

    private val cachedVibrationAttrs: Any? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            VibrationAttributes.Builder()
                .setUsage(VibrationAttributes.USAGE_TOUCH)
                .build()
        } else {
            @Suppress("DEPRECATION")
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        }
    }

    fun perform(context: Context, type: LinenHapticType, enabled: Boolean = true) {
        if (!enabled) return
        trigger(context, type)
    }

    fun trigger(context: Context, type: LinenHapticType) {
        val appContext = context.applicationContext ?: context
        if (!isSystemTouchHapticAllowed(appContext)) return
        if (!cooldownPolicy.shouldFire(type, SystemClock.elapsedRealtime())) return
        vibrate(appContext, type)
    }

    /**
     * 菜单弹出 Pop：API 30+ 优先系统 CONFIRM，低版本回退 LONG_PRESS；
     * 当前 View 无法派发系统触感时回退到统一 Vibrator 的 MENU_OPEN 波形，保证 ColorOS 等 ROM 可感知。
     */
    fun triggerMenuOpen(context: Context, view: View?) {
        val appContext = context.applicationContext ?: context
        if (!isSystemTouchHapticAllowed(appContext)) return
        if (!cooldownPolicy.shouldFire(LinenHapticType.MENU_OPEN, SystemClock.elapsedRealtime())) return
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            HapticFeedbackConstants.CONFIRM
        } else {
            HapticFeedbackConstants.LONG_PRESS
        }
        val dispatched = view != null && runCatching {
            view.performHapticFeedback(
                constant,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
            )
        }.getOrDefault(false)
        if (!dispatched) {
            vibrate(appContext, LinenHapticType.MENU_OPEN)
        }
    }

    /**
     * 扫选切行 Micro Tick：
     * - 优先直接驱动 Vibrator 的缓存 API 31+ 线性马达 Primitive：LOW_TICK@0.40f（严格轻于 TICK@0.62f），不支持时 TICK@0.35f；
     * - 设备不支持 Primitive / 无 Vibrator 时回退 View 系统触感（API 27+ TEXT_HANDLE_MOVE，否则 CLOCK_TICK），
     *   使用 FLAG_IGNORE_VIEW_SETTING 避免 Compose 容器 View 默认值误拦（仍遵守系统全局与 App 内开关）；
     * - 最终兜底统一 Vibrator HOVER_TICK 波形。
     */
    fun triggerHoverTick(context: Context, view: View?) {
        val appContext = context.applicationContext ?: context
        if (!isSystemTouchHapticAllowed(appContext)) return
        if (!cooldownPolicy.shouldFire(LinenHapticType.HOVER_TICK, SystemClock.elapsedRealtime())) return

        val vibrator = resolveVibratorCached(appContext)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            vibrator != null &&
            cachedHasVibrator
        ) {
            val primitiveEffect = resolveHoverPrimitiveCached(vibrator)
            if (primitiveEffect != null) {
                vibrateEffect(vibrator, primitiveEffect)
                return
            }
        }

        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            HapticFeedbackConstants.TEXT_HANDLE_MOVE
        } else {
            HapticFeedbackConstants.CLOCK_TICK
        }
        val dispatched = view != null && runCatching {
            view.performHapticFeedback(
                constant,
                HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING,
            )
        }.getOrDefault(false)
        if (!dispatched) {
            vibrate(appContext, LinenHapticType.HOVER_TICK)
        }
    }

    private fun vibrate(appContext: Context, type: LinenHapticType) {
        val vibrator = resolveVibratorCached(appContext) ?: return
        if (!cachedHasVibrator) return

        val effect = resolveEffectCached(vibrator, type)
        vibrateEffect(vibrator, effect)
    }

    private fun vibrateEffect(vibrator: Vibrator, effect: VibrationEffect) {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                vibrator.vibrate(effect, cachedVibrationAttrs as VibrationAttributes)
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(effect, cachedVibrationAttrs as AudioAttributes)
            }
        }
    }

    private fun resolveHoverPrimitiveCached(vibrator: Vibrator): VibrationEffect? {
        if (hoverPrimitiveResolved) return cachedHoverPrimitive
        return synchronized(effectsLock) {
            if (hoverPrimitiveResolved) return@synchronized cachedHoverPrimitive
            val built = buildHoverTickPrimitiveEffect(vibrator)
            cachedHoverPrimitive = built
            hoverPrimitiveResolved = true
            built
        }
    }

    private fun primitivesSupportedSafe(vibrator: Vibrator, vararg primitives: Int): Boolean =
        runCatching { vibrator.areAllPrimitivesSupported(*primitives) }.getOrDefault(false)

    private fun buildHoverTickPrimitiveEffect(vibrator: Vibrator): VibrationEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null
        val amp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.HOVER_TICK)
        if (primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, amp)
                .compose()
        }
        if (primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_TICK)) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, (amp - 0.05f).coerceAtLeast(0.25f))
                .compose()
        }
        return null
    }

    private fun isSystemTouchHapticAllowed(context: Context): Boolean {
        val now = SystemClock.elapsedRealtime()
        if (cachedPolicyTimestampMs != 0L && (now - cachedPolicyTimestampMs) < POLICY_CACHE_TTL_MS) {
            return cachedPolicyAllowed
        }
        // API 33+ VibrationAttributes.USAGE_TOUCH automatically respects system touch haptic settings;
        // Settings.System.HAPTIC_FEEDBACK_ENABLED is deprecated and can return stale values on newer ROMs.
        val touchEnabled = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            true
        } else {
            runCatching {
                @Suppress("DEPRECATION")
                Settings.System.getInt(
                    context.contentResolver,
                    Settings.System.HAPTIC_FEEDBACK_ENABLED,
                    1,
                ) != 0
            }.getOrDefault(true)
        }

        val allowed = if (!touchEnabled) {
            false
        } else {
            val powerSave = runCatching {
                val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager
                pm?.isPowerSaveMode == true
            }.getOrDefault(false)
            !powerSave
        }
        cachedPolicyAllowed = allowed
        cachedPolicyTimestampMs = now
        return allowed
    }

    private fun resolveVibratorCached(context: Context): Vibrator? {
        if (cachedVibratorResolved) return cachedVibrator
        val v = resolveVibrator(context)
        val has = runCatching { v?.hasVibrator() == true }.getOrDefault(false)
        cachedVibrator = v
        cachedHasVibrator = has
        cachedVibratorResolved = true
        return v
    }

    private fun resolveEffectCached(vibrator: Vibrator, type: LinenHapticType): VibrationEffect {
        val idx = type.ordinal
        synchronized(effectsLock) {
            cachedEffects[idx]?.let { return it }
            return buildEffect(vibrator, type).also { cachedEffects[idx] = it }
        }
    }

    private fun resolveVibrator(context: Context): Vibrator? {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java)?.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            }
        }.getOrNull()
    }

    private fun buildEffect(vibrator: Vibrator, type: LinenHapticType): VibrationEffect {
        return when (type) {
            LinenHapticType.TICK -> buildTickEffect(vibrator)
            LinenHapticType.SEGMENT -> buildSegmentTickEffect(vibrator)
            LinenHapticType.CLICK -> buildClickEffect(vibrator)
            LinenHapticType.CONFIRM -> buildConfirmEffect(vibrator)
            LinenHapticType.REJECT -> buildRejectEffect(vibrator)
            LinenHapticType.MENU_OPEN -> buildMenuOpenEffect(vibrator)
            LinenHapticType.HOVER_TICK -> buildHoverTickEffect(vibrator)
        }
    }

    private fun buildMenuOpenEffect(vibrator: Vibrator): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            primitivesSupportedSafe(
                vibrator,
                VibrationEffect.Composition.PRIMITIVE_TICK,
                VibrationEffect.Composition.PRIMITIVE_CLICK,
            )
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.62f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.95f, 45)
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        }
        return createWaveformSafe(
            vibrator = vibrator,
            timings = longArrayOf(0L, 12L, 45L, 18L),
            amplitudes = intArrayOf(0, 90, 0, 170),
        )
    }

    private fun buildHoverTickEffect(vibrator: Vibrator): VibrationEffect {
        val amp = HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.HOVER_TICK)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_LOW_TICK, amp)
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
        return createOneShotSafe(vibrator, durationMs = 6L, amplitude = 48)
    }

    private fun buildSegmentTickEffect(vibrator: Vibrator): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_TICK)
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_TICK,
                    HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.SEGMENT),
                )
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
        return createOneShotSafe(vibrator, durationMs = 10L, amplitude = 90)
    }

    private fun buildTickEffect(vibrator: Vibrator): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_LOW_TICK)
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_LOW_TICK,
                    HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.TICK),
                )
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_TICK)
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.52f)
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_TICK)
        }
        return createOneShotSafe(vibrator, durationMs = 8L, amplitude = 60)
    }

    private fun buildClickEffect(vibrator: Vibrator): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            primitivesSupportedSafe(vibrator, VibrationEffect.Composition.PRIMITIVE_CLICK)
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.CLICK),
                )
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
        }
        return createOneShotSafe(vibrator, durationMs = 14L, amplitude = 110)
    }

    private fun buildConfirmEffect(vibrator: Vibrator): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            primitivesSupportedSafe(
                vibrator,
                VibrationEffect.Composition.PRIMITIVE_TICK,
                VibrationEffect.Composition.PRIMITIVE_CLICK,
            )
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.55f)
                .addPrimitive(
                    VibrationEffect.Composition.PRIMITIVE_CLICK,
                    HapticCooldownPolicy.primitiveAmplitudeFor(LinenHapticType.CONFIRM),
                    55,
                )
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_DOUBLE_CLICK)
        }
        return createWaveformSafe(
            vibrator = vibrator,
            timings = longArrayOf(0L, 10L, 55L, 16L),
            amplitudes = intArrayOf(0, 75, 0, 150),
        )
    }

    private fun buildRejectEffect(vibrator: Vibrator): VibrationEffect {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
            primitivesSupportedSafe(
                vibrator,
                VibrationEffect.Composition.PRIMITIVE_CLICK,
                VibrationEffect.Composition.PRIMITIVE_TICK,
            )
        ) {
            return VibrationEffect.startComposition()
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.88f)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_CLICK, 0.92f, 45)
                .addPrimitive(VibrationEffect.Composition.PRIMITIVE_TICK, 0.72f, 45)
                .compose()
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            return VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
        }
        return createWaveformSafe(
            vibrator = vibrator,
            timings = longArrayOf(0L, 16L, 45L, 18L, 45L, 12L),
            amplitudes = intArrayOf(0, 165, 0, 185, 0, 120),
        )
    }

    private fun createOneShotSafe(
        vibrator: Vibrator,
        durationMs: Long,
        amplitude: Int,
    ): VibrationEffect {
        val safeAmp = if (vibrator.hasAmplitudeControl()) {
            amplitude
        } else {
            VibrationEffect.DEFAULT_AMPLITUDE
        }
        return VibrationEffect.createOneShot(durationMs, safeAmp)
    }

    private fun createWaveformSafe(
        vibrator: Vibrator,
        timings: LongArray,
        amplitudes: IntArray,
    ): VibrationEffect {
        return if (vibrator.hasAmplitudeControl()) {
            VibrationEffect.createWaveform(timings, amplitudes, -1)
        } else {
            VibrationEffect.createWaveform(timings, -1)
        }
    }
}
