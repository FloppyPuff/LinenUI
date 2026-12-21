package linen.ui.theme

import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import linen.ui.R

/**
 * LinenUI 三套精品明暗配色体系（Single Source of Truth）：
 * - [LinenColorScheme.SOFT_BENTO]：柔光雾紫（冷雾灰 `#F5F5F9` + 纯白无框浮卡 + 曜石黑 + 薰衣草紫 `#6B4EFF` / 深色冷夜幕炭灰 + 珍珠白 + 暗雾紫 `#B8A4FF`）
 * - [LinenColorScheme.PURE_MONO]：极简黑白（纯白画布 `#FFFFFF` + 浅灰无框卡 `#F6F6F8` + 瑞士钴蓝 `#2563EB` / 深色纯中性炭灰 `#161618` + `#202024` + `#7AAEFF`）
 * - [LinenColorScheme.CHRISTMAS]：北欧冬日圣诞（暖雪亚麻 `#F7F4EE` + 蔓越莓浆果红 `#C03A4B` + 冷杉松绿 / 深松夜炭 `#0F1412` + 柔亮浆果红 `#EA7180`）
 *
 * 全站所有组件（卡片、按钮、滑块、开关、输入框、顶栏浮岛、Dock）均 100% 读取 [LinenCobaltColors] Token，零硬编码残留。
 */
enum class LinenColorScheme(
    val label: String,
    val lightCanvasPreview: Color,
    val lightAccentPreview: Color,
    val darkCanvasPreview: Color,
    val darkAccentPreview: Color,
) {
    SOFT_BENTO(
        label = "雾紫",
        lightCanvasPreview = Color(0xFFF5F5F9),
        lightAccentPreview = Color(0xFF6B4EFF),
        darkCanvasPreview = Color(0xFF111118),
        darkAccentPreview = Color(0xFFB8A4FF),
    ),
    PURE_MONO(
        label = "黑白",
        lightCanvasPreview = Color(0xFFFFFFFF),
        lightAccentPreview = Color(0xFF2563EB),
        darkCanvasPreview = Color(0xFF161618),
        darkAccentPreview = Color(0xFF7AAEFF),
    ),
    CHRISTMAS(
        label = "圣诞",
        lightCanvasPreview = Color(0xFFF7F4EE),
        lightAccentPreview = Color(0xFFC03A4B),
        darkCanvasPreview = Color(0xFF0F1412),
        darkAccentPreview = Color(0xFFEA7180),
    ),
}

val LocalColorScheme = staticCompositionLocalOf { LinenColorScheme.SOFT_BENTO }

enum class LinenDisplayFont(
    val label: String,
) {
    SPACE_GROTESK(label = "Space Grotesk"),
    GOOGLE_SANS_FLEX(label = "Google Sans"),
    ;

    companion object {
        val Default: LinenDisplayFont = SPACE_GROTESK

        fun fromStorage(raw: String?): LinenDisplayFont =
            raw?.let { value -> entries.firstOrNull { it.name == value } } ?: Default
    }
}

@OptIn(ExperimentalTextApi::class)
val SpaceGroteskFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.space_grotesk,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(resId = R.font.space_grotesk_bold, weight = FontWeight.Bold),
)

@OptIn(ExperimentalTextApi::class)
val GoogleSansFlexFontFamily: FontFamily = FontFamily(
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Normal,
        variationSettings = FontVariation.Settings(FontVariation.weight(400)),
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Medium,
        variationSettings = FontVariation.Settings(FontVariation.weight(500)),
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.SemiBold,
        variationSettings = FontVariation.Settings(FontVariation.weight(600)),
    ),
    Font(
        resId = R.font.google_sans_flex,
        weight = FontWeight.Bold,
        variationSettings = FontVariation.Settings(FontVariation.weight(700)),
    ),
)

fun resolveDisplayFontFamily(displayFont: LinenDisplayFont): FontFamily = when (displayFont) {
    LinenDisplayFont.SPACE_GROTESK -> SpaceGroteskFontFamily
    LinenDisplayFont.GOOGLE_SANS_FLEX -> GoogleSansFlexFontFamily
}

val LocalDisplayFontFamily = staticCompositionLocalOf { SpaceGroteskFontFamily }

/**
 * 当前主题选中的展示字体家族：
 * - Space Grotesk（默认，品牌几何数字气质）
 * - Google Sans Flex（官方 OFL 可变字体，更中性的 Material 风格）
 * 中文仍由系统 CJK 字体自动回退，保证可读性。
 */
val DisplayFontFamily: FontFamily
    @Composable
    @ReadOnlyComposable
    get() = LocalDisplayFontFamily.current

/**
 * 正文字体：仅用于长正文、表单输入等需要系统中文可读性的场景；
 * 标题、控件、按钮、标签、副标题与日期数字统一优先使用 [DisplayFontFamily]，
 * 无中文字形时由系统 CJK 字体自动回退，让品牌字形贯穿界面中的拉丁字符与数字。
 */
val LinenUiFont: FontFamily = FontFamily.SansSerif
val LinenMonoFont: FontFamily = FontFamily.Monospace

