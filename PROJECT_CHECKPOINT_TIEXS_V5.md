# TIEX'S V5 — Project Checkpoint

Last updated: 2026-12-10

## Project goal
Build an Android screen-reading app that detects visible Scatter symbols. It must not spin, place bets, or claim to predict RNG outcomes.

## Scatter definition agreed with user
- One class named SCATTER combines two visual designs:
  1. Red/orange glowing character symbol.
  2. Black dragon curled around a gold center.
- Main visual cue: round/medallion-like base with characteristic ornament and central design.
- Color is supporting evidence only, never the sole trigger.
- NON_SCATTER examples include ordinary mahjong tiles, WILD bowl, yellow-highlighted ordinary tiles, and decorative dragons/background ornaments.
- Floating bubble 1 should turn yellow only when at least 3 sufficiently confident Scatter detections are present; otherwise blue. Reset stale alert when board disappears or capture stops.
- History belongs inside the APK, not as a floating bubble. Other planned bubbles: ON/OFF, Saran Pola, Atur Speed.

## Repository
- GitHub: https://github.com/arjit-84/mahjong-scatter-ai
- Branch: main
- Main Android files: CaptureService.kt, MainActivity.kt, GameSystemDetector.kt, UniversalGameModels.kt, ScatterVisualDetector.kt
- Build workflow: .github/workflows/build-apk.yml
- Workflow artifact name: TIEXS-UNIVERSAL-ALPHA

## Current implementation status
- Android screen capture uses MediaProjection and ML Kit OCR.
- ScatterVisualDetector.kt is currently a hand-written color/size/ornament heuristic, NOT a trained AI model.
- CaptureService.kt uses two consecutive matching observations before changing the Scatter count.
- Latest code changes in the conversation attempted board-presence reset and clearing stale Scatter alert when capture stops. These changes must be built and tested on device; do not claim they solve false positives until verified.
- The detector previously produced false positives because it relies too heavily on color ratios.
- User reported the bubble could remain yellow while ChatGPT was on screen. This must be treated as an unresolved bug until tested with a newer build.

## Dataset / model training status
- User supplied 9 gameplay screenshots in the conversation on 2026-12-10.
- Initial manually cropped dataset and a YOLO-format draft/training starter ZIP were generated in the conversation workspace. They are NOT yet committed to this GitHub repository.
- Current labels are draft/manual and must be visually reviewed.
- No trained model exists yet. No AI weights have been validated or integrated into Android.
- Training requires more diverse positive Scatter examples and hard negatives, independent train/validation split, training, false-positive/false-negative review, export (e.g. ONNX/TFLite), and Android integration.
- Do not report training success or model accuracy until an actual training run and independent evaluation are completed.

## Next steps
1. Review all 9 screenshots and correct object bounding boxes/labels.
2. Create a proper independent validation set; do not use the same images for both train and validation.
3. Add varied screenshots, especially both Scatter designs at different positions/scales/animation states and hard negatives (WILD, yellow tiles, decorative dragons, ordinary tiles).
4. Train a small object detector (e.g. YOLO nano) in an environment with the required framework, pretrained weights, and GPU if available.
5. Evaluate precision/recall and inspect false positives. Prefer high precision for the bubble alert.
6. Export the reviewed model and integrate it into the Android project.
7. Build APK through GitHub Actions, install, and test on game screen and non-game screens (including ChatGPT).
8. Only then replace the current APK.

## Important working rule
Keep this checkpoint updated when project decisions, commits, build results, or test results change. Never claim a build, training run, or device test succeeded unless the tool/device result confirms it.

## Responsiveness improvement — 2026-12-10
- Updated CaptureService.kt to separate the visual detection path from OCR completion.
- The latest accepted frame is now released after visual scanning; OCR is throttled to at most one request per 1.5 seconds and no longer holds the visual frame-processing gate.
- OCR errors are isolated from visual detection so a text-recognition failure does not stop Scatter scanning.
- Commit: a0b30f6ed3f49e8c96fb27c6d47de8cd840ec145.
- Build and on-device latency/memory behavior are NOT yet verified. Do not claim this change makes detection accurate or guarantees real-time performance until CI and device tests pass.


