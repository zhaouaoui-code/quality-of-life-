"""Shulkers drop cartridges. With a wind charge they become bullets that players can throw."""
from pathlib import Path

from PIL import Image

from .elementals import vanishes
from .elementals_looks import client, held, item_model
from .lib import FORMAT, NS, full

# The normal game has this picture, and its model of the bullet of a shulker.
SPARK = "textures/entity/shulker/spark"
# The three boxes of that model: how big they are, and where their picture is
BOXES = [((8, 8, 2), (0, 0)), ((2, 8, 8), (0, 10)), ((8, 2, 8), (20, 0))]


def build(pack):
    for name in ("cartridge", "bullet"):
        # In Java these icons are 3D models. This is how they look there.
        with Image.open(Path(__file__).parent / f"shulkers_{name}.png") as picture:
            pack.icon(f"shulker_{name}", pack.image(f"item/shulker_{name}", picture))
    pack.item("shulker_cartridge", {"icon": full("shulker_cartridge")}, icon=False)
    pack.item("shulker_bullet", {
        "icon": full("shulker_bullet"), "max_stack_size": 16,
        # As long as between two wind charges
        "cooldown": {"category": full("shulker_bullet"), "duration": .5},
        "throwable": {"do_swing_animation": True}, "projectile": {"projectile_entity": full("shulker_bullet")},
    }, category="equipment", icon=False)
    pack.shapeless("shulker_bullet", [full("shulker_cartridge"), "wind_charge"], "shulker_bullet")
    pack.sound("shulker_bullet.throw", [f"sounds/mob/shulker/shoot{i}" for i in range(1, 5)], "player")
    pack.sound("shulker_bullet.hit", [f"sounds/mob/shulker/shulker_bullet/hit{i}" for i in range(1, 5)], "player")
    build_bullet(pack)
    build_hands(pack)


def build_bullet(pack):
    """Not the one of the game: a shulker that is hit by one of those makes more shulkers, and then they would never run out."""
    timer, groups, events = vanishes(8)
    pack.behavior("entities/shulker_bullet.json", {"format_version": FORMAT, "minecraft:entity": {
        "description": {"identifier": full("shulker_bullet"), "is_spawnable": False, "is_summonable": True},
        "component_groups": groups,
        "components": {
            "minecraft:type_family": {"family": ["projectile"]},
            "minecraft:collision_box": {"width": .3125, "height": .3125},
            "minecraft:physics": {"has_gravity": False},
            # The script steers it, and decides whom it hits, because it flies through friends.
            "minecraft:projectile": {"power": .8, "gravity": 0, "inertia": 1.0, "liquid_inertia": 1.0, "anchor": "eye_height", "offset": [0, -.2, 0], "multiple_targets": True, "on_hit": {}},
            "minecraft:conditional_bandwidth_optimization": {"default_values": {"max_optimized_distance": 80.0, "max_dropped_ticks": 1, "use_motion_prediction_hints": True}},
            **timer,
        },
        "events": events,
    }})
    pack.name(f"entity.{full('shulker_bullet')}.name", pack.java_name("item", "shulker_bullet"))
    # It looks just like the ones that shulkers shoot.
    client(pack, "shulker_bullet", {"default": "shulker_bullet"}, {"default": SPARK},
           {"move": "animation.shulker_bullet.move", "hide": f"animation.{NS}.shulker_bullet.hide", "trail": f"controller.animation.{NS}.shulker_bullet.trail"},
           "controller.render.shulker_bullet", {"animate": ["move", "hide", "trail"]}, geometry={"default": "geometry.shulker_bullet"}, particle_effects={"trail": f"{NS}:shulker_bullet_trail"})
    pack.resource("animation_controllers/shulker_bullet.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {
        f"controller.animation.{NS}.shulker_bullet.trail": {"initial_state": "default", "states": {
            "default": {"transitions": [{"flying": "query.life_time > 0.1"}]},
            "flying": {"particle_effects": [{"effect": "trail"}]},
        }}}})
    # The same little lights as those of an end rod
    light = "variable.particle_age > variable.particle_lifetime * 0.5"
    pack.resource("particles/shulker_bullet_trail.json", {"format_version": "1.10.0", "particle_effect": {
        "description": {"identifier": f"{NS}:shulker_bullet_trail", "basic_render_parameters": {"material": "particles_blend", "texture": "textures/particle/particles"}},
        "components": {
            "minecraft:emitter_lifetime_looping": {"active_time": 1},
            "minecraft:emitter_rate_steady": {"spawn_rate": 20, "max_particles": 100},
            "minecraft:emitter_shape_point": {"offset": [0, .15, 0]},
            "minecraft:particle_initial_speed": 0,
            "minecraft:particle_lifetime_expression": {"max_lifetime": "math.random(3, 3.6)"},
            "minecraft:particle_motion_dynamic": {"linear_acceleration": [0, -.2, 0], "linear_drag_coefficient": .49},
            "minecraft:particle_appearance_billboard": {
                "size": ["0.1 + 0.1 * variable.particle_random_1", "0.1 + 0.1 * variable.particle_random_1"], "facing_camera_mode": "lookat_xyz",
                "uv": {"texture_width": 128, "texture_height": 128, "flipbook": {"base_UV": [56, 88], "size_UV": [8, 8], "step_UV": [-8, 0], "frames_per_second": 8, "max_frame": 8, "stretch_to_lifetime": True}}},
            "minecraft:particle_appearance_tinting": {"color": [1, f"{light} ? 0.95 : 1.0", f"{light} ? 0.85 : 1.0", f"{light} ? 1.6 - 1.2 * variable.particle_age / variable.particle_lifetime : 1.0"]},
        }}})


