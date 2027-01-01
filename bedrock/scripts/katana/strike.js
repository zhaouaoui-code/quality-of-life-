// How a script hits somebody like the katana of a player does, and so that the next click still does all of its damage.
import { EntityDamageCause, system, world } from "@minecraft/server";
import { SLOTS } from "../armor/alloys.js";
import { harm } from "../lib/harm.js";
import { wearOut, worn } from "../lib/items.js";
import { TESTING } from "../lib/testing.js";
import { every } from "../lib/ticks.js";
import { isAlive, isOf, isPlayer } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Entity} Entity */
/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").EntityHealthComponent} Health */
/** @typedef {{strength: number, did: number, isYellow: boolean}} Blow strength: what a hit does to somebody without armor. did: what the armor left of it. isYellow: whether yellow hearts took it. */

/** Nobody can be hurt again within so many ticks, only a stronger hit does as much as it is stronger. */
const SAFE = 10;
/** What a katana does to somebody without armor, together with the hand that holds it. */
const DAMAGE = 7;
/** So little that it protects nobody from the next hit. But they turn red, get pushed and become angry as from any other one. */
const SCRATCH = 0.001;
/** As good as dead. */
const LEAST = 0.5;
/** If a hit is said to be too weak, it is said to be so many times stronger, and no stronger than that in the end. */
const STRONGER = 1.25, STRONGEST = 10000;
/** How long fire aspect burns, in seconds, and how likely thorns sting, for each level. */
const BURNS = 4, STINGS = 0.15;

/** When the game began to hurt somebody, and how much it wanted to do in that tick. It tells what came of it later. before: the same without the last hit. @type {Map<string, {tick: number, damage: number, before: number}>} */
const began = new Map();
/** What the last hits of anybody did to somebody, added up as long as they follow each other so closely that only stronger ones count. @type {Map<string, {tick: number, did: number}>} */
const lately = new Map();
/** What the game is asked right now: whether a hit may hurt somebody, and how much. If it does less than below, it becomes a scratch, and with 0 nothing happens at all. */
const NOTHING = { id: "", below: 0, did: /** @type {number | undefined} */ (undefined), isStopped: false };
let question = NOTHING;

world.beforeEvents.entityHurt.subscribe(({ damage, hurtEntity: { id } }) => {
    const tick = system.currentTick, last = began.get(id), before = last?.tick === tick ? last.damage : 0;
    // A question hurts nobody
    began.set(id, { tick, damage: id === question.id ? before : before + damage, before });
});
// Only what really hurt somebody counts
world.afterEvents.entityHurt.subscribe(({ damage, hurtEntity }) => {
    const tick = began.get(hurtEntity.id)?.tick ?? system.currentTick, last = lately.get(hurtEntity.id);
    // After a bite of a wolf, for example, the game only tells how much stronger the next hit was
    lately.set(hurtEntity.id, { tick, did: last && tick - last.tick < SAFE ? last.did + damage : damage });
});
every(200, () => {
    const now = system.currentTick;
    for (const [id, { tick }] of began) if (tick < now - 1) began.delete(id);
    for (const [id, { tick }] of lately) if (tick < now - SAFE) lately.delete(id);
});

/** How much a hit has to do at least to hurt somebody at this moment, behind the armor. @param {Entity} target */
export function protectionOf(target) {
    const { tick, did } = lately.get(target.id) ?? { tick: -SAFE, did: 0 };
    return system.currentTick - tick < SAFE && did > SCRATCH * 2 ? did : 0;
}
/** Hits of the game that a script does in its place, still in the same tick. id: whom. @type {{id: string, action: () => void}[]} */
const instead = [];
/** Stops a hit before it begins, and lets a script do it. @param {import("@minecraft/server").EntityHurtBeforeEvent} event @param {() => void} action */
export function doInstead(event, action) {
    const one = { id: event.hurtEntity.id, action };
    event.cancel = true;
    instead.push(one);
    system.run(() => doNow(one));
}
/** @param {{id: string, action: () => void}} one */
function doNow(one) {
    const at = instead.indexOf(one);
    if (at < 0) return;
    instead.splice(at, 1);
    one.action();
}

/** What a hit of this very tick does, for example a click on the one that the next cut comes to. The game hasn't told yet what came of it. @param {Entity} target */
export function unheardOf({ id }) {
    instead.filter((one) => one.id === id).forEach(doNow);
    const now = system.currentTick, hit = began.get(id);
    return hit?.tick === now && lately.get(id)?.tick !== now ? hit.damage : 0;
}

