"""Ore gremlins and ore jocks: their looks, behavior, drops and eggs, and the light that follows them.

What they are made of (boxes and numbers) is read from the code of the Java mod, so that both always look the same.
"""
import math
import re

import numpy as np
from PIL import Image

from .lib import FORMAT, JAVA, NS, ROOT, Model, full

CODE = ROOT / "src/main/java/qualityoflife"
NUMBER = r"(-?[\d.]+)"
# Home.CAVES, health, experience, sounds
KIND = re.compile(r"^\t([A-Z_]+)\(Home\.(\w+), (\d+), (\d+), SoundType\.(\w+)", re.M)
SOUNDS = {"STONE": "stone", "AMETHYST": "amethyst_block", "NETHER_GOLD_ORE": "nether_gold_ore", "NETHER_ORE": "nether_gold_ore", "ANCIENT_DEBRIS": "ancient_debris"}
DROPS = {
    "coal": ("coal", 2, 2), "copper": ("raw_copper", 2, 2), "iron": ("raw_iron", 1, 2), "gold": ("raw_gold", 1, 2), "redstone": ("redstone", 1, 2), "lapis": ("lapis_lazuli", 1, 2),
    "emerald": ("emerald", 1, 2), "diamond": ("diamond", 1, 2), "amethyst": ("amethyst_shard", 1, 2), "nether_gold": ("gold_nugget", 1, 9), "nether_quartz": ("quartz", 1, 2),
    "ancient_debris": ("ancient_debris", 1, 2), "purest_iron": (full("purest_iron_nugget"), 3, 6),
}
JOCK_DROPS = {
    "ore_jock": [(name, 1, 1, 1) for name in ("raw_copper", "raw_iron", "raw_gold", "redstone", "lapis_lazuli", "emerald", "diamond", "amethyst_shard")],
    "nether_ore_jock": [("quartz", 1, 1, 9), ("gold_nugget", 2, 6, 9), ("ancient_debris", 1, 1, 2)],
}
LAVA_HURTS = {"damage_conditions": [{"filters": {"test": "in_lava", "subject": "self", "operator": "==", "value": True}, "cause": "lava", "damage_per_tick": 4}]}


def build(pack):
    build_glow(pack)
    build_shared_looks(pack)
    kinds = KIND.findall((CODE / "gremlin/GremlinType.java").read_text())
    if len(kinds) != len(DROPS):
        raise ValueError("can't read the kinds of gremlins")
    shapes = read_shapes(CODE / "client/GremlinShapes.java")
    for kind, home, health, experience, sounds in kinds:
        build_gremlin(pack, kind.lower(), home, int(health), int(experience), SOUNDS[sounds], shapes[kind])
    shapes = read_shapes(CODE / "client/JockShapes.java")
    build_jock(pack, "ore_jock", "stone", shapes["OVERWORLD"])
    build_jock(pack, "nether_ore_jock", "nether_gold_ore", shapes["NETHER"])


def read_shapes(file):
    """Kind -> name of a part -> (numbers of the part, boxes)."""
    kinds = {}
    for names, body in re.findall(r"case ([\w, ]+) -> \{(.*?)\n\t\t\t\}", file.read_text(), re.S):
        parts = {}
        for part, text in re.findall(r'parts\.put\("([^"]+)", part\((.*?)\)\);', body, re.S):
            place, *boxes = re.split(r",\s*box\(", text)
            parts[part] = ([float(n) for n in re.findall(NUMBER, place)], [[float(n) for n in re.findall(NUMBER, box)] for box in boxes])
        for name in names.split(", "):
            kinds[name] = parts
    return kinds


def shape(pack, name, parts, size, visible):
    model = Model()
    for path, ((x, y, z, *turn), boxes) in parts.items():
        parent, _, part = path.rpartition("/")
        model.part(part, parent.rpartition("/")[2] or None, at=(x, y, z), turn=[math.radians(t) for t in turn],
                   boxes=[(int(u), int(v), bx, by, bz, int(w), int(h), int(d)) for u, v, bx, by, bz, w, h, d in boxes])
    pack.geometry(f"entity/{name}", f"{NS}.{name}", model.bones(), (size, size), visible)


