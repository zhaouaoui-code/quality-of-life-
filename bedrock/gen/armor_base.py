"""The pictures of the normal game that the alloyed armor and ingots are drawn on.

Java lays a picture over the one of the game, but an item or armor of Bedrock has exactly one picture. So the pictures of the game are needed when
the add-on is built, and a computer that builds it may not have them. They are all in armor_base.png, which this makes from a folder of Mojang's bedrock-samples:

    python3 bedrock/gen/armor_base.py /path/to/bedrock-samples
"""
import sys
from pathlib import Path

from PIL import Image

SHEET = Path(__file__).with_suffix(".png")
PIECES = ("helmet", "chestplate", "leggings", "boots")
WIDTH = 256
LAYERS = [f"{material}_{layer}" for material in ("copper", "iron", "gold", "diamond", "netherite") for layer in (1, 2)] + ["turtle_1"]
ICONS = [f"{material}_{piece}" for material in ("copper", "iron", "gold", "diamond", "netherite") for piece in PIECES] + [
    "turtle_helmet", "copper_ingot", "iron_ingot", "gold_ingot", "diamond", "netherite_ingot", "emerald"]


def places():
    """Where each picture is: first those of worn armor, 64 by 32, and then the icons, 16 by 16."""
    found = {}
    for i, name in enumerate(LAYERS):
        found["models/armor/" + name] = (i * 64 % WIDTH, i * 64 // WIDTH * 32, 64, 32)
    below = (len(LAYERS) * 64 + WIDTH - 1) // WIDTH * 32
    for i, name in enumerate(ICONS):
        found["items/" + name] = (i * 16 % WIDTH, below + i * 16 // WIDTH * 16, 16, 16)
    return found


def base(name):
    """A picture of the normal game, such as items/iron_boots."""
    x, y, width, height = places()[name]
    return Image.open(SHEET).convert("RGBA").crop((x, y, x + width, y + height))


if __name__ == "__main__":
    spots = places()
    sheet = Image.new("RGBA", (WIDTH, max(y + height for _, y, _, height in spots.values())))
    for name, (x, y, width, height) in spots.items():
        picture = Image.open(Path(sys.argv[1]) / "resource_pack/textures" / f"{name}.png").convert("RGBA")
        assert picture.size == (width, height), name
        sheet.paste(picture, (x, y))
    sheet.save(SHEET, optimize=True)
    print(SHEET, sheet.size)
