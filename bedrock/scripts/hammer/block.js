// The hammer as a block, which stands on its head and waits for lightning.
import { BlockPermutation, Direction, system, world } from "@minecraft/server";
import { addReceiver } from "../lib/charge.js";
import { isCreative, mayBuild, worn } from "../lib/items.js";
import { blockAbove, blockAt, playSound } from "../lib/places.js";
import { isAlive } from "../lib/who.js";
import { isReplaceable } from "../dynamite/matter.js";
import { crackle, show, sparks } from "../lightning/looks.js";
import { placeKey, setState, stateOf } from "../lightning/parts.js";
import { hold, held, rest, rests } from "./hand.js";
import { isInside } from "./rays.js";
import { chargesIn, FULL, hasOneLike, isBroken, isHammer, make, WHOLE } from "./stack.js";

/** @typedef {import("@minecraft/server").Block} Block */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/** @typedef {import("./stack.js").Hammer} Hammer */

const LIT = "quality_of_life:lit", CRACKED = "quality_of_life:broken", FACING = "minecraft:cardinal_direction";
const HAMMER = "hammer";
/** Whoever holds the button a little too long should not throw it right after picking it up, or pick it up after putting it down. */
const PAUSE = 10;

/** What is known about the hammers that stand somewhere. When one is broken, the block is gone before it can be asked. @type {Map<string, Hammer>} */
const standing = new Map();

/** What the hammer that stands here is like. @param {Block} block @returns {Hammer} */
function read(block) {
    const saved = block.getComponent("minecraft:dynamic_properties")?.get(HAMMER);
    return typeof saved === "string" ? JSON.parse(saved) : guess(block.permutation);
}
/** One that came from a command only shows what it is like. @param {BlockPermutation} permutation @returns {Hammer} */
const guess = (permutation) => ({ charge: permutation.getState(/** @type {any} */ (LIT)) ? FULL : 0, damage: 0 });

/** @param {Block} block @param {Hammer} hammer */
function write(block, hammer) {
    setState(block, LIT, chargesIn(hammer) > 0);
    setState(block, CRACKED, isBroken(hammer));
    block.getComponent("minecraft:dynamic_properties")?.set(HAMMER, JSON.stringify(hammer));
    standing.set(placeKey(block.dimension, block.location), hammer);
}

addReceiver(WHOLE, {
    wants: (block) => {
        const hammer = read(block);
        return !isBroken(hammer) && hammer.charge < FULL;
    },
    take: (block) => {
        write(block, { ...read(block), charge: FULL });
        crackle(block.dimension, block.location);
    },
});
world.afterEvents.entitySpawn.subscribe(({ entity }) => {
    if (!entity.isValid || entity.typeId !== "minecraft:lightning_bolt") return;
    const { x, y, z } = entity.location, block = blockAt(entity.dimension, { x, y: y - 1e-4, z });
    // Everybody notices it, also if the hammer has no room for it
    for (const struck of [block, block && blockAbove(block)]) if (struck?.typeId === WHOLE) crackle(struck.dimension, struck.location);
    spareItems(entity);
});

/** How far away lightning destroys what lies around, and how long it does. */
const BURNS = 8, BURNS_FOR = 15;
/** So high up it doesn't. */
const SAFE = 16;
/** Lightning doesn't harm a hammer that lies around. The game only knows that about fire, so the hammer is somewhere else for a moment. @param {import("@minecraft/server").Entity} bolt */
function spareItems({ dimension, location }) {
    for (const item of dimension.getEntities({ type: "minecraft:item", location, maxDistance: BURNS })) {
        const at = item.location, stack = item.getComponent("minecraft:item")?.itemStack;
        if (!isHammer(stack)) continue;
        item.teleport({ x: at.x, y: at.y + SAFE, z: at.z });
        system.runTimeout(() => item.isValid && item.teleport(at), BURNS_FOR);
    }
}

/** @type {Record<Direction, Vector3>} */
const NEXT = {
    [Direction.Up]: { x: 0, y: 1, z: 0 }, [Direction.Down]: { x: 0, y: -1, z: 0 }, [Direction.North]: { x: 0, y: 0, z: -1 },
    [Direction.South]: { x: 0, y: 0, z: 1 }, [Direction.East]: { x: 1, y: 0, z: 0 }, [Direction.West]: { x: -1, y: 0, z: 0 },
};
/** Its front looks at whoever puts it down. In the order of the quarters of a turn, from the south on. */
const FRONTS = ["north", "east", "south", "west"];

/** Puts down the hammer that somebody holds. @param {Player} player @param {Block} block what they look at @param {Direction} face */
export function putDown(player, block, face) {
    const hammer = held(player);
    if (!hammer || isBroken(hammer) || rests(player) || !mayBuild(player)) return;
    const { dimension, location: { x, y, z } } = block, next = NEXT[face];
    const spot = isReplaceable(block) ? block : blockAt(dimension, { x: x + next.x, y: y + next.y, z: z + next.z });
    if (!spot || !(isReplaceable(spot) || spot.isLiquid)) return;
    const front = FRONTS[Math.round(player.getRotation().y / 90 + 4) % 4];
    if (isOccupied(spot, front)) return;
    spot.setPermutation(BlockPermutation.resolve(WHOLE, { [FACING]: front }));
    write(spot, hammer);
    playSound(dimension, "place.heavy_core", spot.center(), { volume: 1, pitch: 0.8 });
    rest(player, PAUSE);
    // In creative mode it also stays in the hand, like every block
    if (!isCreative(player)) hold(player, undefined);
}

