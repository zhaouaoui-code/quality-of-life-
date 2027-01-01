"""Helpers that write the two packs of the add-on.

Everything that Java and Bedrock share (textures, names) is read from the Java mod next door, so that it exists only once.
Every area of the add-on (gen/<area>.py) has a function build(pack).
"""
import json
import math
import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/main/resources/assets/quality_of_life"
DATA = ROOT / "src/main/resources/data/quality_of_life"
NS = "quality_of_life"
ENGINE = [1, 26, 70]
FORMAT = "1.26.70"
# For the render controllers of things that fly or lie around: Bedrock paints whatever is hurt, dies or burns red for a moment, and a thrown one dies when it hits something
NEVER_RED = {color: {"r": 0.0, "g": 0.0, "b": 0.0, "a": 0.0} for color in ("is_hurt_color", "on_fire_color")}


def full(identifier):
    """Adds the namespace of the mod when there is none."""
    return identifier if ":" in identifier else f"{NS}:{identifier}"


def short(identifier):
    return identifier.split(":")[-1]


class Pack:
    def __init__(self, out):
        self.bp = out / "bp"
        self.rp = out / "rp"
        self.icons = {}
        self.terrain = {}
        self.flipbooks = []
        self.block_sounds = {}
        self.sounds = {}
        self.mob_sounds = {}
        self.names = {}
        self.java_names = json.loads((JAVA / "lang/en_us.json").read_text())
        self.written = {}

    # files

    def _write(self, root, path, content, area=None):
        target = root / path
        key = str(target)
        if key in self.written:
            raise ValueError(f"{path} is written twice")
        self.written[key] = True
        target.parent.mkdir(parents=True, exist_ok=True)
        if isinstance(content, bytes):
            target.write_bytes(content)
        elif isinstance(content, str):
            target.write_text(content)
        else:
            target.write_text(json.dumps(content, indent=2, ensure_ascii=False) + "\n")

    def behavior(self, path, content):
        """Writes a file into the behavior pack."""
        self._write(self.bp, path, content)

    def resource(self, path, content):
        """Writes a file into the resource pack."""
        self._write(self.rp, path, content)

    # textures

    def texture(self, source, target=None):
        """Copies a texture of the Java mod (such as "item/dynamite") and returns the path that the packs use for it."""
        file = source if isinstance(source, Path) else JAVA / "textures" / f"{source}.png"
        target = target or f"textures/{NS}/{source}"
        if str(self.rp / f"{target}.png") not in self.written:
            self.resource(f"{target}.png", file.read_bytes())
        return target

    def image(self, target, picture):
        """Writes a picture made with Pillow as a texture and returns its path."""
        path = f"textures/{NS}/{target}"
        file = self.rp / f"{path}.png"
        file.parent.mkdir(parents=True, exist_ok=True)
        if str(file) in self.written:
            raise ValueError(f"{path} is written twice")
        self.written[str(file)] = True
        picture.save(file)
        return path

    def icon(self, name, texture=None):
        """Registers an item icon. Animated textures of Java are cut down to their first frame, Bedrock can't animate icons."""
        name = short(name)
        if texture is None:
            texture = self.first_frame(f"item/{name}")
        self.icons[full(name)] = {"textures": texture}
        return full(name)

    def first_frame(self, source):
        from PIL import Image
        file = JAVA / "textures" / f"{source}.png"
        picture = Image.open(file).convert("RGBA")
        if picture.height == picture.width or not file.with_suffix(".png.mcmeta").exists():
            return self.texture(source)
        return self.image(f"{source}", picture.crop((0, 0, picture.width, picture.width)))

    def block_texture(self, name, source=None):
        """Registers a block texture, as an animated one if the Java mod animates it. Returns the name for material_instances."""
        name = short(name)
        source = source or f"block/{name}"
        path = self.texture(source)
        self.terrain[full(name)] = {"textures": path}
        meta = JAVA / "textures" / f"{source}.png.mcmeta"
        if meta.exists() and "animation" in json.loads(meta.read_text()):
            animation = json.loads(meta.read_text())["animation"]
            entry = {"flipbook_texture": path, "atlas_tile": full(name), "ticks_per_frame": animation.get("frametime", 1)}
            if "frames" in animation:
                entry["frames"] = [f["index"] if isinstance(f, dict) else f for f in animation["frames"]]
            if not animation.get("interpolate", False):
                entry["blend_frames"] = False
            self.flipbooks.append(entry)
        return full(name)

    # names

    def name(self, key, text):
        if key in self.names and self.names[key] != text:
            raise ValueError(f"{key} has two names")
        self.names[key] = text

    def java_name(self, kind, identifier):
        return self.java_names[f"{kind}.{NS}.{short(identifier)}"]

    @staticmethod
    def _menu(category, group, hidden):
        if hidden:
            return {"category": "none", **({"is_hidden_in_commands": True} if hidden == "everywhere" else {})}
        return {"category": category, **({"group": group} if group else {})}

    # items

    def item(self, identifier, components=None, category="items", group=None, name=None, icon=True, hidden=False):
        """An item with the icon and the name that it has in Java. Components are those of Bedrock, without "minecraft:" if you like.

        hidden=True hides it from the creative inventory, and hidden="everywhere" from commands as well.
        """
        made = {key if ":" in key else f"minecraft:{key}": value for key, value in (components or {}).items()}
        if icon is True:
            made.setdefault("minecraft:icon", self.icon(identifier))
        elif icon:
            made.setdefault("minecraft:icon", icon)
        menu = self._menu(category, group, hidden)
        self.name(f"item.{full(identifier)}", name or self.java_name("item", identifier))
        made.setdefault("minecraft:display_name", {"value": f"item.{full(identifier)}"})
        self.behavior(f"items/{short(identifier)}.json", {
            "format_version": FORMAT,
            "minecraft:item": {"description": {"identifier": full(identifier), "menu_category": menu}, "components": made},
        })

    # recipes

    @staticmethod
    def _ingredient(value):
        return value if isinstance(value, dict) else {"item": value if ":" in value else f"minecraft:{value}"}

    def shaped(self, name, pattern, key, result, count=1, unlock=None):
        """A recipe with a pattern. Items without a namespace belong to the normal game, so write full() for your own."""
        ingredients = {letter: self._ingredient(item) for letter, item in key.items()}
        self.behavior(f"recipes/{name}.json", {
            "format_version": "1.20.10",
            "minecraft:recipe_shaped": {
                "description": {"identifier": full(name)},
                "tags": ["crafting_table"],
                "pattern": pattern,
                "key": ingredients,
                "unlock": unlock or self._unlock(ingredients.values()),
                "result": {"item": full(result), "count": count},
            },
        })

    def shapeless(self, name, ingredients, result, count=1, unlock=None):
        ingredients = [self._ingredient(item) for item in ingredients]
        self.behavior(f"recipes/{name}.json", {
            "format_version": "1.20.10",
            "minecraft:recipe_shapeless": {
                "description": {"identifier": full(name)},
                "tags": ["crafting_table"],
                "ingredients": ingredients,
                "unlock": unlock or self._unlock(ingredients),
                "result": {"item": full(result), "count": count},
            },
        })

    @staticmethod
    def _unlock(ingredients):
        seen = []
        for item in ingredients:
            entry = {k: v for k, v in item.items() if k in ("item", "data", "tag")}
            if "item" in entry and entry not in seen:
                seen.append(entry)
        return seen or [{"context": "AlwaysUnlocked"}]

    # blocks

    def block(self, identifier, components, states=None, traits=None, permutations=None, category="construction", group=None,
              name=None, sound=None, hidden=False):
        made = {key if ":" in key else f"minecraft:{key}": value for key, value in components.items()}
        description = {"identifier": full(identifier), "menu_category": self._menu(category, group, hidden)}
        if states:
            description["states"] = {full(key): value for key, value in states.items()}
        if traits:
            description["traits"] = traits
        content = {"description": description, "components": made}
        if permutations:
            content["permutations"] = [{"condition": condition, "components": {k if ":" in k else f"minecraft:{k}": v for k, v in parts.items()}}
                                       for condition, parts in permutations]
        self.name(f"tile.{full(identifier)}.name", name or self.java_name("block", identifier))
        if sound:
            self.block_sounds[full(identifier)] = {"sound": sound}
        self.behavior(f"blocks/{short(identifier)}.json", {"format_version": FORMAT, "minecraft:block": content})

    # models

    def geometry(self, path, identifier, bones, texture_size=(64, 64), visible=(2, 2, (0, 1, 0)), **more):
        """Writes a model. path is such as "entity/graze" or "blocks/battery". More can be item_display_transforms."""
        self.resource(f"models/{path}.geo.json", {
            "format_version": "1.21.0",
            "minecraft:geometry": [{
                "description": {
                    "identifier": f"geometry.{identifier}", "texture_width": texture_size[0], "texture_height": texture_size[1],
                    "visible_bounds_width": visible[0], "visible_bounds_height": visible[1], "visible_bounds_offset": list(visible[2]),
                },
                "bones": bones, **more,
            }],
        })

    def sound(self, name, files, category="neutral", **options):
        """Defines a sound event from sounds of the normal game, such as sound("graze.land", ["sounds/random/explode1"])."""
        self.sounds[f"{NS}.{name}"] = {"category": category, "sounds": [f if isinstance(f, dict) else {"name": f, **options} for f in files]}
        return f"{NS}.{name}"

    def entity_sounds(self, identifier, events, volume=1.0, pitch=(0.8, 1.2)):
        """The sounds that a mob makes by itself, such as entity_sounds("graze", {"hurt": "hit.wood", "step": {"sound": "step.wood", "volume": .3, "pitch": 1}}).

        Other events are death, ambient, fall.small, fall.big, attack, shoot.
        """
        self.mob_sounds[full(identifier)] = {"volume": volume, "pitch": list(pitch) if isinstance(pitch, (tuple, list)) else pitch, "events": events}

    def leave_out_unfinished(self):
        """While only some areas are built, leaves out the recipes that need something from the others. The server would complain about each of them."""
        known = {file.stem for folder in ("items", "blocks") for file in (self.bp / folder).glob("*.json")}
        for file in (self.bp / "recipes").glob("*.json"):
            text = re.sub(r'"(identifier|tag)": "[^"]*"', "", file.read_text())
            if set(re.findall(rf'"{NS}:([a-z0-9_]+)"', text)) - known:
                file.unlink()

    def finish(self):
        self.resource("textures/item_texture.json", {"resource_pack_name": NS, "texture_name": "atlas.items", "texture_data": self.icons})
        self.resource("textures/terrain_texture.json", {
            "resource_pack_name": NS, "texture_name": "atlas.terrain", "padding": 8, "num_mip_levels": 4, "texture_data": self.terrain})
        if self.flipbooks:
            self.resource("textures/flipbook_textures.json", self.flipbooks)
        # finds pictures faster, and the two that belong to an open bundle only with it
        self.resource("textures/textures_list.json", sorted(str(file.relative_to(self.rp).with_suffix("").as_posix()) for file in self.rp.glob("textures/**/*.png")))
        if self.block_sounds:
            self.resource("blocks.json", {"format_version": "1.21.40", **self.block_sounds})
        if self.sounds:
            self.resource("sounds/sound_definitions.json", {"format_version": "1.20.20", "sound_definitions": self.sounds})
        if self.mob_sounds:
            self.resource("sounds.json", {"entity_sounds": {"entities": self.mob_sounds}})
        lines = "".join(f"{key}={text}\n" for key, text in sorted(self.names.items()))
        self.resource("texts/en_US.lang", lines)
        self.resource("texts/languages.json", ["en_US"])


