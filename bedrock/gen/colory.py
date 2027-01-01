"""The Colory: a small dome of mixed stone and ores in the wall of a big cave, with an ore jock and three gremlins inside."""
from .lib import NS, full
from .structures import Structure

SEED = full("colory_seed")
# The same numbers as in scripts/colory/places.js
PLACEMENT = {"salt": 58204417, "spacing": 27, "separation": 12}
# How many chunks wide the land is in which a dome can stand
CHUNKS = 4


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
            "start_height": {"type": "constant", "value": {"absolute": -64}},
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


def build(pack):
    land(pack)
