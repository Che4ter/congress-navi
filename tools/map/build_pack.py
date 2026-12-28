"""Builds the map that comes with the app. See README.md for the inputs.

    python3 build_pack.py WORK

Traces the shapes of the floors, turns the floors into a grid to walk on and writes the result into :core:data.
The links between the floors, the closed and the open places are kept as they are in the pack.
"""
import base64
import json
import sys
import zlib
from concurrent.futures import ProcessPoolExecutor
from pathlib import Path

import cv2
import numpy as np

from rows import without_spots

RESOURCES = Path(__file__).resolve().parents[2] / "core/data/src/commonMain/resources/app/congressnavi/core/data"

# The part of the c3nav map that the pictures show, in metres.
LEFT, TOP = 98, 440
CELL, WIDTH, HEIGHT = 0.5, 1334, 628
# Shapes are stored in steps of 5 cm.
UNITS = 20

GROUND, FIRST = 2, 214

# How far a line may be off, in metres. Less shows the steps of the pixels in slanted walls, more bends round ones.
SMOOTH = 0.12

# The biggest table and the smallest courtyard, in square metres.
TABLE, COURTYARD = 20, 200

# floor: picture, pixels per metre
FLOORS = {2: ("floor-2.webp", 8), 213: ("floor-213.png", 8), 214: ("floor-214.webp", 8), 215: ("floor-215.png", 8), 216: ("floor-216.png", 8)}

# Ways through walls, tables or closed areas that the pictures do not show, floor: (x, y) from and to in metres.
# They come from routes of c3nav, unless it says something else.
DOORS = {
    2: [(253.2, 175.3, 257.6, 169.2), (429.2, 170.0, 424.6, 166.8)],  # to the southeast corner outside, room 287
    # press room, then the door from the stairs in hall B7 to the VOC helpdesk, which is only drawn
    213: [(251.8, 298.3, 249.1, 298.2), (249.1, 298.2, 248.5, 299.2), (422.2, 176.9, 424.0, 175.2)],
    215: [(235.1, 357.8, 233.3, 360.2), (205.4, 325.1, 207.2, 326.4)],  # press club, WC
}

# What the colours of c3nav mean. Names that appear twice have two shades.
COLOURS = [
    ("out", "#dcdcdc"), ("floor", "#efefef"), ("asm", "#e6e6e6"), ("tab", "#b7b7b7"), ("blk", "#aaaaaa"), ("tab", "#cccccc"),
    ("help", "#ffb0af"), ("hall", "#d3ccff"), ("bar", "#d3abe3"), ("bar", "#e5b9f6"), ("sos", "#a0f998"), ("prj", "#ffddba"),
    ("shop", "#99ceff"), ("food", "#c9eddb"), ("aid", "#e7514d"), ("angel", "#f8ba40"), ("lift", "#00ffff"), ("wc", "#fdf0c3"),
]
NAMES = list(dict.fromkeys(name for name, _ in COLOURS))


def rgb(colour):
    return np.array([int(colour[i : i + 2], 16) for i in (1, 3, 5)], np.int16)


def rings(mask, scale, tolerance, smallest):
    """Smooths the edges of the pixels, then follows them. Holes are rings of their own."""
    soft = cv2.resize(mask.astype(np.uint8) * 255, None, fx=2, fy=2, interpolation=cv2.INTER_LINEAR)
    soft = cv2.GaussianBlur(soft, (0, 0), 1.6)
    contours, _ = cv2.findContours((soft > 118).astype(np.uint8), cv2.RETR_CCOMP, cv2.CHAIN_APPROX_NONE)
    result = []
    for contour in contours:
        if abs(cv2.contourArea(contour)) / (4 * scale * scale) < smallest:
            continue
        points = cv2.approxPolyDP(contour, tolerance * 2 * scale, True)[:, 0, :]
        if len(points) < 3:
            continue
        result.append([
            value
            for x, y in points
            for value in (round((LEFT + (x + 0.5) / (2 * scale)) * UNITS), round((TOP - (y + 0.5) / (2 * scale)) * UNITS))
        ])
    return result


