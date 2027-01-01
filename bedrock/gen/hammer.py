"""Thor's Hammer: the item, the block that waits for lightning, and the hammer that flies through the air."""
from . import hammer_looks, hammer_poses
from .lib import full
from .parts import ALONE, KEEPS_RAIN_OUT

NAME, CHARGED, BROKEN = "thors_hammer", "thors_hammer_charged", "thors_hammer_broken"
COOLDOWN = "quality_of_life_thors_hammer"
USES = 1000


def build(pack):
    names(pack)
    sounds(pack)
    items(pack)
    block(pack)
    flying(pack)
    hammer_looks.build(pack)
    hammer_poses.build(pack)


def names(pack):
    java = pack.java_names
    key = "block.quality_of_life.thors_hammer"
    for problem in ("no_room", "stuck", "no_ground"):
        pack.name(f"{key}.{problem}", java[f"{key}.{problem}"])
    pack.name("tooltip.quality_of_life.ground_slams", java["tooltip.quality_of_life.ground_slams"])
    pack.name("quality_of_life.thors_hammer.broken", java["tooltip.quality_of_life.broken.repair"] % "End Rod")
    pack.name("action.quality_of_life.throw", "Throw")
    # Java says which keys to press. Here these are the same for everybody
    pack.name(f"{key}.ready", "Let go to shoot")
    pack.name(f"{key}.hint_coil", "Use on a charged Tesla Coil: take its charge")
    pack.name(f"{key}.hint_empty", "Sneak + use on a block: put it down where lightning can charge it")
    pack.name(f"{key}.hint_charged", "Sneak in the air: slam the ground")
    pack.name(f"{key}.hint_leap", "Sneak + jump: leap up into the air")
    pack.name(f"{key}.hint_bolt", "Hold use for 2 seconds, then let go: lightning bolt")


def sounds(pack):
    """The same as those of the mace, which end 6 blocks away however loud a script plays them."""
    pack.sound("smash", [f"sounds/item/mace/smash_ground{i}" for i in range(1, 5)], "player")
    pack.sound("heavy_smash", ["sounds/item/mace/smash_ground_heavy"], "player")


def items(pack):
    """Three items, because neither the icon nor the model in the hand can know whether a hammer is charged or broken."""
    title = pack.java_name("block", NAME)
    every = {
        "max_stack_size": 1,
        "durability": {"max_durability": USES},
        "repairable": {"repair_items": [{"items": ["minecraft:end_rod"], "repair_amount": "q.max_durability * 0.125"}]},
        "fire_resistant": {"value": True},
        "should_despawn": False,
        "rarity": "epic",
        "hand_equipped": True,
        # Like a trident and a sword
        "can_destroy_in_creative": False,
        full("hammer"): {},
    }
    whole = {**every, "damage": {"value": 8}, "cooldown": {"category": COOLDOWN, "duration": 0.05}, "interact_button": "action.quality_of_life.throw"}
    pack.item(NAME, {
        **whole,
        # It belongs to the block, but only the script puts it down: nobody wants to lose it by a throw at a wall
        "block_placer": {"block": full(NAME), "replace_block_item": True, "use_on": ["minecraft:structure_void"]},
    }, category="equipment", name=title)
    pack.item(CHARGED, {**whole, "use_modifiers": {"use_duration": 3600, "movement_modifier": 1.0}, "use_animation": "none"},
              category="equipment", name=title, icon=pack.icon(CHARGED, hammer_looks.charged_icon(pack)), hidden=True)
    pack.item(BROKEN, every, category="equipment", name=title, hidden=True)
    pack.shaped(NAME, ["INI", "WBW", " T "], {
        "I": "iron_block", "N": "netherite_ingot", "W": "wind_charge", "B": "breeze_rod", "T": "trident",
    }, NAME, unlock=[{"item": "minecraft:trident"}, {"item": "minecraft:breeze_rod"}])


def block(pack):
    lit, broken = (f"q.block_state('{full(name)}')" for name in ("lit", "broken"))
    side = "q.block_state('minecraft:cardinal_direction')"
    textures = hammer_looks.block_textures(pack)
    shape = {"identifier": "geometry.quality_of_life.thors_hammer_block", "bone_visibility": {"lightning": lit}}
    pack.behavior("loot_tables/quality_of_life/blocks/thors_hammer.json", {"pools": []})
    pack.block(NAME, {
        "geometry": shape, "material_instances": textures["whole"],
        "collision_box": [{"min": [2.5, 0, 4.5], "max": [13.5, 7, 11.5]}, {"min": [7, 7, 7], "max": [9, 12, 9]}, {"min": [5.5, 12, 7], "max": [10.5, 16, 9]}],
        "selection_box": {"origin": [-5.5, 0, -3.5], "size": [11, 16, 7]},
        "destructible_by_mining": {"base_time_to_destroy": 3},
        # The same as in Java: the hammer always drops, so nothing but a player breaks it
        "destructible_by_explosion": False,
        "movable": {"movement_type": "immovable"},
        "light_dampening": 0, "map_color": "#A7A7A7", "connection_rule": ALONE, "precipitation_interactions": KEEPS_RAIN_OUT,
        "loot": "loot_tables/quality_of_life/blocks/thors_hammer.json",
        "block_entity": {"dynamic_properties": True},
        "tick": {"interval_range": [10, 10], "looping": True},
        full("hammer"): {},
    }, states={"lit": [False, True], "broken": [False, True]},
        traits={"minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"], "y_rotation_offset": 180}},
        permutations=[
            (broken, {"geometry": "geometry.quality_of_life.thors_hammer_broken_block", "material_instances": textures["broken"]}),
            (lit, {"light_emission": 10, "geometry": shape, "material_instances": textures["charged"]}),
            *((f"{side} == '{name}'", {"transformation": {"rotation": [0, angle, 0]}}) for name, angle in (("north", 0), ("west", 90), ("south", 180), ("east", -90))),
        ], sound="heavy_core", hidden=True)


def flying(pack):
    """It has no will of its own: a script moves it in every tick, tells where its head points, and decides whom it hits."""
    name = full(NAME)
    pack.name(f"entity.{name}.name", pack.java_name("entity", NAME))
    pack.behavior("entities/thors_hammer.json", {"format_version": "1.26.70", "minecraft:entity": {
        "description": {"identifier": name, "is_spawnable": False, "is_summonable": True, "spawn_category": "misc", "properties": {
            full("kind"): {"type": "enum", "values": ["whole", "charged", "broken"], "default": "whole", "client_sync": True},
            full("yaw"): {"type": "float", "range": [-180.0, 180.0], "default": 0.0, "client_sync": True},
            full("pitch"): {"type": "float", "range": [-90.0, 90.0], "default": 0.0, "client_sync": True},
            full("still"): {"type": "bool", "default": False, "client_sync": True},
        }},
        "components": {
            "minecraft:type_family": {"family": ["projectile", "inanimate", NAME]},
            "minecraft:collision_box": {"width": 0.5, "height": 0.5},
            "minecraft:physics": {"has_collision": False, "has_gravity": False},
            "minecraft:pushable_by_entity": {}, "minecraft:pushable_by_block": {},
            "minecraft:fire_immune": {},
            "minecraft:damage_sensor": {"triggers": [{"cause": "all", "deals_damage": "no"}]},
            "minecraft:conditional_bandwidth_optimization": {"default_values": {"max_optimized_distance": 100.0, "max_dropped_ticks": 0, "use_motion_prediction_hints": True}},
        },
    }})
