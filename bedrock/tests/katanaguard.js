// What the game tells a script when somebody is hit, and what is left of a hit that a script stops.
import { EntityDamageCause, EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", Q = "quality_of_life:", KATANA = `${Q}katana`;
const r = (n) => Math.round(n * 100) / 100;
/** @type {Map<string, {cancel: boolean, log: any[], start: number}>} */
const watched = new Map();
const since = (w) => system.currentTick - w.start;
const spot = (player, place) => { const a = player.location; return [r(place.x - a.x), r(place.y - a.y), r(place.z - a.z)]; };
world.beforeEvents.entityHurt.subscribe((event) => {
    const w = watched.get(event.hurtEntity.id);
    if (!w) return;
    const { cause, damagingEntity: by, damagingProjectile: shot } = event.damageSource;
    const say = ["hurt", since(w), cause, r(event.damage)];
    if (by) say.push(by.isValid ? by.typeId.replace(M, "") : "gone", by.isValid ? spot(event.hurtEntity, by.location) : "");
    if (shot) { const v = shot.isValid ? shot.getVelocity() : { x: 0, y: 0, z: 0 }; say.push("shot", shot.isValid ? shot.typeId.replace(M, "") : "gone", shot.isValid ? spot(event.hurtEntity, shot.location) : "", [r(v.x), r(v.y), r(v.z)]); }
    if (w.log.length < 12) w.log.push(say);
    if (w.cancel) event.cancel = true;
});
world.beforeEvents.effectAdd.subscribe((event) => {
    const w = watched.get(event.entity.id);
    if (w && w.log.length < 16) w.log.push(["effect", since(w), event.effectType, event.duration]);
});
world.beforeEvents.explosion.subscribe((event) => {
    for (const w of watched.values()) if (w.booms) w.log.push(["boom", since(w), event.source?.typeId ?? "nobody", event.getImpactedBlocks().length]);
});
world.afterEvents.projectileHitEntity.subscribe((event) => {
    const w = watched.get(event.getEntityHit().entity?.id);
    if (w) w.log.push(["hit by", since(w), event.projectile.isValid ? event.projectile.typeId.replace(M, "") : "gone"]);
});

function arm(player) {
    player.getComponent("minecraft:inventory").container.setItem(0, new ItemStack(KATANA));
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack(KATANA));
}
/** A player below a roof who can't die. */
async function brave(t) {
    t.fill(-16, 9, -16, 16, 9, 16, "minecraft:stone");
    const player = t.player(0, 0, 0);
    await t.wait(20);
    arm(player);
    player.addEffect("health_boost", 20000, { amplifier: 20, showParticles: false });
    await t.wait(5);
    return player;
}
/** Lets something happen twice, without and with a script that stops it, and tells all about it. */
async function both(t, player, name, act, { ticks = 120, after = 15, booms = false, mind = () => {} } = {}) {
    for (const cancel of [false, true]) {
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(5);
        player.getComponent("minecraft:health").resetToMaxValue();
        player.extinguishFire();
        for (const { typeId } of player.getEffects()) if (!/health_boost/.test(typeId)) player.removeEffect(typeId);
        const w = { cancel, log: [], start: system.currentTick, booms };
        const before = player.getComponent("minecraft:health").currentValue, at = player.location;
        watched.set(player.id, w);
        let made = act(), first = -1, fastest = 0, far = 0;
        if (made && !Array.isArray(made)) made = [made];
        const shots = new Map();
        for (let i = 0; i < ticks; i++) {
            await t.wait(1);
            mind(made);
            if (first < 0 && w.log.length) first = i;
            if (first >= 0) {
                const v = player.getVelocity();
                fastest = Math.max(fastest, Math.hypot(v.x, v.y, v.z));
                far = Math.max(far, Math.hypot(player.location.x - at.x, player.location.y - at.y, player.location.z - at.z));
                for (const e of t.dimension.getEntities({ location: player.location, maxDistance: 20 })) if (e.hasComponent("minecraft:projectile")) {
                    const v2 = e.getVelocity();
                    if (!shots.has(e.id)) shots.set(e.id, [e.typeId.replace(M, "")]);
                    if (shots.get(e.id).length < 6) shots.get(e.id).push([...spot(player, e.location), "v", r(v2.x), r(v2.y), r(v2.z)].join(" "));
                }
                if (i >= first + after) break;
            }
        }
        watched.delete(player.id);
        t.log(name, cancel ? "STOPPED" : "open", { first, log: w.log, lost: r(before - player.getComponent("minecraft:health").currentValue), fastest: r(fastest), far: r(far),
            fire: player.getComponent("minecraft:onfire")?.onFireTicksRemaining, effects: player.getEffects().filter((e) => !/health_boost/.test(e.typeId)).map((e) => `${e.typeId} ${e.duration}`), shots: [...shots.values()].slice(0, 2) });
        for (const e of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 40, excludeTypes: ["minecraft:player"] })) try { e.remove(); } catch { /* gone */ }
        await t.wait(3);
    }
}

