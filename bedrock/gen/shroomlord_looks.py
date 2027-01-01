"""How the Shroomlord, his spores and his angry mushlings look and move."""
import math

from PIL import Image

from . import shroomlord_shapes as shapes
from .lib import JAVA, NEVER_RED, NS, Model, full

# Like the enum MushroomType in Java. scripts/shroomlord/clouds.js has the same list.
KINDS = ("brown", "red", "warped", "crimson")
GLOW = {"brown": 0xFFC48A, "red": 0xFF5548, "warped": 0x3EFFE6, "crimson": 0xFF7A1C, "green": 0x7CC83A}
SPOTS = 0xFFB45A
EYES, ANGRY_EYES = 0xFFD76A, 0xFF3A1A
# The spore is a little lighter than the mist around it
HEAT = 0.45
ACT = {name: number for number, name in enumerate(("none", *shapes.ACTS))}
# Draws a layer that shines in the dark over a mob, as see-through as the render controller says
SHINING = "warden_bioluminescent_layer"


def rgb(color):
    return color >> 16 & 255, color >> 8 & 255, color & 255


def mixed(part, a, b):
    return tuple(round(x + (y - x) * part) for x, y in zip(rgb(a), rgb(b)))


def tinted(pack, source, color, target):
    """A texture of Java in a color. Java colors the picture while it draws it, Bedrock needs one for every color."""
    picture = Image.open(JAVA / "textures" / f"{source}.png").convert("RGBA")
    channels = picture.split()
    made = Image.merge("RGBA", [channel.point([round(i * part / 255) for i in range(256)]) for channel, part in zip(channels[:3], color)] + [channels[3]])
    return pack.image(target, made)


