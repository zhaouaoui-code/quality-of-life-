"""How somebody with a katana in each hand moves: a big level swing, and steep cuts with the right hand, with the left one and once more with the right one.

The times are in ticks, as in scripts/katana. For every half tick it is worked out where the hand is and where the blade points, and written down as the difference to what the player does anyway.
x goes to the right of the fighter, y up and z back. Lengths are in pixels.
"""
import math

import numpy as np

from .dynamite_held import HOOK, ITEM_BONE, LEFT_FIRST_PERSON, LEFT_ITEM_BONE, ON_HAND, ON_LEFT_HAND, bone, join, moves
from .hammer_poses import ARM_IN_VIEW, HEAD, ITEM_IN_VIEW, LEFT, LOOK, RIGHT, as_bone, back, either, inside, number, only_outside, smooth, sum_of, ticks, times

EYES = (LOOK, HOOK)
# In the picture of the katana, from the middle of it: where one holds it, where the blade points, and to which side it cuts
GRIP, BLADE, EDGE = np.array([-5.5, -5.5, 0]), np.array([1.0, 1, 0]), np.array([-1.0, 1, 0])
AHEAD, DOWN = np.array([0, 0, -1.0]), np.array([0, -1.0, 0])
# How the arms of a player hang who holds something
HOLDING = np.array([-18.0, 0, 0])
# The game swings the right arm by itself for 6 ticks. All of that is taken away, and comes back in the seventh one in case somebody clicks again and again
LENGTH = 7
FAST = "variable.first_person_item_rotation_factor * variable.attack_time"
SLOW = "variable.first_person_item_rotation_factor * (1.0 - variable.attack_time) * (1.0 - variable.attack_time)"
OWN_VIEW = {
    "position": (f"(math.clamp(-15.5 * math.sin({FAST} * 112.0), -7.0, 999.0) * math.sin({FAST} * 112.0))",
                 f"(math.sin({SLOW} * 200.0) * 7.5 - {FAST} * 15.0 + variable.short_arm_offset_right)", f"(math.sin({FAST} * 120.0) * 1.75)"),
    "rotation": tuple(f"math.sin({SLOW} * 280.0) * {part}" for part in ("-60.0", "40.0", "20.0")),
}
BLOW = "math.sin((1 - math.pow((1 - variable.attack_time), 4)) * 180)"
# The little figure on the screen doesn't swing
OUTSIDE = {name: tuple(part and f"(v.is_paperdoll ? 0 : {part})" for part in parts) for name, parts in {
    "rightarm": (f"-({BLOW} * 1.2 + math.sin(variable.attack_time * 180)) * 30.0", f"-({BLOW} ? (-90.0 * {BLOW}) + 30.0 : 0.0)", None),
    "leftarm": (f"-({BLOW} * 1.2 + math.sin(variable.attack_time * 180)) * 10.0", None, None),
    "body": (None, "variable.attack_body_rot_y", None),
}.items()}


def frame(blade, edge):
    """Which way something lies, as a matrix."""
    blade = blade / np.linalg.norm(blade)
    edge = edge - blade * (edge @ blade)
    edge = edge / np.linalg.norm(edge)
    return np.stack([blade, edge, np.cross(blade, edge)], axis=1)


def between(a, b, part):
    """Turns from one direction to another one, the shortest way."""
    way = a.T @ b
    angle = math.acos(min(max((np.trace(way) - 1) / 2, -1), 1))
    if angle < 1e-6:
        return a
    x, y, z = np.array([way[2, 1] - way[1, 2], way[0, 2] - way[2, 0], way[1, 0] - way[0, 1]]) / (2 * math.sin(angle))
    cross = np.array([[0, -z, y], [z, 0, -x], [-y, x, 0]])
    return a @ (np.eye(3) + math.sin(angle * part) * cross + (1 - math.cos(angle * part)) * cross @ cross)


def mix(a, b, part):
    return a + (b - a) * part


