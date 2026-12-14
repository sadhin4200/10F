package com.sadhin.tenf

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * Tracks all 10 fingertips (both hands) and detects table taps.
 * A tap = fingertip quickly dips down and depth changes, then stops.
 * Runs only while the 10F keyboard is open.
 */
class CameraService : LifecycleService() {

    companion object {
        private const val CHANNEL_ID = "tenf"
        private const val NOTIFICATION_ID = 10
        private val FINGERTIPS = intArrayOf(4, 8, 12, 16, 20)
    }

    private val main = Handler(Looper.getMainLooper())
    private lateinit var cameraExecutor: ExecutorService
    private var handLandmarker: HandLandmarker? = null
    private var cameraProvider: ProcessCameraProvider? = null
    private var started = false
    @Volatile private var inferenceInFlight = false
    @Volatile private var inferenceStartedAt = 0L
    private var lastFrameAt = 0L

    // Per-finger tap tracking: key = handIndex * 10 + fingertip landmark
    private val lastY = mutableMapOf<Int, Float>()
    private val lastZ = mutableMapOf<Int, Float>()
    private val lastTapAt = mutableMapOf<Int, Long>()
    private val smoothX = mutableMapOf<Int, Float>()
    private val smoothY = mutableMapOf<Int, Float>()

    override fun onCreate() {
        super.onCreate()
        cameraExecutor = Executors.newSingleThreadExecutor()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        try { startForegroundWithNotification() } catch (_: Exception) {}
        if (!started) {
            started = true
            cameraExecutor.execute {
                try {
                    handLandmarker = createHandLandmarker()
                    main.post { startCamera() }
                } catch (_: Exception) {
                    main.post { stopSelf() }
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        try { cameraProvider?.unbindAll() } catch (_: Exception) {}
        try { handLandmarker?.close() } catch (_: Exception) {}
        handLandmarker = null
        cameraExecutor.shutdown()
        super.onDestroy()
    }

    private fun try { startForegroundWithNotification() } catch (_: Exception) {} {
        val manager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager?.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "10F", NotificationManager.IMPORTANCE_LOW))
        }
        val notification: Notification =
            if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("10F").setContentText("Table typing active")
                .setSmallIcon(android.R.drawable.ic_dialog_info).build()
            else Notification.Builder(this)
                .setContentTitle("10F").setContentText("Table typing active")
                .setSmallIcon(android.R.drawable.ic_dialog_info).build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_CAMERA)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun createHandLandmarker(): HandLandmarker =
        try { buildLandmarker(Delegate.GPU) } catch (_: Exception) { buildLandmarker(Delegate.CPU) }

    private fun buildLandmarker(delegate: Delegate): HandLandmarker {
        val base = BaseOptions.builder()
            .setModelAssetPath("hand_landmarker.task")
            .setDelegate(delegate)
            .build()
        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(base)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(2) // both hands = 10 fingers
            .setMinHandDetectionConfidence(0.5f)
            .setMinHandPresenceConfidence(0.5f)
            .setMinTrackingConfidence(0.5f)
            .setResultListener { result, _ -> onHandResult(result) }
            .setErrorListener { inferenceInFlight = false }
            .build()
        return HandLandmarker.createFromOptions(this, options)
    }

    @Suppress("DEPRECATION")
    private fun startCamera() {
        val future = ProcessCameraProvider.getInstance(this)
        future.addListener({
            try {
                val provider = future.get()
                cameraProvider = provider
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(640, 480))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .build()
                analysis.setAnalyzer(cameraExecutor) { proxy -> analyse(proxy) }
                provider.unbindAll()
                provider.bindToLifecycle(this, CameraSelector.DEFAULT_FRONT_CAMERA, analysis)
            } catch (_: Exception) {
                stopSelf()
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun analyse(proxy: ImageProxy) {
        try {
            val now = SystemClock.uptimeMillis()
            if (now - lastFrameAt < 8L) return // ~120 fps cap
            if (inferenceInFlight && now - inferenceStartedAt < 1000L) return
            val landmarker = handLandmarker ?: return
            lastFrameAt = now
            inferenceInFlight = true
            inferenceStartedAt = now
            val bitmap = toBitmap(proxy)
            if (bitmap == null) { inferenceInFlight = false; return }
            landmarker.detectAsync(BitmapImageBuilder(bitmap).build(), now)
        } catch (_: Exception) {
            inferenceInFlight = false
        } finally {
            proxy.close()
        }
    }

    private fun toBitmap(proxy: ImageProxy): Bitmap? {
        val plane = proxy.planes.firstOrNull() ?: return null
        val buffer = plane.buffer
        val pixelStride = plane.pixelStride
        val rowPadding = plane.rowStride - pixelStride * proxy.width
        val padded = Bitmap.createBitmap(
            proxy.width + rowPadding / pixelStride, proxy.height, Bitmap.Config.ARGB_8888)
        buffer.rewind()
        padded.copyPixelsFromBuffer(buffer)
        val cropped = if (rowPadding == 0) padded
            else Bitmap.createBitmap(padded, 0, 0, proxy.width, proxy.height)
        val rotation = proxy.imageInfo.rotationDegrees
        if (rotation == 0) return cropped
        val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
        val rotated = Bitmap.createBitmap(cropped, 0, 0, cropped.width, cropped.height, matrix, true)
        if (rotated !== cropped) cropped.recycle()
        if (cropped !== padded) padded.recycle()
        return rotated
    }

    private fun onHandResult(result: HandLandmarkerResult) {
        inferenceInFlight = false
        val hands = result.landmarks()
        if (hands.isEmpty()) {
            main.post { TenFKeyboardService.instance?.setHighlight(null) }
            return
        }
        val now = SystemClock.uptimeMillis()
        var bestHighlight: String? = null
        hands.forEachIndexed { handIndex, lm ->
            for (tipIndex in FINGERTIPS) {
                val tip = lm[tipIndex]
                val id = handIndex * 100 + tipIndex
                // Mirror X for the front camera; smooth to remove jitter.
                val rawX = 1f - tip.x()
                val rawY = tip.y()
                val sx = (smoothX[id] ?: rawX) + (rawX - (smoothX[id] ?: rawX)) * 0.55f
                val sy = (smoothY[id] ?: rawY) + (rawY - (smoothY[id] ?: rawY)) * 0.55f
                smoothX[id] = sx; smoothY[id] = sy

                val key = KeyLayout.keyAt(sx, sy)
                if (key != null && tipIndex == 8) bestHighlight = key

                val vy = rawY - (lastY[id] ?: rawY)
                val vz = tip.z() - (lastZ[id] ?: tip.z())
                val lastTap = lastTapAt[id] ?: 0L
                // Table tap: fingertip dips down fast (and/or depth drops).
                if (key != null && now - lastTap > 240L && (vy > 0.030f || vz > 0.035f)) {
                    lastTapAt[id] = now
                    main.post { TenFKeyboardService.instance?.onKey(key) }
                }
                lastY[id] = rawY
                lastZ[id] = tip.z()
            }
        }
        val highlight = bestHighlight
        main.post { TenFKeyboardService.instance?.setHighlight(highlight) }
    }
}
