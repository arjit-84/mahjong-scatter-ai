package com.tiexs.mahjongv5

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Local-only observation history. Stores confirmed visual counts on this device.
 * It does not store screenshots, account data, bets, or game credentials.
 */
object ObservationHistory {
    private const val PREFS = "tiexs_observation_history"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 100

    @Synchronized
    fun record(context: Context, scatterCount: Int) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = try {
            JSONArray(prefs.getString(KEY_ENTRIES, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }

        val item = JSONObject()
            .put("time", System.currentTimeMillis())
            .put("scatterCount", scatterCount.coerceIn(0, 25))
        entries.put(item)

        val trimmed = JSONArray()
        val start = (entries.length() - MAX_ENTRIES).coerceAtLeast(0)
        for (i in start until entries.length()) {
            trimmed.put(entries.getJSONObject(i))
        }
        prefs.edit().putString(KEY_ENTRIES, trimmed.toString()).apply()
    }

    fun format(context: Context): String {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val entries = try {
            JSONArray(prefs.getString(KEY_ENTRIES, "[]") ?: "[]")
        } catch (_: Exception) {
            JSONArray()
        }
        if (entries.length() == 0) return "Belum ada riwayat deteksi."

        val formatter = SimpleDateFormat("dd/MM/yyyy HH:mm:ss", Locale.getDefault())
        val lines = ArrayList<String>()
        for (i in entries.length() - 1 downTo 0) {
            val item = entries.optJSONObject(i) ?: continue
            val time = item.optLong("time", 0L)
            val count = item.optInt("scatterCount", 0)
            lines.add("${formatter.format(Date(time))}  •  Scatter: $count")
        }
        return lines.joinToString("\n")
    }
}
