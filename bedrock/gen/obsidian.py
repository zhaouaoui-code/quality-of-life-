"""Everything that is made of obsidian chips: the chipper, the block that gets smaller, the shuriken and their pouch."""
import json

from .lib import JAVA, block_model, full

# Which chip takes each of the 4x4x4 pieces of the block: along x, then z, then up. The same list as in ChippedObsidianBlock.java, its models come from it too.
PIECES = "bbbabccaccca8cc566b46cca8caa885526642c77899733512244297439713311"
STAGES = 11
MIN_CHIPS = 9
BUNDLES = ["bundle"] + [f"{color}_bundle" for color in (
    "white", "orange", "magenta", "light_blue", "yellow", "lime", "pink", "gray", "light_gray", "cyan", "purple", "blue", "brown", "green", "red", "black")]


def build(pack):
    chips_and_chipper(pack)
    chipped_obsidian(pack)
    shuriken_item(pack)
    shuriken_entity(pack)
    throwing(pack)
    pouch(pack)
    splinters(pack)
    trying(pack)
    try_pouches(pack)


def chips_and_chipper(pack):
    pack.item("obsidian_chip")
    pack.item("obsidian_chipper", {
        "max_stack_size": 1, "hand_equipped": True, "durability": {"max_durability": 250}, "enchantable": {"slot": "flintsteel", "value": 1},
        "repairable": {"repair_items": [{"items": ["minecraft:iron_ingot"], "repair_amount": "q.max_durability * 0.25"}]},
        "interact_button": "action.quality_of_life.chip", "quality_of_life:chipper": {},
    }, category="equipment")
    pack.name("action.quality_of_life.chip", "Chip")
    pack.shaped("obsidian_chipper", ["I", "B"], {"I": "iron_ingot", "B": "blaze_rod"}, "obsidian_chipper")