@Immutable
data class LinenCobaltColors(
    val isDark: Boolean,
    /** 页面画布 bgCanvas */
    val paper: Color,
    /** 一级卡片面 bgSurface */
    val card: Color,
    /** 抽屉与展开面板底 */
    val drawer: Color,
    /** 弹窗/Toast 浮层表面 */
    val floatingBar: Color,
    /** 次要按钮、分段轨道、提示条 bgSubtle */
    val well: Color,
    /** 按压瞬时反馈 bgPressed */
    val bgPressed: Color,
    /** 精密超细结构线 borderHairline (0.65dp) */
    val hairline: Color,
    /** 分组卡片内部水平分割线（深色 6%–7% 白色半透明，保持轻盈分层） */
    val cardDivider: Color,
    /** 交互控件边界线 borderControl (0.75dp) */
    val borderControl: Color,
    /** Switch 关闭态滑块色 */
    val switchOffThumb: Color,
    /** 主墨色 inkPrimary */
    val ink: Color,
    /** 正文文字 */
    val text: Color,
    /** 次要文字 inkSecondary */
    val secondary: Color,
    /** 弱化/分组标题文字 inkMuted */
    val tertiary: Color,
    /** 反色悬浮按钮底 invertedBg */
    val invertedBg: Color,
    /** 反色悬浮按钮字 invertedInk */
    val invertedInk: Color,
    /** 核心点缀色 accent（开启壁纸取色时仅替换此族） */
    val cobalt: Color,
    /** 主按钮与开关激活底（纯平单色，零渐变） */
    val cobaltFill: Color,
    /** 点缀色微透明底 accentTint */
    val cobaltSoft: Color,
    /** 点缀色微透明超细边 */
    val cobaltRest: Color,
    /** 点缀色背景上的前景文字 onAccent（严格适配深浅明度对比） */
    val onCobalt: Color,
    /** 危险语义色 */
    val danger: Color,
    val dangerSoft: Color,
    val dangerBorder: Color,
    /** 成功/生效语义色 */
    val success: Color,
    val successSoft: Color,
    val successBorder: Color,
    /** 警告/待授权语义色 */
    val warning: Color,
    val warningSoft: Color,
    val warningBorder: Color,
    // 兼容既有按钮与底栏引用（全部严格收口为零阴影纯平色）
    val primaryGradientTop: Color,
    val primaryGradientBottom: Color,
    val primaryRimTop: Color,
    val primaryRimBottom: Color,
    val primaryGlowColor: Color,
    val primaryGlowAlpha: Float,
    val primaryContactShadowColor: Color,
    val primaryContactShadowAlpha: Float,
    val tonalAccentBg: Color,
    val tonalAccentFg: Color,
    val tonalAccentTop: Color,
    val tonalAccentBottom: Color,
    val tonalAccentBorder: Color,
    val neutralBtnBg: Color,
    val neutralBtnTop: Color,
    val neutralBtnBottom: Color,
    val neutralBtnBorder: Color,
    val neutralBtnShadowColor: Color,
    val neutralBtnShadowAlpha: Float,
    val dangerBtnBg: Color,
    val dangerBtnFg: Color,
    val dangerBtnTop: Color,
    val dangerBtnBottom: Color,
    val dangerBtnBorder: Color,
    val floatingSurfaceTop: Color,
    val floatingSurfaceBottom: Color,
    val floatingRimTop: Color,
    val floatingRimBottom: Color,
    val floatingShadowColor: Color,
    val floatingShadowAlpha: Float,
    val switchThumbShadowColor: Color,
    val switchThumbShadowAlpha: Float,
    val pressOverlayColor: Color,
    val pressOverlayAlpha: Float,
    val primaryLuminousOverlay: Color,
    val surfaceLuminousOverlay: Color,
    val surfaceLuminousRim: Color,
    val tabCapsuleRimTop: Color,
    val tabCapsuleRimBottom: Color,
    val tabCapsuleGlow: Color,
    val tabBarSurfaceTop: Color,
    val tabBarSurfaceBottom: Color,
    /** 底部悬浮 Tab 栏外轮廓描边（浅色为主题色温浅灰；深色为 White 9% 微描边） */
    val tabDockBorder: Color,
    /** 底部悬浮 Tab 栏选中胶囊纵向微渐变顶 / 底色（路线 B：浅色带色温深墨 / 深色克制暗浮层） */
    val tabDockSelectedTop: Color,
    val tabDockSelectedBottom: Color,
    /** 选中胶囊顶部高光描边色（含透明度；浅色 White 16% / 深色 White 15%） */
    val tabDockSelectedRim: Color,
    val tabBarRimTop: Color,
    val tabBarRimBottom: Color,
    val tabCapsuleTop: Color,
    val tabCapsuleBottom: Color,
    val tabSelectedFg: Color,
    val tabUnselectedFg: Color,
    /** 高反差核心锚点（浅色曜石黑；深色防眩光珍珠白） */
    val obsidian: Color,
    /** 高反差核心锚点纵向渐变顶/底（浅色曜石黑顶光；深色珍珠白防眩光） */
    val anchorGradTop: Color,
    val anchorGradBottom: Color,
    /** 品牌点缀峰值主色（日期光柱顶 cap、时间线、徽标：紫雾 #8466FF/#9B82FF 或 瑞士钴蓝 #2563EB/#5B9BFF） */
    val lavenderPeak: Color,
    /** 极淡点缀底衬（日期/标签/强调芯片底色） */
    val lavenderSoft: Color,
    /** 顶部清晰、向下消融的品牌光雾通用纵向渐变 Brush */
    val lavenderMistBrush: Brush,
    /** 分段控件内凹轨道底色 */
    val recessedTrack: Color,
    /** 分段控件内部选中块背景 */
    val segmentedThumbBg: Color,
    /** 浅色卡片是否启用柔和弥散投影（雾灰白卡 true；纯白浅灰卡 false） */
    val lightCardHasShadow: Boolean,
    /** 浅色弥散投影与网格微线基色（雾紫偏冷 #1A1830；极简黑白纯中性 #111113） */
    val shadowTint: Color,
    /** 卡片内三阶操作胶囊（中性 / 强调）纯 Token 色值 */
    val cardActionNeutralBg: Color,
    val cardActionNeutralFg: Color,
    val cardActionAccentBg: Color,
    val cardActionAccentFg: Color,
    /** 顶栏单圆/文字胶囊与聚合胶囊浮岛色（含 motionAnchor 实体基色与浅色纯白画布防融底微边） */
    val floatingIslandTop: Color,
    val floatingIslandBottom: Color,
    val floatingIslandAnchor: Color,
    val floatingIslandLightBorder: Color,
    /** 悬浮返回胶囊等抬升浮层色 */
    val elevatedIslandTop: Color,
    val elevatedIslandBottom: Color,
    /** 滑块轨道底色与激活渐变起止色 */
    val sliderTrackBg: Color,
    val sliderActiveStart: Color,
    val sliderActiveEnd: Color,
    /** 开关开启/关闭轨道与开启态滑块色 */
    val switchOnTrack: Color,
    val switchOffTrack: Color,
    val switchOnThumb: Color,
    /** 表单输入框填充与步进器圆钮填充 */
    val fieldFill: Color,
    val stepperBtnBg: Color,
)

