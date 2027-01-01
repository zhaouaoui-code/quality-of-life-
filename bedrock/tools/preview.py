#!/usr/bin/env python3
"""Draws models of the add-on, also in the middle of an animation, without the game.

    python3 bedrock/tools/preview.py out.png quality_of_life:graze                                        an entity, from four sides
    python3 bedrock/tools/preview.py out.png quality_of_life:graze --play animation.x.walk --at 0,.25,.5  an animation at these seconds (also several names with commas)
    python3 bedrock/tools/preview.py out.gif quality_of_life:graze --play animation.x.walk --until 2      the same as a moving picture
    python3 bedrock/tools/preview.py out.png geometry.quality_of_life.battery --texture textures/x/y      any model with a texture. For blocks with several: --texture side=textures/a,top=textures/b
--set query.modified_move_speed=.5,variable.x=1 sets what the formulas ask for, --view yaw,pitch turns the camera (several with /), --size 400.
Without --texture and --geometry it draws what the render controllers say, with everything that they ask for from --set. What an entity works out in its scripts has to be given there too.
Needs the built add-on in bedrock/build. Vanilla models and animations are found if the folder of Mojang's bedrock-samples is given with --samples.
"""
import argparse
import functools
import math
import re
import sys
from fnmatch import fnmatch
from pathlib import Path

import numpy as np
from PIL import Image

sys.path.insert(0, str(Path(__file__).resolve().parent))
from check import RP, files, load  # noqa: E402

load = functools.cache(load)


