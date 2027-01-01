// Mushlings: broken mushrooms sometimes turn into one instead of dropping an item, and they run away from everybody.
import { GameMode, system, world } from "@minecraft/server";
import { mayBuild } from "../lib/items.js";
import { blockAt, playSound, showParticle } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { everyPlayer } from "../lib/ticks.js";
import { middle } from "../lib/vectors.js";

/** What each mushroom turns into, and how it sounds and looks when it breaks. */
const MUSHROOMS = new Map([
    ["minecraft:brown_mushroom", { mushling: "quality_of_life:brown_mushling", sound: "dig.grass", bits: "quality_of_life:brown_mushroom_bits" }],
    ["minecraft:red_mushroom", { mushling: "quality_of_life:red_mushling", sound: "dig.grass", bits: "quality_of_life:red_mushroom_bits" }],
    ["minecraft:warped_fungus", { mushling: "quality_of_life:warped_mushling", sound: "dig.fungus", bits: "quality_of_life:warped_mushroom_bits" }],
    ["minecraft:crimson_fungus", { mushling: "quality_of_life:crimson_mushling", sound: "dig.fungus", bits: "quality_of_life:crimson_mushroom_bits" }],
]);

/** One in this many broken mushrooms turns into a mushling. */
let odds = 10;

world.beforeEvents.playerBreakBlock.subscribe((event) => {
    const { dimension, location, typeId } = event.block;
    if (!MUSHROOMS.has(typeId) || !mayBuild(event.player) || Math.random() * odds >= 1) return;
    event.cancel = true;
    system.run(() => turnIntoMushling(dimension, location, typeId));
});

/**
 * Replaces a mushroom with a mushling, so it drops no item.
 * @param {import("@minecraft/server").Dimension} dimension
 * @param {import("@minecraft/server").Vector3} location
 * @param {string} mushroom
 */
function turnIntoMushling(dimension, location, mushroom) {
    const block = blockAt(dimension, location);
    const about = MUSHROOMS.get(mushroom);
    if (!about || block?.typeId !== mushroom) return;
    const center = middle(location);
    block.setType("minecraft:air");
    playSound(dimension, about.sound, center, { pitch: 0.8 });
    showParticle(dimension, about.bits, center);
    dimension.spawnEntity(about.mushling, { ...center, y: location.y }, { initialRotation: Math.random() * 360 - 180 });
}

/** Mobs of Bedrock don't run away from players in creative mode, so something invisible goes along with these, see gen/mushrooms.py. @type {Map<string, import("@minecraft/server").Entity>} */
const scares = new Map();
const SCARE_DISTANCE = 8;

everyPlayer(10, (player) => {
    const isNear = player.getGameMode() === GameMode.Creative
        && player.dimension.getEntities({ location: player.location, maxDistance: SCARE_DISTANCE + 2, families: ["mushling"], closest: 1 }).length > 0;
    const scare = scares.get(player.id);
    if (scare?.isValid) {
        if (isNear) scare.teleport(player.location, { dimension: player.dimension });
        else scare.remove();
    } else if (isNear) scares.set(player.id, player.dimension.spawnEntity("quality_of_life:mushling_scare", player.location));
});
world.afterEvents.playerLeave.subscribe(({ playerId }) => {
    const scare = scares.get(playerId);
    if (scare?.isValid) scare.remove();
    scares.delete(playerId);
});

if (TESTING) {
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (id === "quality_of_life:mushrooms_odds") odds = Number(message);
    });
}
