"""The thrown sticks and bombs, how they are held, TNT that is lit, and the clouds."""
import json

from .dynamite_held import HOOK, moves
from .lib import JAVA, NEVER_RED, NS, full

# How long TNT burns, in ticks
FUSE = 80
# What flies off the burning fuse of a stick
SPARKS = {"dynamite": "flame", "mining_dynamite": "crit", "fire_dynamite": "fire", "soul_fire_dynamite": "soul_fire", "smoke_dynamite": "smoke", "nausea_dynamite": "flame"}
# For Bedrock everything has health, and would die in an explosion or inside of a wall. Only what falls out of the world has to.
UNHURT = {"minecraft:damage_sensor": {"triggers": [{"cause": "void", "deals_damage": "yes"}, {"cause": "all", "deals_damage": "no"}]}}


def item_cubes(name, middle, textures):
    """The cubes of an item model of Java, with its middle (8, 8, 8) at a height.

    textures: for every texture of the model, for each of its frames: (name of the bone, how many pixels lie above the frame, how tall the frame is on a texture of 16).
    """
    model = json.loads((JAVA / f"models/item/{name}.json").read_text())
    bones = {}
    for element in model["elements"]:
        a, b = element["from"], element["to"]
        for letter in {face["texture"] for face in element["faces"].values()}:
            for bone, above, tall in textures[letter]:
                sides = {}
                for side, face in element["faces"].items():
                    if face["texture"] != letter:
                        continue
                    u1, v1, u2, v2 = face["uv"]
                    v1, v2 = above + v1 * tall / 16, above + v2 * tall / 16
                    if side in ("up", "down"):
                        # Bedrock looks at these two sides from the other end
                        u1, v1, u2, v2 = u2, v2, u1, v1
                    sides[side] = {"uv": [u1, round(v1, 4)], "uv_size": [u2 - u1, round(v2 - v1, 4)]}
                bones.setdefault(bone, []).append({"origin": [8 - b[0], a[1] - 8 + middle, a[2] - 8], "size": [b[i] - a[i] for i in range(3)], "uv": sides})
    return bones


def controller(pack, name, texture, parts, geometry="Geometry.default", **extra):
    """parts: which bones it draws, as (bone, condition)."""
    full_name = f"controller.render.{NS}.{name}"
    pack.resource(f"render_controllers/{name}.json", {"format_version": "1.8.0", "render_controllers": {full_name: {
        "geometry": geometry, "materials": [{"*": "Material.default"}], "textures": [f"Texture.{texture}"],
        "part_visibility": [{bone: condition} for bone, condition in parts], **NEVER_RED, **extra}}})
    return full_name


def client(pack, name, textures, geometry, animations, animate, controllers, **extra):
    """How an entity looks."""
    pack.resource(f"entity/{name}.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full(name), "materials": {"default": "entity_alphatest"}, "textures": textures, "geometry": {"default": geometry},
        **({"animations": animations} if animations else {}), "scripts": {**extra.pop("scripts", {}), **({"animate": animate} if animate else {})}, "render_controllers": controllers, **extra}}})


def animation(pack, file, moves_by_name):
    pack.resource(f"animations/{file}.animation.json", {"format_version": "1.10.0", "animations": {
        f"animation.{NS}.{name}": {"loop": True, **content} for name, content in moves_by_name.items()}})


def projectile(pack, name, title, family):
    """Something that flies like a snowball, but a little slower and in a steeper curve."""
    pack.name(f"entity.{full(name)}.name", title)
    pack.behavior(f"entities/{name}.json", {"format_version": "1.26.70", "minecraft:entity": {
        "description": {"identifier": full(name), "is_summonable": True, "is_spawnable": False, "spawn_category": "misc"},
        "components": {
            "minecraft:type_family": {"family": ["projectile", family]},
            "minecraft:collision_box": {"width": 0.25, "height": 0.25},
            "minecraft:physics": {},
            **UNHURT,
            "minecraft:projectile": {"anchor": "eye_height", "offset": [0, -0.1, 0], "power": 1.2, "gravity": 0.05, "uncertainty_base": 1, "uncertainty_multiplier": 0, "isolated_physics": True, "on_hit": {"remove_on_hit": {}}},
            "minecraft:pushable_by_block": {},
            "minecraft:conditional_bandwidth_optimization": {"default_values": {"max_dropped_ticks": 7, "max_optimized_distance": 100, "use_motion_prediction_hints": True}},
        }}})


