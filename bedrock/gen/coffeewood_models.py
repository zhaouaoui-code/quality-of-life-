"""The models of the things that are made of coffee wood. Everything here looks north, and places are those of Java: west, down and north are 0, and 16 is the other end."""
from .lib import default_uv

SIDES = ("north", "south", "west", "east")
# How thick a door and a trapdoor are, in pixels
DOOR = 3
TRAPDOOR = 2.92
# How a block is turned in a slot and in a hand, like those of the game
SLOT, HAND = 225, 45


def box(a, b, material="wood", without="", **uv):
    """A box with the part of the texture on it that is in the same place, like in Java. uv is for sides that show another part, without names sides that nobody can see."""
    faces = {}
    for side in ("up", "down", *SIDES):
        if side in without.split():
            continue
        u, v, end_u, end_v = uv.get(side) or default_uv(side, a, b)
        if side in ("up", "down"):
            # Bedrock looks at these two sides from the other end
            u, v, end_u, end_v = end_u, end_v, u, v
        faces[side] = {"uv": [u, v], "uv_size": [round(end_u - u, 4), round(end_v - v, 4)], "material_instance": material}
    return {"origin": [8 - b[0], a[1], a[2] - 8], "size": [round(b[i] - a[i], 4) for i in range(3)], "uv": faces}


def bone(name, *boxes):
    return {"name": name, "pivot": [0, 0, 0], "cubes": list(boxes)}


def display(slot=SLOT, hand=HAND, scale=0.625, down=0):
    """How a model is shown as an item. Like every block of the game, apart from the way it looks."""
    held = {"rotation": [75, hand, 0], "translation": [0, 2.5, 0], "scale": [0.375] * 3}
    return {
        "gui": {"rotation": [30, slot, 0], "translation": [0, -down, 0], "scale": [scale] * 3},
        "ground": {"translation": [0, 3, 0], "scale": [0.25] * 3},
        "fixed": {"scale": [0.5] * 3},
        "thirdperson_righthand": held, "thirdperson_lefthand": held,
        "firstperson_righthand": {"rotation": [0, hand, 0], "scale": [0.4] * 3},
        "firstperson_lefthand": {"rotation": [0, hand + 180, 0], "scale": [0.4] * 3},
    }


def half(name, low):
    return bone(name, box([0, low, 0], [16, low + 8, 16]))


# Where the higher part of stairs is, for every kind of corner, as (x, z, width, depth) without their lower half
STEPS = {
    "none": [(0, 0, 16, 8)],
    "inner_left": [(0, 0, 16, 8), (0, 8, 8, 8)],
    "inner_right": [(0, 0, 16, 8), (8, 8, 8, 8)],
    "outer_left": [(0, 0, 8, 8)],
    "outer_right": [(8, 0, 8, 8)],
}


def steps(corner, top):
    """The boxes of stairs as (from, to), first the half that is whole."""
    low, high = (8, 0) if top else (0, 8)
    return [([0, low, 0], [16, low + 8, 16]), *(([x, high, z], [x + width, high + 8, z + depth]) for x, z, width, depth in STEPS[corner])]


def stairs():
    """What is on top of stairs that are not upside down is called top, so it can be another picture."""
    bones = []
    for top in (False, True):
        kind = "top" if top else "bottom"
        bones.append(half(f"{kind}_base", 8 if top else 0))
        for name, (x, z, width, depth) in {"back": (0, 0, 16, 8), "back_left": (0, 0, 8, 8), "back_right": (8, 0, 8, 8), "front_left": (0, 8, 8, 8), "front_right": (8, 8, 8, 8)}.items():
            high = 0 if top else 8
            hidden = "up" if top else "down"
            bones.append(bone(f"{kind}_{name}", box([x, high, z], [x + width, high + 8, z + depth], without=hidden + (" north" if name.startswith("front") else ""))))
    for part in bones:
        if part["name"].startswith("bottom"):
            part["cubes"][0]["uv"]["up"]["material_instance"] = "top"
    return bones


def stairs_shown():
    """Which parts of stairs can be seen."""
    corner = "q.block_state('minecraft:corner')"
    when = {"base": "", "back": [f"{corner} != 'outer_left'", f"{corner} != 'outer_right'"], "back_left": [f"{corner} == 'outer_left'"], "back_right": [f"{corner} == 'outer_right'"],
            "front_left": [f"{corner} == 'inner_left'"], "front_right": [f"{corner} == 'inner_right'"]}
    return {f"{kind}_{name}": " && ".join([f"q.block_state('minecraft:vertical_half') == '{kind}'", *conditions]) for kind in ("bottom", "top") for name, conditions in when.items()}


