package linen.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp

/**
 * 周课表低饱和矿物 6 色课程色盘（彻底解决深色模式下暖色发泥发浑问题）：
 * 1. 雾霾蓝（#3B6FD4）
 * 2. 鼠尾草绿（#2E855E）
 * 3. 暖琥珀（#C87A19）
 * 4. 枯玫瑰（#C94D65）
 * 5. 烟灰紫（#725AC1）
 * 6. 青石蓝（#277F8C）
 *
 * 历史课程中保存的旧 16 色种子会自动映射到对应色相的矿物色族，保证老数据无感升级且零发泥。
 */
@Immutable
data class LinenCardVisualStyle(
    val seedHex: String,
    val container: Color,
    val border: Color,
    val accentBar: Color,
    val titleColor: Color,
    val subtitleColor: Color,
)

private data class MineralColorSpec(
    val seedHex: String,
    val lightBg: Color,
    val lightBar: Color,
    val lightTitle: Color,
    val darkBg: Color,
    val darkBar: Color,
    val darkTitle: Color,
)

object LinenCardPalette {

    private val mineralFogBlue = MineralColorSpec(
        seedHex = "#3B6FD4",
        lightBg = Color(0xFFE7EFFD),
        lightBar = Color(0xFF5A86E2),
        lightTitle = Color(0xFF1D3566),
        darkBg = Color(0xFF1E2836),
        darkBar = Color(0xFF6FA0F5),
        darkTitle = Color(0xFFD6E4FA),
    )
    private val mineralSageGreen = MineralColorSpec(
        seedHex = "#2E855E",
        lightBg = Color(0xFFE4F4EC),
        lightBar = Color(0xFF479C76),
        lightTitle = Color(0xFF174531),
        darkBg = Color(0xFF1C2A24),
        darkBar = Color(0xFF5AC092),
        darkTitle = Color(0xFFD2EFE1),
    )
    private val mineralWarmAmber = MineralColorSpec(
        seedHex = "#C87A19",
        lightBg = Color(0xFFFCEFD9),
        lightBar = Color(0xFFD99038),
        lightTitle = Color(0xFF633708),
        darkBg = Color(0xFF2E251B),
        darkBar = Color(0xFFE8A64B),
        darkTitle = Color(0xFFF7E4C8),
    )
    private val mineralDustyRose = MineralColorSpec(
        seedHex = "#C94D65",
        lightBg = Color(0xFFFBE9EE),
        lightBar = Color(0xFFD96980),
        lightTitle = Color(0xFF68202F),
        darkBg = Color(0xFF2F1F24),
        darkBar = Color(0xFFE87C91),
        darkTitle = Color(0xFFF8D8DF),
    )
    private val mineralSmokyPurple = MineralColorSpec(
        seedHex = "#725AC1",
        lightBg = Color(0xFFEDE6FF),
        lightBar = Color(0xFF886BFF),
        lightTitle = Color(0xFF36246E),
        darkBg = Color(0xFF252132),
        darkBar = Color(0xFFA28DF0),
        darkTitle = Color(0xFFE3DCFA),
    )
    private val mineralTealStone = MineralColorSpec(
        seedHex = "#277F8C",
        lightBg = Color(0xFFE3F3F5),
        lightBar = Color(0xFF4097A5),
        lightTitle = Color(0xFF14424A),
        darkBg = Color(0xFF1B2A2D),
        darkBar = Color(0xFF57B8C4),
        darkTitle = Color(0xFFD2EFF3),
    )

    private val mineralSpecs: List<MineralColorSpec> = listOf(
        mineralFogBlue,
        mineralSageGreen,
        mineralWarmAmber,
        mineralDustyRose,
        mineralSmokyPurple,
        mineralTealStone,
    )

