"""The Colory: a small dome of mixed stone and ores in the wall of a big cave, with an ore jock and three gremlins inside."""
from .lib import NS, full
from .structures import Structure

SEED = full("colory_seed")
# The same numbers as in scripts/colory/places.js
PLACEMENT = {"salt": 58204417, "spacing": 17, "separation": 10}
# How many chunks wide the land is in which a dome can stand
CHUNKS = 6


def land(pack):
    """The game only marks some chunks of new land, with one hidden block in the bedrock of each. scripts/colory/growing.js looks for a big cave there and builds the dome."""
    pack.block(SEED, {
        "geometry": "minecraft:geometry.full_block", "material_instances": {"*": {"texture": "bedrock", "isotropic": True}}, "light_dampening": 15,
        "destructible_by_mining": False, "destructible_by_explosion": False, "movable": {"movement_type": "immovable"}, "map_color": "#575757",
    }, hidden="everywhere", sound="stone", name="Bedrock")
    wide = 16 * CHUNKS
    seeds = Structure([wide, 1, wide])
    for x in range(8, wide, 16):
        for z in range(8, wide, 16):
            seeds.put(x, 0, z, SEED)
    name = full("colory")
    pack.behavior(f"structures/{NS}/colory.mcstructure", seeds.file())
    pack.behavior("worldgen/template_pools/colory.json", {
        "format_version": "1.21.20",
        "minecraft:template_pool": {"description": {"identifier": name}, "elements": [
            {"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": f"{NS}/colory", "projection": "rigid"}}]},
    })
    pack.behavior("worldgen/structures/colory.json", {
        "format_version": "1.21.20",
        "minecraft:jigsaw": {
            "description": {"identifier": name},
            "biome_filters": [{"test": "has_biome_tag", "value": "overworld"}],
            "step": "underground_structures",
            "start_pool": name,
            "max_depth": 1,
            # It comes out one lower, in the lowest layer
            "start_height": {"type": "constant", "value": {"absolute": -63}},
            "dimension_padding": 0,
            "liquid_settings": "ignore_waterlogging",
            "terrain_adaptation": "none",
        },
    })
    pack.behavior("worldgen/structure_sets/colory.json", {
        "format_version": "1.21.20",
        "minecraft:structure_set": {
            "description": {"identifier": name},
            "placement": {"type": "minecraft:random_spread", **PLACEMENT, "spread_type": "linear"},
            "structures": [{"structure": name, "weight": 1}],
        },
    })


def roar(pack):
    """The ore jock straightens up, spreads its arms and roars, for about a second."""
    pack.sound("ore_jock.roar", [f"sounds/mob/ravager/roar{i}" for i in (1, 2, 3, 4)], category="hostile", pitch=.75, max_distance=40)
    arms = {side: {"rotation": {"0.0": [0, 0, 0], "0.25": [-35, 0, 25 * out], "0.4": [-20, 0, 55 * out], "0.55": [-24, 0, 50 * out], "0.7": [-20, 0, 56 * out], "0.85": [-22, 0, 52 * out], "1.1": [0, 0, 0]}}
            for side, out in (("left_arm", -1), ("right_arm", 1))}
    pack.resource("animations/ore_jock_roar.animation.json", {"format_version": "1.8.0", "animations": {
        f"animation.{NS}.ore_jock.roar": {"loop": False, "animation_length": 1.1, "bones": {
            **arms,
            "body": {"rotation": {"0.0": [0, 0, 0], "0.25": [-14, 0, 0], "0.4": [12, 0, 0], "0.55": [9, 0, 0], "0.7": [12, 0, 0], "0.85": [10, 0, 0], "1.1": [0, 0, 0]}},
        }},
    }})


def texts(pack):
    texts = f"commands.{NS}.colory"
    pack.name(f"{texts}.description", "Brings you to the nearest Colory")
    pack.name(f"{texts}.looking", "Looking for a Colory…")
    pack.name(f"{texts}.found", "The Colory is in front of you, at %s. You can see in the dark for 30 seconds")
    pack.name(f"{texts}.not_found", "There is no Colory within %s blocks")
    pack.name(f"{texts}.not_yet", "There is no Colory within %s blocks. Use the command again to look farther away")
    pack.name(f"{texts}.flat", "This world is flat. Without caves there are no Colories")
    pack.name(f"{texts}.blocked", "There is no safe place to stand in front of the Colory at %s")


def build(pack):
    land(pack)
    roar(pack)
    texts(pack)
