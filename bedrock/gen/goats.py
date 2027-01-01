"""Goats that can be tamed with coffee berries, and then ram the enemies of their owner.

Only the behaviour of an entity can make it follow somebody and attack others. So this is the goat of the normal game with a few more groups of components, which only tame ones have.
goats_goat.json is its file from Mojang's bedrock-samples, as it is.

The normal game rams too slowly for a fight: a goat gets ready for about a second, and starts anew whenever the other one takes a step, so it never hits anybody who walks.
Tame ones run at their enemy like other mobs instead, and scripts/goats/ramming.js lowers their heads and makes it a ram.
"""
import copy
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
# How far away a monster can be from the goat or from its owner, and from the goat in the second case
WATCH, WATCH_WITH_OWNER = 10, 18
# How far it looks for a way. Without this it is 16, and who is further away when the goat notices them counts as out of reach for some seconds, even if they come near
WAY = 32
# How far away an enemy can be for a goat on a lead. It keeps within 4 blocks of where it is tied, is pulled back from 7 on, and the lead tears at 12
REACH_ON_LEAD = 5
# How near the enemy is when a goat lowers its head, and how far away when it gives up
RUN_UP, TOO_FAR = 8, 11
# It only does so when it is as fast as this, in blocks a second, or as near as this. It can have an enemy that it has no way to, and then it just follows its owner, at about 5 blocks a second
RUNNING, RIGHT_HERE = 6.5, 3
# For how many seconds it runs at somebody before it gives up. Usually one is enough
PATIENCE = 3
# What a goat does. "follows" also means that it is ready to ram somebody, "runs" that it does so with its head down, and "rests" that it just did
STATE = full("goat")


def is_family(name):
    return {"test": "is_family", "subject": "other", "value": name}


def is_not(name):
    return {**is_family(name), "operator": "!="}


# Nobody that a goat rams, no matter who started it: those who help people, and what isn't alive. Ore gremlins only count as such so that wardens and withers leave them alone.
SPARED = [is_not("villager"), is_not("barista"), is_not("wandering_trader"), is_not("irongolem"), {"any_of": [is_not("inanimate"), is_family("gremlin")]}]
HAS_TARGET = {"test": "has_target", "subject": "self", "value": True}
NO_LEAD = {"test": "is_leashed", "subject": "self", "value": False}
ON_LEAD = {**NO_LEAD, "value": True}
IS_WILD = {"test": "is_tamed", "subject": "other", "value": False}
# Those that leave people alone until somebody hurts them. Spiders do so in the light.
PEACEFUL = [is_not("zombie_pigman"), is_not("baby_zombie_pigman"), is_not("enderman"), {"any_of": [is_not("piglin"), is_family("piglin_brute")]},
            {"any_of": [{"all_of": [is_not("spider"), is_not("cavespider")]}, {"test": "is_brightness", "subject": "other", "operator": "<", "value": 0.49}]}]
# Who has a name or is on a lead belongs to somebody
NOBODYS = [{**IS_WILD, "test": test} for test in ("is_tamed", "has_nametag", "is_leashed")]
DANGEROUS = [{"any_of": [is_family("monster"), is_family("hoglin")]}, *PEACEFUL, *NOBODYS, *SPARED]
# Who might hit back when it rammed them: also those that were left alone until somebody provoked them
FIGHTERS = [{"any_of": [is_family("monster"), is_family("hoglin"), {**HAS_TARGET, "subject": "other"}]}, IS_WILD]


def does(*states):
    return {"any_of": [{"test": "enum_property", "subject": "self", "domain": STATE, "value": state} for state in states]}


def enemy_is(operator, distance):
    return {"test": "target_distance", "subject": "self", "operator": operator, "value": distance}


def within(distance, *filters):
    """Who it goes for, and how far away they can be. On a lead it only takes those that the lead lets it reach."""
    return [{"filters": {"all_of": [*filters, NO_LEAD]}, "max_dist": distance}, {"filters": {"all_of": [*filters, ON_LEAD]}, "max_dist": REACH_ON_LEAD}]


def foes(*more):
    return within(16, *more, *SPARED)


