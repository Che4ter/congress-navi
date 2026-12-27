"""Lists the stairs and escalators that c3nav draws between two floors, but that no link in the pack uses.

    python3 missing_links.py WORK

c3nav keeps them in levels of their own between the floors. The drawing does not tell the direction of an escalator, nor
whether anything is open, so somebody has to look before a link goes into the pack. Stairs that c3nav draws as a part of
a floor are not found.
"""
import json
import math
import sys
from pathlib import Path

PACK = Path(__file__).resolve().parents[2] / "core/data/src/commonMain/resources/app/congressnavi/core/data/map-pack.json"

# Stairs and escalators are often side by side, 5 metres apart, so the kind has to be the same too.
NEAR = 5.0


def corners(geometry):
    """All points of a line or of the outer ring of an area."""
    return geometry["coordinates"][0] if geometry["type"] == "Polygon" else geometry["coordinates"]


def distance(point, a, b):
    """From a point to the line between a and b."""
    dx, dy = b[0] - a[0], b[1] - a[1]
    length = dx * dx + dy * dy
    part = max(0, min(1, ((point[0] - a[0]) * dx + (point[1] - a[1]) * dy) / length)) if length else 0
    return math.dist(point, (a[0] + part * dx, a[1] + part * dy))


def main(work):
    def read(name):
        return json.loads((Path(work) / name).read_text())

    between = {x["id"]: x.get("level_index") or x.get("short_label") for x in read("levels.json") if x["on_top_of"]}
    spaces = {x["id"]: x for x in read("spaces.json") if x["level"] in between}
    drawn = {}
    for name in ("stairs", "obstacles"):
        for item in read(f"{name}.json"):
            if item["space"] in spaces and item.get("geometry"):
                drawn.setdefault(item["space"], {}).setdefault(name, []).extend(corners(item["geometry"]))
    links = json.loads(PACK.read_text())["links"]

    print(f"{len(drawn)} drawn between two floors, without a link:")
    for space, parts in sorted(drawn.items()):
        kind = "stairs" if "stairs" in parts else "escalator"
        points = [point for part in parts.values() for point in part]
        left, right = min(x for x, _ in points), max(x for x, _ in points)
        bottom, top = min(y for _, y in points), max(y for _, y in points)
        middle = ((left + right) / 2, (bottom + top) / 2)
        if any(link["kind"] == kind and distance(middle, link["from"], link["to"]) <= NEAR for link in links):
            continue
        floors, title = between[spaces[space]["level"]], spaces[space]["title"]
        print(f"{kind:9}  {floors:7}  x {left:.0f} to {right:.0f}, y {bottom:.0f} to {top:.0f}  {title}")


if __name__ == "__main__":
    main(sys.argv[1])
