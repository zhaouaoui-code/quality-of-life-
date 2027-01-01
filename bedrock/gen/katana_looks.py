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
# What one sees of a swing and of the cuts are the pictures of the Java mod: how many there are of each, and for how many ticks they can be seen
SWING, SWING_TICKS, CUTS, CUT_TICKS = 6, 7, {"katana_cut": 5, "katana_last_cut": 6}, 6
# How far the crescent of a swing goes, in blocks
WIDE = 2.7
# The cuts are turned: how large their pictures are, how much room they need then, in how many pixels each of theirs is split, and from how many places each of these gets its colour. Otherwise the edges would be rough
JAVA_SIZE, ROOM, FINE, PLACES = 32, 34, 3, 3
# The degrees from one way to the next one, and how many ways there are to each side of straight down, as in scripts/katana/slash.js
EACH, MOST = 7, 9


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
    cuts(pack)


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


def drawn(name, number):
    return Image.open(JAVA / f"textures/particle/{name}_{number}.png").convert("RGBA")


def swing(pack):
    """The crescent of a swing. It lies in the world, nearly level. In the pictures ahead is up, and the fighter is in the middle."""
    pictures = [drawn("katana_swing", i) for i in range(SWING)]
    size = pictures[0].width
    sheet = Image.new("RGBA", (size * 2, size * SWING))
    for i, picture in enumerate(pictures):
        # The game turns the picture so that up is where it rises. If that is behind the fighter, it has to be the other way round
        sheet.paste(picture, (0, i * size))
        sheet.paste(picture.rotate(180), (size, i * size))
    shown(pack, "katana_swing", pack.image("particle/katana_swing", sheet), sheet, size, SWING, SWING_TICKS, "variable.downwards", {
        "size": [WIDE, WIDE], "facing_camera_mode": "direction_z", "direction": {"mode": "custom", "custom_direction": [f"variable.face.{way}" for way in "xyz"]}})


def cuts(pack):
    """The pictures of the cuts, for every way that one can go. scripts/katana/slash.js works out how it looks from where somebody stands."""
    size, billboard = ROOM * FINE, {"size": [f"variable.size * {ROOM / JAVA_SIZE}"] * 2, "facing_camera_mode": "rotate_xyz"}
    for name, number in CUTS.items():
        sheet = Image.new("RGBA", (size * (2 * MOST + 1), size * number))
        for i in range(number):
            for way in range(2 * MOST + 1):
                sheet.paste(turned(drawn(name, i), (way - MOST) * EACH), (way * size, i * size))
        picture = pack.image(f"particle/{name}", sheet)
        shown(pack, name, picture, sheet, size, number, CUT_TICKS, "variable.lean", billboard)
        if name == "katana_cut":
            # Whoever dashes with two katanas rushes past them. So for that player they come along, as far in each tick as the player gets
            gone = " + ".join(f"variable.step_{i} * math.clamp(variable.particle_age * 20 - {i}, 0, 1)" for i in range(4))
            shown(pack, "katana_dash_cut", picture, sheet, size, 4, 4, "variable.lean", billboard, {
                "particle_motion_parametric": {"relative_position": [f"variable.way.{way} * ({gone})" for way in "xyz"]}})


def turned(picture, angle):
    """A picture whose line goes straight down, turned so that it goes that many degrees to the right of it."""
    size, angle = ROOM * FINE, math.radians(angle)
    right, down = np.meshgrid(*[(np.arange(size * PLACES) + 0.5) / (FINE * PLACES) - ROOM / 2] * 2)
    x, y = (np.floor(part + JAVA_SIZE / 2).astype(int) for part in (right * math.cos(angle) - down * math.sin(angle), right * math.sin(angle) + down * math.cos(angle)))
    inside = (x >= 0) & (x < JAVA_SIZE) & (y >= 0) & (y < JAVA_SIZE)
    colors = np.where(inside[..., None], np.array(picture, float)[y.clip(0, JAVA_SIZE - 1), x.clip(0, JAVA_SIZE - 1)], 0)
    # What can't be seen gives no colour
    colors[..., :3] *= colors[..., 3:] / 255
    colors = colors.reshape(size, PLACES, size, PLACES, 4).mean((1, 3))
    colors[..., :3] *= 255 / np.maximum(colors[..., 3:], 1)
    return Image.fromarray(colors.round().clip(0, 255).astype(np.uint8))


def shown(pack, name, picture, sheet, size, number, ticks, column, billboard, moves={"particle_initial_speed": 0, "particle_motion_dynamic": {}}):
    """One of the columns of a sheet, from its first picture to the one with that number. If there are more ticks than pictures, the first one stays longer, as in Java."""
    particle(pack, name, picture, {
        "emitter_rate_instant": {"num_particles": 1}, "emitter_lifetime_once": {"active_time": 0.05},
        "emitter_shape_point": {},
        "particle_lifetime_expression": {"max_lifetime": ticks / 20},
        **moves,
        "particle_appearance_billboard": {**billboard, "uv": {
            "texture_width": sheet.width, "texture_height": sheet.height,
            "uv": [f"{column} * {size}", f"math.floor(math.min(math.floor(variable.particle_age * 20), {ticks - 1}) * {number - 1} / {ticks - 1}) * {size}"], "uv_size": [size, size]}},
        "particle_appearance_tinting": {"color": [1, 1, 1, 1]},
    })
