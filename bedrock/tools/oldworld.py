"""What a player does who has a world of an older release: makes it with the add-on that was given out then, closes it, imports the new file, and opens it again, twice.

server.py does this for tests that have a line such as "// release: <commit of the release>".
"""
import hashlib
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import threading
import time
import zipfile
from pathlib import Path

import land
import server as bedrock

ROOT = Path(__file__).resolve().parents[2]
PLAYER = ROOT / "bedrock/tools/player"
# The SHA-256 of the files that players got.
GIVEN = {"1d1f991ebd6dceefe5e5cd3cae311875aaf730c5": "bd07e2a3433459a967690b3c8eca64fe8a1efa261b51a228963073a4b2ef862a"}
FOLDERS = {"behavior": ("AMC_BP", "amc_bp"), "resource": ("AMC_RP", "amc_rp")}


def build(source, out):
    """Builds the file that players get. Returns where it is."""
    subprocess.run([sys.executable, source / "bedrock/tools/build.py", "--out", out], check=True)
    return next(out.glob("*.mcaddon"))


def build_release(commit, work):
    """Builds the file of an older release out of its last commit."""
    source = work / "source"
    source.mkdir(parents=True)
    if subprocess.run(["git", "cat-file", "-e", commit], cwd=ROOT, stderr=subprocess.DEVNULL).returncode:
        subprocess.run(["git", "fetch", "-q", "--depth", "1", "origin", commit], cwd=ROOT, check=True)
    files = subprocess.run(["git", "archive", commit], cwd=ROOT, check=True, stdout=subprocess.PIPE).stdout
    subprocess.run(["tar", "x", "-C", source], input=files, check=True)
    addon = build(source, work / "old")
    if commit in GIVEN and hashlib.sha256(addon.read_bytes()).hexdigest() != GIVEN[commit]:
        raise SystemExit(f"{addon.name} is not the file that players got")
    return addon


def put_in(server, addon, only=None, beside=""):
    """Puts an add-on, or only one of its packs, into the folders of the packs, in the place of the one that is there. That is what the game should do with a file that has a higher version and the same ids. Or beside it, in folders with another ending. Returns the lists that name its packs."""
    lists = {}
    with zipfile.ZipFile(addon) as bundle:
        for kind, (inside, name) in FOLDERS.items():
            if only not in (None, kind):
                continue
            target = server / f"{kind}_packs" / (name + beside)
            shutil.rmtree(target, ignore_errors=True)
            for entry in bundle.namelist():
                if entry.startswith(inside + "/"):
                    file = target / entry[len(inside) + 1:]
                    file.parent.mkdir(parents=True, exist_ok=True)
                    file.write_bytes(bundle.read(entry))
            header = json.loads((target / "manifest.json").read_text())["header"]
            lists[kind] = [{"pack_id": header["uuid"], "version": header["version"]}]
    return lists


def put_tests(server, lists):
    """The tests are an add-on of their own, and the same one in every version."""
    target = server / "behavior_packs/amc_tests"
    shutil.rmtree(target, ignore_errors=True)
    shutil.copytree(bedrock.BUILD / "tests", target)
    header = json.loads((target / "manifest.json").read_text())["header"]
    lists["behavior"].append({"pack_id": header["uuid"], "version": header["version"]})


def activate(world, lists):
    """Writes into the world which packs it uses, and in which version. The game does that when somebody picks them in the settings of the world. Without it the world asks for the old ones, which are not there any more, and opens without the add-on."""
    for kind, entries in lists.items():
        (world / f"world_{kind}_packs.json").write_text(json.dumps(entries))


class Players:
    """Real players, who come when a test writes "[PLAYER] name" into the log."""

    def __init__(self):
        self.running = []
        subprocess.run(["npm", "install", "--ignore-scripts", "--no-audit", "--no-fund", "--loglevel=error"], cwd=PLAYER, check=True)

    def watch(self, server):
        def look():
            at = 0
            while True:
                with server.seen:
                    while at == len(server.lines):
                        if server.process.poll() is not None:
                            return
                        server.seen.wait(1)
                    line = server.lines[at]
                at += 1
                if found := re.search(r"\[PLAYER\] (\w+)", line):
                    self.running.append(subprocess.Popen(f"for i in 1 2 3 4 5 6 7 8; do node player.js {found.group(1)} && break; sleep 2; done", shell=True, cwd=PLAYER, start_new_session=True))
        threading.Thread(target=look, daemon=True).start()

    def leave(self):
        for process in self.running:
            if process.poll() is None:
                os.killpg(process.pid, signal.SIGKILL)
        self.running = []


