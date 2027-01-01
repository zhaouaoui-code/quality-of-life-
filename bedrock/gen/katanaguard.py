"""Two katanas that are crossed to block: how the arms and the blades move, the sparks of a hit, the wave at the end, and the sounds.

The numbers are those of GuardPose of the Java mod, in degrees and blocks. They are given for the right hand, and the left one does the same the other way round.
"""
import math

import numpy as np
from PIL import Image

from .dynamite_held import ITEM_BONE, LEFT_ITEM_BONE, bone, join, turn
from .elementals_water import FOAM, SEE_THROUGH, SLOWING, WATER
from .hammer_poses import ARM_IN_VIEW, IN_HAND, IN_VIEW, ITEM_IN_VIEW, as_bone, back, either, inside, smooth, sum_of, times
from .katana_looks import LEFT_IN_VIEW, LEFT_ITEM_IN_VIEW
from .lightning_looks import particle

# How much of the way the hands go in a tick, up and down
UP, DOWN = 0.4, 1 / 3
# How long the blades tremble before the end, and how long a hit pushes them back, in ticks. A tick later so much of the push is left
TREMBLES, PUSHED, REST_OF_PUSH = 10, 8, 0.6
# When the time is over, the blades go apart and down in so many ticks: how far to the side, down and ahead in front of the player's own eyes, how far they turn, and how far the arms turn for everybody else
APART, ASIDE, ASIDE_TURN, ARMS_ASIDE = 4, np.array([0.34, -0.1, 0]), -105, (24, 62, 12)
# It also ends by itself, if nothing else is played for so many ticks
LONGEST = 60
# Where the game holds the right hand in front of the eyes, where it is for this, and how it is turned
REST, NEAR, NEAR_TURN = np.array([0.56, -0.52, -0.72]), np.array([0.2, -0.423, -0.586]), (-32.7, 9.5, 47.2)
# The blade of the right hand lies in front of the other one
IN_FRONT, ARM_IN_FRONT = 0.045, -0.7
# For everybody else: how far the arms are lifted, and how the katana lies in the hand, compared to how the game puts it there
ARM, FAR, FAR_TURN = -59.5, np.array([-0.072, 0.011, 0.085]), (-26.7, 53.6, 33)
# They look where the player looks, but not as far up and down. Whoever swims or glides lies on the belly and holds them ahead
LOOKS, LIES = "math.clamp(q.target_x_rotation, -60, 45)", "math.max(variable.swim_amount, q.is_gliding)"
# So far ahead that the blades don't go through the head then, in 16ths of a block
AHEAD = 3
# Whoever sneaks leans forward, and the arms with them
LEAN, SNEAKS = 28, "q.is_sneaking"
# What the game does to the right arm for a blow, in the first person
TURNS = "variable.first_person_item_rotation_factor"
LATE = f"{TURNS} * (1 - v.attack_time) * (1 - v.attack_time)"
BLOW = [
    f"math.clamp(-15.5 * math.sin({TURNS} * v.attack_time * 112), -7, 999) * math.sin({TURNS} * v.attack_time * 112)",
    f"math.sin({LATE} * 200) * 7.5 - {TURNS} * v.attack_time * 15 + variable.short_arm_offset_right",
    f"math.sin({TURNS} * v.attack_time * 120) * 1.75",
], [f"math.sin({LATE} * 280) * {far}" for far in (-60, 40, 20)]


