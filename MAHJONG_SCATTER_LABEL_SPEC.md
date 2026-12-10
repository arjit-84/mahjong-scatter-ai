# TIEX'S V5 — Visual Label Specification

## Separate game profiles

The two supplied recordings are different games and must not share one Scatter appearance class.

### Mahjong profile

Treat these as two visual variants of the same Mahjong Scatter family:

- `SCATTER_GOLD`: the bright gold/orange glowing special tile with the red-gold character shown in the user's marked reference image.
- `SCATTER_BLACK`: the dark/black tile with gold character/artwork shown in the user's marked reference image. The supplied example is motion-blurred; use it as a visual reference, but do not use a blurry frame as the only clean training example.

Both classes contribute to the combined Mahjong Scatter count. Keep the variant identity in labels/metadata so later evaluation can measure each type separately.

### Starlight Princess profile

- `SCATTER_PRINCESS`: the small red-haired princess symbol with the SCATTER word inside the reel grid.
- Ignore the large animated princess/banner above the reels. It is not a Scatter detection target.

## Annotation rules

1. Draw a tight bounding box around the full visible special-symbol artwork, not the entire reel cell unless the artwork fills the cell.
2. For a partially clipped symbol entering from a reel edge, annotate the visible extent and mark it as a partial/entry example in metadata.
3. Do not label ordinary Mahjong tiles, ordinary Princess gems, banner art, multiplier text, win effects, or decorative gold borders as Scatter.
4. Keep Mahjong and Princess in separate datasets/profile splits. Never infer one game's symbol class from the other.
5. Use negative frames with empty label files; include hard negatives such as gold tile borders, glowing win effects, banner art, and ordinary symbols.
6. Split train/validation/test by recording/session, not adjacent frames from the same spin, to reduce leakage.

## Current implementation status

- The app now has an explicit profile selector for Mahjong and Starlight Princess.
- The selected profile is passed to CaptureService; OCR banner text does not silently change the selected game.
- Mahjong and Princess reel bounds are provisional and require on-device validation.
- The current detector is a heuristic candidate detector, not a trained YOLO model.
- The two visual types are exposed in detector result counters as gold and black Scatter candidates. These are not yet accuracy-validated.
- No trained weights or accuracy metrics are claimed by this specification.
