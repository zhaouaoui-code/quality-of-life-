import { Direction, EntityDamageCause, InputPermissionCategory, ItemStack, system, world, BlockPermutation, BlockVolume, MolangVariableMap } from "@minecraft/server";
import { test } from "./harness.js";
const Q = "quality_of_life:";
const short = (v) => (v ? [v.x, v.y, v.z].map((n) => Math.round(n * 1000) / 1000) : v);
const tryIt = (f) => { try { return f(); } catch (e) { return `ERROR ${e}`; } };

test("probe blocks", async (t) => {
    t.set(0, 0, 0, Q + "copper_wire", { [Q + "north"]: "side" });
    t.set(1, 0, 0, Q + "copper_wire");
    t.set(0, 0, 4, Q + "battery");
    t.set(4, 0, 4, Q + "tesla_coil");
    await t.wait(3);
    t.log("now", system.currentTick);
    const wire = t.block(0, 0, 0);
    wire.setPermutation(wire.permutation.withState(Q + "lit", true));
    wire.scheduleNamedTick("dark", 8);
    t.log("scheduled", wire.hasScheduledNamedTick("dark"));
    const battery = t.block(0, 0, 4);
    const p = tryIt(() => battery.getComponent("minecraft:dynamic_properties"));
    t.log("component", String(p), tryIt(() => p.set("charge", 5)), tryIt(() => p.get("charge")));
    battery.setPermutation(battery.permutation.withState(Q + "charge", 3));
    await t.wait(1);
    t.log("after state", tryIt(() => t.block(0, 0, 4).getComponent("minecraft:dynamic_properties").get("charge")));
    t.set(0, 0, 4, "minecraft:air");
    t.set(0, 0, 4, Q + "battery");
    await t.wait(1);
    t.log("after new one", tryIt(() => t.block(0, 0, 4).getComponent("minecraft:dynamic_properties").get("charge")) ?? "nothing");
    await t.wait(15);
    t.log("breaking");
    t.dimension.runCommand(`setblock ${t.at(1, 0, 0).x} ${t.at(1, 0, 0).y} ${t.at(1, 0, 0).z} air destroy`);
    await t.wait(2);
    t.log("dropped", t.dropped(Q + "copper_wire"));
    t.set(-2, 0, 0, "minecraft:water");
    await t.wait(30);
    t.log("water", t.block(0, 0, 0).typeId, t.dropped(Q + "copper_wire"));
    t.set(6, 0, 0, "minecraft:lever", { lever_direction: "up_north_south", open_bit: false });
    t.set(7, 0, 0, Q + "copper_wire");
    await t.wait(3);
    t.set(6, 0, 0, "minecraft:lever", { lever_direction: "up_north_south", open_bit: true });
    await t.wait(3);
    t.set(10, 0, 0, Q + "copper_wire");
    t.set(12, 0, 0, "minecraft:piston", { facing_direction: 4 });
    t.set(11, 0, 0, "minecraft:stone");
    t.set(12, 1, 0, "minecraft:redstone_block");
    await t.wait(15);
    t.log("piston", t.block(10, 0, 0).typeId, t.block(11, 0, 0).typeId, t.block(9, 0, 0).typeId, t.block(13, 0, 0).typeId, t.dropped(Q + "copper_wire"));
});

