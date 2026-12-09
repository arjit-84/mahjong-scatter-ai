package com.tiexs.mahjongv5

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * Conservative visual counter for the two Scatter designs confirmed by the user:
 * (1) black dragon with gold center, (2) bright red/orange medallion.
 *
 * It scans only the reel board (not the header/mission counter) using normalized
 * coordinates. This is a first-pass color/shape heuristic, not a trained classifier.
 */
class ScatterVisualDetector {
    // Sparse sampling keeps the visual pass lightweight on mid-range Android phones.
    private val sampleStep = 4

    data class Result(
        val count: Int,
        val dragonCount: Int,
        val orangeCount: Int,
        val boardConfidence: Float
    )

    fun detect(frame: Bitmap): Result? {
        if (frame.width < 200 || frame.height < 400) return null

        // Calibrated to the provided portrait game screenshots. Header (including 0/3)
        // and lower controls are intentionally outside this rectangle.
        val left = (frame.width * 0.015f).toInt()
        val right = (frame.width * 0.985f).toInt()
        val top = (frame.height * 0.103f).toInt()
        val bottom = (frame.height * 0.425f).toInt()
        val boardW = right - left
        val boardH = bottom - top
        if (boardW <= 0 || boardH <= 0) return null

        val cellW = boardW / 5
        val cellH = boardH / 5
        var visibleTiles = 0
        var dragons = 0
        var oranges = 0

        for (row in 0 until 5) {
            for (col in 0 until 5) {
                val x0 = left + col * cellW
                val y0 = top + row * cellH
                val x1 = if (col == 4) right else x0 + cellW
                val y1 = if (row == 4) bottom else y0 + cellH

                // Ignore tile borders and neighboring decorative artwork.
                val insetX = ((x1 - x0) * 0.18f).toInt()
                val insetY = ((y1 - y0) * 0.16f).toInt()
                val sx = x0 + insetX
                val ex = x1 - insetX
                val sy = y0 + insetY
                val ey = y1 - insetY
                if (ex <= sx || ey <= sy) continue

                var samples = 0
                var white = 0
                var dark = 0
                var gold = 0
                var orange = 0
                var centerOrange = 0
                val cx = (sx + ex) / 2
                val cy = (sy + ey) / 2
                val radiusX = (ex - sx) * 0.28f
                val radiusY = (ey - sy) * 0.28f

                var y = sy
                while (y < ey) {
                    var x = sx
                    while (x < ex) {
                        val color = frame.getPixel(x, y)
                        val r = Color.red(color)
                        val g = Color.green(color)
                        val b = Color.blue(color)
                        samples++

                        if (r > 170 && g > 165 && b > 145) white++
                        if (r < 62 && g < 66 && b < 78) dark++
                        if (r > 125 && g > 75 && r > g * 1.35f && b < 105) gold++
                        val isOrange = r > 185 && g > 55 && g < 190 &&
                            b < 95 && r > g * 1.25f
                        if (isOrange) {
                            orange++
                            if (kotlin.math.abs(x - cx) < radiusX &&
                                kotlin.math.abs(y - cy) < radiusY) centerOrange++
                        }
                        x += sampleStep
                    }
                    y += sampleStep
                }
                if (samples == 0) continue

                val whiteRatio = white.toFloat() / samples
                if (whiteRatio > 0.16f) visibleTiles++

                val darkRatio = dark.toFloat() / samples
                val goldRatio = gold.toFloat() / samples
                val orangeRatio = orange.toFloat() / samples
                val centerOrangeRatio = centerOrange.toFloat() / samples

                // Dragon Scatter: requires both dark detail and gold ornament in same tile.
                if (darkRatio > 0.035f && goldRatio > 0.035f &&
                    darkRatio + goldRatio > 0.11f) {
                    dragons++
                } else if (orangeRatio > 0.075f && centerOrangeRatio > 0.035f) {
                    // Red/orange Scatter: bright orange-red concentration near tile center.
                    oranges++
                }
            }
        }

        val confidence = visibleTiles / 25f
        // If the board is not clearly visible (transition/loading/other layout), don't
        // force a zero count and accidentally reset the indicator.
        if (visibleTiles < 12) return null

        return Result(
            count = max(0, dragons + oranges),
            dragonCount = dragons,
            orangeCount = oranges,
            boardConfidence = confidence
        )
    }
}
