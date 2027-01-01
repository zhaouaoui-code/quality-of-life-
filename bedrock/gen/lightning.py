"""Lightning: copper wire, tesla coil, battery, resistor and lightning ball."""
from PIL import Image

from .lib import JAVA, NEVER_RED, NS, block_model, full
from .lightning_looks import SIDES, build_particles, check_size, cubes_of, inside, turned

COPPER = ("copper_block", "exposed_copper", "weathered_copper", "oxidized_copper", "waxed_copper", "waxed_exposed_copper", "waxed_weathered_copper", "waxed_oxidized_copper")
BY_WIRE = [{"item": full("copper_wire")}]


def build(pack):
    build_wire(pack)
    build_coil(pack)
    build_battery(pack)
    build_resistor(pack)
    build_ball(pack)
    build_particles(pack)
    build_recipes(pack)
    # Those of the game are as loud up to 100 blocks away as right beside them
    pack.sound("shock", [f"sounds/random/explode{i}" for i in range(1, 5)], "player")
    pack.sound("thunderclap", [f"sounds/ambient/weather/thunder{i}" for i in range(1, 4)], "player")
    for key, text in pack.java_names.items():
        if key.startswith(("block.quality_of_life.tesla_coil.", "block.quality_of_life.battery.")) or key in ("tooltip.quality_of_life.lightning_strikes", "effect.quality_of_life.shocked"):
            pack.name(key, text)


def state(name):
    return f"q.block_state('{full(name)}')"


def materials(pack, textures, method, glowing=()):
    """The textures of a model, by the names that the model of the Java mod gives them."""
    made = {}
    for name, texture in textures.items():
        if name == "particle":
            continue
        space, path = texture.split(":")
        shown = path.split("/")[-1] if space == "minecraft" else pack.block_texture(path.split("/")[-1])
        light = name in glowing
        made[name] = {"texture": shown, "render_method": method, "face_dimming": not light, "ambient_occlusion": 0.0 if light else 1.0}
    made["*"] = dict(next(iter(made.values())))
    return made


# copper wire

def build_wire(pack):
    pack.block_texture("copper_wire")
    pack.block_texture("copper_wire_lit")
    textures = {"wire": "quality_of_life:block/copper_wire"}
    lit_textures = {"wire": "quality_of_life:block/copper_wire_lit", "arc": "quality_of_life:block/copper_wire_arc", "glow": "quality_of_life:block/copper_wire_arc_glow"}
    arm = {side: f"{state(side)} != 'none'" for side in SIDES}
    up = state("up")
    n, e, s, w = (arm[side] for side in SIDES)
    pairs = [f"({a} && {b})" for a, b in ((n, e), (n, s), (n, w), (e, s), (e, w), (s, w))]
    threes = [f"({a} && {b} && {c})" for a, b, c in ((n, e, s), (n, e, w), (n, s, w), (e, s, w))]
    no_arm = f"!({n}) && !({e}) && !({s}) && !({w})"

    def only(*sides):
        return " && ".join(f"({arm[side]})" if side in sides else f"!({arm[side]})" for side in SIDES)

    parts = [("terminal", "terminal", 0, f"(!{up} && !({' || '.join(pairs)})) || {' || '.join(threes)} || ({up} && ({' || '.join(pairs)}))"),
             ("straight_0", "straight", 0, f"!{up} && {only('north', 'south')}"), ("straight_1", "straight", 1, f"!{up} && {only('east', 'west')}"),
             ("stand", "stand", 0, f"{up} && {no_arm}"), ("post", "post", 0, up)]
    for i, side in enumerate(SIDES):
        parts.append((f"corner_{i}", "corner", i, f"!{up} && {only(side, SIDES[(i + 1) % 4])}"))
        parts.append((f"rise_{i}", "rise", i, f"{up} && {only(side)}"))
        parts += [(f"{kind}_{side}", kind, i, f"{state(side)} == '{kind}'") for kind in ("side", "up", "far")]
    arcs = [("arc_post", "arc_post_0", 0, up), ("arc_spark", "spark", 0, f"!{up} && {no_arm}")]
    for i, side in enumerate(SIDES):
        arcs += [(f"arc_{kind}_{side}", f"arc_{kind}_{i % 3}", i, f"{state(side)} == '{kind}'") for kind in ("side", "up", "far")]

    def model(name, every):
        bones = [{"name": bone, "pivot": [0, 0, 0], "cubes": inside(turned(inside(cubes_of(f"copper_wire_{source}")), quarters))} for bone, source, quarters, _ in every]
        check_size(bones)
        pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", bones, (16, 16))
        return {"identifier": f"geometry.quality_of_life.{name}", "bone_visibility": {bone: shown for bone, _, _, shown in every}}

    permutations = [(f"{state('lit')}", {
        "geometry": model("copper_wire_lit", parts + arcs),
        "material_instances": materials(pack, lit_textures, "blend", glowing=("wire", "arc", "glow")),
        # As bright as the lightning itself has to look, Bedrock has no light of its own for textures
        "light_emission": 11,
        "tick": {"interval_range": [20, 20], "looping": True}, full("wire"): {}, full("glow"): {},
    })]
    # What can be tapped is a little wider than what can be seen, and there can only be one box
    for shape in range(32):
        arms = {side: shape >> i & 1 for i, side in enumerate(SIDES)}
        tall = shape >> 4
        # north is the way to lower z, and a box starts in its north-western corner
        west, east, north, south = (8 if arms[side] else 3 for side in ("west", "east", "north", "south"))
        climbs = " || ".join([up] + [f"{state(side)} == 'up'" for side in SIDES])
        condition = f"{'' if tall else '!'}({climbs}) && {only(*(side for side in SIDES if arms[side]))}"
        permutations.append((condition, {"selection_box": {"origin": [-west, 0, -north], "size": [west + east, 16 if tall else 3, north + south]}}))
    pack.block("copper_wire", {
        "geometry": model("copper_wire", parts), "material_instances": materials(pack, textures, "opaque"),
        "collision_box": False, "destructible_by_mining": True, "destructible_by_explosion": True,
        "light_dampening": 0, "map_color": "#D87F33", "movable": {"movement_type": "popped"},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "popped"}]},
        "neighbor_change": {"neighbor_directions": ["all"]},
        full("wire"): {},
    }, states={**{side: ["none", "side", "up", "far"] for side in SIDES}, "up": [False, True], "lit": [False, True]},
        permutations=permutations, category="items", sound="copper")
    # It is an item with a flat picture, like redstone
    pack.item("copper_wire", {"block_placer": {"block": full("copper_wire"), "replace_block_item": True}}, category="items", name=pack.java_name("block", "copper_wire"))


