"""Ferrite dust from rivers, the purest iron that it is smelted into, and the katana."""
from .lib import full

DUST, NUGGET, INGOT = full("ferrite_dust"), full("purest_iron_nugget"), full("purest_iron_ingot")


def build(pack):
    for item in (DUST, NUGGET, INGOT):
        pack.item(item)
    smelted(pack, "purest_iron_nugget_from_smelting", DUST, NUGGET)
    pack.shaped("purest_iron_ingot", ["NNN", "NNN", "NNN"], {"N": NUGGET}, INGOT)
    pack.shapeless("purest_iron_nugget_from_ingot", [INGOT], NUGGET, count=9)
    katana(pack)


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


def katana(pack):
    """Like an iron sword."""
    pack.item("katana", {
        "max_stack_size": 1, "hand_equipped": True, "allow_off_hand": True, "damage": 6, "durability": {"max_durability": 250, "damage_chance": {"min": 0, "max": 100}},
        "enchantable": {"slot": "sword", "value": 14},
        "repairable": {"repair_items": [
            {"items": [full("katana")], "repair_amount": "context.other->q.remaining_durability + 0.12 * context.other->q.max_durability"},
            {"items": [INGOT], "repair_amount": "q.max_durability * 0.25"}]},
        "can_destroy_in_creative": False,
        "tags": {"tags": ["minecraft:is_sword", "minecraft:is_tool", "minecraft:iron_tier"]},
    }, category="equipment", group="minecraft:itemGroup.name.sword")
    pack.shaped("katana", ["I", "I", "S"], {"I": INGOT, "S": "stick"}, "katana")
