"""Reads the blocks of a Bedrock world out of its files while no server uses them, and tells what is different in the land that an older copy of it has.

    python3 bedrock/tools/land.py <folder db of the older copy> <folder db of the world>
"""
import os
import re
import struct
import sys
import zlib
from collections import Counter
from pathlib import Path

import numpy as np

SUBCHUNK, BLOCK_ENTITIES, FINISHED = 47, 49, 54
# What the game does by itself in a world that is open for a while: grass spreads and dies, copper gets green, and water, lava, sand and plants come and go. Everything else is the work of somebody.
SOIL = r"grass_block|dirt|grass_path|farmland|podzol|mycelium"
COMES_AND_GOES = (r"air|(flowing_)?(water|lava)|(red_)?sand|gravel|(small|medium|large)_amethyst_bud|amethyst_cluster|(brown|red)_mushroom|(short|tall)_grass|(large_)?fern|deadbush|glow_lichen|snow_layer|fire|pointed_dripstone"
                  r"|vine|cave_vines\w*|seagrass|kelp|reeds|cactus|bamboo|sweet_berry_bush|wheat|carrots|potatoes|beetroot")
BY_ITSELF = re.compile(rf"minecraft:({SOIL}) minecraft:({SOIL})|minecraft:({COMES_AND_GOES}) minecraft:({COMES_AND_GOES})|minecraft:(flowing_)?(water|lava) minecraft:(obsidian|cobblestone|stone)"
                       r"|minecraft:\w*copper\w* minecraft:(exposed|weathered|oxidized)_\w*copper\w*")
# And these only change their states: plants grow, leaves look whether they have to fall, bees bring honey, and villagers open doors and sleep.
CHANGES = re.compile(rf"minecraft:({SOIL}|{COMES_AND_GOES}|\w*leaves\w*|bee_nest|big_dripleaf|\w+_door|bed)")


def varint(data, at):
    value = shift = 0
    while True:
        byte = data[at]
        at += 1
        value |= (byte & 127) << shift
        if byte < 128:
            return value, at
        shift += 7


def block_of(data, offset, size):
    """A block of a table. The game packs them with zlib."""
    body, kind = data[offset:offset + size], data[offset + size]
    return zlib.decompress(body, 15 if kind == 2 else -15) if kind else body


def entries(block):
    """The keys and values in a block. Each key only says what is different from the one before."""
    end, = struct.unpack_from("<I", block, len(block) - 4)
    end, at, key = len(block) - 4 - 4 * end, 0, b""
    while at < end:
        shared, at = varint(block, at)
        rest, at = varint(block, at)
        size, at = varint(block, at)
        key = key[:shared] + block[at:at + rest]
        yield key, block[at + rest:at + rest + size]
        at += rest + size


def table(data):
    """Everything in one file of the kind .ldb."""
    _, at = varint(data, len(data) - 48)
    _, at = varint(data, at)
    offset, at = varint(data, at)
    size, at = varint(data, at)
    for _, place in entries(block_of(data, offset, size)):
        offset, at = varint(place, 0)
        size, at = varint(place, at)
        yield from entries(block_of(data, offset, size))


def journal(data):
    """What was written last is only in a file of the kind .log, in the same form as in a table."""
    record, at = b"", 0
    while at + 7 <= len(data):
        if 32768 - at % 32768 < 7:
            at += 32768 - at % 32768
            continue
        size, kind = struct.unpack_from("<HB", data, at + 4)
        if not kind:
            at += 32768 - at % 32768
            continue
        part = data[at + 7:at + 7 + size]
        at += 7 + size
        record = part if kind in (1, 2) else record + part
        if kind not in (1, 4):
            continue
        number, count = struct.unpack_from("<QI", record)
        place = 12
        for i in range(count):
            lives = record[place]
            size, place = varint(record, place + 1)
            key, place, value = record[place:place + size], place + size, b""
            if lives:
                size, place = varint(record, place)
                value, place = record[place:place + size], place + size
            yield key + struct.pack("<Q", (number + i) << 8 | lives), value


