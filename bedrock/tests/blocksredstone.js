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

/** Coffee wood and another wood of the game, whose doors, trapdoors and gates have to do the same. */
const COFFEE = `${Q}coffee_`, POPLAR = `${M}poplar_`, OPENS = ["trapdoor", "fence_gate", "door"];
const WOODS = OPENS.flatMap((name) => [POPLAR + name, COFFEE + name]);
const isOurs = (kind) => kind.startsWith(Q);
/** Puts something there that redstone opens. A door has two halves. */
function stand(t, x, z, kind, states = {}) {
    t.set(x, 0, z, kind, states);
    if (kind.endsWith("_door")) t.set(x, 1, z, kind, { ...states, ...(isOurs(kind) ? { "minecraft:multi_block_part": 1 } : { upper_block_bit: true }) });
}
const isOpen = (t, x, z) => {
    const states = t.block(x, 0, z).permutation.getAllStates();
    return states.open_bit ?? states[`${Q}open`] ?? states.lit;
};

test("short signals while land with redstone on it is unloaded", async (t) => {
    // Resistors and copper bulbs change with each signal, the others are open as long as it lasts
    const kinds = [...WOODS, `${Q}resistor`, `${M}copper_bulb`], ways = ["a block of redstone", "a lever behind a stone", "a repeater behind a stone", "dust"], lengths = [2, 4, 8, 12, 16], ROUND = 44, places = [];
    for (let x = -36; x <= 36; x += 4) for (let z = -36; z <= 34; z += 5) places.push({ x, z, kind: kinds[places.length % kinds.length], way: ways[Math.floor(places.length / kinds.length) % ways.length], rounds: places.length });
    const give = ({ x, z, way }, on) => {
        if (way === ways[1]) t.set(x, 0, z + 2, "minecraft:lever", { lever_direction: "south", open_bit: on });
        else t.set(x, 0, z + { [ways[0]]: 1, [ways[2]]: 3, [ways[3]]: 2 }[way], on ? "minecraft:redstone_block" : "minecraft:air");
    };
    /** Whether the signal is there. The game itself loses one now and then. */
    const isGiven = ({ x, z, way, on }) => {
        if (way === ways[2]) return t.block(x, 0, z + 2).typeId === "minecraft:powered_repeater";
        return way === ways[3] ? t.block(x, 0, z + 1).permutation.getState("redstone_signal") > 0 : on;
    };
    for (const place of places) {
        const { x, z, kind, way } = place;
        stand(t, x, z, kind);
        if (way === ways[1] || way === ways[2]) t.set(x, 0, z + 1, "minecraft:stone");
        if (way === ways[2]) t.set(x, 0, z + 2, "minecraft:unpowered_repeater", { "minecraft:cardinal_direction": "south" });
        if (way === ways[3]) t.set(x, 0, z + 1, "minecraft:redstone_wire");
        give(place, false);
    }
    await t.wait(10);
    const land = unloadLand(t, 3), sums = {}, missed = {}, stuck = {}, raws = {};
    let traced = 0;
    try {
        for (const start = system.currentTick; system.currentTick < start + 3000;) {
            for (const [i, place] of places.entries()) {
                const age = (system.currentTick - start + i * 5) % ROUND, { kind, way, x, z } = place, turns = /resistor|bulb/.test(kind), length = lengths[place.rounds % lengths.length];
                if (age === 2 && isOurs(kind)) place.raw = String(t.block(x, 0, z).getRedstonePower());
                if (age === 3) Object.assign(place, { before: isOpen(t, x, z), given: false, heard: false, isUsed: true, on: true });
                if (!place.isUsed) continue;
                if (age === 3 || age === 3 + length) {
                    place.on = age === 3;
                    give(place, place.on);
                }
                place.given ||= isGiven(place);
                place.heard ||= isOpen(t, x, z) !== place.before;
                if (age !== ROUND - 1) continue;
                const name = `${kind.replace(Q, "").replace(M, "m:")} beside ${way}`;
                if (place.given) {
                    (sums[name] ??= lengths.map(() => 0))[place.rounds % lengths.length]++;
                    if (!place.heard && isOurs(kind) && way !== "dust" && lengths[place.rounds % lengths.length] < 8 && traced++ < 40) {
                        const a = t.at(x, 0, z);
                        t.log("TRACE missed", name, lengths[place.rounds % lengths.length], "on at", system.currentTick - age + 3, `${a.x} ${a.y} ${a.z}`);
                        t.dimension.runCommand(`scriptevent quality_of_life:trace minecraft:overworld ${a.x} ${a.y} ${a.z}`);
                    }
                    if (!place.heard) (missed[name] ??= lengths.map(() => 0))[place.rounds % lengths.length]++;
                    if (isOurs(kind) && place.raw) { const r = raws[`${place.raw} ${lengths[place.rounds % lengths.length]} ${way}`] ??= [0, 0]; r[place.heard ? 0 : 1]++; }
                    if (!turns && isOpen(t, x, z)) stuck[name] = (stuck[name] ?? 0) + 1;
                }
                place.rounds++;
            }
            await t.wait(1);
        }
    } finally {
        await land.end();
    }
    t.log("signals of", lengths, "ticks, while land was unloaded", land.state.times, "times:", sums);
    t.log("missed:", missed, "still open:", stuck);
    t.log("PROBE power before the signal: heard, missed", raws);
    t.equal(Object.entries(missed).filter(([name, [, , , ...long]]) => !name.startsWith("m:") && long.some((n) => n > 0)).map(([name]) => name).join("; "), "", "long signals missed");
    t.equal(Object.keys(stuck).filter((name) => !name.startsWith("m:")).join("; "), "", "what stays open");
}, { ticks: 6000, alone: true });

