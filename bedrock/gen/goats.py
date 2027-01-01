"""Goats that can be tamed with coffee berries, and then ram the enemies of their owner.

Only the behaviour of an entity can make it follow somebody and ram others. So this is the goat of the normal game with a few more groups of components, which only tame ones have.
goats_goat.json is its file from Mojang's bedrock-samples, as it is.
"""
import json
from pathlib import Path

from .lib import full

BERRIES = full("coffee_berries")
TAME_HEALTH = 30
# Two hearts for each berry
HEALING = 4
DAMAGE, BABY_DAMAGE = 6, 3
# Seconds from one ram to the next
PAUSE = 4
# How far away a monster can be from the goat, and from its owner
WATCH = 10


def is_family(name):
    return {"test": "is_family", "subject": "other", "value": name}


def is_not(name):
    return {**is_family(name), "operator": "!="}


# Nobody that a goat rams, no matter who started it: those who help people, other pets, and what isn't alive. Ore gremlins only count as such so that wardens and withers leave them alone.
SPARED = [is_not("villager"), is_not("wandering_trader"), is_not("irongolem"), {"any_of": [is_not("inanimate"), is_family("gremlin")]}]
# Those that leave people alone until somebody hurts them. Spiders do so in the light.
PEACEFUL = [is_not("zombie_pigman"), is_not("enderman"), {"any_of": [is_not("piglin"), is_family("piglin_brute")]},
            {"any_of": [{"all_of": [is_not("spider"), is_not("cavespider")]}, {"test": "is_brightness", "subject": "other", "operator": "<", "value": 0.49}]}]
DANGEROUS = [{"any_of": [is_family("monster"), is_family("hoglin")]}, *PEACEFUL, *SPARED]
NOBODY = {"filters": is_family("quality_of_life_nobody")}


def foes(*more):
    return [{"filters": {"all_of": [*more, *SPARED]}, "max_dist": 16}]


def milking(base, variant):
    """The interaction of the normal game, for one of the two kinds of goats."""
    entry = json.loads(json.dumps(base["minecraft:interact"]["interactions"][0]))
    entry["on_interact"]["filters"]["all_of"].append({"test": "is_variant", "subject": "self", "value": variant})
    return entry


def telling(event, text):
    """Tells it to stay or to follow, with an empty hand."""
    return {
        "on_interact": {
            "filters": {"all_of": [is_family("player"), {"test": "is_owner", "subject": "other", "value": True}, {"test": "all_slots_empty", "subject": "other", "value": "main_hand"}]},
            "event": full(event), "target": "self",
        },
        "swing": True, "cooldown": 0.3, "interact_text": text,
    }