def slab():
    return [half("bottom", 0), half("top", 8)]


def fence():
    rails = {"north": ([7, 0, 0], [9, 0, 6]), "south": ([7, 0, 10], [9, 0, 16]), "west": ([0, 0, 7], [6, 0, 9]), "east": ([10, 0, 7], [16, 0, 9])}
    opposite = dict(zip(SIDES, ("south", "north", "east", "west")))
    return [bone("post", box([6, 0, 6], [10, 16, 10])), *(
        bone(side, *(box([a[0], low, a[2]], [b[0], low + 3, b[2]], without=opposite[side]) for low in (6, 12))) for side, (a, b) in rails.items())]


def fence_item():
    rails = []
    for low in (5, 13):
        for z, length in ((-2, 2), (4, 8), (16, 2)):
            # The texture starts anew where the next fence would begin
            at, high, deep = z % 16, 14 - low, 16 - low
            rails.append(box([7, low, z], [9, low + 2, z + length], **dict.fromkeys(("west", "east"), [at, high, at + length, deep]), **dict.fromkeys(("up", "down"), [7, at, 9, at + length])))
    return [bone("fence", box([6, 0, 0], [10, 16, 4]), box([6, 0, 12], [10, 16, 16]), *rails)]


def gate():
    """It opens to the north. Between two walls it hangs 3 pixels lower."""
    bones = []
    for name, down in (("", 0), ("low_", 3)):
        def part(a, b, without=""):
            return box([a[0], a[1] - down, a[2]], [b[0], b[1] - down, b[2]], without=without)

        bones.append(bone(f"{name}posts", part([0, 5, 7], [2, 16, 9]), part([14, 5, 7], [16, 16, 9])))
        bones.append(bone(f"{name}closed", part([6, 6, 7], [10, 15, 9]), *(part([x, y, 7], [x + 4, y + 3, 9], without="west east") for x in (2, 10) for y in (6, 12))))
        bones.append(bone(f"{name}open", *(part([x, 6, 1], [x + 2, 15, 3]) for x in (0, 14)), *(part([x, y, 3], [x + 2, y + 3, 7], without="north south") for x in (0, 14) for y in (6, 12))))
    return bones


def plate():
    return [bone("up", box([1, 0, 1], [15, 1, 15])), bone("down", box([1, 0, 1], [15, 0.5, 15]))]


def button():
    """It sits on the block to the south of it."""
    return [bone("out", box([5, 6, 14], [11, 10, 16])), bone("in", box([5, 6, 15], [11, 10, 16]))]


def button_item():
    return [bone("button", box([5, 6, 6], [11, 10, 10]))]


def door():
    """Half of a door. Its texture has the hinge on the left, seen from where the player stood."""
    usual, turned, edge, other = [0, 0, 16, 16], [16, 0, 0, 16], [0, 0, DOOR, 16], [DOOR, 0, 0, 16]

    def panel(a, b, **uv):
        wide = a[0] == 0 and b[0] == 16
        ends = [0, 0, 16, DOOR] if wide else [0, 0, DOOR, 16]
        return box(a, b, **{"up": ends, "down": ends, **dict.fromkeys(("west", "east") if wide else ("north", "south"), edge), **uv})

    return [
        bone("left_closed", panel([0, 0, 16 - DOOR], [16, 16, 16], south=usual, north=turned)),
        bone("right_closed", panel([0, 0, 16 - DOOR], [16, 16, 16], south=turned, north=usual)),
        # The hinge stays where it is, at the corner next to the player
        bone("left_open", panel([0, 0, 0], [DOOR, 16, 16], west=turned, east=usual, south=other)),
        bone("right_open", panel([16 - DOOR, 0, 0], [16, 16, 16], east=usual, west=turned, south=edge)),
    ]


def trapdoor():
    edge = [0, 0, 16, 3]
    return [bone("trapdoor", box([0, 0, 0], [16, TRAPDOOR, 16], north=edge, south=edge, west=edge, east=edge, up=[0, 0, 16, 16], down=[0, 0, 16, 16]))]
