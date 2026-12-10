
package com.tiexs.mahjongv5
import android.app.Activity
import android.app.AlertDialog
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
import android.os.SystemClock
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
    private var patternBubble: TextView? = null
    private var speedBubble: TextView? = null
    private var windowManager: WindowManager? = null
    private var selectedSpeed = "NORMAL"
    @Volatile private var capturePaused = false
    @Volatile private var latestRecognizedText: String = ""
    @Volatile private var latestLearningFrame: Bitmap? = null
    // Combined count for both approved Scatter designs; populated by the visual detector.
    @Volatile private var scatterCount: Int = 0
    private val scatterCaptureChip = ScatterCaptureChip()
    @Volatile private var visualProfile = GameVisualProfile.MAHJONG
    @Volatile private var lastScatterCandidate = -1
    @Volatile private var sameScatterCandidateFrames = 0
    private var orbPulse: AnimatorSet? = null
    private val resetEntryIndicator = Runnable {
        patternBubble?.apply {
            text = "✧"
            textSize = 27f
            setTextColor(Color.WHITE)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(35, 65, 115), Color.rgb(12, 27, 52))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((2 * resources.displayMetrics.density).toInt(), Color.rgb(80, 210, 245))
            }
            contentDescription = "TIEX'S SARAN POLA"
        }
    }

    private var imageThread: HandlerThread? = null
    private var imageHandler: Handler? = null

    private val processing = AtomicBoolean(false)
    private val ocrProcessing = AtomicBoolean(false)
    @Volatile private var lastOcrStartedAtMs: Long = 0L
    private val ocrIntervalMs = 1500L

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

        if (intent?.getBooleanExtra("ask_learning", false) == true) {
            visualProfile = GameVisualProfile.fromId(
                intent.getStringExtra("visualProfileId") ?: visualProfile.id
            )
            showLearningQuestion()
            return START_NOT_STICKY
        }

        if (intent?.getBooleanExtra("overlay_only", false) == true) {
            showBubble()
            updateBubble("V5 • SIAP\nMenunggu izin layar")
            return START_NOT_STICKY
        }

        // Use the explicit profile selected in the app; OCR banner text never switches games.
        visualProfile = GameVisualProfile.fromId(
            intent?.getStringExtra("visualProfileId") ?: visualProfile.id
        )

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

        bubble = createRoundBubble("⏻", "ON / OFF", Color.rgb(25, 75, 115))
        patternBubble = createRoundBubble("✧", "SARAN POLA", Color.rgb(35, 65, 115))
        speedBubble = createRoundBubble("速", "ATUR SPEED", Color.rgb(95, 65, 25))

        addDraggableBubble(bubble!!, 150) {
            capturePaused = !capturePaused
            updateBubble(if (capturePaused) "JEDA" else "AKTIF")
        }
        addDraggableBubble(patternBubble!!, 230) {
            showLearningQuestion()
        }
        addDraggableBubble(speedBubble!!, 310) {
            val options = arrayOf("SLOW", "NORMAL", "TURBO")
            AlertDialog.Builder(this)
                .setTitle("TIEX'S • ATUR SPEED")
                .setSingleChoiceItems(options, options.indexOf(selectedSpeed)) { dialog, which ->
                    selectedSpeed = options[which]
                    dialog.dismiss()
                    android.widget.Toast.makeText(
                        this,
                        "Mode $selectedSpeed dipilih. Ini belum mengubah speed internal game.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                }
                .setNegativeButton("BATAL", null)
                .show()
        }
        startOrbPulse()
    }

    private fun showLearningQuestion() {
        val frame = latestLearningFrame?.let {
            try { it.copy(Bitmap.Config.ARGB_8888, false) } catch (_: Exception) { null }
        }
        if (frame == null) {
            AlertDialog.Builder(this)
                .setTitle("TIEX'S • BELAJAR")
                .setMessage("TIEX'S belum menyimpan contoh gambar layar. Mulai pembacaan layar dan tunggu area game terdeteksi.")
                .setPositiveButton("MENGERTI", null)
                .show()
            return
        }
        val choices = if (visualProfile.id == GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id) {
            arrayOf("Scatter putri kecil di dalam reel", "Putri besar di banner (abaikan)", "Simbol biasa, bukan Scatter", "Belum yakin")
        } else {
            arrayOf("Scatter emas", "Scatter hitam", "Simbol biasa, bukan Scatter", "Belum yakin")
        }
        AlertDialog.Builder(this)
            .setTitle("TIEX'S BERTANYA • AJARI AKU")
            .setMessage("Apa yang terlihat pada contoh gambar terakhir? Pilihan Mama akan direkam bersama gambar dan waktu.")
            .setItems(choices) { _, which ->
                val answer = choices[which]
                try {
                    ActiveLearningStore.record(this, visualProfile.id, answer, frame)
                    android.widget.Toast.makeText(this, "Jawaban dan contoh gambar berhasil direkam TIEX'S.", android.widget.Toast.LENGTH_LONG).show()
                } catch (_: Exception) {
                    android.widget.Toast.makeText(this, "Belum berhasil menyimpan jawaban. Coba lagi.", android.widget.Toast.LENGTH_LONG).show()
                } finally {
                    if (!frame.isRecycled) frame.recycle()
                }
            }
            .setOnCancelListener { if (!frame.isRecycled) frame.recycle() }
            .setNegativeButton("BATAL") { _, _ -> if (!frame.isRecycled) frame.recycle() }
            .show()
    }

    private fun rememberLearningFrame(source: Bitmap) {
        try {
            val targetWidth = 480
            val scale = minOf(1f, targetWidth.toFloat() / source.width.toFloat())
            val sample = Bitmap.createScaledBitmap(
                source,
                (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1),
                true
            )
            val previous = latestLearningFrame
            latestLearningFrame = sample
            if (previous != null && !previous.isRecycled) previous.recycle()
        } catch (_: Exception) {
            // Learning sample is optional; never interrupt visual detection.
        }
    }

    private fun createRoundBubble(symbol: String, description: String, color: Int): TextView {
        val density = resources.displayMetrics.density
        return TextView(this).apply {
            text = symbol
            textSize = if (symbol == "速") 23f else 27f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            contentDescription = "TIEX'S $description"
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(color, Color.rgb(12, 27, 52))
            ).apply {
                shape = GradientDrawable.OVAL
                setStroke((2 * density).toInt(), Color.rgb(80, 210, 245))
            }
            elevation = 12f
        }
    }

    private fun addDraggableBubble(view: TextView, topDp: Int, onTap: () -> Unit) {
        val density = resources.displayMetrics.density
        val size = (64 * density).toInt()
        val type = if (Build.VERSION.SDK_INT >= 26)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else WindowManager.LayoutParams.TYPE_PHONE
        val params = WindowManager.LayoutParams(
            size, size, type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = (12 * density).toInt()
            y = (topDp * density).toInt()
        }

        var downRawX = 0f
        var downRawY = 0f
        var startX = 0
        var startY = 0
        var dragging = false
        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop

        view.setOnTouchListener { v, event ->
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
                        try { windowManager?.updateViewLayout(v, params) } catch (_: Exception) {}
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) onTap()
                    true
                }
                MotionEvent.ACTION_CANCEL -> true
                else -> true
            }
        }
        try {
            windowManager?.addView(view, params)
        } catch (_: Exception) {
            if (view === bubble) bubble = null
            if (view === patternBubble) patternBubble = null
            if (view === speedBubble) speedBubble = null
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

    /**
     * Rising counts require two matching reads to avoid a false alert.
     * Falling below three clears the yellow alert immediately: the alert represents
     * the currently visible Scatter count, not a historical peak.
     */
    private fun acceptScatterObservation(count: Int) {
        val safeCount = count.coerceIn(0, 25)
        if (safeCount < 3 && scatterCount >= 3) {
            lastScatterCandidate = safeCount
            sameScatterCandidateFrames = 1
            scatterCount = safeCount
            ObservationHistory.record(this, safeCount)
            updateBubble("AKTIF")
            return
        }
        if (safeCount == lastScatterCandidate) {
            sameScatterCandidateFrames++
        } else {
            lastScatterCandidate = safeCount
            sameScatterCandidateFrames = 1
        }
        // High-alert state needs stronger temporal confirmation than ordinary counts.
        // A transient heuristic false positive must never turn the primary orb yellow.
        val requiredFrames = if (safeCount >= 3) 4 else 2
        if (sameScatterCandidateFrames >= requiredFrames && scatterCount != safeCount) {
            scatterCount = safeCount
            ObservationHistory.record(this, safeCount)
            updateBubble("AKTIF")
        }
    }

    private fun updateBubble(message: String) {
        val view = bubble ?: return
        view.post {
            view.contentDescription = "TIEXS V5: $message"
            val paused = message.contains("JEDA") || capturePaused
            val scatterAlert = !paused && scatterCount >= 3
            view.contentDescription = "TIEXS V5: $message • Scatter terdeteksi $scatterCount"
            val colors = when {
                paused -> intArrayOf(Color.rgb(75, 82, 95), Color.rgb(35, 40, 50))
                scatterAlert -> intArrayOf(Color.rgb(255, 245, 0), Color.rgb(210, 160, 0))
                else -> intArrayOf(Color.rgb(25, 75, 115), Color.rgb(12, 27, 52))
            }
            view.background = GradientDrawable(GradientDrawable.Orientation.TL_BR, colors).apply {
                shape = GradientDrawable.OVAL
                setStroke((2 * resources.displayMetrics.density).toInt(),
                    when { paused -> Color.LTGRAY; scatterAlert -> Color.rgb(255, 255, 90); else -> Color.rgb(80, 220, 245) })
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
        // Keep only the newest frame. Visual detection must never wait for OCR.
        val image = try {
            source.acquireLatestImage()
        } catch (_: Exception) {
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

        var bitmap: Bitmap? = null
        var ocrClaimed = false

        try {
            val plane = image.planes[0]
            val rowPadding = plane.rowStride - plane.pixelStride * image.width
            val bitmapWidth = image.width + rowPadding / plane.pixelStride

            val paddedBitmap = Bitmap.createBitmap(
                bitmapWidth,
                image.height,
                Bitmap.Config.ARGB_8888
            )
            try {
                paddedBitmap.copyPixelsFromBuffer(plane.buffer)
                bitmap = if (bitmapWidth == image.width) {
                    paddedBitmap
                } else {
                    Bitmap.createBitmap(paddedBitmap, 0, 0, image.width, image.height).also {
                        paddedBitmap.recycle()
                    }
                }
            } catch (error: Exception) {
                if (!paddedBitmap.isRecycled) paddedBitmap.recycle()
                throw error
            }

            // The detector works on every accepted latest frame.
            scatterCaptureChip.process(bitmap!!, visualProfile)?.let { chipResult ->
                rememberLearningFrame(bitmap!!)
                val observation = chipResult.detection
                acceptScatterObservation(observation.count)
                if (chipResult.motion.enteredTracks.isNotEmpty()) {
                    // Entry is an observed visual event, not a prediction.
                    patternBubble?.post {
                        patternBubble?.apply {
                            text = "＋"
                            textSize = 36f
                            setTextColor(Color.BLACK)
                            background = GradientDrawable(
                                GradientDrawable.Orientation.TL_BR,
                                intArrayOf(Color.rgb(255, 245, 0), Color.rgb(255, 170, 0))
                            ).apply {
                                shape = GradientDrawable.OVAL
                                setStroke((3 * resources.displayMetrics.density).toInt(), Color.WHITE)
                            }
                            contentDescription =
                                "TIEX'S: Scatter baru mulai terdeteksi di area reel"
                            removeCallbacks(resetEntryIndicator)
                            postDelayed(resetEntryIndicator, 1800L)
                        }
                    }
                }
            } ?: run {
                // Unknown/non-game screen is not a valid zero-Scatter observation.
                scatterCaptureChip.reset()
                lastScatterCandidate = -1
                sameScatterCandidateFrames = 0
                if (scatterCount != 0) {
                    scatterCount = 0
                    ObservationHistory.record(this, 0)
                    updateBubble("LAYAR TIDAK TERDETEKSI")
                }
                patternBubble?.post {
                    patternBubble?.text = "✧"
                    patternBubble?.contentDescription = "TIEX'S: menunggu area reel terdeteksi"
                }
            }

            // OCR is secondary: throttle it and never hold the frame-processing gate.
            val now = SystemClock.elapsedRealtime()
            if (now - lastOcrStartedAtMs >= ocrIntervalMs &&
                ocrProcessing.compareAndSet(false, true)
            ) {
                ocrClaimed = true
                lastOcrStartedAtMs = now
                val bitmapForOcr = bitmap!!
                bitmap = null // OCR callback now owns this immutable local reference.
                try {
                    val imageForOcr = InputImage.fromBitmap(bitmapForOcr, 0)
                    recognizer.process(imageForOcr)
                        .addOnSuccessListener { result ->
                            latestRecognizedText = result.text.take(1000)
                            // OCR is informational only; selected game profile remains unchanged.
                        }
                        .addOnFailureListener {
                            // OCR failure must not interrupt visual detection.
                        }
                        .addOnCompleteListener {
                            if (!bitmapForOcr.isRecycled) bitmapForOcr.recycle()
                            ocrProcessing.set(false)
                        }
                    ocrClaimed = false // Completion listener owns the OCR gate.
                } catch (error: Exception) {
                    if (!bitmapForOcr.isRecycled) bitmapForOcr.recycle()
                    ocrProcessing.set(false)
                    throw error
                }
            }
        } catch (_: Exception) {
            updateBubble("ERROR")
        } finally {
            try { image.close() } catch (_: Exception) {}
            bitmap?.let { if (!it.isRecycled) it.recycle() }
            if (ocrClaimed) {
                ocrProcessing.set(false)
            }
            processing.set(false)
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

        // Clear stale Scatter alert whenever screen capture ends.
        if (scatterCount != 0) {
            scatterCount = 0
            ObservationHistory.record(this, 0)
        }
        lastScatterCandidate = -1
        sameScatterCandidateFrames = 0
        scatterCaptureChip.reset()
        latestLearningFrame?.let { if (!it.isRecycled) it.recycle() }
        latestLearningFrame = null
        patternBubble?.post {
            patternBubble?.text = "✧"
            patternBubble?.contentDescription = "TIEX'S SARAN POLA"
        }
        updateBubble("BERHENTI")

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
        listOfNotNull(patternBubble, speedBubble).forEach {
            try { windowManager?.removeView(it) } catch (_: Exception) {}
        }
        patternBubble = null
        speedBubble = null
        orbPulse?.cancel()
        orbPulse = null
        recognizer.close()
        latestLearningFrame?.let { if (!it.isRecycled) it.recycle() }
        latestLearningFrame = null

        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