/** @param {ItemStack | undefined} stack @param {string} enchantment */
export const levelOf = (stack, enchantment) => stack?.getComponent("minecraft:enchantable")?.getEnchantment(enchantment)?.level ?? 0;

/** What a katana does to somebody without armor, calculated like the game does. @param {Player} player @param {ItemStack | undefined} katana @param {Entity} target @param {number} [plain] what it does without any enchantment */
export function strengthOf(player, katana, target, plain = DAMAGE) {
    let damage = plain + Math.floor(levelOf(katana, "sharpness") * 1.25);
    if (isOf(target, "undead")) damage += Math.floor(levelOf(katana, "smite") * 2.5);
    if (isOf(target, "arthropod")) damage += Math.floor(levelOf(katana, "bane_of_arthropods") * 2.5);
    for (let i = player.getEffect("strength")?.amplifier ?? -1; i >= 0; i--) damage = damage * 1.3 + 1;
    for (let i = player.getEffect("weakness")?.amplifier ?? -1; i >= 0; i--) damage = Math.max(damage * 0.8 - 0.5, 0);
    return damage;
}

/** What is left of another hit, if the armor of the target leaves this much of the first one. The game doesn't tell how good armor is. @param {number} first @param {number} left @param {number} other */
function throughSameArmor(first, left, other) {
    const taken = (1 - left / first) * 25;
    if (taken <= 0) return other * left / first;
    // Heavy blows go through it better. But no armor gets worse than a fifth of what it is
    const armor = Math.min(taken * 5, taken + first / 2);
    return other * (1 - Math.max(armor / 5, armor - other / 2) / 25);
}

