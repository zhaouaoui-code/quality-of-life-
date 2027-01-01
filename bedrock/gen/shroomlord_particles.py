"""Spores, clouds and bits of blocks. Scripts say how many, how big and how far apart, see scripts/shroomlord/clouds.js."""
from .lib import NS

SHEET = "textures/particle/particles"
# Like the particles that Java throws around in a place: most of them close to the middle
BELL = "(Math.random(-1, 1) + Math.random(-1, 1) + Math.random(-1, 1)) * {}"
# What is thrown up when something digs or breaks. The names are also in scripts/shroomlord/clouds.js
MATERIALS = {
    "dirt": "dirt", "stone": "stone", "sand": "sand", "gravel": "gravel", "planks": "planks_oak", "netherrack": "netherrack", "end_stone": "end_stone", "snow": "snow",
    "stem": "mushroom_block_skin_stem", "red": "mushroom_block_skin_red", "brown": "mushroom_block_skin_brown", "leaves": "leaves_oak_opaque",
}
# Brown, red, warped and crimson, like GLOW in shroomlord_looks.py
COLORS = [(1, .769, .541), (1, .333, .282), (.243, 1, .902), (1, .478, .11)]
# Those of the spore items are darker
SPORE_COLORS = [(.659, .514, .416), (.847, .282, .251), (.149, .612, .58), (.69, .173, .196)]


def fading(frames=8):
    """The round spot of the sheet that gets smaller and smaller."""
    return {"texture_width": 128, "texture_height": 128, "uv": [0, 0], "uv_size": [1, 1],
            "flipbook": {"base_UV": [56, 0], "size_UV": [8, 8], "step_UV": [-8, 0], "frames_per_second": 8, "max_frame": frames, "stretch_to_lifetime": True}}


def particle(pack, name, components, texture=SHEET):
    pack.resource(f"particles/{name}.json", {"format_version": "1.10.0", "particle_effect": {
        "description": {"identifier": f"{NS}:{name}", "basic_render_parameters": {"material": "particles_alpha", "texture": texture}},
        "components": {f"minecraft:{key}": value for key, value in components.items()},
    }})


def dust(size, color):
    """Looks, size and lifetime of colored dust in Java."""
    return {
        "particle_lifetime_expression": {"max_lifetime": f"0.4 * {size} / (v.particle_random_3 * 0.8 + 0.2)"},
        "particle_appearance_billboard": {"size": [f"(v.particle_random_1 * 0.075 + 0.075) * {size}"] * 2, "facing_camera_mode": "lookat_xyz", "uv": fading()},
        "particle_appearance_tinting": {"color": [f"({part}) * (v.particle_random_{i + 1} * 0.2 + 0.8) * (v.particle_random_4 * 0.4 + 0.6)" for i, part in enumerate(color)] + [1]},
        "particle_appearance_lighting": {},
    }


def one_of(values, number):
    """One of these values, by a number from 0 to 3."""
    return f"{number} < 1 ? {values[0]} : ({number} < 2 ? {values[1]} : ({number} < 3 ? {values[2]} : {values[3]}))"


