"""Measures how fast the game is with an older release and with this version: a player who travels through new land, ten who stand in different places, and ten who ride in ten directions.

server.py does this for tests that have the lines "// release: <commit of the release>" and "// speed: compare". Every time it is the same world without any land, and each version is the first one once, because a machine gets slower or faster while it works.
"""
import json
import os
import re
import shutil
import time
from collections import Counter

import oldworld
import server as bedrock

ORDER = ("old", "new", "new", "old")
# What the game itself has in server.properties. The other tests are more patient.
WATCHDOG = {"script-watchdog-hang-threshold": 10000, "script-watchdog-spike-threshold": 100, "script-watchdog-slow-threshold": 10, "script-watchdog-memory-warning": 100}
SECONDS = os.sysconf("SC_CLK_TCK")


def worked(process):
    """How many seconds the processor has worked for the server."""
    numbers = open(f"/proc/{process.pid}/stat").read().rsplit(")", 1)[1].split()
    return (int(numbers[11]) + int(numbers[12])) / SECONDS


def play(server, name, players, profiled=False):
    """Runs the tests once. Returns the lines, and how long the processor worked between two marks. The profiler makes everything slower, so that time doesn't count then."""
    print(f"::group::{name}", flush=True)
    oldworld.let_go()
    start = time.time()
    process, work = bedrock.Server(server), {}
    players.watch(process)
    for part in ("travel", "standing", "ten directions"):
        if process.wait(f"MARK. {part} begins|TESTS DONE", 300):
            begin, since = worked(process.process), time.time()
            if profiled:
                profile(process, server, part)
            if process.wait(f"MARK. {part} ends|TESTS DONE", 300):
                work[part] = {"processor": round(worked(process.process) - begin, 1), "seconds": round(time.time() - since, 1)}
                process.say("script watchdog exportstats")
            if profiled and part == "travel":
                profile(process, server, "nine more come")
    process.wait("TESTS DONE", 300)
    process.stop()
    players.leave()
    for file in server.rglob("*"):
        if file.is_file() and "worlds" not in file.parts and file.stat().st_mtime > start:
            print("FILE", file, file.stat().st_size, file.read_text(errors="replace")[:1500] if "stat" in file.name.lower() or file.suffix == ".json" else "")
    print("::endgroup::", flush=True)
    return process.lines, work


def profile(process, server, part):
    """Lets the profiler of the game run for a while. All that it writes down has to fit into the memory for scripts."""
    process.say("script profiler start")
    time.sleep(20)
    process.say("script profiler stop")
    time.sleep(10)
    show_parts(server, part)


def show_parts(server, part):
    """Prints which parts of the add-on took how much time, out of what the profiler of the game wrote."""
    for file in server.rglob("*.cpuprofile"):
        profile, sums, files, ticks = json.loads(file.read_text()), Counter(), Counter(), [Counter()]
        nodes = {node["id"]: node["callFrame"] for node in profile["nodes"]}
        for node, micros in zip(profile["samples"], profile["timeDeltas"]):
            place, name = nodes[node]["url"].split("scripts/")[-1], nodes[node]["functionName"]
            # It looks several times in each millisecond. The time until the next tick is counted for whatever was last.
            if micros > 5000:
                place, name = "(nothing to do)", ""
                ticks.append(Counter())
            else:
                ticks[-1][f"{place} {name}"] += micros / 1000
            sums[f"{place} {name}"] += micros / 1000
            files[place] += micros / 1000
        print(f"PROFILE {part}: {sum(sums.values()):.0f} ms in {file.name}")
        for list in (files, sums):
            for what, millis in list.most_common(25):
                print(f"PROFILE   {millis:.1f} ms {what}")
        for tick in sorted(ticks, key=lambda tick: -sum(tick.values()))[:5]:
            print(f"PROFILE one tick of {sum(tick.values()):.0f} ms:", ", ".join(f"{what} {millis:.0f}" for what, millis in tick.most_common(8)))
        file.unlink()


def run(server, commit):
    work = server.parent / "speed"
    shutil.rmtree(work, ignore_errors=True)
    addons = {"old": oldworld.build_release(commit, work), "new": oldworld.build(oldworld.ROOT, work / "new")}
    file = server / "server.properties"
    text = re.sub(r"(?m)^script-watchdog.*\n", "", file.read_text())
    file.write_text(text + "".join(f"{key}={value}\n" for key, value in WATCHDOG.items()))
    shutil.copytree(server / "worlds/test", work / "world")
    wrong, lines, results, players = [], [], [], oldworld.Players()
    for i, which in enumerate((*ORDER, "new")):
        shutil.rmtree(server / "worlds/test")
        shutil.copytree(work / "world", server / "worlds/test")
        lists = oldworld.put_in(server, addons[which])
        oldworld.put_tests(server, lists)
        oldworld.activate(server / "worlds/test", lists)
        profiled = i == len(ORDER)
        said, took = play(server, f"{i + 1}: {addons[which].stem}{' with the profiler' if profiled else ''}", players, profiled)
        lines += said
        results.append((which if not profiled else "new with the profiler", took))
        wrong += [f"{which}: {line}" for line in said if "FAIL" in line]
        # The game warns in every tick while the scripts of the last ticks took 10 ms or more on average, and about a single tick of 100 ms
        slow, part = {}, "start"
        for line in said:
            if found := re.search(r"\[MARK\] (.*)", line):
                part = found.group(1).strip()
            if found := re.search(r"Slowdown from .* \((\d+)ms average", line):
                slow.setdefault(part, []).append(int(found.group(1)))
        print("SPEED", which, "warnings that scripts are slow:", ", ".join(f"{len(times)} after '{part}' ({max(times)} ms at most)" for part, times in slow.items()) or "none")
        for line in said:
            if "Watchdog" in line and "Slowdown" not in line:
                print("SPEED", which, line)
        for line in said:
            if "SPEED" in line:
                print(which, line.split("SPEED", 1)[1])
    for which, took in results:
        print("SPEED", which, took)
    return wrong, lines
