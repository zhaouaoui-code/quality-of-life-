"""How grazes, waves and their balls look: models, animations and textures, with the same numbers as the Java mod (GrazeModel, WaveModel, BallRenderer)."""
import json
import math

import numpy as np
from PIL import Image

from .lib import JAVA, NEVER_RED, NS, Model, full

HALF = math.pi / 2
# A radian per tick of Java in degrees per second
SPEED = math.degrees(1) * 20


def build(pack):
    build_graze(pack)
    build_wave(pack)
    for ball in ("graze_ball", "wave_ball"):
        build_ball(pack, ball)
    pack.resource("animations/elementals_ball.animation.json", {"format_version": "1.8.0", "animations": {
        # It tumbles in the air, and begins a little above its place.
        f"animation.{NS}.ball.tumble": {"loop": True, "bones": {
            "ball": {"rotation": [f"query.life_time * {-24 * .7 * 20:g}", f"query.life_time * {-24 * 20}", 0], "position": [0, 2.4 - 24, 0], "scale": .6},
        }},
        # Not right in front of the eyes of whoever threw it.
        f"animation.{NS}.ball.hide": {"loop": True, "bones": {"ball": {"scale": "query.life_time < 0.1 && query.distance_from_camera < 3.5 ? 0.0 : 1.0"}}},
        **held("ball", "ball", .45, .5, (-3.758, 3.146, -2.753)),
    }})


def part_of(value, angle, more=0.0):
    return f"math.{value}(query.life_time * {angle * SPEED:.4g}{f' + {math.degrees(more):.4g}' if more else ''})"


def shining(pack, name, pale=False):
    """One texture for both: the less solid a dot is, the more it shines by itself. In Java the light is a picture of its own on top."""
    base = np.array(Image.open(JAVA / f"textures/entity/elemental/{name}.png").convert("RGBA"), float)
    light = np.array(Image.open(JAVA / f"textures/entity/elemental/{name}_glow.png").convert("RGBA"), float)
    share = np.clip(light[..., :3].sum(2) * (light[..., 3] > 0) / np.maximum(base[..., :3].sum(2), 1), 0, 1)
    base[..., 3] = np.where(base[..., 3] > 0, np.maximum((1 - share) * 255, 3), 0)
    base[base[..., 3] == 0] = 0
    return pack.image(f"entity/elemental/{name}", Image.fromarray(base.round().astype("uint8"), "RGBA"))


def one_sided(bones):
    """Flat things get one side only, because Bedrock shows it from both. Two of them at the same place would flicker."""
    for bone in bones:
        for cube in bone.get("cubes", []):
            w, h, d = cube["size"]
            u, v = cube["uv"]
            if d == 0:
                cube["uv"] = {"north": {"uv": [u, v], "uv_size": [w, h]}}
            elif w == 0:
                cube["uv"] = {"west": {"uv": [u + d, v + d], "uv_size": [d, h]}}
    return bones


def client(pack, name, materials, textures, animations, controller, scripts, geometry=None, **more):
    pack.resource(f"entity/{name}.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full(name), "materials": materials, "textures": textures, "geometry": geometry or {"default": f"geometry.{NS}.{name}"}, "animations": animations,
        "scripts": scripts, "render_controllers": [controller], **more}}})


def controllers(pack, name, texture, **more):
    pack.resource(f"render_controllers/{name}.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {
        f"controller.render.{NS}.{name}": {"geometry": "geometry.default", "materials": [{"*": "material.default"}], "textures": [texture], **more}}})


