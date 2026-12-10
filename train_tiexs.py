#!/usr/bin/env python3
"""Train TIEX'S YOLO Nano Scatter detector after dataset validation."""
from pathlib import Path
import argparse
import subprocess
import sys

import yaml
from ultralytics import YOLO

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "dataset" / "data.yaml"
VALIDATOR = ROOT / "tools" / "validate_yolo_dataset.py"


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="yolov8n.pt")
    parser.add_argument("--epochs", type=int, default=100)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--batch", type=int, default=8)
    args = parser.parse_args()

    if not DATA.is_file():
        raise SystemExit(f"Dataset config not found: {DATA}")
    if not VALIDATOR.is_file():
        raise SystemExit(f"Dataset validator not found: {VALIDATOR}")

    # Run the same strict checks documented for manual dataset validation.
    subprocess.run(
        [sys.executable, str(VALIDATOR), str(DATA)],
        cwd=ROOT,
        check=True,
    )

    config = yaml.safe_load(DATA.read_text(encoding="utf-8")) or {}
    dataset_root = Path(config.get("path", "."))
    if not dataset_root.is_absolute():
        dataset_root = (DATA.parent / dataset_root).resolve()

    split_dirs = {}
    for split in ("train", "val"):
        entry = Path(config[split])
        folder = entry if entry.is_absolute() else dataset_root / entry
        folder = folder.resolve()
        if not folder.is_dir():
            raise SystemExit(f"Dataset {split} folder missing: {folder}")
        split_dirs[split] = folder

    if split_dirs["train"] == split_dirs["val"]:
        raise SystemExit(
            "Refusing to train: train and val resolve to the same folder. "
            "Split by independent capture session."
        )

    names = config.get("names", {})
    class_zero = names.get(0, names.get("0")) if isinstance(names, dict) else (
        names[0] if names else None
    )
    if class_zero != "SCATTER":
        raise SystemExit("Class 0 must be named SCATTER.")

    model = YOLO(args.model)
    results = model.train(
        data=str(DATA),
        epochs=args.epochs,
        imgsz=args.imgsz,
        batch=args.batch,
        project=str(ROOT / "runs"),
        name="tiexs_yolo_nano",
        pretrained=True,
    )

    best = Path(results.save_dir) / "weights" / "best.pt"
    if not best.is_file():
        raise SystemExit(f"Training finished without best.pt: {best}")

    trained = YOLO(str(best))
    exported = trained.export(format="tflite", imgsz=args.imgsz)
    print(f"Best weights: {best}")
    print(f"TFLite export: {exported}")
    print(
        "Next: validate the exported model on independent game captures "
        "and target Android devices before enabling live markers."
    )


if __name__ == "__main__":
    main()
