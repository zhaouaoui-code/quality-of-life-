"""The Dash Katana, and what a dash looks like: the blades are crossed in front of the chest, the player shoots forward behind them, and then tears them apart to both sides.

Lengths are in 16ths of a block, angles in degrees and times in ticks, as in scripts/katana/dash.js. x goes to the right of the player, y up and z back.
"""
import numpy as np
from PIL import Image

from .dynamite_held import HOOK, ITEM_BONE, LEFT_ITEM_BONE, bone
from .hammer_poses import IN_HAND, LEFT, RIGHT, SNEAK, as_bone, either, inside, only_outside, smooth, sum_of, times
from .katana import katana
from .katana_moves import AHEAD, DOWN, at_rest, between, frame, mix
from .katanaguard import FAR, FAR_TURN, own_view, ticks, turned
from .lightning_looks import particle

# When the blades are crossed, when they are apart, until when they stay there, and when the hands are back
CROSSED, APART, STAYS, BACK = 2, 3, 7.5, 11.5
# It also ends by itself, if nothing else is played for so many ticks
LONGEST = 24


class Stand:
    """How somebody stands. lean: how far the body leans forward. low: how much lower it is. legs: how far the left and the right one point back."""

    def __init__(self, lean, low, legs):
        self.values = np.array([lean, low, *legs], float)

    def toward(self, other, part):
        made = Stand(0, 0, (0, 0))
        made.values = mix(self.values, other.values, part)
        return made


STRAIGHT, RUSHES, LOW = Stand(0, 0, (0, 0)), Stand(38, 2.4, (-32, 42)), Stand(24, 4.1, (-50, 48))
# How far the arms are lifted when the blades are crossed, seen from the body that leans forward, and how much nearer the right one is
ARM, ARM_IN_FRONT = -92, -0.7
# Where the right arm, its blade and the edge of that point on half of the way to the side, and when they are apart
WAYS = [[np.array(way) for way in ways] for ways in (((0.75, -0.3, -0.6), (0.85, 0.05, -0.5), (0.5, 0, 0.85)), ((0.9, -0.22, 0.4), (0.5, -0.1, 0.86), (-0.86, 0, 0.5)))]
# By the own eyes: how far back and down a hit would push crossed blades to get them where they are here. How far apart they go, in blocks, and how far they turn then
NEARER, ASIDE, ASIDE_TURN = 2, np.array([0.3, 0.02, 0]), -95


def build(pack):
    katana(pack, "dash_katana", "graze_rod")
    pack.name("quality_of_life.katana.dash", "§r§7Two of them, use: dash through enemies")
    pack.name("quality_of_life.katana.bleed", "§r§7They bleed for 2 seconds")
    pack.name("quality_of_life.katana.enchantments", "§r§7In the main hand its enchantments count for the dash")
    pack.name("action.quality_of_life.dash_katana", "Dash")
    pack.resource("animations/katanadash.animation.json", {"format_version": "1.10.0", "animations": {
        "animation.quality_of_life.katanas.dash": timeline([*((t, t / CROSSED, 0) for t in ticks(CROSSED)), (LONGEST, 1, 0), *((LONGEST + t, 1 - t / 3, 0) for t in ticks(3)[1:])]),
        "animation.quality_of_life.katanas.tear": timeline([*((t, 1, 1 - (1 - t / APART) ** 2) for t in ticks(APART)), *((t, 1 - (t - STAYS) / (BACK - STAYS), 1) for t in ticks(BACK) if t >= STAYS)]),
        # Takes the place of another one to end it
        "animation.quality_of_life.katanas.still": {"animation_length": 0.05, "bones": {"rightitem": {"position": [0, 0, 0]}}},
    }})
    streaks(pack)
    blood(pack)
    pack.sound("katanas.cross", [{"name": "sounds/random/anvil_land", "volume": 0.25, "pitch": 2.1}], category="player")
    pack.sound("katanas.dash", [f"sounds/item/mace/smash_air{i}" for i in range(1, 4)], category="player", volume=0.7, pitch=1.3)


def turn_of(angle):
    """Turns forward by so much."""
    return bone((0, 0, 0), rotation=(angle, 0, 0))[0]


def along(crossed, half, whole, part):
    return between(crossed, half, 2 * part) if part < 0.5 else between(half, whole, 2 * part - 1)


def arm_of(side, lean, apart):
    """How the arm is turned compared to the body."""
    hang = frame(DOWN, AHEAD)
    return along(turn_of(ARM), *(turn_of(lean).T @ frame(arm * (side, 1, 1), AHEAD) @ hang.T for arm, _, _ in WAYS), apart)


def katana_of(side, apart):
    """How the katana lies in the hand, compared to how the game puts it there, and how far the hand holds it from there."""
    lies, holds = at_rest(side, "third_person")
    crossed, place = inside(IN_HAND, (turned(FAR_TURN), 16 * FAR))
    if side < 0:
        flip = np.diag([-1.0, 1.0, 1.0])
        crossed, place = flip @ crossed @ flip, flip @ place
    flip, lean = (side, 1, 1), LOW.values[0]
    apart_ = ((turn_of(lean) @ arm_of(side, lean, part)).T @ frame(blade * flip, edge * flip) @ lies.T for part, (_, blade, edge) in zip((0.5, 1), WAYS))
    return along(crossed, *apart_, apart), (place + crossed @ holds - holds) * (1 - apart), holds


