"""Makes textures/mob_effect/stunned.png (18x18): the Stunned effect's icon, three stars circling.
Needs Pillow. Run from the bubble-neoforge folder."""
from PIL import Image

OUT = "src/main/resources/assets/bubble/textures/mob_effect/stunned.png"
OUTLINE = (40, 28, 6, 255)
STAR = (242, 193, 78, 255)  # the effect's own colour, 0xF2C14E
STAR_HI = (255, 244, 190, 255)
RING = (150, 150, 165, 255)

img = Image.new("RGBA", (18, 18), (0, 0, 0, 0))
px = img.load()


def put(points, color):
    for x, y in points:
        if 0 <= x < 18 and 0 <= y < 18:
            px[x, y] = color


def star(cx, cy):
    """A small four-point star: a plus with a bright middle."""
    return [(cx, cy), (cx - 1, cy), (cx + 1, cy), (cx, cy - 1), (cx, cy + 1), (cx - 2, cy), (cx + 2, cy), (cx, cy - 2), (cx, cy + 2)]


# the path they circle on: a flat ring
ring = [(4, 9), (5, 8), (6, 7), (7, 7), (8, 7), (9, 7), (10, 7), (11, 7), (12, 8), (13, 9),
        (12, 10), (11, 11), (10, 11), (9, 11), (8, 11), (7, 11), (6, 11), (5, 10)]
put(ring, RING)

stars = [star(4, 5), star(13, 5), star(9, 13)]
edge = set()
for s in stars:
    for x, y in s:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            edge.add((x + dx, y + dy))
filled = {p for s in stars for p in s}
put(edge - filled, OUTLINE)
for s in stars:
    put(s, STAR)
    put(s[:1], STAR_HI)

img.save(OUT)
print("wrote", OUT)
