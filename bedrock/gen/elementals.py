"""Grazes and waves: two mobs, their rods and the balls that are made of them."""
from .lib import full


def build(pack):
    for rod in ("graze_rod", "wave_rod"):
        pack.item(rod, {"hand_equipped": True}, category="items")
    for ball in ("graze_ball", "wave_ball"):
        pack.item(ball, {"max_stack_size": 16, "throwable": {"do_swing_animation": True}, "projectile": {"projectile_entity": full(ball)}}, category="equipment")
    pack.shapeless("graze_ball", [full("graze_rod")], "graze_ball", 4)
    pack.shapeless("wave_ball", [full("wave_rod")], "wave_ball", 4)
    # experiments
    for name, projectile in {
        "graze_ball": {"gravity": 0.03, "power": 1.5, "liquid_inertia": 0.8, "anchor": "eye_height", "offset": [0, -0.1, 0], "on_hit": {"remove_on_hit": {}}},
        "wave_ball": {"gravity": 0.03, "power": 1.5, "inertia": 1, "liquid_inertia": 1, "anchor": "eye_height", "offset": [0, -0.1, 0], "on_hit": {"remove_on_hit": {}}},
        "test_empty": {"gravity": 0.0, "power": 1.5, "inertia": 1, "liquid_inertia": 1, "on_hit": {}},
        "test_ignore": {"gravity": 0.0, "power": 1.5, "inertia": 1, "liquid_inertia": 1, "ignored_entities": ["minecraft:cow", "minecraft:player"], "on_hit": {"remove_on_hit": {}}},
        "test_hurt": {"gravity": 0.0, "power": 1.5, "inertia": 1, "liquid_inertia": 1, "multiple_targets": True, "crit_particle_on_hurt": True, "destroy_on_hurt": True, "on_hit": {}},
        "test_many": {"gravity": 0.0, "power": 1.5, "inertia": 1, "liquid_inertia": 1, "multiple_targets": True, "on_hit": {}},
    }.items():
        pack.behavior(f"entities/{name}.json", {"format_version": "1.26.70", "minecraft:entity": {
            "description": {"identifier": full(name), "is_spawnable": False, "is_summonable": True},
            "components": {"minecraft:type_family": {"family": ["projectile"]}, "minecraft:collision_box": {"width": .25, "height": .25}, "minecraft:physics": {},
                           "minecraft:projectile": projectile}}})
        pack.name(f"entity.{full(name)}.name", name)
    pack.behavior("entities/graze.json", {"format_version": "1.26.70", "minecraft:entity": {
        "description": {"identifier": full("graze"), "is_spawnable": True, "is_summonable": True},
        "components": {"minecraft:type_family": {"family": ["graze", "monster", "mob"]}, "minecraft:collision_box": {"width": .7, "height": 1.8}, "minecraft:physics": {},
                       "minecraft:health": {"value": 30, "max": 30}, "minecraft:movement": {"value": .27}, "minecraft:movement.basic": {}, "minecraft:jump.static": {},
                       "minecraft:navigation.walk": {}, "minecraft:variable_max_auto_step": {"base_value": 1.0, "controlled_value": 1.0, "jump_prevented_value": 1.0}}}})
