"""Coffee bushes, the pan that dries their berries and finds gold, and the coffee itself."""
from .armor import explained
from .lib import block_model, full

# What can be in a pan, strongest first, and for how many minutes coffee of it lets people sprint. In the same order as in scripts/coffee/roasts.js.
ROASTS = {"dark": 9, "mid": 6, "light": 3}
STAGES = [*ROASTS, "berry"]
NAMES = {"dark": "Dark Roast", "mid": "Mid Roast", "light": "Light Roast"}
PLACES = 9
# How far the places in a pan are apart, in pixels
APART = 3.7
GROUND = ["grass_block", "dirt", "coarse_dirt", "podzol", "dirt_with_roots", "mycelium", "mud", "muddy_mangrove_roots", "moss_block", "pale_moss_block", "farmland"]
GOLDEN = ["sand", "red_sand", "gravel"]


def build(pack):
    bush(pack)
    bushes(pack)
    berries_and_beans(pack)
    pan(pack)
    pan_item(pack)
    for block in GOLDEN:
        dust(pack, block)
    coffee(pack)


def minecraft(names):
    return [f"minecraft:{name}" for name in names]


# the bush

def bush(pack):
    bones, textures = block_model("coffee_bush")
    pack.geometry("blocks/coffee_bush", "quality_of_life.coffee_bush", bones, (16, 16))
    materials = {material: {"texture": pack.block_texture(source.split("/")[-1]), "render_method": "alpha_test_single_sided", "ambient_occlusion": 0.0, "face_dimming": False}
                 for material, source in textures.items() if material != "particle"}
    shears = [{"condition": "match_tool", "minecraft:match_tool_filter_any": ["minecraft:is_shears"]}]
    pack.behavior("loot_tables/quality_of_life/blocks/coffee_bush.json", {"pools": [
        {"rolls": 1, "conditions": shears, "entries": [{"type": "item", "name": full("coffee_bush")}]},
        # The game can't ask for everything but shears
        {"rolls": 1, "entries": [{"type": "item", "name": full("coffee_berries"), "functions": [
            {"function": "set_count", "count": {"min": 2, "max": 3}}, {"function": "set_count", "count": 0, "conditions": shears}]}]},
    ]})
    pack.block("coffee_bush", {
        "geometry": "geometry.quality_of_life.coffee_bush",
        "material_instances": {"*": materials["bush"], **materials},
        "collision_box": False,
        "selection_box": {"origin": [-7, 0, -7], "size": [14, 15, 14]},
        "destructible_by_mining": {"base_time_to_destroy": 0},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "light_dampening": 0,
        "map_color": "#007c00",
        "flammable": {"catch_chance_modifier": 60, "destroy_chance_modifier": 100},
        "movable": {"movement_type": "popped"},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "popped"}]},
        "placement_filter": {"conditions": [{"allowed_faces": ["up"], "block_filter": minecraft(GROUND)}]},
        "loot": "loot_tables/quality_of_life/blocks/coffee_bush.json",
    }, name="Coffee Bush", sound="sweet_berry_bush", hidden=True)
    pack.item("coffee_bush", {
        "block_placer": {"block": full("coffee_bush"), "replace_block_item": True},
        "compostable": {"composting_chance": 65},
    }, category="nature", group="minecraft:itemGroup.name.grass", name="Coffee Bush", icon=pack.icon("coffee_bush", pack.texture("block/coffee_bush")))


def bushes(pack):
    """Small groups of them in savannas and jungles, with more tries than bushes because many don't find a place. They come before trees and grass, because the ground can't be found below a tree."""
    def within(low, high):
        return {"distribution": "uniform", "extent": [low, high]}

    pack.behavior("features/coffee_bush.json", {"format_version": "1.13.0", "minecraft:single_block_feature": {
        "description": {"identifier": full("coffee_bush")},
        "places_block": full("coffee_bush"),
        "enforce_placement_rules": True,
        "enforce_survivability_rules": True,
        "may_replace": ["minecraft:air"],
    }})
    pack.behavior("features/coffee_bush_group.json", {"format_version": "1.21.40", "minecraft:scatter_feature": {
        "description": {"identifier": full("coffee_bush_group")},
        "places_feature": full("coffee_bush"),
        "project_input_to_floor": True,
        "distribution": {"iterations": "math.random_integer(5, 9)", "x": within(-3, 3), "y": 0, "z": within(-3, 3)},
    }})
    pack.behavior("feature_rules/coffee_bushes.json", {"format_version": "1.13.0", "minecraft:feature_rules": {
        "description": {"identifier": full("coffee_bushes"), "places_feature": full("coffee_bush_group")},
        "conditions": {"placement_pass": "before_surface_pass", "minecraft:biome_filter": [{"any_of": [
            {"test": "has_biome_tag", "operator": "==", "value": tag} for tag in ("savanna", "jungle")]}]},
        "distribution": {
            "iterations": 1, "scatter_chance": {"numerator": 1, "denominator": 2},
            "x": within(0, 15), "y": "q.heightmap(v.worldx, v.worldz)", "z": within(0, 15),
        },
    }})


