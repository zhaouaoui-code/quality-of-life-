"""Ferrite, iron ferrite and thermite, and the caves below cherry groves that are made of them."""
from .lib import full
from .structures import Byte, Structure

SEED, MARK = full("ferrite_cave_seed"), full("new_land")
# The same numbers as in scripts/ferrite/places.js
PLACEMENT = {"salt": 73190462, "spacing": 21, "separation": 10}
# How far below the grass the seed lies
DEPTH = 24
# The marks lie in a field of so many squares each way, each with a side of TILE blocks
TILE, TILES_AWAY, APART = 49, 1, 8
BOTTOM_OF_WORLD = -64
JIGSAWS = {"north": (2, 0), "south": (3, 0), "west": (4, 0), "east": (5, 0)}


def blocks(pack):
    def look(name, **more):
        return {"geometry": "minecraft:geometry.full_block", "material_instances": {"*": {"texture": pack.block_texture(name), **more}}, "light_dampening": 15}

    stone = {"tags": ["minecraft:is_pickaxe_item_destructible", "stone"], "redstone_conductivity": {"redstone_conductor": True}}
    pack.block("ferrite", {
        **look("ferrite", isotropic=True), **stone, "destructible_by_mining": {"base_time_to_destroy": 1.5}, "destructible_by_explosion": {"explosion_resistance": 30}, "map_color": "#3b3f48",
    }, category="nature", group="minecraft:itemGroup.name.stone", sound="tuff", name="Ferrite")
    pack.block("iron_ferrite", {
        **look("iron_ferrite"), **stone, "destructible_by_mining": {"base_time_to_destroy": 3}, "destructible_by_explosion": {"explosion_resistance": 15}, "map_color": "#3b3f48",
    }, category="nature", group="minecraft:itemGroup.name.ore", sound="tuff", name="Iron Ferrite")
    pack.block("thermite", {
        **look("thermite"), **stone, "destructible_by_mining": {"base_time_to_destroy": 1.5}, "destructible_by_explosion": {"explosion_resistance": 30}, "map_color": "#6b3326",
    }, category="nature", group="minecraft:itemGroup.name.stone", sound="tuff", name="Thermite")


def jigsaw(name):
    return {"id": "JigsawBlock", "isMovable": Byte(1), "name": name, "target": name, "target_pool": full("ferrite_cave_land"), "final_state": "minecraft:bedrock", "joint": "rollable", "selection_priority": 0, "placement_priority": 0}


def land():
    """A layer of the lowest bedrock with a mark in every part of every chunk. The marks are only in chunks that are new, so scripts can tell where the land has never been touched."""
    made = Structure([TILE, 1, TILE])
    middle = TILE // 2
    for x in range(0, TILE, APART):
        for z in range(0, TILE, APART):
            made.put(x, 0, z, MARK)
    for side, (x, z) in {"north": (middle, 0), "south": (middle, TILE - 1), "west": (0, middle), "east": (TILE - 1, middle)}.items():
        facing, rotation = JIGSAWS[side]
        made.put(x, 0, z, "jigsaw", {"facing_direction": facing, "rotation": rotation}, jigsaw(full("ferrite_cave_land")))
    return made.file()


def caves(pack):
    for name, like in ((SEED, "stone"), (MARK, "bedrock")):
        pack.block(name, {
            "geometry": "minecraft:geometry.full_block", "material_instances": {"*": {"texture": like, "isotropic": True}}, "light_dampening": 15,
            "destructible_by_mining": False, "destructible_by_explosion": False, "movable": {"movement_type": "immovable"}, "map_color": "#707070",
        }, hidden="everywhere", sound="stone", name="Stone" if like == "stone" else "Bedrock")
    seed = Structure([1, 1, 1])
    seed.put(0, 0, 0, SEED)
    for file, content in (("ferrite_cave", seed.file()), ("ferrite_cave_land", land())):
        name = full(file)
        pack.behavior(f"structures/quality_of_life/{file}.mcstructure", content)
        pack.behavior(f"worldgen/template_pools/{file}.json", {
            "format_version": "1.21.20",
            "minecraft:template_pool": {"description": {"identifier": name}, "elements": [
                {"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": f"quality_of_life/{file}", "projection": "rigid"}}]},
        })
        is_seed = file == "ferrite_cave"
        pack.behavior(f"worldgen/structures/{file}.json", {
            "format_version": "1.21.20",
            "minecraft:jigsaw": {
                "description": {"identifier": name},
                "biome_filters": [{"test": "has_biome_tag", "value": "cherry_grove"}],
                "step": "underground_structures",
                "start_pool": name,
                "max_depth": 1 if is_seed else 2 * TILES_AWAY + 1,
                **({"heightmap_projection": "ocean_floor"} if is_seed else {"max_distance_from_center": TILE * TILES_AWAY + TILE // 2 + 2}),
                "start_height": {"type": "constant", "value": {"absolute": -DEPTH if is_seed else BOTTOM_OF_WORLD}},
                "dimension_padding": 0,
                "liquid_settings": "ignore_waterlogging",
                "terrain_adaptation": "none",
            },
        })
        pack.behavior(f"worldgen/structure_sets/{file}.json", {
            "format_version": "1.21.20",
            "minecraft:structure_set": {
                "description": {"identifier": name},
                "placement": {"type": "minecraft:random_spread", **PLACEMENT, "spread_type": "linear"},
                "structures": [{"structure": name, "weight": 1}],
            },
        })


def build(pack):
    blocks(pack)
    caves(pack)
    # Small tries
    for name, kind, content in (("try_lump", "minecraft:ore_feature", {"count": 400, "replace_rules": [{"places_block": full("ferrite"), "may_replace": ["minecraft:stone", "minecraft:deepslate", "minecraft:granite", "minecraft:diorite", "minecraft:andesite", "minecraft:dirt"]}]}),
                                ("try_carver", "minecraft:cave_carver_feature", {"fill_with": "minecraft:glass", "width_modifier": 3})):
        pack.behavior(f"features/{name}.json", {"format_version": "1.13.0", kind: {"description": {"identifier": full(name)}, **content}})
