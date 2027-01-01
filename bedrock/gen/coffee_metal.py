"""Pans with gold, iron or ferrite dust in them: one block that shows up to nine pieces, and the items that somebody carries."""
from itertools import product

from . import coffee
from .lib import full

# In this order they lie in a pan. In the same order as in scripts/coffee/metal.js.
PIECES = ["gold_ingot", "iron_ingot", "gold_nugget", "iron_nugget", "ferrite_dust"]
SMALL = 3
# Which places of a pan are filled first: the middle, and then those that the rim doesn't hide in a slot of the inventory
ORDER = [4, 8, 5, 7, 2, 6, 1, 3, 0]
STATES = {"metal_a": 64, "metal_b": 8, "metal_c": 1}


def build(pack):
    parts = coffee.body(pack, "pan_with_metal", [(f"pan_{piece}", f"{piece}_{place}", place) for piece in PIECES for place in range(coffee.PLACES)])
    block(pack, parts)
    for look, filling in looks().items():
        item(pack, f"pan_with_{look}", parts, filling)
    messages(pack)


def fillings():
    """Everything that the block can show, as how many pieces there are of each kind.

    With gold and iron in it at once it shows no more than one ingot of each and three of everything else, or there would be thousands.
    """
    every = (filling for filling in product(range(coffee.PLACES + 1), repeat=len(PIECES)) if sum(filling) <= coffee.PLACES)
    return [(a, b, c, d, e) for a, b, c, d, e in every if not (a + c and b + d + e) or max(a, b) <= 1 and max(c, d, e) <= SMALL]


def looks():
    """An item can't change how it looks. So there is one for everything that matters: what is in it, whether there are ingots, and whether it is little or much. And how many pieces of each kind it shows."""
    made = {}
    for kinds in product((None, "gold", "gold_ingot"), (None, "iron", "iron_ingot"), (None, "dust")):
        there = [i for i, kind in enumerate(kinds) if kind]
        if there:
            name = "_and_".join(filter(None, kinds))
            ingots = [int(kind in PIECES) for kind in kinds[:2]]
            made[f"little_{name}"] = (*ingots, *(2 if kind and kind not in PIECES else 0 for kind in kinds))
            room = coffee.PLACES - sum(ingots)
            made[f"much_{name}"] = (*ingots, *(len(range(there.index(i), room, len(there))) if i in there else 0 for i in range(len(kinds))))
    return made


def lying_in(filling):
    """What lies in which place of a pan: ingots first, and then everything else in turns."""
    pieces = sorted((-1 if PIECES[kind].endswith("ingot") else i, kind) for kind, amount in enumerate(filling) for i in range(amount))
    return {place: PIECES[kind] for place, (_, kind) in zip(ORDER, pieces)}


def things():
    """What lies in the pans that somebody can hold, as models and places."""
    return {f"pan_with_{look}": [(f"pan_{piece}", place) for place, piece in lying_in(filling).items()] for look, filling in looks().items()}


def shown(filling):
    """The model of a pan with these pieces in it."""
    lying = lying_in(filling)
    return {"identifier": "geometry.quality_of_life.pan_with_metal",
            "bone_visibility": {f"{piece}_{place}": False for piece in PIECES for place in range(coffee.PLACES) if lying.get(place) != piece}}


def block(pack, parts):
    # As with the beans, three states together say which filling it is
    states = {name: {"values": {"min": 0, "max": 7}} for name in STATES}
    which = " + ".join(f"q.block_state('{full(name)}') * {worth}" for name, worth in STATES.items())
    loot = "loot_tables/quality_of_life/blocks/pan_with_metal.json"
    pack.behavior(loot, {"pools": [{"rolls": 1, "entries": [{"type": "item", "name": full("pan")}]}]})
    pack.block("pan_with_metal", {"geometry": shown((0,) * len(PIECES)), **parts, "loot": loot, full("pan_with_metal"): {}}, states=states,
               permutations=[(f"{which} == {number}", {"geometry": shown(filling)}) for number, filling in enumerate(fillings()) if number],
               name=pack.java_name("block", "pan"), sound="wood", hidden="everywhere")


def item(pack, name, parts, filling):
    """An item looks like the block that it puts down. This one is only there for that: the script puts down the other one instead."""
    pack.block(name, {"geometry": shown(filling), **parts, full("carried_pan"): {}}, name=pack.java_name("block", "pan"), sound="wood", hidden="everywhere")
    pack.item(name, {"max_stack_size": 1, **coffee.panning(name)}, name=pack.java_name("block", "pan"), icon=False, hidden="everywhere")


def messages(pack):
    found = {key.split(".")[-1]: text for key, text in pack.java_names.items() if key.startswith("block.quality_of_life.pan.found.")}
    for piece in PIECES:
        pack.name(f"quality_of_life.pan.holds.{piece}", f"§r§f{piece.replace('_', ' ').title()} x%s")
    for piece, text in found.items():
        pack.name(f"quality_of_life.pan.found.{piece}", f"Found {text}")
        # The dust only comes from where there is iron
        if "iron" in piece:
            pack.name(f"quality_of_life.pan.found.{piece}.dust", f"Found {text.rstrip('!')} and ferrite dust{'!' if text.endswith('!') else ''}")
    pack.name("quality_of_life.pan.none", pack.java_names["block.quality_of_life.pan.nothing"])
    for what in ("empty", "below"):
        pack.name(f"quality_of_life.pan.{what}", pack.java_names[f"block.quality_of_life.pan.{what}"])
    pack.name("quality_of_life.pan.take", "§r§7Put it down and use it to take this out")
