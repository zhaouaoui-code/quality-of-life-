"""The pan in the hand of a player, how they pan with it, and the water around it.

One scoop is the movement in pose(): into the river, up again full of wet sand, three and a half times round, and a look at what is left.
The player model moves by an animation that scripts/coffee/scoop.js plays. How much sand is left is shown by the model in the hand, which has to know how far the scoop is, see CLOCK.
"""
import math

import numpy as np
from PIL import Image

from .dynamite_held import FLIP, HOOK, ITEM_BONE, ON_HAND, bone, join, moves, turn
from .hammer_poses import ARM_IN_VIEW, HEAD, LEFT, LOOK, RIGHT, USING, as_bone, back, either, number, only_outside, smooth, sum_of, text, times
from .lib import JAVA, block_model, full
from .lightning_looks import particle

# In ticks, as in scripts/coffee/scoop.js
SCOOP, FULL, SWIRL, FIND = 50, 7, 16, 45
ROUNDS = 3.5
# How much of the swirling is over when there is less sand in it
LESS = {4: .28, 3: .55, 2: .8}
# The right hand in DISPLAY, in the own view and in that of others
VIEW, HAND = "firstperson_righthand", "thirdperson_righthand"

# From where somebody looks into the pan, in radians, and where it is in front of their eyes, in blocks
YAW, PITCH = .35, .78
IN_FRONT = np.array([0, -.2, -.76])
# The same as others see it, in pixels above the feet, and how much of the way down to the water it goes.
# bows: how far they bend forward to dip it in, and bent: to swirl it, in degrees. scripts/coffee/scoop.js picks one of them by how deep they stand in the water.
WAYS = {
    "": {"place": np.array([0, 13.0, -10.5]), "deep": .74, "bows": 74, "bent": 16},
    "_wading": {"place": np.array([0, 20.0, -11.0]), "deep": .6, "bows": 38, "bent": 8},
    "_swimming": {"place": np.array([0, 24.5, -9.5]), "deep": .45, "bows": 16, "bent": 0},
}
HIPS = np.array([0, 12.0, 0])
# The arms are held like this otherwise
HANGING = np.array([-18.0, 0, 0])

# The player tells it with a variable that the game has for spears, because only that one can be seen by the things in the hand. Everybody sees it.
# Should that not work, the one who pans still knows it from a cooldown.
CLOCK = "v.tp_melee_spear_attack_attachable_position_z"
RUNNING, OVER = 1000, 2000
TURNS, SHINES = "quality_of_life.scoop", "quality_of_life.scoop_find"


def build(pack, looks):
    """looks: what is in each pan, as a list of (model, place)."""
    poses(pack)
    held(pack, looks)
    particles(pack)


# the movement

def pose(t):
    """Where the pan is: how high, sideways, forward, and how it is tilted, forward and sideways. The same numbers as in Java, in pixels and radians."""
    if t < FULL:
        k = smooth(t / FULL)
        return -11.5 * k + 4 * (1 - k), 0, -3 * k, .62 * k, 0
    if t < SWIRL:
        k = smooth((t - FULL) / (SWIRL - FULL))
        return -11.5 * (1 - k) + k, 0, -3 * (1 - k), .62 * (1 - k) + .05 * k, 0
    if t < 44:
        u = (t - SWIRL) / 28
        a, s = u * math.tau * ROUNDS, smooth(u * 6) * smooth((1 - u) * 6)
        return 1 + .35 * math.sin(a * 2) * s, 1.5 * math.cos(a) * s, 1.5 * math.sin(a) * s, .16 * math.sin(a) * s + .06, .18 * math.cos(a) * s
    k = smooth((t - 44) / 5)
    return 1 + 1.2 * k, 0, 2 * k, .06 + .3 * k, 0


def bow(way, t):
    """How far somebody bends forward."""
    dips = smooth(t / FULL) if t < FULL else 1 - smooth((t - FULL) / (SWIRL - FULL))
    return way["bent"] + (way["bows"] - way["bent"]) * dips


def axis_angle(matrix):
    angle = math.acos(max(-1.0, min(1.0, (np.trace(matrix) - 1) / 2)))
    if angle < 1e-6:
        return np.array([1.0, 0, 0]), 0.0
    return np.array([matrix[2, 1] - matrix[1, 2], matrix[0, 2] - matrix[2, 0], matrix[1, 0] - matrix[0, 1]]) / (2 * math.sin(angle)), angle