test("a clock that isn't meant for doors, trapdoors and gates leaves them alone", async (t) => {
    // An observer looks at each of them and tells whenever something writes to it. Every clock has its own pace
    const PACES = [3, 5, 10, 15], TIME = 1200, past = {
        "dust that runs past": (x, z) => { for (const dx of [-1, 0, 1]) t.set(x + dx, 0, z + 1, "minecraft:redstone_wire"); return [x + 2, z + 1]; },
        "a lamp": (x, z) => { t.set(x, 0, z + 1, "minecraft:redstone_lamp"); return [x, z + 2]; },
        "a repeater that looks past": (x, z) => { t.set(x, 0, z + 1, "minecraft:unpowered_repeater", { "minecraft:cardinal_direction": "east" }); return [x + 1, z + 1]; },
        "dust that climbs": (x, z) => { t.set(x, 0, z + 1, "minecraft:redstone_wire"); t.set(x - 1, 0, z + 1, "minecraft:stone"); t.set(x - 1, 1, z + 1, "minecraft:redstone_wire"); return [x - 2, z + 1, 1]; },
        "a stone": (x, z) => { t.set(x, 0, z + 1, "minecraft:stone"); return [x, z + 2]; },
    };
    const places = Object.keys(past).flatMap((what) => PACES.flatMap((pace) => WOODS.map((kind) => ({ what, pace, kind })))).map((place, i) => ({ ...place, x: (i % 12) * 6 - 34, z: Math.floor(i / 12) * 6 - 28, pulses: 0, was: false, changes: 0, opened: 0 }));
    for (const place of places) {
        const { x, z, kind, what } = place;
        stand(t, x, z, kind);
        place.source = past[what](x, z);
        t.set(x, 0, z - 1, "minecraft:observer", { "minecraft:facing_direction": "south" });
    }
    await t.wait(30);
    for (let tick = 0; tick < TIME; tick++) {
        for (const place of places) {
            const { x, z, pace, source } = place;
            if (tick % pace === 0) t.set(source[0], source[2] ?? 0, source[1], tick / pace % 2 === 0 ? "minecraft:redstone_block" : "minecraft:air");
            const now = t.block(x, 0, z - 1).permutation.getState("powered_bit");
            if (now && !place.was) place.pulses++;
            place.was = now;
            if (isOpen(t, x, z)) place.opened++;
        }
        await t.wait(1);
    }
    const sums = {};
    for (const { what, pace, kind, pulses, opened } of places) ((sums[what] ??= {})[kind.replace(/.*:/, "")] ??= []).push(`${pulses}${opened ? ` open ${opened}` : ""} at ${TIME / pace / 2}`);
    for (const [what, all] of Object.entries(sums)) t.log(what, "how often observers saw something at so many pulses:", all);
    // Nobody can be sure about dust that climbs, so they try a few times whether it is meant for them
    t.equal(places.filter(({ what, kind, pulses, opened }) => isOurs(kind) && (pulses > (what === "dust that climbs" ? 5 : 0) || opened)).length, 0, "what didn't stay as it was");
}, { ticks: 2000, alone: true });

