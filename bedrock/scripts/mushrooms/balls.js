// Spore balls: what happens when they are thrown and where they land.
import { Direction, world } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";
import { placeOfHit, playSound, showParticle } from "../lib/places.js";
import { SIDES, add, floor } from "../lib/vectors.js";
import { isPlayer } from "../lib/who.js";
import { Ground, SLOWING_ROOTS, THORNY_ROOTS } from "./ground.js";
import { growGarden, growNether } from "./growth.js";
import { growRoots } from "./roots.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @type {Map<string, {particles: string[], grow: (dimension: Dimension, center: Vector3, thrower?: Entity) => void}>} */
const BALLS = new Map([
    ["quality_of_life:brown_spore_ball", {
        particles: ["quality_of_life:brown_mushroom_bits", "quality_of_life:brown_spore_puff", "quality_of_life:brown_spore_ring"],
        grow: (dimension, center) => growRoots(dimension, center, SLOWING_ROOTS),
    }],
    ["quality_of_life:warped_spore_ball", {
        particles: ["quality_of_life:warped_mushroom_bits", "quality_of_life:warped_spore_puff", "quality_of_life:warped_spore_ring"],
        grow: (dimension, center) => growRoots(dimension, center, THORNY_ROOTS),
    }],
    ["quality_of_life:red_spore_ball", {
        particles: ["quality_of_life:red_mushroom_bits", "quality_of_life:red_spore_puff", "quality_of_life:red_spore_ring"],
        grow: growGarden,
    }],
    ["quality_of_life:crimson_spore_ball", {
        particles: ["quality_of_life:crimson_mushroom_bits", "quality_of_life:crimson_spore_puff", "quality_of_life:crimson_spore_ring"],
        grow: growNether,
    }],
]);
/** @type {Record<Direction, Vector3>} */
const NEXT_TO = {
    [Direction.Up]: SIDES.up, [Direction.Down]: SIDES.down, [Direction.North]: SIDES.north, [Direction.South]: SIDES.south, [Direction.East]: SIDES.east, [Direction.West]: SIDES.west,
};

world.afterEvents.itemUse.subscribe(({ itemStack, source }) => {
    if (source.isValid && BALLS.has(itemStack.typeId)) playSound(source.dimension, "entity.snowball.throw", source.location, { volume: 0.5, pitch: 0.4 / (Math.random() * 0.4 + 0.8) });
});

world.afterEvents.projectileHitBlock.subscribe((event) => {
    if (!BALLS.has(event.projectile.typeId)) return;
    const { block, face } = event.getBlockHit();
    burst(event.projectile.typeId, event.dimension, event.location, add(block.location, NEXT_TO[face]), event.source);
});

world.afterEvents.projectileHitEntity.subscribe((event) => {
    if (!BALLS.has(event.projectile.typeId)) return;
    const place = placeOfHit(event);
    burst(event.projectile.typeId, event.dimension, place, floor(place), event.source);
});

/**
 * @param {string} type the ball
 * @param {Dimension} dimension
 * @param {Vector3} center where exactly it hit something
 * @param {Vector3} place the block that it is in
 * @param {Entity} [thrower]
 */
function burst(type, dimension, center, place, thrower) {
    const ball = BALLS.get(type);
    if (!ball) return;
    for (const particle of [...ball.particles, "quality_of_life:spore_poof"]) showParticle(dimension, particle, center);
    playSound(dimension, "dig.fungus", center, { volume: 1.5, pitch: 0.7 });
    playSound(dimension, "wind_charge.burst", center, { volume: 0.4, pitch: 1.6 });
    // In adventure mode nobody may change the world.
    if (!thrower || !isPlayer(thrower) || mayBuild(/** @type {import("@minecraft/server").Player} */ (thrower))) ball.grow(dimension, new Ground(dimension).drop(place), thrower);
}