def around(axis, angle):
    x, y, z = axis
    cross = np.array([[0, -z, y], [z, 0, -x], [-y, x, 0]])
    return np.eye(3) + math.sin(angle) * cross + (1 - math.cos(angle)) * cross @ cross


def between(a, b, amount, middle):
    """Something on the way from one place to another one. middle is the point of it that goes straight."""
    (first, _), (second, _) = a, b
    size = np.cbrt(np.linalg.det(first))
    axis, angle = axis_angle(second @ np.linalg.inv(first) * size / np.cbrt(np.linalg.det(second)))
    matrix = around(axis, angle * amount) @ first
    start, end = (move[0] @ middle + move[1] for move in (a, b))
    return matrix, start + (end - start) * amount - matrix @ middle


def display(way):
    from .coffee import DISPLAY
    return DISPLAY[way]


def resting(way):
    """Where the model of a pan is in the hand that holds it, as a movement of the bone of that hand."""
    values = moves(display(way), way == VIEW)
    matrix, shift = bone(HOOK, values["position"], values["rotation"])
    return join(ON_HAND, (matrix * values["scale"], shift + matrix @ HOOK * (1 - values["scale"])))


# The middle of the pan in its model, which is made like every item: the middle of a block is at HOOK
MIDDLE = HOOK + (0, -6, 0)


def seen(t):
    """The pan in front of the eyes."""
    up, side, forward, tilt, lean = pose(t)
    look = turn([math.degrees(PITCH), 0, 0]) @ turn([0, math.degrees(YAW), 0])
    size = display(VIEW)["scale"][0]
    matrix = LOOK @ look @ turn([math.degrees(tilt), 0, 0]) @ turn([0, 0, math.degrees(lean)]) * size
    place = LOOK @ (16 * IN_FRONT + look @ np.array([side, up, forward]) * size) + HOOK
    return matrix, place - matrix @ MIDDLE


def shown(way, t):
    """The pan in front of somebody else, who looks along -z."""
    up, side, forward, tilt, lean = pose(t)
    matrix = turn([math.degrees(tilt), 0, 0]) @ turn([0, 0, math.degrees(lean)]) * display(HAND)["scale"][0]
    return matrix, way["place"] + (side, up * (way["deep"] if up < 0 else 1), forward) - matrix @ MIDDLE


def body(angle):
    matrix = turn([-angle, 0, 0])
    return matrix, HIPS - matrix @ HIPS


def reaching(trunk, shoulder, place):
    """Turns an arm so that the hand is at a place."""
    way = place - (trunk[0] @ shoulder + trunk[1])
    way = np.linalg.inv(trunk[0]) @ way / np.linalg.norm(way)
    down = np.array([0, -1.0, 0])
    axis = np.cross(down, way)
    matrix = around(axis / np.linalg.norm(axis), math.acos(float(down @ way)))
    return as_bone((matrix, shoulder - matrix @ shoulder), shoulder * FLIP)[1]


def only_empty(value):
    """What is in the other hand stays where it is."""
    return only_outside(value and f"q.is_item_equipped(1) ? 0 : ({text(value)})")


def frame(way, t, amount, start, last):
    """All bones at one moment. way: one of WAYS. amount: how much of the movement there is already, and start: where the pan comes from, or nothing if it is in the hand as usual."""
    bent = bow(way, SCOOP) if start else 0
    trunk = body(bent + (bow(way, t) - bent) * amount)
    there = shown(way, t)
    made, arms = {}, {}
    free = amount if start is None else 1
    for side, pivot in (("right", RIGHT), ("left", LEFT)):
        shoulder = np.array(pivot, float) * FLIP
        pan = there if start is None else between(start["outside"], there, amount, MIDDLE)
        # The hands are at the rim of the pan, near the body
        hand = pan[0] @ (MIDDLE + (np.sign(shoulder[0]) * 7.5, 0, 2)) + pan[1]
        angles = reaching(trunk, shoulder, hand) * free
        arms[side] = angles
        values = [sum_of(angles[i], *filter(None, [times(-free, "this"), times(free - 1, USING[i]) if side == "right" else 0])) for i in range(3)]
        made[f"{side}arm"] = {"rotation": [only_outside(v) if side == "right" else only_empty(v) for v in values]}
    place, angles = as_bone(trunk, HEAD)
    made["body"] = {"position": [only_outside(v) for v in place], "rotation": [only_outside(v) for v in angles]}
    # The head looks where the player looks, whatever the body does
    neck = trunk[0] @ HEAD + trunk[1]
    place, angles = as_bone(join(back(trunk), (np.eye(3), neck - HEAD)), HEAD)
    made["head"] = {"position": [only_outside(v) for v in place], "rotation": [only_outside(v) for v in angles]}

    arm = join(trunk, bone(RIGHT, (0, 0, 0), arms["right"] + HANGING * (1 - free)))
    outside = between(join(arm, resting(HAND)) if start is None else start["outside"], there, amount, MIDDLE)
    third = as_bone(join(join(back(arm), outside), back(resting(HAND))), ITEM_BONE, last.get("third"))
    # In the first person the game moves that bone a little
    still = bone(ITEM_BONE, (0, 0, -1))
    inside = between(join(join(ARM_IN_VIEW, still), resting(VIEW)) if start is None else start["inside"], seen(t), amount, MIDDLE)
    first = as_bone(join(join(back(ARM_IN_VIEW), inside), back(resting(VIEW))), ITEM_BONE, last.get("first"))
    last["third"], last["first"] = third[1], first[1]
    made["rightitem"] = {"position": [either(float(a), float(b)) for a, b in zip(first[0] - (0, 0, -1), third[0])], "rotation": [either(float(a), float(b)) for a, b in zip(first[1], third[1])]}
    return made