private val LightLavenderMistBrush: Brush = Brush.verticalGradient(
    0f to Color(0xFF8466FF).copy(alpha = 0.36f),
    0.55f to Color(0xFFC7B8FF).copy(alpha = 0.14f),
    1f to Color.Transparent,
)

private val DarkLavenderMistBrush: Brush = Brush.verticalGradient(
    0f to Color(0xFF9B82FF).copy(alpha = 0.34f),
    0.55f to Color(0xFF9B82FF).copy(alpha = 0.12f),
    1f to Color.Transparent,
)

private val LightCobaltMistBrush: Brush = Brush.verticalGradient(
    0f to Color(0xFF2563EB).copy(alpha = 0.28f),
    0.55f to Color(0xFF93C5FD).copy(alpha = 0.12f),
    1f to Color.Transparent,
)

private val DarkCobaltMistBrush: Brush = Brush.verticalGradient(
    0f to Color(0xFF5B9BFF).copy(alpha = 0.30f),
    0.55f to Color(0xFF5B9BFF).copy(alpha = 0.10f),
    1f to Color.Transparent,
)

private val LightChristmasMistBrush: Brush = Brush.verticalGradient(
    0f to Color(0xFFC03A4B).copy(alpha = 0.24f),
    0.55f to Color(0xFFE9A4AD).copy(alpha = 0.10f),
    1f to Color.Transparent,
)

private val DarkChristmasMistBrush: Brush = Brush.verticalGradient(
    0f to Color(0xFFEA7180).copy(alpha = 0.30f),
    0.55f to Color(0xFFEA7180).copy(alpha = 0.10f),
    1f to Color.Transparent,
)

private fun buildLinenPalette(
    isDark: Boolean,
    bgCanvas: Color,
    bgSurface: Color,
    bgSubtle: Color,
    bgPressed: Color,
    borderHairline: Color,
    cardDivider: Color,
    borderControl: Color,
    inkPrimary: Color,
    inkSecondary: Color,
    inkMuted: Color,
    accent: Color,
    onAccent: Color,
    accentTint: Color,
    accentBorder: Color,
    invertedBg: Color,
    invertedInk: Color,
    dockSurface: Color,
    tabSelectedFg: Color,
    tabDockBorder: Color,
    tabDockSelectedTop: Color,
    tabDockSelectedBottom: Color,
    tabDockSelectedRim: Color,
    segmentedThumbBg: Color,
    recessedTrack: Color,
    tabUnselectedFg: Color,
    obsidian: Color,
    anchorGradTop: Color,
    anchorGradBottom: Color,
    lavenderPeak: Color,
    lavenderSoft: Color,
    lavenderMistBrush: Brush,
    lightCardHasShadow: Boolean,
    shadowTint: Color,
    cardActionNeutralBg: Color,
    cardActionNeutralFg: Color,
    cardActionAccentBg: Color,
    cardActionAccentFg: Color,
    floatingIslandTop: Color,
    floatingIslandBottom: Color,
    floatingIslandAnchor: Color,
    floatingIslandLightBorder: Color,
    elevatedIslandTop: Color,
    elevatedIslandBottom: Color,
    sliderTrackBg: Color,
    sliderActiveStart: Color,
    sliderActiveEnd: Color,
    switchOnTrack: Color,
    switchOffTrack: Color,
    switchOnThumb: Color,
    fieldFill: Color,
    stepperBtnBg: Color,
    dangerSoftOverride: Color? = null,
): LinenCobaltColors {
    val danger = if (isDark) Color(0xFFFF7E8A) else Color(0xFFC52837)
    val dangerSoft = dangerSoftOverride ?: if (isDark) Color(0xFF2E1D25) else Color(0xFFFCECEE)
    val dangerBorder = danger.copy(alpha = 0.20f)
    val success = if (isDark) Color(0xFF4AC99B) else Color(0xFF047857)
    val warning = if (isDark) Color(0xFFE5A94C) else Color(0xFFB45309)
    val switchOffThumb = if (isDark) inkSecondary else Color.White
    val tabCapsuleRim = accent.copy(alpha = 0.18f)

    return LinenCobaltColors(
        isDark = isDark,
        paper = bgCanvas,
        card = bgSurface,
        drawer = bgSurface,
        floatingBar = bgSurface,
        well = bgSubtle,
        bgPressed = bgPressed,
        hairline = borderHairline,
        cardDivider = cardDivider,
        borderControl = borderControl,
        switchOffThumb = switchOffThumb,
        ink = inkPrimary,
        text = inkPrimary,
        secondary = inkSecondary,
        tertiary = inkMuted,
        invertedBg = invertedBg,
        invertedInk = invertedInk,
        cobalt = accent,
        cobaltFill = accent,
        cobaltSoft = accentTint,
        cobaltRest = accentBorder,
        onCobalt = onAccent,
        danger = danger,
        dangerSoft = dangerSoft,
        dangerBorder = dangerBorder,
        success = success,
        successSoft = success.copy(alpha = 0.08f),
        successBorder = success.copy(alpha = 0.20f),
        warning = warning,
        warningSoft = warning.copy(alpha = 0.08f),
        warningBorder = warning.copy(alpha = 0.20f),
        primaryGradientTop = accent,
        primaryGradientBottom = accent,
        primaryRimTop = Color.Transparent,
        primaryRimBottom = Color.Transparent,
        primaryGlowColor = Color.Transparent,
        primaryGlowAlpha = 0f,
        primaryContactShadowColor = Color.Transparent,
        primaryContactShadowAlpha = 0f,
        tonalAccentBg = accentTint,
        tonalAccentFg = accent,
        tonalAccentTop = accentTint,
        tonalAccentBottom = accentTint,
        tonalAccentBorder = accentBorder,
        neutralBtnBg = bgSubtle,
        neutralBtnTop = bgSubtle,
        neutralBtnBottom = bgSubtle,
        neutralBtnBorder = borderControl,
        neutralBtnShadowColor = Color.Transparent,
        neutralBtnShadowAlpha = 0f,
        dangerBtnBg = dangerSoft,
        dangerBtnFg = danger,
        dangerBtnTop = dangerSoft,
        dangerBtnBottom = dangerSoft,
        dangerBtnBorder = dangerBorder,
        floatingSurfaceTop = bgSubtle,
        floatingSurfaceBottom = bgSubtle,
        floatingRimTop = borderHairline,
        floatingRimBottom = borderHairline,
        floatingShadowColor = Color.Transparent,
        floatingShadowAlpha = 0f,
        switchThumbShadowColor = Color.Transparent,
        switchThumbShadowAlpha = 0f,
        pressOverlayColor = inkPrimary,
        pressOverlayAlpha = 0.06f,
        primaryLuminousOverlay = if (isDark) Color(0x1A000000) else Color(0x14000000),
        surfaceLuminousOverlay = bgPressed.copy(alpha = if (isDark) 0.65f else 0.55f),
        surfaceLuminousRim = borderControl,
        tabCapsuleRimTop = tabCapsuleRim,
        tabCapsuleRimBottom = tabCapsuleRim,
        tabCapsuleGlow = Color.Transparent,
        tabBarSurfaceTop = dockSurface,
        tabBarSurfaceBottom = dockSurface,
        tabDockBorder = tabDockBorder,
        tabDockSelectedTop = tabDockSelectedTop,
        tabDockSelectedBottom = tabDockSelectedBottom,
        tabDockSelectedRim = tabDockSelectedRim,
        tabBarRimTop = borderControl,
        tabBarRimBottom = borderControl,
        tabCapsuleTop = accentTint,
        tabCapsuleBottom = accentTint,
        tabSelectedFg = tabSelectedFg,
        tabUnselectedFg = tabUnselectedFg,
        obsidian = obsidian,
        anchorGradTop = anchorGradTop,
        anchorGradBottom = anchorGradBottom,
        lavenderPeak = lavenderPeak,
        lavenderSoft = lavenderSoft,
        lavenderMistBrush = lavenderMistBrush,
        recessedTrack = recessedTrack,
        segmentedThumbBg = segmentedThumbBg,
        lightCardHasShadow = lightCardHasShadow,
        shadowTint = shadowTint,
        cardActionNeutralBg = cardActionNeutralBg,
        cardActionNeutralFg = cardActionNeutralFg,
        cardActionAccentBg = cardActionAccentBg,
        cardActionAccentFg = cardActionAccentFg,
        floatingIslandTop = floatingIslandTop,
        floatingIslandBottom = floatingIslandBottom,
        floatingIslandAnchor = floatingIslandAnchor,
        floatingIslandLightBorder = floatingIslandLightBorder,
        elevatedIslandTop = elevatedIslandTop,
        elevatedIslandBottom = elevatedIslandBottom,
        sliderTrackBg = sliderTrackBg,
        sliderActiveStart = sliderActiveStart,
        sliderActiveEnd = sliderActiveEnd,
        switchOnTrack = switchOnTrack,
        switchOffTrack = switchOffTrack,
        switchOnThumb = switchOnThumb,
        fieldFill = fieldFill,
        stepperBtnBg = stepperBtnBg,
    )
}

