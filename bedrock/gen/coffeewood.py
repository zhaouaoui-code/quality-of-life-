"""The wood of coffee trees: logs, planks and everything that is made of them. It behaves like the other kinds of wood in the game."""
from . import coffeewood_models as models
from .coffeewood_tree import tree
from .lib import full

INSIDE, BARK = "#976d4d", "#815631"
MIXED = ("coffee_planks", "coffee_log")
AXE = "minecraft:is_axe_item_destructible"
PLANKS, LOGS = {"tag": "minecraft:planks"}, ["coffee_log", "coffee_wood", "stripped_coffee_log", "stripped_coffee_wood"]
DIRECTIONS = {"north": 0, "west": 90, "south": 180, "east": -90}
FACING = "q.block_state('minecraft:cardinal_direction')"
HALF = "q.block_state('minecraft:vertical_half')"
# Burns, and turns to fire when lava is beside it
BURNS = {"catch_chance_modifier": 5, "destroy_chance_modifier": 20, "lava_flammable": "always"}
WATER = {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": True}]}
DRY = {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False}]}
# Fences, panes and walls don't hold on to it
ALONE = {"accepts_connections_from": "none"}
# No snow lies on it
KEEPS_RAIN_OUT = {"precipitation_behavior": "obstruct_rain"}
# A chest below it opens, although something is in the way of its lid
LETS_OPEN = {"obstruction_rule": "never"}


def build(pack):
    logs(pack)
    planks(pack)
    stairs(pack)
    slab(pack)
    fence(pack)
    gate(pack)
    door(pack)
    trapdoor(pack)
    plate(pack)
    button(pack)
    recipes(pack)
    tree(pack)


def state(name):
    return f"q.block_state('{full(name)}')"


def turned():
    return [(f"{FACING} == '{side}'", {"transformation": {"rotation": [0, angle, 0]}}) for side, angle in DIRECTIONS.items()]


def area(a, b):
    """What can be tapped, from one corner to the other. The game counts x from the east here, but not in what is solid."""
    return {"origin": [8 - b[0], a[1], a[2] - 8], "size": [round(b[i] - a[i], 4) for i in range(3)]}


def wooden(pack, name, group, components, fuel=15, tags=(), category="construction", icon=False, block_tags=(), hardness=2, color=INSIDE, **more):
    """A block of coffee wood, and the item that puts it down. Only an item of its own can burn in a furnace and belong to the planks or logs of a recipe."""
    pack.block(name, {
        "destructible_by_mining": {"base_time_to_destroy": hardness},
        "destructible_by_explosion": {"explosion_resistance": 15 if hardness >= 2 else 2.5},
        "map_color": color,
        "instrument_sound": {"up": "note.bassattack"},
        "tags": [AXE, *block_tags],
        **components,
    }, sound="wood", hidden=True, **more)
    pack.item(name, {
        "block_placer": {"block": full(name), "replace_block_item": True, "aligned_placement": True},
        "fuel": {"duration": fuel},
        **({"tags": {"tags": list(tags)}} if tags else {}),
    }, category=category, group=f"minecraft:itemGroup.name.{group}", name=pack.java_name("block", name), icon=icon)


def texture(pack, name):
    """A texture for a block. Boards and bark have four looks, and a place always shows the same one."""
    if name in MIXED:
        pack.terrain[full(name)] = {"textures": {"variations": [{"path": pack.texture(f"block/{name}{look}")} for look in ("", "_1", "_2", "_3")]}}
        return full(name)
    return pack.block_texture(name)


def picture(pack, name, **more):
    return {"*": {"texture": texture(pack, name), **more}}


def whole(pack, **pictures):
    """The look of a full block. It leads redstone power like every block that is full."""
    return {
        "geometry": "minecraft:geometry.full_block",
        "material_instances": {side if side != "side" else "*": {"texture": texture(pack, name)} for side, name in pictures.items()},
        "redstone_conductivity": {"redstone_conductor": True},
        "light_dampening": 15,
    }


def shaped(pack, name, bones, **more):
    """A model of planks."""
    pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", bones, (16, 16), **more)
    return {"geometry": f"geometry.quality_of_life.{name}", "material_instances": picture(pack, "coffee_planks"), "light_dampening": 0}


