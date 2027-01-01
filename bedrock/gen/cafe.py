"""The cafe in savannas: turns the plan of the building into a structure of Bedrock, and writes how it generates."""
import json
from pathlib import Path

from . import cafe_barista
from .lib import NS, full
from .structures import SIGNS, Byte, Structure, building, chest, translate

# The same plan as in Java. To change the building, only this file has to be replaced.
PLAN = json.loads(Path(__file__).with_name("cafe.json").read_text())
LOOT = "chests/cafe"
# How deep the ground under the cafe goes, for the places where the land falls away below it
DEPTH = 12
# No cafe where its floor would be below this height, so none stands in a lake
LOWEST_FLOOR = 63
# Bedrock has no signs and shelves of coffee wood. Those of jungle wood have the color that is closest to it.
STAND_IN = "jungle"
# The handle of a French press is on its left in Java
LEFT = {"north": "west", "west": "south", "south": "east", "east": "north"}
LOG_ENDS = {"y": "up", "x": "west", "z": "north"}


def corners():
    places = [block["pos"] for block in PLAN["blocks"]]
    return [min(place[axis] for place in places) for axis in range(3)], [max(place[axis] for place in places) for axis in range(3)]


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
        return translate(f"{STAND_IN}_shelf", p, {"Items": []})
    if name.startswith(f"{NS}:"):
        return name, coffee_wood(name.removeprefix(f"{NS}:"), p), None
    return translate(name.removeprefix("minecraft:"), p, None)


def structure():
    """The cafe with its barista. Its floor is the lowest layer. All of the room around it is empty, and next to the floor the land stays as it is."""
    low, high = corners()
    made = Structure([high[axis] - low[axis] + 1 for axis in range(3)])
    for x in range(made.size[0]):
        for y in range(1, made.size[1]):
            for z in range(made.size[2]):
                made.put(x, y, z, "air")
    for block in PLAN["blocks"]:
        made.put(*(block["pos"][axis] - low[axis] for axis in range(3)), *in_bedrock(block))
    # What stands beside the floor needs ground as well
    for x, z in standing() - floor():
        made.put(x - low[0], 0, z - low[2], "grass_block")
    made.put(*(PLAN["barista"][axis] - low[axis] for axis in range(3)), full("barista_post"))
    made.entities.append(cafe_barista.entity([PLAN["barista"][axis] - low[axis] + (0 if axis == 1 else 0.5) for axis in range(3)]))
    return made.file()


def floor():
    return {(x, z) for x, y, z in (block["pos"] for block in PLAN["blocks"]) if y == 0}


def standing():
    """Everywhere where something stands on the floor or on the ground."""
    return floor() | {(x, z) for x, y, z in (block["pos"] for block in PLAN["blocks"] if block["block"] != "minecraft:air") if y == 1}


def ground():
    """What is below the cafe."""
    low, high = corners()
    made = Structure([high[0] - low[0] + 1, DEPTH, high[2] - low[2] + 1])
    for x, z in standing():
        for y in range(DEPTH):
            made.put(x - low[0], y, z - low[2], "dirt")
    return made.file()


def loot(pack):
    def item(name, low, high, weight=1):
        return {"type": "item", "name": full(name) if ":" not in name else name, "weight": weight, "functions": [{"function": "set_count", "count": {"min": low, "max": high}}]}

    pack.behavior(f"loot_tables/{NS}/{LOOT}.json", {"pools": [
        *({"rolls": 1, "entries": [item(name, low, high)]} for name, low, high in (
            ("coffee_berries", 4, 10), ("light_roast_beans", 2, 5), ("mid_roast_beans", 1, 4), ("dark_roast_beans", 1, 3))),
        {"rolls": {"min": 2, "max": 4}, "entries": [
            item("minecraft:bread", 1, 3, 4), item("minecraft:emerald", 1, 3, 2), item("minecraft:glass_bottle", 1, 3, 3),
            item("minecraft:wheat", 2, 5, 3), item("minecraft:apple", 1, 3, 3), item("minecraft:paper", 1, 3, 2)]},
        {"rolls": 1, "conditions": [{"condition": "random_chance", "chance": 0.2}], "entries": [item("coffee_sapling", 1, 1)]},
    ]})


def texts(pack):
    for key, text in {
        "success": "Welcome to the café at %s",
        "not_found": "There is no café within %s blocks",
        "blocked": "There is no safe place to stand near the café at %s",
        "description": "Brings you to the nearest café",
        "looking": "Looking for a café…",
    }.items():
        pack.name(f"commands.{NS}.cafe.{key}", text)


def build(pack):
    pack.behavior(f"structures/{NS}/cafe.mcstructure", structure())
    pack.behavior(f"structures/{NS}/cafe_ground.mcstructure", ground())
    loot(pack)
    texts(pack)
    # The same numbers as in scripts/cafe/way.js
    building(pack, "cafe", LOOT, [{"test": "has_biome_tag", "value": "savanna"}], DEPTH, LOWEST_FLOOR, {"salt": 51873320, "spacing": 20, "separation": 8})
    cafe_barista.build(pack)
    pack.block("barista_post", {"geometry": "minecraft:geometry.full_block", "collision_box": False, "selection_box": False, "material_instances": {"*": {"texture": "coffee_planks"}}, "tick": {"interval_range": [20, 20], "looping": True}, full("barista_post"): {}}, name="Post", hidden=True)