def let_go(seconds=90):
    """Waits until nothing belongs to the port of the last server any more. Linux keeps its connections for a minute, and nobody could join a server that starts meanwhile."""
    since = time.time()
    while time.time() < since + seconds and (left := subprocess.run(["ss", "-Htan", "sport = :19132"], capture_output=True, text=True).stdout.strip()):
        time.sleep(1)
    print(f"waited {time.time() - since:.0f} seconds for the port, left: {left}", flush=True)


def open_world(server, name, players, lines, tests=True):
    """Starts the server and waits until the tests want to close the world or are done. Returns what went wrong, and whether there is more to do."""
    print(f"::group::{name}", flush=True)
    world = server / "worlds/test"
    print("the world asks for", {file.name: json.loads(file.read_text()) for file in sorted(world.glob("world_*_packs.json"))}, flush=True)
    if players:
        let_go()
    process = bedrock.Server(server)
    if players:
        players.watch(process)
    wrong = []
    if not process.wait("Server started", 180):
        wrong.append("The server does not start")
    elif not tests:
        time.sleep(30)
    elif not process.wait(r"TESTS DONE|CLOSE THE WORLD", bedrock.LIMIT):
        wrong.append("The tests did not finish")
    goes_on = not wrong and (not tests or any("CLOSE THE WORLD" in line for line in process.lines))
    process.stop()
    if players:
        players.leave()
    print("::endgroup::", flush=True)
    lines += process.lines
    for line in process.lines:
        if "[TEST]" in line:
            if "FAIL" in line:
                wrong.append(line)
        elif bedrock.BAD.search(line) and not bedrock.IGNORED.search(line) and not (MISSING.search(line) and EXPECTED in name):
            wrong.append(line)
    return [f"{name}: {line}" for line in wrong], goes_on


# What the packs are like each time that the world is opened again: the new ones, the old ones, or none. Somebody may have forgotten one of them, or both.
# Beside: the old ones are still installed beside the new ones and active, and then somebody picks the new ones.
OPENINGS = {
    None: [("new", "new"), ("new", "new")],
    "forgotten": [(None, None), ("new", "new"), ("new", "new")],
    "behavior": [("new", "old"), ("new", "new")],
    "resource": [("old", "new"), ("new", "new")],
    "beside": [("old", "old"), ("new", "new")],
}
EXPECTED = "not as it should be"
MISSING = re.compile(r"Configured pack|depend", re.I)


def run(server, commit):
    """Returns what went wrong, and what the server wrote."""
    work = server.parent / "oldworld"
    shutil.rmtree(work, ignore_errors=True)
    addons = {"old": build_release(commit, work), "new": build(ROOT, work / "new")}
    players = Players() if bedrock.asked_for("real") else None
    world, lines = server / "worlds/test", []
    lists = put_in(server, addons["old"])
    put_tests(server, lists)
    activate(world, lists)
    wrong, goes_on = open_world(server, f"with {addons['old'].stem}", players, lines)
    if not goes_on:
        return wrong + ["The world was never closed"], lines
    if bedrock.wants_land():
        shutil.copytree(world / "db", work / "db")
    opened = bedrock.asked_for("opened")
    for i, kinds in enumerate(OPENINGS[opened], 1):
        has_all = kinds == ("new", "new")
        lists = {"behavior": [], "resource": []}
        for kind, which in zip(FOLDERS, kinds):
            shutil.rmtree(server / f"{kind}_packs" / FOLDERS[kind][1], ignore_errors=True)
            if which:
                lists |= put_in(server, addons[which], kind)
                if opened == "beside":
                    put_in(server, addons["old" if which == "new" else "new"], kind, "_beside")
        if any(kinds):
            put_tests(server, lists)
        activate(world, lists)
        found, goes_on = open_world(server, f"opened {i} with {kinds[0]} behavior and {kinds[1]} resources, {'as it should be' if has_all else EXPECTED}", players, lines, any(kinds))
        wrong += found
        if not goes_on:
            break
    if bedrock.wants_land():
        wrong += land.report(work / "db", world / "db")
    return wrong, lines
