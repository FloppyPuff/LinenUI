package linen.ui.gallery

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import linen.ui.components.ChristmasSnowField
import linen.ui.components.ChristmasSnowLayer
import linen.ui.components.ConfettiBurstOverlay
import linen.ui.components.LinenCollapsingTopBar
import linen.ui.components.LinenDatePickerDialog
import linen.ui.components.LinenFloatingTabBar
import linen.ui.components.LinenGlassScaffold
import linen.ui.components.LinenLineIcons
import linen.ui.components.LinenModalBottomSheet
import linen.ui.components.LinenModalDialog
import linen.ui.components.LinenNavIcons
import linen.ui.components.LinenPrimaryButton
import linen.ui.components.LinenSecondaryButton
import linen.ui.components.LinenTabItem
import linen.ui.components.LinenToastMessage
import linen.ui.components.LinenToastOverlay
import linen.ui.components.LinenTopBarIconButton
import linen.ui.components.LinenWheelTimePickerDialog
import linen.ui.components.LocalChristmasSnowBackdropActive
import linen.ui.components.rememberChristmasSnowController
import linen.ui.components.rememberLinenSheetDepthState
import linen.ui.components.linenSheetDepth
import linen.ui.motion.ContainerTransformHost
import linen.ui.motion.DepthScrimOverlay
import linen.ui.motion.LocalMotionAnchorRegistry
import linen.ui.motion.MotionAnchorRegistry
import linen.ui.motion.MotionSilentScrollTargets
import linen.ui.motion.depthBackgroundTransition
import linen.ui.motion.rememberContainerTransformController
import linen.ui.navigation.linenTabPagerTransition
import linen.ui.navigation.rememberLinenTabPagerSync
import linen.ui.theme.LinenCobaltTheme
import linen.ui.theme.LinenCobaltTypography
import linen.ui.theme.LinenColorScheme
import linen.ui.theme.LinenStrings
import linen.ui.theme.LinenThemeMode
import linen.ui.theme.LocalLinenColors
import linen.ui.theme.rememberReducedMotion
import java.time.LocalDate

