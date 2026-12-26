package linen.ui.gallery

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import linen.ui.components.JellyTouchSpec
import linen.ui.components.LinenBackButton
import linen.ui.components.LinenBadgeDot
import linen.ui.components.LinenBottomDockContentSpacer
import linen.ui.components.LinenCardActionButton
import linen.ui.components.LinenCardActionTone
import linen.ui.components.LinenCheckboxRow
import linen.ui.components.LinenCircularIndicator
import linen.ui.components.LinenCompactTonalButton
import linen.ui.components.LinenCountBadge
import linen.ui.components.LinenEmptyState
import linen.ui.components.LinenErrorState
import linen.ui.components.LinenFilterChipRow
import linen.ui.components.LinenFormCaption
import linen.ui.components.LinenGroupedCard
import linen.ui.components.LinenLineIcons
import linen.ui.components.LinenLinearProgress
import linen.ui.components.LinenListRow
import linen.ui.components.LinenPill
import linen.ui.components.LinenPillTone
import linen.ui.components.LinenPrimaryButton
import linen.ui.components.LinenPrimaryButtonStyle
import linen.ui.components.LinenPrimaryButtonTone
import linen.ui.components.LinenRadioRow
import linen.ui.components.LinenRuledSectionHead
import linen.ui.components.LinenSearchBar
import linen.ui.components.LinenSecondaryButton
import linen.ui.components.LinenSecondaryTopBar
import linen.ui.components.LinenSegmentedPillRow
import linen.ui.components.LinenSkeletonCard
import linen.ui.components.LinenSliderRow
import linen.ui.components.LinenStatusBadge
import linen.ui.components.LinenStatusBadgeTone
import linen.ui.components.LinenSwitchRow
import linen.ui.components.LinenTextField
import linen.ui.components.LinenTopBarTonalButton
import linen.ui.components.jellySurfaceTransform
import linen.ui.components.LocalGlassButtonsEnabled
import linen.ui.components.jellyTouchInput
import linen.ui.components.linenBentoCardSurface
import linen.ui.components.linenEdgeArrivalHaptics
import linen.ui.components.rememberJellyTouchState
import linen.ui.haptics.LocalLinenHaptics
import linen.ui.motion.LinenSubScreenBackHandler
import linen.ui.motion.MotionSpeedPreset
import linen.ui.motion.SharedMotionKeys
import linen.ui.motion.motionAnchor
import linen.ui.motion.motionPressScale
import linen.ui.theme.ContinuousRoundedCornerShape
import linen.ui.theme.LinenCardPalette
import linen.ui.theme.LinenCobaltRadius
import linen.ui.theme.LinenCobaltSpacing
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.LinenDisplayFont
import linen.ui.theme.LinenThemeMode
import linen.ui.theme.LocalColorScheme
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.LocalLinenStrings
import linen.ui.theme.LocalLinenTypography
import java.time.LocalDate
import kotlin.math.roundToInt

