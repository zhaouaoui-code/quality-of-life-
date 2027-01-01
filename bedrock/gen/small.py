"""Hoglins that are afraid of a warped fungus in somebody's hand.

Only the behaviour of an entity can make it walk away from something, scripts can't. So this is the hoglin of the normal game with one more fear.
small_hoglin.json is its file from Mojang's bedrock-samples, as it is.
"""
import json
from pathlib import Path


def build(pack):
    hoglin = json.loads(Path(__file__).with_name("small_hoglin.json").read_text())
    components = hoglin["minecraft:entity"]["components"]
    # as far and as fast as from a warped fungus that grows somewhere
    fungus = components["minecraft:behavior.avoid_block"]
    avoid = components["minecraft:behavior.avoid_mob_type"]
    # Without this one, which is for all of them, they come back as close as three blocks.
    avoid["max_dist"] = fungus["search_range"]
    avoid["entity_types"].append({
        "filters": {"all_of": [
            {"test": "is_family", "subject": "other", "value": "player"},
            {"test": "has_equipment", "subject": "other", "domain": "hand", "value": "warped_fungus"},
        ]},
        "max_dist": fungus["search_range"], "walk_speed_multiplier": fungus["walk_speed_modifier"], "sprint_speed_multiplier": fungus["sprint_speed_modifier"],
    })
    pack.behavior("entities/hoglin.json", hoglin)
