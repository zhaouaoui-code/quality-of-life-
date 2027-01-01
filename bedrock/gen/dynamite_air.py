"""What flies through the air: smoke, sparks, flames and gas, and the fog inside a cloud."""
from PIL import Image

from .lib import JAVA, NS, full

GAME = "textures/particle/particles"


def on_sheet(x, y):
    """A picture of 8 pixels on that sheet of the normal game."""
    return {"texture_width": 128, "texture_height": 128, "uv": [x, y], "uv_size": [8, 8]}


# Smoke gets smaller, from the picture on the right to the one on the left
SMOKE = {"texture_width": 128, "texture_height": 128, "flipbook": {"base_UV": [56, 0], "size_UV": [8, 8], "step_UV": [-8, 0], "frames_per_second": 8, "max_frame": 8, "stretch_to_lifetime": True}}
GREY = ["variable.particle_random_1 * 0.3", "variable.particle_random_1 * 0.3", "variable.particle_random_1 * 0.3", 1]
FLAME_SIZE = "(0.1 + variable.particle_random_1 * 0.1) * (1.0 - 0.5 * math.pow(variable.particle_age / variable.particle_lifetime, 2))"

# How much light there is where the eyes are. Fog can't ask for it.
LIGHTS = (0.12, 0.3, 0.5, 0.7, 0.85, 1.0)
# From the first look into a cloud to being all in it: how far one sees, in blocks, and how much of the colour there is
SMOKE_FOG = ((18, 0.45), (9, 0.75), (5, 1.0), (3.5, 1.0))
FUMES_FOG = ((70, 0.3), (42, 0.5), (28, 0.7))
SMOKE_COLOR = (0.30, 0.295, 0.315)
FUMES_COLOR = (0.86, 0.78, 0.42)
# The fog of the normal game by day
USUAL_COLOR = (0.67, 0.82, 1.0)


def particle(pack, name, components, texture=GAME, material="particles_alpha"):
    pack.resource(f"particles/{name}.json", {"format_version": "1.10.0", "particle_effect": {
        "description": {"identifier": full(name), "basic_render_parameters": {"material": material, "texture": texture}},
        "components": {f"minecraft:{key}": value for key, value in components.items()}}})


def billboard(size, uv, mode="lookat_xyz"):
    return {"size": [size, size], "facing_camera_mode": mode, "uv": uv}


def once(count):
    """Everything at once."""
    return {"emitter_rate_instant": {"num_particles": count}, "emitter_lifetime_once": {"active_time": 0.1}}


def all_the_time(per_second):
    """As long as the thing that it hangs on is there."""
    return {"emitter_rate_steady": {"spawn_rate": per_second, "max_particles": 50}, "emitter_lifetime_looping": {"active_time": 1}}


def smoke(size):
    return {"particle_lifetime_expression": {"max_lifetime": "0.4 / (math.random(0.0, 0.8) + 0.2)"}, "particle_initial_speed": 0,
            "particle_motion_dynamic": {"linear_acceleration": [0, 1.6, 0], "linear_drag_coefficient": 0.8},
            "particle_appearance_billboard": billboard(size, SMOKE), "particle_appearance_tinting": {"color": GREY}, "particle_appearance_lighting": {}}


def flame(x, size=FLAME_SIZE):
    return {"particle_lifetime_expression": {"max_lifetime": "0.4 / (math.random(0.0, 0.8) + 0.2) + 0.2"}, "particle_appearance_billboard": billboard(size, on_sheet(x, 24))}


CRIT = {"particle_lifetime_expression": {"max_lifetime": "math.random(0.3, 0.5)"},
        "particle_appearance_billboard": billboard("0.1 + variable.particle_random_1 * 0.05", {"texture_width": 128, "texture_height": 128, "flipbook": {
            "base_UV": [0, 72], "size_UV": [8, 8], "step_UV": [8, 0], "frames_per_second": 8, "max_frame": 8, "stretch_to_lifetime": True}}),
        "particle_appearance_tinting": {"color": ["variable.particle_random_1 * 0.3 + 0.6", "variable.particle_random_1 * 0.3 + 0.6", "variable.particle_random_1 * 0.3 + 0.6", 1]},
        "particle_appearance_lighting": {}}


def scattered(x, y, z, direction="outwards"):
    return {"emitter_shape_box": {"half_dimensions": [x, y, z], "direction": direction}}


def build_sparks(pack):
    """At the fuse of something that flies."""
    spot = {"emitter_shape_point": {}, "particle_initial_speed": 0}
    particle(pack, "fuse_smoke", {**all_the_time(20), **smoke("0.06 + variable.particle_random_2 * 0.07"), **spot})
    particle(pack, "fuse_sparks_flame", {**all_the_time(10), **spot, **flame(0, f"0.5 * {FLAME_SIZE}")})
    particle(pack, "fuse_sparks_fire", {**all_the_time(10), **spot, **flame(0)})
    particle(pack, "fuse_sparks_soul_fire", {**all_the_time(10), **spot, **flame(16)})
    particle(pack, "fuse_sparks_smoke", {**all_the_time(10), **smoke("0.15 + variable.particle_random_2 * 0.17"), **spot})
    particle(pack, "fuse_sparks_crit", {**all_the_time(10), **spot, **CRIT})


