package linen.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * 全应用统一 `1.8.dp` 线性单色空心图标集（24×24 视口），
 * 消除实心与线性混用，保证全站图标视觉重量一致、锐利克制。
 */
object LinenLineIcons {

    private const val STROKE = 1.8f

    private inline fun lineIcon(
        name: String,
        autoMirror: Boolean = false,
        crossinline block: ImageVector.Builder.() -> Unit,
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror,
    ).apply(block).build()

    private fun ImageVector.Builder.strokePath(block: PathBuilder.() -> Unit) {
        path(
            stroke = SolidColor(Color.Black),
            strokeLineWidth = STROKE,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block,
        )
    }

    private fun ImageVector.Builder.dotPath(cx: Float, cy: Float, r: Float = 0.95f) {
        path(fill = SolidColor(Color.Black)) {
            moveTo(cx, cy - r)
            arcTo(r, r, 0f, true, true, cx - 0.01f, cy - r)
            close()
        }
    }

    private fun PathBuilder.roundedRect(left: Float, top: Float, right: Float, bottom: Float, r: Float) {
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

    /** 返回箭头（1.5dp） */
    val ArrowBack: ImageVector by lazy {
        lineIcon("LinenLineArrowBack", autoMirror = true) {
            strokePath {
                moveTo(19f, 12f)
                horizontalLineTo(5.5f)
                moveTo(11.25f, 6.25f)
                lineTo(5.5f, 12f)
                lineTo(11.25f, 17.75f)
            }
        }
    }

    /** 左箭头（1.5dp） */
    val ChevronLeft: ImageVector by lazy {
        lineIcon("LinenLineChevronLeft", autoMirror = true) {
            strokePath {
                moveTo(14.5f, 6.5f)
                lineTo(9f, 12f)
                lineTo(14.5f, 17.5f)
            }
        }
    }

    /** 右箭头（1.5dp） */
    val ChevronRight: ImageVector by lazy {
        lineIcon("LinenLineChevronRight", autoMirror = true) {
            strokePath {
                moveTo(9.5f, 6.5f)
                lineTo(15f, 12f)
                lineTo(9.5f, 17.5f)
            }
        }
    }

    /** 下箭头（1.5dp） */
    val ChevronDown: ImageVector by lazy {
        lineIcon("LinenLineChevronDown") {
            strokePath {
                moveTo(6.5f, 9.5f)
                lineTo(12f, 15f)
                lineTo(17.5f, 9.5f)
            }
        }
    }

    /** 信息提示图标（1.5dp，用于顶部提示条） */
    val Info: ImageVector by lazy {
        lineIcon("LinenLineInfo") {
            strokePath {
                moveTo(20.25f, 12f)
                arcTo(8.25f, 8.25f, 0f, true, true, 3.75f, 12f)
                arcTo(8.25f, 8.25f, 0f, true, true, 20.25f, 12f)
                close()
                moveTo(12f, 11.2f)
                verticalLineTo(16f)
            }
            dotPath(12f, 8.2f, 0.9f)
        }
    }

    /** 通用圆头加号（1.5dp） */
    val Plus: ImageVector by lazy {
        lineIcon("LinenLinePlus") {
            strokePath {
                moveTo(12f, 5.25f)
                verticalLineTo(18.75f)
                moveTo(5.25f, 12f)
                horizontalLineTo(18.75f)
            }
        }
    }

    /** 减号（1.5dp） */
    val Minus: ImageVector by lazy {
        lineIcon("LinenLineMinus") {
            strokePath {
                moveTo(5.5f, 12f)
                horizontalLineTo(18.5f)
            }
        }
    }

    /** 勾选（1.5dp） */
    val Check: ImageVector by lazy {
        lineIcon("LinenLineCheck") {
            strokePath {
                moveTo(5.25f, 12.5f)
                lineTo(9.75f, 17f)
                lineTo(18.75f, 7.5f)
            }
        }
    }

    /** 编辑（1.5dp 圆头线性画笔） */
    val Edit: ImageVector by lazy {
        lineIcon("LinenLineEdit") {
            strokePath {
                moveTo(15.6f, 4.65f)
                lineTo(19.35f, 8.4f)
                lineTo(8.9f, 18.85f)
                lineTo(4.35f, 19.65f)
                lineTo(5.15f, 15.1f)
                close()
                moveTo(13.3f, 6.95f)
                lineTo(17.05f, 10.7f)
            }
        }
    }

    /** 复制（1.5dp 圆头线性双叠纸张） */
    val Copy: ImageVector by lazy {
        lineIcon("LinenLineCopy") {
            strokePath {
                roundedRect(9.0f, 8.6f, 19.6f, 20.0f, 2.2f)
                moveTo(6.6f, 15.6f)
                horizontalLineTo(6.2f)
                curveTo(5.1f, 15.6f, 4.4f, 14.9f, 4.4f, 13.8f)
                verticalLineTo(5.8f)
                curveTo(4.4f, 4.7f, 5.1f, 4.0f, 6.2f, 4.0f)
                horizontalLineTo(13.8f)
                curveTo(14.9f, 4.0f, 15.6f, 4.7f, 15.6f, 5.8f)
                verticalLineTo(6.2f)
            }
        }
    }

    /** 课表管理 / 日历（圆角日历 + 网格点） */
    val CalendarGrid: ImageVector by lazy {
        lineIcon("LinenLineCalendarGrid") {
            strokePath {
                roundedRect(3.75f, 5.25f, 20.25f, 20.25f, 2.8f)
                moveTo(8.25f, 3.25f)
                verticalLineTo(6f)
                moveTo(15.75f, 3.25f)
                verticalLineTo(6f)
                moveTo(4.2f, 9.75f)
                horizontalLineTo(19.8f)
            }
            dotPath(8.5f, 13.5f, 0.9f)
            dotPath(12f, 13.5f, 0.9f)
            dotPath(15.5f, 13.5f, 0.9f)
            dotPath(8.5f, 16.8f, 0.9f)
            dotPath(12f, 16.8f, 0.9f)
        }
    }

    /** 回到本周 / 今日日历（带聚焦圆点） */
    val CalendarToday: ImageVector by lazy {
        lineIcon("LinenLineCalendarToday") {
            strokePath {
                roundedRect(3.75f, 5.25f, 20.25f, 20.25f, 2.8f)
                moveTo(8.25f, 3.25f)
                verticalLineTo(6f)
                moveTo(15.75f, 3.25f)
                verticalLineTo(6f)
                moveTo(4.2f, 9.75f)
                horizontalLineTo(19.8f)
            }
            dotPath(12f, 14.8f, 1.45f)
        }
    }

    /** 今日无课日历勾选（1.5dp 线性） */
    val CalendarCheck: ImageVector by lazy {
        lineIcon("LinenLineCalendarCheck") {
            strokePath {
                roundedRect(3.75f, 5.25f, 20.25f, 20.25f, 2.8f)
                moveTo(8.25f, 3.25f)
                verticalLineTo(6f)
                moveTo(15.75f, 3.25f)
                verticalLineTo(6f)
                moveTo(4.2f, 9.75f)
                horizontalLineTo(19.8f)
                moveTo(9.1f, 14.9f)
                lineTo(11.1f, 16.9f)
                lineTo(15.1f, 12.9f)
            }
        }
    }

    /** 作息时间（极简线性时钟） */
    val Clock: ImageVector by lazy {
        lineIcon("LinenLineClock") {
            strokePath {
                moveTo(20.25f, 12f)
                arcTo(8.25f, 8.25f, 0f, true, true, 3.75f, 12f)
                arcTo(8.25f, 8.25f, 0f, true, true, 20.25f, 12f)
                close()
                moveTo(12f, 7.6f)
                verticalLineTo(12.2f)
                lineTo(15.2f, 14.1f)
            }
        }
    }

    /** 导入与备份 / 切换课表（双箭头互换） */
    val ArrowsSwap: ImageVector by lazy {
        lineIcon("LinenLineArrowsSwap") {
            strokePath {
                moveTo(7.5f, 5.5f)
                lineTo(4.25f, 8.75f)
                lineTo(7.5f, 12f)
                moveTo(4.5f, 8.75f)
                horizontalLineTo(19.5f)
                moveTo(16.5f, 12f)
                lineTo(19.75f, 15.25f)
                lineTo(16.5f, 18.5f)
                moveTo(19.5f, 15.25f)
                horizontalLineTo(4.5f)
            }
        }
    }

    /** 外观与主题 / 调色盘（空心线性调色板） */
    val Palette: ImageVector by lazy {
        lineIcon("LinenLinePalette") {
            strokePath {
                moveTo(12f, 3.75f)
                curveTo(7.44f, 3.75f, 3.75f, 7.44f, 3.75f, 12f)
                curveTo(3.75f, 16.56f, 7.44f, 20.25f, 12f, 20.25f)
                curveTo(13.25f, 20.25f, 14.1f, 19.35f, 14.1f, 18.25f)
                curveTo(14.1f, 17.7f, 13.88f, 17.2f, 13.55f, 16.82f)
                curveTo(13.25f, 16.47f, 13.1f, 16.05f, 13.1f, 15.6f)
                curveTo(13.1f, 14.55f, 13.95f, 13.75f, 15f, 13.75f)
                horizontalLineTo(16.6f)
                curveTo(18.62f, 13.75f, 20.25f, 12.12f, 20.25f, 10.1f)
                curveTo(20.25f, 6.55f, 16.55f, 3.75f, 12f, 3.75f)
                close()
            }
            dotPath(8.1f, 10.2f, 0.9f)
            dotPath(10.6f, 7.5f, 0.9f)
            dotPath(14.3f, 7.8f, 0.9f)
            dotPath(16.4f, 10.4f, 0.9f)
        }
    }

    /** 桌面小组件（圆角四格拼块） */
    val Widgets: ImageVector by lazy {
        lineIcon("LinenLineWidgets") {
            strokePath {
                roundedRect(3.8f, 3.8f, 10.5f, 10.5f, 1.9f)
                roundedRect(13.5f, 3.8f, 20.2f, 10.5f, 1.9f)
                roundedRect(3.8f, 13.5f, 10.5f, 20.2f, 1.9f)
                moveTo(16.85f, 13.8f)
                verticalLineTo(19.9f)
                moveTo(13.8f, 16.85f)
                horizontalLineTo(19.9f)
            }
        }
    }

    /** 流体云上课提醒（极简线性铃铛） */
    val Bell: ImageVector by lazy {
        lineIcon("LinenLineBell") {
            strokePath {
                moveTo(6.2f, 15.8f)
                verticalLineTo(10.4f)
                curveTo(6.2f, 7.2f, 8.8f, 4.6f, 12f, 4.6f)
                curveTo(15.2f, 4.6f, 17.8f, 7.2f, 17.8f, 10.4f)
                verticalLineTo(15.8f)
                lineTo(19.4f, 17.6f)
                horizontalLineTo(4.6f)
                lineTo(6.2f, 15.8f)
                close()
                moveTo(9.8f, 18.2f)
                curveTo(10.25f, 19.35f, 11.05f, 20f, 12f, 20f)
                curveTo(12.95f, 20f, 13.75f, 19.35f, 14.2f, 18.2f)
            }
        }
    }

    /** 流体云实况胶囊图标（1.5dp 线性广播实况胶囊，全视口光学比例与 Bell/AlarmClock 严格等大） */
    /** 流体云 / 实况胶囊（极简 1.5dp 描边胶囊轮廓 + 状态圆点 + 简洁进度短线） */
    val LivePulse: ImageVector by lazy {
        lineIcon("LinenLineLivePulse") {
            strokePath {
                // 主体实况胶囊轮廓（与下方铃铛/闹钟同 1.5dp 统一描边粗细）
                roundedRect(3.2f, 7.0f, 20.8f, 17.0f, 5.0f)
                // 右侧简洁横向进度短线
                moveTo(11.4f, 12.0f)
                horizontalLineTo(16.8f)
            }
            // 左侧实况活跃状态小圆点
            dotPath(7.8f, 12.0f, 1.35f)
        }
    }

    /** 触感反馈（手机震动波纹线性图标） */
    val Haptics: ImageVector by lazy {
        lineIcon("LinenLineHaptics") {
            strokePath {
                roundedRect(8.2f, 4.2f, 15.8f, 19.8f, 2.0f)
                moveTo(5.2f, 8.2f)
                verticalLineTo(15.8f)
                moveTo(2.7f, 10.2f)
                verticalLineTo(13.8f)
                moveTo(18.8f, 8.2f)
                verticalLineTo(15.8f)
                moveTo(21.3f, 10.2f)
                verticalLineTo(13.8f)
            }
        }
    }

    /** 背景壁纸 / 图片 */
    val Image: ImageVector by lazy {
        lineIcon("LinenLineImage") {
            strokePath {
                roundedRect(3.75f, 4.5f, 20.25f, 19.5f, 2.6f)
                moveTo(4.5f, 16.8f)
                lineTo(9.2f, 12.1f)
                lineTo(13.1f, 16f)
                lineTo(15.8f, 13.3f)
                lineTo(19.6f, 17.1f)
            }
            dotPath(8.7f, 8.8f, 1.0f)
        }
    }

    /** 裁切区域 */
    val Crop: ImageVector by lazy {
        lineIcon("LinenLineCrop") {
            strokePath {
                moveTo(7.2f, 3.75f)
                verticalLineTo(15.4f)
                curveTo(7.2f, 16.2f, 7.8f, 16.8f, 8.6f, 16.8f)
                horizontalLineTo(20.25f)
                moveTo(3.75f, 7.2f)
                horizontalLineTo(15.4f)
                curveTo(16.2f, 7.2f, 16.8f, 7.8f, 16.8f, 8.6f)
                verticalLineTo(20.25f)
            }
        }
    }

    /** 删除 / 移除（空心垃圾桶） */
    val Trash: ImageVector by lazy {
        lineIcon("LinenLineTrash") {
            strokePath {
                moveTo(4.8f, 6.8f)
                horizontalLineTo(19.2f)
                moveTo(9.4f, 6.8f)
                verticalLineTo(5.1f)
                curveTo(9.4f, 4.4f, 9.95f, 3.9f, 10.6f, 3.9f)
                horizontalLineTo(13.4f)
                curveTo(14.05f, 3.9f, 14.6f, 4.4f, 14.6f, 5.1f)
                verticalLineTo(6.8f)
                moveTo(6.8f, 6.8f)
                lineTo(7.6f, 18.6f)
                curveTo(7.67f, 19.55f, 8.45f, 20.25f, 9.4f, 20.25f)
                horizontalLineTo(14.6f)
                curveTo(15.55f, 20.25f, 16.33f, 19.55f, 16.4f, 18.6f)
                lineTo(17.2f, 6.8f)
                moveTo(10.2f, 10.8f)
                verticalLineTo(16.2f)
                moveTo(13.8f, 10.8f)
                verticalLineTo(16.2f)
            }
        }
    }

    /** 显示周末 */
    val Weekend: ImageVector by lazy {
        lineIcon("LinenLineWeekend") {
            strokePath {
                roundedRect(3.75f, 5.25f, 20.25f, 20.25f, 2.8f)
                moveTo(8.25f, 3.25f)
                verticalLineTo(6f)
                moveTo(15.75f, 3.25f)
                verticalLineTo(6f)
                moveTo(4.2f, 9.75f)
                horizontalLineTo(19.8f)
                moveTo(14.4f, 10.2f)
                verticalLineTo(19.8f)
            }
        }
    }

    /** 显示非本周课程（空心线性眼睛） */
    val Eye: ImageVector by lazy {
        lineIcon("LinenLineEye") {
            strokePath {
                moveTo(3.25f, 12f)
                curveTo(5.15f, 8.2f, 8.3f, 6.25f, 12f, 6.25f)
                curveTo(15.7f, 6.25f, 18.85f, 8.2f, 20.75f, 12f)
                curveTo(18.85f, 15.8f, 15.7f, 17.75f, 12f, 17.75f)
                curveTo(8.3f, 17.75f, 5.15f, 15.8f, 3.25f, 12f)
                close()
                moveTo(14.6f, 12f)
                arcTo(2.6f, 2.6f, 0f, true, true, 9.4f, 12f)
                arcTo(2.6f, 2.6f, 0f, true, true, 14.6f, 12f)
                close()
            }
        }
    }

    /** 显示网格线（3×3 极简线性网格） */
    val GridLines: ImageVector by lazy {
        lineIcon("LinenLineGridLines") {
            strokePath {
                roundedRect(4f, 4f, 20f, 20f, 2.6f)
                moveTo(9.35f, 4.2f)
                verticalLineTo(19.8f)
                moveTo(14.65f, 4.2f)
                verticalLineTo(19.8f)
                moveTo(4.2f, 9.35f)
                horizontalLineTo(19.8f)
                moveTo(4.2f, 14.65f)
                horizontalLineTo(19.8f)
            }
        }
    }

    /** 卡片显示教师（空心线性人像） */
    val Person: ImageVector by lazy {
        lineIcon("LinenLinePerson") {
            strokePath {
                moveTo(15.3f, 8.1f)
                arcTo(3.3f, 3.3f, 0f, true, true, 8.7f, 8.1f)
                arcTo(3.3f, 3.3f, 0f, true, true, 15.3f, 8.1f)
                close()
                moveTo(5.2f, 19.6f)
                curveTo(5.7f, 16.2f, 8.4f, 14.2f, 12f, 14.2f)
                curveTo(15.6f, 14.2f, 18.3f, 16.2f, 18.8f, 19.6f)
            }
        }
    }

    /** 刷新（单圆弧线性刷新图标） */
    val Refresh: ImageVector by lazy {
        lineIcon("LinenLineRefresh") {
            strokePath {
                moveTo(19.2f, 12.2f)
                arcTo(7.2f, 7.2f, 0f, true, true, 17.1f, 6.9f)
                moveTo(17.6f, 4.2f)
                verticalLineTo(7.6f)
                horizontalLineTo(14.2f)
            }
        }
    }

    /** 上课地点（空心线性定位针） */
    val LocationPin: ImageVector by lazy {
        lineIcon("LinenLineLocationPin") {
            strokePath {
                moveTo(12f, 20.4f)
                curveTo(12f, 20.4f, 18.25f, 14.8f, 18.25f, 9.8f)
                curveTo(18.25f, 6.35f, 15.45f, 3.6f, 12f, 3.6f)
                curveTo(8.55f, 3.6f, 5.75f, 6.35f, 5.75f, 9.8f)
                curveTo(5.75f, 14.8f, 12f, 20.4f, 12f, 20.4f)
                close()
                moveTo(14.3f, 9.75f)
                arcTo(2.3f, 2.3f, 0f, true, true, 9.7f, 9.75f)
                arcTo(2.3f, 2.3f, 0f, true, true, 14.3f, 9.75f)
                close()
            }
        }
    }

    /** 备注（空心线性笔记便签） */
    val Note: ImageVector by lazy {
        lineIcon("LinenLineNote") {
            strokePath {
                roundedRect(4.5f, 4f, 19.5f, 20f, 2.5f)
                moveTo(8.2f, 9f)
                horizontalLineTo(15.8f)
                moveTo(8.2f, 12.6f)
                horizontalLineTo(15.8f)
                moveTo(8.2f, 16.2f)
                horizontalLineTo(12.8f)
            }
        }
    }

    /** 学分（1.5dp 线性学位帽） */
    val School: ImageVector by lazy {
        lineIcon("LinenLineSchool") {
            strokePath {
                moveTo(2.75f, 9.6f)
                lineTo(12f, 5.2f)
                lineTo(21.25f, 9.6f)
                lineTo(12f, 14f)
                close()
                moveTo(6.2f, 11.4f)
                verticalLineTo(16.1f)
                curveTo(6.2f, 17.5f, 8.8f, 18.8f, 12f, 18.8f)
                curveTo(15.2f, 18.8f, 17.8f, 17.5f, 17.8f, 16.1f)
                verticalLineTo(11.4f)
                moveTo(20.2f, 10.2f)
                verticalLineTo(15.4f)
            }
        }
    }

    /** 导出备份文件（1.5dp 细线性托盘向下箭头） */
    val Download: ImageVector by lazy {
        lineIcon("LinenLineDownload") {
            strokePath {
                moveTo(12f, 4.25f)
                verticalLineTo(14.75f)
                moveTo(8.25f, 11.25f)
                lineTo(12f, 15f)
                lineTo(15.75f, 11.25f)
                moveTo(4.75f, 15.5f)
                verticalLineTo(17.75f)
                curveTo(4.75f, 18.85f, 5.65f, 19.75f, 6.75f, 19.75f)
                horizontalLineTo(17.25f)
                curveTo(18.35f, 19.75f, 19.25f, 18.85f, 19.25f, 17.75f)
                verticalLineTo(15.5f)
            }
        }
    }

    /** 恢复备份文件（1.5dp 细线性逆时针恢复箭头） */
    val Restore: ImageVector by lazy {
        lineIcon("LinenLineRestore") {
            strokePath {
                moveTo(4.75f, 12f)
                arcTo(7.25f, 7.25f, 0f, true, false, 6.85f, 6.9f)
                moveTo(4.75f, 4.4f)
                verticalLineTo(7.9f)
                horizontalLineTo(8.25f)
                moveTo(12f, 8.4f)
                verticalLineTo(12.2f)
                lineTo(14.8f, 13.8f)
            }
        }
    }

    /** PDF 文档（1.5dp 细线性折角文档） */
    val DocumentPdf: ImageVector by lazy {
        lineIcon("LinenLineDocumentPdf") {
            strokePath {
                moveTo(6.5f, 3.75f)
                horizontalLineTo(13.8f)
                lineTo(18.5f, 8.45f)
                verticalLineTo(18.25f)
                curveTo(18.5f, 19.35f, 17.6f, 20.25f, 16.5f, 20.25f)
                horizontalLineTo(6.5f)
                curveTo(5.4f, 20.25f, 4.5f, 19.35f, 4.5f, 18.25f)
                verticalLineTo(5.75f)
                curveTo(4.5f, 4.65f, 5.4f, 3.75f, 6.5f, 3.75f)
                close()
                moveTo(13.6f, 3.95f)
                verticalLineTo(8.6f)
                horizontalLineTo(18.25f)
                moveTo(8.2f, 12.6f)
                horizontalLineTo(14.8f)
                moveTo(8.2f, 15.9f)
                horizontalLineTo(12.6f)
            }
        }
    }

    /** 上传 / 选择文件（1.5dp 细线性上传箭头） */
    val UploadFile: ImageVector by lazy {
        lineIcon("LinenLineUploadFile") {
            strokePath {
                moveTo(12f, 15.25f)
                verticalLineTo(5.25f)
                moveTo(8.5f, 8.75f)
                lineTo(12f, 5.25f)
                lineTo(15.5f, 8.75f)
                moveTo(4.75f, 15.5f)
                verticalLineTo(17.75f)
                curveTo(4.75f, 18.85f, 5.65f, 19.75f, 6.75f, 19.75f)
                horizontalLineTo(17.25f)
                curveTo(18.35f, 19.75f, 19.25f, 18.85f, 19.25f, 17.75f)
                verticalLineTo(15.5f)
            }
        }
    }

    /** 样式微调滑块（1.5dp 细线性） */
    val Tune: ImageVector by lazy {
        lineIcon("LinenLineTune") {
            strokePath {
                moveTo(4.25f, 7.5f)
                horizontalLineTo(9.5f)
                moveTo(13.5f, 7.5f)
                horizontalLineTo(19.75f)
                moveTo(13.5f, 7.5f)
                arcTo(2f, 2f, 0f, true, true, 9.5f, 7.5f)
                arcTo(2f, 2f, 0f, true, true, 13.5f, 7.5f)
                moveTo(4.25f, 16.5f)
                horizontalLineTo(12.5f)
                moveTo(16.5f, 16.5f)
                horizontalLineTo(19.75f)
                moveTo(16.5f, 16.5f)
                arcTo(2f, 2f, 0f, true, true, 12.5f, 16.5f)
                arcTo(2f, 2f, 0f, true, true, 16.5f, 16.5f)
            }
        }
    }

    /** 调休与放假（1.5dp 线性日历 + 右下角小时钟） */
    val CalendarClock: ImageVector by lazy {
        lineIcon("LinenLineCalendarClock") {
            strokePath {
                moveTo(8.25f, 3.25f)
                verticalLineTo(5.9f)
                moveTo(15.75f, 3.25f)
                verticalLineTo(5.9f)
                moveTo(4.2f, 9.6f)
                horizontalLineTo(19.8f)
                moveTo(11.4f, 19.8f)
                horizontalLineTo(6.55f)
                curveTo(5.0f, 19.8f, 3.75f, 18.55f, 3.75f, 17.0f)
                verticalLineTo(8.05f)
                curveTo(3.75f, 6.5f, 5.0f, 5.25f, 6.55f, 5.25f)
                horizontalLineTo(17.45f)
                curveTo(19.0f, 5.25f, 20.25f, 6.5f, 20.25f, 8.05f)
                verticalLineTo(11.2f)
                moveTo(20.6f, 16.8f)
                arcTo(3.8f, 3.8f, 0f, true, true, 13.0f, 16.8f)
                arcTo(3.8f, 3.8f, 0f, true, true, 20.6f, 16.8f)
                close()
                moveTo(16.8f, 14.9f)
                verticalLineTo(16.9f)
                lineTo(18.1f, 17.7f)
            }
        }
    }

    /** 流体云 / 实况通知权限（1.5dp 圆头线性响铃） */
    val BellRing: ImageVector by lazy {
        lineIcon("LinenLineBellRing") {
            strokePath {
                moveTo(6.9f, 15.8f)
                verticalLineTo(10.8f)
                curveTo(6.9f, 7.95f, 9.18f, 5.65f, 12f, 5.65f)
                curveTo(14.82f, 5.65f, 17.1f, 7.95f, 17.1f, 10.8f)
                verticalLineTo(15.8f)
                lineTo(18.5f, 17.5f)
                horizontalLineTo(5.5f)
                lineTo(6.9f, 15.8f)
                close()
                moveTo(10.1f, 18.2f)
                curveTo(10.5f, 19.25f, 11.2f, 19.9f, 12f, 19.9f)
                curveTo(12.8f, 19.9f, 13.5f, 19.25f, 13.9f, 18.2f)
                moveTo(4.2f, 7.4f)
                curveTo(3.45f, 8.6f, 3.05f, 9.95f, 3.05f, 11.4f)
                moveTo(19.8f, 7.4f)
                curveTo(20.55f, 8.6f, 20.95f, 9.95f, 20.95f, 11.4f)
            }
        }
    }

    /** 精确闹钟权限（1.5dp 圆头线性闹钟） */
    val AlarmClock: ImageVector by lazy {
        lineIcon("LinenLineAlarmClock") {
            strokePath {
                moveTo(19.25f, 13f)
                arcTo(7.25f, 7.25f, 0f, true, true, 4.75f, 13f)
                arcTo(7.25f, 7.25f, 0f, true, true, 19.25f, 13f)
                close()
                moveTo(12f, 9.2f)
                verticalLineTo(13.2f)
                lineTo(14.8f, 14.8f)
                moveTo(5.1f, 4.6f)
                lineTo(2.9f, 6.8f)
                moveTo(18.9f, 4.6f)
                lineTo(21.1f, 6.8f)
            }
        }
    }

    /** 预览播放（1.5dp 圆头线性播放圆框） */
    val PlayOutline: ImageVector by lazy {
        lineIcon("LinenLinePlayOutline") {
            strokePath {
                moveTo(20.25f, 12f)
                arcTo(8.25f, 8.25f, 0f, true, true, 3.75f, 12f)
                arcTo(8.25f, 8.25f, 0f, true, true, 20.25f, 12f)
                close()
                moveTo(10.1f, 8.85f)
                lineTo(15.65f, 12f)
                lineTo(10.1f, 15.15f)
                close()
            }
        }
    }

    /** 动画速度（1.5dp 圆头线性动效圆球 + 流体速度尾迹） */
    val MotionSpeed: ImageVector by lazy {
        lineIcon("LinenLineMotionSpeed") {
            strokePath {
                moveTo(20.1f, 12f)
                arcTo(4.35f, 4.35f, 0f, true, true, 11.4f, 12f)
                arcTo(4.35f, 4.35f, 0f, true, true, 20.1f, 12f)
                close()
                moveTo(5.6f, 8.2f)
                horizontalLineTo(9.4f)
                moveTo(3.5f, 12f)
                horizontalLineTo(8.6f)
                moveTo(5.6f, 15.8f)
                horizontalLineTo(9.4f)
            }
        }
    }

    /** 关闭 / 取消（1.5dp 圆头叉号） */
    val Close: ImageVector by lazy {
        lineIcon("LinenLineClose") {
            strokePath {
                moveTo(6.5f, 6.5f)
                lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f)
                lineTo(6.5f, 17.5f)
            }
        }
    }

