"""The Spore Chestplate: armor that never disappears, and a broken one that is just an item until somebody repairs it."""

import json

from .armor import TRIMS
from .lib import NS, Model, full
from .shroomlord_looks import SHINING

NAME, BROKEN = "spore_chestplate", "spore_chestplate_broken"
DURABILITY = 592
TISSUE = full("mushroom_tissue")
DEGREE = 3.14159265 / 180


def build(pack):
    java = pack.java_names
    repair = {"repair_items": [{"items": [TISSUE], "repair_amount": "q.max_durability * 0.25"}]}
    pack.item(NAME, {
        "max_stack_size": 1,
        "wearable": {"slot": "slot.armor.chest", "protection": 7},
        "durability": {"max_durability": DURABILITY},
        "repairable": repair,
        "fire_resistant": {"value": True},
        "rarity": "epic",
        "tags": {"tags": ["minecraft:is_armor", "minecraft:trimmable_armors"]},
    }, category="equipment", group="minecraft:itemGroup.name.chestplate")
    broken = java["tooltip.quality_of_life.broken.repair"] % java[f"item.{NS}.mushroom_tissue"]
    pack.item(BROKEN, {
        "max_stack_size": 1,
        "durability": {"max_durability": DURABILITY},
        "repairable": repair,
        "fire_resistant": {"value": True},
        "rarity": "epic",
        # Keeps what it was before it broke, with its name and its trim
        "storage_item": {"max_slots": 1, "allow_nested_storage_items": False, "allowed_items": [full(NAME)]},
        # Without a weight of its own the game forgets what is in it
        "storage_weight_limit": {"max_weight_limit": 64}, "storage_weight_modifier": {"weight_in_storage_item": 4},
    }, category="equipment", name=pack.java_name("item", NAME), hidden=True)
    # Scripts put these below the names. In the names themselves they would end up in the text box of the anvil
    pack.name("quality_of_life.spore_chestplate.lore", f"§r§7{java[f'item.{NS}.{NAME}.help']}")
    pack.name("quality_of_life.spore_chestplate.lore.broken", f"§r§c{broken}")
    pack.name("quality_of_life.spore_chestplate.broken", broken)
    pack.sound("spore_chestplate.help", ["sounds/block/beacon/power1", "sounds/block/beacon/power2", "sounds/block/beacon/power3"], "player", volume=0.6, pitch=1.6)
    # With each trim there is, for scripts/armor/trims.js
    trims = [{"rolls": 1, "entries": [{"type": "item", "name": full(NAME), "functions": [{"function": "set_armor_trim", "material": material, "pattern": pattern}]}]} for pattern, material in TRIMS]
    pack.behavior(f"loot_tables/quality_of_life/trims/{NAME}.json", json.dumps({"pools": trims}, separators=(",", ":")).encode())
    looks(pack)


def looks(pack):
    """What sticks out of it: a mushroom cap on each shoulder, small mushrooms on one of them, and the heart on the chest, which glows."""
    def turned(x, y, z):
        return tuple(angle * DEGREE for angle in (x, y, z))

    def heart(inflate):
        more = [{"inflate": inflate}] if inflate else []
        return [(28, 0, -2, 3, -3.6, 4, 2, 1, *more), (38, 0, -1, 2, -3.6, 2, 4, 1, *more), (44, 0, -1, 3, -4.1, 2, 2, 1, *more)]

    def body():
        return Model().part("waist", at=(0, 12, 0)).part("body", "waist", at=(0, -12, 0))

    mirrored = {"mirror": True}
    things = body()
    things.part("heart", "body", boxes=heart(0))
    things.part("right_shoulder", "body", at=(-5, 2, 0)).part("right_cap", "right_shoulder", at=(-1, -3, 0), turn=turned(0, 0, -11), boxes=[(0, 0, -4, -1, -4, 6, 2, 8), (0, 10, -3, -2.6, -3, 4, 2, 6)])
    things.part("left_shoulder", "body", at=(5, 2, 0)).part("left_cap", "left_shoulder", at=(1, -3, 0), turn=turned(0, 0, 11), boxes=[(0, 0, -2, -1, -4, 6, 2, 8, mirrored), (0, 10, -1, -2.6, -3, 4, 2, 6, mirrored)])
    things.part("mushroom", "left_shoulder", at=(2.8, -4.3, 2), turn=turned(-10, 20, 12), boxes=[(40, 6, -0.5, -2, -0.5, 1, 2, 1), (28, 6, -1.5, -3.6, -1.5, 3, 2, 3)])
    things.part("small_mushroom", "left_shoulder", at=(2.8, -4.9, -2.1), turn=turned(14, -15, 14), boxes=[(44, 6, -0.5, -1, -0.5, 1, 1, 1), (28, 12, -1, -1.9, -1, 2, 1, 2)])
    pack.geometry("entity/spore_chestplate", f"{NS}.spore_chestplate", things.bones(), (64, 32), (2, 2, (0, 1, 0)))
    # A bit bigger than the heart, or the two would be at the same place. Behind it, the light that falls onto the cap skin.
    light = body().part("glow", "body", boxes=heart(0.1) + [(0, 20, -4, 0, -3.25, 8, 8, 0)])
    pack.geometry("entity/spore_chestplate_glow", f"{NS}.spore_chestplate_glow", light.bones(), (64, 32), (2, 2, (0, 1, 0)))

    # The caps lean a bit to where the hands are, far less than the arms, or they would tip off the shoulders.
    def lean(sign):
        return [f"{sign}32 * math.sin(57.3 * math.cos(q.modified_distance_moved * 38.17) * q.modified_move_speed)", 0, 0]

    pack.resource("animations/spore_chestplate.animation.json", {"format_version": "1.10.0", "animations": {
        f"animation.{NS}.spore_chestplate.lean": {"loop": True, "bones": {"left_shoulder": {"rotation": lean("")}, "right_shoulder": {"rotation": lean("-")}}},
    }})
    seen = {"part_visibility": [{"*": "!c.is_first_person"}]}
    pack.resource("render_controllers/spore_chestplate.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {
        f"controller.render.{NS}.spore_chestplate": {"geometry": "Geometry.things", "materials": [{"*": "Material.things"}], "textures": ["Texture.things"], **seen},
        # The heart swells once in two and a half seconds
        f"controller.render.{NS}.spore_chestplate.glow": {"geometry": "Geometry.glow", "materials": [{"*": "Material.glow"}], "textures": ["Texture.things"], "ignore_lighting": True,
                                                         "color": {"r": 1, "g": 1, "b": 1, "a": "0.85 + 0.15 * math.sin(q.life_time * 144)"}, **seen},
    }})
    pack.resource(f"attachables/{NAME}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
        "identifier": full(NAME),
        "materials": {"default": "armor", "enchanted": "armor_enchanted", "things": "entity_alphatest", "glow": SHINING},
        "textures": {"default": pack.texture("entity/equipment/humanoid/spore"), "enchanted": "textures/misc/enchanted_actor_glint", "things": pack.texture("entity/spore_chestplate")},
        "geometry": {"default": "geometry.humanoid.armor.chestplate", "things": f"geometry.{NS}.spore_chestplate", "glow": f"geometry.{NS}.spore_chestplate_glow"},
        "animations": {"lean": f"animation.{NS}.spore_chestplate.lean"},
        "scripts": {"parent_setup": "v.chest_layer_visible = false;", "animate": ["lean"]},
        "render_controllers": ["controller.render.armor", f"controller.render.{NS}.spore_chestplate", f"controller.render.{NS}.spore_chestplate.glow"],
    }}})
