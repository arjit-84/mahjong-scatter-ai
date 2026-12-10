package com.tiexs.mahjongv5

import android.content.Context
import android.graphics.Bitmap
import java.io.File
import java.io.FileOutputStream
import org.json.JSONArray
import org.json.JSONObject

/**
 * Local feedback notebook. It stores Mama's corrections as review examples.
 * These entries are not model weights and do not retrain the detector by themselves.
 */
object ActiveLearningStore {
    private const val PREFS = "tiexs_active_learning"
    private const val KEY_ENTRIES = "feedback_entries"

    fun record(context: Context, profileId: String, answer: String, frame: Bitmap? = null) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = try {
            JSONArray(prefs.getString(KEY_ENTRIES, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        val stamp = System.currentTimeMillis()
        val imageName = frame?.let {
            try {
                val dir = File(context.filesDir, "active_learning").apply { mkdirs() }
                val target = File(dir, "sample_$stamp.jpg")
                FileOutputStream(target).use { stream -> it.compress(Bitmap.CompressFormat.JPEG, 88, stream) }
                target.name
            } catch (_: Exception) { null }
        }
        entries.put(JSONObject().apply {
            put("profile", profileId)
            put("answer", answer)
            put("createdAt", stamp)
            put("image", imageName ?: JSONObject.NULL)
        })
        prefs.edit().putString(KEY_ENTRIES, entries.toString()).apply()
    }

    fun count(context: Context): Int {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, "[]") ?: "[]"
        return try { JSONArray(raw).length() } catch (_: Exception) { 0 }
    }

    fun summary(context: Context): String {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_ENTRIES, "[]") ?: "[]"
        val entries = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        if (entries.length() == 0) return "Belum ada koreksi yang disimpan."
        val recent = (entries.length() - 1 downTo maxOf(0, entries.length() - 8)).joinToString("\n") { index ->
            val item = entries.optJSONObject(index) ?: JSONObject()
            val profile = item.optString("profile", "Game")
            val answer = item.optString("answer", "Koreksi")
            "• $profile — $answer"
        }
        return "Total contoh koreksi: ${entries.length()}\n\nKoreksi terbaru:\n$recent"
    }
}
