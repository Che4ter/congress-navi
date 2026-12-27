"""Takes away the ragged spots between rows of chairs and tables.

    python3 rows.py

The gaps are so narrow that their colour in the pictures is a mix, which looks like a closed area. It then covers the
gap and leaves a hole in the hall around it. build_pack.py does this too, but this also works without the pictures.
"""
import json
from pathlib import Path

import cv2
import numpy as np

PACK = Path(__file__).resolve().parents[2] / "core/data/src/commonMain/resources/app/congressnavi/core/data/map-pack.json"

# Steps of the shapes and pixels, both per metre.
UNITS, SCALE = 20, 10
LEFT, BOTTOM, WIDTH, HEIGHT = 98, 126, 667, 314

# The widest gap between two rows in metres, and how much of a spot rows and gaps have to cover. Real closed areas have 0.5 at most.
GAP, SHARE = 1.0, 0.7


def points(ring):
    """The corners of a ring of the pack in pixels."""
    steps = np.array(ring, np.float64).reshape(-1, 2).cumsum(0) / UNITS
    return np.round((steps - (LEFT, BOTTOM)) * SCALE).astype(np.int32)


def without_spots(zones, obstacles):
    """The [zones] without rings that lie between the [obstacles]. Both are in the format of the pack."""
    rows = np.zeros((HEIGHT * SCALE, WIDTH * SCALE), np.uint8)
    for group in obstacles:
        for ring in group["rings"]:
            cv2.fillPoly(rows, [points(ring)], 1)
    size = int(GAP * SCALE) + 1
    rows = cv2.morphologyEx(rows, cv2.MORPH_CLOSE, np.ones((size, size), np.uint8))
    # The drawn spots reach a bit over the rows.
    rows = cv2.dilate(rows, np.ones((5, 5), np.uint8))

    def is_spot(ring):
        corners = points(ring)
        x, y, w, h = cv2.boundingRect(corners)
        around = rows[y : y + h, x : x + w]
        mask = np.zeros(around.shape, np.uint8)
        cv2.fillPoly(mask, [corners - (x, y)], 1)
        return around[mask > 0].mean() >= SHARE

    def area(ring):
        """Holes turn the other way round and are below zero, as the pack counts upwards."""
        (x, y) = np.array(ring, np.float64).reshape(-1, 2).cumsum(0).T / UNITS
        return (x * np.roll(y, -1) - np.roll(x, -1) * y).sum() / 2

    # What is really coloured, for example an assembly, stays. Only closed areas and holes are mistakes.
    result = {}
    for name, rings in zones.items():
        if name in ("in", "wall", "stair"):
            result[name] = rings
            continue
        result[name] = [ring for ring in rings if not ((name == "blk" or area(ring) < 0) and is_spot(ring))]
    return result


if __name__ == "__main__":
    pack = json.load(open(PACK))
    for name, floor in pack["floors"].items():
        before = {zone: len(rings) for zone, rings in floor["zones"].items()}
        floor["zones"] = without_spots(floor["zones"], floor["obstacles"])
        print(name, {zone: n - len(floor["zones"][zone]) for zone, n in before.items() if n > len(floor["zones"][zone])})
    json.dump(pack, open(PACK, "w"), separators=(",", ":"))
