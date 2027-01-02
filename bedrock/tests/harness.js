// A small framework for tests on a real server. Every test gets a flat piece of land of its own, and may use simulated players.
import { BlockPermutation, BlockVolume, EquipmentSlot, GameMode, ItemStack, system, world } from "@minecraft/server";
import { spawnSimulatedPlayer } from "@minecraft/server-gametest";

/** Worlds without experiments have no simulated players, see write_tests in tools/build.py. */
export const canSimulate = typeof spawnSimulatedPlayer === "function";

const tests = [];
const AT_ONCE = 6;
const FLOOR = -60;
const APART = 160;

/**
 * Adds a test.
 * @param {string} name
 * @param {(t: Test) => Promise<void>} body
 * @param {{ticks?: number, dimension?: string, alone?: boolean, after?: (t: Test, data: any) => Promise<void>}} [options] ticks: how long it may take, 600 at most if nothing else is said.
 * alone: runs without any other test beside it, for tests that change the weather, the time, the difficulty or a game rule.
 */
export function test(name, body, options = {}) {
    tests.push({ name, body, ticks: 600, dimension: "overworld", ...options });
}

/**
 * Adds a test that goes on after the world was closed and opened again, in the middle of everything.
 * @param {string} name
 * @param {(t: Test) => Promise<any>} before gets everything ready, waits for t.together(), and starts what will be interrupted CLOSING ticks later.
 * What it returns is given to the second part.
 * @param {(t: Test, data: any) => Promise<void>} after runs on the same land, as soon as the world is there again.
 * @param {{ticks?: number, dimension?: string, times?: number}} [options] times: how often the world is closed, if the second part runs more than once. It gets what it returned the last time then, and t.round says which time it is.
 */
export function restartTest(name, before, after, options = {}) {
    test(name, before, { after, ...options });
}
/** The world is closed this many ticks after all tests are ready. */
export const CLOSING = 60;
const PROGRESS = "before the restart";
let ready = 0;

// One of twenty is a young one in the game, which is hit at other places. Tests that want one say so.
const ADULT = {
    zombie: { spawnEvent: "minecraft:as_adult" }, husk: { spawnEvent: "minecraft:as_adult" },
    zombie_pigman: { spawnEvent: "spawn_adult" }, piglin: { spawnEvent: "spawn_adult" }, hoglin: { spawnEvent: "spawn_adult" }, zoglin: { spawnEvent: "minecraft:as_adult" },
};

const ARMORED = new Set(["zombie", "husk", "drowned", "skeleton", "stray", "bogged", "piglin", "zombie_pigman"].map((type) => `minecraft:${type}`));

export class Test {
    constructor(entry, index) {
        this.entry = entry;
        this.index = index;
        this.dimension = world.getDimension(entry.dimension);
        const floor = { overworld: FLOOR, nether: 100, the_end: 120 }[entry.dimension];
        this.origin = { x: 1000 + index * APART, y: floor, z: 1000 };
        this.players = [];
        this.cleanup = [];
        /** How often the world was closed before. */
        this.round = 0;
    }

    /** The place in the world. (0, 0, 0) is the block of air right above the ground in the middle of the land. Up to 40 blocks each way are loaded. */
    at(x, y, z) {
        return { x: this.origin.x + x, y: this.origin.y + y, z: this.origin.z + z };
    }

    /** The opposite of at(). */
    relative(location) {
        return { x: location.x - this.origin.x, y: location.y - this.origin.y, z: location.z - this.origin.z };
    }

    block(x, y, z) {
        return this.dimension.getBlock(this.at(x, y, z));
    }

    set(x, y, z, type, states) {
        this.block(x, y, z).setPermutation(BlockPermutation.resolve(type, states));
    }

    /** Fills from one corner to the other, both included. */
    fill(x1, y1, z1, x2, y2, z2, type, states) {
        this.dimension.fillBlocks(new BlockVolume(this.at(x1, y1, z1), this.at(x2, y2, z2)), BlockPermutation.resolve(type, states));
    }

    /** How many blocks of a type are in there. */
    count(x1, y1, z1, x2, y2, z2, type) {
        return [...this.dimension.getBlocks(new BlockVolume(this.at(x1, y1, z1), this.at(x2, y2, z2)), { includeTypes: [type] }).getBlockLocationIterator()].length;
    }