def controller(pack, name, parts):
    pack.resource(f"render_controllers/{name}.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {f"controller.render.{NS}.{key}": value for key, value in parts.items()}})


def animations(pack, name, parts):
    pack.resource(f"animations/{name}.animation.json", {"format_version": "1.10.0", "animations": {f"animation.{NS}.{name}.{key}": value for key, value in parts.items()}})


def client(pack, name, description, egg=None):
    if egg:
        description["spawn_egg"] = {"texture": egg}
        pack.name(f"item.spawn_egg.entity.{full(name)}.name", pack.java_name("item", f"{name}_spawn_egg"))
    pack.resource(f"entity/{name}.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {"identifier": full(name), **description}}})
    pack.name(f"entity.{full(name)}.name", pack.java_name("entity", name))


def white(alpha):
    return {"r": 1, "g": 1, "b": 1, "a": alpha}


def lord(pack):
    bones = shapes.model().bones()
    # Spores come out of the top of his cap, a bit below its tip
    next(bone for bone in bones if bone["name"] == "cap")["locators"] = {"cap": [0, 60, 0]}
    pack.geometry("entity/shroomlord", f"{NS}.shroomlord", bones, (256, 256), (7, 7, (0, 2, 0)))
    animations(pack, "shroomlord", {"breathe": shapes.breathing(), "walk": shapes.walking(), "look": shapes.looking(), **{act: shapes.baked(act) for act in shapes.ACTS}})
    # Every act is a state, so its animation starts when he starts it. He comes out of the ground where he went in, without a jump in between.
    states = {"none": {"transitions": [{act: f"q.property('{NS}:act') == {ACT[act]}"} for act in shapes.ACTS]}}
    for act in shapes.ACTS:
        states[act] = {"animations": [act], "transitions": [{"none": f"q.property('{NS}:act') == 0"}] + [{other: f"q.property('{NS}:act') == {ACT[other]}"} for other in shapes.ACTS if other != act]}
        if act not in ("sinking", "dying"):
            states[act]["blend_transition"] = 0.1
    dust = {"calm": ("shroomlord_dust", f"q.property('{NS}:angry')", "angry"), "angry": ("shroomlord_angry_dust", f"!q.property('{NS}:angry')", "calm")}
    resting = f"q.property('{NS}:act') == {ACT['none']} || q.property('{NS}:act') == {ACT['smashing']} || q.property('{NS}:act') == {ACT['shooting']} || q.property('{NS}:act') == {ACT['calling']}"
    pack.resource("animation_controllers/shroomlord.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {
        f"controller.animation.{NS}.shroomlord.act": {"initial_state": "none", "states": states},
        f"controller.animation.{NS}.shroomlord.dust": {"initial_state": "none", "states": {
            "none": {"transitions": [{"calm": resting}]},
            **{name: {"particle_effects": [{"effect": effect, "locator": "cap"}], "transitions": [{"none": f"!({resting})"}, {other: change}]} for name, (effect, change, other) in dust.items()},
        }},
    }})
    textures = {"default": pack.texture("entity/shroomlord/shroomlord"),
                "eyes": tinted(pack, "entity/shroomlord/eyes", rgb(EYES), "entity/shroomlord/eyes_calm"),
                "angry_eyes": tinted(pack, "entity/shroomlord/eyes", mixed(0.55, EYES, ANGRY_EYES), "entity/shroomlord/eyes_angry"),
                "spots": tinted(pack, "entity/shroomlord/spores", rgb(SPOTS), "entity/shroomlord/spots")}
    for kind, color in GLOW.items():
        textures[kind] = tinted(pack, "entity/shroomlord/spores", rgb(color), f"entity/shroomlord/spots_{kind}")
    # Before he begins to come out of the ground, and when he has fallen apart
    hidden = {"part_visibility": [{"*": f"!(v.act == {ACT['awakening']} && v.time < 3) && !(v.act == {ACT['dying']} && v.time > {shapes.ACTS['dying'] - 0.5})"}]}
    shining = {"geometry": "Geometry.default", "materials": [{"*": "Material.shining"}], "ignore_lighting": True, **hidden}
    controller(pack, "shroomlord", {
        "shroomlord": {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"], **hidden},
        "shroomlord.spots": {**shining, "textures": ["Texture.spots"], "color": white("v.glow * (1 - v.colored)")},
        "shroomlord.swelling": {**shining, "arrays": {"textures": {"Array.kinds": [f"Texture.{kind}" for kind in GLOW]}},
                                "textures": [f"Array.kinds[q.property('{NS}:kind')]"], "color": white("v.glow * v.colored")},
        "shroomlord.eyes": {**shining, "arrays": {"textures": {"Array.eyes": ["Texture.eyes", "Texture.angry_eyes"]}}, "textures": ["Array.eyes[v.anger > 0.5]"], "color": white("v.life")},
    })

    def during(act, value, otherwise="0"):
        return f"(v.act == {ACT[act]} ? {value} : {otherwise})"

    swell, burst = shapes.SWELL_TICK, shapes.BURST_TICK
    glowing = [
        "v.life = " + during("dying", "1 - math.clamp((v.time - 14) / 10, 0, 1)", "1") + ";",
        # As bright as the sky is. There is no way to ask for the light of a cave.
        "v.day = math.clamp(0.64 - 1.2 * math.cos(q.time_of_day * 360), 0.27, 1);",
        "v.pulse = 0.08 * math.lerp(math.sin(v.age * 4.584), math.sin(v.age * 14.324), v.anger) + 0.12 * v.anger;",
        "v.glow = v.life * (math.lerp(0.6, 0.22, v.day) + v.pulse);",
        "v.glow = " + during("calling", f"math.lerp(v.glow, 1, math.clamp(math.min(v.time, {shapes.ACTS['calling']} - v.time) / {shapes.CALL_TICK}, 0, 1))", "v.glow") + ";",
        "v.swelling = " + during("charging", f"math.min(1, v.time / {shapes.ACTS['charging']})", during(
            "shooting", f"math.max(0, 1 - v.time / {shapes.ACTS['shooting']})", during(
                "bursting", f"math.clamp(math.min((v.time - {swell}) / {burst - swell}, ({shapes.ACTS['bursting']} - v.time) / 10), 0, 1)"))) + ";",
        f"v.glow = math.clamp(v.swelling > 0 ? math.lerp(v.glow, 0.88 + 0.12 * math.sin(v.time * {1.8 * shapes.DEGREE:.2f}), v.swelling) : v.glow, 0, 1);",
        "v.colored = math.min(1, 2.5 * v.swelling);",
    ]
    client(pack, "shroomlord", {
        "materials": {"default": "entity_alphatest", "shining": SHINING},
        "textures": textures,
        "geometry": {"default": f"geometry.{NS}.shroomlord"},
        "render_controllers": [f"controller.render.{NS}.shroomlord", f"controller.render.{NS}.shroomlord.spots", f"controller.render.{NS}.shroomlord.swelling", f"controller.render.{NS}.shroomlord.eyes"],
        "animations": {"act": f"controller.animation.{NS}.shroomlord.act", "dust": f"controller.animation.{NS}.shroomlord.dust",
                       **{name: f"animation.{NS}.shroomlord.{name}" for name in ("breathe", "walk", "look", *shapes.ACTS)}},
        "particle_effects": {"shroomlord_dust": f"{NS}:shroomlord_dust", "shroomlord_angry_dust": f"{NS}:shroomlord_angry_dust"},
        "scripts": {
            "initialize": shapes.SETUP,
            "pre_animation": shapes.EVERY_FRAME + glowing,
            "animate": [{"breathe": f"v.act != {ACT['dying']}"}, {"walk": f"v.act != {ACT['dying']}"}, {"look": f"v.act != {ACT['dying']}"}, "act", "dust"],
            "should_update_bones_and_effects_offscreen": "1.0",
        },
    }, pack.icon("shroomlord_spawn_egg"))


def spore(pack):
    """A round spore with little thorns all over it, in a mist of round discs that cross in the middle."""
    eighth, half = math.pi / 4, math.pi / 2
    middle = (0, 20, 0)
    core = [(0, 0, -2.5, -2.5, -2.5, 5, 5, 5)]
    thorns = [(20, 0, -0.5, -4.5, -0.5, 1, 9, 1)]
    model = Model().part("spore", at=middle).part("core", "spore", boxes=core).part("turned", "spore", turn=(eighth, eighth, 0), boxes=core)
    for name, turn in (("thorns_y", (0, 0, 0)), ("thorns_x", (0, 0, half)), ("thorns_z", (half, 0, 0))):
        model.part(name, "spore", turn=turn, boxes=thorns)
    bones = model.bones()
    bones[0]["locators"] = {"middle": [0, 4, 0]}
    pack.geometry("entity/shroomlord_spore", f"{NS}.shroomlord_spore", bones, (64, 32), (2, 2, (0, 0.25, 0)))
    mist = Model().part("mist", at=middle).part("outer", "mist").part("inner", "mist", turn=(eighth, eighth, 0))
    for group, box in (("outer", (0, 12, -7, -7, 0, 14, 14, 0)), ("inner", (28, 12, -6, -6, 0, 12, 12, 0))):
        for name, turn in (("z", (0, 0, 0)), ("x", (0, half, 0)), ("y", (half, 0, 0))):
            mist.part(f"{group}_{name}", group, turn=turn, boxes=[box])
    pack.geometry("entity/shroomlord_spore_mist", f"{NS}.shroomlord_spore_mist", mist.bones(), (64, 32), (2, 2, (0, 0.25, 0)))

    def spin(turn, factor=1.0):
        return f"q.life_time * {factor * turn * 20 * shapes.DEGREE:.2f}"

    beat = f"1 + 0.12 * math.sin(q.life_time * {0.9 * 20 * shapes.DEGREE:.2f})"
    animations(pack, "shroomlord_spore", {"spin": {"loop": True, "bones": {
        "spore": {"rotation": [spin(0.31), spin(0.43), 0], "scale": beat},
        "mist": {"rotation": [spin(0.31, -0.6), spin(0.43, -0.6), 0], "scale": f"1 + 0.12 * math.sin(q.life_time * {-0.6 * 0.9 * 20 * shapes.DEGREE:.2f})"},
        # Twice as fast, because the others turn it along
        "inner": {"rotation": [spin(0.62, 0.6), spin(0.86, 0.6), 0]},
    }}})
    textures = {}
    for kind in KINDS:
        textures[kind] = tinted(pack, "entity/shroomlord/spore", mixed(HEAT, GLOW[kind], 0xFFFFFF), f"entity/shroomlord/spore_{kind}")
        textures[f"{kind}_mist"] = tinted(pack, "entity/shroomlord/spore", rgb(GLOW[kind]), f"entity/shroomlord/mist_{kind}")
    kind = f"[q.property('{NS}:kind')]"
    controller(pack, "shroomlord_spore", {
        "shroomlord_spore": {"arrays": {"textures": {"Array.kinds": [f"Texture.{name}" for name in KINDS]}}, "geometry": "Geometry.default", "materials": [{"*": "Material.default"}],
                             "textures": [f"Array.kinds{kind}"], "ignore_lighting": True, **NEVER_RED},
        "shroomlord_spore.mist": {"arrays": {"textures": {"Array.kinds": [f"Texture.{name}_mist" for name in KINDS]}}, "geometry": "Geometry.mist", "materials": [{"*": "Material.mist"}],
                                  "textures": [f"Array.kinds{kind}"], "ignore_lighting": True, "color": white(1), **NEVER_RED},
    })
    client(pack, "shroomlord_spore", {
        "materials": {"default": "entity_alphatest", "mist": SHINING},
        "textures": textures,
        "geometry": {"default": f"geometry.{NS}.shroomlord_spore", "mist": f"geometry.{NS}.shroomlord_spore_mist"},
        "render_controllers": [f"controller.render.{NS}.shroomlord_spore", f"controller.render.{NS}.shroomlord_spore.mist"],
        "animations": {"spin": f"animation.{NS}.shroomlord_spore.spin", "trail": f"controller.animation.{NS}.shroomlord_spore.trail"},
        "particle_effects": {"trail": f"{NS}:shroomlord_trail"},
        "scripts": {"animate": ["spin", "trail"]},
    })
    pack.resource("animation_controllers/shroomlord_spore.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {
        f"controller.animation.{NS}.shroomlord_spore.trail": {"initial_state": "new", "states": {
            "new": {"transitions": [{"flying": "1"}]},
            "flying": {"particle_effects": [{"effect": "trail", "locator": "middle", "pre_effect_script": f"v.kind = q.property('{NS}:kind');"}]},
        }},
    }})


