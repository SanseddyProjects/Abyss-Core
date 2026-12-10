"""Rebuild the leaf texture with Pixel Art Studio's sprite library."""

import argparse
from pathlib import Path
import sys

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument("studio", type=Path, help="directory containing Pixel Art Studio's scripts")
parser.add_argument("--preview", type=Path)
args = parser.parse_args()
sys.path.insert(0, str(args.studio))
from pixelstudio import Sprite

palette = ["#787f86", "#a9a9ae", "#cfcbd0", "#e7e1df", "#f7f3e8", "#fffdf2"]
tile = Sprite(16, 16, palette=palette)
petal = [
    "  34  ",
    " 4543 ",
    "345543",
    " 3442 ",
    "  12  ",
]
clusters = [(0, 0), (5, -1), (10, 1), (1, 4), (7, 3), (13, 5), (3, 8),
            (9, 8), (-1, 10), (6, 12), (12, 12), (0, 14)]
for index, (ox, oy) in enumerate(clusters):
    for y, row in enumerate(petal):
        for x, color in enumerate(row):
            if color != " ":
                px = x if index % 3 else len(row) - 1 - x
                shade = max(0, int(color) - (index in (3, 8, 10)))
                tile.px((ox + px) % 16, (oy + y) % 16, palette[shade])

for x, y in [(2, 4), (7, 15), (10, 5), (14, 11)]:
    tile.px(x, y, palette[5])
    tile.px((x + 1) % 16, y, palette[4])

root = Path(__file__).resolve().parents[2]
tile.save_png(str(root / "src/main/resources/assets/abyss_core/textures/block/ivory_blossoms.png"))
if args.preview:
    tile.preview(str(args.preview), scale=8)