@Composable
fun GalleryApp() {
    var settings by remember { mutableStateOf(GallerySettingsState()) }
    var toast by remember { mutableStateOf<LinenToastMessage?>(null) }
    var toastSeq by remember { mutableLongStateOf(0L) }
    var confettiTrigger by remember { mutableIntStateOf(0) }

    var showDatePicker by remember { mutableStateOf(false) }
    var showTimePicker by remember { mutableStateOf(false) }
    var showSheet by remember { mutableStateOf(false) }
    var showDialog by remember { mutableStateOf(false) }

    var selectedDate by remember { mutableStateOf(LocalDate.now()) }
    var selectedHour by remember { mutableIntStateOf(9) }
    var selectedMinute by remember { mutableIntStateOf(30) }

    fun showToast(message: String, isError: Boolean) {
        toastSeq += 1L
        toast = LinenToastMessage(id = toastSeq, message = message, isError = isError)
    }

    LinenCobaltTheme(
        themeMode = settings.themeMode,
        colorScheme = settings.colorScheme,
        displayFont = settings.displayFont,
        hapticsEnabled = settings.hapticsEnabled,
        motionSpeed = settings.motionSpeed,
        glassBlurEnabled = settings.glassBlurEnabled,
        glassButtonsEnabled = settings.glassButtonsEnabled,
        strings = if (settings.useEnglish) LinenStrings.English else LinenStrings.Chinese,
    ) {
        val colors = LocalLinenColors.current
        val reducedMotion = rememberReducedMotion()
        val scope = rememberCoroutineScope()

        val pagerState = rememberPagerState(initialPage = 0, pageCount = { 3 })
        val scrollStates = listOf(
            rememberScrollState(),
            rememberScrollState(),
            rememberScrollState(),
        )
        val tabTitles = listOf("LinenUI", "组件库", "主题设置")
        val tabSubtitles = listOf(
            "Soft Airy Bento · 实时玻璃展厅",
            "按钮、输入、反馈与选择器",
            "色票、字体、动效与 57 枚图标",
        )
        val tabItems = remember {
            listOf(
                LinenTabItem(
                    label = "展厅",
                    icon = LinenNavIcons.HomeOutline,
                    selectedIcon = LinenNavIcons.HomeFilled,
                ),
                LinenTabItem(
                    label = "组件",
                    icon = LinenNavIcons.GridOutline,
                    selectedIcon = LinenNavIcons.GridFilled,
                ),
                LinenTabItem(
                    label = "主题",
                    icon = LinenNavIcons.SettingsOutline,
                    selectedIcon = LinenNavIcons.SettingsFilled,
                    rotateDegreesOnSelect = 32f,
                ),
            )
        }

        val anchorRegistry = remember { MotionAnchorRegistry() }
        val silentScrollTargets = remember { MotionSilentScrollTargets(tabCount = 3) }
        val detailController = rememberContainerTransformController<GalleryCardItem>(
            anchorRegistry = anchorRegistry,
            silentScrollTargets = silentScrollTargets,
        )
        val sheetDepthState = rememberLinenSheetDepthState()
        val snowEnabled = settings.snowEnabled || settings.colorScheme == LinenColorScheme.CHRISTMAS
        val snowController = rememberChristmasSnowController(
            enabled = snowEnabled,
            horizontalPageProvider = { pagerState.currentPage + pagerState.currentPageOffsetFraction },
            calmTabIndex = 1,
        )
        val tabPagerSync = rememberLinenTabPagerSync(
            pagerState = pagerState,
            speedPreset = settings.motionSpeed,
            reducedMotion = reducedMotion,
        )
        val scrollInvalidation by remember {
            derivedStateOf {
                val activeScroll = scrollStates[pagerState.currentPage].value
                val pagerOffset = ((pagerState.currentPage + pagerState.currentPageOffsetFraction) * 1000f).toInt()
                activeScroll * 31 + pagerOffset
            }
        }

        CompositionLocalProvider(
            LocalMotionAnchorRegistry provides anchorRegistry,
            LocalChristmasSnowBackdropActive provides snowEnabled,
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Z=0 主空间层（带景深缩放与模糊 + 底部抽屉景深）
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .depthBackgroundTransition(
                            depthProgressProvider = { detailController.effectiveDepthProgress },
                            reducedMotion = reducedMotion,
                            isOccludedProvider = { detailController.isRestingOpaqueFullscreen },
                        )
                        .linenSheetDepth(sheetDepthState),
                ) {
                    LinenGlassScaffold(
                        scrollInvalidationProvider = { scrollInvalidation },
                        topBar = {
                            val page = pagerState.currentPage
                            LinenCollapsingTopBar(
                                title = tabTitles[page],
                                subtitle = tabSubtitles[page],
                                scrollState = scrollStates[page],
                                actions = {
                                    LinenTopBarIconButton(
                                        icon = if (colors.isDark) LinenLineIcons.Snowflake else LinenLineIcons.Palette,
                                        contentDescription = "切换浅深色",
                                        onClick = {
                                            val next = if (colors.isDark) LinenThemeMode.LIGHT else LinenThemeMode.DARK
                                            settings = settings.copy(themeMode = next)
                                            showToast("已切换为${if (next == LinenThemeMode.DARK) "深色" else "浅色"}模式", false)
                                        },
                                    )
                                },
                            )
                        },
                        bottomBar = {
                            LinenFloatingTabBar(
                                items = tabItems,
                                selectedIndex = pagerState.currentPage,
                                onSelect = { index -> tabPagerSync.onTabSelected(index) },
                                onSelectWithSource = { index, fromDrag ->
                                    tabPagerSync.onTabSelected(index, fromDragRelease = fromDrag)
                                },
                                onDragProgressChanged = { progress ->
                                    tabPagerSync.onBarDragProgress(progress)
                                },
                                onDragStateChanged = { dragging ->
                                    tabPagerSync.onBarDragStateChanged(dragging)
                                },
                                swipePositionProvider = { tabPagerSync.swipePosition() },
                                isSwipeActive = tabPagerSync.isSwipeActive,
                                onBarTopPositioned = { topPx ->
                                    anchorRegistry.updateBottomOccludingTopPx(topPx)
                                },
                            )
                        },
                        overlays = {
                            if (snowEnabled) {
                                ChristmasSnowField(
                                    controller = snowController,
                                    layer = ChristmasSnowLayer.FOREGROUND,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        },
                    ) { topBarHeight, bottomBarHeight ->
                        if (snowEnabled) {
                            ChristmasSnowField(
                                controller = snowController,
                                layer = ChristmasSnowLayer.BACKGROUND,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 1,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .linenTabPagerTransition(
                                        pagerState = pagerState,
                                        page = page,
                                        reducedMotion = reducedMotion,
                                    ),
                            ) {
                            when (page) {
                                0 -> ShowcaseTab(
                                    scrollState = scrollStates[0],
                                    topPadding = topBarHeight,
                                    bottomPadding = bottomBarHeight,
                                    settings = settings,
                                    onCardClick = { item, key ->
                                        detailController.open(
                                            payload = item,
                                            anchorKey = key,
                                            fallbackCornerDp = 22f,
                                            ownerTab = 0,
                                        )
                                    },
                                    onTriggerConfetti = { confettiTrigger += 1 },
                                    onShowToast = ::showToast,
                                )

                                1 -> ComponentsTab(
                                    scrollState = scrollStates[1],
                                    topPadding = topBarHeight,
                                    bottomPadding = bottomBarHeight,
                                    selectedDate = selectedDate,
                                    selectedHour = selectedHour,
                                    selectedMinute = selectedMinute,
                                    onOpenDatePicker = { showDatePicker = true },
                                    onOpenTimePicker = { showTimePicker = true },
                                    onOpenSheet = { showSheet = true },
                                    onOpenDialog = { showDialog = true },
                                    onShowToast = ::showToast,
                                )

                                2 -> ThemeTab(
                                    scrollState = scrollStates[2],
                                    topPadding = topBarHeight,
                                    bottomPadding = bottomBarHeight,
                                    settings = settings,
                                    onSettingsChange = { settings = it },
                                    onShowToast = ::showToast,
                                )
                            }
                            }
                        }
                    }
                }

                // Z=0.5 独立全屏压暗层
                DepthScrimOverlay(
                    depthProgressProvider = { detailController.effectiveDepthProgress },
                    isDark = colors.isDark,
                    reducedMotion = reducedMotion,
                    isOccludedProvider = { detailController.isRestingOpaqueFullscreen },
                )

                // Z=1 共享容器变形宿主
                ContainerTransformHost(
                    controller = detailController,
                    predictiveBackEnabled = true,
                    blockTouches = true,
                ) { item, dismiss ->
                    CardDetailScreen(
                        item = item,
                        onBack = dismiss,
                        onTriggerConfetti = { confettiTrigger += 1 },
                    )
                }

                // 顶层撒花反馈
                ConfettiBurstOverlay(
                    trigger = confettiTrigger,
                    modifier = Modifier.fillMaxSize(),
                )

                // 选择器与浮层
                LinenDatePickerDialog(
                    visible = showDatePicker,
                    title = "选择日期",
                    initialDate = selectedDate,
                    onDismiss = { showDatePicker = false },
                    onConfirm = { date ->
                        selectedDate = date
                        showDatePicker = false
                        showToast("已选日期：$date", false)
                    },
                )

                LinenWheelTimePickerDialog(
                    visible = showTimePicker,
                    title = "选择时间",
                    initialHour = selectedHour,
                    initialMinute = selectedMinute,
                    minuteStep = 5,
                    onDismiss = { showTimePicker = false },
                    onConfirm = { h, m ->
                        selectedHour = h
                        selectedMinute = m
                        showTimePicker = false
                        showToast("已选时间：%02d:%02d".format(h, m), false)
                    },
                )

                LinenModalBottomSheet(
                    visible = showSheet,
                    onDismissRequest = { showSheet = false },
                    depthState = sheetDepthState,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = "LinenModalBottomSheet",
                            style = LinenCobaltTypography.cardTitle,
                            color = colors.ink,
                        )
                        Text(
                            text = "弹出时驱动背景轻微景深缩放（linenSheetDepth），支持拖拽跟手与弹性回弹。",
                            style = LinenCobaltTypography.rowLabel,
                            color = colors.secondary,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        LinenPrimaryButton(
                            text = "我知道了",
                            onClick = { showSheet = false },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }

                LinenModalDialog(
                    visible = showDialog,
                    onDismissRequest = { showDialog = false },
                    title = "LinenModalDialog",
                    dismissButton = {
                        LinenSecondaryButton(
                            text = "取消",
                            onClick = { showDialog = false },
                        )
                    },
                    confirmButton = {
                        Row {
                            LinenPrimaryButton(
                                text = "确认",
                                onClick = {
                                    showDialog = false
                                    confettiTrigger += 1
                                    showToast("已确认并触发撒花", false)
                                },
                            )
                        }
                    },
                ) {
                    Text(
                        text = "统一连续圆角、景深背板与物理进退场动画的通用弹窗。",
                        style = LinenCobaltTypography.rowLabel,
                        color = colors.secondary,
                    )
                }

                // 全局最顶层 Toast 覆盖，避免被二级详情页/抽屉/弹窗遮挡
                LinenToastOverlay(
                    toast = toast,
                    onDismiss = { toast = null },
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
        }
    }
}
