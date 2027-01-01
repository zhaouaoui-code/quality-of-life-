// Alloys on armor: swift, fireproof, leaping, aether and the sea.
import { EntityDamageCause, system, world } from "@minecraft/server";
import { putOn } from "../armor/alloying.js";
import { SLOTS, activeAlloys, armorOf, describe, isDescribed } from "../armor/alloys.js";
import * as effects from "../armor/effects.js";
import { countGoldfish, eatGoldfish, endGoldfish, hasGoldfish } from "../armor/goldfish.js";
import { stopSwimming, swim } from "../armor/sea.js";
import { protectionOf, steady, toughened } from "../armor/protection.js";
import * as speed from "../armor/speed.js";
import { worn } from "../lib/items.js";
import { blockAt, playSound } from "../lib/places.js";
import { every, everyPlayer } from "../lib/ticks.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {import("../armor/alloys.js").Alloy} Alloy */
/** @typedef {{types: (string | undefined)[], active: Set<Alloy>, protection: import("../armor/protection.js").Protection, turtle: boolean, goldfish: boolean, inWater: boolean}} Wearer What a player wears, looked at every few ticks. */

const SPEED = 1.1;
const AETHER_DAMAGE = 0.96;
/** @type {Map<string, Wearer>} */
const wearers = new Map();
/** The sounds of putting armor on. @type {Record<string, string>} */
const SOUNDS = { copper: "copper", iron: "iron", golden: "gold", diamond: "diamond", netherite: "netherite", turtle: "generic" };

system.beforeEvents.startup.subscribe(({ itemComponentRegistry }) => {
    itemComponentRegistry.registerCustomComponent("quality_of_life:alloy", {
        onUse: ({ source }, { params }) => {
            const { alloy, fits } = /** @type {{alloy: Alloy, fits: string}} */ (params);
            putOn(source, alloy, fits);
        },
    });
    itemComponentRegistry.registerCustomComponent("quality_of_life:goldfish", {
        onConsume: ({ source }) => {
            const player = world.getAllPlayers().find((one) => one.id === source.id);
            if (player) eatGoldfish(player, wearers.get(player.id)?.active.has("sea") ?? false);
        },
    });
});

/** @param {Player} player */
function look(player) {
    const types = SLOTS.map((slot) => worn(player, slot)?.typeId);
    const before = wearers.get(player.id);
    const armor = types.map(armorOf);
    const wearer = { types, active: activeAlloys(armor), protection: protectionOf(types), turtle: armor.some((one) => one?.alloy && one.material === "turtle"), goldfish: hasGoldfish(player), inWater: before?.inWater ?? false };
    wearers.set(player.id, wearer);
    if (!before) return;
    const put = armor.find((one, i) => one?.alloy && types[i] !== before.types[i]);
    if (put) playSound(player.dimension, `armor.equip_${SOUNDS[put.material]}`, player.location);
}

everyPlayer(4, (player) => {
    if ((player.getComponent("minecraft:health")?.currentValue ?? 0) <= 0) return;
    look(player);
    const { active, turtle } = /** @type {Wearer} */ (wearers.get(player.id));
    speed.setLandSpeed(player, active.has("swift") ? SPEED : 1);
    /** @type {[string, number, boolean][]} */
    const wanted = [["fire_resistance", 0, active.has("fireproof")], ["jump_boost", 1, active.has("leaping")], ["health_boost", 0, active.has("aether")], ["water_breathing", 0, active.has("sea")]];
    for (const [type, amplifier, on] of wanted) (on ? effects.keep : effects.end)(player, type, amplifier);
    // like every turtle shell: ten seconds of air, filled up whenever the head is above water
    if (turtle && !active.has("sea") && !isUnderWater(player) && (player.getEffect("water_breathing")?.duration ?? 0) < 180) player.addEffect("water_breathing", 200, { showParticles: false });
});

/** @param {Player} player */
function isUnderWater(player) {
    if (!player.isInWater) return false;
    const block = blockAt(player.dimension, player.getHeadLocation());
    return block !== undefined && (block.isLiquid || block.isWaterlogged);
}

every(1, () => {
    for (const [id, wearer] of wearers) {
        if (!wearer.inWater && !wearer.active.has("sea")) continue;
        const player = world.getEntity(id);
        if (player?.typeId !== "minecraft:player") continue;
        const one = /** @type {Player} */ (player);
        const inWater = one.isInWater && wearer.active.has("sea");
        if (inWater) swim(one, wearer.goldfish);
        else if (wearer.inWater) stopSwimming(one);
        wearer.inWater = inWater;
    }
});

everyPlayer(20, countGoldfish);

// Bedrock has extra hearts only in steps of two. Together with a little less damage they are worth the two and a half of the Java version.
world.beforeEvents.entityHurt.subscribe((event) => {
    const wearer = wearers.get(event.hurtEntity.id), { cause } = event.damageSource;
    // That gets past everything, and the second katana counts yellow hearts with it
    if (!wearer || cause === EntityDamageCause.override) return;
    const damage = toughened(wearer.protection, event.damage, cause, event.hurtEntity) * (wearer.active.has("aether") ? AETHER_DAMAGE : 1);
    // Somebody who was just hurt loses as much as the next hit is stronger. But as soon as a script sets that, even to what it was, the game compares it with the last hit again and mostly does nothing
    if (damage !== event.damage) event.damage = damage;
}, { entityFilter: { type: "minecraft:player" } });

// Netherite takes a part of the push away.
world.afterEvents.entityHurt.subscribe(({ hurtEntity, damageSource }) => {
    const steadiness = wearers.get(hurtEntity.id)?.protection.steadiness ?? 0;
    const from = damageSource.damagingProjectile?.isValid ? damageSource.damagingProjectile : damageSource.damagingEntity;
    if (steadiness > 0 && from?.isValid && hurtEntity.isValid) steady(hurtEntity, from, steadiness);
}, { entityTypes: ["minecraft:player"] });

// Armor from the creative inventory or a command does not say yet what it does.
world.afterEvents.playerInventoryItemChange.subscribe(({ player, slot }) => {
    if (!player.isValid) return;
    const container = player.getComponent("minecraft:inventory")?.container;
    // it may be somewhere else by now
    const armor = container?.getItem(slot);
    if (!armor || !armorOf(armor.typeId)?.alloy || isDescribed(armor)) return;
    describe(armor);
    container?.setItem(slot, armor);
}, { includeTags: ["quality_of_life:alloy_armor"] });

world.afterEvents.itemCompleteUse.subscribe(({ itemStack, source }) => {
    if (source.isValid && itemStack.typeId === "minecraft:milk_bucket") endGoldfish(source);
});
world.afterEvents.entityDie.subscribe(({ deadEntity }) => {
    if (deadEntity.isValid) endGoldfish(/** @type {Player} */ (deadEntity));
}, { entityTypes: ["minecraft:player"] });
world.afterEvents.playerSpawn.subscribe(({ player, initialSpawn }) => {
    if (!initialSpawn || !player.isValid) return;
    speed.restore(player);
    stopSwimming(player);
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    wearers.delete(playerId);
    speed.forget(playerId);
    effects.forget(playerId);
});
