package linen.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.math.roundToInt

/**
 * 一次性截取当前窗口并生成降采样高斯近似模糊位图（仅用于长按菜单等瞬态浮层背景）。
 *
 * - 仅打开浮层前抓取一次，滚动/翻周/静止态全程零实时模糊；
 * - 抓图后缩至 [maxWidthPx] 宽再调用 [FastBitmapBlur] 离屏处理，返回可直接绘制的静态 [ImageBitmap]；
 * - 任何异常/权限/窗口未就绪情况均安全返回 null，由调用方回退纯压暗背景。
 */
internal suspend fun captureBlurredWindowBackdrop(
    anchorView: View,
    maxWidthPx: Int = 360,
    blurRadius: Int = 16,
    passes: Int = 3,
): ImageBitmap? = withTimeoutOrNull(800L) {
    captureBlurredWindowBackdropInternal(
        anchorView = anchorView,
        maxWidthPx = maxWidthPx,
        blurRadius = blurRadius,
        passes = passes,
    )
}

private val MainPixelCopyHandler by lazy(LazyThreadSafetyMode.PUBLICATION) {
    Handler(Looper.getMainLooper())
}

private suspend fun captureBlurredWindowBackdropInternal(
    anchorView: View,
    maxWidthPx: Int,
    blurRadius: Int,
    passes: Int,
): ImageBitmap? {
    val activity = anchorView.context.findActivity() ?: return null
    val window = activity.window ?: return null
    val decor = window.decorView
    val width = decor.width
    val height = decor.height
    if (width <= 0 || height <= 0) return null

    // Direct downsampled PixelCopy destination avoids allocating a ~18MB full-res bitmap on main thread.
    val safeMaxWidth = maxWidthPx.coerceAtLeast(32)
    val scale = (safeMaxWidth.toFloat() / width.toFloat()).coerceIn(0.05f, 1f)
    val targetWidth = (width * scale).roundToInt().coerceAtLeast(2)
    val targetHeight = (height * scale).roundToInt().coerceAtLeast(2)
    val dest = runCatching {
        Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)
    }.getOrNull() ?: return null

    val srcRect = android.graphics.Rect(0, 0, width, height)
    // AtomicBoolean guarantees exactly one owner recycles or consumes `dest` across main/callback threads.
    val ownershipTaken = AtomicBoolean(false)
    val copied = suspendCancellableCoroutine<Boolean> { continuation ->
        val listener = PixelCopy.OnPixelCopyFinishedListener { result ->
            if (!ownershipTaken.compareAndSet(false, true)) {
                return@OnPixelCopyFinishedListener
            }
            if (continuation.isActive) {
                continuation.resume(result == PixelCopy.SUCCESS)
            } else {
                runCatching { dest.recycle() }
            }
        }
        continuation.invokeOnCancellation {
            if (ownershipTaken.compareAndSet(false, true)) {
                runCatching { dest.recycle() }
            }
        }
        runCatching {
            PixelCopy.request(window, srcRect, dest, listener, MainPixelCopyHandler)
        }.onFailure {
            if (ownershipTaken.compareAndSet(false, true)) {
                if (continuation.isActive) {
                    continuation.resume(false)
                } else {
                    runCatching { dest.recycle() }
                }
            }
        }
    }
    if (!copied) {
        if (!dest.isRecycled) runCatching { dest.recycle() }
        return null
    }

    return blurBitmapToBackdrop(
        source = dest,
        maxWidthPx = safeMaxWidth,
        blurRadius = blurRadius,
        passes = passes,
        recycleSource = true,
    )
}

/**
 * 将 GraphicsLayer.toImageBitmap() 得到的未含底栏截帧送入同一套降采样 + FastBitmapBlur 管线。
 * 默认参数为上下文菜单专用：maxWidthPx = 400、blurRadius = 10、passes = 3。
 */
internal suspend fun blurCapturedFrameToBackdrop(
    source: ImageBitmap,
    maxWidthPx: Int = 400,
    blurRadius: Int = 10,
    passes: Int = 3,
): ImageBitmap? = withTimeoutOrNull(800L) {
    try {
        blurBitmapToBackdrop(
            source = source.asAndroidBitmap(),
            maxWidthPx = maxWidthPx,
            blurRadius = blurRadius,
            passes = passes,
            recycleSource = false,
        )
    } catch (_: Throwable) {
        null
    }
}

private suspend fun blurBitmapToBackdrop(
    source: Bitmap,
    maxWidthPx: Int,
    blurRadius: Int,
    passes: Int,
    recycleSource: Boolean,
): ImageBitmap? = withContext(Dispatchers.Default) {
    var scaled: Bitmap? = null
    var hardwareCopy: Bitmap? = null
    try {
        val readable = if (source.config == Bitmap.Config.HARDWARE) {
            source.copy(Bitmap.Config.ARGB_8888, false).also { hardwareCopy = it }
        } else {
            source
        } ?: return@withContext null
        val width = readable.width
        val height = readable.height
        if (width <= 0 || height <= 0) return@withContext null

        val scale = (maxWidthPx.toFloat() / width.toFloat()).coerceIn(0.05f, 1f)
        val targetW = (width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (height * scale).roundToInt().coerceAtLeast(1)
        val working = if (targetW == width && targetH == height) {
            readable
        } else {
            Bitmap.createScaledBitmap(readable, targetW, targetH, true).also { scaled = it }
        }
        val pixels = IntArray(targetW * targetH)
        working.getPixels(pixels, 0, targetW, 0, 0, targetW, targetH)
        if (!coroutineContext.isActive) return@withContext null
        val blurredPixels = FastBitmapBlur.blurArgbPixels(
            pixels = pixels,
            width = targetW,
            height = targetH,
            radius = blurRadius,
            passes = passes,
        )
        if (!coroutineContext.isActive) return@withContext null
        val output = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
        output.setPixels(blurredPixels, 0, targetW, 0, 0, targetW, targetH)
        if (!coroutineContext.isActive) {
            runCatching { output.recycle() }
            return@withContext null
        }
        output.asImageBitmap()
    } catch (_: Throwable) {
        null
    } finally {
        runCatching { scaled?.recycle() }
        runCatching { hardwareCopy?.recycle() }
        if (recycleSource) {
            runCatching { source.recycle() }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
