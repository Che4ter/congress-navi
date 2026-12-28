"""Tells what c3nav changed about the ways, above all between the lecture halls, where most crowd control happens.

    python3 route_watch.py WORK

Asks for the version of the map first and stops if it is the same as last time. Otherwise it asks for the ways between
the halls and the entrances, both ways, and compares them with the last answers in WORK. One-ways are not in the public
data of c3nav, so only a way that got longer in one direction shows them. Nothing here changes the pack. The exit code
is 0 without a change, 3 with one and 1 if c3nav could not be asked. Then the old answers stay.
"""
import json
import math
import sys
import time
import urllib.error
import urllib.request
from pathlib import Path

API = "https://40c3.c3nav.de/api/v2/"
HALLS = {867: "access", 868: "distribute", 869: "fork", 870: "inspect", 871: "modify"}
ENTRANCES = {130: "Central Entrance", 798: "Welcome Center East"}

# Guests do not get the geometry of spaces and doors, so those only show up when they are new or gone.
SHAPES = ("spaces", "doors", "stairs", "ramps", "obstacles", "lineobstacles")

# The app asks the same way, see C3navClient.
OPTIONS = {"mode": "fastest", "walk_speed": "default", "restrictions": "normal", "way_types": {"1": "allow", "2": "allow", "3": "allow", "34": "avoid"}}
NO_WAY = ("Unreachable location.", "No route found.")

PAUSE = 1.0

# In metres. Small changes of the drawing move a way a little.
LONGER = 5.0
ELSEWHERE = 8.0


def ask(path, body=None):
    data = json.dumps(body).encode() if body else None
    headers = {"X-API-Key": "anonymous", "User-Agent": "CongressNavi", "Content-Type": "application/json"}
    with urllib.request.urlopen(urllib.request.Request(API + path, data, headers), timeout=60) as answer:
        return json.load(answer)


def pairs():
    names = HALLS | ENTRANCES
    return [(a, b) for a in names for b in names if a != b and (a in HALLS or b in HALLS)]


def way(answer):
    """Length and points of a route, or None if there is no way."""
    if "result" not in answer:
        if answer.get("error") in NO_WAY:
            return None
        raise ValueError(f"c3nav answered {str(answer)[:200]}")
    result = answer["result"]
    return {"metres": result["distance"], "points": [item["coordinates"] for item in result["items"]]}


def distance(point, a, b):
    """From a point to the line between a and b, with the height, so that another floor counts as elsewhere."""
    line = [q - p for p, q in zip(a, b)]
    length = sum(d * d for d in line)
    part = max(0, min(1, sum((x - p) * d for x, p, d in zip(point, a, line)) / length)) if length else 0
    return math.dist(point, [p + part * d for p, d in zip(a, line)])


def leaves(points, other):
    """The points that are not along the other way."""
    return [p for p in points if min(distance(p, a, b) for a, b in zip(other, other[1:])) > ELSEWHERE]


def compare(old, new):
    """One line for each way that changed. Both map «from-to» to a way."""
    names, lines = HALLS | ENTRANCES, []

    def is_longer(key):
        before, now = old.get(key), new.get(key)
        return before is not None and (now is None or now["metres"] - before["metres"] > LONGER)

    for key in sorted(old.keys() & new.keys()):
        before, now = old[key], new[key]
        start, end = key.split("-")
        name = f"{names[int(start)]} -> {names[int(end)]}"
        if before is None or now is None:
            if before is not now:
                lines.append(f"{name}: {'no way any more' if now is None else 'there is a way again'}")
            continue
        change, left = now["metres"] - before["metres"], leaves(before["points"], now["points"])
        if abs(change) <= LONGER and not left:
            continue
        line = f"{name}: {before['metres']:.0f} -> {now['metres']:.0f} m"
        if left:
            line += f", no longer uses x {left[0][0]:.0f}, y {left[0][1]:.0f} to x {left[-1][0]:.0f}, y {left[-1][1]:.0f}"
        if is_longer(key):
            line += ". " + ("Both ways, so maybe closed" if is_longer(f"{end}-{start}") else "Only this way, so maybe a new one-way")
        lines.append(line)
    return lines


def middle(geometry):
    """Where a shape is, for somebody who looks for it on the map. Empty without a geometry."""
    points = []

    def collect(part):
        if isinstance(part[0], (int, float)):
            points.append(part)
        else:
            for inner in part:
                collect(inner)

    if not geometry or not geometry["coordinates"]:
        return ""
    collect(geometry["coordinates"])
    xs, ys = [p[0] for p in points], [p[1] for p in points]
    return f" at x {(min(xs) + max(xs)) / 2:.0f}, y {(min(ys) + max(ys)) / 2:.0f}"


def compare_shapes(old, new):
    lines = []
    for name in sorted(old.keys() & new.keys()):
        for word, ids in (
            ("new", new[name].keys() - old[name].keys()),
            ("gone", old[name].keys() - new[name].keys()),
            ("changed", {i for i in old[name].keys() & new[name].keys() if old[name][i] and new[name][i] and old[name][i] != new[name][i]}),
        ):
            if ids:
                some = ", ".join(i + middle(new[name].get(i) or old[name].get(i)) for i in sorted(ids, key=int)[:10])
                lines.append(f"{name}: {len(ids)} {word} ({some}{', ...' if len(ids) > 10 else ''})")
    return lines


def fetch(version):
    ways, shapes = {}, {}
    for start, end in pairs():
        ways[f"{start}-{end}"] = way(ask("routing/route/", {"origin": start, "destination": end, "options_override": OPTIONS}))
        time.sleep(PAUSE)
    for name in SHAPES:
        shapes[name] = {str(item["id"]): item.get("geometry") for item in ask(f"mapdata/{name}/?geometry=true")}
        time.sleep(PAUSE)
    return {"version": version, "ways": ways, "shapes": shapes}


def main(work):
    file = Path(work) / "route-watch.json"
    old = json.loads(file.read_text()) if file.exists() else None
    try:
        version = ask("updates/fetch/")["last_map_update"]
        if old and old["version"] == version:
            print(f"Still {version}.")
            return 0
        new = fetch(version)
    except (urllib.error.URLError, TimeoutError, ValueError, KeyError) as e:
        print(f"c3nav could not be asked: {e}", file=sys.stderr)
        return 1
    ways = compare(old["ways"], new["ways"]) if old else []
    shapes = compare_shapes(old["shapes"], new["shapes"]) if old else []
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(json.dumps(new))
    if not old:
        print(f"{version}, {len(new['ways'])} ways kept for the next time.")
        return 0
    print(f"{old['version']} -> {version}")
    print("\n".join(ways + shapes) or "Nothing that matters for ways.")
    return 3 if ways or shapes else 0


if __name__ == "__main__":
    if len(sys.argv) != 2:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1]))
