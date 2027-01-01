"""The mushroom hut: turns the structure of the Java mod into one of Bedrock, and writes how it generates on mushroom islands."""
from .lib import DATA, NS
from .structures import Structure, building, chest, loot, read_java, simple, translate

# The places and blocks of the hut come from Java, so both editions always have the same one.
SOURCE = DATA / "structure/mushroom_hut.nbt"
SOLID = {"red_mushroom_block", "brown_mushroom_block", "mushroom_stem", "stripped_spruce_wood", "mycelium", "dirt", "podzol", "moss_block", "mud_bricks", "bookshelf", "crafting_table", "spore_heart"}
SIDES = {"down": (0, -1, 0), "up": (0, 1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}
# Which sides of a mushroom block show the skin, for every value of huge_mushroom_bits. The others show pores.
CAPS = {0: "", 5: "up", 2: "up north", 4: "up west", 6: "up east", 8: "up south", 1: "up west north", 3: "up north east", 7: "up south west", 9: "up east south", 14: "up down north south west east"}
LOOT = "chests/mushroom_hut"
MIDDLE = 13
# How deep the ground under the hut goes, for the places where the island falls away below it
DEPTH = 16
# No hut where its floor would be below this height, so none stands in the sea around an island
LOWEST_FLOOR = 63


def visible(blocks, place, palette):
    """The sides of a mushroom block that somebody can see, and whether each of them has skin."""
    block = palette[blocks[place]]
    seen = {}
    for side, step in SIDES.items():
        other = blocks.get(tuple(a + b for a, b in zip(place, step)))
        if other is None or simple(palette[other]["Name"]).removeprefix(f"{NS}:") not in SOLID:
            seen[side] = block["Properties"][side] == "true"
    return seen


def mushroom_bits(name, seen):
    if name == "mushroom_stem":
        return 15
    return min(CAPS, key=lambda bits: sum((side in CAPS[bits].split()) != skin for side, skin in seen.items()))


def foundation(x, z):
    """What holds the hut where the ground is lower: stems below the walls, earth below everything else, and below the way to the door."""
    far = ((x - MIDDLE) ** 2 + (z - MIDDLE) ** 2) ** 0.5
    if 7.5 < far <= 9:
        return "mushroom_stem"
    if far <= 11.3 or (abs(x - MIDDLE) <= 1 and MIDDLE < z <= MIDDLE + 13):
        return "dirt"
    return None


def structure():
    """The hut as a .mcstructure file. Its floor is the lowest layer."""
    java = read_java(SOURCE)
    palette = java["palette"]
    blocks = {tuple(b["pos"]): b["state"] for b in java["blocks"]}
    extra = {tuple(b["pos"]): b["nbt"] for b in java["blocks"] if "nbt" in b}
    made = Structure(java["size"])
    for place, state in blocks.items():
        name = simple(palette[state]["Name"])
        states = palette[state].get("Properties", {})
        if name in ("red_mushroom_block", "brown_mushroom_block", "mushroom_stem"):
            made.put(*place, name, {"huge_mushroom_bits": mushroom_bits(name, visible(blocks, place, palette))})
        elif name == "chest":
            made.put(*place, *chest(states["facing"], LOOT))
        else:
            made.put(*place, *translate(name, states, extra.get(place)))
    return made.file()


def ground():
    """What is below the hut."""
    wide = 2 * MIDDLE + 1
    made = Structure([wide, DEPTH, wide])
    for x in range(wide):
        for z in range(wide):
            name = foundation(x, z)
            for y in range(DEPTH if name else 0):
                made.put(x, y, z, name, {"huge_mushroom_bits": 15} if name == "mushroom_stem" else {})
    return made.file()


def build(pack):
    pack.behavior(f"structures/{NS}/mushroom_hut.mcstructure", structure())
    pack.behavior(f"structures/{NS}/mushroom_hut_ground.mcstructure", ground())
    loot(pack, LOOT)
    # The same numbers as in scripts/shroomlord/hut.js
    building(pack, "mushroom_hut", LOOT, [{"test": "has_biome_tag", "value": "mooshroom_island"}], DEPTH, LOWEST_FLOOR, {"salt": 20611207, "spacing": 9, "separation": 4})