def build_hands(pack):
    """Both are 3D in the hand. The bullet has rings of wind around it, which shine."""
    hook = {"name": "bullet", "pivot": [0, 24, 0], "binding": "query.item_slot_to_bone_name(context.item_slot)"}
    pack.geometry("entity/shulker_cartridge_in_hand", f"{NS}.shulker_cartridge_in_hand",
                  [{**hook, "cubes": [{"origin": [-w / 2, 24 - h / 2, -d / 2], "size": [w, h, d], "uv": list(uv)} for (w, h, d), uv in BOXES]}], (64, 32), (3, 3, (0, 1, 0)))
    wind = [cube for cube in item_model("shulker_bullet")["cubes"] if 0 in cube["size"]]
    pack.geometry("entity/shulker_bullet_wind", f"{NS}.shulker_bullet_wind", [{**hook, "cubes": wind}], (16, 16), (3, 3, (0, 1, 0)))
    pack.resource("render_controllers/shulker_bullet_wind.render_controllers.json", {"format_version": "1.8.0", "render_controllers": {
        f"controller.render.{NS}.shulker_bullet_wind": {"geometry": "geometry.wind", "materials": [{"*": "material.default"}], "textures": ["texture.wind"], "ignore_lighting": True}}})
    pack.resource("animations/shulker_bullet.animation.json", {"format_version": "1.8.0", "animations": {
        # Not right in front of the eyes of whoever threw it
        f"animation.{NS}.shulker_bullet.hide": {"loop": True, "bones": {"body": {"scale": "query.life_time < 0.1 && query.distance_from_camera < 3.5 ? 0.0 : 1.0"}}},
        **held("shulker_bullet", "bullet", .6, .42, (-4.078, 2.845, -2.991)),
    }})
    for name in ("shulker_cartridge", "shulker_bullet"):
        rings = name == "shulker_bullet"
        pack.resource(f"attachables/{name}.json", {"format_version": "1.10.0", "minecraft:attachable": {"description": {
            "identifier": full(name), "materials": {"default": "entity_alphatest", "enchanted": "entity_alphatest_glint"},
            "textures": {"default": SPARK, "enchanted": "textures/misc/enchanted_item_glint", **({"wind": pack.texture("item/shulker_bullet_wind")} if rings else {})},
            "geometry": {"default": f"geometry.{NS}.shulker_cartridge_in_hand", **({"wind": f"geometry.{NS}.shulker_bullet_wind"} if rings else {})},
            "animations": {"first": f"animation.{NS}.shulker_bullet.first_person", "third": f"animation.{NS}.shulker_bullet.third_person"},
            "scripts": {"animate": [{"first": "context.is_first_person"}, {"third": "!context.is_first_person"}]},
            "render_controllers": ["controller.render.item_default", *([f"controller.render.{NS}.shulker_bullet_wind"] if rings else [])]}}})
