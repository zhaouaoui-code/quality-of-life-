"""The pan that dries coffee berries and finds gold and iron, and the coffee itself. What it looks like with metal in it is in coffee_metal.py."""
from . import coffee_metal
from .armor import explained
from .lib import block_model, full

# What can be in a pan, strongest first, and for how many minutes coffee of it lets people sprint. In the same order as in scripts/coffee/roasts.js.
ROASTS = {"dark": 9, "mid": 6, "light": 3}
STAGES = [*ROASTS, "berry"]
PLACES = 9
# How far the places in a pan are apart, in pixels
APART = 3.7
# Coffee berries are red or yellow. In these places of a pan they are yellow, as in Java.
YELLOW = {1, 3, 8}
SIFTED = ["sand", "red_sand", "gravel"]
# For what is no full block: a chest below it opens, fences and panes don't reach out to it, and no snow lies on it
NOT_FULL = {
    "chest_obstruction": {"obstruction_rule": "never"},
    "connection_rule": {"accepts_connections_from": "none"},
    "precipitation_interactions": {"precipitation_behavior": "obstruct_rain"},
}
IN_HAND = {"rotation": [75, 45, 0], "translation": [0, 2.5, 1], "scale": [0.45, 0.45, 0.45]}
# As in Java
DISPLAY = {
    "gui": {"rotation": [45, 225, 0], "translation": [0, 2.5, 0], "scale": [0.68, 0.68, 0.68]},
    "ground": {"translation": [0, 3, 0], "scale": [0.35, 0.35, 0.35]},
    "fixed": {"rotation": [-90, 0, 0], "translation": [0, 0, -6], "scale": [0.9, 0.9, 0.9]},
    "thirdperson_righthand": IN_HAND, "thirdperson_lefthand": IN_HAND,
    "firstperson_righthand": {"rotation": [10, 45, 0], "translation": [0, 3.5, 0], "scale": [0.5, 0.5, 0.5]},
    "firstperson_lefthand": {"rotation": [10, 225, 0], "translation": [0, 3.5, 0], "scale": [0.5, 0.5, 0.5]},
}


def build(pack):
    berries_and_beans(pack)
    pan(pack)
    pan_item(pack)
    coffee_metal.build(pack)
    for block in SIFTED:
        dust(pack, block)
    coffee(pack)


def berries_and_beans(pack):
    for name in ("coffee_berries", *(f"{roast}_roast_beans" for roast in reversed(ROASTS))):
        pack.item(name, {"compostable": {"composting_chance": 30}}, category="nature", group="minecraft:itemGroup.name.crop")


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


def in_place(model, name, place):
    """One thing that lies in a pan, moved from the middle to one of the places."""
    [bone], textures = block_model(model)
    x, z = ((i - 1) * APART for i in (place % 3, place // 3))
    cubes = [{**cube, "origin": [round(cube["origin"][0] + x, 4), cube["origin"][1], round(cube["origin"][2] + z, 4)]} for cube in bone["cubes"]]
    return {"name": name, "pivot": [0, 0, 0], "cubes": cubes}, textures


def body(pack, name, models):
    """The model of a pan with things in it, as in_place() takes them. Returns the components that every pan has."""
    bones, textures = block_model("pan")
    for model, bone, place in models:
        thing, more = in_place(model, bone, place)
        bones.append(thing)
        textures.update(more)
    pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", bones, (16, 16), item_display_transforms=DISPLAY)
    materials = {material: {"texture": pack.block_texture(source.split("/")[-1]), "render_method": "alpha_test_single_sided"}
                 for material, source in textures.items() if material != "particle"}
    return {
        "material_instances": {"*": materials["sticks"], **materials},
        "collision_box": [{"min": [0.5, 0, 0.5], "max": [15.5, 4, 15.5]}],
        "selection_box": {"origin": [-7.5, 0, -7.5], "size": [15, 4, 15]},
        "destructible_by_mining": {"base_time_to_destroy": 0.5},
        "destructible_by_explosion": {"explosion_resistance": 0.5},
        **NOT_FULL,
        "light_dampening": 0,
        "map_color": "#8f7748",
        # Somebody can put it down in the river where they found something
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": True}]},
        # What is in it would be lost
        "movable": {"movement_type": "immovable"},
        "tags": ["minecraft:is_axe_item_destructible"],
    }


def pan(pack):
    parts = body(pack, "pan", [("pan_berry_yellow" if stage == "berry" and place in YELLOW else f"pan_{stage}", f"{stage}_{place}", place) for stage in STAGES for place in range(PLACES)])
    # No state can have as many values as there are fillings, so three of them together say which one it is
    states = {f"filling_{digit}": {"values": {"min": 0, "max": 8}} for digit in "abc"}
    which = " + ".join(f"q.block_state('{full(name)}') * {worth}" for name, worth in zip(states, (81, 9, 1)))
    pack.block("pan", {"geometry": shown(), **parts, "block_entity": {"dynamic_properties": True}, full("pan"): {}},
               states=states, permutations=[(f"{which} == {number}", {"geometry": shown(filling)}) for number, filling in enumerate(fillings()) if number], sound="wood", hidden=True)
    for why in ("days", "day", "soon", "no_sky", "no_sun"):
        pack.name(f"block.quality_of_life.pan.{why}", pack.java_names[f"block.quality_of_life.pan.{why}"])


def panning(block):
    """How every pan is used."""
    return {
        # On sand and gravel the script puts it down, because only that knows whether there is metal (isLoose)
        "block_placer": {"block": full(block), "replace_block_item": True, "use_on": [{"tags": "!q.any_tag('sand', 'gravel')"}]},
        "use_modifiers": {"use_duration": 3600, "movement_modifier": 0.35},
        "use_animation": "brush",
        "interact_button": "action.quality_of_life.pan",
    }


def pan_item(pack):
    does = [pack.java_names[f"block.quality_of_life.pan.{what}"] for what in ("dries", "sifts", "where")]
    pack.item("pan", panning("pan"), category="equipment", icon=False, name=explained(pack.java_name("block", "pan"), *does))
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
            name=explained(pack.java_name("item", f"{roast}_roast_coffee"), f"Coffee Rush ({minutes}:00)", pack.java_names["tooltip.quality_of_life.coffee"], color="9"))
    pack.name("quality_of_life.coffee_rush", "Coffee Rush %s")
    pack.name("quality_of_life.coffee_rush.over", "Coffee Rush is over")