    // 北欧冬日圣诞调和 6 色矿物盘（保持低饱和清晰可读，避免高饱和红绿刺眼）
    private val christmasFrostBlue = MineralColorSpec(
        seedHex = "#3B6FD4",
        lightBg = Color(0xFFE8EFF6),
        lightBar = Color(0xFF4E76A8),
        lightTitle = Color(0xFF1D3554),
        darkBg = Color(0xFF1C2733),
        darkBar = Color(0xFF7CA5D6),
        darkTitle = Color(0xFFD8E6F5),
    )
    private val christmasFirPine = MineralColorSpec(
        seedHex = "#2E855E",
        lightBg = Color(0xFFE5F1EA),
        lightBar = Color(0xFF2A6F55),
        lightTitle = Color(0xFF153D2E),
        darkBg = Color(0xFF182923),
        darkBar = Color(0xFF52B788),
        darkTitle = Color(0xFFD1EFE0),
    )
    private val christmasGingerGold = MineralColorSpec(
        seedHex = "#C87A19",
        lightBg = Color(0xFFFAF0DE),
        lightBar = Color(0xFFC48F36),
        lightTitle = Color(0xFF5E3C0C),
        darkBg = Color(0xFF2D2518),
        darkBar = Color(0xFFE6B86A),
        darkTitle = Color(0xFFF7E7C8),
    )
    private val christmasCranberry = MineralColorSpec(
        seedHex = "#C94D65",
        lightBg = Color(0xFFFBEAEC),
        lightBar = Color(0xFFC03A4B),
        lightTitle = Color(0xFF631924),
        darkBg = Color(0xFF2E1B20),
        darkBar = Color(0xFFEA7180),
        darkTitle = Color(0xFFF9D8DD),
    )
    private val christmasMulledPlum = MineralColorSpec(
        seedHex = "#725AC1",
        lightBg = Color(0xFFF2E8F0),
        lightBar = Color(0xFF8F4A70),
        lightTitle = Color(0xFF4B1D37),
        darkBg = Color(0xFF2A1D28),
        darkBar = Color(0xFFC683A8),
        darkTitle = Color(0xFFF0DCE8),
    )
    private val christmasHollyTeal = MineralColorSpec(
        seedHex = "#277F8C",
        lightBg = Color(0xFFE4F0EE),
        lightBar = Color(0xFF2F7B78),
        lightTitle = Color(0xFF153E3D),
        darkBg = Color(0xFF192929),
        darkBar = Color(0xFF5BB3AF),
        darkTitle = Color(0xFFD3EEEE),
    )

    private val defaultToChristmasSpec: Map<MineralColorSpec, MineralColorSpec> = mapOf(
        mineralFogBlue to christmasFrostBlue,
        mineralSageGreen to christmasFirPine,
        mineralWarmAmber to christmasGingerGold,
        mineralDustyRose to christmasCranberry,
        mineralSmokyPurple to christmasMulledPlum,
        mineralTealStone to christmasHollyTeal,
    )

    /** 6 色低饱和矿物课程种子色（用于自动轮换与课程编辑器色板） */
    val presetHexColors: List<String> = mineralSpecs.map { it.seedHex }

    /** 精确与历史种子色到 6 色矿物规范的映射表 */
    private val hexToMineralSpec: Map<String, MineralColorSpec> = mapOf(
        // 新 6 色精确匹配
        "#3B6FD4" to mineralFogBlue,
        "#2E855E" to mineralSageGreen,
        "#C87A19" to mineralWarmAmber,
        "#C94D65" to mineralDustyRose,
        "#725AC1" to mineralSmokyPurple,
        "#277F8C" to mineralTealStone,
        // 兼容历史默认 16 色莫兰迪种子（自动升级为无发泥的矿物色族）
        "#4E6AF0" to mineralFogBlue,
        "#5E6AD2" to mineralFogBlue,
        "#3B82F6" to mineralFogBlue,
        "#5279B5" to mineralFogBlue,
        "#10936F" to mineralSageGreen,
        "#4F8A5B" to mineralSageGreen,
        "#7A9A3E" to mineralSageGreen,
        "#C48A2B" to mineralWarmAmber,
        "#D47248" to mineralWarmAmber,
        "#9E7B64" to mineralWarmAmber,
        "#CF5C60" to mineralDustyRose,
        "#C85A82" to mineralDustyRose,
        "#9A63B8" to mineralSmokyPurple,
        "#7467D8" to mineralSmokyPurple,
        "#0EA5A4" to mineralTealStone,
        "#488FA8" to mineralTealStone,
        "#6B788E" to mineralTealStone,
    )

    /** 新建课程自动轮换取色（严格按 6 色矿物盘轮换） */
    fun pickNextColorHex(existingCount: Int): String {
        val index = existingCount.floorMod(presetHexColors.size)
        return presetHexColors[index]
    }

