#!/usr/bin/env python3
"""Generates Riff-branded Windows Installer BMP artwork and Linux 256px PNG icon from Riff's exact ribbon geometry."""

from __future__ import annotations

import math
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[2]
WIX_DIR = ROOT / "desktop" / "packaging" / "wix"
PKG_DIR = ROOT / "desktop" / "packaging"

OBSIDIAN = (9, 9, 11)
SURFACE_LIGHT = (250, 250, 252)
ROSE = (244, 91, 154)
VIOLET = (139, 108, 242)
HAIRLINE = (228, 228, 234)


def sample_cubic(p0, p1, p2, p3, steps=40):
    pts = []
    for i in range(1, steps + 1):
        u = i / steps
        v = 1.0 - u
        x = v**3 * p0[0] + 3 * v**2 * u * p1[0] + 3 * v * u**2 * p2[0] + u**3 * p3[0]
        y = v**3 * p0[1] + 3 * v**2 * u * p1[1] + 3 * v * u**2 * p2[1] + u**3 * p3[1]
        pts.append((x, y))
    return pts


def ribbon_polygons():
    # Exact viewport 108x108 coordinates from desktop AppIcon.kt / scripts/appearance/generate_icons.py
    top_curves = [
        ((27.0, 49.0), (37.0, 57.0), (43.0, 41.0), (51.0, 34.0)),
        ((51.0, 34.0), (61.0, 25.0), (71.0, 30.0), (78.0, 41.0)),
        ((78.0, 41.0), (66.0, 34.0), (61.0, 43.0), (53.0, 51.0)),
        ((53.0, 51.0), (43.0, 61.0), (34.0, 60.0), (27.0, 49.0)),
    ]
    bot_curves = [
        ((29.0, 64.0), (41.0, 73.0), (47.0, 59.0), (55.0, 52.0)),
        ((55.0, 52.0), (66.0, 41.0), (76.0, 46.0), (81.0, 56.0)),
        ((81.0, 56.0), (68.0, 49.0), (64.0, 63.0), (56.0, 70.0)),
        ((56.0, 70.0), (46.0, 80.0), (36.0, 76.0), (29.0, 64.0)),
    ]
    polys = []
    for curves in (top_curves, bot_curves):
        pts = [curves[0][0]]
        for c in curves:
            pts.extend(sample_cubic(*c, steps=36))
        polys.append(pts)
    return polys


def draw_ribbons(draw: ImageDraw.ImageDraw, cx: float, cy: float, size: float, color):
    scale = (size / 108.0) * 0.90
    for poly in ribbon_polygons():
        mapped = [(cx + (x - 54.0) * scale, cy + (y - 54.0) * scale) for x, y in poly]
        draw.polygon(mapped, fill=color)


def draw_glow(img: Image.Image, cx: float, cy: float, radius: float, color, peak_alpha: float):
    w, h = img.size
    overlay = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = overlay.load()
    x0 = max(0, int(cx - radius))
    x1 = min(w, int(cx + radius) + 1)
    y0 = max(0, int(cy - radius))
    y1 = min(h, int(cy + radius) + 1)
    r2 = radius * radius
    cr, cg, cb = color
    for y in range(y0, y1):
        dy = y - cy
        dy2 = dy * dy
        for x in range(x0, x1):
            dx = x - cx
            d2 = dx * dx + dy2
            if d2 < r2:
                t = 1.0 - math.sqrt(d2) / radius
                a = int(255 * peak_alpha * (t * t))
                if a > 0:
                    px[x, y] = (cr, cg, cb, a)
    return Image.alpha_composite(img, overlay)


