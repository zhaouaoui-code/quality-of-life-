"""Walking saplings: fourteen kinds, each with the model and the textures of the Java mod. What they do with food is in scripts/saplingers."""
import re
from itertools import combinations

from gen.lib import NS, ROOT, Model, full

MODEL = ROOT / "src/main/java/qualityoflife/client/SaplingerModel.java"
KINDS = ["oak", "birch", "spruce", "jungle", "dark_oak", "cherry", "pale_oak", "poplar", "mangrove", "acacia", "coffee", "crimson", "warped", "chorus"]
# What they eat, and what they drop
TREATS = {"crimson": ["crimson_fungus", "warped_fungus"], "warped": ["crimson_fungus", "warped_fungus"], "chorus": ["chorus_fruit"]}
DROPS = {"mangrove": "mangrove_propagule", "coffee": full("coffee_sapling"), "crimson": "crimson_fungus", "warped": "warped_fungus", "chorus": "chorus_fruit"}
FEET_TOP = 22
# Sides of boxes that are less than this apart would flicker
APART = .005


def build(pack):
    shapes, growth = read_shapes(), read_growth()
    animation(pack)
    for kind in KINDS:
        name = f"{kind}_saplinger"
        behavior(pack, kind, name)
        looks(pack, kind, name, shapes[kind], growth)
    for message in ("no_room", "needs_square", "ground.sapling", "ground.mangrove", "ground.crimson", "ground.warped", "ground.chorus"):
        pack.name(f"saplinger.{NS}.{message}", pack.java_names[f"saplinger.{NS}.{message}"])


def behavior(pack, kind, name):
    treats = TREATS.get(kind, ["carrot"])
    drop = DROPS.get(kind, f"{kind}_sapling")
    pack.behavior(f"loot_tables/quality_of_life/entities/{name}.json", {"pools": [{"rolls": 1, "entries": [{
        "type": "item", "name": drop if ":" in drop else f"minecraft:{drop}", "weight": 1,
        "functions": [{"function": "set_count", "count": 1}, {"function": "looting_enchant", "count": {"min": 0, "max": 1}}]}]}]})
    pack.behavior(f"entities/{name}.json", {
        "format_version": "1.26.10",
        "minecraft:entity": {
            "description": {"identifier": full(name), "is_spawnable": True, "is_summonable": True},
            "components": {
                "minecraft:type_family": {"family": ["saplinger", "mob"]},
                "minecraft:collision_box": {"width": 0.6, "height": 1.2},
                "minecraft:health": {"value": 8, "max": 8},
                "minecraft:movement": {"value": 0.2},
                "minecraft:movement.basic": {},
                "minecraft:jump.static": {},
                "minecraft:can_climb": {},
                "minecraft:navigation.walk": {"can_path_over_water": True, "avoid_water": True, "avoid_damage_blocks": True},
                "minecraft:breathable": {"total_supply": 15, "suffocate_time": 0},
                "minecraft:hurt_on_condition": {"damage_conditions": [
                    {"filters": {"test": "in_lava", "subject": "self", "operator": "==", "value": True}, "cause": "lava", "damage_per_tick": 4}]},
                "minecraft:physics": {},
                "minecraft:pushable_by_entity": {},
                "minecraft:pushable_by_block": {},
                "minecraft:nameable": {},
                "minecraft:leashable": {},
                "minecraft:balloonable": {},
                "minecraft:persistent": {},
                "minecraft:is_hidden_when_invisible": {},
                "minecraft:conditional_bandwidth_optimization": {},
                "minecraft:loot": {"table": f"loot_tables/quality_of_life/entities/{name}.json"},
                # The script does the rest. Somebody who sneaks lets go of its lead instead.
                "minecraft:interact": {"interactions": [{
                    "on_interact": {"event": "quality_of_life:fed", "target": "self", "filters": {"all_of": [
                        {"test": "is_family", "subject": "other", "value": "player"},
                        {"any_of": [{"test": "has_equipment", "subject": "other", "domain": "hand", "value": treat} for treat in treats]},
                        {"none_of": [{"all_of": [{"test": "is_sneaking", "subject": "other", "value": True}, {"test": "is_leashed_to", "subject": "other", "value": True}]}]}]}},
                    "use_item": False, "swing": True, "interact_text": "action.interact.feed"}]},
                "minecraft:behavior.float": {"priority": 0},
                "minecraft:behavior.panic": {"priority": 1, "speed_multiplier": 1.5},
                "minecraft:behavior.tempt": {"priority": 2, "speed_multiplier": 1.1, "within_radius": 10, "items": treats},
                "minecraft:behavior.random_stroll": {"priority": 3, "speed_multiplier": 1.0},
                "minecraft:behavior.look_at_player": {"priority": 4, "look_distance": 6, "probability": 0.02},
                "minecraft:behavior.random_look_around": {"priority": 5},
            },
            "events": {"quality_of_life:fed": {}},
        },
    })


