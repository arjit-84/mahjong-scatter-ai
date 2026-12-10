package com.tiexs.mahjongv5

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.abs
import kotlin.math.max

/**
 * Size-and-ornament candidate detector calibrated from the user's portrait game capture.
 * This remains a heuristic (not a trained image classifier); uncertain candidates fail closed.
 */
/**
 * Normalized reel-board region for a game profile.
 * Coordinates are fractions of the full captured frame, not fixed pixels.
 */
data class GameVisualProfile(
    val id: String,
    val boardLeft: Float,
    val boardTop: Float,
    val boardRight: Float,
    val boardBottom: Float
) {
    init {
        require(id.isNotBlank())
        require(boardLeft in 0f..1f && boardTop in 0f..1f)
        require(boardRight in 0f..1f && boardBottom in 0f..1f)
        require(boardRight > boardLeft && boardBottom > boardTop)
    }

    companion object {
        // Legacy profile retained for the original portrait-board calibration.
        val LEGACY = GameVisualProfile(
            id = "legacy_portrait",
            boardLeft = 0.055f,
            boardTop = 0.16f,
            boardRight = 0.945f,
            boardBottom = 0.68f
        )

        // Reel grid only. The animated princess banner above the board is excluded.
        val STARLIGHT_PRINCESS_PACHI = GameVisualProfile(
            id = "starlight_princess_pachi",
            boardLeft = 0.02f,
            boardTop = 0.22f,
            boardRight = 0.98f,
            boardBottom = 0.67f
        )
    }
}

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

    fun detect(frame: Bitmap, profile: GameVisualProfile = GameVisualProfile.LEGACY): Result? {
        val w = frame.width
        val h = frame.height
        if (w < 300 || h < 600) return null

        // Each game profile supplies a normalized board-only region.
        // For Starlight Princess this deliberately excludes the animated princess banner.
        val boardLeft = (w * profile.boardLeft).toInt().coerceIn(0, w - 1)
        val boardRight = (w * profile.boardRight).toInt().coerceIn(boardLeft + 1, w)
        val boardTop = (h * profile.boardTop).toInt().coerceIn(0, h - 1)
        val boardBottom = (h * profile.boardBottom).toInt().coerceIn(boardTop + 1, h)

        // Validate that a reel board is actually present. Ordinary game backgrounds,
        // menus and gold decorations must not be treated as a board.
        var tileLikeCells = 0
        val cellW = (boardRight - boardLeft) / 5
        val cellH = (boardBottom - boardTop) / 5
        for (row in 0 until 5) {
            for (col in 0 until 5) {
                val cx = boardLeft + col * cellW + cellW / 2
                val cy = boardTop + row * cellH + cellH / 2
                var pale = 0
                var total = 0
                for (dy in -12..12 step 6) {
                    for (dx in -12..12 step 6) {
                        val px = (cx + dx).coerceIn(0, w - 1)
                        val py = (cy + dy).coerceIn(0, h - 1)
                        val c = frame.getPixel(px, py)
                        val r = Color.red(c)
                        val g = Color.green(c)
                        val b = Color.blue(c)
                        if (r > 165 && g > 155 && b > 135 &&
                            maxOf(r, g, b) - minOf(r, g, b) < 90) pale++
                        total++
                    }
                }
                if (total > 0 && pale.toFloat() / total >= 0.42f) tileLikeCells++
            }
        }

        // No board = a confirmed zero, so the indicator can return to blue.
        // A real board has multiple pale tile faces; background ornaments alone do not.
        if (tileLikeCells < 7) {
            return Result(0, 0, 0, 0f)
        }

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
