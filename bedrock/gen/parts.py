"""Stairs, slabs, buttons and pressure plates, whatever they are made of.

Each function returns the components of the block, and what else Pack.block has to know. A look is what its sides show, as in material_instances.
"""
from . import coffeewood_models as models
from .lib import full

DIRECTIONS = {"north": 0, "west": 90, "south": 180, "east": -90}
FACING = "q.block_state('minecraft:cardinal_direction')"
HALF = "q.block_state('minecraft:vertical_half')"
WATER = {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": True}]}
DRY = {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False}]}
# Fences, panes and walls don't hold on to it
ALONE = {"accepts_connections_from": "none"}
# No snow lies on it
KEEPS_RAIN_OUT = {"precipitation_behavior": "obstruct_rain"}
# Rain falls through it
LETS_RAIN_THROUGH = {"precipitation_behavior": "none"}
# A chest below it opens, although something is in the way of its lid
LETS_OPEN = {"obstruction_rule": "never"}
# Stairs with this tag make corners with each other
CORNERS = "minecraft:cornerable_stairs"


def state(name):
    return f"q.block_state('{full(name)}')"


def turned():
    return [(f"{FACING} == '{side}'", {"transformation": {"rotation": [0, angle, 0]}}) for side, angle in DIRECTIONS.items()]


def lying():
    """What turns something like a log, which lies as it is put, and the trait for it."""
    ways = ((("west", "east"), [0, 0, 90]), (("north", "south"), [90, 0, 0]))
    return {
        "traits": {"minecraft:placement_position": {"enabled_states": ["minecraft:block_face"]}},
        "permutations": [(" || ".join(f"q.block_state('minecraft:block_face') == '{side}'" for side in sides), {"transformation": {"rotation": turn}}) for sides, turn in ways],
    }


def area(a, b):
    """What can be tapped, from one corner to the other. The game counts x from the east here, but not in what is solid."""
    return {"origin": [8 - b[0], a[1], a[2] - 8], "size": [round(b[i] - a[i], 4) for i in range(3)]}


def model(pack, name, bones, **more):
    """A model that is the same for every material."""
    if str(pack.rp / f"models/blocks/{name}.geo.json") not in pack.written:
        pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", bones, (16, 16), **more)
    return f"geometry.quality_of_life.{name}"


def stairs(pack, look, tops=None):
    """tops: pictures for what is on top of stairs that are not upside down, for each kind of corner. They look north and turn with the stairs."""
    geometry = {"identifier": model(pack, "stairs", models.stairs(), item_display_transforms=models.display(45, -45)), "bone_visibility": models.stairs_shown(), "uv_lock": True}
    corners = [(f"q.block_state('minecraft:corner') == '{corner}' && {HALF} == '{half}'", {"collision_box": [{"min": a, "max": b} for a, b in models.steps(corner, half == "top")]})
               for corner in models.STEPS for half in ("bottom", "top")]
    return {
        "geometry": {**geometry, "uv_lock": not tops},
        "material_instances": {**look, "top": {"texture": tops["none"]}} if tops else look,
        "light_dampening": 0,
        "support": {"shape": "stair"},
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "chest_obstruction": LETS_OPEN,
        "liquid_detection": WATER,
    }, {
        "traits": {
            "minecraft:placement_direction": {"enabled_states": ["minecraft:corner_and_cardinal_direction"], "blocks_to_corner_with": [{"tags": f"q.any_tag('{CORNERS}')"}]},
            "minecraft:placement_position": {"enabled_states": ["minecraft:vertical_half"]},
        },
        "permutations": [
            *corners,
            *((f"q.block_state('minecraft:corner') == '{corner}'", {"material_instances": {**look, "top": {"texture": picture}}}) for corner, picture in (tops or {}).items()),
            *([(f"{HALF} == 'top'", {"geometry": geometry})] if tops else []),
            *((condition, {**components, "connection_rule": {"accepts_connections_from": "all", "enabled_directions": [side]}}) for side, (condition, components) in zip(DIRECTIONS, turned())),
        ],
    }


