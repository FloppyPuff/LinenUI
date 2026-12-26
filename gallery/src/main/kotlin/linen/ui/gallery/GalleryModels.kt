package linen.ui.gallery

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import linen.ui.components.LinenLineIcons
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.LinenDisplayFont
import linen.ui.theme.LinenThemeMode
import linen.ui.motion.MotionSpeedPreset

@Immutable
data class GalleryCardItem(
    val id: Int,
    val tag: String,
    val title: String,
    val subtitle: String,
    val metric: String,
    val colorHex: String,
    val detailNotes: List<String>,
)

@Immutable
data class GalleryIconEntry(
    val name: String,
    val icon: ImageVector,
)

@Immutable
data class GallerySettingsState(
    val colorScheme: LinenColorScheme = LinenColorScheme.CLASSIC,
    val themeMode: LinenThemeMode = LinenThemeMode.SYSTEM,
    val displayFont: LinenDisplayFont = LinenDisplayFont.SPACE_GROTESK,
    val motionSpeed: MotionSpeedPreset = MotionSpeedPreset.SMOOTH,
    val glassBlurEnabled: Boolean = true,
    val glassButtonsEnabled: Boolean = true,
    val snowEnabled: Boolean = false,
    val hapticsEnabled: Boolean = true,
    val useEnglish: Boolean = false,
)

val SampleGalleryCards: List<GalleryCardItem> = listOf(
    GalleryCardItem(
        id = 1,
        tag = "REALTIME GLASS",
        title = "实时兄弟玻璃引擎",
        subtitle = "0.25x 降采样 · 60Hz 节流",
        metric = "120Hz",
        colorHex = "#3B6FD4",
        detailNotes = listOf(
            "底层内容挂载 Modifier.linenGlassSource(backdrop)，顶栏、底栏与悬浮按钮作为同级兄弟采样，规避 Android 17 Vulkan RenderNode 自引用崩溃。",
            "两段式渐进边缘模糊（linenProgressiveGlassEdge）以固定物理 featherHeightDp 消除硬切边。",
            "关闭模糊开关、开启系统移除动画或低于 API 31 时自动零离屏开销降级。",
        ),
    ),
    GalleryCardItem(
        id = 2,
        tag = "MOTION ENGINE",
        title = "共享容器变形转场",
        subtitle = "临界阻尼 · 2D 预测返回",
        metric = "285ms",
        colorHex = "#725AC1",
        detailNotes = listOf(
            "展开采用临界阻尼弹簧（0.285s / d=1.00），收起保留柔和余韵（0.335s / d=1.00）。",
            "3 层 Z 轴景深联动：Z=0 主页缩放模糊 + Z=0.5 独立全屏压暗层 + Z=1 容器宿主。",
            "收起飞行自动卸载交互子树改绘快照层，支持 0ms 连点抢占打断。",
        ),
    ),
    GalleryCardItem(
        id = 3,
        tag = "SQUIRCLE",
        title = "连续圆角曲率体系",
        subtitle = "线程安全 LRU 路径缓存",
        metric = "iOS G2",
        colorHex = "#2E855E",
        detailNotes = listOf(
            "ContinuousRoundedCornerShape 提供平滑曲率过渡，LinenCobaltTheme 自动注入 Material3 默认形状。",
            "阴影轮廓通过 shape.shadowCompatibleShape() 自动降级防非凸路径异常。",
        ),
    ),
    GalleryCardItem(
        id = 4,
        tag = "HAPTICS",
        title = "7 级语义触感引擎",
        subtitle = "TICK · CLICK · CONFIRM",
        metric = "7 档",
        colorHex = "#C87A19",
        detailNotes = listOf(
            "全站统一经由 LocalLinenHaptics.current 触发，自动遵循系统触摸振动与省电模式开关。",
            "分段胶囊与滑块刻度走统一的 Vibrator 棘轮反馈通道。",
        ),
    ),
    GalleryCardItem(
        id = 5,
        tag = "TYPOGRAPHY",
        title = "双展示可变字体",
        subtitle = "Space Grotesk / Google Sans",
        metric = "tnum",
        colorHex = "#C94D65",
        detailNotes = listOf(
            "内置 OFL 1.1 授权双字体，显式绑定 FontVariation.weight(400..700) 避免默认落回 300 Light。",
            "数字默认开启 tnum 等宽排版，倒计时、滑块读数与日历网格绝不抖动。",
        ),
    ),
    GalleryCardItem(
        id = 6,
        tag = "ZERO DEPS",
        title = "零图标库依赖套件",
        subtitle = "57 枚线性矢量图标",
        metric = "0 KB",
        colorHex = "#277F8C",
        detailNotes = listOf(
            "彻底移除 material-icons-extended，显著缩小包体积与 R8 编译时间。",
            "LinenLineIcons 与 LinenNavIcons 统一描边线宽与光学重量，支持浅深色无缝适配。",
        ),
    ),
)