test("probe shapes", async (t) => {
    const spots = [[0.5, 0.5], [0.04, 0.04], [0.04, 0.96], [0.96, 0.04], [0.96, 0.96]];
    const sides = { up: [0, 1, 0], down: [0, -1, 0], north: [0, 0, -1], east: [1, 0, 0] };
    const rows = [["stone"], ["glass"], ["oak_stairs"], ["oak_stairs", { upside_down_bit: true }], ["smooth_stone_slab"], ["smooth_stone_slab", { "minecraft:vertical_half": "top" }], ["hopper"], ["chest"], ["oak_fence"], ["oak_leaves"], ["copper_grate"], ["farmland"], ["white_carpet"], ["snow_layer", { height: 7 }],
        ["trapdoor"], ["trapdoor", { upside_down_bit: true }], ["trapdoor", { open_bit: true }], ["scaffolding"], ["slime"], ["honey_block"], ["soul_sand"], ["enchanting_table"], ["lectern"], ["composter"], ["bed"], ["redstone_wire"], ["lever"], ["lightning_rod"], ["quality_of_life:battery"], ["quality_of_life:tesla_coil"], ["quality_of_life:copper_wire"], ["quality_of_life:resistor"], ["piston"], ["barrier"], ["cactus"], ["ice"], ["mob_spawner"], ["waxed_copper"], ["observer"], ["cauldron"]];
    rows.forEach(([type, states], i) => t.set(-20 + i, 0, 0, type.includes(":") ? type : `minecraft:${type}`, states));
    await t.wait(3);
    const start = Date.now();
    rows.forEach(([type, states], i) => {
        const block = t.block(-20 + i, 0, 0);
        const result = {};
        for (const [name, [x, y, z]] of Object.entries(sides)) {
            result[name] = spots.map(([a, b]) => {
                const p = y ? [a, y > 0 ? 0.999 : 0.001, b] : x ? [x > 0 ? 0.999 : 0.001, a, b] : [a, b, z > 0 ? 0.999 : 0.001];
                const hit = t.dimension.getBlockFromRay({ x: block.x + p[0], y: block.y + p[1], z: block.z + p[2] }, { x: -x, y: -y, z: -z }, { maxDistance: 1.5, includeTypes: [block.typeId], includePassableBlocks: false });
                return hit ? `${hit.face[0]}${hit.block.x === block.x && hit.block.y === block.y && hit.block.z === block.z ? "" : "?"}` : "-";
            }).join("");
        }
        t.log(type, states ?? "", block.typeId, result, "liquid", block.isLiquidBlocking("Water"));
    });
    t.log("took", Date.now() - start);
});

test("probe redstone", async (t) => {
    const sources = [["redstone_block"], ["redstone_torch", { torch_facing_direction: "top" }], ["lever", { lever_direction: "up_north_south", open_bit: true }], ["lever", { lever_direction: "up_north_south", open_bit: false }], ["stone_button", { facing_direction: 1, button_pressed_bit: true }], ["wooden_pressure_plate", { redstone_signal: 15 }], ["daylight_detector", { redstone_signal: 0 }], ["observer", { powered_bit: false }]];
    sources.forEach(([type, states], i) => {
        const z = -20 + i * 4;
        t.set(0, 0, z, Q + "resistor");
        t.set(0, 0, z + 1, `minecraft:${type}`, states);
    });
    t.set(8, 0, 0, Q + "resistor");
    t.set(8, 0, 1, "minecraft:redstone_wire");
    t.set(8, 0, 2, "minecraft:redstone_wire");
    t.set(8, 0, 3, "minecraft:redstone_torch", { torch_facing_direction: "top" });
    t.set(12, 0, 0, Q + "resistor");
    t.set(13, 0, 0, "minecraft:redstone_wire");
    t.set(13, 0, 1, "minecraft:redstone_block");
    t.set(16, 0, 0, Q + "resistor");
    t.set(16, 0, 1, "minecraft:stone");
    t.set(16, 0, 2, "minecraft:lever", { lever_direction: "south", open_bit: true });
    t.set(20, 0, 0, Q + "resistor");
    t.set(20, 0, 1, "minecraft:powered_repeater", { "minecraft:cardinal_direction": "south", repeater_delay: 0 });
    t.set(20, 0, 2, "minecraft:redstone_block");
    await t.wait(10);
    sources.forEach(([type], i) => t.log(type, "source", t.block(0, 0, -19 + i * 4).getRedstonePower(), "resistor", t.block(0, 0, -20 + i * 4).getRedstonePower()));
    t.log("dust", t.block(8, 0, 1).getRedstonePower(), t.block(8, 0, 1).permutation.getAllStates(), t.block(8, 0, 0).getRedstonePower());
    t.log("dust past", t.block(13, 0, 0).permutation.getAllStates(), t.block(12, 0, 0).getRedstonePower());
    t.log("stone", t.block(16, 0, 1).getRedstonePower(), t.block(16, 0, 0).getRedstonePower());
    t.log("repeater", t.block(20, 0, 1).typeId, t.block(20, 0, 1).getRedstonePower(), t.block(20, 0, 0).getRedstonePower());
    t.set(8, 0, 3, "minecraft:air");
    await t.wait(6);
    t.log("dust off", t.block(8, 0, 1).getRedstonePower(), t.block(8, 0, 0).getRedstonePower());
});

