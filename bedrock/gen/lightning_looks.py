"""The looks of lightning: models that are turned to all sides, pictures of bolts, and particles."""
import math
import random

import numpy as np
from PIL import Image, ImageDraw

from .lib import JAVA, block_model, full

SIDES = ("north", "east", "south", "west")
# Java draws its bolts as three hulls inside each other: how wide each is, and its color
HULLS = ((4.5, (0x6F, 0xD8, 0xFF, 0x2D)), (2.4, (0x6F, 0xB8, 0xFF, 0x5A)), (1, (0xE4, 0xF6, 0xFF, 0xE6)))
CELL = 64
# The rows of the sheet with the bolts: single ones, those that sweep around a tesla coil, and those that leave a ball to all sides
SINGLE, SWEEPS, BURSTS = 3, 4, 1
# How many blocks the pictures with the bolts of the coil reach from its ball
COIL_REACH = 0.85


# models

def _turn(x, y, z):
    x, y, z = (math.radians(a) for a in (x, y, z))
    rx = np.array([[1, 0, 0], [0, math.cos(x), -math.sin(x)], [0, math.sin(x), math.cos(x)]])
    ry = np.array([[math.cos(y), 0, math.sin(y)], [0, 1, 0], [-math.sin(y), 0, math.cos(y)]])
    rz = np.array([[math.cos(z), -math.sin(z), 0], [math.sin(z), math.cos(z), 0], [0, 0, 1]])
    return rz @ ry @ rx


def _angles(matrix):
    y = math.asin(max(-1, min(1, -matrix[2, 0])))
    if abs(math.cos(y)) < 1e-6:
        return math.degrees(math.atan2(-matrix[1, 2], matrix[1, 1])), math.degrees(y), 0
    return math.degrees(math.atan2(matrix[2, 1], matrix[2, 2])), math.degrees(y), math.degrees(math.atan2(matrix[1, 0], matrix[0, 0]))


MIRROR, SIGNS = np.array([-1, 1, 1]), np.array([-1, -1, 1])


def turned(cubes, quarters):
    """Turns cubes around the middle of the block: once makes what was in the north be in the east."""
    if quarters == 0:
        return cubes
    quarter = _turn(0, -90 * quarters, 0)
    made = []
    for cube in cubes:
        pivot = np.array(cube.get("pivot", [0, 0, 0]), float) * MIRROR
        matrix = quarter @ _turn(*(np.array(cube.get("rotation", [0, 0, 0]), float) * SIGNS))
        moved = quarter @ pivot
        made.append({**cube, "origin": _round(np.array(cube["origin"]) + (moved - pivot) * MIRROR), "pivot": _round(moved * MIRROR),
                     "rotation": _round(np.array(_angles(matrix)) * SIGNS)})
    return made


def _round(values):
    return [round(float(v), 4) + 0.0 for v in values]


def _extent(cube):
    """From where to where a cube reaches, turned and not turned, because nobody knows which of them the game measures."""
    low, size = np.array(cube["origin"], float), np.array(cube["size"], float)
    pivot, matrix = np.array(cube.get("pivot", [0, 0, 0]), float), _turn(*(np.array(cube.get("rotation", [0, 0, 0]), float) * SIGNS))
    corners = [(low + size * [i & 1, i >> 1 & 1, i >> 2 & 1] - pivot) * MIRROR for i in range(8)]
    points = np.array([(matrix @ c) * MIRROR + pivot for c in corners])
    return np.minimum(points.min(0), low), np.maximum(points.max(0), low + size)


def inside(cubes, reach=14.95):
    """Bedrock only takes models of up to 30 pixels, so what is further out is moved in a little."""
    made = []
    for cube in cubes:
        low, high = _extent(cube)
        shift = np.maximum(-reach - low, 0) - np.maximum(high - reach, 0)
        shift[1] = 0
        if shift.any():
            cube = {**cube, "origin": _round(np.array(cube["origin"]) + shift), **({"pivot": _round(np.array(cube["pivot"]) + shift)} if "pivot" in cube else {})}
        made.append(cube)
    return made