def remaining_boxes(chips):
    """The part of the block that is left, as a few boxes."""
    left = {(i % 4, i // 16, i // 4 % 4) for i, digit in enumerate(PIECES) if int(digit, 16) > chips}
    todo, boxes = set(left), []
    sizes = [(w, h, d) for w in range(1, 5) for h in range(1, 5) for d in range(1, 5)]
    while todo:
        best = (0, None, None)
        for x, y, z in sorted(todo):
            for w, h, d in sizes:
                pieces = {(x + a, y + b, z + c) for a in range(w) for b in range(h) for c in range(d)}
                if pieces <= left and len(pieces & todo) > best[0]:
                    best = (len(pieces & todo), pieces, ((x, y, z), (x + w, y + h, z + d)))
        todo -= best[1]
        boxes.append({"min": [n * 4 for n in best[2][0]], "max": [n * 4 for n in best[2][1]]})
    return boxes


def chipped_obsidian(pack):
    permutations = []
    cut = pack.block_texture("chipped_obsidian")
    for chips in range(1, STAGES + 1):
        name = f"chipped_obsidian_{chips}"
        bones, _ = block_model(name)
        pack.geometry(f"blocks/{name}", f"quality_of_life.{name}", bones, (16, 16))
        parts = {"geometry": f"geometry.quality_of_life.{name}", "collision_box": remaining_boxes(chips)}
        if chips < MIN_CHIPS:
            parts["loot"] = f"loot_tables/blocks/{name}.json"
            pack.behavior(parts["loot"], {"pools": [{
                "rolls": 1,
                "conditions": [{"condition": "match_tool", "minecraft:match_tool_filter_all": ["minecraft:is_pickaxe"],
                                "minecraft:match_tool_filter_any": ["minecraft:diamond_tier", "minecraft:netherite_tier"]}],
                "entries": [{"type": "item", "name": full("obsidian_chip"), "functions": [{"function": "set_count", "count": MIN_CHIPS - chips}]}],
            }]})
        permutations.append((f"q.block_state('{full('chips')}') == {chips}", parts))
    pack.behavior("loot_tables/blocks/chipped_obsidian_nothing.json", {"pools": []})
    pack.block("chipped_obsidian", {
        "geometry": "geometry.quality_of_life.chipped_obsidian_1",
        "material_instances": {"*": {"texture": "obsidian"}, "all": {"texture": "obsidian"}, "cut": {"texture": cut}},
        "selection_box": True,
        "collision_box": True,
        "light_dampening": 0,
        "destructible_by_mining": {"base_time_to_destroy": 35},
        "destructible_by_explosion": {"explosion_resistance": 1200},
        "movable": {"movement_type": "immovable"},
        "map_color": "#000000",
        "loot": "loot_tables/blocks/chipped_obsidian_nothing.json",
        "tags": ["minecraft:is_pickaxe_item_destructible", "minecraft:diamond_tier_destructible"],
    }, states={"chips": {"values": {"min": 1, "max": STAGES}}}, permutations=permutations, sound="stone", hidden=True)


def shuriken_item(pack):
    cooldown = {"category": "quality_of_life_shuriken", "duration": 1.5}
    pack.item("obsidian_shuriken", {
        "max_stack_size": 3, "cooldown": cooldown, "interact_button": "action.quality_of_life.throw", "storage_weight_modifier": {"weight_in_storage_item": 4},
        "quality_of_life:shuriken": {},
    }, category="equipment")
    pack.name("action.quality_of_life.throw", "Throw")
    pack.shapeless("obsidian_shuriken", [full("obsidian_chip")] * 3, "obsidian_shuriken")
    pack.resource("attachables/obsidian_shuriken.json", {
        "format_version": "1.10.0",
        "minecraft:attachable": {"description": {
            "identifier": full("obsidian_shuriken"),
            "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
            "textures": {"default": pack.texture("item/obsidian_shuriken_3d"), "enchanted": "textures/misc/enchanted_item_glint"},
            "geometry": {"default": "geometry.quality_of_life.held_shuriken"},
            "animations": {"first_person": "animation.quality_of_life.held_shuriken.first_person", "third_person": "animation.quality_of_life.held_shuriken.third_person"},
            "scripts": {"animate": [{"first_person": "c.is_first_person"}, {"third_person": "!c.is_first_person"}]},
            "render_controllers": ["controller.render.item_default"],
        }},
    })


def star(pivot=(0, 0, 0)):
    """The cubes of the shuriken with its middle at a place. It stands upright, and faces north."""
    model = json.loads((JAVA / "models/item/obsidian_shuriken_3d.json").read_text())
    cubes = []
    for element in model["elements"]:
        a, b = element["from"], element["to"]
        faces = {}
        for side, face in element["faces"].items():
            u1, v1, u2, v2 = face["uv"]
            if side in ("up", "down"):
                u1, v1, u2, v2 = u2, v2, u1, v1
            faces[side] = {"uv": [u1, v1], "uv_size": [u2 - u1, v2 - v1]}
        cubes.append({"origin": [8 - b[0] + pivot[0], a[1] - 8 + pivot[1], a[2] - 8 + pivot[2]], "size": [b[i] - a[i] for i in range(3)], "uv": faces})
    return cubes


def shuriken_entity(pack):
    name = full("obsidian_shuriken")
    pack.name(f"entity.{name}.name", pack.java_name("entity", "obsidian_shuriken"))
    pack.behavior("entities/obsidian_shuriken.json", {
        "format_version": "1.26.70",
        "minecraft:entity": {
            "description": {
                "identifier": name, "is_spawnable": False, "is_summonable": True,
                "properties": {full("stuck"): {"type": "bool", "default": False, "client_sync": True},
                               full("gleams"): {"type": "bool", "default": False, "client_sync": True}},
            },
            "components": {
                "minecraft:type_family": {"family": ["projectile", "obsidian_shuriken"]},
                "minecraft:collision_box": {"width": 0.5, "height": 0.5},
                "minecraft:physics": {},
                "minecraft:pushable_by_block": {},
                "minecraft:conditional_bandwidth_optimization": {
                    "default_values": {"max_optimized_distance": 80, "max_dropped_ticks": 7, "use_motion_prediction_hints": True}},
                "minecraft:projectile": {
                    "anchor": "eye_height", "offset": [0, -0.1, 0], "power": 1.75, "gravity": 0.05, "inertia": 0.99, "liquid_inertia": 0.6, "uncertainty_base": 0,
                    "hit_ground_sound": "item.trident.hit_ground", "hit_sound": "item.trident.hit",
                    "on_hit": {
                        "impact_damage": {"damage": {"min": 7, "max": 7}, "knockback": True, "destroy_on_hit": False},
                        "stick_in_ground": {"shake_time": 0.35},
                    },
                },
            },
            "component_groups": {},
            "events": {},
        },
    })
    pack.geometry("entity/obsidian_shuriken", "quality_of_life.obsidian_shuriken", [
        {"name": "aim", "pivot": [0, 2, 0]},
        {"name": "lean", "parent": "aim", "pivot": [0, 2, 0]},
        {"name": "flat", "parent": "lean", "pivot": [0, 2, 0]},
        {"name": "star", "parent": "flat", "pivot": [0, 2, 0], "cubes": star((0, 2, 0))},
    ], (16, 16), visible=(2, 2, (0, 0, 0)))
    pack.geometry("entity/held_shuriken", "quality_of_life.held_shuriken", [
        {"name": "rightitem", "pivot": [0, 0, 0], "binding": "q.item_slot_to_bone_name(c.item_slot)"},
        {"name": "star", "parent": "rightitem", "pivot": [0, 0, 0], "cubes": star()},
    ], (16, 16), visible=(2, 2, (0, 0, 0)))
    pack.resource("animations/obsidian_shuriken.animation.json", {"format_version": "1.10.0", "animations": {
        # It leans 25 degrees to one side and turns 50 degrees per tick around its middle. After hitting something it wobbles a little.
        "animation.quality_of_life.obsidian_shuriken.fly": {"loop": True, "bones": {
            "aim": {"rotation": [0, "-q.target_y_rotation - 90", 0]},
            "lean": {"rotation": [0, 0, "q.target_x_rotation + 25 - v.wobble"]},
            "flat": {"rotation": [65, 0, 0], "scale": 0.7},
            "star": {"rotation": [0, 0, "v.spin"]},
        }},
        "animation.quality_of_life.held_shuriken.first_person": {"loop": True, "bones": {"star": {"position": [0, 0, 0], "rotation": [0, 0, 0], "scale": 0.6}}},
        "animation.quality_of_life.held_shuriken.third_person": {"loop": True, "bones": {"star": {"position": [0, 0, 0], "rotation": [0, 0, 0], "scale": 0.5}}},
    }})
    pack.resource("render_controllers/obsidian_shuriken.render_controllers.json", {"format_version": "1.10.0", "render_controllers": {
        "controller.render.quality_of_life.obsidian_shuriken": {
            "geometry": "Geometry.default",
            "materials": [{"*": f"q.property('{full('gleams')}') ? Material.gleaming : Material.default"}],
            "textures": ["Texture.default", "Texture.gleam"],
        },
    }})
    pack.resource("entity/obsidian_shuriken.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": name,
        "materials": {"default": "entity_alphatest", "gleaming": "entity_alphatest_glint"},
        "textures": {"default": pack.texture("item/obsidian_shuriken_3d"), "gleam": "textures/misc/enchanted_item_glint"},
        "geometry": {"default": "geometry.quality_of_life.obsidian_shuriken"},
        "animations": {"fly": "animation.quality_of_life.obsidian_shuriken.fly"},
        "scripts": {
            "initialize": ["v.spin = 0;", "v.wobble = 0;"],
            "pre_animation": [
                f"v.spin = q.property('{full('stuck')}') ? v.spin : math.mod(v.spin + 1000 * q.delta_time, 360);",
                "v.shake = q.shake_time - q.frame_alpha;",
                "v.wobble = v.shake > 0 ? -math.sin(v.shake * 172) * v.shake * 1.5 : 0;",
            ],
            "animate": ["fly"],
        },
        "render_controllers": ["controller.render.quality_of_life.obsidian_shuriken"],
    }}})