// ── 方案 1：柔光雾紫（Soft Airy Bento — 全局默认） ───────────────────────────

val SoftBentoLightColors: LinenCobaltColors = buildLinenPalette(
    isDark = false,
    bgCanvas = Color(0xFFF5F5F9),
    bgSurface = Color(0xFFFFFFFF),
    bgSubtle = Color(0xFFEFEFF5),
    bgPressed = Color(0xFFE6E6F0),
    borderHairline = Color(0xFFEFEFF5),
    cardDivider = Color(0xFFEFEFF5),
    borderControl = Color(0xFFE4E4EE),
    inkPrimary = Color(0xFF121216),
    inkSecondary = Color(0xFF60606E),
    inkMuted = Color(0xFF71717E),
    accent = Color(0xFF6B4EFF),
    onAccent = Color(0xFFFFFFFF),
    accentTint = Color(0xFFF2EEFF),
    accentBorder = Color(0xFF6B4EFF).copy(alpha = 0.22f),
    invertedBg = Color(0xFF141418),
    invertedInk = Color(0xFFFFFFFF),
    dockSurface = Color(0xFFFFFFFF),
    tabSelectedFg = Color(0xFFF8F7FC),
    tabDockBorder = Color(0xFFE7E3F3),
    tabDockSelectedTop = Color(0xFF272235),
    tabDockSelectedBottom = Color(0xFF1D1929),
    tabDockSelectedRim = Color.White.copy(alpha = 0.16f),
    segmentedThumbBg = Color(0xFFFFFFFF),
    recessedTrack = Color(0xFFEFEFF5),
    tabUnselectedFg = Color(0xFF6E7480),
    obsidian = Color(0xFF141418),
    anchorGradTop = Color(0xFF232329),
    anchorGradBottom = Color(0xFF121216),
    lavenderPeak = Color(0xFF8466FF),
    lavenderSoft = Color(0xFFF2EEFF),
    lavenderMistBrush = LightLavenderMistBrush,
    lightCardHasShadow = true,
    shadowTint = Color(0xFF1A1830),
    cardActionNeutralBg = Color(0xFFF2F2F7),
    cardActionNeutralFg = Color(0xFF18181E),
    cardActionAccentBg = Color(0xFFEEE9FF),
    cardActionAccentFg = Color(0xFF5D3DF5),
    floatingIslandTop = Color(0xFFFFFFFF),
    floatingIslandBottom = Color(0xFFFFFFFF),
    floatingIslandAnchor = Color(0xFFFFFFFF),
    floatingIslandLightBorder = Color(0xFF1A1830).copy(alpha = 0.12f),
    elevatedIslandTop = Color(0xFFFFFFFF),
    elevatedIslandBottom = Color(0xFFFFFFFF),
    sliderTrackBg = Color(0xFFEBEBF2),
    sliderActiveStart = Color(0xFF7B61FF),
    sliderActiveEnd = Color(0xFF6B4EFF),
    switchOnTrack = Color(0xFF6B4EFF),
    switchOffTrack = Color(0xFFE4E4EE),
    switchOnThumb = Color(0xFFFFFFFF),
    fieldFill = Color(0xFFF3F3F8),
    stepperBtnBg = Color(0xFFFFFFFF),
)

