"""The barista: a mob of its own that looks, sounds and trades like a villager, because Bedrock knows no new jobs for its villagers. What the game can't do by itself is in scripts/cafe."""
import json
import math

from PIL import Image

from .armor import explained
from .lib import DATA, JAVA, NS, Model, full
from .structures import Byte, Long

NAME = "barista"
LEVELS = ["stone", "iron", "gold", "emerald", "diamond"]
# How much a barista has to have learned for each level, as for every villager
LEARNED = [0, 10, 70, 150, 250]
TABLE = f"trading/{NS}/barista.json"
MONSTERS = ["zombie", "zombie_villager", "illager", "vex", "zoglin"]
SOLD_OUT = f"{NS}:sold_out"
# An item of Bedrock has only one picture, so the bucket is drawn here together with who looks out of it
BUCKET = """
................
....cccccccc....
....cCCCCCCc....
....cCCCCCCc....
....oooooooo....
..kkssbbbbsskk..
.kdhwgsnnsgwhdk.
.kdhsssnnssshdk.
.kmkksnnnnskkdk.
.kwlkkknnkkkddk.
..kwwlmmmmmddk..
..kwwlmmmmmddk..
..klwlmmmmmddk..
...klwlmmmddk...
...kmlmmmmddk...
....kkkkkkkk....
"""
COLORS = {
    "k": (53, 53, 53), "h": (74, 74, 74), "d": (104, 104, 104), "m": (160, 160, 160), "l": (190, 190, 190), "w": (222, 222, 222),
    "c": (58, 40, 35), "C": (84, 58, 50), "o": (84, 80, 22), "s": (188, 128, 100), "b": (54, 36, 24), "n": (146, 92, 66), "g": (20, 120, 30),
}


def entity(place):
    """The barista as it stands in the structure of the cafe."""
    return {"identifier": full(NAME), "UniqueID": Long(-1), "Pos": [float(at) for at in place], "Rotation": [0.0, 0.0], "definitions": [f"+{full(NAME)}"], "Persistent": Byte(1)}


def trades(pack):
    """The trades of Java, in the same order."""
    def side(thing, multiplier=None):
        made = {"item": thing["id"], "quantity": thing.get("count", 1)}
        return made if multiplier is None else {**made, "price_multiplier": multiplier}

    tiers = []
    for level, learned in enumerate(LEARNED, 1):
        offers = json.loads((DATA / f"tags/villager_trade/barista/level_{level}.json").read_text())["values"]
        groups = []
        for offer in offers:
            java = json.loads((DATA / f"villager_trade/{offer.split(':')[1]}.json").read_text())
            groups.append({"num_to_select": 1, "trades": [{
                "wants": [side(java["wants"], java.get("reputation_discount", 0))], "gives": [side(java["gives"])],
                "trader_exp": java["xp"], "max_uses": java["max_uses"], "reward_exp": True,
            }]})
        tiers.append({"total_exp_required": learned, "groups": groups})
    pack.behavior(TABLE, {"tiers": tiers})