    /** 外部链接（右上角箭头穿出方框） */
    val OpenInNew: ImageVector by lazy {
        lineIcon("LinenLineOpenInNew") {
            strokePath {
                moveTo(13.25f, 4.75f)
                horizontalLineTo(19.25f)
                verticalLineTo(10.75f)
                moveTo(19.25f, 4.75f)
                lineTo(10.5f, 13.5f)
                moveTo(17.4f, 13.6f)
                verticalLineTo(17.5f)
                curveTo(17.4f, 18.55f, 16.55f, 19.4f, 15.5f, 19.4f)
                horizontalLineTo(6.5f)
                curveTo(5.45f, 19.4f, 4.6f, 18.55f, 4.6f, 17.5f)
                verticalLineTo(8.5f)
                curveTo(4.6f, 7.45f, 5.45f, 6.6f, 6.5f, 6.6f)
                horizontalLineTo(10.4f)
            }
        }
    }

    /** 合并同名（双线汇入同一主干） */
    val MergeType: ImageVector by lazy {
        lineIcon("LinenLineMergeType") {
            strokePath {
                moveTo(7.5f, 4.5f)
                lineTo(12f, 9f)
                lineTo(16.5f, 4.5f)
                moveTo(12f, 9f)
                verticalLineTo(15f)
                moveTo(7.5f, 19.5f)
                lineTo(12f, 15f)
                lineTo(16.5f, 19.5f)
            }
        }
    }