val SoftBentoDarkColors: LinenCobaltColors = buildLinenPalette(
    isDark = true,
    bgCanvas = Color(0xFF111118),
    bgSurface = Color(0xFF1A1A24),
    bgSubtle = Color(0xFF232331),
    bgPressed = Color(0xFF2C2C3D),
    borderHairline = Color.White.copy(alpha = 0.06f),
    cardDivider = Color.White.copy(alpha = 0.06f),
    borderControl = Color.White.copy(alpha = 0.08f),
    inkPrimary = Color(0xFFF2F2F7),
    inkSecondary = Color(0xFF9494A8),
    inkMuted = Color(0xFF8989A0),
    accent = Color(0xFFB8A4FF),
    onAccent = Color(0xFF121216),
    accentTint = Color(0xFF26213E),
    accentBorder = Color(0xFF9B82FF).copy(alpha = 0.24f),
    invertedBg = Color(0xFFE4E4EC),
    invertedInk = Color(0xFF121216),
    dockSurface = Color(0xFF1B1B26),
    tabSelectedFg = Color(0xFFF2EFFA),
    tabDockBorder = Color.White.copy(alpha = 0.09f),
    tabDockSelectedTop = Color(0xFF312B42),
    tabDockSelectedBottom = Color(0xFF272236),
    tabDockSelectedRim = Color.White.copy(alpha = 0.15f),
    segmentedThumbBg = Color(0xFF262635),
    recessedTrack = Color(0xFF12121A),
    tabUnselectedFg = Color(0xFFF2F2F7).copy(alpha = 0.60f),
    obsidian = Color(0xFFE4E4EC),
    anchorGradTop = Color(0xFFEAEAF2),
    anchorGradBottom = Color(0xFFDCDCE6),
    lavenderPeak = Color(0xFF9B82FF),
    lavenderSoft = Color(0xFF26213E),
    lavenderMistBrush = DarkLavenderMistBrush,
    lightCardHasShadow = false,
    shadowTint = Color(0xFF000000),
    cardActionNeutralBg = Color(0xFF252534),
    cardActionNeutralFg = Color(0xFFEBEBF2),
    cardActionAccentBg = Color(0xFF26213E),
    cardActionAccentFg = Color(0xFFC4B5FF),
    floatingIslandTop = Color(0xFF242433),
    floatingIslandBottom = Color(0xFF1C1C28),
    floatingIslandAnchor = Color(0xFF1F1F2C),
    floatingIslandLightBorder = Color.Transparent,
    elevatedIslandTop = Color(0xFF21212E),
    elevatedIslandBottom = Color(0xFF1A1A25),
    sliderTrackBg = Color(0xFF282838),
    sliderActiveStart = Color(0xFF8C71FA),
    sliderActiveEnd = Color(0xFF9B82FF),
    switchOnTrack = Color(0xFF9B82FF),
    switchOffTrack = Color(0xFF2A2A3A),
    switchOnThumb = Color(0xFF14121E),
    fieldFill = Color(0xFF232331),
    stepperBtnBg = Color(0xFF2E2E3F),
)

// ── 方案 2：极简黑白（纯白画布 + 浅灰无框卡 / 纯中性炭灰 + 瑞士钴蓝点缀） ──────

val PureMonoLightColors: LinenCobaltColors = buildLinenPalette(
    isDark = false,
    bgCanvas = Color(0xFFFFFFFF),
    bgSurface = Color(0xFFF6F6F8),
    bgSubtle = Color(0xFFECECF0),
    bgPressed = Color(0xFFE2E2E8),
    borderHairline = Color(0xFFEAEAEF),
    cardDivider = Color(0xFFE8E8ED),
    borderControl = Color(0xFFE0E0E6),
    inkPrimary = Color(0xFF111113),
    inkSecondary = Color(0xFF5E5E68),
    inkMuted = Color(0xFF72727C),
    accent = Color(0xFF2563EB),
    onAccent = Color(0xFFFFFFFF),
    accentTint = Color(0xFFEDF4FF),
    accentBorder = Color(0xFF2563EB).copy(alpha = 0.22f),
    invertedBg = Color(0xFF111113),
    invertedInk = Color(0xFFFFFFFF),
    dockSurface = Color(0xFFFFFFFF),
    tabSelectedFg = Color(0xFFF8FAFC),
    tabDockBorder = Color(0xFFE2E8F0),
    tabDockSelectedTop = Color(0xFF20283A),
    tabDockSelectedBottom = Color(0xFF161E28),
    tabDockSelectedRim = Color.White.copy(alpha = 0.16f),
    segmentedThumbBg = Color(0xFFFFFFFF),
    recessedTrack = Color(0xFFECECF0),
    tabUnselectedFg = Color(0xFF6E7480),
    obsidian = Color(0xFF111113),
    anchorGradTop = Color(0xFF1E1E22),
    anchorGradBottom = Color(0xFF111113),
    lavenderPeak = Color(0xFF2563EB),
    lavenderSoft = Color(0xFFEDF4FF),
    lavenderMistBrush = LightCobaltMistBrush,
    lightCardHasShadow = false,
    shadowTint = Color(0xFF111113),
    cardActionNeutralBg = Color(0xFFFFFFFF),
    cardActionNeutralFg = Color(0xFF18181B),
    cardActionAccentBg = Color(0xFFEDF4FF),
    cardActionAccentFg = Color(0xFF1D4ED8),
    floatingIslandTop = Color(0xFFF2F2F6),
    floatingIslandBottom = Color(0xFFF2F2F6),
    floatingIslandAnchor = Color(0xFFF2F2F6),
    floatingIslandLightBorder = Color(0xFF111113).copy(alpha = 0.13f),
    elevatedIslandTop = Color(0xFFF2F2F6),
    elevatedIslandBottom = Color(0xFFF2F2F6),
    sliderTrackBg = Color(0xFFE8E8EE),
    sliderActiveStart = Color(0xFF3B76F2),
    sliderActiveEnd = Color(0xFF2563EB),
    switchOnTrack = Color(0xFF2563EB),
    switchOffTrack = Color(0xFFE2E2E8),
    switchOnThumb = Color(0xFFFFFFFF),
    fieldFill = Color(0xFFECECF0),
    stepperBtnBg = Color(0xFFFFFFFF),
)

