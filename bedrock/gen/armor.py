"""Alloys: what they are made of, and the armor that has them. In Java the alloy is a property of the armor, here each piece with an alloy is an item of its own."""
import json
from itertools import combinations, combinations_with_replacement
from pathlib import Path

from PIL import Image

from .armor_base import PIECES, base
from .lib import FORMAT, JAVA, full

ALLOYS = ("swift", "fireproof", "leaping", "aether", "sea")
# protection of helmet, chestplate, leggings and boots, durability of the same, enchantability, what repairs it, name of its texture, more tags
MATERIALS = {
    "copper": ((2, 4, 3, 1), (121, 176, 165, 143), 8, "copper_ingot", "copper", ["copper_tier"]),
    "iron": ((2, 6, 5, 2), (165, 240, 225, 195), 9, "iron_ingot", "iron", ["iron_tier"]),
    "golden": ((2, 5, 3, 1), (77, 112, 105, 91), 25, "gold_ingot", "gold", ["golden_tier"]),
    "diamond": ((3, 8, 6, 3), (363, 528, 495, 429), 10, "diamond", "diamond", ["diamond_tier", "transformable_items"]),
    "netherite": ((3, 8, 6, 3), (407, 592, 555, 481), 15, "netherite_ingot", "netherite", ["netherite_tier"]),
}
SLOTS = {"helmet": ("slot.armor.head", "armor_head"), "chestplate": ("slot.armor.chest", "armor_torso"),
         "leggings": ("slot.armor.legs", "armor_legs"), "boots": ("slot.armor.feet", "armor_feet")}
# what an attachable tells the game to hide, so that the second layer of the skin does not stick out
HIDDEN_LAYER = {"helmet": "helmet", "chestplate": "chest", "leggings": "leg", "boots": "boot"}
# an alloy and the picture of the normal game below it. The name of the material is part of those that fit only one
METALS = {"copper_ingot": "copper", "iron_ingot": "iron", "gold_ingot": "golden", "diamond": "diamond", "netherite_ingot": "netherite"}
POTIONS = {"healing": 21, "strong_healing": 22, "regeneration": 28, "long_regeneration": 29, "strong_regeneration": 30}
BOTTLES = ("potion", "splash_potion", "lingering_potion")


def overlaid(picture, source):
    """A picture of the normal game with one of the Java mod over it."""
    return Image.alpha_composite(picture, Image.open(JAVA / "textures" / f"{source}.png").convert("RGBA"))


def build(pack):
    messages(pack)
    ingots(pack)
    others(pack)
    worn_looks(pack)
    armor(pack)
    liquid_aether(pack)
    smelting(pack)
    piglins(pack)
    trims(pack)
    trying(pack)


def effect_of(pack, alloy):
    """The line that says what an alloy does. Extra hearts only come in twos here, so aether also takes a little away from all damage."""
    return "Aether: +2 Hearts, 4% less damage" if alloy == "aether" else pack.java_names[f"alloy.quality_of_life.{alloy}.effect"].replace("%%", "%")


def explained(name, *lines):
    return name + "".join(f"\\n§r§7{line}" for line in lines)


def alloy_item(pack, name, alloy, fits, picture=None, fireproof=False):
    """An item that gives armor an alloy when it is used."""
    components = {"quality_of_life:alloy": {"alloy": alloy, "fits": fits}, "interact_button": "action.quality_of_life.alloy",
                  "cooldown": {"category": "quality_of_life_alloy", "duration": 0.75}}
    icon = pack.icon(name, pack.image(f"item/{name}", overlaid(base(picture), f"item/{name}_overlay"))) if picture else True
    if fireproof:
        components["fire_resistant"] = {"value": True}
    target = {"any": "armor", "golden": "golden armor"}.get(fits, f"{fits} armor")
    pack.item(name, components, name=explained(pack.java_name("item", name), effect_of(pack, alloy), f"Use it to put it on the {target} that you wear"), icon=icon)


def messages(pack):
    """What is shown above the hotbar."""
    for fits, armor in {"any": "the armor", "copper": "copper armor", "iron": "iron armor or a turtle shell", "golden": "golden armor", "diamond": "diamond armor", "netherite": "netherite armor"}.items():
        pack.name(f"alloy.quality_of_life.message.none.{fits}", f"Wear {armor} that it should go onto")
    pack.name("alloy.quality_of_life.message.replace", "Your armor has another alloy. Sneak to replace it")
    pack.name("alloy.quality_of_life.message.already", "All of your armor that it fits has it already")
    pack.name("alloy.quality_of_life.message.trim", "If your armor has a trim, it may get lost. Sneak to do it anyway")
    pack.name("quality_of_life.goldfish.works", "You are faster in water for a minute")
    pack.name("quality_of_life.goldfish.needs_armor", "It only works with Creature of the Sea armor")


