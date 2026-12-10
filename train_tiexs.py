#!/usr/bin/env python3
"""Train TIEX'S YOLO Nano Scatter detector after dataset validation."""
from pathlib import Path
import argparse
import yaml
from ultralytics import YOLO

ROOT = Path(__file__).resolve().parent
DATA = ROOT / "dataset" / "data.yaml"

def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--model", default="yolov8n.pt")
    parser.add_argument("--epochs", type=int, default=100)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--batch", type=int, default=8)
    args = parser.parse_args()

    config = yaml.safe_load(DATA.read_text(encoding="utf-8"))
    base = Path(config.get("path", "."))
    if not base.is_absolute():
        base = (ROOT / base).resolve()
    for key in ("train", "val"):
        folder = (base / config[key]).resolve()
        if not folder.is_dir() or not any(folder.rglob("*")):
            raise SystemExit(f"Dataset {key} folder missing or empty: {folder}")
    if config["train"] == config["val"]:
        raise SystemExit("Refusing to train: train and val point to the same folder. Split by capture session.")

    labels = config.get("names", {})
    if not labels or 0 not in labels:
        raise SystemExit("Class 0 SCATTER is required.")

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
        raise SystemExit("Training finished without best.pt")
    trained = YOLO(str(best))
    trained.export(format="tflite", imgsz=args.imgsz)
    print(f"Best weights: {best}")
    print("Export requested: TensorFlow Lite. Validate the exported model on target Android devices before release.")

if __name__ == "__main__":
    main()