/** Whether somebody stands where its head would be. @param {Block} spot @param {string} front */
function isOccupied(spot, front) {
    const along = front === "north" || front === "south", wide = { x: along ? 5.5 : 3.5, z: along ? 3.5 : 5.5 };
    const { x, y, z } = spot.center();
    return spot.dimension.getEntities({ location: { x, y, z }, maxDistance: 8 }).some((entity) => {
        if (!isAlive(entity)) return false;
        const { center, extent } = entity.getAABB();
        return Math.abs(center.x - x) < extent.x + wide.x / 16 && Math.abs(center.z - z) < extent.z + wide.z / 16 && Math.abs(center.y - y) < extent.y + 0.5;
    });
}

/** @param {Player} player @param {Block} block */
export function pickUp(player, block) {
    if (block.typeId !== WHOLE || !mayBuild(player) || player.isSneaking || rests(player)) return;
    rest(player, PAUSE);
    const hammer = read(block), { dimension } = block;
    taken.set(placeKey(dimension, block.location), system.currentTick);
    block.setType("minecraft:air");
    playSound(dimension, "break.heavy_core", block.center());
    // In creative mode it also stays in the hand when it is put down, and one is enough
    if (isCreative(player) && hasOneLike(player, hammer)) return;
    const container = player.getComponent("minecraft:inventory")?.container, free = container?.firstEmptySlot();
    if (!worn(player)) hold(player, hammer);
    else if (container && free !== undefined) container.setItem(free, make(hammer));
    else dimension.spawnItem(make(hammer), block.center());
}
/** Those that somebody just picked up, and when. The game only tells afterwards that the block is gone, and then it must not drop. @type {Map<string, number>} */
const taken = new Map();

/** Who breaks a hammer, and since when. @type {Map<string, {player: Player, when: number}>} */
const breakers = new Map();
world.beforeEvents.playerBreakBlock.subscribe((event) => {
    const { block, player } = event;
    if (event.cancel || block.typeId !== WHOLE) return;
    const key = placeKey(block.dimension, block.location);
    standing.set(key, read(block));
    breakers.set(key, { player, when: system.currentTick });
});

/** @param {number | undefined} when */
const isNow = (when) => when !== undefined && system.currentTick - when < 5;

/** In creative mode blocks drop nothing, but one that is charged or has a name is not lost. @param {Player} player @param {Hammer} hammer */
const isSpared = (player, hammer) => isCreative(player) && ((!hammer.charge && !hammer.damage && !hammer.name) || hasOneLike(player, hammer));

/** The ender dragon breaks whatever it flies through, but it can't harm the hammer. The game doesn't know that, so then it is put back. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} place */
const isInDragon = (dimension, place) => dimension.getEntities({ type: "minecraft:ender_dragon", location: place, maxDistance: 32 }).some((dragon) => isInside(dragon.getAABB(), place, DRAGON_ROOM));
/** It moves before the block hears about it. */
const DRAGON_ROOM = 6;

/** @type {import("@minecraft/server").BlockCustomComponent} */
export const hammer = {
    // Using it with something in the hand is handled before this. With this, every device also knows that the block can be used.
    onPlayerInteract({ block, player }) {
        if (player && !worn(player)) pickUp(player, block);
    },
    onBreak({ block, brokenBlockPermutation, dimension }) {
        const key = placeKey(dimension, block.location), hammer = standing.get(key) ?? guess(brokenBlockPermutation), breaker = breakers.get(key);
        const isTaken = isNow(taken.get(key));
        for (const list of [standing, breakers, taken]) list.delete(key);
        const isPlayers = breaker?.player.isValid && isNow(breaker.when);
        if (isTaken || (isPlayers && isSpared(breaker.player, hammer))) return;
        if (isPlayers || !isInDragon(dimension, block.center())) dimension.spawnItem(make(hammer), block.center());
        else system.run(() => {
            const spot = blockAt(dimension, block.location);
            if (spot?.isAir) {
                spot.setPermutation(brokenBlockPermutation);
                write(spot, hammer);
            } else dimension.spawnItem(make(hammer), block.center());
        });
    },
    // Twice a second
    onTick({ block }) {
        // Something else may have taken its place
        if (block.typeId !== WHOLE) return;
        const { dimension, location: { x, y, z } } = block, key = placeKey(dimension, block.location);
        if (!standing.has(key)) standing.set(key, read(block));
        if (stateOf(block, LIT) !== true) return;
        show(dimension, "shock_arcs", { x: x + 0.5, y, z: z + 0.5 }, { width: 0.7, height: 0.46, count: 6, length: 0.3, time: 0.5 });
        sparks(dimension, { x: x + 0.5, y: y + 0.4, z: z + 0.5 }, 1 + Math.floor(Math.random() * 4), 0.5, 0.4);
        if (Math.random() < 1 / 3) playSound(dimension, "firework.twinkle", block.center(), { volume: 0.25, pitch: 1.6 + Math.random() * 0.4 });
    },
};