class Molang:
    """Enough of the formula language of Bedrock to play animations."""
    WORDS = re.compile(r"\s*(?:(\d+\.?\d*(?:[eE][+-]?\d+)?|\.\d+)f?|([A-Za-z_][\w.]*)|'([^']*)'|(\?\?|&&|\|\||[<>=!]=|[-+*/()<>?:,!;={}\[\]]))")

    def __init__(self, values, arrays=None):
        self.values = {k.lower(): v for k, v in values.items()}
        self.arrays = {k.lower(): [entry.lower() for entry in v] for k, v in (arrays or {}).items()}
        # What the animations before this one have made of a bone, for each axis. A formula calls it "this"
        self.this = (0.0, 0.0, 0.0)

    def __call__(self, text):
        if isinstance(text, (int, float)):
            return float(text)
        self.words, at = [], 0
        text = text.strip()
        while at < len(text):
            m = self.WORDS.match(text, at)
            if not m:
                raise ValueError(f"can't read {text!r} at {at}")
            self.words.append(("n", float(m[1])) if m[1] else ("w", m[2].lower()) if m[2] else ("s", m[3]) if m[3] is not None else ("o", m[4]))
            at = m.end()
        self.at = 0
        result = 0.0
        while self.at < len(self.words):
            if self.peek("return"):
                self.at += 1
            if self.at + 1 < len(self.words) and self.words[self.at + 1] == ("o", "=") and self.words[self.at][0] == "w":
                name = self.words[self.at][1]
                self.at += 2
                result = self.values[self.long(name)] = self.choice()
            else:
                result = self.choice()
            if not self.take(";") and self.at < len(self.words):
                raise ValueError(f"something is left over in {text!r}")
        return float(result) if not isinstance(result, str) else result

    def peek(self, word):
        return self.at < len(self.words) and self.words[self.at] == ("w", word)

    def take(self, *signs):
        if self.at < len(self.words) and self.words[self.at][0] == "o" and self.words[self.at][1] in signs:
            self.at += 1
            return self.words[self.at - 1][1]
        return None

    def choice(self):
        value = self.either()
        if self.take("?"):
            yes = self.choice()
            if self.take(":"):
                no = self.choice()
                return yes if value else no
            return yes if value else 0.0
        if self.take("??"):
            self.choice()
        return value

    def either(self):
        value = self.both()
        while self.take("||"):
            other = self.both()
            value = float(bool(value) or bool(other))
        return value

    def both(self):
        value = self.compare()
        while self.take("&&"):
            other = self.compare()
            value = float(bool(value) and bool(other))
        return value

    def compare(self):
        value = self.sum()
        while sign := self.take("<", ">", "<=", ">=", "==", "!="):
            other = self.sum()
            value = float({"<": lambda: value < other, ">": lambda: value > other, "<=": lambda: value <= other, ">=": lambda: value >= other, "==": lambda: value == other, "!=": lambda: value != other}[sign]())
        return value

    def sum(self):
        value = self.product()
        while sign := self.take("+", "-"):
            other = self.product()
            value = value + other if sign == "+" else value - other
        return value

    def product(self):
        value = self.single()
        while sign := self.take("*", "/"):
            other = self.single()
            value = value * other if sign == "*" else (value / other if other else 0.0)
        return value

    @staticmethod
    def long(name):
        head, _, rest = name.partition(".")
        return {"q": "query", "v": "variable", "t": "temp", "c": "context"}.get(head, head) + "." + rest

    def single(self):
        if self.take("-"):
            return -self.single()
        if self.take("!"):
            return float(not self.single())
        if self.take("("):
            value = self.choice()
            self.take(")")
            return value
        kind, word = self.words[self.at]
        self.at += 1
        if kind != "w":
            return word
        arguments = []
        if self.take("("):
            while not self.take(")"):
                arguments.append(self.choice())
                self.take(",")
        name = self.long(word)
        # Only render controllers talk about these
        if name in self.arrays and self.take("["):
            at = self.choice()
            self.take("]")
            return self.arrays[name][max(int(at), 0) % len(self.arrays[name])]
        if name.startswith(("texture.", "geometry.", "material.")):
            return name
        if name.startswith("math."):
            return self.math(name[5:], arguments)
        if name in ("query.property", "query.block_state"):
            return self.values.get(f"{name}.{arguments[0]}".lower(), 0.0)
        return self.values.get(name, 0.0)

    @staticmethod
    def math(name, a):
        r = math.radians
        return {"cos": lambda: math.cos(r(a[0])), "sin": lambda: math.sin(r(a[0])), "abs": lambda: abs(a[0]), "min": lambda: min(a), "max": lambda: max(a), "pi": lambda: math.pi,
                "clamp": lambda: min(max(a[0], a[1]), a[2]), "lerp": lambda: a[0] + (a[1] - a[0]) * a[2], "mod": lambda: math.fmod(a[0], a[1]), "floor": lambda: float(math.floor(a[0])),
                "ceil": lambda: float(math.ceil(a[0])), "round": lambda: float(round(a[0])), "trunc": lambda: float(int(a[0])), "sqrt": lambda: math.sqrt(max(a[0], 0)), "pow": lambda: a[0] ** a[1],
                "exp": lambda: math.exp(a[0]), "ln": lambda: math.log(a[0]) if a[0] > 0 else 0.0, "atan2": lambda: math.degrees(math.atan2(a[0], a[1])), "atan": lambda: math.degrees(math.atan(a[0])),
                "asin": lambda: math.degrees(math.asin(a[0])), "acos": lambda: math.degrees(math.acos(a[0])), "random": lambda: (a[0] + a[1]) / 2, "random_integer": lambda: float(round((a[0] + a[1]) / 2)),
                "hermite_blend": lambda: 3 * a[0] ** 2 - 2 * a[0] ** 3, "lerprotate": lambda: a[0] + ((a[1] - a[0] + 180) % 360 - 180) * a[2], "sign": lambda: float((a[0] > 0) - (a[0] < 0))}[name]()


def three(value, molang, usual=0.0):
    if value is None:
        return np.full(3, usual)
    if isinstance(value, dict):
        value = value.get("vector", value.get("post", value.get("pre")))
        if isinstance(value, dict):
            value = value.get("vector")
    if not isinstance(value, list):
        value = [value] * 3
    made = []
    for v, this in zip(value, molang.this):
        molang.values["this."] = float(this)
        made.append(molang(v))
    return np.array(made, float)


