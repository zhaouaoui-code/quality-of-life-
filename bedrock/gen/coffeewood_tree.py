"""The coffee tree: a mini tree with one log to see and a round crown around the rest of the trunk. Its leaves, its sapling, and how it grows in new land."""
from itertools import combinations

import numpy as np
from PIL import Image

from . import coffeewood_models as models
from .lib import JAVA, block_model, full
from .lightning_looks import check_size
from .structures import VERSION, Byte, write_bedrock

# What it grows on, in the same order as in scripts/coffeewood/sapling.js
GROUND = ["grass_block", "dirt", "coarse_dirt", "podzol", "dirt_with_roots", "mycelium", "mud", "muddy_mangrove_roots", "moss_block", "pale_moss_block", "farmland"]
# What gives way to it
PLANTS = ["air", "short_grass", "fern", "leaf_litter"]
# Seen from far away, leaves have no holes any more. This shows there instead.
DARK_GREEN = (47, 76, 27)
# How far the twigs hang out at most, in degrees
STEEPEST = 28
SIDES = [(0, -1), (1, 0), (0, 1), (-1, 0)]
CORNERS = [(1, -1), (1, 1), (-1, 1), (-1, -1)]


def tree(pack):
    leaves(pack)
    sapling(pack)
    growing_wild(pack)


def filled(pack, name):
    """The texture with leaves behind its holes, which only shows where the game doesn't draw holes."""
    picture = np.array(Image.open(JAVA / f"textures/block/{name}.png").convert("RGBA"))
    picture[picture[..., 3] == 0] = (*DARK_GREEN, 0)
    pack.terrain[full(name)] = {"textures": pack.image(f"block/{name}", Image.fromarray(picture))}
    return full(name)


def leaves(pack):
    bones, textures = block_model("coffee_leaves")
    for cube in bones[0]["cubes"]:
        # A block can't be as wide here as it is in Java
        cube.update({"rotation": [max(-STEEPEST, min(angle, STEEPEST)) for angle in cube["rotation"]]} if "rotation" in cube else {})
    check_size(bones)
    # With its twigs it is wider than a slot, so it is shown a little smaller than other blocks
    pack.geometry("blocks/coffee_leaves", "quality_of_life.coffee_leaves", bones, (16, 16), item_display_transforms=models.display(scale=0.5, down=-0.5))
    culling(pack, bones)
    materials = {material: {"texture": filled(pack, source.split("/")[-1]), "render_method": "alpha_test_single_sided_to_opaque"} for material, source in textures.items() if material != "particle"}
    materials["twig"].update({"ambient_occlusion": 0.0, "face_dimming": False})
    shears = [{"condition": "match_tool", "minecraft:match_tool_filter_any": ["minecraft:is_shears"]}]

    def unless_shorn(count):
        # The game can't ask for everything but shears
        return [{"function": "set_count", "count": count}, {"function": "set_count", "count": 0, "conditions": shears}]

    def by_chance(name, chance, count):
        return {"rolls": 1, "conditions": [{"condition": "random_chance", "chance": chance}], "entries": [{"type": "item", "name": name, "functions": unless_shorn(count)}]}

    pack.behavior("loot_tables/quality_of_life/blocks/coffee_leaves.json", {"pools": [
        {"rolls": 1, "conditions": shears, "entries": [{"type": "item", "name": full("coffee_leaves")}]},
        {"rolls": 1, "entries": [{"type": "item", "name": full("coffee_berries"), "weight": 3 - count, "functions": unless_shorn(count)} for count in (1, 2)]},
        by_chance(full("coffee_sapling"), 0.2, 1),
        by_chance("minecraft:stick", 0.02, {"min": 1, "max": 2}),
    ]})
    loose = f"q.block_state('{full('loose')}')"
    pack.block("coffee_leaves", {
        "geometry": {"identifier": "geometry.quality_of_life.coffee_leaves", "culling": full("culling.coffee_leaves")},
        "material_instances": {"*": materials["side"], **materials},
        "destructible_by_mining": {"base_time_to_destroy": 0.2},
        "destructible_by_explosion": {"explosion_resistance": 1},
        "light_dampening": 1,
        "map_color": "#007c00",
        "flammable": {"catch_chance_modifier": 30, "destroy_chance_modifier": 60, "lava_flammable": "always"},
        "movable": {"movement_type": "popped"},
        "connection_rule": {"accepts_connections_from": "none"},
        "chest_obstruction": {"obstruction_rule": "never"},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": True}]},
        "tags": ["minecraft:is_hoe_item_destructible", "minecraft:is_shears_item_destructible", "not_feature_replaceable"],
        "loot": "loot_tables/quality_of_life/blocks/coffee_leaves.json",
        full("coffee_leaves"): {},
    }, states={"natural": [False, True], "loose": [False, True]}, sound="grass", hidden=True,
        # Nothing is asked of leaves before a log or a leaf beside them is gone
        permutations=[(loose, {"tick": {"interval_range": [60, 900], "looping": True}, full("loose_coffee_leaves"): {}})])
    pack.item("coffee_leaves", {
        "block_placer": {"block": full("coffee_leaves"), "replace_block_item": True, "aligned_placement": True},
        "compostable": {"composting_chance": 30},
        "tags": {"tags": ["minecraft:leaves"]},
    }, category="nature", group="minecraft:itemGroup.name.leaves", name=pack.java_name("block", "coffee_leaves"), icon=False)