class Move:
    """One movement of one hand. Every pair says where something is when the cut begins and when it ends."""

    def __init__(self, steep, times, hand, blade, arm, blade_outside, turned, low=0.0):
        # From how high the cut comes, in degrees from level, and when the hand is raised, when it has cut and when it is back
        self.way, self.times = np.array([math.cos(math.radians(steep)), math.sin(math.radians(steep)), 0]), times
        # By the own eyes: the way of the hand, and the angle of the blade. 0 points ahead, and 90 to where the cut comes from
        self.hand, self.blade = np.array(hand, float), blade
        # For everybody else: the angles of arm and blade, how far the body turns to the left, and how much lower than the shoulder the arm is held
        self.arm, self.blade_outside, self.turned, self.low = arm, blade_outside, turned, low

    def toward(self, angle, side):
        angle = math.radians(angle)
        return (AHEAD * math.cos(angle) + self.way * math.sin(angle)) * (side, 1, 1)

    def katana(self, angle, side):
        """The edge goes first."""
        return frame(self.toward(angle, side), self.toward(angle - 90, side))

    def done(self, t):
        """How much of the cut is done. It begins fast, because the click was just now."""
        raised, cut, _ = self.times
        part = min(max((t - raised) / (cut - raised), 0), 1)
        return 0.5 * (1 - (1 - part) ** 2) + 0.5 * smooth(part)

    def path(self, rest, along, t):
        """From rest to the beginning of the cut, along it, and back to rest. along says where it is after a part of the cut."""
        raised, cut, end = self.times
        if t <= raised:
            return rest, along(0), smooth(t / raised)
        if t <= cut:
            return along(self.done(t)), rest, 0
        return along(1), rest, smooth((t - cut) / (end - cut))

    def turn(self, rest, along, t):
        return between(*self.path(rest, along, t))

    def seen(self, t, side):
        """How the katana moves in front of the own eyes."""
        lies, holds = at_rest(side, "first_person")
        first, middle, last = self.hand * (side, 1, 1)
        raised, cut, end = self.times

        def along(part):
            return (1 - part) ** 2 * first + 2 * part * (1 - part) * (2 * middle - (first + last) / 2) + part ** 2 * last

        if t <= cut:
            place = mix(*self.path(holds, along, t))
            way = self.turn(lies, lambda part: self.katana(mix(*self.blade, part), side), t)
        else:
            # It goes on downwards until nobody sees it any more, and comes up where it was
            part = (t - cut) / (end - cut)
            sinks = part < SINKS
            place = last + (0, -DEEP * (part / SINKS) ** 1.5, 0) if sinks else holds + (0, -DEEP * (1 - smooth((part - SINKS) / (1 - SINKS))), 0)
            way = self.katana(self.blade[1], side) if sinks else lies
        matrix = way @ lies.T
        return matrix, place - matrix @ holds

    def outside(self, t, side):
        """What everybody else sees: how the body is turned, and how the arm and the katana in the hand move."""
        pivot, hang = (RIGHT, LEFT)[side < 0] * np.array([-1, 1, 1]), frame(DOWN, AHEAD)
        rest = bone((0, 0, 0), rotation=HOLDING)[0]
        turned = math.radians(mix(*self.path(0, lambda part: mix(*self.turned, part), t))) * side
        body = np.array([[math.cos(turned), 0, math.sin(turned)], [0, 1, 0], [-math.sin(turned), 0, math.cos(turned)]])

        def arm(part):
            way = self.toward(mix(*self.arm, part), side) + DOWN * self.low
            return frame(way, self.toward(mix(*self.arm, part) + 90, side)) @ hang.T

        arm = body.T @ self.turn(rest, arm, t)
        lies, holds = at_rest(side, "third_person")
        way = self.turn(rest @ lies, lambda part: self.katana(mix(*self.blade_outside, part), side), t)
        matrix = arm.T @ body.T @ way @ lies.T
        return body, (arm, pivot - arm @ pivot), (matrix, holds - matrix @ holds)


# Where the hand leaves the own view, as a part of the way back, and how deep it goes
SINKS, DEEP = 0.45, 15
# The hand holds the katana flat and carries it across the whole view, at the height of the chest
SWING = Move(0, (0.9, 3.8, 6.5), ((7, -5.5, -9), (-3, -5, -11), (-15, -5.5, -9.5)), (112, -25), (80, -62), (104, -100), (-32, 34), low=0.25)
# Short and steep, from high outside to low inside
CUT = Move(55, (0.7, 2.5, 5), ((6.5, 3, -10), (1.5, -3, -12.5), (-3.5, -9.5, -10)), (72, -62), (78, -52), (112, -72), (-9, 9))
# Almost straight down
LAST = Move(83, (0.8, 2.4, 4.5), ((1.5, 5, -10), (0.5, -2, -12.5), (-0.5, -11, -10)), (74, -66), (92, -46), (132, -66), (-3, 3))


def at_rest(side, view):
    """Which way the katana lies in the hand, and where the hand holds it: in front of the eyes, or from the feet of somebody whose arm hangs straight down."""
    from .katana_looks import DISPLAY, LEFT_DISPLAY
    found = moves((DISPLAY, LEFT_DISPLAY)[side < 0][view], view == "first_person", side < 0)
    lies, place = join(hand_of(side, view), bone(HOOK, found["position"], found["rotation"]))
    grip = lies @ (found["scale"] * GRIP + HOOK) + place
    if view == "first_person":
        lies, grip = LOOK @ lies, LOOK @ (grip - HOOK)
    return lies @ frame(BLADE, EDGE), grip


