// The door, the trapdoor and the fence gate: they open by hand and with redstone.
import { Direction } from "@minecraft/server";
import { AROUND, beside, change, changed, facing, isStable, isWhole, popOff, sound, stateOf, toLeft, toRight } from "./blocks.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").BlockCustomComponent} BlockCustomComponent */

/** The way that somebody looks. @param {Player} player */
const wayOf = (player) => /** @type {Direction} */ (AROUND[(Math.round(player.getRotation().y / 90) + 6) % 4]);

/** All parts of it: two if it is a door. @param {Block} block */
const partsOf = (block) => block.getParts() ?? [block];

const LOOK_AGAIN = "quality_of_life:look_again", SOON = 3;
/** A block that changes misses what the redstone beside it does at that moment, so it has to look once more. @param {Block} block */
function lookAgain(block) {
    block.removeScheduledNamedTicks(LOOK_AGAIN);
    block.scheduleNamedTick(LOOK_AGAIN, SOON);
}

/** @param {Block} block @param {Record<string, string | boolean>} states @param {string} kind what the sound is called */
function open(block, states, kind) {
    const before = stateOf(block, "open");
    for (const part of partsOf(block)) change(part, states);
    if (states.open !== before) sound(block, `${states.open ? "open" : "close"}.${kind}`);
    lookAgain(block);
}

/** Like the ones of the game it follows each change of the redstone signal, whatever a hand did before. @param {string} kind @returns {BlockCustomComponent} */
function follower(kind) {
    /** @param {Block} block */
    const follow = (block) => {
        const before = stateOf(block, "powered"), powered = partsOf(block).some((part) => (part.getRedstonePower() ?? 0) > 0);
        // A piston may have taken its place meanwhile
        if (before !== undefined && powered !== before) open(block, { powered, open: powered }, kind);
    };
    return {
        onRedstoneUpdate: ({ block }) => {
            follow(block);
            if (stateOf(block, "powered") !== undefined) lookAgain(block);
        },
        onNamedTick: ({ block }) => follow(block),
    };
}

/** @type {BlockCustomComponent} */
export const trapdoor = {
    // Against the side of a block it hangs on that, wherever the player looks
    beforeOnPlayerPlace: (event) => {
        if (AROUND.includes(event.face)) event.permutationToPlace = changed(event.permutationToPlace, { "minecraft:cardinal_direction": event.face.toLowerCase() });
    },
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }, "wooden_trapdoor"),
    ...follower("wooden_trapdoor"),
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
    ...follower("fence_gate"),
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
    onPlayerInteract: ({ block }) => open(block, { open: !stateOf(block, "open") }, "wooden_door"),
    ...follower("wooden_door"),
};
