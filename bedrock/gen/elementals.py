"""Grazes and waves: two mobs, their rods, and the balls that are made of them."""
from . import elementals_looks, elementals_quake, elementals_water
from .lib import FORMAT, NS, full

GRAZE_BALL, WAVE_BALL = "graze_ball", "wave_ball"


def build(pack):
    build_items(pack)
    build_sounds(pack)
    build_graze(pack)
    build_wave(pack)
    for ball, projectile in {
        # As fast as in Java: 1.5 blocks per tick, and water slows it down like a snowball.
        GRAZE_BALL: {"gravity": .03, "liquid_inertia": .8, "multiple_targets": True, "on_hit": {}},
        # Water doesn't slow this one down. The script decides where it bursts, because it flies through friends.
        WAVE_BALL: {"gravity": .03, "inertia": 1.0, "liquid_inertia": 1.0, "multiple_targets": True, "on_hit": {}},
    }.items():
        timer, groups, events = vanishes(20)
        entity(pack, ball, {
            "type_family": {"family": ["projectile"]},
            "collision_box": {"width": .25, "height": .25},
            "physics": {},
            "projectile": {"power": 1.5, "anchor": "eye_height", "offset": [0, -.1, 0], **projectile},
            "conditional_bandwidth_optimization": {"default_values": {"max_optimized_distance": 80.0, "max_dropped_ticks": 1, "use_motion_prediction_hints": True}},
            **timer,
        }, groups, events)
        pack.name(f"entity.{full(ball)}.name", pack.java_name("item", ball))
    elementals_looks.build(pack)
    elementals_quake.build(pack)
    elementals_water.build(pack)


def vanishes(seconds):
    """A component, a group and an event that let something vanish by itself. Scripts end its flight long before that, unless they have lost it."""
    gone = f"{NS}:gone"
    return {"minecraft:timer": {"looping": False, "time": {"min": seconds, "max": seconds}, "time_down_event": {"event": gone}}}, {gone: {"minecraft:instant_despawn": {}}}, {gone: {"add": {"component_groups": [gone]}}}


def entity(pack, name, components, groups=None, events=None, spawnable=False, **description):
    content = {"description": {"identifier": full(name), "is_spawnable": spawnable, "is_summonable": True, **description}}
    if groups:
        content["component_groups"] = groups
    content["components"] = {key if ":" in key else f"minecraft:{key}": value for key, value in components.items()}
    if events:
        content["events"] = events
    pack.behavior(f"entities/{name}.json", {"format_version": FORMAT, "minecraft:entity": content})


def build_items(pack):
    for rod in ("graze_rod", "wave_rod"):
        pack.item(rod, {"hand_equipped": True})
    for ball, rod in ((GRAZE_BALL, "graze_rod"), (WAVE_BALL, "wave_rod")):
        pack.item(ball, {"max_stack_size": 16, "throwable": {"do_swing_animation": True}, "projectile": {"projectile_entity": full(ball)}}, category="equipment")
        pack.shapeless(ball, [full(rod)], ball, 4)


def build_sounds(pack):
    def numbered(path, last):
        return [f"sounds/{path}{i}" for i in range(1, last + 1)]

    def files(names, **options):
        return [{"name": name, **options} for name in names]

    pack.sound("graze.ambient", files(numbered("block/azalea_leaves/step", 5), pitch=.8) + files(numbered("block/hanging_roots/step", 6), pitch=.7), "hostile")
    pack.sound("graze.hurt", numbered("dig/roots", 6), "hostile", pitch=.8)
    pack.sound("graze.death", numbered("block/rooted_dirt/break", 4), "hostile", pitch=.6)
    pack.sound("graze.crouch", numbered("mob/creaking/sway", 4), "hostile")
    pack.sound("graze.leap", numbered("block/moss/break", 5), "hostile", pitch=.6)
    pack.sound("earthquake", ["sounds/item/mace/smash_ground_heavy"], "hostile", pitch=.6)
    pack.sound("graze_ball.throw", ["sounds/random/bow"], "player", pitch=.6)
    pack.sound("graze_ball.burst", numbered("block/rooted_dirt/break", 4), "neutral", pitch=.9)
    pack.sound("wave.hurt", numbered("mob/guardian/guardian_hit", 4), "hostile", pitch=1.3)
    pack.sound("wave.death", ["sounds/mob/guardian/guardian_death"], "hostile", pitch=1.3)
    pack.sound("wave.charge", ["sounds/bubbles/upwards_inside"], "hostile", pitch=.8)
    pack.sound("wave.shoot", ["sounds/random/splash"], "hostile", volume=.6, pitch=1.4)
    pack.sound("wave_ball.throw", ["sounds/random/bow"], "player", pitch=.8)
    pack.sound("wave_ball.burst", ["sounds/liquid/splash", "sounds/liquid/splash2"], "neutral", volume=.7, pitch=1.3)
    pack.entity_sounds("graze", {"ambient": f"{NS}.graze.ambient", "hurt": f"{NS}.graze.hurt", "death": f"{NS}.graze.death"})
    pack.entity_sounds("wave", {"hurt": f"{NS}.wave.hurt", "death": f"{NS}.wave.death"})


def loot(pack, name, item, more=None):
    """One of them, up to one more for each level of Looting, and perhaps another one."""
    pools = [{"rolls": 1, "entries": [{"type": "item", "name": full(item), "weight": 1, "functions": [{"function": "looting_enchant", "count": {"min": 0, "max": 1}}]}]}]
    if more:
        pools.append({"rolls": 1, "conditions": [{"condition": "random_chance", "chance": more}], "entries": [{"type": "item", "name": full(item), "weight": 1}]})
    pack.behavior(f"loot_tables/quality_of_life/entities/{name}.json", {"pools": pools})
    return {"table": f"loot_tables/quality_of_life/entities/{name}.json"}


