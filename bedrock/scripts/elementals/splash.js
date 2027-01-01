import { EntityDamageCause, MolangVariableMap } from "@minecraft/server";
import { harm } from "../lib/harm.js";
import { blockAt, playSound, sees, showParticle } from "../lib/places.js";
import { every } from "../lib/ticks.js";
import { isPlayer } from "../lib/who.js";
import { distanceToBox, isFoe, isVictim } from "./foes.js";

/** The water of a wave ball that burst. It flies from the middle in all directions, in the air and under water, and everyone whom it reaches gets hurt. No water is left behind. */
/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */
/**
 * @typedef {{radius: number, damage: number, ticks: number, drops: number, jets: number, fountain: number, mist: number, volume: number, pitch: number}} Size
 * ticks: after which time it has got that far. drops, fountain, mist: how many drops burst out of the middle, shoot up, and fly as far as it hurts. jets: how many jets of water shoot out between them.
 */

/** Of a ball that somebody has thrown. It gets everywhere, and so to them as well. @type {Size} */
export const LARGE = { radius: 8, damage: 4, ticks: 12, drops: 170, jets: 9, fountain: 50, mist: 110, volume: 1.6, pitch: 0.6 };
/** Of a ball that a wave has shot. @type {Size} */
export const SMALL = { radius: 2.5, damage: 3, ticks: 6, drops: 45, jets: 6, fountain: 15, mist: 25, volume: 1, pitch: 0.9 };
/** Of how many drops a jet is made. */
const JET_DROPS = 11;
/** How close to the middle a wall or the ground has to be for everything to fly away from it. */
const CLOSE = 0.6;
/** This far below the surface the fountain still gets out of the water. */
const SHALLOW = 3;

/** @typedef {{dimension: Dimension, center: Vector3, source: Vector3, size: Size, owner?: Entity, fights?: string, struck: Set<string>, time: number}} Splash source: from where it finds its way to everyone: a little above the middle, so that it gets over a step */
/** @type {Set<Splash>} */
const splashes = new Set();

/** Starts one here. @param {Dimension} dimension @param {Vector3} center @param {Size} size @param {Entity} [owner] @param {string} [fights] whom the owner fights with @param {Entity} [hit] whom the ball has hit, and who is hurt enough already */
export function splash(dimension, center, size, owner, fights, hit) {
    const above = up(center, 1);
    const open = sees(dimension, center, above);
    splashes.add({ dimension, center, source: open ? above : center, size, owner, fights, struck: new Set(hit ? [hit.id] : []), time: 0 });
    playSound(dimension, "quality_of_life.wave_ball.burst", center, { volume: size.volume, pitch: size.pitch + 0.2 * Math.random() });
    show(dimension, center, size, open);
}

every(1, () => {
    for (const now of splashes) {
        if (++now.time >= now.size.ticks) splashes.delete(now);
        // It is fast in the beginning.
        drench(now, now.size.radius * (1 - (1 - now.time / now.size.ticks) ** 2));
    }
});

/** @param {Splash} now @param {number} front */
function drench({ dimension, center, source, size, owner, fights, struck }, front) {
    for (const victim of dimension.getEntities({ location: center, maxDistance: front + 4 })) {
        const own = victim.id === owner?.id;
        if (struck.has(victim.id) || !(own ? size === LARGE && isVictim(victim) : isFoe(owner, victim, fights)) || distanceToBox(victim, center) > front) continue;
        // Walls keep it out.
        if (!sees(dimension, source, victim.getHeadLocation()) && !sees(dimension, source, victim.getAABB().center)) continue;
        struck.add(victim.id);
        hurtInPlace(victim, size.damage, own ? undefined : owner);
    }
}

/** Hurts somebody without pushing them. @param {Entity} victim @param {number} damage @param {Entity} [attacker] whoever gets wet from their own ball is not their own enemy */
function hurtInPlace(victim, damage, attacker) {
    if (!attacker?.isValid) {
        victim.applyDamage(damage, { cause: EntityDamageCause.contact });
        return;
    }
    const before = victim.getVelocity();
    if (!harm(victim, damage, { cause: EntityDamageCause.entityAttack, damagingEntity: attacker }) || !victim.isValid) return;
    try {
        victim.clearVelocity();
        if (isPlayer(victim)) victim.applyKnockback({ x: before.x / 0.4, z: before.z / 0.4 }, before.y);
        else victim.applyImpulse(before);
    } catch { /* nothing moves it */ }
}