val PureMonoDarkColors: LinenCobaltColors = buildLinenPalette(
    isDark = true,
    bgCanvas = Color(0xFF161618),
    bgSurface = Color(0xFF202024),
    bgSubtle = Color(0xFF2B2B30),
    bgPressed = Color(0xFF34343B),
    borderHairline = Color.White.copy(alpha = 0.07f),
    cardDivider = Color.White.copy(alpha = 0.07f),
    borderControl = Color.White.copy(alpha = 0.09f),
    inkPrimary = Color(0xFFF4F4F6),
    inkSecondary = Color(0xFF9898A0),
    inkMuted = Color(0xFF888892),
    accent = Color(0xFF7AAEFF),
    onAccent = Color(0xFF111113),
    accentTint = Color(0xFF1B283D),
    accentBorder = Color(0xFF5B9BFF).copy(alpha = 0.26f),
    invertedBg = Color(0xFFE8E8EC),
    invertedInk = Color(0xFF111113),
    dockSurface = Color(0xFF1C1F27),
    tabSelectedFg = Color(0xFFEEF3FA),
    tabDockBorder = Color.White.copy(alpha = 0.09f),
    tabDockSelectedTop = Color(0xFF273346),
    tabDockSelectedBottom = Color(0xFF1D2532),
    tabDockSelectedRim = Color.White.copy(alpha = 0.15f),
    segmentedThumbBg = Color(0xFF2E2E34),
    recessedTrack = Color(0xFF121214),
    tabUnselectedFg = Color(0xFFF4F4F6).copy(alpha = 0.60f),
    obsidian = Color(0xFFE8E8EC),
    anchorGradTop = Color(0xFFF0F0F3),
    anchorGradBottom = Color(0xFFE2E2E6),
    lavenderPeak = Color(0xFF5B9BFF),
    lavenderSoft = Color(0xFF1B283D),
    lavenderMistBrush = DarkCobaltMistBrush,
    lightCardHasShadow = false,
    shadowTint = Color(0xFF000000),
    cardActionNeutralBg = Color(0xFF2D2D33),
    cardActionNeutralFg = Color(0xFFECECEF),
    cardActionAccentBg = Color(0xFF1B283D),
    cardActionAccentFg = Color(0xFF8AB8FF),
    floatingIslandTop = Color(0xFF27272C),
    floatingIslandBottom = Color(0xFF212126),
    floatingIslandAnchor = Color(0xFF242429),
    floatingIslandLightBorder = Color.Transparent,
    elevatedIslandTop = Color(0xFF25252A),
    elevatedIslandBottom = Color(0xFF1E1E22),
    sliderTrackBg = Color(0xFF2E2E34),
    sliderActiveStart = Color(0xFF4A8DF8),
    sliderActiveEnd = Color(0xFF5B9BFF),
    switchOnTrack = Color(0xFF5B9BFF),
    switchOffTrack = Color(0xFF323238),
    switchOnThumb = Color(0xFF0E1420),
    fieldFill = Color(0xFF2B2B30),
    stepperBtnBg = Color(0xFF35353C),
    dangerSoftOverride = Color(0xFF2F1E22),
)

// ── 方案 3：北欧冬日圣诞（暖雪亚麻 + 蔓越莓浆果红 + 冷杉松绿 / 深松夜炭 + 柔亮浆果红） ───

