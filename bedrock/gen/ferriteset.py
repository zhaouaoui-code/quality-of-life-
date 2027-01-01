"""What players build with ferrite: polished, bricks and tiles, all with stairs, slabs and walls. Everything is as strong as ferrite itself."""
from PIL import Image

from . import parts
from .coffeewood_models import SIDES, bone, box, display
from .lib import JAVA, full
from .parts import KEEPS_RAIN_OUT, LETS_OPEN, WATER, area, state

PICKAXE = "minecraft:is_pickaxe_item_destructible"
# The names of the shapes, and the block that each of them is made of
SHAPES = {"ferrite": "ferrite", "polished_ferrite": "polished_ferrite", "ferrite_brick": "ferrite_bricks", "ferrite_tile": "ferrite_tiles"}


def build(pack):
    cubes(pack)
    for name, source in SHAPES.items():
        look = {"*": {"texture": pack.block_texture(source)}}
        stairs, rest = parts.stairs(pack, look, tiles(pack) if name == "ferrite_tile" else None)
        stone(pack, f"{name}_stairs", "stairs", stairs, tags=[parts.CORNERS], **rest)
        slab, rest = parts.slab(pack, f"{name}_slab", look)
        stone(pack, f"{name}_slab", "slab", slab, **rest)
        wall(pack, f"{name}_wall", look)
    signals(pack)
    recipes(pack)


def tiles(pack):
    """What is on top of stairs of tiles. The tiles hang down to the lower side, whichever way the roof looks, and on corners lies another one. The pictures look east."""
    def turned(picture, angle):
        name = f"ferrite_tile_stairs{picture}_top"
        with Image.open(JAVA / f"textures/block/{name}.png") as image:
            target = f"{name}_{angle}"
            pack.terrain[full(target)] = {"textures": pack.image(f"block/{target}", image.convert("RGBA").rotate(angle))}
        return full(target)
    return {"none": turned("", 90), **{f"{kind}_{side}": turned(f"_{kind}", angle) for kind in ("inner", "outer") for side, angle in (("left", 180), ("right", 90))}}


def stone(pack, name, group, components, tags=(), hardness=1.5, resistance=30, category="construction", **more):
    """The game counts resistance in fifths."""
    pack.block(name, {
        "destructible_by_mining": {"base_time_to_destroy": hardness},
        "destructible_by_explosion": {"explosion_resistance": resistance},
        "map_color": "#3b3f48",
        "instrument_sound": {"up": "note.bd"},
        "tags": [PICKAXE, "stone", *tags],
        **components,
    }, category=category, group=f"minecraft:itemGroup.name.{group}", sound="tuff", **more)


def cubes(pack):
    def cube(name, rest=None, **pictures):
        stone(pack, name, "stoneBrick", {
            "geometry": "minecraft:geometry.full_block",
            "material_instances": {side if side != "side" else "*": {"texture": pack.block_texture(picture)} for side, picture in {"side": name, **pictures}.items()},
            "redstone_conductivity": {"redstone_conductor": True},
            "light_dampening": 15,
        }, **(rest or {}))

    for name in ("polished_ferrite", "ferrite_bricks", "cracked_ferrite_bricks", "ferrite_tiles", "chiseled_ferrite", "ironbound_ferrite"):
        cube(name)
    cube("ferrite_pillar", parts.lying(), up="ferrite_pillar_top", down="ferrite_pillar_top")


# As high as the lower sides of the walls of the game, which are not as high in the Java Edition
LOW = 13