@Composable
internal fun ShowcaseTab(
    scrollState: ScrollState,
    topPadding: Dp,
    bottomPadding: Dp,
    settings: GallerySettingsState,
    onCardClick: (item: GalleryCardItem, anchorKey: String) -> Unit,
    onTriggerConfetti: () -> Unit,
    onShowToast: (String, Boolean) -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val scheme = LocalColorScheme.current
    val haptics = LocalLinenHaptics.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .linenEdgeArrivalHaptics(scrollState)
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = topPadding + 14.dp,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Hero 数据与排版卡
        val heroShape = ContinuousRoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .linenBentoCardSurface(shape = heroShape)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LinenStatusBadge(
                    text = "${scheme.label} · ${if (colors.isDark) "深色" else "浅色"}",
                    tone = LinenStatusBadgeTone.ACTIVE,
                )
                LinenPill(
                    text = settings.displayFont.label,
                    tone = LinenPillTone.COBALT,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Bottom,
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "120",
                        style = typography.heroFigure.copy(fontSize = 44.sp, lineHeight = 46.sp),
                        color = colors.ink,
                    )
                    Text(
                        text = "FPS 流畅度基线 · 183 项单测全绿",
                        style = LinenCobaltTypography.rowSub,
                        color = colors.secondary,
                    )
                }
                LinenCompactTonalButton(
                    text = "撒花",
                    leadingIcon = LinenLineIcons.Snowflake,
                    tone = LinenCardActionTone.ACCENT,
                    onClick = {
                        haptics.confirm()
                        onTriggerConfetti()
                        onShowToast("ConfettiBurst + Confirm 触感已触发", false)
                    },
                )
            }
        }

        LinenRuledSectionHead(
            title = "核心能力 · 点击展开容器变形",
            countText = "${SampleGalleryCards.size}",
        )

        // 2 列 Bento 矿物色卡片（全部挂 motionAnchor + motionPressScale）
        SampleGalleryCards.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Max),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { item ->
                    val style = LinenCardPalette.resolveCardStyle(
                        colorHex = item.colorHex,
                        isDark = colors.isDark,
                        cardAlpha = 1f,
                        scheme = scheme,
                    )
                    val anchorKey = SharedMotionKeys.item("gallery", item.id)
                    val cardShape = ContinuousRoundedCornerShape(22.dp)

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .motionAnchor(
                                key = anchorKey,
                                cornerRadiusDp = 22f,
                                surfaceColor = style.container,
                                accentColor = style.accentBar,
                            )
                            .motionPressScale(pressedScale = 0.96f)
                            .clip(cardShape)
                            .background(style.container)
                            .border(0.75.dp, style.border, cardShape)
                            .clickable {
                                haptics.click()
                                onCardClick(item, anchorKey)
                            }
                            .padding(14.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(width = 16.dp, height = 4.dp)
                                        .clip(LinenCobaltRadius.PillShape)
                                        .background(style.accentBar),
                                )
                                Text(
                                    text = item.metric,
                                    style = typography.statFigure.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
                                    color = style.titleColor,
                                )
                            }
                            Text(
                                text = item.title,
                                style = LinenCobaltTypography.rowLabel.copy(fontWeight = FontWeight.SemiBold),
                                color = style.titleColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = item.subtitle,
                                style = LinenCobaltTypography.rowSub,
                                color = style.subtitleColor,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }

        LinenRuledSectionHead(title = "快捷验证")
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            LinenSecondaryButton(
                text = "普通 Toast",
                onClick = {
                    haptics.click()
                    onShowToast("已保存当前主题配置", false)
                },
                modifier = Modifier.weight(1f),
            )
            LinenSecondaryButton(
                text = "错误 Toast",
                isDanger = true,
                onClick = {
                    haptics.reject()
                    onShowToast("模拟校验失败 · Reject 触感", true)
                },
                modifier = Modifier.weight(1f),
            )
        }

        // 增加额外占位卡片，方便滑动测试顶栏渐进边缘模糊和底栏实时玻璃采样
        LinenRuledSectionHead(title = "玻璃透视条带（向上滚动体验模糊）")
        SampleGalleryCards.forEach { item ->
            val style = LinenCardPalette.resolveCardStyle(
                colorHex = item.colorHex,
                isDark = colors.isDark,
                cardAlpha = 1f,
                scheme = scheme,
            )
            val stripShape = ContinuousRoundedCornerShape(18.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(stripShape)
                    .background(style.container)
                    .border(0.5.dp, style.border, stripShape)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .clip(LinenCobaltRadius.PillShape)
                            .background(style.accentBar),
                    )
                    Text(
                        text = item.title,
                        style = LinenCobaltTypography.rowLabel,
                        color = style.titleColor,
                    )
                }
                Text(
                    text = item.tag,
                    style = LinenCobaltTypography.caption.copy(fontSize = 11.sp),
                    color = style.subtitleColor,
                )
            }
        }

        LinenBottomDockContentSpacer()
        if (bottomPadding > 84.dp) {
            Spacer(modifier = Modifier.height(bottomPadding - 84.dp))
        }
    }
}

