package com.tiexs.mahjongv5

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/**
 * Durable, local-only archive of confirmed visual observations.
 *
 * This stores what the screen reader has actually observed. It does not predict
 * future outcomes, read hidden game state, or store credentials/payment data.
 */
object UniversalObservationArchive {
    private const val FILE_NAME = "universal_observations.jsonl"
    private const val MAX_RECORDS = 20_000

    private fun archiveFile(context: Context): File =
        File(context.filesDir, FILE_NAME)

    fun newSessionId(): String = UUID.randomUUID().toString()

    @Synchronized
    fun record(context: Context, observation: GameRoundObservation): Boolean {
        if (observation.gameId.isBlank() || observation.sessionId.isBlank() ||
            observation.roundNumber <= 0 || observation.observedAtEpochMillis <= 0
        ) return false

        val file = archiveFile(context)
        file.parentFile?.mkdirs()

        // Prevent duplicate round records if a frame is processed more than once.
        if (file.exists()) {
            val duplicate = try {
                file.useLines { lines ->
                    lines.any { line ->
                        try {
                            val item = JSONObject(line)
                            item.optString("gameId") == observation.gameId &&
                                item.optString("sessionId") == observation.sessionId &&
                                item.optLong("roundNumber", -1L) == observation.roundNumber
                        } catch (_: Exception) { false }
                    }
                }
            } catch (_: Exception) { false }
            if (duplicate) return false
        }

        val symbols = JSONArray()
        observation.symbols.forEach { symbol ->
            symbols.put(JSONObject()
                .put("symbolId", symbol.symbolId)
                .put("reel", symbol.reel)
                .put("row", symbol.row))
        }

        val json = JSONObject()
            .put("gameId", observation.gameId)
            .put("sessionId", observation.sessionId)
            .put("roundNumber", observation.roundNumber)
            .put("observedAtEpochMillis", observation.observedAtEpochMillis)
            .put("speed", observation.speed.name)
            .put("playMode", observation.playMode.name)
            .put("symbols", symbols)

        return try {
            file.appendText(json.toString() + "\n", Charsets.UTF_8)
            trimIfNeeded(file)
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun trimIfNeeded(file: File) {
        val lines = try { file.readLines(Charsets.UTF_8) } catch (_: Exception) { return }
        if (lines.size <= MAX_RECORDS) return
        val retained = lines.takeLast(MAX_RECORDS)
        file.writeText(retained.joinToString(separator = "\n", postfix = "\n"), Charsets.UTF_8)
    }

    @Synchronized
    fun count(context: Context): Int {
        val file = archiveFile(context)
        if (!file.exists()) return 0
        return try {
            file.useLines { lines -> lines.count { it.isNotBlank() } }
        } catch (_: Exception) { 0 }
    }

    @Synchronized
    fun summary(context: Context, gameId: String? = null): String {
        val file = archiveFile(context)
        if (!file.exists()) return "Belum ada arsip pengamatan universal."

        val rounds = ArrayList<JSONObject>()
        try {
            file.useLines { lines ->
                lines.forEach { line ->
                    try {
                        val item = JSONObject(line)
                        if (gameId == null || item.optString("gameId") == gameId) rounds.add(item)
                    } catch (_: Exception) {
                        // Ignore a damaged line; keep the remaining archive readable.
                    }
                }
            }
        } catch (_: Exception) {
            return "Arsip belum bisa dibaca. Data baru tidak akan dianggap sebagai hasil analisis."
        }

        if (rounds.isEmpty()) return "Belum ada pengamatan untuk game ini."

        val symbolCounts = linkedMapOf<String, Int>()
        val games = linkedMapOf<String, Int>()
        rounds.forEach { round ->
            val id = round.optString("gameId", "unknown")
            games[id] = (games[id] ?: 0) + 1
            val symbols = round.optJSONArray("symbols") ?: JSONArray()
            for (index in 0 until symbols.length()) {
                val symbol = symbols.optJSONObject(index) ?: continue
                val symbolId = symbol.optString("symbolId", "")
                if (symbolId.isNotBlank()) {
                    symbolCounts[symbolId] = (symbolCounts[symbolId] ?: 0) + 1
                }
            }
        }

        val gameLines = games.entries.joinToString("\n") { "• ${it.key}: ${it.value} putaran" }
        val symbolLines = if (symbolCounts.isEmpty()) {
            "Belum ada label simbol pada pengamatan."
        } else {
            symbolCounts.entries.sortedByDescending { it.value }
                .joinToString("\n") { "• ${it.key}: ${it.value} kemunculan" }
        }
        return "Total pengamatan: ${rounds.size} putaran\n\nGame:\n${gameLines}\n\nFrekuensi simbol teramati:\n${symbolLines}\n\nCatatan: frekuensi sampel bukan prediksi hasil berikutnya."
    }
}
