package com.replay.engine

import android.accessibilityservice.AccessibilityService
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.view.Display
import androidx.annotation.RequiresApi
import com.replay.core.common.DispatcherProvider
import com.replay.domain.model.Bounds
import com.replay.domain.port.ScreenCapture
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume

/**
 * [ScreenCapture] over `AccessibilityService.takeScreenshot`.
 *
 * **The platform rate-limits this to one screenshot every 333 ms** and answers
 * `ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT` to anything faster. A QA engineer tapping through a
 * flow can easily beat that, so screenshots are best-effort by construction: the caller asks, and a
 * step whose request landed inside the window simply has none. That is why [ScreenCapture.capturePng]
 * returns null rather than throwing, and why nothing downstream treats a missing screenshot as an
 * error.
 *
 * The interval is enforced here as well as by the platform. Asking anyway costs a binder round trip
 * and a hardware-buffer allocation to be told no, and the recorder asks on every tap.
 */
@Singleton
class AccessibilityScreenCapture @Inject constructor(
    private val bridge: AccessibilityBridge,
    private val dispatchers: DispatcherProvider,
) : ScreenCapture {

    @Volatile
    private var lastCaptureAt = 0L

    override val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    override suspend fun capturePng(mask: Bounds?): ByteArray? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return null
        val service = bridge.service.value ?: return null

        val now = System.currentTimeMillis()
        if (now - lastCaptureAt < MIN_INTERVAL_MS) return null
        lastCaptureAt = now

        val bitmap = service.screenshotBitmap() ?: return null
        // Encoding is measurably the expensive half and has no business on the caller's thread.
        return withContext(dispatchers.default) {
            try {
                bitmap.masked(mask).toPng()
            } finally {
                bitmap.recycle()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun AccessibilityService.screenshotBitmap(): Bitmap? =
        suspendCancellableCoroutine { continuation ->
            val callback = object : AccessibilityService.TakeScreenshotCallback {
                override fun onSuccess(screenshot: AccessibilityService.ScreenshotResult) {
                    // The buffer is a graphics resource, not memory the GC will reclaim, and
                    // wrapping shares it rather than copying — so it is closed only after the copy.
                    val bitmap = runCatching {
                        screenshot.hardwareBuffer.use { buffer ->
                            Bitmap.wrapHardwareBuffer(buffer, screenshot.colorSpace)?.let { hardware ->
                                // A hardware bitmap can be neither drawn into nor read back, and
                                // both are needed: one to mask, one to encode.
                                hardware.copy(Bitmap.Config.ARGB_8888, true).also { hardware.recycle() }
                            }
                        }
                    }.getOrNull()
                    if (continuation.isActive) continuation.resume(bitmap)
                }

                /**
                 * Every failure is ordinary and none is worth an exception: a secure window
                 * (`ERROR_TAKE_SCREENSHOT_SECURE_WINDOW`), a request inside the platform's interval,
                 * a display that went away mid-request.
                 */
                override fun onFailure(errorCode: Int) {
                    if (continuation.isActive) continuation.resume(null)
                }
            }

            runCatching { takeScreenshot(Display.DEFAULT_DISPLAY, Executor { it.run() }, callback) }
                .onFailure { if (continuation.isActive) continuation.resume(null) }
        }

    /**
     * Blacks out a region before the image is encoded, so the secret is never in a file at all —
     * as opposed to being drawn over at display time, which puts it on disk and trusts every future
     * reader to redact it again.
     */
    private fun Bitmap.masked(mask: Bounds?): Bitmap {
        if (mask == null) return this
        Canvas(this).drawRect(
            Rect(mask.left, mask.top, mask.right, mask.bottom),
            Paint().apply { color = Color.BLACK },
        )
        return this
    }

    private fun Bitmap.toPng(): ByteArray? = ByteArrayOutputStream().use { out ->
        // PNG rather than JPEG: a screenshot is flat colour and text, which JPEG blurs and PNG
        // compresses better anyway. The quality argument is ignored for PNG.
        if (!compress(Bitmap.CompressFormat.PNG, 100, out)) return null
        out.toByteArray()
    }

    private companion object {
        /**
         * `AccessibilityService.ACCESSIBILITY_TAKE_SCREENSHOT_REQUEST_INTERVAL_TIMES_MS`, which is
         * `@hide`, so the value is repeated rather than referenced. A little margin on top: the
         * platform measures from its own clock, not ours.
         */
        const val MIN_INTERVAL_MS = 350L
    }
}