def shining(pack, name, glow):
    """One texture for both: the less solid a dot is, the more it shines by itself. In Java the glow is a picture of its own on top."""
    base = np.array(Image.open(JAVA / f"textures/entity/gremlin/{name}.png").convert("RGBA"), float)
    light = np.array(Image.open(JAVA / f"textures/entity/gremlin/{glow}_glow.png").convert("RGBA"), float)
    share = light[..., 3:] / 255 * (base[..., 3:] > 0)
    glowing = light[..., :3] * share
    color = glowing + base[..., :3] * (1 - share)
    solid = 1 - glowing.sum(2) / np.maximum(color.sum(2), 1)
    picture = np.dstack([color, np.where(base[..., 3] > 0, np.maximum(solid * 255, 3), 0)])
    picture[base[..., 3] == 0] = 0
    return pack.image(f"entity/gremlin/{name}", Image.fromarray(picture.round().astype("uint8"), "RGBA"))


def build_glow(pack):
    """Nothing but light. It is a block, because only blocks can give light."""
    pack.terrain[full("gremlin_glow")] = {"textures": pack.image("block/gremlin_glow", Image.new("RGBA", (16, 16)))}
    pack.behavior("loot_tables/quality_of_life/nothing.json", {"pools": []})
    pack.block("gremlin_glow", {
        "geometry": {"identifier": "minecraft:geometry.cross"},
        "material_instances": {"*": {"texture": full("gremlin_glow"), "render_method": "alpha_test"}},
        "light_emission": 5,
        "light_dampening": 0,
        "collision_box": False,
        "selection_box": False,
        "replaceable": {},
        "loot": "loot_tables/quality_of_life/nothing.json",
        "movable": {"movement_type": "popped"},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "destruction_particles": {"particle_count": 0},
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "broken"}]},
        "connection_rule": {"accepts_connections_from": "none"},
        "chest_obstruction": {"obstruction_rule": "never"},
        "precipitation_interactions": {"precipitation_behavior": "none"},
        "redstone_conductivity": {"redstone_conductor": False, "allows_wire_to_step_down": True},
        "tick": {"interval_range": [15, 20], "looping": True},
        full("gremlin_glow"): {},
    }, hidden=True)


def degrees(radians):
    return round(math.degrees(radians), 3)


