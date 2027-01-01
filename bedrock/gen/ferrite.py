"""Ferrite, iron ferrite and thermite, and the caves below cherry groves and pale gardens that are made of them."""
from .dynamite_air import billboard, on_sheet, once, particle, scattered, smoke
from .katana import smelted
from .lib import NS, full
from .structures import Structure

SEED = full("ferrite_cave_seed")
# In which biomes there are caves. The same numbers as in scripts/ferrite/places.js
PLACEMENTS = {"cherry_grove": {"salt": 73190462, "spacing": 9, "separation": 4}, "pale_garden": {"salt": 51873206, "spacing": 10, "separation": 4}}
# How far below the grass the seed lies
DEPTH = 24


def blocks(pack):
    def look(name, **more):
        return {"geometry": "minecraft:geometry.full_block", "material_instances": {"*": {"texture": pack.block_texture(name), **more}}, "light_dampening": 15, "redstone_conductivity": {"redstone_conductor": True}}

    def rock(hardness, resistance):
        return {"instrument_sound": {"up": "note.bd"}, "destructible_by_mining": {"base_time_to_destroy": hardness}, "destructible_by_explosion": {"explosion_resistance": resistance}}

    pickaxe = "minecraft:is_pickaxe_item_destructible"
    # Like tuff and iron ore. The game counts resistance in fifths
    pack.block("ferrite", {**look("ferrite", isotropic=True), **rock(1.5, 30), "tags": [pickaxe, "stone"], "map_color": "#3b3f48"}, category="nature", group="minecraft:itemGroup.name.stone", sound="tuff")
    pack.block("iron_ferrite", {**look("iron_ferrite"), **rock(3, 15), "tags": [pickaxe, "minecraft:stone_tier_destructible"], "map_color": "#3b3f48"},
               category="nature", group="minecraft:itemGroup.name.ore", sound="tuff")
    pack.block("thermite", {**look("thermite"), **rock(1.5, 30), "tags": [pickaxe, "stone"], "map_color": "#6b3326", "neighbor_change": {}, full("thermite"): {}},
               category="nature", group="minecraft:itemGroup.name.stone", sound="tuff", name=f"{pack.java_name('block', 'thermite')}\\n§r§7{pack.java_names['tooltip.quality_of_life.thermite']}")
    # Nobody can hold it, mine it or push it away
    pack.behavior("loot_tables/quality_of_life/blocks/burning_thermite.json", {"pools": []})
    pack.block("burning_thermite", {
        **look("thermite_burning", ambient_occlusion=0.0, face_dimming=False), "destructible_by_mining": False, "destructible_by_explosion": False, "movable": {"movement_type": "immovable"},
        "light_emission": 15, "loot": "loot_tables/quality_of_life/blocks/burning_thermite.json", "map_color": "#ff0000", full("burning_thermite"): {},
    }, states={"age": {"values": {"min": 0, "max": 3}}}, hidden=True, sound="tuff")
    smelted(pack, "purest_iron_ingot_from_iron_ferrite", full("iron_ferrite"), full("purest_iron_ingot"))
    pack.name("block.quality_of_life.thermite.lit_by", pack.java_names["block.quality_of_life.thermite.lit_by"])


def fire(pack):
    """What comes out of burning thermite, twice a second."""
    particle(pack, "thermite_sparks", {**once(4), **scattered(0.25, 0.25, 0.25), "particle_initial_speed": "math.random(1.5, 5.0)", "particle_motion_dynamic": {"linear_acceleration": [0, -7, 0], "linear_drag_coefficient": 1.5},
                                       "particle_lifetime_expression": {"max_lifetime": "math.random(0.25, 0.7)"}, "particle_appearance_billboard": billboard("0.05 + variable.particle_random_1 * 0.06", on_sheet(16, 48)),
                                       "particle_appearance_tinting": {"color": [1, "0.85 + variable.particle_random_2 * 0.15", "0.55 + variable.particle_random_2 * 0.45", 1]}})
    particle(pack, "thermite_smoke", {**once(2), **smoke("0.1 + variable.particle_random_2 * 0.1"), **scattered(0.3, 0.3, 0.3), "particle_initial_speed": "math.random(0.0, 0.2)"})
    pack.sound("thermite.burn", [{"name": "sounds/random/fizz", "volume": 0.5, "pitch": 0.7}, {"name": "sounds/fire/ignite", "volume": 0.5, "pitch": 1.3}], "block")


def caves(pack):
    """The game only puts one hidden block into the ground of a new cherry grove or pale garden. scripts/ferrite/growing.js makes a cave of it that fits into the land."""
    pack.block(SEED, {
        "geometry": "minecraft:geometry.full_block", "material_instances": {"*": {"texture": "stone", "isotropic": True}}, "light_dampening": 15,
        "destructible_by_mining": False, "destructible_by_explosion": False, "movable": {"movement_type": "immovable"}, "map_color": "#707070",
    }, hidden="everywhere", sound="stone", name="Stone")
    seed = Structure([1, 1, 1])
    seed.put(0, 0, 0, SEED)
    name = full("ferrite_cave")
    pack.behavior("structures/quality_of_life/ferrite_cave.mcstructure", seed.file())
    pack.behavior("worldgen/template_pools/ferrite_cave.json", {
        "format_version": "1.21.20",
        "minecraft:template_pool": {"description": {"identifier": name}, "elements": [
            {"weight": 1, "element": {"element_type": "minecraft:single_pool_element", "location": "quality_of_life/ferrite_cave", "projection": "rigid"}}]},
    })
    for biome, placement in PLACEMENTS.items():
        cave = f"ferrite_cave_{biome}"
        pack.behavior(f"worldgen/structures/{cave}.json", {
            "format_version": "1.21.20",
            "minecraft:jigsaw": {
                "description": {"identifier": full(cave)},
                "biome_filters": [{"test": "has_biome_tag", "value": biome}],
                "step": "underground_structures",
                "start_pool": name,
                "max_depth": 1,
                "heightmap_projection": "ocean_floor",
                "start_height": {"type": "constant", "value": {"absolute": -DEPTH}},
                "dimension_padding": 0,
                "liquid_settings": "ignore_waterlogging",
                "terrain_adaptation": "none",
            },
        })
        pack.behavior(f"worldgen/structure_sets/{cave}.json", {
            "format_version": "1.21.20",
            "minecraft:structure_set": {
                "description": {"identifier": full(cave)},
                "placement": {"type": "minecraft:random_spread", **placement, "spread_type": "linear"},
                "structures": [{"structure": full(cave), "weight": 1}],
            },
        })


def texts(pack):
    texts = f"commands.{NS}.ferritecave"
    pack.name(f"{texts}.description", "Brings you to the nearest ferrite cave")
    pack.name(f"{texts}.looking", "Looking for a ferrite cave…")
    pack.name(f"{texts}.opening", "The ferrite cave opens in front of you, at %s")
    pack.name(f"{texts}.spike", "The thermite spike at %s stands above a ferrite cave")
    pack.name(f"{texts}.hidden", "The ferrite cave is %s blocks below you")
    pack.name(f"{texts}.not_found", "There is no ferrite cave within %s blocks")
    pack.name(f"{texts}.blocked", "There is no safe place to stand near the ferrite cave at %s")


def build(pack):
    blocks(pack)
    fire(pack)
    caves(pack)
    texts(pack)
