/** The ores that come alive, and where they live. All numbers are those of the Java mod. */

/** @typedef {"coal" | "copper" | "iron" | "gold" | "redstone" | "lapis" | "emerald" | "diamond" | "amethyst" | "nether_gold" | "nether_quartz" | "ancient_debris" | "purest_iron"} Kind */
/** @typedef {"caves" | "nether"} World */

/**
 * How much of the ore a new world has in 144 chunks, for every 16 blocks of height from -64 up. The last number also counts above that. They are as rare as their ore is at a height.
 * Diamonds: only a 25th of the real amount. Ancient debris: an eighth. They should be something special.
 * @type {Record<World, Partial<Record<Kind, number[]>>>}
 */
const AMOUNTS = {
    caves: {
        coal: [0, 0, 0, 10, 740, 2180, 2920, 2580, 960],
        copper: [0, 0, 10, 570, 1550, 2650, 2750, 1630, 460],
        iron: [400, 730, 980, 1610, 2730, 2470, 1150, 230, 230],
        gold: [580, 540, 1060, 820, 400, 120, 0, 0, 0],
        redstone: [2230, 1230, 570, 560, 470, 0, 0, 0, 0],
        lapis: [280, 280, 490, 720, 670, 410, 210, 110, 0],
        diamond: [40, 40, 32, 18, 4, 0, 0, 0, 0],
    },
    nether: {
        nether_gold: [0, 0, 0, 0, 930, 930, 1000, 1000, 1000],
        nether_quartz: [0, 0, 0, 0, 2810, 2810, 2900, 2900, 2900],
        ancient_debris: [0, 0, 0, 0, 10, 10, 1, 1, 1],
    },
};
const LOWEST = -64;
const BAND = 16;

/** @param {number} n from 0 up to this, without it */
export const random = (n) => Math.floor(Math.random() * n);
/** @param {number} a @param {number} b a number from a to b, both included */
export const between = (a, b) => a + random(b - a + 1);

/** One of the kinds that live here. The more of its ore there is at this height, the more likely it is. @param {number} y @param {World} where @returns {Kind} */
export function pick(y, where) {
    const amounts = Object.entries(AMOUNTS[where]).map(([kind, bands]) => /** @type {const} */ ([kind, bands[Math.min(Math.max(Math.floor((y - LOWEST) / BAND), 0), bands.length - 1)]]));
    let number = random(amounts.reduce((sum, [, amount]) => sum + amount, 0));
    const found = amounts.find(([, amount]) => (number -= amount) < 0);
    return /** @type {Kind} */ ((found ?? amounts[0])[0]);
}

/**
 * A place where one kind is more common than its ore would make it.
 * favorite: the kind that is at home in the dark here. share: how many of all that appear in the dark here are of that kind, besides those that would come anyway.
 * onTop: the kind that also walks around under the open sky here. lowest: from which height on. isCrowded: whether lots of them walk around there.
 * @typedef {{favorite: Kind, share: number, onTop?: Kind, lowest?: number, isCrowded?: boolean}} Home
 */
/** @satisfies {Record<string, Home>} */
export const HOMES = {
    ancient_city: { favorite: "diamond", share: 0.12 },
    trial_chambers: { favorite: "copper", share: 0.7 },
    mineshaft: { favorite: "iron", share: 0.7 },
    fortress: { favorite: "nether_gold", share: 0.25 },
    bastion: { favorite: "ancient_debris", share: 0.015 },
    /** The only place where it lives. */
    ferrite_cave: { favorite: "purest_iron", share: 0.1 },
    mesa: { favorite: "gold", share: 0.6, onTop: "gold" },
    /** On top it is full of coal ones. Emerald ones live below, and very few of them on top. Mountain biomes also have valleys and slopes further down. */
    mountain: { favorite: "emerald", share: 0.05, onTop: "coal", lowest: 100, isCrowded: true },
};
/** How many of those on top are the favorite of the place. */
const FAVORITE_ON_TOP = 0.01;

/** One of the kinds that live in the dark here: in places that they love, or a landscape, or such places below such a landscape. The first one goes first. @param {number} y @param {World} where @param {(Home | undefined)[]} homes */
export function pickAt(y, where, ...homes) {
    return homes.find((home) => home && Math.random() < home.share)?.favorite ?? pick(y, where);
}

/** One of the kinds that walk around under the open sky here. @param {Home} home */
export const pickOnTop = (home) => (Math.random() < FAVORITE_ON_TOP ? home.favorite : home.onTop);