/** @param {Vector3} place @param {number} y */
const up = (place, y) => ({ x: place.x, y: place.y + y, z: place.z });
/** @param {Dimension} dimension @param {Vector3} place */
const isWater = (dimension, place) => blockAt(dimension, place)?.typeId.endsWith("water") ?? false;

/** Shows all of its drops. @param {Dimension} dimension @param {Vector3} center @param {Size} size @param {boolean} open whether nothing is right above */
function show(dimension, center, size, open) {
    const wet = isWater(dimension, center);
    const end = wet ? "_wet" : "";
    puff(dimension, center, "quality_of_life:splash_puff", 30);
    puff(dimension, center, wet ? "quality_of_life:splash_bubbles" : "quality_of_life:splash_sprinkle", 40);
    const side = openSides(dimension, center);
    // Right at a wall everything flies away from it. If the wall is only one block high, half of it gets over it instead.
    const above = open && (side.x || side.z) ? openSides(dimension, up(center, 1)) : undefined;
    const overStep = above !== undefined && (side.x !== 0 && above.x === 0 || side.z !== 0 && above.z === 0);
    const places = above && overStep ? [{ place: center, side, share: 0.75 }, { place: up(center, 1), side: { x: above.x || -side.x, y: 1, z: above.z || -side.z }, share: 0.25 }] : [{ place: center, side, share: 1 }];
    for (const { place, side, share } of places) {
        /** @param {string} kind @param {number} count */
        const spray = (kind, count) => {
            const variables = new MolangVariableMap();
            variables.setFloat("variable.radius", size.radius);
            variables.setFloat("variable.time", size.ticks / 20);
            // Small ones are made of smaller drops, but not that much smaller.
            variables.setFloat("variable.bulk", Math.sqrt(size.radius / LARGE.radius));
            variables.setFloat("variable.jets", size.jets);
            variables.setFloat("variable.count", Math.round(count * share));
            variables.setVector3("variable.side", side);
            showParticle(dimension, `quality_of_life:splash_${kind}${end}`, place, variables);
        };
        spray("drops", size.drops);
        spray("jets", size.jets * JET_DROPS);
        spray("mist", size.mist);
        if (place === center && side.y >= 0 && (!wet || isSurfaceNear(dimension, center))) spray("fountain", size.fountain);
    }
}

/** @param {Dimension} dimension @param {Vector3} place @param {string} particle @param {number} count */
function puff(dimension, place, particle, count) {
    const variables = new MolangVariableMap();
    variables.setFloat("variable.count", count);
    showParticle(dimension, particle, place, variables);
}

/** Where everything has to fly because a wall is on the other side: 1 or -1, or 0 if it can fly both ways. @param {Dimension} dimension @param {Vector3} center */
function openSides(dimension, center) {
    /** @param {Vector3} way */
    const open = (way) => Number(sees(dimension, center, { x: center.x + way.x * CLOSE, y: center.y + way.y * CLOSE, z: center.z + way.z * CLOSE }));
    /** @param {Vector3} way @param {Vector3} back */
    const both = (way, back) => open(way) - open(back);
    return { x: both({ x: 1, y: 0, z: 0 }, { x: -1, y: 0, z: 0 }), y: both({ x: 0, y: 1, z: 0 }, { x: 0, y: -1, z: 0 }), z: both({ x: 0, y: 0, z: 1 }, { x: 0, y: 0, z: -1 }) };
}

/** Whether the water ends right above. @param {Dimension} dimension @param {Vector3} center */
function isSurfaceNear(dimension, center) {
    for (let y = 0; y <= SHALLOW; y++) {
        const block = blockAt(dimension, up(center, y));
        if (!block?.typeId.endsWith("water")) return block?.isAir ?? false;
    }
    return false;
}
