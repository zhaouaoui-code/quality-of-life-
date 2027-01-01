"""Dynamite, TNT with something inside, gas bombs and the gunpowder fuse."""
from . import dynamite_air, dynamite_blocks, dynamite_things
from .lib import full

# What is mixed into an explosive, and what it takes: (ingredient around the TNT, the TNT in the middle)
TNT = {
    "mining_tnt": ("iron_ingot", "tnt"),
    "fire_tnt": ("blaze_powder", "tnt"),
    "soul_fire_tnt": ("soul_sand", full("fire_tnt")),
    "smoke_tnt": (full("basalt_dust"), "tnt"),
    "nausea_tnt": (full("sulfur_powder"), "tnt"),
}
STICKS = {"dynamite": "tnt", "mining_dynamite": full("mining_tnt"), "fire_dynamite": full("fire_tnt"), "soul_fire_dynamite": full("soul_fire_tnt"),
          "smoke_dynamite": full("smoke_tnt"), "nausea_dynamite": full("nausea_tnt")}
BOMBS = {"smoke_bomb": full("basalt_dust"), "nausea_bomb": full("sulfur_powder")}


def thrown(entity):
    """The components of an item that is thrown like a snowball, twice a second at most."""
    return {
        "max_stack_size": 64,
        "throwable": {"do_swing_animation": True, "launch_power_scale": 1.0, "max_launch_power": 1.0},
        "projectile": {"projectile_entity": full(entity)},
        "cooldown": {"category": f"quality_of_life.{entity}", "duration": 0.5},
    }


def build(pack):
    for name in STICKS:
        pack.item(name, thrown(name), "equipment")
    for name in BOMBS:
        pack.item(name, thrown(name), "equipment")
    pack.item("basalt_dust")
    pack.item("sulfur_powder")

    pack.shapeless("basalt_dust", ["basalt"], "basalt_dust", 4)
    pack.shapeless("sulfur_powder", ["sulfur"], "sulfur_powder", 4)
    for name, (around, middle) in TNT.items():
        pack.shaped(name, [" # ", "#T#", " # "], {"#": around, "T": middle}, name)
    for name, tnt in STICKS.items():
        pack.shapeless(name, [tnt], name, 4)
    for name, powder in BOMBS.items():
        for sand in ("sand", "red_sand"):
            pack.shapeless(f"{name}_from_{sand}", [powder] * 3 + ["gunpowder", sand], name)

    pack.name("item.quality_of_life.dynamite.disabled", pack.java_names["item.quality_of_life.dynamite.disabled"])
    pack.sound("gas_cloud.smoke", ["sounds/random/fizz"], "block", pitch=0.6)
    pack.sound("gas_cloud.sulfur", [*({"name": f"sounds/block/potent_sulfur/ambient{i}"} for i in range(1, 5)), *({"name": "sounds/random/fizz", "volume": 0.8, "pitch": 0.9} for _ in range(4))], "block")
    pack.sound("gunpowder_fuse.burn", [{"name": "sounds/random/fuse", "volume": 0.35, "pitch": 1.5}, {"name": "sounds/fire/fire", "volume": 0.9, "pitch": 1.6}], "block")

    dynamite_blocks.build(pack, list(TNT))
    dynamite_things.build(pack, list(STICKS), list(BOMBS), list(TNT))
    dynamite_air.build(pack)
