// Only for now: what villagers want from the one who healed them, and from somebody else.
import { ItemStack, system, world } from "@minecraft/server";
import { APPLE, GOLDEN } from "./appletools.js";
import { test } from "./harness.js";

test("prices", async (t) => {
    console.info("[RUN] cd tools/client && npm install --ignore-scripts --no-audit --no-fund > /tmp/npm.log 2>&1; tail -3 /tmp/npm.log; node eater.js Healer");
    const find = (name) => world.getAllPlayers().find((one) => one.name === name);
    await t.until(() => find("Healer"), 3000, "joining");
    await t.wait(40);
    console.info("[RUN] cd tools/client && node eater.js Other");
    for (let i = 0; i < 900 && !find("Other"); i++) await t.wait(1);
    t.log("here", world.getAllPlayers().map(({ name }) => name));
    const healer = find("Healer"), other = find("Other") ?? t.player(0, 0, -20), say = (player, text) => player.sendMessage(`DO ${text}`);
    await t.wait(60);
    for (const player of [healer, other]) player.addEffect("resistance", 20000, { amplifier: 4 });
    const held = (player, type, amount = 5) => player.getComponent("minecraft:inventory").container.setItem(0, type && new ItemStack(type, amount));
    const before = (player, mob) => player.teleport({ x: mob.location.x, y: mob.location.y, z: mob.location.z - 2 }, { facingLocation: mob.getHeadLocation() });
    other.teleport(t.at(0, 0, -20));
    const how = ["golden", "iron", "nobody", "golden", "iron", "golden", "iron", "never ill"];
    const places = how.map((_, i) => t.at(6 * i - 29.5, 0, 6.5));
    for (const [i, { x, y, z }] of places.entries()) {
        // A room for each of them
        const at = t.relative({ x: x - 0.5, y, z: z - 0.5 });
        t.fill(at.x - 1, 0, at.z - 1, at.x + 1, 1, at.z + 1, "minecraft:glass");
        t.fill(at.x, 0, at.z, at.x, 1, at.z, "minecraft:air");
        t.fill(at.x, 2, at.z, at.x, 2, at.z, "minecraft:stone_block_slab");
        t.fill(at.x, 0, at.z - 1, at.x, 1, at.z - 1, "minecraft:air");
        if (how[i] === "never ill") {
            const villager = t.dimension.spawnEntity("minecraft:villager_v2", places[i], { spawnEvent: "minecraft:become_cleric" });
            villager.nameTag = `${i} ${how[i]}`;
            villager.addEffect("slowness", 20000, { amplifier: 250 });
            continue;
        }
        const mob = t.dimension.spawnEntity("minecraft:zombie_villager_v2", places[i], { spawnEvent: "minecraft:become_cleric" });
        mob.addEffect("slowness", 20000, { amplifier: 250 }), mob.addEffect("fire_resistance", 20000), mob.addEffect("weakness", 20000);
        mob.nameTag = `${i} ${how[i]}`;
        await t.wait(5);
        before(healer, mob);
        await t.wait(15);
        held(healer, how[i].startsWith("golden") ? GOLDEN : APPLE);
        await t.wait(5);
        if (how[i] === "nobody") mob.triggerEvent("villager_converted");
        // The game only tells the client what is in its hand after a click that was wrong
        else for (let n = 0; n < 5 && !mob.hasComponent("minecraft:is_shaking"); n++) say(healer, `touch ${mob.id}`), await t.wait(12);
        await t.wait(5);
        t.log(i, how[i], "shakes", mob.hasComponent("minecraft:is_shaking"), "left", healer.getComponent("minecraft:inventory").container.getItem(0)?.amount, mob.getComponent("minecraft:type_family").getTypeFamilies());
    }
    held(healer), held(other);
    healer.teleport(t.at(0, 0, -18));
    const done = new Set();
    for (let i = 0; i < 700 && done.size < how.length; i++) {
        await t.wait(10);
        for (const villager of t.entities("minecraft:villager_v2")) {
            const number = places.findIndex((place) => Math.hypot(place.x - villager.location.x, place.z - villager.location.z) < 2);
            if (number < 0 || done.has(number)) continue;
            done.add(number);
            t.log("healed", number, how[number], villager.nameTag, villager.getComponent("minecraft:type_family").getTypeFamilies());
            for (const player of [healer, other, healer]) {
                before(player, villager);
                await t.wait(20);
                t.log("opens", number, how[number], player.name, villager.id);
                for (let n = 0; n < 3; n++) {
                    say(player, `touch ${villager.id}`);
                    await t.wait(12);
                }
                say(player, "close");
                await t.wait(5);
                player.teleport(t.at(0, 0, -19));
                await t.wait(5);
            }
        }
    }
    t.log("healed", done.size);
    for (const player of [healer, other]) say(player, "leave");
    await t.wait(40);
}, { ticks: 16000 });
