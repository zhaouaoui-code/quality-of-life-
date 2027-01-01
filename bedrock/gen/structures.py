"""Buildings as structures of Bedrock: how blocks of Java look there, the file format, loot, and how the game spreads them over the world."""
import gzip
import json
import struct

from .lib import DATA, NS, full

# For blocks of the normal game that don't go by north and south
STAIRS = {"east": 0, "west": 1, "south": 2, "north": 3}
COMPASS = {"south": 0, "west": 1, "north": 2, "east": 3}
SIGNS = {"north": 2, "south": 3, "west": 4, "east": 5}
# The version of the game that the names and states of the blocks are from
VERSION = (1 << 24) | (26 << 16) | (70 << 8)
BOTTOM_OF_WORLD = -64


# NBT. A whole number is an int, unless it is one of these. Others are written as float.

class Byte(int):
    pass


class Long(int):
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
    return {int: 3, Long: 4, float: 5, str: 8, list: 9, dict: 10}[type(value)]


def _payload(value):
    kind = _kind(value)
    if kind == 1:
        return struct.pack("<b", value)
    if kind in (3, 4, 5):
        return struct.pack({3: "<i", 4: "<q", 5: "<f"}[kind], value)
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


def plant(name):
    """What stands in a flower pot."""
    return {"name": full(name) if ":" in name else f"minecraft:{name}", "states": {}, "version": VERSION}


def item(name, count, slot):
    return {"Slot": Byte(slot), "Name": full(name) if ":" in name else f"minecraft:{name}", "Count": Byte(count), "WasPickedUp": Byte(0)}


def chest(facing, table):
    return "chest", {"minecraft:cardinal_direction": facing}, {
        "id": "Chest", "Findable": Byte(0), "isMovable": Byte(1), "Items": [], "LootTable": f"loot_tables/{NS}/{table}.json"}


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
    if name.endswith("_pane"):
        return name, {f"minecraft:connection_{side}": Byte(p.get(side) == "true") for side in ("east", "north", "south", "west")}, None
    if name in ("stripped_spruce_wood", "iron_chain"):
        return name, {"pillar_axis": p["axis"]}, None
    simple_ones = {
        "rooted_dirt": ("dirt_with_roots", {}, None),
        "water_cauldron": ("cauldron", {"cauldron_liquid": "water", "fill_level": 6}, {"id": "Cauldron"}),
        "lantern": ("lantern", {"hanging": Byte(p.get("hanging") == "true")}, None),
        "candle": ("candle", {"candles": int(p.get("candles", 1)) - 1, "lit": Byte(1)}, None),
        "jack_o_lantern": ("lit_pumpkin", {"minecraft:cardinal_direction": facing}, None),
        "campfire": ("campfire", {"minecraft:cardinal_direction": facing or "north", "extinguished": Byte(0)}, {"id": "Campfire"}),
        "furnace": ("furnace", {"minecraft:cardinal_direction": facing}, {"id": "Furnace", "Items": []}),
        "decorated_pot": ("decorated_pot", {"direction": COMPASS.get(facing, 0)}, {"id": "DecoratedPot"}),
        "red_bed": ("bed", {"direction": COMPASS.get(facing, 0), "head_piece_bit": Byte(p.get("part") == "head"), "occupied_bit": Byte(0)}, {"id": "Bed", "color": Byte(14)}),
        "cave_vines": ("cave_vines_head_with_berries" if p.get("berries") == "true" else "cave_vines", {"growing_plant_age": int(p.get("age", 25))}, None),
        "cave_vines_plant": ("cave_vines_body_with_berries" if p.get("berries") == "true" else "cave_vines", {"growing_plant_age": 25}, None),
    }
    if name in simple_ones:
        return simple_ones[name]
    if p:
        raise ValueError(f"no idea how {name} looks in Bedrock: {p}")
    return name, {}, None


