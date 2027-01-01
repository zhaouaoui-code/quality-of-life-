"""The mushroom hut: turns the structure of the Java mod into one of Bedrock, and writes how it generates on mushroom islands."""
import gzip
import json
import struct

from .lib import DATA, NS, full

# The places and blocks of the hut come from Java, so both editions always have the same one.
SOURCE = DATA / "structure/mushroom_hut.nbt"
SOLID = {"red_mushroom_block", "brown_mushroom_block", "mushroom_stem", "stripped_spruce_wood", "mycelium", "dirt", "podzol", "moss_block", "mud_bricks", "bookshelf", "crafting_table", "spore_heart"}
SIDES = {"down": (0, -1, 0), "up": (0, 1, 0), "north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}
# Which sides of a mushroom block show the skin, for every value of huge_mushroom_bits. The others show pores.
CAPS = {0: "", 5: "up", 2: "up north", 4: "up west", 6: "up east", 8: "up south", 1: "up west north", 3: "up north east", 7: "up south west", 9: "up east south", 14: "up down north south west east"}
STAIRS = {"east": 0, "west": 1, "south": 2, "north": 3}
COMPASS = {"south": 0, "west": 1, "north": 2, "east": 3}
LOOT = "chests/mushroom_hut"
MIDDLE = 13
# How deep the ground under the hut goes, for the places where the island falls away below it
DEPTH = 16
SPACING = 9
SEPARATION = 4
SALT = 20611207
# No hut where its floor would be below this height, so none stands in the sea around an island
LOWEST_FLOOR = 63
BOTTOM_OF_WORLD = -64


# NBT. Numbers are written as int, other types as (type, value).

class Byte(int):
    pass


class _Reader:
    """Reads the big-endian NBT of Java."""

    def __init__(self, data):
        self.data = data
        self.at = 0

    def number(self, form):
        size = struct.calcsize(form)
        value, = struct.unpack_from(form, self.data, self.at)
        self.at += size
        return value

    def text(self):
        size = self.number(">H")
        self.at += size
        return self.data[self.at - size:self.at].decode()

    def value(self, kind):
        if kind in (1, 2, 3, 4, 5, 6):
            return self.number({1: ">b", 2: ">h", 3: ">i", 4: ">q", 5: ">f", 6: ">d"}[kind])
        if kind == 8:
            return self.text()
        if kind == 9:
            inner = self.number(">b")
            return [self.value(inner) for _ in range(self.number(">i"))]
        if kind == 10:
            result = {}
            while inner := self.number(">b"):
                name = self.text()
                result[name] = self.value(inner)
            return result
        raise ValueError(f"NBT type {kind}")


def read_java(path):
    reader = _Reader(gzip.decompress(path.read_bytes()))
    reader.number(">b")
    reader.text()
    return reader.value(10)


def _kind(value):
    if isinstance(value, (bool, Byte)):
        return 1
    return {int: 3, str: 8, list: 9, dict: 10}[type(value)]


def _payload(value):
    kind = _kind(value)
    if kind == 1:
        return struct.pack("<b", value)
    if kind == 3:
        return struct.pack("<i", value)
    if kind == 8:
        return struct.pack("<H", len(value.encode())) + value.encode()
    if kind == 9:
        inner = _kind(value[0]) if value else 0
        return struct.pack("<bi", inner, len(value)) + b"".join(_payload(v) for v in value)
    return b"".join(struct.pack("<b", _kind(v)) + _payload(k) + _payload(v) for k, v in value.items()) + b"\0"


def write_bedrock(value):
    return b"\x0a\0\0" + _payload(value)


# Blocks

def simple(name):
    return name.removeprefix("minecraft:")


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


def plant(name):
    """What stands in a flower pot."""
    return {"name": f"minecraft:{name}", "states": {}, "version": VERSION}


def item(name, count, slot):
    return {"Slot": Byte(slot), "Name": full(name) if ":" in name else f"minecraft:{name}", "Count": Byte(count), "WasPickedUp": Byte(0)}


VERSION = (1 << 24) | (26 << 16) | (70 << 8)


def translate(name, p, nbt):
    """A block of Java as (name, states, block entity) of Bedrock."""
    facing = p.get("facing")
    if name.startswith(f"{NS}:"):
        return name, {}, None
    if name.startswith("potted_"):
        return "flower_pot", {"update_bit": Byte(0)}, {"id": "FlowerPot", "PlantBlock": plant(name.removeprefix("potted_").removesuffix("_bush"))}
    if name.endswith("_stairs"):
        return name, {"weirdo_direction": STAIRS[facing], "upside_down_bit": Byte(p["half"] == "top"), "minecraft:corner": "none"}, None
    if name.endswith("_slab"):
        return name, {"minecraft:vertical_half": p["type"]}, None
    if name.endswith("_trapdoor"):
        return name, {"direction": STAIRS[facing], "open_bit": Byte(p["open"] == "true"), "upside_down_bit": Byte(p["half"] == "top")}, None
    if name.endswith("_shelf"):
        return name, {"minecraft:cardinal_direction": facing, "powered_bit": Byte(0), "powered_shelf_type": 0}, {
            "id": "Shelf", "align_items_to_bottom": Byte(0), "Items": [item(i["id"].removeprefix("minecraft:"), i["count"], i["Slot"]) for i in nbt["Items"]]}
    if name in ("stripped_spruce_wood", "iron_chain"):
        return name, {"pillar_axis": p["axis"]}, None
    simple_ones = {
        "rooted_dirt": ("dirt_with_roots", {}, None),
        "water_cauldron": ("cauldron", {"cauldron_liquid": "water", "fill_level": 6}, {"id": "Cauldron"}),
        "lantern": ("lantern", {"hanging": Byte(p.get("hanging") == "true")}, None),
        "candle": ("candle", {"candles": int(p.get("candles", 1)) - 1, "lit": Byte(1)}, None),
        "jack_o_lantern": ("lit_pumpkin", {"minecraft:cardinal_direction": facing}, None),
        "campfire": ("campfire", {"minecraft:cardinal_direction": facing, "extinguished": Byte(0)}, {"id": "Campfire"}),
        "decorated_pot": ("decorated_pot", {"direction": COMPASS.get(facing, 0)}, {"id": "DecoratedPot"}),
        "chest": ("chest", {"minecraft:cardinal_direction": facing}, {
            "id": "Chest", "Findable": Byte(0), "isMovable": Byte(1), "Items": [], "LootTable": f"loot_tables/{NS}/{LOOT}.json"}),
        "red_bed": ("bed", {"direction": COMPASS.get(facing, 0), "head_piece_bit": Byte(p.get("part") == "head"), "occupied_bit": Byte(0)}, {"id": "Bed", "color": Byte(14)}),
        "cave_vines": ("cave_vines_head_with_berries" if p.get("berries") == "true" else "cave_vines", {"growing_plant_age": int(p.get("age", 25))}, None),
        "cave_vines_plant": ("cave_vines_body_with_berries" if p.get("berries") == "true" else "cave_vines", {"growing_plant_age": 25}, None),
    }
    if name in simple_ones:
        return simple_ones[name]
    if p:
        raise ValueError(f"no idea how {name} looks in Bedrock: {p}")
    return name, {}, None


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
    size = java["size"]
    made, order, entities = [], {}, {}
    cells = [-1] * (size[0] * size[1] * size[2])

    def put(x, y, z, name, states, entity=None):
        name = name if ":" in name else f"minecraft:{name}"
        known = (name, tuple(states.items()))
        if known not in order:
            order[known] = len(made)
            made.append({"name": name, "states": states, "version": VERSION})
        at = (x * size[1] + y) * size[2] + z
        cells[at] = order[known]
        if entity:
            entities[str(at)] = {"block_entity_data": {**entity, "x": x, "y": y, "z": z}}

    for (x, y, z), state in blocks.items():
        name = simple(palette[state]["Name"])
        states = palette[state].get("Properties", {})
        if name in ("red_mushroom_block", "brown_mushroom_block", "mushroom_stem"):
            put(x, y, z, name, {"huge_mushroom_bits": mushroom_bits(name, visible(blocks, (x, y, z), palette))})
        else:
            put(x, y, z, *translate(name, states, extra.get((x, y, z))))
    return structure_file(size, cells, made, entities)


def ground():
    """What is below the hut. This is a structure of its own, because the game lets the land adapt to the lowest layer of a structure."""
    wide = 2 * MIDDLE + 1
    blocks = [None, "dirt", "mushroom_stem"]
    cells = [blocks.index(foundation(x, z)) - 1 for x in range(wide) for _ in range(DEPTH) for z in range(wide)]
    made = [{"name": f"minecraft:{name}", "states": {"huge_mushroom_bits": 15} if name == "mushroom_stem" else {}, "version": VERSION} for name in blocks[1:]]
    return structure_file([wide, DEPTH, wide], cells, made, {})


def structure_file(size, cells, palette, entities):
    return write_bedrock({
        "format_version": 1,
        "size": size,
        "structure": {
            "block_indices": [cells, [-1] * len(cells)],
            "entities": [],
            "palette": {"default": {"block_palette": palette, "block_position_data": entities}},
        },
        "structure_world_origin": [0, 0, 0],
    })


def _count(value):
    return value if isinstance(value, (int, float)) else {"min": int(value["min"]), "max": int(value["max"])}


def loot(pack):
    """The loot table of Java in the words of Bedrock."""
    pools = []
    for pool in json.loads((DATA / f"loot_table/{LOOT}.json").read_text())["pools"]:
        entries = []
        for entry in pool["entries"]:
            made = {"type": "item", "name": entry["name"], "weight": entry.get("weight", 1)}
            if "modifier" in entry:
                made["functions"] = [{"function": "set_count", "count": _count(entry["modifier"]["count"])}]
            entries.append(made)
        made = {"rolls": _count(pool["rolls"]), "entries": entries}
        if "condition" in pool:
            made["conditions"] = [{"condition": "random_chance", "chance": pool["condition"]["chance"]}]
        pools.append(made)
    pack.behavior(f"loot_tables/{NS}/{LOOT}.json", {"pools": pools})


def generation(pack):
    name = full("mushroom_hut")
    # Gives each chest of each hut loot of its own
    chests = [{"name": "minecraft:chest", "states": {"minecraft:cardinal_direction": side}} for side in COMPASS]
    pack.behavior("worldgen/processors/mushroom_hut.json", {
        "format_version": "1.21.20",
        "minecraft:processor_list": {
            "description": {"identifier": name},
            "processors": [{"processor_type": "minecraft:rule", "rules": [{
                "input_predicate": {"predicate_type": "minecraft:blockstate_match", "block_state": chest},
                "output_state": chest,
                "block_entity_modifier": {"type": "minecraft:append_loot", "loot_table": f"loot_tables/{NS}/{LOOT}.json"},
            } for chest in chests]}],
        },
    })
    # As in Java the land around the hut gets as high as its floor, so there is always ground in front of its door
    place(pack, "mushroom_hut", 0, "beard_thin", {"processors": name})
    place(pack, "mushroom_hut_ground", -DEPTH, "none")


def place(pack, file, height, adaptation, element={}):
    """Everything with the same numbers stands at the same places and is turned the same way. The height is that of its lowest layer, compared to the land."""
    name = full(file)
    pack.behavior(f"worldgen/template_pools/{file}.json", {
        "format_version": "1.21.20",
        "minecraft:template_pool": {
            "description": {"identifier": name},
            "elements": [{"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": f"{NS}/{file}", "projection": "rigid", **element}}],
        },
    })
    pack.behavior(f"worldgen/structures/{file}.json", {
        "format_version": "1.21.20",
        "minecraft:jigsaw": {
            "description": {"identifier": name},
            "biome_filters": [{"test": "has_biome_tag", "value": "mooshroom_island"}],
            "step": "surface_structures",
            "start_pool": name,
            "max_depth": 1,
            "heightmap_projection": "ocean_floor",
            "start_height": {"type": "constant", "value": {"absolute": height}},
            # The game gives up on a place where it would reach into this space above the bottom of the world
            "dimension_padding": {"bottom": LOWEST_FLOOR + height - BOTTOM_OF_WORLD, "top": 0},
            "liquid_settings": "ignore_waterlogging",
            "terrain_adaptation": adaptation,
        },
    })
    pack.behavior(f"worldgen/structure_sets/{file}.json", {
        "format_version": "1.21.20",
        "minecraft:structure_set": {
            "description": {"identifier": name},
            "placement": {"type": "minecraft:random_spread", "salt": SALT, "spacing": SPACING, "separation": SEPARATION, "spread_type": "linear"},
            "structures": [{"structure": name, "weight": 1}],
        },
    })


def build(pack):
    pack.behavior(f"structures/{NS}/mushroom_hut.mcstructure", structure())
    pack.behavior(f"structures/{NS}/mushroom_hut_ground.mcstructure", ground())
    loot(pack)
    generation(pack)