def timeline(moments):
    """moments are a tick, how much of the way the hands have gone, and how far the blades are apart."""
    last, bones = {"right": {}, "left": {}}, {}

    def write(name, channel, tick, values):
        bones.setdefault(name, {}).setdefault(channel, {})[f"{tick / 20:.4f}"] = values

    def undo(part, lift):
        """Takes away what sneaking does to it."""
        shift, angle = SNEAK[part]
        return [times(-lift * value, "q.is_sneaking") for value in shift], times(-lift * angle, "q.is_sneaking")

    for tick, way, apart in moments:
        lift = smooth(way)
        lean, low, *legs = STRAIGHT.toward(RUSHES.toward(LOW, apart), lift).values
        for part, place, angle in (("root", -low, 0), ("waist", 0, lean), ("body", 0, 0), ("head", 0, -lean), ("leftleg", 0, legs[0]), ("rightleg", 0, legs[1])):
            shift, turns = undo(part.removeprefix("left").removeprefix("right"), lift) if part != "waist" else ([0, 0, 0], 0)
            write(part, "position", tick, [only_outside(sum_of(value, *filter(None, [gone]))) for value, gone in zip((0, place, 0), shift)])
            isLeg = part.endswith("leg")
            write(part, "rotation", tick, [only_outside(sum_of(angle if axis == 0 else 0, *filter(None, [turns if axis == 0 and not isLeg else 0, times(-lift, "this") if isLeg else 0]))) for axis in range(3)])
        for name, side, pivot, item_bone in (("right", 1, RIGHT, ITEM_BONE), ("left", -1, LEFT, LEFT_ITEM_BONE)):
            turns = between(np.eye(3), arm_of(side, lean / max(lift, 0.01), apart), lift)
            last[name]["arm"] = angles = as_bone((turns, np.zeros(3)), (0, 0, 0), last[name].get("arm"))[1]
            write(f"{name}arm", "position", tick, [0, 0, only_outside(lift * (1 - apart) * ARM_IN_FRONT if side > 0 else 0)])
            write(f"{name}arm", "rotation", tick, [only_outside(sum_of(angle, *filter(None, [times(-lift, "this")]))) for angle in angles])
            matrix, shift, holds = katana_of(side, apart)
            matrix = between(np.eye(3), matrix, lift)
            place, angles = as_bone((matrix, holds + lift * shift - matrix @ holds), item_bone, last[name].get("held"))
            last[name]["held"] = angles
            seen = own_view(name, lift, NEARER * (1 - apart), 0, apart, last[name], ASIDE, ASIDE_TURN)
            write(f"{name}item", "position", tick, [either(a, b) for a, b in zip(seen[0], place)])
            write(f"{name}item", "rotation", tick, [either(a, b) for a, b in zip(seen[1], angles)])
    return {"animation_length": moments[-1][0] / 20, "bones": {name: {channel: values for channel, values in parts.items() if any(value != [0, 0, 0] for value in values.values())} for name, parts in bones.items()}}


def streaks(pack):
    """A few thin lines along the way of whoever rushes past. variable.way is where that goes, and variable.side points to the right of it."""
    wide = 32
    line = Image.new("RGBA", (wide, 1))
    for x in range(wide):
        line.putpixel((x, 0), (236, 242, 250, round(255 * min(x / 20, (wide - 1 - x) / 8, 1))))
    particle(pack, "katana_streak", pack.image("particle/katana_streak", line), {
        "emitter_rate_instant": {"num_particles": 2}, "emitter_lifetime_once": {"active_time": 0.05},
        "emitter_shape_custom": {"offset": [
            f"variable.way.{axis} * math.random(-0.4, 1.8) + variable.side.{axis} * (math.random(0, 1) < 0.5 ? -1 : 1) * math.random(0.55, 1.1)" if axis != "y" else "math.random(0.25, 1.9)" for axis in "xyz"], "direction": [0, 0, 0]},
        "particle_lifetime_expression": {"max_lifetime": 0.2},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": ["0.55 + 0.35 * variable.particle_random_1", 0.012], "facing_camera_mode": "lookat_direction",
                                          "direction": {"mode": "custom", "custom_direction": [f"variable.way.{axis}" for axis in "xyz"]},
                                          "uv": {"texture_width": wide, "texture_height": 1, "uv": [0, 0], "uv_size": [wide, 1]}},
        "particle_appearance_tinting": {"color": [1, 1, 1, "0.6 * (1 - variable.particle_age / variable.particle_lifetime)"]},
    })


def blood(pack):
    """A few small drops. variable.body is how far somebody reaches from their middle in each direction."""
    particle(pack, "katana_blood", pack.image("particle/katana_blood", Image.new("RGBA", (1, 1), (255, 255, 255, 255))), {
        "emitter_rate_instant": {"num_particles": 2}, "emitter_lifetime_once": {"active_time": 0.05},
        "emitter_shape_custom": {"offset": [f"variable.body.{axis} * {part}" for axis, part in zip("xyz", ("math.random(-1.1, 1.1)", "math.random(-0.3, 0.5)", "math.random(-1.1, 1.1)"))], "direction": [0, -1, 0]},
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.35, 0.6)"},
        "particle_initial_speed": 0.3,
        "particle_motion_dynamic": {"linear_acceleration": [0, -9, 0]},
        "particle_appearance_billboard": {"size": ["0.022 + 0.014 * variable.particle_random_1"] * 2, "facing_camera_mode": "rotate_xyz",
                                          "uv": {"texture_width": 1, "texture_height": 1, "uv": [0, 0], "uv_size": [1, 1]}},
        "particle_appearance_tinting": {"color": ["0.38 + 0.12 * variable.particle_random_2", 0.015, 0.02, 1]},
        "particle_appearance_lighting": {},
    }, material="particles_alpha")