class Model:
    """Turns a model that is written like in the Java mod (LayerDefinition, PartPose, CubeListBuilder) into bones of Bedrock.

    Coordinates and angles are exactly those of the Java code: y goes down, 24 is the ground, angles are radians.

        m = Model()
        m.part("body", at=(0, 24, 0), boxes=[(0, 0, -4, -12, -4, 8, 12, 8)])          # u, v, x, y, z, width, height, depth
        m.part("arm", "body", at=(4, -10, 0), turn=(0, 0, .2), boxes=[(32, 0, 0, 0, -1, 2, 8, 2, {"inflate": .1, "mirror": True})])
        pack.geometry("entity/thing", "quality_of_life.thing", m.bones(), (64, 64))
    """

    def __init__(self):
        self.parts = {}
        self.order = []

    def part(self, name, parent=None, at=(0, 0, 0), turn=(0, 0, 0), boxes=(), **extra):
        base = self.parts[parent]["origin"] if parent else (0, 0, 0)
        origin = tuple(base[i] + at[i] for i in range(3))
        cubes = []
        for box in boxes:
            u, v, x, y, z, w, h, d, *rest = box
            options = rest[0] if rest else {}
            cube = {"origin": [round(origin[0] + x, 4), round(24 - origin[1] - y - h, 4), round(origin[2] + z, 4)], "size": [w, h, d], "uv": [u, v]}
            cube.update(options)
            cubes.append(cube)
        bone = {"name": name}
        if parent:
            bone["parent"] = parent
        bone["pivot"] = [round(origin[0], 4), round(24 - origin[1], 4), round(origin[2], 4)]
        if any(turn):
            bone["rotation"] = [round(math.degrees(angle), 3) for angle in turn]
        if cubes:
            bone["cubes"] = cubes
        bone.update(extra)
        self.parts[name] = {"origin": origin, "bone": bone}
        self.order.append(name)
        return self

    def bones(self):
        return [self.parts[name]["bone"] for name in self.order]