val ChristmasLightColors: LinenCobaltColors = buildLinenPalette(
    isDark = false,
    bgCanvas = Color(0xFFF7F4EE),
    bgSurface = Color(0xFFFFFEFC),
    bgSubtle = Color(0xFFF0ECE4),
    bgPressed = Color(0xFFE7E1D6),
    borderHairline = Color(0xFFECE6DC),
    cardDivider = Color(0xFFECE6DC),
    borderControl = Color(0xFFE0D8CC),
    inkPrimary = Color(0xFF1A1614),
    inkSecondary = Color(0xFF665D56),
    inkMuted = Color(0xFF786E66),
    accent = Color(0xFFC03A4B),
    onAccent = Color(0xFFFFFFFF),
    accentTint = Color(0xFFFCEEEF),
    accentBorder = Color(0xFFC03A4B).copy(alpha = 0.22f),
    invertedBg = Color(0xFF1C352B),
    invertedInk = Color(0xFFFFFEFC),
    dockSurface = Color(0xFFFFFEFC),
    tabSelectedFg = Color(0xFFF7F5F0),
    tabDockBorder = Color(0xFFE5E0D6),
    tabDockSelectedTop = Color(0xFF204235),
    tabDockSelectedBottom = Color(0xFF142F25),
    tabDockSelectedRim = Color.White.copy(alpha = 0.16f),
    segmentedThumbBg = Color(0xFFFFFEFC),
    recessedTrack = Color(0xFFF0ECE4),
    tabUnselectedFg = Color(0xFF776F67),
    obsidian = Color(0xFF1C352B),
    anchorGradTop = Color(0xFF244337),
    anchorGradBottom = Color(0xFF172C23),
    lavenderPeak = Color(0xFFC03A4B),
    lavenderSoft = Color(0xFFFCEEEF),
    lavenderMistBrush = LightChristmasMistBrush,
    lightCardHasShadow = true,
    shadowTint = Color(0xFF2B1C1E),
    cardActionNeutralBg = Color(0xFFF3EFE8),
    cardActionNeutralFg = Color(0xFF1E1917),
    cardActionAccentBg = Color(0xFFE7F1ED),
    cardActionAccentFg = Color(0xFF1D4B3B),
    floatingIslandTop = Color(0xFFFFFEFC),
    floatingIslandBottom = Color(0xFFFFFEFC),
    floatingIslandAnchor = Color(0xFFFFFEFC),
    floatingIslandLightBorder = Color(0xFF2B1C1E).copy(alpha = 0.12f),
    elevatedIslandTop = Color(0xFFFFFEFC),
    elevatedIslandBottom = Color(0xFFFFFEFC),
    sliderTrackBg = Color(0xFFEBE5DB),
    sliderActiveStart = Color(0xFF2E6A54),
    sliderActiveEnd = Color(0xFF215341),
    switchOnTrack = Color(0xFF215341),
    switchOffTrack = Color(0xFFE2DCD1),
    switchOnThumb = Color(0xFFFFFEFC),
    fieldFill = Color(0xFFF3EFE8),
    stepperBtnBg = Color(0xFFFFFEFC),
)

val ChristmasDarkColors: LinenCobaltColors = buildLinenPalette(
    isDark = true,
    bgCanvas = Color(0xFF0F1412),
    bgSurface = Color(0xFF171F1C),
    bgSubtle = Color(0xFF202B27),
    bgPressed = Color(0xFF293631),
    borderHairline = Color.White.copy(alpha = 0.065f),
    cardDivider = Color.White.copy(alpha = 0.065f),
    borderControl = Color.White.copy(alpha = 0.09f),
    inkPrimary = Color(0xFFF4F1EC),
    inkSecondary = Color(0xFF93A19B),
    inkMuted = Color(0xFF7B8A84),
    accent = Color(0xFFEA7180),
    onAccent = Color(0xFF170F11),
    accentTint = Color(0xFF2E1B20),
    accentBorder = Color(0xFFEA7180).copy(alpha = 0.26f),
    invertedBg = Color(0xFFEDE6DA),
    invertedInk = Color(0xFF151C19),
    dockSurface = Color(0xFF18211E),
    tabSelectedFg = Color(0xFFEFF3F1),
    tabDockBorder = Color.White.copy(alpha = 0.09f),
    tabDockSelectedTop = Color(0xFF2A3C35),
    tabDockSelectedBottom = Color(0xFF202C27),
    tabDockSelectedRim = Color.White.copy(alpha = 0.15f),
    segmentedThumbBg = Color(0xFF25322D),
    recessedTrack = Color(0xFF121816),
    tabUnselectedFg = Color(0xFFF4F1EC).copy(alpha = 0.60f),
    obsidian = Color(0xFFEDE6DA),
    anchorGradTop = Color(0xFFF4EFE6),
    anchorGradBottom = Color(0xFFE3DACB),
    lavenderPeak = Color(0xFFEA7180),
    lavenderSoft = Color(0xFF2E1B20),
    lavenderMistBrush = DarkChristmasMistBrush,
    lightCardHasShadow = false,
    shadowTint = Color(0xFF000000),
    cardActionNeutralBg = Color(0xFF222E2A),
    cardActionNeutralFg = Color(0xFFF2EFEA),
    cardActionAccentBg = Color(0xFF182E26),
    cardActionAccentFg = Color(0xFF7FD6AE),
    floatingIslandTop = Color(0xFF202B27),
    floatingIslandBottom = Color(0xFF18211E),
    floatingIslandAnchor = Color(0xFF1B2521),
    floatingIslandLightBorder = Color.Transparent,
    elevatedIslandTop = Color(0xFF1E2824),
    elevatedIslandBottom = Color(0xFF161E1B),
    sliderTrackBg = Color(0xFF24302C),
    sliderActiveStart = Color(0xFF419E73),
    sliderActiveEnd = Color(0xFF52B788),
    switchOnTrack = Color(0xFF52B788),
    switchOffTrack = Color(0xFF283530),
    switchOnThumb = Color(0xFF0E1512),
    fieldFill = Color(0xFF202B27),
    stepperBtnBg = Color(0xFF2B3833),
    dangerSoftOverride = Color(0xFF331D22),
)

fun resolveLinenColors(
    scheme: LinenColorScheme,
    isDark: Boolean,
): LinenCobaltColors = when (scheme) {
    LinenColorScheme.SOFT_BENTO -> if (isDark) SoftBentoDarkColors else SoftBentoLightColors
    LinenColorScheme.PURE_MONO -> if (isDark) PureMonoDarkColors else PureMonoLightColors
    LinenColorScheme.CHRISTMAS -> if (isDark) ChristmasDarkColors else ChristmasLightColors
}

/** 兼容默认全局色板引用（指向默认预设：柔光雾紫） */
val LightLinenCobaltColors: LinenCobaltColors = SoftBentoLightColors

@Immutable
data class LinenTypography(
    val largeTitle: TextStyle,
    val heroFigure: TextStyle,
    val statFigure: TextStyle,
    val sectionHead: TextStyle,
    val field: TextStyle,
    val cardTitle: TextStyle,
    val rowLabel: TextStyle,
    val optionTitle: TextStyle,
    val body: TextStyle,
    val action: TextStyle,
    val optionDesc: TextStyle,
    val rowSub: TextStyle,
    val countPill: TextStyle,
    val caption: TextStyle,
    val chartLabel: TextStyle,
    val mono: TextStyle,
    val monoSmall: TextStyle,
    val microBrand: TextStyle,
)