def milking(group, variant):
    """The interaction of the normal game, for one of the two kinds of goats."""
    entry = copy.deepcopy(group["minecraft:interact"]["interactions"][0])
    entry["on_interact"]["filters"]["all_of"].append({"test": "is_variant", "subject": "self", "value": variant})
    return entry


def telling(event, text):
    """Tells it to stay or to follow, with an empty hand."""
    return {
        "on_interact": {
            # An empty hand takes off a lead first, as the game does
            "filters": {"all_of": [is_family("player"), {"test": "is_owner", "subject": "other", "value": True}, {"test": "all_slots_empty", "subject": "other", "value": "main_hand"}, NO_LEAD]},
            "event": full(event), "target": "self",
        },
        "swing": True, "cooldown": 0.3, "interact_text": text,
    }


def build(pack):
    goat = json.loads(Path(__file__).with_name("goats_goat.json").read_text())["minecraft:entity"]
    groups, components, events = goat["component_groups"], goat["components"], goat["events"]
    goat["description"]["properties"] = {STATE: {"type": "enum", "values": ["wild", "follows", "runs", "rests", "stays"], "default": "wild", "client_sync": False}}
    for key, text in {"stay": "Stay", "follow": "Follow"}.items():
        pack.name(f"action.interact.quality_of_life.goat_{key}", text)
    pack.name("entity.quality_of_life.goat.stays", "Goat stays")
    pack.name("entity.quality_of_life.goat.follows", "Goat follows you")

    # Like this every goat can be tamed, also those of older worlds
    components["minecraft:tameable"] = {"probability": 1 / 3, "tame_items": BERRIES, "tame_event": {"event": full("goat_tamed"), "target": "self"}}

    add_groups(groups, components)
    add_events(events)
    pack.behavior("entities/goat.json", {"format_version": "1.26.10", "minecraft:entity": goat})
    add_animations(pack)


