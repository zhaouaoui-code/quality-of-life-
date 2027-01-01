"""TNT with something inside, gunpowder on the ground, and soul fire that goes out."""
import math

from PIL import Image

from .lib import JAVA, NS, block_model, full
from .parts import ALONE, LETS_RAIN_THROUGH

SIDES = ("north", "east", "south", "west")
# How far gunpowder has burned away, and how bright it is then
LIGHT = (0, 11, 13, 9, 4)
# The colors of normal TNT from a distance, and from which row of its texture on they begin
FROM_AFAR = {"side": {11: (180, 36, 28), 5: (173, 170, 177), 0: (195, 42, 27)}, "top": {0: (142, 62, 53)}}


def filling(pack, name, part):
    """What is inside. Far away the game also draws the clear pixels of this layer, so they get the colors of the TNT below it."""
    picture = Image.open(JAVA / f"textures/block/{name}_{part}.png").convert("RGBA")
    for y in range(picture.height):
        color = next(color for row, color in FROM_AFAR[part].items() if y % 16 >= row)
        for x in range(picture.width):
            if picture.getpixel((x, y))[3] == 0:
                picture.putpixel((x, y), (*color, 0))
    pack.image(f"block/{name}_{part}", picture)
    return pack.block_texture(f"{name}_{part}")


def build_tnt(pack, kinds):
    around = ("north", "south", "east", "west")
    whole = {"uv": [0, 0], "uv_size": [16, 16]}
    upside = {"uv": [16, 16], "uv_size": [-16, -16]}

    def cube(faces, **extra):
        return {"origin": [-8, 0, -8], "size": [16, 16, 16], "uv": faces, **extra}

    # What is inside shows on a second layer, a hair above the first one
    pack.geometry("blocks/filled_tnt", f"{NS}.filled_tnt", [{"name": "tnt", "pivot": [0, 0, 0], "cubes": [
        cube({**{side: {**whole, "material_instance": "side"} for side in around}, "up": {**upside, "material_instance": "top"}, "down": {**upside, "material_instance": "bottom"}}),
        cube({**{side: {**whole, "material_instance": "over_side"} for side in around}, "up": {**upside, "material_instance": "over_top"}}, inflate=0.06)]}], (16, 16))
    for name in kinds:
        def material(texture):
            return {"texture": texture, "render_method": "alpha_test_single_sided_to_opaque"}

        pack.block(name, {
            "geometry": f"geometry.{NS}.filled_tnt",
            "material_instances": {"*": material("tnt_side"), "side": material("tnt_side"), "top": material("tnt_top"), "bottom": material("tnt_bottom"),
                                   "over_side": material(filling(pack, name, "side")), "over_top": material(filling(pack, name, "top"))},
            "destructible_by_mining": {"base_time_to_destroy": 0},
            "destructible_by_explosion": {"explosion_resistance": 0},
            # It attracts fire, but the script decides when it burns, because the game would only make it vanish
            "flammable": {"catch_chance_modifier": 15, "destroy_chance_modifier": 0},
            "light_dampening": 15,
            "redstone_consumer": {"min_power": 1, "propagates_power": False},
            "redstone_conductivity": {"redstone_conductor": False, "allows_wire_to_step_down": False},
            "neighbor_change": {},
            "map_color": "#ff0000",
            full("tnt"): {},
        }, category="equipment", sound="grass")


