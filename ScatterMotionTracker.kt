package com.tiexs.mahjongv5

import kotlin.math.hypot

/**
 * Lightweight temporal association for successive Scatter detections.
 * It reports visual entry/continuity only; it does not infer RNG or future outcomes.
 */
class ScatterMotionTracker(
    private val maxCenterDistance: Float = 0.12f,
    private val maxMissedFrames: Int = 2,
    private val topEntryBoundary: Float = 0.38f
) {
    data class Track(
        val id: Long,
        var box: ScatterDetectionBox,
        var missedFrames: Int = 0,
        var ageFrames: Int = 1
    )

    data class Update(
        val activeTracks: List<Track>,
        val enteredTracks: List<Track>
    )

    private val tracks = mutableListOf<Track>()
    private var nextId = 1L

    @Synchronized
    fun update(detections: List<ScatterDetectionBox>): Update {
        tracks.forEach { it.missedFrames++ }
        val unmatched = detections.toMutableList()
        val entered = mutableListOf<Track>()

        for (track in tracks) {
            val best = unmatched.minByOrNull { candidate ->
                hypot(
                    (candidate.centerX - track.box.centerX).toDouble(),
                    (candidate.centerY - track.box.centerY).toDouble()
                ).toFloat()
            } ?: continue
            val distance = hypot(
                (best.centerX - track.box.centerX).toDouble(),
                (best.centerY - track.box.centerY).toDouble()
            ).toFloat()
            if (distance <= maxCenterDistance) {
                track.box = best
                track.missedFrames = 0
                track.ageFrames++
                unmatched.remove(best)
            }
        }

        for (box in unmatched) {
            val track = Track(id = nextId++, box = box)
            tracks.add(track)
            if (box.top <= topEntryBoundary) entered.add(track)
        }

        tracks.removeAll { it.missedFrames > maxMissedFrames }
        return Update(
            activeTracks = tracks.toList(),
            enteredTracks = entered
        )
    }

    @Synchronized
    fun reset() {
        tracks.clear()
    }
}
