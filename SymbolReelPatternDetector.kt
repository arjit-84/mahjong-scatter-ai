package com.tiexs.mahjongv5

/**
 * Analyses already-detected symbol boxes across the leftmost reels.
 *
 * This is a pattern-analysis layer, not an image detector: boxes/classes must come
 * from a reviewed detector (future YOLO/TFLite integration). It never predicts RNG.
 */
class SymbolReelPatternDetector(
    private val reelCount: Int = 5,
    private val minimumLeftReels: Int = 3,
    private val minimumConfidence: Float = 0.65f,
    private val horizontalMargin: Float = 0.015f
) {
    data class SymbolBox(
        val classId: Int,
        val label: String,
        val confidence: Float,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float
    ) {
        val centerX: Float get() = (left + right) / 2f
        val centerY: Float get() = (top + bottom) / 2f

        fun isValid(): Boolean =
            classId >= 0 && label.isNotBlank() &&
                confidence in 0f..1f &&
                left in 0f..1f && top in 0f..1f &&
                right in 0f..1f && bottom in 0f..1f &&
                right > left && bottom > top
    }

    data class ReelHit(
        val reelNumber: Int,
        val symbol: SymbolBox
    )

    data class Pattern(
        val classId: Int,
        val label: String,
        val reels: List<Int>,
        val hits: List<ReelHit>,
        val averageConfidence: Float
    ) {
        val qualifies: Boolean get() = reels.size >= 3
    }

    data class Result(
        val patterns: List<Pattern>,
        val observedReels: Set<Int>
    ) {
        val hasThreeReelPattern: Boolean get() = patterns.isNotEmpty()
    }

    init {
        require(reelCount >= 3)
        require(minimumLeftReels in 3..reelCount)
        require(minimumConfidence in 0f..1f)
        require(horizontalMargin in 0f..0.1f)
    }

    /**
     * Coordinates are normalized to the reel-board crop (0..1).
     * Reel 1 is the leftmost reel. Only reels 1..minimumLeftReels are
     * considered for the initial three-reel pattern check.
     */
    fun analyze(symbols: List<SymbolBox>): Result {
        val accepted = symbols.filter {
            it.isValid() && it.confidence >= minimumConfidence &&
                it.centerX >= 0f && it.centerX <= 1f
        }
        val hits = accepted.mapNotNull { symbol ->
            val adjustedX = symbol.centerX.coerceIn(0f, 0.999999f)
            val reel = (adjustedX * reelCount).toInt() + 1
            if (reel > minimumLeftReels) null else ReelHit(reel, symbol)
        }
        val patterns = hits.groupBy { it.symbol.classId }
            .mapNotNull { (classId, classHits) ->
                val bestByReel = classHits.groupBy { it.reelNumber }
                    .mapValues { (_, reelHits) ->
                        reelHits.maxByOrNull { it.symbol.confidence }!!
                    }
                val reelNumbers = bestByReel.keys.sorted()
                if (reelNumbers.size < minimumLeftReels) return@mapNotNull null
                val chosen = reelNumbers.map { bestByReel.getValue(it) }
                Pattern(
                    classId = classId,
                    label = chosen.first().symbol.label,
                    reels = reelNumbers,
                    hits = chosen,
                    averageConfidence = chosen.map { it.symbol.confidence }.average().toFloat()
                )
            }
            .sortedByDescending { it.averageConfidence }

        return Result(
            patterns = patterns,
            observedReels = hits.map { it.reelNumber }.toSet()
        )
    }
}
