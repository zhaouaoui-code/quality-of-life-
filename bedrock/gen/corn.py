"""Corn, butter and popcorn: the plant on farmland, the stalks that mazes are made of, and everything to eat."""
from pathlib import Path

from .lib import full
from .obsidian import BUNDLES

# Until the Java mod next door has the pictures and the names
ART = Path(__file__).with_name("corn_art")
NAMES = {"corn": "Corn", "corn_kernels": "Corn Kernels", "butter": "Butter", "unpopped_popcorn_bag": "Unpopped Popcorn Bag", "popcorn_bag": "Popcorn Bag",
         "unpopped_buttered_popcorn_bag": "Unpopped Buttered Popcorn Bag", "buttered_popcorn_bag": "Buttered Popcorn Bag", "corn_crop": "Corn", "corn_stalks": "Corn Stalks"}

# As in Java: how much food there is in it, and how long that lasts
FOOD = {"corn": (2, 0.6), "butter": (1, 0.6), "popcorn_bag": (4, 0.3), "buttered_popcorn_bag": (6, 0.6)}
BAGS = ["unpopped_popcorn_bag", "popcorn_bag", "unpopped_buttered_popcorn_bag", "buttered_popcorn_bag"]
# What stalks grow on, besides each other
SOIL = ["grass_block", "dirt", "coarse_dirt", "podzol", "dirt_with_roots", "mycelium", "mud", "muddy_mangrove_roots", "moss_block", "pale_moss_block", "farmland"]
# The steps in which the plant grows, and from which one on it is two blocks high. As in scripts/corn/plant.js
STEPS, TALL = 6, 3
# How high the plant is at each step, in pixels: its lower half, and its upper one
HEIGHTS = [3, 6, 11, 16, 16, 16], {3: 5, 4: 15, 5: 15}
# How high stalks can stand on each other
HIGHEST = 3
# One looks through the holes between the leaves of all of them
LEAVES = {"render_method": "alpha_test_single_sided", "ambient_occlusion": 0.0, "face_dimming": False}
# What is no solid block to the game: a chest below it opens, and fences don't reach out to it
NOT_SOLID = {"chest_obstruction": {"obstruction_rule": "never"}, "connection_rule": {"accepts_connections_from": "none"}, "light_dampening": 0}


def build(pack):
    things(pack)
    plant(pack)
    stalks(pack)
    recipes(pack)


def image(pack, kind, name):
    return pack.texture(ART / f"{name}.png", f"textures/quality_of_life/{kind}/{name}")


def thing(pack, name, components, **more):
    pack.item(name, components, name=NAMES[name], icon=pack.icon(name, image(pack, "item", name)), **more)


def things(pack):
    crops, food = {"category": "nature", "group": "minecraft:itemGroup.name.crop"}, {"category": "equipment", "group": "minecraft:itemGroup.name.miscFood"}

    def eaten(name, **more):
        nutrition, saturation = FOOD[name]
        return {"food": {"nutrition": nutrition, "saturation_modifier": saturation, **more}, "use_modifiers": {"use_duration": 1.6, "movement_modifier": 0.35}, "use_animation": "eat"}

    thing(pack, "corn", {**eaten("corn"), "compostable": {"composting_chance": 65}}, **crops)
    thing(pack, "corn_kernels", {"block_placer": {"block": full("corn_crop"), "use_on": ["minecraft:farmland"]}, "compostable": {"composting_chance": 30}}, category="nature", group="minecraft:itemGroup.name.seed")
    thing(pack, "butter", eaten("butter"), **food)
    for bag in BAGS:
        # Whoever takes one out of a bundle in the crafting grid seems to have made it of that bundle, see scripts/obsidian/bundles.js. So it doesn't fit into one
        never = {"storage_weight_modifier": {"weight_in_storage_item": 0}} if bag == "unpopped_popcorn_bag" else {}
        thing(pack, bag, {"max_stack_size": 16, **never, **(eaten(bag, using_converts_to="minecraft:bundle") if bag in FOOD else {})}, **food)


# the plant