def berries_and_beans(pack):
    for name, title in (("coffee_berries", "Coffee Berries"), *((f"{roast}_roast_beans", f"{NAMES[roast]} Coffee Beans") for roast in reversed(ROASTS))):
        pack.item(name, {"compostable": {"composting_chance": 30}}, category="nature", group="minecraft:itemGroup.name.crop", name=title)


# the pan

def fillings():
    """Everything that can be in a pan, as how many there are of each stage. They lie in it in this order, so the strongest come first."""
    return [(dark, mid, light, berries) for dark in range(PLACES + 1) for mid in range(PLACES + 1 - dark)
            for light in range(PLACES + 1 - dark - mid) for berries in range(PLACES + 1 - dark - mid - light)]


def shown(filling=(0, 0, 0, 0)):
    """The model of a pan. It has a bean of every stage in every place, and shows no more than one of them."""
    beans = [stage for stage, count in zip(STAGES, filling) for _ in range(count)]
    return {"identifier": "geometry.quality_of_life.pan",
            "bone_visibility": {f"{stage}_{place}": False for place in range(PLACES) for stage in STAGES if beans[place:place + 1] != [stage]}}


def pan(pack):
    bones, textures = block_model("pan")
    for stage in STAGES:
        [bean], more = block_model(f"pan_{stage}")
        textures.update(more)
        for place in range(PLACES):
            x, z = ((i - 1) * APART for i in (place % 3, place // 3))
            cubes = [{**cube, "origin": [round(cube["origin"][0] + x, 4), cube["origin"][1], round(cube["origin"][2] + z, 4)]} for cube in bean["cubes"]]
            bones.append({"name": f"{stage}_{place}", "pivot": [0, 0, 0], "cubes": cubes})
    hand = {"rotation": [75, 45, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]}
    pack.geometry("blocks/pan", "quality_of_life.pan", bones, (16, 16), item_display_transforms={
        # As in Java
        "gui": {"rotation": [45, 225, 0], "translation": [0, 2.5, 0], "scale": [0.68, 0.68, 0.68]},
        "ground": {"translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
        "fixed": {"rotation": [-90, 0, 0], "translation": [0, 0, -6], "scale": [0.9, 0.9, 0.9]},
        "thirdperson_righthand": hand, "thirdperson_lefthand": hand,
        "firstperson_righthand": {"rotation": [10, 45, 0], "translation": [0, 3.5, 0], "scale": [0.5, 0.5, 0.5]},
        "firstperson_lefthand": {"rotation": [10, 225, 0], "translation": [0, 3.5, 0], "scale": [0.5, 0.5, 0.5]},
    })
    materials = {material: {"texture": pack.block_texture(source.split("/")[-1]), "render_method": "alpha_test_single_sided"}
                 for material, source in textures.items() if material != "particle"}
    # No state can have as many values as there are fillings, so three of them together say which one it is
    states = {f"filling_{digit}": {"values": {"min": 0, "max": 8}} for digit in "abc"}
    which = " + ".join(f"q.block_state('{full(name)}') * {worth}" for name, worth in zip(states, (81, 9, 1)))
    pack.block("pan", {
        "geometry": shown(),
        "material_instances": {"*": materials["sticks"], **materials},
        "collision_box": [{"min": [0.5, 0, 0.5], "max": [15.5, 4, 15.5]}],
        "selection_box": {"origin": [-7.5, 0, -7.5], "size": [15, 4, 15]},
        "destructible_by_mining": {"base_time_to_destroy": 0.5},
        "destructible_by_explosion": {"explosion_resistance": 0.5},
        "light_dampening": 0,
        "map_color": "#8f7748",
        # What is in it would be lost
        "movable": {"movement_type": "immovable"},
        "block_entity": {"dynamic_properties": True},
        "tags": ["minecraft:is_axe_item_destructible"],
        full("pan"): {},
    }, states=states, permutations=[(f"{which} == {number}", {"geometry": shown(filling)}) for number, filling in enumerate(fillings()) if number],
        name="Pan", sound="wood", hidden=True)
    for name, text in {
        "days": "Needs %s more days of sun for a light roast", "day": "Needs 1 more day of sun for a light roast", "soon": "Needs less than a day of sun for a light roast",
        "no_sky": "It needs open sky above it", "no_sun": "There is no sun here",
    }.items():
        pack.name(f"block.quality_of_life.pan.{name}", text)


def pan_item(pack):
    pack.item("pan", {
        # On sand and gravel the script puts it down, because only that knows whether there is gold (isLoose)
        "block_placer": {"block": full("pan"), "replace_block_item": True, "use_on": [{"tags": "!q.any_tag('sand', 'gravel')"}]},
        "use_modifiers": {"use_duration": 3600, "movement_modifier": 0.35},
        "use_animation": "brush",
        "interact_button": "action.quality_of_life.pan",
    }, category="equipment", name=explained("Pan", "Dries coffee berries in the sun", "Hold on sand or gravel in deserts and mesas", "to pan for gold"), icon=False)
    pack.name("action.quality_of_life.pan", "Pan")
    pack.shaped("pan", ["SSS", "STS", "SSS"], {"S": "stick", "T": "string"}, "pan", unlock=[{"item": full("coffee_berries")}, {"item": "minecraft:string"}])


def dust(pack, block):
    """Grains that fly up where a pan scrapes over the ground."""
    pack.resource(f"particles/{block}_dust.json", {"format_version": "1.10.0", "particle_effect": {
        "description": {"identifier": full(f"{block}_dust"), "basic_render_parameters": {"material": "particles_alpha", "texture": f"textures/blocks/{block}"}},
        "components": {
            "minecraft:emitter_rate_instant": {"num_particles": "v.amount"},
            "minecraft:emitter_lifetime_once": {"active_time": 0.1},
            "minecraft:emitter_shape_sphere": {"radius": "v.spread", "direction": "outwards"},
            "minecraft:particle_initial_speed": "math.random(0.4, 2)",
            "minecraft:particle_motion_dynamic": {"linear_acceleration": [0, -14, 0], "linear_drag_coefficient": 0.6},
            "minecraft:particle_motion_collision": {"collision_radius": 0.04, "collision_drag": 10},
            "minecraft:particle_lifetime_expression": {"max_lifetime": "0.2 / math.random(0.2, 1)"},
            "minecraft:particle_appearance_billboard": {
                "size": ["0.03 + 0.04 * v.particle_random_1", "0.03 + 0.04 * v.particle_random_1"], "facing_camera_mode": "rotate_xyz",
                "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(v.particle_random_2 * 14)", "math.floor(v.particle_random_3 * 14)"], "uv_size": [2, 2]}},
            "minecraft:particle_appearance_lighting": {},
        },
    }})


# the coffee

def coffee(pack):
    for roast, minutes in ROASTS.items():
        pack.item(f"{roast}_roast_coffee", {
            "max_stack_size": 16,
            "food": {"nutrition": 0, "saturation_modifier": 0.1, "can_always_eat": True, "using_converts_to": "minecraft:glass_bottle"},
            "use_modifiers": {"use_duration": 1.6, "movement_modifier": 0.35}, "use_animation": "drink",
            full("coffee"): {"seconds": minutes * 60},
        }, category="equipment", group="minecraft:itemGroup.name.miscFood",
            name=explained(f"{NAMES[roast]} Coffee", f"Coffee Rush ({minutes}:00)", "Sprinting costs no hunger", color="9"))
    water = {"item": "minecraft:potion", "data": 0}
    roasts = list(ROASTS)
    for i, strong in enumerate(roasts):
        for weak in roasts[i:]:
            same = strong == weak
            # Only those of one roast are in the recipe book, the others would look like the same thing three times
            pack.shapeless(f"{weak}_roast_coffee" if same else f"{weak}_roast_coffee_with_{strong}", [water, full(f"{strong}_roast_beans"), full(f"{weak}_roast_beans")], f"{weak}_roast_coffee",
                           unlock=[{"item": full(f"{weak}_roast_beans")}] if same else {"context": "None"})
    pack.name("quality_of_life.coffee_rush", "Coffee Rush %s")
    pack.name("quality_of_life.coffee_rush.over", "Coffee Rush is over")
