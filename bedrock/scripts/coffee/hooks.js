// Lets the tests see what can't be seen from outside.
import { system, world } from "@minecraft/server";
import { lentTo } from "../lib/food.js";
import { worn } from "../lib/items.js";
import { biomeAt, blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { DEPOSITS, depositAt, findIn, land } from "./deposits.js";
import { findGlint } from "./glints.js";
import { METAL_PAN, metalIn } from "./metal.js";
import { read } from "./metalpan.js";
import { examine } from "./pan.js";
import { keep, screens } from "./panning.js";
import { secondsLeft, startRush } from "./rush.js";
import { notFull, scoopsLeft, takeScoop, tidy } from "./stretches.js";

/** What only the add-on knows about a block. @param {import("@minecraft/server").Block} block */
const lookAt = (block) => ({ deposit: depositAt(block)?.biome, scoops: scoopsLeft(block), ...(block.typeId === METAL_PAN ? { metal: read(block) } : examine(block)) });

/** What there is at many places of one height, a letter for each: the first one of the biome that it comes from, or a dot. @param {import("@minecraft/server").Dimension} dimension @param {{x: number, y: number, z: number, size: number, step: number}} where */
function drawMap(dimension, { x, y, z, size, step }) {
    const start = Date.now(), map = Array.from({ length: size * size }, (_, i) => {
        const block = blockAt(dimension, { x: x + (i % size) * step, y, z: z + Math.floor(i / size) * step });
        return (block && depositAt(block)?.biome[0]) ?? ".";
    }).join("");
    return { map, ms: Date.now() - start };
}

/** Scoops many times at once, and counts how often the same was found. @param {string} biome @param {number} times */
function tryOften(biome, times) {
    const deposit = DEPOSITS.find((one) => one.biome === biome), /** @type {Record<string, number>} */ counts = {};
    for (let i = 0; deposit && i < times; i++) {
        const found = findIn(deposit).join();
        counts[found] = (counts[found] ?? 0) + 1;
    }
    return counts;
}

/** Parts of the world that count as another biome, and players who count as somebody with a touch screen. @type {{x: number, z: number, size: number, biome: string}[]} */
const pretended = [], /** @type {Set<string>} */ touching = new Set();

/** The last thing that somebody was told. @type {Map<string, {what: string, tick: number}>} */
const said = new Map();

/** What the river remembers, and how long it takes to look through all of it. */
function weighRivers() {
    const start = Date.now();
    for (let i = 0; i < 20; i++) tidy();
    return { notFull: notFull(), bytes: world.getDynamicPropertyTotalByteCount(), ms: (Date.now() - start) / 20 };
}

if (TESTING) {
    land.biomeAt = (dimension, at) => {
        const part = pretended.find(({ x, z, size }) => at.x >= x && at.x < x + size && at.z >= z && at.z < z + size);
        return part ? /** @type {any} */ ({ hasTags: (/** @type {string[]} */ tags) => tags.includes(part.biome) }) : biomeAt(dimension, at);
    };
    screens.isTouch = (player) => touching.has(player.name);
    const { say } = screens;
    screens.say = (player, what, more) => {
        said.set(player.name, { what, tick: system.currentTick });
        say(player, what, more);
    };
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (!id.startsWith("quality_of_life:coffee_")) return;
        const { number, player: name, seconds, dimension, x, y, z, found, biome, times, size, step, scoops, glints, rivers } = JSON.parse(message);
        const player = world.getAllPlayers().find((one) => one.name === name), block = dimension && blockAt(world.getDimension(dimension), { x, y, z });
        if (id.endsWith("_start") && player) startRush(player, seconds);
        if (id.endsWith("_find") && player) keep(player, found, player.location);
        // The newest one counts
        if (id.endsWith("_pretend")) pretended.unshift({ x, z, size, biome });
        if (id.endsWith("_touch")) touching.add(name);
        if (id.endsWith("_scoop") && block) for (let i = 0; i < scoops; i++) takeScoop(block);
        // One scoop out of each of many stretches far away
        if (id.endsWith("_rivers")) for (let i = 0; i < rivers; i++) takeScoop(/** @type {any} */ ({ x: 100000 + (i % 100) * 16, z: 100000 + Math.floor(i / 100) * 16 }));
        if (!id.endsWith("_ask")) return;
        system.sendScriptEvent("quality_of_life_test:coffee", JSON.stringify({
            number, ...(block ? lookAt(block) : {}), ...(player ? { left: secondsLeft(player), lent: lentTo(player), carried: metalIn(worn(player)), said: said.get(player.name) } : {}), ...(biome ? { counts: tryOften(biome, times) } : {}), ...(size ? drawMap(world.getDimension(dimension), { x, y, z, size, step }) : {}),
            ...(player && glints ? { glints: Array.from({ length: glints }, () => findGlint(player)).filter((glint) => glint) } : {}), ...(rivers ? weighRivers() : {}),
        }));
    });
}
