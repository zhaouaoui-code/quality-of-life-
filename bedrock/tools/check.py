#!/usr/bin/env python3
"""Looks for mistakes that a server can't see, because only the game on a phone or a computer loads the looks of the add-on.

    python3 bedrock/tools/check.py [folder of Mojang's bedrock-samples]

Everything that a file refers to has to exist, in this add-on or in the normal game.
"""
import json
import re
import sys
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parents[1]
BP, RP = HERE / "build/bp", HERE / "build/rp"
NS = "quality_of_life:"
wrong = []


def load(file):
    text = file.read_text(encoding="utf-8-sig")
    try:
        return json.loads(text)
    except json.JSONDecodeError:
        text = re.sub(r'("(?:\\.|[^"\\])*")|//[^\n]*|/\*.*?\*/', lambda m: m.group(1) or "", text, flags=re.S)
        return json.loads(re.sub(r",(\s*[}\]])", r"\1", text))


def files(root, *parts):
    for part in parts:
        for file in sorted((root / part).rglob("*.json")) if (root / part).exists() else []:
            yield file


def say(file, text):
    wrong.append(f"{file.relative_to(HERE / 'build')}: {text}")


class Known:
    """What exists in a resource pack."""

    def __init__(self, root):
        self.root = root
        self.geometry, self.cubes, self.animations, self.controllers, self.particles = {}, {}, {}, {}, {}
        if not root:
            return
        for file in files(root, "models"):
            data = load(file)
            for entry in data.get("minecraft:geometry", []):
                self.geometry[entry["description"]["identifier"]] = {b["name"].lower() for b in entry.get("bones", [])}
                self.cubes[entry["description"]["identifier"]] = [cube for b in entry.get("bones", []) for cube in b.get("cubes", [])]
            for key, value in data.items():
                if key.startswith("geometry."):
                    self.geometry[key.split(":")[0]] = {b["name"].lower() for b in value.get("bones", [])}
        for file in files(root, "animations"):
            self.animations.update({k: (file, v) for k, v in load(file).get("animations", {}).items()})
        for file in files(root, "animation_controllers"):
            self.animations.update({k: (file, v) for k, v in load(file).get("animation_controllers", {}).items()})
        for file in files(root, "render_controllers"):
            self.controllers.update(load(file).get("render_controllers", {}))
        for file in files(root, "particles"):
            effect = load(file)["particle_effect"]
            self.particles[effect["description"]["identifier"]] = (file, effect)
        sounds = root / "sounds/sound_definitions.json"
        self.sounds = set()
        if sounds.exists():
            data = load(sounds)
            self.sounds = set(data.get("sound_definitions", data))

    def has_texture(self, path):
        return self.root and any((self.root / f"{path}{end}").exists() for end in (".png", ".tga", ".texture_set.json", ".jpg"))


