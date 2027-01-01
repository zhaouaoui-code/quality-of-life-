// Weapons that were charged at a tesla coil. Whoever they hit is stunned for a moment, until the charge is used up.
import { EntityDamageCause, EquipmentSlot, system, world } from "@minecraft/server";
import { isHarming } from "../lib/harm.js";
import { worn } from "../lib/items.js";
import { every, everyPlayer } from "../lib/ticks.js";
import { isAlive, isPlayer } from "../lib/who.js";
import { discharge, isCharged } from "./coil.js";
import { show } from "./looks.js";
import { canStun, showArcs, stun } from "./stun.js";

/** @typedef {import("@minecraft/server").ItemStack} ItemStack */
/** @typedef {import("@minecraft/server").ContainerSlot} ContainerSlot */
/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("@minecraft/server").RawMessage} RawMessage */
/** @typedef {{left: number, full: number}} Charge left: how many hits can still strike like lightning. full: how many there were right after charging. */

const LEFT = "quality_of_life:lightning_left", FULL = "quality_of_life:lightning_full";
const CHARGEABLE = /^minecraft:(copper|golden|iron|netherite)_(sword|axe|spear)$/;
const KINDS = ["minecraft:is_sword", "minecraft:is_axe", "minecraft:is_spear"];
const COIL_SAYS = "block.quality_of_life.tesla_coil.";

/** Whether a tesla coil has something to say about this. @param {ItemStack} stack */
export const isWeapon = (stack) => CHARGEABLE.test(stack.typeId) || KINDS.some((kind) => stack.hasTag(kind));

/** @param {ItemStack} stack */
const isEnchanted = (stack) => (stack.getComponent("minecraft:enchantable")?.getEnchantments().length ?? 0) > 0;

/** @param {ItemStack | ContainerSlot} stack @returns {Charge | undefined} */
function chargeOf(stack) {
    const left = stack.getDynamicProperty(LEFT), full = stack.getDynamicProperty(FULL);
    return typeof left === "number" && typeof full === "number" && left > 0 ? { left, full } : undefined;
}

/** What the charge of a weapon is good for, and how much is left of it. @param {Charge} charge @returns {RawMessage} */
const describe = ({ left, full }) => ({ rawtext: [{ text: "§r§b" }, { translate: "tooltip.quality_of_life.lightning_strikes", with: [String(left), String(full)] }] });
/** @param {RawMessage} line */
const isOurs = (line) => JSON.stringify(line).includes("lightning_strikes");

/** @param {ContainerSlot} slot @param {Charge | undefined} charge */
function setCharge(slot, charge) {
    slot.setDynamicProperty(LEFT, charge?.left);
    slot.setDynamicProperty(FULL, charge?.full);
    const lore = slot.getRawLore().filter((line) => !isOurs(line));
    slot.setLore(charge ? [describe(charge), ...lore] : lore);
}

/** A full charge lasts for half of the durability that the weapon has left. @param {ItemStack} stack */
function strikesFor(stack) {
    const durability = stack.getComponent("minecraft:durability");
    return durability ? Math.max(Math.floor((durability.maxDurability - durability.damage) / 2), 1) : 1;
}

/** Uses a weapon on a tesla coil. @param {Player} player @param {import("@minecraft/server").Block} coil */
export function chargeAt(player, coil) {
    const stack = worn(player), slot = player.getComponent("minecraft:equippable")?.getEquipmentSlot(EquipmentSlot.Mainhand);
    if (!stack || !slot || !isWeapon(stack)) return;
    /** @param {string} problem */
    const say = (problem) => player.onScreenDisplay.setActionBar({ translate: COIL_SAYS + problem });
    // Both enchantments and lightning would be too much for one weapon
    if (!CHARGEABLE.test(stack.typeId)) say("wrong_weapon");
    else if (isEnchanted(stack)) say("weapon_enchanted");
    else if (!isCharged(coil)) say("empty");
    else {
        const strikes = strikesFor(stack);
        if ((chargeOf(stack)?.left ?? 0) >= strikes) {
            say("weapon_full");
            return;
        }
        const charge = { left: strikes, full: strikes };
        setCharge(slot, charge);
        player.onScreenDisplay.setActionBar(describe(charge));
        discharge(coil);
    }
}

/** Who was hit by a player with whatever that one holds, and when. @type {Map<string, number>} */
const hit = new Map();
world.beforeEvents.entityHurt.subscribe(({ damageSource: { cause, damagingEntity, damagingProjectile }, hurtEntity }) => {
    if (cause === EntityDamageCause.entityAttack && !damagingProjectile && !isHarming() && damagingEntity?.isValid && isPlayer(damagingEntity)) hit.set(hurtEntity.id, system.currentTick);
});
every(200, () => {
    for (const [id, tick] of hit) if (tick < system.currentTick - 1) hit.delete(id);
});

// Each blow of a player that really hurt somebody uses up a strike, also those of a spear
world.afterEvents.entityHurt.subscribe(({ damageSource: { damagingEntity }, hurtEntity }) => {
    // The blow itself can be a tick ago
    const isBlow = (hit.get(hurtEntity.id) ?? -Infinity) >= system.currentTick - 1;
    hit.delete(hurtEntity.id);
    if (!isBlow || !damagingEntity?.isValid || !isPlayer(damagingEntity) || !hurtEntity.isValid || !canStun(hurtEntity)) return;
    const player = /** @type {Player} */ (damagingEntity);
    const slot = player.getComponent("minecraft:equippable")?.getEquipmentSlot(EquipmentSlot.Mainhand);
    const charge = slot?.hasItem() && chargeOf(slot);
    if (!slot || !charge) return;
    // The lightning of a weapon that was enchanted after it was charged sleeps
    const stack = slot.getItem();
    if (!stack || isEnchanted(stack)) return;
    charge.left--;
    setCharge(slot, charge.left > 0 ? charge : undefined);
    player.onScreenDisplay.setActionBar(describe(charge));
    if (isAlive(hurtEntity)) stun(hurtEntity);
    // It died from the blow, and lightning still runs over it while it falls over
    else showArcs(hurtEntity, 30);
});

// The normal game has no second bar for an item, so this tells how much is left whenever a charged weapon is taken into the hand
world.afterEvents.playerHotbarSelectedSlotChange.subscribe(({ player, itemStack }) => {
    const charge = itemStack && chargeOf(itemStack);
    if (charge) player.onScreenDisplay.setActionBar(describe(charge));
});

// Little bolts around a charged weapon in a hand
everyPlayer(8, (player) => {
    const slot = player.getComponent("minecraft:equippable")?.getEquipmentSlot(EquipmentSlot.Mainhand);
    if (!slot?.hasItem() || !CHARGEABLE.test(slot.typeId) || !chargeOf(slot)) return;
    const { x, y, z } = player.location, speed = player.getVelocity(), turn = (player.getRotation().y * Math.PI) / 180;
    const ahead = { x: -Math.sin(turn), z: Math.cos(turn) }, along = 0.35 + Math.random() * 0.6;
    show(player.dimension, "weapon_arc", {
        x: x + ahead.x * along - ahead.z * 0.36 + speed.x * 2, y: y + (player.isSneaking ? 0.55 : 0.75) + (along - 0.35) * 0.7, z: z + ahead.z * along + ahead.x * 0.36 + speed.z * 2,
    }, {});
});
