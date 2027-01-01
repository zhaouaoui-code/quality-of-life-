"""Apples of purest iron, and the silver drumsticks that they give."""
import io

from PIL import Image, ImageChops

from .lib import JAVA, full

INGOT = full("purest_iron_ingot")
# As in Java: how many points of silver hunger there are, two for each drumstick, and the effects with their seconds and levels (0 is I)
GIFTS = {
    "purest_iron_apple": (4, [("strength", 120, 0), ("speed", 120, 0)]),
    "enchanted_purest_iron_apple": (16, [("strength", 120, 1), ("speed", 120, 1), ("haste", 300, 0), ("jump_boost", 300, 0)]),
}
# The signs of a font have pages of 16 by 16. The game draws its own in the same size
PAGE, CELL = "F6", 16


def build(pack):
    for name, (silver, effects) in GIFTS.items():
        # Everything but the gifts is what golden apples have
        pack.item(name, {
            "food": {"nutrition": 4, "saturation_modifier": 1.2, "can_always_eat": True},
            "use_modifiers": {"use_duration": 1.6, "movement_modifier": 0.35}, "use_animation": "eat",
            "tags": {"tags": ["minecraft:is_food"]},
            full("purest_iron_apple"): {"silver": silver, "effects": [{"effect": effect, "seconds": seconds, "level": level} for effect, seconds, level in effects]},
            **({"glint": True, "rarity": "rare"} if name.startswith("enchanted") else {}),
        }, category="nature", group="minecraft:itemGroup.name.crop")
    pack.shaped("purest_iron_apple", ["III", "IAI", "III"], {"I": INGOT, "A": "apple"}, "purest_iron_apple", unlock=[{"item": INGOT}])
    pack.shapeless("mojang_banner_pattern", ["paper", full("enchanted_purest_iron_apple")], "minecraft:mojang_banner_pattern")
    signs(pack)


def signs(pack):
    """A page of the font with a whole silver drumstick and half of one, for scripts/apples/silver.js."""
    page = Image.new("RGBA", (16 * CELL, 16 * CELL))
    for place, name in enumerate(("full", "half")):
        page.paste(outlined(Image.open(JAVA / f"textures/gui/sprites/hud/silver_hunger_{name}.png").convert("RGBA")), (place * CELL, 3))
    file = io.BytesIO()
    page.save(file, "PNG")
    pack.resource(f"font/glyph_{PAGE}.png", file.getvalue())


def outlined(picture):
    """With a dark edge, like the drumsticks of the game."""
    shape = picture.getchannel("A")
    edge = Image.new("L", picture.size)
    for x, y in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        moved = Image.new("L", picture.size)
        moved.paste(shape, (x, y))
        edge = ImageChops.lighter(edge, moved)
    made = Image.new("RGBA", picture.size)
    made.paste((0, 0, 0, 255), (0, 0), edge)
    return Image.alpha_composite(made, picture)