def trying(pack):
    for name, size in (("try_big", 0.5), ("try_middle", 0.25), ("try_small", 0.1)):
        pack.behavior(f"entities/{name}.json", {"format_version": "1.26.70", "minecraft:entity": {
            "description": {"identifier": full(name), "is_spawnable": False, "is_summonable": True},
            "components": {"minecraft:collision_box": {"width": size, "height": size}, "minecraft:physics": {}, "minecraft:projectile": {
                "gravity": 0.0, "power": 1.75, "on_hit": {"impact_damage": {"damage": {"min": 7, "max": 7}, "destroy_on_hit": False}, "stick_in_ground": {"shake_time": 0.35}}}},
        }})


def try_pouches(pack):
    shuriken = full("obsidian_shuriken")
    both = {"storage_weight_limit": {"max_weight_limit": 64}, "bundle_interaction": {"num_viewable_slots": 12}, "max_stack_size": 1}
    for letter, components in {
        "a": {**both, "storage_item": {"max_slots": 16, "allow_nested_storage_items": False}},
        "b": {**both, "storage_item": {"max_slots": 64, "allow_nested_storage_items": False, "allowed_items": [shuriken]}},
        "c": {**both, "storage_item": {"max_slots": 16, "allow_nested_storage_items": False, "allowed_items": [shuriken, "minecraft:air"]}},
        "d": {**both, "storage_item": {"max_slots": 64, "allow_nested_storage_items": True, "banned_items": ["minecraft:shulker_box"]}},
        "e": {**both, "storage_item": {"max_slots": 16, "allow_nested_storage_items": False, "allowed_items": [shuriken, ""]}},
        "f": {**both, "storage_item": {"max_slots": 16, "allow_nested_storage_items": False}, "enchantable": {"slot": "bow", "value": 1}, "cooldown": {"category": "quality_of_life_shuriken", "duration": 1.5}, "quality_of_life:pouch": {}},
    }.items():
        pack.item(f"try_pouch_{letter}", components, icon=pack.icon("shuriken_pouch"), name="Trying", hidden=True)
    for letter, version in (("g", "1.21.80"), ("h", "1.26.70")):
        pack.behavior(f"items/try_pouch_{letter}.json", {"format_version": version, "minecraft:item": {"description": {"identifier": full(f"try_pouch_{letter}")}, "components": {
            "minecraft:icon": {"textures": {"default": "bundle", "bundle_open_back": "bundle_open_back", "bundle_open_front": "bundle_open_front"}}, "minecraft:max_stack_size": 1,
            "minecraft:storage_item": {"max_slots": 64, "allow_nested_storage_items": True, "banned_items": ["minecraft:shulker_box", "minecraft:undyed_shulker_box"]},
            "minecraft:storage_weight_limit": {"max_weight_limit": 64}, "minecraft:storage_weight_modifier": {"weight_in_storage_item": 4}, "minecraft:bundle_interaction": {"num_viewable_slots": 12}}}})


