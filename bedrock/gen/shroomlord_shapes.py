"""The shapes and the movements of the Shroomlord, read from and calculated like the client code of the Java mod.

Java calculates his pose anew for every picture. Here the pose of every act is calculated ahead, for every quarter of a tick, and written as an
animation with as few key frames as it needs. What depends on how he walks, looks and breathes stays a formula.
"""
import math
import re

from .lib import ROOT, Model

CODE = ROOT / "src/main/java/qualityoflife/client/shroom"
GROUND, DEPTH = 24.0, 68.0
# In the order of the enum in Shroomlord.java, with dying at the end. scripts/shroomlord/acts.js has the same list.
ACTS = {"awakening": 60, "charging": 12, "shooting": 10, "smashing": 24, "sinking": 15, "rising": 20, "calling": 40, "bursting": 60, "dying": 40}
HIT_TICK, BULGE_TICKS, CALL_TICK, SWELL_TICK, BURST_TICK = 12, 5, 12, 18, 40
MUSHROOMS = [f"shroom{i}" for i in range(8)]


def shapes():
    """{name: (parent, place, angles in radians, boxes)} out of ShroomlordShapes.java."""
    text = (CODE / "ShroomlordShapes.java").read_text()
    found = {}
    for name, rest in re.findall(r'parts\.put\("([a-z0-9_/]+)", part\((.*?)\)\);', text, re.S):
        boxes = []
        for box in re.findall(r"box\(([^)]*)\)", rest):
            u, v, x, y, z, w, h, d, *shrink = (float(n) for n in box.split(","))
            box = [int(u), int(v), x, y, z, int(w), int(h), int(d)]
            if shrink:
                box.append({"inflate": -shrink[0]})
            boxes.append(tuple(box))
        numbers = [float(n) for n in rest.split("box(")[0].split(",")[:6]]
        path = name.split("/")
        found[path[-1]] = (path[-2] if len(path) > 1 else "root", numbers[:3], [math.radians(a) for a in numbers[3:]], boxes)
    return found


SHAPES = shapes()


def model():
    made = Model().part("root")
    for name, (parent, place, turn, boxes) in SHAPES.items():
        made.part(name, parent, at=place, turn=turn, boxes=boxes)
    return made


def clamp(value, low=0.0, high=1.0):
    return min(max(value, low), high)


def lerp(part, a, b):
    return a + part * (b - a)


def smooth(value):
    value = clamp(value)
    return value * value * (3 - 2 * value)


class Part:
    def __init__(self, turn=(0, 0, 0)):
        self.x = self.y = self.z = 0.0
        self.xRot, self.yRot, self.zRot = turn
        self.xScale = self.yScale = self.zScale = 1.0


