"""The ground that jumps up in a ring when a graze lands.

Bedrock can't move blocks without changing them, so this is an entity that looks like blocks: a grid of 11 x 11 of them, of which each one goes up when the ring reaches it.
One entity shows all of the ground that looks the same. Which blocks there are and how high they lie is packed into its properties (see scripts/elementals/quake.js, with the same numbers).
"""
import json

from .lib import FORMAT, NS, ROOT, full

REACH = 5
# So many numbers are packed into one property, and each of them is less than this.
DIGITS, BASE = 5, 22
# A ring is so wide, and gets so far in a second, in blocks.
WIDTH, SPEED = 1.5, .35 * 20
LARGE, SMALL = .55, .35
TILT = 12
# Java: a quake of this radius, its middle anywhere in the middle block
RADIUS = 5.5
CELLS = [(x, z) for x in range(-REACH, REACH + 1) for z in range(-REACH, REACH + 1) if max(abs(x) - .5, 0) ** 2 + max(abs(z) - .5, 0) ** 2 <= RADIUS ** 2]


def looks():
    text = (ROOT / "bedrock/scripts/elementals/ground_looks.js").read_text()
    return json.loads(text.split("export const LOOKS = ", 1)[1].split(";\n", 1)[0])


def cube(x, z, kind):
    """A block below the top of the ground, or something flat or a plant on top of it. 16 dots are a block, x goes to the east and z to the north."""
    left, back = x * 16 - 8, -z * 16 - 8
    whole = {"uv": [0, 0], "uv_size": [16, 16]}
    # A little smaller, or it would flicker where it touches the real blocks.
    block = {"origin": [left, -16, back], "size": [16, 16, 16], "inflate": -.03}
    if kind == "side":
        return [{**block, "uv": {side: whole for side in ("north", "south", "east", "west")}}]
    if kind == "top":
        return [{**block, "uv": {"up": whole}}]
    if kind == "plate":
        edge = {"uv": [0, 15], "uv_size": [16, 1]}
        return [{"origin": [left, 0, back], "size": [16, 1, 16], "inflate": -.03, "uv": {"up": whole, **{side: edge for side in ("north", "south", "east", "west")}}}]
    middle = [left + 8, 0, back + 8]
    return [{"origin": [left, 0, back + 8], "size": [16, 16, 0], "pivot": middle, "rotation": [0, turn, 0], "uv": {"north": whole}} for turn in (45, -45)]


