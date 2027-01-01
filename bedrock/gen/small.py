"""Hoglins that are afraid of a warped fungus in somebody's hand.

Only the behaviour of an entity can make it walk away from something, scripts can't. So this is the hoglin of the normal game with one more fear.
small_hoglin.json is its file from Mojang's bedrock-samples, as it is.
"""
import copy
import json
import sys
from pathlib import Path


def build(pack):
    hoglin = json.loads(Path(__file__).with_name("small_hoglin.json").read_text())
    components = hoglin["minecraft:entity"]["components"]
    # as far and as fast as from a warped fungus that grows somewhere
    fungus = components["minecraft:behavior.avoid_block"]
    components["minecraft:behavior.avoid_mob_type"]["entity_types"].append({
        "filters": {"all_of": [
            {"test": "is_family", "subject": "other", "value": "player"},
            {"test": "has_equipment", "subject": "other", "domain": "hand", "value": "warped_fungus"},
        ]},
        "max_dist": fungus["search_range"], "walk_speed_multiplier": fungus["walk_speed_modifier"], "sprint_speed_multiplier": fungus["sprint_speed_modifier"],
    })
    pack.behavior("entities/hoglin.json", hoglin)
    if "--tests" in sys.argv:
        trying(pack, hoglin)


def trying(pack, hoglin):
    """For one run only: which numbers make hoglins run away at once?"""
    far = {"B": {"avoid_target_y": 3}, "C": {"avoid_target_y": 1}, "D": {"avoid_target_y": 3, "avoid_target_xz": 8}, "E": {"ignore_visibility": True},
           "G": {"avoid_target_y": 3, "ignore_visibility": True, "max_flee": 12}, "I": {"max_dist": 8}}
    for name in "ABCDEFGIJK":
        one = copy.deepcopy(hoglin)
        one["minecraft:entity"]["description"]["identifier"] = f"quality_of_life:try_{name.lower()}"
        components = one["minecraft:entity"]["components"]
        avoid = components["minecraft:behavior.avoid_mob_type"]
        avoid.update(far.get(name, {}))
        if name == "F":
            del avoid["entity_types"][0]
        if name in "JK":
            holds = {"test": "has_equipment", "subject": "other", "domain": "hand", "operator": "!=", "value": "warped_fungus"}
            target = components["minecraft:behavior.nearest_attackable_target"]["entity_types"]
            for entry in target if isinstance(target, list) else [target]:
                entry["filters"] = {"all_of": [entry["filters"], holds]}
        if name == "K":
            avoid.update(far["B"])
        pack.behavior(f"entities/try_{name.lower()}.json", one)
