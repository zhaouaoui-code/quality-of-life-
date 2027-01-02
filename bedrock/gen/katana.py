"""Ferrite dust from rivers, the purest iron that it is smelted into, and the katanas."""
from . import katana_looks
from .lib import full

DUST, NUGGET, INGOT = full("ferrite_dust"), full("purest_iron_nugget"), full("purest_iron_ingot")

# How much faster than the hand it breaks these blocks. Every sword of the game is half as fast again at the last ones, but here only whole numbers work
LEAVES = ["oak_leaves", "spruce_leaves", "birch_leaves", "jungle_leaves", "acacia_leaves", "dark_oak_leaves", "mangrove_leaves", "cherry_leaves", "pale_oak_leaves", "azalea_leaves", "azalea_leaves_flowered",
          "red_poplar_leaves", "orange_poplar_leaves", "yellow_poplar_leaves", full("coffee_leaves")]
CUTS = {"web": 15, "bamboo": 30, "bamboo_sapling": 30, **{block: 2 for block in ("pumpkin", "carved_pumpkin", "lit_pumpkin", "melon_block", "cocoa", "vine", *LEAVES)}}


def build(pack):
    for item in (DUST, NUGGET, INGOT):
        pack.item(item)
    smelted(pack, "purest_iron_nugget_from_smelting", DUST, NUGGET)
    pack.shaped("purest_iron_ingot", ["NNN", "NNN", "NNN"], {"N": NUGGET}, INGOT)
    pack.shapeless("purest_iron_nugget_from_ingot", [INGOT], NUGGET, count=9)
    katana(pack, "katana", "wave_rod")
    # a script puts this below the name
    pack.name("quality_of_life.katana.lore", "§r§7One in each hand: a swing, two cuts, three cuts")
    katana_looks.build(pack)


def smelted(pack, name, source, result):
    """In a furnace and in a blast furnace."""
    pack.behavior(f"recipes/{name}.json", {
        "format_version": "1.20.10",
        "minecraft:recipe_furnace": {
            "description": {"identifier": full(name)},
            "tags": ["furnace", "blast_furnace"],
            "input": source,
            "output": result,
            "unlock": [{"item": source}],
        },
    })


def katana(pack, item, rod):
    """Like an iron sword."""
    pack.item(item, {
        "max_stack_size": 1, "hand_equipped": True, "allow_off_hand": True, "damage": 6, "durability": {"max_durability": 250, "damage_chance": {"min": 0, "max": 100}},
        "enchantable": {"slot": "sword", "value": 14},
        "repairable": {"repair_items": [
            {"items": [full(item)], "repair_amount": "context.other->q.remaining_durability + 0.12 * context.other->q.max_durability"},
            {"items": [INGOT], "repair_amount": "q.max_durability * 0.25"}]},
        "can_destroy_in_creative": False,
        "digger": {"use_efficiency": False, "destroy_speeds": [{"block": name if ":" in name else f"minecraft:{name}", "speed": speed} for name, speed in CUTS.items()]},
        "quality_of_life:katana": {},
        # For crossing two of them: how long they rest, and a button on touch screens
        "cooldown": {"category": f"quality_of_life_{item}", "duration": 0.05}, "interact_button": f"action.quality_of_life.{item}",
        "tags": {"tags": ["minecraft:is_sword", "minecraft:is_tool", "minecraft:iron_tier"]},
    }, category="equipment", group="minecraft:itemGroup.name.sword")
    pack.shaped(item, ["I", "I", "R"], {"I": INGOT, "R": full(rod)}, item)
    katana_looks.held(pack, item)
