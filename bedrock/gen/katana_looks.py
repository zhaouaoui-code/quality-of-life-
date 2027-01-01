"""How a katana looks in both hands, and what one sees of a swing and of a cut."""
import math

import numpy as np
from PIL import Image

from . import katana_moves
from .dynamite_held import HOOK, LEFT_ITEM_BONE, bone, moves
from .hammer_poses import LOOK
from .lib import JAVA, full
from .lightning_looks import particle

# The model "handheld" of the normal game, which every sword has
DISPLAY = {
    "first_person": {"rotation": (0, -90, 25), "translation": (1.13, 3.2, 1.13), "scale": [.68] * 3},
    "third_person": {"rotation": (0, -90, 55), "translation": (0, 4, .5), "scale": [.85] * 3},
}
LEFT_DISPLAY = {way: {**display, "rotation": [-a for a in display["rotation"]]} for way, display in DISPLAY.items()}
# Where the game holds something in the other hand in front of the own eyes, and the bone there
LEFT_IN_VIEW = (LOOK, LOOK @ (16 * np.array([-0.56, -0.52, -0.72])) + HOOK)
LEFT_ITEM_IN_VIEW = bone(LEFT_ITEM_BONE, (0, 0, -1))
# The crescent of a swing: how many pixels a block has, how far the picture goes to each side and behind the fighter, where the edge of the crescent is and how thick it is, all in blocks.
# How far it opens to each side, how much of it can be seen behind the blade, in degrees, and for each tick where the blade is and where the crescent has already gone again. Ahead is 0, and the right is 90
PIXELS, REACHES, BEHIND, CRESCENT, THICK = 16, 2.125, 0.5, 2.05, 0.95
OPEN, TRAIL, SWEEPS = 105, 150, ((75, 180), (38, 180), (-38, 180), (-100, 80), (-100, 10), (-100, -50))
# The line of a cut: its picture in pixels, the degrees from one way to the next one, and how many there are to each side of straight down, as in scripts/katana/slash.js
LINE, EACH, MOST = 40, 7, 9
# From which part of its way to which one it can be seen in each tick, how thick it is, in pixels to each side, and how thin at most
DRAWN, THINNEST = ((0, 0.6, 1.6), (0, 1, 2), (0.05, 1, 1.7), (0.35, 1, 1.3), (0.65, 1, 0.9)), 0.55


def build(pack):
    pack.geometry("entity/katana", "quality_of_life.katana", [
        {"name": "katana", "pivot": [float(v) for v in HOOK], "binding": "q.item_slot_to_bone_name(c.item_slot)", "cubes": cubes_of_icon("katana")},
    ], (16, 16), visible=(3, 3, (0, 1, 0)))
    pack.resource("animations/katana.animation.json", {"format_version": "1.10.0", "animations": {
        **{f"animation.quality_of_life.katana.{way}_{hand}": {"loop": True, "bones": {"katana": moves(display[way], way == "first_person", hand == "left")}}
           for hand, display in (("right", DISPLAY), ("left", LEFT_DISPLAY)) for way in display},
        **katana_moves.build(),
    }})
    swing(pack)
    cut(pack)


def held(pack, item):
    """The game doesn't draw a sword in the other hand like the one in the first, so this is for both. All katanas have the same shape."""
    shown = {f"{way}_{hand}": f"{'' if way == 'first_person' else '!'}c.is_first_person && c.item_slot {'==' if hand == 'left' else '!='} 'off_hand'" for way in DISPLAY for hand in ("right", "left")}
    pack.resource(f"attachables/{item}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
        "identifier": full(item),
        "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
        "textures": {"default": pack.texture(f"item/{item}"), "enchanted": "textures/misc/enchanted_item_glint"},
        "geometry": {"default": "geometry.quality_of_life.katana"},
        "animations": {name: f"animation.quality_of_life.katana.{name}" for name in shown},
        "scripts": {"animate": [{name: when} for name, when in shown.items()]},
        "render_controllers": ["controller.render.item_default"],
    }}})


def cubes_of_icon(name):
    """What the game makes of an icon in the hand: a pixel thick, with its middle at HOOK. Each cube is a run of pixels in a row."""
    icon = Image.open(JAVA / f"textures/item/{name}.png").convert("RGBA")
    size, made = icon.width, []
    for y in range(size):
        row = [icon.getpixel((x, y))[3] > 0 for x in range(size)] + [False]
        start = None
        for x, solid in enumerate(row):
            if solid and start is None:
                start = x
            elif not solid and start is not None:
                wide = x - start
                made.append({
                    "origin": [size / 2 - x + HOOK[0], HOOK[1] + size / 2 - y - 1, HOOK[2] - .5], "size": [wide, 1, 1],
                    "uv": {"south": {"uv": [start, y], "uv_size": [wide, 1]}, "north": {"uv": [x, y], "uv_size": [-wide, 1]},
                           "up": {"uv": [start, y], "uv_size": [wide, 1]}, "down": {"uv": [start, y], "uv_size": [wide, 1]},
                           "west": {"uv": [start, y], "uv_size": [1, 1]}, "east": {"uv": [x - 1, y], "uv_size": [1, 1]}},
                })
                start = None
    return made


