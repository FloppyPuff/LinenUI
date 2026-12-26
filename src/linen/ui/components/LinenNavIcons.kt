package linen.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 底部悬浮导航栏专属统一图标集（24×24）：
 * - 未选中态：全部统一为 `2.1` 视口线宽（在 21dp 图标盒中约 1.84dp）圆头线框空心图标，光学重量拉平；
 * - 选中态：对应的实心 / 镂空微双色图标，聚焦清晰；
 * - 内置通用导航图标（Home / Grid / Compass / Profile / Today / Settings），兼容原 `Schedule*` 别名。
 */
object LinenNavIcons {

    private const val STROKE = 2.1f

    /** 今日（未选中）：简洁圆角日历线框（1.75dp） */
    val TodayOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenTodayOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // 外框圆角矩形 (3.75, 5.25) -> (20.25, 20.25), r=3
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(6.75f, 5.25f)
                horizontalLineTo(17.25f)
                curveTo(18.91f, 5.25f, 20.25f, 6.59f, 20.25f, 8.25f)
                verticalLineTo(17.25f)
                curveTo(20.25f, 18.91f, 18.91f, 20.25f, 17.25f, 20.25f)
                horizontalLineTo(6.75f)
                curveTo(5.09f, 20.25f, 3.75f, 18.91f, 3.75f, 17.25f)
                verticalLineTo(8.25f)
                curveTo(3.75f, 6.59f, 5.09f, 5.25f, 6.75f, 5.25f)
                close()
            }
            // 顶部挂耳与分隔横线
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(8.25f, 3.25f)
                verticalLineTo(6.0f)
                moveTo(15.75f, 3.25f)
                verticalLineTo(6.0f)
                moveTo(4.1f, 9.75f)
                horizontalLineTo(19.9f)
            }
            // 中央「今日」聚焦圆点
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 13.4f)
                arcTo(1.6f, 1.6f, 0f, true, true, 11.99f, 13.4f)
                close()
            }
        }.build()
    }

    /** 今日（选中）：实心圆角日历 + 镂空今日点 */
    val TodayFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenTodayFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // 顶部两根圆头挂耳
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
            ) {
                moveTo(8.25f, 3.2f)
                verticalLineTo(5.8f)
                moveTo(15.75f, 3.2f)
                verticalLineTo(5.8f)
            }
            // 实心主体 + EvenOdd 镂空顶部缝与今日聚焦圆点
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                // 外圆角矩形
                moveTo(6.7f, 4.8f)
                horizontalLineTo(17.3f)
                curveTo(19.18f, 4.8f, 20.7f, 6.32f, 20.7f, 8.2f)
                verticalLineTo(17.3f)
                curveTo(20.7f, 19.18f, 19.18f, 20.7f, 17.3f, 20.7f)
                horizontalLineTo(6.7f)
                curveTo(4.82f, 20.7f, 3.3f, 19.18f, 3.3f, 17.3f)
                verticalLineTo(8.2f)
                curveTo(3.3f, 6.32f, 4.82f, 4.8f, 6.7f, 4.8f)
                close()
                // 镂空顶栏细线
                moveTo(5.4f, 9.2f)
                horizontalLineTo(18.6f)
                verticalLineTo(10.65f)
                horizontalLineTo(5.4f)
                close()
                // 镂空中心圆角今日块
                moveTo(10.8f, 13.2f)
                horizontalLineTo(13.2f)
                curveTo(13.86f, 13.2f, 14.4f, 13.74f, 14.4f, 14.4f)
                verticalLineTo(16.0f)
                curveTo(14.4f, 16.66f, 13.86f, 17.2f, 13.2f, 17.2f)
                horizontalLineTo(10.8f)
                curveTo(10.14f, 17.2f, 9.6f, 16.66f, 9.6f, 16.0f)
                verticalLineTo(14.4f)
                curveTo(9.6f, 13.74f, 10.14f, 13.2f, 10.8f, 13.2f)
                close()
            }
        }.build()
    }

    /** 首页（未选中）：圆角极简小屋线框 */
    val HomeOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenHomeOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(3.5f, 10.6f)
                lineTo(10.85f, 4.15f)
                curveTo(11.5f, 3.58f, 12.5f, 3.58f, 13.15f, 4.15f)
                lineTo(20.5f, 10.6f)
                moveTo(5.6f, 9.5f)
                verticalLineTo(18.2f)
                curveTo(5.6f, 19.47f, 6.63f, 20.5f, 7.9f, 20.5f)
                horizontalLineTo(16.1f)
                curveTo(17.37f, 20.5f, 18.4f, 19.47f, 18.4f, 18.2f)
                verticalLineTo(9.5f)
                moveTo(9.75f, 20.5f)
                verticalLineTo(15.2f)
                curveTo(9.75f, 14.26f, 10.51f, 13.5f, 11.45f, 13.5f)
                horizontalLineTo(12.55f)
                curveTo(13.49f, 13.5f, 14.25f, 14.26f, 14.25f, 15.2f)
                verticalLineTo(20.5f)
            }
        }.build()
    }

    /** 首页（选中）：实心圆角小屋 + 镂空拱门 */
    val HomeFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenHomeFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(10.75f, 3.65f)
                curveTo(11.46f, 3.02f, 12.54f, 3.02f, 13.25f, 3.65f)
                lineTo(20.6f, 10.12f)
                curveTo(21.15f, 10.6f, 20.81f, 11.5f, 20.08f, 11.5f)
                horizontalLineTo(19.0f)
                verticalLineTo(18.2f)
                curveTo(19.0f, 19.75f, 17.75f, 21.0f, 16.2f, 21.0f)
                horizontalLineTo(7.8f)
                curveTo(6.25f, 21.0f, 5.0f, 19.75f, 5.0f, 18.2f)
                verticalLineTo(11.5f)
                horizontalLineTo(3.92f)
                curveTo(3.19f, 11.5f, 2.85f, 10.6f, 3.4f, 10.12f)
                close()
                // 镂空门洞
                moveTo(9.9f, 15.1f)
                curveTo(9.9f, 13.94f, 10.84f, 13.0f, 12.0f, 13.0f)
                curveTo(13.16f, 13.0f, 14.1f, 13.94f, 14.1f, 15.1f)
                verticalLineTo(19.0f)
                horizontalLineTo(9.9f)
                close()
            }
        }.build()
    }

    /** 发现/探索（未选中）：圆形指南针线框 */
    val CompassOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenCompassOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(20.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f)
                close()
            }
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15.6f, 8.4f)
                lineTo(13.6f, 13.6f)
                lineTo(8.4f, 15.6f)
                lineTo(10.4f, 10.4f)
                close()
            }
        }.build()
    }

    /** 发现/探索（选中）：实心圆盘 + 镂空指针 */
    val CompassFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenCompassFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                moveTo(21.2f, 12f)
                arcTo(9.2f, 9.2f, 0f, true, true, 2.8f, 12f)
                arcTo(9.2f, 9.2f, 0f, true, true, 21.2f, 12f)
                close()
                moveTo(16.0f, 8.0f)
                lineTo(10.2f, 10.2f)
                lineTo(8.0f, 16.0f)
                lineTo(13.8f, 13.8f)
                close()
            }
        }.build()
    }

    /** 我的/个人（未选中）：圆头轮廓 + 肩部弧线 */
    val ProfileOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenProfileOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15.6f, 8.2f)
                arcTo(3.6f, 3.6f, 0f, true, true, 8.4f, 8.2f)
                arcTo(3.6f, 3.6f, 0f, true, true, 15.6f, 8.2f)
                close()
                moveTo(4.75f, 19.8f)
                curveTo(5.15f, 16.1f, 8.2f, 13.8f, 12.0f, 13.8f)
                curveTo(15.8f, 13.8f, 18.85f, 16.1f, 19.25f, 19.8f)
            }
        }.build()
    }

    /** 我的/个人（选中）：实心圆头 + 圆润肩部 */
    val ProfileFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenProfileFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(fill = SolidColor(Color.Black)) {
                moveTo(16.0f, 7.9f)
                arcTo(4.0f, 4.0f, 0f, true, true, 8.0f, 7.9f)
                arcTo(4.0f, 4.0f, 0f, true, true, 16.0f, 7.9f)
                close()
            }
            path(fill = SolidColor(Color.Black)) {
                moveTo(4.4f, 19.2f)
                curveTo(4.7f, 15.6f, 7.95f, 13.4f, 12.0f, 13.4f)
                curveTo(16.05f, 13.4f, 19.3f, 15.6f, 19.6f, 19.2f)
                curveTo(19.66f, 19.92f, 19.09f, 20.55f, 18.36f, 20.55f)
                horizontalLineTo(5.64f)
                curveTo(4.91f, 20.55f, 4.34f, 19.92f, 4.4f, 19.2f)
                close()
            }
        }.build()
    }

    /** 宫格（未选中）：清爽圆角 2×2 宫格线框 */
    val GridOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenGridOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            fun addTile(left: Float, top: Float, size: Float = 6.6f, r: Float = 1.9f) {
                val right = left + size
                val bottom = top + size
                path(
                    stroke = SolidColor(Color.Black),
                    strokeLineWidth = STROKE,
                    strokeLineCap = StrokeCap.Round,
                    strokeLineJoin = StrokeJoin.Round,
                ) {
                    moveTo(left + r, top)
                    horizontalLineTo(right - r)
                    curveTo(right, top, right, top, right, top + r)
                    verticalLineTo(bottom - r)
                    curveTo(right, bottom, right, bottom, right - r, bottom)
                    horizontalLineTo(left + r)
                    curveTo(left, bottom, left, bottom, left, bottom - r)
                    verticalLineTo(top + r)
                    curveTo(left, top, left, top, left + r, top)
                    close()
                }
            }
            addTile(3.4f, 3.4f, size = 7.2f, r = 2.0f)
            addTile(13.4f, 3.4f, size = 7.2f, r = 2.0f)
            addTile(3.4f, 13.4f, size = 7.2f, r = 2.0f)
            addTile(13.4f, 13.4f, size = 7.2f, r = 2.0f)
        }.build()
    }

    /** 宫格（选中）：实心圆角 2×2 宫格（带微双色层次） */
    val GridFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenGridFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            fun addSolidTile(left: Float, top: Float, alpha: Float = 1f, size: Float = 7.4f, r: Float = 2.2f) {
                val right = left + size
                val bottom = top + size
                path(fill = SolidColor(Color.Black), fillAlpha = alpha) {
                    moveTo(left + r, top)
                    horizontalLineTo(right - r)
                    curveTo(right, top, right, top, right, top + r)
                    verticalLineTo(bottom - r)
                    curveTo(right, bottom, right, bottom, right - r, bottom)
                    horizontalLineTo(left + r)
                    curveTo(left, bottom, left, bottom, left, bottom - r)
                    verticalLineTo(top + r)
                    curveTo(left, top, left, top, left + r, top)
                    close()
                }
            }
            addSolidTile(2.9f, 2.9f, alpha = 1f, size = 7.7f, r = 2.3f)
            addSolidTile(13.4f, 2.9f, alpha = 0.72f, size = 7.7f, r = 2.3f)
            addSolidTile(2.9f, 13.4f, alpha = 0.72f, size = 7.7f, r = 2.3f)
            addSolidTile(13.4f, 13.4f, alpha = 1f, size = 7.7f, r = 2.3f)
        }.build()
    }

    /** 兼容旧名：指向 [GridOutline] */
    val ScheduleOutline: ImageVector get() = GridOutline

    /** 兼容旧名：指向 [GridFilled] */
    val ScheduleFilled: ImageVector get() = GridFilled

    /** 设置（未选中）：同等 1.75dp 线宽的圆头空心线性齿轮 */
    val SettingsOutline: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenSettingsOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            // 中心圆环 r = 3.0
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(15f, 12f)
                arcTo(3f, 3f, 0f, true, true, 9f, 12f)
                arcTo(3f, 3f, 0f, true, true, 15f, 12f)
                close()
            }
            // 极简六瓣圆头齿轮外轮廓（与 Lucide/SF 线性齿轮同视觉重量）
            path(
                stroke = SolidColor(Color.Black),
                strokeLineWidth = STROKE,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round,
            ) {
                moveTo(12.22f, 2.5f)
                horizontalLineTo(11.78f)
                curveTo(10.82f, 2.5f, 10.02f, 3.22f, 9.9f, 4.17f)
                lineTo(9.72f, 5.45f)
                curveTo(9.12f, 5.69f, 8.55f, 6.02f, 8.05f, 6.42f)
                lineTo(6.85f, 5.93f)
                curveTo(5.96f, 5.57f, 4.95f, 5.95f, 4.47f, 6.78f)
                lineTo(4.25f, 7.16f)
                curveTo(3.77f, 7.99f, 3.98f, 9.05f, 4.74f, 9.64f)
                lineTo(5.76f, 10.43f)
                curveTo(5.68f, 10.94f, 5.64f, 11.47f, 5.64f, 12.0f)
                curveTo(5.64f, 12.53f, 5.68f, 13.06f, 5.76f, 13.57f)
                lineTo(4.74f, 14.36f)
                curveTo(3.98f, 14.95f, 3.77f, 16.01f, 4.25f, 16.84f)
                lineTo(4.47f, 17.22f)
                curveTo(4.95f, 18.05f, 5.96f, 18.43f, 6.85f, 18.07f)
                lineTo(8.05f, 17.58f)
                curveTo(8.55f, 17.98f, 9.12f, 18.31f, 9.72f, 18.55f)
                lineTo(9.9f, 19.83f)
                curveTo(10.02f, 20.78f, 10.82f, 21.5f, 11.78f, 21.5f)
                horizontalLineTo(12.22f)
                curveTo(13.18f, 21.5f, 13.98f, 20.78f, 14.1f, 19.83f)
                lineTo(14.28f, 18.55f)
                curveTo(14.88f, 18.31f, 15.45f, 17.98f, 15.95f, 17.58f)
                lineTo(17.15f, 18.07f)
                curveTo(18.04f, 18.43f, 19.05f, 18.05f, 19.53f, 17.22f)
                lineTo(19.75f, 16.84f)
                curveTo(20.23f, 16.01f, 20.02f, 14.95f, 19.26f, 14.36f)
                lineTo(18.24f, 13.57f)
                curveTo(18.32f, 13.06f, 18.36f, 12.53f, 18.36f, 12.0f)
                curveTo(18.36f, 11.47f, 18.32f, 10.94f, 18.24f, 10.43f)
                lineTo(19.26f, 9.64f)
                curveTo(20.02f, 9.05f, 20.23f, 7.99f, 19.75f, 7.16f)
                lineTo(19.53f, 6.78f)
                curveTo(19.05f, 5.95f, 18.04f, 5.57f, 17.15f, 5.93f)
                lineTo(15.95f, 6.42f)
                curveTo(15.45f, 6.02f, 14.88f, 5.69f, 14.28f, 5.45f)
                lineTo(14.1f, 4.17f)
                curveTo(13.98f, 3.22f, 13.18f, 2.5f, 12.22f, 2.5f)
                close()
            }
        }.build()
    }

    /** 设置（选中）：实心圆头六瓣齿轮 + 镂空中心孔 */
    val SettingsFilled: ImageVector by lazy {
        ImageVector.Builder(
            name = "LinenSettingsFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.EvenOdd,
            ) {
                // 外轮廓
                moveTo(12.25f, 2.2f)
                horizontalLineTo(11.75f)
                curveTo(10.72f, 2.2f, 9.86f, 2.97f, 9.73f, 3.99f)
                lineTo(9.54f, 5.33f)
                curveTo(8.92f, 5.58f, 8.34f, 5.92f, 7.82f, 6.33f)
                lineTo(6.58f, 5.82f)
                curveTo(5.63f, 5.43f, 4.55f, 5.84f, 4.04f, 6.72f)
                lineTo(3.8f, 7.14f)
                curveTo(3.29f, 8.02f, 3.51f, 9.15f, 4.32f, 9.78f)
                lineTo(5.39f, 10.6f)
                curveTo(5.31f, 11.06f, 5.27f, 11.52f, 5.27f, 12.0f)
                curveTo(5.27f, 12.48f, 5.31f, 12.94f, 5.39f, 13.4f)
                lineTo(4.32f, 14.22f)
                curveTo(3.51f, 14.85f, 3.29f, 15.98f, 3.8f, 16.86f)
                lineTo(4.04f, 17.28f)
                curveTo(4.55f, 18.16f, 5.63f, 18.57f, 6.58f, 18.18f)
                lineTo(7.82f, 17.67f)
                curveTo(8.34f, 18.08f, 8.92f, 18.42f, 9.54f, 18.67f)
                lineTo(9.73f, 20.01f)
                curveTo(9.86f, 21.03f, 10.72f, 21.8f, 11.75f, 21.8f)
                horizontalLineTo(12.25f)
                curveTo(13.28f, 21.8f, 14.14f, 21.03f, 14.27f, 20.01f)
                lineTo(14.46f, 18.67f)
                curveTo(15.08f, 18.42f, 15.66f, 18.08f, 16.18f, 17.67f)
                lineTo(17.42f, 18.18f)
                curveTo(18.37f, 18.57f, 19.45f, 18.16f, 19.96f, 17.28f)
                lineTo(20.2f, 16.86f)
                curveTo(20.71f, 15.98f, 20.49f, 14.85f, 19.68f, 14.22f)
                lineTo(18.61f, 13.4f)
                curveTo(18.69f, 12.94f, 18.73f, 12.48f, 18.73f, 12.0f)
                curveTo(18.73f, 11.52f, 18.69f, 11.06f, 18.61f, 10.6f)
                lineTo(19.68f, 9.78f)
                curveTo(20.49f, 9.15f, 20.71f, 8.02f, 20.2f, 7.14f)
                lineTo(19.96f, 6.72f)
                curveTo(19.45f, 5.84f, 18.37f, 5.43f, 17.42f, 5.82f)
                lineTo(16.18f, 6.33f)
                curveTo(15.66f, 5.92f, 15.08f, 5.58f, 14.46f, 5.33f)
                lineTo(14.27f, 3.99f)
                curveTo(14.14f, 2.97f, 13.28f, 2.2f, 12.25f, 2.2f)
                close()
                // 镂空中心孔 r = 3.35
                moveTo(15.35f, 12f)
                arcTo(3.35f, 3.35f, 0f, true, true, 8.65f, 12f)
                arcTo(3.35f, 3.35f, 0f, true, true, 15.35f, 12f)
                close()
            }
        }.build()
    }
}