def culling(pack, bones):
    """Between two blocks of coffee leaves nobody can see their sides and the twigs that hang out of them, and a tree has a lot of them."""
    [bone] = bones
    rules = []
    for index, cube in enumerate(bone["cubes"]):
        # The first side of a twig is the one that looks away from the leaves
        outside = next(iter(cube["uv"]))
        for side in cube["uv"]:
            rules.append({"direction": side if index == 0 else outside, "condition": "same_block", "cull_against_full_and_opaque": index == 0,
                          "geometry_part": {"bone": bone["name"], "cube": index, "face": side}})
    pack.resource("block_culling/coffee_leaves.json", {"format_version": "1.21.80", "minecraft:block_culling_rules": {"description": {"identifier": full("culling.coffee_leaves")}, "rules": rules}})


def sapling(pack):
    look = {"geometry": "minecraft:geometry.cross", "material_instances": {"*": {"texture": pack.block_texture("coffee_sapling"), "render_method": "alpha_test_single_sided", "ambient_occlusion": 0.0, "face_dimming": False}}}
    pack.block("coffee_sapling", {
        **look,
        "embedded_visual": look,
        "flower_pottable": {},
        "collision_box": False,
        "precipitation_interactions": {"precipitation_behavior": "obstruct_rain"},
        "connection_rule": {"accepts_connections_from": "none"},
        "selection_box": {"origin": [-5, 0, -5], "size": [10, 13, 10]},
        "destructible_by_mining": {"base_time_to_destroy": 0},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "light_dampening": 0,
        "map_color": "#007c00",
        "movable": {"movement_type": "popped"},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "popped"}]},
        "placement_filter": {"conditions": [{"allowed_faces": ["up"], "block_filter": [f"minecraft:{name}" for name in GROUND]}]},
        full("coffee_sapling"): {},
    }, states={"ready": [False, True]}, sound="grass", hidden=True)
    pack.item("coffee_sapling", {
        "block_placer": {"block": full("coffee_sapling"), "replace_block_item": True},
        "fuel": {"duration": 5},
        "compostable": {"composting_chance": 30},
    }, category="nature", group="minecraft:itemGroup.name.sapling", name=pack.java_name("block", "coffee_sapling"), icon=pack.icon("coffee_sapling", pack.texture("block/coffee_sapling")))


def shapes():
    """All crowns that a coffee tree can have, as (how big it is, how many logs, where the leaves are). The same as in Java and in scripts/coffeewood/shapes.js, without those that are only turned."""
    def ring(y, corners=()):
        return [(x, y, z) for x, z in (*SIDES, *corners)]

    drawn = []
    for size, logs, counts in (("small", 2, (0, 1, 2)), ("mid", 3, (0, 1, 2)), ("big", 3, (3, 4))):
        for corners in (some for count in counts for some in combinations(CORNERS, count)):
            crown = [*ring(1, corners), *(ring(2) if logs == 3 else []), (0, logs, 0)]
            # One more, so that it leans to one side
            more = [(x, logs, z) for x, z in SIDES] + ([(x, 2, z) for x, z in CORNERS] if logs == 3 else [])
            drawn += [(size, logs, [*crown, one]) for one in more]
    seen, different = set(), []
    for size, logs, crown in drawn:
        turns = [frozenset(crown)]
        for _ in range(3):
            turns.append(frozenset((-z, y, x) for x, y, z in turns[-1]))
        if seen.isdisjoint(turns):
            seen.add(turns[0])
            different.append((size, logs, crown))
    return different


