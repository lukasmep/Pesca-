package com.aetherbot.pescalite

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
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
        @Volatile var isActive: Boolean = false
        @Volatile var latestBitmap: Bitmap? = null
        private const val CH_ID = "pesca_lite_capture"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_RESULT_DATA = "result_data"
    }

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var workerThread: HandlerThread? = null
    private var workerHandler: Handler? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startFg()
        val code = intent?.getIntExtra(EXTRA_RESULT_CODE, -1) ?: -1
        val data = intent?.getParcelableExtra<Intent>(EXTRA_RESULT_DATA)
        if (code != -1 && data != null) {
            setupProjection(code, data)
        }
        return START_NOT_STICKY
    }

    private fun startFg() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CH_ID, "Captura Rápida Pesca", NotificationManager.IMPORTANCE_LOW)
            )
            startForeground(1, Notification.Builder(this, CH_ID).setContentTitle("Pesca Lite: Captura Rápida ON").build())
        } else {
            @Suppress("DEPRECATION")
            startForeground(1, Notification.Builder(this).setContentTitle("Pesca Lite: Captura Rápida ON").build())
        }
    }

    private fun setupProjection(code: Int, data: Intent) {
        stopProjection()
        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(code, data) ?: return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val dm = DisplayMetrics()
        @Suppress("DEPRECATION")
        wm.defaultDisplay.getRealMetrics(dm)
        val w = dm.widthPixels.coerceAtLeast(320)
        val h = dm.heightPixels.coerceAtLeast(240)
        val dpi = dm.densityDpi

        workerThread = HandlerThread("PescaCapture").apply { start() }
        workerHandler = Handler(workerThread!!.looper)
        imageReader = ImageReader.newInstance(w, h, PixelFormat.RGBA_8888, 2)
        imageReader!!.setOnImageAvailableListener({ reader ->
            val img = reader.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                val plane = img.planes[0]
                val buf = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * w
                val bmp = Bitmap.createBitmap(w + rowPadding / pixelStride, h, Bitmap.Config.ARGB_8888)
                bmp.copyPixelsFromBuffer(buf)
                val cropped = Bitmap.createBitmap(bmp, 0, 0, w, h)
                bmp.recycle()
                val old = latestBitmap
                latestBitmap = cropped
                old?.recycle()
            } catch (_: Throwable) {
            } finally {
                img.close()
            }
        }, workerHandler)

        virtualDisplay = projection!!.createVirtualDisplay(
            "PescaLiteDisplay", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, workerHandler
        )
        isActive = true
    }

    private fun stopProjection() {
        isActive = false
        runCatching { virtualDisplay?.release() }; virtualDisplay = null
        runCatching { imageReader?.close() }; imageReader = null
        runCatching { projection?.stop() }; projection = null
        runCatching { workerThread?.quitSafely() }; workerThread = null
        workerHandler = null
        latestBitmap?.recycle(); latestBitmap = null
    }

    override fun onDestroy() {
        stopProjection()
        super.onDestroy()
    }
}
