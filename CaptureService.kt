
package com.tiexs.mahjongv5
import android.app.Activity
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.TextView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.atomic.AtomicBoolean

class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var reader: ImageReader? = null
    private var bubble: TextView? = null
    private var windowManager: WindowManager? = null
    private var lastBubbleMessage: String? = null
    @Volatile private var capturePaused = false

    private var imageThread: HandlerThread? = null
    private var imageHandler: Handler? = null

    private val processing = AtomicBoolean(false)

    private val recognizer by lazy {
        TextRecognition.getClient(
            TextRecognizerOptions.DEFAULT_OPTIONS
        )
    }

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                stopCapture()
                updateBubble("V5 • CAPTURE BERHENTI")
            }
        }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        if (intent?.getBooleanExtra("stop", false) == true) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.getBooleanExtra("overlay_only", false) == true) {
            showBubble()
            updateBubble("V5 • SIAP\nMenunggu izin layar")
            return START_NOT_STICKY
        }

        val code = intent?.getIntExtra("resultCode", 0) ?: 0

        @Suppress("DEPRECATION")
        val data = intent?.getParcelableExtra<Intent>("projectionData")

        if (code != Activity.RESULT_OK || data == null) {
            stopSelf()
            return START_NOT_STICKY
        }

        try {
            createNotification()

            val manager = getSystemService(
                Context.MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            projection = manager.getMediaProjection(code, data)

            projection?.registerCallback(
                projectionCallback,
                Handler(mainLooper)
            )

            beginCapture()

        } catch (e: Exception) {
            updateBubble("V5 • GAGAL: ${e.message}")
            stopCapture()
            stopSelf()
        }

        return START_NOT_STICKY
    }

    private fun createNotification() {
        val channel = "mahjong_v5_capture"

        if (Build.VERSION.SDK_INT >= 26) {
            val nm = getSystemService(
                NotificationManager::class.java
            )

            nm.createNotificationChannel(
                NotificationChannel(
                    channel,
                    "V5 Screen Reader",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
        }

        val notification = Notification.Builder(this, channel)
            .setContentTitle("Mahjong AI V5 aktif")
            .setContentText("Sedang membaca layar")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                5,
                notification,
                android.content.pm.ServiceInfo
                    .FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(5, notification)
        }
    }

    private fun showBubble() {
        if (!Settings.canDrawOverlays(this) || bubble != null) return

        windowManager = getSystemService(
            WINDOW_SERVICE
        ) as WindowManager

        bubble = TextView(this).apply {
            text = "V5 • SIAP"
            textSize = 12f
            setTextColor(0xffffffff.toInt())
            setPadding(18, 14, 18, 14)
            setBackgroundColor(0xdd17243a.toInt())
        }

        val type =
            if (Build.VERSION.SDK_INT >= 26)
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 12
            y = 150
        }

        // Drag the floating panel; a short tap toggles OCR pause/resume.
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        bubble?.setOnTouchListener { view, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = params.x
                    startY = params.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop) {
                        dragging = true
                    }
                    if (dragging) {
                        params.x = (startX - dx.toInt()).coerceAtLeast(0)
                        params.y = (startY + dy.toInt()).coerceAtLeast(0)
                        try {
                            windowManager?.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        capturePaused = !capturePaused
                        updateBubble(
                            if (capturePaused) "V5 • JEDA\nKetuk untuk lanjut" 
                            else "V5 • LANJUT\nSedang membaca layar"
                        )
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }

        try {
            windowManager?.addView(bubble, params)
        } catch (e: Exception) {
            bubble = null
        }
    }

    private fun updateBubble(message: String) {
        // Keep the panel in its original top-right position.
        // Ignore identical updates to prevent unnecessary redraw/flicker.
        if (message == lastBubbleMessage) return
        lastBubbleMessage = message

        bubble?.post {
            bubble?.let { view ->
                if (view.text.toString() != message) {
                    view.text = message
                }
            }
        }
    }

    private fun beginCapture() {
        showBubble()

        val metrics = resources.displayMetrics

        imageThread = HandlerThread("V5-OCR-Thread").apply {
            start()
        }

        imageHandler = Handler(imageThread!!.looper)

        reader = ImageReader.newInstance(
            metrics.widthPixels,
            metrics.heightPixels,
            PixelFormat.RGBA_8888,
            3
        )

        reader?.setOnImageAvailableListener(
            { source -> processLatestImage(source) },
            imageHandler
        )

        virtualDisplay = projection?.createVirtualDisplay(
            "MahjongV5Reader",
            metrics.widthPixels,
            metrics.heightPixels,
            metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            reader?.surface,
            null,
            imageHandler
        )

        updateBubble("V5 • MEMBACA LAYAR")
    }

    private fun processLatestImage(source: ImageReader) {
        // Always drain the ImageReader first. Otherwise frames can pile up
        // while ML Kit is still processing the previous frame.
        val image = try {
            source.acquireLatestImage()
        } catch (e: Exception) {
            updateBubble("V5 • CAPTURE ERROR: ${e.javaClass.simpleName}")
            return
        } ?: return

        if (capturePaused) {
            image.close()
            return
        }

        if (!processing.compareAndSet(false, true)) {
            image.close()
            return
        }

        var paddedBitmap: Bitmap? = null
        var bitmap: Bitmap? = null

        try {
            val plane = image.planes[0]
            val rowPadding = plane.rowStride - plane.pixelStride * image.width
            val bitmapWidth = image.width + rowPadding / plane.pixelStride

            paddedBitmap = Bitmap.createBitmap(
                bitmapWidth,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            paddedBitmap.copyPixelsFromBuffer(plane.buffer)

            bitmap = if (bitmapWidth == image.width) {
                paddedBitmap
            } else {
                Bitmap.createBitmap(
                    paddedBitmap,
                    0,
                    0,
                    image.width,
                    image.height
                )
            }

            val input = InputImage.fromBitmap(bitmap, 0)

            recognizer.process(input)
                .addOnSuccessListener { result ->
                    val text = result.text
                        .take(220)
                        .ifBlank { "Belum ada teks terbaca" }

                    updateBubble(
                        "V5 • MEMBACA\\n" +
                            text.replace("\\n", " ").take(120)
                    )
                }
                .addOnFailureListener { error ->
                    updateBubble("V5 • OCR ERROR: ${error.javaClass.simpleName}")
                }
                .addOnCompleteListener {
                    image.close()
                    bitmap?.let { if (it !== paddedBitmap && !it.isRecycled) it.recycle() }
                    paddedBitmap?.let { if (!it.isRecycled) it.recycle() }
                    processing.set(false)
                }

        } catch (e: Exception) {
            image.close()
            bitmap?.let { if (it !== paddedBitmap && !it.isRecycled) it.recycle() }
            paddedBitmap?.let { if (!it.isRecycled) it.recycle() }
            processing.set(false)
            updateBubble("V5 • ERROR: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    private fun stopCapture() {
        virtualDisplay?.release()
        virtualDisplay = null

        reader?.setOnImageAvailableListener(null, null)
        reader?.close()
        reader = null

        imageThread?.quitSafely()
        imageThread = null
        imageHandler = null

        projection?.unregisterCallback(projectionCallback)
        projection?.stop()
        projection = null

        processing.set(false)
    }

    override fun onDestroy() {
        stopCapture()

        bubble?.let {
            try {
                windowManager?.removeView(it)
            } catch (_: Exception) {
            }
        }

        bubble = null
        recognizer.close()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