# blocks that are full

def logs(pack):
    lying = [(" || ".join(f"q.block_state('minecraft:block_face') == '{side}'" for side in sides), {"transformation": {"rotation": turn}})
             for sides, turn in ((("west", "east"), [0, 0, 90]), (("north", "south"), [90, 0, 0]))]
    for name in LOGS:
        bark = "stripped_coffee_log" if name.startswith("stripped") else "coffee_log"
        wood = name.endswith("_wood")
        ends = {} if wood else {"up": f"{bark}_top", "down": f"{bark}_top"}
        wooden(pack, name, "wood" if wood else "log", {
            **whole(pack, side=bark, **ends),
            "flammable": {**BURNS, "destroy_chance_modifier": 5},
            full("coffee_log"): {},
        }, tags=["minecraft:logs", "minecraft:logs_that_burn"], block_tags=["wood", "log"], category="nature", color=BARK if name.startswith("coffee") else INSIDE,
            traits={"minecraft:placement_position": {"enabled_states": ["minecraft:block_face"]}}, permutations=lying)


def planks(pack):
    wooden(pack, "coffee_planks", "planks", {**whole(pack, side="coffee_planks"), "flammable": BURNS}, tags=["minecraft:planks"], block_tags=["wood"])


# parts of blocks

def stairs(pack):
    look = shaped(pack, "coffee_stairs", models.stairs(), item_display_transforms=models.display(45, -45))
    look["geometry"] = {"identifier": look["geometry"], "bone_visibility": models.stairs_shown(), "uv_lock": True}
    corners = [(f"q.block_state('minecraft:corner') == '{corner}' && {HALF} == '{half}'", {"collision_box": [{"min": a, "max": b} for a, b in models.steps(corner, half == "top")]})
               for corner in models.STEPS for half in ("bottom", "top")]
    wooden(pack, "coffee_stairs", "stairs", {
        **look,
        "flammable": BURNS,
        "support": {"shape": "stair"},
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "chest_obstruction": LETS_OPEN,
        "liquid_detection": WATER,
    }, block_tags=["wood", "minecraft:cornerable_stairs"], traits={
        "minecraft:placement_direction": {"enabled_states": ["minecraft:corner_and_cardinal_direction"], "blocks_to_corner_with": [{"tags": "q.any_tag('minecraft:cornerable_stairs')"}]},
        "minecraft:placement_position": {"enabled_states": ["minecraft:vertical_half"]},
    }, permutations=[
        *corners,
        *((condition, {**components, "connection_rule": {"accepts_connections_from": "all", "enabled_directions": [side]}}) for side, (condition, components) in zip(DIRECTIONS, turned())),
    ])


def slab(pack):
    """Two of them in one place are one block that is full."""
    look = {**shaped(pack, "coffee_slab", models.slab()), "light_dampening": 1}
    look["geometry"] = {"identifier": look["geometry"], "bone_visibility": {half: f"{state('double')} || {HALF} == '{half}'" for half in ("bottom", "top")}}
    loot = "loot_tables/quality_of_life/blocks/coffee_double_slab.json"
    pack.behavior(loot, {"pools": [{"rolls": 1, "entries": [{"type": "item", "name": full("coffee_slab"), "functions": [{"function": "set_count", "count": 2}]}]}]})

    def room(low, high):
        return {"collision_box": [{"min": [0, low, 0], "max": [16, high, 16]}], "selection_box": area([0, low, 0], [16, high, 16])}

    wooden(pack, "coffee_slab", "slab", {
        **look, **room(0, 8),
        "flammable": BURNS,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "connection_rule": ALONE,
        "liquid_detection": WATER,
        full("coffee_slab"): {},
    }, fuel=7.5, tags=["minecraft:wooden_slabs"], block_tags=["wood"], states={"double": [False, True]},
        traits={"minecraft:placement_position": {"enabled_states": ["minecraft:vertical_half"]}}, permutations=[
            (f"{HALF} == 'top'", room(8, 16)),
            (state("double"), {**room(0, 16), "precipitation_interactions": {"precipitation_behavior": "obstruct_rain_accumulate_snow"}, "connection_rule": {"accepts_connections_from": "all"}, "loot": loot, "liquid_detection": DRY, "light_dampening": 15, "redstone_conductivity": {"redstone_conductor": True}}),
        ])


