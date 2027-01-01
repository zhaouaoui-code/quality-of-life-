import { Direction, GameMode, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

function listen(t, player, names) {
    const events = [];
    const start = system.currentTick;
    for (const name of names) {
        const listener = world.afterEvents[name].subscribe((event) => {
            if ((event.source ?? event.player ?? event.entity)?.id === player.id) events.push(`${name}@${system.currentTick - start}${event.useDuration !== undefined ? `:${event.useDuration}` : ""}${event.button ?? ""}${event.newButtonState ?? ""}`);
        });
        t.cleanup.push(() => world.afterEvents[name].unsubscribe(listener));
    }
    return events;
}
const USES = ["itemUse", "itemStartUse", "itemStopUse", "itemReleaseUse", "itemCompleteUse", "itemStartUseOn", "playerSwingStart", "playerInteractWithBlock", "playerPlaceBlock", "playerBreakBlock"];

test("throwing", async (t) => {
    const player = t.player();
    const events = listen(t, player, USES);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:snowball", 8), 0, true);
    await t.wait(2);
    for (const [name, use] of [["useItemInSlot", () => player.useItemInSlot(0)], ["useItem", () => player.useItem(new ItemStack("minecraft:snowball"))], ["interact", () => player.interact()]]) {
        const result = use();
        await t.wait(1);
        t.log(name, result, "balls", t.entities("minecraft:snowball").length, "left", t.held(player)?.amount, events.splice(0));
        await t.wait(8);
    }
    player.setItem(new ItemStack("minecraft:bow"), 1, true);
    player.setItem(new ItemStack("minecraft:arrow", 8), 2);
    await t.wait(2);
    t.log("bow", player.useItemInSlot(1));
    await t.wait(25);
    t.log("stop", player.stopUsingItem()?.typeId, "arrows", t.entities("minecraft:arrow").length);
    await t.wait(3);
    t.log("events", events, "arrows", t.entities("minecraft:arrow").length);
});

test("placing and breaking", async (t) => {
    const player = t.player();
    const events = listen(t, player, USES);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:stone", 8), 0, true);
    await t.wait(2);
    const below = t.at(2, -1, 0);
    player.lookAtBlock(below);
    await t.wait(2);
    t.log("absolute", player.useItemInSlotOnBlock(0, below, Direction.Up), t.block(2, 0, 0).typeId);
    await t.wait(2);
    t.log("with face", player.useItemInSlotOnBlock(0, t.at(0, -1, 2), Direction.Up, { x: 0.5, y: 1, z: 0.5 }), t.block(0, 0, 2).typeId);
    await t.wait(2);
    t.log("interactWithBlock", player.interactWithBlock(t.at(-2, -1, 0), Direction.Up), t.block(-2, 0, 0).typeId);
    await t.wait(2);
    player.lookAtBlock(t.at(0, -1, -2));
    await t.wait(3);
    t.log("interact", player.interact(), t.block(0, 0, -2).typeId, events.splice(0));
    t.set(3, 0, 3, "minecraft:dirt");
    t.log("break", player.breakBlock(t.at(3, 0, 3), Direction.Up));
    await t.wait(40);
    t.log("broken", t.block(3, 0, 3).typeId, events);
});

test("sneaking and jumping", async (t) => {
    const player = t.player();
    const events = listen(t, player, ["playerButtonInput", "entityStartSneaking", "entityStopSneaking"]);
    await t.wait(10);
    t.log("buttons", player.inputInfo.getButtonState("Jump"), player.inputInfo.getButtonState("Sneak"), player.inputInfo.lastInputModeUsed);
    player.isSneaking = true;
    await t.wait(3);
    t.log("sneaks", player.isSneaking, player.inputInfo.getButtonState("Sneak"));
    player.jump();
    await t.wait(2);
    t.log("jumps", player.isJumping, player.isOnGround, player.inputInfo.getButtonState("Jump"), player.getVelocity());
    await t.wait(15);
    player.isSneaking = false;
    await t.wait(3);
    player.addEffect("levitation", 20, { amplifier: 5 });
    await t.wait(10);
    player.isSneaking = true;
    await t.wait(4);
    t.log("events", events, player.isSneaking, player.isOnGround);
    player.applyImpulse({ x: 0, y: 1, z: 0 });
    await t.wait(1);
    t.log("impulse", player.getVelocity());
});

test("hurting others", async (t) => {
    const player = t.player();
    const cow = t.spawn("minecraft:cow", 2, 0, 0);
    await t.wait(10);
    player.setItem(new ItemStack("minecraft:iron_sword"), 0, true);
    await t.wait(2);
    player.lookAtEntity(cow);
    await t.wait(2);
    t.log("attackEntity", player.attackEntity(cow), t.health(cow));
    await t.wait(20);
    t.log("attack", player.attack(), t.health(cow));
    t.log("interactWithEntity", player.interactWithEntity(cow));
    const other = t.player(0, 0, 3);
    await t.wait(20);
    t.log("player on player", player.attackEntity(other), t.health(other));
});

test("other dimensions", async (t) => {
    const player = t.player();
    await t.wait(10);
    t.log("nether", player.dimension.id, t.relative(player.location), t.block(0, -1, 0).typeId, t.dimension.getBiome(t.at(0, 0, 0)).id);
}, { dimension: "nether" });

test("the end", async (t) => {
    await t.wait(10);
    t.log("end", t.block(0, -1, 0).typeId, t.dimension.getBiome(t.at(0, 0, 0)).id);
}, { dimension: "the_end" });
