#!/usr/bin/env python3
"""Runs the add-on on a real Bedrock server.

    python3 bedrock/tools/server.py <folder of the server> plain     starts without any experiment, like the world of a player, and looks whether coffee trees grow there
    python3 bedrock/tools/server.py <folder of the server> tests     runs the tests, which need the Beta APIs
Fails if the server reports any error, or a test fails.
"""
import json
import re
import shutil
import struct
import subprocess
import sys
import threading
import time
from pathlib import Path

BUILD = Path(__file__).resolve().parents[1] / "build"
LIMIT = 1800
# Where these are in a world with the seed below, as x and z
LAND = {"savanna": (-472, -2840), "jungle": (1896, -1368)}
# What the server says about itself, not about the add-on
IGNORED = re.compile(r"Running AutoCompaction|NO LOG FILE|telemetry|Ipv6|IPv6|port|Session ID|Commit ID|Branch:|Build ID|Configuration:|player_idle|serveridentity|DTLS|NetherNet|0 blocks filled", re.I)
BAD = re.compile(r"\b(ERROR|WARN)\b|\[error\]|\[warning\]|Unhandled|Plugin \[", re.I)


def settings(server, seed, players):
    file = server / "server.properties"
    wanted = {"level-name": "test", "level-seed": seed, "gamemode": "survival", "difficulty": "normal", "allow-cheats": "true", "online-mode": "false", "allow-list": "false",
              "content-log-file-enabled": "true", "content-log-console-output-enabled": "true", "content-log-level": "info", "enable-lan-visibility": "false",
              "view-distance": "10", "tick-distance": "6", "max-threads": "0", "max-players": "40", "default-player-permission-level": players,
              "script-watchdog-enable-shutdown": "false", "script-watchdog-hang-threshold": "60000", "script-watchdog-spike-threshold": "5000"}
    text = file.read_text()
    for key, value in wanted.items():
        line = f"{key}={value}"
        text, found = re.subn(rf"(?m)^{key}=.*$", line, text)
        if not found:
            text += f"\n{line}"
    file.write_text(text + "\n")


def install(server, tests):
    world = server / "worlds/test"
    world.mkdir(parents=True, exist_ok=True)
    packs = {"behavior": [("bp", "amc_bp")] + ([("tests", "amc_tests")] if tests else []), "resource": [("rp", "amc_rp")]}
    for kind, entries in packs.items():
        listed = []
        for source, name in entries:
            target = server / f"{kind}_packs" / name
            shutil.rmtree(target, ignore_errors=True)
            shutil.copytree(BUILD / source, target)
            header = json.loads((target / "manifest.json").read_text())["header"]
            listed.append({"pack_id": header["uuid"], "version": header["version"]})
        (world / f"world_{kind}_packs.json").write_text(json.dumps(listed))


def asked_for(what):
    """What the files of the tests say about the world in a line of their own, such as "// world: normal", "// seed: 7" or "// players: visitor"."""
    scripts = BUILD / "tests/scripts"
    names = re.findall(r'import "\./(\w+\.js)"', (scripts / "main.js").read_text())
    found = [re.search(rf"(?m)^// {what}: (\S+)$", (scripts / name).read_text()) for name in names]
    return next((line.group(1) for line in found if line), None)


def wants_land():
    """Whether the tests need a normal world with caves and mountains."""
    return asked_for("world") == "normal"


def change_world(server, tests):
    """For the tests: makes the world flat, and turns the Beta APIs on, unless they have the line "// experiments: none". level.dat is little-endian NBT after a header of 8 bytes."""
    file = server / "worlds/test/level.dat"
    data = file.read_bytes()
    version, = struct.unpack("<I", data[:4])
    body = data[8:]

    def name(text):
        return struct.pack("<H", len(text)) + text.encode()

    def set_int(body, key, value):
        head = b"\x03" + name(key)
        at = body.find(head)
        if at < 0:
            return body[:3] + head + struct.pack("<i", value) + body[3:]
        return body[:at + len(head)] + struct.pack("<i", value) + body[at + len(head) + 4:]

    if tests and not wants_land():
        body = set_int(body, "Generator", 2)
    if tests and asked_for("experiments") != "none":
        flags = b"".join(b"\x01" + name(key) + b"\x01" for key in ("gametest", "experiments_ever_used", "saved_with_toggled_experiments"))
        entry = b"\x0a" + name("experiments")
        at = body.find(entry)
        body = body[:at + len(entry)] + flags + body[at + len(entry):] if at >= 0 else body[:3] + entry + flags + b"\x00" + body[3:]
    file.write_bytes(struct.pack("<II", version, len(body)) + body)


