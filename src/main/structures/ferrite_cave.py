"""Makes the ferrite caves below cherry groves, as files that the game reads. Usage: ferrite_cave.py (needs numpy)

x goes to the east, y up and z to the south. The middle of each file is the middle of the hole in the ground, and SURFACE is
the height of the grass there. What isn't in the file stays as it is in the world.
"""
import gzip
import io
import math
import struct
import sys
from pathlib import Path

import numpy as np

import make

SIZE, HEIGHT, SURFACE = 45, 35, 27
MIDDLE = SIZE // 2
FLOOR = 4
CAVES = 4
NS = 'quality_of_life:'
AIR, FERRITE, IRON, THERMITE, WATER, MOSS, PETALS, VINE, VINE_END = range(1, 10)
NAMES = {
    AIR: ('minecraft:cave_air', {}), FERRITE: (NS + 'ferrite', {}), IRON: (NS + 'iron_ferrite', {}), THERMITE: (NS + 'thermite', {}),
    WATER: ('minecraft:water', {}), MOSS: ('minecraft:moss_block', {}), PETALS: ('minecraft:pink_petals', {'flower_amount': '3', 'facing': 'north'}),
    VINE: ('minecraft:cave_vines_plant', {'berries': 'true'}), VINE_END: ('minecraft:cave_vines', {'age': '25', 'berries': 'true'})}
X, Y, Z = np.meshgrid(np.arange(SIZE), np.arange(HEIGHT), np.arange(SIZE), indexing='ij')
AROUND = [(1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)]


