"""How Thor's Hammer looks: in the hand, on the ground and in the air, and the lightning that it makes."""
import json
import math

from PIL import Image, ImageDraw

from .dynamite_held import HOOK, moves
from .lib import JAVA, block_model, full
from .lightning_looks import HULLS, Bolts, check_size, cubes_of, particle

MODELS = {"whole": "thors_hammer_3d", "broken": "thors_hammer_broken_3d"}
LIGHTNING = "item/lightning/hammer_3d"
# The color of the head, which the thin parts of the lightning let through
HEAD = (196, 198, 202)
# Where the middle of the flying hammer is, in pixels above its entity
CENTER = (0, 4, 0)


def build(pack):
    held(pack)
    flying(pack)
    particles(pack)


# textures

def order():
    """The frames of the lightning, in the order in which they are shown. Each can be seen for 2 ticks."""
    return json.loads((JAVA / f"textures/{LIGHTNING}.png.mcmeta").read_text())["animation"]["frames"]


def solid(picture):
    """Parts of the lightning are a little transparent, which most materials of Bedrock can't show. So they get the color that is behind them."""
    picture = picture.convert("RGBA")
    behind = Image.new("RGBA", picture.size, (*HEAD, 255))
    made = Image.alpha_composite(behind, picture)
    made.putalpha(picture.getchannel("A").point(lambda alpha: 255 if alpha else 0))
    return made


def charged_icon(pack):
    """Icons can't move, so this is one moment of the lightning."""
    icon = Image.open(JAVA / "textures/item/thors_hammer.png").convert("RGBA")
    lightning = Image.open(JAVA / "textures/item/lightning/hammer.png").convert("RGBA")
    return pack.image("item/thors_hammer_charged", Image.alpha_composite(icon, lightning.crop((0, 16 * 18, 16, 16 * 19))))