def build_shared_looks(pack):
    # A walk of Java is an angle of 0.9 for each step of the walk, and time goes on by 1 for each of the 20 ticks of a second.
    step = f"math.cos(query.modified_distance_moved * {degrees(.9)}) * math.min(query.modified_move_speed, 1.0)"
    breath = f"math.sin(query.life_time * {degrees(.08 * 20)}) * {degrees(.05)}"
    pack.resource("animations/gremlin.animation.json", {"format_version": "1.8.0", "animations": {
        f"animation.{NS}.gremlin.move": {"loop": True, "bones": {
            "left_leg": {"rotation": [f"{step} * {degrees(1.1)}", 0, 0]},
            "right_leg": {"rotation": [f"{step} * {-degrees(1.1)}", 0, 0]},
            "left_arm": {"rotation": [f"{step} * {-degrees(.9)}", 0, f"-{degrees(.05)} - {breath}"]},
            "right_arm": {"rotation": [f"{step} * {degrees(.9)}", 0, f"{degrees(.05)} + {breath}"]},
        }},
    }})

    def smooth(value):
        return f"math.hermite_blend(math.clamp({value}, 0.0, 1.0))"

    # Both fists go up, down on its enemy, and back, in 12 ticks. The numbers are parts of that time: lifted at 0.2, down at 0.4, and on the way back from 0.6.
    length = .6
    lift = smooth(f"query.anim_time / {.2 * length:.3g}")
    hit = f"math.pow(math.clamp((query.anim_time - {.2 * length:.3g}) / {.2 * length:.3g}, 0.0, 1.0), 2.0)"
    back = smooth(f"(query.anim_time - {.6 * length:.3g}) / {.4 * length:.3g}")

    def swing(before, lifted, down):
        """What has to be added to the angle that the arm has without it."""
        return f"(1.0 - {back}) * (math.lerp(math.lerp({before}, {lifted}, {lift}), {down}, {hit}) - {before})"

    arms = {f"{side}_arm": {"rotation": [swing(f"variable.{side}_x", degrees(-2.7), degrees(-1.05)), 0, swing(f"variable.{side}_z", sign * degrees(.12), sign * degrees(.3))]}
            for side, sign in (("left", 1), ("right", -1))}
    pack.resource("animations/ore_jock.animation.json", {"format_version": "1.8.0", "animations": {
        f"animation.{NS}.ore_jock.move": {"loop": True, "bones": {
            "left_leg": {"rotation": [f"variable.step * {degrees(.8)}", 0, 0]},
            "right_leg": {"rotation": [f"variable.step * {-degrees(.8)}", 0, 0]},
            "body": {"rotation": [f"variable.amount * {degrees(.06)} + variable.breath * {degrees(.012)}", f"variable.step * {degrees(.12)}", f"variable.sway * {degrees(.07)}"]},
            "left_arm": {"rotation": ["variable.left_x", 0, "variable.left_z - variable.left_rest"]},
            "right_arm": {"rotation": ["variable.right_x", 0, "variable.right_z + variable.left_rest"]},
        }},
        f"animation.{NS}.ore_jock.smash": {"loop": False, "animation_length": length, "bones": {
            **arms,
            "body": {"rotation": [f"(1.0 - {back}) * math.lerp({degrees(-.12)} * {lift}, {degrees(.38)}, {hit})", 0, 0]},
        }},
    }})
    pack.resource("animation_controllers/ore_jock.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {
        f"controller.animation.{NS}.ore_jock.smash": {"initial_state": "default", "states": {
            "default": {"transitions": [{"smash": "variable.attack_time > 0.0"}]},
            "smash": {"animations": ["smash"], "transitions": [{"default": "query.all_animations_finished"}]},
        }},
    }})
    both = {"geometry": "geometry.default", "materials": [{"*": "material.default"}]}
    pack.resource("render_controllers/gremlin.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {
        f"controller.render.{NS}.gremlin": {**both, "textures": ["texture.default"]},
        f"controller.render.{NS}.gremlin_deepslate": {**both, "textures": [f"query.property('{NS}:deepslate') ? texture.deepslate : texture.default"]},
    }})


def looks(pack, name, texture, has_deepslate, **more):
    textures = {"default": shining(pack, texture, texture)}
    if has_deepslate:
        textures["deepslate"] = shining(pack, f"{texture}_deepslate", texture)
    pack.resource(f"entity/{name}.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full(name),
        "materials": {"default": "entity_emissive_alpha"},
        "textures": textures,
        "geometry": {"default": f"geometry.{NS}.{name}"},
        "render_controllers": [f"controller.render.{NS}.gremlin{'_deepslate' if has_deepslate else ''}"],
        **more,
        "spawn_egg": {"texture": pack.icon(f"{name}_spawn_egg")},
    }}})
    pack.name(f"entity.{full(name)}.name", pack.java_name("entity", name))
    pack.name(f"item.spawn_egg.entity.{full(name)}.name", pack.java_name("item", f"{name}_spawn_egg"))


def entity(pack, name, has_deepslate, components, category, groups=None, events=None):
    description = {"identifier": full(name), "spawn_category": category, "is_spawnable": True, "is_summonable": True}
    if has_deepslate:
        description["properties"] = {f"{NS}:deepslate": {"type": "bool", "default": False, "client_sync": True}}
    content = {"description": description}
    if groups:
        content["component_groups"] = groups
    content["components"] = {key if ":" in key else f"minecraft:{key}": value for key, value in components.items()}
    if events:
        content["events"] = events
    pack.behavior(f"entities/{name}.json", {"format_version": FORMAT, "minecraft:entity": content})


def loot(pack, name, rolls, entries):
    def entry(item, least, most, weight=1):
        made = {"type": "item", "name": item if ":" in item else f"minecraft:{item}", "weight": weight}
        return made if most == 1 else {**made, "functions": [{"function": "set_count", "count": {"min": least, "max": most}}]}
    pack.behavior(f"loot_tables/quality_of_life/entities/{name}.json", {"pools": [{"rolls": rolls, "entries": [entry(*e) for e in entries]}]})
    return f"loot_tables/quality_of_life/entities/{name}.json"


