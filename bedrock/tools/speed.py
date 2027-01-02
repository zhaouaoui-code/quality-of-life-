"""Measures how fast the game is with an older release and with this version: a player who travels through new land, ten who stand in different places, and ten who ride in ten directions.

server.py does this for tests that have the lines "// release: <commit of the release>" and "// speed: compare". Every time it is the same world without any land, and each version is the first one once, because a machine gets slower or faster while it works.
With "// speed: again" the older release makes the land first, and every time it is a copy of that world: the first part of the test makes it, and the second one is measured.
"""
import json
import os
import re
import shutil
import time
from collections import Counter
from pathlib import Path

import oldworld
import server as bedrock

ORDER = ("old", "new", "new", "old")
# What the game itself has in server.properties. The other tests are more patient.
WATCHDOG = {"script-watchdog-hang-threshold": 10000, "script-watchdog-spike-threshold": 100, "script-watchdog-slow-threshold": 10, "script-watchdog-memory-warning": 100}
# The game doesn't say how much memory scripts need, only when it is more than this, in megabytes. So one of the runs of the new version asks for half as much.
MEMORY = (100, 100, 50, 100, 100)
SECONDS = os.sysconf("SC_CLK_TCK")
# What is measured, and how many times as much as with the older release the processor may work then. New land has more in it now.
# Around old land, the land that is still missing is made before anybody gets there. That costs nothing any more when it is done, so nothing may be left of it at home.
PARTS = {"compare": {"travel": 2.2, "standing": 3, "ten directions": 1.4}, "again": {"at home": 3, "there": 3, "back": 2.5, "at home again": 1.3}}
# What of that is in the ticks, in the thread with this name, and how many milliseconds more than with the older release that may be in each of them on average.
TICKS, MORE = "MC_SERVER", {"compare": 8, "again": 6}
# How long a tick may take, in milliseconds, how many seconds of work don't matter, and how often the game may say that the scripts of some ticks were slow.
LONGEST, ANYWAY, SLOWDOWNS = 250, 2, {"compare": 20, "again": 0}


def worked(process):
    """How many seconds the processor has worked for the server."""
    numbers = open(f"/proc/{process.pid}/stat").read().rsplit(")", 1)[1].split()
    return (int(numbers[11]) + int(numbers[12])) / SECONDS


def threads(process):
    """The same for each kind of thread of the server. Only one of them does the ticks, and the others make and load land and send it to players."""
    work = Counter()
    for file in Path(f"/proc/{process.pid}/task").glob("*/stat"):
        name, numbers = file.read_text().split("(", 1)[1].rsplit(")", 1)
        work[name] += sum(map(int, numbers.split()[11:13])) / SECONDS
    return work


def play(server, name, players, profiled=False):
    """Runs the tests once. Returns the lines, and how long the processor worked between two marks. The profiler makes everything slower, so that time doesn't count then."""
    print(f"::group::{name}", flush=True)
    oldworld.let_go()
    process, work = bedrock.Server(server), {}
    players.watch(process)
    for part in PARTS[bedrock.asked_for("speed")]:
        if process.wait(f"MARK. {part} begins|TESTS DONE", 300):
            begin, each, since = worked(process.process), threads(process.process), time.time()
            if profiled:
                profile(process, server, part)
            if process.wait(f"MARK. {part} ends|TESTS DONE", 300):
                each = threads(process.process) - each
                work[part] = {"processor": round(worked(process.process) - begin, 1), "ticks": round(each[TICKS], 1), "seconds": round(time.time() - since, 1)}
                print(f"SPEED threads, {part}:", ", ".join(f"{thread} {seconds:.1f}" for thread, seconds in each.most_common(6)))
            if profiled and part == "travel":
                profile(process, server, "nine more come")
    process.wait("TESTS DONE", 300)
    process.stop()
    players.leave()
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


def too_slow(runs):
    """In which parts the new version is slow, in the lines of each time that it ran. The machine can be busy with something else once, so only what is slow every time counts."""
    times = {}
    for line in (line for lines in runs for line in lines):
        if found := re.search(r"SPEED ([a-z ]+) (\{.*\})", line):
            times.setdefault(found.group(1), []).append(json.loads(found.group(2)))
    return [f"{part}: {took[0]['ticks']} ticks took {min(one['seconds'] for one in took)} seconds, and the longest one {min(one['longest'][0] for one in took)} ms" for part, took in times.items()
            if min(one["seconds"] for one in took) > took[0]["ticks"] / 20 * 1.02 or min(one["longest"][0] for one in took) > LONGEST]


