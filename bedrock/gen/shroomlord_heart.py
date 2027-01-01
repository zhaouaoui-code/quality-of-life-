"""The spore heart: a stem with mushrooms on its sides that glow and beat."""
import json

from PIL import Image

from .lib import JAVA, NS, full

# Far away the game leaves out blocks with holes in their pictures, unless they are drawn without the holes there. Below the clear spots of these pictures is the color of the stem.
RENDER = "alpha_test_to_opaque"


def merged(pack, name):
    """Java draws the glowing pixels as a layer of their own. Blocks of Bedrock have no such light, so both layers become one picture, as an animated texture."""
    folder = JAVA / "textures/block"
    picture = Image.open(folder / f"{name}.png").convert("RGBA")
    picture.alpha_composite(Image.open(folder / f"{name}_glow.png").convert("RGBA"))
    path = pack.image(f"block/{name}", picture)
    animation = json.loads((folder / f"{name}.png.mcmeta").read_text())["animation"]
    pack.terrain[full(name)] = {"textures": path}
    pack.flipbooks.append({"flipbook_texture": path, "atlas_tile": full(name), "ticks_per_frame": animation["frametime"]})
    return full(name)


def build(pack):
    sides = ("north", "south", "east", "west")

    def cube(names, grow=0):
        faces = {side: {"uv": [0, 0], "uv_size": [16, 16], "material_instance": name} for name, where in names.items() for side in where}
        return {"origin": [-8, 0, -8], "size": [16, 16, 16], **({"inflate": grow} if grow else {}), "uv": faces}

    # The mushrooms lie a little above the stem, two sides in the same place would flicker.
    pack.geometry("blocks/spore_heart", f"{NS}.spore_heart", [{"name": "block", "pivot": [0, 0, 0], "cubes": [
        cube({"stem": (*sides, "up", "down")}), cube({"side": sides, "top": ("up",), "bottom": ("down",)}, .08)]}], (16, 16))
    pack.block("spore_heart", {
        "geometry": f"geometry.{NS}.spore_heart",
        "material_instances": {
            "*": {"texture": pack.block_texture("spore_heart_particle"), "render_method": RENDER},
            # The stem is the picture of the normal game
            "stem": {"texture": "mushroom_stem_north", "render_method": RENDER},
            # No shadows on these, because most of them glows
            "side": {"texture": merged(pack, "spore_heart_side"), "render_method": RENDER, "face_dimming": False, "ambient_occlusion": 0.0},
            "top": {"texture": merged(pack, "spore_heart_top"), "render_method": RENDER, "face_dimming": False, "ambient_occlusion": 0.0},
            "bottom": {"texture": pack.block_texture("spore_heart_bottom"), "render_method": RENDER},
        },
        "destructible_by_mining": {"base_time_to_destroy": 3},
        "destructible_by_explosion": {"explosion_resistance": 6},
        "light_emission": 9,
        "light_dampening": 15,
        "map_color": "#C8BEB4",
        # Scripts let spores come out of it, and awaken the Shroomlord
        "quality_of_life:spore_heart": {},
        "tick": {"interval_range": [12, 22], "looping": True},
        "tags": ["minecraft:is_axe_item_destructible", "minecraft:is_hoe_item_destructible"],
    }, category="nature", sound="shroomlight")
    for problem in ("incomplete", "no_room", "peaceful"):
        pack.name(f"block.{NS}.spore_heart.{problem}", pack.java_names[f"block.{NS}.spore_heart.{problem}"])