def common(table, experience):
    return {
        "loot": {"table": table},
        "experience_reward": {"on_death": f"query.last_hit_by_player ? {experience} : 0"},
        "nameable": {},
        "physics": {},
        "pushable_by_entity": {},
        "pushable_by_block": {},
        "jump.static": {},
        "movement.basic": {},
        "navigation.walk": {"can_path_over_water": True, "avoid_water": True, "avoid_damage_blocks": True},
        "can_climb": {},
        "breathable": {"total_supply": 15, "suffocate_time": 0},
        "is_hidden_when_invisible": {},
        "conditional_bandwidth_optimization": {},
        "behavior.float": {"priority": 0},
        "behavior.look_at_player": {"priority": 3, "look_distance": 8, "probability": .02},
        "behavior.random_look_around": {"priority": 4},
    }


def guest(**groups):
    """What those from the Overworld need to live in a Colory, see scripts/colory/guests.js. As long as it is closed they are safe: nothing hurts or pushes them through the wall."""
    safe = {"minecraft:damage_sensor": {"triggers": [{"cause": "all", "deals_damage": "no"}]}, "minecraft:knockback_resistance": {"value": 1}, **groups.pop("safe", {})}
    add = {"add": {"component_groups": [f"{NS}:safe", *(f"{NS}:{name}" for name in groups)]}}
    return {f"{NS}:safe": safe, **{f"{NS}:{name}": group for name, group in groups.items()}}, {
        f"{NS}:settle": add, f"{NS}:settle_in_deepslate": {**add, "set_property": {f"{NS}:deepslate": True}},
        f"{NS}:open": {"remove": {"component_groups": [f"{NS}:safe"]}},
    }


def build_gremlin(pack, kind, home, health, experience, sounds, parts):
    name = f"{kind}_gremlin"
    has_deepslate = home == "CAVES"
    shape(pack, name, parts, 64, (1.5, 1.5, (0, .6, 0)))
    looks(pack, name, kind, has_deepslate, animations={"move": f"animation.{NS}.gremlin.move"}, scripts={"animate": ["move"]})
    pack.entity_sounds(name, {"hurt": f"hit.{sounds}", "death": f"{'break' if sounds == 'amethyst_block' else 'dig'}.{sounds}"})
    components = {
        # Wardens and withers leave everything of the family inanimate alone.
        "type_family": {"family": ["gremlin", f"{kind}_gremlin", "shining", "inanimate", "mob"]},
        "collision_box": {"width": .6, "height": .85},
        "health": {"value": health, "max": health},
        "movement": {"value": .22},
        **common(loot(pack, name, 1, [DROPS[kind]]), experience),
        "leashable": {"on_leash": {"event": f"{NS}:keep", "target": "self"}, "on_unleash": {"event": f"{NS}:let_go", "target": "self"},
                      "presets": [{"soft_distance": 4, "hard_distance": 6, "max_distance": 10}]},
        # Sculk does not hear them.
        "vibration_damper": {},
        "behavior.panic": {"priority": 1, "speed_multiplier": 1.6},
        "behavior.random_stroll": {"priority": 2, "speed_multiplier": 1},
    }
    components["fire_immune" if home == "NETHER" else "hurt_on_condition"] = {} if home == "NETHER" else LAVA_HURTS
    groups, events = guest() if has_deepslate else ({}, {})
    entity(pack, name, has_deepslate, components, "misc",
           groups={f"{NS}:wild": {"minecraft:despawn": {"despawn_from_distance": {}}}, **groups},
           events={
               "minecraft:entity_spawned": {"add": {"component_groups": [f"{NS}:wild"]}},
               f"{NS}:keep": {"remove": {"component_groups": [f"{NS}:wild"]}},
               f"{NS}:let_go": {"filters": {"test": "has_nametag", "subject": "self", "operator": "==", "value": False}, "add": {"component_groups": [f"{NS}:wild"]}},
               **events,
           })


