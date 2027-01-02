import { world } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";
import { blockAt, placeOfHit, playSound } from "../lib/places.js";
import { isPlayer } from "../lib/who.js";
import { outOfWall, throwBack } from "./foes.js";
import { crumbs, dustOf, quake, SMALL } from "./quake.js";
import { groundAround, groundBelow } from "./quake_ground.js";

/** Makes a small earthquake where it lands. */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

const TYPE = "quality_of_life:graze_ball";
/** It can hit a wall, a tree or something that flies. The ground can be this far below. */
const MAX_DROP = 4;
/** Only the ground this close to the middle gets cracks, and only some of it. */
const CRACK_REACH = 2, CRACK_CHANCE = 0.3;

/** @param {string} names */
const blocks = (names) => new Set(names.split(" ").map((name) => `minecraft:${name}`));
/** Small plants that it shakes off, if they stand on natural ground. No crops or saplings, and nothing that decorates a floor. */
const SHAKES_OFF = blocks("dandelion golden_dandelion poppy blue_orchid allium azure_bluet red_tulip orange_tulip white_tulip pink_tulip oxeye_daisy cornflower lily_of_the_valley wither_rose torchflower closed_eyeblossom open_eyeblossom "
    + "short_grass fern deadbush bush firefly_bush short_dry_grass tall_dry_grass leaf_litter pink_petals wildflowers brown_mushroom red_mushroom moss_carpet");
const SOIL = blocks("grass_block podzol mycelium dirt coarse_dirt dirt_with_roots moss_block pale_moss_block");
/** What natural ground turns into when it cracks. Grass grows back. Everything else stays as it is. @type {Record<string, string>} */
const CRACKED = {
    "minecraft:grass_block": "minecraft:dirt", "minecraft:podzol": "minecraft:dirt", "minecraft:mycelium": "minecraft:dirt",
    "minecraft:stone": "minecraft:cobblestone", "minecraft:deepslate": "minecraft:cobbled_deepslate",
};

/** The last breeze that threw a ball back. */
const THROWN_BACK_BY = "quality_of_life:thrown_back_by";

// The game leaves the balls where they are, because breezes throw them back.
world.afterEvents.projectileHitBlock.subscribe((event) => {
    const ball = event.projectile;
    if (ball?.isValid && ball.typeId === TYPE) burst(ball, outOfWall(event.location, event.getBlockHit().face), event.source);
});
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const ball = event.projectile, victim = event.getEntityHit().entity;
    if (!ball?.isValid || ball.typeId !== TYPE) return;
    if (victim?.isValid) {
        if (victim.id === ball.getDynamicProperty(THROWN_BACK_BY)) return;
        if (throwBack(ball, victim)) {
            ball.setDynamicProperty(THROWN_BACK_BY, victim.id);
            return;
        }
    }
    burst(ball, placeOfHit(event), event.source);
});

/** @param {Entity} ball @param {Vector3} spot @param {Entity} [thrower] */
function burst(ball, spot, thrower) {
    const { dimension } = ball;
    ball.remove();
    for (const block of ["minecraft:moss_block", "minecraft:dirt_with_roots"]) crumbs(dimension, { ...spot, y: spot.y + 0.2 }, dustOf(block), 20, 0.3, 3);
    playSound(dimension, "quality_of_life.graze_ball.burst", spot);
    const ground = groundBelow(dimension, spot, MAX_DROP);
    if (!ground) return;
    const center = { x: spot.x, y: ground.y + 1, z: spot.z };
    // Without the thrower, who may have left, nobody knows what it may change.
    if (thrower?.isValid && !(isPlayer(thrower) && !mayBuild(/** @type {import("@minecraft/server").Player} */ (thrower)))) crack(dimension, center);
    quake(dimension, center, SMALL, thrower);
}

/** Leaves a few cracks in the ground, and shakes off small plants. @param {Dimension} dimension @param {Vector3} center */
function crack(dimension, center) {
    for (const { x, y, z, type } of groundAround(dimension, center, CRACK_REACH).values()) {
        if (Math.random() >= CRACK_CHANCE) continue;
        const above = blockAt(dimension, { x, y: y + 1, z });
        if (above && SHAKES_OFF.has(above.typeId) && SOIL.has(type)) dimension.runCommand(`setblock ${x} ${y + 1} ${z} air destroy`);
        // Whatever else stands there may need the ground as it is.
        if (CRACKED[type] && above?.isAir) dimension.setBlockType({ x, y, z }, CRACKED[type]);
    }
}