def build(pack):
    pack.resource("animations/katanaguard.animation.json", {"format_version": "1.10.0", "animations": {
        f"animation.quality_of_life.katanas.{name}": made for name, made in (
            ("cross", timeline([(t, min(UP * t, 1), 0, 0, 0) for t in ticks(3)])),
            ("block", timeline([(t, 1, min(t, 1) * REST_OF_PUSH ** max(t - 1, 0) * (1 - t / PUSHED), 0, 0) for t in ticks(PUSHED)])),
            ("tremble", timeline([(t, 1, 0, 1.6 * min(t, 1) * (0.4 + 0.6 * t / TREMBLES) * math.sin(2.4 * t), 0) for t in ticks(TREMBLES, 0.25)])),
            ("uncross", timeline([(t, 1 - DOWN * t, 0, 0, 0) for t in ticks(3)], stays=False)),
            ("sweep", timeline([*((t, 1, 0, 0, smooth(t / APART)) for t in ticks(APART)), *((APART + t, 1 - DOWN * t, 0, 0, 1) for t in ticks(3)[1:])], stays=False)),
        )
    }})
    sparks(pack)
    wave(pack)
    pack.sound("katanas.wave", ["sounds/liquid/splash", "sounds/liquid/splash2"], "player", volume=0.35, pitch=1.5)
    pack.sound("katanas.block", [{"name": "sounds/random/anvil_land", "volume": 0.3, "pitch": 1.8}], category="player")
    pack.sound("katanas.ready", [{"name": "sounds/block/amethyst/shimmer", "volume": 0.6, "pitch": 1.4}], category="player")
    pack.name("action.quality_of_life.katana", "Cross katanas")
    pack.name("quality_of_life.katana.guard", "§r§7Use: cross them to block for 2.5 seconds,")
    pack.name("quality_of_life.katana.wave", "§r§7then throw enemies back")
    pack.name("quality_of_life.katana.rests", "Ready again in %s seconds")
    pack.name("quality_of_life.katana.rests_one", "Ready again in 1 second")
    pack.name("quality_of_life.katana.hungry", "You are too hungry")
    pack.name("quality_of_life.katana.one", "This needs a katana in each hand")


def ticks(end, step=0.5):
    return [i * step for i in range(round(end / step) + 1)]


def turned(angles):
    """In the order of Java: first around z, then x, then y. angles are around y, x and z."""
    yaw, pitch, roll = angles
    return turn((0, yaw, 0)) @ turn((pitch, 0, 0)) @ turn((0, 0, roll))


def part_of(matrix, part):
    """Turns only as much of it."""
    angle = math.acos(max(-1.0, min(1.0, (np.trace(matrix) - 1) / 2)))
    if angle < 1e-6:
        return np.eye(3)
    axis = np.array([matrix[2, 1] - matrix[1, 2], matrix[0, 2] - matrix[2, 0], matrix[1, 0] - matrix[0, 1]]) / (2 * math.sin(angle))
    cross = np.array([[0, -axis[2], axis[1]], [axis[2], 0, -axis[0]], [-axis[1], axis[0], 0]])
    return np.eye(3) + math.sin(angle * part) * cross + (1 - math.cos(angle * part)) * cross @ cross


def mirrored(move):
    flip = np.diag([-1.0, 1.0, 1.0])
    return flip @ move[0] @ flip, flip @ move[1]


def own_view(side, lift, push, shake, apart, last):
    """What the item has to do in front of the eyes of the player, besides what it does anyway."""
    place = NEAR + (0, -0.015 * push, 0.06 * push - (IN_FRONT if side == "right" else 0))
    matrix = turned(NEAR_TURN)
    if side == "left":
        place, matrix = mirrored((matrix, place))[::-1]
        place = np.array(place)
    sign = 1 if side == "right" else -1
    rest, place = REST * (sign, 1, 1), place + apart * ASIDE * (sign, 1, 1)
    matrix = part_of(turn((5 * push, 0, 0)) @ turn((0, 0, sign * (shake + ASIDE_TURN * apart))) @ matrix, lift)
    seen = matrix, 16 * (place - rest) * lift
    if side == "right":
        move = join(join(back(ARM_IN_VIEW), join(inside(IN_VIEW, seen), ARM_IN_VIEW)), ITEM_IN_VIEW)
    else:
        move = join(inside(LEFT_IN_VIEW, seen), LEFT_ITEM_IN_VIEW)
    position, angles = as_bone(move, ITEM_BONE if side == "right" else LEFT_ITEM_BONE, last.get("seen"))
    last["seen"] = angles
    return position - (0, 0, -1), angles