def channel(value, time, molang, usual=0.0):
    """A value of an animation at a time, with keyframes or without."""
    if isinstance(value, dict) and not {"vector", "post", "pre"} & set(value):
        frames = sorted((float(k), v) for k, v in value.items())
        if time <= frames[0][0]:
            return three(frames[0][1], molang, usual)
        for (t0, a), (t1, b) in zip(frames, frames[1:]):
            if time <= t1:
                first = three(a, molang, usual)
                second = three(b["pre"] if isinstance(b, dict) and "pre" in b else b, molang, usual)
                return first + (second - first) * ((time - t0) / (t1 - t0))
        return three(frames[-1][1], molang, usual)
    return three(value, molang, usual)


def turn(angles):
    x, y, z = (math.radians(a) for a in angles)
    rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return rz @ ry @ rx


FLIP = np.array([-1, 1, 1])
TURN = np.array([-1, -1, 1])


def pose(bones, animations, time, values):
    """The place of every bone, as a matrix and a shift. Everything is mirrored to the right-handed space that Blockbench uses."""
    found = {}
    by_name = {b["name"].lower(): b for b in bones}
    moves = {}
    for animation in animations:
        length = animation.get("animation_length")
        at = time
        if length:
            at = time % length if animation.get("loop") is True else min(time, length)
        now = dict(values)
        now.update({"query.anim_time": at, "query.life_time": time})
        molang = Molang(now)
        if "anim_time_update" in animation:
            at = molang(animation["anim_time_update"])
            if length:
                at = at % length if animation.get("loop") is True else min(at, length)
            molang.values["query.anim_time"] = at
        for name, parts in animation.get("bones", {}).items():
            move = moves.setdefault(name.lower(), {"rotation": np.zeros(3), "position": np.zeros(3), "scale": np.ones(3)})
            if animation.get("override_previous_animation"):
                move.update({channel: np.ones(3) if channel == "scale" else np.zeros(3) for channel in parts if channel in move})
            if "rotation" in parts:
                molang.this = move["rotation"]
                move["rotation"] = move["rotation"] + channel(parts["rotation"], at, molang)
            if "position" in parts:
                molang.this = move["position"]
                move["position"] = move["position"] + channel(parts["position"], at, molang)
            if "scale" in parts:
                molang.this = move["scale"]
                move["scale"] = move["scale"] * channel(parts["scale"], at, molang, 1.0)

    def place(name):
        if name in found:
            return found[name]
        bone = by_name[name]
        base = place(bone["parent"].lower()) if bone.get("parent") and bone["parent"].lower() in by_name else (np.eye(3), np.zeros(3))
        move = moves.get(name, {"rotation": np.zeros(3), "position": np.zeros(3), "scale": np.ones(3)})
        pivot = np.array(bone.get("pivot", [0, 0, 0]), float) * FLIP
        matrix = turn((np.array(bone.get("rotation", [0, 0, 0]), float) + move["rotation"]) * TURN) @ np.diag(move["scale"])
        shift = pivot + move["position"] * FLIP - matrix @ pivot
        found[name] = (base[0] @ matrix, base[0] @ shift + base[1])
        return found[name]

    return {name: place(name) for name in by_name}


def faces(cube, mirrored):
    """(side, uv start, uv size, material) for every side of a cube."""
    w, h, d = cube["size"]
    uv = cube.get("uv", [0, 0])
    if isinstance(uv, list):
        w, h, d = (math.floor(v) for v in (w, h, d))
        u, v = uv
        made = {"east": ([0, d], [d, h]), "west": ([d + w, d], [d, h]), "up": ([d + w, d], [-w, -d]), "down": ([d + 2 * w, 0], [-w, d]), "south": ([2 * d + w, d], [w, h]), "north": ([d, d], [w, h])}
        if cube.get("mirror", mirrored):
            made["east"], made["west"] = made["west"], made["east"]
            made = {side: ([start[0] + size[0], start[1]], [-size[0], size[1]]) for side, (start, size) in made.items()}
        for side, (start, size) in made.items():
            yield side, [start[0] + u, start[1] + v], size, None, 0
    else:
        for side, face in uv.items():
            start, size = face["uv"], face.get("uv_size", [0, 0])
            if side in ("up", "down"):
                start, size = [start[0] + size[0], start[1] + size[1]], [-size[0], -size[1]]
            yield side, start, size, face.get("material_instance"), face.get("uv_rotation", 0)


