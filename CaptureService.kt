
package com.tiexs.mahjongv5
import android.app.Activity
import android.app.*
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.animation.ObjectAnimator
import android.animation.AnimatorSet
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.View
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
    private var infoBubble: TextView? = null
    private var historyBubble: TextView? = null
    private var windowManager: WindowManager? = null
    private val ocrHistory = ArrayDeque<String>()
    private var lastBubbleMessage: String? = null
    @Volatile private var capturePaused = false
    @Volatile private var latestRecognizedText: String = ""
    private var orbPulse: AnimatorSet? = null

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
                updateBubble("BERHENTI")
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

        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

        val size = (64 * resources.displayMetrics.density).toInt()
        bubble = TextView(this).apply {
            text = "✦"
            textSize = 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "TIEXS V5 siap"
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(25, 75, 115), Color.rgb(12, 27, 52))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.rgb(80, 210, 245))
            }
            elevation = 12f
        }

        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE

        val params = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_SECURE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 12
            y = 150
        }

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
                    if (kotlin.math.abs(dx) > touchSlop || kotlin.math.abs(dy) > touchSlop) dragging = true
                    if (dragging) {
                        params.x = (startX - dx.toInt()).coerceAtLeast(0)
                        params.y = (startY + dy.toInt()).coerceAtLeast(0)
                        try { windowManager?.updateViewLayout(view, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        capturePaused = !capturePaused
                        updateBubble(if (capturePaused) "JEDA" else "AKTIF")
                    }
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }

        try {
            windowManager?.addView(bubble, params)
            startOrbPulse()
            showInfoBubbles()
        } catch (_: Exception) {
            bubble = null
        }
    }

    private fun showInfoBubbles() {
        if (!Settings.canDrawOverlays(this)) return
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        if (infoBubble == null) {
            infoBubble = createPanel(
                "TIEX'S • INFO GAME\\nMenunggu hasil pembacaan layar…",
                Color.rgb(25, 45, 80)
            )
            addDraggablePanel(infoBubble!!, 250, 150)
        }
        if (historyBubble == null) {
            historyBubble = createPanel(
                "TIEX'S • RIWAYAT\\nBelum ada catatan OCR.",
                Color.rgb(65, 45, 90)
            )
            addDraggablePanel(historyBubble!!, 390, 150)
        }
    }

    private fun createPanel(message: String, color: Int): TextView =
        TextView(this).apply {
            text = message
            textSize = 12f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(14, 10, 14, 10)
            background = GradientDrawable().apply {
                setColor(color)
                cornerRadius = 14f * resources.displayMetrics.density
                setStroke((1 * resources.displayMetrics.density).toInt(), Color.rgb(90, 190, 235))
            }
            elevation = 10f
        }

    private fun addDraggablePanel(view: TextView, top: Int, right: Int) {
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            (220 * resources.displayMetrics.density).toInt(),
            WindowManager.LayoutParams.WRAP_CONTENT,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (right * resources.displayMetrics.density).toInt()
            y = (top * resources.displayMetrics.density).toInt()
        }
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var moved = false
        val slop = ViewConfiguration.get(this).scaledTouchSlop
        view.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (kotlin.math.abs(dx) > slop || kotlin.math.abs(dy) > slop) moved = true
                    if (moved) {
                        params.x = (startX - dx.toInt()).coerceAtLeast(0)
                        params.y = (startY + dy.toInt()).coerceAtLeast(0)
                        try { windowManager?.updateViewLayout(v, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!moved) v.visibility = if (v.visibility == View.VISIBLE) View.GONE else View.VISIBLE
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
        try { windowManager?.addView(view, params) } catch (_: Exception) {}
    }

    private fun updateInfoBubbles(text: String) {
        val cleaned = text.replace(Regex("\\s+"), " ").trim()
        val preview = if (cleaned.isBlank()) "Belum ada teks terbaca." else cleaned.take(220)
        infoBubble?.post {
            infoBubble?.text = "TIEX'S • INFO GAME\\nStatus: PEMBACAAN AKTIF\\n$preview"
        }
        historyBubble?.post {
            historyBubble?.text = "TIEX'S • RIWAYAT OCR\\n" +
                if (ocrHistory.isEmpty()) "Belum ada catatan." else ocrHistory.joinToString("\\n") { "• $it" }
        }
    }

    private fun startOrbPulse() {
        orbPulse?.cancel()
        val view = bubble ?: return
        val scaleX = ObjectAnimator.ofFloat(view, View.SCALE_X, 1f, 1.09f, 1f).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        val scaleY = ObjectAnimator.ofFloat(view, View.SCALE_Y, 1f, 1.09f, 1f).apply {
            duration = 1500
            repeatCount = ObjectAnimator.INFINITE
            interpolator = AccelerateDecelerateInterpolator()
        }
        orbPulse = AnimatorSet().apply {
            playTogether(scaleX, scaleY)
            start()
        }
    }

    private fun updateBubble(message: String) {
        val view = bubble ?: return
        view.post {
            view.contentDescription = "TIEXS V5: $message"
            val paused = message.contains("JEDA") || capturePaused
            val colors = if (paused)
                intArrayOf(Color.rgb(75, 82, 95), Color.rgb(35, 40, 50))
            else
                intArrayOf(Color.rgb(25, 110, 135), Color.rgb(12, 27, 52))
            view.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                shape = GradientDrawable.OVAL
                setStroke((2 * resources.displayMetrics.density).toInt(),
                    if (paused) Color.LTGRAY else Color.rgb(80, 220, 245))
            }
            if (paused) {
                orbPulse?.pause()
                view.scaleX = 1f
                view.scaleY = 1f
            } else {
                if (orbPulse?.isStarted != true) startOrbPulse() else orbPulse?.resume()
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

        updateBubble("AKTIF")
    }

    private fun processLatestImage(source: ImageReader) {
        // Always drain the ImageReader first. Otherwise frames can pile up
        // while ML Kit is still processing the previous frame.
        val image = try {
            source.acquireLatestImage()
        } catch (e: Exception) {
            updateBubble("ERROR")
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
                    // Keep OCR output internal; never print recognized text on the floating orb.
                    latestRecognizedText = result.text.take(1000)
                    val line = result.text.replace(Regex("\\s+"), " ").trim().take(90)
                    if (line.isNotBlank() && (ocrHistory.isEmpty() || ocrHistory.last() != line)) {
                        ocrHistory.addLast(line)
                        while (ocrHistory.size > 5) ocrHistory.removeFirst()
                    }
                    updateInfoBubbles(latestRecognizedText)
                }
                .addOnFailureListener { error ->
                    updateBubble("ERROR")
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
            updateBubble("ERROR")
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
        listOfNotNull(infoBubble, historyBubble).forEach {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        infoBubble = null
        historyBubble = null
        orbPulse?.cancel()
        orbPulse = null
        recognizer.close()

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