test("probe lightning", async (t) => {
    const seen = [];
    const l = world.afterEvents.entitySpawn.subscribe((e) => { if (e.entity.typeId === "minecraft:lightning_bolt") seen.push([e.cause, system.currentTick, Math.abs(e.entity.location.x - t.origin.x) < 60 ? short(t.relative(e.entity.location)) : "elsewhere"]); });
    t.cleanup.push(() => world.afterEvents.entitySpawn.unsubscribe(l));
    t.set(0, 0, 0, "minecraft:lightning_rod", { facing_direction: 1 });
    t.log("tick", system.currentTick, tryIt(() => t.dimension.spawnEntity("minecraft:lightning_bolt", t.at(0.5, 1, 0.5))?.id));
    t.log("seen at once", seen);
    await t.wait(2);
    t.log("rod", t.block(0, 0, 0).permutation.getAllStates(), seen);
    t.dimension.runCommand(`summon lightning_bolt ${t.at(5, 0, 5).x} ${t.at(5, 0, 5).y} ${t.at(5, 0, 5).z}`);
    await t.wait(5);
    t.log("summoned", seen, t.block(5, 0, 5).typeId);
    const player = t.player(0, 0, -12);
    await t.wait(10);
    player.setItem(new ItemStack(Q + "lightning_ball", 8), 0, true);
    player.lookAtLocation?.(t.at(0.5, 0, 0));
    await t.wait(3);
    const hits = [];
    const a = world.afterEvents.projectileHitBlock.subscribe((e) => hits.push([e.projectile.isValid, e.projectile.isValid && e.projectile.typeId, e.getBlockHit().face, e.getBlockHit().block.typeId, short(t.relative(e.location)), e.source?.typeId]));
    t.cleanup.push(() => world.afterEvents.projectileHitBlock.unsubscribe(a));
    t.log("throw", player.useItemInSlot(0), t.held(player)?.amount);
    await t.wait(1);
    t.log("balls", t.entities(Q + "lightning_ball").length, t.held(player)?.amount);
    await t.wait(40);
    t.log("hits", hits);
});