const melee = (names) => async (t) => {
    const player = await brave(t);
    for (const [type, more] of names) await both(t, player, type, () => {
        const mob = t.spawn(type.includes(":") ? type : M + type, 0, type === "phantom" ? 3 : 0, 3);
        more?.(mob, player, t);
        return mob;
    });
};
const provoke = (mob, player) => system.runTimeout(() => mob.isValid && mob.applyDamage(0.5, { cause: EntityDamageCause.entityAttack, damagingEntity: player }), 3);
test("probe: blows a", melee([["husk"], ["zombie", (mob) => mob.setOnFire(60)], ["wither_skeleton"], ["cave_spider"], ["bee", provoke], ["pufferfish"], ["vindicator", (mob) => mob.getComponent("minecraft:equippable")?.setEquipment(EquipmentSlot.Mainhand, new ItemStack("minecraft:iron_axe"))], ["piglin_brute"]]), { ticks: 4000 });
test("probe: blows b", melee([["ravager"], ["iron_golem", provoke], ["slime"], ["magma_cube"], ["phantom"], ["vex"], ["warden", provoke], ["hoglin"], ["enderman", provoke], ["wolf", provoke], ["evocation_illager"], ["guardian"]]), { ticks: 5000 });
test("probe: this add-on's mobs", melee([["quality_of_life:shroomlord"], ["quality_of_life:graze"], ["quality_of_life:wave"], ["quality_of_life:ore_jock"], ["quality_of_life:coal_gremlin", provoke], ["quality_of_life:mushling", provoke]].map((e) => e)), { ticks: 5000 });
test("probe: shooters", melee([["skeleton"], ["stray"], ["bogged"], ["pillager"], ["blaze"], ["witch"], ["shulker"], ["drowned"], ["breeze"], ["wither"], ["snow_golem"], ["llama", provoke]]), { ticks: 6000 });

const SHOTS = [["arrow"], ["small_fireball"], ["fireball"], ["wither_skull"], ["wither_skull_dangerous"], ["shulker_bullet"], ["thrown_trident"], ["snowball"], ["egg"], ["llama_spit"], ["splash_potion"], ["wind_charge_projectile"], ["breeze_wind_charge_projectile"], ["ender_pearl"], [`${Q}shuriken`], [`${Q}wave_ball`], [`${Q}graze_ball`], [`${Q}dynamite`]];
test("probe: shots", async (t) => {
    const player = await brave(t);
    for (const [name] of SHOTS) for (const speed of name === "arrow" ? [1.5, 3] : [1.2]) await both(t, player, `${name} ${speed}`, () => {
        try {
            const shot = t.spawn(name.includes(":") ? name : M + name, 0, 1, 7);
            shot.getComponent("minecraft:projectile")?.shoot({ x: 0, y: 0.05, z: -speed });
            return shot;
        } catch (error) { t.log(name, String(error)); }
    }, { ticks: 30, booms: true });
    await both(t, player, "burning arrow", () => {
        const shot = t.spawn(`${M}arrow`, 0, 1, 7);
        shot.setOnFire(20, false);
        shot.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: -1.5 });
        return shot;
    }, { ticks: 30 });
    // Several at once
    await both(t, player, "three arrows at once", () => [-0.2, 0, 0.2].map((x) => {
        const shot = t.dimension.spawnEntity(`${M}arrow`, t.at(0.5 + x, 1, 7));
        shot.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: -1.5 });
        return shot;
    }), { ticks: 30 });
}, { ticks: 6000 });