def hand_of(side, view):
    if view == "third_person":
        return ON_LEFT_HAND if side < 0 else ON_HAND
    return LEFT_FIRST_PERSON if side < 0 else join(join(ARM_IN_VIEW, ITEM_IN_VIEW), ON_HAND)


def without(taken, expression):
    """Takes away a part of what the game does by itself."""
    return [times(-taken, expression)] if expression and taken > 0.005 else []


def animation(move, side=1, late=False, length=None):
    """late: it doesn't begin together with the arm, so that may be anywhere at first. length: as long as the movement itself if there is none."""
    name, pivot, item_bone = ("right", RIGHT, ITEM_BONE) if side > 0 else ("left", LEFT, LEFT_ITEM_BONE)
    end = length or math.ceil(move.times[2] * 2) / 2
    last, bones = {}, {}

    def write(bone_name, channel, t, values):
        bones.setdefault(bone_name, {}).setdefault(channel, {})[f"{t / 20:.3f}"] = values

    def angles_of(key, move, pivot):
        place, last[key] = as_bone(move, pivot, last.get(key))
        return place, last[key]

    for t in ticks(end):
        # How much of the swing of the game is taken away, and how much of everything else that the arm does
        vanilla = min(t if late else 1, end - t, 1)
        other = min(t / 1.5, max(move.times[2] - t, 0) / 1.5, 1, vanilla)
        body, arm, held = move.outside(t, side)
        turned = math.degrees(math.atan2(-body[0, 2], body[0, 0]))

        # In the own view the arm itself can't be seen, only what it holds
        if side > 0:
            view = join(join(back(ARM_IN_VIEW), join(inside(EYES, move.seen(t, side)), ARM_IN_VIEW)), ITEM_IN_VIEW)
        else:
            view = join(inside(EYES, move.seen(t, side)), bone(LEFT_ITEM_BONE, (0, 0, -1)))
        (seen, seen_angles), (place, angles) = angles_of("seen", view, item_bone), angles_of("held", held, item_bone)
        write(f"{name}item", "position", t, [either(a, b) for a, b in zip(seen - (0, 0, -1), place)])
        write(f"{name}item", "rotation", t, [either(a, b) for a, b in zip(seen_angles, angles)])

        angles = angles_of("arm", arm, pivot)[1] - HOLDING * (1 - other)
        own = OWN_VIEW if side > 0 else {"position": (None,) * 3, "rotation": (None,) * 3}
        if side > 0:
            write("rightarm", "position", t, [either(sum_of(0, *without(vanilla, part)), 0) for part in own["position"]])
        write(f"{name}arm", "rotation", t, [either(sum_of(0, *without(vanilla, part)), sum_of(angle, *without(other, "this"), *without(vanilla - other, game)))
                                            for angle, part, game in zip(angles, own["rotation"], OUTSIDE[f"{name}arm"])])
        # Whoever fights looks at the other one all the time
        write("head", "rotation", t, [0, only_outside(-turned), 0])
        write("body", "rotation", t, [0, only_outside(sum_of(turned, *without(vanilla if side > 0 else 0, OUTSIDE["body"][1]))), 0])
        if move is SWING:
            # The other arm goes back for balance
            swings = math.sin(math.pi * smooth(min(t / move.times[2], 1)))
            write("leftarm", "rotation", t, [only_outside(sum_of(20 * swings, *without(vanilla, OUTSIDE["leftarm"][0]))), 0, only_outside(-14 * swings)])
        elif side > 0 and length:
            write("leftarm", "rotation", t, [only_outside(sum_of(0, *without(vanilla, OUTSIDE["leftarm"][0]))), 0, 0])
    return {"animation_length": end / 20, "bones": bones}


def build():
    moving = {f"{name}{'_late' if late else ''}": animation(move, late=late, length=LENGTH) for name, move in (("swing", SWING), ("cut_right", CUT)) for late in (False, True)}
    moving |= {"cut_left": animation(CUT, side=-1, late=True), "cut_last": animation(LAST, late=True)}
    # While everybody waits for the next click, nothing happens
    waiting = {name: {"loop": True, "bones": {"waist": {"rotation": [0, 0, 0]}}} for name in ("ready", "ready_swing", "ready_cut_right")}
    return {f"animation.quality_of_life.katana.{name}": made for name, made in (moving | waiting).items()}