def fence(pack):
    look = shaped(pack, "coffee_fence", models.fence())
    sides = {"north": (2, 0), "south": (2, 16), "west": (0, 0), "east": (0, 16)}
    connected = {side: f"q.block_state('minecraft:connection_{side}')" for side in sides}
    look["geometry"] = {"identifier": look["geometry"], "bone_visibility": connected}
    pack.geometry("blocks/coffee_fence_item", "quality_of_life.coffee_fence_item", models.fence_item(), (16, 16), item_display_transforms=models.display(135))
    permutations = []
    for shape in range(16):
        on = [side for i, side in enumerate(sides) if shape >> i & 1]
        a, b = [6, 0, 6], [10, 24, 10]
        boxes = []
        for side in on:
            axis, end = sides[side]
            (b if end else a)[axis] = end
        # One bar from north to south and one from west to east
        for axis in (0, 2):
            low, high = [6, 0, 6], [10, 24, 10]
            low[axis], high[axis] = a[axis], b[axis]
            boxes.append({"min": low, "max": high})
        permutations.append((" && ".join(connected[side] if side in on else f"!{connected[side]}" for side in sides), {"collision_box": boxes, "selection_box": area(a, [b[0], 16, b[2]])}))
    wooden(pack, "coffee_fence", "fence", {
        **look,
        "item_visual": {"geometry": "geometry.quality_of_life.coffee_fence_item", "material_instances": look["material_instances"]},
        "flammable": BURNS,
        "connection_rule": {"accepts_connections_from": "only_fences"},
        "support": {"shape": "fence"},
        "chest_obstruction": LETS_OPEN,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "leashable": {"offset": [0, 12, 0]},
        "liquid_detection": WATER,
    }, block_tags=["wood", "minecraft:has_fence_connections"], traits={"minecraft:connection": {"enabled_states": ["minecraft:cardinal_connections"]}}, permutations=permutations)


# what opens

def gate(pack):
    look = shaped(pack, "coffee_fence_gate", models.gate(), item_display_transforms=models.display(45, scale=0.8, down=1))
    opened, low = state("open"), state("in_wall")
    shown = {f"{name}{part}": " && ".join([low if name else f"!{low}", *more]) for name in ("", "low_") for part, more in (("posts", []), ("closed", [f"!{opened}"]), ("open", [opened]))}
    look["geometry"] = {"identifier": look["geometry"], "bone_visibility": shown, "uv_lock": True}
    wooden(pack, "coffee_fence_gate", "fenceGate", {
        **look,
        "collision_box": [{"min": [0, 0, 6], "max": [16, 24, 10]}],
        "selection_box": area([0, 0, 6], [16, 16, 10]),
        "flammable": BURNS,
        "chest_obstruction": LETS_OPEN,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "liquid_detection": WATER,
        "redstone_consumer": {"min_power": 0},
        "tick": {"interval_range": [15, 25], "looping": True},
        "neighbor_change": {"neighbor_directions": list(DIRECTIONS)},
        full("coffee_fence_gate"): {},
    }, block_tags=["wood", "one_way_collidable"], states={"open": [False, True], "powered": [False, True], "in_wall": [False, True]},
        traits={"minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"]}}, permutations=[
            (opened, {"collision_box": False}),
            # Fences hold on to its posts
            (f"{FACING} == 'north' || {FACING} == 'south'", {"connection_rule": {"accepts_connections_from": "all", "enabled_directions": ["west", "east"]}}),
            (f"{FACING} == 'west' || {FACING} == 'east'", {"connection_rule": {"accepts_connections_from": "all", "enabled_directions": ["north", "south"]}}),
            *turned(),
        ])


