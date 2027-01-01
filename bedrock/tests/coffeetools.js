// What the tests of the pan share.
import { Direction, system, world } from "@minecraft/server";

const Q = "quality_of_life:";
export const PAN = `${Q}pan`, METAL_PAN = `${Q}pan_with_metal`;
/** What can be found, in the order in which the add-on counts it. */
export const METAL = ["minecraft:gold_ingot", "minecraft:iron_ingot", "minecraft:gold_nugget", "minecraft:iron_nugget", `${Q}ferrite_dust`];
/** Whether an item is a pan, with metal or without. */
export const isPan = (stack) => stack !== undefined && (stack.typeId === PAN || /pan_with_(little|much)_/.test(stack.typeId));
/** What somebody has in the hand. */
export const inHand = (player) => player.getComponent("minecraft:inventory").container.getItem(player.selectedSlotIndex);

let asked = 0;
/** What only the add-on knows about a pan or a player. */
export async function ask(t, what) {
    const number = ++asked;
    let answer;
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === "quality_of_life_test:coffee" && JSON.parse(message).number === number) answer = JSON.parse(message);
    });
    system.sendScriptEvent(`${Q}coffee_ask`, JSON.stringify({ ...what, number }));
    await t.until(() => answer, 10, "answer of the add-on");
    system.afterEvents.scriptEventReceive.unsubscribe(listener);
    return answer;
}
/** How much of METAL is in the pan that somebody holds. */
export const carriedMetal = async (t, player) => (await ask(t, { player: player.name })).carried;
/** How much of METAL is in a block. */
export const metalAt = async (t, { dimension, location }) => (await ask(t, { dimension: dimension.id, ...location })).metal;

/**
 * Lets somebody hold the button like on a real screen: first the block is asked, then the item is used, and when that ends the game begins with a new click.
 * Returns what lets go of it again.
 */
export function press(t, player) {
    let isUsing = false, isOver = false;
    const isHis = ({ source }) => source.id === player.id;
    const started = world.afterEvents.itemStartUse.subscribe((event) => { if (isHis(event)) isUsing = true; });
    const stopped = world.afterEvents.itemStopUse.subscribe((event) => { if (isHis(event)) isUsing = false; });
    const release = () => {
        isOver = true;
        world.afterEvents.itemStartUse.unsubscribe(started);
        world.afterEvents.itemStopUse.unsubscribe(stopped);
    };
    t.cleanup.push(release);
    // A simulated player needs a break between two things that it does
    const often = async (action) => {
        for (let i = 0; i < 20 && !isOver && !isUsing && !action(); i++) await t.wait(1);
    };
    const held = (async () => {
        while (!isOver) {
            if (!isUsing) {
                const seen = player.getBlockFromViewDirection({ maxDistance: 12 });
                if (seen) await often(() => player.useItemInSlotOnBlock(player.selectedSlotIndex, seen.block.location, seen.face));
                await t.wait(1);
                if (isPan(inHand(player))) await often(() => player.useItemInSlot(player.selectedSlotIndex));
                await t.wait(3);
            }
            await t.wait(1);
        }
    })();
    return async () => {
        release();
        await held;
        player.stopUsingItem();
        player.stopInteracting();
        await t.wait(12);
    };
}
/** One click on a block, for as long as the game needs to see it. */
export async function click(t, player, at, face = Direction.Up) {
    player.lookAtBlock(at);
    await t.wait(3);
    let isDone = false;
    for (let i = 0; i < 20 && !isDone; i++) {
        isDone = player.useItemInSlotOnBlock(player.selectedSlotIndex, at, face);
        await t.wait(1);
    }
    player.stopUsingItem();
    player.stopInteracting();
    await t.wait(8);
    return isDone;
}
/** A click with an empty hand. */
export async function touch(t, player, at, face = Direction.Up) {
    player.lookAtBlock(at);
    await t.wait(6);
    const isDone = player.interactWithBlock(at, face);
    await t.wait(1);
    player.stopInteracting();
    await t.wait(8);
    return isDone;
}
