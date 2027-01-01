"""The French press: two roasted beans and a water bottle become one coffee in it."""
import json

from PIL import Image

from .dynamite_air import SMOKE, billboard, particle
from .lib import JAVA, block_model, full, resolve_model
from .lightning_looks import check_size

# From the weakest to the strongest, in the same order as in scripts/coffeepress/press.js
ROASTS = ["light", "mid", "dark"]
# What lies in a press, the weaker bean first
BEANS = ["none", *ROASTS, *(f"{weak}_{strong}" for i, weak in enumerate(ROASTS) for strong in ROASTS[i:])]
# How far it is: no water, water, three steps in which the coffee gets darker, and five in which the plunger goes down
STEPS = 10
WATER, PRESSING = 1, 5
DRINKS = ["water", *ROASTS]
# How far the plunger goes down in one step, in pixels
PUSH = 1.2
# The sides of the glass in dots of half the usual size, because they are so narrow: edges, and marks where it shines
MARKS = [[row.ljust(6, ".") for row in side] for side in (
    ["------", "------", "-", "-  ##", "- ##", "- #", "-", "-", "-", "-", "-", "-  #", "- #", "-", "-", "-", "-", "-", "-", "-"],
    ["------", "------", *["-"] * 18],
)]
TEXTS = {
    "empty": "Add 2 roasted coffee beans and a water bottle", "no_beans": "Add 2 roasted coffee beans", "one_bean": "Add 1 more roasted coffee bean", "no_water": "Add a water bottle",
    "brewing": "Brewing…", "ready": "Take the coffee with a glass bottle", "berries": "Dry the berries in a Pan first",
}


def build(pack):
    press(pack)
    steam(pack)
    bottle = "glass_bottle"
    pack.shaped("french_press", ["B", "P", "B"], {"B": bottle, "P": full("pan")}, "french_press",
                unlock=[{"item": full(name)} for name in ("pan", *(f"{roast}_roast_beans" for roast in ROASTS))])
    for key, text in TEXTS.items():
        pack.name(f"block.quality_of_life.french_press.{key}", text)


def state(name):
    return f"q.block_state('{full(name)}')"


def parts():
    """Everything that can be in a press, as bones of one model."""
    made = {"body": "french_press", **{f"plunger_{i}": "french_press_plunger_0" for i in range(STEPS - PRESSING + 1)}, **{f"drink_{drink}": f"french_press_{drink}" for drink in DRINKS},
            **{f"bean_{roast}_{place}": f"french_press_bean_{roast}_{place}" for roast in ROASTS for place in (1, 2)}}
    textures, bones = {}, []
    for bone, name in made.items():
        [model], more = block_model(name)
        bones.append({**model, "name": bone})
        textures.update(more)
    for depth, bone in enumerate(bone for bone in bones if bone["name"].startswith("plunger")):
        for cube in bone["cubes"]:
            cube["origin"][1] = round(cube["origin"][1] - PUSH * depth, 4)
    return bones, textures


def shown(step, beans):
    """What can be seen of a press. The drink hides the beans that it is made of."""
    weakest, *_ = beans.split("_")
    if step < WATER:
        inside = [f"bean_{roast}_{place}" for place, roast in enumerate(beans.split("_"), 1) if beans != "none"]
    else:
        inside = [f"drink_{DRINKS[min(step - WATER, DRINKS.index(weakest) if weakest in DRINKS else 1)]}"]
    return {"body", f"plunger_{max(step - PRESSING + 1, 0)}", *inside}