# It starts so close to the eyes of the thrower that it would cover a large part of the view
HIDDEN_AT_FIRST = "query.life_time < 0.1 && query.distance_from_camera < 2.0 ? 0.0 : {}"


def build_sticks(pack, sticks):
    frames = 4
    bones = item_cubes("dynamite_lit", 2, {"#t": [("stick", 0, 16)], "#s": [(f"spark_{i}", i * 4, 4) for i in range(frames)]})
    pack.geometry("entity/dynamite", f"{NS}.dynamite", [
        {"name": "turning", "pivot": [0, 2, 0], "locators": {"tip": [0, 9.5, 0]}},
        *({"name": name, "parent": "turning", "pivot": [0, 2, 0], "cubes": cubes} for name, cubes in bones.items())], (16, 16), (1.5, 1.5, (0, 0.25, 0)))
    held = item_cubes("dynamite_3d", HOOK[1], {"#t": [("stick", 0, 16)]})
    held_geometry(pack, "dynamite_held", held["stick"])
    display = json.loads((JAVA / "models/item/dynamite_3d.json").read_text())["display"]
    animation(pack, "dynamite", {
        "dynamite.fly": {"bones": {"turning": {
            # 24 degrees per tick, end over end along the way it flies. The game already turns everything by its body, so that is taken away again
            "rotation": ["query.life_time * 480.0", "-query.head_y_rotation(0) - query.body_y_rotation", 0], "scale": HIDDEN_AT_FIRST.format(0.7)}}},
        **held_animations("dynamite", display)})
    controllers = [
        controller(pack, "dynamite", "default", [("*", True), *((f"spark_{i}", False) for i in range(frames))]),
        controller(pack, "dynamite_spark", "spark", [("*", False), *((f"spark_{i}", f"variable.frame == {i}") for i in range(frames))], ignore_lighting=True)]
    for name in sticks:
        projectile(pack, name, pack.java_names["entity.quality_of_life.dynamite"], "quality_of_life_dynamite")
        stick = pack.texture(f"item/{name}_3d")
        client(pack, name, {"default": stick, "spark": pack.texture(f"item/{name}_spark")}, f"geometry.{NS}.dynamite",
               {"fly": f"animation.{NS}.dynamite.fly", "burn": f"controller.animation.{NS}.dynamite.burn"}, ["fly", "burn"], controllers,
               scripts={"pre_animation": ["variable.frame = math.mod(math.floor(query.life_time * 20.0), 4);"]},
               particle_effects={"smoke": f"{NS}:fuse_smoke", "sparks": f"{NS}:fuse_sparks_{SPARKS[name]}"})
        attachable(pack, name, stick, "dynamite")
    burning(pack, "dynamite", ["smoke", "sparks"])


def build_bombs(pack, bombs, plain):
    for name in bombs:
        bones = item_cubes(f"{name}_3d", 2.4, {"#t": [("ball", 0, 16)]})
        pack.geometry(f"entity/{name}", f"{NS}.{name}", [{"name": "ball", "pivot": [0, 2.4, 0], "cubes": bones["ball"], "locators": {"tip": [0, 4, 0]}}], (16, 16), (1.5, 1.5, (0, 0.25, 0)))
        held_geometry(pack, f"{name}_held", item_cubes(f"{name}_3d", HOOK[1], {"#t": [("ball", 0, 16)]})["ball"])
        display = json.loads((JAVA / f"models/item/{name}_3d.json").read_text())["display"]
        animation(pack, name, {
            f"{name}.fly": {"bones": {"ball": {"rotation": ["query.life_time * 336.0", "-query.life_time * 480.0", 0], "scale": HIDDEN_AT_FIRST.format(0.6)}}},
            **held_animations(name, display)})
        projectile(pack, name, pack.java_names["entity.quality_of_life.gas_bomb"], "quality_of_life_gas_bomb")
        texture = pack.texture(f"item/{name}_3d")
        client(pack, name, {"default": texture}, f"geometry.{NS}.{name}", {"fly": f"animation.{NS}.{name}.fly", "burn": f"controller.animation.{NS}.gas_bomb.burn"}, ["fly", "burn"],
               [plain], particle_effects={"smoke": f"{NS}:fuse_smoke"})
        attachable(pack, name, texture, name)
    burning(pack, "gas_bomb", ["smoke"])


