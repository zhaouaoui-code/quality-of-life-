// The door, the trapdoor and the fence gate: they open by hand and with redstone.
import { Direction } from "@minecraft/server";
import { Watch } from "../lib/redstone.js";
import { key } from "../lib/vectors.js";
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

/** Like the ones of the game it follows each change of the redstone signal, whatever a hand did before. */
const watch = new Watch((block) => {
    if (!SOUNDS[block.typeId] || !watch.knows(block)) return;
    const powered = partsOf(block).some((part) => (part.getRedstonePower() ?? 0) > 0);
    if (powered !== stateOf(block, "powered")) open(block, { powered, open: powered });
});

const TRIES = 3;
/** @type {Map<string, number>} How often something was joined to the redstone again that doesn't hear the power beside it. */
const tried = new Map();

/** @param {Block} block */
const hasPower = (block) => (block.getRedstonePower() ?? 0) > 0;

/**
 * If land with redstone on it is unloaded just when a block changes, the game tells that block nothing more about redstone until it changes again.
 * So that is done here if there is power beside it that it doesn't hear, but only some times, because the power can also run past it.
 * @param {Block} block
 */
function listenAgain(block) {
    if (!SOUNDS[block.typeId] || !watch.knows(block)) return;
    const parts = partsOf(block), name = `${block.dimension.id} ${key(block.location)}`, tries = tried.get(name) ?? 0;
    const isBeside = (/** @type {Block | undefined} */ other) => other && other.typeId !== block.typeId && hasPower(other);
    if (stateOf(block, "powered") || parts.some(hasPower) || !parts.some((part) => Object.values(Direction).some((side) => isBeside(beside(part, side))))) {
        tried.delete(name);
        return;
    }
    if (tries === TRIES) return;
    tried.set(name, tries + 1);
    for (const powered of [true, false]) for (const part of parts) change(part, { powered });
    watch.start(block, true);
}

/** @type {BlockCustomComponent} The game also tells it while the land is being unloaded. */
const follower = {
    onRedstoneUpdate: ({ block }) => block.isValid && watch.start(partsOf(block)[0]),
    // One half of a door speaks for both
    onTick: ({ block }) => stateOf(block, "minecraft:multi_block_part") || listenAgain(block),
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
    onNeighborChanged: ({ block }) => {
        const inWall = isInWall(block, facing(block));
        if (inWall === stateOf(block, "in_wall")) return;
        change(block, { in_wall: inWall });
        watch.start(block, true);
    },
    // It always opens away from the one who opens it
    onPlayerInteract: ({ block, player }) => {
        const isOpen = stateOf(block, "open"), way = player && wayOf(player);
        if (way && !isOpen && facing(block) === toRight(toRight(way))) change(block, { "minecraft:cardinal_direction": way.toLowerCase() });
        open(block, { open: !isOpen });
    },
    ...follower,
};

const IS_DOOR = /_door$/;
/** Where the hinge of a new door is: at a wall, or where it makes a double door with the one beside it. @param {Block} block @param {Direction} way */
function findHinge(block, way) {
    const above = block.above();
    /** @param {Direction} side */
    const look = (side) => {
        const beneath = beside(block, side), over = above && beside(above, side);
        return { walls: [beneath, over].filter((other) => other && isWhole(other, toRight(toRight(side)))).length, door: IS_DOOR.test(beneath?.typeId ?? "") };
    };
    const left = look(toLeft(way)), right = look(toRight(way));
    return (left.door && !right.door) || right.walls > left.walls ? "right" : "left";
}

/** @param {Block} block */
const holdsDoor = (block) => isStable(block.below()) || block.below()?.typeId === "minecraft:grass_path";

/** @type {BlockCustomComponent} */
export const door = {
    beforeOnPlayerPlace: (event) => {
        if (!holdsDoor(event.block)) event.cancel = true;
        else event.permutationToPlace = changed(event.permutationToPlace, { hinge: findHinge(event.block, facing(event.permutationToPlace)) });
    },
    onNeighborChanged: ({ block }) => {
        if (stateOf(block, "minecraft:multi_block_part") === 0 && !holdsDoor(block)) popOff(block);
    },
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }),
    ...follower,
};
