"""How a player moves who slams the ground, shoots a bolt or leaps with Thor's Hammer.

The numbers are those of SmashPose, BoltPose and LeapPose of the Java mod, in ticks and degrees. Java moves each arm by itself, but in Bedrock arms and head hang on the body.
So everything is worked out for every half tick, and written down as the difference to what the player does anyway.
"""
import math

import numpy as np

from .dynamite_held import ANGLES, FLIP, HOOK, ITEM_BONE, angles_of, bone, join, turn

HEAD, RIGHT, LEFT = (0, 24, 0), (-5, 22, 0), (5, 22, 0)
# What the game does with somebody who sneaks. Whoever slams or leaps has pressed that button, but must not look like it
SNEAK = {"root": ((0, 1.25, 9), 28), "body": ((0, -2, 0), 0), "head": ((0, -1, 0), 0), "leg": ((0, 0, 0), -28)}
STEP = 0.5
# The hammer hits the ground after 7 ticks, like in scripts/hammer/slam.js, and not after 4
WAIT = 3
# How the game moves the right arm of whoever holds the button, in every view but the own one and the little figure on the screen. Nothing of that is meant for the hammer
USING = [f"(v.is_paperdoll ? 0 : variable.use_item_startup_progress * {turned} + variable.use_item_interval_progress * 11.25)" for turned in (-60, -22.5, -5.625)]
# Java hangs an item on the arm like this, with y down and the shoulder at (-5, 2, 0), and holds it in front of the eyes like that
SWING = np.array([[-1.0, 0, 0], [0, 0, -1.0], [0, -1.0, 0]])
MIRROR = np.diag([-1.0, -1.0, 1.0])
IN_HAND = (MIRROR @ SWING, MIRROR @ (SWING @ np.array([1.0, 2, -10]) + np.array([-5.0, 2, 0])) + np.array([0, 24.0, 0]))
LOOK = np.diag([-1.0, 1.0, -1.0])
IN_VIEW = (LOOK, LOOK @ (16 * np.array([0.56, -0.52, -0.72])) + HOOK)
ARM_IN_VIEW = bone(RIGHT, (13.5, -10, 12), (95, -45, 115))
ITEM_IN_VIEW = bone(ITEM_BONE, (0, 0, -1))


def smooth(value):
    value = min(max(value, 0), 1)
    return value * value * (3 - 2 * value)


def back(move):
    matrix = np.linalg.inv(move[0])
    return matrix, -matrix @ move[1]


def inside(frame, move):
    """A movement that Java does in one space, seen from another one."""
    return join(join(frame, move), back(frame))


def java(shift, *turns):
    """First moves by blocks, then turns around one axis after the other, such as ("z", 8)."""
    matrix = np.eye(3)
    for axis, angle in turns:
        matrix = matrix @ turn([angle if name == axis else 0 for name in "xyz"])
    return matrix, 16 * np.array(shift, float)


def as_bone(move, pivot, before=None):
    """What an animation has to say so that a bone moves like this. before is the rotation of the last moment, because there is more than one way to say it."""
    pivot = np.array(pivot, float) * FLIP
    position = (move[1] + move[0] @ pivot - pivot) * FLIP
    x, y, z = angles_of(move[0])
    ways = [np.array(way) * ANGLES for way in ((x, y, z), (x + 180, 180 - y, z + 180))]
    if before is None:
        before = np.zeros(3)
    ways = [way + 360 * np.round((before - way) / 360) for way in ways]
    return position, min(ways, key=lambda way: np.abs(way - before).sum())


class Pose:
    """What a player looks like at one moment. Each value of an arm or a leg comes with how much is left of what it does otherwise."""

    def __init__(self):
        self.arms = {}
        self.legs = {}
        self.legs_back = 0
        self.bend = 0
        self.upright = 0
        self.held = java((0, 0, 0))
        self.seen = java((0, 0, 0))


def slam(t):
    # Java shows a swing later than the lightning. Here both are on time, so the hammer waits at the top for it
    t = min(t, 3) if t < 3 + WAIT else t - WAIT
    lift, smash, rest = (min(max(v, 0), 1) for v in (t / 3, t - 3, (t - 7) / 5))
    up, down, over = 1 - (1 - lift) ** 2, smash * smash, smooth(rest)

    def at(before, top, ground):
        value = before + (top - before) * up
        value += (ground - value) * down
        return value + (before - value) * over

    pose = Pose()
    left = at(1, 0, 0)
    pose.arms = {"right": ((at(0, -195, -26), at(0, 0, -21), at(0, 10, 0)), left), "left": ((at(0, -195, -26), at(0, 0, 21), at(0, -10, 0)), left)}
    pose.bend = at(0, -0.25, 1.45)
    pose.legs_back = 4 * pose.bend
    pose.upright = 1 - left
    # Held further at its end when it hits the ground
    pose.held = java((0, 0, 0), ("x", at(0, 25, -129)))
    pose.held = join(pose.held, java((0, at(0, 0, 0.27), 0)))
    pose.seen = java((at(0, -0.18, -0.35), at(0, 0.62, 0.04), at(0, 0.12, 0.08)), ("z", at(0, 8, 14)), ("y", at(0, 0, 5)), ("x", at(0, 38, -63)))
    return pose