def layers_of(looks, values, find, picture):
    """What the render controllers draw one over the other: a model, its texture, and the material of each bone that can be seen."""
    made = []
    for entry in looks.get("render_controllers", []):
        name, condition = (entry, 1) if isinstance(entry, str) else next(iter(entry.items()))
        if not Molang(values)(condition):
            continue
        controller = find("render_controllers", lambda data: data.get("render_controllers", {}).get(name))
        molang = Molang(values, {k: v for lists in controller.get("arrays", {}).values() for k, v in lists.items()})

        def chosen(kind, formula):
            name = molang(formula).split(".", 1)[1]
            return next(value for key, value in looks[kind].items() if key.lower() == name)

        model = find("models", lambda data, shape=chosen("geometry", controller["geometry"]): model_in(data, shape))
        bones = {}
        for bone in (b["name"] for b in model.get("bones", [])):
            def last(entries, usual):
                return next((value for entry in reversed(entries) for pattern, value in entry.items() if fnmatch(bone.lower(), pattern.lower())), usual)
            if molang(last(controller.get("part_visibility", []), 1)):
                bones[bone.lower()] = chosen("materials", last(controller["materials"], "material.default"))
        made.append((model, {"*": picture(chosen("textures", controller["textures"][0]))}, bones))
    return made


def model_in(data, shape):
    """Looks for a model in a file, which can also be an old one."""
    return next((m for m in data.get("minecraft:geometry", []) if m["description"]["identifier"] == shape), None) or next(
        ({"description": {"texture_width": v.get("texturewidth", 64), "texture_height": v.get("textureheight", 32)}, "bones": v.get("bones", [])} for k, v in data.items() if k.split(":")[0] == shape), None)


def sides_of(model, textures, animations, time, values, camera, seen=None):
    """Every side of a model as the camera sees it: three corners, where its picture starts and how large that is, the picture, how many dots the model counts in it, the material, the light, and how the picture is turned."""
    about, bones = model["description"], model.get("bones", [])
    places = pose(bones, animations, time, values or {})
    light = {"up": 1.0, "down": 0.5, "north": 0.8, "south": 0.8, "east": 0.62, "west": 0.62}
    for bone in bones:
        name = bone["name"].lower()
        if seen is not None and name not in seen:
            continue
        matrix, shift = places[name]
        for cube in bone.get("cubes", []):
            grow = cube.get("inflate", bone.get("inflate", 0))
            a = np.array(cube["origin"], float)
            s = np.array(cube["size"], float)
            low = np.array([-(a[0] + s[0]), a[1], a[2]]) - grow
            high = np.array([-a[0], a[1] + s[1], a[2] + s[2]]) + grow
            inner = np.eye(3), np.zeros(3)
            if any(cube.get("rotation", [0])):
                pivot = np.array(cube.get("pivot", (a + s / 2)), float) * FLIP
                inner = turn(np.array(cube["rotation"], float) * TURN), None
                inner = inner[0], pivot - inner[0] @ pivot
            x0, y0, z0 = low
            x1, y1, z1 = high
            corners = {"north": [(x1, y1, z0), (x0, y1, z0), (x1, y0, z0)], "south": [(x0, y1, z1), (x1, y1, z1), (x0, y0, z1)], "east": [(x1, y1, z1), (x1, y1, z0), (x1, y0, z1)],
                       "west": [(x0, y1, z0), (x0, y1, z1), (x0, y0, z0)], "up": [(x0, y1, z0), (x1, y1, z0), (x0, y1, z1)], "down": [(x0, y0, z1), (x1, y0, z1), (x0, y0, z0)]}
            for side, start, extent, instance, turned in faces(cube, bone.get("mirror", False)):
                points = [camera @ (matrix @ (inner[0] @ np.array(p) + inner[1]) + shift) for p in corners[side]]
                picture = textures.get(instance) if instance in textures else textures.get("*", textures.get(None))
                if picture is not None:
                    # Some models of the game don't say it
                    dots = about.get("texture_width", picture.shape[1]), about.get("texture_height", picture.shape[0])
                    yield points, start, extent, picture, dots, (seen or {}).get(name, ""), light[side], turned