def behavior(pack):
    danger = {"any_of": [{"test": "is_family", "subject": "other", "value": family} for family in MONSTERS]}
    pack.behavior(f"entities/{NAME}.json", {"format_version": "1.26.50", "minecraft:entity": {
        "description": {
            "identifier": full(NAME), "spawn_category": "creature", "is_spawnable": False, "is_summonable": True,
            # Scripts can't see its trades, but the game can write this down
            "properties": {SOLD_OUT: {"type": "bool", "default": False}},
        },
        "component_groups": {
            # At a French press it stays where it is. It can't get over a counter there, and nobody hunts it
            f"{NS}:at_work": {
                "minecraft:type_family": {"family": ["barista", "mob"]},
                "minecraft:home": {"restriction_radius": 2, "restriction_type": "random_movement"},
                # Back to the window every now and then
                "minecraft:behavior.go_home": {"priority": 6, "interval": 300, "goal_radius": 0.8, "speed_multiplier": 0.6},
                "minecraft:behavior.random_stroll": {"priority": 11, "speed_multiplier": 0.6, "xz_dist": 2, "y_dist": 1},
            },
            f"{NS}:free": {
                "minecraft:type_family": {"family": ["villager", "barista", "mob"]},
                "minecraft:home": {"restriction_radius": 8, "restriction_type": "random_movement"},
                "minecraft:behavior.go_home": {"priority": 6, "interval": 1200, "goal_radius": 4, "speed_multiplier": 0.6},
                "minecraft:behavior.random_stroll": {"priority": 11, "speed_multiplier": 0.6},
                "minecraft:behavior.avoid_mob_type": {"priority": 4, "entity_types": [{"filters": danger, "max_dist": 8, "walk_speed_multiplier": 0.6, "sprint_speed_multiplier": 0.6}]},
                "minecraft:jump.static": {},
            },
            f"{NS}:new_supplies": {"minecraft:trade_resupply": {}},
        },
        "components": {
            "minecraft:type_family": {"family": ["barista", "mob"]},
            "minecraft:health": {"value": 20, "max": 20},
            "minecraft:collision_box": {"width": 0.6, "height": 1.9},
            "minecraft:movement": {"value": 0.5},
            "minecraft:movement.basic": {},
            "minecraft:navigation.walk": {"avoid_water": True, "can_pass_doors": True, "can_path_over_water": True},
            "minecraft:can_climb": {},
            "minecraft:physics": {},
            "minecraft:pushable_by_entity": {},
            "minecraft:pushable_by_block": {},
            "minecraft:breathable": {"total_supply": 15, "suffocate_time": 0},
            "minecraft:hurt_on_condition": {"damage_conditions": [{"cause": "lava", "damage_per_tick": 4, "filters": {"test": "in_lava", "value": True}}]},
            "minecraft:persistent": {},
            "minecraft:nameable": {},
            "minecraft:is_hidden_when_invisible": {},
            "minecraft:conditional_bandwidth_optimization": {},
            # What it holds up is only there to show what it would give
            "minecraft:equipment": {"slot_drop_chance": [{"slot": "slot.weapon.mainhand", "drop_chance": 0}]},
            "minecraft:economy_trade_table": {"display_name": f"entity.{full(NAME)}.name", "table": TABLE, "new_screen": True, "persist_trades": True},
            "minecraft:interact": {"interactions": [{
                "on_interact": {"filters": {"all_of": [
                    {"test": "is_family", "subject": "other", "value": "player"}, {"test": "has_equipment", "subject": "other", "domain": "hand", "value": "bucket"}]}, "event": f"{NS}:into_bucket", "target": "self"},
                "swing": True, "interact_text": f"action.{NS}.into_bucket",
            }]},
            "minecraft:behavior.float": {"priority": 0},
            "minecraft:behavior.panic": {"priority": 1, "speed_multiplier": 0.6},
            "minecraft:behavior.trade_with_player": {"priority": 2, "filters": {"all_of": [{"test": "in_water", "value": False}, {"test": "on_ground", "value": True}]}},
            "minecraft:behavior.trade_interest": {"priority": 5, "within_radius": 6, "interest_time": 45, "remove_item_time": 1, "carried_item_switch_time": 2, "cooldown": 2},
            "minecraft:behavior.look_at_trading_player": {"priority": 7},
            "minecraft:behavior.look_at_player": {"priority": 9},
            "minecraft:behavior.random_look_around": {"priority": 12},
        },
        "events": {
            f"{NS}:examine": {"sequence": [
                {"filters": {"test": "has_trade_supply", "value": True}, "set_property": {SOLD_OUT: False}},
                {"filters": {"test": "has_trade_supply", "value": False}, "set_property": {SOLD_OUT: True}},
            ]},
            f"{NS}:work": {"remove": {"component_groups": [f"{NS}:free"]}, "add": {"component_groups": [f"{NS}:at_work"]}},
            f"{NS}:stroll": {"remove": {"component_groups": [f"{NS}:at_work"]}, "add": {"component_groups": [f"{NS}:free"]}},
            f"{NS}:move_out": {"remove": {"component_groups": [f"{NS}:at_work", f"{NS}:free"]}},
            f"{NS}:into_bucket": {},
            f"{NS}:get_supplies": {"add": {"component_groups": [f"{NS}:new_supplies"]}},
            f"{NS}:got_supplies": {"remove": {"component_groups": [f"{NS}:new_supplies"]}},
        },
    }})


def shape():
    """A villager with a cap. The peak of the cap is the brim of the hats of other villagers, only right below the cap."""
    m = Model()
    m.part("body", boxes=[(16, 20, -4, 0, -3, 8, 12, 6), (0, 38, -4, 0, -3, 8, 18, 6, {"inflate": 0.5})])
    m.part("head", "body", boxes=[(0, 0, -4, -10, -4, 8, 10, 8)])
    m.part("helmet", "head", boxes=[(32, 0, -4, -10, -4, 8, 10, 8, {"inflate": 0.5})])
    m.part("brim", "head", at=(0, -1.5, 0.5), turn=(-math.pi / 2, 0, 0), boxes=[(30, 47, -8, -8, -6, 16, 16, 1, {"inflate": 0.1})])
    m.part("nose", "head", at=(0, -2, 0), boxes=[(24, 0, -1, -1, -6, 2, 4, 2)])
    m.part("arms", "body", at=(0, 2, 0), boxes=[(40, 38, -4, 2, -2, 8, 4, 4), (44, 22, -8, -2, -2, 4, 8, 4), (44, 22, 4, -2, -2, 4, 8, 4, {"mirror": True})])
    m.part("held_item", "arms", at=(0, 22, 0))
    m.part("leg0", "body", at=(-2, 12, 0), boxes=[(0, 22, -2, 0, -2, 4, 12, 4)])
    m.part("leg1", "body", at=(2, 12, 0), boxes=[(0, 22, -2, 0, -2, 4, 12, 4, {"mirror": True})])
    return m.bones()