def mistakes(lines, kind):
    """What the new version says that it should not say: that it is slow, or anything else that is wrong."""
    slow = [line for line in lines if "[Watchdog]" in line and "Slowdown" in line]
    wrong = [f"{len(slow)} times scripts were slow, first {slow[0]}"] if len(slow) > SLOWDOWNS[kind] else []
    return wrong + [line for line in lines if line not in slow and ("FAIL" in line or "[Watchdog]" in line or "[TEST]" not in line and bedrock.BAD.search(line) and not bedrock.IGNORED.search(line))]


def too_much_work(results, kind):
    """In which parts the processor works too much with the new version, compared to the older one. Each has done all of them twice."""
    wrong = []
    for part, times in PARTS[kind].items():
        if any(part not in took for _, took in results):
            wrong.append(f"{part}: it was not measured every time")
            continue
        ours = {name: [took[part] for which, took in results if which == name] for name in ("old", "new")}
        old, new = (sum(took["processor"] for took in ours[name]) for name in ("old", "new"))
        more = (sum(took["ticks"] for took in ours["new"]) - sum(took["ticks"] for took in ours["old"])) * 50 / sum(took["seconds"] for took in ours["new"])
        print(f"SPEED {part}: the processor works {old:.1f} seconds with the older release and {new:.1f} with the new one, {new / old:.2f} times as much, and {more:.1f} ms more in each tick")
        if new > old * times + ANYWAY * ORDER.count("new"):
            wrong.append(f"{part}: the processor works {new:.1f} seconds instead of {old:.1f}")
        if more > MORE[kind]:
            wrong.append(f"{part}: each tick takes {more:.1f} ms more")
    return wrong


def run(server, commit):
    work = server.parent / "speed"
    shutil.rmtree(work, ignore_errors=True)
    addons = {"old": oldworld.build_release(commit, work), "new": oldworld.build(oldworld.ROOT, work / "new")}
    file = server / "server.properties"
    text = re.sub(r"(?m)^script-watchdog.*\n", "", file.read_text())
    kind, wrong, lines, results, runs, players = bedrock.asked_for("speed"), [], [], [], [], oldworld.Players()
    if kind == "again":
        lists = oldworld.put_in(server, addons["old"])
        oldworld.put_tests(server, lists)
        oldworld.activate(server / "worlds/test", lists)
        wrong, goes_on = oldworld.open_world(server, f"{addons['old'].stem} makes the land", players, lines)
        if not goes_on:
            return wrong + ["There is no old land"], lines
    shutil.copytree(server / "worlds/test", work / "world")
    for i, which in enumerate((*ORDER, "new")):
        shutil.rmtree(server / "worlds/test")
        shutil.copytree(work / "world", server / "worlds/test")
        lists = oldworld.put_in(server, addons[which])
        oldworld.put_tests(server, lists)
        oldworld.activate(server / "worlds/test", lists)
        file.write_text(text + "".join(f"{key}={value}\n" for key, value in (WATCHDOG | {"script-watchdog-memory-warning": MEMORY[i]}).items()))
        profiled = i == len(ORDER)
        if profiled:
            # This time doesn't count, so the add-on can say which land it asks for
            (server / "behavior_packs" / oldworld.FOLDERS["behavior"][1] / "scripts/lib/testing.js").write_text("export const TESTING = true;\n")
        said, took = play(server, f"{i + 1}: {addons[which].stem}{' with the profiler' if profiled else ''}", players, profiled)
        lines += said
        results.append((which if not profiled else "new with the profiler", took))
        # The profiler makes everything slower
        if which == "new" and not profiled:
            runs.append(said)
            # Half of the memory is only a question
            wrong += [f"{i + 1}, {which}: {line}" for line in mistakes(said, kind) if "High memory" not in line or MEMORY[i] == max(MEMORY)]
        else:
            wrong += [f"{i + 1}, {which}: {line}" for line in said if "FAIL" in line]
        # The game warns in every tick while the scripts of the last ticks took 10 ms or more on average, and about a single tick of 100 ms
        slow, part = {}, "start"
        for line in said:
            if found := re.search(r"\[MARK\] (.*)", line):
                part = found.group(1).strip()
            if found := re.search(r"Slowdown from .* \((\d+)ms average", line):
                slow.setdefault(part, []).append(int(found.group(1)))
        print("SPEED", which, "warnings that scripts are slow:", ", ".join(f"{len(times)} after '{part}' ({max(times)} ms at most)" for part, times in slow.items()) or "none")
        print("SPEED", which, f"needs {'more' if any('High memory' in line for line in said) else 'less'} than {MEMORY[i]} MB for scripts")
        for line in said:
            if "Watchdog" in line and "Slowdown" not in line:
                print("SPEED", which, line)
        for line in said:
            if "SPEED" in line:
                print(which, line.split("SPEED", 1)[1])
    for which, took in results:
        print("SPEED", which, took)
    return wrong + too_slow(runs) + too_much_work(results, kind), lines
