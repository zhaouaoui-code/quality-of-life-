/** @typedef {import("@minecraft/server").Player} Player */

/** The game saves the speed of players, so what it was without the armor is kept on them, for whoever leaves with the armor on. */
const NATURAL = "quality_of_life:natural_speed";
/** How much faster somebody is who runs, and who dashes with two katanas. The dash itself is a push, and this only widens what they see, if they want the game to do that. */
const RUNNING = 1.3, HURRYING = 1.25;
/** How much faster armor with the swift alloy makes somebody. */
export const SWIFT = 1.1;
/** Who was looked at since they came. @type {Set<string>} */
const known = new Set();
/** What the speed on land was before, and what it was set to. armor: how much faster that makes them. runs: whether they ran then. @type {Map<string, {natural: number, made: number, armor: number, runs: boolean}>} */
const faster = new Map();
/** Who can't be faster than somebody who walks right now. @type {Set<string>} */
const walking = new Set();
/** Who dashes right now. @type {Set<string>} */
const hurrying = new Set();

/**
 * How fast somebody would be without the armor who has just come. The speed of most of them stays as it is, because it may come from a potion.
 * But 1.11.1 could take the speed with the armor for that, once more each time that they came back, or the speed of somebody who runs. They are still that fast.
 * @param {Player} player @param {import("@minecraft/server").EntityMovementComponent} movement
 */
function arrive(player, { currentValue, defaultValue }) {
    const kept = player.getDynamicProperty(NATURAL), runs = player.isSprinting ? RUNNING : 1;
    const walks = typeof kept === "number" ? kept : currentValue / runs;
    const isWrong = [defaultValue, defaultValue * RUNNING].some((speed) => {
        const times = Math.log(walks / speed) / Math.log(SWIFT);
        return times > -0.5 && Math.abs(times - Math.round(times)) < 1e-3;
    });
    return (isWrong ? defaultValue : walks) * runs;
}

/** Makes a player faster on land, together with whatever else does. @param {Player} player @param {number} armor 1 for the normal speed */
export function setLandSpeed(player, armor) {
    const movement = player.getComponent("minecraft:movement");
    if (!movement) return;
    const now = movement.currentValue, runs = player.isSprinting;
    const isNew = !known.has(player.id), last = faster.get(player.id);
    known.add(player.id);
    // running or a potion has changed it since
    let natural = isNew ? arrive(player, movement) : last && Math.abs(now - last.made) < 1e-5 ? last.natural : now;
    // Whoever can't run is as fast after it as before, so that doesn't show whether the game has changed it
    if (natural === last?.natural && last.runs && !runs) natural /= RUNNING;
    const factor = armor * (runs && walking.has(player.id) ? 1 / RUNNING : hurrying.has(player.id) ? HURRYING : 1);
    if (factor === 1) {
        if (!last && !isNew) return;
        faster.delete(player.id);
        player.setDynamicProperty(NATURAL, undefined);
        if (Math.abs(now - natural) >= 1e-5) movement.setCurrentValue(natural);
        return;
    }
    const made = natural * factor;
    faster.set(player.id, { natural, made, armor, runs });
    // Nobody runs at once when they come back
    if (natural !== last?.natural || runs !== last.runs) player.setDynamicProperty(NATURAL, runs ? natural / RUNNING : natural);
    if (Math.abs(now - made) >= 1e-5) movement.setCurrentValue(made);
}

/** Takes what running adds to the speed of a player, or gives it back. Has to be called in every tick meanwhile. @param {Player} player @param {boolean} only */
export function onlyWalk(player, only) {
    if (only) walking.add(player.id);
    else walking.delete(player.id);
    setLandSpeed(player, faster.get(player.id)?.armor ?? 1);
}

/** Makes somebody faster who dashes, or ends that. @param {Player} player @param {boolean} on */
export function hurry(player, on) {
    if (on) hurrying.add(player.id);
    else hurrying.delete(player.id);
    setLandSpeed(player, faster.get(player.id)?.armor ?? 1);
}

/** For those who leave, and for those who come: whoever is about to join already counts as a player, so perhaps they were looked at too early. @param {string} playerId */
export function forget(playerId) {
    known.delete(playerId);
    faster.delete(playerId);
    walking.delete(playerId);
    hurrying.delete(playerId);
}