val AllGalleryIcons: List<GalleryIconEntry> = listOf(
    GalleryIconEntry("ArrowBack", LinenLineIcons.ArrowBack),
    GalleryIconEntry("ChevronLeft", LinenLineIcons.ChevronLeft),
    GalleryIconEntry("ChevronRight", LinenLineIcons.ChevronRight),
    GalleryIconEntry("ChevronDown", LinenLineIcons.ChevronDown),
    GalleryIconEntry("Plus", LinenLineIcons.Plus),
    GalleryIconEntry("Minus", LinenLineIcons.Minus),
    GalleryIconEntry("Check", LinenLineIcons.Check),
    GalleryIconEntry("Close", LinenLineIcons.Close),
    GalleryIconEntry("Edit", LinenLineIcons.Edit),
    GalleryIconEntry("Copy", LinenLineIcons.Copy),
    GalleryIconEntry("Trash", LinenLineIcons.Trash),
    GalleryIconEntry("Info", LinenLineIcons.Info),
    GalleryIconEntry("CalendarGrid", LinenLineIcons.CalendarGrid),
    GalleryIconEntry("CalendarToday", LinenLineIcons.CalendarToday),
    GalleryIconEntry("CalendarCheck", LinenLineIcons.CalendarCheck),
    GalleryIconEntry("CalendarClock", LinenLineIcons.CalendarClock),
    GalleryIconEntry("Clock", LinenLineIcons.Clock),
    GalleryIconEntry("AlarmClock", LinenLineIcons.AlarmClock),
    GalleryIconEntry("Bell", LinenLineIcons.Bell),
    GalleryIconEntry("BellRing", LinenLineIcons.BellRing),
    GalleryIconEntry("Palette", LinenLineIcons.Palette),
    GalleryIconEntry("Widgets", LinenLineIcons.Widgets),
    GalleryIconEntry("Haptics", LinenLineIcons.Haptics),
    GalleryIconEntry("MotionSpeed", LinenLineIcons.MotionSpeed),
    GalleryIconEntry("Snowflake", LinenLineIcons.Snowflake),
    GalleryIconEntry("Tune", LinenLineIcons.Tune),
    GalleryIconEntry("Eye", LinenLineIcons.Eye),
    GalleryIconEntry("Image", LinenLineIcons.Image),
    GalleryIconEntry("Crop", LinenLineIcons.Crop),
    GalleryIconEntry("ArrowsSwap", LinenLineIcons.ArrowsSwap),
    GalleryIconEntry("Refresh", LinenLineIcons.Refresh),
    GalleryIconEntry("Restore", LinenLineIcons.Restore),
    GalleryIconEntry("Download", LinenLineIcons.Download),
    GalleryIconEntry("UploadFile", LinenLineIcons.UploadFile),
    GalleryIconEntry("DocumentPdf", LinenLineIcons.DocumentPdf),
    GalleryIconEntry("LocationPin", LinenLineIcons.LocationPin),
    GalleryIconEntry("Person", LinenLineIcons.Person),
    GalleryIconEntry("Note", LinenLineIcons.Note),
    GalleryIconEntry("School", LinenLineIcons.School),
    GalleryIconEntry("GridLines", LinenLineIcons.GridLines),
    GalleryIconEntry("Weekend", LinenLineIcons.Weekend),
    GalleryIconEntry("LivePulse", LinenLineIcons.LivePulse),
    GalleryIconEntry("PlayOutline", LinenLineIcons.PlayOutline),
    GalleryIconEntry("OpenInNew", LinenLineIcons.OpenInNew),
    GalleryIconEntry("MergeType", LinenLineIcons.MergeType),
    GalleryIconEntry("ArrowUpward", LinenLineIcons.ArrowUpward),
    GalleryIconEntry("ArrowDownward", LinenLineIcons.ArrowDownward),
    GalleryIconEntry("Search", LinenLineIcons.Search),
    GalleryIconEntry("Lock", LinenLineIcons.Lock),
    GalleryIconEntry("EyeOff", LinenLineIcons.EyeOff),
    GalleryIconEntry("AlertCircle", LinenLineIcons.AlertCircle),
    GalleryIconEntry("CheckCircle", LinenLineIcons.CheckCircle),
    GalleryIconEntry("ChevronUp", LinenLineIcons.ChevronUp),
    GalleryIconEntry("Share", LinenLineIcons.Share),
    GalleryIconEntry("Filter", LinenLineIcons.Filter),
    GalleryIconEntry("Star", LinenLineIcons.Star),
    GalleryIconEntry("Heart", LinenLineIcons.Heart),
)
