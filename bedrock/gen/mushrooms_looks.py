"""Models, pictures, movements and particles of the area mushrooms."""
import json
import math

from .lib import JAVA, NEVER_RED, NS, full

# The bones of a player that something worn or held hangs on. Bedrock moves bones of the same name together with the player.
SKELETON = [
    {"name": "root", "pivot": [0, 0, 0]},
    {"name": "waist", "parent": "root", "pivot": [0, 12, 0]},
    {"name": "body", "parent": "waist", "pivot": [0, 24, 0]},
    {"name": "head", "parent": "body", "pivot": [0, 24, 0]},
    {"name": "rightArm", "parent": "body", "pivot": [-5, 22, 0]},
    {"name": "rightItem", "parent": "rightArm", "pivot": [-6, 15, 1]},
]
HAND = (-6, 15, 1)
IN_HAND = "c.item_slot == 'main_hand' || c.item_slot == 'off_hand'"


def item_model(name):
    return json.loads((JAVA / f"models/item/{name}.json").read_text())["elements"]


def cubes(elements, scale, center, pixels):
    """Cubes of a Java item model, as large as scale says, with the middle of the item at center. pixels: how many pixels of the texture one unit of the Java model has."""
    made = []
    for element in elements:
        a, b = element["from"], element["to"]
        faces = {}
        for side, face in element["faces"].items():
            u0, v0, u1, v1 = (value * pixels for value in face["uv"])
            # Bedrock looks at the top and the bottom from the other end
            faces[side] = {"uv": [u1, v1], "uv_size": [u0 - u1, v0 - v1]} if side in ("up", "down") else {"uv": [u0, v0], "uv_size": [u1 - u0, v1 - v0]}
        made.append({
            "origin": [round(center[0] + (8 - b[0]) * scale, 4), round(center[1] + (a[1] - 8) * scale, 4), round(center[2] + (a[2] - 8) * scale, 4)],
            "size": [round((b[i] - a[i]) * scale, 4) for i in range(3)], "uv": faces})
    return made


# balls

def ball_models(pack):
    """All four balls have the same shape. One model flies, the other one is held."""
    shape = item_model("brown_spore_ball_3d")
    for kind in ("red", "warped", "crimson"):
        if json.dumps(item_model(f"{kind}_spore_ball_3d")).replace(kind, "brown") != json.dumps(shape):
            raise ValueError(f"the ball of {kind} spores has a model of its own")
    middle = [0, 2.4, 0]
    pack.geometry("entity/spore_ball", f"{NS}.spore_ball", [
        {"name": "turning", "pivot": middle},
        {"name": "ball", "parent": "turning", "pivot": middle, "cubes": cubes(shape, .6, middle, 1)},
    ], (16, 16), (1, 1, (0, .25, 0)))
    pack.geometry("entity/spore_ball_held", f"{NS}.spore_ball_held",
                  SKELETON + [{"name": "ball", "parent": "rightItem", "pivot": list(HAND), "cubes": cubes(shape, 1, HAND, 1)}], (16, 16), (3, 3, (0, 1.5, 0)))
    pack.resource("render_controllers/spore_ball.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {f"controller.render.{NS}.spore_ball": {
        "geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"], **NEVER_RED}}})
    pack.resource("animations/spore_ball.animation.json", {
        "format_version": "1.10.0",
        "animations": {
            # the same turns as in BallRenderer
            f"animation.{NS}.spore_ball.fly": {
                "loop": True,
                "bones": {
                    "turning": {"rotation": [0, "-query.life_time * 480", 0]},
                    "ball": {"rotation": ["-query.life_time * 336", 0, 0]},
                },
            },
            # the same place and angle as in the Java game, counted from the hand of the player
            f"animation.{NS}.spore_ball.hold": {
                "loop": True, "bones": {"ball": {"position": [0, -3, -5], "rotation": [71.75, -17.39, -42.19], "scale": .45}}},
            f"animation.{NS}.spore_ball.hold_first_person": {
                "loop": True, "bones": {"ball": {"position": [-4.1, 2.85, -3], "rotation": [44.12, 46.76, -97.95], "scale": .5}}},
        },
    })