def main():
    vanilla_root = Path(sys.argv[1]) / "resource_pack" if len(sys.argv) > 1 else None
    vanilla_bp = Path(sys.argv[1]) / "behavior_pack" if len(sys.argv) > 1 else None
    own, vanilla = Known(RP), Known(vanilla_root)
    strict = vanilla_root is not None

    def texture(file, path):
        if not own.has_texture(path) and not vanilla.has_texture(path) and (strict or "quality_of_life" in path):
            say(file, f"there is no texture {path}")

    def known(file, what, name, mine, theirs):
        if name not in mine and name not in theirs and (strict or "quality_of_life" in name):
            say(file, f"there is no {what} {name}")

    icons = load(RP / "textures/item_texture.json")["texture_data"]
    terrain = load(RP / "textures/terrain_texture.json")["texture_data"]
    vanilla_icons = load(vanilla_root / "textures/item_texture.json")["texture_data"] if strict else {}
    vanilla_terrain = load(vanilla_root / "textures/terrain_texture.json")["texture_data"] if strict else {}
    for name, data in (("item_texture.json", icons), ("terrain_texture.json", terrain)):
        for entry in data.values():
            paths = entry["textures"]
            if isinstance(paths, dict):
                paths = paths.get("variations", [paths])
            paths = paths if isinstance(paths, list) else [paths]
            for path in paths:
                texture(RP / "textures" / name, path if isinstance(path, str) else path["path"])
    names = dict(line.split("=", 1) for line in (RP / "texts/en_US.lang").read_text().splitlines() if "=" in line)

    items, blocks, entities = {}, {}, {}
    for file in files(BP, "items"):
        item = load(file)["minecraft:item"]
        items[item["description"]["identifier"]] = (file, item)
        icon = item["components"].get("minecraft:icon")
        for name in [icon] if isinstance(icon, str) else list((icon or {}).get("textures", {}).values()):
            if name not in icons and name not in vanilla_icons:
                say(file, f"there is no icon {name}")
        title = item["components"].get("minecraft:display_name", {}).get("value", "")
        if title not in names:
            say(file, "it has no name")
        if "\\n" in names.get(title, "") and {"minecraft:durability", "minecraft:repairable", "minecraft:wearable"} & set(item["components"]):
            say(file, "its name has several lines, and all of them would be in the text box of an anvil")
    for file in files(BP, "blocks"):
        block = load(file)["minecraft:block"]
        name = block["description"]["identifier"]
        blocks[name] = (file, block)
        if f"tile.{name}.name" not in names:
            say(file, "it has no name")
        states = block["description"].get("states", {})
        count = 1
        for value in states.values():
            count *= len(value) if isinstance(value, list) else value["values"]["max"] - value["values"]["min"] + 1
        if count > 1024:
            say(file, f"it has {count} states, which is a lot")
        materials, shapes = {}, set()
        for parts in [block["components"]] + [p["components"] for p in block.get("permutations", [])]:
            materials.update(parts.get("minecraft:material_instances", {}))
            for material in parts.get("minecraft:material_instances", {}).values():
                if isinstance(material, dict) and "texture" in material and material["texture"] not in terrain and material["texture"] not in vanilla_terrain:
                    say(file, f"there is no block texture {material['texture']}")
            shape = parts.get("minecraft:geometry")
            shape = shape.get("identifier") if isinstance(shape, dict) else shape
            if shape and not shape.startswith("minecraft:geometry."):
                known(file, "model", shape, own.geometry, vanilla.geometry)
                shapes.add(shape)
        cubes = [cube for shape in shapes for cube in own.cubes.get(shape, [])]
        faces = {face.get("material_instance", "*") for cube in cubes if isinstance(cube["uv"], dict) for face in cube["uv"].values()}
        if cubes:
            for material in materials.keys() - faces - {"*", *(own for own in materials.values() if isinstance(own, str))}:
                say(file, f"no face of its models has the material {material}")
        for shape in shapes:
            for axis in range(3):
                ends = [cube["origin"][axis] + more for cube in own.cubes.get(shape, []) for more in (0, cube["size"][axis])]
                if ends and max(ends) - min(ends) > 30:
                    say(file, f"its model {shape} is larger than 30 pixels")
        for condition in block.get("permutations", []):
            for state in re.findall(r"block_state\('([^']+)'\)", condition["condition"]):
                if state.startswith(NS) and state not in states:
                    say(file, f"it has no state {state}")
    for file in files(BP, "entities"):
        entity = load(file)["minecraft:entity"]
        entities[entity["description"]["identifier"]] = (file, entity)

    def shining_textures(looks):
        """The textures that are drawn with a material which shines and is clear in places."""
        def named(kind, text, lists):
            """Everything that a formula of a render controller can mean, also by a list."""
            words = {word.lower() for word in re.findall(r"[\w.]+", text)}
            words |= {entry.lower() for name, entries in lists.items() if name.lower() in words for entry in entries}
            return [value for key, value in looks.get(kind, {}).items() if f"{kind[:-1]}.{key}".lower() in words]

        found = set()
        for entry in looks.get("render_controllers", []):
            for name in [entry] if isinstance(entry, str) else entry:
                controller = own.controllers.get(name, {})
                lists = {key: value for kind in controller.get("arrays", {}).values() for key, value in kind.items()}
                materials = [material for part in controller.get("materials", []) for formula in part.values() for material in named("materials", formula, lists)]
                if any(material.startswith("entity_emissive_alpha") for material in materials):
                    found.update(path for formula in controller["textures"] for path in named("textures", formula, lists))
        return sorted(found)

    def check_looks(file, looks, kind):
        for path in looks.get("textures", {}).values():
            texture(file, path)
        for path in shining_textures(looks):
            if (RP / f"{path}.png").exists() and any(a == 0 and (r or g or b) for _, (r, g, b, a) in Image.open(RP / f"{path}.png").convert("RGBA").getcolors(1 << 24)):
                say(file, f"{path} is clear at some dots that have a color, but what shines only leaves out what is clear and black")
        bones = set()
        for shape in looks.get("geometry", {}).values():
            known(file, "model", shape, own.geometry, vanilla.geometry)
            bones |= own.geometry.get(shape, vanilla.geometry.get(shape, set()))
        for controller in looks.get("render_controllers", []):
            for name in [controller] if isinstance(controller, str) else controller:
                known(file, "render controller", name, own.controllers, vanilla.controllers)
        listed = looks.get("animations", {})
        for short, name in listed.items():
            known(file, "animation", name, own.animations, vanilla.animations)
            if name in own.animations and bones and kind == "entity":
                for bone in own.animations[name][1].get("bones", {}):
                    if bone.lower() not in bones:
                        say(own.animations[name][0], f"{name} moves the bone {bone}, which {looks['identifier']} does not have")
        for entry in looks.get("scripts", {}).get("animate", []):
            for short in [entry] if isinstance(entry, str) else entry:
                if short not in listed:
                    say(file, f"it plays {short}, but does not list it")
        for particle in looks.get("particle_effects", {}).values():
            known(file, "particle", particle, own.particles, vanilla.particles)
        for sound in looks.get("sound_effects", {}).values():
            known(file, "sound", sound, own.sounds, vanilla.sounds)
        egg = looks.get("spawn_egg")
        if egg:
            if "texture" in egg and egg["texture"] not in icons and egg["texture"] not in vanilla_icons:
                say(file, f"there is no icon {egg['texture']}")
            if f"item.spawn_egg.entity.{looks['identifier']}.name" not in names:
                say(file, "its spawn egg has no name")

    seen = set()
    for file in files(RP, "entity"):
        looks = load(file)["minecraft:client_entity"]["description"]
        seen.add(looks["identifier"])
        check_looks(file, looks, "entity")
        if looks["identifier"] not in entities and not looks["identifier"].startswith("minecraft:"):
            say(file, "the behavior pack does not have this entity")
    for name, (file, entity) in entities.items():
        if name.startswith("minecraft:"):
            continue
        if name not in seen:
            say(file, "the resource pack does not have this entity")
        if f"entity.{name}.name" not in names:
            say(file, "it has no name")
        text = file.read_text()
        for table in re.findall(r'"table": *"([^"]+)"', text):
            if not (BP / table).exists() and not (strict and (vanilla_bp / table).exists()):
                say(file, f"there is no loot table {table}")
    for file in files(RP, "attachables"):
        looks = load(file)["minecraft:attachable"]["description"]
        # those for players are named after the item, and say which one it is
        for name in looks.get("item", [looks["identifier"]]):
            if name not in items and not name.startswith("minecraft:"):
                say(file, f"the behavior pack does not have the item {name}")
        check_looks(file, looks, "attachable")
    for name, (file, effect) in own.particles.items():
        texture(file, effect["description"]["basic_render_parameters"]["texture"])
        pages = effect["components"].get("minecraft:particle_appearance_billboard", {}).get("uv", {}).get("flipbook", {})
        for name in ("size_UV", "step_UV", "frames_per_second"):
            if re.search("[a-z]", json.dumps(pages.get(name, 0))):
                say(file, f"{name} of a flipbook can't be a formula")
    if (RP / "sounds.json").exists():
        for name, mob in load(RP / "sounds.json")["entity_sounds"]["entities"].items():
            if name not in entities:
                say(RP / "sounds.json", f"there is no entity {name}")
            for sound in mob["events"].values():
                known(RP / "sounds.json", "sound", sound["sound"] if isinstance(sound, dict) else sound, own.sounds, vanilla.sounds)
    everything = set(items) | set(blocks) | {tag for _, item in items.values() for tag in item["components"].get("minecraft:tags", {}).get("tags", [])}
    for file in files(BP, "recipes", "loot_tables"):
        for name in re.findall(r'"(quality_of_life:[a-z0-9_./]+)"', file.read_text()):
            if name not in everything and '"identifier": "%s"' % name not in file.read_text() and name not in entities:
                say(file, f"there is no item {name}")
    for folder in ("scripts",):
        for file in sorted((BP / folder).rglob("*.js")):
            text = re.sub(r"/\*.*?\*/|//[^\n]*", "", file.read_text(), flags=re.S)
            for name in re.findall(r"(?:spawnParticle|showParticle)\((?:[^,()]+(?:\([^)]*\))?, *)?\"([^\"]+)\"", text):
                known(file, "particle", name, own.particles, vanilla.particles)
            for name in re.findall(r"playSound\((?:[^,()\"]+(?:\([^)]*\))?, *)?\"([^\"]+)\"", text):
                known(file, "sound", name, own.sounds, vanilla.sounds)
            for names_of_two in re.findall(r"playSound\([^;]*?\? *\"([^\"]+)\" *: *\"([^\"]+)\"", text):
                for name in names_of_two:
                    known(file, "sound", name, own.sounds, vanilla.sounds)
            for name in re.findall(r"spawnEntity\(\"(quality_of_life:[^\"]+)\"", text):
                if name not in entities:
                    say(file, f"there is no entity {name}")
    print("\n".join(dict.fromkeys(wrong)))
    print(f"looked at {len(items)} items, {len(blocks)} blocks, {len(entities)} entities, {len(own.particles)} particles: {len(wrong)} mistakes")
    sys.exit(1 if wrong else 0)


if __name__ == "__main__":
    main()