def wall(pack, name, look):
    """A post in the middle, and a low or a high part to each side where it holds on to something. scripts/ferriteset/wall.js finds out to what."""
    sides = {"north": ([5, 0, 0], [11, 0, 8]), "south": ([5, 0, 8], [11, 0, 16]), "west": ([0, 0, 5], [8, 0, 11]), "east": ([8, 0, 5], [16, 0, 11])}
    opposite = dict(zip(SIDES, ("south", "north", "east", "west")))
    shape = [bone("post", box([4, 0, 4], [12, 16, 12])), *(
        bone(f"{side}_{kind}", box(a, [b[0], high, b[2]], without=opposite[side])) for side, (a, b) in sides.items() for kind, high in (("low", LOW), ("tall", 16)))]
    permutations = []
    for number in range(16):
        on = [side for i, side in enumerate(sides) if number >> i & 1]
        is_on = " && ".join(f"{state(side)} {'!=' if side in on else '=='} 'none'" for side in sides)

        def boxes(width, height):
            """Like the walls of the game: one box around everything, and nobody jumps over it."""
            low, high = 8 - width, 8 + width
            a, b = [0 if "west" in on else low, 0, 0 if "north" in on else low], [16 if "east" in on else high, 24, 16 if "south" in on else high]
            return {"collision_box": [{"min": a, "max": b}], "selection_box": area(a, [b[0], height, b[2]])}
        permutations.append((is_on, {
            **boxes(4, 16),
            # Nothing but what it holds on to holds on to it. Fences of the game would do that
            "connection_rule": {"accepts_connections_from": "all", "enabled_directions": on} if on else parts.ALONE,
        }))
        if on in (["north", "south"], ["west", "east"]):
            permutations += [(f"{is_on} && !{state('post')}", boxes(3, 16)), (f"{is_on} && !{state('post')} && {state(on[0])} == 'low' && {state(on[1])} == 'low'", boxes(3, LOW))]
    stone(pack, name, "walls", {
        "geometry": {"identifier": parts.model(pack, "wall", shape), "bone_visibility": {
            "post": state("post"), **{f"{side}_{kind}": f"{state(side)} == '{kind}'" for side in sides for kind in ("low", "tall")}}},
        "item_visual": {"geometry": parts.model(pack, "wall_item", [bone("wall", box([4, 0, 4], [12, 16, 12]), box([5, 0, 0], [11, LOW, 4], without="south"), box([5, 0, 12], [11, LOW, 16], without="north"))],
                                                item_display_transforms=display(135)), "material_instances": look},
        "material_instances": look,
        "light_dampening": 0,
        "support": {"shape": "fence"},
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "chest_obstruction": LETS_OPEN,
        "liquid_detection": WATER,
        "neighbor_change": {},
        full("wall"): {},
    }, states={"post": [True, False], **{side: ["none", "low", "tall"] for side in sides}}, permutations=permutations)


def signals(pack):
    look = {"*": {"texture": full("polished_ferrite")}}
    plate, rest = parts.plate(pack, look, "stone_pressure_plate")
    stone(pack, "polished_ferrite_pressure_plate", "pressurePlate", plate, hardness=0.5, resistance=2.5, category="items", **rest)
    button, rest = parts.button(pack, look, "stone_button")
    stone(pack, "polished_ferrite_button", "buttons", button, hardness=0.5, resistance=2.5, category="items", **rest)


def cut(pack, source, result, count=1):
    """On a stonecutter."""
    name = f"{result}_from_{source}_stonecutting"
    pack.behavior(f"recipes/{name}.json", {"format_version": "1.20.10", "minecraft:recipe_shapeless": {
        "description": {"identifier": full(name)},
        "tags": ["stonecutter"],
        "ingredients": [{"item": full(source)}],
        "unlock": [{"item": full(source)}],
        "result": {"item": full(result), "count": count},
    }})


def recipes(pack):
    polished, bricks = full("polished_ferrite"), full("ferrite_bricks")
    for source, result in ((full("ferrite"), "polished_ferrite"), (polished, "ferrite_bricks"), (bricks, "ferrite_tiles")):
        pack.shaped(result, ["##", "##"], {"#": source}, result, 4)
    pack.shaped("chiseled_ferrite", ["#", "#"], {"#": full("ferrite_brick_slab")}, "chiseled_ferrite")
    pack.shaped("ferrite_pillar", ["#", "#"], {"#": polished}, "ferrite_pillar", 2)
    pack.shaped("ironbound_ferrite", ["o#o", "###", "o#o"], {"#": polished, "o": full("purest_iron_nugget")}, "ironbound_ferrite", 5)
    pack.shaped("polished_ferrite_button", ["#"], {"#": polished}, "polished_ferrite_button")
    pack.shaped("polished_ferrite_pressure_plate", ["##"], {"#": polished}, "polished_ferrite_pressure_plate")
    pack.behavior("recipes/cracked_ferrite_bricks.json", {"format_version": "1.20.10", "minecraft:recipe_furnace": {
        "description": {"identifier": full("cracked_ferrite_bricks")}, "tags": ["furnace"], "input": bricks, "output": full("cracked_ferrite_bricks"), "unlock": [{"item": bricks}]}})
    for name, source in SHAPES.items():
        for shape, pattern, count in (("stairs", ["#  ", "## ", "###"], 4), ("slab", ["###"], 6), ("wall", ["###", "###"], 6)):
            pack.shaped(f"{name}_{shape}", pattern, {"#": full(source)}, f"{name}_{shape}", count)
    # Each block can be cut into its own shapes, and into everything that comes after it
    blocks = list(SHAPES.values())
    for i, source in enumerate(blocks):
        for name, result in list(SHAPES.items())[i:]:
            if result != source:
                cut(pack, source, result)
            for shape in ("stairs", "slab", "wall"):
                cut(pack, source, f"{name}_{shape}", 2 if shape == "slab" else 1)
    for source in blocks[:3]:
        cut(pack, source, "chiseled_ferrite")
    for source in blocks[:2]:
        cut(pack, source, "ferrite_pillar")
