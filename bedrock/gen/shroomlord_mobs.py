"""What the Shroomlord, his spores and his angry mushlings are made of. What they do is in scripts/shroomlord."""
from .lib import NS, full
from .shroomlord_looks import KINDS

FORMAT = "1.26.50"


def count(low, high):
    return [{"function": "set_count", "count": {"min": low, "max": high}}]


def sounds(pack):
    """The same sounds of the normal game as in Java, or the closest one that Bedrock has: nothing in it blows itself up like a puffer fish."""
    fungus = [f"sounds/dig/fungus{i}" for i in range(1, 7)]
    far = {"category": "hostile"}
    pack.sound("shroomlord.ambient", [f"sounds/mob/mooshroom/milk{i}" for i in (1, 2, 3)], pitch=0.5, **far)
    pack.sound("shroomlord.hurt", fungus, pitch=0.6, **far)
    pack.sound("shroomlord.death", [f"sounds/mob/ravager/death{i}" for i in (1, 2, 3)], pitch=0.6, **far)
    pack.sound("shroomlord.awaken", ["sounds/mob/warden/emerge"], pitch=1.2, **far)
    pack.sound("shroomlord.roar", [f"sounds/mob/ravager/roar{i}" for i in (1, 2, 3, 4)], pitch=0.6, **far)
    pack.sound("shroomlord.charge", ["sounds/mob/breeze/inhale1", "sounds/mob/breeze/inhale2"], pitch=0.6, **far)
    pack.sound("shroomlord.shoot", ["sounds/mob/llama/spit1", "sounds/mob/llama/spit2"], pitch=0.6, **far)
    pack.sound("shroomlord.smash", ["sounds/mob/irongolem/throw"], pitch=0.6, **far)
    pack.sound("shroomlord.burrow", ["sounds/mob/warden/dig"], pitch=1.4, **far)
    pack.sound("shroomlord.step", [f"sounds/mob/ravager/step{i}" for i in range(1, 6)], pitch=0.6, **far)
    pack.sound("shroomlord_spore.burst", fungus, pitch=0.7, **far)
    pack.entity_sounds("shroomlord", {"hurt": f"{NS}.shroomlord.hurt", "ambient": f"{NS}.shroomlord.ambient", "step": {"sound": f"{NS}.shroomlord.step", "volume": 0.6, "pitch": [0.95, 1.05]}}, volume=2.0)
    for kind in KINDS:
        pack.entity_sounds(f"angry_{kind}_mushling", {"hurt": "dig.fungus", "death": "dig.fungus"})


def lord(pack):
    pack.behavior("loot_tables/quality_of_life/entities/shroomlord.json", {"pools": [
        {"rolls": 1, "entries": [{"type": "item", "name": full("spore_chestplate")}]},
        *({"rolls": 1, "entries": [{"type": "item", "name": full(f"{kind}_spores"), "functions": count(2, 5)}]} for kind in KINDS),
        *({"rolls": 1, "entries": [{"type": "item", "name": f"minecraft:{kind}_mushroom", "functions": count(3, 6)}]} for kind in ("red", "brown")),
    ]})
    pack.behavior("entities/shroomlord.json", {"format_version": FORMAT, "minecraft:entity": {
        "description": {
            "identifier": full("shroomlord"), "spawn_category": "monster", "is_spawnable": True, "is_summonable": True,
            "properties": {
                # What he does, like the list in scripts/shroomlord/acts.js. Whoever appears grows out of the ground first
                f"{NS}:act": {"type": "int", "range": [0, 9], "default": 1, "client_sync": True},
                # What he is full of: one of the four kinds, or green spores
                f"{NS}:kind": {"type": "int", "range": [0, 4], "default": 1, "client_sync": True},
                f"{NS}:angry": {"type": "bool", "default": False, "client_sync": True},
            },
        },
        "component_groups": {
            # While he grows, dies or does anything else he must not look around
            f"{NS}:idle": {
                "minecraft:behavior.random_stroll": {"priority": 3, "speed_multiplier": 0.6},
                "minecraft:behavior.look_at_player": {"priority": 4, "look_distance": 16},
                "minecraft:behavior.random_look_around": {"priority": 5},
            },
            # The game still knows his target for a while, and would turn him to it.
            f"{NS}:dying": {"minecraft:movement.basic": {"max_turn": 0}},
        },
        "components": {
            "minecraft:type_family": {"family": ["shroomlord", "monster", "mob"]},
            "minecraft:collision_box": {"width": 1.8, "height": 3.6},
            "minecraft:health": {"value": 180, "max": 180},
            "minecraft:boss": {"hud_range": 55, "name": pack.java_name("entity", "shroomlord"), "should_darken_sky": False},
            "minecraft:attack": {"damage": 0},
            "minecraft:movement": {"value": 0.25},
            "minecraft:knockback_resistance": {"value": 1},
            "minecraft:variable_max_auto_step": {"base_value": 1.1, "controlled_value": 1.1, "jump_prevented_value": 1.1},
            "minecraft:follow_range": {"value": 40, "max": 40},
            "minecraft:fire_immune": {},
            "minecraft:damage_sensor": {"triggers": [{"cause": "fall", "deals_damage": "no"}]},
            "minecraft:breathable": {"total_supply": 120, "suffocate_time": 0},
            "minecraft:navigation.walk": {"can_path_over_water": True, "avoid_water": True, "avoid_damage_blocks": False, "can_sink": False},
            "minecraft:movement.basic": {},
            "minecraft:jump.static": {},
            "minecraft:physics": {"push_towards_closest_space": False},
            # A minecart catches whoever it pushes.
            "minecraft:pushable_by_entity": {"presets": [
                {"filters": {"test": "is_family", "subject": "other", "value": "minecart"}, "push_mode": "none"}, {"push_mode": "default"}]},
            "minecraft:pushable_by_block": {},
            "minecraft:nameable": {},
            "minecraft:persistent": {},
            "minecraft:is_hidden_when_invisible": {},
            "minecraft:loot": {"table": "loot_tables/quality_of_life/entities/shroomlord.json"},
            "minecraft:experience_reward": {"on_death": "50"},
            "minecraft:ambient_sound_interval": {"value": 8, "range": 8, "event_name": "ambient"},
            "minecraft:conditional_bandwidth_optimization": {},
            "minecraft:behavior.float": {"priority": 0},
            # Only walks to his target. What he does there is up to the scripts: nobody is ever so close that this would hit
            "minecraft:behavior.melee_attack": {"priority": 2, "speed_multiplier": 1, "track_target": True, "reach_multiplier": 0, "require_complete_path": False, "random_stop_interval": 0},
            # The scripts choose who he is after, and mark them
            "minecraft:behavior.nearest_attackable_target": {"priority": 1, "must_see": False, "reselect_targets": True, "scan_interval": 10, "within_radius": 45, "persist_time": 0, "entity_types": [
                {"filters": {"test": "has_tag", "subject": "other", "operator": "==", "value": full("shroomlord_prey")}, "max_dist": 45, "must_see": False}]},
        },
        "events": {
            f"{NS}:idle": {"add": {"component_groups": [f"{NS}:idle"]}},
            f"{NS}:busy": {"remove": {"component_groups": [f"{NS}:idle"]}},
            f"{NS}:dying": {"remove": {"component_groups": [f"{NS}:idle"]}, "add": {"component_groups": [f"{NS}:dying"]}},
        },
    }})