def scoop(way, is_first):
    """One scoop. The first one begins with the pan as it is held otherwise, and every other one where the last one ended."""
    last, bones = {}, {}
    start = None if is_first else {"outside": shown(way, SCOOP), "inside": seen(SCOOP)}
    for t in range(SCOOP + 1):
        for name, parts in frame(way, t, smooth(t / FULL), start, last).items():
            for channel, values in parts.items():
                bones.setdefault(name, {}).setdefault(channel, {})[f"{t / 20:.2f}"] = values
    bones["leftitem"] = {"position": [f"{CLOCK} = {RUNNING} + q.anim_time * 20; return 0;", 0, 0]}
    return {"animation_length": SCOOP / 20, "loop": "hold_on_last_frame", "bones": bones}


def poses(pack):
    pack.resource("animations/pan_poses.animation.json", {"format_version": "1.10.0", "animations": {
        **{f"animation.quality_of_life.pan.{kind}{name}": scoop(way, kind == "first_scoop") for name, way in WAYS.items() for kind in ("first_scoop", "scoop")},
        # Takes the place of the others to end them
        "animation.quality_of_life.pan.rest": {"animation_length": .2, "bones": {"leftitem": {"position": [f"{CLOCK} = {OVER}; return 0;", 0, 0]}}},
    }})


# the model in the hand

TEXTURES = ["pan_sticks", "pan_net", "pan_metal", "pan_silt"]
PART = 16


