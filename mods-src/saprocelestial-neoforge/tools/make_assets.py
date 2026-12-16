#!/usr/bin/env python3
"""
Makes every texture and every GeckoLib model / animation file of the mod.

    python tools/make_assets.py        (from the project root; needs Pillow and numpy)

Everything is drawn by code from fixed seeds, so running it again gives the same files. Nothing here is hand
painted: to change how something looks, change this script and run it.

The GeckoLib models and their textures come from the same list of boxes (see build_model), so a model's UVs
and its texture can't drift apart.

Coordinates in the models are the ones in the .geo.json files: 16 px = 1 block, feet at y = 0, the model
faces north (-Z), +X is the model's left, +Z is behind it.
"""
import json
import math
import zlib
from dataclasses import dataclass, field
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parent.parent
ASSETS = ROOT / "src" / "main" / "resources" / "assets" / "saprocelestial"
TEX = ASSETS / "textures"


def rgb(value):
    return np.array([(value >> 16) & 255, (value >> 8) & 255, value & 255], dtype=np.float64)


# the fight's palette
BONE = rgb(0xFBF8EF)
ROT = rgb(0x7E2E84)
MAGENTA = rgb(0xD14081)
BLUSH = rgb(0xEF798A)
VOID = rgb(0x110E04)
MINT = rgb(0xCCF5AC)
GOLD = rgb(0xF2D48A)
DUSK = rgb(0x3A0A1E)
ABYSS = rgb(0x1E0B2B)
# and a few shades of them
WHITE = np.array([255.0, 255.0, 255.0])
SHADOW = np.array([118.0, 96.0, 124.0])  # what bone white shades toward
GOLD_HOT = np.array([255.0, 244.0, 204.0])
GOLD_DEEP = np.array([190.0, 140.0, 66.0])
VEIN_EDGE = np.array([168.0, 120.0, 64.0])


# ---------------------------------------------------------------------------------------------------- helpers

def rng_for(name):
    """A random generator that is the same every run for the same name."""
    return np.random.default_rng(zlib.crc32(name.encode("utf-8")))


def canvas(w, h, color=None):
    img = np.zeros((h, w, 4), dtype=np.float64)
    if color is not None:
        img[..., :3] = color
        img[..., 3] = 255
    return img


