package com.tiexs.mahjongv5

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private val requestCapture = 4102
    private val prefs by lazy { getSharedPreferences("tiexs_settings", Context.MODE_PRIVATE) }
    private var selectedProfileId = GameVisualProfile.MAHJONG.id
    private lateinit var profileLabel: TextView
    private lateinit var statusLabel: TextView

    private val navy = Color.rgb(7, 15, 34)
    private val panel = Color.rgb(16, 29, 57)
    private val gold = Color.rgb(246, 199, 91)
    private val cyan = Color.rgb(44, 207, 255)
    private val pale = Color.rgb(232, 241, 255)
    private val muted = Color.rgb(154, 174, 204)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = navy
        window.navigationBarColor = navy
        window.decorView.systemUiVisibility = 0
        selectedProfileId = prefs.getString("visual_profile_id", GameVisualProfile.MAHJONG.id)
            ?: GameVisualProfile.MAHJONG.id

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(navy)
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(24), dp(22), dp(30))
        }

        val brandRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val mark = TextView(this).apply {
            text = "✦"
            textSize = 25f
            gravity = Gravity.CENTER
            setTextColor(gold)
            background = rounded(panel, gold, 2, 18)
            layoutParams = LinearLayout.LayoutParams(dp(52), dp(52))
        }
        brandRow.addView(mark)
        val brandText = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), 0, 0, 0)
        }
        brandText.addView(label("TIEX’S", 20f, pale, true))
        brandText.addView(label("UNIVERSAL INTELLIGENCE", 10f, cyan, true))
        brandRow.addView(brandText, LinearLayout.LayoutParams(0, -2, 1f))
        brandRow.addView(label("V5 • ALPHA", 10f, gold, true))
        page.addView(brandRow)

        val hero = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(20), dp(26), dp(20), dp(24))
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(20, 47, 83), Color.rgb(30, 24, 68), Color.rgb(11, 23, 47))
            ).apply {
                cornerRadius = dp(24).toFloat()
                setStroke(dp(1), Color.rgb(56, 105, 157))
            }
        }
        val butterfly = TextView(this).apply {
            text = "🦋"
            textSize = 43f
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, dp(7))
        }
        hero.addView(butterfly)
        hero.addView(label("LEBIH CERDAS. TERUS BELAJAR.", 11f, cyan, true).apply {
            gravity = Gravity.CENTER
        })
        hero.addView(label("Kenali layar,\npahami pola visual.", 25f, pale, true).apply {
            gravity = Gravity.CENTER
            setPadding(0, dp(9), 0, dp(8))
        })
        hero.addView(label("Asisten pengenalan visual universal yang berkembang dari koreksi dan contoh.", 13f, muted, false).apply {
            gravity = Gravity.CENTER
        })
        page.addView(hero, marginParams(top = 22, bottom = 18))

        val statusCard = card()
        val statusHead = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        statusHead.addView(label("STATUS SISTEM", 11f, muted, true), LinearLayout.LayoutParams(0, -2, 1f))
        statusLabel = label("● SIAP DIATUR", 11f, gold, true)
        statusHead.addView(statusLabel)
        statusCard.addView(statusHead)
        statusCard.addView(label("Pilih profil dan aktifkan pembacaan layar saat siap.", 13f, pale, false).apply {
            setPadding(0, dp(8), 0, 0)
        })
        page.addView(statusCard, marginParams(bottom = 14))

        val profileCard = card()
        profileCard.addView(label("PROFIL PENGENALAN", 11f, cyan, true))
        profileLabel = label("", 14f, pale, true).apply { setPadding(0, dp(10), 0, dp(12)) }
        profileCard.addView(profileLabel)
        refreshProfileLabel()
        profileCard.addView(actionButton("PILIH PROFIL GAME", gold, navy) { showProfilePicker() })
        page.addView(profileCard, marginParams(bottom = 14))

        val controlCard = card()
        controlCard.addView(label("PUSAT KENDALI", 11f, cyan, true))
        controlCard.addView(label("Mulai pengamatan layar atau atur panel mengambang TIEX’S.", 13f, muted, false).apply {
            setPadding(0, dp(6), 0, dp(14))
        })
        controlCard.addView(actionButton("▶   MULAI BACA LAYAR", cyan, navy) {
            val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            startActivityForResult(manager.createScreenCaptureIntent(), requestCapture)
        })
        controlCard.addView(actionButton("◉   IZINKAN FLOATING ORB", Color.rgb(37, 57, 91), pale) {
            if (!Settings.canDrawOverlays(this@MainActivity)) {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            } else startOverlay()
        }, marginParams(top = 9))
        controlCard.addView(actionButton("▤   RIWAYAT DETEKSI", Color.rgb(37, 57, 91), pale) {
            AlertDialog.Builder(this@MainActivity)
                .setTitle("TIEX’S • RIWAYAT DETEKSI")
                .setMessage(ObservationHistory.format(this@MainActivity))
                .setPositiveButton("TUTUP", null).show()
        }, marginParams(top = 9))
        controlCard.addView(actionButton("■   HENTIKAN FLOATING", Color.rgb(48, 35, 55), Color.rgb(255, 190, 190)) {
            stopService(Intent(this@MainActivity, CaptureService::class.java))
            statusLabel.text = "● FLOATING DIHENTIKAN"
        }, marginParams(top = 9))
        page.addView(controlCard, marginParams(bottom = 14))

        val learnCard = card()
        learnCard.addView(label("ACTIVE LEARNING", 11f, gold, true))
        learnCard.addView(label("Bantu TIEX’S mengenali simbol dengan memberi koreksi. Contoh tersimpan di perangkat.", 13f, muted, false).apply {
            setPadding(0, dp(7), 0, dp(12))
        })
        learnCard.addView(actionButton("✧   AJARI TIEX’S", Color.rgb(64, 48, 83), pale) { showTeachingDialog() })
        learnCard.addView(actionButton("LIHAT KOREKSI TERSIMPAN", Color.rgb(37, 57, 91), pale) {
            AlertDialog.Builder(this@MainActivity)
                .setTitle("KOREKSI TERSIMPAN")
                .setMessage(ActiveLearningStore.summary(this@MainActivity))
                .setPositiveButton("TUTUP", null).show()
        }, marginParams(top = 9))
        page.addView(learnCard, marginParams(bottom = 18))

        page.addView(label("TIEX’S TIDAK MENEKAN TOMBOL, MEMASANG TARUHAN, ATAU MEMPREDIKSI HASIL RNG.", 10f, muted, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(8), dp(4), dp(8), dp(4))
        })
        scroll.addView(page)
        root.addView(scroll)
        setContentView(root)
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun label(value: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }

    private fun rounded(fill: Int, stroke: Int, strokeWidth: Int, radius: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            setStroke(dp(strokeWidth), stroke)
            cornerRadius = dp(radius).toFloat()
        }

    private fun card(): LinearLayout = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(17), dp(17), dp(17), dp(17))
        background = rounded(panel, Color.rgb(38, 63, 99), 1, 20)
    }

    private fun actionButton(title: String, fill: Int, foreground: Int, action: () -> Unit): Button =
        Button(this).apply {
            text = title
            textSize = 13f
            isAllCaps = false
            setTextColor(foreground)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            background = rounded(fill, fill, 1, 14)
            minHeight = dp(50)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setOnClickListener { action() }
        }

    private fun marginParams(top: Int = 0, bottom: Int = 0): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(-1, -2).apply {
            topMargin = dp(top)
            bottomMargin = dp(bottom)
        }

    private fun showTeachingDialog() {
        val choices = if (selectedProfileId == GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id) {
            arrayOf("Scatter putri kecil di dalam reel", "Putri besar di banner (abaikan)", "Simbol biasa, bukan Scatter", "Efek animasi / belum bisa dipastikan")
        } else {
            arrayOf("Scatter Mahjong emas", "Scatter Mahjong hitam", "Simbol biasa, bukan Scatter", "Efek animasi / belum bisa dipastikan")
        }
        AlertDialog.Builder(this)
            .setTitle("TIEX BERTANYA • MOHON AJARI")
            .setMessage("Contoh koreksi apa yang ingin diajarkan untuk profil game ini?")
            .setItems(choices) { _, which ->
                val answer = choices[which]
                ActiveLearningStore.record(this, selectedProfileId, answer)
                AlertDialog.Builder(this)
                    .setTitle("KOREKSI DISIMPAN")
                    .setMessage("TIEX mencatat: $answer\n\nContoh ini tersimpan lokal di HP. Belum mengubah bobot AI; data perlu ditinjau dan dipakai dalam proses pelatihan model.")
                    .setPositiveButton("LANJUT", null).show()
            }
            .setNegativeButton("BATAL", null).show()
    }

    private fun showProfilePicker() {
        val labels = arrayOf("Mahjong — Scatter emas + Scatter hitam", "Starlight Princess — Scatter putri kecil")
        val ids = arrayOf(GameVisualProfile.MAHJONG.id, GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id)
        AlertDialog.Builder(this)
            .setTitle("PILIH PROFIL GAME")
            .setSingleChoiceItems(labels, ids.indexOf(selectedProfileId).coerceAtLeast(0)) { dialog, which ->
                selectedProfileId = ids[which]
                prefs.edit().putString("visual_profile_id", selectedProfileId).apply()
                refreshProfileLabel()
                dialog.dismiss()
            }
            .setNegativeButton("BATAL", null).show()
    }

    private fun refreshProfileLabel() {
        profileLabel.text = if (selectedProfileId == GameVisualProfile.STARLIGHT_PRINCESS_PACHI.id) {
            "Aktif: STARLIGHT PRINCESS\nTarget: Scatter putri kecil di reel. Putri besar di banner diabaikan."
        } else {
            "Aktif: MAHJONG\nTarget: Scatter emas dan Scatter hitam. Keduanya dihitung sebagai Scatter."
        }
    }

    private fun startOverlay() {
        startService(Intent(this, CaptureService::class.java).putExtra("overlay_only", true))
    }

    @Deprecated("Activity result API kept minimal for starter project")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == requestCapture && resultCode == RESULT_OK && data != null) {
            statusLabel.text = "● PEMBACAAN AKTIF"
            startForegroundService(
                Intent(this, CaptureService::class.java)
                    .putExtra("resultCode", resultCode)
                    .putExtra("projectionData", data)
                    .putExtra("visualProfileId", selectedProfileId)
            )
        }
    }
}