    /** 向上箭头（减少节数 / 上移） */
    val ArrowUpward: ImageVector by lazy {
        lineIcon("LinenLineArrowUpward") {
            strokePath {
                moveTo(12f, 19.5f)
                verticalLineTo(4.75f)
                moveTo(6.5f, 10.25f)
                lineTo(12f, 4.75f)
                lineTo(17.5f, 10.25f)
            }
        }
    }

    /** 向下箭头（增加节数 / 下移） */
    val ArrowDownward: ImageVector by lazy {
        lineIcon("LinenLineArrowDownward") {
            strokePath {
                moveTo(12f, 4.5f)
                verticalLineTo(19.25f)
                moveTo(6.5f, 13.75f)
                lineTo(12f, 19.25f)
                lineTo(17.5f, 13.75f)
            }
        }
    }

    /** 在后台线程预热所有常用矢量图标路径，消除冷启动首次切页时的 lazy 构建毛刺 */
    fun warmUp() {
        ArrowBack
        ChevronLeft
        ChevronRight
        ChevronDown
        Info
        Plus
        Minus
        Check
        Edit
        Copy
        CalendarGrid
        CalendarToday
        CalendarCheck
        Clock
        ArrowsSwap
        Palette
        Widgets
        Bell
        LivePulse
        Haptics
        Image
        Crop
        Trash
        Weekend
        Eye
        GridLines
        Person
        Refresh
        LocationPin
        Note
        School
        Download
        Restore
        DocumentPdf
        UploadFile
        Tune
        CalendarClock
        BellRing
        AlarmClock
        PlayOutline
        MotionSpeed
        Snowflake
        Close
        OpenInNew
        MergeType
        ArrowUpward
        ArrowDownward
        Search
        Lock
        EyeOff
        AlertCircle
        CheckCircle
        ChevronUp
        Share
        Filter
        Star
        Heart
    }