def bolt(raised, aimed):
    def at(raise_, aim):
        return raise_ * raised + aim * aimed

    pose = Pose()
    pose.arms = {"right": ((at(-155, -90), at(0, -4), at(8, 0)), 1 - raised - aimed, aimed)}
    pose.held = java((0, 0, 0), ("x", at(-65, -80)))
    pose.seen = java((at(0.02, -0.2), at(0.22, 0.12), at(0, -0.3)), ("z", at(6, 4)), ("x", at(12, -62)))
    return pose


def leap(t):
    amount = smooth(min(t / 2.5, (18 - t) / 4, 1))
    pose = Pose()
    pose.arms = {"right": ((-178 * amount, 0, 6 * amount), 1 - amount), "left": ((22 * amount, 0, -14 * amount), 1 - amount)}
    pose.legs = {"right": ((14 * amount, 0, 3 * amount), 1 - amount), "left": ((30 * amount, 0, -3 * amount), 1 - amount)}
    pose.upright = amount
    pose.held = java((0, 0, 0), ("x", -42 * amount))
    pose.seen = java((-0.05 * amount, 0.34 * amount, -0.05 * amount), ("z", 7 * amount), ("x", 8 * amount))
    return pose


def number(value):
    return f"{value:.2f}".rstrip("0").rstrip(".").replace("-0", "0", 1) if abs(value) < 0.005 else f"{value:.2f}".rstrip("0").rstrip(".")


def sum_of(*parts):
    """Adds numbers and expressions, and leaves out what is zero."""
    total = sum(part for part in parts if not isinstance(part, str))
    words = [part for part in parts if isinstance(part, str)]
    if abs(total) >= 0.005 or not words:
        words.insert(0, number(total))
    return " + ".join(words)


def times(value, expression):
    return 0 if abs(value) < 0.005 else f"{number(value)} * {expression}"


def write(pose, last, shake=None):
    """The values of all bones for one moment. last remembers the rotations of the one before. shake: how the hammer shakes while somebody holds the button."""
    others = {}
    lower = max(pose.bend, 0)
    body_turn = math.degrees(0.5 * pose.bend)
    body = bone(HEAD, (0, -3.2 * lower, 0), (body_turn, 0, 0))
    free = pose.upright
    sneaks = "q.is_sneaking"

    def undo(part, axis):
        """Takes away what sneaking does to it."""
        shift, angle = SNEAK[part]
        return times(-shift[axis] * free, sneaks), times(-angle * free, sneaks) if axis == 0 else 0

    def set_bone(name, position=(0, 0, 0), rotation=(0, 0, 0)):
        others[name] = {"position": list(position), "rotation": list(rotation)}

    if free:
        set_bone("root", [undo("root", i)[0] for i in range(3)], [undo("root", 0)[1], 0, 0])
    if free or pose.bend:
        set_bone("body", [0, sum_of(-3.2 * lower, *filter(None, [undo("body", 1)[0]])), 0], [body_turn, 0, 0])
        # The head turns to where the player looks, whatever the body does
        head = join(back(body), bone(HEAD, (0, -4.2 * lower, 0)))
        place, _ = as_bone(head, HEAD)
        set_bone("head", [0, sum_of(place[1], *filter(None, [undo("head", 1)[0]])), place[2]], [math.degrees(0.2 * pose.bend), 0, 0])
    for side, pivot in (("right", RIGHT), ("left", LEFT)):
        if side in pose.arms:
            angles, left, *aimed = pose.arms[side]
            move = join(back(body), bone(pivot, (0, -3.2 * lower, 0), angles))
            place, angles = as_bone(move, pivot, last.get(side))
            last[side] = angles
            gone = [times(-(1 - left), "this")] * 3
            # Whoever sneaks leans forward, and the arms with them
            extra = [[times(-28 * (1 - left) * (1 - free), sneaks)], [], []]
            if aimed and aimed[0]:
                extra[0].append(times(aimed[0], "q.target_x_rotation"))
                extra[1].append(times(aimed[0], "q.target_y_rotation"))
            if shake and side == "right":
                extra[0].append(shake["x"])
                extra[2].append(shake["z"])
                # The pose already takes away the other part of it, together with everything else that the arm does
                for i, using in enumerate(USING):
                    extra[i].append(times(-left, using))
            set_bone(f"{side}arm", place, [sum_of(angles[i], *filter(None, [gone[i], *extra[i]])) for i in range(3)])
        if side in pose.legs or pose.legs_back or free:
            angles, left = pose.legs.get(side, ((0, 0, 0), 1))
            values = [sum_of(angles[i], *filter(None, [times(-(1 - left), "this")])) for i in range(3)]
            if left == 1:
                values[0] = sum_of(0, *filter(None, [undo("leg", 0)[1]]))
            set_bone(f"{side}leg", [0, 0, pose.legs_back], values)

    third = as_bone(inside(IN_HAND, pose.held), ITEM_BONE, last.get("held"))
    hand = join(join(back(ARM_IN_VIEW), join(inside(IN_VIEW, pose.seen), ARM_IN_VIEW)), ITEM_IN_VIEW)
    first = as_bone(hand, ITEM_BONE, last.get("seen"))
    last["held"], last["seen"] = third[1], first[1]
    rest = as_bone(ITEM_IN_VIEW, ITEM_BONE)[0]
    seen = [list(first[0] - rest), list(first[1])]
    if shake:
        seen[0] = [sum_of(v, e) for v, e in zip(seen[0], shake["hand"])]
    made = {name: {channel: [only_outside(v) for v in values] for channel, values in parts.items()} for name, parts in others.items()}
    made["rightitem"] = {channel: [either(a, b) for a, b in zip(seen[i], third[i])] for i, channel in enumerate(("position", "rotation"))}
    return made