def atlas(pack):
    """All parts of it in one picture, because a model in the hand has only one. The star is white."""
    made = Image.new("RGBA", (2 * PART, 3 * PART))
    for i, name in enumerate(TEXTURES):
        made.paste(Image.open(JAVA / f"textures/block/{name}.png").convert("RGBA").crop((0, 0, PART, PART)), (i % 2 * PART, i // 2 * PART))
    made.paste(star(PART - 1), (0, 2 * PART))
    return pack.image("item/held_pan", made)


def star(size):
    """Thin rays from the middle to all four sides."""
    made, middle = Image.new("RGBA", (size, size)), size // 2
    for x in range(size):
        for y in range(size):
            far, off = max(abs(x - middle), abs(y - middle)), min(abs(x - middle), abs(y - middle))
            if off == 0 or far == 1:
                made.putpixel((x, y), (255, 255, 255, 255))
    return made


def cubes(model, place=None):
    """The cubes of a block model in the picture from above, with the middle of a block at HOOK."""
    from .coffee import in_place
    if place is None:
        [parts], textures = block_model(model)
    else:
        parts, textures = in_place(model, model, place)
    made = []
    for cube in parts["cubes"]:
        sides = {}
        for side, face in cube["uv"].items():
            at = TEXTURES.index(textures[face["material_instance"]].split("/")[-1])
            # Here both sides of a flat thing can be seen anyway, and two in the same place would flicker
            if not (cube["size"][1] == 0 and side == "down"):
                sides[side] = {**{k: v for k, v in face.items() if k != "material_instance"}, "uv": [face["uv"][0] + at % 2 * PART, face["uv"][1] + at // 2 * PART]}
        cube = {**cube, "uv": sides}
        for part in ("origin", "pivot"):
            if part in cube:
                cube[part] = [round(float(v), 4) for v in np.array(cube[part], float) + HOOK - (0, 8, 0)]
        made.append(cube)
    return made


def held(pack, looks):
    texture, pivot = atlas(pack), [float(v) for v in HOOK]
    low = [0.0, float(MIDDLE[1]), 0.0]
    silt = [{"name": f"silt_{much}", "parent": "pan", "pivot": low, "cubes": cubes(f"pan_silt_{much}")} for much in (4, 3, 2, 1)]
    shine = {"name": "shine", "parent": "pan", "pivot": low, "cubes": [{"origin": [-4.5, low[1] - 4.5, 0], "size": [9, 9, 0], "uv": {"south": {"uv": [0, 2 * PART], "uv_size": [PART - 1, PART - 1]}}}]}
    for name, things in looks.items():
        pack.geometry(f"entity/held_{name}", f"quality_of_life.held_{name}", [
            {"name": "pan", "pivot": pivot, "binding": "q.item_slot_to_bone_name(c.item_slot)", "cubes": cubes("pan") + [cube for model, place in things for cube in cubes(model, place)]}, *silt, shine,
        ], (2 * PART, 3 * PART), visible=(3, 3, (0, 1, 0)))
    tick = "v.scoop_tick"
    steps = [(SWIRL + part * 28, much) for much, part in LESS.items()]
    amount = f"{tick} < {FULL} || {tick} >= {FIND} ? 0 : ({' : ('.join(f'{tick} < {number(end)} ? {much}' for end, much in steps)} : 1{')' * len(steps)}"
    pack.resource("animations/held_pan.animation.json", {"format_version": "1.10.0", "animations": {
        **{f"animation.quality_of_life.held_pan.{way}": {"loop": True, "bones": {"pan": moves(display(of), way == "first_person")}} for way, of in (("first_person", VIEW), ("third_person", HAND))},
        "animation.quality_of_life.held_pan.scoop": {"loop": True, "bones": {
            # What is left of the sand goes round
            **{f"silt_{much}": {"rotation": [0, f"-({tick} - {SWIRL}) * {number(ROUNDS * 180 / 28)}", 0]} for much in (2, 1)},
            "shine": {"position": [0, 1.5, 0], "rotation": [number_of(math.degrees(PITCH)), 0, 0], "scale": "math.sin(v.shine * 180)"},
        }},
    }})
    pack.resource("render_controllers/held_pan.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {"controller.render.quality_of_life.held_pan": {
        "geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": ["Texture.default"],
        "part_visibility": [{"*": "1.0"}, *({f"silt_{much}": f"v.silt == {much}"} for much in (4, 3, 2, 1)), {"shine": "c.is_first_person && v.shine > 0"}],
    }}})
    for name in looks:
        pack.resource(f"attachables/{name}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
            "identifier": full(name),
            "materials": {"default": "entity_alphatest"},
            "textures": {"default": texture},
            "geometry": {"default": f"geometry.quality_of_life.held_{name}"},
            "animations": {way: f"animation.quality_of_life.held_pan.{way}" for way in ("first_person", "third_person", "scoop")},
            "scripts": {
                "pre_animation": [
                    f"t.told = c.owning_entity->{CLOCK} ?? 0;",
                    f"t.waits = q.cooldown_time_remaining('{TURNS}');",
                    f"{tick} = t.told >= {RUNNING} ? t.told - {RUNNING} : (t.waits > 0 ? {SCOOP} - t.waits * 20 : {OVER});",
                    f"v.silt = {amount};",
                    f"v.shine = math.clamp(q.cooldown_time_remaining('{SHINES}') * 2, 0, 1);",
                ],
                "animate": [{"first_person": "c.is_first_person"}, {"third_person": "!c.is_first_person"}, "scoop"],
            },
            "render_controllers": ["controller.render.quality_of_life.held_pan"],
        }}})


def number_of(value):
    return round(float(value), 2)


# the water around it

WET = ["minecraft:water", "minecraft:flowing_water"]


