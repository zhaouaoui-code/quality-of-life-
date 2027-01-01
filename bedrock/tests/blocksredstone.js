// Everything of the add-on that listens to redstone, while the game forgets about such blocks now and then.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const TNT = ["mining_tnt", "fire_tnt", "soul_fire_tnt", "smoke_tnt", "nausea_tnt"].map((name) => Q + name);
const KINDS = [...TNT, `${Q}coffee_trapdoor`, `${Q}coffee_fence_gate`, `${Q}coffee_door`, `${Q}resistor`, `${M}tnt`, `${M}redstone_lamp`];
const WAYS = ["a block of redstone", "a lever behind a stone", "dust"];
/** What happens in each round of a place, in ticks: a signal comes, it has to be heard, nobody waits for it any longer, it goes, and that has to be heard too. */
const ROUND = 34, ON = 7, HEARD = 7, LATEST = 26, OFF = 27;

/** Loads land with redstone on it, and lets go of it again. Whatever is placed or changes in that moment, the game may never tell about redstone again. */
function unloadLand(t, lanes) {
    const state = { over: false, times: 0 };
    const lane = async (number) => {
        for (let n = 0; !state.over; n++) {
            const x = 60000 + number * 20000 + n * 200, at = (dx, dz) => ({ x: x + dx, y: -60, z: dz });
            t.dimension.runCommand(`tickingarea add circle ${x} -60 0 2 land${number}_${n} true`);
            for (let i = 0; i < 60 && !t.dimension.isChunkLoaded(at(20, 20)); i++) await t.wait(1);
            await t.wait(3);
            for (let dx = -16; dx <= 16; dx += 4) {
                for (let dz = -16; dz <= 16 && t.dimension.isChunkLoaded(at(dx, dz)); dz += 4) {
                    t.dimension.setBlockType(at(dx, dz), "minecraft:redstone_lamp");
                    t.dimension.setBlockType(at(dx, dz + 1), "minecraft:redstone_block");
                }
            }
            await t.wait(5 + n % 5);
            t.dimension.runCommand(`tickingarea remove land${number}_${n}`);
            state.times++;
            await t.wait(1 + n % 5);
        }
    };
    const all = Array.from({ length: lanes }, (_, number) => lane(number));
    return { state, end: () => { state.over = true; return Promise.all(all); } };
}

test("signals are heard while land with redstone on it is unloaded", async (t) => {
    const places = [];
    for (let x = -36; x <= 36; x += 4) for (let z = -36; z <= 34; z += 5) places.push({ x, z, kind: KINDS[places.length % KINDS.length], way: WAYS[Math.floor(places.length / KINDS.length) % 3], quiet: "", isUsed: false });
    for (const { x, z, way } of places) if (way !== WAYS[0]) t.set(x, 0, z + 1, way === WAYS[1] ? "minecraft:stone" : "minecraft:redstone_wire");
    const signal = ({ x, z, way }, on) => {
        if (way === WAYS[1]) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
        else t.set(x, 0, z + (way === WAYS[2] ? 2 : 1), on ? "minecraft:redstone_block" : "minecraft:air");
    };
    /** Whether it does what a signal makes it do. */
    const hears = ({ x, z, kind }) => {
        const block = t.block(x, 0, z), states = block.permutation.getAllStates();
        return kind.endsWith("tnt") || kind.endsWith("lamp") ? block.typeId !== kind : states[`${Q}powered`] === true;
    };
    const land = unloadLand(t, 3), sums = {}, quiet = {};
    const count = (sum, name) => void (sum[name] = (sum[name] ?? 0) + 1);
    let signals = 0;
    try {
        for (const start = system.currentTick, end = start + 1700; system.currentTick < end;) {
            const now = system.currentTick - start;
            for (const [i, place] of places.entries()) {
                const age = (now + i * 5) % ROUND, { x, z, kind, way } = place, name = `${kind.replace(Q, "").replace(M, "m:")} beside ${way}`, isSwitch = !kind.endsWith("tnt");
                if (!place.isUsed && age) continue;
                place.isUsed = true;
                if (age === 0) {
                    if (kind.endsWith("_door")) t.set(x, 1, z, "minecraft:air");
                    t.set(x, 0, z, "minecraft:air");
                    t.set(x, 0, z, kind);
                    if (kind.endsWith("_door")) t.set(x, 1, z, kind, { "minecraft:multi_block_part": 1 });
                } else if (age === ON) {
                    if (hears(place)) count(sums, `${name}: before the signal`);
                    place.quiet = `${t.block(x, 0, z).getRedstonePower()}`;
                    signal(place, true);
                    signals++;
                } else if (age === ON + HEARD) {
                    const isHeard = hears(place);
                    if (!isHeard) count(sums, `${name}: late`);
                    if (isSwitch) count(quiet, `power ${place.quiet} before, ${t.block(x, 0, z).getRedstonePower()} after, ${isHeard ? "heard" : "late"}`);
                } else if (age === LATEST) {
                    if (!hears(place)) count(sums, `${name}: never`);
                } else if (age === OFF) {
                    signal(place, false);
                } else if (age === ROUND - 1 && isSwitch && hears(place)) {
                    count(sums, `${name}: on without a signal`);
                }
            }
            if (now % 10 === 0) for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 70, excludeTypes: ["minecraft:player"] })) entity.remove();
            await t.wait(1);
        }
    } finally {
        await land.end();
    }
    t.log("of", signals, "signals, while land was unloaded", land.state.times, "times", sums);
    t.log(quiet);
    t.equal(Object.keys(sums).filter((name) => !name.startsWith("m:")).join("; "), "", "signals that weren't heard at once");
}, { ticks: 5000, alone: true });