def from_outside(side, lift, shake, apart, last):
    """What the item has to do in the hand for everybody else. Blades that go apart point away from the arms again."""
    held = part_of(turned(FAR_TURN) @ turn((shake, 0, 0)), lift * (1 - apart)), 16 * FAR * lift * (1 - apart)
    position, angles = as_bone(inside(IN_HAND, held), ITEM_BONE, last.get("held"))
    last["held"] = angles
    return (position, angles) if side == "right" else (position * (-1, 1, 1), angles * (1, -1, -1))


def timeline(moments, stays=True):
    """moments are a tick, how much of the way the hands have gone, how far a hit has pushed them back, how far the blades have trembled, and how far they have gone apart. stays: whether the last one stays until something else is played."""
    if stays:
        moments = [*moments, (LONGEST, 1, 0, 0, 0), *((LONGEST + t, 1 - DOWN * t, 0, 0, 0) for t in ticks(3)[1:])]
    last, bones = {"right": {}, "left": {}}, {}
    for tick, way, push, shake, apart in moments:
        lift = smooth(way)
        for side in ("right", "left"):
            seen, held = own_view(side, lift, push, shake, apart, last[side]), from_outside(side, lift, shake, apart, last[side])
            # Nothing else moves the arms meanwhile, neither walking nor a click
            swing = [[times(-lift, f"(v.attack_time > 0 ? {part} : 0)") if side == "right" else 0 for part in parts] for parts in BLOW]
            aside = [lift * apart * angle * sign for angle, sign in zip(ARMS_ASIDE, (1, 1, 1) if side == "right" else (1, -1, -1))]
            lifted = [sum_of(lift * (ARM - 5 * push) + aside[0], *filter(None, [times(-lift, "this"), times(0.4 * lift, f"{LOOKS} * (1 - {LIES})"), times(-90 * lift, LIES), times(-LEAN * lift, f"{SNEAKS} * (1 - {LIES})")])),
                      *[sum_of(angle, *filter(None, [times(-lift, "this")])) for angle in aside[1:]]]
            shift = [0, sum_of(*filter(None, [times(AHEAD * lift, LIES)])), lift * ((ARM_IN_FRONT if side == "right" else 0) + 1.3 * push)]
            for name, channel, own, others in (("arm", "position", swing[0], shift), ("arm", "rotation", swing[1], lifted), ("item", "position", seen[0], held[0]), ("item", "rotation", seen[1], held[1])):
                bones.setdefault(f"{side}{name}", {}).setdefault(channel, {})[f"{tick / 20:.4f}"] = [either(a, b) for a, b in zip(own, others)]
    return {"animation_length": moments[-1][0] / 20, "bones": bones}


def sparks(pack):
    """A few sparks where the blades meet. They fall down and cool off. variable.near is 1 for the player, who has them right in front of the eyes."""
    particle(pack, "katana_sparks", pack.image("particle/katana_spark", Image.new("RGBA", (1, 1), (255, 255, 255, 255))), {
        "emitter_rate_instant": {"num_particles": 9}, "emitter_lifetime_once": {"active_time": 0.05},
        "emitter_initialization": {"creation_expression": "variable.speed = variable.near ? 0.7 : 2.2;"},
        "emitter_shape_point": {"direction": [f"variable.side.{axis} * math.random(-1, 1) + variable.up.{axis} * math.random(0.2, 1.2) + variable.ahead.{axis} * math.random(-0.3, 0.7)" for axis in "xyz"]},
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.25, 0.5)"},
        "particle_initial_speed": "variable.speed * math.random(0.4, 1.3)",
        "particle_motion_dynamic": {"linear_acceleration": [0, "variable.near ? -2.5 : -7", 0]},
        "particle_appearance_billboard": {"size": [f"(variable.near ? 0.0055 : 0.016) * (0.8 + 0.5 * variable.particle_random_1)"] * 2, "facing_camera_mode": "rotate_xyz",
                                          "uv": {"texture_width": 1, "texture_height": 1, "uv": [0, 0], "uv_size": [1, 1]}},
        "particle_appearance_tinting": {"color": [1, "0.95 - 0.5 * variable.particle_age / variable.particle_lifetime", "0.7 - 0.55 * variable.particle_age / variable.particle_lifetime", 1]},
    }, material="particles_alpha")


