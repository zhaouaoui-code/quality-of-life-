// Only for now: how long fights take with and without apples.
import { EquipmentSlot, ItemStack, system, world } from "@minecraft/server";
import { APPLE, ENCHANTED } from "./appletools.js";
import { test } from "./harness.js";

const Q = "quality_of_life:", LORD = `${Q}shroomlord`, WAYS = [["nothing"], ["the normal one", APPLE], ["the enchanted one", ENCHANTED]];
const healthOf = (e) => e.getComponent("minecraft:health"), round = (n) => Math.round(n * 100) / 100;
function arm(t, player) {
    player.setItem(new ItemStack(`${Q}katana`), 0, true);
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Offhand, new ItemStack(`${Q}katana`));
}
async function eat(t, player, item) {
    if (!item) return;
    player.setItem(new ItemStack(item), 0, true);
    await t.wait(2);
    player.useItemInSlot(0);
    await t.wait(40);
}
/** From somebody's eyes to the nearest point of a mob. */
function away(player, mob) {
    const { center, extent } = mob.getAABB(), eyes = player.getHeadLocation();
    return Math.hypot(...["x", "y", "z"].map((axis) => Math.max(Math.abs(center[axis] - eyes[axis]) - extent[axis], 0)));
}

for (const [name, item] of WAYS) for (let round_ = 1; round_ <= 4; round_++) test(`a fight after ${name} ${round_}`, async (t) => {
    const player = t.player(0, 0, -8);
    await t.wait(10);
    for (const [slot, what] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, `minecraft:iron_${what}`);
    const lord = t.spawn(LORD, 0, 0, 2);
    await t.wait(60);
    await eat(t, player, item);
    arm(t, player);
    await t.wait(12);
    let suffered = 0, first, clicks = 0, last = -100, least = 20;
    const hook = world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage }) => { if (hurtEntity.id === player.id) suffered += damage; });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(hook));
    const begin = system.currentTick;
    while (lord.isValid && lord.getProperty(`${Q}act`) !== 9 && system.currentTick - begin < 2400) {
        const far = away(player, lord);
        player.lookAtEntity(lord);
        if (far > 2) player.moveToLocation(lord.location, { speed: 1, faceTarget: false });
        else player.stopMoving();
        if (far < 2.9 && system.currentTick - last >= 10) {
            last = system.currentTick;
            first ??= last;
            clicks++;
            player.attackEntity(lord);
        }
        least = Math.min(least, healthOf(player).currentValue);
        // He can't die here, but it is counted
        healthOf(player).resetToMaxValue();
        await t.wait(1);
    }
    t.log("dead after", (system.currentTick - first) / 20, "seconds and", clicks, "clicks. The player lost", round(suffered), "health", "the lord has", lord.isValid ? healthOf(lord).currentValue : "gone", player.getEffects().map(({ typeId, amplifier }) => `${typeId} ${amplifier}`));
}, { ticks: 3000 });

test("what big ones lose", async (t) => {
    const player = t.player(0, 0, 0), results = {};
    await t.wait(10);
    player.addEffect("resistance", 20000, { amplifier: 4 });
    for (const [type, x, z] of [["minecraft:wither", 0, 2.2], [LORD, 0, 2.2]]) {
        const mob = t.dimension.spawnEntity(type, t.at(0.5 + x, 0, 0.5 + z));
        await t.wait(type === LORD ? 4 : 230);
        if (type === LORD) for (const [hook, number] of [["act", 0], ["next_spores", 100000], ["next_smash", 100000]]) mob.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
        const hold = system.runInterval(() => {
            if (!mob.isValid) return;
            mob.teleport(t.at(0.5 + x, 0, 0.5 + z));
            player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        }, 1);
        for (const [name, item] of WAYS) {
            await eat(t, player, item);
            arm(t, player);
            player.runCommand("scriptevent quality_of_life:katana_next 0");
            await t.wait(13);
            const lost = [];
            for (let i = 0; i < 12; i++) {
                healthOf(mob).resetToMaxValue();
                await t.wait(1);
                player.attackEntity(mob);
                await t.wait(9);
                lost.push(round(healthOf(mob).effectiveMax - healthOf(mob).currentValue));
            }
            results[`${type} ${name}`] = { each: lost, minute: round(lost.reduce((a, b) => a + b, 0) * 10), most: healthOf(mob).effectiveMax };
        }
        system.clearRun(hold);
        mob.remove();
        for (const { typeId } of player.getEffects()) if (!/resistance/.test(typeId)) player.removeEffect(typeId);
    }
    t.log(results);
}, { ticks: 3000 });
