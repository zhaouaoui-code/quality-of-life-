// What clouds look like, from outside and from inside.
import { MolangVariableMap, PlatformType, world } from "@minecraft/server";
import { every } from "../lib/ticks.js";
import { distance, eyes, middle } from "../lib/vectors.js";
import { cloudsIn } from "./clouds.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("./clouds.js").Cloud} Cloud */

/** Around the player, in blocks. */
const RANGE = 96;
/** Many clouds share this many new puffs in a tick. */
const MOST_PUFFS = 60;
/** Phones and tablets can't draw as many. */
const MOST_PUFFS_MOBILE = 30;
// How many puffs there are for every block of gas, and how many ticks they last
const SHARE = { smoke: 0.55 / 50, sulfur: 0.34 / 42 };
const PARTICLE = { smoke: "quality_of_life:smoke_puff", sulfur: "quality_of_life:sulfur_puff" };
/** A cloud gets thick quickly, and after that it stays like that. Each time two puffs come out of one spot within a second. */
const FIRST = 20;
/** In smoke one sees about 3 blocks far, so puffs further away would be for nothing. */
const INSIDE = 6;
/** Puffs closer to the eyes would cover everything. The fog does that better. */
const TOO_CLOSE = 1.8;

// One puff right away, or two within a second. They can't be made before the world is there.
/** @type {{quick: MolangVariableMap, slow: MolangVariableMap} | undefined} */
let made;
const amounts = () => (made ??= { quick: amount(1, 100, 0.1), slow: amount(2, 2, 1.2) });
/** @param {number} most @param {number} perSecond @param {number} seconds */
function amount(most, perSecond, seconds) {
    const variables = new MolangVariableMap();
    variables.setFloat("variable.most", most);
    variables.setFloat("variable.rate", perSecond);
    variables.setFloat("variable.time", seconds);
    return variables;
}

every(1, () => {
    for (const dimension of new Set(world.getAllPlayers().map((player) => player.dimension))) {
        const clouds = cloudsIn(dimension);
        if (clouds.length === 0) continue;
        for (const player of dimension.getPlayers()) puff(player, clouds.filter((cloud) => distance(cloud.spot, player.location) < RANGE));
    }
});

/** @param {Player} player @param {Cloud[]} clouds */
function puff(player, clouds) {
    const all = clouds.reduce((sum, cloud) => sum + cloud.cells.length, 0);
    const most = player.clientSystemInfo.platformType === PlatformType.Mobile ? MOST_PUFFS_MOBILE : MOST_PUFFS;
    const head = eyes(player);
    const { quick, slow } = amounts();
    for (const cloud of clouds) {
        const { length } = cloud.cells;
        if (length === 0) continue;
        const young = cloud.seen < FIRST;
        const inside = cloud.gas === "smoke" && cloud.fills(head);
        const wanted = Math.min(length * SHARE[cloud.gas], (most * length) / all) * cloud.thickness * (young ? 3 : 0.5);
        const count = Math.floor(wanted) + (Math.random() < wanted % 1 ? 1 : 0);
        for (let i = 0; i < count; i++) {
            const index = cloud.cells[Math.floor(Math.random() * length)];
            if (index === undefined) continue;
            const place = middle(cloud.placeOf(index));
            const far = distance(place, head);
            if (far < TOO_CLOSE || (inside && far > INSIDE)) continue;
            player.spawnParticle(PARTICLE[cloud.gas], place, young ? quick : slow);
        }
    }
}

// The fog. Each step of it is a file of its own, because scripts can't make fogs.

const TAGS = /** @type {const} */ (["quality_of_life:gas_a", "quality_of_life:gas_b"]);
/** How much light there has to be for each of them. The same as in gen/dynamite_air.py. */
const LIGHTS = [0.12, 0.3, 0.5, 0.7, 0.85, 1];
const STEPS = { smoke: 4, sulfur: 3 };
const NAMES = { smoke: "smoke", sulfur: "fumes" };
/** It closes in quickly, but does not jump. */
const SPEED = 0.12;

/** What somebody in a cloud sees: how deep they are in it, and which fog they have now. @type {Map<string, {smoke: number, sulfur: number, fog: string, tag: 0 | 1}>} */
const views = new Map();

every(1, () => {
    for (const player of world.getAllPlayers()) {
        const clouds = cloudsIn(player.dimension);
        let view = views.get(player.id);
        if (!view && clouds.length === 0) continue;
        const head = eyes(player);
        const around = player.getGameMode() === "Spectator" ? [] : clouds.filter((cloud) => cloud.fills(head));
        if (!view) {
            if (around.length === 0) continue;
            view = { smoke: 0, sulfur: 0, fog: "", tag: 0 };
            views.set(player.id, view);
        }
        for (const gas of /** @type {const} */ (["smoke", "sulfur"])) {
            const target = Math.max(0, ...around.filter((cloud) => cloud.gas === gas).map((cloud) => cloud.thickness));
            view[gas] += Math.min(SPEED, Math.max(-SPEED, target - view[gas]));
        }
        const gas = view.smoke > 0.01 ? "smoke" : "sulfur";
        const deep = view[gas];
        if (deep <= 0.01) {
            clear(player);
            views.delete(player.id);
            continue;
        }
        const step = Math.min(STEPS[gas] - 1, Math.floor(deep * (STEPS[gas] + 0.5)));
        const fog = `quality_of_life:fog_${NAMES[gas]}_${step}_${lightAt(player, head)}`;
        if (fog === view.fog) continue;
        // The new one first, or the normal view would show for a moment
        const old = TAGS[view.tag];
        view.tag = view.tag === 0 ? 1 : 0;
        player.fogSettings.push(fog, TAGS[view.tag]);
        player.fogSettings.remove(old);
        view.fog = fog;
    }
});

/** @param {Player} player @param {import("@minecraft/server").Vector3} head */
function lightAt(player, head) {
    const time = world.getTimeOfDay();
    // By day it is light, at night it is dark, and in between it changes within a minute
    const day = player.dimension.id === "minecraft:overworld" ? Math.min(1, Math.max(0, time < 12000 ? 1 : time < 13800 ? (13800 - time) / 1800 : time < 22200 ? 0 : (time - 22200) / 1800)) : 0;
    let light = 0;
    try {
        light = Math.max((player.dimension.getSkyLightLevel(head) / 15) * day, (player.dimension.getLightLevel(head) / 15) * 0.9);
    } catch { /* the head is above or below the world */ }
    const level = LIGHTS.findIndex((enough) => light <= enough);
    return level < 0 ? LIGHTS.length - 1 : level;
}

/** @param {Player} player */
function clear(player) {
    for (const tag of TAGS) player.fogSettings.remove(tag);
}
// The game remembers fogs of players who leave
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (initialSpawn && player.isValid) clear(player);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => views.delete(playerId));
