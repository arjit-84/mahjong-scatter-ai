# Starlight Princess Pachi — profile dataset intake

Status: **intake reviewed; images not yet committed to the repository; model not trained**.

## Game profile
- Displayed game title: Starlight Princess Pachi
- Visual layout in this batch: three reels, three visible symbol positions per reel.
- Scatter appearance: a red-haired princess portrait inside a gold-edged frame, with the word SCATTER printed below the portrait.
- This is a game-specific visual appearance. Do not assume it is visually interchangeable with the Scatter symbols in the first game profile.

## Eight screenshots reviewed
The eight uploaded screenshots are all 688 × 1536 pixels.

| Uploaded image | Label from visible screen |
|---|---|
| 1000939870.jpg | negative — no Scatter visible |
| 1000939869.jpg | positive — princess Scatter visible at lower-left reel position; partially clipped by left screen edge |
| 1000939868.jpg | negative — no Scatter visible |
| 1000939867.jpg | negative — no Scatter visible |
| 1000939865.jpg | positive — princess Scatter visible at lower-left reel position; partially clipped by left screen edge |
| 1000939866.jpg | negative — no Scatter visible |
| 1000939864.jpg | negative — no Scatter visible |
| 1000939871.jpg | positive — fully visible princess Scatter in the center reel, middle position |

## Annotation notes
- Use class 0 = SCATTER for the universal detector, but keep this game profile's visual notes separate.
- There are now three positive examples: two edge-clipped examples and one fully visible, centered example (1000939871.jpg). The centered example is the clearest current reference for the target's full shape. Keep the edge-clipped examples as separate partial-visibility cases.
- The other five screenshots are negative examples for this game's Scatter class. Preserve them as hard negatives; ordinary heart, moon, star, gem, sun and other decorative symbols are not Scatter.
- The visible princess portrait plus its SCATTER lettering is the target. Do not label the red-haired character in the game banner at the top as a Scatter.
- The uploaded image files still need to be placed in this profile's images directory and paired with YOLO label files before this batch can enter training. No fabricated image paths or labels are included here.

## Next collection needed
Collect more screenshots from this same game, including:
1. Scatter fully visible at other reel positions and scales (the centered middle-reel example is now covered);
2. Scatter at different reel positions and visual scales;
3. negative screens with visually bright gold/red symbols but no Scatter;
4. screenshots from a separate play session to reduce near-duplicate leakage between train and validation.

Do not split near-identical consecutive screenshots randomly across train and validation. Keep session identity in the dataset manifest and split by session.
## Critical hard-negative rule: animated/banner princess
- Ignore the large red-haired princess character in the game header/banner, including animation or movement. It is decorative UI artwork, not a reel Scatter.
- Only detect the small reel symbol: the framed princess portrait displayed inside the reel grid with the SCATTER label.
- The visual detector must restrict its search to the reel playfield and exclude the header/banner region from Scatter detections.
- Add screenshots where the large banner princess changes pose or moves while no reel Scatter is present as hard-negative examples. This prevents confusing the animated banner artwork with the actual Scatter symbol.