    /** 放大镜搜索图标 */
    val Search: ImageVector by lazy {
        lineIcon("LinenLineSearch") {
            strokePath {
                moveTo(11f, 4.5f)
                arcTo(6.5f, 6.5f, 0f, true, true, 10.99f, 4.5f)
                close()
                moveTo(15.8f, 15.8f)
                lineTo(20f, 20f)
            }
        }
    }

    /** 密码锁图标 */
    val Lock: ImageVector by lazy {
        lineIcon("LinenLineLock") {
            strokePath {
                roundedRect(left = 5f, top = 10.5f, right = 19f, bottom = 20f, r = 2.4f)
                moveTo(8f, 10.5f)
                verticalLineTo(7.8f)
                curveTo(8f, 5.2f, 9.8f, 3.6f, 12f, 3.6f)
                curveTo(14.2f, 3.6f, 16f, 5.2f, 16f, 7.8f)
                verticalLineTo(10.5f)
            }
            dotPath(12f, 15.2f, 1.05f)
        }
    }

    /** 隐藏眼睛（密码掩码） */
    val EyeOff: ImageVector by lazy {
        lineIcon("LinenLineEyeOff") {
            strokePath {
                moveTo(4f, 4f)
                lineTo(20f, 20f)
                moveTo(9.9f, 6.3f)
                curveTo(10.6f, 6.1f, 11.3f, 6f, 12f, 6f)
                curveTo(16.6f, 6f, 20.1f, 9.5f, 21f, 12f)
                curveTo(20.6f, 13.1f, 19.7f, 14.4f, 18.5f, 15.6f)
                moveTo(15.2f, 17.3f)
                curveTo(14.2f, 17.8f, 13.1f, 18f, 12f, 18f)
                curveTo(7.4f, 18f, 3.9f, 14.5f, 3f, 12f)
                curveTo(3.5f, 10.6f, 4.7f, 8.9f, 6.4f, 7.6f)
            }
        }
    }