LAVA_HURTS = {"filters": {"test": "in_lava", "subject": "self", "operator": "==", "value": True}, "cause": "lava", "damage_per_tick": 4}


def enemies(more=()):
    """They hit back, and otherwise go for players that they see."""
    return {
        "behavior.hurt_by_target": {"priority": 1},
        "behavior.nearest_attackable_target": {
            "priority": 2, "must_see": True, "reselect_targets": True, "within_radius": 24, "must_see_forget_duration": 3,
            "entity_types": [{"filters": {"all_of": [{"test": "is_family", "subject": "other", "value": "player"}, *more]}, "max_dist": 24}]},
    }


def mob(health, width, height):
    return {
        "collision_box": {"width": width, "height": height},
        "health": {"value": health, "max": health},
        "experience_reward": {"on_death": "query.last_hit_by_player ? 10 : 0"},
        "follow_range": {"value": 24, "max": 24},
        "nameable": {},
        "physics": {},
        "pushable_by_entity": {},
        "pushable_by_block": {},
        "jump.static": {},
        "is_hidden_when_invisible": {},
        "conditional_bandwidth_optimization": {},
        "despawn": {"despawn_from_distance": {}},
        "behavior.look_at_player": {"priority": 6, "look_distance": 8, "probability": .02},
        "behavior.random_look_around": {"priority": 7},
    }


def build_graze(pack):
    entity(pack, "graze", {
        **mob(30, .7, 1.8),
        **enemies(),
        "type_family": {"family": ["graze", "monster", "mob"]},
        "loot": loot(pack, "graze", "graze_rod", .5),
        "movement": {"value": .27},
        "movement.basic": {},
        "navigation.walk": {"can_path_over_water": True, "avoid_water": True, "avoid_damage_blocks": True},
        "variable_max_auto_step": {"base_value": 1.0, "controlled_value": 1.0, "jump_prevented_value": 1.0},
        # It jumps down after its enemies, because falling does it no harm.
        "preferred_path": {"max_fall_blocks": 12},
        "damage_sensor": {"triggers": [{"cause": "fall", "deals_damage": "no"}]},
        "hurt_on_condition": {"damage_conditions": [LAVA_HURTS]},
        "can_climb": {},
        "breathable": {"total_supply": 15, "suffocate_time": 0},
        "ambient_sound_interval": {"value": 8, "range": 16, "event_name": "ambient"},
        "behavior.float": {"priority": 0},
        # It only gets close with this, and has nothing to shoot. The script lets it jump.
        "behavior.ranged_attack": {"priority": 3, "attack_range": {"min": 0, "max": 4}, "attack_interval": {"min": 1000, "max": 1000}, "target_in_sight_time": .05},
        "behavior.random_stroll": {"priority": 5, "speed_multiplier": .7},
    }, spawnable=True, spawn_category="monster", properties={
        f"{NS}:pale": {"type": "bool", "default": False, "client_sync": True},
        f"{NS}:stance": {"type": "enum", "values": ["stand", "crouch", "leap"], "default": "stand", "client_sync": True},
    })
    name_mob(pack, "graze")


def build_wave(pack):
    entity(pack, "wave", {
        **mob(20, .7, 1.8),
        # Those who only pass by in a boat have nothing to fear.
        **enemies([{"test": "in_water", "subject": "other", "value": True}]),
        # Axolotls hunt guardians, and so they hunt waves too.
        "type_family": {"family": ["wave", "guardian", "aquatic", "monster", "mob"]},
        "loot": loot(pack, "wave", "wave_rod"),
        "movement": {"value": .17},
        "underwater_movement": {"value": .205},
        "movement.generic": {},
        "navigation.generic": {"is_amphibious": True, "can_swim": True, "can_walk": False, "can_sink": False, "can_breach": False, "can_path_over_water": False},
        "breathable": {"total_supply": 15, "suffocate_time": 0, "breathes_water": True, "breathes_air": True, "generates_bubbles": False},
        "hurt_on_condition": {"damage_conditions": [LAVA_HURTS]},
        "drying_out_timer": {"total_time": 2, "dried_out_event": {"event": f"{NS}:dry"}, "stopped_drying_out_event": {"event": f"{NS}:wet"}, "recover_after_dried_out_event": {"event": f"{NS}:wet"}},
        # It only gets close with this, and has nothing to shoot of its own. The script does that.
        "behavior.ranged_attack": {"priority": 3, "attack_range": {"min": 0, "max": 11.2}, "attack_interval": {"min": 1000, "max": 1000}, "target_in_sight_time": .05},
        "behavior.random_swim": {"priority": 5, "speed_multiplier": .6, "interval": 40, "xz_dist": 10, "y_dist": 7},
    }, groups={
        f"{NS}:dry": {"minecraft:damage_over_time": {"damage_per_hurt": 1, "time_between_hurt": .5}},
    }, events={
        f"{NS}:dry": {"add": {"component_groups": [f"{NS}:dry"]}},
        f"{NS}:wet": {"remove": {"component_groups": [f"{NS}:dry"]}},
    }, spawnable=True, spawn_category="monster", properties={f"{NS}:charged": {"type": "bool", "default": False, "client_sync": True}})
    name_mob(pack, "wave")


def name_mob(pack, name):
    pack.name(f"entity.{full(name)}.name", pack.java_name("entity", name))
    pack.name(f"item.spawn_egg.entity.{full(name)}.name", pack.java_name("item", f"{name}_spawn_egg"))
