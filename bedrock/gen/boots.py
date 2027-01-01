"""Purest iron boots, for jumping on water."""
from .armor import HIDDEN_LAYER, SLOTS, worn
from .elementals_water import WATER, WATERS, particle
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
        "textures": {"default": pack.texture("entity/equipment/humanoid/purest_iron"), "enchanted": "textures/misc/enchanted_actor_glint", "baby": "textures/models/armor/iron_baby",
                     # a trim of iron is a little darker, so that one can see it
                     "iron_palette": "textures/trims/color_palettes/iron_darker"},
        "geometry": {"default": "geometry.humanoid.armor.boots", "baby": "geometry.humanoid.baby.armor.boots"},
        "scripts": {"parent_setup": f"v.{HIDDEN_LAYER['boots']}_layer_visible = false;",
                    "pre_animation": ["v.use_baby_geo = q.is_baby && c.owning_entity->v.use_dedicated_baby_armor;"]},
        "render_controllers": ["controller.render.armor.v2"],
    })


def splashes(pack):
    """What the water does below somebody who jumps on it: a ring of drops jumps up from the surface, and a few fall off the boots if that is far below."""
    # The drops of a wave, which are white. Some of them are foam, and some are water
    drops = pack.texture("entity/elemental/wave_splash")
    foam = [f"math.lerp({blue:.3f}, 1.0, 0.3 + 0.7 * variable.particle_random_3)" for blue in WATER]

    def falling(name, count, where, way, speed, size):
        particle(pack, name, drops, {
            "emitter_lifetime_once": {"active_time": .05},
            "emitter_rate_instant": {"num_particles": count},
            "emitter_shape_point": {"offset": where, "direction": way},
            "particle_initial_speed": speed,
            "particle_lifetime_expression": {"max_lifetime": 1.5},
            "particle_motion_dynamic": {"linear_acceleration": [0, -14, 0]},
            "particle_motion_collision": {"collision_radius": .03, "expire_on_contact": True},
            "particle_expire_if_in_blocks": WATERS,
            "particle_appearance_billboard": {"size": [f"{size} * (0.6 + 0.8 * variable.particle_random_2)"] * 2, "facing_camera_mode": "lookat_xyz",
                                              "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(variable.particle_random_1 * 4.0) * 4.0", 0], "uv_size": [4, 4]}},
            "particle_appearance_tinting": {"color": [*foam, 1]},
            "particle_appearance_lighting": {},
        })

    falling("water_ring", 40, ["variable.turn = math.random(0.0, 360.0); return 0.45 * math.cos(variable.turn);", .05, "0.45 * math.sin(variable.turn)"],
            ["math.cos(variable.turn)", "math.random(1.2, 2.4)", "math.sin(variable.turn)"], "math.random(2.5, 4.5)", .055)
    falling("water_step", 10, ["math.random(-0.25, 0.25)", 0, "math.random(-0.25, 0.25)"], ["math.random(-0.5, 0.5)", -1, "math.random(-0.5, 0.5)"], "math.random(0.5, 1.5)", .05)
