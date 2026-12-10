# TIEX'S V5 — Visual AI Dataset & Training Plan

## Status
- Current Android detector: heuristic image detector (color, size, ornament cues) with temporal stabilization.
- A trained visual model is **not yet included**.
- The Android build currently succeeds, but build success is not evidence of model accuracy.
- This document defines the data and validation work required before calling visual recognition production-ready.

## Selected model direction
- Selected direction: a lightweight YOLO object detector (nano-size model) for the first on-device visual recognition model.
- The model will detect the agreed unified `SCATTER` class; hard negatives remain essential during annotation and evaluation.
- Android deployment target: export to a mobile-compatible format (prefer TensorFlow Lite / LiteRT after checking operator compatibility and device performance).
- Visual tracking and temporal confidence filtering are post-detection stages; they do not replace the trained detector.
- This is an architecture decision only. No YOLO training run, trained weights, export, Android integration, or accuracy result is claimed yet.

## Game-specific detection regions and hard negatives
- Detection must be restricted to the active reel/board region for each game profile; decorative headers, banners, logos, and animated characters outside the playfield are excluded.
- For the `Starlight Princess Pachi` profile, the large animated red-haired princess in the top banner is a hard negative and must never trigger a Scatter detection.
- In that profile, the target is only the smaller framed princess portrait with the SCATTER lettering when it appears inside the reel grid.
- Add banner-animation-only screenshots as negative training/evaluation examples. Test false positives while the banner character changes pose or moves.
- Keep per-game region-of-interest coordinates configurable; do not hard-code one game's screen coordinates as universal across resolutions or games.

## Recognition target
Treat the two agreed Scatter appearances as one class:
- `SCATTER`: either of the two agreed visual designs, including changes in glow, animation frame, scale, and partial obstruction.
- `OTHER`: every non-Scatter symbol and decorative element.
- `UNCERTAIN`: ambiguous/cropped/blurred examples. Keep these out of the initial training set until reviewed.

The model should detect visible symbols only. It must not claim to predict spins, outcomes, RNG state, or future game events.

## Image collection checklist
Collect screenshots from games the user is authorized to view. Include:
- Both Scatter designs and multiple animation frames.
- Different game themes, symbol sizes, resolutions, brightness, and backgrounds.
- Scatter near board edges and partially obscured examples.
- Hard negatives: gold emblems, wild symbols, bonus icons, glowing letters, dragons, coins, and other symbols that resemble Scatter.
- Screens with no Scatter at all.

Do not collect or retain passwords, payment details, account identifiers, personal messages, or other unrelated private screen content. Crop to the game board before sharing whenever possible.

## Annotation rules
For an object-detection model, draw a tight bounding box around each visible Scatter symbol and label it `SCATTER`. Do not label look-alike symbols as Scatter. Screens with no Scatter should have an empty annotation file. Mark heavily cropped or genuinely ambiguous objects as `UNCERTAIN` and exclude them from the first training pass.

## Initial dataset target
These are planning targets, not a claim that the dataset already exists:
- First pilot: at least 300 reviewed Scatter instances and 500 hard-negative symbol instances.
- Broader validation: add examples from several distinct games/themes and sessions.
- Split by game/session, not by adjacent video frame: 70% train, 15% validation, 15% test. This reduces near-duplicate leakage.

If the pilot set is too small or too repetitive, collect more examples instead of claiming reliable accuracy.

## Training and Android integration
1. Review labels and remove duplicates/ambiguous examples.
2. Train a lightweight object detector suitable for Android.
3. Evaluate precision, recall, false positives per screenshot, and performance by game/theme on a held-out test set.
4. Export to a mobile format supported by the Android app (prefer TensorFlow Lite; confirm operator compatibility and model size).
5. Integrate the model behind a detector interface; retain the current heuristic only as a clearly marked fallback during testing.
6. Test on the target phone with real screenshots and different screen sizes before release.

## Release gate
Do not describe the model as final or accurate until:
- The held-out test set has been evaluated.
- False positives on hard-negative symbols have been reviewed.
- The model runs on-device without destabilizing screen capture.
- The app reports uncertainty rather than forcing a Scatter result when confidence is low.

## Current next input needed
A reviewed set of representative screenshots is needed to start annotation. The initial nine screenshots mentioned in the project checkpoint must be recovered and reviewed; they are not assumed to be present in this repository.