class Pose:
    """One picture of him, with the same names as in ShroomlordModel.java. Places are measured from where a part is when he stands still."""

    def __init__(self):
        self.parts = {name: Part(shape[2]) for name, shape in SHAPES.items()}
        self.parts["root"] = Part()
        for name, part in self.parts.items():
            setattr(self, name, part)

    def stand(self):
        """How he holds himself between two breaths."""
        self.jaw.xRot += 0.05
        self.turn_arms(0, 0.05, -0.06)
        return self

    def turn_arms(self, forward, out, elbows):
        self.left_arm.xRot += forward
        self.right_arm.xRot += forward
        self.left_arm.zRot -= out
        self.right_arm.zRot += out
        self.left_forearm.xRot += elbows
        self.right_forearm.xRot += elbows

    def scale_cap(self, wide, high):
        self.cap.xScale *= wide
        self.cap.zScale *= wide
        self.cap.yScale *= high

    def raise_arms(self, up):
        for arm, forearm, side in ((self.left_arm, self.left_forearm, 1), (self.right_arm, self.right_forearm, -1)):
            arm.xRot = lerp(up, arm.xRot, -2.9)
            arm.zRot = lerp(up, arm.zRot, side * 0.55)
            forearm.xRot = lerp(up, forearm.xRot, -0.5)

    def swell(self, much, time):
        tremble = 0.02 * math.sin(time * 2.7) * abs(much)
        self.scale_cap(1 + 0.16 * much + tremble, 1 + 0.34 * much - tremble)
        self.body.xRot -= 0.2 * much
        self.body.xScale *= 1 + 0.06 * much
        self.body.zScale *= 1 + 0.1 * much
        self.head.xRot -= 0.14 * much
        self.head.zRot += tremble
        self.jaw.xRot += 0.22 * much
        self.turn_arms(0.45 * much, 0.3 * much, -0.7 * much)

    def charging(self, time):
        self.swell(smooth(time / ACTS["charging"]), time)

    def shooting(self, time):
        time = clamp(time / ACTS["shooting"])
        left = 1 - time
        self.swell(math.cos(time * 9) * left * left, 0)
        lunge = math.sin(math.pi * min(time * 1.9, 1)) * (1 if time < 0.27 else left)
        self.body.xRot += 0.34 * lunge
        self.head.xRot += 0.1 * lunge
        self.jaw.xRot += 0.25 * left + 0.55 * lunge

    def smashing(self, time):
        down = HIT_TICK - 1
        lift = smooth(time / 6.5)
        hit = clamp((time - down + 2.6) / 2.6) ** 2
        back = smooth((time - down - 4) / (ACTS["smashing"] - down - 4))
        for arm, forearm, side in ((self.left_arm, self.left_forearm, 1), (self.right_arm, self.right_forearm, -1)):
            arm.xRot = lerp(back, lerp(hit, lerp(lift, arm.xRot, -2.75), -1.25), arm.xRot)
            arm.zRot = lerp(back, lerp(hit, lerp(lift, arm.zRot, side * 0.5), side * 0.24), arm.zRot)
            forearm.xRot = lerp(back, lerp(hit, lerp(lift, forearm.xRot, -0.75), -0.05), forearm.xRot)
        shock = 0 if time < down else math.cos((time - down) * 1.3) * math.exp(-0.45 * (time - down))
        self.body.xRot += lerp(back, lerp(hit, -0.3 * lift, 0.55), 0)
        self.body.y += lerp(back, lerp(hit, -2 * lift, 3), 0)
        self.head.xRot += lerp(back, lerp(hit, -0.2 * lift, -0.35), 0)
        self.jaw.xRot += 0.6 * lift * (1 - back)
        self.cap.xRot += 0.14 * shock
        self.scale_cap(1 + 0.08 * shock, 1 - 0.16 * shock)

    def sinking(self, time):
        way = clamp(time / ACTS["sinking"])
        up = smooth(way / 0.45)
        self.root.y += DEPTH * way * way
        self.root.yRot += 1.6 * way * way
        self.body.zRot += 0.07 * math.sin(time * 1.7)
        self.raise_arms(up)
        self.jaw.xRot += 0.4 * up
        self.scale_cap(1 - 0.06 * up, 1 + 0.1 * up)

    def rising(self, time):
        way = clamp((time - BULGE_TICKS) / 8)
        left = 1 - way
        out = 1 - left * left * (3.4 * left - 2.4)
        land = smooth((time - BULGE_TICKS - 5) / 9)
        self.root.y += DEPTH * (1 - out)
        self.root.yRot -= 0.9 * left * left
        self.raise_arms(1 - land)
        roar = smooth((time - 9) / 3) * (1 - smooth((time - 15) / 5))
        self.jaw.xRot += 0.7 * roar
        self.head.xRot -= 0.25 * roar
        self.body.xRot -= 0.1 * roar
        self.scale_cap(1 - 0.05 * left, 1 + 0.2 * left * way * 4 - 0.08 * roar)

    def bursting(self, time):
        limp = smooth(time / 7) * (1 - smooth((time - SWELL_TICK) / 8))
        full = smooth((time - SWELL_TICK) / (BURST_TICK - SWELL_TICK - 2))
        opened = smooth((time - BURST_TICK + 1) / 2.5)
        back = smooth((time - BURST_TICK - 9) / (ACTS["bursting"] - BURST_TICK - 9))
        shake = math.sin(time * 2.9) * opened * (1 - back)
        self.swell(1.25 * full * (1 - opened), time)
        wide = opened * (1 - back)
        self.turn_arms(-0.35 * wide + 0.05 * shake + 0.12 * limp, 1.15 * wide - 0.08 * limp, -0.25 * wide)
        self.body.xRot += 0.22 * full * (1 - opened) - 0.16 * wide + 0.2 * limp
        self.head.xRot += 0.32 * limp - 0.3 * wide
        self.head.zRot += 0.05 * shake
        self.jaw.xRot += 0.9 * wide + 0.05 * shake
        self.scale_cap(1 + 0.16 * wide + 0.02 * shake + 0.03 * limp, 1 - 0.16 * wide - 0.1 * limp)

    def calling(self, time):
        up = smooth(time / 9) * (1 - smooth((time - 29) / 11))
        roar = smooth((time - CALL_TICK + 3) / 4) * (1 - smooth((time - 27) / 7))
        shake = math.sin(time * 2.9) * roar
        self.raise_arms(up)
        self.turn_arms(0.06 * shake, -0.35 * roar, 0.3 * roar + 0.1 * shake)
        self.body.xRot -= 0.12 * up + 0.12 * roar
        self.head.xRot -= 0.35 * roar
        self.head.zRot += 0.04 * shake
        self.jaw.xRot += 0.85 * roar + 0.05 * shake
        self.scale_cap(1 + 0.07 * roar + 0.015 * shake, 1 - 0.06 * up + 0.2 * roar)

    def awakening(self, time):
        def heave(start, ticks):
            return 1 - (1 - clamp((time - start) / ticks)) ** 3
        grown = 0.3 * heave(5, 11) + 0.32 * heave(20, 11) + 0.38 * heave(33, 12)
        size = 0.6 + 0.4 * smooth((time - 4) / 40)
        self.root.y += DEPTH * (1 - grown) * size + GROUND * (1 - size)
        self.root.xScale = self.root.yScale = self.root.zScale = size
        strain = smooth((time - 4) / 8) * (1 - smooth((time - 42) / 4))
        self.root.zRot += 0.025 * math.sin(time * 1.9) * strain
        self.root.yRot += 0.05 * math.sin(time * 0.45) * strain
        prop = smooth((time - 12) / 6) * (1 - smooth((time - 36) / 9))
        for arm, forearm, side in ((self.left_arm, self.left_forearm, 1), (self.right_arm, self.right_forearm, -1)):
            arm.zRot = lerp(prop, arm.zRot, side * -1.25)
            forearm.zRot = lerp(prop, forearm.zRot, side * 1.1)
        self.head.xRot += 0.45 * (1 - smooth((time - 28) / 14))
        roar = smooth((time - 44) / 4) * (1 - smooth((time - 54) / 6))
        shake = math.sin(time * 2.9) * roar
        self.body.xRot -= 0.2 * roar
        self.head.xRot -= 0.3 * roar
        self.head.zRot += 0.05 * shake
        self.jaw.xRot += 0.85 * roar + 0.05 * shake
        self.turn_arms(0.35 * roar, 0.75 * roar, -0.8 * roar)
        self.scale_cap(1 + 0.07 * roar + 0.015 * shake, 1 + 0.14 * roar)

    def dying(self, time):
        kneel = smooth(time / 9)
        melt = smooth((time - 17) / 19)
        look = smooth((time - 9) / 5) * (1 - smooth((time - 15) / 6))
        for leg in (self.left_leg, self.right_leg):
            leg.xRot += 1.35 * kneel
            leg.y += 9 * kneel
        self.body.y += 9 * kneel
        self.body.xRot += 0.22 * kneel + 0.2 * melt
        self.body.zRot += 0.1 * melt + 0.03 * math.sin(time * 1.3)
        self.turn_arms(-0.75 * kneel, 0.12 * kneel, -0.55 * kneel)
        self.head.xRot += 0.35 * kneel - 0.6 * look - 0.3 * melt
        self.jaw.xRot += 0.3 * kneel + 0.4 * look
        self.veil_front.xRot -= 0.5 * kneel
        self.veil_back.xRot += 0.6 * kneel
        self.root.y += 33 * melt * melt
        self.scale_cap(1 + 0.12 * melt, 1 - 0.3 * melt)
        self.cap.zRot += 0.12 * melt
        crumble = smooth((time - 34) / 6)
        self.scale_cap(1 - 0.35 * crumble, 1 - 0.55 * crumble)
        self.cap.xRot += 0.04 * math.sin(time * 3.1) * melt