def block_model(name, sizes=None):
    """Turns a block model of the Java mod (models/block/<name>.json) into bones of Bedrock.

    Returns (bones, textures): textures maps the material names used in the model to the textures of the Java mod.
    """
    model = resolve_model(name)
    textures = model.get("textures", {})
    cubes = []
    for element in model["elements"]:
        a, b = element["from"], element["to"]
        uvs = {side: face.get("uv") or default_uv(side, a, b) for side, face in element["faces"].items()}
        if element.get("rotation", {}).get("rescale"):
            a, b = rescaled(element["rotation"], a), rescaled(element["rotation"], b)
        cube = {"origin": [round(8 - b[0], 4), round(a[1], 4), round(a[2] - 8, 4)], "size": [round(b[i] - a[i], 4) for i in range(3)]}
        if "rotation" in element:
            r = element["rotation"]
            o = r["origin"]
            turn = [0, 0, 0]
            if "axis" in r:
                turn["xyz".index(r["axis"])] = r["angle"]
            else:
                turn = [r.get(axis, 0) for axis in "xyz"]
            cube["pivot"] = [round(8 - o[0], 4), o[1], round(o[2] - 8, 4)]
            cube["rotation"] = [-turn[0], -turn[1], turn[2]]
        faces = {}
        for side, face in element["faces"].items():
            uv = uvs[side]
            material = face["texture"].lstrip("#")
            entry = {"uv": [uv[0], uv[1]], "uv_size": [round(uv[2] - uv[0], 4), round(uv[3] - uv[1], 4)], "material_instance": material}
            if side in ("up", "down"):
                # Bedrock looks at these two sides from the other end
                entry["uv"] = [uv[2], uv[3]]
                entry["uv_size"] = [round(uv[0] - uv[2], 4), round(uv[1] - uv[3], 4)]
            if face.get("rotation"):
                entry["uv_rotation"] = face["rotation"]
            faces[side] = entry
        cube["uv"] = faces
        cubes.append(cube)
    return [{"name": "block", "pivot": [0, 0, 0], "cubes": cubes}], {k: resolve_texture(textures, v) for k, v in textures.items()}