def check_size(bones):
    extents = [_extent(cube) for bone in bones for cube in bone["cubes"]]
    size = np.max([e[1] for e in extents], 0) - np.min([e[0] for e in extents], 0)
    if (size > 30).any():
        raise ValueError(f"a block model can't be as large as {size}")


def cubes_of(model):
    return block_model(model)[0][0]["cubes"]


# pictures of bolts

class Bolts:
    """Draws jagged bolts like the class Arcs of the Java mod, but into a picture."""

    def __init__(self, across, down, seed):
        self.picture = Image.new("RGBA", (across * CELL, down * CELL))
        self.random = random.Random(seed)

    def cell(self, column, row, bolts):
        """Draws bolts into a cell. Each is (x0, y0, x1, y1, width, branches), with places from -1 to 1 and y going up."""
        zoom = 4
        whole = Image.new("RGBA", (CELL, CELL))
        lines = [line for bolt in bolts for line in self.lines(*bolt)]
        for factor, color in HULLS:
            mask = Image.new("L", (CELL * zoom, CELL * zoom))
            draw = ImageDraw.Draw(mask)
            for points, width in lines:
                self.draw(draw, [((x + 1) * CELL * zoom / 2, (1 - y) * CELL * zoom / 2) for x, y in points], width * factor * CELL * zoom / 2)
            mask = mask.resize((CELL, CELL), Image.Resampling.BOX).point(lambda v, a=color[3]: v * a // 255)
            hull = Image.new("RGBA", (CELL, CELL), (*color[:3], 0))
            hull.putalpha(mask)
            whole = Image.alpha_composite(whole, hull)
        self.picture.paste(whole, (column * CELL, row * CELL))

    @staticmethod
    def draw(draw, points, width):
        for i, (a, b) in enumerate(zip(points, points[1:])):
            thick = width if i < len(points) - 2 else width * .6
            draw.line([a, b], fill=255, width=max(1, round(thick)))
            draw.ellipse([b[0] - thick / 2, b[1] - thick / 2, b[0] + thick / 2, b[1] + thick / 2], fill=255)

    def lines(self, x0, y0, x1, y1, width, branches):
        """The lines of a bolt and of the smaller ones that leave it, each as (points, width)."""
        rng = self.random

        def noise():
            return rng.uniform(-1, 1)

        length = math.hypot(x1 - x0, y1 - y0)
        along, side = ((x1 - x0) / length, (y1 - y0) / length), (-(y1 - y0) / length, (x1 - x0) / length)
        bends = max(4, min(9, round(length / .16)))
        points = [(x0, y0)]
        for bend in range(1, bends + 1):
            progress = 1 if bend == bends else (bend + .35 * noise()) / bends
            sway = length * .17 * min(1, 4 * min(progress, 1 - progress)) * noise()
            points.append((x0 + along[0] * length * progress + side[0] * sway, y0 + along[1] * length * progress + side[1] * sway))
        yield points, width
        for _ in range(branches):
            x, y = points[rng.randint(1, bends - 1)]
            far, off = length * (.3 + .15 * noise()), length * .35 * noise()
            end = (x + along[0] * far + side[0] * off, y + along[1] * far + side[1] * off)
            middle = [(x + (end[0] - x) * t + side[0] * length * .06 * noise(), y + (end[1] - y) * t + side[1] * length * .06 * noise()) for t in (.33, .66)]
            yield [(x, y), *middle, end], width * .6


def draw_bolts():
    sheet = Bolts(8, SINGLE + SWEEPS + BURSTS, 7)
    rng = sheet.random
    for i in range(8 * SINGLE):
        sheet.cell(i % 8, i // 8, [(-.9, rng.uniform(-.25, .25), .9, rng.uniform(-.25, .25), .035, 1)])
    # Around the coil: what the eye sees of two bolts that swing around the middle while they crackle
    for row in range(SWEEPS):
        sweeps = [(start + rng.uniform(-.5, .5), rng.choice((-1, 1)), rng.uniform(.5, .8) / COIL_REACH, rng.uniform(-.2, .55) / COIL_REACH) for start in (0, math.pi)]
        for frame in range(8):
            ends = [(math.cos(angle + way * 1.4 * (frame / 7 - .5)) * reach, rise) for angle, way, reach, rise in sweeps]
            sheet.cell(frame, SINGLE + row, [(0, 0, *end, .022 / COIL_REACH, 2) for end in ends])
    for column in range(8):
        turn = rng.uniform(0, math.pi)
        sheet.cell(column, SINGLE + SWEEPS, [(0, 0, math.cos(a) * r, math.sin(a) * r, .045, 0)
                                             for a, r in ((turn + i * math.tau / 5 + rng.uniform(-.5, .5), rng.uniform(.6, .95)) for i in range(5))])
    return sheet.picture


def draw_floor():
    """The picture of the Java mod, whose edges fit together, twice in each direction. So any part of it can be shown without turning it.
    The first two frames come once more at the end, so that three in a row can start at any of the eight."""
    source = Image.open(JAVA / "textures/entity/electrified_floor.png").convert("RGBA")
    size, frames = source.width, source.height // source.width
    picture = Image.new("RGBA", (size * 2, size * 2 * (frames + 2)))
    for frame in range(frames + 2):
        part = source.crop((0, frame % frames * size, size, (frame % frames + 1) * size))
        for x in (0, 1):
            for y in (0, 1):
                picture.paste(part, (x * size, (frame * 2 + y) * size))
    return picture


# particles

def particle(pack, name, texture, components, material="particles_blend", curves=None):
    effect = {"description": {"identifier": full(name), "basic_render_parameters": {"material": material, "texture": texture}},
              "components": {f"minecraft:{key}": value for key, value in components.items()}}
    if curves:
        effect["curves"] = curves
    pack.resource(f"particles/{name}.json", {"format_version": "1.10.0", "particle_effect": effect})


def build_particles(pack):
    bolts = pack.image("particle/bolts", draw_bolts())
    wide, tall = 8 * CELL, (SINGLE + SWEEPS + BURSTS) * CELL
    once = {"emitter_lifetime_once": {"active_time": 0.05}}

    def cell(row, rows=1):
        return {"texture_width": wide, "texture_height": tall, "uv": [f"math.floor(variable.particle_random_3 * 7.99) * {CELL}", f"(math.floor(variable.particle_random_4 * {rows - .01}) + {row}) * {CELL}"], "uv_size": [CELL, CELL]}

    # Lightning that crawls over somebody: variable.width and variable.height are those of the body, variable.count is how many bolts there are at a time.
    particle(pack, "shock_arcs", bolts, {
        "emitter_rate_steady": {"spawn_rate": "variable.count * 10", "max_particles": 40},
        "emitter_lifetime_once": {"active_time": "variable.time"},
        "emitter_shape_custom": {"offset": ["math.cos(variable.particle_random_1 * 360) * (variable.width * 0.55 + 0.12)", "variable.height * variable.particle_random_2",
                                            "math.sin(variable.particle_random_1 * 360) * (variable.width * 0.55 + 0.12)"], "direction": [0, 0, 0]},
        "particle_lifetime_expression": {"max_lifetime": 0.1},
        "particle_initial_spin": {"rotation": "math.random(35, 145)"},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": ["variable.length * (0.7 + 0.6 * variable.particle_random_2)", "variable.length * (0.7 + 0.6 * variable.particle_random_2)"],
                                          "facing_camera_mode": "rotate_xyz", "uv": cell(0, SINGLE)},
    })
    # A single short bolt, on a charged weapon.
    particle(pack, "weapon_arc", bolts, {
        "emitter_rate_instant": {"num_particles": 1}, **once,
        "emitter_shape_point": {},
        "particle_lifetime_expression": {"max_lifetime": 0.12},
        "particle_initial_spin": {"rotation": "math.random(30, 110)"},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": ["0.14 + 0.08 * variable.particle_random_1", "0.14 + 0.08 * variable.particle_random_1"], "facing_camera_mode": "rotate_xyz", "uv": cell(0, SINGLE)},
    })
    # Bolts that swing around the ball of a charged tesla coil for 13 ticks, like in Java.
    particle(pack, "coil_arcs", bolts, {
        "emitter_rate_instant": {"num_particles": 1}, **once,
        "emitter_shape_point": {},
        "particle_lifetime_expression": {"max_lifetime": 0.65},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": [COIL_REACH, COIL_REACH], "facing_camera_mode": "rotate_xyz", "uv": {"texture_width": wide, "texture_height": tall, "flipbook": {
            "base_UV": [0, f"(math.floor(variable.particle_random_1 * {SWEEPS - .01}) + {SINGLE}) * {CELL}"], "size_UV": [CELL, CELL], "step_UV": [CELL, 0],
            "frames_per_second": 12, "max_frame": 8, "stretch_to_lifetime": True, "loop": False}}},
    })
    # The short ones that leave a lightning ball to all sides.
    particle(pack, "ball_arcs", bolts, {
        "emitter_local_space": {"position": True, "rotation": False},
        "emitter_rate_steady": {"spawn_rate": 12, "max_particles": 4},
        "emitter_lifetime_looping": {"active_time": 1},
        "emitter_shape_point": {"offset": [0, 0.125, 0]},
        "particle_lifetime_expression": {"max_lifetime": 0.1},
        "particle_initial_spin": {"rotation": "math.random(0, 360)"},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": [0.42, 0.42], "facing_camera_mode": "rotate_xyz", "uv": cell(SINGLE + SWEEPS)},
    })
    # Lightning on a metal floor: a part of the picture that is variable.w blocks wide and variable.d deep, in three frames, for one pulse of half a second.
    # A flipbook takes only plain numbers for the size of its part, so this turns the pages itself.
    floor = draw_floor()
    particle(pack, "electrified_floor", pack.image("particle/electrified_floor", floor), {
        "emitter_rate_instant": {"num_particles": 1}, **once,
        "emitter_shape_point": {},
        "particle_lifetime_expression": {"max_lifetime": 0.52},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": ["variable.w / 2", "variable.d / 2"], "facing_camera_mode": "emitter_transform_xz", "uv": {
            "texture_width": floor.width, "texture_height": floor.height, "uv_size": ["variable.w * 16", "variable.d * 16"],
            "uv": ["variable.u * 16", f"variable.v * 16 + (variable.frame + math.min(math.floor(variable.particle_age / variable.particle_lifetime * 3), 2)) * {floor.width}"]}},
        "particle_appearance_tinting": {"color": [1, 1, 1, "0.95 - 0.45 * variable.particle_age / variable.particle_lifetime"]},
    })
    # The electric sparks of the game, but many at once: variable.count of them within variable.spread blocks.
    particle(pack, "sparks", "textures/particle/particles", {
        "emitter_rate_instant": {"num_particles": "variable.count"}, **once,
        "emitter_shape_custom": {"offset": ["(variable.particle_random_1 - 0.5) * 2 * variable.spread", "(variable.particle_random_2 - 0.5) * 2 * variable.rise", "(variable.particle_random_3 - 0.5) * 2 * variable.spread"],
                                 "direction": ["variable.particle_random_2 - 0.5", "variable.particle_random_3 - 0.5", "variable.particle_random_1 - 0.5"]},
        "particle_lifetime_expression": {"max_lifetime": "(variable.particle_random_1 * 2 + 3) / 20"},
        "particle_initial_speed": "1 + variable.particle_random_4",
        "particle_motion_dynamic": {"linear_drag_coefficient": 0.96},
        "particle_appearance_billboard": {"size": ["0.1 + 0.05 * variable.particle_random_4", "0.1 + 0.05 * variable.particle_random_4"], "facing_camera_mode": "lookat_xyz",
                                          "uv": {"texture_width": 128, "texture_height": 128, "uv": [16, 48], "uv_size": [8, 8]}},
        "particle_appearance_tinting": {"color": [1, 0.9, 1, 1]},
    }, material="particles_alpha")
