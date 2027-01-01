// The door, the trapdoor and the fence gate: they open by hand and with redstone.
import { Direction, system } from "@minecraft/server";
import { blockAbove, blockAt, blockBelow } from "../lib/places.js";
import { around, nameOf, Watch } from "../lib/redstone.js";
import { AROUND, beside, change, changed, facing, isStable, isWhole, popOff, sound, stateOf, toLeft, toRight } from "./blocks.js";
import { DOOR, GATE, TRAPDOOR } from "./kinds.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

/** @type {Record<string, string>} */
const SOUNDS = { [DOOR]: "wooden_door", [TRAPDOOR]: "wooden_trapdoor", [GATE]: "fence_gate" };

/** The way that somebody looks. @param {Player} player */
const wayOf = (player) => /** @type {Direction} */ (AROUND[(Math.round(player.getRotation().y / 90) + 6) % 4]);

/** All parts of it: two if it is a door. @param {Block} block */
const partsOf = (block) => block.getParts() ?? [block];

/** @param {Block} block @param {Record<string, string | boolean>} states */
function open(block, states) {
    const before = stateOf(block, "open");
    for (const part of partsOf(block)) change(part, states);
    if (states.open !== before) sound(block, `${states.open ? "open" : "close"}.${SOUNDS[block.typeId]}`);
    // One for both halves of a door
    watch.start(partsOf(block)[0], true);
}

const TRIES = 5;
/** @type {Map<string, number>} How often something was joined to the redstone again that doesn't hear the power beside it, because that may also be meant for something else. */
const tried = new Map();

/** Everything around it. @param {Block} block */
const neighborsOf = (block) => partsOf(block).flatMap(around);

/** Like the ones of the game it follows each change of the redstone signal, whatever a hand did before. */
const watch = new Watch((block) => {
    if (!SOUNDS[block.typeId]) return undefined;
    const signal = watch.listen(partsOf(block), neighborsOf(block)), { powered } = signal;
    if (powered !== undefined && powered !== stateOf(block, "powered")) {
        tried.delete(nameOf(block));
        open(block, { powered, open: powered });
    }
    return signal;
}, neighborsOf);

/** The game doesn't always tell about a signal. @param {Block} block */
function listenAgain(block) {
    if (!watch.look(block)?.isUnheard) return;
    const name = nameOf(block), tries = tried.get(name) ?? 0;
    // A clock that isn't meant for it must not make it change again and again
    if (tries >= TRIES) return;
    tried.set(name, tries + 1);
    // Any change will do, and nobody sees this one
    for (const powered of [true, false]) for (const part of partsOf(block)) change(part, { powered });
    watch.start(block, true);
}

/** How long a signal from beside it needs at most. */
const ARRIVES_IN = 5;
/** What looks soon whether it hears what is beside it. */
const waiting = new Set();

/** What is on is the same thing as what is off. @param {import("@minecraft/server").BlockPermutation} permutation */
const thingOf = ({ type }) => type.id.replace(/(un)?(lit|powered)_/, "");

/** Most signals begin right beside it. @param {import("@minecraft/server").BlockComponentNeighborChangedAfterEvent} event */
function follow(event) {
    const { block, dimension } = event, changes = event.getChanges();
    // Two of them beside each other give no signal. And something else may have taken its place already
    if (!SOUNDS[block.typeId] || changes.every(({ blockPermutation: { type } }) => SOUNDS[type.id])) return;
    const [first] = partsOf(block), { location } = first, name = nameOf(first);
    if (changes.some(({ previousPermutation: before, blockPermutation: after }) => thingOf(before) !== thingOf(after))) tried.delete(name);
    watch.start(first);
    if (waiting.has(name)) return;
    waiting.add(name);
    system.runTimeout(() => {
        waiting.delete(name);
        const now = blockAt(dimension, location);
        if (now) listenAgain(now);
    }, ARRIVES_IN);
}

/** @type {BlockCustomComponent} The game also tells it while the land is being unloaded. */
const follower = {
    onPlace: ({ block }) => {
        const [first] = partsOf(block);
        tried.delete(nameOf(first));
        watch.start(first, true);
    },
    onNeighborChanged: follow,
    onRedstoneUpdate: ({ block, powerLevel }) => block.isValid && watch.hear(partsOf(block)[0], powerLevel),
    onTick: ({ block }) => {
        // One half of a door speaks for both. Whatever has a signal is watched anyway
        if (!stateOf(block, "minecraft:multi_block_part") && !(stateOf(block, "powered") && watch.on.has(nameOf(block)))) listenAgain(block);
    },
};

/** @type {BlockCustomComponent} */
export const trapdoor = {
    // Against the side of a block it hangs on that, wherever the player looks
    beforeOnPlayerPlace: (event) => {
        if (AROUND.includes(event.face)) event.permutationToPlace = changed(event.permutationToPlace, { "minecraft:cardinal_direction": event.face.toLowerCase() });
    },
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }),
    ...follower,
};

const IS_WALL = /_wall$/;
/** Between two walls a gate hangs lower. @param {Block} block @param {Direction} way */
const isInWall = (block, way) => [toLeft(way), toRight(way)].some((side) => IS_WALL.test(beside(block, side)?.typeId ?? ""));

/** @type {BlockCustomComponent} */
export const gate = {
    beforeOnPlayerPlace: (event) => {
        event.permutationToPlace = changed(event.permutationToPlace, { in_wall: isInWall(event.block, facing(event.permutationToPlace)) });
    },
    // It always opens away from the one who opens it
    onPlayerInteract: ({ block, player }) => {
        const isOpen = stateOf(block, "open"), way = player && wayOf(player);
        if (way && !isOpen && facing(block) === toRight(toRight(way))) change(block, { "minecraft:cardinal_direction": way.toLowerCase() });
        open(block, { open: !isOpen });
    },
    ...follower,
    onNeighborChanged(event) {
        const { block } = event;
        // A piston may have taken it away already
        if (block.typeId !== GATE) return;
        const inWall = isInWall(block, facing(block));
        if (inWall !== stateOf(block, "in_wall")) {
            change(block, { in_wall: inWall });
            watch.start(block, true);
        }
        follow(event);
    },
};

const IS_DOOR = /_door$/;
/** Where the hinge of a new door is: at a wall, or where it makes a double door with the one beside it. @param {Block} block @param {Direction} way */
function findHinge(block, way) {
    const above = blockAbove(block);
    /** @param {Direction} side */
    const look = (side) => {
        const beneath = beside(block, side), over = above && beside(above, side);
        return { walls: [beneath, over].filter((other) => other && isWhole(other, toRight(toRight(side)))).length, door: IS_DOOR.test(beneath?.typeId ?? "") };
    };
    const left = look(toLeft(way)), right = look(toRight(way));
    return (left.door && !right.door) || right.walls > left.walls ? "right" : "left";
}

/** @param {Block} block */
const holdsDoor = (block) => isStable(blockBelow(block)) || blockBelow(block)?.typeId === "minecraft:grass_path";

/** @type {BlockCustomComponent} */
export const door = {
    beforeOnPlayerPlace: (event) => {
        if (!holdsDoor(event.block)) event.cancel = true;
        else event.permutationToPlace = changed(event.permutationToPlace, { hinge: findHinge(event.block, facing(event.permutationToPlace)) });
    },
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }),
    ...follower,
    onNeighborChanged(event) {
        const { block } = event;
        if (block.typeId === DOOR && stateOf(block, "minecraft:multi_block_part") === 0 && !holdsDoor(block)) popOff(block);
        else follow(event);
    },
};
