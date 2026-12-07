package com.tiexs.mahjongv5

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.view.Gravity

class MainActivity : Activity() {
    private val requestCapture = 4102
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(32, 32, 32, 32)
        }
        box.addView(TextView(this).apply {
            text = "MAHJONG SCATTER AI V5\nLive Screen Reader • History Lab"
            textSize = 22f
            gravity = Gravity.CENTER
        })
        box.addView(TextView(this).apply {
            text = "\nAplikasi ini hanya membaca teks yang tampak pada layar setelah Mama menyetujui Screen Capture Android. Tidak menekan Spin, tidak memasang taruhan, dan tidak mengakses server internal."
            textSize = 15f
        })
        box.addView(Button(this).apply {
            text = "IZINKAN FLOATING PANEL"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
                } else startOverlay()
            }
        })
        box.addView(Button(this).apply {
            text = "MULAI BACA LAYAR"
            setOnClickListener {
                val mgr = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(mgr.createScreenCaptureIntent(), requestCapture)
            }
        })
        box.addView(Button(this).apply {
            text = "HENTIKAN FLOATING"
            setOnClickListener { stopService(Intent(this@MainActivity, CaptureService::class.java)) }
        })
        setContentView(box)
    }
    private fun startOverlay() {
        startService(Intent(this, CaptureService::class.java).putExtra("overlay_only", true))
    }
    @Deprecated("Activity result API kept minimal for starter project")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestCapture && resultCode == RESULT_OK && data != null) {
            startForegroundService(Intent(this, CaptureService::class.java)
                .putExtra("resultCode", resultCode).putExtra("projectionData", data))
        }
    }
}
