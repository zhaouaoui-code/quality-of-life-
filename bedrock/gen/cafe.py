"""The cafe in savannas: turns the plan of the building into a structure of Bedrock, and writes how it generates."""
import json

from . import cafe_barista
from .lib import NS, ROOT, full
from .parts import ALONE, LETS_RAIN_THROUGH
from .structures import SIGNS, Byte, Structure, building, chest, loot, translate

# The same plan as in Java. To change the building, only this file has to be replaced.
PLAN = json.loads((ROOT / "src/main/structures/cafe.json").read_text())
# Where the barista stands, right behind the window
BARISTA = (-1, 1, 2)
LOOT = "chests/cafe"
# How deep the ground under the cafe goes, for the places where the land falls away below it
DEPTH = 12
# The game can't be asked for flat land, but the mutated savannas are all cliffs
FLAT_SAVANNAS = [{"all_of": [{"test": "has_biome_tag", "value": "savanna"}, {"test": "has_biome_tag", "operator": "!=", "value": "mutated"}]}]
# No cafe where its floor would be below this height, so none stands in a lake
LOWEST_FLOOR = 63
# Bedrock has no signs and shelves of coffee wood. Those of jungle wood have the color that is closest to it.
STAND_IN = "jungle"
# Looks the way that the barista looks out of the window
POST = "barista_post"
# The handle of a French press is on its left in Java
LEFT = {"north": "west", "west": "south", "south": "east", "east": "north"}
LOG_ENDS = {"y": "up", "x": "west", "z": "north"}


def corners():
    """The lowest and the highest place of the structures.

    The game turns them around the corner of a chunk, so their first rows can lie in the chunks beside it. Nothing is in these rows, so that the whole cafe is in one chunk:
    that is either new, or land that was there before, and no cafe is cut at the edge of old land.
    """
    places = [block["pos"] for block in PLAN["blocks"]]
    low, high = [min(place[axis] for place in places) for axis in range(3)], [max(place[axis] for place in places) for axis in range(3)]
    return [low[0] - 1, low[1], low[2] - 1], high


def sign(text):
    """Black letters that shine, so they can also be read at night."""
    side = {"Text": f"\n{text}", "SignTextColor": -16777216, "IgnoreLighting": Byte(1), "HideGlowOutline": Byte(0), "PersistFormatting": Byte(1), "FilteredText": "", "TextOwner": ""}
    return {"id": "Sign", "FrontText": side, "BackText": {**side, "Text": "", "IgnoreLighting": Byte(0)}, "IsWaxed": Byte(1)}