test("probe stunning a player", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(15);
    const show = () => Object.entries(InputPermissionCategory).filter(([k]) => isNaN(Number(k))).map(([k, v]) => `${k}=${tryIt(() => player.inputPermissions.isPermissionCategoryEnabled(v))}`).join(" ");
    t.log("before", show());
    player.inputPermissions.setPermissionCategory(InputPermissionCategory.Movement, false);
    t.log("without movement", show());
    player.move(0, 1);
    await t.wait(10);
    t.log("moved", short(t.relative(player.location)));
    player.inputPermissions.setPermissionCategory(InputPermissionCategory.Movement, true);
    await t.wait(5);
    t.log("with movement", short(t.relative(player.location)), short(player.getVelocity()));
    player.clearVelocity();
    t.log("cleared", short(player.getVelocity()));
    player.stopMoving();
    await t.wait(10);
    player.applyKnockback({ x: 1, z: 0 }, 0.4);
    await t.wait(2);
    const from = short(t.relative(player.location));
    player.teleport(player.location);
    await t.wait(1);
    t.log("teleported in the air", from, short(t.relative(player.location)), short(player.getVelocity()));
    await t.wait(20);
    player.setItem(new ItemStack("minecraft:bow"), 0, true);
    player.setItem(new ItemStack("minecraft:arrow", 8), 1);
    await t.wait(2);
    const events = [];
    const ls = ["itemStartUse", "itemStopUse", "itemReleaseUse", "itemCompleteUse"].map((n) => [n, world.afterEvents[n].subscribe((e) => { if (e.source.id === player.id) events.push(`${n}@${system.currentTick}`); })]);
    t.cleanup.push(() => ls.forEach(([n, l]) => world.afterEvents[n].unsubscribe(l)));
    for (const [way, stop] of [["nothing", () => {}], ["same item", () => player.getComponent("equippable").setEquipment("Mainhand", player.getComponent("equippable").getEquipment("Mainhand"))], ["other slot", () => { player.selectedSlotIndex = 3; player.selectedSlotIndex = 0; }], ["cooldown", () => player.startItemCooldown("bow", 30)]]) {
        player.useItemInSlot(0);
        await t.wait(15);
        stop();
        await t.wait(10);
        player.stopUsingItem();
        await t.wait(3);
        t.log("bow stopped by", way, events.splice(0), "arrows", t.entities("minecraft:arrow").length);
        for (const e of t.entities("minecraft:arrow")) e.remove();
        await t.wait(5);
    }
    t.wear(player, "Offhand", "minecraft:shield");
    player.setItem(undefined, 0, true);
    const zombie = t.spawn("minecraft:cow", 0, 0, 3);
    player.lookAtEntity(zombie);
    player.isSneaking = true;
    await t.wait(15);
    const hit = () => { const h = t.health(player); player.applyDamage(4, { cause: EntityDamageCause.entityAttack, damagingEntity: zombie }); return h - t.health(player); };
    t.log("shield", hit());
    await t.wait(15);
    player.startItemCooldown("shield", 40);
    await t.wait(2);
    t.log("shield in cooldown", hit());
    await t.wait(15);
    player.inputPermissions.setPermissionCategory(InputPermissionCategory.Sneak, false);
    await t.wait(2);
    t.log("no sneaking", player.isSneaking);
    player.inputPermissions.setPermissionCategory(InputPermissionCategory.Sneak, true);
});

test("probe stunning mobs", async (t) => {
    const player = t.player(0, 0, 8);
    await t.wait(10);
    for (const type of ["zombie", "slime", "bee", "enderman", "horse", "ghast", "phantom", "squid", "rabbit"]) {
        const mob = t.spawn(`minecraft:${type}`, 0, type === "ghast" || type === "phantom" || type === "bee" ? 5 : 0, 0);
        await t.wait(5);
        try { mob.applyDamage(1, { cause: "entityAttack", damagingEntity: player }); } catch { /* */ }
        await t.wait(15);
        const from = mob.location;
        t.log(type, "effect", String(tryIt(() => mob.addEffect("slowness", 30, { amplifier: 255, showParticles: false })?.amplifier)), "speed", tryIt(() => mob.getComponent("minecraft:movement")?.currentValue));
        const way = [];
        for (let i = 0; i < 30; i++) {
            await t.wait(1);
            if (i % 3 === 0 && mob.isValid) way.push([...short({ x: mob.location.x - from.x, y: mob.location.y - from.y, z: mob.location.z - from.z }), ...short(mob.getVelocity())]);
        }
        t.log(type, way);
        await t.wait(10);
        t.log(type, "after", mob.isValid && short({ x: mob.location.x - from.x, y: mob.location.y - from.y, z: mob.location.z - from.z }), "speed", tryIt(() => mob.getComponent("minecraft:movement")?.currentValue));
        if (mob.isValid) mob.remove();
    }
}, { ticks: 1500 });