    /** 将课程 HEX 种子色解析为适配浅/暗模式与当前配色方案的矿物课程块令牌 */
    fun resolveCardStyle(
        colorHex: String,
        isDark: Boolean,
        cardAlpha: Float = 0.94f,
        scheme: LinenColorScheme = LinenColorScheme.SOFT_BENTO,
    ): LinenCardVisualStyle {
        val normalizedKey = "#" + colorHex.trim().removePrefix("#").uppercase()
        val clampedAlpha = cardAlpha.coerceIn(0.30f, 1.0f)
        val rawMatched = hexToMineralSpec[normalizedKey]
        val matched = if (scheme == LinenColorScheme.CHRISTMAS && rawMatched != null) {
            defaultToChristmasSpec[rawMatched] ?: rawMatched
        } else {
            rawMatched
        }

        if (matched != null) {
            return if (isDark) {
                LinenCardVisualStyle(
                    seedHex = colorHex,
                    container = matched.darkBg.copy(alpha = clampedAlpha),
                    border = matched.darkBar.copy(alpha = 0.18f),
                    accentBar = matched.darkBar,
                    titleColor = matched.darkTitle,
                    subtitleColor = matched.darkTitle.copy(alpha = 0.72f),
                )
            } else {
                LinenCardVisualStyle(
                    seedHex = colorHex,
                    container = matched.lightBg.copy(alpha = clampedAlpha),
                    border = matched.lightBar.copy(alpha = 0.14f),
                    accentBar = matched.lightBar,
                    titleColor = matched.lightTitle,
                    subtitleColor = lerp(matched.lightTitle, matched.lightBar, 0.22f).copy(alpha = 0.76f),
                )
            }
        }

        // 用户手动输入的自定义 HEX：采用同样低眩光、防发泥的明度收敛算法
        val seed = parseHexColorOrDefault(colorHex)
        return if (isDark) {
            val darkBase = Color(0xFF1A1A24)
            val container = lerp(darkBase, seed, 0.18f).copy(alpha = clampedAlpha)
            val accentBar = lerp(seed, Color(0xFFE6E8EE), 0.28f)
            val titleColor = lerp(seed, Color(0xFFE8ECF2), 0.76f)
            LinenCardVisualStyle(
                seedHex = colorHex,
                container = container,
                border = accentBar.copy(alpha = 0.18f),
                accentBar = accentBar,
                titleColor = titleColor,
                subtitleColor = titleColor.copy(alpha = 0.72f),
            )
        } else {
            val lightBase = Color(0xFFFFFFFF)
            val container = lerp(lightBase, seed, 0.13f).copy(alpha = clampedAlpha)
            val titleColor = lerp(seed, Color(0xFF121216), 0.56f)
            LinenCardVisualStyle(
                seedHex = colorHex,
                container = container,
                border = seed.copy(alpha = 0.14f),
                accentBar = seed,
                titleColor = titleColor,
                subtitleColor = lerp(titleColor, seed, 0.22f).copy(alpha = 0.76f),
            )
        }
    }

    /** 非本周课程超低视觉噪音样式：极淡半透明底 + 柔和细虚线，确保第一眼聚焦本周真实课程 */
    fun resolveNonCurrentWeekStyle(
        colors: LinenCobaltColors,
        cardAlpha: Float = 0.94f,
        nonCurrentAlpha: Float = 0.50f,
    ): LinenCardVisualStyle {
        val ratio = nonCurrentAlpha.coerceIn(0.25f, 0.80f)
        val alphaFactor = (cardAlpha / 0.94f).coerceIn(0.45f, 1.06f)
        val userScale = (ratio / 0.50f).coerceIn(0.65f, 1.35f)
        val containerColor = if (colors.isDark) {
            Color.White.copy(alpha = (0.025f * alphaFactor).coerceIn(0.014f, 0.045f))
        } else {
            Color.White.copy(alpha = (0.42f * alphaFactor).coerceIn(0.22f, 0.52f))
        }
        val borderColor = if (colors.isDark) {
            Color.White.copy(alpha = (0.12f * userScale).coerceIn(0.08f, 0.18f))
        } else {
            Color(0xFF8E8E98).copy(alpha = (0.24f * userScale).coerceIn(0.16f, 0.34f))
        }
        return LinenCardVisualStyle(
            seedHex = "",
            container = containerColor,
            border = borderColor,
            accentBar = borderColor,
            titleColor = colors.ink,
            subtitleColor = colors.secondary,
        )
    }

    fun parseHexColorOrDefault(
        hex: String,
        fallback: Color = Color(0xFF3B6FD4),
    ): Color {
        val cleaned = hex.trim().removePrefix("#")
        val parsed = runCatching {
            when (cleaned.length) {
                6 -> (0xFF000000L or cleaned.toLong(16)).toInt()
                8 -> cleaned.toLong(16).toInt()
                else -> null
            }
        }.getOrNull()
        return if (parsed != null) Color(parsed) else fallback
    }

    private fun Int.floorMod(mod: Int): Int = ((this % mod) + mod) % mod
}