def filling(berries):
    """How many berries a pan shows, in the three digits of the states of gen/coffee.py."""
    return {full(f"filling_{letter}"): berries // 9 ** place % 9 for place, letter in ((2, "a"), (1, "b"), (0, "c"))}


def coffee_wood(name, p):
    """A block of this mod as the states that it has in Bedrock."""
    facing = {"minecraft:cardinal_direction": p.get("facing")}
    half = {"minecraft:vertical_half": "top" if p.get("half", p.get("type")) == "top" else "bottom"}
    if name.endswith(("_log", "_wood")):
        return {"minecraft:block_face": LOG_ENDS[p["axis"]]}
    if name == "coffee_slab":
        return {full("double"): Byte(p["type"] == "double"), **half}
    if name == "coffee_stairs":
        return {**facing, "minecraft:corner": "none", **half}
    if name == "coffee_fence":
        return {f"minecraft:connection_{side}": Byte(p.get(side) == "true") for side in LEFT}
    if name == "coffee_fence_gate":
        return {**facing, full("in_wall"): Byte(0), full("open"): Byte(0), full("powered"): Byte(0)}
    if name == "coffee_door":
        return {**facing, "minecraft:multi_block_part": int(p["half"] == "upper"), full("hinge"): p["hinge"], full("open"): Byte(0), full("powered"): Byte(0)}
    if name == "coffee_pressure_plate":
        return {full("pressed"): Byte(0)}
    if name == "french_press":
        return {"minecraft:cardinal_direction": LEFT[p["facing"]], full("beans"): "none", full("step"): 0}
    if name == "pan":
        return filling(p["berries"])
    if p:
        raise ValueError(f"no idea how {name} looks in Bedrock: {p}")
    return {}


def in_bedrock(block):
    """A block of the plan as (name, states, block entity)."""
    name, p = block["block"], block.get("state", {})
    if name == "minecraft:chest":
        return chest(p["facing"], LOOT)
    if name == full("coffee_wall_sign"):
        return f"{STAND_IN}_wall_sign", {"facing_direction": SIGNS[p["facing"]]}, sign(p["text"])
    if name == full("coffee_shelf"):
        return translate(f"{STAND_IN}_shelf", p, {"Items": [{"id": item, "count": 1, "Slot": slot} for slot, item in enumerate(p["items"])]})
    if name.startswith(f"{NS}:"):
        return name, coffee_wood(name.removeprefix(f"{NS}:"), p), None
    return translate(name.removeprefix("minecraft:"), p, None)


def structure():
    """The cafe. Its floor is the lowest layer. All of the room around it is empty, and next to the floor the land stays as it is."""
    low, high = corners()
    made = Structure([high[axis] - low[axis] + 1 for axis in range(3)])
    for x in range(1, made.size[0]):
        for y in range(1, made.size[1]):
            for z in range(1, made.size[2]):
                made.put(x, y, z, "air")
    for block in PLAN["blocks"]:
        made.put(*(block["pos"][axis] - low[axis] for axis in range(3)), *in_bedrock(block))
    made.put(*(BARISTA[axis] - low[axis] for axis in range(3)), full(POST), {"minecraft:cardinal_direction": "south"})
    return made.file()


def ground():
    """What is below the cafe."""
    low, high = corners()
    made = Structure([high[0] - low[0] + 1, DEPTH, high[2] - low[2] + 1])
    for x, z in {(x, z) for x, y, z in (block["pos"] for block in PLAN["blocks"]) if y == 0}:
        for y in range(DEPTH):
            made.put(x - low[0], y, z - low[2], "dirt")
    return made.file()


def post(pack):
    """The game puts no mobs into the buildings of new land. This block stands where the barista belongs, and scripts/cafe/opening.js lets it come when somebody is near."""
    pack.geometry("blocks/nothing", f"{NS}.nothing", [{"name": "nothing", "pivot": [0, 0, 0]}], (16, 16))
    pack.block(POST, {
        "geometry": f"geometry.{NS}.nothing", "material_instances": {"*": {"texture": pack.block_texture("coffee_planks"), "render_method": "alpha_test"}},
        "collision_box": False, "selection_box": False, "light_dampening": 0, "connection_rule": ALONE, "precipitation_interactions": LETS_RAIN_THROUGH,
        "tick": {"interval_range": [20, 20], "looping": True}, full(POST): {},
    }, traits={"minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"]}}, name="Barista", hidden=True)


def texts(pack):
    texts = f"commands.{NS}.cafe"
    for key in ("success", "not_found", "blocked"):
        pack.name(f"{texts}.{key}", pack.java_names[f"{texts}.{key}"])
    pack.name(f"{texts}.description", "Brings you to the nearest café")
    pack.name(f"{texts}.looking", "Looking for a café…")


def build(pack):
    pack.behavior(f"structures/{NS}/cafe.mcstructure", structure())
    pack.behavior(f"structures/{NS}/cafe_ground.mcstructure", ground())
    loot(pack, LOOT)
    texts(pack)
    # The same numbers as in scripts/cafe/way.js
    building(pack, "cafe", LOOT, FLAT_SAVANNAS, DEPTH, LOWEST_FLOOR, {"salt": 51873320, "spacing": 20, "separation": 8})
    cafe_barista.build(pack)
    post(pack)