def save(img, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    Image.fromarray(np.clip(np.rint(img), 0, 255).astype(np.uint8)).save(path, format="PNG")
    print("  " + path.relative_to(ROOT).as_posix() + f"  {img.shape[1]}x{img.shape[0]}")


def num(v):
    """2.0 -> 2, so the JSON stays tidy. Strings (molang) pass through."""
    if isinstance(v, float) and v.is_integer():
        return int(v)
    return v


def dumps(obj, depth=0):
    """JSON with lists of plain values kept on one line."""
    pad = "  " * depth
    if isinstance(obj, dict):
        if not obj:
            return "{}"
        rows = [f"{pad}  {json.dumps(str(k))}: {dumps(v, depth + 1)}" for k, v in obj.items()]
        return "{\n" + ",\n".join(rows) + "\n" + pad + "}"
    if isinstance(obj, (list, tuple)):
        if all(not isinstance(v, (dict, list, tuple)) for v in obj):
            return "[" + ", ".join(json.dumps(num(v)) for v in obj) + "]"
        rows = [f"{pad}  {dumps(v, depth + 1)}" for v in obj]
        return "[\n" + ",\n".join(rows) + "\n" + pad + "]"
    return json.dumps(num(obj))


def write_json(obj, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(dumps(obj) + "\n", encoding="utf-8", newline="\n")
    print("  " + path.relative_to(ROOT).as_posix())


def smoothstep(a, b, x):
    t = np.clip((np.asarray(x, dtype=np.float64) - a) / (b - a), 0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)


def value_noise(rng, w, h, cx, cy, wrap_x=True, wrap_y=True):
    """Smooth noise in 0..1, w x h pixels, from a cx x cy grid of random values. Repeats where it wraps."""
    cx, cy = max(1, min(cx, w)), max(1, min(cy, h))
    grid = rng.random((cy + (0 if wrap_y else 1), cx + (0 if wrap_x else 1)))
    xs = np.arange(w) * cx / w
    ys = np.arange(h) * cy / h
    x0 = np.floor(xs).astype(int)
    y0 = np.floor(ys).astype(int)
    fx = xs - x0
    fy = ys - y0
    fx = fx * fx * (3 - 2 * fx)
    fy = fy * fy * (3 - 2 * fy)
    x1 = (x0 + 1) % grid.shape[1]
    y1 = (y0 + 1) % grid.shape[0]
    top = grid[y0][:, x0] * (1 - fx) + grid[y0][:, x1] * fx
    bottom = grid[y1][:, x0] * (1 - fx) + grid[y1][:, x1] * fx
    return top * (1 - fy)[:, None] + bottom * fy[:, None]


def fbm(rng, w, h, cx, cy, octaves=3, wrap_x=True, wrap_y=True):
    total = np.zeros((h, w))
    amp, norm = 1.0, 0.0
    for o in range(octaves):
        total += amp * value_noise(rng, w, h, cx * 2 ** o, cy * 2 ** o, wrap_x, wrap_y)
        norm += amp
        amp *= 0.5
    return total / norm


def edge_distance(w, h):
    """For each pixel of a w x h rectangle, how many pixels it is from the nearest edge."""
    ys, xs = np.mgrid[0:h, 0:w]
    return np.minimum(np.minimum(xs, w - 1 - xs), np.minimum(ys, h - 1 - ys))


def grow(mask, wrap=False):
    """The mask plus its 4 neighbours."""
    out = mask.copy()
    if wrap:
        for axis in (0, 1):
            out |= np.roll(mask, 1, axis) | np.roll(mask, -1, axis)
        return out
    out[1:, :] |= mask[:-1, :]
    out[:-1, :] |= mask[1:, :]
    out[:, 1:] |= mask[:, :-1]
    out[:, :-1] |= mask[:, 1:]
    return out


def crack(rng, mask, start, angle, length, branch=0.07, depth=0, wrap=False):
    """A 1 px line on the mask that runs fairly straight, kinks now and then, and sometimes forks."""
    h, w = mask.shape
    px, py = start
    for _ in range(max(1, int(length))):
        xi, yi = int(math.floor(px)), int(math.floor(py))
        if wrap:
            xi %= w
            yi %= h
        elif not (0 <= xi < w and 0 <= yi < h):
            return
        mask[yi, xi] = True
        angle += rng.normal(0.0, 0.16)
        if rng.random() < 0.07:
            angle += rng.choice((-1.0, 1.0)) * rng.uniform(0.5, 1.1)
        if depth < 2 and rng.random() < branch:
            fork = angle + rng.choice((-1.0, 1.0)) * rng.uniform(0.6, 1.2)
            crack(rng, mask, (px, py), fork, length * 0.45, branch, depth + 1, wrap)
        px += math.cos(angle)
        py += math.sin(angle)


def cracks(rng, w, h, density, wrap=False):
    """A mask of cracks over a w x h rectangle, each starting on an edge and heading inward."""
    mask = np.zeros((h, w), dtype=bool)
    if density <= 0:
        return mask
    count = int(round(density * w * h / 110.0))
    if count == 0 and w * h >= 24:
        count = 1
    for _ in range(count):
        side = int(rng.integers(4))
        if side == 0:
            start, angle = (rng.uniform(0, w), 0.5), math.pi / 2
        elif side == 1:
            start, angle = (rng.uniform(0, w), h - 0.5), -math.pi / 2
        elif side == 2:
            start, angle = (0.5, rng.uniform(0, h)), 0.0
        else:
            start, angle = (w - 0.5, rng.uniform(0, h)), math.pi
        crack(rng, mask, start, angle + rng.uniform(-0.6, 0.6), rng.uniform(0.5, 1.2) * max(w, h), wrap=wrap)
    return mask


# ------------------------------------------------------------------------------------------- box-UV painting

def box_faces(u, v, dx, dy, dz):
    """Where each face of a box-UV cube sits in its texture: name -> (x, y, w, h). "north" is the front."""
    return {
        "up": (u + dz, v, dx, dz),
        "down": (u + dz + dx, v, dx, dz),
        "side_a": (u, v + dz, dz, dy),
        "north": (u + dz, v + dz, dx, dy),
        "side_b": (u + dz + dx, v + dz, dz, dy),
        "south": (u + 2 * dz + dx, v + dz, dx, dy),
    }


# a little shading baked in per face, on top of what the game's own lighting does
FACE_SHADE = {"up": 1.0, "north": 0.985, "side_a": 0.965, "side_b": 0.965, "south": 0.95, "down": 0.88}


def paint_bone(img, glow, rect, face, rng, veins=1.0, tone=1.0, vein_strength=1.0, stains=0.10):
    """One face of bone white: grain, darker edges, faint purple stains and gold cracks (which go in the glow mask)."""
    x, y, w, h = rect
    if w <= 0 or h <= 0:
        return
    grain = rng.random((h, w))
    blotch = value_noise(rng, w, h, max(1, w // 5), max(1, h // 5), False, False)
    d = edge_distance(w, h)
    if min(w, h) >= 5:
        edge = np.where(d == 0, 0.86, np.where(d == 1, 0.95, 1.0))
    else:
        edge = np.where(d == 0, 0.93, 1.0)
    k = FACE_SHADE[face] * tone * edge * (1.0 - 0.05 * grain) * (1.0 - 0.06 * blotch)
    col = SHADOW + (BONE - SHADOW) * k[..., None]
    stain = np.clip((blotch - 0.62) / 0.3, 0, 1) * stains
    col += (ROT - col) * stain[..., None]
    mask = cracks(rng, w, h, veins)
    halo = grow(mask) & ~mask
    col[halo] += (VEIN_EDGE - col[halo]) * 0.18 * vein_strength
    hot = rng.random((h, w)) < 0.25
    vein = np.where(hot[..., None], GOLD_HOT, GOLD)
    col[mask] += (vein[mask] - col[mask]) * vein_strength
    img[y:y + h, x:x + w, :3] = col
    img[y:y + h, x:x + w, 3] = 255
    if glow is not None:
        part = glow[y:y + h, x:x + w]
        part[mask, :3] = col[mask]
        part[mask, 3] = 255


def fill(img, x, y, w, h, color, alpha=255.0):
    if w > 0 and h > 0:
        img[y:y + h, x:x + w, :3] = color
        img[y:y + h, x:x + w, 3] = alpha


def paint_skull_face(img, glow, rect):
    """Eye sockets with a lit pupil, a nose and a grin, on the front of a head of any size (drawn for 24 px)."""
    x0, y0, w, h = rect
    s = w / 24.0

    def px(v):
        return int(round(v * s))

    def stamp(x, y, w, h, color, lit=False):
        fill(img, x0 + x, y0 + y, w, h, color)
        if glow is not None:
            fill(glow, x0 + x, y0 + y, w, h, color, 255 if lit else 0)

    for ex in (3, 15):
        ax, bx, ay, by = px(ex), px(ex + 6), px(9), px(13)
        # the brow's shadow, then the socket
        stamp(ax - 1, ay - 1, bx - ax + 2, by - ay + 2, SHADOW + (BONE - SHADOW) * 0.55)
        stamp(ax, ay, bx - ax, by - ay, VOID)
        # the pupil: the only part of the face that glows
        size = max(1, px(2))
        for row in range(size):
            stamp((ax + bx - size) // 2, by - size + row, size, 1, GOLD_HOT if row == 0 else GOLD, True)
    stamp(px(11), px(14), px(13) - px(11), max(1, px(16) - px(14)), VOID)
    ax, bx, ay, by = px(4), px(20), px(18), px(22)
    stamp(ax, ay, bx - ax, by - ay, VOID)
    tooth = SHADOW + (BONE - SHADOW) * 0.9
    rows = range(ay + 1, by - 1) if by - ay >= 4 else range(ay + 1, by)
    for tx in range(ax + 1, bx - 2, 3):
        for ty in rows:
            stamp(tx, ty, 2, 1, tooth)


def paint_gold(img, glow, rect, rng, hot=0.5):
    """One face of bright gold, whiter toward its middle. Everything but its outline glows."""
    x, y, w, h = rect
    if w <= 0 or h <= 0:
        return
    d = edge_distance(w, h).astype(np.float64)
    reach = max(1.0, (min(w, h) - 1) / 2.0)
    t = np.clip(d / reach, 0, 1)
    col = GOLD + (GOLD_HOT - GOLD) * (t * hot)[..., None]
    col += (WHITE - col) * (np.clip(t - 0.5, 0, 1) * hot)[..., None]
    col *= (1.0 - 0.04 * rng.random((h, w)))[..., None]
    thick = min(w, h) >= 3
    if thick:
        rim = d == 0
        col[rim] = GOLD_DEEP + (GOLD - GOLD_DEEP) * 0.35
    img[y:y + h, x:x + w, :3] = col
    img[y:y + h, x:x + w, 3] = 255
    if glow is not None:
        lit = (d > 0) if thick else np.ones((h, w), dtype=bool)
        part = glow[y:y + h, x:x + w]
        part[lit, :3] = col[lit]
        part[lit, 3] = 255


def paint_flare(img, glow, rect):
    """One face of a flare arm: white hot in the middle of its length, gold at its ends. All of it glows."""
    x, y, w, h = rect
    if w <= 0 or h <= 0:
        return
    ys, xs = np.mgrid[0:h, 0:w]
    along = xs if w >= h else ys
    t = np.abs((along + 0.5) / max(w, h) * 2.0 - 1.0) ** 1.5
    col = WHITE + (GOLD - WHITE) * t[..., None]
    img[y:y + h, x:x + w, :3] = col
    img[y:y + h, x:x + w, 3] = 255
    if glow is not None:
        glow[y:y + h, x:x + w, :3] = col
        glow[y:y + h, x:x + w, 3] = 255


# --------------------------------------------------------------------------------------------- GeckoLib models

@dataclass
class Cube:
    origin: tuple
    size: tuple
    style: str = "bone"  # which painter does its faces
    uv: str = ""  # cubes with the same uv name (and size) share one piece of the texture
    pivot: tuple = None
    rotation: tuple = None


@dataclass
class Bone:
    name: str
    parent: str
    pivot: tuple
    rotation: tuple = None
    cubes: list = field(default_factory=list)


PAD = 1  # pixels kept free round every piece of a texture


def build_model(name, bones, tex_w, painter, background, bounds):
    """Lays the boxes out on a texture, paints it, and returns (geo json, texture, glow mask)."""
    pieces = {}
    for bone in bones:
        for i, cube in enumerate(bone.cubes):
            if not cube.uv:
                cube.uv = f"{bone.name}#{i}"
            dx, dy, dz = cube.size
            piece = pieces.setdefault(cube.uv, (2 * dz + 2 * dx, dz + dy, cube.size, cube.style))
            assert piece[2] == cube.size, f"{name}: cubes sharing uv '{cube.uv}' differ in size"
    # shelves, tallest pieces first; each piece goes on the first shelf that still has room for it
    placed = {}
    shelves = []  # [y, height, next free x]
    for key, (w, h, _, _) in sorted(pieces.items(), key=lambda kv: (-kv[1][1], -kv[1][0], kv[0])):
        assert w + 2 * PAD <= tex_w, f"{name}: piece '{key}' is wider than the texture"
        for shelf in shelves:
            if shelf[2] + w + PAD <= tex_w:
                break
        else:
            shelf = [shelves[-1][0] + shelves[-1][1] + PAD if shelves else PAD, h, PAD]
            shelves.append(shelf)
        placed[key] = (shelf[2], shelf[0])
        shelf[2] += w + PAD
    tex_h = 16
    while tex_h < shelves[-1][0] + shelves[-1][1] + PAD:
        tex_h *= 2

    img = canvas(tex_w, tex_h, background)
    glow = canvas(tex_w, tex_h)
    for key in sorted(placed):
        u, v = placed[key]
        dx, dy, dz = pieces[key][2]
        painter(img, glow, pieces[key][3], box_faces(u, v, dx, dy, dz), rng_for(f"{name}/{key}"))

    geo_bones = []
    for bone in bones:
        out = {"name": bone.name}
        if bone.parent:
            out["parent"] = bone.parent
        out["pivot"] = list(bone.pivot)
        if bone.rotation:
            out["rotation"] = list(bone.rotation)
        if bone.cubes:
            out["cubes"] = []
            for cube in bone.cubes:
                c = {"origin": list(cube.origin), "size": list(cube.size)}
                if cube.rotation:
                    c["pivot"] = list(cube.pivot)
                    c["rotation"] = list(cube.rotation)
                c["uv"] = list(placed[cube.uv])
                out["cubes"].append(c)
        geo_bones.append(out)
    geo = {
        "format_version": "1.12.0",
        "minecraft:geometry": [{
            "description": {
                "identifier": f"geometry.{name}",
                "texture_width": tex_w,
                "texture_height": tex_h,
                "visible_bounds_width": bounds[0],
                "visible_bounds_height": bounds[1],
                "visible_bounds_offset": [0, bounds[2], 0],
            },
            "bones": geo_bones,
        }],
    }
    return geo, img, glow


def keys(*frames):
    """Keyframes: (time, [x, y, z]) or (time, [x, y, z], easing into this frame). Always start at time 0."""
    assert frames[0][0] == 0, "GeckoLib holds the first keyframe from time 0, so give one at 0"
    out = {}
    for frame in frames:
        vec = [num(v) for v in frame[1]]
        out[repr(float(frame[0]))] = vec if len(frame) == 2 else {"vector": vec, "easing": frame[2]}
    return out


def neg(v):
    return f"-({v})" if isinstance(v, str) else -v


def other_side(frames, position=False):
    """The same keyframes for the matching bone on the other side of the model."""
    out = []
    for frame in frames:
        x, y, z = frame[1]
        vec = [neg(x), y, z] if position else [x, neg(y), neg(z)]
        out.append((frame[0], vec) + tuple(frame[2:]))
    return out


def animation(length, bones, loop=None):
    out = {}
    if loop is not None:
        out["loop"] = loop
    out["animation_length"] = length
    out["bones"] = bones
    return out


def write_model(name, geo, img, glow, anims):
    write_json(geo, ASSETS / "geo" / "entity" / f"{name}.geo.json")
    save(img, TEX / "entity" / f"{name}.png")
    if glow is not None:
        assert glow[..., 3].max() > 0, f"{name}: the glow mask is empty"
        save(glow, TEX / "entity" / f"{name}_glowmask.png")
    write_json({"format_version": "1.8.0", "animations": anims}, ASSETS / "animations" / "entity" / f"{name}.animation.json")


# ------------------------------------------------------------------------------------------------- the boss

def wither():
    """
    The vanilla Wither's shape at one and a half times its size: 84 px (5.25 blocks) to the top of the middle
    head, heads 24 and 18 px. Plus jaw plates, a small gold-tipped crown, and rib tips that curl forward.
    """
    bones = [
        # scaling the root (the death) shrinks the body toward its own middle, not its feet
        Bone("root", None, (0, 45, 2)),
        Bone("body", "root", (0, 51, 2), cubes=[
            Cube((-30, 51, -2), (60, 9, 9)),  # shoulders
            Cube((-5, 21, -2), (10, 30, 9), pivot=(0, 51, 2.5), rotation=(12, 0, 0)),  # spine, leaning back
        ]),
        # the ribs lean with the spine
        Bone("ribs", "body", (0, 51, 2.5), rotation=(12, 0, 0), cubes=[
            Cube((-17, 40, -1), (34, 6, 7)),
            Cube((-17, 32, -1), (34, 6, 7)),
            Cube((-17, 24, -1), (34, 6, 7)),
        ] + [Cube((x, y, -7), (4, 6, 6), uv="rib_tip") for y in (40, 32, 24) for x in (13, -17)]),
        Bone("tail", "body", (0, 22, 8), rotation=(48, 0, 0), cubes=[
            Cube((-4, 10, 4), (8, 12, 8)),
            Cube((-3, 0, 5), (6, 10, 6)),
        ]),
        Bone("head_center", "body", (0, 72, 0), cubes=[
            Cube((-12, 60, -12), (24, 24, 24), "skull"),
            Cube((-10, 57, -11), (20, 3, 16), "jaw"),
            Cube((-2, 84, -2), (4, 6, 4), "spike"),
            Cube((-9, 84, -1), (3, 4, 3), "spike", uv="crown_side"),
            Cube((6, 84, -1), (3, 4, 3), "spike", uv="crown_side"),
        ]),
        Bone("ring_center", "head_center", (0, 72, 14)),
        Bone("head_left", "body", (27, 63, -3), cubes=[
            Cube((18, 54, -12), (18, 18, 18), "skull"),
            Cube((20, 52, -11), (14, 2, 12), "jaw", uv="jaw_side"),
            Cube((25, 72, -5), (4, 4, 4), "spike", uv="crown_small"),
        ]),
        Bone("ring_left", "head_left", (27, 63, 8)),
        Bone("head_right", "body", (-27, 63, -3), cubes=[
            Cube((-36, 54, -12), (18, 18, 18), "skull"),
            Cube((-34, 52, -11), (14, 2, 12), "jaw", uv="jaw_side"),
            Cube((-29, 72, -5), (4, 4, 4), "spike", uv="crown_small"),
        ]),
        Bone("ring_right", "head_right", (-27, 63, 8)),
    ]

    def painter(img, glow, style, faces, rng):
        tone = 0.93 if style == "jaw" else 1.0
        for face, rect in faces.items():
            paint_bone(img, glow, rect, face, rng, veins=0.85, tone=tone)
        if style == "skull":
            paint_skull_face(img, glow, faces["north"])
        elif style == "jaw":
            # lower teeth along the front of the plate
            x, y, w, h = faces["north"]
            for tx in range(1, w - 1, 3):
                fill(img, x + tx, y + 1, 1, h - 1, VOID)
                fill(glow, x + tx, y + 1, 1, h - 1, VOID, 0)
        elif style == "spike":
            # gold tips
            for face in ("up", "side_a", "north", "side_b", "south"):
                x, y, w, h = faces[face]
                rows = h if face == "up" else max(1, h // 3)
                fill(img, x, y, w, rows, GOLD_HOT if face == "up" else GOLD)
                fill(glow, x, y, w, rows, GOLD_HOT if face == "up" else GOLD)

    geo, img, glow = build_model("saprocelestial_wither", bones, 256, painter, SHADOW + (BONE - SHADOW) * 0.9, (7, 7, 3))

    s = "query.anim_time"
    cubic, sine, back, expo = "easeoutcubic", "easeinoutsine", "easeoutback", "easeoutexpo"

    # every loop below uses whole numbers of turns per loop, so it joins up with itself
    idle = animation(4.0, {
        "root": {"position": [0, f"math.sin({s} * 90) * 2", 0]},
        "body": {"rotation": [f"math.sin({s} * 90 + 40) * 1.5", 0, 0]},
        "ribs": {
            "rotation": [f"math.sin({s} * 180) * 2.5", 0, 0],
            "scale": [f"math.sin({s} * 180) * 0.04 + 1", 1, f"math.sin({s} * 180) * 0.06 + 1"],
        },
        "tail": {"rotation": [f"math.sin({s} * 90 + 180) * 6", 0, f"math.sin({s} * 90) * 8"]},
        "head_center": {"rotation": [f"math.sin({s} * 90) * 3", f"math.sin({s} * 90 + 90) * 4", 0]},
        "head_left": {"rotation": [f"math.sin({s} * 90 + 120) * 4", f"math.sin({s} * 180 + 30) * 5 - 4", f"math.sin({s} * 90) * 3"]},
        "head_right": {"rotation": [f"math.sin({s} * 90 + 240) * 4", f"math.sin({s} * 180 + 200) * 5 + 4", f"math.sin({s} * 90 + 180) * 3"]},
    }, loop=True)

    # heads snap back, then forward
    side = [(0, [0, 0, 0]), (0.3, [-24, -10, 0], cubic), (0.45, [-26, -10, 0]), (0.62, [20, -6, 0], back), (1.0, [0, 0, 0], sine)]
    cast_volley = animation(1.0, {
        "body": {"rotation": keys((0, [0, 0, 0]), (0.3, [-6, 0, 0], cubic), (0.55, [8, 0, 0], back), (1.0, [0, 0, 0], sine))},
        "ribs": {"scale": keys((0, [1, 1, 1]), (0.4, [1, 1, 1]), (0.55, [1.08, 1, 1.08], cubic), (1.0, [1, 1, 1], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (0.25, [-28, 0, 0], cubic), (0.4, [-30, 0, 0]), (0.55, [22, 0, 0], back),
                                         (1.0, [0, 0, 0], sine))},
        "head_left": {"rotation": keys(*side)},
        "head_right": {"rotation": keys(*other_side(side))},
    })

    # the body winds up one way and sweeps round the other
    cast_slash = animation(1.2, {
        "body": {"rotation": keys((0, [0, 0, 0]), (0.35, [0, -40, -6], cubic), (0.5, [0, -44, -6]), (0.75, [6, 50, 8], "easeoutquart"),
                                  (1.2, [0, 0, 0], sine))},
        "ribs": {"scale": keys((0, [1, 1, 1]), (0.5, [1, 1, 1]), (0.75, [1.06, 1, 1.06], cubic), (1.2, [1, 1, 1], sine))},
        "tail": {"rotation": keys((0, [0, 0, 0]), (0.35, [0, 0, 15], cubic), (0.75, [10, 0, -25], "easeoutquart"), (1.2, [0, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (0.35, [0, 20, 0], cubic), (0.75, [8, -20, 0], "easeoutquart"), (1.2, [0, 0, 0], sine))},
    })

    # the side heads turn out to the sides and hold there
    side = [(0, [0, 0, 0]), (0.3, [-4, -70, 0], cubic), (1.2, [-4, -70, 0]), (1.5, [0, 0, 0], sine)]
    cast_beam = animation(1.5, {
        "body": {"rotation": keys((0, [0, 0, 0]), (0.3, [4, 0, 0], cubic), (1.2, [4, 0, 0]), (1.5, [0, 0, 0], sine))},
        "ribs": {"scale": keys((0, [1, 1, 1]), (0.3, [1.1, 1, 1.1], cubic), (1.2, [1.1, 1, 1.1]), (1.5, [1, 1, 1], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (0.3, [10, 0, 0], cubic), (1.2, [10, 0, 0]), (1.5, [0, 0, 0], sine))},
        "head_left": {"rotation": keys(*side)},
        "head_right": {"rotation": keys(*other_side(side))},
    })

    # all heads look up at the sky
    side = [(0, [0, 0, 0]), (0.45, [-50, -12, -6], cubic), (1.1, [-52, -12, -6]), (1.5, [0, 0, 0], sine)]
    cast_comet = animation(1.5, {
        "body": {"rotation": keys((0, [0, 0, 0]), (0.4, [-10, 0, 0], cubic), (1.1, [-12, 0, 0]), (1.5, [0, 0, 0], sine))},
        "tail": {"rotation": keys((0, [0, 0, 0]), (0.4, [-14, 0, 0], cubic), (1.1, [-14, 0, 0]), (1.5, [0, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (0.4, [-55, 0, 0], cubic), (1.1, [-58, 0, 0]), (1.5, [0, 0, 0], sine))},
        "head_left": {"rotation": keys(*side)},
        "head_right": {"rotation": keys(*other_side(side))},
    })

    # heads thrown back, ribs flared
    side = [(0, [0, 0, 0]), (0.3, [12, 6, 0], sine), (0.65, [-42, -26, -10], back), (1.6, [-40, -24, -10]), (2.0, [0, 0, 0], sine)]
    roar = animation(2.0, {
        "body": {
            "rotation": keys((0, [0, 0, 0]), (0.3, [6, 0, 0], sine), (0.6, [-16, 0, 0], back), (1.6, [-14, 0, 0]), (2.0, [0, 0, 0], sine)),
            "position": keys((0, [0, 0, 0]), (0.3, [0, -2, 0], sine), (0.6, [0, 3, 0], back), (1.6, [0, 3, 0]), (2.0, [0, 0, 0], sine)),
        },
        "ribs": {
            "rotation": keys((0, [0, 0, 0]), (0.3, [0, 0, 0]), (0.6, [-8, 0, 0], back), (1.6, [-8, 0, 0]), (2.0, [0, 0, 0], sine)),
            "scale": keys((0, [1, 1, 1]), (0.3, [0.95, 1, 0.95], sine), (0.6, [1.22, 1, 1.3], back), (1.6, [1.18, 1, 1.25]), (2.0, [1, 1, 1], sine)),
        },
        "tail": {"rotation": keys((0, [0, 0, 0]), (0.3, [-6, 0, 0], sine), (0.6, [20, 0, 0], back), (1.6, [16, 0, 0]), (2.0, [0, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (0.3, [14, 0, 0], sine), (0.6, [-48, 0, 0], back), (0.8, [-45, 3, 0]), (1.0, [-49, -3, 0]),
                                         (1.2, [-45, 3, 0]), (1.4, [-49, -3, 0]), (1.6, [-46, 0, 0]), (2.0, [0, 0, 0], sine))},
        "head_left": {"rotation": keys(*side)},
        "head_right": {"rotation": keys(*other_side(side))},
    })

    # the body shakes, then the heads pull away from each other
    side_rot = [(0, [0, 0, 0]), (1.0, [0, 0, 0]), (1.4, [-20, -35, -15], back), (2.1, [-20, -35, -15]), (2.5, [0, 0, 0], sine)]
    side_pos = [(0, [0, 0, 0]), (1.0, [0, 0, 0]), (1.4, [10, 3, 0], back), (2.1, [12, 4, 0]), (2.5, [0, 0, 0], sine)]
    split = animation(2.5, {
        "body": {"rotation": keys((0, [0, 0, 0]), (0.2, [5, 0, -6]), (0.4, [-4, 0, 7]), (0.6, [6, 0, -8]), (0.8, [-5, 0, 8]), (1.0, [4, 0, -6]),
                                  (1.3, [-10, 0, 0], cubic), (2.1, [-12, 0, 0]), (2.5, [0, 0, 0], sine))},
        "ribs": {
            "rotation": keys((0, [0, 0, 0]), (1.0, [0, 0, 0]), (1.4, [-10, 0, 0], back), (2.1, [-10, 0, 0]), (2.5, [0, 0, 0], sine)),
            "scale": keys((0, [1, 1, 1]), (1.0, [1, 1, 1]), (1.4, [1.35, 1, 1.2], back), (2.1, [1.3, 1, 1.2]), (2.5, [1, 1, 1], sine)),
        },
        "tail": {"rotation": keys((0, [0, 0, 0]), (0.2, [0, 0, 12]), (0.4, [0, 0, -14]), (0.6, [0, 0, 14]), (0.8, [0, 0, -12]), (1.0, [0, 0, 8]),
                                  (1.4, [25, 0, 0], cubic), (2.1, [22, 0, 0]), (2.5, [0, 0, 0], sine))},
        "head_center": {
            "rotation": keys((0, [0, 0, 0]), (1.0, [0, 0, 0]), (1.4, [-40, 0, 0], back), (2.1, [-42, 0, 0]), (2.5, [0, 0, 0], sine)),
            "position": keys((0, [0, 0, 0]), (1.0, [0, 0, 0]), (1.4, [0, 6, 0], back), (2.1, [0, 6, 0]), (2.5, [0, 0, 0], sine)),
        },
        "head_left": {"rotation": keys(*side_rot), "position": keys(*side_pos)},
        "head_right": {"rotation": keys(*other_side(side_rot)), "position": keys(*other_side(side_pos, True))},
    })

    # curls in on itself, then snaps open
    side_rot = [(0, [0, 0, 0]), (1.6, [35, 40, 10], sine), (2.4, [38, 44, 10]), (2.7, [-40, -45, -15], back), (3.4, [-36, -40, -12]),
                (4.0, [0, 0, 0], sine)]
    side_pos = [(0, [0, 0, 0]), (1.6, [-5, -2, -3], sine), (2.4, [-5, -2, -3]), (2.7, [6, 2, 0], back), (3.4, [5, 2, 0]), (4.0, [0, 0, 0], sine)]
    transform = animation(4.0, {
        "body": {
            "rotation": keys((0, [0, 0, 0]), (1.6, [38, 0, 0], sine), (2.4, [42, 0, 0]), (2.7, [-22, 0, 0], back), (3.4, [-18, 0, 0]),
                             (4.0, [0, 0, 0], sine)),
            "scale": keys((0, [1, 1, 1]), (1.6, [0.9, 0.9, 0.9], sine), (2.4, [0.86, 0.86, 0.86]), (2.7, [1.12, 1.12, 1.12], back),
                          (3.4, [1.04, 1.04, 1.04]), (4.0, [1, 1, 1], sine)),
        },
        "ribs": {
            "rotation": keys((0, [0, 0, 0]), (1.6, [10, 0, 0], sine), (2.4, [10, 0, 0]), (2.7, [-12, 0, 0], back), (3.4, [-10, 0, 0]),
                             (4.0, [0, 0, 0], sine)),
            "scale": keys((0, [1, 1, 1]), (1.6, [0.8, 1, 0.8], sine), (2.4, [0.78, 1, 0.78]), (2.7, [1.4, 1, 1.4], back), (3.4, [1.25, 1, 1.25]),
                          (4.0, [1, 1, 1], sine)),
        },
        "tail": {"rotation": keys((0, [0, 0, 0]), (1.6, [-60, 0, 0], sine), (2.4, [-64, 0, 0]), (2.7, [30, 0, 0], back), (3.4, [22, 0, 0]),
                                  (4.0, [0, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (1.6, [40, 0, 0], sine), (2.4, [44, 0, 0]), (2.7, [-50, 0, 0], back), (3.4, [-44, 0, 0]),
                                         (4.0, [0, 0, 0], sine))},
        "head_left": {"rotation": keys(*side_rot), "position": keys(*side_pos)},
        "head_right": {"rotation": keys(*other_side(side_rot)), "position": keys(*other_side(side_pos, True))},
    })

    # slumped, heads hanging, swaying slowly
    stagger = animation(4.0, {
        "body": {
            "rotation": [f"math.sin({s} * 90) * 3 + 18", 0, f"math.sin({s} * 90 + 90) * 4"],
            "position": [0, f"math.sin({s} * 90) - 6", 0],
        },
        "ribs": {"rotation": [6, 0, 0], "scale": [0.92, 1, 0.92]},
        "tail": {"rotation": [f"math.sin({s} * 90) * 4 - 30", 0, f"math.sin({s} * 90 + 45) * 6"]},
        "head_center": {"rotation": [f"math.sin({s} * 90 + 60) * 4 + 38", f"math.sin({s} * 90) * 6", 0]},
        "head_left": {"rotation": [f"math.sin({s} * 90 + 150) * 5 + 46", 8, f"math.sin({s} * 90) * 4 - 10"]},
        "head_right": {"rotation": [f"math.sin({s} * 90 + 270) * 5 + 46", -8, f"math.sin({s} * 90 + 180) * 4 + 10"]},
    }, loop=True)

    # arched back, heads and ribs spread wide, trembling
    last_light = animation(2.0, {
        "body": {
            "rotation": [f"math.sin({s} * 1440) * 0.8 - 14", 0, f"math.sin({s} * 1260) * 0.8"],
            "position": [0, f"math.sin({s} * 180) * 1.5 + 2", 0],
        },
        "ribs": {
            "rotation": [-10, 0, 0],
            "scale": [f"math.sin({s} * 1440) * 0.02 + 1.3", 1, f"math.sin({s} * 1440) * 0.02 + 1.25"],
        },
        "tail": {"rotation": [f"math.sin({s} * 180) * 6 + 20", 0, f"math.sin({s} * 360) * 5"]},
        "head_center": {"rotation": [f"math.sin({s} * 1440 + 90) * 1.5 - 35", f"math.sin({s} * 180) * 5", 0]},
        "head_left": {"rotation": [f"math.sin({s} * 1620) * 1.5 - 25", -40, -18], "position": [8, 4, 0]},
        "head_right": {"rotation": [f"math.sin({s} * 1620 + 180) * 1.5 - 25", 40, 18], "position": [-8, 4, 0]},
    }, loop=True)

    # gathers itself, then slowly arches back with its ribs spreading and its heads rising; holds the last pose
    side_rot = [(0, [0, 0, 0]), (1.0, [12, 8, 0], sine), (5.0, [-48, -30, -12], sine), (6.0, [-55, -34, -14], sine)]
    side_pos = [(0, [0, 0, 0]), (1.0, [0, 0, 0]), (5.0, [5, 3, 0], sine), (6.0, [7, 4, 0], sine)]
    nova_charge = animation(6.0, {
        "body": {
            "rotation": keys((0, [0, 0, 0]), (1.0, [8, 0, 0], sine), (5.0, [-28, 0, 0], sine), (6.0, [-32, 0, 0], sine)),
            "position": keys((0, [0, 0, 0]), (1.0, [0, -2, 0], sine), (6.0, [0, 4, 0], sine)),
        },
        "ribs": {
            "rotation": keys((0, [0, 0, 0]), (1.0, [0, 0, 0]), (6.0, [-14, 0, 0], sine)),
            "scale": keys((0, [1, 1, 1]), (1.0, [0.94, 1, 0.94], sine), (5.0, [1.35, 1, 1.3], sine), (6.0, [1.5, 1, 1.4], sine)),
        },
        "tail": {"rotation": keys((0, [0, 0, 0]), (1.0, [-10, 0, 0], sine), (6.0, [30, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (1.0, [15, 0, 0], sine), (5.0, [-55, 0, 0], sine), (6.0, [-62, 0, 0], sine))},
        "head_left": {"rotation": keys(*side_rot), "position": keys(*side_pos)},
        "head_right": {"rotation": keys(*other_side(side_rot)), "position": keys(*other_side(side_pos, True))},
    }, loop="hold_on_last_frame")

    # from the end of the charge: everything snaps forward, then settles
    side_rot = [(0, [-55, -34, -14]), (0.14, [30, -15, 0], expo), (0.5, [20, -10, 0]), (1.0, [0, 0, 0], sine)]
    side_pos = [(0, [7, 4, 0]), (0.14, [3, 0, -2], expo), (1.0, [0, 0, 0], sine)]
    nova_release = animation(1.0, {
        "body": {
            "rotation": keys((0, [-32, 0, 0]), (0.12, [30, 0, 0], expo), (0.5, [22, 0, 0]), (1.0, [0, 0, 0], sine)),
            "position": keys((0, [0, 4, 0]), (0.12, [0, -3, -4], expo), (1.0, [0, 0, 0], sine)),
        },
        "ribs": {
            "rotation": keys((0, [-14, 0, 0]), (0.12, [8, 0, 0], expo), (1.0, [0, 0, 0], sine)),
            "scale": keys((0, [1.5, 1, 1.4]), (0.12, [0.85, 1, 0.85], expo), (0.5, [1.1, 1, 1.1]), (1.0, [1, 1, 1], sine)),
        },
        "tail": {"rotation": keys((0, [30, 0, 0]), (0.12, [-20, 0, 0], expo), (0.5, [10, 0, 0]), (1.0, [0, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [-62, 0, 0]), (0.12, [35, 0, 0], expo), (0.5, [25, 0, 0]), (1.0, [0, 0, 0], sine))},
        "head_left": {"rotation": keys(*side_rot), "position": keys(*side_pos)},
        "head_right": {"rotation": keys(*other_side(side_rot)), "position": keys(*other_side(side_pos, True))},
    })

    # freezes, shudders three times, its heads droop one after another, then it all implodes; holds the last pose
    death = animation(8.0, {
        "root": {"scale": keys((0, [1, 1, 1]), (7.0, [1, 1, 1]), (7.25, [1.08, 1.08, 1.08], "easeoutquad"), (8.0, [0.01, 0.01, 0.01], "easeincubic"))},
        "body": {"rotation": keys(
            (0, [0, 0, 0]), (0.3, [-10, 0, 0], cubic), (1.0, [-10, 0, 0]),
            (1.2, [-10, 0, 3]), (1.4, [-9, 0, -3]), (1.6, [-10, 0, 2]), (1.8, [-9, 0, 0]), (2.4, [-8, 0, 0]),
            (2.6, [-8, 0, 4]), (2.8, [-7, 0, -4]), (3.0, [-6, 0, 3]), (3.2, [-6, 0, 0]), (4.0, [0, 0, 0], sine),
            (4.2, [2, 0, -5]), (4.4, [3, 0, 5]), (4.6, [5, 0, -4]), (4.8, [6, 0, 3]), (5.0, [8, 0, 0]),
            (6.5, [20, 0, 0], sine), (8.0, [30, 0, 0], sine))},
        "ribs": {"scale": keys((0, [1, 1, 1]), (0.3, [1.1, 1, 1.1], cubic), (5.0, [1, 1, 1], sine), (6.5, [0.85, 1, 0.85], sine))},
        "tail": {"rotation": keys((0, [0, 0, 0]), (0.3, [10, 0, 0], cubic), (3.0, [0, 0, 0], sine), (6.5, [-35, 0, 0], sine))},
        "head_center": {"rotation": keys((0, [0, 0, 0]), (0.3, [-20, 0, 0], cubic), (1.0, [-20, 0, 0]), (3.0, [-10, 0, 0], sine),
                                         (6.5, [55, 0, 6], "easeinquad"), (8.0, [60, 0, 6], sine))},
        "head_left": {"rotation": keys((0, [0, 0, 0]), (0.3, [-15, -10, 0], cubic), (3.0, [-5, -8, 0], sine), (5.0, [30, 0, -10], "easeinquad"),
                                       (6.5, [62, 10, -18], sine), (8.0, [65, 10, -18], sine))},
        "head_right": {"rotation": keys((0, [0, 0, 0]), (0.3, [-15, 10, 0], cubic), (3.6, [-5, 8, 0], sine), (5.6, [28, 0, 10], "easeinquad"),
                                        (6.9, [60, -10, 18], sine), (8.0, [65, -10, 18], sine))},
    }, loop="hold_on_last_frame")

    write_model("saprocelestial_wither", geo, img, glow, {
        "idle": idle, "cast_volley": cast_volley, "cast_slash": cast_slash, "cast_beam": cast_beam, "cast_comet": cast_comet,
        "roar": roar, "split": split, "transform": transform, "stagger": stagger, "last_light": last_light,
        "nova_charge": nova_charge, "nova_release": nova_release, "death": death,
    })


# ------------------------------------------------------------------------------------------- the Sundered Halo

def halo():
    """The hub of the gold wheel: a faceted core, four spokes and a flare. The wheel's rim is drawn by the mod."""
    c = (0, 40, 0)
    bones = [
        Bone("root", None, c),
        Bone("core", "root", c, cubes=[
            Cube((-5, 35, -5), (10, 10, 10), "core"),
            Cube((-4, 36, -4), (8, 8, 8), "core", uv="facet", pivot=c, rotation=(0, 0, 45)),
            Cube((-4, 36, -4), (8, 8, 8), "core", uv="facet", pivot=c, rotation=(45, 0, 0)),
            Cube((-4, 36, -4), (8, 8, 8), "core", uv="facet", pivot=c, rotation=(0, 45, 0)),
        ]),
        Bone("spokes", "root", c),
        # one bone per spoke, turning about the spoke's own middle, so they can fly apart
        Bone("spoke_up", "spokes", (0, 60, 0), cubes=[
            Cube((-1, 45, -1), (2, 27, 2), "gold", uv="spoke_v"), Cube((-2, 72, -1), (4, 4, 2), "gold", uv="cap")]),
        Bone("spoke_down", "spokes", (0, 20, 0), cubes=[
            Cube((-1, 8, -1), (2, 27, 2), "gold", uv="spoke_v"), Cube((-2, 4, -1), (4, 4, 2), "gold", uv="cap")]),
        Bone("spoke_left", "spokes", (20, 40, 0), cubes=[
            Cube((5, 39, -1), (27, 2, 2), "gold", uv="spoke_h"), Cube((32, 38, -1), (4, 4, 2), "gold", uv="cap")]),
        Bone("spoke_right", "spokes", (-20, 40, 0), cubes=[
            Cube((-32, 39, -1), (27, 2, 2), "gold", uv="spoke_h"), Cube((-36, 38, -1), (4, 4, 2), "gold", uv="cap")]),
        # a diagonal cross between the spokes; the animations keep it at scale 0 except while it flares
        Bone("flare", "root", c, rotation=(0, 0, 45), cubes=[
            Cube((-30, 39, 0), (60, 2, 1), "flare"),
            Cube((-1, 10, 0), (2, 60, 1), "flare"),
            Cube((-16, 38, -1), (32, 4, 3), "flare"),
            Cube((-2, 24, -1), (4, 32, 3), "flare"),
        ]),
    ]

    def painter(img, glow, style, faces, rng):
        for rect in faces.values():
            if style == "flare":
                paint_flare(img, glow, rect)
            else:
                paint_gold(img, glow, rect, rng, hot=0.9 if style == "core" else 0.5)

    geo, img, glow = build_model("sundered_halo", bones, 128, painter, GOLD, (6, 6, 2.5))

    s = "query.anim_time"
    hidden = {"scale": [0, 0, 0]}
    spin = animation(2.0, {
        "spokes": {"rotation": [0, 0, f"{s} * 180"]},
        "core": {
            "rotation": [f"{s} * 180", f"{s} * 360", 0],
            "scale": [f"math.sin({s} * 360) * 0.08 + 1", f"math.sin({s} * 360) * 0.08 + 1", f"math.sin({s} * 360) * 0.08 + 1"],
        },
        "flare": hidden,
    }, loop=True)
    # only the flare bone, so it can play on its own controller over spin / anchored
    flare = animation(0.8, {
        "flare": {
            "rotation": keys((0, [0, 0, 0]), (0.8, [0, 0, 90])),
            "scale": keys((0, [0, 0, 0]), (0.25, [1.6, 1.6, 1.6], "easeoutcubic"), (0.8, [0, 0, 0], "easeincubic")),
        },
    })
    anchored = animation(2.0, {
        "root": {"position": [f"math.sin({s} * 1440) * 0.4", f"math.sin({s} * 1260) * 0.4", 0]},
        "spokes": {"rotation": [f"math.sin({s} * 180) * 6", f"math.sin({s} * 360) * 4", f"math.sin({s} * 180 + 90) * 10"]},
        "core": {
            "rotation": [f"math.sin({s} * 180) * 20", f"{s} * 180", 0],
            "scale": [f"math.sin({s} * 720) * 0.05 + 0.9", f"math.sin({s} * 720) * 0.05 + 0.9", f"math.sin({s} * 720) * 0.05 + 0.9"],
        },
        "flare": hidden,
    }, loop=True)

    def flies(direction, spin_by):
        x, y = direction
        return {
            "position": keys((0, [0, 0, 0]), (0.6, [x * 26, y * 26, 0], "easeoutcubic"), (1.0, [x * 40, y * 40, 0])),
            "rotation": keys((0, [0, 0, 0]), (1.0, spin_by)),
            "scale": keys((0, [1, 1, 1]), (0.5, [1, 1, 1]), (1.0, [0, 0, 0], "easeinquad")),
        }

    # holds its last pose (nothing left), so the entity can be removed whenever
    breaking = animation(1.0, {
        "core": {
            "rotation": keys((0, [0, 0, 0]), (1.0, [360, 540, 0], "easeincubic")),
            "scale": keys((0, [1, 1, 1]), (0.15, [1.5, 1.5, 1.5], "easeoutcubic"), (0.4, [1.2, 1.2, 1.2]), (1.0, [0, 0, 0], "easeincubic")),
        },
        "spoke_up": flies((0, 1), [0, 0, 200]),
        "spoke_down": flies((0, -1), [0, 0, -160]),
        "spoke_left": flies((1, 0), [140, 0, 60]),
        "spoke_right": flies((-1, 0), [-120, 0, -80]),
        "flare": {
            "rotation": keys((0, [0, 0, 0]), (1.0, [0, 0, 180])),
            "scale": keys((0, [0, 0, 0]), (0.12, [2.2, 2.2, 2.2], "easeoutcubic"), (0.5, [0.6, 0.6, 0.6]), (1.0, [0, 0, 0], "easeincubic")),
        },
    }, loop="hold_on_last_frame")

    write_model("sundered_halo", geo, img, glow, {"spin": spin, "flare": flare, "anchored": anchored, "break": breaking})


# --------------------------------------------------------------------------------------------- the ritual egg

def egg_ritual():
    """The dragon egg's shape as a model, so the ritual can spin it."""
    layers = [((6, 15, 6), (10, 16, 10)), ((5, 14, 5), (11, 15, 11)), ((4, 13, 4), (12, 14, 12)), ((3, 11, 3), (13, 13, 13)),
              ((2, 8, 2), (14, 11, 14)), ((1, 3, 1), (15, 8, 15)), ((2, 1, 2), (14, 3, 14)), ((3, 0, 3), (13, 1, 13))]
    cubes = [Cube((a[0] - 8, a[1], a[2] - 8), (b[0] - a[0], b[1] - a[1], b[2] - a[2])) for a, b in layers]
    bones = [Bone("root", None, (0, 0, 0)), Bone("egg", "root", (0, 8, 0), cubes=cubes)]

    def painter(img, glow, style, faces, rng):
        for face, rect in faces.items():
            paint_bone(img, None, rect, face, rng, veins=0.8, vein_strength=0.55, stains=0.05)

    geo, img, _ = build_model("egg_ritual", bones, 128, painter, SHADOW + (BONE - SHADOW) * 0.9, (2, 2, 0.5))
    s = "query.anim_time"
    write_model("egg_ritual", geo, img, None, {
        "spin": animation(1.0, {"egg": {"rotation": [0, f"{s} * 360", 0]}}, loop=True),
        # two turns and one wobble per loop
        "spin_fast": animation(0.6, {"egg": {"rotation": [f"math.sin({s} * 600) * 5", f"{s} * 1200", f"math.cos({s} * 600) * 5"]}}, loop=True),
    })


# --------------------------------------------------------------------------------- textures for vanilla models

def seraph_skulls():
    """For the vanilla wither-skull model: one 8x8x8 box at (0, 35) of a 64x64 sheet."""
    faces = box_faces(0, 35, 8, 8, 8)

    # Ossified: bone white, gold cracks. You can shoot it.
    rng = rng_for("seraph_skull_ossified")
    img = canvas(64, 64, SHADOW + (BONE - SHADOW) * 0.9)
    for face, rect in faces.items():
        paint_bone(img, None, rect, face, rng, veins=4.0, stains=0.06)
    x, y, _, _ = faces["north"]
    for ex in (1, 5):
        fill(img, x + ex, y + 2, 2, 2, VOID)
    fill(img, x + 3, y + 5, 2, 1, VOID)
    for tx in (1, 3, 4, 6):
        fill(img, x + tx, y + 7, 1, 1, VOID)
    save(img, TEX / "entity" / "seraph_skull_ossified.png")

    # Void: a hole in the world with a magenta rim. You can't.
    rng = rng_for("seraph_skull_void")
    img = canvas(64, 64, VOID)
    for rect in faces.values():
        x, y, w, h = rect
        speck = rng.random((h, w)) < 0.08
        col = np.where(speck[..., None], ABYSS, VOID)
        rim = edge_distance(w, h) == 0
        col = np.where(rim[..., None], MAGENTA, col)
        img[y:y + h, x:x + w, :3] = col
    x, y, _, _ = faces["north"]
    for ex in (1, 5):
        fill(img, x + ex, y + 3, 2, 1, MAGENTA)
    fill(img, x + 2, y + 2, 1, 1, MAGENTA)
    fill(img, x + 5, y + 2, 1, 1, MAGENTA)
    save(img, TEX / "entity" / "seraph_skull_void.png")


def sapro_moth():
    """For the vanilla Vex model (32x32): a pale body, dusty wings that thin out toward their tips."""
    rng = rng_for("sapro_moth")
    pale = SHADOW + (BONE - SHADOW) * 0.92
    img = canvas(32, 32, pale)
    img[..., :3] *= (1.0 - 0.07 * rng.random((32, 32)))[..., None]
    dust = value_noise(rng, 32, 32, 6, 6)
    img[..., :3] += (ROT - img[..., :3]) * (np.clip(dust - 0.6, 0, 1) * 0.3)[..., None]

    # the head (5x5x5 at 0,0): two dark eyes on its front, a darker crown
    head = box_faces(0, 0, 5, 5, 5)
    x, y, w, h = head["north"]
    fill(img, x + 1, y + 2, 1, 2, VOID)
    fill(img, x + 3, y + 2, 1, 2, VOID)
    fill(img, x + 1, y + 2, 1, 1, ROT)
    fill(img, x + 3, y + 2, 1, 1, ROT)
    x, y, w, h = head["up"]
    img[y:y + h, x:x + w, :3] *= 0.93
    # the body (3x4x2 at 0,10) and the arms: segments
    for u, v, dx, dy, dz in ((0, 10, 3, 4, 2), (23, 0, 2, 4, 2), (23, 6, 2, 4, 2)):
        for face in ("side_a", "north", "side_b", "south"):
            x, y, w, h = box_faces(u, v, dx, dy, dz)[face]
            img[y + 1:y + h:2, x:x + w, :3] *= 0.9
    # the abdomen (3x5x2 at 0,16): a wisp that fades out downward
    fill(img, 0, 16, 10, 7, pale, 0)
    for face in ("side_a", "north", "side_b", "south"):
        x, y, w, h = box_faces(0, 16, 3, 5, 2)[face]
        for row in range(h):
            fill(img, x, y + row, w, 1, pale + (BLUSH - pale) * (row / h) * 0.5, 170 - 30 * row)
    # the wings (0x5x8 at 16,14). The box has no thickness, so its two sides lie on each other: like vanilla, only
    # one of them (x 16..24, the root at x = 24, the tip at x = 16) is painted and the other is left clear.
    fill(img, 16, 14, 16, 13, pale, 0)
    wx, wy = 16, 22
    for col in range(8):
        t = 1.0 - col / 7.0  # 0 at the root, 1 at the tip
        for row in range(5):
            # a rounded outline: the tip is narrower
            if t > 0.85 and row in (0, 4):
                continue
            if t > 0.6 and row == 4 and col % 2 == 0:
                continue
            color = BLUSH + (ROT - BLUSH) * t
            color = color * (0.86 + 0.14 * rng.random())
            if row == 0 or (row + col) % 4 == 0:
                color = color * 0.8  # the leading edge and the veins
            fill(img, wx + col, wy + row, 1, 1, color, 235 - 150 * t)
    # an eye spot, the way moths have them
    fill(img, wx + 3, wy + 2, 1, 1, VOID, 220)
    fill(img, wx + 4, wy + 2, 1, 1, BONE, 220)
    save(img, TEX / "entity" / "sapro_moth.png")


def fallen_cherub():
    """For the vanilla skeleton model (64x32): rotting bone white, gold cracks, purple stains, an open ribcage."""
    rng = rng_for("fallen_cherub")
    img = canvas(64, 32)  # clear: the model's "hat" layer and the gaps between the ribs must stay see-through
    parts = {"head": (0, 0, 8, 8, 8), "body": (16, 16, 8, 12, 4), "arm": (40, 16, 2, 12, 2), "leg": (0, 16, 2, 12, 2)}
    for name, (u, v, dx, dy, dz) in parts.items():
        for face, rect in box_faces(u, v, dx, dy, dz).items():
            paint_bone(img, None, rect, face, rng, veins=1.8 if name == "head" else 1.2, tone=0.97, stains=0.3)
    # the face
    x, y, _, _ = box_faces(0, 0, 8, 8, 8)["north"]
    for ex in (1, 5):
        fill(img, x + ex, y + 3, 2, 2, VOID)
        fill(img, x + ex + (1 if ex == 1 else 0), y + 4, 1, 1, MAGENTA)
    fill(img, x + 3, y + 5, 2, 1, VOID)
    for tx in (2, 4, 5):
        fill(img, x + tx, y + 7, 1, 1, VOID)
    # the ribcage: a spine, four ribs and a pelvis; everything between them is cut out
    body = box_faces(16, 16, 8, 12, 4)
    for face in ("side_a", "north", "side_b", "south"):
        x, y, w, h = body[face]
        for row in range(h):
            if row in (0, 2, 4, 6) or row >= 10:
                continue
            for col in range(w):
                spine = face in ("north", "south") and col in (3, 4)
                if not spine:
                    fill(img, x + col, y + row, 1, 1, VOID, 0)
    save(img, TEX / "entity" / "fallen_cherub.png")


# ------------------------------------------------------------------------------------------- blocks and items

def egg_block():
    """16x16, tiles: the dragon egg model takes odd bits of it for each of its steps."""
    rng = rng_for("saprocelestial_egg")
    soft = fbm(rng, 16, 16, 3, 3, 2)
    k = 1.0 - 0.10 * soft - 0.03 * rng.random((16, 16))
    col = SHADOW + (BONE - SHADOW) * k[..., None]
    mask = np.zeros((16, 16), dtype=bool)
    for _ in range(3):
        crack(rng, mask, (rng.uniform(0, 16), rng.uniform(0, 16)), rng.uniform(0, math.tau), 11, branch=0.05, wrap=True)
    col[mask] += (GOLD - col[mask]) * 0.42
    img = canvas(16, 16, BONE)
    img[..., :3] = col
    save(img, TEX / "block" / "saprocelestial_egg.png")


def abyss_floor():
    """16 frames of 16x16: a dark floor with stars that twinkle. Tiles, and loops."""
    rng = rng_for("abyss_floor")
    frames, size = 16, 16
    deep = fbm(rng, size, size, 4, 4, 2)
    drift = fbm(rng, size, size, 2, 2, 2)
    spots = rng.permutation(size * size)[:10]
    colors = [ROT, MAGENTA, BLUSH, ROT, BLUSH, MAGENTA, ROT, BLUSH, MAGENTA, MINT]  # one rare mint star
    phases = rng.uniform(0, math.tau, len(spots))
    speeds = rng.choice((1, 1, 2), len(spots))
    img = canvas(size, size * frames, ABYSS)
    for f in range(frames):
        # a faint haze that slides one pixel a frame, so it is back where it began after 16
        haze = np.roll(drift, f, axis=1)
        col = ABYSS + (ROT - ABYSS) * (0.22 * deep ** 2 + 0.10 * haze)[..., None]
        col += (DUSK - col) * (0.15 * (1 - deep))[..., None]
        for i, spot in enumerate(spots):
            sy, sx = divmod(int(spot), size)
            b = (0.5 + 0.5 * math.cos(math.tau * speeds[i] * f / frames + phases[i])) ** 2
            star = colors[i] + (WHITE - colors[i]) * 0.35 * b
            if colors[i] is ROT:
                star = star * 1.5  # royal rot alone is too dark to read as a star
            col[sy, sx] += (np.minimum(star, 255) - col[sy, sx]) * (0.25 + 0.75 * b)
            for oy, ox in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                p = col[(sy + oy) % size, (sx + ox) % size]
                p += (np.minimum(star, 255) - p) * 0.22 * b * b
        img[f * size:(f + 1) * size, :, :3] = col
    save(img, TEX / "block" / "abyss_floor.png")
    write_json({"animation": {"frametime": 6, "interpolate": True}}, TEX / "block" / "abyss_floor.png.mcmeta")


def nucleo_block():
    """16x16 bone-white speckle. Only the block's break particles use it."""
    rng = rng_for("calcified_nucleoagglomerate")
    r = rng.random((16, 16))
    k = np.where(r < 0.12, 0.72, np.where(r < 0.3, 0.88, 1.0)) * (1.0 - 0.04 * rng.random((16, 16)))
    col = SHADOW + (BONE - SHADOW) * k[..., None]
    col[rng.random((16, 16)) < 0.03] = GOLD
    img = canvas(16, 16, BONE)
    img[..., :3] = col
    save(img, TEX / "block" / "calcified_nucleoagglomerate.png")


BONE_SHARD = (
    "................",
    "............gg..",
    "...........gwwg.",
    "..........gwwbd.",
    ".........gwwbd..",
    "....gg..gwwbd...",
    "...gwbggwwbd....",
    "...gwwwwwbd.....",
    "....gbwwbd......",
    "....gwwwbd......",
    "...gwwbbwd......",
    "..gwwbddbd......",
    ".gwwbd..dd......",
    ".gwbd...........",
    "..dd............",
    "................",
)


def bone_particle_item():
    """A small glowing shard of bone: white, gold edged."""
    assert len(BONE_SHARD) == 16 and all(len(row) == 16 for row in BONE_SHARD)
    colors = {"w": WHITE, "b": BONE * 0.94, "g": GOLD, "d": GOLD_DEEP + (GOLD - GOLD_DEEP) * 0.4}
    img = canvas(16, 16)
    solid = np.zeros((16, 16), dtype=bool)
    for y, row in enumerate(BONE_SHARD):
        for x, ch in enumerate(row):
            if ch != ".":
                fill(img, x, y, 1, 1, colors[ch])
                solid[y, x] = True
    near = grow(solid) & ~solid
    far = grow(grow(solid)) & ~solid & ~near
    img[near, :3] = GOLD_HOT
    img[near, 3] = 110
    img[far, :3] = GOLD_HOT
    img[far, 3] = 40
    save(img, TEX / "item" / "nucleophilic_bone_particle.png")


def heart_item():
    """A black core, a thin white-gold ring, a magenta glow."""
    size, ss = 16, 4
    img = canvas(size, size)
    for y in range(size):
        for x in range(size):
            acc = np.zeros(4)
            for sy in range(ss):
                for sx in range(ss):
                    px = x + (sx + 0.5) / ss - size / 2
                    py = y + (sy + 0.5) / ss - size / 2
                    r = math.hypot(px, py)
                    if r < 3.7:
                        c, a = VOID, 1.0
                    elif r < 4.3:
                        c, a = ABYSS, 1.0
                    elif r < 5.4:
                        t = (px + py) / (2 * r) * 0.5 + 0.5  # white up-left, gold down-right
                        c, a = WHITE + (GOLD - WHITE) * t, 1.0
                    else:
                        c, a = MAGENTA + (BLUSH - MAGENTA) * 0.2, max(0.0, 1.0 - (r - 5.4) / 2.4) ** 1.5 * 0.8
                    # the disk, seen nearly edge on: a bright line across the hole
                    line = abs(py - px * 0.14)
                    if line < 0.55 and abs(px) < 7.2:
                        hot = 1.0 - abs(px) / 7.2
                        c, a = GOLD + (WHITE - GOLD) * hot, max(a, 0.55 + 0.45 * hot)
                    acc[:3] += c * a
                    acc[3] += a
            if acc[3] > 0:
                img[y, x, :3] = acc[:3] / acc[3]
                img[y, x, 3] = 255 * acc[3] / (ss * ss)
    save(img, TEX / "item" / "saprocelestial_heart.png")


# --------------------------------------------------------------------------- the sky and the floor (grayscale)

class Light:
    """A grayscale + alpha picture built up from soft dots and lines. Whatever covers a pixel most decides its gray."""

    def __init__(self, w, h, wrap_y):
        self.w, self.h, self.wrap_y = w, h, wrap_y
        self.gray = np.zeros((h, w))
        self.alpha = np.zeros((h, w))

    def put(self, x, y, alpha, gray):
        x %= self.w
        if self.wrap_y:
            y %= self.h
        elif not 0 <= y < self.h:
            return
        if alpha > self.alpha[y, x]:
            self.alpha[y, x] = alpha
            self.gray[y, x] = max(self.gray[y, x], gray)

    def dot(self, cx, cy, radius, gray, peak=1.0):
        reach = int(math.ceil(radius * 2.5))
        bx, by = int(math.floor(cx)), int(math.floor(cy))
        for oy in range(-reach, reach + 1):
            for ox in range(-reach, reach + 1):
                d = math.hypot(bx + ox + 0.5 - cx, by + oy + 0.5 - cy)
                a = peak * math.exp(-1.2 * (d / radius) ** 2)
                if a >= 0.03:
                    self.put(bx + ox, by + oy, a, gray)

    def line(self, x0, y0, x1, y1, gray, peak):
        steps = max(1, int(math.hypot(x1 - x0, y1 - y0) * 3))
        for i in range(steps + 1):
            t = i / steps
            self.dot(x0 + (x1 - x0) * t, y0 + (y1 - y0) * t, 0.55, gray, peak)

    def image(self):
        return light_image(self.gray * self.alpha)


def light_image(bright):
    """A light picture: brightness in the colour, fully opaque. The mod adds these to what is behind them, tinted.
    (The game's textured shader drops pixels under a tenth opaque, so the softness can't be in the alpha.)"""
    h, w = bright.shape
    img = canvas(w, h)
    for c in range(3):
        img[..., c] = np.clip(bright, 0, 1) * 255
    img[..., 3] = 255
    return img


def abyss_stars():
    """256x256, tiles both ways: the star layer of the floor under the sea. The mod tints it."""
    rng = rng_for("abyss_stars")
    size = 256
    light = Light(size, size, True)
    for _ in range(260):  # dust
        light.dot(rng.uniform(0, size), rng.uniform(0, size), rng.uniform(0.45, 0.7), rng.uniform(0.5, 0.85), rng.uniform(0.5, 0.9))
    for _ in range(90):
        light.dot(rng.uniform(0, size), rng.uniform(0, size), rng.uniform(0.7, 1.1), rng.uniform(0.8, 1.0))
    for i in range(22):  # the big ones; most get four rays
        cx, cy = rng.uniform(0, size), rng.uniform(0, size)
        light.dot(cx, cy, rng.uniform(1.2, 1.7), 1.0)
        if i < 16:
            reach = int(rng.integers(5, 10))
            for k in range(1, reach + 1):
                a = (1.0 - k / (reach + 1.0)) ** 1.5
                for ox, oy in ((k, 0), (-k, 0), (0, k), (0, -k)):
                    light.dot(cx + ox, cy + oy, 0.55, 1.0, a)
    for _ in range(9):  # faint runes: a few strokes between points of a small 3x3 grid, sometimes a ring
        gx, gy = rng.uniform(0, size), rng.uniform(0, size)
        step = rng.uniform(5, 8)
        nodes = [(gx + (i % 3) * step, gy + (i // 3) * step) for i in rng.permutation(9)[:int(rng.integers(3, 6))]]
        for a, b in zip(nodes, nodes[1:]):
            light.line(a[0], a[1], b[0], b[1], 0.75, 0.6)
        if rng.random() < 0.6:
            cx, cy = nodes[0]
            radius = rng.uniform(1.8, 2.8)
            for k in range(24):
                light.dot(cx + math.cos(k / 24 * math.tau) * radius, cy + math.sin(k / 24 * math.tau) * radius, 0.5, 0.75, 0.6)
    save(light.image(), TEX / "environment" / "abyss_stars.png")


def abyss_nebula():
    """128x128, tiles both ways: soft clouds of light, the glow between the floor's stars."""
    rng = rng_for("abyss_nebula")
    size = 128
    cloud = fbm(rng, size, size, 4, 4, 4)
    veil = fbm(rng, size, size, 3, 3, 3)
    bright = np.clip((cloud - 0.42) / 0.4, 0, 1) ** 1.6 * (0.45 + 0.55 * veil)
    save(light_image(bright), TEX / "environment" / "abyss_nebula.png")


def accretion():
    """256x64, tiles along u. u goes round the disk, v from its inner edge (top) to its outer edge. The mod tints it."""
    rng = rng_for("accretion")
    w, h = 256, 64
    streak = 0.5 * value_noise(rng, w, h, 8, 32, True, False) + 0.3 * value_noise(rng, w, h, 16, 64, True, False) \
        + 0.2 * value_noise(rng, w, h, 4, 16, True, False)
    for row in range(h):  # shear the streaks, so they trail the way a spinning disk's do
        streak[row] = np.roll(streak[row], int(round(row * 0.75)))
    streak = np.clip((streak - 0.25) / 0.5, 0, 1) ** 1.3
    v = (np.arange(h) / (h - 1.0))[:, None]
    profile = np.exp(-2.1 * v)  # brightest at the inner edge
    hot_ring = np.exp(-((v - 0.10) / 0.045) ** 2) * (0.6 + 0.4 * streak)
    fade = smoothstep(0.0, 0.07, v) * (1.0 - smoothstep(0.55, 1.0, v))
    bright = fade * ((0.38 + 0.62 * streak) * (0.22 + 0.78 * profile) + 0.45 * hot_ring)
    save(light_image(bright), TEX / "environment" / "accretion.png")


def lens_stars():
    """256x64, tiles along u: dots and short arcs, wrapped round a black hole as the stars its gravity smears."""
    rng = rng_for("lens_stars")
    w, h = 256, 64
    light = Light(w, h, False)
    for _ in range(70):
        light.dot(rng.uniform(0, w), rng.uniform(3, h - 3), rng.uniform(0.5, 1.0), rng.uniform(0.6, 1.0), rng.uniform(0.6, 1.0))
    for _ in range(40):
        x0, y = int(rng.integers(0, w)), int(rng.integers(4, h - 4))
        length = int(rng.integers(6, 34))
        gray, peak = rng.uniform(0.6, 1.0), rng.uniform(0.5, 1.0)
        thick = rng.random() < 0.3
        for i in range(length):
            a = peak * math.sin(math.pi * (i + 0.5) / length) ** 0.8
            light.put(x0 + i, y, a, gray)
            if thick:
                light.put(x0 + i, y + 1, a * 0.5, gray)
    rows = np.arange(h)[:, None]
    light.alpha *= smoothstep(0, 6, rows) * smoothstep(0, 6, h - 1 - rows)
    save(light.image(), TEX / "environment" / "lens_stars.png")


def glow():
    """64x64: a soft round glow, dark at its edge."""
    size = 64
    ys, xs = np.mgrid[0:size, 0:size]
    r = np.hypot(xs + 0.5 - size / 2, ys + 0.5 - size / 2) / (size / 2)
    save(light_image(np.clip(1.0 - r, 0, 1) ** 2.2), TEX / "environment" / "glow.png")


def main():
    print("Writing to " + ASSETS.relative_to(ROOT).as_posix())
    egg_block()
    abyss_floor()
    nucleo_block()
    bone_particle_item()
    heart_item()
    seraph_skulls()
    sapro_moth()
    fallen_cherub()
    wither()
    halo()
    egg_ritual()
    abyss_stars()
    abyss_nebula()
    accretion()
    lens_stars()
    glow()


if __name__ == "__main__":
    main()
