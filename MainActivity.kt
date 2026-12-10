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
    private val prefs by lazy { getSharedPreferences("tiexs_settings", Context.MODE_PRIVATE) }
    private var selectedProfileId = GameVisualProfile.MAHJONG.id
    private lateinit var profileLabel: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedProfileId = prefs.getString("visual_profile_id", GameVisualProfile.MAHJONG.id)
            ?: GameVisualProfile.MAHJONG.id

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
            text = "PROFIL GAME"
            textSize = 17f
            setPadding(0, 12, 0, 6)
        })
        profileLabel = TextView(this).apply {
            textSize = 14f
            setPadding(14, 8, 14, 10)
        }
        box.addView(profileLabel)
        refreshProfileLabel()
        box.addView(Button(this).apply {
            text = "PILIH GAME"
            setOnClickListener { showProfilePicker() }
        })
        box.addView(TextView(this).apply {
            text = "PEMBACA LAYAR"
            textSize = 17f
            setPadding(0, 18, 0, 6)
        })
        box.addView(TextView(this).apply {
            text = "Pembaca visual mengamati simbol pada area reel sesuai profil terpilih. OCR hanya input tambahan. Aplikasi tidak menekan tombol, memasang taruhan, atau memprediksi hasil RNG."
            textSize = 14f
            setPadding(0, 4, 0, 14)
        })
        box.addView(Button(this).apply {
            text = "IZINKAN FLOATING ORB"
            setOnClickListener {
                if (!Settings.canDrawOverlays(this@MainActivity)) {
                    startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:$packageName")))
                } else startOverlay()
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
                    .setPositiveButton("TUTUP", null).show()
            }
        })
        box.addView(Button(this).apply {
            text = "HENTIKAN FLOATING"
            setOnClickListener { stopService(Intent(this@MainActivity, CaptureService::class.java)) }
        })
        setContentView(box)
    }


    private fun showTeachingDialog() {
        val choices = if (selectedProfileId == GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id) {
            arrayOf(
                "Scatter putri kecil di dalam reel",
                "Putri besar di banner (abaikan)",
                "Simbol biasa, bukan Scatter",
                "Efek animasi / belum bisa dipastikan"
            )
        } else {
            arrayOf(
                "Scatter Mahjong emas",
                "Scatter Mahjong hitam",
                "Simbol biasa, bukan Scatter",
                "Efek animasi / belum bisa dipastikan"
            )
        }
        AlertDialog.Builder(this)
            .setTitle("TIEX BERTANYA • MOHON AJARI")
            .setMessage("Contoh koreksi apa yang ingin Mama ajarkan untuk profil game ini?")
            .setItems(choices) { _, which ->
                val answer = choices[which]
                ActiveLearningStore.record(this, selectedProfileId, answer)
                AlertDialog.Builder(this)
                    .setTitle("KOREKSI DISIMPAN")
                    .setMessage("TIEX mencatat: $answer\\n\\nContoh ini tersimpan lokal di HP. Belum mengubah bobot AI; data perlu ditinjau dan dipakai dalam proses pelatihan model.")
                    .setPositiveButton("LANJUT", null)
                    .show()
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun showProfilePicker() {
        val labels = arrayOf(
            "Mahjong — Scatter emas + Scatter hitam",
            "Starlight Princess — Scatter putri kecil"
        )
        val ids = arrayOf(GameVisualProfile.MAHJONG.id, GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id)
        AlertDialog.Builder(this)
            .setTitle("PILIH PROFIL GAME")
            .setSingleChoiceItems(labels, ids.indexOf(selectedProfileId).coerceAtLeast(0)) { dialog, which ->
                selectedProfileId = ids[which]
                prefs.edit().putString("visual_profile_id", selectedProfileId).apply()
                refreshProfileLabel()
                dialog.dismiss()
            }
            .setNegativeButton("BATAL", null)
            .show()
    }

    private fun refreshProfileLabel() {
        profileLabel.text = if (selectedProfileId == GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id) {
            "Aktif: STARLIGHT PRINCESS\nTarget: Scatter putri kecil di reel. Putri besar di banner diabaikan."
        } else {
            "Aktif: MAHJONG\nTarget: Scatter emas dan Scatter hitam. Keduanya dihitung sebagai Scatter Mahjong."
        }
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
                    .putExtra("visualProfileId", selectedProfileId)
            )
        }
    }
}