def burning(pack, name, effects):
    """Smoke and sparks at the end of the fuse, but not right in front of the eyes of whoever threw it."""
    pack.resource(f"animation_controllers/{name}.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {
        f"controller.animation.{NS}.{name}.burn": {"initial_state": "start", "states": {
            "start": {"transitions": [{"burning": "query.life_time > 0.1"}]},
            "burning": {"particle_effects": [{"effect": effect, "locator": "tip"} for effect in effects]}}}}})


def held_geometry(pack, name, cubes):
    pack.geometry(f"entity/{name}", f"{NS}.{name}", [{"name": "held", "binding": "q.item_slot_to_bone_name(context.item_slot)", "pivot": [float(v) for v in HOOK], "cubes": cubes}], (16, 16))


def held_animations(name, display):
    return {f"{name}.{view}": {"bones": {"held": moves(display[key], first)}}
            for view, key, first in (("first_person", "firstperson_righthand", True), ("third_person", "thirdperson_righthand", False))}


def attachable(pack, name, texture, model):
    pack.resource(f"attachables/{name}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
        "identifier": full(name), "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
        "textures": {"default": texture, "enchanted": "textures/misc/enchanted_item_glint"}, "geometry": {"default": f"geometry.{NS}.{model}_held"},
        "animations": {"first_person": f"animation.{NS}.{model}.first_person", "third_person": f"animation.{NS}.{model}.third_person"},
        "scripts": {"animate": [{"first_person": "context.is_first_person == 1.0"}, {"third_person": "context.is_first_person == 0.0"}]},
        "render_controllers": ["controller.render.item_default"]}}})


def cube_sides(sides, above, tall, inflate=0.0):
    """One cube as large as a block. Only some sides, with a frame of a texture."""
    faces = {side: {"uv": [0, round(above, 4)], "uv_size": [16, round(tall, 4)]} if side != "up" else {"uv": [16, round(above + tall, 4)], "uv_size": [-16, round(-tall, 4)]} for side in sides}
    return {"origin": [-8, 0, -8], "size": [16, 16, 16], "uv": faces, **({"inflate": inflate} if inflate else {})}


