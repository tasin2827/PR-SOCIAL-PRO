package com.example.automation

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PixelFormat
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.PixelCopy
import android.webkit.WebView
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.FileOutputStream
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume

object FamsUpMediaHelper {

    private const val TAG = "FamsUpMediaHelper"
    private const val PROOFS_DIR_NAME = "famsup_proofs"
    private const val JPEG_QUALITY = 82

    val pendingProofUploadUri = AtomicReference<Uri?>(null)

    @Volatile
    private var hostActivityRef: WeakReference<Activity>? = null

    @Volatile
    private var mediaProjection: MediaProjection? = null

    fun setHostActivity(activity: Activity?) {
        hostActivityRef = if (activity == null) null else WeakReference(activity)
    }

    fun getHostActivity(): Activity? {
        val act = hostActivityRef?.get() ?: return null
        return if (act.isFinishing || act.isDestroyed) null else act
    }

    fun hasMediaProjectionConsent(): Boolean = mediaProjection != null

    fun setMediaProjectionResult(context: Context, resultCode: Int, data: Intent?): Boolean {
        return try {
            if (resultCode != Activity.RESULT_OK || data == null) return false
            val mgr = context.getSystemService(Context.MEDIA_PROJECTION_SERVICE) as? MediaProjectionManager
                ?: return false
            val mp = mgr.getMediaProjection(resultCode, data) ?: return false
            mediaProjection?.let { old -> runCatching { old.stop() } }
            mediaProjection = mp
            true
        } catch (t: Throwable) {
            Log.w(TAG, "MediaProjection setup failed (safe fallback to PixelCopy): ${t.message}")
            false
        }
    }

    fun releaseMediaProjection() {
        runCatching { mediaProjection?.stop() }
        mediaProjection = null
    }

    fun proofsDir(context: Context): File {
        val dir = File(context.cacheDir, PROOFS_DIR_NAME)
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun sanitizeTaskId(taskId: String): String {
        val cleaned = taskId.replace(Regex("[^A-Za-z0-9_-]"), "_").take(36)
        return cleaned.ifBlank { System.currentTimeMillis().toString() }
    }

    fun proofFileForX(context: Context, taskId: String): File =
        File(proofsDir(context), "famsup_x_${sanitizeTaskId(taskId)}.jpg")

    fun proofFileForIg(context: Context, taskId: String): File =
        File(proofsDir(context), "famsup_ig_${sanitizeTaskId(taskId)}.jpg")

    fun proofFileForYtSub(context: Context, taskId: String): File =
        File(proofsDir(context), "famsup_yt_sub_${sanitizeTaskId(taskId)}.jpg")

    fun proofFileForYtLike(context: Context, taskId: String): File =
        File(proofsDir(context), "famsup_yt_like_${sanitizeTaskId(taskId)}.jpg")

    fun cleanupTaskProofs(context: Context, taskId: String) {
        val safeId = sanitizeTaskId(taskId)
        val dir = File(context.cacheDir, PROOFS_DIR_NAME)
        if (!dir.exists()) return
        dir.listFiles()?.forEach { file ->
            if (file.name.contains(safeId)) {
                runCatching { file.delete() }
            }
        }
    }

    fun cleanupStaleProofs(context: Context, maxAgeMs: Long = 30L * 60_000L) {
        val dir = File(context.cacheDir, PROOFS_DIR_NAME)
        if (!dir.exists()) return
        val cutoff = System.currentTimeMillis() - maxAgeMs
        dir.listFiles()?.forEach { file ->
            if (file.lastModified() < cutoff) {
                runCatching { file.delete() }
            }
        }
    }

    fun toFileProviderUri(context: Context, file: File): Uri? {
        return try {
            if (!file.exists() || file.length() <= 0L) return null
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
        } catch (t: Throwable) {
            Log.e(TAG, "FileProvider URI failed: ${t.message}", t)
            null
        }
    }

    suspend fun captureProofScreenshot(
        activity: Activity?,
        webView: WebView,
        outputFile: File
    ): File? {
        val resolvedActivity = activity ?: getHostActivity()
        return captureProofScreenshot(
            context = webView.context.applicationContext,
            activity = resolvedActivity,
            webView = webView,
            outputFile = outputFile
        )
    }

    suspend fun captureProofScreenshot(
        context: Context,
        activity: Activity?,
        webView: WebView,
        outputFile: File
    ): File? {
        outputFile.parentFile?.mkdirs()
        if (outputFile.exists()) {
            runCatching { outputFile.delete() }
        }

        val isWebViewOnScreen = withContext(Dispatchers.Main) {
            val act = activity ?: getHostActivity()
            val windowAttached = act != null && !act.isFinishing && !act.isDestroyed &&
                act.window?.decorView?.isAttachedToWindow == true &&
                act.window?.decorView?.hasWindowFocus() == true
            windowAttached &&
                webView.isAttachedToWindow &&
                webView.visibility == android.view.View.VISIBLE &&
                webView.alpha >= 0.9f &&
                webView.translationX == 0f &&
                webView.width > 100 &&
                webView.height > 100
        }

        var capturedBitmap: Bitmap? = null

        // 1. Primary (when MediaProjection granted AND WebView is actively shown on screen)
        val mp = mediaProjection
        if (isWebViewOnScreen && mp != null) {
            capturedBitmap = captureViaMediaProjection(context, mp)
        }

        // 2. Fallback A: PixelCopy on live Activity window (includes real Android status bar!) when WebView is visible
        if (capturedBitmap == null && isWebViewOnScreen && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val act = activity ?: getHostActivity()
            if (act != null) {
                capturedBitmap = captureWindowViaPixelCopy(act)
            }
        }

        // 3. Fallback B: Direct WebView Canvas capture (works offscreen / background / hidden tab without permission!)
        if (capturedBitmap == null) {
            capturedBitmap = captureWebViewCanvas(webView)
        }

        val bmp = capturedBitmap ?: return null
        return withContext(Dispatchers.IO) {
            try {
                FileOutputStream(outputFile).use { fos ->
                    bmp.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, fos)
                    fos.flush()
                }
                if (outputFile.exists() && outputFile.length() > 1024L) {
                    outputFile
                } else {
                    runCatching { outputFile.delete() }
                    null
                }
            } catch (t: Throwable) {
                Log.e(TAG, "Failed saving JPEG proof: ${t.message}", t)
                runCatching { outputFile.delete() }
                null
            } finally {
                runCatching {
                    if (!bmp.isRecycled) bmp.recycle()
                }
            }
        }
    }