def build_graze(pack):
    model = Model()
    model.part("head", at=(0, 4, 0), boxes=[(0, 0, -4, -8, -4, 8, 8, 8), (0, 16, -4.5, -8.6, -4.5, 9, 3, 9)])
    for name, place, turn in (("left", (4.3, -6.4, 0), -HALF), ("right", (-4.3, -6.4, 0), HALF), ("back", (0, -6.4, 4.3), math.pi)):
        model.part(f"moss_{name}", "head", at=place, turn=(0, turn, 0), boxes=[(12, 28, -4, 0, 0, 8, 6, 0)])
    # A mushroom, or the flower of a pale garden
    for name, turn in (("a", HALF / 2), ("b", -HALF / 2)):
        model.part(f"plant_{name}", "head", at=(1.5, -8.4, 1), turn=(0, turn, 0), boxes=[(44, 28, -3, -6, 0, 6, 6, 0)])
    model.part("heart", at=(0, 8.5, 0), boxes=[(36, 16, -2.5, -2.5, -2.5, 5, 5, 5)])
    model.part("base", at=(0, 17, 0), boxes=[(32, 0, -4, -2, -4, 8, 4, 8), (0, 36, -2.5, 2, -1.5, 1, 4, 1), (0, 36, 1.5, 2, 1, 1, 3, 1), (0, 36, 0, 2, -2.5, 1, 4, 1)])
    for i in range(6):
        model.part(f"rod{i}", boxes=[(56, 16, -1, -4.5, -1, 2, 9, 2)])
    for i in range(4):
        model.part(f"clod{i}", boxes=[(0, 28, -1.5, -1.5, -1.5, 3, 3, 3)])
    pack.geometry("entity/graze", f"{NS}.graze", one_sided(model.bones()), (64, 64), (2.5, 3, (0, 1, 0)))

    crouch, leap = "variable.crouch", "variable.leap"
    bob = f"{part_of('sin', .1)} * 0.4"
    bones = {
        # Everything moves together when it crouches, and is pulled apart in the air.
        "head": {"rotation": ["query.target_x_rotation", "query.target_y_rotation", 0], "position": [0, f"-({bob}) - 6.0 * {crouch} + 1.5 * {leap}", 0]},
        "heart": {"rotation": [0, f"query.life_time * {-.06 * SPEED:.5g}", 0], "position": [0, f"-0.5 * {bob} - 5.0 * {crouch}", 0]},
        "base": {"rotation": [0, f"query.life_time * {.04 * SPEED:.5g}", 0], "position": [0, f"-1.5 * {crouch} + {leap}", 0]},
    }
    for i in range(6):
        place = 2 * math.pi * i / 6
        far = f"(6.0 + 1.5 * {crouch} - {leap})"
        bones[f"rod{i}"] = {
            "position": [f"{part_of('cos', .09, place)} * {far}", f"{-(8.8 + i % 2 * 1.6):g} - {part_of('sin', .12, i * 2)} * 0.5 - 4.5 * {crouch} - {leap}", f"{part_of('sin', .09, place)} * {far}"],
            "rotation": [0, f"query.life_time * {-.09 * SPEED:.5g} - {math.degrees(place):g}", f"{math.degrees(-.17):.4g} - {math.degrees(.45):.4g} * {crouch} + {math.degrees(.35):.4g} * {leap}"]}
    for i in range(4):
        place = 2 * math.pi * i / 4
        far = f"(6.5 + 1.5 * {crouch} - 2.5 * {leap})"
        bones[f"clod{i}"] = {
            "position": [f"{part_of('cos', -.13, place)} * {far}", f"{-(20.5 - i % 2 * 1.5):g} - {part_of('sin', .2, i)} * 0.6 - {crouch} - 2.0 * {leap}", f"{part_of('sin', -.13, place)} * {far}"],
            "rotation": [round(math.degrees(i * .4), 3), f"query.life_time * {.26 * SPEED:.5g} - {math.degrees(2 * place):g}", 0]}
    pack.resource("animations/graze.animation.json", {"format_version": "1.8.0", "animations": {f"animation.{NS}.graze.move": {"loop": True, "bones": bones}}})
    controllers(pack, "graze", f"query.property('{NS}:pale') ? texture.pale : texture.default")
    client(pack, "graze", {"default": "entity_emissive_alpha"}, {"default": shining(pack, "graze"), "pale": shining(pack, "pale_graze")}, {"move": f"animation.{NS}.graze.move", "moss": f"controller.animation.{NS}.graze.moss"},
           f"controller.render.{NS}.graze", {
               "initialize": ["variable.stretch = 0.0;"],
               # It gets there by 35 percent of the way in each tick.
               "pre_animation": [
                   f"temp.aim = query.property('{NS}:stance') == 'crouch' ? -1.0 : (query.property('{NS}:stance') == 'leap' ? 1.0 : 0.0);",
                   "variable.stretch = math.lerp(temp.aim, variable.stretch, math.pow(0.65, math.min(query.delta_time, 0.5) * 20.0));",
                   "variable.crouch = math.max(-variable.stretch, 0.0);",
                   "variable.leap = math.max(variable.stretch, 0.0);",
               ],
               "animate": ["move", "moss"]},
           particle_effects={effect: f"{NS}:{effect.replace('moss', 'graze_moss')}" for effect in ("moss", "moss_jumping", "pale_moss", "pale_moss_jumping")},
           spawn_egg={"texture": pack.icon("graze_spawn_egg")})