def solid_pictures(pack, bones):
    """All parts of a block have to be drawn in the same way, and half clear dots could hide what is behind them from some sides.

    So this glass is like that of the normal game: clear, with bright edges and a few marks. And the drink isn't clear at all.
    """
    faces = [face for cube in bones[0]["cubes"] for face in cube["uv"].values() if face["material_instance"] == "glass"]
    for side, face in enumerate(faces):
        face["uv"] = [3 * (side // 4), 0]
    picture, java = Image.new("RGBA", (32, 32)), Image.open(JAVA / "textures/block/french_press_glass.png").convert("RGBA")
    colors = {"#": java.getpixel((1, 1))[:3] + (255,), "-": java.getpixel((0, 1))[:3] + (255,)}
    for i, rows in enumerate(MARKS):
        for y, row in enumerate(rows):
            for x, mark in enumerate(row):
                if mark in colors:
                    picture.putpixel((6 * i + x, y), colors[mark])
    drink = Image.open(JAVA / "textures/block/french_press_drink.png").convert("RGBA")
    drink.putalpha(255)
    for name, made in (("french_press_glass", picture), ("french_press_drink", drink)):
        pack.terrain[full(name)] = {"textures": pack.image(f"block/{name}", made)}


def press(pack):
    bones, textures = parts()
    check_size(bones)
    solid_pictures(pack, bones)
    pack.geometry("blocks/french_press", "quality_of_life.french_press", bones, (16, 16), item_display_transforms={
        # Seen a little more from the side, and small enough for a slot
        **resolve_model("french_press")["display"], "gui": {"rotation": [30, 110, 0], "translation": [0, -1.3, 0], "scale": [0.74, 0.74, 0.74]}})

    def look(step, beans):
        seen = shown(step, beans)
        return {"identifier": "geometry.quality_of_life.french_press", "bone_visibility": {bone["name"]: False for bone in bones if bone["name"] not in seen}}

    looks = {}
    for step in range(STEPS):
        for beans in BEANS:
            looks.setdefault(json.dumps(look(step, beans)), []).append(f"({state('step')} == {step} && {state('beans')} == '{beans}')")
    empty = look(0, "none")
    looks.pop(json.dumps(empty))
    materials = {material: {"texture": full(source.split("/")[-1]) if material in ("glass", "drink") else pack.block_texture(source.split("/")[-1]), "render_method": "alpha_test"}
                 for material, source in textures.items() if material != "particle"}
    pack.block("french_press", {
        "geometry": empty,
        "material_instances": {"*": materials["metal"], **materials},
        "collision_box": [{"min": [4, 0, 4], "max": [12, 12, 12]}],
        "selection_box": {"origin": [-4, 0, -4], "size": [8, 12, 8]},
        "destructible_by_mining": {"base_time_to_destroy": 0.3},
        "destructible_by_explosion": {"explosion_resistance": 0.3},
        "light_dampening": 0,
        "map_color": "#a9b3bb",
        # What is in it would be lost
        "movable": {"movement_type": "immovable"},
        full("french_press"): {},
    }, states={"beans": BEANS, "step": {"values": {"min": 0, "max": STEPS - 1}}},
        # The side that the handle is on, to the right of whoever puts it down
        traits={"minecraft:placement_direction": {"enabled_states": ["minecraft:cardinal_direction"], "y_rotation_offset": 270}},
        permutations=[
            *((" || ".join(conditions), {"geometry": json.loads(made)}) for made, conditions in looks.items()),
            *((f"q.block_state('minecraft:cardinal_direction') == '{side}'", {"transformation": {"rotation": [0, angle, 0]}}) for side, angle in (("south", 0), ("east", 90), ("north", 180), ("west", -90))),
        ], category="items", name="French Press", sound="lantern")


def steam(pack):
    """Comes out of the spout for about as long as one step of the brewing takes."""
    particle(pack, "press_steam", {
        "emitter_rate_steady": {"spawn_rate": 4, "max_particles": 10}, "emitter_lifetime_once": {"active_time": 1.2},
        "emitter_shape_sphere": {"radius": 0.04, "direction": [0, 1, 0]},
        "particle_initial_speed": "math.random(0.1, 0.25)", "particle_motion_dynamic": {"linear_acceleration": [0, 0.15, 0]},
        "particle_lifetime_expression": {"max_lifetime": "math.random(0.8, 1.4)"},
        "particle_appearance_billboard": billboard("0.04 + variable.particle_random_1 * 0.03", SMOKE),
        "particle_appearance_tinting": {"color": [0.95, 0.95, 0.95, 0.6]}, "particle_appearance_lighting": {},
    }, material="particles_blend")