def build(pack):
    drift = {"particle_initial_speed": ["Math.random(-0.2, 0.2)", "Math.random(-0.2, 0.2)", "Math.random(-0.2, 0.2)"], "particle_motion_dynamic": {"linear_drag_coefficient": 0.8}}
    at_once = {"emitter_rate_instant": {"num_particles": "v.amount"}, "emitter_lifetime_once": {"active_time": 1},
               "emitter_shape_custom": {"offset": [BELL.format("v.wide * 0.58"), BELL.format("v.high * 0.58"), BELL.format("v.wide * 0.58")]}}
    given = ["v.color.r", "v.color.g", "v.color.b"]
    particle(pack, "shroomlord_cloud", {**at_once, **drift, **dust("v.size", given)})
    # A ring that gets wider and wider when several of them follow each other
    particle(pack, "shroomlord_ring", {
        **at_once, **drift, **dust("v.size", given),
        "emitter_shape_custom": {"offset": ["v.radius * Math.cos(v.particle_random_2 * 360) + Math.random(-0.35, 0.35)", "Math.random(0, v.high)", "v.radius * Math.sin(v.particle_random_2 * 360) + Math.random(-0.35, 0.35)"]},
    })
    particle(pack, "shroomlord_poof", {
        **at_once,
        "particle_initial_speed": [BELL.format("v.speed * 11"), BELL.format("v.speed * 11"), BELL.format("v.speed * 11")],
        "particle_motion_dynamic": {"linear_acceleration": [0, 1.2, 0], "linear_drag_coefficient": 2},
        "particle_lifetime_expression": {"max_lifetime": "0.8 / (v.particle_random_3 * 0.8 + 0.2) + 0.1"},
        "particle_appearance_billboard": {"size": ["(v.particle_random_1 * 0.5 + 0.5) * 0.2"] * 2, "facing_camera_mode": "lookat_xyz", "uv": fading()},
        "particle_appearance_tinting": {"color": ["v.particle_random_2 * 0.3 + 0.7"] * 3 + [1]},
        "particle_appearance_lighting": {},
    })
    # Around the feet of whoever his warped spores blow away, and slower, so that nobody has to look through it
    speed = "(v.particle_random_4 * 6 + 1)"
    particle(pack, "shroomlord_gust", {
        "emitter_rate_instant": {"num_particles": 14}, "emitter_lifetime_once": {"active_time": 1}, "emitter_shape_custom": {"offset": ["Math.random(-0.5, 0.5)", "Math.random(0, 0.5)", "Math.random(-0.5, 0.5)"]},
        "particle_initial_speed": [f"v.x * {speed}", "Math.random(0.5, 1.5)", f"v.z * {speed}"],
        "particle_motion_dynamic": {"linear_acceleration": [0, 0.6, 0], "linear_drag_coefficient": 2},
        "particle_lifetime_expression": {"max_lifetime": "0.4 / (v.particle_random_3 * 0.8 + 0.2) + 0.1"},
        "particle_appearance_billboard": {"size": ["(v.particle_random_1 * 0.5 + 0.5) * 0.2"] * 2, "facing_camera_mode": "lookat_xyz", "uv": fading()},
        "particle_appearance_tinting": {"color": ["v.particle_random_2 * 0.3 + 0.7"] * 3 + [1]},
        "particle_appearance_lighting": {},
    })
    for name, texture in MATERIALS.items():
        particle(pack, f"shroomlord_bits_{name}", {
            **at_once,
            "particle_initial_speed": [BELL.format(1.6), "Math.random(1, v.up)", BELL.format(1.6)],
            "particle_motion_dynamic": {"linear_acceleration": [0, -16, 0], "linear_drag_coefficient": 0.4},
            "particle_lifetime_expression": {"max_lifetime": "0.2 / (v.particle_random_4 * 0.9 + 0.1)"},
            "particle_appearance_billboard": {"size": ["v.particle_random_1 * 0.05 + 0.05"] * 2, "facing_camera_mode": "lookat_xyz", "uv": {
                "texture_width": 16, "texture_height": 16, "uv": ["Math.floor(v.particle_random_2 * 12)", "Math.floor(v.particle_random_3 * 12)"], "uv_size": [4, 4]}},
            "particle_appearance_tinting": {"color": [0.35, 0.55, 0.22, 1] if name == "leaves" else [0.6, 0.6, 0.6, 1]},
            "particle_appearance_lighting": {},
            "particle_motion_collision": {"collision_radius": 0.05, "collision_drag": 5, "coefficient_of_restitution": 0.1},
        }, f"textures/blocks/{texture}")

    # Out of his cap all the time. One of the four kinds each
    kind = "v.particle_random_2 * 4"
    colors = [one_of([color[i] for color in COLORS], kind) for i in range(3)]
    for name, rate in (("shroomlord_dust", 4), ("shroomlord_angry_dust", 40)):
        particle(pack, name, {
            "emitter_rate_steady": {"spawn_rate": rate, "max_particles": 80}, "emitter_lifetime_looping": {"active_time": 1},
            "emitter_shape_disc": {"radius": 1.3, "plane_normal": "y", "direction": [0, 1, 0], "offset": [0, 0.1, 0]},
            "particle_initial_speed": "Math.random(0, 0.3)", "particle_motion_dynamic": {"linear_drag_coefficient": 0.8}, **dust(1.1, colors),
        })
    # Behind his spores as they fly
    own = [one_of([color[i] for color in COLORS], "v.kind") for i in range(3)]
    particle(pack, "shroomlord_trail", {
        "emitter_rate_steady": {"spawn_rate": 70, "max_particles": 120}, "emitter_lifetime_looping": {"active_time": 1},
        "emitter_shape_sphere": {"radius": 0.3, "direction": "outwards"}, "particle_initial_speed": 0, **dust(1.1, own),
    })
    # A spore heart breathes them out
    particle(pack, "spore_heart_dust", {
        "emitter_rate_instant": {"num_particles": 1}, "emitter_lifetime_once": {"active_time": 1},
        "emitter_shape_box": {"half_dimensions": [0.3, 0, 0.3], "direction": [0, 1, 0]},
        "particle_initial_speed": "Math.random(0.1, 0.4)", "particle_motion_dynamic": {"linear_drag_coefficient": 0.8},
        **dust("(0.7 + 0.5 * v.emitter_random_1)", [one_of([color[i] for color in SPORE_COLORS], kind) for i in range(3)]),
    })
    particle(pack, "spore_heart_mote", {
        "emitter_rate_instant": {"num_particles": 1}, "emitter_lifetime_once": {"active_time": 1},
        "emitter_shape_box": {"half_dimensions": [1, 0.7, 1], "direction": [0, 1, 0]},
        "particle_initial_speed": "Math.random(0, 0.15)", "particle_motion_dynamic": {"linear_acceleration": ["Math.random(-0.05, 0.05)", "Math.random(-0.05, 0.05)", "Math.random(-0.05, 0.05)"]},
        "particle_lifetime_expression": {"max_lifetime": "Math.random(2, 5)"},
        "particle_appearance_billboard": {"size": [0.02, 0.02], "facing_camera_mode": "lookat_xyz", "uv": {"texture_width": 128, "texture_height": 128, "uv": [0, 0], "uv_size": [8, 8]}},
        "particle_appearance_tinting": {"color": [0.9, 0.3, 0.35, 1]},
        "particle_appearance_lighting": {},
    })
    # The green ones that stay in the air for a while after he burst
    particle(pack, "shroomlord_green_rain", {
        "emitter_rate_instant": {"num_particles": 90}, "emitter_lifetime_once": {"active_time": 1},
        "emitter_shape_custom": {"offset": [BELL.format(1.9), BELL.format(0.4), BELL.format(1.9)]},
        "particle_initial_speed": 0, "particle_motion_dynamic": {"linear_acceleration": [0, -0.35, 0], "linear_drag_coefficient": 0.5},
        "particle_motion_collision": {"collision_radius": 0.05, "collision_drag": 5, "coefficient_of_restitution": 0},
        **dust(1, [0.32, 0.5, 0.15]),
        "particle_lifetime_expression": {"max_lifetime": "Math.random(2, 5)"},
    })
    # Winds around whoever the Spore Chestplate helps. It shines by itself
    light = {key: value for key, value in dust(1, given).items() if key != "particle_appearance_lighting"}
    particle(pack, "spore_chestplate_swirl", {
        "emitter_rate_instant": {"num_particles": 1}, "emitter_lifetime_once": {"active_time": 1}, "emitter_shape_point": {"offset": [BELL.format(0.03)] * 3},
        "particle_initial_speed": ["v.way.x", "v.way.y", "v.way.z"], **light,
        "particle_appearance_billboard": {"size": ["v.particle_random_1 * 0.04 + 0.07"] * 2, "facing_camera_mode": "lookat_xyz", "uv": fading()},
        "particle_lifetime_expression": {"max_lifetime": "Math.random(0.7, 1)"},
    })