def build_fuse(pack):
    """It lies like redstone wire: a dot, and for every side that goes on a line, and another one up the wall if it goes up."""
    stages = []
    for stage, light in enumerate(LIGHT):
        bones = []
        visible = {}
        used = {}
        for part, turns in (("dot", (0,)), ("side", range(4)), ("up", range(4))):
            [bone], textures = block_model(f"gunpowder_fuse_{part}_{stage}")
            cubes = [flat(cube, part) for cube in bone["cubes"]]
            used[part] = textures["powder"]
            for quarter in turns:
                name = part if part == "dot" else f"{part}_{SIDES[quarter]}"
                bones.append({"name": name, "pivot": [0, 0, 0], "cubes": cubes, **({"rotation": [0, 90 * quarter, 0]} if quarter else {})})
                if part != "dot":
                    state = f"query.block_state('{full(SIDES[quarter])}')"
                    visible[name] = f"{state} != 'none'" if part == "side" else f"{state} == 'up'"
        pack.geometry(f"blocks/gunpowder_fuse_{stage}", f"{NS}.gunpowder_fuse_{stage}", bones, (16, 16), (1, 1, (0, 0.5, 0)))

        def material(texture):
            return {"texture": texture, "render_method": "alpha_test", "ambient_occlusion": 0.0, "face_dimming": False}

        dot, line = (pack.block_texture(used[part].split(":")[1].split("/")[-1]) for part in ("dot", "side"))
        # The particles of a broken one come from the first of them
        materials = {"*": material(dot), "dot": material(dot), "line": material(line)}
        if 0 < stage < 4:
            materials["fire"] = material("fire_0")
        stages.append({"geometry": {"identifier": f"geometry.{NS}.gunpowder_fuse_{stage}", "bone_visibility": visible}, "material_instances": materials, "light_emission": light})
    burning = f"query.block_state('{full('burning')}')"
    pack.behavior("loot_tables/quality_of_life/blocks/gunpowder_fuse.json", {"pools": [{"rolls": 1, "entries": [{"type": "item", "name": "minecraft:gunpowder"}]}]})
    pack.behavior("loot_tables/quality_of_life/blocks/nothing_left.json", {"pools": []})
    pack.block("gunpowder_fuse", {
        **stages[0],
        "collision_box": False,
        "selection_box": {"origin": [-8, 0, -8], "size": [16, 1, 16]},
        "destructible_by_mining": {"base_time_to_destroy": 0},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "light_dampening": 0,
        "loot": "loot_tables/quality_of_life/blocks/gunpowder_fuse.json",
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "popped"}]},
        "movable": {"movement_type": "popped"},
        "connection_rule": ALONE,
        "precipitation_interactions": LETS_RAIN_THROUGH,
        "neighbor_change": {},
        "map_color": "#4d4d4d",
        full("gunpowder_fuse"): {},
    }, states={**{side: ["none", "side", "up"] for side in SIDES}, "burning": {"values": {"min": 0, "max": 4}}},
        permutations=[(f"{burning} == {stage}", {**parts, "loot": "loot_tables/quality_of_life/blocks/nothing_left.json"}) for stage, parts in enumerate(stages) if stage], hidden=True, sound="sand")


def flat(cube, part):
    """A surface without thickness needs only one side, because both are drawn. Two in the same place would flicker."""
    sides = ("up",) if cube["size"][1] == 0 else ("south",)
    faces = {}
    for side in sides:
        face = dict(cube["uv"][side])
        face["material_instance"] = "fire" if face["material_instance"] == "fire" else "dot" if part == "dot" else "line"
        faces[side] = face
    return {**cube, "uv": faces}


def build_soul_fire(pack):
    """The shape of fire on the ground in Java: four flames that lean to the middle, and one at every side."""
    stretch = 1 / math.cos(math.radians(22.5))
    flame = {"uv": [0, 0], "uv_size": [16, 16]}
    bones = []
    for quarter, side in enumerate(SIDES):
        # In Java: from (0, 0, 8.8) to (16, 22.4, 8.8), turned by 22.5 degrees around the middle of the block and stretched
        low, high, z = (8 + (v - 8) * stretch for v in (0, 22.4, 8.8))
        bones.append({"name": side, "pivot": [0, 0, 0], **({"rotation": [0, 90 * quarter, 0]} if quarter else {}), "cubes": [
            {"origin": [-8, round(low, 3), round(z - 8, 3)], "size": [16, round(high - low, 3), 0], "pivot": [0, 8, 0], "rotation": [22.5, 0, 0],
             "uv": {"south": {**flame, "material_instance": "inner" if quarter % 2 else "outer"}}},
            {"origin": [-8, 0, -7.99], "size": [16, 22.4, 0], "uv": {"south": {**flame, "material_instance": "outer" if quarter % 2 else "inner"}}}]})
    pack.geometry("blocks/fading_soul_fire", f"{NS}.fading_soul_fire", bones, (16, 16), (1.5, 2, (0, 0.75, 0)))

    def material(texture):
        return {"texture": texture, "render_method": "alpha_test", "ambient_occlusion": 0.0, "face_dimming": False}

    pack.block("fading_soul_fire", {
        "geometry": f"geometry.{NS}.fading_soul_fire",
        "material_instances": {"*": material("soul_fire_0"), "inner": material("soul_fire_0"), "outer": material("soul_fire_1")},
        "collision_box": False,
        "selection_box": {"origin": [-8, 0, -8], "size": [16, 1, 16]},
        "destructible_by_mining": {"base_time_to_destroy": 0},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "light_dampening": 0,
        "light_emission": 10,
        "loot": "loot_tables/quality_of_life/blocks/nothing_left.json",
        "replaceable": {},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "broken"}]},
        "movable": {"movement_type": "popped"},
        "connection_rule": ALONE,
        "precipitation_interactions": LETS_RAIN_THROUGH,
        "neighbor_change": {},
        "destruction_particles": {"particle_count": 0},
        "map_color": "#33c6cc",
        "tick": {"interval_range": [10, 10], "looping": True},
        full("fading_soul_fire"): {},
    }, hidden=True)


def build(pack, kinds):
    build_tnt(pack, kinds)
    build_fuse(pack)
    build_soul_fire(pack)