def particles(pack):
    once = {"emitter_lifetime_once": {"active_time": .05}}
    grain = pack.image("particle/pan_grain", Image.new("RGBA", (4, 4), (255, 255, 255, 255)))
    dot = {"texture_width": 4, "texture_height": 4, "uv": [0, 0], "uv_size": [4, 4]}
    chance = "variable.particle_random_1 < variable.sand"
    water, sand = ((.47, .69, .92), (.66, .82, .98)), ((.65, .54, .36), (.52, .43, .27))

    def either_of(kind, axis):
        light, dark = kind[1][axis], kind[0][axis]
        return f"{dark} + {round(light - dark, 2)} * variable.particle_random_2"

    # What falls through the net, 2 or 3 in every tick. variable.sand: how many of them are sand
    particle(pack, "pan_drips", grain, {
        "emitter_rate_steady": {"spawn_rate": 45, "max_particles": 12}, "emitter_lifetime_once": {"active_time": .15},
        "emitter_shape_custom": {"offset": ["math.random(-0.17, 0.17)", "math.random(-0.1, -0.04)", "math.random(-0.17, 0.17)"], "direction": [0, -1, 0]},
        "particle_initial_speed": "math.random(0.1, 0.5)",
        "particle_lifetime_expression": {"max_lifetime": 1},
        "particle_motion_dynamic": {"linear_acceleration": [0, -9, 0]},
        "particle_motion_collision": {"collision_radius": .01, "expire_on_contact": True},
        "particle_expire_if_in_blocks": WET,
        "particle_appearance_billboard": {"size": ["0.008 + 0.005 * variable.particle_random_3", "0.01 + 0.006 * variable.particle_random_3"], "facing_camera_mode": "lookat_y", "uv": dot},
        "particle_appearance_tinting": {"color": [*(f"{chance} ? ({either_of(sand, i)}) : ({either_of(water, i)})" for i in range(3)), 1]},
        "particle_appearance_lighting": {},
    }, material="particles_alpha")
    # When the pan goes into the water
    particle(pack, "pan_splash", grain, {
        "emitter_rate_instant": {"num_particles": 26}, **once,
        "emitter_shape_disc": {"radius": .22, "surface_only": True, "direction": ["math.random(-0.3, 0.3)", 1, "math.random(-0.3, 0.3)"]},
        "particle_initial_speed": "math.random(1.2, 2.5)",
        "particle_lifetime_expression": {"max_lifetime": 1},
        "particle_motion_dynamic": {"linear_acceleration": [0, -9, 0]},
        "particle_expire_if_in_blocks": WET,
        "particle_appearance_billboard": {"size": ["0.016 + 0.012 * variable.particle_random_3"] * 2, "facing_camera_mode": "lookat_xyz", "uv": dot},
        "particle_appearance_tinting": {"color": [.73, .84, .97, 1]},
        "particle_appearance_lighting": {},
    }, material="particles_alpha")
    # A ring that gets wider on the water
    size = 32
    ring = Image.new("RGBA", (size, size))
    for x in range(size):
        for y in range(size):
            if abs(math.hypot(x - 15.5, y - 15.5) - 14) < 1.1:
                ring.putpixel((x, y), (215, 235, 250, 255))
    particle(pack, "pan_ring", pack.image("particle/pan_ring", ring), {
        "emitter_rate_instant": {"num_particles": 1}, **once, "emitter_shape_point": {},
        "particle_initial_speed": 0, "particle_motion_dynamic": {},
        "particle_lifetime_expression": {"max_lifetime": .7},
        "particle_appearance_billboard": {"size": ["0.2 + 0.9 * variable.particle_age"] * 2, "facing_camera_mode": "emitter_transform_xz", "uv": {"texture_width": size, "texture_height": size, "uv": [0, 0], "uv_size": [size, size]}},
        "particle_appearance_tinting": {"color": [1, 1, 1, "0.6 * (1 - variable.particle_age / variable.particle_lifetime)"]},
        "particle_appearance_lighting": {},
    })
    # What was found in the pan, and what there is to find in a river: it gets bigger and smaller again
    shape = 9
    rays = pack.image("particle/pan_glint", star(shape))
    for name, biggest, time, color in (("pan_shine", .13, .5, [1, 1, 1, 1]), ("river_glint", .1, .8, ["variable.color.r", "variable.color.g", "variable.color.b", 1])):
        particle(pack, name, rays, {
            "emitter_rate_instant": {"num_particles": 1}, **once, "emitter_shape_point": {},
            "particle_initial_speed": 0, "particle_motion_dynamic": {},
            "particle_lifetime_expression": {"max_lifetime": time},
            "particle_appearance_billboard": {"size": [f"{biggest} * math.sin(variable.particle_age / variable.particle_lifetime * 180)"] * 2, "facing_camera_mode": "lookat_xyz",
                                              "uv": {"texture_width": shape, "texture_height": shape, "uv": [0, 0], "uv_size": [shape, shape]}},
            "particle_appearance_tinting": {"color": color},
        }, material="particles_alpha")