@Composable
internal fun ComponentsTab(
    scrollState: ScrollState,
    topPadding: Dp,
    bottomPadding: Dp,
    selectedDate: LocalDate,
    selectedHour: Int,
    selectedMinute: Int,
    onOpenDatePicker: () -> Unit,
    onOpenTimePicker: () -> Unit,
    onOpenSheet: () -> Unit,
    onOpenDialog: () -> Unit,
    onShowToast: (String, Boolean) -> Unit,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current
    var segIndex by remember { mutableIntStateOf(0) }
    var sliderValue by remember { mutableFloatStateOf(0.65f) }
    var searchQuery by remember { mutableStateOf("") }
    var textValue by remember { mutableStateOf("") }
    var passwordValue by remember { mutableStateOf("") }
    var selectedChips by remember { mutableStateOf(setOf(0, 2)) }
    var checkA by remember { mutableStateOf(true) }
    var checkB by remember { mutableStateOf(false) }
    var radioIdx by remember { mutableIntStateOf(0) }
    val jellyState = rememberJellyTouchState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .linenEdgeArrivalHaptics(scrollState)
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = topPadding + 14.dp,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LinenRuledSectionHead(title = "按钮三态体系")
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LinenPrimaryButton(
                    text = "通栏一级主按钮",
                    leadingIcon = LinenLineIcons.Check,
                    onClick = { onShowToast("点击了 Primary Wide", false) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    LinenPrimaryButton(
                        text = "强调主按钮",
                        style = LinenPrimaryButtonStyle.PILL,
                        tone = LinenPrimaryButtonTone.ACCENT,
                        onClick = { onShowToast("点击了 Primary ACCENT", false) },
                        modifier = Modifier.weight(1f),
                    )
                    LinenPrimaryButton(
                        text = "禁用态",
                        style = LinenPrimaryButtonStyle.PILL,
                        enabled = false,
                        onClick = {},
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    LinenCardActionButton(
                        label = "中性",
                        icon = LinenLineIcons.Edit,
                        tone = LinenCardActionTone.NEUTRAL,
                        onClick = { onShowToast("CardAction · NEUTRAL", false) },
                        modifier = Modifier.weight(1f),
                    )
                    LinenCardActionButton(
                        label = "强调",
                        icon = LinenLineIcons.Plus,
                        tone = LinenCardActionTone.ACCENT,
                        onClick = { onShowToast("CardAction · ACCENT", false) },
                        modifier = Modifier.weight(1f),
                    )
                    LinenCardActionButton(
                        label = "危险",
                        icon = LinenLineIcons.Trash,
                        tone = LinenCardActionTone.DANGER,
                        onClick = {
                            haptics.reject()
                            onShowToast("CardAction · DANGER", true)
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        LinenRuledSectionHead(title = "分段胶囊与触感滑块")
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                LinenSegmentedPillRow(
                    options = listOf("全部", "玻璃", "动效", "排版"),
                    selectedIndex = segIndex,
                    onSelect = { segIndex = it },
                )
                LinenSliderRow(
                    label = "模糊采样权重",
                    valueText = "${(sliderValue * 100).roundToInt()}%",
                    value = sliderValue,
                    valueRange = 0f..1f,
                    onValueChange = { sliderValue = it },
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LinenPill(text = "NEUTRAL", tone = LinenPillTone.NEUTRAL)
                    LinenPill(text = "COBALT", tone = LinenPillTone.COBALT)
                    LinenPill(text = "SUCCESS", tone = LinenPillTone.SUCCESS)
                    LinenPill(text = "DANGER", tone = LinenPillTone.DANGER)
                }
            }
        }

        LinenRuledSectionHead(title = "果冻物理按压与拖拽")
        val jellyShape = ContinuousRoundedCornerShape(22.dp)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp)
                .jellySurfaceTransform(
                    state = jellyState,
                    spec = JellyTouchSpec.WideButton,
                    shape = jellyShape,
                    luminousOverlayColor = colors.cobalt.copy(alpha = 0.14f),
                )
                .clip(jellyShape)
                .background(colors.cobaltSoft)
                .then(
                    if (LocalGlassButtonsEnabled.current) {
                        Modifier.border(0.75.dp, colors.cobalt.copy(alpha = 0.25f), jellyShape)
                    } else {
                        Modifier
                    },
                )
                .jellyTouchInput(
                    state = jellyState,
                    spec = JellyTouchSpec.WideButton,
                    onClick = { onShowToast("Q 弹果冻回弹完成", false) },
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "按住并轻微拖动体验果冻形变",
                style = LinenCobaltTypography.rowLabel.copy(fontWeight = FontWeight.Medium),
                color = colors.cobalt,
            )
        }

        LinenRuledSectionHead(title = "输入、搜索与过滤芯片")
        LinenSearchBar(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = "搜索组件或规范…",
            onSearch = { onShowToast("搜索：$it", false) },
        )
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LinenTextField(
                    value = textValue,
                    onValueChange = { textValue = it },
                    label = "用户名",
                    placeholder = "请输入昵称（最多 20 字）",
                    leadingIcon = LinenLineIcons.Person,
                    maxLength = 20,
                    errorText = if (textValue.contains(" ")) "不支持包含空格" else null,
                    helperText = "自动平滑聚焦描边与字数统计",
                )
                LinenTextField(
                    value = passwordValue,
                    onValueChange = { passwordValue = it },
                    label = "访问密钥",
                    placeholder = "点击右侧眼睛切换显隐",
                    leadingIcon = LinenLineIcons.Lock,
                    isPassword = true,
                )
                LinenFilterChipRow(
                    options = listOf("全部", "玻璃", "动效", "无障碍", "触感"),
                    selectedIndices = selectedChips,
                    onToggle = { idx ->
                        selectedChips = if (idx in selectedChips) selectedChips - idx else selectedChips + idx
                    },
                )
            }
        }

        LinenRuledSectionHead(title = "选择控件与角标气泡")
        LinenGroupedCard {
            LinenCheckboxRow(
                label = "启用实时兄弟玻璃",
                subtitle = "API 31+",
                checked = checkA,
                onCheckedChange = { checkA = it },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenCheckboxRow(
                label = "启用预测性返回动效",
                subtitle = "API 34+",
                checked = checkB,
                onCheckedChange = { checkB = it },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenRadioRow(
                label = "标准密度",
                selected = radioIdx == 0,
                onClick = { radioIdx = 0 },
                trailingText = "默认",
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenRadioRow(
                label = "紧凑密度",
                selected = radioIdx == 1,
                onClick = { radioIdx = 1 },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = "角标预览",
                    style = LinenCobaltTypography.rowLabel,
                    color = colors.ink,
                    modifier = Modifier.weight(1f),
                )
                LinenBadgeDot()
                LinenCountBadge(count = 7)
                LinenCountBadge(count = 128, containerColor = colors.cobaltFill, contentColor = colors.onCobalt)
            }
        }

        LinenRuledSectionHead(title = "进度指示与微光骨架屏")
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                LinenLinearProgress(progress = sliderValue)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    LinenLinearProgress(progress = null, modifier = Modifier.weight(1f))
                    LinenCircularIndicator(size = 20.dp, strokeWidth = 2.2.dp)
                }
            }
        }
        LinenSkeletonCard()

        LinenRuledSectionHead(title = "空态与错误态视图")
        LinenEmptyState(
            icon = LinenLineIcons.Star,
            title = "暂无收藏内容",
            description = "轻触下方胶囊按钮即可创建第一条条目。",
            actionLabel = "新建条目",
            onActionClick = { onShowToast("点击了空态创建按钮", false) },
            compact = true,
        )
        LinenErrorState(
            title = "内容加载失败",
            description = "请检查网络状态后重试。",
            onRetry = { onShowToast("正在重试加载…", false) },
            compact = true,
        )

        LinenRuledSectionHead(title = "选择器与浮层弹窗")
        LinenGroupedCard {
            LinenListRow(
                icon = LinenLineIcons.CalendarToday,
                label = "月历日期选择器",
                trailingText = "$selectedDate",
                trailingMono = true,
                onClick = onOpenDatePicker,
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenListRow(
                icon = LinenLineIcons.Clock,
                label = "滚轮时间选择器",
                trailingText = "%02d:%02d".format(selectedHour, selectedMinute),
                trailingMono = true,
                onClick = onOpenTimePicker,
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenListRow(
                icon = LinenLineIcons.Widgets,
                label = "底部抽屉 BottomSheet",
                trailingText = "景深联动",
                onClick = onOpenSheet,
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenListRow(
                icon = LinenLineIcons.Info,
                label = "居中确认弹窗 ModalDialog",
                trailingText = "打开",
                onClick = onOpenDialog,
            )
        }

        LinenBottomDockContentSpacer()
        if (bottomPadding > 84.dp) {
            Spacer(modifier = Modifier.height(bottomPadding - 84.dp))
        }
    }
}

@Composable
internal fun ThemeTab(
    scrollState: ScrollState,
    topPadding: Dp,
    bottomPadding: Dp,
    settings: GallerySettingsState,
    onSettingsChange: (GallerySettingsState) -> Unit,
    onShowToast: (String, Boolean) -> Unit,
) {
    val colors = LocalLinenColors.current
    val strings = LocalLinenStrings.current
    val haptics = LocalLinenHaptics.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .linenEdgeArrivalHaptics(scrollState)
            .verticalScroll(scrollState)
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = topPadding + 14.dp,
                bottom = 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        LinenRuledSectionHead(title = "配色主题（热切换）")
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LinenSegmentedPillRow(
                    options = LinenColorScheme.entries.map { strings.colorSchemeLabel(it) },
                    selectedIndex = LinenColorScheme.entries.indexOf(settings.colorScheme),
                    onSelect = { idx ->
                        onSettingsChange(settings.copy(colorScheme = LinenColorScheme.entries[idx]))
                    },
                )
                LinenSegmentedPillRow(
                    options = listOf("跟随系统", "浅色", "深色"),
                    selectedIndex = LinenThemeMode.entries.indexOf(settings.themeMode),
                    onSelect = { idx ->
                        onSettingsChange(settings.copy(themeMode = LinenThemeMode.entries[idx]))
                    },
                )
            }
        }

        LinenRuledSectionHead(title = "字体与动效速度")
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                LinenSegmentedPillRow(
                    options = LinenDisplayFont.entries.map { it.label },
                    selectedIndex = LinenDisplayFont.entries.indexOf(settings.displayFont),
                    onSelect = { idx ->
                        onSettingsChange(settings.copy(displayFont = LinenDisplayFont.entries[idx]))
                    },
                )
                LinenSegmentedPillRow(
                    options = listOf("利落 0.78x", "顺滑 1.00x", "优雅 1.18x"),
                    selectedIndex = MotionSpeedPreset.entries.indexOf(settings.motionSpeed),
                    onSelect = { idx ->
                        onSettingsChange(settings.copy(motionSpeed = MotionSpeedPreset.entries[idx]))
                    },
                )
            }
        }

        LinenRuledSectionHead(title = "材质与氛围开关")
        LinenGroupedCard {
            LinenSwitchRow(
                icon = LinenLineIcons.LivePulse,
                label = "液态玻璃模式（总开关）",
                checked = settings.glassBlurEnabled || settings.glassButtonsEnabled,
                onCheckedChange = { enabled ->
                    onSettingsChange(
                        settings.copy(
                            glassBlurEnabled = enabled,
                            glassButtonsEnabled = enabled,
                        ),
                    )
                },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenSwitchRow(
                icon = LinenLineIcons.Eye,
                label = "实时玻璃背景模糊",
                checked = settings.glassBlurEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(glassBlurEnabled = it)) },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenSwitchRow(
                icon = LinenLineIcons.Widgets,
                label = "玻璃按钮材质",
                checked = settings.glassButtonsEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(glassButtonsEnabled = it)) },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenSwitchRow(
                icon = LinenLineIcons.Snowflake,
                label = "跨主题飘雪氛围层",
                checked = settings.snowEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(snowEnabled = it)) },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenSwitchRow(
                icon = LinenLineIcons.Haptics,
                label = "语义触感反馈",
                checked = settings.hapticsEnabled,
                onCheckedChange = { onSettingsChange(settings.copy(hapticsEnabled = it)) },
            )
            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider, modifier = Modifier.padding(horizontal = 16.dp))
            LinenSwitchRow(
                icon = LinenLineIcons.Tune,
                label = "英文界面文案 (LocalLinenStrings)",
                checked = settings.useEnglish,
                onCheckedChange = { onSettingsChange(settings.copy(useEnglish = it)) },
            )
        }
        LinenFormCaption("切换配色、字体与玻璃开关均即时生效；切换到「圣诞」主题也会自动展示氛围飘雪效果。")

        LinenRuledSectionHead(
            title = "内置线性图标集（点击预览名称）",
            countText = "${AllGalleryIcons.size}",
        )
        LinenGroupedCard {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AllGalleryIcons.chunked(6).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        row.forEach { entry ->
                            val cellShape = ContinuousRoundedCornerShape(12.dp)
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .aspectRatio(1f)
                                    .clip(cellShape)
                                    .background(colors.well.copy(alpha = 0.55f))
                                    .clickable {
                                        haptics.tick()
                                        onShowToast("LinenLineIcons.${entry.name}", false)
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    imageVector = entry.icon,
                                    contentDescription = entry.name,
                                    tint = colors.ink,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                        repeat(6 - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        LinenBottomDockContentSpacer()
        if (bottomPadding > 84.dp) {
            Spacer(modifier = Modifier.height(bottomPadding - 84.dp))
        }
    }
}

@Composable
internal fun CardDetailScreen(
    item: GalleryCardItem,
    onBack: () -> Unit,
    onTriggerConfetti: () -> Unit,
) {
    val colors = LocalLinenColors.current
    val typography = LocalLinenTypography.current
    val scheme = LocalColorScheme.current
    val style = LinenCardPalette.resolveCardStyle(
        colorHex = item.colorHex,
        isDark = colors.isDark,
        cardAlpha = 1f,
        scheme = scheme,
    )

    LinenSubScreenBackHandler(onBack = onBack)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.paper),
    ) {
        LinenSecondaryTopBar(
            title = item.title,
            subtitle = item.tag,
            onBack = onBack,
            navigationIcon = { LinenBackButton(onClick = onBack) },
            actions = {
                LinenTopBarTonalButton(
                    text = "撒花",
                    onClick = onTriggerConfetti,
                    tone = LinenCardActionTone.ACCENT,
                )
            },
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            val heroShape = ContinuousRoundedCornerShape(24.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(heroShape)
                    .background(style.container)
                    .border(0.75.dp, style.border, heroShape)
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = item.metric,
                    style = typography.heroFigure.copy(fontSize = 42.sp, lineHeight = 44.sp),
                    color = style.titleColor,
                )
                Text(
                    text = item.subtitle,
                    style = LinenCobaltTypography.rowLabel,
                    color = style.subtitleColor,
                )
            }

            LinenRuledSectionHead(title = "设计要点")
            LinenGroupedCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item.detailNotes.forEachIndexed { index, note ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Box(
                                modifier = Modifier
                                    .padding(top = 6.dp)
                                    .size(6.dp)
                                    .clip(LinenCobaltRadius.PillShape)
                                    .background(style.accentBar),
                            )
                            Text(
                                text = note,
                                style = LinenCobaltTypography.rowLabel.copy(lineHeight = 22.sp),
                                color = colors.text,
                            )
                        }
                        if (index < item.detailNotes.lastIndex) {
                            HorizontalDivider(thickness = 0.5.dp, color = colors.cardDivider)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.weight(1f))
            LinenPrimaryButton(
                text = "返回展厅（或手势侧滑）",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
