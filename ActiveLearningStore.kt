package com.tiexs.mahjongv5

import android.content.Context
import android.graphics.Bitmap
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

/**
 * Local, user-reviewed visual examples for the TIEX'S active-learning workflow.
 * Samples are cropped from detector candidates only; no full-screen frames are retained.
 * Confirmed labels are dataset annotations, not an automatically trained model.
 */
object ActiveLearningStore {
    private const val PREFS = "tiexs_active_learning"
    private const val KEY_SAMPLES = "samples"
    private const val MAX_SAMPLES = 150

    data class Sample(
        val id: String,
        val fileName: String,
        val profileId: String,
        val createdAt: Long,
        val label: String?
    )

    @Synchronized
    fun captureCandidates(
        context: Context,
        frame: Bitmap,
        boxes: List<ScatterDetectionBox>,
        profileId: String
    ): Int {
        if (boxes.isEmpty()) return 0
        val dir = sampleDir(context)
        if (!dir.exists() && !dir.mkdirs()) return 0
        val entries = readEntries(context)
        var saved = 0
        for (box in boxes.take(3)) {
            val left = (box.left * frame.width).toInt().coerceIn(0, frame.width - 1)
            val top = (box.top * frame.height).toInt().coerceIn(0, frame.height - 1)
            val right = (box.right * frame.width).toInt().coerceIn(left + 1, frame.width)
            val bottom = (box.bottom * frame.height).toInt().coerceIn(top + 1, frame.height)
            val padX = ((right - left) * 0.12f).toInt()
            val padY = ((bottom - top) * 0.12f).toInt()
            val cropLeft = (left - padX).coerceAtLeast(0)
            val cropTop = (top - padY).coerceAtLeast(0)
            val cropRight = (right + padX).coerceAtMost(frame.width)
            val cropBottom = (bottom + padY).coerceAtMost(frame.height)
            val crop = try {
                Bitmap.createBitmap(frame, cropLeft, cropTop,
                    cropRight - cropLeft, cropBottom - cropTop)
            } catch (_: Exception) {
                continue
            }
            val id = UUID.randomUUID().toString()
            val fileName = "$id.jpg"
            val file = File(dir, fileName)
            val ok = try {
                FileOutputStream(file).use { crop.compress(Bitmap.CompressFormat.JPEG, 92, it) }
            } catch (_: Exception) {
                false
            } finally {
                if (crop !== frame && !crop.isRecycled) crop.recycle()
            }
            if (!ok || !file.exists() || file.length() == 0L) {
                file.delete()
                continue
            }
            entries.put(JSONObject()
                .put("id", id)
                .put("fileName", fileName)
                .put("profileId", profileId)
                .put("createdAt", System.currentTimeMillis())
                .put("label", JSONObject.NULL))
            saved++
        }
        trim(context, entries)
        saveEntries(context, entries)
        return saved
    }

    @Synchronized
    fun pending(context: Context): List<Sample> =
        samples(context).filter { it.label == null }

    @Synchronized
    fun samples(context: Context): List<Sample> {
        val entries = readEntries(context)
        val result = ArrayList<Sample>()
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            result.add(Sample(
                id = item.optString("id"),
                fileName = item.optString("fileName"),
                profileId = item.optString("profileId"),
                createdAt = item.optLong("createdAt"),
                label = if (item.isNull("label")) null else item.optString("label")
            ))
        }
        return result
    }

    fun imageFile(context: Context, sample: Sample): File = File(sampleDir(context), sample.fileName)

    @Synchronized
    fun label(context: Context, id: String, value: String): Boolean {
        if (value !in setOf("SCATTER", "NOT_SCATTER", "UNSURE")) return false
        val entries = readEntries(context)
        for (i in 0 until entries.length()) {
            val item = entries.optJSONObject(i) ?: continue
            if (item.optString("id") == id) {
                item.put("label", value)
                saveEntries(context, entries)
                return true
            }
        }
        return false
    }

    @Synchronized
    fun summary(context: Context): String {
        val all = samples(context)
        val positive = all.count { it.label == "SCATTER" }
        val negative = all.count { it.label == "NOT_SCATTER" }
        val unsure = all.count { it.label == "UNSURE" }
        val waiting = all.count { it.label == null }
        return "Menunggu koreksi: $waiting\nScatter dikonfirmasi: $positive\nBukan Scatter: $negative\nBelum yakin: $unsure\nTotal contoh: ${all.size}"
    }

    private fun sampleDir(context: Context) = File(context.filesDir, "tiexs_active_learning")

    private fun readEntries(context: Context): JSONArray = try {
        JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_SAMPLES, "[]") ?: "[]")
    } catch (_: Exception) { JSONArray() }

    private fun saveEntries(context: Context, entries: JSONArray) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_SAMPLES, entries.toString()).apply()
    }

    private fun trim(context: Context, entries: JSONArray) {
        while (entries.length() > MAX_SAMPLES) {
            val oldest = entries.optJSONObject(0)
            if (oldest != null) File(sampleDir(context), oldest.optString("fileName")).delete()
            entries.remove(0)
        }
    }
}