def ingots(pack):
    pack.name("action.quality_of_life.alloy", "Put on armor")
    for metal, fits in METALS.items():
        for prefix, alloy in (("speed", "swift"), ("aether", "aether")):
            alloy_item(pack, f"{prefix}_{metal}", alloy, fits, f"items/{metal}", fireproof=metal == "netherite_ingot")
        pack.shapeless(f"speed_{metal}", ["breeze_rod", "bone", metal], f"speed_{metal}")
        pack.shapeless(f"aether_{metal}", [full("liquid_aether"), metal], f"aether_{metal}")


def others(pack):
    alloy_item(pack, "fireproof_netherite_ingot", "fireproof", "any", "items/netherite_ingot", fireproof=True)
    pack.shaped("fireproof_netherite_ingot", [" M ", "BNB", " M "], {"M": "magma_cream", "B": "blaze_rod", "N": "netherite_ingot"}, "fireproof_netherite_ingot")
    alloy_item(pack, "leaping_emerald", "leaping", "any", "items/emerald")
    pack.shaped("leaping_emerald", [" O ", "EGE", " O "], {"O": "obsidian", "E": "emerald", "G": "golden_apple"}, "leaping_emerald")
    alloy_item(pack, "sea_stone", "sea", "any")
    pack.shapeless("sea_stone", ["heart_of_the_sea", "trident", "sponge", "glow_ink_sac", full("wave_rod")], "sea_stone")
    pack.item("liquid_aether")
    pack.item("goldfish", {
        "food": {"nutrition": 2, "saturation_modifier": 0.1, "can_always_eat": True},
        "use_modifiers": {"use_duration": 1.6, "movement_modifier": 0.35}, "use_animation": "eat", "quality_of_life:goldfish": {},
    }, category="equipment", group="minecraft:itemGroup.name.miscFood",
        name=explained(pack.java_name("item", "goldfish"), "Faster in water for a minute,", "with Creature of the Sea armor"))
    pack.shapeless("goldfish", [{"tag": "minecraft:is_fish"}, "gold_nugget"], "goldfish")


def worn_looks(pack):
    """The textures of worn armor: 1 for helmet, chestplate and boots, 2 for leggings."""
    for alloy in ALLOYS:
        for _, _, _, _, texture, _ in MATERIALS.values():
            for layer, folder in ((1, "humanoid"), (2, "humanoid_leggings")):
                pack.image(f"armor/{alloy}_{texture}_{layer}", overlaid(base(f"models/armor/{texture}_{layer}"), f"entity/equipment/{folder}/{alloy}_{texture}"))
        pack.image(f"armor/{alloy}_turtle_1", overlaid(base("models/armor/turtle_1"), f"entity/equipment/humanoid/{alloy}_turtle_scute"))


def armor(pack):
    for alloy in ALLOYS:
        for material, (protection, durability, enchantability, repair, texture, tags) in MATERIALS.items():
            for i, piece in enumerate(PIECES):
                wearable(pack, alloy, f"{material}_{piece}", piece, protection[i], durability[i], enchantability, repair, texture, f"{texture}_{piece}", tags)
        wearable(pack, alloy, "turtle_helmet", "helmet", 2, 275, 9, "turtle_scute", "turtle", "turtle_helmet", [])
        for piece in PIECES:
            pack.behavior(f"recipes/{alloy}_netherite_{piece}_smithing.json", {
                "format_version": FORMAT,
                "minecraft:recipe_smithing_transform": {
                    "description": {"identifier": full(f"{alloy}_netherite_{piece}_smithing")}, "tags": ["smithing_table"],
                    "template": "minecraft:netherite_upgrade_smithing_template", "base": full(f"{alloy}_diamond_{piece}"),
                    "addition": "minecraft:netherite_ingot", "result": full(f"{alloy}_netherite_{piece}"),
                },
            })