class Server:
    def __init__(self, folder, lines=()):
        self.lines = list(lines)
        self.seen = threading.Condition()
        self.process = subprocess.Popen(["./bedrock_server"], cwd=folder, env={"LD_LIBRARY_PATH": "."}, text=True, errors="replace",
                                        stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        threading.Thread(target=self._read, daemon=True).start()

    def _read(self):
        for line in self.process.stdout:
            print(line.rstrip(), flush=True)
            # A test that wants to read the answer of a command in the log writes this line
            if "[CONSOLE] " in line:
                self.say(line.split("[CONSOLE] ", 1)[1].strip())
            if "[RUN] " in line:
                subprocess.Popen(line.split("[RUN] ", 1)[1].strip(), shell=True, cwd=BUILD.parent)
            with self.seen:
                self.lines.append(line.rstrip())
                self.seen.notify_all()
        with self.seen:
            self.seen.notify_all()

    def wait(self, pattern, seconds):
        end = time.time() + seconds
        at = 0
        with self.seen:
            while True:
                while at < len(self.lines):
                    if re.search(pattern, self.lines[at]):
                        return True
                    at += 1
                if self.process.poll() is not None or time.time() > end:
                    return False
                self.seen.wait(1)

    def ask(self, command, pattern, seconds=60):
        """Says a command and waits for the answer to it."""
        with self.seen:
            at = len(self.lines)
        self.say(command)
        end = time.time() + seconds
        with self.seen:
            while time.time() < end and self.process.poll() is None:
                for line in self.lines[at:]:
                    if found := re.search(pattern, line):
                        return found
                at = len(self.lines)
                self.seen.wait(1)
        return None

    def say(self, command):
        self.process.stdin.write(command + "\n")
        self.process.stdin.flush()

    def stop(self):
        if self.process.poll() is None:
            self.say("stop")
        try:
            self.process.wait(60)
        except subprocess.TimeoutExpired:
            self.process.kill()
        time.sleep(1)


def count_trees(server, biome):
    """How many logs of coffee trees there are in the middle of a biome."""
    x, z = LAND[biome]
    server.say(f"tickingarea add {x - 48} 0 {z - 48} {x + 63} 0 {z + 63} {biome} true")
    time.sleep(30)
    count = 0
    for cx in range(x - 48, x + 64, 16):
        for cz in range(z - 48, z + 64, 16):
            # As many blocks as the game allows at once
            answer = server.ask(f"fill {cx} 60 {cz} {cx + 15} 187 {cz + 15} air replace quality_of_life:coffee_log", r"(\d+) blocks filled|No blocks filled|Cannot place|rror")
            count += int(answer.group(1) or 0) if answer else 0
    server.say(f"tickingarea remove {biome}")
    return count


def main():
    folder = Path(sys.argv[1]).resolve()
    tests = sys.argv[2] == "tests"
    settings(folder, tests and asked_for("seed") or "4242", tests and asked_for("players") or "operator")
    shutil.rmtree(folder / "worlds", ignore_errors=True)
    print("::group::first start, to make the world")
    first = Server(folder)
    started = first.wait("Server started", 120)
    first.stop()
    print("::endgroup::")
    if not started:
        sys.exit("The server does not start at all")
    change_world(folder, tests)
    if tests and asked_for("release"):
        # A world of an older release, which this one is put into
        import oldworld
        import speed
        report(*(speed if asked_for("speed") else oldworld).run(folder, asked_for("release")))
    install(folder, tests)
    server = Server(folder)
    wrong = []
    if not server.wait("Server started", 180):
        wrong.append("The server does not start with the add-on")
    elif tests:
        if not server.wait(r"TESTS DONE|CLOSE THE WORLD", LIMIT):
            wrong.append("The tests did not finish")
        elif any("CLOSE THE WORLD" in line for line in server.lines):
            # Like somebody who closes the world in the middle of everything, and opens it again
            server.stop()
            server = Server(folder, server.lines)
            if not server.wait(r"TESTS DONE", 300):
                wrong.append("The tests did not finish after the restart")
    else:
        # The world of the tests has experiments, so only this one tells what grows without them
        for biome in LAND:
            count = count_trees(server, biome)
            print(f"{count} logs of coffee trees in a {biome}")
            if not count:
                wrong.append(f"no coffee trees in a {biome}")
    server.stop()
    for line in server.lines:
        if "[TEST]" in line:
            if "FAIL" in line:
                wrong.append(line)
        elif BAD.search(line) and not IGNORED.search(line):
            wrong.append(line)
    report(wrong, server.lines)


def report(wrong, lines):
    """Ends with what went wrong."""
    passed = sum("[TEST] ok" in line for line in lines)
    print("=" * 30, "RESULT", "=" * 30)
    for line in list(dict.fromkeys(wrong))[:200]:
        print("WRONG", line)
    print(f"RESULT {passed} tests passed, {len(wrong)} problems")
    sys.exit(1 if wrong else 0)


if __name__ == "__main__":
    main()
