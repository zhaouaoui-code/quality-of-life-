"""Purest iron boots, for jumping on water."""
from .armor import HIDDEN_LAYER, SLOTS, worn
from .elementals_water import WATERS, particle
from .lib import full

NAME = "purest_iron_boots"
INGOT = full("purest_iron_ingot")


def build(pack):
    boots(pack)
    splashes(pack)


def boots(pack):
    slot, enchanting = SLOTS["boots"]
    pack.item(NAME, {
        "max_stack_size": 1,
        "wearable": {"slot": slot, "protection": 2},
        "durability": {"max_durability": 195, "damage_chance": {"min": 60, "max": 100}},
        "enchantable": {"slot": enchanting, "value": 9},
        "repairable": {"repair_items": [{"items": [INGOT], "repair_amount": "q.max_durability * 0.25"}]},
        "tags": {"tags": ["minecraft:is_armor", "minecraft:trimmable_armors"]},
    }, category="equipment", group="minecraft:itemGroup.name.boots")
    # a script puts this below the name
    pack.name("quality_of_life.purest_iron_boots.lore", "§r§7Jump again on water, twice")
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


def splashes(pack):
    """What the water does below somebody who jumps on it: a ring of drops jumps up from the surface, and a few fall off the boots if that is far below."""
    drop = {
        "emitter_lifetime_once": {"active_time": .05},
        "particle_motion_collision": {"collision_radius": .03, "expire_on_contact": True},
        "particle_expire_if_in_blocks": WATERS,
        "particle_appearance_lighting": {},
    }
    picture = {"texture_width": 128, "texture_height": 128, "uv": ["24 + math.floor(variable.particle_random_1 * 4.0) * 8", 8], "uv_size": [8, 8]}
    turn = "variable.turn = math.random(0.0, 360.0);"
    particle(pack, "water_ring", "textures/particle/particles", {
        **drop,
        "emitter_rate_instant": {"num_particles": 36},
        "emitter_shape_point": {"offset": [f"{turn} return 0.45 * math.cos(variable.turn);", .05, "0.45 * math.sin(variable.turn)"], "direction": ["0.8 * math.cos(variable.turn)", "math.random(0.7, 1.3)", "0.8 * math.sin(variable.turn)"]},
        "particle_initial_speed": "math.random(2.0, 3.2)",
        "particle_lifetime_expression": {"max_lifetime": 1},
        "particle_motion_dynamic": {"linear_acceleration": [0, -12, 0]},
        "particle_appearance_billboard": {"size": ["0.06 + 0.06 * variable.particle_random_2"] * 2, "facing_camera_mode": "lookat_xyz", "uv": picture},
    })
    particle(pack, "water_step", "textures/particle/particles", {
        **drop,
        "emitter_rate_instant": {"num_particles": 10},
        "emitter_shape_point": {"offset": ["math.random(-0.25, 0.25)", 0, "math.random(-0.25, 0.25)"], "direction": ["math.random(-0.5, 0.5)", -1, "math.random(-0.5, 0.5)"]},
        "particle_initial_speed": "math.random(0.5, 1.5)",
        "particle_lifetime_expression": {"max_lifetime": 1.5},
        "particle_motion_dynamic": {"linear_acceleration": [0, -12, 0]},
        "particle_appearance_billboard": {"size": ["0.05 + 0.04 * variable.particle_random_2"] * 2, "facing_camera_mode": "lookat_xyz", "uv": picture},
    })
