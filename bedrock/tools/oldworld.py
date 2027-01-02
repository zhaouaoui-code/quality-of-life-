"""What a player does who has a world of an older release: makes it with the add-on that was given out then, closes it, imports the new file, and opens it again, twice.

server.py does this for tests that have a line such as "// release: <commit of the release>".
"""
import json
import os
import re
import shutil
import signal
import subprocess
import sys
import threading
import zipfile
from pathlib import Path

import server as bedrock

ROOT = Path(__file__).resolve().parents[2]
PLAYER = ROOT / "bedrock/tools/player"
FOLDERS = {"behavior": ("AMC_BP", "amc_bp"), "resource": ("AMC_RP", "amc_rp")}
NAME = "Armors, Mushrooms, and Conveniences"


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
    return build(source, work / "old")


def put_in(server, addon):
    """Puts an add-on into the folders of the packs, in the place of the one that is there. That is what the game does with a file that has a higher version and the same ids. Returns the lists that name its packs."""
    lists = {}
    with zipfile.ZipFile(addon) as bundle:
        for kind, (inside, name) in FOLDERS.items():
            target = server / f"{kind}_packs" / name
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
    """Writes into the world which packs it uses, and in which version."""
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
                    self.running.append(subprocess.Popen(["node", "player.js", found.group(1)], cwd=PLAYER))
        threading.Thread(target=look, daemon=True).start()

    def leave(self):
        for process in self.running:
            if process.poll() is None:
                process.send_signal(signal.SIGKILL)
        self.running = []


def open_world(server, name, players, lines):
    """Starts the server and waits until the tests want to close the world or are done. Returns what it wrote, and whether there is more to do."""
    print(f"::group::{name}", flush=True)
    process = bedrock.Server(server)
    if players:
        players.watch(process)
    wrong = []
    if not process.wait("Server started", 180):
        wrong.append("The server does not start")
    elif not process.wait(r"TESTS DONE|CLOSE THE WORLD", bedrock.LIMIT):
        wrong.append("The tests did not finish")
    goes_on = any("CLOSE THE WORLD" in line for line in process.lines)
    process.stop()
    if players:
        players.leave()
    print("::endgroup::", flush=True)
    lines.append((name, process.lines))
    for line in process.lines:
        if "[TEST]" in line:
            if "FAIL" in line:
                wrong.append(line)
        elif bedrock.BAD.search(line) and not bedrock.IGNORED.search(line):
            wrong.append(line)
    return [f"{name}: {line}" for line in wrong], goes_on and not wrong_start(wrong)


def wrong_start(wrong):
    return any(line.startswith("The ") for line in wrong)


def run(server, commit):
    """Returns what went wrong, and how many tests passed."""
    work = server.parent / "oldworld"
    shutil.rmtree(work, ignore_errors=True)
    old = build_release(commit, work)
    new = build(ROOT, work / "new")
    print("from", old.name, "to", new.name)
    players = Players() if bedrock.asked_for("real") else None
    world, lines, wrong = server / "worlds/test", [], []
    lists = put_in(server, old)
    put_tests(server, lists)
    activate(world, lists)
    found, goes_on = open_world(server, f"with {old.stem}", players, lines)
    wrong += found
    if not goes_on:
        return wrong + ["The world was never closed"], lines
    # Whoever only imports the new file and opens the world has the old numbers in it
    before = json.dumps(lists, sort_keys=True)
    lists = put_in(server, new)
    put_tests(server, lists)
    for name in ("for the first time", "for the second time"):
        print("the world asks for", {file.name: json.loads(file.read_text()) for file in sorted(world.glob("world_*_packs.json"))})
        found, goes_on = open_world(server, f"with {new.stem} {name}", players, lines)
        wrong += found
        print("and after that for", {file.name: json.loads(file.read_text()) for file in sorted(world.glob("world_*pack*.json"))})
        if not any(NAME in line and ".".join(map(str, lists["behavior"][0]["version"])) in line for line in lines[-1][1]):
            wrong.append(f"{name}: the new packs are not in the world, {before}")
        if not goes_on:
            break
        activate(world, lists)
    return wrong, lines