def planes(pack, name, a, b, down=0):
    """Two pictures side by side each way, as with wheat. From far enough away to see both sides, each is only drawn once."""
    cubes = []
    for at in (a, b):
        cubes.append({"origin": [-8, -down, at - 8], "size": [16, 16, 0], "uv": {side: {"uv": [0, 0], "uv_size": [16, 16]} for side in ("north", "south")}})
        cubes.append({"origin": [at - 8, -down, -8], "size": [0, 16, 16], "uv": {side: {"uv": [0, 0], "uv_size": [16, 16]} for side in ("west", "east")}})
    pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", [{"name": "block", "pivot": [0, 0, 0], "cubes": cubes}], (16, 16))
    return f"geometry.quality_of_life.{name}"


def block_texture(pack, name):
    pack.terrain[full(name)] = {"textures": image(pack, "block", name)}
    return full(name)


def picture(pack, name):
    return {"material_instances": {"*": {"texture": block_texture(pack, name), **LEAVES}}}


def plant(pack):
    """Both halves are the same block. Farmland is a little lower than other ground, so the plant is too."""
    step, upper = f"q.block_state('{full('growth')}')", f"q.block_state('{full('upper')}')"
    below, above = HEIGHTS
    permutations = [(f"{step} == {n} && !{upper}", {**picture(pack, f"corn_crop_bottom_{min(n, TALL)}"), "selection_box": {"origin": [-8, 0, -8], "size": [16, high, 16]}}) for n, high in enumerate(below)]
    permutations += [(f"{step} == {n} && {upper}", {**picture(pack, f"corn_crop_top_{n}"), "selection_box": {"origin": [-8, 0, -8], "size": [16, high, 16]}}) for n, high in above.items()]
    permutations.append((upper, {
        "placement_filter": {"conditions": [{"allowed_faces": ["up"], "block_filter": [{"name": full("corn_crop"), "states": {full("upper"): False, full("growth"): n}} for n in range(TALL, STEPS)]}]},
        "loot": nothing(pack),
    }))
    permutations.append((f"{step} == {STEPS - 1} && !{upper}", {"loot": "loot_tables/quality_of_life/blocks/corn_crop.json"}))
    pack.behavior("loot_tables/quality_of_life/blocks/corn_crop.json", {"pools": [
        {"rolls": 1, "entries": [{"type": "item", "name": full("corn"), "weight": weight, "functions": [{"function": "set_count", "count": count}]} for count, weight in ((1, 2), (2, 1))]}]})
    pack.behavior("loot_tables/quality_of_life/blocks/corn_crop_unripe.json", {"pools": [{"rolls": 1, "entries": [{"type": "item", "name": full("corn_kernels")}]}]})
    pack.block("corn_crop", {
        "geometry": planes(pack, "corn_crop", 4, 12, down=1), **picture(pack, "corn_crop_bottom_0"), **NOT_SOLID,
        "collision_box": False,
        "destructible_by_mining": {"base_time_to_destroy": 0},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "precipitation_interactions": {"precipitation_behavior": "none"},
        "movable": {"movement_type": "popped"},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "popped"}]},
        "placement_filter": {"conditions": [{"allowed_faces": ["up"], "block_filter": ["minecraft:farmland"]}]},
        "map_color": "#007c00",
        "tags": ["minecraft:crop"],
        "loot": "loot_tables/quality_of_life/blocks/corn_crop_unripe.json",
        "neighbor_change": {},
        full("corn_crop"): {},
    }, states={"growth": {"values": {"min": 0, "max": STEPS - 1}}, "upper": [False, True]}, permutations=permutations, name=NAMES["corn_crop"], sound="grass", hidden="everywhere")


def nothing(pack):
    path = "loot_tables/quality_of_life/blocks/corn_nothing.json"
    if str(pack.bp / path) not in pack.written:
        pack.behavior(path, {"pools": []})
    return path


# the stalks