def growing_wild(pack):
    """Mini trees in savannas and jungles. Like the ground under it, all the room for it is looked at before anything is put there."""
    palette = [
        {"name": full("coffee_log"), "states": {"minecraft:block_face": "up"}, "version": VERSION},
        {"name": full("coffee_leaves"), "states": {full("natural"): Byte(1), full("loose"): Byte(0)}, "version": VERSION},
    ]
    by_size = {}
    for size, logs, crown in shapes():
        high = logs + 1
        # Everything else stays as it is
        cells = [-1] * (9 * high)
        for x, y, z in crown:
            cells[((x + 1) * high + y) * 3 + z + 1] = 1
        for y in range(logs):
            cells[(high + y) * 3 + 1] = 0
        names = by_size.setdefault(size, [])
        name = f"coffee_tree_{size}_{len(names) + 1}"
        names.append(name)
        pack.behavior(f"structures/quality_of_life/{name}.mcstructure", write_bedrock({
            "format_version": 1, "size": [3, high, 3], "structure_world_origin": [0, 0, 0],
            "structure": {"block_indices": [cells, [-1] * len(cells)], "entities": [], "palette": {"default": {"block_palette": palette, "block_position_data": {}}}},
        }))
        pack.behavior(f"features/{name}.json", {"format_version": "1.26.20", "minecraft:structure_template_feature": {
            "description": {"identifier": full(name)},
            "structure_name": full(name),
            "facing_direction": "random",
            "rotate_around_center": True,
            "constraints": {"block_intersection": {"block_allowlist": [f"minecraft:{plant}" for plant in PLANTS]}},
        }})
    # Each size is as common as the others, as in Java
    worth = {size: 110 // len(names) for size, names in by_size.items()}
    pack.behavior("features/coffee_tree_shape.json", {"format_version": "1.13.0", "minecraft:weighted_random_feature": {
        "description": {"identifier": full("coffee_tree_shape")},
        "features": [[full(name), worth[size]] for size, names in by_size.items() for name in names],
    }})
    # A structure can't ask what it stands on. So some grass comes first, which the trunk takes the place of, and without it there is no tree.
    pack.behavior("features/coffee_tree_ground.json", {"format_version": "1.13.0", "minecraft:single_block_feature": {
        "description": {"identifier": full("coffee_tree_ground")},
        "places_block": "minecraft:short_grass",
        "enforce_placement_rules": True,
        "enforce_survivability_rules": True,
        "may_attach_to": {"bottom": [f"minecraft:{name}" for name in GROUND if name != "farmland"]},
        "may_replace": [f"minecraft:{plant}" for plant in PLANTS],
    }})
    pack.behavior("features/coffee_tree.json", {"format_version": "1.13.0", "minecraft:aggregate_feature": {
        "description": {"identifier": full("coffee_tree")},
        "features": [full("coffee_tree_ground"), full("coffee_tree_shape")],
        "early_out": "first_failure",
    }})

    def within(low, high):
        return {"distribution": "uniform", "extent": [low, high]}

    pack.behavior("features/coffee_tree_snapped.json", {"format_version": "1.16.0", "minecraft:snap_to_surface_feature": {
        "description": {"identifier": full("coffee_tree_snapped")},
        "feature_to_snap": full("coffee_tree"),
        "vertical_search_range": 6,
        "surface": "floor",
    }})
    pack.behavior("features/coffee_tree_group.json", {"format_version": "1.21.40", "minecraft:scatter_feature": {
        "description": {"identifier": full("coffee_tree_group")},
        "places_feature": full("coffee_tree_snapped"),
        "distribution": {"iterations": "math.random_integer(1, 2)", "x": within(-4, 4), "y": 0, "z": within(-4, 4)},
    }})
    # They come after trees and grass, so that they stand between them
    pack.behavior("feature_rules/coffee_trees.json", {"format_version": "1.13.0", "minecraft:feature_rules": {
        "description": {"identifier": full("coffee_trees"), "places_feature": full("coffee_tree_group")},
        "conditions": {"placement_pass": "after_surface_pass", "minecraft:biome_filter": [{"any_of": [
            {"test": "has_biome_tag", "operator": "==", "value": tag} for tag in ("savanna", "jungle")]}]},
        "distribution": {
            "iterations": "math.random_integer(1, 2)", "scatter_chance": {"numerator": 4, "denominator": 5},
            "x": within(0, 15), "y": "q.above_top_solid(v.worldx, v.worldz)", "z": within(0, 15),
        },
    }})