def clothes(pack):
    """The clothes of Java, with the peak of the cap in front. The upper edge of this part of the picture is at the back of the head."""
    picture = Image.open(JAVA / "textures/entity/villager/profession/barista.png").convert("RGBA")
    brim = picture.crop((31, 48, 47, 64))
    if brim.getbbox() and brim.getbbox()[1] < 8:
        picture.paste(brim.transpose(Image.Transpose.FLIP_TOP_BOTTOM), (31, 48))
    return pack.image("entity/barista", picture)


def looks(pack):
    pack.geometry("entity/barista", f"{NS}.barista", shape(), (64, 64), visible=(1.5, 2.5, (0, 1.25, 0)))
    villager = "textures/entity/villager2"
    layers = {"skin": f"{villager}/villager", "savanna": f"{villager}/biomes/biome_savanna", "clothes": clothes(pack),
              **{f"level_{metal}": f"{villager}/levels/level_{metal}" for metal in LEVELS}}
    pack.resource(f"entity/{NAME}.entity.json", {"format_version": "1.10.0", "minecraft:client_entity": {"description": {
        "identifier": full(NAME),
        "materials": {"default": "villager_v2"},
        "textures": layers,
        "geometry": {"default": f"geometry.{NS}.barista"},
        "scripts": {"scale": "0.9375", "pre_animation": ["variable.level = math.clamp(query.trade_tier, 0, 4);"]},
        "animations": {
            "general": "animation.villager.general", "look_at_target": "animation.common.look_at_target", "move": "animation.villager.move", "raise_arms": "animation.villager.raise_arms",
            "get_in_bed": "animation.villager.get_in_bed",
        },
        "animation_controllers": [{name: f"controller.animation.villager_v2.{name}"} for name in ("general", "move", "raise_arms")],
        "render_controllers": [f"controller.render.{NS}.barista_{layer}" for layer in ("skin", "savanna", "clothes", "level")],
    }}})

    def layer(texture, **more):
        return {"geometry": "Geometry.default", "materials": [{"*": "Material.default"}], "textures": [texture], **more}

    pack.resource(f"render_controllers/{NAME}.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {
        f"controller.render.{NS}.barista_skin": layer("Texture.skin"),
        # Its cap takes the place of the hat of savannas
        f"controller.render.{NS}.barista_savanna": layer("Texture.savanna", part_visibility=[{"*": True}, {"helmet": False}, {"brim": False}]),
        f"controller.render.{NS}.barista_clothes": layer("Texture.clothes"),
        f"controller.render.{NS}.barista_level": layer("Array.levels[variable.level]", arrays={"textures": {"Array.levels": [f"Texture.level_{metal}" for metal in LEVELS]}}),
    }})
    pack.entity_sounds(NAME, {"ambient": "mob.villager.idle", "death": "mob.villager.death", "hurt": "mob.villager.hit", "haggle": "mob.villager.haggle", "haggle.yes": "mob.villager.yes", "haggle.no": "mob.villager.no"})
    pack.name(f"entity.{full(NAME)}.name", "Barista")


def bucket(pack):
    picture = Image.new("RGBA", (16, 16))
    for y, row in enumerate(BUCKET.split()):
        for x, letter in enumerate(row):
            if letter in COLORS:
                picture.putpixel((x, y), (*COLORS[letter], 255))
    pack.item("barista_bucket", {
        "max_stack_size": 1,
        "interact_button": f"action.{NS}.barista",
        full("barista_bucket"): {},
    }, category="nature", name=explained("Barista in a Bucket", "Use it on the ground to put the barista down"), icon=pack.icon("barista_bucket", pack.image("item/barista_bucket", picture)))
    pack.name(f"action.{NS}.barista", "Put down")
    pack.name(f"action.{NS}.into_bucket", "Pick up")
    pack.name(f"item.{NS}.barista_bucket.no_room", "There is no room for the barista here")


def variants(pack):
    """EXPERIMENT"""
    import copy
    base = json.loads((pack.bp / f"entities/{NAME}.json").read_text()) if hasattr(pack, "bp") else None
    at, free = f"{NS}:at_work", f"{NS}:free"
    for which in "abcd":
        made = copy.deepcopy(base)
        e = made["minecraft:entity"]
        e["description"]["identifier"] = full(f"{NAME}_{which}")
        groups = e["component_groups"]
        for group in (at, free):
            if which != "d":
                del groups[group]["minecraft:behavior.go_home"]
            else:
                groups[group]["minecraft:behavior.go_home"]["interval"] = 40
            if which == "b":
                groups[group]["minecraft:behavior.move_towards_home_restriction"] = {"priority": 8, "speed_multiplier": 0.6}
            if which == "c":
                del groups[group]["minecraft:home"]
        pack.behavior(f"entities/{NAME}_{which}.json", made)


def build(pack):
    trades(pack)
    behavior(pack)
    variants(pack)
    looks(pack)
    bucket(pack)