def build_wave(pack):
    model = Model()
    model.part("head", at=(0, 4, 0), boxes=[(0, 0, -4, -8, -4, 8, 8, 8), (0, 16, 0, -14, -6, 0, 6, 12)])
    model.part("left_fin", "head", at=(4, -4, -1), boxes=[(32, 16, 0, -4, 0, 0, 7, 5)])
    model.part("right_fin", "head", at=(-4, -4, -1), boxes=[(32, 16, 0, -4, 0, 0, 7, 5)])
    model.part("heart", at=(0, 10, 0), boxes=[(40, 0, -2, -2, -2, 4, 4, 4)])
    for ring in range(3):
        for i in range(4):
            model.part(f"rod{ring}{i}", boxes=[(32, 0, -1, -4, -1, 2, 8, 2)])
    pack.geometry("entity/wave", f"{NS}.wave", one_sided(model.bones()), (64, 64), (2.5, 3, (0, 1, 0)))

    charge = "variable.charge"
    flap = f"({math.degrees(.6):.4g} + {part_of('sin', .15)} * {math.degrees(.2):.4g})"
    bones = {
        "head": {"rotation": ["query.target_x_rotation", "query.target_y_rotation", 0], "position": [0, f"{part_of('sin', .08)} * -0.5", 0]},
        "left_fin": {"rotation": [0, flap, 0]},
        "right_fin": {"rotation": [0, f"-{flap}", 0]},
        "heart": {"rotation": [0, f"query.life_time * {.1 * SPEED:.5g}", round(math.degrees(.35), 3)], "position": [0, f"{part_of('sin', .1)} * -0.6", 0], "scale": f"1.0 + 0.35 * {charge}"},
    }
    for ring, (distance, height) in enumerate(((7.5, 6.5), (6, 11.5), (4, 17.5))):
        way = -.08 if ring == 1 else .08
        for i in range(4):
            place = 2 * math.pi * i / 4 + ring * math.pi / 4
            # They spread out before it shoots, and go up and down one after the other, like a wave that runs around.
            far = f"({distance} + 1.5 * {charge})"
            bones[f"rod{ring}{i}"] = {
                "position": [f"{part_of('cos', way, place)} * {far}", f"{-height} - {part_of('sin', .16, place * 2 + ring)} * 1.4", f"{part_of('sin', way, place)} * {far}"],
                "rotation": [0, f"query.life_time * {-way * SPEED:.5g} - {math.degrees(place):g}", f"{math.degrees(-.14 if ring == 2 else 0):.4g} - {math.degrees(.3):.4g} * {charge}"]}
    pack.resource("animations/wave.animation.json", {"format_version": "1.8.0", "animations": {f"animation.{NS}.wave.move": {"loop": True, "bones": bones}}})
    controllers(pack, "wave", "texture.default")
    client(pack, "wave", {"default": "entity_emissive_alpha"}, {"default": shining(pack, "wave")}, {"move": f"animation.{NS}.wave.move", "bubbles": f"controller.animation.{NS}.wave.bubbles"}, f"controller.render.{NS}.wave", {
        "initialize": ["variable.charge = 0.0;"],
        "pre_animation": [f"variable.charge = math.lerp(query.property('{NS}:charged') ? 1.0 : 0.0, variable.charge, math.pow(0.85, math.min(query.delta_time, 0.5) * 20.0));"],
        "animate": ["move", "bubbles"]},
        particle_effects={"bubbles": f"{NS}:wave_bubbles", "bubbles_charged": f"{NS}:wave_bubbles_charged"},
        spawn_egg={"texture": pack.icon("wave_spawn_egg")})