test("probe: explosions", async (t) => {
    const player = await brave(t);
    await both(t, player, "creeper", () => t.spawn(`${M}creeper`, 0, 0, 3), { ticks: 200, booms: true });
    await both(t, player, "tnt", () => t.spawn(`${M}tnt`, 0, 0, 3), { ticks: 120, booms: true });
    await both(t, player, "a script without a source", () => void t.dimension.createExplosion(t.at(0.5, 0.5, 3.5), 3, { breaksBlocks: false }), { ticks: 20, booms: true });
    await both(t, player, "a script that breaks blocks", () => void t.dimension.createExplosion(t.at(0.5, 0.5, 3.5), 2, { breaksBlocks: true }), { ticks: 20, booms: true });
    const cow = t.spawn(`${M}cow`, 8, 0, 8);
    await both(t, player, "a script with a source", () => void t.dimension.createExplosion(t.at(0.5, 0.5, 3.5), 3, { breaksBlocks: false, source: cow.isValid ? cow : undefined }), { ticks: 20, booms: true });
    await both(t, player, "end crystal", () => {
        const crystal = t.spawn(`${M}ender_crystal`, 0, 0, 3);
        system.runTimeout(() => crystal.applyDamage(1), 3);
    }, { ticks: 30, booms: true });
    await both(t, player, "tnt block by redstone", () => { t.set(0, 0, 4, "minecraft:tnt"); t.set(0, 0, 5, "minecraft:redstone_block"); }, { ticks: 120, booms: true });
    await both(t, player, "respawn anchor", () => {
        t.set(0, 0, 3, "minecraft:respawn_anchor", { respawn_anchor_charge: 2 });
        player.useItemInSlotOnBlock(0, t.at(0, 0, 3));
        t.log("anchor", player.interactWithBlock(t.at(0, 0, 3)));
    }, { ticks: 30, booms: true });
}, { ticks: 4000 });

test("probe: what a click of somebody who may not attack does", async (t) => {
    const player = await brave(t);
    const stopped = new Set();
    const hook = world.beforeEvents.entityHurt.subscribe((event) => { if (stopped.has(event.damageSource.damagingEntity?.id)) event.cancel = true; });
    const seen = [];
    const hooks = [["entityHitEntity", ({ damagingEntity: a, hitEntity: b }) => a.id === player.id && seen.push(`hit ${b.typeId}`)], ["entityHurt", ({ hurtEntity: b, damage }) => seen.push(`hurt ${b.typeId} ${damage}`)], ["playerSwingStart", ({ player: a, swingSource }) => a.id === player.id && seen.push(`swing ${swingSource}`)]]
        .map(([name, f]) => [name, world.afterEvents[name].subscribe(f)]);
    for (const cancel of [false, true]) {
        if (cancel) stopped.add(player.id);
        for (const type of ["cow", "armor_stand", "boat", "minecart", "ender_crystal", "painting", "item_frame"]) {
            let what;
            try { what = t.spawn(M + type, 0, 0, 2); } catch (error) { t.log(type, String(error)); continue; }
            await t.wait(8);
            if (!what.isValid) { t.log(type, "gone at once"); continue; }
            player.teleport(t.at(0.5, 0, 0.5));
            player.lookAtEntity(what);
            await t.wait(3);
            seen.length = 0;
            const at = what.location, answer = player.attackEntity(what);
            await t.wait(8);
            t.log("CLICK", type, cancel ? "stopped" : "open", { answer, seen, valid: what.isValid, moved: what.isValid ? r(Math.hypot(what.location.x - at.x, what.location.z - at.z)) : undefined, wear: player.getComponent("minecraft:inventory").container.getItem(0)?.getComponent("minecraft:durability")?.damage });
            if (what.isValid) what.remove();
        }
    }
    world.beforeEvents.entityHurt.unsubscribe(hook);
    for (const [name, f] of hooks) world.afterEvents[name].unsubscribe(f);
}, { ticks: 1500 });