def stalks(pack):
    """Which part of the corn a piece shows: that is worked out by scripts/corn/stalks.js from what is above and below it."""
    height, covered, ears = (f"q.block_state('{full(name)}')" for name in ("height", "covered", "ears"))
    shears = [{"condition": "match_tool", "minecraft:match_tool_filter_any": ["minecraft:is_shears"]}]
    piece = {"rolls": 1, "conditions": shears, "entries": [{"type": "item", "name": full("corn_stalks")}]}
    # The game can't ask for everything but shears
    ear = {"rolls": 1, "entries": [{"type": "item", "name": full("corn"), "functions": [{"function": "set_count", "count": 1}, {"function": "set_count", "count": 0, "conditions": shears}]}]}
    pack.behavior("loot_tables/quality_of_life/blocks/corn_stalks.json", {"pools": [piece]})
    pack.behavior("loot_tables/quality_of_life/blocks/corn_stalks_with_ears.json", {"pools": [piece, ear]})
    pack.block("corn_stalks", {
        "geometry": planes(pack, "corn_stalks", 3.5, 12.5), **picture(pack, "corn_stalks_top"), **NOT_SOLID,
        "light_dampening": 1,
        "destructible_by_mining": {"base_time_to_destroy": 0},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "flammable": {"catch_chance_modifier": 30, "destroy_chance_modifier": 60, "lava_flammable": "always"},
        "movable": {"movement_type": "popped"},
        "placement_filter": {"conditions": [{"allowed_faces": ["up"], "block_filter": [
            *(f"minecraft:{name}" for name in SOIL), *({"name": full("corn_stalks"), "states": {full("height"): n}} for n in range(1, HIGHEST))]}]},
        "precipitation_interactions": {"precipitation_behavior": "obstruct_rain"},
        "map_color": "#007c00",
        "tags": ["minecraft:is_hoe_item_destructible", "minecraft:is_shears_item_destructible"],
        "loot": "loot_tables/quality_of_life/blocks/corn_stalks.json",
        "neighbor_change": {"neighbor_directions": ["up", "down"]},
        full("corn_stalks"): {},
    }, states={"height": {"values": {"min": 1, "max": HIGHEST}}, "covered": [False, True], "ears": [False, True]}, permutations=[
        (f"{covered} && {height} == 1", picture(pack, "corn_stalks_bottom")),
        (f"{covered} && {height} > 1", picture(pack, "corn_stalks_middle")),
        (f"{covered} && {height} > 1 && {ears}", picture(pack, "corn_stalks_ears")),
        (ears, {"loot": "loot_tables/quality_of_life/blocks/corn_stalks_with_ears.json"}),
    ], name=NAMES["corn_stalks"], sound="grass", hidden=True)
    pack.item("corn_stalks", {"block_placer": {"block": full("corn_stalks"), "replace_block_item": True}, "compostable": {"composting_chance": 30}}, category="nature", group="minecraft:itemGroup.name.grass",
              name=NAMES["corn_stalks"], icon=pack.icon("corn_stalks", image(pack, "block", "corn_stalks_ears")))


# the recipes

def recipes(pack):
    pack.shapeless("corn_kernels", [full("corn")], "corn_kernels", 12)
    for bundle in BUNDLES:
        pack.shaped("unpopped_popcorn_bag" if bundle == "bundle" else f"unpopped_popcorn_bag_from_{bundle}", ["KKK", "KBK", "KKK"], {"K": full("corn_kernels"), "B": bundle}, "unpopped_popcorn_bag",
                    unlock=[{"item": full("corn_kernels")}] if bundle == "bundle" else [{"item": f"minecraft:{bundle}"}])
    pack.behavior("recipes/butter.json", {"format_version": "1.20.10", "minecraft:recipe_shapeless": {
        "description": {"identifier": full("butter")}, "tags": ["crafting_table"], "ingredients": [{"item": "minecraft:milk_bucket"}], "unlock": [{"item": "minecraft:milk_bucket"}],
        "result": [{"item": full("butter"), "count": 4}, {"item": "minecraft:bucket"}]}})
    for bag in ("popcorn_bag", "unpopped_popcorn_bag"):
        pack.shapeless(bag.replace("popcorn", "buttered_popcorn") + ("" if bag.startswith("unpopped") else "_from_popcorn_bag"), [full(bag), full("butter")], bag.replace("popcorn", "buttered_popcorn"))
    for bag in ("popcorn_bag", "buttered_popcorn_bag"):
        pack.behavior(f"recipes/{bag}.json", {"format_version": "1.20.10", "minecraft:recipe_furnace": {
            "description": {"identifier": full(bag)}, "tags": ["furnace", "smoker", "campfire", "soul_campfire"],
            "input": full(f"unpopped_{bag}"), "output": full(bag), "unlock": [{"item": full(f"unpopped_{bag}")}]}})
