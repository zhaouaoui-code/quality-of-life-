// The Colory in real land. Each of the areas colorywild, colorywildb and colorywildc runs this in a world of its own.
import { GameMode, system, world } from "@minecraft/server";
import { dump } from "./coloryland.js";
import { comeTo, WAYS } from "./coming.js";
import { ask, guestsOf, inspect, isJock, overworld, wildLichen } from "./colorytools.js";
import { visit } from "./ferriteland.js";
import { test } from "./harness.js";

const SQUARE = 19 * 16;
const round = (n) => Math.round(n * 10) / 10;
/** How long it may take to look for them, in milliseconds. */
const TIME = 13 * 60 * 1000;
const PICTURES = 5;

test("colories in real land", async (t) => {
    t.hurry();
    t.log("seed", world.seed);
    const { places } = await ask(t, "places", { from: { x: 0, z: 0 }, far: 2400 }), domes = [], wrong = [], totals = {}, start = Date.now(), times = [], ticks = [], lichen = { counts: [0, 0, 0, 0, 0, 0], loose: 0 };
    let last = Date.now(), looked = 0, isBusy = false;
    const clock = system.runInterval(() => {
        // What the test does itself doesn't count
        if (isBusy) ticks.push(Date.now() - last);
        last = Date.now();
    });
    for (const [x, z] of places) {
        if (Date.now() - start > TIME) break;
        await t.wait(2);
        isBusy = true;
        const { dome, ticks } = await ask(t, "visit", { place: { x, z } });
        isBusy = false;
        looked++;
        times.push(ticks);
        if (dome === undefined) wrong.push(`nothing is known about ${x} ${z}`);
        if (!dome) continue;
        await visit(t, { x: Math.floor(dome.at.x / 16) * 16, z: Math.floor(dome.at.z / 16) * 16 }, 48, async (dimension) => {
            // The mobs of a chunk come a little later than its blocks
            for (let n = 0; n < 40 && guestsOf(dome).length < 4; n += 2) await t.wait(2);
            const found = inspect(dome), { at } = dome;
            domes.push({ dome, found });
            const { counts, loose } = wildLichen(dome);
            counts.forEach((count, i) => void (lichen.counts[i] += count));
            lichen.loose += loose;
            for (const [type, count] of Object.entries(found.counts)) totals[type] = (totals[type] ?? 0) + count;
            t.log("dome", at.x, at.y, at.z, "looks", dome.turn, dimension.getBiome(at).id.slice(10), { ...found, wrong: undefined, counts: undefined, cells: undefined }, "ticks", ticks);
            if (found.wrong.length) {
                wrong.push(`${at.x} ${at.y} ${at.z}: ${found.wrong.slice(0, 5).join(", ")}`);
                t.log("WRONG", at, found.wrong.slice(0, 8));
            }
            if (domes.length <= PICTURES || found.wrong.length) {
                for (const guest of guestsOf(dome)) t.log("guest", `colory_${at.x}_${at.y}_${at.z}`, guest.typeId, guest.location, guest.getRotation().y);
                await dump(t, `colory_${at.x}_${at.y}_${at.z}_${dome.turn}_${dome.feet.x}_${dome.feet.y}_${dome.feet.z}`, { x: at.x - 32, y: Math.max(-64, at.y - 12), z: at.z - 32 }, { x: at.x + 31, y: at.y + 24, z: at.z + 31 });
            }
        });
    }
    system.clearRun(clock);
    ticks.sort((a, b) => a - b);
    const apart = domes.flatMap(({ dome: { at } }, i) => domes.slice(i + 1).map(({ dome: { at: other } }) => Math.hypot(at.x - other.x, at.z - other.z)));
    const nearest = domes.map(({ dome: { at } }) => Math.min(...domes.filter(({ dome }) => dome.at !== at).map(({ dome }) => Math.hypot(at.x - dome.at.x, at.z - dome.at.z))));
    t.log(looked, "places,", domes.length, "domes, one in every square of", round(Math.sqrt(looked * SQUARE * SQUARE / domes.length)), "blocks; the two nearest are", round(Math.min(...apart)), "apart, on average", round(nearest.reduce((sum, n) => sum + n, 0) / nearest.length));
    t.log("heights", domes.map(({ dome }) => dome.at.y).sort((a, b) => a - b));
    t.log("room in front in percent", domes.map(({ found }) => found.room).sort((a, b) => a - b));
    t.log("ores", domes.map(({ found }) => found.ores).sort((a, b) => a - b), "diamonds", domes.map(({ found }) => found.diamonds), "emeralds", domes.map(({ found }) => found.emeralds));
    t.log("all blocks of their walls", totals);
    t.log("all gremlins", domes.flatMap(({ found }) => found.gremlins).reduce((all, kind) => ({ ...all, [kind]: (all[kind] ?? 0) + 1 }), {}));
    t.log("glow lichen around them that the game made", lichen);
    t.log("ticks for a place", { least: Math.min(...times), middle: [...times].sort((a, b) => a - b)[times.length >> 1], most: Math.max(...times) });
    t.log("milliseconds from tick to tick", { middle: ticks[ticks.length >> 1], "99 of 100": ticks[Math.floor(ticks.length * 0.99)], "999 of 1000": ticks[Math.floor(ticks.length * 0.999)], most: ticks[ticks.length - 1] }, "of", ticks.length);
    t.ok(domes.length > 2, `only ${domes.length} domes`);
    t.ok(Math.min(...apart) >= 300, "two of them are too near to each other");
    // Domes have none on their floor, and the game makes little of that
    t.ok(lichen.counts.slice(1).every((count) => count > 5) && lichen.loose === 0, `the bits of glow lichen mean something else: ${JSON.stringify(lichen)}`);
    t.equal(wrong.join("; "), "", "what is wrong");
    saved = domes.map(({ dome }) => dome);
}, { ticks: 20 * 60 * 20, alone: true });