def shining_frames(pack):
    """The frames of the lightning on a hammer in the hand. With their material, the less solid a pixel is, the more it shines by itself, and only what is both clear and black can't be seen."""
    source = solid(Image.open(JAVA / f"textures/{LIGHTNING}.png"))
    size, made = source.width, {}
    for i in range(source.height // size):
        frame = source.crop((0, i * size, size, (i + 1) * size))
        bright = frame.getchannel("A")
        frame.putalpha(8)
        made[f"frame_{i}"] = pack.image(f"item/lightning/hammer_3d_{i}", Image.composite(frame, Image.new("RGBA", frame.size), bright))
    return made


def block_textures(pack):
    lightning = full("thors_hammer_lightning")
    pack.terrain[lightning] = {"textures": pack.image("block/thors_hammer_lightning", solid(Image.open(JAVA / f"textures/{LIGHTNING}.png")))}
    pack.flipbooks.append({"flipbook_texture": pack.terrain[lightning]["textures"], "atlas_tile": lightning, "ticks_per_frame": 2, "frames": order(), "blend_frames": False})

    def instances(texture, method):
        plain = {"texture": texture, "render_method": method}
        return {"*": plain, "t": dict(plain), "arc": {"texture": lightning, "render_method": method, "face_dimming": False, "ambient_occlusion": 0.0}}

    for name in ("thors_hammer", "thors_hammer_broken"):
        bones = [{"name": "hammer", "pivot": [0, 0, 0], "cubes": cubes_of(name)}]
        if name == "thors_hammer":
            bones.append({"name": "lightning", "pivot": [0, 0, 0], "cubes": upside_down(cubes_of(f"../{LIGHTNING.replace('textures/', '')}"), 15.75)})
        check_size(bones)
        pack.geometry(f"blocks/{name}", f"quality_of_life.{name}_block", bones, (16, 16))
    # Lightning is clear in most places. Blocks like that can't be seen from far away, and all parts of a block have to be drawn in the same way, so only a charged one is like that
    whole, broken = (pack.block_texture(name) for name in ("thors_hammer", "thors_hammer_broken"))
    return {"whole": instances(whole, "opaque"), "charged": instances(whole, "alpha_test"), "broken": {k: v for k, v in instances(broken, "opaque").items() if k != "arc"}}


def upside_down(cubes, height):
    """Turns cubes half around the axis that goes through the front, so that the head of the hammer lies on the ground."""
    other = {"up": "down", "down": "up", "east": "west", "west": "east", "north": "north", "south": "south"}
    made = []
    for cube in cubes:
        (x, y, z), (w, h, d) = cube["origin"], cube["size"]
        cube = {**cube, "origin": [round(-x - w, 4), round(height - y - h, 4), z], "uv": {other[side]: face for side, face in cube["uv"].items()}}
        if "pivot" in cube:
            cube["pivot"] = [-cube["pivot"][0], round(height - cube["pivot"][1], 4), cube["pivot"][2]]
            cube["rotation"] = [-cube["rotation"][0], -cube["rotation"][1], cube["rotation"][2]]
        made.append(cube)
    return made


def cubes(model, middle):
    """The cubes of an item model, with its middle at a place."""
    made = []
    for cube in block_model(f"../item/{model}")[0][0]["cubes"]:
        cube = {**cube, "uv": {side: {k: v for k, v in face.items() if k != "material_instance"} for side, face in cube["uv"].items()}}
        for place in ("origin", "pivot"):
            if place in cube:
                cube[place] = [round(float(cube[place][i] + middle[i] - (0, 8, 0)[i]), 4) for i in range(3)]
        made.append(cube)
    return made


# in the hand

def held(pack):
    textures = {kind: pack.texture(f"item/{model}") for kind, model in MODELS.items()}
    frames = shining_frames(pack)
    display = json.loads((JAVA / f"models/item/{MODELS['whole']}.json").read_text())["display"]
    hand = "q.item_slot_to_bone_name(c.item_slot)"
    for kind, model in MODELS.items():
        pivot = [float(v) for v in HOOK]
        pack.geometry(f"entity/held_hammer_{kind}", f"quality_of_life.held_hammer_{kind}", [
            {"name": "hammer", "pivot": pivot, "binding": hand, "cubes": cubes(model, HOOK)},
            {"name": "lightning", "parent": "hammer", "pivot": pivot, "cubes": cubes("lightning/hammer_3d", HOOK) if kind == "whole" else []},
        ], (16, 16), visible=(3, 3, (0, 1, 0)))
    pack.resource("animations/held_hammer.animation.json", {"format_version": "1.10.0", "animations": {
        f"animation.quality_of_life.held_hammer.{name}": {"loop": True, "bones": {"hammer": moves(display[f"{name.replace('_', '')}_righthand"], name == "first_person")}} for name in ("first_person", "third_person")
    }})
    render_controllers(pack, "held_hammer", frames)
    for name, kind, charged in (("thors_hammer", "whole", False), ("thors_hammer_charged", "whole", True), ("thors_hammer_broken", "broken", False)):
        pack.resource(f"attachables/{name}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
            "identifier": full(name),
            "materials": {"default": "entity_alphatest", "shining": "entity_emissive_alpha"},
            "textures": {"default": textures[kind], **(frames if charged else {})},
            "geometry": {"default": f"geometry.quality_of_life.held_hammer_{kind}"},
            "animations": {way: f"animation.quality_of_life.held_hammer.{way}" for way in ("first_person", "third_person")},
            "scripts": {"animate": [{"first_person": "c.is_first_person"}, {"third_person": "!c.is_first_person"}]},
            "render_controllers": ["controller.render.quality_of_life.held_hammer"] + (["controller.render.quality_of_life.held_hammer_lightning"] if charged else []),
        }}})


def render_controllers(pack, name, frames, seen="1.0"):
    """One draws the hammer, the other one the lightning on it, which shines and has other pictures."""
    shown = order()
    pack.resource(f"render_controllers/{name}.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {
        f"controller.render.quality_of_life.{name}": {
            "geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"], "part_visibility": [{"*": seen}, {"lightning": False}]},
        f"controller.render.quality_of_life.{name}_lightning": {
            "arrays": {"textures": {"Array.frames": [f"Texture.frame_{i}" for i in shown]}},
            "geometry": "Geometry.default", "materials": [{"*": "Material.shining"}], "textures": [f"Array.frames[math.mod(math.floor(q.life_time * 10), {len(shown)})]"],
            "part_visibility": [{"*": False}, {"lightning": seen}]},
    }})


# in the air

