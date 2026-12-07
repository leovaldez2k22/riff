#!/usr/bin/env python3
"""Compare redesign-v2 gallery renders against locked 1920x1080 PNGs.

Usage:
    python -I scripts/desktop/redesign/compare.py [NAME ...]

Writes to artifacts/desktop/gallery/redesign-v2/compare/:
  - NAME-side.png   (locked and render side by side, labelled)
  - NAME-blend.png  (50/50 blend)
  - NAME-edges.png  (FIND_EDGES: locked in cyan, render in red; overlap in white)
"""
from __future__ import annotations

import argparse
from pathlib import Path
import sys
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[3]
LOCKED_DIR = ROOT / "docs" / "desktop" / "redesign-v2"
GALLERY_DIR = ROOT / "artifacts" / "desktop" / "gallery" / "redesign-v2"
COMPARE_DIR = GALLERY_DIR / "compare"


def load_label_font(size: int = 24):
    candidates = [
        ROOT / "app" / "src" / "main" / "res" / "font" / "sf_pro_display_bold.otf",
        Path(r"C:\Windows\Fonts\segoeui.ttf"),
    ]
    for path in candidates:
        if path.is_file():
            try:
                return ImageFont.truetype(str(path), size)
            except OSError:
                pass
    return ImageFont.load_default()


def compare_pair(name: str, locked_path: Path, render_path: Path, out_dir: Path, font) -> tuple[float, Path, Path, Path]:
    locked = Image.open(locked_path).convert("RGB")
    render = Image.open(render_path).convert("RGB")
    if render.size != locked.size:
        render_matched = render.resize(locked.size, Image.Resampling.LANCZOS)
    else:
        render_matched = render

    w, h = locked.size
    header_h = 44
    side = Image.new("RGB", (w * 2 + 8, h + header_h), (18, 18, 22))
    side.paste(locked, (0, header_h))
    side.paste(render_matched, (w + 8, header_h))
    draw = ImageDraw.Draw(side)
    draw.text((16, 8), f"LOCKED: {name} ({locked.size[0]}x{locked.size[1]})", fill=(93, 202, 165), font=font)
    draw.text((w + 24, 8), f"APP RENDER: {name} ({render.size[0]}x{render.size[1]})", fill=(255, 94, 172), font=font)
    side_path = out_dir / f"{name}-side.png"
    side.save(side_path)

    blend = Image.blend(locked, render_matched, 0.5)
    blend_path = out_dir / f"{name}-blend.png"
    blend.save(blend_path)

    e_locked = locked.convert("L").filter(ImageFilter.FIND_EDGES)
    e_render = render_matched.convert("L").filter(ImageFilter.FIND_EDGES)
    edges = Image.merge("RGB", (e_render, e_locked, e_locked))
    edges_path = out_dir / f"{name}-edges.png"
    edges.save(edges_path)

    diff = ImageChops.difference(e_locked, e_render)
    hist = diff.histogram()
    edge_mad = sum(i * hist[i] for i in range(256)) / (w * h)
    return edge_mad, side_path, blend_path, edges_path


def main(argv: list[str]) -> int:
    parser = argparse.ArgumentParser(description="Compare redesign-v2 gallery renders against locked PNGs.")
    parser.add_argument("names", nargs="*", help="Optional render stems (without .png) to compare.")
    parser.add_argument("--gallery-dir", type=Path, default=GALLERY_DIR)
    parser.add_argument("--locked-dir", type=Path, default=LOCKED_DIR)
    parser.add_argument("--out-dir", type=Path, default=None)
    args = parser.parse_args(argv)

    gallery_dir: Path = args.gallery_dir
    locked_dir: Path = args.locked_dir
    out_dir: Path = args.out_dir or (gallery_dir / "compare")
    out_dir.mkdir(parents=True, exist_ok=True)

    if args.names:
        candidates = [gallery_dir / f"{n.removesuffix('.png')}.png" for n in args.names]
    else:
        candidates = sorted(p for p in gallery_dir.glob("*.png") if "@" not in p.stem)

    font = load_label_font()
    compared = 0
    for render_path in candidates:
        if not render_path.is_file():
            continue
        name = render_path.stem
        locked_path = locked_dir / f"{name}.png"
        if not locked_path.is_file():
            continue
        edge_mad, side_p, blend_p, edges_p = compare_pair(name, locked_path, render_path, out_dir, font)
        print(
            f"{name}  edge_mad={edge_mad:.4f}  "
            f"side={side_p.relative_to(ROOT).as_posix()}  "
            f"blend={blend_p.relative_to(ROOT).as_posix()}  "
            f"edges={edges_p.relative_to(ROOT).as_posix()}"
        )
        compared += 1

    if compared == 0:
        print("No matching locked/render pairs found.", file=sys.stderr)
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main(sys.argv[1:]))
