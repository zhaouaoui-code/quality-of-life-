// How far everybody pushes, to compare.
import { EntityDamageCause, ItemStack, world } from "@minecraft/server";
import { test } from "./harness.js";

const r = (n) => Math.round(n * 1000) / 1000;

test("pushes", async (t) => {
    const kinds = ["minecraft:iron_golem", "minecraft:zombie", "minecraft:wither_skeleton", "minecraft:vindicator", "minecraft:spider", "minecraft:cow", "minecraft:ravager", "minecraft:silverfish", "quality_of_life:shroomlord", "quality_of_life:angry_brown_mushling"];
    for (const armor of [[], ["netherite_helmet", "netherite_chestplate", "netherite_leggings", "netherite_boots"]]) {
        for (const kind of kinds) {
            const player = t.player(0, 0, 0);
            for (const [i, name] of armor.entries()) t.wear(player, ["Head", "Chest", "Legs", "Feet"][i], new ItemStack(`minecraft:${name}`));
            const mob = t.spawn(kind, 0, 0, 3);
            await t.wait(6);
            const before = player.location;
            let inside;
            const seen = world.afterEvents.entityHurt.subscribe(({ hurtEntity }) => { if (hurtEntity.id === player.id) inside = [player.getVelocity(), player.isOnGround]; });
            player.applyDamage(2, { cause: EntityDamageCause.entityAttack, damagingEntity: mob });
            const now = player.getVelocity();
            await t.wait(1);
            world.afterEvents.entityHurt.unsubscribe(seen);
            const first = player.getVelocity();
            mob.remove();
            await t.wait(14);
            t.log(armor.length, kind, "at once", [r(now.z), r(now.y)], "in the event", inside && [r(inside[0].z), r(inside[0].y), inside[1]], "after a tick", [r(first.z), r(first.y)], "way", r(Math.hypot(player.location.x - before.x, player.location.z - before.z)));
            player.disconnect?.();
            await t.wait(4);
        }
    }
}, { ticks: 2000, alone: true });

const carts = {
    "nothing": () => {},
    "stop empty ones": (t, lord) => {
        for (const cart of t.dimension.getEntities({ type: "minecraft:minecart", location: lord.location, maxDistance: 3 })) if (!cart.getComponent("minecraft:rideable").getRiders().length) cart.clearVelocity();
    },
    "eject and back": (t, lord, last) => {
        const cart = lord.getComponent("minecraft:riding")?.entityRidingOn;
        if (!cart) return;
        cart.getComponent("minecraft:rideable").ejectRider(lord);
        lord.teleport(last);
        cart.clearVelocity();
    },
    "eject, back and push": (t, lord, last) => {
        const cart = lord.getComponent("minecraft:riding")?.entityRidingOn;
        if (!cart) return;
        cart.getComponent("minecraft:rideable").ejectRider(lord);
        lord.teleport(last);
        const x = cart.location.x - last.x, z = cart.location.z - last.z, far = Math.hypot(x, z) || 1;
        cart.applyImpulse({ x: x / far * 0.5, y: 0, z: z / far * 0.5 });
    },
};
for (const [name, act] of Object.entries(carts)) for (const rails of [true, false]) test(`carts ${name} ${rails ? "on rails" : "on the ground"}`, async (t) => {
    const player = t.player(0, 0, -16);
    if (rails) for (const x of [-1, 0, 1]) t.set(x, 0, -5, "minecraft:rail", { rail_direction: 1 });
    await t.wait(10);
    for (const x of [-1, 0, 1]) t.spawn("minecraft:minecart", x, 0, -5);
    const lord = t.spawn("quality_of_life:shroomlord", 0, 0, 0);
    await t.wait(2);
    const tell = (hook, number) => lord.runCommand(`scriptevent quality_of_life:shroomlord_${hook} ${number}`);
    tell("act", 0);
    tell("next_spores", 100000);
    tell("next_smash", 100000);
    let last = lord.location, caught = 0;
    const way = [], started = [];
    let i = 0;
    for (; i < 300 && Math.hypot(lord.location.x - player.location.x, lord.location.z - player.location.z) > 4; i++) {
        await t.wait(1);
        if (lord.hasComponent("minecraft:riding")) {
            caught++;
            if (started.length < 5) started.push([i, ...t.dimension.getEntities({ type: "minecraft:minecart", location: lord.location, maxDistance: 3 }).map((cart) => r(Math.hypot(cart.getVelocity().x, cart.getVelocity().z)))]);
        }
        act(t, lord, last);
        last = lord.location;
        if (i % 20 === 0) way.push([r(t.relative(last).x), r(t.relative(last).z)]);
    }
    t.log("ticks", i, "caught", caught, "way", way, "first", started);
}, { ticks: 500 });