def wave(pack):
    """A flat, curved front of water that runs 4 blocks ahead over the ground and is gone within half a second, and some spray above it. variable.ahead is where the player looks, and everything begins at the feet."""
    drops, time, begins, reach = pack.texture("entity/elemental/wave_splash"), 0.42, 0.55, 4
    drag = SLOWING / time
    ahead, side = "variable.ahead.{}", {"x": "variable.ahead.z", "z": "-variable.ahead.x"}
    for kind, number, far, high, size, white in (
            ("front", 115, "math.random(0.88, 1)", "math.random(0.1, 0.6)", ("0.11 + 0.08 * variable.particle_random_1", "0.045 + 0.04 * variable.particle_random_2"), "0.25 + 0.5 * variable.particle_random_3"),
            ("spray", 50, "math.random(0.35, 0.98)", "math.random(0.3, 0.75)", ("0.03 + 0.025 * variable.particle_random_1",) * 2, "0.6 + 0.4 * variable.particle_random_3")):
        # Most of it ahead, and less of it to the sides
        remembered = f"variable.turn = 78 * math.random(-1, 1) * (0.55 + 0.45 * math.random(0, 1)); variable.far = {far}; variable.high = {high};"
        out = {axis: f"({ahead.format(axis)} * math.cos(variable.turn) + {side[axis]} * math.sin(variable.turn))" for axis in "xz"}
        particle(pack, f"katana_wave_{kind}", drops, {
            "emitter_rate_instant": {"num_particles": number}, "emitter_lifetime_once": {"active_time": 0.05},
            "emitter_shape_point": {"offset": [f"{remembered} return {begins} * {out['x']};", "variable.high", f"{begins} * {out['z']}"],
                                    # It comes down on the way
                                    "direction": [out["x"], f"{'0.1' if kind == 'spray' else '0'} - variable.high / {reach}", out["z"]]},
            "particle_lifetime_expression": {"max_lifetime": f"{time} * math.random(0.85, 1.15)"},
            "particle_initial_speed": f"variable.far * {(reach - begins) * drag / 0.95:.3f}",
            "particle_motion_dynamic": {"linear_acceleration": [0, -6 if kind == "spray" else 0, 0], "linear_drag_coefficient": round(drag, 3)},
            "particle_motion_collision": {"collision_radius": 0.05, "coefficient_of_restitution": 0.1},
            "particle_initialization": {"per_render_expression": "variable.left = 1 - variable.particle_age / variable.particle_lifetime; variable.grown = math.min(variable.particle_age / 0.06, 1) * math.min(variable.left / 0.45, 1);"},
            # The pieces of the front lie along it, so that they look like one wave
            "particle_appearance_billboard": {"size": [f"({one}) * variable.grown" for one in size],
                                              **({"facing_camera_mode": "lookat_direction", "direction": {"mode": "custom", "custom_direction": [f"({side[axis]} * math.cos(variable.turn) - {ahead.format(axis)} * math.sin(variable.turn))" if axis != "y" else 0 for axis in "xyz"]}}
                                                 if kind == "front" else {"facing_camera_mode": "rotate_xyz"}),
                                              "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(variable.particle_random_4 * 4) * 4", 0], "uv_size": [4, 4]}},
            "particle_appearance_tinting": {"color": [*(f"math.lerp({a:.3f}, {b:g}, {white})" for a, b in zip(WATER, FOAM)), SEE_THROUGH]},
            "particle_appearance_lighting": {},
        }, "particles_blend")