def chunks(folder):
    """All land of the Overworld that is finished, as it is saved: the pieces of 16 x 16 x 16 blocks, what else is known about some of their blocks, and the names of the chunks."""
    newest = {}
    for file in sorted(Path(folder).iterdir()):
        if file.suffix not in (".ldb", ".log"):
            continue
        for key, value in (table if file.suffix == ".ldb" else journal)(file.read_bytes()):
            name, (number,) = key[:-8], struct.unpack("<Q", key[-8:])
            if len(name) == 10 and name[8] == SUBCHUNK or len(name) == 9 and name[8] in (BLOCK_ENTITIES, FINISHED):
                if name not in newest or newest[name][0] < number:
                    newest[name] = number, value
    lives = {name: value for name, (number, value) in newest.items() if number & 1}
    done = {name[:8] for name, value in lives.items() if name[8:] == bytes([FINISHED]) and struct.unpack("<I", value)[0] == 2}
    return {name: value for name, value in lives.items() if len(name) == 10 and name[:8] in done}, {name[:8]: value for name, value in lives.items() if name[8:] == bytes([BLOCK_ENTITIES]) and name[:8] in done}, done


def states(folder):
    """How far each chunk of the Overworld is: 2 is finished, and the others still get trees, ores and caves."""
    newest = {}
    for file in sorted(Path(folder).iterdir()):
        if file.suffix in (".ldb", ".log"):
            for key, value in (table if file.suffix == ".ldb" else journal)(file.read_bytes()):
                name, (number,) = key[:-8], struct.unpack("<Q", key[-8:])
                if len(name) == 9 and name[8] == FINISHED and (name not in newest or newest[name][0] < number):
                    newest[name] = number, value
    return {struct.unpack("<ii", name[:8]): struct.unpack("<I", value)[0] for name, (number, value) in newest.items() if number & 1}


def show(folder):
    """Prints maps of the land, a digit for each chunk."""
    left = states(folder)
    while left:
        near, island = [next(iter(left))], {}
        while near:
            x, z = near.pop()
            if (x, z) in left:
                island[x, z] = left.pop((x, z))
                near += [(x + a, z + c) for a in (-1, 0, 1) for c in (-1, 0, 1)]
        west, north = min(x for x, _ in island), min(z for _, z in island)
        print(f"land from {west * 16} {north * 16}, {sum(state == 2 for state in island.values())} of {len(island)} chunks are finished")
        for z in range(north, max(z for _, z in island) + 1):
            print("  " + "".join(str(island.get((x, z), ".")) for x in range(west, max(x for x, _ in island) + 1)))


SIZES = {1: 1, 2: 2, 3: 4, 4: 8, 5: 4, 6: 8}


def skip(data, at, kind):
    """Goes past one value of NBT, as text if it is one."""
    if kind in SIZES:
        return data[at:at + SIZES[kind]].hex(), at + SIZES[kind]
    if kind == 8:
        size, = struct.unpack_from("<H", data, at)
        return data[at + 2:at + 2 + size].decode(errors="replace"), at + 2 + size
    if kind == 9:
        inside, count = data[at], struct.unpack_from("<i", data, at + 1)[0]
        at, all = at + 5, []
        for _ in range(count):
            value, at = skip(data, at, inside)
            all.append(value)
        return all, at
    if kind == 10:
        all = {}
        while data[at]:
            inside = data[at]
            size, = struct.unpack_from("<H", data, at + 1)
            name = data[at + 3:at + 3 + size].decode()
            all[name], at = skip(data, at + 3 + size, inside)
        return all, at + 1
    count, = struct.unpack_from("<i", data, at)
    return "", at + 4 + count * {7: 1, 11: 4, 12: 8}[kind]


def boxes(data):
    """What is in the chests and the like of a chunk, by their places."""
    at, all = 0, {}
    while at < len(data):
        size, = struct.unpack_from("<H", data, at + 1)
        found, at = skip(data, at + 3 + size, 10)
        # The game writes down that something isn't worn once it has read the item
        for item in found.get("Items", []):
            if item.get("tag") == {"Damage": "00000000"}:
                del item["tag"]
        # Those that nobody has opened yet only know what they will have
        if inside := {key: value for key, value in found.items() if key in ("Items", "LootTable", "LootTableSeed")}:
            all[tuple(struct.unpack("<i", bytes.fromhex(found[axis]))[0] for axis in "xyz")] = f"{found['id']} {inside}"
    return all