def build(pack):
    all_looks = looks()
    numbers = -(-len(CELLS) // DIGITS)
    properties = {f"{NS}:ground{i}": {"type": "int", "range": [0, BASE ** DIGITS - 1], "default": 0, "client_sync": True} for i in range(numbers)}
    properties.update({f"{NS}:{name}": {"type": "float", "range": [-1.0, 1.0], "default": 0.0, "client_sync": True} for name in ("x", "z")})
    properties.update({f"{NS}:{name}": {"type": "float", "range": [0.0, 1.0], "default": 1.0, "client_sync": True} for name in ("red", "green", "blue")})
    properties[f"{NS}:look"] = {"type": "int", "range": [0, len(all_looks) - 1], "default": 0, "client_sync": True}
    properties[f"{NS}:small"] = {"type": "bool", "default": False, "client_sync": True}
    # Everything else is known when this is true.
    properties[f"{NS}:ready"] = {"type": "bool", "default": False, "client_sync": True}
    pack.behavior("entities/earthquake.json", {"format_version": FORMAT, "minecraft:entity": {
        "description": {"identifier": full("earthquake"), "is_spawnable": False, "is_summonable": False, "properties": properties},
        "component_groups": {f"{NS}:gone": {"minecraft:instant_despawn": {}}},
        "components": {
            "minecraft:type_family": {"family": ["earthquake", "inanimate"]},
            "minecraft:collision_box": {"width": .1, "height": .1},
            "minecraft:physics": {"has_gravity": False, "has_collision": False},
            "minecraft:pushable": {"is_pushable": False, "is_pushable_by_piston": False},
            "minecraft:damage_sensor": {"triggers": [{"cause": "all", "deals_damage": "no"}]},
            "minecraft:health": {"value": 1, "max": 1},
            "minecraft:timer": {"time": 2, "looping": False, "time_down_event": {"event": f"{NS}:gone"}},
        },
        "events": {f"{NS}:gone": {"add": {"component_groups": [f"{NS}:gone"]}}},
    }})
    pack.name(f"entity.{full('earthquake')}.name", pack.java_name("entity", "earthquake"))

    for kind in ("side", "top", "plate", "plant"):
        pack.geometry(f"entity/earthquake_{kind}", f"{NS}.earthquake_{kind}", [{"name": f"b{i}", "pivot": [x * 16, -16, -z * 16], "cubes": cube(x, z, kind)} for i, (x, z) in enumerate(CELLS)],
                      (16, 16), (13, 13, (0, 0, 0)))
    bones = {}
    once = []
    always = ["variable.front = query.life_time * %g;" % SPEED]
    for i in range(numbers):
        lines = []
        for digit in range(DIGITS):
            at = i * DIGITS + digit
            if at >= len(CELLS):
                break
            x, z = CELLS[at]
            value = f"query.property('{NS}:ground{i}')"
            lines.append(f"variable.h{at} = math.mod(math.floor({value} / {BASE ** digit}), {BASE});")
            lines.append(f"variable.d{at} = variable.h{at} > 0.0 ? math.sqrt(math.pow({x} - query.property('{NS}:x'), 2) + math.pow({z} - query.property('{NS}:z'), 2)) : 1000.0;")
            # From 0 to 1, how high it is right now
            always.append(f"variable.l{at} = math.sin(180.0 * math.clamp((variable.front - variable.d{at}) / {WIDTH}, 0.0, 1.0));")
            bones[f"b{at}"] = {
                "position": [0, f"(variable.h{at} - {BASE // 2}) * 8.0 + variable.l{at} * variable.height", 0],
                # It leans away from the middle.
                "rotation": [f"variable.l{at} * {TILT} * ({z} - query.property('{NS}:z')) / math.max(variable.d{at}, 0.1)", 0, f"variable.l{at} * {TILT} * ({x} - query.property('{NS}:x')) / math.max(variable.d{at}, 0.1)"],
                "scale": f"variable.l{at} > 0.001 ? 1.0 : 0.0",
            }
        once.append(f"(variable.ready < 0.5 && query.property('{NS}:ready')) ? {{ {' '.join(lines)} }};")
    pack.resource("animations/earthquake.animation.json", {"format_version": "1.8.0", "animations": {f"animation.{NS}.earthquake.move": {"loop": True, "bones": bones}}})
    textures = {f"{face}{i}": f"textures/blocks/{look[face]}" for i, look in enumerate(all_looks) for face in ("top", "side") if face == "top" or look["side"] != look["top"]}
    sides = [f"texture.side{i}" if f"side{i}" in textures else f"texture.top{i}" for i in range(len(all_looks))]
    shape = [f"geometry.{'side' if look['kind'] == 'block' else look['kind']}" for look in all_looks]
    number = f"query.property('{NS}:look')"
    common = {"materials": [{"*": "material.default"}], "color": {"r": f"query.property('{NS}:red')", "g": f"query.property('{NS}:green')", "b": f"query.property('{NS}:blue')", "a": 1.0}}
    pack.resource("render_controllers/earthquake.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {
        f"controller.render.{NS}.earthquake": {
            "arrays": {"textures": {"array.sides": sides}, "geometries": {"array.shapes": shape}}, "geometry": f"array.shapes[{number}]", "textures": [f"array.sides[{number}]"], **common,
            # Only the top of grass has the color of the land. Its sides are mostly earth.
            "color": {**common["color"], **{c: f"{number} == 0 ? 1.0 : {common['color'][c]}" for c in "rgb"}}},
        f"controller.render.{NS}.earthquake_top": {
            "arrays": {"textures": {"array.tops": [f"texture.top{i}" for i in range(len(all_looks))]}}, "geometry": "geometry.top", "textures": [f"array.tops[{number}]"], **common},
    }})
    if all_looks[0]["blocks"] != "grass_block":
        raise ValueError("grass has to be the first look")
    solid = sum(look["kind"] == "block" for look in all_looks)
    if any(look["kind"] != "block" for look in all_looks[:solid]):
        raise ValueError("whole blocks have to come first")
    pack.resource("entity/earthquake.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full("earthquake"), "materials": {"default": "entity_alphatest_change_color"}, "textures": textures,
        "geometry": {kind: f"geometry.{NS}.earthquake_{kind}" for kind in ("side", "top", "plate", "plant")},
        "animations": {"move": f"animation.{NS}.earthquake.move"},
        "scripts": {
            "initialize": ["variable.ready = 0.0;", "variable.height = 0.0;", *(f"variable.h{i} = 0.0; variable.d{i} = 1000.0; variable.l{i} = 0.0;" for i in range(len(CELLS)))],
            "pre_animation": [*once, f"query.property('{NS}:ready') ? {{ variable.ready = 1.0; }};", f"variable.height = query.property('{NS}:small') ? {SMALL * 16:g} : {LARGE * 16:g};", *always],
            "animate": ["move"]},
        "render_controllers": [f"controller.render.{NS}.earthquake", {f"controller.render.{NS}.earthquake_top": f"{number} < {solid}"}],
    }}})