def add_groups(groups, components):
    milk = [milking(groups["interact_default"], 0), milking(groups["interact_screamer"], 1)]
    groups[full("goat_tame")] = {
        "minecraft:is_tamed": {},
        "minecraft:persistent": {},
        "minecraft:health": {"value": TAME_HEALTH, "max": TAME_HEALTH},
        "minecraft:follow_range": {"value": WAY, "max": WAY},
        "minecraft:healable": {"items": [{"item": BERRIES, "heal_amount": HEALING}]},
        # It doesn't run away from a fight, as wolves don't
        "minecraft:behavior.panic": {
            "priority": 1, "speed_multiplier": 1, "ignore_mob_damage": True,
            "damage_sources": ["campfire", "fire", "fire_tick", "freezing", "lightning", "lava", "magma", "temperature", "soul_campfire"],
        },
        # It doesn't leap off a roof or a cliff any more: no way is as long as this
        "minecraft:behavior.jump_to_block": {**components["minecraft:behavior.jump_to_block"], "minimum_path_length": 1000, "cooldown_range": [100000, 100000]},
    }
    groups[full("goat_tame_adult")] = {"minecraft:attack": {"damage": DAMAGE}}
    groups[full("goat_tame_baby")] = {"minecraft:attack": {"damage": BABY_DAMAGE}}
    groups[full("goat_follows")] = {
        "minecraft:movement": components["minecraft:movement"],
        "minecraft:knockback_resistance": {"value": 0},
        "minecraft:behavior.follow_owner": {"priority": 5, "speed_multiplier": 0.9, "start_distance": 8, "stop_distance": 2, "post_teleport_distance": 2},
        # Like a wolf: not too far away for a fight either
        "minecraft:behavior.teleport_to_owner": {"priority": 1, "filters": {"all_of": [{"test": "owner_distance", "operator": ">", "value": 24}, HAS_TARGET, NO_LEAD]}},
        "minecraft:behavior.owner_hurt_by_target": {"priority": 1, "entity_types": foes(is_not("player"))},
        # The game would also ram the other pets of its owner
        "minecraft:behavior.owner_hurt_target": {"priority": 1, "entity_types": foes(IS_WILD)},
        "minecraft:behavior.hurt_by_target": {"priority": 2, "entity_types": foes(is_not("player"))},
        "minecraft:behavior.nearest_attackable_target": {
            "priority": 3, "must_see": True, "must_reach": True, "reselect_targets": True, "within_radius": WATCH_WITH_OWNER,
            "entity_types": [
                *within(WATCH, *DANGEROUS),
                {"filters": {"all_of": [*DANGEROUS, {"test": "distance_to_nearest_player", "subject": "other", "operator": "<=", "value": WATCH}, NO_LEAD]}, "max_dist": WATCH_WITH_OWNER},
            ],
        },
        "minecraft:interact": {"interactions": [*milk, telling("goat_told_to_stay", "action.interact.quality_of_life.goat_stay")]},
    }
    groups[full("goat_rams")] = {
        "minecraft:behavior.melee_box_attack": {"priority": 2, "speed_multiplier": 1.6, "track_target": True, "require_complete_path": True, "cooldown_time": 0.1, "on_attack": {"event": full("goat_rammed"), "target": "self"}},
        "minecraft:environment_sensor": {"triggers": [
            {"filters": {"all_of": [does("follows"), HAS_TARGET, enemy_is("<=", RUN_UP), {"any_of": [{"test": "horizontal_speed", "subject": "self", "operator": ">", "value": RUNNING}, enemy_is("<=", RIGHT_HERE)]}]},
             "event": full("goat_lowers_head")},
            {"filters": {"all_of": [does("runs"), {"any_of": [{**HAS_TARGET, "value": False}, enemy_is(">", TOO_FAR)]}]}, "event": full("goat_raises_head")},
            {"filters": {"all_of": [does("follows", "runs"), ON_LEAD, HAS_TARGET, enemy_is(">", REACH_ON_LEAD)]}, "event": full("goat_gives_up")},
        ]},
    }
    groups[full("goat_runs")] = {"minecraft:timer": {"time": PATIENCE, "looping": False, "time_down_event": {"event": full("goat_gives_up"), "target": "self"}}}
    groups[full("goat_rests")] = {
        "minecraft:attack_cooldown": {"attack_cooldown_time": [PAUSE, PAUSE], "attack_cooldown_complete_event": {"event": full("goat_rested"), "target": "self"}},
        # It gets out of the way until it can ram again, which also gives it room for a run-up
        "minecraft:behavior.avoid_mob_type": {"priority": 2, "entity_types": [
            {"filters": {"all_of": FIGHTERS}, "max_dist": 5, "max_flee": 8, "walk_speed_multiplier": 1.3, "sprint_speed_multiplier": 1.3}]},
    }
    for name, distance, speed in (("b", 5, 1.6), ("c", 8, 1.6)):
        groups[full(f"trial_{name}")] = {"minecraft:behavior.avoid_mob_type": {"priority": 2, "entity_types": [
            {"filters": {"all_of": FIGHTERS}, "max_dist": distance, "max_flee": 8, "walk_speed_multiplier": speed, "sprint_speed_multiplier": speed}]}}
    groups[full("goat_stays")] = {
        "minecraft:movement": {"value": 0},
        # A blow doesn't push it away either
        "minecraft:knockback_resistance": {"value": 1},
        "minecraft:behavior.nearest_attackable_target": {"priority": 3, "entity_types": [{"filters": is_family("quality_of_life_nobody")}]},
        "minecraft:interact": {"interactions": [*milk, telling("goat_told_to_follow", "action.interact.quality_of_life.goat_follow")]},
    }