def ball(pack, kind):
    name = f"{kind}_spore_ball"
    texture = pack.texture(f"item/{name}_3d")
    pack.resource(f"entity/{name}.entity.json", {
        "format_version": "1.10.0",
        "minecraft:client_entity": {
            "description": {
                "identifier": full(name),
                "materials": {"default": "entity_alphatest"},
                "textures": {"default": texture},
                "geometry": {"default": f"geometry.{NS}.spore_ball"},
                "animations": {"fly": f"animation.{NS}.spore_ball.fly"},
                "scripts": {"animate": ["fly"]},
                "render_controllers": [f"controller.render.{NS}.spore_ball"],
            },
        },
    })
    attachable(pack, name, texture, f"geometry.{NS}.spore_ball_held", {
        "hold": f"animation.{NS}.spore_ball.hold", "hold_first_person": f"animation.{NS}.spore_ball.hold_first_person",
    }, [{"hold": "!c.is_first_person"}, {"hold_first_person": "c.is_first_person"}])


def attachable(pack, name, texture, geometry, animations, animate):
    pack.resource(f"attachables/{name}.json", {
        "format_version": "1.10.0",
        "minecraft:attachable": {
            "description": {
                "identifier": full(name),
                "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
                "textures": {"default": texture, "enchanted": "textures/misc/enchanted_item_glint"},
                "geometry": {"default": geometry},
                "animations": animations,
                "scripts": {"animate": animate},
                "render_controllers": ["controller.render.item_default"],
            },
        },
    })


# caps

def cap_model(pack):
    """A cap on a head is .625 as large as the item, like every item that Java puts on a head. In a hand it is smaller. Nobody sees the one on the own head."""
    shape = item_model("brown_mushroom_cap")
    pack.geometry("entity/mushroom_cap", f"{NS}.mushroom_cap", SKELETON + [
        {"name": "worn", "parent": "head", "pivot": [0, 24, 0], "cubes": cubes(shape, .625, (0, 28, 0), 2)},
        {"name": "held", "parent": "rightItem", "pivot": list(HAND), "cubes": cubes(shape, 1, HAND, 2)},
    ], (32, 32), (3, 3, (0, 1.5, 0)))
    pack.resource("animations/mushroom_cap.animation.json", {
        "format_version": "1.10.0",
        "animations": {
            f"animation.{NS}.mushroom_cap.place": {
                "loop": True, "bones": {"worn": {"scale": f"{IN_HAND} || c.is_first_person ? 0 : 1"}, "held": {"scale": f"{IN_HAND} ? (c.is_first_person ? .35 : .3) : 0"}}},
            f"animation.{NS}.mushroom_cap.hold": {
                "loop": True, "bones": {"held": {"position": [0, -3, -2], "rotation": [20.75, -43.08, -14.51]}}},
            f"animation.{NS}.mushroom_cap.hold_first_person": {
                "loop": True, "bones": {"held": {"position": [-1.85, 4.97, -1.32], "rotation": [35.7, 35.2, -110.69]}}},
        },
    })


def cap(pack, kind):
    name = f"{kind}_mushroom_cap"
    attachable(pack, name, pack.texture(f"item/{name}"), f"geometry.{NS}.mushroom_cap", {
        "offset": "animation.armor.helmet.offset",
        "place": f"animation.{NS}.mushroom_cap.place",
        "hold": f"animation.{NS}.mushroom_cap.hold", "hold_first_person": f"animation.{NS}.mushroom_cap.hold_first_person",
    }, ["offset", "place", {"hold": "!c.is_first_person"}, {"hold_first_person": "c.is_first_person"}])