def spore(pack):
    """Flies by itself, also through everybody. Who it hits and what it does there is in scripts/shroomlord/spores.js."""
    pack.behavior("entities/shroomlord_spore.json", {"format_version": FORMAT, "minecraft:entity": {
        "description": {"identifier": full("shroomlord_spore"), "spawn_category": "misc", "is_spawnable": False, "is_summonable": True,
                        "properties": {f"{NS}:kind": {"type": "int", "range": [0, 3], "default": 0, "client_sync": True}}},
        "components": {
            "minecraft:type_family": {"family": ["projectile", "shroomlord_spore"]},
            "minecraft:collision_box": {"width": 0.5, "height": 0.5},
            "minecraft:physics": {},
            "minecraft:fire_immune": {},
            "minecraft:projectile": {"gravity": 0.01, "inertia": 1, "liquid_inertia": 1, "power": 1, "uncertainty_base": 0, "uncertainty_multiplier": 0, "anchor": "origin",
                                     "shoot_target": False, "multiple_targets": True, "on_hit": {}},
            "minecraft:conditional_bandwidth_optimization": {},
        },
    }})


def mushlings(pack):
    for kind in KINDS:
        name = f"angry_{kind}_mushling"
        pack.behavior(f"entities/{name}.json", {"format_version": FORMAT, "minecraft:entity": {
            "description": {"identifier": full(name), "spawn_category": "monster", "is_spawnable": False, "is_summonable": True,
                            "properties": {f"{NS}:grown": {"type": "bool", "default": False, "client_sync": True}, f"{NS}:withering": {"type": "bool", "default": False, "client_sync": True}}},
            "component_groups": {
                f"{NS}:awake": {
                    "minecraft:behavior.melee_attack": {"priority": 1, "speed_multiplier": 1, "track_target": True},
                    "minecraft:behavior.random_stroll": {"priority": 2, "speed_multiplier": 0.8},
                    "minecraft:behavior.nearest_attackable_target": {"priority": 1, "must_see": True, "reselect_targets": True, "within_radius": 32, "entity_types": [
                        {"filters": {"test": "is_family", "subject": "other", "value": "player"}, "max_dist": 32}]},
                },
            },
            "components": {
                "minecraft:type_family": {"family": ["angry_mushling", "monster", "mob"]},
                "minecraft:collision_box": {"width": 0.6, "height": 0.9},
                "minecraft:health": {"value": 6, "max": 6},
                "minecraft:attack": {"damage": 2},
                "minecraft:movement": {"value": 0.32},
                "minecraft:follow_range": {"value": 32, "max": 32},
                "minecraft:navigation.walk": {"can_path_over_water": True, "avoid_water": True, "avoid_damage_blocks": True},
                "minecraft:movement.basic": {},
                "minecraft:jump.static": {},
                "minecraft:can_climb": {},
                "minecraft:physics": {},
                "minecraft:pushable_by_entity": {},
                "minecraft:pushable_by_block": {},
                "minecraft:nameable": {},
                "minecraft:persistent": {},
                "minecraft:is_hidden_when_invisible": {},
                "minecraft:breathable": {"total_supply": 15, "suffocate_time": 0},
                "minecraft:hurt_on_condition": {"damage_conditions": [{"filters": {"test": "in_lava", "subject": "self", "operator": "==", "value": True}, "cause": "lava", "damage_per_tick": 4}]},
                "minecraft:conditional_bandwidth_optimization": {},
                "minecraft:behavior.float": {"priority": 0},
            },
            "events": {
                f"{NS}:wake_up": {"add": {"component_groups": [f"{NS}:awake"]}, "set_property": {f"{NS}:grown": True}},
                f"{NS}:wither": {"remove": {"component_groups": [f"{NS}:awake"]}, "set_property": {f"{NS}:withering": True}},
            },
        }})


def build(pack):
    sounds(pack)
    lord(pack)
    spore(pack)
    mushlings(pack)