def noise(random, cell):
    """Soft bumps of about this size, from -1 to 1."""
    shape = [n // cell + 3 for n in (SIZE, HEIGHT, SIZE)]
    points = random.uniform(-1, 1, shape)
    place = [v / cell for v in (X, Y, Z)]
    low = [p.astype(int) for p in place]
    part = [(p - l) ** 2 * (3 - 2 * (p - l)) for p, l in zip(place, low)]
    result = np.zeros(X.shape)
    for a in (0, 1):
        for b in (0, 1):
            for c in (0, 1):
                weight = (part[0] if a else 1 - part[0]) * (part[1] if b else 1 - part[1]) * (part[2] if c else 1 - part[2])
                result += weight * points[low[0] + a, low[1] + b, low[2] + c]
    return result


def grow(mask):
    result = mask.copy()
    for axis in range(3):
        for step in (1, -1):
            moved = np.roll(mask, step, axis)
            moved[tuple(slice(None) if a != axis else (0 if step == 1 else -1) for a in range(3))] = False
            result |= moved
    return result


def way(random):
    """The ramp from the grass beside the hole around it and along the wall down to the floor of the hall, as points of its floor."""
    turn, side = random.uniform(0, 2 * math.pi), random.choice([-1, 1])
    points, angle, height = [], turn, float(SURFACE)
    while height > FLOOR + 0.5:
        part = (SURFACE - height) / (SURFACE - FLOOR)
        radius = 7.5 + 7.5 * min(1.0, part * 1.7)
        points.append((MIDDLE + radius * math.cos(angle), height, MIDDLE + radius * math.sin(angle)))
        angle += side * 0.5 / radius
        height -= 0.5 * 0.56
    first = points[0]
    # It starts a few blocks further out, where the grass is
    out = [(MIDDLE + (first[0] - MIDDLE) * (1 + 0.07 * i) - side * 0.5 * i * math.sin(turn) * -1, float(SURFACE), MIDDLE + (first[2] - MIDDLE) * (1 + 0.07 * i) - side * 0.5 * i * math.cos(turn)) for i in range(5, 0, -1)]
    return out + points


def cave(seed):
    random = np.random.RandomState(seed)
    rough, fine = noise(random, 7), noise(random, 3)
    bumps = 1.9 * rough + 0.9 * fine
    dx, dz = X - MIDDLE, Z - MIDDLE
    wide, long = random.uniform(15.5, 17.5), random.uniform(15, 17)
    # The hall, flat at the bottom
    hall = np.sqrt((dx / wide) ** 2 + ((Y - 9.5) / 9) ** 2 + (dz / long) ** 2) * 15 - 15 + bumps
    air = (hall < 0) & (Y > FLOOR + (fine > 0.35) * (rough > 0))
    # Niches in its wall
    start = random.uniform(0, 2 * math.pi)
    niches = []
    for i in range(3):
        angle = start + i * 2 * math.pi / 3 + random.uniform(-0.4, 0.4)
        for far in np.arange(12, 18.5, 0.5):
            nx, nz = far * math.cos(angle), far * math.sin(angle)
            air |= ((dx - nx) ** 2 + ((Y - 6.5) * 1.15) ** 2 + (dz - nz) ** 2 + 1.5 * fine < (2.9 - 0.06 * (far - 12)) ** 2) & (Y > FLOOR)
        niches.append((MIDDLE + 18 * math.cos(angle), MIDDLE + 18 * math.sin(angle)))
    # Pillars of rock from the floor and the ceiling
    for _ in range(20):
        angle, far = random.uniform(0, 2 * math.pi), random.uniform(7.5, 15)
        px, pz, tall = far * math.cos(angle), far * math.sin(angle), random.uniform(2.5, 5.5)
        from_side = np.sqrt((dx - px) ** 2 + (dz - pz) ** 2)
        if random.rand() < 0.4:
            air &= ~(from_side < (FLOOR + tall - Y) / tall * 1.7)
        else:
            top = max((y for y in range(FLOOR, SURFACE - 6) if air[int(MIDDLE + px), y, int(MIDDLE + pz)]), default=0)
            air &= ~((from_side < (Y - (top - tall)) / tall * 1.7) & (Y <= top + 1) & (Y > top - tall))
    # The hole to the sky
    shaft = np.sqrt(dx ** 2 + dz ** 2) < 4.3 + 0.07 * (SURFACE - Y) + 0.8 * rough + 0.5 * fine
    air |= shaft & (Y > 10)
    # The ramp: room for somebody to walk, and rock under their feet
    points = way(random)
    walk, rock = np.zeros(X.shape, bool), np.zeros(X.shape, bool)
    lowest = np.full((SIZE, SIZE), 99)
    for x, y, z in points:
        from_side = np.sqrt((X - x) ** 2 + (Z - z) ** 2)
        ground = math.ceil(y)
        near = from_side[:, 0, :] < 1.9
        lowest = np.where(near, np.minimum(lowest, ground), lowest)
        walk |= (from_side < 1.9 + 0.35 * fine) & (Y > ground) & (Y <= ground + 4)
    floor = lowest[:, None, :]
    under = (lowest < 99)[:, None, :] & (Y <= floor)
    for x, y, z in points[5:]:
        from_side = np.sqrt((X - x) ** 2 + (Z - z) ** 2)
        rock |= (Y <= math.ceil(y)) & (from_side < 1.9 + 0.07 * (math.ceil(y) - Y) + 0.5 * rough) & (Y > FLOOR - 2)
    column = (dx ** 2 + dz ** 2 < 4.6 ** 2)
    air = (air & ~(rock & ~column)) | (walk & ~under)
    air &= (Y > FLOOR - 1) & ((np.abs(dx) < MIDDLE - 2) & (np.abs(dz) < MIDDLE - 2))
    # Nobody should bump into a roof of grass above the first steps
    for x, _, z in points[:11]:
        air |= ((X - x) ** 2 + (Z - z) ** 2 < 2.2 ** 2) & (Y > SURFACE)
    air |= (dx ** 2 + dz ** 2 < 4.2 ** 2) & (Y > SURFACE)

    blocks = np.zeros(X.shape, int)
    shell = grow(grow(air)) | (grow(grow(grow(air))) & (fine > -0.1))
    blocks[shell & (Y < SURFACE - 1)] = FERRITE
    rim = grow(air) & (Y >= SURFACE - 1) & (Y <= SURFACE) & (rough + fine > -0.25)
    blocks[rim] = FERRITE
    blocks[air] = AIR
    # A pool catches whoever falls in
    pool = (dx ** 2 + dz ** 2 < (5.3 + 0.9 * rough) ** 2) & (Y <= FLOOR) & (Y > FLOOR - 3) & (~((Y < FLOOR) & (dx ** 2 + dz ** 2 > 4.4 ** 2)))
    blocks[grow(grow(pool)) & (Y <= FLOOR) & (blocks != AIR)] = FERRITE
    blocks[pool] = WATER
    blocks[(blocks == 0) & (Y <= FLOOR) & grow(blocks == WATER)] = FERRITE
    above = np.roll(blocks, -1, 1)
    bank = (blocks == FERRITE) & (Y == FLOOR) & (above == AIR) & (dx ** 2 + dz ** 2 < (7.4 + 1.5 * fine) ** 2)
    blocks[bank] = MOSS
    for x, y, z in np.argwhere(bank):
        if random.rand() < 0.5:
            blocks[x, y + 1, z] = PETALS

    open_side = grow(blocks == AIR) & (blocks == FERRITE)
    below_sky = Y < SURFACE - 5
    def spots(mask, count, apart, taken):
        choice = np.argwhere(mask)
        random.shuffle(choice)
        for spot in choice:
            if len(taken) >= count:
                break
            if all(np.abs(spot - other).sum() >= apart for other in taken):
                taken.append(spot)
        return taken
    def vein(kind, spot, size):
        """Goes along the wall, so that one sees it"""
        have = [tuple(spot)]
        for _ in range(60):
            if len(have) >= size:
                break
            a = have[random.randint(len(have))]
            step = AROUND[random.randint(6)]
            b = tuple(np.add(a, step))
            if all(0 <= v < n for v, n in zip(b, blocks.shape)) and open_side[b] and b not in have and blocks[b] == FERRITE:
                have.append(b)
        for b in have:
            blocks[b] = kind
    thermite = spots(open_side & below_sky & (Y < 14) & (dx ** 2 + dz ** 2 > 64), 3, 14, [])
    for spot in thermite:
        vein(THERMITE, spot, random.randint(5, 8))
    # One in each niche, the others anywhere
    iron = []
    for nx, nz in niches:
        spots(open_side & (Y > FLOOR + 1) & (Y < 10) & ((X - nx) ** 2 + (Z - nz) ** 2 < 16) & (blocks == FERRITE), len(iron) + 1, 6, iron)
    spots(open_side & below_sky & (Y > FLOOR + 2) & (blocks == FERRITE), 5, 9, iron)
    for spot in iron:
        vein(IRON, spot, 2)
    hang = spots((blocks == AIR) & (np.roll(blocks, -1, 1) == FERRITE) & (Y < SURFACE - 5) & (Y > FLOOR + 7) & (dx ** 2 + dz ** 2 > 36), 10, 7, [])
    for x, y, z in hang:
        long = random.randint(1, 4)
        for i in range(long + 1):
            if blocks[x, y - i, z] != AIR or blocks[x, y - i - 2, z] != AIR:
                break
            blocks[x, y - i, z] = VINE
        last = y
        while blocks[x, last - 1, z] == VINE:
            last -= 1
        if blocks[x, last, z] == VINE:
            blocks[x, last, z] = VINE_END
    return blocks, points


def problems(blocks):
    """Whatever would be wrong with this cave."""
    found = []
    free = np.isin(blocks, [AIR, PETALS, 0]) & ~((blocks == 0) & (Y <= SURFACE))
    solid = np.isin(blocks, [FERRITE, IRON, THERMITE, MOSS]) | ((blocks == 0) & (Y <= SURFACE))
    stand = np.zeros(blocks.shape, bool)
    stand[:, 1:-1] = free[:, 1:-1] & free[:, 2:] & solid[:, :-2]
    todo = [tuple(p) for p in np.argwhere(stand & (Y == SURFACE + 1)) if 4 < p[0] < SIZE - 5 and 4 < p[2] < SIZE - 5][:1]
    def reach(up):
        seen, todo_ = set(todo), list(todo)
        while todo_:
            x, y, z = todo_.pop()
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for step in range(-3, up + 1):
                    n = (x + sx, y + step, z + sz)
                    if all(0 <= v < s for v, s in zip(n, blocks.shape)) and stand[n] and n not in seen and (step <= 0 or free[x, y + 2, z]) and (step >= 0 or free[n[0], y + 1, n[2]]):
                        seen.add(n)
                        todo_.append(n)
        return seen
    def back(targets):
        """From the floor up to the grass, one block at a time"""
        seen, todo_ = set(targets), list(targets)
        while todo_:
            x, y, z = todo_.pop()
            for sx, sz in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                for step in range(-3, 2):
                    n = (x + sx, y + step, z + sz)
                    if all(0 <= v < s for v, s in zip(n, blocks.shape)) and stand[n] and n not in seen and (step <= 0 or free[x, y + 2, z]) and (step >= 0 or free[n[0], y + 1, n[2]]):
                        seen.add(n)
                        todo_.append(n)
        return seen
    down = reach(1)
    low = [p for p in down if p[1] <= FLOOR + 2]
    if len(low) < 60:
        found.append(f'only {len(low)} places on the floor of the hall can be reached')
    elif not any(p[1] == SURFACE + 1 for p in back(low[:1])):
        found.append('no way up again')
    see = grow(np.isin(blocks, [AIR, WATER, PETALS]))
    for kind, least, most in ((IRON, 9, 11), (THERMITE, 12, 24)):
        count = (blocks == kind).sum()
        if not least <= count <= most:
            found.append(f'{count} of {NAMES[kind][0]}')
        if (blocks == kind).sum() != ((blocks == kind) & see).sum():
            found.append(f'{NAMES[kind][0]} out of sight')
    touch = grow(blocks == WATER) & ((blocks == 0) | (np.isin(blocks, [AIR]) & (Y <= FLOOR)))
    if touch.any():
        found.append('the pool runs out')
    edge = np.ones(blocks.shape, bool)
    edge[1:-1, :, 1:-1] = False
    if ((blocks == AIR) & edge & (Y <= SURFACE)).any() or (blocks[:, 0] == AIR).any():
        found.append('a wall is open')
    if (grow(blocks == AIR) & (blocks == 0) & (Y < SURFACE - 1)).any():
        found.append('the shell has a hole')
    return found


def file(blocks, path):
    palette, out = [], []
    for x, y, z in np.argwhere(blocks > 0):
        kind = int(blocks[x, y, z])
        if kind not in palette:
            palette.append(kind)
        out.append({'pos': [int(x), int(y), int(z)], 'state': palette.index(kind)})
    entries = [{'id': NAMES[k][0], **({'properties': NAMES[k][1]} if NAMES[k][1] else {})} for k in palette]
    buffer = io.BytesIO()
    buffer.write(b'\x0a')
    make.write(buffer, '')
    make.write(buffer, {'DataVersion': make.DATA_VERSION, 'size': [SIZE, HEIGHT, SIZE], 'palette': entries, 'blocks': out, 'entities': []})
    path.write_bytes(gzip.compress(buffer.getvalue(), 9, mtime=0))


def caves():
    """The first numbers that make a cave without a problem."""
    good, seed = [], 0
    while len(good) < CAVES:
        seed += 1
        blocks, points = cave(seed)
        bad = problems(blocks)
        if bad:
            print(seed, bad)
        else:
            good.append((seed, blocks))
    return good


if __name__ == '__main__':
    folder = make.HERE.parent / 'resources/data/quality_of_life/structure'
    for number, (seed, blocks) in enumerate(caves(), 1):
        file(blocks, folder / f'ferrite_cave_{number}.nbt')
        print(number, 'from', seed, {NAMES[k][0].split(':')[1]: int((blocks == k).sum()) for k in NAMES})
