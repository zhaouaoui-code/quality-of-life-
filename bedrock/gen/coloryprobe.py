"""For one look: which ways of marking new land work."""
from .lib import NS, full
from .structures import Structure


def build(pack):
    overworld = [{"test": "has_biome_tag", "value": "overworld"}]
    for name, block, wide, height, more in (
            ("a", "gold_block", 1, -64, {}), ("b", "diamond_block", 1, -60, {}), ("c", "emerald_block", 64, -60, {}), ("d", "lapis_block", 64, -50, {}),
            ("e", "netherite_block", 64, -40, {"biome_filters": None}), ("f", "iron_block", 32, -45, {}), ("g", "redstone_block", 48, -44, {}), ("h", "coal_block", 1, -62, {}), ("i", "quartz_block", 1, -63, {}),
            ("j", "sponge", 64, -24, {"heightmap_projection": "ocean_floor"}), ("k", "sea_lantern", 1, -20, {"heightmap_projection": "ocean_floor"})):
        seeds = Structure([wide, 1, wide])
        for x in range(min(8, wide - 1), wide, 16):
            for z in range(min(8, wide - 1), wide, 16):
                seeds.put(x, 0, z, block)
        name = full(f"probe_{name}")
        file = name.split(":")[1]
        pack.behavior(f"structures/{NS}/{file}.mcstructure", seeds.file())
        pack.behavior(f"worldgen/template_pools/{file}.json", {"format_version": "1.21.20", "minecraft:template_pool": {"description": {"identifier": name}, "elements": [
            {"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": f"{NS}/{file}", "projection": "rigid"}}]}})
        jigsaw = {"description": {"identifier": name}, "biome_filters": overworld, "step": "underground_structures", "start_pool": name, "max_depth": 1,
                  "start_height": {"type": "constant", "value": {"absolute": height}}, "dimension_padding": 0, "liquid_settings": "ignore_waterlogging", "terrain_adaptation": "none", **more}
        pack.behavior(f"worldgen/structures/{file}.json", {"format_version": "1.21.20", "minecraft:jigsaw": {k: v for k, v in jigsaw.items() if v is not None}})
        pack.behavior(f"worldgen/structure_sets/{file}.json", {"format_version": "1.21.20", "minecraft:structure_set": {"description": {"identifier": name},
                      "placement": {"type": "minecraft:random_spread", "salt": 58204417, "spacing": 27, "separation": 12, "spread_type": "linear"}, "structures": [{"structure": name, "weight": 1}]}})