def throwing(pack):
    """The arm moves like for a blow. Without this it would stay still, because only the items of the game move it."""
    time = "math.min(q.anim_time / 0.3, 1)"
    blow = f"math.sin((1 - math.pow(1 - {time}, 4)) * 180)"
    there_and_back = f"math.sin({time} * 180)"

    def either(first_person, third_person):
        return f"v.is_first_person ? ({first_person}) : ({third_person})"

    pack.resource("animations/throw.animation.json", {"format_version": "1.10.0", "animations": {
        "animation.quality_of_life.throw": {"animation_length": 0.3, "bones": {
            "rightarm": {"rotation": [either("0", f"-({blow} * 1.2 + {there_and_back}) * 30"), either("0", f"{blow} * 30"), 0]},
            "rightitem": {"position": [either(f"{there_and_back} * -5", "0"), either(f"{there_and_back} * 4", "0"), either(f"{there_and_back} * -2", "0")],
                          "rotation": [either(f"{blow} * -25", "0"), either(f"{blow} * -15", "0"), 0]}}},
    }})


def pouch(pack):
    """Two items, because the icon shows whether there are any in it."""
    for name, hidden in (("shuriken_pouch", False), ("shuriken_pouch_filled", True)):
        pack.item(name, {
            "max_stack_size": 1, "cooldown": {"category": "quality_of_life_shuriken", "duration": 1.5}, "interact_button": "action.quality_of_life.throw",
            "enchantable": {"slot": "bow", "value": 1},
            "storage_item": {"max_slots": 16, "allow_nested_storage_items": False, "allowed_items": [full("obsidian_shuriken")]},
            "storage_weight_limit": {"max_weight_limit": 64},
            "bundle_interaction": {"num_viewable_slots": 12},
            "quality_of_life:pouch": {},
        }, category="equipment", name=pack.java_name("item", "shuriken_pouch"), hidden=hidden)
    for bundle in BUNDLES:
        pack.shaped("shuriken_pouch" if bundle == "bundle" else f"shuriken_pouch_from_{bundle}", [" I ", "IBI", " I "],
                    {"I": "iron_ingot", "B": bundle}, "shuriken_pouch")


def splinters(pack):
    """Little pieces of obsidian that fly around."""
    pack.resource("particles/obsidian_splinters.json", {"format_version": "1.10.0", "particle_effect": {
        "description": {"identifier": full("obsidian_splinters"), "basic_render_parameters": {"material": "particles_alpha", "texture": "textures/blocks/obsidian"}},
        "components": {
            "minecraft:emitter_rate_instant": {"num_particles": "v.amount"},
            "minecraft:emitter_lifetime_once": {"active_time": 0.1},
            "minecraft:emitter_shape_sphere": {"radius": "v.spread", "direction": "outwards"},
            "minecraft:particle_initial_speed": "math.random(0.4, 1.8)",
            "minecraft:particle_motion_dynamic": {"linear_acceleration": [0, -8, 0], "linear_drag_coefficient": 0.8},
            "minecraft:particle_motion_collision": {"collision_radius": 0.05, "collision_drag": 10},
            "minecraft:particle_lifetime_expression": {"max_lifetime": "math.random(0.25, 1)"},
            "minecraft:particle_appearance_billboard": {
                "size": ["0.03 + 0.04 * v.particle_random_1", "0.03 + 0.04 * v.particle_random_1"], "facing_camera_mode": "rotate_xyz",
                "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(v.particle_random_2 * 13)", "math.floor(v.particle_random_3 * 13)"], "uv_size": [4, 4]}},
            "minecraft:particle_appearance_lighting": {},
        },
    }})