## Partial top-edge Scatter scan — 2026-12-10
- Updated `ScatterVisualDetector.kt` to scan candidate windows beginning half a symbol-window above the reel's top boundary.
- Samples are clipped to the configured reel-board region, so the animated banner above the board is not included in the candidate pixels.
- Increased duplicate suppression by comparing overlap against the smaller candidate area, intended to reduce one symbol being counted by multiple sliding windows.
- The existing alert rule in `CaptureService.kt` remains yellow only when `scatterCount >= 3`; 1 or 2 should remain blue.
- Commit: 293658c27f6e03983900cc180cb8ad9bfdbec386.
- This is a provisional heuristic improvement, not YOLO. It has not yet been compiled, evaluated against a labeled test set, or verified on the user's phone. Partial-symbol recognition and false-positive reduction remain unconfirmed until those tests pass.


## Build verification — 2026-12-10
- GitHub Actions run 48487917119: `Build TIEXS Universal AI`.
- Gradle `assembleDebug` step completed successfully.
- Artifact upload step completed successfully for `TIEXS-UNIVERSAL-ALPHA`.
- Entire GitHub Actions workflow completed with conclusion `success`; build and artifact upload both succeeded.
- This verifies compilation/package generation for the current source snapshot only. It does not verify visual detection accuracy, YOLO training, or behavior on the user's phone.
- Run: https://github.com/arjit-84/mahjong-scatter-ai/actions/runs/48487917119

## Remaining release gates
1. Recover and commit the actual screenshot image files; the current repository profile contains label text/docs but not the image bytes.
2. Review boxes and build independent session-separated train/validation/test sets.
3. Train YOLO nano, record reproducible training configuration and held-out precision/recall/false-positive results.
4. Export and integrate a mobile model (TFLite/LiteRT) with confidence and temporal thresholds.
5. Add a game-profile-specific visual marker for the small princess Scatter inside the reel grid. The animated large princess banner remains excluded. Do not show a marker until a visible in-grid object is confidently detected.
6. Run false-positive tests on banner-only, ordinary symbol, ChatGPT/non-game screen, and empty-board cases.
7. Install and test on the user's Android phone; confirm thermal, battery, latency, and memory behavior.


## Temporal Scatter tracking scaffold — 2026-12-10
- Added normalized candidate boxes to the provisional visual detector output so detections can be associated across successive captured frames.
- Added `ScatterMotionTracker.kt`, a lightweight nearest-center temporal association layer with short missed-frame tolerance.
- Integrated tracker updates into `CaptureService.kt`. When a new candidate track appears, the second floating bubble changes to a plus glyph and describes a newly observed Scatter candidate in the reel area; it resets when capture stops or the board read is absent.
- Updated GitHub Actions to copy and verify the new Kotlin source file.
- Commits: detector `90cc9e0481a7fd3a24f087b04eda387bb68b10df`; tracker `faa73ef8c4086a4178a980a61351225b8b36b597` and float fix `94cf00a5668a2819f1d1dac7f3b93d24af3b108c`; CaptureService `7c5d8e8e9b536bdfbe827cb853f89745a658c8dd`; workflow `6f14443886fe7b6ba2598dfca3233902c7f6e660`.
- Important limitation: the underlying boxes still come from the color/ornament heuristic, not YOLO. The plus glyph is a candidate-entry signal, not a precise on-screen coordinate marker. This change has not yet been built or tested on the phone; CI and device validation are required before treating it as working.


## Board-presence safety fix — 2026-12-10
- `ScatterVisualDetector.detect()` now returns `null` when the configured reel board cannot be confirmed, instead of reporting a valid zero-Scatter board.
- `CaptureService` treats a missing board as an unknown/non-game screen: it resets temporal tracks and candidate confirmation, clears any stale Scatter alert/history value, and restores the pattern bubble to its neutral icon.
- Commits: detector `2fa70816a3203211b72114ce579037fdd132851b`; capture service `c5f7e419ed10361398fa5641cb84455172910660`.
- This is a false-alert safety improvement, not a detection-accuracy claim. It still requires CI build verification and on-device testing across game and non-game screens.


## TSCC module scaffold — 2026-12-10
- Added `ScatterCaptureChip.kt` as the single visual-capture entry point, combining the current detector and temporal tracker.
- Integrated TSCC into `CaptureService.kt`; the capture service now consumes the chip's detection and motion results.
- Updated GitHub Actions path filters, source-copy step, and file verification to include `ScatterCaptureChip.kt`.
- Commits: module `ed65959b4430490be26f077297361e63979a497a`; service integration `6b886530af394b8e0cef62edd411ccb58cbc94c2`; workflow `2e102bdfe6ac1bb9c3f319f02a8894c0b69701c4`.
- TSCC currently wraps the existing heuristic detector and tracker. It is an architecture scaffold, NOT a trained YOLO chip. Build and device validation are still required.