def wearable(pack, alloy, kind, piece, protection, durability, enchantability, repair, texture, icon, tags):
    name = f"{alloy}_{kind}"
    slot, enchanting = SLOTS[piece]
    java = pack.java_names
    plain = "Turtle Shell" if kind == "turtle_helmet" else kind.replace("_", " ").title()
    components = {
        "max_stack_size": 1,
        "wearable": {"slot": slot, "protection": protection},
        "durability": {"max_durability": durability, "damage_chance": {"min": 60, "max": 100}},
        "enchantable": {"slot": enchanting, "value": enchantability},
        "repairable": {"repair_items": [{"items": [f"minecraft:{repair}"], "repair_amount": "q.max_durability * 0.25"}]},
        "tags": {"tags": [f"minecraft:{tag}" for tag in ("is_armor", "trimmable_armors", *tags)] + [full(f"{kind.split('_')[0]}_armor")]},
    }
    if kind.startswith("netherite"):
        components["fire_resistant"] = {"value": True}
    pack.item(name, components, category="equipment", group=f"minecraft:itemGroup.name.{piece}",
              icon=pack.icon(name, pack.image(f"item/{name}", overlaid(base(f"items/{icon}"), f"item/{name}_overlay"))),
              name=explained(java[f"alloy.quality_of_life.{alloy}.armor"] % plain, effect_of(pack, alloy), java["alloy.quality_of_life.condition"]))
    layer = 2 if piece == "leggings" else 1
    baby = "turtle_scute" if texture == "turtle" else texture
    textures = {"default": f"textures/quality_of_life/armor/{alloy}_{texture}_{layer}", "enchanted": "textures/misc/enchanted_actor_glint", "baby": f"textures/models/armor/{baby}_baby"}
    if texture != "turtle":
        # a trim of the same metal is a little darker, so that one can see it
        textures[f"{texture}_palette"] = f"textures/trims/color_palettes/{texture}_darker"
    pack.resource(f"attachables/{name}.json", {
        "format_version": "1.8.0",
        "minecraft:attachable": {"description": {
            "identifier": full(name),
            "materials": {"default": "armor", "enchanted": "armor_enchanted"},
            "textures": textures,
            "geometry": {"default": f"geometry.humanoid.armor.{piece}", "baby": f"geometry.humanoid.baby.armor.{piece}"},
            "scripts": {"parent_setup": f"v.{HIDDEN_LAYER[piece]}_layer_visible = false;",
                        "pre_animation": ["v.use_baby_geo = q.is_baby && c.owning_entity->v.use_dedicated_baby_armor;"]},
            "render_controllers": ["controller.render.armor.v2"],
        }},
    })


def liquid_aether(pack):
    """Four potions of healing or regeneration, in any bottle and of any strength.

    Recipes of Bedrock can't ask for one of several potions, so there is one for every mix: any mix within one kind of bottle, and any two across the bottles.
    Only one of them is in the recipe book, where the others would only fill it.
    """
    kinds = [(bottle, data) for bottle in BOTTLES for data in POTIONS.values()]
    rods = ["breeze_rod", "blaze_rod", full("wave_rod"), full("graze_rod")]

    def potion(kind):
        return {"item": f"minecraft:{kind[0]}", "data": kind[1]}

    mixes = {mix for bottle in BOTTLES for mix in combinations_with_replacement([k for k in kinds if k[0] == bottle], 4)}
    mixes |= {tuple([a] * n + [b] * (4 - n)) for a, b in combinations(kinds, 2) for n in (1, 2, 3)}
    shown = (("potion", POTIONS["regeneration"]),) * 4
    for number, mix in enumerate(sorted(mixes)):
        if mix != shown:
            pack.shapeless(f"liquid_aether_mix_{number}", ["totem_of_undying", *rods, *[potion(k) for k in mix]], "liquid_aether", unlock=[{"item": "minecraft:barrier"}])
    pack.shaped("liquid_aether", ["PRP", "BTW", "PGP"], {
        "P": potion(shown[0]), "R": "breeze_rod", "B": "blaze_rod", "W": full("wave_rod"), "G": full("graze_rod"), "T": "totem_of_undying"}, "liquid_aether",
        unlock=[{"item": "minecraft:totem_of_undying"}, {"item": full("graze_rod")}])


TRIMS = [(pattern, material) for pattern in ("bolt", "coast", "dune", "eye", "flow", "host", "raiser", "rib", "sentry", "shaper", "silence", "snout", "spire", "tide", "vex", "ward", "wayfinder", "wild")
         for material in ("amethyst", "copper", "diamond", "emerald", "gold", "iron", "lapis", "netherite", "quartz", "redstone", "resin")]