    /** 警示圆圈图标（错误态 / 校验提示） */
    val AlertCircle: ImageVector by lazy {
        lineIcon("LinenLineAlertCircle") {
            strokePath {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                close()
                moveTo(12f, 8f)
                verticalLineTo(12.6f)
            }
            dotPath(12f, 16.2f, 1.0f)
        }
    }

    /** 成功圆圈对勾图标 */
    val CheckCircle: ImageVector by lazy {
        lineIcon("LinenLineCheckCircle") {
            strokePath {
                moveTo(12f, 3.5f)
                arcTo(8.5f, 8.5f, 0f, true, true, 11.99f, 3.5f)
                close()
                moveTo(8.3f, 12.2f)
                lineTo(10.8f, 14.7f)
                lineTo(15.8f, 9.6f)
            }
        }
    }

    /** 向上折角 */
    val ChevronUp: ImageVector by lazy {
        lineIcon("LinenLineChevronUp") {
            strokePath {
                moveTo(6.5f, 14.75f)
                lineTo(12f, 9.25f)
                lineTo(17.5f, 14.75f)
            }
        }
    }

    /** 分享图标 */
    val Share: ImageVector by lazy {
        lineIcon("LinenLineShare") {
            strokePath {
                moveTo(12f, 15.2f)
                verticalLineTo(4.2f)
                moveTo(7.8f, 8.4f)
                lineTo(12f, 4.2f)
                lineTo(16.2f, 8.4f)
                moveTo(5f, 14f)
                verticalLineTo(18f)
                curveTo(5f, 19.1f, 5.9f, 20f, 7f, 20f)
                horizontalLineTo(17f)
                curveTo(18.1f, 20f, 19f, 19.1f, 19f, 18f)
                verticalLineTo(14f)
            }
        }
    }