def generate_dialog_bmp(path: Path):
    # WiX standard WixUIDialogBmp: 493 x 312, left 164px artwork column, right 329px light panel for black text
    ss = 2
    w, h = 493 * ss, 312 * ss
    side_w = 164 * ss
    img = Image.new("RGBA", (w, h), (*SURFACE_LIGHT, 255))
    draw = ImageDraw.Draw(img)
    draw.rectangle([0, 0, side_w - 1, h - 1], fill=(*OBSIDIAN, 255))

    # Subtle ambient rose + violet glows confined to the dark sidebar
    side = Image.new("RGBA", (side_w, h), (*OBSIDIAN, 255))
    side = draw_glow(side, side_w * 0.35, h * 0.36, side_w * 0.95, ROSE, 0.42)
    side = draw_glow(side, side_w * 0.78, h * 0.72, side_w * 0.85, VIOLET, 0.34)
    img.paste(side, (0, 0))

    draw = ImageDraw.Draw(img)
    # Crisp vertical rose-to-violet accent separator on edge of dark panel
    for y in range(h):
        t = y / max(1, h - 1)
        c = tuple(int(ROSE[i] + (VIOLET[i] - ROSE[i]) * t) for i in range(3))
        draw.line([(side_w - 2, y), (side_w - 1, y)], fill=(*c, 220))

    # Rounded icon badge + Riff twin ribbons centered in dark sidebar
    badge = 92 * ss
    bx = (side_w - badge) / 2
    by = (h - badge) / 2 - 14 * ss
    draw.rounded_rectangle(
        [bx, by, bx + badge, by + badge],
        radius=22 * ss,
        fill=(18, 18, 26, 235),
        outline=(255, 255, 255, 36),
        width=ss,
    )
    draw_ribbons(draw, side_w / 2, by + badge / 2, badge * 0.92, (*ROSE, 255))

    final = img.resize((493, 312), Image.Resampling.LANCZOS).convert("RGB")
    final.save(path, format="BMP")


def generate_banner_bmp(path: Path):
    # WiX standard WixUIBannerBmp: 493 x 58, clean light left area for black titles, right Riff badge
    ss = 2
    w, h = 493 * ss, 58 * ss
    img = Image.new("RGBA", (w, h), (*SURFACE_LIGHT, 255))
    draw = ImageDraw.Draw(img)

    # Subtle bottom hairline with rose-violet accent at right
    draw.rectangle([0, h - ss, w, h], fill=(*HAIRLINE, 255))
    accent_x0 = w - 120 * ss
    for x in range(accent_x0, w):
        t = (x - accent_x0) / max(1, w - accent_x0)
        c = tuple(int(VIOLET[i] + (ROSE[i] - VIOLET[i]) * t) for i in range(3))
        draw.line([(x, h - 2 * ss), (x, h)], fill=(*c, 255))

    # Right-aligned Riff obsidian icon badge
    badge = 38 * ss
    bx = w - badge - 14 * ss
    by = (h - badge) / 2
    draw.rounded_rectangle([bx, by, bx + badge, by + badge], radius=9 * ss, fill=(*OBSIDIAN, 255))
    draw_ribbons(draw, bx + badge / 2, by + badge / 2, badge * 0.96, (*ROSE, 255))

    final = img.resize((493, 58), Image.Resampling.LANCZOS).convert("RGB")
    final.save(path, format="BMP")


def generate_linux_icon_png(path: Path):
    ss = 4
    px = 256 * ss
    img = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    radius = int(px * (24.0 / 108.0))
    draw.rounded_rectangle([0, 0, px - 1, px - 1], radius=radius, fill=(*OBSIDIAN, 255))
    # Subtle inner atmospheric tint + exact Rose ribbons
    draw_ribbons(draw, px / 2, px / 2, px, (*ROSE, 255))
    final = img.resize((256, 256), Image.Resampling.LANCZOS)
    final.save(path, format="PNG")


if __name__ == "__main__":
    WIX_DIR.mkdir(parents=True, exist_ok=True)
    generate_dialog_bmp(WIX_DIR / "riff-dialog.bmp")
    generate_banner_bmp(WIX_DIR / "riff-banner.bmp")
    generate_linux_icon_png(PKG_DIR / "riff.png")
    print("Generated WiX branding BMPs and Linux PNG icon.")
