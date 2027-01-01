/** Lets the tests start what otherwise only happens by chance, and tells them what came of it. */
import { BlockVolume, system, world } from "@minecraft/server";
import { isInCave } from "../ferrite/inside.js";
import { TESTING } from "../lib/testing.js";
import { HOMES, pickAt, pickOnTop } from "./kinds.js";
import { canShine, placedLights } from "./placed_lights.js";
import { kindAt, spawnAround, spawnAroundGeode, spawnInStructure, spawnJock, spawnNear, spawnOnTop } from "./spawner.js";
import { findRooms } from "./structures.js";

/** @typedef {import("@minecraft/server").Dimension} Dimension */
/** @typedef {import("@minecraft/server").Vector3} Vector3 */

/** @type {Record<string, (dimension: Dimension, center: Vector3) => Generator<void, import("@minecraft/server").Entity | undefined | void>>} */
const SPAWN = {
    near: spawnNear, jock: spawnJock, structure: spawnInStructure, geode: spawnAroundGeode, all: spawnAround,
    crowd: (dimension, center) => spawnOnTop(dimension, center, (home) => home.isCrowded === true),
    top: (dimension, center) => spawnOnTop(dimension, center, (home) => !home.isCrowded),
};

/** @param {any} question @param {(answer: object) => void} answer @returns {Generator<void, void>} */
function* work(question, answer) {
    const { what, at, times = 1 } = question;
    const dimension = world.getDimension(question.dimension ?? "overworld");
    if (what === "pick") {
        /** @type {Record<string, number>} */
        const counts = {};
        const homes = /** @type {Record<string, import("./kinds.js").Home>} */ (HOMES);
        for (let i = 0; i < times; i++) {
            const kind = question.onTop ? pickOnTop(homes[question.onTop]) : pickAt(question.y, question.where, ...question.homes.map((/** @type {string} */ name) => homes[name]));
            counts[kind ?? ""] = (counts[kind ?? ""] ?? 0) + 1;
        }
        answer({ counts });
    } else if (what === "light") answer({ isLight: yield* placedLights(dimension)(at) });
    else if (what === "inside") {
        const inside = [];
        for (const [x, y, z] of question.places) inside.push(yield* isInCave(dimension, { x, y, z }));
        answer({ inside });
    } else if (what === "kinds") {
        /** @type {Record<string, number>} */
        const counts = {};
        for (let i = 0; i < times; i++) {
            const kind = yield* kindAt(dimension, at);
            counts[kind] = (counts[kind] ?? 0) + 1;
        }
        answer({ counts });
    } else if (what === "unknown") answer({ types: question.types.filter((/** @type {string} */ type) => !canShine(type)) });
    else if (what === "rooms") {
        const rooms = yield* findRooms(dimension, new BlockVolume(question.from, question.to));
        const names = Object.entries(HOMES);
        answer({ count: rooms.length, rooms: rooms.slice(0, 40).map(({ from, home }) => [names.find(([, one]) => one === home)?.[0], from.x, from.y, from.z]), holds: question.at ? names.filter(([, home]) => rooms.some((room) => room.home === home && room.holds(question.at))).map(([name]) => name) : undefined });
    } else {
        const made = [];
        const start = Date.now();
        for (let i = 0; i < times; i++) {
            const entity = yield* SPAWN[what](dimension, at);
            if (entity) made.push({ id: entity.id, type: entity.typeId, at: entity.location });
        }
        answer({ made, time: Date.now() - start });
    }
}

if (TESTING) system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life:gremlins_ask") return;
    const question = JSON.parse(message);
    /** @param {object} answer */
    const answer = (answer) => system.sendScriptEvent("quality_of_life:gremlins_answer", JSON.stringify({ number: question.number, ...answer }));
    system.runJob((function* () {
        try {
            yield* work(question, answer);
        } catch (error) {
            answer({ error: `${error} ${error instanceof Error ? error.stack : ""}` });
        }
    })());
}, { namespaces: ["quality_of_life"] });