def build_lit_tnt(pack, kinds):
    """TNT that is lit, with the same look as the block. It blinks white, and swells right before it explodes."""
    around = ("north", "south", "east", "west")
    white = {"r": 1.0, "g": 1.0, "b": 1.0, "a": "variable.white ? 0.75 : 0.0"}
    most = 12
    base = [controller(pack, f"lit_tnt_{part}", part, [("*", False), (f"base_{part}", True)], overlay_color=white) for part in ("side", "top", "bottom")]
    over = [controller(pack, f"lit_tnt_over_{part}", f"over_{part}", [("*", False), *((f"{part}_{i}", f"variable.{part}_frame == {i}") for i in range(count))], overlay_color=white)
            for part, count in (("side", most), ("top", 4))]
    animation(pack, "lit_tnt", {"lit_tnt.swell": {"bones": {"tnt": {"scale": "1.0 + 0.3 * math.pow(math.clamp(1.0 - (variable.left + 1.0) / 10.0, 0.0, 1.0), 4)"}}}})
    for block in kinds:
        name = f"primed_{block}"
        pack.name(f"entity.{full(name)}.name", "Primed TNT")
        pack.behavior(f"entities/{name}.json", {"format_version": "1.26.70", "minecraft:entity": {
            "description": {"identifier": full(name), "is_summonable": True, "is_spawnable": False, "spawn_category": "misc",
                            "properties": {full("fuse"): {"type": "int", "range": [0, FUSE], "default": FUSE, "client_sync": True}}},
            "components": {
                "minecraft:type_family": {"family": ["tnt", "inanimate", "quality_of_life_lit_tnt"]},
                "minecraft:collision_box": {"width": 0.98, "height": 0.98},
                "minecraft:physics": {},
                **UNHURT,
                "minecraft:persistent": {},
                "minecraft:pushable_by_block": {},
                "minecraft:conditional_bandwidth_optimization": {"default_values": {"max_dropped_ticks": 5, "max_optimized_distance": 80, "use_motion_prediction_hints": True}},
            }}})
        frames = {}
        textures = {"side": "textures/blocks/tnt_side", "top": "textures/blocks/tnt_top", "bottom": "textures/blocks/tnt_bottom"}
        for part in ("side", "top"):
            texture = f"block/{block}_{part}"
            textures[f"over_{part}"] = pack.texture(texture)
            meta = JAVA / f"textures/{texture}.png.mcmeta"
            ticks = json.loads(meta.read_text())["animation"]["frametime"] if meta.exists() else 1
            frames[part] = (picture_frames(texture), ticks)
        bones = [{"name": "tnt", "pivot": [0, 8, 0]}]
        for part, sides in (("side", around), ("top", ("up",)), ("bottom", ("down",))):
            bones.append({"name": f"base_{part}", "parent": "tnt", "pivot": [0, 8, 0], "cubes": [cube_sides(sides, 0, 16)]})
        for part, sides in (("side", around), ("top", ("up",))):
            count = frames[part][0]
            for i in range(count):
                bones.append({"name": f"{part}_{i}", "parent": "tnt", "pivot": [0, 8, 0], "cubes": [cube_sides(sides, 16 * i / count, 16 / count, 0.05)]})
        pack.geometry(f"entity/{name}", f"{NS}.{name}", bones, (16, 16), (2, 2, (0, 0.5, 0)))
        client(pack, name, textures, f"geometry.{NS}.{name}", {"swell": f"animation.{NS}.lit_tnt.swell"}, ["swell"], base + over, scripts={
            "initialize": ["variable.left = 80.0;", "variable.white = 0.0;", "variable.side_frame = 0.0;", "variable.top_frame = 0.0;"],
            "pre_animation": [
                f"variable.left = math.max(query.property('{full('fuse')}') - query.life_time * 20.0, 0.0);",
                "variable.white = math.mod(math.floor(variable.left / 5.0), 2) == 0;",
                *(f"variable.{part}_frame = math.mod(math.floor(query.life_time * {20 / ticks:g}), {count});" for part, (count, ticks) in frames.items())]})


def picture_frames(texture):
    from PIL import Image
    with Image.open(JAVA / f"textures/{texture}.png") as picture:
        return picture.height // picture.width


def build_cloud(pack, plain):
    """Only its place counts. What one sees of it are particles. The other one is what mobs look for when they have lost somebody in smoke."""
    for name in ("gas_cloud", "gas_decoy"):
        pack.name(f"entity.{full(name)}.name", pack.java_names["entity.quality_of_life.gas_cloud"])
        pack.behavior(f"entities/{name}.json", {"format_version": "1.26.70", "minecraft:entity": {
            "description": {"identifier": full(name), "is_summonable": True, "is_spawnable": False, "spawn_category": "misc"},
            "components": {
                "minecraft:type_family": {"family": ["inanimate", "quality_of_life_gas_cloud"]},
                "minecraft:collision_box": {"width": 0.01, "height": 0.01},
                "minecraft:physics": {"has_gravity": False, "has_collision": False},
                "minecraft:persistent": {},
                "minecraft:fire_immune": {},
                **UNHURT,
            }}})
        client(pack, name, {"default": pack.texture("particle/smoke_puff_0")}, f"geometry.{NS}.gas_cloud", {}, [], [plain])
    pack.geometry("entity/gas_cloud", f"{NS}.gas_cloud", [{"name": "nothing", "pivot": [0, 0, 0]}], (16, 16))


def build(pack, sticks, bombs, tnt):
    plain = controller(pack, "gas_bomb", "default", [("*", True)])
    build_sticks(pack, sticks)
    build_bombs(pack, bombs, plain)
    build_lit_tnt(pack, tnt)
    build_cloud(pack, plain)
