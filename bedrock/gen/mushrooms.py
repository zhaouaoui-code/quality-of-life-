"""Mushlings, mushroom caps, spores and spore balls with everything that grows out of them."""
from . import mushrooms_looks as looks
from .lib import NS, Model, block_model, full
from .parts import ALONE, LETS_RAIN_THROUGH

# The mushroom that a mushling comes out of, and the color of its spores.
TYPES = {"brown": 0xA8836A, "red": 0xD84840, "warped": 0x269C94, "crimson": 0xB02C32}
ROOTS = ("slowing_roots", "thorny_roots")
SPORE_CHESTPLATE_HELP = f"item.{NS}.mushroom_tissue.help"


def build(pack):
    mushling_looks(pack)
    scare(pack)
    for kind in TYPES:
        mushling(pack, kind)
        spores(pack, kind)
        ball(pack, kind)
        cap(pack, kind)
    looks.cap_model(pack)
    looks.ball_models(pack)
    looks.particles(pack, TYPES)
    pack.item("mushroom_tissue", {"max_stack_size": 64}, name=f"{pack.java_name('item', 'mushroom_tissue')}\\n§r§7{pack.java_names[SPORE_CHESTPLATE_HELP]}")
    for name in ROOTS:
        roots(pack, name)


# mushlings

def mushling_looks(pack):
    """The same model as MushlingModel in Java. The small angry ones of the shroomlord use it too."""
    model = Model()
    model.part("stem", at=(0, 15, 0), boxes=[(0, 0, -3, 0, -3, 6, 7, 6)])
    model.part("cap", at=(0, 15, 0), boxes=[(0, 16, -5, -4, -5, 10, 4, 10), (0, 32, -4, -6, -4, 8, 2, 8)])
    for name, x in (("left_foot", 1.6), ("right_foot", -1.6)):
        model.part(name, at=(x, 22, 0), boxes=[(24, 0, -1, 0, -1.5, 2, 2, 3)])
    pack.geometry("entity/mushling", f"{NS}.mushling", model.bones(), (64, 64), (1.5, 1.5, (0, .5, 0)))

    # How far the mob has walked, as degrees, and how fast it is. Java swings the legs by 0.9 radians for each of these steps.
    step = "query.modified_distance_moved * 51.566"
    speed = "math.min(query.modified_move_speed, 1)"
    pack.resource("animations/mushling.animation.json", {
        "format_version": "1.10.0",
        "animations": {
            f"animation.{NS}.mushling.walk": {
                "loop": True,
                "bones": {
                    "left_foot": {"rotation": [f"math.cos({step}) * 68.755 * {speed}", 0, 0]},
                    "right_foot": {"rotation": [f"-math.cos({step}) * 68.755 * {speed}", 0, 0]},
                    "cap": {"rotation": [0, 0, f"math.sin({step}) * 6.875 * {speed}"]},
                },
            },
        },
    })