    /** 漏斗筛选图标 */
    val Filter: ImageVector by lazy {
        lineIcon("LinenLineFilter") {
            strokePath {
                moveTo(4f, 6f)
                horizontalLineTo(20f)
                lineTo(14f, 12.8f)
                verticalLineTo(18.5f)
                lineTo(10f, 20f)
                verticalLineTo(12.8f)
                close()
            }
        }
    }

    /** 星标图标 */
    val Star: ImageVector by lazy {
        lineIcon("LinenLineStar") {
            strokePath {
                moveTo(12f, 3.8f)
                lineTo(14.55f, 8.95f)
                lineTo(20.2f, 9.75f)
                lineTo(16.1f, 13.75f)
                lineTo(17.1f, 19.4f)
                lineTo(12f, 16.7f)
                lineTo(6.9f, 19.4f)
                lineTo(7.9f, 13.75f)
                lineTo(3.8f, 9.75f)
                lineTo(9.45f, 8.95f)
                close()
            }
        }
    }

    /** 心形图标 */
    val Heart: ImageVector by lazy {
        lineIcon("LinenLineHeart") {
            strokePath {
                moveTo(12f, 19.4f)
                curveTo(12f, 19.4f, 4.2f, 14.5f, 4.2f, 9.1f)
                curveTo(4.2f, 6.4f, 6.3f, 4.4f, 8.8f, 4.4f)
                curveTo(10.3f, 4.4f, 11.4f, 5.2f, 12f, 6.3f)
                curveTo(12.6f, 5.2f, 13.7f, 4.4f, 15.2f, 4.4f)
                curveTo(17.7f, 4.4f, 19.8f, 6.4f, 19.8f, 9.1f)
                curveTo(19.8f, 14.5f, 12f, 19.4f, 12f, 19.4f)
                close()
            }
        }
    }

    /** 线性雪花图标（圣诞飘雪开关） */
    val Snowflake: ImageVector by lazy {
        lineIcon("LinenLineSnowflake") {
            strokePath {
                // 垂直主轴
                moveTo(12f, 3.5f)
                verticalLineTo(20.5f)
                // 左上到右下对角轴
                moveTo(4.6f, 7.75f)
                lineTo(19.4f, 16.25f)
                // 右上到左下对角轴
                moveTo(19.4f, 7.75f)
                lineTo(4.6f, 16.25f)
                // 上下小分叉
                moveTo(9.8f, 5.6f)
                lineTo(12f, 7.5f)
                lineTo(14.2f, 5.6f)
                moveTo(9.8f, 18.4f)
                lineTo(12f, 16.5f)
                lineTo(14.2f, 18.4f)
            }
        }
    }
}