def change(act, time):
    """How far every part moves, turns and grows in an act: {(part, channel): three numbers} in the units of Bedrock."""
    before, after = Pose(), Pose()
    if act != "dying":
        before.stand()
        after.stand()
    getattr(after, act)(time)
    moves = {}
    for name, part in after.parts.items():
        old = before.parts[name]
        moves[name, "rotation"] = [math.degrees(getattr(part, axis) - getattr(old, axis)) for axis in ("xRot", "yRot", "zRot")]
        moves[name, "position"] = [part.x - old.x, old.y - part.y, part.z - old.z]
        moves[name, "scale"] = [part.xScale, part.yScale, part.zScale]
    return moves


def fewer(times, values, tolerance):
    """Leaves out all key frames that lie on a straight line between two others, or almost."""
    def split(a, b):
        worst, where = 0, None
        for i in range(a + 1, b):
            part = (times[i] - times[a]) / (times[b] - times[a])
            off = max(abs(lerp(part, p, q) - v) for p, q, v in zip(values[a], values[b], values[i]))
            if off > worst:
                worst, where = off, i
        return split(a, where)[:-1] + split(where, b) if worst > tolerance else [a, b]
    return split(0, len(times) - 1)


def baked(act):
    """An act as an animation with key frames."""
    steps = [i / 4 for i in range(ACTS[act] * 4 + 1)]
    poses = [change(act, time) for time in steps]
    bones = {}
    for part, kind in poses[0]:
        values = [pose[part, kind] for pose in poses]
        still = 1 if kind == "scale" else 0
        tolerance = {"rotation": 0.25, "position": 0.06, "scale": 0.003}[kind]
        if max(abs(v - still) for three in values for v in three) <= tolerance / 2:
            continue
        frames = {str(round(steps[i] / 20, 4)): [round(v, 3) for v in values[i]] for i in fewer(steps, values, tolerance)}
        bones.setdefault(part, {})[kind] = frames
    return {"loop": "hold_on_last_frame", "animation_length": ACTS[act] / 20, "bones": bones}


