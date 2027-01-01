// Explosions that scripts make. The game doesn't tell where they are, only which blocks they break.

/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @type {Vector3 | undefined} */
let center;

/** Like createExplosion. @param {import("@minecraft/server").Dimension} dimension @param {Vector3} place @param {number} power @param {import("@minecraft/server").ExplosionOptions} options */
export function explodeAt(dimension, place, power, options) {
    center = place;
    try {
        return dimension.createExplosion(place, power, options);
    } finally {
        center = undefined;
    }
}

/** Where the explosion is that a script is just making. Only an event before it can ask. */
export const placeOfBlast = () => center;