def load(work, floor):
    """The picture of a floor and its pixels per metre."""
    file, scale = FLOORS[floor]
    im = cv2.imread(f"{work}/{file}")[:, :, ::-1].astype(np.int16)
    return (im if floor == GROUND else without_floors_below(work, im, scale)), scale


def fill_holes(mask, smallest):
    """Fills what is smaller than [smallest] pixels."""
    _, labels, stats, _ = cv2.connectedComponentsWithStats(1 - mask)
    mask[(stats[:, cv2.CC_STAT_AREA] < smallest)[labels]] = 1


def without_floors_below(work, im, scale):
    """c3nav shows the floors below through every gap, only darker. Their tables and floors would look like walls up here."""
    outside = np.abs(im - rgb("#dcdcdc")).max(2) < 8
    rooms = cv2.morphologyEx(((im.max(2) > 212) & ~outside).astype(np.uint8), cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
    rooms = cv2.morphologyEx(rooms, cv2.MORPH_CLOSE, np.ones((scale + 1, scale + 1), np.uint8))
    # Tables and pillars leave small holes, a view down to the hall leaves a big one.
    fill_holes(rooms, TABLE * scale * scale)
    rooms = cv2.dilate(rooms, np.ones((scale + 1, scale + 1), np.uint8)) > 0
    first, _ = FLOORS[FIRST]
    building = np.abs(cv2.imread(f"{work}/{first}").astype(np.int16) - 0xDC).max(2) >= 6
    building = cv2.resize(building.astype(np.uint8), (im.shape[1], im.shape[0]), interpolation=cv2.INTER_NEAREST)
    building = cv2.morphologyEx(building, cv2.MORPH_OPEN, np.ones((scale, scale), np.uint8))
    fill_holes(building, COURTYARD * scale * scale)
    facade = building > cv2.erode(building, np.ones((3, 3), np.uint8), iterations=scale // 4)
    # What is left of the building is closed. That is how c3nav shows it where there is nothing below.
    result = np.where(building[:, :, None] > 0, rgb("#aaaaaa"), rgb("#dcdcdc"))
    result[facade] = rgb("#606060")
    return np.where(rooms[:, :, None], im, result)


def thin_lines(im):
    """Walls that are only a pixel wide take on the colour of the room, so they count if they are much darker than it."""
    dark = im.min(2).astype(np.uint8)
    around = cv2.morphologyEx(dark, cv2.MORPH_CLOSE, np.ones((7, 7), np.uint8))
    return (around.astype(np.int16) - dark > 45) & (im.mean(2) < 172) & (im.max(2) < 200)


def trace(args):
    work, floor = args
    im, scale = load(work, floor)
    best = np.full(im.shape[:2], 1e9, np.float32)
    kind = np.zeros(im.shape[:2], np.uint8)
    for name, colour in COLOURS:
        distance = ((im - rgb(colour)).astype(np.float32) ** 2).sum(2)
        closer = distance < best
        best[closer] = distance[closer]
        kind[closer] = NAMES.index(name)
    wall = (im.mean(2) < 150) & (im.max(2) - im.min(2) < 30)
    # Down here such lines are the edges of tables.
    if floor not in (GROUND, FIRST):
        wall |= thin_lines(im)
    # Walls and tables get the colour around them. Tables come from the geometry instead.
    unknown = wall | (kind == NAMES.index("tab"))
    known = (~unknown).astype(np.uint8)
    _, labels = cv2.distanceTransformWithLabels(1 - known, cv2.DIST_L2, 5, labelType=cv2.DIST_LABEL_PIXEL)
    around = np.zeros(labels.max() + 1, np.uint8)
    around[labels[known > 0]] = kind[known > 0]
    kind = cv2.medianBlur(around[labels], 9)

    zones = {"in": rings(kind != NAMES.index("out"), scale, SMOOTH, 1.5)}
    for name in NAMES:
        if name in ("out", "floor", "tab"):
            continue
        shapes = rings(kind == NAMES.index(name), scale, SMOOTH, 3 if name == "asm" else 1.0)
        if shapes:
            zones[name] = shapes
    zones["wall"] = rings(cv2.dilate(wall.astype(np.uint8), np.ones((3, 3), np.uint8)) > 0, scale, SMOOTH, 0.12)
    return floor, zones


def walkable(work, floor):
    im, scale = load(work, floor)
    size = int(scale * CELL)
    grey, colour = im.mean(2), im.max(2) - im.min(2)

    def near(value, reach):
        return np.abs(im - value).max(2) < reach

    # Walls are dark, tables and closed areas have their own greys, and 220 is outside.
    blocked = ((grey < 146) & (colour < 26)) | near(183, 10) | near(204, 10) | near(170, 10) | near(220, 4)
    h, w = blocked.shape[0] // size, blocked.shape[1] // size
    share = blocked[: h * size, : w * size].reshape(h, size, w, size).mean((1, 3))
    free = (share < 0.3)[:HEIGHT, :WIDTH]
    assert free.shape == (HEIGHT, WIDTH), free.shape
    free = free.astype(np.uint8)
    for x1, y1, x2, y2 in DOORS.get(floor, []):
        ends = [(int((x - LEFT) / CELL), int((TOP - y) / CELL)) for x, y in ((x1, y1), (x2, y2))]
        cv2.line(free, *ends, 1, thickness=3)
    return base64.b64encode(zlib.compress(np.packbits(free).tobytes(), 9)).decode()


def hall_label(place):
    """Only areas that fill a hall need the settings of their label, see PlaceParser.kt."""
    label = place["locationtype"] == "area" and place.get("effective_label_settings") or {}
    return {"effective_label_settings": {"max_zoom": label["max_zoom"]}} if label.get("max_zoom", 10) < 2 else {}


def main(work):
    def read(name):
        return json.load(open(f"{work}/{name}"))

    levels = read("levels.json")
    base = {x["id"]: x["on_top_of"] or x["id"] for x in levels}
    space_floor = {x["id"]: base[x["level"]] for x in read("spaces.json")}

    with ProcessPoolExecutor() as pool:
        floors = dict(pool.map(trace, [(work, floor) for floor in FLOORS]))
    for stair in read("stairs.json"):
        if stair["space"] in space_floor and stair.get("geometry"):
            line = [round(v * UNITS) for point in stair["geometry"]["coordinates"] for v in point]
            floors[space_floor[stair["space"]]].setdefault("stair", []).append(line)

    def deltas(ring):
        """The first point is absolute, all others are relative to the one before."""
        return [ring[i] - (ring[i - 2] if i > 1 else 0) for i in range(len(ring))]

    file = RESOURCES / "map-pack.json"
    pack = json.load(open(file))
    pack["version"] = read("updates.json")["last_map_update"]
    pack["levels"] = [{"id": x["id"], "base": base[x["id"]], "index": x.get("level_index") or x.get("short_label") or ""} for x in levels]
    pack["grid"]["cells"] = {str(floor): walkable(work, floor) for floor in FLOORS}
    for floor, zones in floors.items():
        # Tables and shelves with their heights stay as they are, see README.md.
        kept = pack["floors"][str(floor)]
        kept["zones"] = without_spots({name: [deltas(ring) for ring in shapes] for name, shapes in zones.items()}, kept["obstacles"])
    json.dump(pack, open(file, "w"), separators=(",", ":"))

    keep = ("locationtype", "id", "slug", "title", "subtitle", "add_search", "grid_square", "point", "locations")
    for language in ("de", "en"):
        places = [{k: x[k] for k in keep if x.get(k) not in (None, "", [])} | hall_label(x) for x in read(f"locations-{language}.json")]
        json.dump(places, open(RESOURCES / f"locations-{language}.json", "w"), ensure_ascii=False, separators=(",", ":"))
        print(language, len(places), "places")
    for floor, zones in floors.items():
        print(floor, {name: len(shapes) for name, shapes in zones.items()})


if __name__ == "__main__":
    main(sys.argv[1])