# The variables that the formulas below use. An angle in Molang is in degrees.
DEGREE = 57.2958
SETUP = ["v.act = 0;", "v.since = -100;", "v.anger = 0;"]
EVERY_FRAME = [
    "v.since = q.property('quality_of_life:act') == v.act ? v.since : q.life_time;",
    "v.act = q.property('quality_of_life:act');",
    "v.time = (q.life_time - v.since) * 20;",
    "v.anger = math.clamp(v.anger + (q.property('quality_of_life:angry') ? 1 : -1) * q.delta_time, 0, 1);",
    "v.age = q.life_time * 20;",
    f"v.breath = math.lerp(math.sin(v.age * {0.06 * DEGREE:.4f}), 1.6 * math.sin(v.age * {0.16 * DEGREE:.4f}), v.anger);",
    f"v.late = math.lerp(math.sin(v.age * {0.06 * DEGREE:.4f} - {0.9 * DEGREE:.4f}), 1.6 * math.sin(v.age * {0.16 * DEGREE:.4f} - {0.9 * DEGREE:.4f}), v.anger);",
    f"v.step = q.modified_distance_moved * {0.55 * DEGREE:.4f};",
    "v.amount = math.min(q.modified_move_speed * 1.5, 1);",
    "v.forward = math.cos(v.step) * v.amount;",
    "v.side = math.sin(v.step) * v.amount;",
]


def d(radians):
    return f"{radians * DEGREE:.3f}"