def blocks(piece):
    """The blocks in a piece, as names and states, and for each place which of them it is."""
    if not piece[1]:
        return [("minecraft:air", "")], np.zeros(4096, int)
    at = 3 if piece[0] == 9 else 2
    bits = piece[at] >> 1
    at += 1
    places = np.zeros(4096, int)
    if bits:
        each = 32 // bits
        words = np.frombuffer(piece, "<u4", -(-4096 // each), at)
        places = ((words[:, None] >> (np.arange(each) * bits).astype("u4")) & (1 << bits) - 1).reshape(-1)[:4096].astype(int)
        at += 4 * len(words)
    count = 1
    if bits or piece[at] != 10:
        count, = struct.unpack_from("<i", piece, at)
        at += 4
    names = []
    for _ in range(count):
        found, at = skip(piece, at + 3, 10)
        names.append((found["name"], " ".join(f"{key}={value}" for key, value in sorted(found["states"].items()))))
    return names, places


def compare(before, after):
    """What is in the land of the older copy now. Returns how many chunks there are, how many of them are lost, for each kind of change how often it is there and where first, the same for blocks that only have other states, and how many chests and the like there are and which of them have something else in them."""
    (old, had, done), (new, has, still) = chunks(before), chunks(after)
    changes, states, first = Counter(), Counter(), {}
    lost = done - still
    for name in {*old, *(key for key in new if key[:8] in done)}:
        if old.get(name) == new.get(name) or name[:8] in lost:
            continue
        air = bytes([9, 0, name[9]])
        (names, places), (others, now) = blocks(old.get(name, air)), blocks(new.get(name, air))
        pairs = places * len(others) + now
        for pair in np.unique(pairs):
            a, b = names[pair // len(others)], others[pair % len(others)]
            if a == b:
                continue
            where = np.flatnonzero(pairs == pair)
            x, z, y = *struct.unpack("<ii", name[:8]), struct.unpack("b", name[9:])[0]
            found, what = (changes, (a[0], b[0])) if a[0] != b[0] else (states, (" ".join(a), " ".join(b)))
            found[what] += len(where)
            first.setdefault(what, (x * 16 + int(where[0] >> 8), y * 16 + int(where[0] & 15), z * 16 + int(where[0] >> 4 & 15)))
    count, other = 0, []
    for name in done - lost:
        kept, now = boxes(had.get(name, b"")), boxes(has.get(name, b""))
        count += len(kept)
        for place, text in kept.items():
            if (here := now.get(place, "nothing")) != text:
                same = len(os.path.commonprefix([text, here]))
                other.append(f"{place}: {text[max(same - 60, 0):same + 240]} -> {here[max(same - 60, 0):same + 240]}")
    return len(done), len(lost), changes, states, first, count, other


def report(before, after):
    """Prints what is different, and returns what should not be."""
    show(before)
    count, lost, changes, states, first, filled, other = compare(before, after)
    print(f"{count} finished chunks in the old land, {lost} of them lost, {sum(changes.values())} blocks that are different, {sum(states.values())} that only have other states, {filled} chests and the like, {len(other)} of them with something else in them")
    for (a, b), often in (changes + states).most_common(80):
        print(f"  {often} {a} -> {b}, first at {first[a, b]}")
    wrong = [f"{often} blocks of the old land changed from {a} to {b}, first at {first[a, b]}" for (a, b), often in changes.items() if not BY_ITSELF.fullmatch(f"{a} {b}")]
    wrong += [f"{often} blocks of the old land changed from {a} to {b}, first at {first[a, b]}" for (a, b), often in states.items() if not CHANGES.fullmatch(a.split()[0])]
    return wrong + [f"Something else is in what stands at {line}" for line in other] + ([f"{lost} chunks of the old land are lost"] if lost else [])


if __name__ == "__main__":
    print("\n".join(report(*sys.argv[1:3])))
