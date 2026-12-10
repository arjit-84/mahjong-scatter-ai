# TIEX'S Universal AI — Dataset Collection Protocol

## Purpose

Build a reliable visual detector for multiple games using a shared YOLO engine and game-specific validation profiles. The first shared object class is `SCATTER`, covering both agreed designs:
- red/orange glowing round-medallion symbol;
- black dragon surrounding a gold center.

A shared class does not mean the model is already universal. Each game profile must pass its own held-out evaluation before being marked supported.

## Current baseline (10 Dec 2026)

The recovered draft contains 9 screenshots from one Mahjong-style game session, with 9 manually estimated Scatter boxes across 6 images and 3 negative-only images. These are bootstrap examples only. They are not enough to demonstrate generalization across games, and their labels still need manual visual review.

The draft's train and validation paths point to the same images. Do not train for reported metrics or publish accuracy from that configuration.

## How to collect each new batch

For each game, collect screenshots from multiple independent sessions. Keep a short text/CSV manifest with:
- `image_file`
- `game_profile` (game title/version or a neutral profile ID)
- `session_id` (new ID for each independent play/capture session)
- `capture_note` (e.g. idle board, animation start, symbol partly obscured, no Scatter)
- `split` (assign only after sessions are grouped)

Capture examples with:
1. both Scatter designs, when present;
2. different symbol sizes, board positions, brightness, and animation phases;
3. partially occluded or transitional frames, if they occur naturally;
4. hard negatives: ordinary tiles, WILD, gold-highlighted tiles, background dragons, ornate icons, and other lookalikes;
5. clean no-Scatter screens.

Avoid collecting adjacent near-identical frames as if they were independent samples. Do not include personal messages, account details, balances, or other private screen content.

## Annotation rules

- Use YOLO normalized boxes: `class_id x_center y_center width height`.
- Class ID 0 is `SCATTER` only.
- Enclose the visible Scatter object tightly, including the recognizable medallion/symbol, not unrelated UI.
- For negative-only images, create an empty matching label text file.
- If the object is ambiguous or only a fragment with insufficient visual evidence, flag it for review rather than guessing.
- Review every box on top of its original image before training.

## Split rules

Split by independent `session_id`, not by random image:
- training sessions: model learning;
- validation sessions: threshold/model selection;
- test sessions: final untouched evaluation.

For cross-game claims, keep at least one entire game profile out of training and use it only as a cross-game generalization test. If a new game needs fine-tuning, report that separately as profile-adapted performance.

Never place images from the same capture session in more than one split. Never use the same image in train and validation. Never use validation/test data to tune labels after the final evaluation without creating a new holdout.

## Required evaluation per profile

Record:
- precision and recall;
- false positives per minute on negative gameplay;
- missed Scatter examples, especially early/partial appearances;
- confidence threshold and temporal confirmation settings;
- inference latency and alert latency on the target Android phone.

Do not report only mAP. The practical alert must be fast without producing excessive false alarms. A profile is marked supported only after its own independent validation and on-device test.

## Model and runtime plan

Selected initial model direction: nano-sized YOLO detector. Compare a supported lightweight YOLO version and export only after the exact model/runtime path is validated. Android deployment target is a mobile-compatible runtime (TFLite/LiteRT or ONNX Runtime, selected after operator and device benchmarking).

The app may alert only after visible evidence is detected and confidence/temporal checks pass. It cannot infer hidden RNG state or predict future outcomes. No automated spins, bets, or game-control taps.

## Next collection milestone

Add at least two more distinct game profiles and multiple independent capture sessions per profile before claiming cross-game support. Include positive and negative examples for each. Review annotations before creating non-overlapping train/validation/test splits.