def door(pack):
    pack.geometry("blocks/coffee_door", "quality_of_life.coffee_door", models.door(), (16, 16))
    opened, right = state("open"), f"{state('hinge')} == 'right'"
    shown = {f"{hinge}_{way}": f"{'' if hinge == 'right' else '!'}({right}) && {'' if way == 'open' else '!'}{opened}" for hinge in ("left", "right") for way in ("open", "closed")}

    def room(a, b):
        return {"collision_box": [{"min": a, "max": b}], "selection_box": area(a, b)}

    wooden(pack, "coffee_door", "door", {
        "geometry": {"identifier": "geometry.quality_of_life.coffee_door", "bone_visibility": shown},
        "material_instances": picture(pack, "coffee_door_bottom", render_method="alpha_test_single_sided"),
        **room([0, 0, 13], [16, 16, 16]),
        "light_dampening": 0,
        "movable": {"movement_type": "popped"},
        "connection_rule": ALONE,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "liquid_detection": WATER,
        "redstone_consumer": {"min_power": 0},
        "tick": {"interval_range": [15, 25], "looping": True},
        "neighbor_change": {"neighbor_directions": ["down"]},
        full("coffee_door"): {},
    }, fuel=10, hardness=3, block_tags=["wood", "one_way_collidable"], icon=pack.icon("coffee_door"), tags=["minecraft:door"],
        states={"open": [False, True], "powered": [False, True], "hinge": ["left", "right"]}, traits={
            "minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"]},
            "minecraft:multi_block": {"enabled_states": ["minecraft:multi_block_part"], "direction": "up", "parts": 2},
        }, permutations=[
            ("q.block_state('minecraft:multi_block_part') == 1", {"material_instances": picture(pack, "coffee_door_top", render_method="alpha_test_single_sided")}),
            (f"{opened} && !({right})", {"selection_box": area([0, 0, 0], [3, 16, 16])}),
            (f"{opened} && {right}", {"selection_box": area([13, 0, 0], [16, 16, 16])}),
            # Animals, villagers and monsters don't find a way past anything solid in a block that isn't one of the game's own
            (opened, {"collision_box": False}),
            *turned(),
        ])


def trapdoor(pack):
    """It hangs on the side of the block behind it, and lies at the top or bottom when it is closed."""
    pack.geometry("blocks/coffee_trapdoor", "quality_of_life.coffee_trapdoor", models.trapdoor(), (16, 16))
    opened = state("open")
    turns = {
        ("bottom", False): {"north": [0, 0, 0], "south": [0, 180, 0], "west": [0, 90, 0], "east": [0, -90, 0]},
        ("bottom", True): {"north": [-90, 0, 180], "south": [90, 0, 0], "west": [0, -90, 90], "east": [180, 90, 90]},
        ("top", False): {"north": [0, 0, 180], "south": [180, 0, 0], "west": [180, -90, 0], "east": [180, 90, 0]},
        ("top", True): {"north": [-90, 0, 0], "south": [90, 0, 180], "west": [0, 90, 90], "east": [180, -90, 90]},
    }
    behind = {"north": "south", "south": "north", "west": "east", "east": "west"}
    wooden(pack, "coffee_trapdoor", "trapdoor", {
        "geometry": "geometry.quality_of_life.coffee_trapdoor",
        "material_instances": picture(pack, "coffee_trapdoor", render_method="alpha_test_single_sided"),
        "collision_box": [{"min": [0, 0, 0], "max": [16, models.TRAPDOOR, 16]}],
        "selection_box": area([0, 0, 0], [16, models.TRAPDOOR, 16]),
        "light_dampening": 0,
        "connection_rule": ALONE,
        "chest_obstruction": LETS_OPEN,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "liquid_detection": WATER,
        "redstone_consumer": {"min_power": 0},
        "tick": {"interval_range": [15, 25], "looping": True},
        full("coffee_trapdoor"): {},
    }, hardness=3, block_tags=["wood", "trapdoors", "one_way_collidable"], states={"open": [False, True], "powered": [False, True]}, traits={
        "minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"], "y_rotation_offset": 180},
        "minecraft:placement_position": {"enabled_states": ["minecraft:vertical_half"]},
    }, permutations=[
        *((f"{opened} && {FACING} == '{side}'", {"connection_rule": {"accepts_connections_from": "all", "enabled_directions": [other]}}) for side, other in behind.items()),
        *((f"{HALF} == '{half}' && {'' if is_open else '!'}{opened} && {FACING} == '{side}'", {"transformation": {"rotation": turn}})
          for (half, is_open), sides in turns.items() for side, turn in sides.items()),
    ])


# what gives a signal

def signal(power, side, **more):
    return {"redstone_producer": {"power": power, "strongly_powered_face": side, **more}}


