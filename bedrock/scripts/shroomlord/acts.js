// What the Shroomlord does for a while. He doesn't walk meanwhile. gen/shroomlord_shapes.py has the same list with the movements.

/** The values of his property quality_of_life:act. */
export const Act = Object.freeze({
    NONE: 0,
    /** Grows out of the ground for the first time. */
    AWAKENING: 1,
    /** Swells before he shoots. */
    CHARGING: 2,
    SHOOTING: 3,
    SMASHING: 4,
    SINKING: 5,
    /** Comes out of the ground near his target. */
    RISING: 6,
    /** Raises his arms and roars, and mushlings grow out of the ground. */
    CALLING: 7,
    /** Stands still, swells, and throws green spores in all directions. */
    BURSTING: 8,
    DYING: 9,
});

/** How long each of them takes, in ticks. */
export const TICKS = [0, 60, 12, 10, 24, 15, 20, 40, 60, 40];

/** @param {number} act */
export const isAttack = (act) => act === Act.CHARGING || act === Act.SHOOTING || act === Act.SMASHING || act === Act.CALLING || act === Act.BURSTING;
