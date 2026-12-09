package com.tiexs.mahjongv5

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max

/**
 * Size-and-ornament candidate detector calibrated from the user's portrait game capture.
 * This remains a heuristic (not a trained image classifier); uncertain candidates fail closed.
 */
class ScatterVisualDetector {
    data class Result(
        val count: Int,
        val dragonCount: Int,
        val orangeCount: Int,
        val boardConfidence: Float
    )

    private data class Candidate(
        val left: Int, val top: Int, val right: Int, val bottom: Int,
        val dragon: Boolean, val score: Float
    )

    fun detect(frame: Bitmap): Result? {
        val w = frame.width
        val h = frame.height
        if (w < 300 || h < 600) return null

        // The supplied game capture places the reel board approximately between 16% and 68% height.
        // Exclude multiplier/header, side decorations, win panel and spin controls.
        val boardLeft = (w * 0.055f).toInt()
        val boardRight = (w * 0.945f).toInt()
        val boardTop = (h * 0.16f).toInt()
        val boardBottom = (h * 0.68f).toInt()

        // Scatter medallions are large: approximately one tile wide and taller than ordinary icons.
        val winW = (w * 0.215f).toInt()
        val winH = (h * 0.125f).toInt()
        val stepX = max(8, winW / 4)
        val stepY = max(8, winH / 4)
        val candidates = ArrayList<Candidate>()
        var windowsChecked = 0

        var y = boardTop
        while (y + winH <= boardBottom) {
            var x = boardLeft
            while (x + winW <= boardRight) {
                windowsChecked++
                val stats = inspectWindow(frame, x, y, x + winW, y + winH)
                // Require both the expected large footprint and its gold ornamental frame.
                val orangeMatch = stats.orangeRatio >= 0.105f &&
                    stats.goldRatio >= 0.055f && stats.centerOrnamentRatio >= 0.075f
                val dragonMatch = stats.darkRatio >= 0.075f &&
                    stats.goldRatio >= 0.105f && stats.centerOrnamentRatio >= 0.08f
                if (orangeMatch || dragonMatch) {
                    candidates.add(Candidate(
                        x, y, x + winW, y + winH,
                        dragonMatch && (!orangeMatch || stats.darkRatio > stats.orangeRatio),
                        max(stats.orangeRatio + stats.goldRatio, stats.darkRatio + stats.goldRatio)
                    ))
                }
                x += stepX
            }
            y += stepY
        }

        // Non-maximum suppression: overlapping windows around one medallion count only once.
        val selected = ArrayList<Candidate>()
        for (candidate in candidates.sortedByDescending { it.score }) {
            val overlaps = selected.any { existing ->
                val ix = max(0, minOf(candidate.right, existing.right) - max(candidate.left, existing.left))
                val iy = max(0, minOf(candidate.bottom, existing.bottom) - max(candidate.top, existing.top))
                val intersection = ix * iy
                val area = winW * winH
                intersection.toFloat() / area > 0.35f
            }
            if (!overlaps) selected.add(candidate)
        }

        val dragonCount = selected.count { it.dragon }
        val orangeCount = selected.size - dragonCount
        // Confidence reports how many valid large, ornamented candidates survived suppression.
        val confidence = if (windowsChecked == 0) 0f else
            (selected.size.coerceAtMost(3) / 3f).coerceIn(0f, 1f)

        return Result(
            count = selected.size.coerceAtMost(15),
            dragonCount = dragonCount,
            orangeCount = orangeCount,
            boardConfidence = confidence
        )
    }

    private data class WindowStats(
        val orangeRatio: Float,
        val goldRatio: Float,
        val darkRatio: Float,
        val centerOrnamentRatio: Float
    )

    private fun inspectWindow(bitmap: Bitmap, left: Int, top: Int, right: Int, bottom: Int): WindowStats {
        var samples = 0
        var orange = 0
        var gold = 0
        var dark = 0
        var centerOrnament = 0
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val rx = (right - left) * 0.43f
        val ry = (bottom - top) * 0.43f
        val step = 6

        var y = top
        while (y < bottom) {
            var x = left
            while (x < right) {
                val color = bitmap.getPixel(x, y)
                val r = Color.red(color)
                val g = Color.green(color)
                val b = Color.blue(color)
                samples++

                val isOrange = r > 175 && g in 35..185 && b < 105 && r > g * 1.22f
                val isGold = r > 145 && g > 65 && r > g * 1.12f && b < 135
                val isDark = r < 82 && g < 82 && b < 105
                if (isOrange) orange++
                if (isGold) gold++
                if (isDark) dark++
                val insideMedallion = ((x - cx) * (x - cx) / (rx * rx)) +
                    ((y - cy) * (y - cy) / (ry * ry)) <= 1f
                if (insideMedallion && (isOrange || isGold || isDark)) centerOrnament++
                x += step
            }
            y += step
        }
        if (samples == 0) return WindowStats(0f, 0f, 0f, 0f)
        return WindowStats(
            orange.toFloat() / samples,
            gold.toFloat() / samples,
            dark.toFloat() / samples,
            centerOrnament.toFloat() / samples
        )
    }
}
