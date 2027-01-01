// What the tests of the purest iron apples share.
import { Direction, ItemStack, system } from "@minecraft/server";

const Q = "quality_of_life:";
export const APPLE = `${Q}purest_iron_apple`, ENCHANTED = `${Q}enchanted_purest_iron_apple`, GOLDEN = "minecraft:golden_apple", ENCHANTED_GOLDEN = "minecraft:enchanted_golden_apple";

export const boxOf = (place) => place.getComponent("minecraft:inventory")?.container;
export const stacksIn = (box) => Array.from({ length: box.size }, (_, slot) => box.getItem(slot)).filter((stack) => stack);
export const typeOf = (item) => item.getComponent("minecraft:item")?.itemStack.typeId;
/** How many of each kind of apple there are: golden, enchanted golden, purest iron, enchanted purest iron. */
export const count = (stacks) => [GOLDEN, ENCHANTED_GOLDEN, APPLE, ENCHANTED].map((type) => stacks.filter((stack) => stack.typeId === type).reduce((sum, { amount }) => sum + amount, 0));
export const sum = (lists) => lists.reduce((all, list) => all.map((n, i) => n + list[i]), [0, 0, 0, 0]);
/** Whether there are as many of purest iron as golden ones. */
export const areEqual = ([golden, enchantedGolden, iron, enchanted]) => golden === iron && enchantedGolden === enchanted;

/** Opens chests, as many at once as there are players. They look out to +z. */
export async function openAll(t, players, places) {
    const left = [...places];
    await Promise.all(players.map(async (player) => {
        player.setItem(new ItemStack("minecraft:stick"), 0, true);
        for (let at = left.shift(); at; at = left.shift()) {
            player.teleport({ x: at.x + 0.5, y: at.y, z: at.z + 2 });
            await t.wait(1);
            const box = boxOf(t.dimension.getBlock(at)), isLoot = box.emptySlotsCount === box.size;
            // They can't click in every tick
            for (let i = 0; i < 30 && (isLoot ? box.emptySlotsCount === box.size : i < 12); i++) {
                player.useItemInSlotOnBlock(0, at, Direction.South);
                await t.wait(1);
            }
        }
    }));
    await t.wait(2);
}

/** Has the add-on do something that only happens in tests. */
export const say = (what, message) => system.sendScriptEvent(`${Q}apples_${what}`, JSON.stringify(message));
let asked = 0;
/** Has the add-on do something for a player, and tells how much silver they have after that. then: what happens in the same tick. */
export async function ask(t, player, what = "ask", more = {}, then = () => {}) {
    const number = ++asked;
    let answer;
    const listener = system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id !== "quality_of_life_test:apples" || JSON.parse(message).number !== number) return;
        answer = JSON.parse(message);
        then(answer);
    });
    say(what, { ...more, player: player.name, number });
    await t.until(() => answer, 10, "answer of the add-on");
    system.afterEvents.scriptEventReceive.unsubscribe(listener);
    return answer;
}
/** Uses what somebody holds on a mob. The game doesn't tell the add-on about the clicks of simulated players, so the test does. Returns whether the add-on took the apple. */
export async function click(t, player, mob) {
    const { typeId, amount } = player.getComponent("minecraft:inventory").container.getItem(0), isGolden = ![APPLE, ENCHANTED].includes(typeId);
    if (isGolden) player.interactWithEntity(mob);
    const { isTaken } = await ask(t, player, "click", { mob: mob.id, amount }, (answer) => answer.isTaken || isGolden || player.interactWithEntity(mob));
    await t.wait(6);
    return isTaken;
}