# tesla coil

def build_coil(pack):
    bones, textures = block_model("tesla_coil")
    lit, lit_textures = block_model("tesla_coil_lit")
    for name, model in (("tesla_coil", bones), ("tesla_coil_lit", lit)):
        check_size(model)
        pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", model, (16, 16))
    pack.block("tesla_coil", {
        "geometry": "geometry.quality_of_life.tesla_coil", "material_instances": materials(pack, textures, "opaque"),
        "collision_box": [{"min": [0, 0, 0], "max": [16, 5, 16]}, {"min": [4, 5, 4], "max": [12, 16, 12]}],
        "destructible_by_mining": {"base_time_to_destroy": 3}, "destructible_by_explosion": {"explosion_resistance": 6},
        "tags": ["minecraft:is_pickaxe_item_destructible"], "movable": {"movement_type": "immovable"},
        "light_dampening": 0, "map_color": "#D87F33", "tick": {"interval_range": [10, 10], "looping": True},
        full("coil"): {},
    }, states={"lit": [False, True]}, permutations=[(state("lit"), {
        "geometry": "geometry.quality_of_life.tesla_coil_lit",
        "material_instances": materials(pack, lit_textures, "blend", glowing=("coil", "top", "cap", "arc", "glow")), "light_emission": 12,
    })], category="items", sound="copper")


# battery