def swing(pack):
    """The crescent of a swing. It lies in the world, nearly level. In the pictures ahead is up, and the fighter is a little above the lower edge."""
    wide, tall = int(2 * REACHES * PIXELS), 3 * PIXELS
    sheet = Image.new("RGBA", (wide * 2, tall * len(SWEEPS)))
    for i, (blade, gone) in enumerate(SWEEPS):
        frame = Image.new("RGBA", (wide, tall))
        for x in range(wide):
            for y in range(tall):
                right, ahead = (x + 0.5 - wide / 2) / PIXELS, (tall - y - 0.5) / PIXELS - BEHIND
                far, angle = math.hypot(right, ahead), math.degrees(math.atan2(right, ahead))
                part = (angle - blade) / (min(gone, blade + TRAIL) - blade)
                if not 0 <= part < 1 or angle > OPEN or far > CRESCENT:
                    continue
                # Pointed in front, and what the blade leaves behind gets thinner and thinner
                thick = THICK * min((angle - blade) / 14, 1) * (1 - part) ** 0.6
                inside = (CRESCENT - far) / max(thick, 0.01)
                if inside < 1:
                    frame.putpixel((x, y), shade(inside * 0.75 + part * 0.35))
        # The game turns the picture so that up is where it rises. If that is behind the fighter, it has to be the other way round
        sheet.paste(frame, (0, i * tall))
        sheet.paste(frame.rotate(180), (wide, i * tall))
    shown(pack, "katana_swing", pack.image("particle/katana_swing", sheet), sheet, len(SWEEPS), {
        "size": [REACHES, 1.5], "facing_camera_mode": "direction_z", "direction": {"mode": "custom", "custom_direction": [f"variable.face.{way}" for way in "xyz"]}}, "variable.downwards", wide, tall)


def cut(pack):
    """The thin line of a cut, for every way that it can go. scripts/katana/slash.js works out how it looks from where somebody stands."""
    ways = 2 * MOST + 1
    sheet = Image.new("RGBA", (LINE * ways, LINE * len(DRAWN)))
    for way in range(ways):
        # Straight down would look like a pole
        angle = math.radians((way - MOST) * EACH or 3)
        for i, (start, end, thick) in enumerate(DRAWN):
            for x in range(LINE):
                for y in range(LINE):
                    # The middle of the line is in the middle of a pixel, so that it is an odd number of them wide and has real points
                    right, down = x - LINE / 2, y + 0.5 - LINE / 2
                    along, aside = (right * math.sin(angle) + down * math.cos(angle)) / (LINE / 2 - 0.5), abs(right * math.cos(angle) - down * math.sin(angle))
                    part = (along + 1) / 2
                    # Pointed at both ends, and thickest a little after the middle
                    if start <= part <= end and aside < (wide := max(thick * min((part - start) / 0.6, (end - part) / 0.35, 1), THINNEST)):
                        sheet.putpixel((way * LINE + x, i * LINE + y), shade(aside / max(wide, 1) * 0.6 + (1 - part) * 0.25))
    picture = pack.image("particle/katana_cut", sheet)
    # Whoever dashes with two katanas rushes past them. So they come along a little, or that player wouldn't see them
    along = {"emitter_shape_point": {"direction": [f"variable.way.{way}" for way in "xyz"]}, "particle_initial_speed": "variable.speed"}
    for name, frames, moves in (("katana_cut", len(DRAWN), {}), ("katana_dash_cut", len(DRAWN) - 1, along)):
        shown(pack, name, picture, sheet, frames, {"size": ["variable.size", "variable.size"], "facing_camera_mode": "rotate_xyz"}, "variable.lean", LINE, LINE, "variable.light", moves)


def shade(part):
    """White at the edge that cuts, and then more and more like cold steel."""
    return ((255, 255, 255, 245), (236, 242, 250, 225), (206, 217, 234, 190), (176, 190, 212, 140))[min(int(part * 4), 3)]


def shown(pack, name, picture, sheet, frames, billboard, column, wide, tall, light="1", moves=None):
    particle(pack, name, picture, {
        "emitter_rate_instant": {"num_particles": 1}, "emitter_lifetime_once": {"active_time": 0.05},
        "emitter_shape_point": {},
        "particle_lifetime_expression": {"max_lifetime": frames / 20},
        "particle_initial_speed": 0,
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {**billboard, "uv": {
            "texture_width": sheet.width, "texture_height": sheet.height, "uv": [f"{column} * {wide}", f"math.min(math.floor(variable.particle_age * 20), {frames - 1}) * {tall}"], "uv_size": [wide, tall]}},
        "particle_appearance_tinting": {"color": [1, 1, 1, light]},
        **(moves or {}),
    })