def looks(pack, kind, name, shape, growth):
    model(pack, name, shape, growth)
    pack.resource(f"entity/{name}.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full(name),
        "materials": {"default": "entity_alphatest"},
        "textures": {"default": pack.texture(f"entity/saplinger/{kind}")},
        "geometry": {"default": f"geometry.{NS}.{name}"},
        "animations": {"move": f"animation.{NS}.saplinger.move"},
        "scripts": {"pre_animation": ["variable.swing = query.modified_distance_moved * 51.566;", "variable.amount = math.min(query.modified_move_speed, 1.0);"],
                    "animate": ["move"]},
        "render_controllers": ["controller.render.default"],
        "spawn_egg": {"texture": pack.icon(f"{name}_spawn_egg")},
    }}})
    pack.entity_sounds(name, {"hurt": "hit.azalea_leaves", "death": "dig.azalea_leaves"})
    pack.name(f"entity.{full(name)}.name", pack.java_name("entity", name))
    pack.name(f"item.spawn_egg.entity.{full(name)}.name", pack.java_name("item", f"{name}_spawn_egg"))


def read_shapes():
    """The boxes of every kind, from the code of the Java model."""
    text = MODEL.read_text()
    shapes = {}
    for kind, head, body in re.findall(r"case (\w+) -> new Shape\(([\d, ]+), List\.of\((.*?)\)\)[;\n]", text[text.index("return switch"):], re.S):
        boxes = [tuple(map(int, numbers.split(","))) for numbers in re.findall(r"box\(([-\d, ]+)\)?", body)]
        shapes[kind.lower()] = (tuple(map(int, head.split(","))), boxes)
    if sorted(shapes) != sorted(KINDS) or any(len(box) != 8 for _, boxes in shapes.values() for box in boxes):
        raise ValueError("the Java model of the saplingers looks different now")
    return shapes


def read_growth():
    """How much larger each box of leaves is than the one before."""
    found = re.search(r"larger \+= ([\d.]+)F;", MODEL.read_text())
    if not found:
        raise ValueError("the Java model of the saplingers looks different now")
    return float(found[1])


def model(pack, name, shape, growth):
    """A trunk with a face and two little feet, and leaves in the shape of the sapling it is."""
    (height, width, u, v), leaves = shape
    top = (0, FEET_TOP - height, 0)
    foot = [(0, 0, -1, 0, -1.5, 2, 2, 3)]
    trunk = (u, v, -width / 2, 0, -width / 2, width, height, width)
    leaves = [(*box, {"inflate": round(growth * number, 3)}) for number, box in enumerate(leaves, 1)]
    for one, other in combinations([trunk, *leaves], 2):
        if flicker(one, other):
            raise ValueError(f"two sides of the {name} are in the same place: {one} and {other}")
    made = Model()
    made.part("trunk", at=top, boxes=[trunk])
    made.part("leaves", at=top, boxes=leaves)
    made.part("left_foot", at=(1.4, FEET_TOP, 0), boxes=foot)
    made.part("right_foot", at=(-1.4, FEET_TOP, 0), boxes=foot)
    pack.geometry(f"entity/{name}", f"{NS}.{name}", made.bones(), (64, 128), visible=(2, 2.5, (0, 1, 0)))


def flicker(one, other):
    """Whether two boxes have sides in the same place."""
    def reach(box):
        grow = box[8]["inflate"] if len(box) > 8 else 0
        return [(box[2 + axis] - grow, box[2 + axis] + box[5 + axis] + grow) for axis in range(3)]

    ones, others = reach(one), reach(other)
    shared = [min(a[1], b[1]) - max(a[0], b[0]) for a, b in zip(ones, others)]
    return any(any(abs(side - beside) < APART for side in ones[axis] for beside in others[axis]) and all(shared[i] > .5 for i in range(3) if i != axis) for axis in range(3))


def animation(pack):
    """The feet step, and the leaves sway with them and a little all the time. Angles of the Java mod in degrees."""
    pack.resource("animations/saplinger.animation.json", {"format_version": "1.8.0", "animations": {f"animation.{NS}.saplinger.move": {
        "loop": True,
        "bones": {
            "left_foot": {"rotation": ["math.cos(variable.swing) * 68.755 * variable.amount", 0, 0]},
            "right_foot": {"rotation": ["-math.cos(variable.swing) * 68.755 * variable.amount", 0, 0]},
            "leaves": {"rotation": [0, 0, "math.sin(variable.swing) * 5.73 * variable.amount + math.sin(query.life_time * 57.296) * 1.719"]},
        },
    }}})