## Separate game profiles from user video captures — 2026-12-10
- User clarified that the two supplied MP4s are different games: video 1 is Mahjong; video 2 is Princess.
- Keep their capture frames, labels, validation splits, and visual profiles separate. Do not mix training examples or assume the same Scatter definition across games.
- Princess profile: user identifies the in-reel Scatter as the princess holding a staff inside a round-based symbol frame. Ignore the large animated princess outside/above the reel grid. This is a user-provided labeling rule; exact boxes still require frame-by-frame visual review.
- Mahjong profile: video 1 is Mahjong, but its exact Scatter visual definition has not yet been confirmed. Do not label Mahjong positives by borrowing the Princess rule.
- Two video frame archives have been prepared in the conversation workspace; they are not yet committed as reviewed YOLO training data. Extraction alone does not make them labeled or training-ready.
- No YOLO training has been run. The current Android detector remains a heuristic.

## Latest Android build verification — 2026-12-10
- GitHub Actions run #60 (Build TIEXS Universal AI, run ID 48496461235) completed with conclusion SUCCESS.
- Gradle assembleDebug, project verification, and artifact upload all succeeded.
- Artifact: TIEXS-UNIVERSAL-ALPHA (22,834,242 bytes), not expired at time of check.
- Run URL: https://github.com/arjit-84/mahjong-scatter-ai/actions/runs/48496461235
- This verifies compilation and APK packaging only. It does not validate detection accuracy, YOLO training, or on-device behavior.


## Three-left-reel symbol pattern module — 2026-12-10
- Added `SymbolReelPatternDetector.kt`, a separate analysis layer for identifying the same detected symbol class across reels 1, 2, and 3 (left to right).
- Input is normalized bounding boxes and class/confidence values from an upstream detector. The module filters low-confidence boxes, assigns each box to a reel, deduplicates by choosing the strongest hit per reel, and reports a qualifying pattern only when the same class appears in all first three reels.
- Updated GitHub Actions to copy and verify the new Kotlin source.
- Important: this is a pattern-analysis scaffold, NOT a trained visual detector. It does not yet recognize symbols from pixels, is not wired into the capture UI, and cannot infer future game outcomes. Next: connect reviewed YOLO/TFLite detections, calibrate reel boundaries per game profile, then display observed patterns in the APK.


## False-yellow alert mitigation — 2026-12-10
- User tested the current APK and reported the primary floating orb turns yellow as soon as a game is opened, before a reliable Scatter reading is established.
- Updated `CaptureService.kt`: a count of 3 or more now requires four consecutive matching visual observations before changing the primary orb to yellow; counts below 3 retain the two-frame update behavior.
- Commit: 870942e59fd28151277e4056fba5339f3ed83650.
- This is a temporal false-alert mitigation only. The upstream detector is still a color/ornament heuristic, not trained YOLO; a persistent visual false positive can still pass the gate. CI build and on-device retest are required before claiming the issue is fixed.


## Active Learning v1 scaffold — 2026-12-11
- Created branch `feature/active-learning-v1`; work is isolated from `main`.
- Added `ActiveLearningStore.kt`: local-only candidate crop storage, profile metadata, pending/reviewed labels, and a 150-sample cap.
- Added MainActivity controls for reviewing candidate crops and explicitly opting in/out of candidate collection. Collection is OFF by default.
- Integrated opt-in collection into `CaptureService.kt`: at most one candidate crop is captured per 3 seconds while a detected candidate exists. Only the detected candidate crop is saved; no full-screen frame is retained by this feature.
- Added the new source file to the GitHub Actions Android build workflow.
- User review labels: SCATTER, NOT_SCATTER, UNSURE. Only confirmed labels are suitable for future dataset export; UNSURE remains excluded from training.
- Important limitations: this v1 is a local human-in-the-loop data collection and review scaffold. It does NOT train a model, update YOLO weights, or improve detection automatically. Candidate regions originate from the existing heuristic detector, so false positives and missed symbols remain possible. The app has not yet been built or tested on-device after these changes.
- Privacy note: collection requires explicit opt-in in the app and stores cropped candidate images locally. User can disable future collection; a delete/export management screen is not yet implemented.
- Next: run CI build on this branch, fix any compile issues, test on device, then add reviewed dataset export and a separate training/validation pipeline. Do not merge to main or describe this as trained AI until verified.
