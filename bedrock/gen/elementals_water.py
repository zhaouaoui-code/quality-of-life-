"""The particles of grazes, waves and their balls. Above all the water of a wave ball that bursts.

It is made of the same drops as in Java (WaterPlume): drops pop out of the middle in all directions, jets of water shoot out between them, a fountain rises, and a fine mist flies as far as it hurts.
Particles of Bedrock don't know where they will end, so they are slowed down in a way that stops them there.
"""
from PIL import Image

from .lib import NS

WATERS = ["minecraft:water", "minecraft:flowing_water", "minecraft:bubble_column"]
WATER, FOAM = (0x3F / 255, 0xA9 / 255, 0xD6 / 255), (1, 1, 1)
SEE_THROUGH = .82
# Blocks per second and second, 0.05 per tick and tick in Java
GRAVITY = 20
# In the end 95 percent of the way are done.
SLOWING = 3


def build(pack):
    drops = pack.texture("entity/elemental/wave_splash")
    bits = pack.image("particle/bits", make_bits())
    for wet in (False, True):
        build_plume(pack, drops, wet)
    build_small_ones(pack, drops, bits)
    build_emitters(pack)


def make_bits():
    """Crumbs of a block: gray dots, which get the color of the block."""
    shades = (255, 225, 240, 200, 250, 215, 232, 245, 190, 220, 255, 208)
    picture = Image.new("RGBA", (16, 16))
    for i in range(256):
        shade = shades[(i * 7 + i // 16 * 5 + i * i % 11) % len(shades)]
        picture.putpixel((i % 16, i // 16), (shade, shade, shade, 255))
    return picture


def particle(pack, name, texture, components, material="particles_alpha"):
    components = {f"minecraft:{key}": value for key, value in components.items()}
    pack.resource(f"particles/{name}.json", {"format_version": "1.10.0", "particle_effect": {
        "description": {"identifier": f"{NS}:{name}", "basic_render_parameters": {"material": material, "texture": texture}}, "components": components}})


def build_plume(pack, texture, wet):
    """variable.radius is how far it gets, variable.time how long that takes in seconds, variable.bulk how big the drops are, and variable.count how many there are.
    variable.side says for each direction whether everything has to fly away from a wall: 1, -1, or 0 if nothing is there."""
    chance = "math.random(0.0, 1.0)"
    # Any direction, all of them equally often. In the air a little more of it goes up.
    more = 0 if wet else .22
    anywhere = f"variable.up = math.random(-1.0, 1.0); variable.turn = math.random(0.0, 360.0); variable.long = math.sqrt(1.0 + {2 * more:g} * variable.up + {more * more:g}); " \
               f"variable.flat = math.sqrt(1.0 - variable.up * variable.up) / variable.long; variable.up = (variable.up + {more:g}) / variable.long;"
    steep = "((math.mod(variable.jet * 4.0, variable.jets) + 0.5) / variable.jets)"
    # Around the middle, some of them flat and some of them steep, and no two bursts are the same.
    jet = f"variable.jet = math.random_integer(0, variable.jets - 1); variable.up = {f'1.8 * {steep} - 0.9' if wet else f'0.1 + 0.75 * {steep}'}; variable.flat = math.sqrt(1.0 - variable.up * variable.up); " \
          "variable.turn = 360.0 * (variable.jet + 0.5 * math.abs(math.sin(variable.jet * 77.0 + variable.emitter_random_1 * 360.0))) / variable.jets + 360.0 * variable.emitter_random_2;"
    # For each kind: what is remembered about a drop, how far it gets, how thick it is, for how long it can be seen, and how white it is
    kinds = {
        "drops": (f"variable.far = math.pow({chance}, 0.6); {anywhere}", "0.5 * (0.3 + 0.75 * variable.far)", "0.12 + 0.22 * variable.particle_random_1 + 0.14 * (1.0 - variable.far)",
                  "1.0 + 0.75 * variable.particle_random_2", "variable.particle_random_3"),
        "jets": (f"variable.far = {chance}; {jet}", "(0.55 + 0.2 * math.abs(math.cos(variable.jet * 131.0 + variable.emitter_random_1 * 360.0))) * (0.35 + 0.65 * variable.far)", "0.36 - 0.2 * variable.far",
                 "1.25 + 0.5 * variable.far", "0.4 + 0.6 * variable.far"),
        # It gets wider at the top.
        "fountain": (f"variable.far = {chance}; variable.turn = math.random(0.0, 360.0); variable.up = 1.0; variable.flat = (0.06 + 0.18 * variable.far * variable.far) * math.sqrt({chance});",
                     "0.12 + 0.6 * variable.far", "0.2 + 0.26 * variable.particle_random_1", "1.17 + 0.5 * variable.particle_random_2", "variable.particle_random_3"),
        "mist": (f"variable.far = {chance}; {anywhere}", "0.7 + 0.35 * variable.far", "0.07 + 0.07 * variable.particle_random_1", "1.08 + 0.58 * variable.particle_random_2", "0.6 + 0.4 * variable.particle_random_3"),
    }
    # Jets are not quite straight.
    aside = " + math.random(-0.035, 0.035)"
    for kind, (remembered, reach, thick, life, white) in kinds.items():
        direction = [turned(way + (aside if kind == "jets" else ""), axis) for axis, way in (("x", "variable.flat * math.cos(variable.turn)"), ("y", "variable.up"), ("z", "variable.flat * math.sin(variable.turn)"))]
        fast = f"variable.radius * ({reach}) * variable.drag"
        components = {
            "emitter_initialization": {"creation_expression": f"variable.drag = {SLOWING:g} / variable.time;"},
            "emitter_lifetime_once": {"active_time": .05},
            "emitter_rate_instant": {"num_particles": "variable.count"},
            "emitter_shape_point": {"offset": [f"{remembered} return 0.0;", 0, 0], "direction": direction},
            "particle_initial_speed": fast,
            "particle_lifetime_expression": {"max_lifetime": f"variable.time * ({life})"},
            "particle_initialization": {"per_render_expression": " ".join((
                # It swells quickly, and dries up slowly.
                f"variable.thick = 0.6 * variable.bulk * ({thick}) * math.min(variable.particle_age / (0.208 * variable.time), 1.0) * math.clamp((variable.particle_lifetime - variable.particle_age) / (0.583 * variable.time), 0.0, 1.0);",
                # The faster it is, the longer it gets.
                f"variable.long = 1.0 + 1.6 * math.min({fast} * math.exp(-variable.drag * variable.particle_age) / 20.0, 1.0);",
                # All of it is white in the beginning, and more of it under water.
                f"variable.foam = math.clamp(0.75 * math.max(1.0 - variable.particle_age / (0.75 * variable.time), 0.0) + 0.35 * ({white}){' + 0.3' if wet else ''}, 0.0, 1.0);"))},
            "particle_motion_dynamic": {"linear_acceleration": [0, 0 if wet else f"-{GRAVITY} * (1.0 + variable.drag * variable.particle_age)", 0], "linear_drag_coefficient": "variable.drag"},
            "particle_motion_collision": {"collision_radius": .03, "expire_on_contact": True},
            "particle_appearance_billboard": {
                "size": ["variable.thick * variable.long", "variable.thick"], "facing_camera_mode": "lookat_direction", "direction": {"mode": "derive_from_velocity", "min_speed_threshold": .05},
                # Not the same piece of the picture for all of them
                "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(variable.particle_random_4 * 4.0) * 4.0", 0], "uv_size": [4, 4]}},
            "particle_appearance_tinting": {"color": [*(f"math.lerp({a:.3f}, {b:g}, variable.foam)" for a, b in zip(WATER, FOAM)), SEE_THROUGH]},
        }
        if kind == "fountain":
            # It takes a moment to rise.
            del components["emitter_rate_instant"]
            components["emitter_lifetime_once"] = {"active_time": "variable.time * 0.25"}
            components["emitter_rate_steady"] = {"spawn_rate": "variable.count / (variable.time * 0.25)", "max_particles": "variable.count"}
        if wet:
            # It shines a little, or nobody would see it deep down in the sea.
            components["particle_expire_if_not_in_blocks"] = WATERS
        else:
            components["particle_expire_if_in_blocks"] = WATERS
            components["particle_appearance_lighting"] = {}
        particle(pack, f"splash_{kind}{'_wet' if wet else ''}", texture, components, "particles_blend")


def turned(way, axis):
    """Away from the wall, if there is one."""
    return f"variable.way = {way}; return variable.side.{axis} == 0.0 ? variable.way : math.abs(variable.way) * variable.side.{axis};"


def build_small_ones(pack, drops, bits):
    crumbs = {
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 1.2)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, -14, 0], "linear_drag_coefficient": .8},
        "particle_motion_collision": {"collision_drag": 6, "coefficient_of_restitution": .1, "collision_radius": .05},
        "particle_appearance_billboard": {
            "size": ["0.03 + 0.04 * variable.particle_random_1", "0.03 + 0.04 * variable.particle_random_1"], "facing_camera_mode": "lookat_xyz",
            "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(variable.particle_random_2 * 4.0) * 4.0", "math.floor(variable.particle_random_3 * 4.0) * 4.0"], "uv_size": [4, 4]}},
        "particle_appearance_lighting": {},
    }
    # Some of a block. variable.wide is how far around the middle they begin, and variable.speed how fast they jump up.
    particle(pack, "crumbs", bits, {
        "emitter_lifetime_once": {"active_time": .05},
        "emitter_rate_instant": {"num_particles": "variable.count"},
        "emitter_shape_point": {"offset": ["math.random(-variable.wide, variable.wide)", "math.random(0.0, 0.1)", "math.random(-variable.wide, variable.wide)"], "direction": ["math.random(-0.35, 0.35)", 1, "math.random(-0.35, 0.35)"]},
        "particle_initial_speed": "variable.speed * math.random(0.5, 1.0)",
        **crumbs,
        "particle_appearance_tinting": {"color": ["variable.color.r", "variable.color.g", "variable.color.b", 1]},
    })
    # Moss that falls off a graze, and more of it while it jumps
    for name, color in (("graze_moss", (.35, .43, .18)), ("pale_graze_moss", (.42, .45, .4))):
        for more, rate in (("", 20 / 12), ("_jumping", 20 / 3)):
            particle(pack, f"{name}{more}", bits, {
                "emitter_lifetime_looping": {"active_time": 1},
                "emitter_rate_steady": {"spawn_rate": round(rate, 2), "max_particles": 20},
                "emitter_shape_box": {"offset": [0, 1, 0], "half_dimensions": [.42, .45, .42], "direction": ["math.random(-1, 1)", "math.random(-1, 1)", "math.random(-1, 1)"]},
                "particle_initial_speed": .3,
                **crumbs,
                "particle_appearance_tinting": {"color": [*color, 1]},
            })
    bubble = {
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 1.6)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, .8, 0], "linear_drag_coefficient": 3},
        "particle_expire_if_not_in_blocks": WATERS,
        "particle_appearance_billboard": {"size": ["0.03 + 0.07 * variable.particle_random_1", "0.03 + 0.07 * variable.particle_random_1"], "facing_camera_mode": "lookat_xyz",
                                          "uv": {"texture_width": 128, "texture_height": 128, "uv": [0, 16], "uv_size": [8, 8]}},
        "particle_appearance_lighting": {},
    }
    for name, rate in (("wave_bubbles", 20), ("wave_bubbles_charged", 60)):
        particle(pack, name, "textures/particle/particles", {
            "emitter_lifetime_looping": {"active_time": 1},
            "emitter_rate_steady": {"spawn_rate": rate, "max_particles": 100},
            "emitter_shape_box": {"offset": [0, .9, 0], "half_dimensions": [.42, .9, .42], "direction": [0, 1, 0]},
            "particle_initial_speed": 1,
            **bubble,
        })
    particle(pack, "wave_ball_bubbles", "textures/particle/particles", {
        "emitter_lifetime_looping": {"active_time": 1},
        "emitter_rate_steady": {"spawn_rate": 60, "max_particles": 100},
        "emitter_shape_point": {"offset": ["math.random(-0.1, 0.1)", "math.random(0.0, 0.25)", "math.random(-0.1, 0.1)"]},
        "particle_initial_speed": 0,
        **bubble,
    })
    particle(pack, "wave_ball_drops", drops, {
        "emitter_lifetime_looping": {"active_time": 1},
        "emitter_rate_steady": {"spawn_rate": 60, "max_particles": 100},
        "emitter_shape_point": {"offset": ["math.random(-0.1, 0.1)", "math.random(0.0, 0.25)", "math.random(-0.1, 0.1)"]},
        "particle_initial_speed": 0,
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 1.0)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, -12, 0]},
        "particle_motion_collision": {"collision_radius": .03, "expire_on_contact": True},
        "particle_appearance_billboard": {"size": [.035, .035], "facing_camera_mode": "lookat_xyz",
                                          "uv": {"texture_width": 16, "texture_height": 16, "uv": ["math.floor(variable.particle_random_2 * 4.0) * 4.0", 0], "uv_size": [4, 4]}},
        "particle_appearance_tinting": {"color": [.35, .7, .95, 1]},
        "particle_appearance_lighting": {},
    })
    # Bubbles or little drops that fly apart where a wave ball bursts
    particle(pack, "splash_bubbles", "textures/particle/particles", {
        "emitter_lifetime_once": {"active_time": .05},
        "emitter_rate_instant": {"num_particles": "variable.count"},
        "emitter_shape_sphere": {"radius": 1.2, "direction": "outwards"},
        "particle_initial_speed": "math.random(0.5, 6.0)",
        **bubble,
    })
    particle(pack, "splash_sprinkle", "textures/particle/particles", {
        "emitter_lifetime_once": {"active_time": .05},
        "emitter_rate_instant": {"num_particles": "variable.count"},
        "emitter_shape_sphere": {"radius": 1.2, "direction": ["math.random(-1, 1)", "math.random(0.2, 1)", "math.random(-1, 1)"]},
        "particle_initial_speed": "math.random(1, 4)",
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.4, 1.0)"},
        "particle_motion_dynamic": {"linear_acceleration": [0, -14, 0], "linear_drag_coefficient": .4},
        "particle_motion_collision": {"collision_radius": .03, "expire_on_contact": True},
        "particle_expire_if_in_blocks": WATERS,
        "particle_appearance_billboard": {"size": [.1, .1], "facing_camera_mode": "lookat_xyz",
                                          "uv": {"texture_width": 128, "texture_height": 128, "uv": ["24 + math.floor(variable.particle_random_1 * 4.0) * 8", 8], "uv_size": [8, 8]}},
        "particle_appearance_lighting": {},
    })
    # A puff of fine water where a wave ball bursts
    particle(pack, "splash_puff", "textures/particle/particles", {
        "emitter_lifetime_once": {"active_time": .05},
        "emitter_rate_instant": {"num_particles": "variable.count"},
        "emitter_shape_point": {"offset": ["math.die_roll(3, -0.9, 0.9)", "math.die_roll(3, -0.9, 0.9)", "math.die_roll(3, -0.9, 0.9)"]},
        "particle_initial_speed": 0,
        "particle_lifetime_expression": {"max_lifetime": "0.4 / math.random(0.3, 1.0)"},
        "particle_motion_dynamic": {},
        "particle_appearance_billboard": {"size": ["0.06 + 0.07 * variable.particle_random_1", "0.06 + 0.07 * variable.particle_random_1"], "facing_camera_mode": "lookat_xyz",
                                          "uv": {"texture_width": 128, "texture_height": 128, "flipbook": {"base_UV": [56, 0], "size_UV": [8, 8], "step_UV": [-8, 0], "frames_per_second": 8, "max_frame": 8, "stretch_to_lifetime": True}}},
        "particle_appearance_tinting": {"color": ["0.31 * (0.8 + 0.2 * variable.particle_random_2)", "0.85 * (0.8 + 0.2 * variable.particle_random_2)", "0.91 * (0.8 + 0.2 * variable.particle_random_2)", 1]},
        "particle_appearance_lighting": {},
    })


