package com.tiexs.mahjongv5

import android.graphics.Bitmap
import android.graphics.Color
import kotlin.math.max

/**
 * Provisional visual candidate detector calibrated from supplied gameplay captures.
 * This is a heuristic, not a trained YOLO model. Validate against real screenshots
 * before relying on its count or alert.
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
        val LEGACY = GameVisualProfile(
            id = "legacy_portrait",
            boardLeft = 0.055f,
            boardTop = 0.16f,
            boardRight = 0.945f,
            boardBottom = 0.68f
        )

        // Mahjong reel area. Gold and black-gold Scatter are observed as candidates.
        // Bounds are provisional and must be validated on the target device.
        val MAHJONG = GameVisualProfile(
            id = "mahjong_scatter",
            boardLeft = 0.02f,
            boardTop = 0.17f,
            boardRight = 0.98f,
            boardBottom = 0.69f
        )

        // Reel grid only; animated princess banner above the grid is excluded.
        val STARLIGHT_PRINCESS_PACHI = GameVisualProfile(
            id = "starlight_princess_pachi",
            boardLeft = 0.02f,
            boardTop = 0.22f,
            boardRight = 0.98f,
            boardBottom = 0.67f
        )

        fun fromId(id: String?): GameVisualProfile = when (id) {
            MAHJONG.id -> MAHJONG
            STARLIGHT_PRINCESS_PACHI.id -> STARLIGHT_PRINCESS_PACHI
            else -> LEGACY
        }
    }
}

data class ScatterDetectionBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val centerX: Float get() = (left + right) / 2f
    val centerY: Float get() = (top + bottom) / 2f
}

class ScatterVisualDetector {
    data class Result(
        val count: Int,
        val blackScatterCount: Int,
        val goldScatterCount: Int,
        val boardConfidence: Float,
        val boxes: List<ScatterDetectionBox>
    )

    private data class Candidate(
        val left: Int,
        val top: Int,
        val right: Int,
        val bottom: Int,
        val blackScatter: Boolean,
        val score: Float
    ) {
        val area: Long
            get() = (right - left).coerceAtLeast(0).toLong() *
                (bottom - top).coerceAtLeast(0).toLong()
    }

    fun detect(
        frame: Bitmap,
        profile: GameVisualProfile = GameVisualProfile.LEGACY
    ): Result? {
        val w = frame.width
        val h = frame.height
        if (w < 300 || h < 600) return null

        val boardLeft = (w * profile.boardLeft).toInt().coerceIn(0, w - 1)
        val boardRight = (w * profile.boardRight).toInt().coerceIn(boardLeft + 1, w)
        val boardTop = (h * profile.boardTop).toInt().coerceIn(0, h - 1)
        val boardBottom = (h * profile.boardBottom).toInt().coerceIn(boardTop + 1, h)

        // Confirm a reel board before scanning; this also helps ignore non-game screens.
        var tileLikeCells = 0
        val cellW = (boardRight - boardLeft) / 5
        val cellH = (boardBottom - boardTop) / 5
        if (cellW <= 0 || cellH <= 0) return null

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
                            maxOf(r, g, b) - minOf(r, g, b) < 90
                        ) pale++
                        total++
                    }
                }
                if (total > 0 && pale.toFloat() / total >= 0.42f) tileLikeCells++
            }
        }

        // No confirmed reel board: distinguish an unknown screen from a valid board with zero Scatter.
        if (tileLikeCells < 7) return null

        // Approximate one medallion footprint. Start half a window above the reel
        // boundary so a Scatter entering from the top can be considered while clipped
        // to the reel area. Pixels from the animated banner are never sampled.
        val winW = (w * 0.215f).toInt().coerceAtLeast(24)
        val winH = (h * 0.125f).toInt().coerceAtLeast(24)
        val stepX = max(8, winW / 5) // denser horizontal scan for early/partial symbols
        val stepY = max(8, winH / 5) // denser vertical scan
        val candidates = ArrayList<Candidate>()
        var windowsChecked = 0

        var y = boardTop - winH / 2
        while (y < boardBottom) {
            val clippedTop = y.coerceAtLeast(boardTop)
            val clippedBottom = (y + winH).coerceAtMost(boardBottom)
            val visibleHeight = clippedBottom - clippedTop
            val enoughVisible = visibleHeight >= (winH * 0.30f).toInt() // accept more of a symbol entering from the top

            if (enoughVisible) {
                var x = boardLeft
                while (x + winW <= boardRight) {
                    windowsChecked++
                    val stats = inspectWindow(
                        frame, x, clippedTop, x + winW, clippedBottom
                    )

                    val orangeMatch = stats.orangeRatio >= 0.085f &&
                        stats.goldRatio >= 0.045f &&
                        stats.centerOrnamentRatio >= 0.060f
                    val dragonMatch = stats.darkRatio >= 0.060f &&
                        stats.goldRatio >= 0.085f &&
                        stats.centerOrnamentRatio >= 0.060f

                    if (orangeMatch || dragonMatch) {
                        candidates.add(
                            Candidate(
                                left = x,
                                top = clippedTop,
                                right = x + winW,
                                bottom = clippedBottom,
                                blackScatter = dragonMatch &&
                                    (!orangeMatch || stats.darkRatio > stats.orangeRatio),
                                score = max(
                                    stats.orangeRatio + stats.goldRatio,
                                    stats.darkRatio + stats.goldRatio
                                )
                            )
                        )
                    }
                    x += stepX
                }
            }
            y += stepY
        }

        // Stronger duplicate suppression: overlapping scan windows around the same
        // medallion count once, including windows clipped at the top of the reel.
        val selected = ArrayList<Candidate>()
        for (candidate in candidates.sortedByDescending { it.score }) {
            val overlapsSameObject = selected.any { existing ->
                val ix = max(
                    0,
                    minOf(candidate.right, existing.right) -
                        max(candidate.left, existing.left)
                )
                val iy = max(
                    0,
                    minOf(candidate.bottom, existing.bottom) -
                        max(candidate.top, existing.top)
                )
                val intersection = ix.toLong() * iy.toLong()
                val smallerArea = minOf(candidate.area, existing.area)
                smallerArea > 0L &&
                    intersection.toFloat() / smallerArea.toFloat() > 0.20f
            }
            if (!overlapsSameObject) selected.add(candidate)
        }

        val blackScatterCount = selected.count { it.blackScatter }
        val goldScatterCount = selected.size - blackScatterCount
        val confidence = if (windowsChecked == 0) 0f else
            (selected.size.coerceAtMost(3) / 3f).coerceIn(0f, 1f)

        val boxes = selected.map { candidate ->
            ScatterDetectionBox(
                left = candidate.left.toFloat() / w,
                top = candidate.top.toFloat() / h,
                right = candidate.right.toFloat() / w,
                bottom = candidate.bottom.toFloat() / h
            )
        }

        return Result(
            count = selected.size.coerceAtMost(15),
            blackScatterCount = blackScatterCount,
            goldScatterCount = goldScatterCount,
            boardConfidence = confidence,
            boxes = boxes
        )
    }

    private data class WindowStats(
        val orangeRatio: Float,
        val goldRatio: Float,
        val darkRatio: Float,
        val centerOrnamentRatio: Float
    )

    private fun inspectWindow(
        bitmap: Bitmap,
        left: Int,
        top: Int,
        right: Int,
        bottom: Int
    ): WindowStats {
        var samples = 0
        var orange = 0
        var gold = 0
        var dark = 0
        var centerOrnament = 0
        val cx = (left + right) / 2f
        val cy = (top + bottom) / 2f
        val rx = ((right - left) * 0.43f).coerceAtLeast(1f)
        val ry = ((bottom - top) * 0.43f).coerceAtLeast(1f)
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

                val isOrange = r > 175 && g in 35..185 &&
                    b < 105 && r > g * 1.22f
                val isGold = r > 145 && g > 65 &&
                    r > g * 1.12f && b < 135
                val isDark = r < 82 && g < 82 && b < 105

                if (isOrange) orange++
                if (isGold) gold++
                if (isDark) dark++

                val insideMedallion =
                    ((x - cx) * (x - cx) / (rx * rx)) +
                        ((y - cy) * (y - cy) / (ry * ry)) <= 1f
                if (insideMedallion && (isOrange || isGold || isDark)) {
                    centerOrnament++
                }
                x += step
            }
            y += step
        }

        if (samples == 0) return WindowStats(0f, 0f, 0f, 0f)
        return WindowStats(
            orangeRatio = orange.toFloat() / samples,
            goldRatio = gold.toFloat() / samples,
            darkRatio = dark.toFloat() / samples,
            centerOrnamentRatio = centerOrnament.toFloat() / samples
        )
    }
}