class Structure:
    """The blocks of a .mcstructure file. Places without a block stay as they are in the world."""

    def __init__(self, size):
        self.size = size
        self.cells = [-1] * (size[0] * size[1] * size[2])
        self.palette, self.order, self.extra, self.entities = [], {}, {}, []

    def put(self, x, y, z, name, states={}, entity=None):
        name = name if ":" in name else f"minecraft:{name}"
        known = (name, tuple(states.items()))
        if known not in self.order:
            self.order[known] = len(self.palette)
            self.palette.append({"name": name, "states": states, "version": VERSION})
        at = (x * self.size[1] + y) * self.size[2] + z
        self.cells[at] = self.order[known]
        if entity:
            self.extra[str(at)] = {"block_entity_data": {**entity, "x": x, "y": y, "z": z}}

    def file(self):
        return write_bedrock({
            "format_version": 1,
            "size": self.size,
            "structure": {
                "block_indices": [self.cells, [-1] * len(self.cells)],
                "entities": self.entities,
                "palette": {"default": {"block_palette": self.palette, "block_position_data": self.extra}},
            },
            "structure_world_origin": [0, 0, 0],
        })


# Loot

def _count(value):
    return value if isinstance(value, (int, float)) else {"min": int(value["min"]), "max": int(value["max"])}


def loot(pack, table):
    """A loot table of Java in the words of Bedrock."""
    pools = []
    for pool in json.loads((DATA / f"loot_table/{table}.json").read_text())["pools"]:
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
    pack.behavior(f"loot_tables/{NS}/{table}.json", {"pools": pools})


# In the world

def fill_chests(pack, name, table):
    """Gives each chest of each building loot of its own."""
    chests = [{"name": "minecraft:chest", "states": {"minecraft:cardinal_direction": side}} for side in COMPASS]
    pack.behavior(f"worldgen/processors/{name}.json", {
        "format_version": "1.21.20",
        "minecraft:processor_list": {
            "description": {"identifier": full(name)},
            "processors": [{"processor_type": "minecraft:rule", "rules": [{
                "input_predicate": {"predicate_type": "minecraft:blockstate_match", "block_state": one},
                "output_state": one,
                "block_entity_modifier": {"type": "minecraft:append_loot", "loot_table": f"loot_tables/{NS}/{table}.json"},
            } for one in chests]}],
        },
    })


def building(pack, name, table, biomes, depth, lowest_floor, placement):
    """Spreads a building over some biomes, the structures <name> and <name>_ground: that is what is below it, so many blocks deep.

    The ground is a structure of its own, because the game lets the land adapt to the lowest layer of a structure.
    The land around a building gets as high as its floor, so there is always ground in front of its door.
    """
    fill_chests(pack, name, table)
    _place(pack, name, 0, "beard_thin", biomes, lowest_floor, placement, {"processors": full(name)})
    _place(pack, f"{name}_ground", -depth, "none", biomes, lowest_floor, placement)


def _place(pack, file, height, adaptation, biomes, lowest_floor, placement, element={}):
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
            "biome_filters": biomes,
            "step": "surface_structures",
            "start_pool": name,
            "max_depth": 1,
            "heightmap_projection": "ocean_floor",
            "start_height": {"type": "constant", "value": {"absolute": height}},
            # The game gives up on a place where it would reach into this space above the bottom of the world
            "dimension_padding": {"bottom": lowest_floor + height - BOTTOM_OF_WORLD, "top": 0},
            "liquid_settings": "ignore_waterlogging",
            "terrain_adaptation": adaptation,
        },
    })
    pack.behavior(f"worldgen/structure_sets/{file}.json", {
        "format_version": "1.21.20",
        "minecraft:structure_set": {
            "description": {"identifier": name},
            "placement": {"type": "minecraft:random_spread", **placement, "spread_type": "linear"},
            "structures": [{"structure": name, "weight": 1}],
        },
    })