    private suspend fun captureViaMediaProjection(
        context: Context,
        projection: MediaProjection
    ): Bitmap? = withTimeoutOrNull(2_500L) {
        withContext(Dispatchers.Main) {
            var virtualDisplay: VirtualDisplay? = null
            var imageReader: ImageReader? = null
            try {
                val metrics = context.resources.displayMetrics
                val width = metrics.widthPixels.coerceIn(540, 1440)
                val height = metrics.heightPixels.coerceIn(960, 3200)
                val density = metrics.densityDpi.coerceAtLeast(160)
                imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
                virtualDisplay = projection.createVirtualDisplay(
                    "FamsUpProofCapture",
                    width,
                    height,
                    density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.surface,
                    null,
                    Handler(Looper.getMainLooper())
                )
                suspendCancellableCoroutine { cont ->
                    val reader = imageReader
                    val handler = Handler(Looper.getMainLooper())
                    var handled = false
                    reader.setOnImageAvailableListener({ r ->
                        if (handled) return@setOnImageAvailableListener
                        val image = try {
                            r.acquireLatestImage()
                        } catch (_: Throwable) {
                            null
                        }
                        if (image == null) return@setOnImageAvailableListener
                        handled = true
                        val bmp = try {
                            val plane = image.planes[0]
                            val buffer = plane.buffer
                            val pixelStride = plane.pixelStride
                            val rowStride = plane.rowStride
                            val rowPadding = rowStride - pixelStride * width
                            val full = Bitmap.createBitmap(
                                width + rowPadding / pixelStride,
                                height,
                                Bitmap.Config.ARGB_8888
                            )
                            full.copyPixelsFromBuffer(buffer)
                            val cropped = Bitmap.createBitmap(full, 0, 0, width, height)
                            if (cropped !== full) full.recycle()
                            cropped
                        } catch (_: Throwable) {
                            null
                        } finally {
                            runCatching { image.close() }
                        }
                        if (cont.isActive) cont.resume(bmp)
                    }, handler)

                    handler.postDelayed({
                        if (!handled && cont.isActive) {
                            handled = true
                            cont.resume(null)
                        }
                    }, 1_800L)
                }
            } catch (t: Throwable) {
                Log.w(TAG, "MediaProjection frame capture error: ${t.message}")
                null
            } finally {
                runCatching { virtualDisplay?.release() }
                runCatching { imageReader?.close() }
            }
        }
    }

    private suspend fun captureWindowViaPixelCopy(activity: Activity): Bitmap? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        return withTimeoutOrNull(2_000L) {
            withContext(Dispatchers.Main) {
                val window = activity.window ?: return@withContext null
                val decor = window.decorView
                val w = decor.width
                val h = decor.height
                if (w <= 0 || h <= 0) return@withContext null
                val targetW = if (w > 1080) 1080 else w
                val scale = targetW.toFloat() / w.toFloat()
                val targetH = (h * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                suspendCancellableCoroutine { cont ->
                    try {
                        PixelCopy.request(
                            window,
                            Rect(0, 0, w, h),
                            bitmap,
                            { result ->
                                if (!cont.isActive) {
                                    runCatching { bitmap.recycle() }
                                    return@request
                                }
                                if (result == PixelCopy.SUCCESS) {
                                    cont.resume(bitmap)
                                } else {
                                    runCatching { bitmap.recycle() }
                                    cont.resume(null)
                                }
                            },
                            Handler(Looper.getMainLooper())
                        )
                    } catch (_: Throwable) {
                        runCatching { bitmap.recycle() }
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }
    }

    private suspend fun captureWebViewCanvas(webView: WebView): Bitmap? =
        withContext(Dispatchers.Main) {
            try {
                val rawW = webView.width.takeIf { it > 100 } ?: 1080
                val rawH = webView.height.takeIf { it > 100 } ?: 1920
                if (webView.width <= 0 || webView.height <= 0) {
                    webView.measure(
                        android.view.View.MeasureSpec.makeMeasureSpec(rawW, android.view.View.MeasureSpec.EXACTLY),
                        android.view.View.MeasureSpec.makeMeasureSpec(rawH, android.view.View.MeasureSpec.EXACTLY)
                    )
                    webView.layout(0, 0, rawW, rawH)
                }
                val scale = if (rawW > 1080) 1080f / rawW.toFloat() else 1f
                val outW = (rawW * scale).toInt().coerceAtLeast(1)
                val outH = (rawH * scale).toInt().coerceAtLeast(1)
                val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                canvas.drawColor(android.graphics.Color.WHITE)
                if (scale != 1f) {
                    canvas.scale(scale, scale)
                }
                webView.draw(canvas)
                bmp
            } catch (t: Throwable) {
                Log.w(TAG, "WebView canvas capture error: ${t.message}")
                null
            }
        }
}
