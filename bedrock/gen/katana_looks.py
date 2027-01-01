"""How a katana looks in both hands, and how the other arm swings when two of them hit twice."""
import math

import numpy as np
from PIL import Image

from .dynamite_held import HOOK, LEFT_ITEM_BONE, bone, join, moves
from .hammer_poses import LOOK, as_bone, either, inside, java, only_outside, ticks
from .lib import JAVA, full

# The model "handheld" of the normal game, which every sword has
DISPLAY = {
    "first_person": {"rotation": (0, -90, 25), "translation": (1.13, 3.2, 1.13), "scale": [.68] * 3},
    "third_person": {"rotation": (0, -90, 55), "translation": (0, 4, .5), "scale": [.85] * 3},
}
LEFT_DISPLAY = {way: {**display, "rotation": [-a for a in display["rotation"]]} for way, display in DISPLAY.items()}
# The second swing takes so many ticks, one more than the first one
SWING = 7
LEFT_IN_VIEW = (LOOK, LOOK @ (16 * np.array([-0.56, -0.52, -0.72])) + HOOK)
LEFT_ITEM_IN_VIEW = bone(LEFT_ITEM_BONE, (0, 0, -1))


def build(pack):
    held(pack)
    pack.resource("animations/katana.animation.json", {"format_version": "1.10.0", "animations": {
        **{f"animation.quality_of_life.katana.{way}_{hand}": {"loop": True, "bones": {"katana": moves(display[way], way == "first_person", hand == "left")}}
           for hand, display in (("right", DISPLAY), ("left", LEFT_DISPLAY)) for way in display},
        "animation.quality_of_life.second_swing": second_swing(),
    }})


def held(pack):
    """The game doesn't draw a sword in the other hand like the one in the first, so this is for both."""
    pack.geometry("entity/katana", "quality_of_life.katana", [
        {"name": "katana", "pivot": [float(v) for v in HOOK], "binding": "q.item_slot_to_bone_name(c.item_slot)", "cubes": cubes_of_icon("katana")},
    ], (16, 16), visible=(3, 3, (0, 1, 0)))
    shown = {f"{way}_{hand}": f"{'' if way == 'first_person' else '!'}c.is_first_person && c.item_slot {'==' if hand == 'left' else '!='} 'off_hand'" for way in DISPLAY for hand in ("right", "left")}
    pack.resource("attachables/katana.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
        "identifier": full("katana"),
        "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
        "textures": {"default": pack.texture("item/katana"), "enchanted": "textures/misc/enchanted_item_glint"},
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


def second_swing():
    """The same as a blow with the right hand, mirrored. Others see the whole arm, and the player only the katana, which moves as in Java."""
    frames = {}
    for tick in ticks(SWING):
        t = tick / SWING
        bow, root = math.sin(t * math.pi), math.sin(math.sqrt(t) * math.pi)
        rest = (1 - t) ** 4
        blow = math.sin((1 - rest) * math.pi)
        seen = java((.4 * root, .2 * math.sin(math.sqrt(t) * 2 * math.pi), -.2 * bow), ("y", -45 + 20 * math.sin(t * t * math.pi)), ("z", 20 * root), ("x", -80 * root), ("y", 45))
        place, angles = as_bone(join(inside(LEFT_IN_VIEW, seen), LEFT_ITEM_IN_VIEW), LEFT_ITEM_BONE, frames[tick - .5]["angles"] if frames else None)
        frames[tick] = {
            "angles": angles,
            ("leftitem", "position"): [either(v, 0) for v in place - (0, 0, -1)],
            ("leftitem", "rotation"): [either(v, 0) for v in angles],
            ("leftarm", "rotation"): [only_outside(v) for v in (-(blow * 1.2 + bow) * 30, -30 * blow, 0)],
            ("body", "rotation"): [0, only_outside(-10 * math.sin(math.sqrt(t) * 2 * math.pi)), 0],
        }
    bones = {}
    for name, channel in (key for key in frames[0] if key != "angles"):
        bones.setdefault(name, {})[channel] = {f"{tick / 20:.3f}": frame[name, channel] for tick, frame in frames.items()}
    return {"animation_length": SWING / 20, "bones": bones}