def breathing():
    bones = {
        "body": {"rotation": [f"{d(0.018)} * v.breath + {d(0.09)} * v.anger", 0, 0], "position": [0, "0.25 * v.breath", 0]},
        "head": {"rotation": [f"-{d(0.012)} * v.late - {d(0.07)} * v.anger", 0, 0]},
        "jaw": {"rotation": [f"{d(0.05)} * (1 + v.late) + {d(0.16)} * v.anger", 0, 0]},
        "cap": {"scale": ["1 - 0.008 * v.late", "1 + 0.018 * v.late", "1 - 0.008 * v.late"]},
        "left_arm": {"rotation": [f"{d(0.04)} * v.breath", 0, f"-{d(0.05)} - {d(0.03)} * v.late - {d(0.08)} * v.anger"]},
        "right_arm": {"rotation": [f"{d(0.04)} * v.breath", 0, f"{d(0.05)} + {d(0.03)} * v.late + {d(0.08)} * v.anger"]},
        "left_forearm": {"rotation": [f"-{d(0.06)} - {d(0.2)} * v.anger", 0, 0]},
        "right_forearm": {"rotation": [f"-{d(0.06)} - {d(0.2)} * v.anger", 0, 0]},
    }
    for i, name in enumerate(MUSHROOMS):
        bones[name] = {"rotation": [0, 0, f"{d(0.05)} * math.sin(v.age * {0.11 * DEGREE:.4f} + {i * 1.7 * DEGREE:.2f})"]}
    return {"loop": True, "bones": bones}


def walking():
    """Slow and heavy, on short legs, so all of him rolls from side to side."""
    def leg(sign):
        # The foot must not go into the ground: how far the toes or the heel of a turned leg would be in it
        turn = f"({sign}{d(0.7)} * v.forward)"
        foot = f"({sign}v.forward > 0 ? 10 : 6)"
        deep = f"math.max(0, 14 * math.cos({turn}) + {foot} * math.sin(math.abs({turn})) - 14)"
        return {"rotation": [f"{sign}{d(0.7)} * v.forward", 0, 0], "position": [0, f"3 * math.max({sign}v.side, 0) + {deep}", 0]}

    bones = {
        "left_leg": leg(""), "right_leg": leg("-"),
        "body": {"rotation": [f"{d(0.07)} * v.amount", f"{d(0.16)} * v.forward", f"{d(0.09)} * v.side"], "position": ["-1.2 * v.side", "1.4 * math.abs(v.side)", 0]},
        "head": {"rotation": [0, f"-{d(0.12)} * v.forward", f"-{d(0.05)} * v.side"]},
        "cap": {"rotation": [f"{d(0.04)} * math.cos(2 * v.step - {0.8 * DEGREE:.2f}) * v.amount", 0, f"{d(0.06)} * math.sin(v.step - {DEGREE:.2f}) * v.amount"]},
        "left_arm": {"rotation": [f"-{d(0.6)} * v.forward", 0, 0]},
        "right_arm": {"rotation": [f"{d(0.6)} * v.forward", 0, 0]},
        "left_forearm": {"rotation": [f"-{d(0.25)} * v.amount - {d(0.2)} * v.forward", 0, 0]},
        "right_forearm": {"rotation": [f"-{d(0.25)} * v.amount + {d(0.2)} * v.forward", 0, 0]},
        "veil_front": {"rotation": [f"-{d(0.12)} * v.amount - {d(0.1)} * math.abs(v.side)", 0, 0]},
        "veil_back": {"rotation": [f"{d(0.18)} * v.amount - {d(0.1)} * math.abs(v.side)", 0, 0]},
        "veil_left": {"rotation": [0, 0, f"-{d(0.08)} * v.side"]},
        "veil_right": {"rotation": [0, 0, f"-{d(0.08)} * v.side"]},
    }
    for i, name in enumerate(MUSHROOMS):
        bones[name] = {"rotation": [0, 0, f"{d(0.1)} * math.sin(2 * v.step + {i * DEGREE:.2f}) * v.amount"]}
    return {"loop": True, "bones": bones}


def looking():
    return {"loop": True, "bones": {"head": {"rotation": ["0.6 * q.target_x_rotation", "0.8 * q.target_y_rotation", 0]}}}
