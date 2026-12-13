"""Makes textures/mob_effect/cursed.png (18x18): the Cursed effect's icon, a sword struck through in the curse's purple.
Needs Pillow. Run from the bubble-neoforge folder."""
from PIL import Image

OUT = "src/main/resources/assets/bubble/textures/mob_effect/cursed.png"
OUTLINE = (24, 12, 36, 255)
BLADE = (214, 218, 230, 255)
BLADE_HI = (255, 255, 255, 255)
GUARD = (196, 150, 46, 255)
GRIP = (110, 72, 40, 255)
CURSE = (150, 76, 214, 255)  # a lighter shade of the effect's 0x5B2A86, so it shows on the dark frame
CURSE_HI = (204, 150, 255, 255)

img = Image.new("RGBA", (18, 18), (0, 0, 0, 0))
px = img.load()


def put(points, color):
    for x, y in points:
        if 0 <= x < 18 and 0 <= y < 18:
            px[x, y] = color


def outline(points):
    """A dark edge round a shape: every empty pixel next to it."""
    edge = set()
    for x, y in points:
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            edge.add((x + dx, y + dy))
    put([p for p in edge - set(points) if px[p[0] % 18, p[1] % 18][3] == 0], OUTLINE)


# the sword, point up and to the right
blade = [(6 + i, 11 - i) for i in range(9)] + [(7 + i, 11 - i) for i in range(8)]
grip = [(2, 15), (3, 14), (4, 13)]
guard = [(3, 10), (4, 11), (5, 12), (6, 13), (7, 14)]
sword = blade + grip + guard
outline(sword)
put(blade, BLADE)
put([(6 + i, 11 - i) for i in range(9)], BLADE_HI)
put(grip, GRIP)
put(guard, GUARD)

# struck through, the other way
strike = [(3 + i, 2 + i) for i in range(13)] + [(2 + i, 2 + i) for i in range(14)] + [(2 + i, 3 + i) for i in range(13)]
edge = set()
for x, y in strike:
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        edge.add((x + dx, y + dy))
put(edge - set(strike), OUTLINE)
put(strike, CURSE)
put([(2 + i, 2 + i) for i in range(14)], CURSE_HI)

img.save(OUT)
print("wrote", OUT)