test("probe damage", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    for (const cause of ["lightning", "contact", "magic", "entityAttack"]) {
        for (const armor of [false, true]) {
            for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, armor ? `minecraft:iron_${piece}` : undefined);
            await t.wait(12);
            player.getComponent("minecraft:health").resetToMaxValue();
            const results = [];
            let n = 0;
            for (let i = 0; i < 30; i++) {
                if (player.applyDamage(1.5, { cause })) { n++; results.push(i); }
                await t.wait(1);
            }
            t.log(cause, armor ? "iron armor" : "no armor", "hits", results, "lost", 20 - t.health(player));
        }
    }
    const cow = t.spawn("minecraft:cow", 3, 0, 0);
    const pig = t.spawn("minecraft:pig", 5.5, 0, 0);
    await t.wait(5);
    const box = (x, y, z, dx, dy, dz) => t.dimension.getEntities({ location: t.at(x, y, z), volume: { x: dx, y: dy, z: dz } }).map((e) => e.typeId);
    t.log("cow at", short(t.relative(cow.location)), "pig", short(t.relative(pig.location)), "0..6", box(0, 0, -3, 6, 1, 6), "4..6", box(4, 0, -3, 2, 1, 6), "3.9..", box(3.9, 0, -3, 1, 1, 6), "above", box(0, 2, -3, 6, 1, 6), "below", box(0, -1.5, -3, 6, 1, 6), "flat", box(0, 0, -3, 6, 0, 6));
    t.fill(-4, -1, 10, 1, -1, 15, "minecraft:iron_block");
    t.set(-2, 0, 12, "minecraft:stone");
    await t.wait(2);
    const all = [...t.dimension.getBlocks(new BlockVolume(t.at(-8, -1, 6), t.at(5, -1, 18)), { includeTypes: ["minecraft:iron_block", "minecraft:gold_block"] }).getBlockLocationIterator()];
    t.log("blocks", all.length, "above", [...t.dimension.getBlocks(new BlockVolume(t.at(-8, 0, 6), t.at(5, 0, 18)), { excludeTypes: ["minecraft:air"] }, true).getBlockLocationIterator()].length);
    t.log("nothing", tryIt(() => [...t.dimension.getBlocks(new BlockVolume(t.at(-8, 3, 6), t.at(5, 3, 18)), { excludeTypes: ["minecraft:air"] }, true).getBlockLocationIterator()].length));
}, { ticks: 1200 });

test("probe weapons", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const hurts = [];
    const l = world.afterEvents.entityHurt.subscribe((e) => {
        if (e.damageSource.damagingEntity?.id !== player.id) return;
        const slot = player.getComponent("equippable").getEquipmentSlot("Mainhand");
        hurts.push([e.hurtEntity.typeId, e.damage, e.damageSource.cause, slot.typeId, "damage", slot.getItem().getComponent("durability").damage, "health", e.hurtEntity.getComponent("health").currentValue]);
        slot.setDynamicProperty("test:left", (slot.getDynamicProperty("test:left") ?? 10) - 1);
        slot.setLore([{ rawtext: [{ text: "§r§b" }, { translate: "tooltip.quality_of_life.lightning_strikes", with: ["4", "5"] }] }]);
    });
    t.cleanup.push(() => world.afterEvents.entityHurt.unsubscribe(l));
    for (const type of ["iron_sword", "iron_spear", "iron_axe"]) {
        player.setItem(new ItemStack(`minecraft:${type}`), 0, true);
        const cow = t.spawn("minecraft:cow", 2, 0, 0);
        await t.wait(5);
        player.lookAtEntity(cow);
        await t.wait(3);
        t.log(type, "attackEntity", tryIt(() => player.attackEntity(cow)));
        await t.wait(15);
        t.log(type, "attack", tryIt(() => player.attack()));
        await t.wait(15);
        const held = t.held(player);
        t.log(type, hurts.splice(0), "left", held.getDynamicProperty("test:left"), "damage", held.getComponent("durability").damage, "lore", held.getRawLore(), tryIt(() => held.getLore()), "tags", held.getTags(), "enchantments", held.getComponent("minecraft:enchantable")?.getEnchantments().length);
        if (type === "iron_spear") {
            player.useItemInSlot(0);
            await t.wait(30);
            t.log("spear used", hurts.splice(0), cow.isValid && short(t.relative(cow.location)));
            player.stopUsingItem();
        }
        if (cow.isValid) cow.remove();
    }
});