def trims(pack):
    """Scripts can neither read nor make armor trims, but loot tables can make them. So there is a table for each piece of armor that gives it with every trim there is, always in the same order.
    The script looks which of them is equal to the armor that gets an alloy, and takes the one with the same trim from the table of the armor with the alloy. The game only loads the tables that are used."""
    kinds = [f"{material}_{piece}" for material in MATERIALS for piece in PIECES] + ["turtle_helmet"]
    for name in [f"minecraft:{kind}" for kind in kinds] + [full(f"{alloy}_{kind}") for alloy in ALLOYS for kind in kinds]:
        pools = [{"rolls": 1, "entries": [{"type": "item", "name": name, "functions": [{"function": "set_armor_trim", "material": material, "pattern": pattern}]}]} for pattern, material in TRIMS]
        pack.behavior(f"loot_tables/quality_of_life/trims/{name.split(':')[1]}.json", json.dumps({"pools": pools}, separators=(",", ":")).encode())


def trying(pack):
    import struct

    def text(value):
        value = value.encode()
        return struct.pack("<H", len(value)) + value

    def tag(value):
        if isinstance(value, dict): return 10, b"".join(bytes([tag(v)[0]]) + text(k) + tag(v)[1] for k, v in value.items()) + b"\0"
        if isinstance(value, list):
            parts = [tag(v) for v in value]
            return 9, bytes([parts[0][0] if parts else 0]) + struct.pack("<i", len(parts)) + b"".join(p[1] for p in parts)
        if isinstance(value, str): return 8, text(value)
        if isinstance(value, tuple): return {"b": (1, struct.pack("<b", value[1])), "s": (2, struct.pack("<h", value[1]))}[value[0]]
        return 3, struct.pack("<i", value)

    def item(slot, **data):
        return {"Name": "minecraft:iron_chestplate", "Count": ("b", 1), "Damage": ("s", 0), "Slot": ("b", slot), "WasPickedUp": ("b", 0), "tag": data}

    trim = {"Trim": {"Material": "emerald", "Pattern": "coast"}}
    ench = {"ench": [{"id": ("s", 0), "lvl": ("s", 4)}]}
    items = [item(0, **trim), item(1, **trim, RepairCost=1), item(2, RepairCost=1), item(3, **trim, Damage=20), item(4, **trim, **ench, Damage=20, display={"Name": "Bob"}), item(5, Damage=3), item(6, **trim, Damage=0)]
    chest = {"name": "minecraft:chest", "states": {"minecraft:cardinal_direction": "north"}, "version": 18163713}
    root = {"format_version": 1, "size": [1, 1, 1], "structure": {
        "block_indices": [[0], [-1]], "entities": [], "palette": {"default": {"block_palette": [chest], "block_position_data": {"0": {
            "block_entity_data": {"Findable": ("b", 0), "Items": items, "id": "Chest", "isMovable": ("b", 1), "x": 0, "y": 0, "z": 0}}}}}}, "structure_world_origin": [0, 0, 0]}
    file = pack.bp / "structures" / "try_trims.mcstructure"
    file.parent.mkdir(exist_ok=True)
    file.write_bytes(b"\x0a\0\0" + tag(root)[1])


def smelting(pack):
    """Like the armor of the normal game, it can be melted down."""
    for material, nugget in (("copper", "copper_nugget"), ("iron", "iron_nugget"), ("golden", "gold_nugget")):
        pack.behavior(f"recipes/{nugget}_from_{material}_alloy_armor.json", {
            "format_version": "1.20.10",
            "minecraft:recipe_furnace": {
                "description": {"identifier": full(f"{nugget}_from_{material}_alloy_armor")}, "tags": ["furnace", "blast_furnace"],
                "input": {"tag": full(f"{material}_armor")}, "output": f"minecraft:{nugget}",
            },
        })


def piglins(pack):
    """Piglins leave those alone who wear gold, but they only know the names of the golden armor of the normal game. Scripts can't change whom they attack.

    So this is the piglin of the normal game that also knows golden armor with an alloy. armor_piglin.json is its file from Mojang's bedrock-samples, as it is.
    """
    piglin = json.loads(Path(__file__).with_name("armor_piglin.json").read_text())
    targets = piglin["minecraft:entity"]["component_groups"]["alert_for_attack_targets"]["minecraft:behavior.nearest_attackable_target"]["entity_types"]
    for target in targets:
        tests = target["filters"].get("all_of", [])
        known = [test for test in tests if test["test"] == "has_equipment" and test["value"].startswith("golden_")]
        tests += [{**test, "test": "has_equipment_tag", "value": full("golden_armor")} for test in known]
    pack.behavior("entities/piglin.json", piglin)