test("what many doors and trapdoors cost", async (t) => {
    const lever = { lever_direction: "up_north_south", open_bit: true };
    const beside = (x, z) => t.set(x, 0, z + 1, "minecraft:lever", lever), through = (x, z) => { t.set(x, 0, z + 1, "minecraft:stone"); t.set(x, 0, z + 2, "minecraft:lever", { ...lever, lever_direction: "south" }); };
    const scenes = {
        "nothing": [], "closed trapdoors of the game": [`${POPLAR}trapdoor`], "closed trapdoors": [`${COFFEE}trapdoor`], "closed doors": [`${COFFEE}door`],
        "trapdoors of the game beside a lever": [`${POPLAR}trapdoor`, beside], "trapdoors beside a lever": [`${COFFEE}trapdoor`, beside],
        "doors of the game behind a stone with a lever": [`${POPLAR}door`, through], "doors behind a stone with a lever": [`${COFFEE}door`, through], "resistors beside a lever": [`${Q}resistor`, beside],
    };
    // The server never rests meanwhile, so that each tick takes as long as everything in it
    const BUSY = 50, TICKS = 100, cost = {};
    for (const [name, [kind, signal]] of Object.entries(scenes)) {
        let n = 0;
        if (kind) for (let x = -38; x <= 36; x += 3) for (let z = -38; z <= 34; z += 4) {
            stand(t, x, z, kind);
            signal?.(x, z);
            n++;
        }
        await t.wait(60);
        const start = Date.now();
        for (let i = 0; i < TICKS; i++) {
            for (const until = Date.now() + BUSY; Date.now() < until;);
            await t.wait(1);
        }
        cost[name] = { n, ms: Math.round(((Date.now() - start) / TICKS - BUSY) * 100) / 100 };
        t.fill(-39, 0, -39, 39, 1, 39, "minecraft:air");
        await t.wait(20);
    }
    t.log("milliseconds of each tick:", cost);
}, { ticks: 4000, alone: true });

test("probe of power", async (t) => {
    const kinds = [...WOODS, `${Q}resistor`, `${M}copper_bulb`];
    for (const [i, kind] of kinds.entries()) {
        const x = i * 4 - 16, seen = [], look = () => seen.push(`${t.block(x, 0, 0).getRedstonePower()}`);
        stand(t, x, 0, kind);
        look();
        for (let n = 0; n < 8; n++) { await t.wait(1); look(); }
        seen.push("on");
        t.set(x, 0, 1, "minecraft:redstone_block");
        look();
        for (let n = 0; n < 8; n++) { await t.wait(1); look(); }
        seen.push("off");
        t.set(x, 0, 1, "minecraft:air");
        look();
        for (let n = 0; n < 12; n++) { await t.wait(1); look(); }
        t.log(kind, seen.join(" "));
    }
});