test("probe using blocks", async (t) => {
    const player = t.player(0, 0, 0);
    t.set(2, 0, 0, Q + "tesla_coil");
    t.set(-2, 0, 0, Q + "battery");
    await t.wait(10);
    const events = [];
    const ls = [["beforeEvents", "playerInteractWithBlock"], ["afterEvents", "playerInteractWithBlock"], ["beforeEvents", "itemUse"], ["afterEvents", "itemStartUse"]].map(([w, n]) => [w, n, world[w][n].subscribe((e) => { if ((e.player ?? e.source).id === player.id) events.push(`${w[0]} ${n} ${e.block?.typeId ?? ""} ${e.itemStack?.typeId ?? "nothing"} ${e.isFirstEvent ?? ""}`); })]);
    t.cleanup.push(() => ls.forEach(([w, n, l]) => world[w][n].unsubscribe(l)));
    for (const [what, x, y] of [["coil", 2, 1], ["battery", -2, 1]]) {
        for (const item of ["iron_sword", "iron_spear", "stone", undefined]) {
            player.setItem(item && new ItemStack(`minecraft:${item}`, 1), 0, true);
            await t.wait(2);
            player.lookAtBlock(t.at(x, 0, 0));
            await t.wait(2);
            const result = tryIt(() => item ? player.useItemInSlotOnBlock(0, t.at(x, 0, 0), Direction.Up) : player.interactWithBlock(t.at(x, 0, 0), Direction.Up));
            await t.wait(3);
            t.log(what, item ?? "empty hand", result, events.splice(0), "above", t.block(x, 1, 0).typeId);
            t.set(x, 1, 0, "minecraft:air");
        }
    }
    player.setItem(new ItemStack(Q + "copper_wire", 8), 0, true);
    await t.wait(2);
    t.log("place wire", player.useItemInSlotOnBlock(0, t.at(0, -1, 2), Direction.Up), t.block(0, 0, 2).typeId, t.held(player)?.amount, events.splice(0));
    player.setItem(new ItemStack(Q + "battery", 8), 0, true);
    await t.wait(2);
    player.lookAtBlock(t.at(0, -1, -2));
    await t.wait(2);
    t.log("place battery", player.getRotation().y, player.useItemInSlotOnBlock(0, t.at(0, -1, -2), Direction.Up), t.block(0, 0, -2).permutation.getAllStates());
    await t.wait(3);
    player.breakBlock(t.at(0, 0, 2), Direction.Up);
    await t.wait(5);
    t.log("broken", t.block(0, 0, 2).typeId, t.dropped(Q + "copper_wire"), t.carried(player, Q + "copper_wire"));
});

test("probe creepers", async (t) => {
    const player = t.player(0, 0, 0);
    await t.wait(10);
    const booms = [];
    const l = world.beforeEvents.explosion.subscribe((e) => { if (e.source && Math.abs(e.source.location.x - t.origin.x) < 60) { booms.push([e.source.typeId, system.currentTick]); e.cancel = true; } });
    t.cleanup.push(() => world.beforeEvents.explosion.unsubscribe(l));
    for (const charged of [false, true]) {
        const creeper = t.spawn("minecraft:creeper", 1.2, 0, 0);
        if (charged) creeper.triggerEvent("minecraft:become_charged");
        await t.wait(15);
        t.log("calm down", charged, tryIt(() => creeper.triggerEvent("minecraft:stop_exploding")));
        for (let i = 0; i < 45; i++) { await t.wait(1); if (creeper.isValid && i % 2 === 0) tryIt(() => creeper.triggerEvent("minecraft:stop_exploding")); }
        t.log("creeper", charged, creeper.isValid, booms.splice(0), t.health(player));
        await t.wait(40);
        t.log("later", creeper.isValid, booms.splice(0));
        if (creeper.isValid) creeper.remove();
    }
});
