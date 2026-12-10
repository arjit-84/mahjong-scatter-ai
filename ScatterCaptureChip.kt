package com.tiexs.mahjongv5

import android.graphics.Bitmap

/**
 * TSCC: single entry point for visual Scatter capture.
 * The detector remains a provisional heuristic until a trained model is integrated.
 * This module reports visible candidates only; it does not predict RNG or outcomes.
 */
class ScatterCaptureChip(
    private val detector: ScatterVisualDetector = ScatterVisualDetector(),
    private val tracker: ScatterMotionTracker = ScatterMotionTracker()
) {
    data class FrameResult(
        val detection: ScatterVisualDetector.Result,
        val motion: ScatterMotionTracker.Update
    )

    @Synchronized
    fun process(
        frame: Bitmap,
        profile: GameVisualProfile
    ): FrameResult? {
        val detection = detector.detect(frame, profile) ?: run {
            tracker.reset()
            return null
        }
        val motion = tracker.update(detection.boxes)
        return FrameResult(detection, motion)
    }

    @Synchronized
    fun reset() {
        tracker.reset()
    }
}