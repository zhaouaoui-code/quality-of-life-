// How somebody with two katanas moves, for themselves and for everybody else. gen/katana_moves.py makes the movements.
//
// A click gets here a moment after the arm has moved on the screen. So everybody's game is told beforehand what the next click is, and starts the right movement by itself as soon as the arm moves.
// It is told so only while the player aims at somebody and the click would count. Otherwise the arm swings as always.
import { GameMode, system, world } from "@minecraft/server";
import { screens } from "../coffee/panning.js";
import { TESTING } from "../lib/testing.js";
import { everyPlayer } from "../lib/ticks.js";
import { holdsTwo, stepAt } from "./pattern.js";
import { canBeHurt, nearestInReach } from "./reach.js";

/** @typedef {import("@minecraft/server").Player} Player */
/** @typedef {"swing" | "cut_right" | "cut_left" | "cut_last"} Move */
/** @typedef {{move: Move | undefined, told: number, aimed: number, swung: number}} Fighter move: what the arm does at the next click, if everybody was told something. told: when that was. aimed: when the player last aimed at somebody. swung: when the arm last began to move. */

/** What a click starts with, by its step in the pattern. */
const FIRST = /** @type {Move[]} */ (["swing", "cut_right", "cut_right"]);
const NAME = "animation.quality_of_life.katana.", CONTROLLER = "quality_of_life.katana", LATE_CONTROLLER = "quality_of_life.katana_late";
/** Whether the arm has begun to move since the last look at it. It is written down when that was. */
const BEGINS = "t.before = v.katana_swung ?? 1; v.katana_swung = v.attack_time; t.begins = v.attack_time > 0 && (t.before <= 0 || v.attack_time < t.before); t.begins ? { v.katana_began = q.life_time; }; return t.begins;";
/** Whether a movement has begun in the last 0.35 seconds. Two clicks that count are further apart. */
const HAS_BEGUN = "q.life_time - (v.katana_began ?? -9) < 0.35";
/** How long the movement of a click takes at most, in ticks. */
const LENGTH = 7;
/** Everybody is told a little earlier than the click counts, because that takes a while too. */
const EARLY = 1;
/** So long after the player aimed at somebody a click still belongs to that. */
const LATE = 4;
/** From how far one aims at somebody, in blocks: a little more than one can hit. */
const AIM = 3.2, AIM_IN_CREATIVE = 5.2;
/** @type {Map<string, unknown>} */
const NOBODY = new Map();

/** Everybody with two katanas. @type {Map<string, Fighter>} */
const fighters = new Map();

/** Shows a movement to everybody. @param {Player} player @param {string} move @param {import("@minecraft/server").PlayAnimationOptions} options */
function show(player, move, options) {
    player.playAnimation(NAME + move, options);
    if (TESTING) system.sendScriptEvent("quality_of_life_test:katana", JSON.stringify({ player: player.name, move, next: options.nextState }));
}

/** Each hand moves by itself, so that a cut can begin while the one before ends. @param {Player} player @param {Move} move */
export const play = (player, move) => show(player, move, { controller: `${CONTROLLER}_${move}` });

/** Tells everybody what the next click starts. @param {Player} player @param {Fighter} fighter @param {Move | undefined} move */
function tell(player, fighter, move) {
    fighter.move = move;
    fighter.told = system.currentTick;
    // Nothing moves until then
    if (move) show(player, `ready_${move}`, { controller: CONTROLLER, nextState: NAME + move, stopExpression: BEGINS });
    else show(player, "ready", { controller: CONTROLLER });
}

/** Whether somebody has no crosshair, but taps right on whom they hit. That can be anywhere on the screen. @param {Player} player */
const taps = (player) => screens.isTouch(player) && !player.inputInfo.touchOnlyAffectsHotbar;
/** @param {Player} player */
function aims(player) {
    const maxDistance = player.getGameMode() === GameMode.Creative ? AIM_IN_CREATIVE : AIM;
    return player.getEntitiesFromViewDirection({ maxDistance }).some(({ entity }) => canBeHurt(entity)) || taps(player) && nearestInReach(player, NOBODY, maxDistance) !== undefined;
}

everyPlayer(1, (player) => {
    const now = system.currentTick, known = fighters.get(player.id);
    if (!holdsTwo(player)) {
        // That also ends the movement of the last click
        if (known) tell(player, known, undefined);
        fighters.delete(player.id);
        return;
    }
    const fighter = known ?? { move: undefined, told: now, aimed: now - LATE, swung: 0 };
    if (!known) fighters.set(player.id, fighter);
    const step = stepAt(player, now + EARLY);
    // The movement of the last click goes on until then, and so does that of a click that did nothing
    if (step === undefined || fighter.swung >= fighter.told && now - fighter.swung < LENGTH) return;
    if (aims(player)) fighter.aimed = now;
    const move = now - fighter.aimed < LATE ? FIRST[step] : undefined;
    if (move !== fighter.move || move && fighter.swung >= fighter.told) tell(player, fighter, move);
});
world.afterEvents.playerSwingStart.subscribe(({ player }) => {
    const fighter = fighters.get(player.id);
    if (fighter) fighter.swung = system.currentTick;
});

/** Called when a click hit somebody and counts. @param {Player} player @param {number} step */
export function follow(player, step) {
    const fighter = fighters.get(player.id), move = `${FIRST[step]}_late`;
    // Who was told has begun already, unless the click was faster
    if (fighter?.move === FIRST[step]) show(player, move, { controller: LATE_CONTROLLER, stopExpression: `${HAS_BEGUN} || q.any_animation_finished` });
    else show(player, move, { controller: CONTROLLER });
    if (fighter) fighter.move = undefined;
}

// Whoever comes back or into another dimension is somebody new for everybody's game
world.afterEvents.playerSpawn.subscribe(({ player }) => fighters.delete(player.id));
world.afterEvents.playerDimensionChange.subscribe(({ player }) => fighters.delete(player.id));
world.afterEvents.playerLeave.subscribe(({ playerId }) => fighters.delete(playerId));