def build_battery(pack):
    _, textures = block_model("battery")
    _, arc_textures = block_model("battery_arc")
    _, parts_textures = block_model("battery_lamp")
    bones = [{"name": name, "pivot": [0, 0, 0], "cubes": cubes_of(model)} for name, model in
             (("body", "battery"), *((f"bar_{i}", f"battery_bar_{i}") for i in range(1, 5)), ("lamp", "battery_lamp"), ("arc", "battery_arc"))]
    for bone in bones[1:6]:
        # Bars and lamp shine, unlike the parts around them that have the same picture
        for cube in bone["cubes"]:
            for face in cube["uv"].values():
                face["material_instance"] = "light"
    check_size(bones)
    pack.geometry("blocks/battery", "quality_of_life.battery", bones, (16, 16))
    charge, on = state("charge"), state("on")
    every = {**textures, "light": parts_textures["parts"], "arc": arc_textures["arc"], "glow": arc_textures["glow"]}
    permutations = [(f"{on} && {charge} > 0", {"material_instances": materials(pack, every, "blend", glowing=("light", "arc", "glow")), "light_emission": 4})]
    permutations += [(f"q.block_state('minecraft:cardinal_direction') == '{side}'", {"transformation": {"rotation": [0, angle, 0]}})
                     for side, angle in (("north", 0), ("west", 90), ("south", 180), ("east", -90))]
    pack.block("battery", {
        "geometry": {"identifier": "geometry.quality_of_life.battery", "bone_visibility": {**{f"bar_{i}": f"{charge} >= {i}" for i in range(1, 5)}, "lamp": on, "arc": f"{on} && {charge} > 0"}},
        "material_instances": materials(pack, every, "opaque", glowing=("light", "arc", "glow")),
        "destructible_by_mining": {"base_time_to_destroy": 3}, "destructible_by_explosion": {"explosion_resistance": 6},
        "tags": ["minecraft:is_pickaxe_item_destructible"], "movable": {"movement_type": "immovable"},
        "light_dampening": 0, "map_color": "#FAEE4D", "tick": {"interval_range": [10, 10], "looping": True},
        "block_entity": {"dynamic_properties": True},
        full("battery"): {},
    }, states={"charge": [0, 1, 2, 3, 4], "on": [True, False]}, permutations=permutations,
        traits={"minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"], "y_rotation_offset": 180}}, category="items", sound="copper")


# resistor

def build_resistor(pack):
    closed, textures = block_model("resistor")
    opened, _ = block_model("resistor_open")
    _, powered = block_model("resistor_powered")
    for face in opened[0]["cubes"][-1]["uv"].values():
        face["material_instance"] = "lamp"
    for name, bones in (("resistor", closed), ("resistor_open", opened)):
        check_size(bones)
        pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", bones, (16, 16))
    textures["lamp"] = textures["resistor"]

    def looks(redstone):
        return materials(pack, {**textures, "redstone": redstone}, "opaque", glowing=("lamp",))

    pack.block("resistor", {
        "geometry": "geometry.quality_of_life.resistor", "material_instances": looks(textures["redstone"]),
        "collision_box": [{"min": [2, 0, 4], "max": [14, 5, 12]}], "selection_box": {"origin": [-8, 0, -8], "size": [16, 6, 16]},
        "destructible_by_mining": {"base_time_to_destroy": 0.5}, "destructible_by_explosion": {"explosion_resistance": 0.5},
        "tags": ["minecraft:is_pickaxe_item_destructible"],
        "light_dampening": 0, "map_color": "#D87F33",
        "neighbor_change": {"neighbor_directions": ["north", "south", "east", "west"]}, "redstone_consumer": {"min_power": 0},
        full("resistor"): {},
    }, states={"axis": ["x", "z"], "open": [False, True], "powered": [False, True]}, permutations=[
        (state("open"), {"geometry": "geometry.quality_of_life.resistor_open", "light_emission": 4}),
        (state("powered"), {"material_instances": looks(powered["redstone"])}),
        (f"{state('axis')} == 'z'", {"transformation": {"rotation": [0, 90, 0]}}),
    ], category="items", sound="copper")
    # An experiment, see tests/signals.js
    quiet = {"redstone_conductor": False, "allows_wire_to_step_down": False}
    for letter, parts, states in (("a", {"redstone_consumer": {"min_power": 0}}, True), ("b", {"redstone_consumer": {"min_power": 1}}, True), ("c", {"redstone_consumer": {"min_power": 0, "propagates_power": False}}, True),
                                  ("d", {"redstone_consumer": {"min_power": 0}, "redstone_conductivity": quiet}, True), ("e", {"redstone_consumer": {"min_power": 1, "propagates_power": False}, "redstone_conductivity": quiet}, True),
                                  ("f", {"redstone_consumer": {"min_power": 0}}, False), ("g", {"redstone_consumer": {"min_power": 1, "propagates_power": False}, "redstone_conductivity": quiet}, False)):
        pack.block(f"test_{letter}", {"material_instances": {"*": {"texture": "stone"}}, "geometry": "minecraft:geometry.full_block", **parts}, states={"open": [False, True]} if states else None, name=f"Test {letter}", hidden=True)
    pack.item("resistor", {"block_placer": {"block": full("resistor"), "replace_block_item": True}}, category="items", name=pack.java_name("block", "resistor"))


# lightning ball