def item_model(name, bone="item", textures=None):
    """A 3D item of Java as a bone around the point (0, 24, 0), which is where a hand holds it. textures says where each of its pictures is in the texture of Bedrock: (x, y, size of a dot of Java)."""
    cubes = []
    for element in json.loads((JAVA / f"models/item/{name}.json").read_text())["elements"]:
        a, b = element["from"], element["to"]
        faces = {}
        for side, face in element["faces"].items():
            x, y, wide = (textures or {}).get(face["texture"].lstrip("#"), (0, 0, 1))
            u0, v0, u1, v1 = face["uv"]
            uv, size = [x + u0 * wide, y + v0 * wide], [(u1 - u0) * wide, (v1 - v0) * wide]
            if side in ("up", "down"):
                # Bedrock looks at these two sides from the other end.
                uv, size = [uv[0] + size[0], uv[1] + size[1]], [-size[0], -size[1]]
            faces[side] = {"uv": [round(n, 3) for n in uv], "uv_size": [round(n, 3) for n in size]}
        flat = [i for i in range(3) if a[i] == b[i]]
        if flat:
            keep = {0: "west", 1: "up", 2: "north"}[flat[0]]
            faces = {keep: faces[keep]}
        cubes.append({"origin": [8 - b[0], a[1] + 16, a[2] - 8], "size": [b[i] - a[i] for i in range(3)], "uv": faces})
    return {"name": bone, "pivot": [0, 24, 0], "cubes": cubes}


def in_hand(pack, name, bone, size, material, texture, animation):
    """Shows a 3D item in the hand of whoever holds it. bone: of item_model, in the middle of the hand."""
    bound = {**bone, "binding": "query.item_slot_to_bone_name(context.item_slot)"}
    pack.geometry(f"entity/{name}_in_hand", f"{NS}.{name}_in_hand", [bound], size, (3, 3, (0, 1, 0)))
    pack.resource(f"attachables/{name}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
        "identifier": full(name), "materials": {"default": material, "enchanted": "entity_alphatest_glint"},
        "textures": {"default": texture, "enchanted": "textures/misc/enchanted_item_glint"},
        "geometry": {"default": f"geometry.{NS}.{name}_in_hand"},
        "animations": {"first": f"animation.{NS}.{animation}.first_person", "third": f"animation.{NS}.{animation}.third_person"},
        "scripts": {"animate": [{"first": "context.is_first_person"}, {"third": "!context.is_first_person"}]},
        "render_controllers": ["controller.render.item_default"]}}})


def held(name, bone, third, first, place):
    """Animations that put the middle of a 3D item where Java shows it. The places are worked out from the "display" of the item models of Java.

    third, first: its size seen from outside and by whoever holds it. place: where it is in the view of whoever holds it.
    """
    return {
        f"animation.{NS}.{name}.third_person": {"loop": True, "bones": {bone: {"position": [0, -3, -5], "rotation": [71.751, -17.388, -42.186], "scale": third}}},
        f"animation.{NS}.{name}.first_person": {"loop": True, "bones": {bone: {"position": list(place), "rotation": [44.118, 46.763, -97.951], "scale": first}}},
    }


def build_ball(pack, name):
    texture = pack.texture(f"item/{name}_3d")
    bone = item_model(f"{name}_3d", "ball")
    pack.geometry(f"entity/{name}", f"{NS}.{name}", [bone], (16, 16), (1, 1, (0, .25, 0)))
    animations = {"tumble": f"animation.{NS}.ball.tumble", "hide": f"animation.{NS}.ball.hide"}
    more = {}
    if name == "wave_ball":
        # It glows, and loses drops on its way.
        controllers(pack, name, "texture.default", ignore_lighting=True, **NEVER_RED)
        animations["trail"] = f"controller.animation.{NS}.wave_ball.trail"
        more["particle_effects"] = {"drops": f"{NS}:wave_ball_drops", "bubbles": f"{NS}:wave_ball_bubbles"}
    else:
        controllers(pack, name, "texture.default", **NEVER_RED)
    client(pack, name, {"default": "entity_alphatest"}, {"default": texture}, animations, f"controller.render.{NS}.{name}", {"animate": list(animations)}, **more)
    in_hand(pack, name, bone, (16, 16), "entity_alphatest", texture, "ball")