def mushlings(pack):
    """The same as any other mushling, but with an angry look, and they grow and wither."""
    foot = [(24, 0, -1, 0, -1.5, 2, 2, 3)]
    model = (Model().part("root", at=(0, 24, 0)).part("stem", "root", at=(0, -9, 0), boxes=[(0, 0, -3, 0, -3, 6, 7, 6)])
             .part("cap", "root", at=(0, -9, 0), boxes=[(0, 16, -5, -4, -5, 10, 4, 10), (0, 32, -4, -6, -4, 8, 2, 8)])
             .part("left_foot", "root", at=(1.6, -2, 0), boxes=foot).part("right_foot", "root", at=(-1.6, -2, 0), boxes=foot))
    pack.geometry("entity/angry_mushling", f"{NS}.angry_mushling", model.bones(), (64, 64), (2, 2, (0, 0.5, 0)))
    step = f"q.modified_distance_moved * {0.9 * shapes.DEGREE:.3f}"
    amount = "math.min(q.modified_move_speed, 1)"
    swing = f"{1.2 * shapes.DEGREE:.2f} * {amount}"
    wide = "v.grown * (0.6 + 0.4 * v.grown) * (0.4 + 0.6 * v.left)"
    animations(pack, "angry_mushling", {
        "walk": {"loop": True, "bones": {
            "left_foot": {"rotation": [f"math.cos({step}) * {swing}", 0, 0]},
            "right_foot": {"rotation": [f"-math.cos({step}) * {swing}", 0, 0]},
            "cap": {"rotation": [0, 0, f"math.sin({step}) * {0.12 * shapes.DEGREE:.2f} * {amount}"]},
        }},
        # Shoots up a little too high and becomes wide last, bows when it hits somebody, and shrivels in the end
        "live": {"loop": True, "bones": {"root": {
            "rotation": [f"8 * {amount} + 40 * math.sin(180 * math.max(0, v.attack_time))", 0, 0],
            "scale": [wide, f"math.sin(v.grown * {2.1 * shapes.DEGREE:.2f}) / {math.sin(2.1):.4f} * v.left", wide],
        }}},
    })
    withering = {"r": "v.withered > 0 ? 0.48 : this", "g": "v.withered > 0 ? 0.42 : this", "b": "v.withered > 0 ? 0.35 : this", "a": "v.withered > 0 ? 0.65 * v.withered : this"}
    controller(pack, "angry_mushling", {
        "angry_mushling": {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"], "overlay_color": withering},
        "angry_mushling.eyes": {"geometry": "Geometry.default", "materials": [{"*": "Material.shining"}], "textures": ["Texture.eyes"], "ignore_lighting": True, "color": white("1 - v.withered")},
    })
    for kind in KINDS:
        client(pack, f"angry_{kind}_mushling", {
            "materials": {"default": "entity_alphatest", "shining": SHINING},
            "textures": {"default": pack.texture(f"entity/mushling/{kind}"), "eyes": pack.texture("entity/mushling/angry")},
            "geometry": {"default": f"geometry.{NS}.angry_mushling"},
            "render_controllers": [f"controller.render.{NS}.angry_mushling", f"controller.render.{NS}.angry_mushling.eyes"],
            "animations": {"walk": f"animation.{NS}.angry_mushling.walk", "live": f"animation.{NS}.angry_mushling.live"},
            "scripts": {
                "initialize": ["v.withering = -1;", "v.withered = 0;", "v.left = 1;", "v.grown = 0.02;"],
                "pre_animation": [
                    f"v.grown = q.property('{NS}:grown') ? 1 : math.clamp(q.life_time * 20 / 16, 0.02, 1);",
                    f"v.withering = q.property('{NS}:withering') ? (v.withering < 0 ? q.life_time : v.withering) : -1;",
                    "v.withered = v.withering < 0 ? 0 : math.clamp(q.life_time - v.withering, 0, 0.98);",
                    "v.left = 1 - v.withered * v.withered;",
                ],
                "animate": ["walk", "live"],
            },
        })


def build(pack):
    lord(pack)
    spore(pack)
    mushlings(pack)