/** @param {Player} player @param {Entity} target @param {number} strength @param {number} [below] @returns {{isStopped: boolean, did: number | undefined}} isStopped: by a shield, by crossed katanas or by anything else that says no. If a hit is too weak, the game doesn't tell. did: nothing if it may not hurt them, or not with this strength. */
function ask(player, target, strength, below = 0) {
    const asked = question = { id: target.id, below, did: undefined, isStopped: false };
    const hasHurt = harm(target, strength, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
    question = NOTHING;
    if (TESTING) system.sendScriptEvent("quality_of_life_test:ask", JSON.stringify({ player: player.name, target: target.id, isStopped: asked.isStopped }));
    return { isStopped: !hasHurt || asked.isStopped, did: asked.did };
}
// After everybody else who can say no. It is asked all the same then
system.run(() => world.beforeEvents.entityHurt.subscribe((event) => {
    const { id } = event.hurtEntity, hit = began.get(id);
    // Nothing comes of it
    if (event.cancel && hit) hit.damage = hit.before;
    if (id !== question.id) return;
    // Being stronger doesn't help against that
    question.isStopped = event.cancel;
    if (event.cancel) return;
    question.did = event.damage;
    // The game still remembers who it was, for their anger and for what the player gets if they die later
    if (!question.below) event.cancel = true;
    else if (event.damage < question.below) event.damage = SCRATCH;
}));

/**
 * Hits somebody like a player does.
 * @param {Player} player @param {Entity} target @param {number} strength what it does to somebody without armor
 * @param {Blow} [before] what the last hit of the same click did to them. Another one doesn't push.
 * @returns {Blow | undefined} nothing if it didn't hurt them
 */
export function strike(player, target, strength, before) {
    const health = target.getComponent("minecraft:health");
    if (!health) return undefined;
    const protection = protectionOf(target) + unheardOf(target);
    return before || protection ? strikeAgain(player, target, health, strength, protection, before) : strikeFirst(player, target, health, strength);
}

/** @param {Player} player @param {Entity} target @param {Health} health @param {number} strength */
function strikeFirst(player, target, health, strength) {
    const red = health.currentValue, mayBeYellow = target.getEffect("absorption") !== undefined;
    const { did } = ask(player, target, strength, mayBeYellow ? Infinity : red);
    if (!did) return undefined;
    // They lost a scratch, and the rest comes now. If it was enough to kill them, the game has already done that
    const isYellow = mayBeYellow && health.currentValue > red - SCRATCH / 2;
    if ((mayBeYellow || did < red) && target.isValid) lose(player, target, health, isYellow ? throughYellowHearts(health, target, did) : did - SCRATCH, strength);
    return { strength, did, isYellow };
}

/** Hits somebody who was hurt a moment ago. They are still red from that. @param {Player} player @param {Entity} target @param {Health} health @param {number} strength @param {number} protection how much they were hurt @param {Blow} [before] */
function strikeAgain(player, target, health, strength, protection, before) {
    // First as strong as it is, because that is what a shield has to bear
    let strong = strength, answer = ask(player, target, strong);
    while (answer.did === undefined && !answer.isStopped && strong < STRONGEST) {
        strong = Math.max(strong, protection) * STRONGER;
        answer = ask(player, target, strong);
    }
    if (answer.did === undefined) return undefined;
    // The game only tells how much more it is than the last hit, and what scripts do for some armor isn't right then. The last cut of this click tells more
    const known = before ?? { strength: strong, did: answer.did + protection, isYellow: target.getEffect("absorption") !== undefined };
    const did = throughSameArmor(known.strength, known.did, strength);
    const isYellow = known.isYellow || did >= health.currentValue && target.getEffect("absorption") !== undefined;
    if (lose(player, target, health, isYellow ? throughYellowHearts(health, target, did) : did, strong + strength)) {
        wearArmor(target, strength);
        sting(target, player);
    }
    return { strength, did, isYellow };
}

/** Takes health from somebody. If the game did it, that would also protect them from the next click. @param {Player} player @param {Entity} target @param {Health} health @param {number} damage @param {number} strong enough for the game @returns {boolean} whether they live */
function lose(player, target, health, damage, strong) {
    const left = health.currentValue - damage;
    if (left > 0) health.setCurrentValue(left);
    else kill(player, target, health, strong);
    return left > 0;
}

/** Lets the game kill somebody, because it knows about totems, what they drop and who did it. @param {Player} player @param {Entity} target @param {Health} health @param {number} strong */
function kill(player, target, health, strong) {
    const before = health.currentValue;
    // Whatever gets through is enough then, and a totem leaves more
    health.setCurrentValue(LEAST);
    for (; strong < STRONGEST * 2; strong *= 2) {
        harm(target, strong, { cause: EntityDamageCause.entityAttack, damagingEntity: player });
        if (!isAlive(target) || health.currentValue > LEAST) return;
    }
    health.setCurrentValue(before);
}

/** How much of a hit the yellow hearts of somebody leave for the red ones. Only the game can tell, by using them up. @param {Health} health @param {Entity} target @param {number} damage */
function throughYellowHearts(health, target, damage) {
    const red = health.currentValue;
    health.resetToMaxValue();
    // Nobody dies from this, and it is still more than the 16 yellow hearts that somebody can have. It gets through however short ago the last hit was
    const most = health.currentValue, part = Math.min(damage, most * 0.9);
    harm(target, part, { cause: EntityDamageCause.override });
    const lost = most - health.currentValue;
    health.setCurrentValue(red);
    return lost + damage - part;
}

/** What the armor of a player goes through, like with any other hit. Nothing happens to an elytra. @param {Entity} target @param {number} strength */
function wearArmor(target, strength) {
    if (isPlayer(target)) for (const slot of SLOTS) if (worn(target, slot)?.typeId !== "minecraft:elytra") wearOut(/** @type {Player} */ (target), Math.max(Math.floor(strength / 4), 1), slot);
}

/** Thorns hurt whoever hits them, each time. @param {Entity} target @param {Player} player */
function sting(target, player) {
    for (const slot of SLOTS) {
        if (Math.random() < levelOf(worn(target, slot), "thorns") * STINGS) harm(player, 1 + Math.floor(Math.random() * 4), { cause: EntityDamageCause.thorns, damagingEntity: target });
    }
}

/** What the enchantments do besides more damage. Whoever burns when they die also drops what is roasted. @param {ItemStack | undefined} katana @param {Entity} target */
export function enchant(katana, target) {
    const burns = levelOf(katana, "fire_aspect") * BURNS, bane = levelOf(katana, "bane_of_arthropods");
    // The game would let a warden burn, without hurting it
    if (burns && !target.hasComponent("minecraft:fire_immune") && (target.getComponent("minecraft:onfire")?.onFireTicksRemaining ?? 0) < burns * 20) target.setOnFire(burns);
    if (bane && isOf(target, "arthropod") && isAlive(target)) target.addEffect("slowness", 20 + Math.floor(Math.random() * 10 * bane));
}
