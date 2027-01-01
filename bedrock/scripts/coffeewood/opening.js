// The door, the trapdoor and the fence gate: they open by hand and with redstone.
import { Direction } from "@minecraft/server";
import { beside, change, changed, isWhole, popOff, sound, stateOf } from "./blocks.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

/** In the order in which somebody turns to the right. */
const AROUND = [Direction.North, Direction.East, Direction.South, Direction.West];
/** @param {Direction} way */
const toRight = (way) => /** @type {Direction} */ (AROUND[(AROUND.indexOf(way) + 1) % 4]);
/** @param {Direction} way */
const toLeft = (way) => /** @type {Direction} */ (AROUND[(AROUND.indexOf(way) + 3) % 4]);
/** @param {Block | import("@minecraft/server").BlockPermutation} from @returns {Direction} the way that it looks */
function facing(from) {
    const name = /** @type {string} */ (stateOf(from, "minecraft:cardinal_direction"));
    return /** @type {Direction} */ (AROUND.find((way) => way.toLowerCase() === name));
}
/** The way that somebody looks. @param {Player} player */
const wayOf = (player) => /** @type {Direction} */ (AROUND[(Math.round(player.getRotation().y / 90) + 6) % 4]);

/** All parts of it: two if it is a door. @param {Block} block */
const partsOf = (block) => block.getParts() ?? [block];

/** @param {Block} block @param {Record<string, string | boolean>} states @param {string} kind what the sound is called */
function open(block, states, kind) {
    const before = stateOf(block, "open");
    for (const part of partsOf(block)) change(part, states);
    if (states.open !== before) sound(block, `${states.open ? "open" : "close"}.${kind}`);
}

/** Like the ones of the game it follows each change of the redstone signal, whatever a hand did before. @param {Block} block @param {string} kind */
function followSignal(block, kind) {
    const powered = partsOf(block).some((part) => (part.getRedstonePower() ?? 0) > 0);
    if (powered !== stateOf(block, "powered")) open(block, { powered, open: powered }, kind);
}

/** @type {BlockCustomComponent} */
export const trapdoor = {
    // Against the side of a block it hangs on that, wherever the player looks
    beforeOnPlayerPlace: (event) => {
        if (AROUND.includes(event.face)) event.permutationToPlace = changed(event.permutationToPlace, { "minecraft:cardinal_direction": event.face.toLowerCase() });
    },
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }, "wooden_trapdoor"),
    onRedstoneUpdate: ({ block }) => followSignal(block, "wooden_trapdoor"),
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
        if (inWall !== stateOf(block, "in_wall")) change(block, { in_wall: inWall });
    },
    // It always opens away from the one who opens it
    onPlayerInteract: ({ block, player }) => {
        const isOpen = stateOf(block, "open"), way = player && wayOf(player);
        if (way && !isOpen && facing(block) === toRight(toRight(way))) change(block, { "minecraft:cardinal_direction": way.toLowerCase() });
        open(block, { open: !isOpen }, "fence_gate");
    },
    onRedstoneUpdate: ({ block }) => followSignal(block, "fence_gate"),
};

/** Where the hinge of a new door is: at a wall, or where it makes a double door with the one beside it. @param {Block} block @param {Direction} way */
function findHinge(block, way) {
    const above = block.above();
    /** @param {Direction} side */
    const look = (side) => {
        const beneath = beside(block, side), over = above && beside(above, side);
        return { walls: [beneath, over].filter((other) => other && isWhole(other, toRight(toRight(side)))).length, door: beneath?.typeId === block.typeId || /door$/.test(beneath?.typeId ?? "") && !/trapdoor$/.test(beneath?.typeId ?? "") };
    };
    const left = look(toLeft(way)), right = look(toRight(way));
    return (left.door && !right.door) || right.walls > left.walls ? "right" : "left";
}

/** @type {BlockCustomComponent} */
export const door = {
    beforeOnPlayerPlace: (event) => {
        if (!isWhole(event.block.below(), Direction.Up)) event.cancel = true;
        else event.permutationToPlace = changed(event.permutationToPlace, { hinge: findHinge(event.block, facing(event.permutationToPlace)) });
    },
    onNeighborChanged: ({ block }) => {
        if (stateOf(block, "minecraft:multi_block_part") === 0 && !isWhole(block.below(), Direction.Up)) popOff(block);
    },
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }, "wooden_door"),
    onRedstoneUpdate: ({ block }) => followSignal(block, "wooden_door"),
};
