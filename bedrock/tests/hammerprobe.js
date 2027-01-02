import { BlockVolume, Direction, EntityDamageCause, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";
const WHOLE = `${Q}thors_hammer`, CHARGED = `${WHOLE}_charged`, BROKEN = `${WHOLE}_broken`, COIL = `${Q}tesla_coil`, WIRE = `${Q}copper_wire`;
const COOLDOWN = "quality_of_life_thors_hammer";

/** Gives a hammer with everything that only the add-on itself knows. */
async function give(t, player, hammer = {}, slot = 0) {
    system.sendScriptEvent(`${Q}hammer_give`, JSON.stringify({ player: player.name, slot, charge: 0, damage: 0, ...hammer }));
    if (slot < 9) player.selectedSlotIndex = slot;
    await t.wait(3);
}
const container = (player) => player.getComponent("minecraft:inventory").container;
const inSlot = (player, slot = 0) => container(player).getItem(slot);
const equip = (mob) => { for (const [slot, name] of [["head", "helmet"], ["chest", "chestplate"], ["legs", "leggings"], ["feet", "boots"]]) mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 diamond_${name}`); };
const undress = (mob) => { for (const slot of ["head", "chest", "legs", "feet"]) mob.runCommand(`replaceitem entity @s slot.armor.${slot} 0 air`); };
const wornOf = (stack) => {
    const durability = stack?.getComponent("minecraft:durability");
    return durability?.damage;
};
/** What an item says about its charge. */
const chargeOf = (stack) => {
    const line = (stack?.getRawLore() ?? []).flatMap(({ rawtext }) => rawtext ?? []).flatMap((part) => [part, ...(part.rawtext ?? [])]).find(({ translate }) => translate?.endsWith("ground_slams"));
    return Number(line ? (Array.isArray(line.with) ? line.with[0] : line.with.rawtext[0].text) : 0);
};
const describe = (stack) => (stack ? `${stack.typeId.replace(Q, "")} charge ${chargeOf(stack)} damage ${wornOf(stack)}${stack.nameTag ? ` named ${stack.nameTag}` : ""}` : "nothing");
const flying = (t) => t.entities(WHOLE);
const state = (block, name) => block.permutation.getState(name.includes(":") ? name : Q + name);

/** Looks at a place. */
async function look(t, player, place) {
    player.lookAtLocation(place);
    await t.wait(4);
}
const middle = (entity) => entity.getAABB().center;
/** Holds the button for some ticks. */
async function press(t, player, ticks = 1, slot = 0) {
    player.useItemInSlot(slot);
    await t.wait(ticks);
    player.stopUsingItem();
    await t.wait(2);
}
/** Uses what a player holds on a block. */
async function use(t, player, x, y, z, face = Direction.Up, slot = 0) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(3);
    // A simulated player needs a break between two things that it does
    let used = false;
    for (let i = 0; i < 20 && !used; i++) {
        used = player.useItemInSlotOnBlock(slot, t.at(x, y, z), face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(2);
    return used;
}
/** Uses a block with an empty hand. */
async function touch(t, player, x, y, z, face) {
    player.lookAtBlock(t.at(x, y, z));
    await t.wait(6);
    const used = player.interactWithBlock(t.at(x, y, z), face);
    await t.wait(1);
    player.stopInteracting();
    await t.wait(2);
    return used;
}
async function hit(t, player, target) {
    let hits = false;
    for (let i = 0; i < 20 && !hits; i++) {
        player.lookAtEntity(target);
        await t.wait(1);
        hits = player.attackEntity(target);
    }
    await t.wait(1);
    return hits;
}
/** Somebody who stands still. */
async function dummy(t, type, x, y, z, health) {
    const mob = t.spawn(type, x, y, z);
    mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    if (type !== "minecraft:player") mob.addEffect("fire_resistance", 20000, { showParticles: false });
    if (health) {
        mob.addEffect("health_boost", 20000, { amplifier: Math.ceil(health / 4), showParticles: false });
        await t.wait(1);
        mob.getComponent("minecraft:health").setCurrentValue(health);
        // Some zombies come into the world with armor
        if (type === "minecraft:zombie") undress(mob);
    }
    return mob;
}
const leap = (player) => system.sendScriptEvent(`${Q}hammer_leap`, player.name);
const lightning = (t, x, y, z) => t.dimension.spawnEntity("minecraft:lightning_bolt", t.at(x + 0.5, y, z + 0.5));
/** Lifts a player up, and presses sneak in the air. */
async function slam(t, player, high = 2.2) {
    const { x, y, z } = player.location;
    player.isSneaking = false;
    await t.wait(1);
    player.teleport({ x, y: y + high, z });
    await t.wait(3);
    player.isSneaking = true;
}


// A trial: how many hammers are there after a throw at the top of the world, and on the ground?
for (let n = 0; n < 8; n++) {
    const high = n < 5;
    test(`hammers in the air ${high ? "up there" : "below"} ${n}`, async (t) => {
        const top = high ? t.dimension.heightRange.max - t.origin.y : 0;
        if (high) t.fill(-3, top - 1, -3, 3, top - 1, 12, "minecraft:stone");
        const player = t.player(0, top, 0), seen = [], names = new Map();
        await t.wait(10);
        const all = () => t.dimension.getEntities({ type: WHOLE, location: t.at(0, top, 0), maxDistance: 75 });
        const tell = (entity) => { if (!names.has(entity.id)) names.set(entity.id, `h${names.size}`); return `${names.get(entity.id)}${entity.isValid ? "" : "!"}@${Object.values(t.relative(entity.location)).map((v) => v.toFixed(1)).join("/")}`; };
        const loads = world.afterEvents.entityLoad.subscribe(({ entity }) => { if (entity.typeId === WHOLE) seen.push(`load ${entity.id} at ${system.currentTick}`); });
        const spawns = world.afterEvents.entitySpawn.subscribe(({ entity, cause }) => { if (entity.isValid && entity.typeId === WHOLE && Math.abs(t.relative(entity.location).x) < 80) seen.push(`spawn ${entity.id} ${cause} at ${system.currentTick}`); });
        t.cleanup.push(() => { world.afterEvents.entityLoad.unsubscribe(loads); world.afterEvents.entitySpawn.unsubscribe(spawns); });
        const wrong = [];
        await give(t, player, { charge: 6 });
        for (let i = 0; i < 24; i++) {
            player.getComponent("minecraft:player.hunger")?.setCurrentValue(20);
            await look(t, player, i % 2 ? t.at(0.5, top + 20, 20) : t.at(0.5, top + 1, 9));
            const before = all().map(tell);
            seen.length = 0;
            player.useItemInSlot(0);
            const ticks = [];
            for (let k = 0; k < 130; k++) {
                await t.wait(1);
                if (k === 0) player.stopUsingItem();
                const now = all();
                ticks.push(now.length);
                if (now.length !== 1 && !inSlot(player) && wrong.length < 12) wrong.push(`throw ${i} tick ${k}: [${now.map(tell)}] before [${before}] in hand ${describe(inSlot(player))} ${seen.join(", ")}`);
                if (k > 2 && inSlot(player)) break;
            }
            const text = ticks.join("");
            if (/[02-9]/.test(text)) t.log("throw", i, text);
            await t.wait(20);
            if (all().length) wrong.push(`after throw ${i}: [${all().map(tell)}]`);
        }
        t.equal(wrong.join("; "), "", "hammers");
    }, { ticks: 6000 });
}