def flying(pack):
    """Its head is always in front. It starts right at the eyes of whoever throws it and comes back there, where it would cover everything, so it can't be seen that close."""
    prop = {name: f"q.property('{full(name)}')" for name in ("kind", "yaw", "pitch", "still")}
    name = full("thors_hammer")
    pivot = [float(v) for v in CENTER]
    for kind, model in MODELS.items():
        pack.geometry(f"entity/flying_hammer_{kind}", f"quality_of_life.flying_hammer_{kind}", [
            {"name": "aim", "pivot": pivot},
            {"name": "hammer", "parent": "aim", "pivot": pivot, "cubes": cubes(model, CENTER)},
            {"name": "lightning", "parent": "hammer", "pivot": pivot, "cubes": cubes("lightning/hammer_3d", CENTER) if kind == "whole" else []},
        ], (16, 16), visible=(3, 3, (0, 0.5, 0)))
    pack.resource("animations/flying_hammer.animation.json", {"format_version": "1.10.0", "animations": {
        "animation.quality_of_life.flying_hammer": {"loop": True, "bones": {
            # The game may turn the whole body to where it moves
            "aim": {"rotation": [0, "-v.yaw - 90 - q.body_y_rotation", 0]},
            # It tumbles a little: 0.8 radians per tick, up to 20 degrees
            "hammer": {"rotation": [0, 0, f"v.pitch - 90 + ({prop['still']} ? 0 : math.sin(q.life_time * 916.73) * 20)"], "scale": 0.95},
        }},
    }})
    frames = {f"frame_{i}": f"textures/quality_of_life/item/lightning/hammer_3d_{i}" for i in sorted(set(order()))}
    pack.resource("render_controllers/flying_hammer.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {
        "controller.render.quality_of_life.flying_hammer": {
            "arrays": {"geometries": {"Array.shapes": ["Geometry.default", "Geometry.broken"]}, "textures": {"Array.skins": ["Texture.default", "Texture.broken"]}},
            "geometry": f"Array.shapes[{prop['kind']} == 'broken']", "materials": [{"*": "Material.default"}], "textures": [f"Array.skins[{prop['kind']} == 'broken']"],
            "part_visibility": [{"*": "v.seen"}, {"lightning": False}]},
        "controller.render.quality_of_life.flying_hammer_lightning": {
            "arrays": {"textures": {"Array.frames": [f"Texture.frame_{i}" for i in order()]}},
            "geometry": "Geometry.default", "materials": [{"*": "Material.shining"}], "textures": [f"Array.frames[math.mod(math.floor(q.life_time * 10), {len(order())})]"],
            "part_visibility": [{"*": False}, {"lightning": "v.seen"}]},
    }})
    pack.resource("entity/thors_hammer.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": name,
        "materials": {"default": "entity_alphatest", "shining": "entity_emissive_alpha"},
        "textures": {"default": pack.texture(f"item/{MODELS['whole']}"), "broken": pack.texture(f"item/{MODELS['broken']}"), **frames},
        "geometry": {"default": "geometry.quality_of_life.flying_hammer_whole", "broken": "geometry.quality_of_life.flying_hammer_broken"},
        "animations": {"fly": "animation.quality_of_life.flying_hammer"},
        "scripts": {
            "initialize": [f"v.yaw = {prop['yaw']};", f"v.pitch = {prop['pitch']};", "v.seen = 0;"],
            "pre_animation": [
                "t.part = math.min(q.delta_time * 20, 1);",
                f"v.yaw = math.lerprotate(v.yaw, {prop['yaw']}, t.part);",
                f"v.pitch = math.lerp(v.pitch, {prop['pitch']}, t.part);",
                "v.seen = q.distance_from_camera >= (q.life_time < 0.1 ? 2 : 1);",
            ],
            "animate": ["fly"],
        },
        "render_controllers": ["controller.render.quality_of_life.flying_hammer", {"controller.render.quality_of_life.flying_hammer_lightning": f"{prop['kind']} == 'charged'"}],
    }}})


# lightning and dust

FRAMES = 12
TALL = 64


