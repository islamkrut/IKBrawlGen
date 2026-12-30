package com.ik.brawlgen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager

class ScreenCaptureService : Service() {

    companion object {
        @Volatile
        var pendingResultCode: Int = -1

        @Volatile
        var pendingData: Intent? = null

        @Volatile
        var latestFrame: Bitmap? = null

        @Volatile
        var isCapturing: Boolean = false

        @Volatile
        var lastError: String? = null
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null

    private var captureThread: HandlerThread? = null
    private var captureHandler: Handler? = null

    private var captureWidth = 0
    private var captureHeight = 0

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lastError = null
        startForegroundNotification()

        val resultCode = if (pendingResultCode != -1) {
            pendingResultCode
        } else {
            intent?.getIntExtra("RESULT_CODE", -1) ?: -1
        }

        val data: Intent? = pendingData ?: if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent?.getParcelableExtra("DATA", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("DATA")
        }

        if (resultCode == -1 || data == null) {
            lastError = "НЕТ ДАННЫХ РАЗРЕШЕНИЯ"
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            stopCapture()

            captureThread = HandlerThread("IKBrawlGenCaptureThread").apply { start() }
            captureHandler = Handler(captureThread!!.looper)

            val mpManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            val projection = mpManager.getMediaProjection(resultCode, data)
            if (projection == null) {
                lastError = "MP NULL"
                stopSelf()
                return START_NOT_STICKY
            }
            mediaProjection = projection

            // ОБЯЗАТЕЛЬНО регистрируем Callback до createVirtualDisplay (Android 14–16)
            projection.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    stopCapture()
                    stopSelf()
                }
            }, captureHandler)

            setupVirtualDisplay(projection)
        } catch (e: Exception) {
            lastError = "ERR: ${e.javaClass.simpleName}"
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun setupVirtualDisplay(projection: MediaProjection) {
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(metrics)

        // Уменьшаем в 2 раза для быстрого анализа цветов
        captureWidth = (metrics.widthPixels / 2).coerceAtLeast(320)
        captureHeight = (metrics.heightPixels / 2).coerceAtLeast(240)
        val density = metrics.densityDpi

        imageReader = ImageReader.newInstance(
            captureWidth,
            captureHeight,
            PixelFormat.RGBA_8888,
            2
        ).apply {
            setOnImageAvailableListener({ reader ->
                processNextImage(reader)
            }, captureHandler)
        }

        virtualDisplay = projection.createVirtualDisplay(
            "IKBrawlGenCapture",
            captureWidth,
            captureHeight,
            density,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface,
            null,
            captureHandler
        )

        isCapturing = true
    }

    private fun processNextImage(reader: ImageReader) {
        val image = try {
            reader.acquireLatestImage()
        } catch (e: Exception) {
            null
        } ?: return

        try {
            val planes = image.planes
            if (planes.isEmpty()) return

            val buffer = planes[0].buffer
            val pixelStride = planes[0].pixelStride
            val rowStride = planes[0].rowStride
            val rowPadding = rowStride - pixelStride * captureWidth
            val paddedWidth = captureWidth + rowPadding / pixelStride

            val tempBitmap = Bitmap.createBitmap(
                paddedWidth,
                captureHeight,
                Bitmap.Config.ARGB_8888
            )
            tempBitmap.copyPixelsFromBuffer(buffer)

            latestFrame = if (paddedWidth == captureWidth) {
                tempBitmap
            } else {
                Bitmap.createBitmap(tempBitmap, 0, 0, captureWidth, captureHeight).also {
                    tempBitmap.recycle()
                }
            }
            lastError = null
        } catch (e: Exception) {
            lastError = "FRAME ERR: ${e.javaClass.simpleName}"
        } finally {
            image.close()
        }
    }

    private fun startForegroundNotification() {
        val channelId = "ikbrawlgen_capture"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "IKBrawlGen Vision",
                NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
        }

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("IKBrawlGen активен")
                .setContentText("Захват экрана для анализа боя")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("IKBrawlGen активен")
                .setSmallIcon(android.R.drawable.ic_menu_view)
                .build()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                1,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(1, notification)
        }
    }

    private fun stopCapture() {
        isCapturing = false
        latestFrame = null

        try {
            virtualDisplay?.release()
        } catch (_: Exception) {}
        virtualDisplay = null

        try {
            imageReader?.close()
        } catch (_: Exception) {}
        imageReader = null

        try {
            mediaProjection?.stop()
        } catch (_: Exception) {}
        mediaProjection = null

        captureThread?.quitSafely()
        captureThread = null
        captureHandler = null
    }

    override fun onDestroy() {
        stopCapture()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