def mushling(pack, kind):
    name = f"{kind}_mushling"
    pack.resource(f"entity/{name}.entity.json", {
        "format_version": "1.10.0",
        "minecraft:client_entity": {
            "description": {
                "identifier": full(name),
                "materials": {"default": "entity_alphatest"},
                "textures": {"default": pack.texture(f"entity/mushling/{kind}")},
                "geometry": {"default": f"geometry.{NS}.mushling"},
                "animations": {"walk": f"animation.{NS}.mushling.walk"},
                "scripts": {"animate": ["walk"]},
                "render_controllers": ["controller.render.default"],
                "spawn_egg": {"texture": pack.icon(f"{name}_spawn_egg"), "texture_index": 0},
            },
        },
    })
    pack.name(f"entity.{full(name)}.name", pack.java_name("entity", name))
    pack.name(f"item.spawn_egg.entity.{full(name)}.name", pack.java_name("item", f"{name}_spawn_egg"))
    # footsteps come from the block below, like for every mob
    pack.entity_sounds(name, {"hurt": "dig.fungus", "death": "dig.fungus"})
    pack.behavior(f"loot_tables/quality_of_life/entities/{name}.json", loot(kind))
    pack.behavior(f"entities/{name}.json", {
        "format_version": "1.26.50",
        "minecraft:entity": {
            "description": {"identifier": full(name), "spawn_category": "creature", "is_spawnable": True, "is_summonable": True},
            "component_groups": {
                f"{NS}:baby": {
                    "minecraft:is_baby": {},
                    "minecraft:scale": {"value": .5},
                    "minecraft:ageable": {"duration": 1200, "grow_up": {"event": "minecraft:ageable_grow_up", "target": "self"}},
                    "minecraft:behavior.follow_parent": {"priority": 3, "speed_multiplier": 1.1},
                },
                f"{NS}:adult": {
                    "minecraft:loot": {"table": f"loot_tables/quality_of_life/entities/{name}.json"},
                    "minecraft:experience_reward": {"on_death": "query.last_hit_by_player ? Math.Random(1, 3) : 0"},
                },
            },
            "components": {
                "minecraft:type_family": {"family": ["mushling", name, "mob"]},
                "minecraft:collision_box": {"width": .6, "height": .9},
                "minecraft:health": {"value": 4, "max": 4},
                "minecraft:movement": {"value": .25},
                "minecraft:navigation.walk": {"can_path_over_water": True, "avoid_water": True, "avoid_damage_blocks": True},
                "minecraft:movement.basic": {},
                "minecraft:jump.static": {},
                "minecraft:can_climb": {},
                "minecraft:physics": {},
                "minecraft:pushable_by_entity": {},
                "minecraft:pushable_by_block": {},
                "minecraft:nameable": {},
                "minecraft:persistent": {},
                "minecraft:leashable": {"unleash_on_removal": False},
                "minecraft:balloonable": {"mass": .5},
                "minecraft:is_hidden_when_invisible": {},
                "minecraft:breathable": {"total_supply": 15, "suffocate_time": 0},
                "minecraft:hurt_on_condition": {"damage_conditions": [{
                    "filters": {"test": "in_lava", "subject": "self", "operator": "==", "value": True}, "cause": "lava", "damage_per_tick": 4}]},
                "minecraft:conditional_bandwidth_optimization": {},
                # the egg of a kind makes a small one when it is used on one of the same kind
                "minecraft:offspring": {"offspring_pairs": {full(name): full(name)}},
                "minecraft:spawn_egg_interaction": {},
                "minecraft:behavior.float": {"priority": 0},
                "minecraft:behavior.panic": {"priority": 1, "speed_multiplier": 1.4},
                "minecraft:behavior.avoid_mob_type": {
                    "priority": 2, "max_dist": 8, "max_flee": 16, "walk_speed_multiplier": 1.2, "sprint_speed_multiplier": 1.2, "ignore_visibility": True,
                    "entity_types": [{"filters": {"any_of": [{"test": "is_family", "subject": "other", "value": family} for family in ("player", "mushling_scare")]},
                                      "max_dist": 8, "walk_speed_multiplier": 1.2, "sprint_speed_multiplier": 1.2}],
                },
                "minecraft:behavior.random_stroll": {"priority": 4, "speed_multiplier": 1},
                "minecraft:behavior.random_look_around": {"priority": 5},
            },
            "events": {
                "minecraft:entity_spawned": {"add": {"component_groups": [f"{NS}:adult"]}},
                "minecraft:entity_born": {"add": {"component_groups": [f"{NS}:baby"]}},
                "minecraft:ageable_grow_up": {"remove": {"component_groups": [f"{NS}:baby"]}, "add": {"component_groups": [f"{NS}:adult"]}},
            },
        },
    })


def scare(pack):
    """Bedrock lets no mob run away from a player in creative mode. So this invisible thing goes along with such a player while mushlings are near, and they run away from it."""
    name = "mushling_scare"
    pack.name(f"entity.{full(name)}.name", "Mushling Scare")
    pack.behavior(f"entities/{name}.json", {
        "format_version": "1.26.50",
        "minecraft:entity": {
            "description": {"identifier": full(name), "is_spawnable": False, "is_summonable": True},
            "component_groups": {f"{NS}:gone": {"minecraft:instant_despawn": {}}},
            "components": {
                "minecraft:type_family": {"family": [name, "inanimate"]},
                "minecraft:collision_box": {"width": 0, "height": 0},
                "minecraft:damage_sensor": {"triggers": {"cause": "all", "deals_damage": "no"}},
                "minecraft:physics": {"has_gravity": False, "has_collision": False},
                "minecraft:pushable_by_entity": {},
                # goes away by itself when the script does not move it any more
                "minecraft:timer": {"looping": False, "time": 30, "time_down_event": {"event": f"{NS}:leave"}},
            },
            "events": {f"{NS}:leave": {"add": {"component_groups": [f"{NS}:gone"]}}},
        },
    })
    pack.geometry("entity/mushling_scare", f"{NS}.{name}", [{"name": "nothing", "pivot": [0, 0, 0]}], (16, 16))
    pack.resource(f"entity/{name}.entity.json", {
        "format_version": "1.10.0",
        "minecraft:client_entity": {
            "description": {
                "identifier": full(name),
                "materials": {"default": "entity_alphatest"},
                "textures": {"default": pack.texture("entity/mushling/brown")},
                "geometry": {"default": f"geometry.{NS}.{name}"},
                "render_controllers": ["controller.render.default"],
            },
        },
    })