def slab(pack, name, look):
    """Two of them in one place are one block that is full."""
    loot = f"loot_tables/quality_of_life/blocks/{name.removesuffix('_slab')}_double_slab.json"
    pack.behavior(loot, {"pools": [{"rolls": 1, "entries": [{"type": "item", "name": full(name), "functions": [{"function": "set_count", "count": 2}]}]}]})

    def room(low, high):
        return {"collision_box": [{"min": [0, low, 0], "max": [16, high, 16]}], "selection_box": area([0, low, 0], [16, high, 16])}

    return {
        "geometry": {"identifier": model(pack, "slab", models.slab()), "bone_visibility": {half: f"{state('double')} || {HALF} == '{half}'" for half in ("bottom", "top")}},
        "material_instances": look,
        "light_dampening": 1,
        **room(0, 8),
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "connection_rule": ALONE,
        "liquid_detection": WATER,
        full("slab"): {},
    }, {
        "states": {"double": [False, True]},
        "traits": {"minecraft:placement_position": {"enabled_states": ["minecraft:vertical_half"]}},
        "permutations": [
            (f"{HALF} == 'top'", room(8, 16)),
            (state("double"), {**room(0, 16), "precipitation_interactions": {"precipitation_behavior": "obstruct_rain_accumulate_snow"}, "connection_rule": {"accepts_connections_from": "all"}, "loot": loot, "liquid_detection": DRY, "light_dampening": 15, "redstone_conductivity": {"redstone_conductor": True}}),
        ],
    }


def signal(power, side, **more):
    return {"redstone_producer": {"power": power, "strongly_powered_face": side, **more}}


def plate(pack, look, component):
    """It looks around by itself whether somebody stands on it. While it is pressed it does that as rarely as those of the game."""
    pressed = state("pressed")
    return {
        "geometry": {"identifier": model(pack, "pressure_plate", models.plate()), "bone_visibility": {"up": f"!{pressed}", "down": pressed}},
        "material_instances": look,
        "light_dampening": 0,
        **signal(0, "down"),
        "collision_box": False,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "connection_rule": ALONE,
        "selection_box": area([1, 0, 1], [15, 1, 15]),
        "movable": {"movement_type": "popped"},
        "liquid_detection": WATER,
        "tick": {"interval_range": [3, 3], "looping": True},
        "neighbor_change": {"neighbor_directions": ["down"]},
        full(component): {},
    }, {
        "states": {"pressed": [False, True]},
        "permutations": [(pressed, {**signal(15, "down"), "tick": {"interval_range": [20, 20], "looping": True}})],
    }


def button(pack, look, component):
    pressed, face = state("pressed"), "q.block_state('minecraft:block_face')"
    turns = {"north": [0, 0, 0], "west": [0, 90, 0], "south": [0, 180, 0], "east": [0, -90, 0], "up": [90, 0, 0], "down": [-90, 0, 0]}
    return {
        "geometry": {"identifier": model(pack, "button", models.button()), "bone_visibility": {"out": f"!{pressed}", "in": pressed}},
        "material_instances": look,
        "light_dampening": 0,
        **signal(0, "south", transform_relative=True),
        "item_visual": {"geometry": model(pack, "button_item", models.button_item()), "material_instances": look},
        "collision_box": False,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "connection_rule": ALONE,
        "selection_box": area([5, 6, 14], [11, 10, 16]),
        "movable": {"movement_type": "popped"},
        "liquid_detection": WATER,
        "neighbor_change": {},
        full(component): {},
    }, {
        "states": {"pressed": [False, True]},
        "traits": {"minecraft:placement_position": {"enabled_states": ["minecraft:block_face"]}},
        "permutations": [
            (pressed, {**signal(15, "south", transform_relative=True), "selection_box": area([5, 6, 15], [11, 10, 16])}),
            *((f"{face} == '{side}'", {"transformation": {"rotation": turn}}) for side, turn in turns.items()),
        ],
    }