def build_ball(pack):
    pack.item("lightning_ball", {"max_stack_size": 16, "throwable": {"do_swing_animation": True}, "projectile": {"projectile_entity": full("lightning_ball")}}, category="equipment")
    pack.behavior("entities/lightning_ball.json", {"format_version": "1.26.70", "minecraft:entity": {
        "description": {"identifier": full("lightning_ball"), "is_spawnable": False, "is_summonable": True, "spawn_category": "misc"},
        "components": {
            "minecraft:type_family": {"family": ["projectile", "lightning_ball"]}, "minecraft:collision_box": {"width": 0.25, "height": 0.25}, "minecraft:physics": {},
            "minecraft:conditional_bandwidth_optimization": {"default_values": {"max_dropped_ticks": 7, "max_optimized_distance": 100.0, "use_motion_prediction_hints": True}},
            "minecraft:pushable_by_entity": {}, "minecraft:pushable_by_block": {},
            "minecraft:projectile": {"anchor": "eye_height", "offset": [0, -0.1, 0], "gravity": 0.03, "power": 1.5, "uncertainty_base": 1, "shoot_sound": "bow", "on_hit": {"stick_in_ground": {"shake_time": 0}}},
        }}})
    pack.name(f"entity.{full('lightning_ball')}.name", pack.java_name("entity", "lightning_ball"))
    source = Image.open(JAVA / "textures/item/lightning_ball.png").convert("RGBA")
    size = source.width
    textures = {}
    for i in range(source.height // size):
        frame = source.crop((0, i * size, size, (i + 1) * size))
        # With this material, the less solid a pixel is, the more it shines by itself
        frame.putalpha(frame.getchannel("A").point(lambda alpha: 8 if alpha else 0))
        textures[f"frame_{i}"] = pack.image(f"entity/lightning_ball_{i}", frame)
    pack.resource("entity/lightning_ball.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full("lightning_ball"), "materials": {"default": "entity_emissive_alpha"}, "textures": {"default": textures["frame_0"], **textures},
        "geometry": {"default": "geometry.item_sprite"}, "render_controllers": ["controller.render.quality_of_life.lightning_ball"],
        "particle_effects": {"arcs": full("ball_arcs")},
        "animations": {"flying": f"animation.{NS}.lightning_ball", "arcs": "controller.animation.quality_of_life.lightning_ball"}, "scripts": {"animate": ["flying", "arcs"]},
    }}})
    # Unlike the projectiles of the game it is turned the way it flies, so that has to be undone before it can face the camera
    pack.resource("animations/lightning_ball.animation.json", {"format_version": "1.10.0", "animations": {f"animation.{NS}.lightning_ball": {
        "loop": True, "bones": {"body": {"rotation": ["q.camera_rotation(0)", "q.camera_rotation(1) - q.body_y_rotation", 0]}}}}})
    # It starts so close to the eyes of the thrower that it would cover a large part of the view
    pack.resource("render_controllers/lightning_ball.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {"controller.render.quality_of_life.lightning_ball": {
        "arrays": {"textures": {"Array.frames": [f"Texture.{name}" for name in textures]}}, "geometry": "Geometry.default", "materials": [{"*": "Material.default"}],
        "textures": ["Array.frames[math.mod(math.floor(q.life_time * 10), 8)]"], "part_visibility": [{"*": "q.life_time > 0.07"}], "filter_lighting": True, **NEVER_RED}}})
    pack.resource("animation_controllers/lightning_ball.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {"controller.animation.quality_of_life.lightning_ball": {
        "initial_state": "new", "states": {"new": {"transitions": [{"flying": "q.life_time > 0.1"}]}, "flying": {"particle_effects": [{"effect": "arcs"}]}}}}})


def build_recipes(pack):
    pack.shaped("copper_wire", ["NNN"], {"N": "copper_nugget"}, "copper_wire", 3)
    pack.shapeless("resistor", [full("copper_wire"), "redstone", "gold_nugget"], "resistor", unlock=BY_WIRE)
    pack.shapeless("battery", ["gold_ingot"] * 4 + ["copper_ingot"] * 4 + ["hopper"], "battery", unlock=BY_WIRE)
    # Java takes any copper blocks. Bedrock has no name for all of them together, so there is a recipe for each kind. Only those who have an unusual kind see its recipe in the recipe book.
    for copper in COPPER:
        usual = copper == "copper_block"
        pack.shaped("tesla_coil" if usual else f"tesla_coil_{copper}", [" I ", "IDI", "CCC"], {"I": "iron_ingot", "D": "diamond", "C": copper}, "tesla_coil", unlock=BY_WIRE if usual else [{"item": f"minecraft:{copper}"}])