def draw(model, textures, animations=(), time=0.0, values=None, yaw=-30.0, pitch=20.0, size=400, scale=None, center=None, layers=None):
    """A picture of a model. textures: None -> picture, or names of materials -> pictures. layers: what to draw instead of these two, from layers_of()."""
    camera = turn([pitch, 0, 0]) @ turn([0, yaw + 180, 0])
    quads = [quad for shape, pictures, *seen in layers or [(model, textures)] for quad in sides_of(shape, pictures, animations, time, values, camera, *seen)]
    if not quads:
        return Image.new("RGBA", (size, size), (96, 110, 130, 255))
    every = np.array([p for q in quads for p in (*q[0], q[0][1] + q[0][2] - q[0][0])])
    if scale is None:
        scale = size * 0.86 / max(np.ptp(every[:, 0]), np.ptp(every[:, 1]), 1)
    if center is None:
        center = (every.min(0) + every.max(0)) / 2
    image = np.zeros((size, size, 3)) + (96, 110, 130)
    depth = np.full((size, size), -1e9)
    for (a, b, c), start, extent, texture, (wide, tall), material, shade, turned in quads:
        across, down = b - a, c - a
        n, m = (max(2, int(np.linalg.norm(side) * scale * 1.5) + 2) for side in (across, down))
        u, v = np.meshgrid((np.arange(n) + 0.5) / n, (np.arange(m) + 0.5) / m)
        u, v = u.ravel(), v.ravel()
        points = a + np.outer(u, across) + np.outer(v, down)
        px = (size / 2 + (points[:, 0] - center[0]) * scale).astype(int)
        py = (size / 2 - (points[:, 1] - center[1]) * scale).astype(int)
        for _ in range(int(turned) // 90 % 4):
            u, v = v, 1 - u
        tx = ((start[0] + u * extent[0]) * texture.shape[1] / wide - 1e-6 * np.sign(extent[0] or 1)).astype(int) % texture.shape[1]
        ty = ((start[1] + v * extent[1]) * texture.shape[0] / tall - 1e-6 * np.sign(extent[1] or 1)).astype(int) % texture.shape[0]
        color = texture[ty, tx]
        shines = "emissive" in material
        # A material that shines only leaves out what is black and clear at once, or nothing at all. The less solid the rest is, the less it needs the light of the world
        solid = (color.any(1) if "alpha" in material else True) if shines else color[:, 3] > 20
        keep = (px >= 0) & (px < size) & (py >= 0) & (py < size) & solid
        px, py, z, color = px[keep], py[keep], points[keep, 2], color[keep]
        order = np.argsort(z)
        px, py, z, color = px[order], py[order], z[order], color[order]
        front = z >= depth[py, px] - 1e-6
        px, py, z, color = px[front], py[front], z[front], color[front]
        alpha = color[:, 3:4] / 255
        image[py, px] = color[:, :3] * (shade * alpha + 1 - alpha) if shines else color[:, :3] * shade * alpha + image[py, px] * (1 - alpha)
        depth[py, px] = z
    return Image.fromarray(image.clip(0, 255).astype("uint8"))


def main():
    options = argparse.ArgumentParser()
    options.add_argument("out")
    options.add_argument("what")
    options.add_argument("--texture")
    options.add_argument("--geometry")
    options.add_argument("--play")
    options.add_argument("--at", default="0")
    options.add_argument("--until", type=float)
    options.add_argument("--set", default="")
    options.add_argument("--view", default="-30,20")
    options.add_argument("--size", type=int, default=400)
    options.add_argument("--samples", default="/home/user/mojang/bedrock-samples")
    o = options.parse_args()
    roots = [RP] + ([Path(o.samples) / "resource_pack"] if Path(o.samples).exists() else [])

    def find(folder, test):
        for root in roots:
            for file in files(root, folder):
                found = test(load(file))
                if found is not None:
                    return found
        sys.exit(f"there is no {o.what} in {folder}")

    def picture(path):
        for root in roots:
            for end in (".png", ".tga"):
                if (root / f"{path}{end}").exists():
                    return np.array(Image.open(root / f"{path}{end}").convert("RGBA"), float)
        sys.exit(f"there is no texture {path}")

    looks = {}
    shape = o.what
    if not shape.startswith("geometry."):
        def describe(data):
            about = (data.get("minecraft:client_entity") or data.get("minecraft:attachable") or {}).get("description", {})
            return about if about.get("identifier") == o.what else None
        looks = next((d for root in roots for folder in ("entity", "attachables") for file in files(root, folder) if (d := describe(load(file)))), None) or sys.exit(f"there is no {o.what}")
        shape = o.geometry or looks["geometry"].get("default") or next(iter(looks["geometry"].values()))
    model = find("models", lambda data: model_in(data, shape))
    if o.texture and "=" in o.texture:
        textures = {k: picture(v) for k, v in (part.split("=") for part in o.texture.split(","))}
    else:
        textures = {"*": picture(o.texture or looks["textures"].get("default") or next(iter(looks["textures"].values())))}
    names = o.play.split(",") if o.play else []
    animations = [find("animations", lambda data, n=looks.get("animations", {}).get(n, n): data.get("animations", {}).get(n)) for n in names]
    values = {k: (float(v) if re.fullmatch(r"-?[\d.]+", v) else v) for k, v in (part.split("=") for part in o.set.split(",") if part)}
    views = [tuple(map(float, v.split(","))) for v in o.view.split("/")]
    if not o.play and o.view == "-30,20":
        views = [(-30, 20), (0, 0), (90, 0), (150, 20)]
    times = [i / 20 for i in range(int(o.until * 20))] if o.until else [float(t) for t in o.at.split(",")]
    scale = o.size * 0.72 / max(model["description"].get("visible_bounds_height", 2) * 16, 16) if o.play and "visible_bounds_height" in model["description"] and o.until else None
    center = np.array([0, model["description"].get("visible_bounds_height", 2) * 7, 0]) if scale else None
    rows = []
    for t in times:
        now = {**values, "query.life_time": t, "query.anim_time": t}
        layers = layers_of(looks, now, find, picture) if looks and not o.texture and not o.geometry else None
        rows.append([draw(model, textures, animations, t, values, yaw, pitch, o.size, scale, center, layers) for yaw, pitch in views])
    sheets = []
    for row in rows:
        sheet = Image.new("RGB", (o.size * len(row), o.size))
        for i, part in enumerate(row):
            sheet.paste(part, (i * o.size, 0))
        sheets.append(sheet)
    if o.out.endswith(".gif"):
        sheets[0].save(o.out, save_all=True, append_images=sheets[1:], duration=50, loop=0)
        return
    across = 1 if len(views) > 1 else min(len(sheets), 6)
    result = Image.new("RGB", (sheets[0].width * across, sheets[0].height * math.ceil(len(sheets) / across)))
    for i, sheet in enumerate(sheets):
        result.paste(sheet, (i % across * sheet.width, i // across * sheet.height))
    result.save(o.out)


if __name__ == "__main__":
    main()
