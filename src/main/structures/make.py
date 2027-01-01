"""Turns the plan of a building into the file that the game reads. Usage: make.py cafe

In the plan x goes to the east, y up and z to the south, where the door is. Everything between "from" and "to" that isn't
in the list of blocks will be empty, except for the lowest layer, which is the ground.
"""
import gzip
import io
import json
import struct
import sys
from pathlib import Path

DATA_VERSION = 5023
HERE = Path(__file__).resolve().parent


class Byte(int):
    pass


class IntArray(list):
    pass


def kind(value):
    return {Byte: 1, int: 3, str: 8, IntArray: 11, list: 9, dict: 10}[type(value)]


def write(out, value):
    if kind(value) == 1:
        out.write(struct.pack('>b', value))
    elif kind(value) == 3:
        out.write(struct.pack('>i', value))
    elif kind(value) == 8:
        text = value.encode()
        out.write(struct.pack('>H', len(text)) + text)
    elif kind(value) == 11:
        out.write(struct.pack(f'>i{len(value)}i', len(value), *value))
    elif kind(value) == 9:
        out.write(struct.pack('>bi', kind(value[0]) if value else 0, len(value)))
        for part in value:
            write(out, part)
    else:
        for name, part in value.items():
            out.write(struct.pack('>b', kind(part)))
            write(out, name)
            write(out, part)
        out.write(b'\0')


def contents(block, state):
    """What a block keeps besides its state. Takes it out of the state."""
    if 'loot' in state:
        return {'id': block, 'LootTable': state.pop('loot')}
    if 'text' in state:
        lines = [{'text': line, 'bold': Byte(1)} for line in ['', state.pop('text'), '', '']]
        return {'id': 'minecraft:sign', 'front_text': {'messages': lines, 'color': 'white', 'has_glowing_text': Byte(1)}}
    if 'items' in state:
        return {'id': 'minecraft:shelf', 'Items': [{'Slot': Byte(slot), 'id': item, 'count': 1} for slot, item in enumerate(state.pop('items'))]}
    if 'berries' in state:
        berries = state.pop('berries')
        return {'id': block, 'beans': IntArray([0] * berries + [-1] * (9 - berries))}
    return None


def make(name):
    plan = json.loads((HERE / f'{name}.json').read_text(encoding='utf-8'))
    start, end = plan['from'], plan['to']
    planned = {tuple(block['pos']): (block['block'], dict(block.get('state', {}))) for block in plan['blocks']}
    palette, blocks = [], []

    for y in range(start[1], end[1] + 1):
        for z in range(start[2], end[2] + 1):
            for x in range(start[0], end[0] + 1):
                if y == start[1] and (x, y, z) not in planned:
                    continue

                block, state = planned.pop((x, y, z), ('minecraft:air', {}))
                nbt = contents(block, state)
                entry = {'id': block, **({'properties': state} if state else {})}

                if entry not in palette:
                    palette.append(entry)

                blocks.append({'pos': [x - start[0], y - start[1], z - start[2]], 'state': palette.index(entry), **({'nbt': nbt} if nbt else {})})

    assert not planned, f'outside of the plan: {planned}'
    out = io.BytesIO()
    out.write(b'\x0a\0\0')
    write(out, {'size': [b - a + 1 for a, b in zip(start, end)], 'palette': palette, 'blocks': blocks, 'entities': [], 'DataVersion': DATA_VERSION})
    file = HERE.parent / 'resources/data/quality_of_life/structure' / f'{name}.nbt'

    with open(file, 'wb') as raw, gzip.GzipFile(filename='', mode='wb', fileobj=raw, mtime=0, compresslevel=9) as zipped:
        zipped.write(out.getvalue())


if __name__ == '__main__':
    make(sys.argv[1])