def build_bursts(pack):
    """When something goes off. How many of them comes from the script."""
    for name, x in (("fire", 0), ("soul_fire", 16)):
        particle(pack, f"flames_{name}", {**once("variable.count"), **scattered(0.3, 0.3, 0.3), "particle_initial_speed": "math.random(0.0, 20.0) * variable.speed",
                                          "particle_motion_dynamic": {"linear_drag_coefficient": 0.8}, **flame(x)})
    particle(pack, "splinters", {**once("variable.count"), **scattered(0.3, 0.3, 0.3), "particle_initial_speed": "math.random(1.0, 9.0)",
                                 "particle_motion_dynamic": {"linear_acceleration": [0, -10, 0], "linear_drag_coefficient": 3}, **CRIT})
    # Gunpowder that burns, every quarter of a second
    particle(pack, "gunpowder_flames", {**once(3), **scattered(0.22, 0.05, 0.22), "particle_initial_speed": "math.random(0.0, 0.3)", **flame(0, f"0.5 * {FLAME_SIZE}")})
    particle(pack, "gunpowder_sparks", {**once(2), **scattered(0.15, 0.05, 0.15), "particle_initial_speed": "math.random(1.0, 5.0)", "particle_motion_dynamic": {"linear_drag_coefficient": 4},
                                        "particle_lifetime_expression": {"max_lifetime": "math.random(0.15, 0.35)"}, "particle_appearance_billboard": billboard("0.07 + variable.particle_random_1 * 0.06", on_sheet(16, 48)),
                                        "particle_appearance_tinting": {"color": [1, 0.9, 1, 1]}})
    particle(pack, "gunpowder_smoke", {**once("variable.count"), **smoke("0.06 + variable.particle_random_2 * 0.07"), **scattered(0.2, 0.05, 0.2), "particle_initial_speed": "math.random(0.0, 0.1)"})
    # Gas that comes out under water
    particle(pack, "gas_in_water", {**once(30), **scattered(0.4, 0.4, 0.4), "particle_initial_speed": "math.random(0.0, 1.5)", "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 2.0)"},
                                    "particle_motion_dynamic": {"linear_acceleration": [0, 2, 0], "linear_drag_coefficient": 2}, "particle_expire_if_not_in_blocks": ["minecraft:water", "minecraft:flowing_water"],
                                    "particle_appearance_billboard": billboard("0.03 + variable.particle_random_1 * 0.05", on_sheet(0, 16)), "particle_appearance_lighting": {}})


def build_puffs(pack):
    """One puff of a cloud. It swells, hangs in the air, and shrinks away again. There are 4 pictures of each."""
    for name, size, alpha, life in (("smoke_puff", 0.95, 1, 2.0), ("sulfur_puff", 0.85, 0.4, 1.7)):
        sheet = Image.new("RGBA", (64, 16))
        for i in range(4):
            with Image.open(JAVA / f"textures/particle/{name}_{i}.png") as picture:
                sheet.paste(picture.convert("RGBA"), (i * 16, 0))
        shade = "(0.82 + variable.particle_random_2 * 0.18)"
        # Closer to the eyes it would cover everything, so it gets smaller until it is gone
        closeness = "(query.distance_from_camera < 0.01 ? 1.0 : math.clamp((query.distance_from_camera - 1.0) / 0.8, 0.0, 1.0))"
        grown = "math.clamp(math.min((variable.particle_age + 0.05) / 0.3, (variable.particle_lifetime - variable.particle_age) / 0.7), 0.0, 1.0)"
        particle(pack, name, {
            # The script says how many of them come out of one spot, and how fast
            "emitter_rate_steady": {"spawn_rate": "variable.rate", "max_particles": "variable.most"}, "emitter_lifetime_once": {"active_time": "variable.time"},
            "emitter_shape_box": {"half_dimensions": [0.15, 0.15, 0.15], "direction": ["math.random(-0.12, 0.12)", "math.random(0.04, 0.2)", "math.random(-0.12, 0.12)"]},
            "particle_initialization": {"per_render_expression": f"variable.size = {size} * (0.8 + variable.particle_random_1 * 0.4) * {grown} * {closeness};"},
            "particle_initial_speed": "math.random(0.04, 0.2)", "particle_initial_spin": {"rotation": "math.floor(variable.particle_random_4 * 4.0) * 90.0"},
            "particle_lifetime_expression": {"max_lifetime": f"{life} * (1.0 + math.random(0.0, 0.5))"}, "particle_motion_dynamic": {},
            "particle_appearance_billboard": billboard("variable.size", {"texture_width": 64, "texture_height": 16, "uv": ["math.floor(variable.particle_random_3 * 3.999) * 16.0", 0], "uv_size": [16, 16]}, "rotate_xyz"),
            "particle_appearance_tinting": {"color": [shade, shade, shade, alpha]}, "particle_appearance_lighting": {},
        }, pack.image(f"particle/{name}", sheet), "particles_alpha" if alpha == 1 else "particles_blend")


def build_fog(pack):
    def color(own, share, light):
        return "#" + "".join(f"{round(255 * min(1, (own[i] * share + USUAL_COLOR[i] * (1 - share)) * light)):02X}" for i in range(3))

    for gas, steps, own in (("smoke", SMOKE_FOG, SMOKE_COLOR), ("fumes", FUMES_FOG, FUMES_COLOR)):
        for depth, (sight, share) in enumerate(steps):
            for level, light in enumerate(LIGHTS):
                air = {"fog_start": round(sight * 0.1, 2), "fog_end": sight, "fog_color": color(own, share, light), "render_distance_type": "fixed"}
                name = f"{gas}_{depth}_{level}"
                pack.resource(f"fogs/{name}.json", {"format_version": "1.16.100", "minecraft:fog_settings": {
                    "description": {"identifier": full(f"fog_{name}")}, "distance": {"air": air, "weather": air}}})


def build(pack):
    build_sparks(pack)
    build_bursts(pack)
    build_puffs(pack)
    build_fog(pack)