def cap_icon(pack, kind, size=64):
    """Bedrock has only flat icons, so this is a picture of the model, seen like in the inventory of Java."""
    from PIL import Image
    name = f"{kind}_mushroom_cap"
    model = json.loads((JAVA / f"models/item/{name}.json").read_text())
    view = model["display"]["gui"]
    texture = Image.open(JAVA / f"textures/item/{name}.png").convert("RGBA")
    tilt, yaw = (math.radians(angle) for angle in view["rotation"][:2])
    scale = view["scale"][0] * size / 16

    def see(point):
        """Right, down and towards the viewer, in pixels of the icon."""
        x, y, z = (point[i] - 8 for i in range(3))
        x, z = x * math.cos(yaw) + z * math.sin(yaw), z * math.cos(yaw) - x * math.sin(yaw)
        y, z = y * math.cos(tilt) - z * math.sin(tilt), y * math.sin(tilt) + z * math.cos(tilt)
        return size / 2 + x * scale, size / 2 - y * scale - view["translation"][1] * size / 16, z * scale

    icon = Image.new("RGBA", (size, size))
    depth = [[-math.inf] * size for _ in range(size)]
    for element in model["elements"]:
        (x0, y0, z0), (x1, y1, z1) = element["from"], element["to"]
        # the three sides that can be seen: where the first pixel of the texture is, the end of its first row, and the start of its last row
        for side, corners, light in (("up", ((x0, y1, z0), (x1, y1, z0), (x0, y1, z1)), 1),
                                     ("east", ((x1, y1, z1), (x1, y1, z0), (x1, y0, z1)), .8),
                                     ("north", ((x1, y1, z0), (x0, y1, z0), (x1, y0, z0)), .6)):
            a, b, c = (see(corner) for corner in corners)
            across, down = [b[i] - a[i] for i in range(3)], [c[i] - a[i] for i in range(3)]
            area = across[0] * down[1] - across[1] * down[0]
            u0, v0, u1, v1 = (value * texture.width / 16 for value in element["faces"][side]["uv"])
            for py in range(size):
                for px in range(size):
                    dx, dy = px + .5 - a[0], py + .5 - a[1]
                    u, v = (dx * down[1] - dy * down[0]) / area, (across[0] * dy - across[1] * dx) / area
                    near = a[2] + u * across[2] + v * down[2]
                    if 0 <= u < 1 and 0 <= v < 1 and near > depth[py][px]:
                        color = texture.getpixel((int(u0 + u * (u1 - u0)), int(v0 + v * (v1 - v0))))
                        depth[py][px] = near
                        icon.putpixel((px, py), (*(round(part * light) for part in color[:3]), color[3]))
    return pack.image(f"item/{name}_icon", icon)


# particles

DOTS = {"texture_width": 128, "texture_height": 128}
# a speck that gets smaller until it is gone
VANISHING = {**DOTS, "uv": [0, 0], "uv_size": [1, 1], "flipbook": {
    "base_UV": [56, 0], "size_UV": [8, 8], "step_UV": [-8, 0], "frames_per_second": 8, "max_frame": 8, "stretch_to_lifetime": True}}


def spread(width):
    """A random distance that is mostly small, like the gaussian ones of Java."""
    return f"(Math.random(-1, 1) + Math.random(-1, 1) + Math.random(-1, 1)) * {width}"


def effect(pack, name, count, offset, size, uv, color, life, speed, motion, texture="textures/particle/particles", **more):
    pack.resource(f"particles/{name}.json", {
        "format_version": "1.10.0",
        "particle_effect": {
            "description": {"identifier": full(name), "basic_render_parameters": {"material": "particles_alpha", "texture": texture}},
            "components": {
                "minecraft:emitter_rate_instant": {"num_particles": count},
                "minecraft:emitter_lifetime_once": {"active_time": 1},
                "minecraft:emitter_shape_custom": {"offset": offset},
                "minecraft:particle_initial_speed": speed,
                "minecraft:particle_lifetime_expression": {"max_lifetime": life},
                "minecraft:particle_motion_dynamic": motion,
                "minecraft:particle_appearance_billboard": {"size": [size, size], "facing_camera_mode": "lookat_xyz", "uv": uv},
                "minecraft:particle_appearance_tinting": {"color": color},
                "minecraft:particle_appearance_lighting": {},
                **more,
            },
        },
    })


