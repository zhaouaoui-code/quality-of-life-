// Players who leave, and everything else that is gone in the same moment.
import { EntityDamageCause, EntityTypes, ItemStack, ItemTypes } from "@minecraft/server";
import { test } from "./harness.js";

const Q = "quality_of_life:";

// Whatever the add-on does wrong is written into the log, and then the run fails
test("who leaves in the middle of something, and everything that is gone at once", async (t) => {
    const items = ItemTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q)), mobs = EntityTypes.getAll().map(({ id }) => id).filter((id) => id.startsWith(Q));
    const WAYS_TO_GO = [
        // in the same tick in which they get it
        () => undefined,
        (player) => player.useItemInSlot(0),
        async (player) => { await t.wait(2); player.useItemInSlot(0); },
        async (player) => { await t.wait(2); player.useItemInSlot(0); await t.wait(1); player.stopUsingItem(); },
        async (player, cow) => { await t.wait(1); player.attackEntity(cow); },
        async (player, cow) => { await t.wait(2); player.attackEntity(cow); cow.applyDamage(1, { cause: EntityDamageCause.entityAttack, damagingEntity: player }); player.applyDamage(3, { cause: EntityDamageCause.entityAttack, damagingEntity: cow }); },
        async (player, cow, x, z) => { await t.wait(2); player.useItemInSlotOnBlock(0, t.at(x, -1, z)); },
        async (player, cow, x, z) => { player.isSneaking = true; await t.wait(2); player.jump(); player.useItemInSlotOnBlock(0, t.at(x, -1, z)); await t.wait(1); },
        async (player) => { await t.wait(1); player.selectedSlotIndex = 1; player.dropSelectedItem(); },
        async (player) => { await t.wait(2); player.kill(); },
    ];
    let count = 0, done = 0;
    const wrong = [];
    for (let at = 0; at < items.length * 2; at += 12) {
        await Promise.all(Array.from({ length: 12 }, async (_, i) => {
            const number = at + i, item = items[number % items.length], x = (i % 4) * 8 - 12, z = Math.floor(i / 4) * 8 - 8, go = WAYS_TO_GO[(number + Math.floor(number / items.length) * 3) % WAYS_TO_GO.length];
            const cow = t.spawn("minecraft:cow", x, 0, z + 1), player = t.player(x, 0, z, { name: `gone${count++}` });
            for (let slot = 0; slot < 9; slot++) player.getComponent("minecraft:inventory").container.setItem(slot, new ItemStack(slot % 2 ? items[(number + slot) % items.length] : item));
            try {
                t.wear(player, "Offhand", item);
            } catch {
                // Not everything goes there
            }
            try {
                await go(player, cow, x, z);
                done++;
            } catch (error) {
                wrong.push(`${item} ${error}`);
            }
            player.disconnect();
            cow.remove();
        }));
        await t.wait(1);
        for (const entity of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 60, excludeTypes: ["minecraft:player"] })) entity.remove();
    }
    t.log(count, "players left,", done, "of them in the middle of something", wrong.slice(0, 5));
    for (const hurt of [false, true]) for (const [i, type] of mobs.entries()) {
        const mob = t.spawn(type, (i % 8) * 4 - 14, 0, Math.floor(i / 8) * 4 - 16);
        if (hurt) {
            await t.wait(1);
            if (!mob.isValid) continue;
            mob.applyDamage(1);
            mob.applyDamage(1000);
        }
        if (mob.isValid) mob.remove();
    }
    await t.wait(20);
    t.log(mobs.length, "kinds of entities were gone at once");
}, { ticks: 2400 });

test("who leaves with the last bite", async (t) => {
    // All of it takes 32 ticks
    const MOMENTS = [30, 31, 32, 33, 34], eaten = {};
    for (const [round, name] of ["light_roast_coffee", "dark_roast_coffee", "goldfish", "purest_iron_apple", "enchanted_purest_iron_apple", "popcorn_bag", "buttered_popcorn_bag", "minecraft:milk_bucket"].entries()) {
        const id = name.includes(":") ? name : Q + name, players = MOMENTS.map((_, i) => t.player(i * 4 - 8, 0, 0, { name: `eats${round}_${i}` }));
        await t.wait(3);
        for (const player of players) {
            player.getComponent("minecraft:player.hunger").setCurrentValue(10);
            t.hold(player, id);
        }
        await t.wait(2);
        for (const player of players) player.useItemInSlot(0);
        for (let tick = 1; tick <= MOMENTS.at(-1); tick++) {
            await t.wait(1);
            const i = MOMENTS.indexOf(tick);
            if (i < 0) continue;
            (eaten[name] ??= []).push(t.held(players[i])?.typeId !== id);
            players[i].disconnect();
        }
        await t.wait(3);
    }
    t.log("whether they had eaten it when they left after", MOMENTS, "ticks", eaten);
    for (const [name, had] of Object.entries(eaten)) t.ok(!had[0] && had.at(-1), `${name}: some leave before the last bite and some after it`);
});