def text(value):
    return value if isinstance(value, str) else number(value)


def either(first, third):
    first, third = text(first), text(third)
    return float(first) if first == third and not any(c.isalpha() for c in first) else f"v.is_first_person ? ({first}) : ({third})"


def only_outside(value):
    """Whoever looks through the eyes of the player only sees the hammer move, as in Java."""
    value = text(value)
    return 0 if value == "0" else f"v.is_first_person ? 0 : ({value})"


def animation(moments, **more):
    """moments are pairs of a tick and a pose."""
    last, frames = {}, []
    for tick, pose in moments:
        frames.append((tick, write(pose, last, more.get("shake"))))
    bones = {}
    for name in sorted({name for _, frame in frames for name in frame}):
        bones[name] = {}
        for channel in ("position", "rotation"):
            values = {f"{tick / 20:.3f}".rstrip("0").rstrip(".") if tick else "0.0": frame.get(name, {}).get(channel, [0, 0, 0]) for tick, frame in frames}
            if any(value != [0, 0, 0] for value in values.values()):
                bones[name][channel] = values
    made = {"animation_length": moments[-1][0] / 20, "bones": {name: parts for name, parts in bones.items() if parts}}
    if more.get("holds"):
        made["loop"] = "hold_on_last_frame"
    return made


def ticks(end):
    return [i * STEP for i in range(round(end / STEP) + 1)]


def shaking():
    """The hammer shakes more and more while it gathers lightning."""
    amount = "math.min(q.anim_time / 1.6, 1)"
    # 2.3 and 1.7 radians per tick
    fast, slow = (f"math.sin(q.life_time * {speed * 20 * 180 / math.pi:.1f})" for speed in (2.3, 1.7))
    ways = np.linalg.inv(ARM_IN_VIEW[0]) @ LOOK * 0.006 * 16
    hand = []
    for axis in range(3):
        right, up = (ways[axis][i] * FLIP[axis] for i in (0, 1))
        hand.append(f"{amount} * ({right:.3f} * {fast} + {up:.3f} * {slow})")
    return {"x": f"{math.degrees(0.03):.2f} * {amount} * {fast}", "z": f"{math.degrees(0.03):.2f} * {amount} * {slow}", "hand": hand}


def throwing():
    """Like a blow. Without this the arm would stay still, because only the items of the game move it. The hammer itself is gone already."""
    time = "math.min(q.anim_time / 0.3, 1)"
    blow = f"math.sin((1 - math.pow(1 - {time}, 4)) * 180)"
    there_and_back = f"math.sin({time} * 180)"
    return {"animation_length": 0.3, "bones": {"rightarm": {"rotation": [f"v.is_first_person ? 0 : -({blow} * 1.2 + {there_and_back}) * 30", f"v.is_first_person ? 0 : {blow} * 30", 0]}}}


def waiting():
    """Until the hammer goes up, which is after 8 ticks in scripts/hammer/bolt.js, the arm stays as it is."""
    return {"animation_length": 0.5, "bones": {"rightarm": {"rotation": [only_outside(f"-{using}") for using in USING]}}}


def build(pack):
    gather = [(t, bolt(smooth(t / 6), 0)) for t in ticks(6)] + [(32, bolt(1, 0))]
    shot = [(t, bolt(1 - smooth(t / 1.5), smooth(t / 1.5) * (1 - smooth((t - 5) / 4)))) for t in ticks(9)]
    pack.resource("animations/hammer_poses.animation.json", {"format_version": "1.10.0", "animations": {
        f"animation.quality_of_life.hammer.{name}": made for name, made in (
            ("slam", animation([(t, slam(t)) for t in ticks(12 + WAIT)])),
            ("wait", waiting()),
            ("gather", animation(gather, holds=True, shake=shaking())),
            ("shoot", animation(shot)),
            ("leap", animation([(t, leap(t)) for t in ticks(18)])),
            ("throw", throwing()),
            # Takes the place of another one to end it
            ("rest", {"animation_length": 0.05, "bones": {"rightitem": {"position": [0, 0, 0]}}}),
        )
    }})