private fun buildLinenTypography(displayFontFamily: FontFamily): LinenTypography = LinenTypography(
    largeTitle = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 28.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 34.sp,
        letterSpacing = (-0.025).em,
        fontFeatureSettings = "tnum",
    ),
    heroFigure = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 40.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 40.sp,
        letterSpacing = (-0.025).em,
        fontFeatureSettings = "tnum",
    ),
    statFigure = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 26.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 28.6.sp,
        letterSpacing = (-0.02).em,
        fontFeatureSettings = "tnum",
    ),
    sectionHead = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 24.sp,
        letterSpacing = (-0.018).em,
        fontFeatureSettings = "tnum",
    ),
    field = TextStyle(
        fontFamily = LinenUiFont,
        fontSize = 16.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    cardTitle = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 16.5.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 22.sp,
        letterSpacing = (-0.01).em,
        fontFeatureSettings = "tnum",
    ),
    rowLabel = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 21.sp,
        fontFeatureSettings = "tnum",
    ),
    optionTitle = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 21.sp,
        fontFeatureSettings = "tnum",
    ),
    body = TextStyle(
        fontFamily = LinenUiFont,
        fontSize = 14.5.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 21.sp,
        fontFeatureSettings = "tnum",
    ),
    action = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 14.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    optionDesc = TextStyle(
        fontFamily = LinenUiFont,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 19.sp,
        fontFeatureSettings = "tnum",
    ),
    rowSub = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 13.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    countPill = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
    caption = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 16.sp,
        letterSpacing = 0.1.sp,
        fontFeatureSettings = "tnum",
    ),
    chartLabel = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 12.sp,
        fontWeight = FontWeight.Normal,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
    ),
    mono = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 13.5.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 18.sp,
        fontFeatureSettings = "tnum",
    ),
    monoSmall = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 11.5.sp,
        fontWeight = FontWeight.Medium,
        lineHeight = 14.sp,
        fontFeatureSettings = "tnum",
    ),
    microBrand = TextStyle(
        fontFamily = displayFontFamily,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        lineHeight = 14.sp,
        letterSpacing = 1.4.sp,
    ),
)

val SpaceGroteskTypography: LinenTypography = buildLinenTypography(SpaceGroteskFontFamily)
val GoogleSansFlexTypography: LinenTypography = buildLinenTypography(GoogleSansFlexFontFamily)

fun resolveLinenTypography(displayFont: LinenDisplayFont): LinenTypography = when (displayFont) {
    LinenDisplayFont.SPACE_GROTESK -> SpaceGroteskTypography
    LinenDisplayFont.GOOGLE_SANS_FLEX -> GoogleSansFlexTypography
}

val LocalLinenTypography = staticCompositionLocalOf { SpaceGroteskTypography }

/** 当前主题排版的只读入口；按 [LinenDisplayFont] 在 Space Grotesk / Google Sans Flex 间切换。 */
val LinenCobaltTypography: LinenTypography
    @Composable
    @ReadOnlyComposable
    get() = LocalLinenTypography.current

object LinenCobaltStroke {
    /** 卡片外框、顶栏线、列表分割线 */
    val hairline = 0.65.dp
    /** 按钮、菜单、分段选中项、顶栏正圆按键外框 */
    val control = 0.75.dp
}

object LinenCobaltRadius {
    /** 全圆角胶囊（中小操作按钮、状态徽章、标签、分段控件） */
    val badge = 9999.dp
    val bar = 9999.dp
    /** 卡片内通栏主/次大按钮、顶部提示条、表单输入控件 */
    val banner = 12.dp
    val control = 12.dp
    val field = 12.dp
    /** 大卡片、分组容器、预览框（柔光极简 Bento 24dp 大圆角） */
    val card = 24.dp
    /** 模态弹窗与底部抽屉 */
    val dialog = 24.dp
    val full = 9999.dp

    val CardShape = ContinuousRoundedCornerShape(card)
    val DialogShape = ContinuousRoundedCornerShape(dialog)
    val BannerShape = ContinuousRoundedCornerShape(banner)
    val ControlShape = ContinuousRoundedCornerShape(control)
    val FieldShape = ContinuousRoundedCornerShape(field)
    val BadgeShape = CircleShape
    val PillShape = CircleShape
}

object LinenCobaltSpacing {
    val margin = 16.dp
    val cardPadding = 16.dp
    val rowHeight = 54.dp
    val rowHeightCompact = 52.dp
    /** 裸露 18dp 细线性图标槽位 */
    val iconSlot = 18.dp
    val iconTextGap = 12.dp
    /** 分组标题上方间距 20dp，下方间距 8dp */
    val sectionGap = 20.dp
    val headToCard = 8.dp
    val cardListVerticalPadding = 6.dp
    val cardBlockGap = 20.dp
    val cardSectionLabelGap = 8.dp
    val cardActionGap = 16.dp
    val multiLineRowVerticalPadding = 13.dp
    /** 底部精简液态玻璃透镜导航栏高度（52dp 外壳 + 4dp 内边距 = 44dp 同心透镜胶囊）与安全底距 */
    val bottomNavHeight = 52.dp
    val floatingDockBottomMargin = 12.dp
    /** 底部悬浮底栏后方多段缓动纸色渐隐遮罩高度（120dp，上缘柔和渐隐，防滚动内容穿帮） */
    val floatingDockScrimHeight = 120.dp
    /**
     * 带悬浮底栏页面滚动区底部留白：渐隐遮罩高度（120dp）+ 28dp 呼吸。
     * 恒大于「Tab 栏高度 + 底部安全距 + 24dp」（52 + 12 + 24 = 88dp），三页末项完整露出。
     */
    val bottomScrollClearance = floatingDockScrimHeight + 28.dp
}

val LocalLinenColors = staticCompositionLocalOf { LightLinenCobaltColors }
val LocalDarkTheme = staticCompositionLocalOf { false }
