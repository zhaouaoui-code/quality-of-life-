#!/usr/bin/env python3
"""Builds the add-on for Minecraft Bedrock into bedrock/build.

    python3 bedrock/tools/build.py                      everything, and the .mcaddon file
    python3 bedrock/tools/build.py --tests obsidian     only the core and this area, with its tests
    python3 bedrock/tools/build.py --tests obsidian --whole    the tests of this area, but with everything in the add-on
"""
import argparse
import importlib
import io
import json
import re
import shutil
import sys
import zipfile
from pathlib import Path

from PIL import Image

HERE = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(HERE))
sys.dont_write_bytecode = True
from gen.lib import ENGINE, JAVA, ROOT, Pack  # noqa: E402

NAME = "Armors, Mushrooms, and Conveniences"
AREAS = json.loads((HERE / "areas.json").read_text())
VERSION = [int(part) for part in re.search(r"(?m)^version=([\d.]+)", (ROOT / "gradle.properties").read_text()).group(1).split(".")]
IDS = {"bp": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b001", "bp_data": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b002", "bp_script": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b003",
       "rp": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b004", "rp_data": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b005",
       "tests": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b006", "tests_script": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b007", "tests_data": "6f3c1a52-7d0e-4b7c-9a53-0a4f5de1b008"}


def manifests():
    # The version stands there as well, so that one can tell it from an older one in the settings of a world
    about = f"Version {'.'.join(map(str, VERSION))}. Alloys for armor, living mushrooms, a mushroom boss, ore gremlins, Thor's Hammer, dynamite and more."
    extra = {"authors": ["zhaouaoui-code"], "license": "MIT", "product_type": "addon"}
    bp = {"format_version": 2,
          "header": {"name": NAME, "description": about, "uuid": IDS["bp"], "version": VERSION, "min_engine_version": ENGINE},
          "modules": [{"type": "data", "uuid": IDS["bp_data"], "version": VERSION},
                      {"type": "script", "language": "javascript", "entry": "scripts/main.js", "uuid": IDS["bp_script"], "version": VERSION}],
          "dependencies": [{"uuid": IDS["rp"], "version": VERSION}, {"module_name": "@minecraft/server", "version": "2.12.0"}],
          "metadata": extra}
    rp = {"format_version": 2,
          "header": {"name": f"{NAME} (looks)", "description": about, "uuid": IDS["rp"], "version": VERSION, "min_engine_version": ENGINE, "pack_scope": "world"},
          "modules": [{"type": "resources", "uuid": IDS["rp_data"], "version": VERSION}],
          "dependencies": [{"uuid": IDS["bp"], "version": VERSION}],
          "metadata": extra}
    return bp, rp


def write_tests(out, areas):
    """The tests are an add-on of their own, which looks at the real one from outside. Only they need the Beta APIs, and those with the line "// experiments: none" do without."""
    tests = out / "tests"
    shutil.copytree(HERE / "tests", tests / "scripts")
    apis = {"@minecraft/server": "2.13.0-beta", "@minecraft/server-gametest": "1.0.0-beta"}
    if any("// experiments: none\n" in (HERE / "tests" / f"{area}.js").read_text() for area in areas if (HERE / "tests" / f"{area}.js").exists()):
        apis = {"@minecraft/server": "2.12.0"}
        harness = tests / "scripts/harness.js"
        harness.write_text(harness.read_text().replace('import { spawnSimulatedPlayer } from "@minecraft/server-gametest";', "const spawnSimulatedPlayer = undefined;"))
    for folder in ("structures", "loot_tables", "functions"):
        shutil.move(tests / "scripts" / folder, tests / folder)
    (tests / "manifest.json").write_text(json.dumps({
        "format_version": 2,
        "header": {"name": "Tests", "description": "Tests", "uuid": IDS["tests"], "version": VERSION, "min_engine_version": ENGINE},
        "modules": [{"type": "data", "uuid": IDS["tests_data"], "version": VERSION},
                    {"type": "script", "language": "javascript", "entry": "scripts/main.js", "uuid": IDS["tests_script"], "version": VERSION}],
        "dependencies": [{"module_name": name, "version": version} for name, version in apis.items()],
    }, indent=2))
    lines = [f'import "./{area}.js";' for area in areas if (HERE / "tests" / f"{area}.js").exists()]
    (tests / "scripts/main.js").write_text("\n".join(lines + ['import { run } from "./harness.js";', "run();", ""]))


def main():
    options = argparse.ArgumentParser()
    options.add_argument("--tests", help="build only these areas (with commas between them, or all) and their tests")
    options.add_argument("--whole", action="store_true", help="with --tests: build all areas, not only those that are tested")
    options.add_argument("--out", default=str(HERE / "build"))
    options = options.parse_args()
    out = Path(options.out)
    if out.exists():
        shutil.rmtree(out)
    areas = list(AREAS)
    partly = options.tests not in (None, "all") and not options.whole
    if partly:
        wanted = {"core", *options.tests.split(",")}
        areas = [a for a in AREAS if a in wanted or any(a in AREAS[other] for other in wanted)]
    pack = Pack(out)
    for area in areas:
        if (HERE / "gen" / f"{area}.py").exists():
            importlib.import_module(f"gen.{area}").build(pack)
    if partly:
        pack.leave_out_unfinished()
    pack.finish()
    bp, rp = manifests()
    pack.behavior("manifest.json", bp)
    pack.resource("manifest.json", rp)
    icon = Image.open(JAVA / "icon.png").convert("RGB").resize((256, 256), Image.Resampling.LANCZOS)  # Mojang's checker allows no larger one
    png = io.BytesIO()
    icon.save(png, "PNG", optimize=True)
    pack.behavior("pack_icon.png", png.getvalue())
    pack.resource("pack_icon.png", png.getvalue())
    pack.behavior("texts/en_US.lang", f"pack.name={NAME}\n")
    pack.behavior("texts/languages.json", ["en_US"])
    shutil.copytree(HERE / "scripts", pack.bp / "scripts", dirs_exist_ok=True)
    main_js = "".join(f'import "./areas/{a}.js";\n' for a in areas if (HERE / "scripts/areas" / f"{a}.js").exists())
    if options.tests:
        (pack.bp / "scripts/lib/testing.js").write_text("export const TESTING = true;\n")
        write_tests(out, areas if options.tests == "all" else options.tests.split(","))
    pack.behavior("scripts/main.js", main_js)
    for area in AREAS:
        file = pack.bp / "scripts/areas" / f"{area}.js"
        if area not in areas and file.exists():
            file.unlink()
    if not options.tests:
        file = out / f"armors-mushrooms-and-conveniences-bedrock-{'.'.join(map(str, VERSION))}.mcaddon"
        with zipfile.ZipFile(file, "w", zipfile.ZIP_DEFLATED) as bundle:
            for folder, name in ((pack.bp, "AMC_BP"), (pack.rp, "AMC_RP")):
                for path in sorted(folder.rglob("*")):
                    if path.is_file():
                        info = zipfile.ZipInfo(f"{name}/{path.relative_to(folder)}", (2027, 1, 1, 0, 0, 0))
                        info.compress_type = zipfile.ZIP_DEFLATED
                        bundle.writestr(info, path.read_bytes())
        print(file)
    print(f"{len(areas)} areas, {len(pack.written)} files")


if __name__ == "__main__":
    main()
