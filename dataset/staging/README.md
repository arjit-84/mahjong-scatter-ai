# Starlight Princess Pachi — annotation review

Status: provisional staging only. Do not train or ship a model from this batch yet.

## Screenshot inventory

| Screenshot | Label state | Review note |
|---|---|---|
| 1000939871.jpg | one class-0 box | Full Scatter in center reel, middle row |
| 1000939869.jpg | one class-0 box | Scatter clipped by left screen edge |
| 1000939865.jpg | one class-0 box | Scatter clipped by left screen edge |
| 1000939870.jpg | empty label | No Scatter in reel grid |
| 1000939867.jpg | empty label | No Scatter in reel grid |
| 1000939866.jpg | empty label | No Scatter in reel grid |
| 1000939868.jpg | empty label | No Scatter in reel grid |
| 1000939864.jpg | empty label | No Scatter in reel grid |

## Label policy

- Class 0 is `SCATTER`.
- Label the small red-haired princess portrait with the SCATTER word inside the reels.
- Do not label the large animated princess artwork in the header.
- Do not label the small banner thumbnail or text.
- Ordinary heart, moon, star, sun, and gem symbols are negatives.
- For partially clipped objects, label only the visible object extent.

## Current limitations

- Coordinates are manually estimated first-pass boxes; review them against the original image before training.
- This batch is not known to represent independent capture sessions. It must not be split randomly into train/validation.
- Original JPG files are in the user-downloadable staging ZIP; this repository folder currently contains label text and documentation, not the JPG bytes.
- No trained weights, TFLite model, or measured precision/recall exists yet.