def build_emitters(pack):
    """What grazes, waves and wave balls lose on their way."""
    def states(wanted):
        """Each state shows one effect, and every state can be reached from every other one."""
        return {name: {"particle_effects": [{"effect": effect}] if effect else [], "transitions": [{other: test} for other, (_, test) in wanted.items() if other != name]} for name, (effect, test) in wanted.items()}

    pale, still = f"query.property('{NS}:pale')", f"query.property('{NS}:stance') == 'stand'"
    charged = f"query.property('{NS}:charged')"
    pack.resource("animation_controllers/elementals.animation_controllers.json", {"format_version": "1.10.0", "animation_controllers": {
        f"controller.animation.{NS}.graze.moss": {"initial_state": "default", "states": states({
            "default": ("moss", f"!{pale} && {still}"), "jumping": ("moss_jumping", f"!{pale} && !({still})"),
            "pale": ("pale_moss", f"{pale} && {still}"), "pale_jumping": ("pale_moss_jumping", f"{pale} && !({still})")})},
        f"controller.animation.{NS}.wave.bubbles": {"initial_state": "default", "states": states({
            "default": (None, "!query.is_in_water"), "wet": ("bubbles", f"query.is_in_water && !{charged}"), "charged": ("bubbles_charged", f"query.is_in_water && {charged}")})},
        # Not right in front of the eyes of whoever threw it
        f"controller.animation.{NS}.wave_ball.trail": {"initial_state": "default", "states": states({
            "default": (None, "query.life_time <= 0.1"), "dry": ("drops", "query.life_time > 0.1 && !query.is_in_water"), "wet": ("bubbles", "query.life_time > 0.1 && query.is_in_water")})},
    }})