def draw_strip(wide, core, sway, branches, seed):
    """Pictures of a bolt from the left side to the right one, one below the other. core is how many pixels its white middle is wide, sway how far it is off the straight line at most."""
    drawer, zoom = Bolts(1, 1, seed), 4
    strip = Image.new("RGBA", (wide, TALL * FRAMES))
    for frame in range(FRAMES):
        whole = Image.new("RGBA", (wide, TALL))
        lines = [line for line in drawer.lines(0, 0, wide, 0, core, branches)]
        flat = min(1, sway / max(abs(y) for points, _ in lines for _, y in points))
        for factor, color in HULLS:
            mask = Image.new("L", (wide * zoom, TALL * zoom))
            draw = ImageDraw.Draw(mask)
            for points, width in lines:
                places = [(x * zoom, (TALL / 2 - y * flat) * zoom) for x, y in points]
                thick = max(1, round(width * factor * zoom))
                draw.line(places, fill=255, width=thick)
                for x, y in places:
                    draw.ellipse([x - thick / 2, y - thick / 2, x + thick / 2, y + thick / 2], fill=255)
            mask = mask.resize((wide, TALL), Image.Resampling.BOX).point(lambda v, a=color[3]: v * a // 255)
            hull = Image.new("RGBA", (wide, TALL), (*color[:3], 0))
            hull.putalpha(mask)
            whole = Image.alpha_composite(whole, hull)
        strip.paste(whole, (0, TALL * frame))
    return strip


def bolt(pack, name, texture, wide, ticks, place, way, size):
    """One bolt between two places, which crackles: it has another shape in every other tick. way is the direction from one end to the other."""
    shapes = math.ceil(ticks / 2)
    particle(pack, name, texture, {
        "emitter_rate_instant": {"num_particles": 1}, "emitter_lifetime_once": {"active_time": 0.05},
        "emitter_shape_point": {},
        "particle_lifetime_expression": {"max_lifetime": ticks / 20},
        "particle_initial_speed": 0,
        **({"particle_motion_parametric": {"relative_position": place}} if place else {"particle_motion_dynamic": {}}),
        "particle_appearance_billboard": {
            "size": size, "facing_camera_mode": "lookat_direction", "direction": {"mode": "custom", "custom_direction": way},
            "uv": {"texture_width": wide, "texture_height": TALL * FRAMES, "flipbook": {
                "base_UV": [0, f"math.floor(variable.particle_random_1 * {FRAMES - shapes + .99}) * {TALL}"], "size_UV": [wide, TALL], "step_UV": [0, TALL], "frames_per_second": 10, "max_frame": shapes, "loop": False}}},
    })


def particles(pack):
    long = pack.image("particle/hammer_bolt", draw_strip(256, 4.5, 15, 1, 11))
    short = pack.image("particle/hammer_arc", draw_strip(128, 3, 24, 2, 12))
    age = "(variable.particle_age * 20)"
    # Parts of the bolt that comes out of the hammer. They begin to fade after 4 of 12 ticks.
    way = ["variable.x", "variable.y", "variable.z"]
    size = ["variable.long", f"variable.wide * (1 - math.clamp(({age} - 4) / 8, 0, 1))"]
    bolt(pack, "hammer_bolt", long, 256, 12, None, way, size)
    bolt(pack, "hammer_arc", short, 128, 12, None, way, size)
    slam(pack, short, age)
    dust(pack)


def slam(pack, texture, age, radius=5, grow=6, ticks=14):
    """Lightning over the ground. Rays leave the middle in two pieces each, and get thinner until nothing is left of them. A ring runs ahead of them."""
    grown = f"math.min({age} / {grow}, 1)"
    outer = f"({radius} * (1 - math.pow(1 - {grown}, 2)) + 0.05)"
    faded = f"math.clamp(({age} - {grow}) / {ticks - grow}, 0, 1)"
    inner, end = f"({radius * .75} * {faded})", f"({outer} * variable.far)"
    middle = f"(({inner} + {end}) / 2)"
    near = [f"variable.c * {inner}", "0.12", f"variable.s * {inner}"]
    bend = [f"variable.bc * {middle}", "variable.h", f"variable.bs * {middle}"]
    far = [f"variable.c * {end}", "0.1", f"variable.s * {end}"]
    for name, a, b in (("slam_ray_near", near, bend), ("slam_ray_far", bend, far)):
        way = [f"{b[i]} - {a[i]}" for i in range(3)]
        half = f"(({end} - {inner}) / 4)"
        bolt(pack, name, texture, 128, ticks, [f"({a[i]} + {b[i]}) / 2" for i in range(3)], way, [half, f"math.min({half} * 0.55, 0.45) * (1 - 0.75 * {faded}) + 0.03"])
    # One of 16 pieces
    part = math.pi / 16
    half = f"({outer} * {math.sin(part):.4f})"
    bolt(pack, "slam_ring", texture, 128, grow, [f"variable.c * {outer} * {math.cos(part):.4f}", 0.25, f"variable.s * {outer} * {math.cos(part):.4f}"],
         ["-variable.s", 0, "variable.c"], [half, f"{half} * 0.4 + 0.03"])


def dust(pack):
    """What a smash throws up. The one of the game only works for the mace."""
    once = {"emitter_lifetime_once": {"active_time": 0.05}}
    fall = {"particle_motion_collision": {"collision_drag": 6, "coefficient_of_restitution": 0.1, "collision_radius": 0.05}, "particle_appearance_lighting": {}}
    chips = Image.open(JAVA / "textures/block/thors_hammer.png").convert("RGBA")
    grain = Image.new("RGBA", (16, 16))
    for x in range(16):
        for y in range(16):
            light = 215 + (x * 7 + y * 13 + x * y) % 5 * 10
            grain.putpixel((x, y), (light, light, light, 255))
    bit = {"size": ["0.035 + 0.04 * variable.particle_random_1", "0.035 + 0.04 * variable.particle_random_1"], "facing_camera_mode": "lookat_xyz",
           "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(variable.particle_random_2 * 3.99) * 4", "math.floor(variable.particle_random_3 * 3.99) * 4"], "uv_size": [4, 4]}}
    # variable.count of them on a circle, or all in the middle if variable.radius is 0
    particle(pack, "slam_dust", pack.image("particle/slam_dust", grain), {
        "emitter_rate_instant": {"num_particles": "variable.count"}, **once,
        "emitter_shape_custom": {"offset": ["math.cos(variable.particle_random_4 * 360) * variable.radius + math.random(-0.6, 0.6)", 0.1, "math.sin(variable.particle_random_4 * 360) * variable.radius + math.random(-0.6, 0.6)"],
                                 "direction": ["math.random(-0.15, 0.15)", 1, "math.random(-0.15, 0.15)"]},
        "particle_initial_speed": "math.random(2, 9)",
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.8, 1.7)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, -12, 0], "linear_drag_coefficient": 0.6},
        "particle_appearance_billboard": bit, **fall,
        "particle_appearance_tinting": {"color": ["variable.color.r", "variable.color.g", "variable.color.b", 1]},
    }, material="particles_alpha")
    # Pieces of a hammer that breaks
    opaque = [(x, y) for x in range(0, chips.width, 4) for y in range(0, chips.height, 4) if all(chips.getpixel((x + i, y + j))[3] for i in range(4) for j in range(4))]
    pieces = Image.new("RGBA", (16, 16))
    for i in range(16):
        x, y = opaque[i * len(opaque) // 16]
        pieces.paste(chips.crop((x, y, x + 4, y + 4)), (i % 4 * 4, i // 4 * 4))
    particle(pack, "hammer_chips", pack.image("particle/hammer_chips", pieces), {
        "emitter_rate_instant": {"num_particles": 10}, **once,
        "emitter_shape_sphere": {"radius": 0.15, "direction": ["math.random(-0.6, 0.6)", 1, "math.random(-0.6, 0.6)"]},
        "particle_initial_speed": "math.random(1, 2.5)",
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 0.9)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, -9, 0]},
        "particle_appearance_billboard": bit, **fall,
    }, material="particles_alpha")
    # A gust of wind below somebody who leaps
    particle(pack, "leap_cloud", "textures/particle/particles", {
        "emitter_rate_instant": {"num_particles": 14}, **once,
        "emitter_shape_disc": {"offset": [0, 0.1, 0], "radius": 0.35, "direction": "outwards"},
        "particle_initial_speed": "math.random(1, 3.5)",
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 0.9)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, 0.6, 0], "linear_drag_coefficient": 3},
        "particle_appearance_billboard": {"size": ["0.16 + 0.1 * variable.particle_random_1", "0.16 + 0.1 * variable.particle_random_1"], "facing_camera_mode": "lookat_xyz", "uv": {
            "texture_width": 128, "texture_height": 128, "flipbook": {"base_UV": [56, 0], "size_UV": [8, 8], "step_UV": [-8, 0], "frames_per_second": 8, "max_frame": 8, "stretch_to_lifetime": True, "loop": False}}},
        "particle_appearance_lighting": {},
    }, material="particles_alpha")