test("probe: what the events tell about using something", async (t) => {
    const player = await brave(t), seen = [];
    const say = (name) => (e) => { const who = e.source ?? e.player; if (who?.id === player.id) seen.push(`${name} ${system.currentTick}${e.block ? ` ${e.block.typeId} first ${e.isFirstEvent}` : ""}${e.target ? ` ${e.target.typeId}` : ""}`); };
    const hooks = [["beforeEvents", "itemUse"], ["beforeEvents", "playerInteractWithBlock"], ["beforeEvents", "playerInteractWithEntity"], ["afterEvents", "itemUse"], ["afterEvents", "itemStartUse"], ["afterEvents", "itemStartUseOn"], ["afterEvents", "playerInteractWithBlock"], ["afterEvents", "playerInteractWithEntity"], ["afterEvents", "playerSwingStart"], ["afterEvents", "playerStartBreakingBlock"]]
        .map(([when, name]) => [when, name, world[when][name].subscribe(say(`${when[0]} ${name}`))]);
    const act = async (name, f) => {
        seen.length = 0;
        let answer;
        try { answer = f(); } catch (error) { answer = String(error); }
        await t.wait(4);
        t.log("USE", name, { answer, seen });
        try { player.stopInteracting(); } catch { /* fine */ }
        await t.wait(4);
    };
    await act("in the air", () => player.useItemInSlot(0));
    await act("in the air, useItem", () => player.useItem(new ItemStack(KATANA)));
    t.set(0, 1, 2, "minecraft:stone");
    t.set(1, 0, 2, "minecraft:chest");
    t.set(-1, 0, 2, "minecraft:stone_button");
    t.set(-1, 1, 2, "minecraft:lever");
    await act("at a stone", () => player.useItemInSlotOnBlock(0, t.at(0, 1, 2)));
    await act("at a stone, interact", () => player.interactWithBlock(t.at(0, 1, 2)));
    await act("at a chest", () => player.useItemInSlotOnBlock(0, t.at(1, 0, 2)));
    await act("at a chest, interact", () => player.interactWithBlock(t.at(1, 0, 2)));
    await act("at a lever", () => player.useItemInSlotOnBlock(0, t.at(-1, 1, 2)));
    await act("at a lever, interact", () => player.interactWithBlock(t.at(-1, 1, 2)));
    t.fill(-3, 0, 1, 3, 2, 3, "minecraft:air");
    for (const type of ["villager_v2", "horse", "cow", "husk", "boat"]) {
        const mob = t.spawn(M + type, 0, 0, 2);
        mob.addEffect?.("slowness", 2000, { amplifier: 200 });
        await t.wait(5);
        player.lookAtEntity(mob);
        await t.wait(2);
        await act(`at a ${type}`, () => player.interactWithEntity(mob));
        await act(`at a ${type}, plain interact`, () => player.interact());
        await act(`at a ${type}, as in the air`, () => player.useItemInSlot(0));
        mob.remove();
        await t.wait(3);
    }
    // Whether the game tells about items that still rest
    const container = player.getComponent("minecraft:inventory").container;
    container.setItem(1, new ItemStack(`${Q}thors_hammer`));
    player.startItemCooldown("quality_of_life_thors_hammer", 60);
    await t.wait(2);
    await act("a hammer that rests", () => player.useItemInSlot(1));
    t.log("rests for", player.getItemCooldown("quality_of_life_thors_hammer"));
    t.set(0, 1, 2, "minecraft:stone");
    player.selectedSlotIndex = 1;
    await t.wait(2);
    await act("a hammer that rests at a stone", () => player.useItemInSlotOnBlock(1, t.at(0, 1, 2)));
    for (const [when, name, f] of hooks) world[when][name].unsubscribe(f);
}, { ticks: 1500 });

test("probe: hunger, sprinting and speed", async (t) => {
    const player = await brave(t);
    const needs = () => Object.fromEntries(["hunger", "saturation", "exhaustion"].map((n) => [n, player.getComponent(`minecraft:player.${n}`)?.currentValue]));
    const speed = () => player.getComponent("minecraft:movement").currentValue;
    t.log("NEEDS", needs());
    player.getComponent("minecraft:player.hunger").setCurrentValue(19);
    await t.wait(10);
    t.log("NEEDS with 19", needs());
    player.getComponent("minecraft:player.saturation").setCurrentValue(0);
    player.getComponent("minecraft:player.hunger").setCurrentValue(0);
    await t.wait(10);
    t.log("NEEDS with 0", needs());
    player.getComponent("minecraft:player.hunger").setCurrentValue(20);
    const measure = async (name) => {
        const from = player.location.z;
        player.moveRelative(0, 1, 1);
        await t.wait(20);
        const middle = player.location.z;
        await t.wait(20);
        t.log("SPEED", name, { perTick: r((player.location.z - middle) / 20 * 1000) / 1000, sprints: player.isSprinting, movement: speed() });
    };
    player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
    await measure("walking");
    player.stopMoving();
    await t.wait(10);
    player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
    player.isSprinting = true;
    await measure("sprinting");
    player.stopMoving();
    await t.wait(10);
    player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
    player.isSprinting = true;
    await t.wait(2);
    player.getComponent("minecraft:movement").setCurrentValue(speed() / 1.3);
    await measure("sprinting with a brake");
    player.isSprinting = false;
    await t.wait(3);
    t.log("after it, not sprinting", speed(), player.isSprinting);
    player.isSprinting = true;
    await t.wait(3);
    t.log("sprinting again", speed(), player.isSprinting);
    player.stopMoving();
    player.isSprinting = false;
    await t.wait(10);
    t.log("at the end", speed(), player.isSprinting);
}, { ticks: 1500 });
