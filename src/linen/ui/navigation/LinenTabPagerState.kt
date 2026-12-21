package linen.ui.navigation

import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import linen.ui.motion.MotionSpeedPreset
import linen.ui.theme.LinenMotion

/**
 * 一站式「悬浮底栏 ↔ HorizontalPager」双向无竞态同步控制器：
 * - 点击底栏：由 [TapSwitchDriveGate] 护航，底栏平滑跟随 Pager 耦合弹簧落位；
 * - 拖拽底栏：经 [mapContinuousProgressToPager] 实时驱动 Pager 跟手预览；
 * - 手指划动 Pager：实时反馈连续进度给底栏，绝不被过期协程 `finally` 误清标志。
 */
@Stable
class LinenTabPagerSync internal constructor(
    val pagerState: PagerState,
    private val scope: CoroutineScope,
    private val speedProvider: () -> MotionSpeedPreset,
    private val reducedMotionProvider: () -> Boolean,
) {
    private val driveGate = TapSwitchDriveGate()
    private var activeJob: Job? = null

    val isTapPagerDriven: Boolean
        get() = driveGate.isDriven

    val isSwipeActive: Boolean
        get() = pagerState.isScrollInProgress && !driveGate.isDriven

    fun swipePosition(): Float =
        pagerState.currentPage + pagerState.currentPageOffsetFraction

    fun onTabSelected(targetIndex: Int, fromDragRelease: Boolean = false) {
        val clamped = targetIndex.coerceIn(0, (pagerState.pageCount - 1).coerceAtLeast(0))
        if (clamped == pagerState.currentPage && kotlin.math.abs(pagerState.currentPageOffsetFraction) < 0.001f) {
            return
        }
        activeJob?.cancel()
        val token = if (fromDragRelease) {
            driveGate.beginPagerSyncedSettlement()
        } else {
            driveGate.beginTapDriven()
        }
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
                driveGate.release(token)
            }
        }
    }

    fun onBarDragProgress(progress: Float) {
        val (targetPage, offsetFraction) = mapContinuousProgressToPager(
            progress = progress,
            pageCount = pagerState.pageCount,
        )
        activeJob?.cancel()
        driveGate.invalidateForInterception()
        activeJob = scope.launch {
            runCatching { pagerState.requestScrollToPage(targetPage, offsetFraction) }
        }
    }

    fun onBarDragStateChanged(isDragging: Boolean) {
        if (isDragging) {
            activeJob?.cancel()
            driveGate.invalidateForInterception()
        }
    }
}

@Composable
fun rememberLinenTabPagerSync(
    pagerState: PagerState,
    speedPreset: MotionSpeedPreset = linen.ui.motion.rememberEffectiveMotionSpeed(),
    reducedMotion: Boolean = linen.ui.theme.rememberReducedMotion(),
): LinenTabPagerSync {
    val scope = rememberCoroutineScope()
    val latestSpeed = androidx.compose.runtime.rememberUpdatedState(speedPreset)
    val latestReduced = androidx.compose.runtime.rememberUpdatedState(reducedMotion)
    return remember(pagerState, scope) {
        LinenTabPagerSync(
            pagerState = pagerState,
            scope = scope,
            speedProvider = { latestSpeed.value },
            reducedMotionProvider = { latestReduced.value },
        )
    }
}
