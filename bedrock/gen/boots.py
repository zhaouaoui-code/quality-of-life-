"""Purest iron boots, for jumping on water."""
from .armor import HIDDEN_LAYER, SLOTS, worn
from .lib import full

NAME = "purest_iron_boots"
INGOT = full("purest_iron_ingot")


def build(pack):
    slot, enchanting = SLOTS["boots"]
    pack.item(NAME, {
        "max_stack_size": 1,
        "wearable": {"slot": slot, "protection": 2},
        "durability": {"max_durability": 195, "damage_chance": {"min": 60, "max": 100}},
        "enchantable": {"slot": enchanting, "value": 9},
        "repairable": {"repair_items": [{"items": [INGOT], "repair_amount": "q.max_durability * 0.25"}]},
        "tags": {"tags": ["minecraft:is_armor", "minecraft:trimmable_armors"]},
    }, category="equipment", group="minecraft:itemGroup.name.boots")
    pack.shaped(NAME, ["I I", "I I"], {"I": INGOT}, NAME)
    worn(pack, "boots", {
        "identifier": full(NAME),
        "materials": {"default": "armor", "enchanted": "armor_enchanted"},
        "textures": {"default": pack.texture("entity/equipment/humanoid/purest_iron"), "enchanted": "textures/misc/enchanted_actor_glint", "baby": "textures/models/armor/iron_baby"},
        "geometry": {"default": "geometry.humanoid.armor.boots", "baby": "geometry.humanoid.baby.armor.boots"},
        "scripts": {"parent_setup": f"v.{HIDDEN_LAYER['boots']}_layer_visible = false;",
                    "pre_animation": ["v.use_baby_geo = q.is_baby && c.owning_entity->v.use_dedicated_baby_armor;"]},
        "render_controllers": ["controller.render.armor.v2"],
    })