def rescaled(rotation, corner):
    """Java makes some turned parts longer, so that they end where the straight ones do."""
    factor = 1 / math.cos(math.radians(rotation["angle"]))
    return [value if axis == rotation["axis"] else middle + (value - middle) * factor for axis, value, middle in zip("xyz", corner, rotation["origin"])]


def resolve_texture(textures, value):
    while isinstance(value, str) and value.startswith("#"):
        value = textures[value[1:]]
    return value


def resolve_model(name):
    model = json.loads((JAVA / "models/block" / f"{short(name).removeprefix('block/')}.json").read_text())
    parent = model.get("parent", "")
    if "elements" not in model and parent.startswith(f"{NS}:block/"):
        base = resolve_model(parent.split("/", 1)[1])
        return {**base, **model, "textures": {**base.get("textures", {}), **model.get("textures", {})}, "elements": base["elements"]}
    return model


def default_uv(side, a, b):
    return {"down": [a[0], 16 - b[2], b[0], 16 - a[2]], "up": [a[0], a[2], b[0], b[2]],
            "north": [16 - b[0], 16 - b[1], 16 - a[0], 16 - a[1]], "south": [a[0], 16 - b[1], b[0], 16 - a[1]],
            "west": [a[2], 16 - b[1], b[2], 16 - a[1]], "east": [16 - b[2], 16 - b[1], 16 - a[2], 16 - a[1]]}[side]