/** From here on somebody on foot could look for a way down into the caves. Who rides or flies has to stop first, and it takes him longer than so many ticks to get down. */
const NEAR = 128, DOWN = 400, ON_FOOT = 0.4;
/** From so far away on domes are built, and how many places somebody goes to in each way at most until there is one. */
const ASKED = 256, TRIES = 7;

test("a place is done before somebody who comes there gets near", async (t) => {
    const { places } = await ask(t, "places", { from: { x: 0, z: 0 }, far: 4000 }), dome = async (place) => (await ask(t, "recall", { place })).dome;
    const next = async () => {
        for (;;) {
            const [x, z] = places.pop();
            // Nobody has been near before
            if (await dome({ x, z }) === undefined) return { x, z };
        }
    };
    for (const [name, speed] of Object.entries(WAYS)) {
        // Three of four places have no dome. That says little about how long one takes.
        let isDome = false;
        for (let n = 1; n <= TRIES && !isDome; n++) {
            const place = await next(), { what, away, ticks } = await comeTo(t, place, speed, () => dome(place), { near: ASKED, ahead: 0, stays: DOWN });
            isDome = Boolean(what);
            t.log(name, `${n}:`, away < 0 ? `he has been there for ${Math.round(-away / speed)} ticks` : `he is still ${away} blocks away`, "after", ticks, "ticks:", what ? "a dome" : "none");
            t.ok(speed > ON_FOOT || away >= NEAR, `${name} he is only ${away} blocks away`);
        }
    }
}, { ticks: 20 * 60 * 12, alone: true });

/** @type {any[]} */
let saved = [];
/** How far it is from a place to the nearest block of a wall, as seen from above. */
const away = ({ x, z }, wall) => Math.min(...wall.map(([a, , c]) => Math.hypot(Math.max(a - x, 0, x - a - 1), Math.max(c - z, 0, z - c - 1))));

test("the command brings somebody in front of a Colory", async (t) => {
    const player = t.player(0, 250, 0, { mode: GameMode.Survival });
    for (const [x, z] of [[300, 300], [-900, 700], [5000, -4000]]) {
        player.teleport({ x, y: 250, z }, { dimension: overworld() });
        player.removeEffect("night_vision");
        const start = system.currentTick;
        await t.wait(1);
        player.runCommand(z === 300 ? "colory" : "quality_of_life:colory");
        // What happens to him while he waits high up in the air is not what this is about
        let before = { health: 20, at: player.location };
        await t.until(() => {
            if (player.location.y < 100 && player.getEffect("night_vision")) return true;
            before = { health: t.health(player), at: player.location };
            return false;
        }, 6000, `brought somewhere from ${x} ${z}`);
        const ticks = system.currentTick - start, seconds = player.getEffect("night_vision").duration / 20;
        await t.wait(25);
        const { places } = await ask(t, "places", { from: player.location, far: 200 });
        let dome;
        for (const [a, c] of places) {
            const known = (await ask(t, "recall", { place: { x: a, z: c } })).dome;
            if (known && Math.hypot(known.at.x - player.location.x, known.at.z - player.location.z) < 20) dome = known;
        }
        t.ok(dome, "there is no dome");
        const found = inspect(dome), { location } = player, far = away(location, found.cells.wall), feet = { x: Math.floor(location.x), y: Math.floor(location.y + 0.01), z: Math.floor(location.z) };
        const yaw = Math.atan2(location.x - dome.at.x - 0.5, dome.at.z + 0.5 - location.z) * 180 / Math.PI, aside = ((player.getRotation().y - yaw) % 360 + 540) % 360 - 180;
        const column = [-1, 0, 1].map((up) => overworld().getBlock({ ...feet, y: feet.y + up }).typeId);
        t.log("from", x, z, "after", ticks, "ticks to", feet, `${round(far)} blocks in front of ${dome.at.x} ${dome.at.y} ${dome.at.z}, looks aside by`, round(aside), "stands on", column.join(), "night vision for", seconds, "seconds", found.wrong, "sees", found.visible);
        t.ok(far >= 4.5 && far <= 8.5, `${far} blocks away`);
        t.near(aside, 0, 15, "the way the player looks");
        t.near(seconds, 30, 1.5, "seconds of night vision");
        t.ok(!/air|water|lava/.test(column[0]) && !/water|lava/.test(column.slice(1).join()), column.join());
        t.equal(guestsOf(dome).filter(isJock).length, 1, "jocks inside");
        t.log("health", t.health(player), "and before", before);
        t.ok(t.health(player) >= before.health, "he was hurt");
        t.equal(found.wrong.join(), "", "what is wrong");
    }
}, { ticks: 20 * 60 * 6, alone: true });
