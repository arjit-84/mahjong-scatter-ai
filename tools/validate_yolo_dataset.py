#!/usr/bin/env python3
"""Validate a YOLO dataset before training TIEX'S Universal AI.

Usage:
  python tools/validate_yolo_dataset.py path/to/data.yaml

This is a data-quality gate, not a model trainer. It deliberately rejects
train/validation overlap and malformed YOLO labels.
"""
from __future__ import annotations

import sys
from pathlib import Path

try:
    import yaml
except ImportError:
    raise SystemExit("Missing dependency: install pyyaml (pip install pyyaml)")

IMAGE_SUFFIXES = {".jpg", ".jpeg", ".png", ".webp"}


def resolve_images(root: Path, entry: str) -> set[Path]:
    path = Path(entry)
    path = path if path.is_absolute() else root / path
    if path.is_dir():
        return {p.resolve() for p in path.rglob("*") if p.suffix.lower() in IMAGE_SUFFIXES}
    if path.is_file() and path.suffix.lower() == ".txt":
        found = set()
        for line in path.read_text(encoding="utf-8").splitlines():
            line = line.strip()
            if not line or line.startswith("#"):
                continue
            p = Path(line)
            if not p.is_absolute():
                p = path.parent / p
            found.add(p.resolve())
        return found
    raise ValueError(f"Dataset entry is not a folder or image-list file: {path}")


def label_for(image: Path) -> Path:
    # Standard Ultralytics layout: .../images/... -> .../labels/.../*.txt
    parts = list(image.parts)
    if "images" not in parts:
        return image.with_suffix(".txt")
    index = len(parts) - 1 - parts[::-1].index("images")
    parts[index] = "labels"
    return Path(*parts).with_suffix(".txt")


def main() -> int:
    if len(sys.argv) != 2:
        print("Usage: python tools/validate_yolo_dataset.py path/to/data.yaml")
        return 2

    yaml_path = Path(sys.argv[1]).resolve()
    if not yaml_path.is_file():
        print(f"ERROR: YAML not found: {yaml_path}")
        return 2

    cfg = yaml.safe_load(yaml_path.read_text(encoding="utf-8")) or {}
    root_value = cfg.get("path", ".")
    root = Path(root_value)
    if not root.is_absolute():
        root = (yaml_path.parent / root).resolve()

    if "train" not in cfg or "val" not in cfg:
        print("ERROR: data.yaml must define both train and val.")
        return 2

    train = resolve_images(root, cfg["train"])
    val = resolve_images(root, cfg["val"])
    if not train or not val:
        print(f"ERROR: empty split (train={len(train)}, val={len(val)}).")
        return 2

    overlap = train & val
    if overlap:
        print(f"ERROR: train/val leakage: {len(overlap)} identical image(s).")
        for p in sorted(overlap)[:10]:
            print(f"  - {p}")
        return 2

    names = cfg.get("names", {})
    valid_ids = set(range(len(names))) if isinstance(names, list) else {int(k) for k in names}
    errors = []
    missing = []
    for image in sorted(train | val):
        label = label_for(image)
        if not label.is_file():
            missing.append((image, label))
            continue
        for line_no, line in enumerate(label.read_text(encoding="utf-8").splitlines(), 1):
            values = line.split()
            if not values:
                continue
            if len(values) != 5:
                errors.append(f"{label}:{line_no}: expected 5 values, got {len(values)}")
                continue
            try:
                cls, x, y, w, h = int(values[0]), *map(float, values[1:])
            except ValueError:
                errors.append(f"{label}:{line_no}: non-numeric label")
                continue
            if cls not in valid_ids:
                errors.append(f"{label}:{line_no}: unknown class id {cls}")
            if not all(0.0 <= v <= 1.0 for v in (x, y, w, h)) or w <= 0 or h <= 0:
                errors.append(f"{label}:{line_no}: box must be normalized to 0..1 with positive size")

    if missing:
        errors.extend(f"missing label: {image} -> {label}" for image, label in missing)
    if errors:
        print(f"ERROR: {len(errors)} dataset issue(s):")
        for item in errors[:50]:
            print(f"  - {item}")
        return 2

    print("PASS: dataset structure and labels are valid.")
    print(f"Train images: {len(train)}")
    print(f"Validation images: {len(val)}")
    print("Reminder: split by independent capture session/game, not adjacent frames.")
    print("Reminder: structural validity does not prove annotation quality or cross-game accuracy.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
