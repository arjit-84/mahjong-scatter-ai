package com.tiexs.mahjongv5

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class MainActivity : Activity() {
    private val requestCapture = 4102

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(28, 36, 28, 28)
        }

        box.addView(TextView(this).apply {
            text = "TIEXS UNIVERSAL AI"
            textSize = 25f
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        })

        box.addView(TextView(this).apply {
            text = "UNIVERSAL GAME ANALYSIS • ALPHA"
            textSize = 12f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 20)
        })

        box.addView(TextView(this).apply {
            text = "MESIN ANALISIS"
            textSize = 17f
            setPadding(0, 12, 0, 6)
        })

        box.addView(TextView(this).apply {
            text = "Game System Detector: fondasi aktif\nKategori: RNG • Non-RNG • Campuran\nStatus deteksi: menunggu bukti terverifikasi"
            textSize = 14f
            setPadding(14, 12, 14, 16)
        })

        box.addView(TextView(this).apply {
            text = "PEMBACA LAYAR"
            textSize = 17f
            setPadding(0, 18, 0, 6)
        })

        box.addView(TextView(this).apply {
            text = "Pembaca layar OCR masih menjadi mesin input awal. Teks hasil pembacaan tidak ditampilkan pada orb. Aplikasi tidak menekan tombol atau melakukan tindakan otomatis."
            textSize = 14f
            setPadding(0, 4, 0, 14)
        })

        box.addView(Button(this).apply {
            text = "IZINKAN FLOATING ORB"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(
                        Intent(
                            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                            Uri.parse("package:$packageName")
                        )
                    )
                } else {
                    startOverlay()
                }
            }
        })

        box.addView(Button(this).apply {
            text = "MULAI BACA LAYAR"
            setOnClickListener {
                val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                startActivityForResult(manager.createScreenCaptureIntent(), requestCapture)
            }
        })

        box.addView(Button(this).apply {
            text = "RIWAYAT DETEKSI"
            setOnClickListener {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("TIEX'S • RIWAYAT DETEKSI")
                    .setMessage(ObservationHistory.format(this@MainActivity))
                    .setPositiveButton("TUTUP", null)
                    .show()
            }
        })

        box.addView(Button(this).apply {
            text = "HENTIKAN FLOATING"
            setOnClickListener {
                stopService(Intent(this@MainActivity, CaptureService::class.java))
            }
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
            startForegroundService(
                Intent(this, CaptureService::class.java)
                    .putExtra("resultCode", resultCode)
                    .putExtra("projectionData", data)
            )
        }
    }
}
