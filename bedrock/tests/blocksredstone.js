// Everything of the add-on that listens to redstone, while the game forgets about such blocks now and then.
import { system } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:", M = "minecraft:";
const TNT = ["mining_tnt", "fire_tnt", "soul_fire_tnt", "smoke_tnt", "nausea_tnt"].map((name) => Q + name);
const KINDS = [...TNT, `${Q}coffee_trapdoor`, `${Q}coffee_fence_gate`, `${Q}coffee_door`, `${Q}resistor`, `${M}tnt`, `${M}redstone_lamp`];
const WAYS = ["a block of redstone", "a lever behind a stone", "dust"];
/** When a place gets its signal and loses it again, in ticks since a new block was put down there. TNT hears only one of them. */
const SIGNALS = new Map([[7, true], [25, false], [43, true], [61, false]]), ROUND = 79;
/** So long anything takes at most to hear a signal. If the game forgets about it and a stone is in between, it has to look for itself whether there is one, and does so less often. */
const SOON = 8, LATER = 18;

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
    for (let x = -36; x <= 36; x += 4) for (let z = -36; z <= 34; z += 5) places.push({ x, z, kind: KINDS[places.length % KINDS.length], way: WAYS[Math.floor(places.length / KINDS.length) % 3], isUsed: false, wanted: undefined, since: 0 });
    for (const { x, z, way } of places) if (way !== WAYS[0]) t.set(x, 0, z + 1, way === WAYS[1] ? "minecraft:stone" : "minecraft:redstone_wire");
    const signal = (place, on) => {
        const { x, z, way } = place;
        if (way === WAYS[1]) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
        else t.set(x, 0, z + (way === WAYS[2] ? 2 : 1), on ? "minecraft:redstone_block" : "minecraft:air");
        place.wanted = on;
        place.since = system.currentTick;
    };
    const isTnt = ({ kind }) => kind.endsWith("tnt");
    /** Whether it does what a signal makes it do. */
    const isOn = ({ x, z, kind }) => {
        const block = t.block(x, 0, z), states = block.permutation.getAllStates();
        return kind.endsWith("tnt") || kind.endsWith("lamp") ? block.typeId !== kind : states[`${Q}powered`] === true;
    };
    const build = ({ x, z, kind }) => {
        for (const y of [1, 0]) t.set(x, y, z, "minecraft:air");
        t.set(x, 0, z, kind);
        if (kind.endsWith("_door")) t.set(x, 1, z, kind, { "minecraft:multi_block_part": 1 });
    };
    const land = unloadLand(t, 3), delays = {}, wrong = {};
    const count = (sum, name) => void (sum[name] = (sum[name] ?? 0) + 1);
    let signals = 0;
    try {
        for (const start = system.currentTick; system.currentTick < start + 1800;) {
            for (const [i, place] of places.entries()) {
                const age = (system.currentTick - start + i * 5) % ROUND, { kind, way } = place, name = `${kind.replace(Q, "").replace(M, "m:")} beside ${way}`, next = SIGNALS.get(age);
                if (place.wanted !== undefined && isOn(place) === place.wanted) {
                    const took = system.currentTick - place.since;
                    count(delays[`${name}, ${place.wanted ? "on" : "off"}`] ??= {}, took);
                    if (took > (way === WAYS[1] ? LATER : SOON)) count(wrong, `${name}: late`);
                    place.wanted = undefined;
                }
                if (!place.isUsed && age) continue;
                if (age === 0 || (isTnt(place) && next === false)) {
                    if (place.wanted) count(wrong, `${name}: never`);
                    if (place.isUsed) signal(place, false);
                    build(place);
                    place.isUsed = true;
                    place.wanted = undefined;
                } else if (next !== undefined) {
                    if (place.wanted !== undefined) count(wrong, `${name}: never ${place.wanted}`);
                    if (isOn(place) === next) count(wrong, `${name}: too early`);
                    signal(place, next);
                    signals++;
                }
            }
            if (system.currentTick % 10 === 0) for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 70, excludeTypes: ["minecraft:player"] })) entity.remove();
            await t.wait(1);
        }
    } finally {
        await land.end();
    }
    t.log("of", signals, "signals, while land was unloaded", land.state.times, "times");
    for (const [name, took] of Object.entries(delays)) t.log(name, "after so many ticks:", took);
    t.log("wrong:", wrong);
    t.equal(Object.keys(wrong).filter((name) => !name.startsWith("m:")).join("; "), "", "signals that weren't heard soon");
}, { ticks: 5000, alone: true });