def particles(pack, types):
    """The same numbers, sizes, colors and speeds as the particles that the Java mod sends."""
    for kind, about in types.items():
        red, green, blue = (round((about["color"] >> shift & 255) / 255, 4) for shift in (16, 8, 0))
        # every speck has a slightly different shade
        shade = "(variable.particle_random_2 * 0.4 + 0.6)"
        color = [f"{part} * (variable.particle_random_{i} * 0.2 + 0.8) * {shade}" for part, i in ((red, 1), (green, 3), (blue, 4))] + [1]
        dust = {
            "size": "variable.particle_random_1 * 0.12 + 0.12", "uv": VANISHING, "color": color, "life": "0.64 / (variable.particle_random_3 * 0.8 + 0.2)",
            "speed": ["Math.random(-0.25, 0.25)", "Math.random(-0.05, 0.45)", "Math.random(-0.25, 0.25)"], "motion": {"linear_drag_coefficient": .8},
        }
        effect(pack, f"{kind}_spore_puff", 40, [spread(.4), f"0.4 + {spread(.3)}", spread(.4)], **dust)
        around = "Math.floor(variable.particle_random_4 * 24) * 15"
        effect(pack, f"{kind}_spore_ring", 64, [f"Math.cos({around}) * 1.3 + {spread(.05)}", f"0.15 + {spread(.05)}", f"Math.sin({around}) * 1.3 + {spread(.05)}"], **dust)
        effect(pack, f"{kind}_mushroom_bits", 30, [spread(.2), f"0.2 + {spread(.2)}", spread(.2)], "variable.particle_random_1 * 0.05 + 0.05", {
            "texture_width": 16, "texture_height": 16, "uv": ["Math.floor(variable.particle_random_2 * 12)", "Math.floor(variable.particle_random_3 * 12)"], "uv_size": [4, 4],
        }, [.6, .6, .6, 1], "0.2 / (variable.particle_random_4 * 0.9 + 0.1)", ["Math.random(-2, 2)", "Math.random(0, 4)", "Math.random(-2, 2)"],
               {"linear_acceleration": [0, -16, 0], "linear_drag_coefficient": .4}, texture=f"textures/blocks/{'mushroom_' + kind if kind in ('brown', 'red') else kind + '_fungus'}",
               **{"minecraft:particle_motion_collision": {"collision_radius": .05, "collision_drag": 5, "coefficient_of_restitution": .1}})
    grey = "variable.particle_random_3 * 0.3 + 0.7"
    effect(pack, "spore_poof", 8, [spread(.2), f"0.2 + {spread(.1)}", spread(.2)], "variable.particle_random_1 * variable.particle_random_2 * 0.6 + 0.1", VANISHING,
           [grey, grey, grey, 1], "0.8 / (variable.particle_random_4 * 0.8 + 0.2) + 0.1", [f"Math.random(-1, 1) + {spread(1)}", f"Math.random(-1, 1) + {spread(1)}", f"Math.random(-1, 1) + {spread(1)}"],
           {"linear_acceleration": [0, 1.6, 0], "linear_drag_coefficient": 2.1})
    effect(pack, "spore_growth", 60, [spread(2.5), f"0.5 + {spread(.5)}", spread(2.5)], "(variable.particle_random_1 * 0.1 + 0.1) * (variable.particle_random_2 * 0.6 + 0.5)",
           {**DOTS, "uv": [16, 40], "uv_size": [8, 8]}, [1, 1, 1, 1], "1 / (variable.particle_random_3 * 0.8 + 0.2)", ["Math.random(-0.05, 0.05)", "Math.random(0, 0.08)", "Math.random(-0.05, 0.05)"], {})
    effect(pack, "crimson_growth", 80, [spread(2.5), f"1 + {spread(1)}", spread(2.5)], "(variable.particle_random_1 * 0.1 + 0.1) * (variable.particle_random_2 * 0.6 + 0.6)",
           {**DOTS, "uv": [0, 0], "uv_size": [8, 8]}, [.9, .4, .5, 1], "0.8 / (variable.particle_random_3 * 0.8 + 0.2)", ["Math.random(-0.02, 0.02)", "Math.random(-0.02, 0.02)", "Math.random(-0.02, 0.02)"], {})