def build(pack):
    goat = json.loads(Path(__file__).with_name("goats_goat.json").read_text())["minecraft:entity"]
    groups, components, events = goat["component_groups"], goat["components"], goat["events"]
    milk = [milking(groups["interact_default"], 0), milking(groups["interact_screamer"], 1)]
    pack.name("action.interact.quality_of_life.goat_stays", "Stay")
    pack.name("action.interact.quality_of_life.goat_follows", "Follow")

    # Like this every goat can be tamed, also those of older worlds
    components["minecraft:tameable"] = {"probability": 1 / 3, "tame_items": BERRIES, "tame_event": {"event": full("goat_tamed"), "target": "self"}}

    groups[full("goat_tame")] = {
        "minecraft:is_tamed": {},
        "minecraft:persistent": {},
        "minecraft:health": {"value": TAME_HEALTH, "max": TAME_HEALTH},
        "minecraft:healable": {"items": [{"item": BERRIES, "heal_amount": HEALING}]},
        # It doesn't run away from a fight, as wolves don't
        "minecraft:behavior.panic": {
            "priority": 1, "speed_multiplier": 1, "ignore_mob_damage": True,
            "damage_sources": ["campfire", "fire", "fire_tick", "freezing", "lightning", "lava", "magma", "temperature", "soul_campfire"],
        },
    }
    groups[full("goat_tame_adult")] = {"minecraft:attack": {"damage": DAMAGE}}
    groups[full("goat_tame_baby")] = {"minecraft:attack": {"damage": BABY_DAMAGE}}
    for kind in ("default", "screamer"):
        ram = json.loads(json.dumps(groups[f"ram_{kind}"]["minecraft:behavior.ram_attack"]))
        del ram["on_start"]
        ram.update({"priority": 3, "run_speed": 1, "min_ram_distance": 2, "cooldown_range": {"min": PAUSE, "max": PAUSE}})
        groups[full(f"goat_rams_{kind}")] = {"minecraft:behavior.ram_attack": ram}
    groups[full("goat_follows")] = {
        "minecraft:movement": components["minecraft:movement"],
        "minecraft:behavior.jump_to_block": components["minecraft:behavior.jump_to_block"],
        "minecraft:behavior.follow_owner": {"priority": 5, "speed_multiplier": 0.9, "start_distance": 8, "stop_distance": 2},
        "minecraft:behavior.owner_hurt_by_target": {"priority": 1, "entity_types": foes(is_not("player"))},
        "minecraft:behavior.owner_hurt_target": {"priority": 1, "entity_types": foes()},
        "minecraft:behavior.hurt_by_target": {"priority": 2, "entity_types": foes(is_not("player"))},
        "minecraft:behavior.nearest_attackable_target": {
            "priority": 3, "must_see": True, "must_reach": True, "reselect_targets": True, "within_radius": 20,
            "entity_types": [
                {"filters": {"all_of": DANGEROUS}, "max_dist": WATCH},
                {"filters": {"all_of": [*DANGEROUS, {"test": "distance_to_nearest_player", "subject": "other", "operator": "<=", "value": WATCH}]}, "max_dist": 20},
            ],
        },
        "minecraft:interact": {"interactions": [*milk, telling("goat_stays", "action.interact.quality_of_life.goat_stays")]},
    }
    groups[full("goat_stays")] = {
        "minecraft:movement": {"value": 0},
        "minecraft:behavior.jump_to_block": {**components["minecraft:behavior.jump_to_block"], "cooldown_range": [100000, 100000]},
        "minecraft:behavior.nearest_attackable_target": {"priority": 3, "entity_types": [NOBODY]},
        "minecraft:interact": {"interactions": [*milk, telling("goat_follows", "action.interact.quality_of_life.goat_follows")]},
    }

    for name, values in {"a": (0, 2, 1, 2), "b": (1, 16, 1, 2), "c": (4, 7, 0.7, 1.8), "d": (0, 30, 1.5, 3)}.items():
        low, high, run, fast = values
        groups[f"try_{name}"] = {"minecraft:behavior.ram_attack": {**groups[full("goat_rams_default")]["minecraft:behavior.ram_attack"], "min_ram_distance": low, "ram_distance": high, "run_speed": run, "ram_speed": fast,
                                                                  "cooldown_range": {"min": 1, "max": 1}}}
        events[f"try_{name}"] = {"sequence": [{"remove": {"component_groups": [full("goat_rams_default"), full("goat_rams_screamer")]}}, {"add": {"component_groups": [f"try_{name}"]}}]}
    for name, kind, fast in (("m", "melee_box_attack", 1.6), ("n", "melee_attack", 1.6)):
        groups[f"try_{name}"] = {f"minecraft:behavior.{kind}": {"priority": 3, "speed_multiplier": fast, "track_target": True, "cooldown_time": 1, "on_attack": {"event": f"rammed_{name}", "target": "self"}}}
        groups["rests"] = {"minecraft:attack_cooldown": {"attack_cooldown_time": PAUSE, "attack_cooldown_complete_event": {"event": f"rested_{name}", "target": "self"}}}
        events[f"try_{name}"] = {"sequence": [{"remove": {"component_groups": [full("goat_rams_default"), full("goat_rams_screamer")]}}, {"add": {"component_groups": [f"try_{name}"]}}]}
        events[f"rammed_{name}"] = {"remove": {"component_groups": [f"try_{name}"]}, "add": {"component_groups": [f"rests_{name}"]}}
        events[f"rested_{name}"] = {"remove": {"component_groups": [f"rests_{name}"]}, "add": {"component_groups": [f"try_{name}"]}}
        groups[f"rests_{name}"] = groups.pop("rests")
    tamed = {"test": "is_tamed", "subject": "self", "value": True}
    baby = {"test": "is_baby", "subject": "self", "value": True}
    screams = {"test": "is_variant", "subject": "self", "value": 1}
    grown = [full("goat_tame_adult"), full("goat_tame_baby")]
    rams = [full("goat_rams_default"), full("goat_rams_screamer")]
    events[full("goat_tamed")] = {"sequence": [
        {"add": {"component_groups": [full("goat_tame"), full("goat_follows")]}},
        {"filters": baby, "add": {"component_groups": [full("goat_tame_baby")]}},
        {"filters": {**baby, "value": False}, "add": {"component_groups": [full("goat_tame_adult")]}},
        {"filters": screams, "add": {"component_groups": [full("goat_rams_screamer")]}},
        {"filters": {**screams, "operator": "!="}, "add": {"component_groups": [full("goat_rams_default")]}},
    ]}
    events[full("goat_stays")] = {"remove": {"component_groups": [full("goat_follows")]}, "add": {"component_groups": [full("goat_stays")]}}
    events[full("goat_follows")] = {"remove": {"component_groups": [full("goat_stays")]}, "add": {"component_groups": [full("goat_follows")]}}
    # Kids of two goats of the same owner
    events["minecraft:entity_born"] = {"sequence": [events["minecraft:entity_born"], {"filters": tamed, "trigger": full("goat_tamed")}]}
    # Who grows up gets the strength of the wild ones first
    events["minecraft:ageable_grow_up"] = {"sequence": [
        events["minecraft:ageable_grow_up"],
        {"filters": tamed, "remove": {"component_groups": grown}},
        {"filters": tamed, "add": {"component_groups": grown[:1]}},
    ]}
    pack.behavior("entities/goat.json", {"format_version": "1.26.10", "minecraft:entity": goat})
