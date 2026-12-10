# TIEX'S UNIVERSAL AI — YOLO Dataset Audit (10 Dec 2026)

## Verified current draft

The archived training kit and YOLO dataset draft were recovered from the user's Library and inspected.

- 9 gameplay screenshots are present.
- 9 SCATTER bounding boxes are present across 6 screenshots.
- 3 screenshots are negative-only (no SCATTER labels).
- Both approved visual designs are intended to share class ID 0: `SCATTER`.
- The starter training script uses Ultralytics `yolov8n.pt` (nano-sized YOLO).
- The draft's `data.yaml` points both `train` and `val` to `images/train`.

## Do not train/report metrics from this draft as-is

The annotations are manually estimated and need image-by-image review. The screenshots are a small, closely related set from one game/session, so they do not establish cross-game generalization. The validation folder is not independent; using the current YAML would leak training images into validation and produce misleading metrics.

No trained weights, validation metrics, exported mobile model, or Android YOLO integration are confirmed by this audit.

## Universal AI dataset strategy

Keep one shared detection engine and one shared core class for the agreed Scatter designs, but organize collection and evaluation by game profile:

1. Record the game/profile identity and capture session for every source image.
2. Include varied screen layouts, symbol sizes, positions, animation frames, brightness, and visual themes.
3. Add hard negatives: WILD, ordinary tiles, gold-highlighted tiles, background dragons/ornaments, and similar decorative icons.
4. Split train/validation/test by independent capture session (and preferably by game for cross-game evaluation); never split adjacent frames from the same session across sets.
5. Report precision, recall, false positives per minute, and on-device latency per game profile. Do not claim universal accuracy from Mahjong-only results.
6. Train and compare a nano-sized YOLO model, then export to a mobile-compatible format only after validation and Android operator/runtime compatibility checks.

## Next gate

The present nine screenshots are only a bootstrap dataset. Before credible training, add independently captured gameplay from multiple games and review all boxes. A game profile may be marked supported only after it passes its own held-out validation and on-device test.

## Runtime behavior

Detection may trigger a visual/audio/haptic alert only after the object is visibly present and confidence has passed temporal checks. It must not claim to predict hidden RNG outcomes, automatically spin, place bets, or tap game controls.
