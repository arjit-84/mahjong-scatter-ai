# TIEX'S YOLO Nano training scaffold

This is a training scaffold, not a trained model. No `best.pt`, TFLite model, or accuracy claim is included.

## Requirements
Python 3.10+ recommended. Install with `pip install -r requirements.txt`.

## Dataset layout
```
dataset/
  data.yaml
  images/
    train/
    val/
  labels/
    train/
    val/
```

Use YOLO text labels: `class_id x_center y_center width height`, normalized to 0..1. Class 0 is SCATTER. Include empty label files for genuine negative images. Keep near-duplicate frames from the same capture session in one split only.

## Train
```bash
python train_tiexs.py --model yolov8n.pt --epochs 100 --imgsz 640 --batch 8
```

The script refuses to train when train and validation point to the same folder. It exports a TensorFlow Lite model after training. The Android app still needs a TFLite inference adapter, tested model asset, and measured confidence threshold before YOLO can drive live markers.

For Starlight Princess, label only the small SCATTER symbol inside the reel grid. Never label the large animated princess banner. The UI marker should be drawn from YOLO's returned bounding box, not from a fixed screen coordinate.