    /** Spawns something in the middle of a block. */
    spawn(type, x, y, z, options) {
        const entity = this.dimension.spawnEntity(type, this.at(x + 0.5, y, z + 0.5), options ?? ADULT[type.replace("minecraft:", "")]);
        // Now and then one comes in armor, and loses less.
        if (!options && ARMORED.has(type)) for (const slot of ["head", "chest", "legs", "feet"]) entity.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`);
        if (!options && entity.hasComponent("minecraft:is_baby")) {
            try { entity.triggerEvent("minecraft:ageable_grow_up"); } catch { /* it has to grow by itself */ }
        }
        return entity;
    }

    /** A simulated player in the middle of a block. Its name has to be new. */
    player(x = 0, y = 0, z = 0, { mode = GameMode.Survival, name = `p${this.index}_${this.players.length}` } = {}) {
        const player = spawnSimulatedPlayer({ dimension: this.dimension, ...this.at(x + 0.5, y, z + 0.5) }, name, mode);
        this.players.push(player);
        return player;
    }

    /** Puts an item into the hand of a player. */
    hold(player, item, amount = 1) {
        const stack = typeof item === "string" ? new ItemStack(item, amount) : item;
        player.getComponent("minecraft:inventory").container.setItem(player.selectedSlotIndex, stack);
        return stack;
    }

    held(player) {
        return player.getComponent("minecraft:inventory").container.getItem(player.selectedSlotIndex);
    }

    /** Puts an item onto a player or a mob, such as wear(player, "Chest", "minecraft:iron_chestplate"). */
    wear(entity, slot, item) {
        entity.getComponent("minecraft:equippable").setEquipment(EquipmentSlot[slot], typeof item === "string" ? new ItemStack(item) : item);
    }

    /** All entities of a type on this land. */
    entities(type, distance = 60) {
        return this.dimension.getEntities({ type, location: this.at(0, 0, 0), maxDistance: distance });
    }

    /** How many items of a type lie around here, all stacks added up. */
    dropped(type, distance = 60) {
        return this.entities("minecraft:item", distance).map((e) => e.getComponent("minecraft:item").itemStack).filter((s) => s.typeId === type).reduce((n, s) => n + s.amount, 0);
    }

    /** How many items of a type a player has in the inventory. */
    carried(player, type) {
        const container = player.getComponent("minecraft:inventory").container;
        let n = 0;
        for (let i = 0; i < container.size; i++) {
            const stack = container.getItem(i);
            if (stack?.typeId === type) n += stack.amount;
        }
        return n;
    }

    health(entity) {
        return entity.getComponent("minecraft:health").currentValue;
    }

    wait(ticks) {
        return system.waitTicks(Math.max(1, ticks));
    }

    /** Waits until something is true. */
    async until(condition, ticks, message) {
        for (let i = 0; i < ticks; i++) {
            if (condition()) return i;
            await system.waitTicks(1);
        }
        throw new Error(`not within ${ticks} ticks: ${typeof message === "function" ? message() : message}`);
    }

    ok(condition, message) {
        if (!condition) throw new Error(message);
    }

    equal(value, expected, message) {
        if (value !== expected) throw new Error(`${message}: ${value} instead of ${expected}`);
    }

    near(value, expected, tolerance, message) {
        if (!(Math.abs(value - expected) <= tolerance)) throw new Error(`${message}: ${value} instead of ${expected} (+-${tolerance})`);
    }

    /** Waits until all tests that go on after a restart are ready for it. */
    async together() {
        this.entry.isReady = true;
        ready++;
        this.isWaiting = true;
        while (ready < tests.filter((entry) => entry.after).length) await system.waitTicks(1);
        this.isWaiting = false;
    }

    /** Until this test is over the add-on may work so many milliseconds in a tick on things that take long. Only for tests that don't ask how long something takes. */
    hurry(millis = 40) {
        system.sendScriptEvent("quality_of_life:slowly_budget", `${millis}`);
        this.cleanup.push(() => system.sendScriptEvent("quality_of_life:slowly_budget", ""));
    }

    /** Something to read in the log. */
    log(...parts) {
        console.info(`[TEST] note ${this.entry.name}: ${parts.map((p) => (typeof p === "string" ? p : JSON.stringify(p))).join(" ")}`);
    }

    async prepare() {
        const { x, y, z } = this.origin;
        this.area = `test${this.index}`;
        const places = [-40, -24, -8, 8, 24, 40];
        const loaded = () => places.reduce((n, dx) => n + places.filter((dz) => this.dimension.isChunkLoaded({ x: x + dx, y, z: z + dz })).length, 0);
        const all = places.length ** 2;
        const load = () => this.dimension.runCommand(`tickingarea add circle ${x} ${y} ${z} 4 ${this.area} true`);
        load();
        for (let i = 1, before = 0, next = 80, patience = 80; i <= 1000 && loaded() < all; i++) {
            await system.waitTicks(1);
            // Land next to a player who left at this moment is unloaded with the land around that player, and has to be asked for again.
            // But a world with real land has to be made first, which takes longer.
            if (i < next) continue;
            const now = loaded();
            if (now <= before) {
                this.dimension.runCommand(`tickingarea remove ${this.area}`);
                await system.waitTicks(5);
                load();
                patience *= 2;
                this.log("asked for the land again after", i);
            }
            before = now;
            next = i + patience;
        }
        if (loaded() < all) this.log("not all of the land is loaded");
        if (this.entry.dimension !== "overworld") {
            for (const y of [0, 10]) this.fill(-20, y, -20, 20, y + 9, 20, "minecraft:air");
            this.fill(-20, -1, -20, 20, -1, 20, "minecraft:stone");
        }
    }

    async finish() {
        for (const action of this.cleanup) try { action(); } catch { /* it is gone already */ }
        for (const player of this.players) try { player.disconnect(); } catch { /* it is gone already */ }
        for (const entity of this.dimension.getEntities({ location: this.at(0, 0, 0), maxDistance: 75, excludeTypes: ["minecraft:player"] })) try { entity.remove(); } catch { /* it is gone already */ }
        this.dimension.runCommand(`tickingarea remove ${this.area}`);
    }
}

/** @param {any} [saved] what the first part returned, if this is the second part */
async function runOne(entry, index, saved) {
    const t = new Test(entry, index);
    t.round = saved?.round ?? 0;
    const start = system.currentTick;
    let over = false;
    let result;
    try {
        if (!saved) await t.prepare();
        else t.area = `test${index}`;
        await Promise.race([(async () => { result = await (saved ? entry.after(t, saved.data) : entry.body(t)); })(), (async () => {
            // How long the others take until they are ready doesn't count. Each of them has its own limit
            for (let i = 0; i < entry.ticks && !over; i += t.isWaiting ? 0 : 5) await system.waitTicks(5);
            if (!over) throw new Error(`took longer than ${entry.ticks} ticks`);
        })()]);
        over = true;
        // The land stays as it is until the world is open again
        if (entry.after && t.round < (entry.times ?? 1)) return { index, data: result ?? null, round: t.round + 1 };
        console.info(`[TEST] ok ${entry.name} (${system.currentTick - start} ticks)`);
    } catch (error) {
        console.info(`[TEST] FAIL ${entry.name}: ${error?.message ?? error} ${String(error?.stack ?? "").split("\n").slice(0, 3).join(" | ")}`);
    }
    over = true;
    // How long the add-on worked on things that take long, and their longest steps
    system.sendScriptEvent("quality_of_life:slowly_ask", "");
    // The others don't have to wait for this one
    if (entry.after && !saved && !entry.isReady) ready++;
    try { await t.finish(); } catch (error) { console.info(`[TEST] note ${entry.name}: cleaning up: ${error}`); }
}

export function run() {
    world.afterEvents.worldLoad.subscribe(async () => {
        const overworld = world.getDimension("overworld");
        for (const rule of ["domobspawning false", "dodaylightcycle false", "doweathercycle false", "sendcommandfeedback false", "commandblockoutput false"]) overworld.runCommand(`gamerule ${rule}`);
        overworld.runCommand("time set 6000");
        await system.waitTicks(20);
        console.info(`[TEST] note ${tests.length} tests`);
        /** Lets the world be closed if some tests go on after that. @param {any[]} entries @param {any[]} done what they returned */
        const close = (entries, done) => {
            const left = entries.map((entry, i) => [entry.name, done[i]]).filter(([, half]) => half);
            world.setDynamicProperty(PROGRESS, left.length ? JSON.stringify(Object.fromEntries(left)) : undefined);
            console.info(left.length ? "CLOSE THE WORLD" : "TESTS DONE");
        };
        const progress = world.getDynamicProperty(PROGRESS);
        if (typeof progress === "string") {
            world.setDynamicProperty(PROGRESS, undefined);
            const saved = JSON.parse(progress), entries = tests.filter((entry) => saved[entry.name]);
            close(entries, await Promise.all(entries.map((entry) => runOne(entry, saved[entry.name].index, saved[entry.name]))));
            return;
        }
        let index = 0;
        const together = tests.filter((entry) => !entry.alone && !entry.after);
        await Promise.all(Array.from({ length: AT_ONCE }, async () => {
            while (together.length) await runOne(together.shift(), index++);
        }));
        for (const entry of tests.filter((entry) => entry.alone)) await runOne(entry, index++);
        const halves = tests.filter((entry) => entry.after);
        if (halves.length) {
            close(halves, await Promise.all(halves.map((entry) => runOne(entry, index++))));
        } else console.info("TESTS DONE");
    });
}