def plate(pack):
    """It looks around by itself whether somebody stands on it. While it is pressed it does that as rarely as those of the game."""
    look = shaped(pack, "coffee_pressure_plate", models.plate())
    pressed = state("pressed")
    look["geometry"] = {"identifier": look["geometry"], "bone_visibility": {"up": f"!{pressed}", "down": pressed}}
    wooden(pack, "coffee_pressure_plate", "pressurePlate", {
        **look, **signal(0, "down"),
        "collision_box": False,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "connection_rule": ALONE,
        "selection_box": area([1, 0, 1], [15, 1, 15]),
        "movable": {"movement_type": "popped"},
        "liquid_detection": WATER,
        "tick": {"interval_range": [3, 3], "looping": True},
        "neighbor_change": {"neighbor_directions": ["down"]},
        full("coffee_pressure_plate"): {},
    }, hardness=0.5, category="items", states={"pressed": [False, True]}, permutations=[(pressed, {**signal(15, "down"), "tick": {"interval_range": [20, 20], "looping": True}})])


def button(pack):
    look = shaped(pack, "coffee_button", models.button())
    pressed, face = state("pressed"), "q.block_state('minecraft:block_face')"
    look["geometry"] = {"identifier": look["geometry"], "bone_visibility": {"out": f"!{pressed}", "in": pressed}}
    pack.geometry("blocks/coffee_button_item", "quality_of_life.coffee_button_item", models.button_item(), (16, 16))
    turns = {"north": [0, 0, 0], "west": [0, 90, 0], "south": [0, 180, 0], "east": [0, -90, 0], "up": [90, 0, 0], "down": [-90, 0, 0]}
    wooden(pack, "coffee_button", "buttons", {
        **look, **signal(0, "south", transform_relative=True),
        "item_visual": {"geometry": "geometry.quality_of_life.coffee_button_item", "material_instances": look["material_instances"]},
        "collision_box": False,
        "precipitation_interactions": KEEPS_RAIN_OUT,
        "connection_rule": ALONE,
        "selection_box": area([5, 6, 14], [11, 10, 16]),
        "movable": {"movement_type": "popped"},
        "liquid_detection": WATER,
        "neighbor_change": {},
        full("coffee_button"): {},
    }, fuel=5, hardness=0.5, category="items", states={"pressed": [False, True]}, traits={"minecraft:placement_position": {"enabled_states": ["minecraft:block_face"]}}, permutations=[
        (pressed, {**signal(15, "south", transform_relative=True), "selection_box": area([5, 6, 15], [11, 10, 16])}),
        *((f"{face} == '{side}'", {"transformation": {"rotation": turn}}) for side, turn in turns.items()),
    ])


def recipes(pack):
    leaves = {"description": {"identifier": full("leaf_litter_from_coffee_leaves")}, "tags": ["furnace"], "input": full("coffee_leaves"), "output": "minecraft:leaf_litter", "unlock": [{"item": full("coffee_leaves")}]}
    pack.behavior("recipes/leaf_litter_from_coffee_leaves.json", {"format_version": "1.20.10", "minecraft:recipe_furnace": leaves})
    boards, stick = {"P": full("coffee_planks")}, {"S": "stick"}
    for name in LOGS:
        pack.shaped(f"coffee_planks_from_{name}", ["L"], {"L": full(name)}, "coffee_planks", 4)
    for bark in ("", "stripped_"):
        pack.shaped(f"{bark}coffee_wood", ["LL", "LL"], {"L": full(f"{bark}coffee_log")}, f"{bark}coffee_wood", 3)
    for name, pattern, count in (
        ("stairs", ["P  ", "PP ", "PPP"], 4), ("slab", ["PPP"], 6), ("door", ["PP", "PP", "PP"], 3), ("trapdoor", ["PPP", "PPP"], 2), ("pressure_plate", ["PP"], 1), ("button", ["P"], 1),
        ("fence", ["PSP", "PSP"], 3), ("fence_gate", ["SPS", "SPS"], 1),
    ):
        pack.shaped(f"coffee_{name}", pattern, {**boards, **(stick if "S" in "".join(pattern) else {})}, f"coffee_{name}", count, unlock=[{"item": full("coffee_planks")}])