def loot(kind):
    """One spore ball, more with Looting, and sometimes the cap or some tissue."""
    def sometimes(item):
        return {"rolls": 1, "conditions": [{"condition": "random_chance", "chance": .1}], "entries": [{"type": "item", "name": full(item), "weight": 1}]}
    return {"pools": [
        {"rolls": 1, "entries": [{"type": "item", "name": full(f"{kind}_spore_ball"), "weight": 1, "functions": [
            {"function": "looting_enchant", "count": {"min": 0, "max": 1}}]}]},
        sometimes(f"{kind}_mushroom_cap"),
        sometimes("mushroom_tissue"),
    ]}


# items

def spores(pack, kind):
    """Nobody finds them any more. Those from before version 1.12.0 turn into balls."""
    pack.item(f"{kind}_spores", {"max_stack_size": 64}, hidden=True)
    # Not the name of the old recipe: whoever once had an apple has that one in the recipe book
    pack.shapeless(f"{kind}_spore_ball_from_spores", [full(f"{kind}_spores")], f"{kind}_spore_ball")


def ball(pack, kind):
    name = f"{kind}_spore_ball"
    pack.item(name, {
        "max_stack_size": 16,
        "throwable": {"do_swing_animation": True},
        "projectile": {"projectile_entity": full(name)},
    }, category="equipment")
    looks.ball(pack, kind)
    pack.name(f"entity.{full(name)}.name", pack.java_name("item", name))
    pack.behavior(f"entities/{name}.json", {
        "format_version": "1.26.50",
        "minecraft:entity": {
            "description": {"identifier": full(name), "is_spawnable": False, "is_summonable": True},
            "components": {
                "minecraft:type_family": {"family": ["projectile", "spore_ball"]},
                "minecraft:collision_box": {"width": .25, "height": .25},
                "minecraft:projectile": {
                    "anchor": "eye_height", "offset": [0, -.1, 0], "angle_offset": 0, "power": 1.5, "gravity": .03, "liquid_inertia": .8, "uncertainty_base": 1,
                    "on_hit": {"remove_on_hit": {}},
                },
                "minecraft:physics": {},
                "minecraft:pushable_by_entity": {},
                "minecraft:pushable_by_block": {},
                "minecraft:conditional_bandwidth_optimization": {
                    "default_values": {"max_dropped_ticks": 7, "max_optimized_distance": 100, "use_motion_prediction_hints": True}},
            },
        },
    })


def cap(pack, kind):
    name = f"{kind}_mushroom_cap"
    pack.item(name, {
        "icon": pack.icon(name, looks.cap_icon(pack, kind)),
        "max_stack_size": 1,
        "wearable": {"slot": "slot.armor.head"},
    }, category="equipment", group="minecraft:itemGroup.name.helmet")
    looks.cap(pack, kind)


# roots

def roots(pack, name):
    """Lie on the ground without being in the way. scripts/mushrooms/roots.js does the rest."""
    bones, textures = block_model(name)
    pack.geometry(f"blocks/{name}", f"{NS}.{name}", bones, (16, 16))
    materials = {material: {"texture": pack.block_texture(source.split("/")[-1], source.split(":")[-1]), "render_method": "opaque",
                            "ambient_occlusion": 0.0} for material, source in textures.items() if material != "particle"}
    pack.behavior(f"loot_tables/quality_of_life/blocks/{name}.json", {"pools": []})
    pack.block(name, {
        "geometry": f"geometry.{NS}.{name}",
        "material_instances": {"*": next(iter(materials.values())), **materials},
        "collision_box": False,
        "selection_box": {"origin": [-8, 0, -8], "size": [16, 4, 16]},
        "destructible_by_mining": {"base_time_to_destroy": 3},
        "destructible_by_explosion": {"explosion_resistance": 0},
        "light_dampening": 0,
        "map_color": "#6b5138" if name == "slowing_roots" else "#2f6f68",
        "movable": {"movement_type": "popped"},
        "connection_rule": ALONE,
        "precipitation_interactions": LETS_RAIN_THROUGH,
        "liquid_detection": {"detection_rules": [{"liquid_type": "water", "can_contain_liquid": False, "on_liquid_touches": "broken"}]},
        "loot": f"loot_tables/quality_of_life/blocks/{name}.json",
        # calls the script now and then, so that it knows where roots are
        "tick": {"interval_range": [20, 20], "looping": True},
        f"{NS}:spore_roots": {},
    }, states={"turn": [0, 1, 2, 3]}, permutations=[
        (f"query.block_state('{NS}:turn') == {turn}", {"transformation": {"rotation": [0, 90 * turn, 0]}}) for turn in (1, 2, 3)
    ], sound="roots", hidden=True)