def add_events(events):
    def is_self(test, value):
        return {"test": test, "subject": "self", "value": value}

    def change(add=(), remove=(), state=None, **more):
        """Removes groups first, so that what is added counts more than what was there."""
        steps = [{"remove": {"component_groups": [full(name) if name.startswith("goat_") else name for name in remove]}}] if remove else []
        last = {"add": {"component_groups": [full(name) for name in add]}} if add else {}
        if state:
            last["set_property"] = {STATE: state}
        steps.append({**last, **more})
        return steps

    tamed = is_self("is_tamed", True)
    # What the wild ones ram with, and their longer pause
    wild = ["ram_default", "ram_screamer", "interact_default", "interact_screamer", "attack_cooldown"]
    all_states = ["goat_follows", "goat_rams", "goat_runs", "goat_rests", "goat_stays"]
    events[full("goat_tamed")] = {"sequence": [
        *change(["goat_tame"], wild),
        {"filters": is_self("is_baby", True), "add": {"component_groups": [full("goat_tame_baby")]}},
        {"filters": is_self("is_baby", False), "add": {"component_groups": [full("goat_tame_adult")]}},
        {"trigger": full("goat_follows")},
    ]}
    events[full("goat_follows")] = {"sequence": change(["goat_follows", "goat_rams"], all_states, "follows")}
    events[full("goat_stays")] = {"sequence": [{"filters": does("runs"), "trigger": full("goat_stops_running")}, *change(["goat_stays"], all_states, "stays")]}
    # Only after these there is something to read
    for name in "bc":
        events[full(f"trial_{name}")] = {"add": {"component_groups": [full(f"trial_{name}")]}}
        events[full(f"trial_{name}_off")] = {"remove": {"component_groups": [full(f"trial_{name}")]}}
    events[full("goat_told_to_follow")] = {"trigger": full("goat_follows")}
    events[full("goat_told_to_stay")] = {"trigger": full("goat_stays")}
    events[full("goat_lowers_head")] = {"sequence": change(["goat_runs"], [], "runs")}
    events[full("goat_raises_head")] = {"sequence": change([], ["goat_runs"], "follows")}
    events[full("goat_gives_up")] = {"sequence": [{"filters": does("runs"), "trigger": full("goat_raises_head")}, {"reset_target": {}}]}
    # Only the script listens to this one. The one above would let it follow again
    events[full("goat_stops_running")] = {}
    events[full("goat_rammed")] = {"sequence": [{**step, "filters": does("follows", "runs")} for step in change(["goat_rests"], ["goat_rams", "goat_runs"], "rests")]}
    events[full("goat_rested")] = {"sequence": [{**step, "filters": does("rests")} for step in change(["goat_rams"], ["goat_rests"], "follows")]}

    # Kids of two goats of the same owner. The game tells whether a kid screams after it was born, and would give it back what the wild ones have
    events["minecraft:entity_born"] = {"sequence": [events["minecraft:entity_born"], {"filters": tamed, "trigger": full("goat_tamed")}]}
    for name in ("minecraft:born_default", "minecraft:born_screamer"):
        events[name] = {"sequence": [events[name], {"filters": tamed, "trigger": full("goat_tamed")}]}
    # Who grows up gets the strength of the wild ones first
    grown = {"remove": {"component_groups": [full("goat_tame_baby"), full("goat_tame_adult")]}}, {"add": {"component_groups": [full("goat_tame_adult")]}}
    events["minecraft:ageable_grow_up"] = {"sequence": [events["minecraft:ageable_grow_up"], *({"filters": tamed, **step} for step in grown)]}


def add_animations(pack):
    """The head goes down as in the ram of the normal game, but faster, and up again with a blow. Young ones have another model with a lower neck."""
    def head(*turns):
        frames = {f"{time}": [f"query.is_baby ? {turn * 0.6:g} : {turn}", 0, 0] for time, turn in turns}
        low = [(time, max(turn, 0)) for time, turn in turns]
        places = {f"{time}": [0, f"query.is_baby ? {-turn / 15:g} : {-turn / 7.5:g}", f"query.is_baby ? {-turn / 30:g} : {-turn / 20:g}"] for time, turn in low}
        return {"bones": {"head": {"rotation": frames, "position": places}}}

    pack.resource("animations/goats.animation.json", {"format_version": "1.10.0", "animations": {
        "animation.quality_of_life.goat.lower_head": {"loop": "hold_on_last_frame", "animation_length": 0.3, **head((0.0, 0), (0.3, 45))},
        "animation.quality_of_life.goat.raise_head": {"animation_length": 0.5, **head((0.0, 45), (0.1, -15), (0.25, -10), (0.5, 0))},
    }})