def build_jock(pack, name, sounds, parts):
    has_deepslate = name == "ore_jock"
    shape(pack, name, parts, 128, (4, 3.5, (0, 1.5, 0)))
    rest = degrees(.05)
    looks(pack, name, name, has_deepslate,
          animations={"move": f"animation.{NS}.ore_jock.move", "smash": f"animation.{NS}.ore_jock.smash", "fists": f"controller.animation.{NS}.ore_jock.smash"},
          # It is heavy, so it takes slow steps and sways. The angles of the arms are needed by both animations.
          scripts={"pre_animation": [
              "variable.amount = math.min(query.modified_move_speed * 1.4, 1.0);",
              f"variable.step = math.cos(query.modified_distance_moved * {degrees(.5)}) * variable.amount;",
              f"variable.sway = math.sin(query.modified_distance_moved * {degrees(.5)}) * variable.amount;",
              f"variable.breath = math.sin(query.life_time * {degrees(.07 * 20)});",
              f"variable.left_rest = {parts['body/left_arm'][0][5]:g};",
              f"variable.left_x = variable.step * {-degrees(.55)};",
              f"variable.right_x = variable.step * {degrees(.55)};",
              f"variable.left_z = variable.left_rest - {rest} - variable.breath * {degrees(.03)};",
              "variable.right_z = -variable.left_z;",
          ], "animate": ["move", "fists"]})
    stone = {"volume": 1.0, "pitch": [.48, .72]}
    pack.entity_sounds(name, {
        "ambient": {"sound": f"place.{sounds}", **stone}, "hurt": {"sound": f"hit.{sounds}", **stone}, "death": {"sound": f"dig.{sounds}", **stone},
        "step": {"sound": "mob.irongolem.walk", "volume": .6, "pitch": .7},
    })
    components = {
        "type_family": {"family": ["ore_jock", "shining", "monster", "mob"]},
        "collision_box": {"width": 1.4, "height": 2.3},
        "health": {"value": 120, "max": 120},
        "movement": {"value": .24},
        "attack": {"damage": 6},
        "follow_range": {"value": 24, "max": 24},
        "knockback_resistance": {"value": .6},
        "variable_max_auto_step": {"base_value": 1.0625, "controlled_value": 1.0625, "jump_prevented_value": .5625},
        **common(loot(pack, name, 5, JOCK_DROPS[name]), 20),
        "ambient_sound_interval": {"value": 8, "range": 16, "event_name": "ambient"},
        "despawn": {"despawn_from_distance": {}},
        "behavior.melee_box_attack": {"priority": 1, "speed_multiplier": 1, "track_target": True, "horizontal_reach": .83},
        "behavior.random_stroll": {"priority": 2, "speed_multiplier": .7},
        "behavior.hurt_by_target": {"priority": 1},
        "behavior.nearest_attackable_target": {"priority": 2, "must_see": True, "within_radius": 24,
                                               "entity_types": [{"filters": {"test": "is_family", "subject": "other", "value": "player"}, "max_dist": 24}]},
    }
    components["hurt_on_condition" if has_deepslate else "fire_immune"] = LAVA_HURTS if has_deepslate else {}
    nobody = {"test": "is_family", "subject": "self", "value": "nobody"}
    groups, events = guest(
        safe={"minecraft:ambient_sound_interval": {"value": 45, "range": 45, "event_name": "ambient"}},
        home={"minecraft:persistent": {}, "minecraft:despawn": {"filters": nobody}},
        calm={"minecraft:behavior.nearest_attackable_target": {"priority": 2, "entity_types": [{"filters": {**nobody, "subject": "other"}, "max_dist": 24}]}},
    ) if has_deepslate else ({}, {})
    if events:
        # What the others took the place of doesn't come back by itself
        groups[f"{NS}:awake"] = {f"minecraft:{name}": components[name] for name in ("behavior.nearest_attackable_target", "knockback_resistance", "ambient_sound_interval")}
        events[f"{NS}:wake"] = {"remove": {"component_groups": [f"{NS}:safe", f"{NS}:calm"]}, "add": {"component_groups": [f"{NS}:awake"]}}
    entity(pack, name, has_deepslate, components, "monster", groups, events)
