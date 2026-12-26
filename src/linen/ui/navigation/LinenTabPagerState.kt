package linen.ui.navigation

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import linen.ui.motion.MotionSpeedPreset
import linen.ui.theme.LinenMotion

/**
 * 一站式「悬浮底栏 ↔ HorizontalPager」双向无竞态同步控制器：
 * - 点击底栏：由 [TapSwitchDriveGate] 护航，底栏平滑跟随 Pager 耦合弹簧落位；
 * - 拖拽底栏：支持两种模式（[syncPagerDuringBarDrag]）：
 *   - `false`（推荐，防回跳）：拖拽中页面不动，松手后 Pager 做景深弹簧切页、底栏独立从松手位置回弹；
 *   - `true`（默认，兼容实时跟手预览）：经 [mapContinuousProgressToPager] 实时驱动 Pager。
 * - 手指划动 Pager：实时反馈连续进度给底栏，绝不被过期协程 `finally` 误清标志。
 */
@Stable
class LinenTabPagerSync internal constructor(
    val pagerState: PagerState,
    private val scope: CoroutineScope,
    private val speedProvider: () -> MotionSpeedPreset,
    private val reducedMotionProvider: () -> Boolean,
    private val syncPagerDuringBarDrag: Boolean = false,
) {
    private val driveGate = TapSwitchDriveGate()
    private var isDrivenState by mutableStateOf(false)
    private var isDragSettleInProgress by mutableStateOf(false)
    private var isDockDragging by mutableStateOf(false)
    private var activeJob: Job? = null

    private fun syncDrivenState() {
        isDrivenState = driveGate.isDriven
    }

    val isTapPagerDriven: Boolean
        get() = isDrivenState && !isDragSettleInProgress

    val isSwipeActive: Boolean
        get() = isTapPagerDriven ||
            (pagerState.isScrollInProgress && !isDockDragging && !isDragSettleInProgress)

    fun swipePosition(): Float =
        pagerState.currentPage + pagerState.currentPageOffsetFraction

    fun onTabSelected(targetIndex: Int, fromDragRelease: Boolean = false) {
        val clamped = targetIndex.coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0))
        val alreadySettled = clamped == pagerState.currentPage &&
            kotlin.math.abs(pagerState.currentPageOffsetFraction) < 0.001f &&
            !pagerState.isScrollInProgress &&
            !isDrivenState &&
            !isDragSettleInProgress &&
            !isDockDragging
        if (alreadySettled) {
            return
        }
        activeJob?.cancel()
        val token = if (fromDragRelease && !syncPagerDuringBarDrag) {
            isDragSettleInProgress = true
            driveGate.beginPagerSyncedSettlement()
        } else if (fromDragRelease) {
            isDragSettleInProgress = false
            driveGate.beginPagerSyncedSettlement()
        } else {
            isDragSettleInProgress = false
            driveGate.beginTapDriven()
        }
        syncDrivenState()
        activeJob = scope.launch {
            try {
                if (reducedMotionProvider()) {
                    pagerState.scrollToPage(clamped)
                } else {
                    pagerState.animateScrollToPage(
                        page = clamped,
                        animationSpec = LinenMotion.spatialSpring(
                            token = LinenMotion.Spatial.PagerSnap,
                            preset = speedProvider(),
                        ),
                    )
                }
            } catch (_: CancellationException) {
                // Preempted by a newer tab tap or user swipe; do not clear newer token.
            } finally {
                if (driveGate.isCurrent(token)) {
                    driveGate.release(token)
                    isDragSettleInProgress = false
                    syncDrivenState()
                }
            }
        }
    }

    fun onBarDragProgress(progress: Float) {
        if (!syncPagerDuringBarDrag) return
        val (targetPage, offsetFraction) = mapContinuousProgressToPager(
            progress = progress,
            pageCount = pagerState.pageCount,
        )
        activeJob?.cancel()
        isDragSettleInProgress = false
        driveGate.invalidateForInterception()
        syncDrivenState()
        activeJob = scope.launch {
            runCatching { pagerState.requestScrollToPage(targetPage, offsetFraction) }
        }
    }

    fun onBarDragStateChanged(isDragging: Boolean) {
        isDockDragging = isDragging
        if (isDragging) {
            activeJob?.cancel()
            isDragSettleInProgress = false
            driveGate.invalidateForInterception()
            syncDrivenState()
        }
    }
}

@Composable
fun rememberLinenTabPagerSync(
    pagerState: PagerState,
    speedPreset: MotionSpeedPreset = linen.ui.motion.rememberEffectiveMotionSpeed(),
    reducedMotion: Boolean = linen.ui.theme.rememberReducedMotion(),
    syncPagerDuringBarDrag: Boolean = false,
): LinenTabPagerSync {
    val scope = rememberCoroutineScope()
    val latestSpeed = androidx.compose.runtime.rememberUpdatedState(speedPreset)
    val latestReduced = androidx.compose.runtime.rememberUpdatedState(reducedMotion)
    return remember(pagerState, scope, syncPagerDuringBarDrag) {
        LinenTabPagerSync(
            pagerState = pagerState,
            scope = scope,
            speedProvider = { latestSpeed.value },
            reducedMotionProvider = { latestReduced.value },
            syncPagerDuringBarDrag = syncPagerDuringBarDrag,
        )
    }
}
