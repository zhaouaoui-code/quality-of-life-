// How long somebody has to rest until they can cross two katanas again. That belongs to the player and not to the katanas, so other ones don't help, and nobody gets around it by leaving or dying.
import { system, world } from "@minecraft/server";
import { every, everyPlayer } from "../lib/ticks.js";
import { isAlive } from "../lib/who.js";

/** @typedef {import("@minecraft/server").Player} Player */
/**
 * @typedef {object} Kind
 * @property {string} property for how many more ticks a player has to rest
 * @property {string} cooldown the items have the same, so that everyone sees how long it still takes
 * @property {(player: Player) => boolean} isBusy whether what they have to rest from isn't over yet
 * @property {number} [pitch] how high the sound is that tells when it is over
 */

/** What is shown can be wrong by so many ticks. */
const SHOWN_LATE = 2;

export class Rest {
    /** Until when somebody has to rest. @type {Map<string, {player: Player, until: number}>} */
    #resting = new Map();
    #kind;

    /** @param {Kind} kind */
    constructor(kind) {
        this.#kind = kind;
        every(1, () => this.#pass());
        // Whoever comes back goes on resting, and their game has forgotten it
        everyPlayer(20, (player) => {
            if (!this.#resting.has(player.id)) this.#goOn(player);
        });
        world.afterEvents.playerSpawn.subscribe(({ player }) => this.#goOn(player));
        world.afterEvents.playerDimensionChange.subscribe(({ player }) => this.#goOn(player));
        world.afterEvents.playerLeave.subscribe(({ playerId }) => void this.#resting.delete(playerId));
    }

    /** How many more ticks somebody has to rest. @param {Player} player */
    of(player) {
        const rest = this.#resting.get(player.id), left = player.getDynamicProperty(this.#kind.property);
        return rest ? rest.until - system.currentTick : typeof left === "number" ? left : 0;
    }

    /** Called before what they have to rest from, so that leaving in the middle of it is no way out. @param {Player} player @param {number} ticks */
    announce(player, ticks) {
        // The last rest can end in this very tick, and would take this one with it
        this.#resting.delete(player.id);
        player.setDynamicProperty(this.#kind.property, ticks);
    }

    /** @param {Player} player @param {number} ticks */
    begin(player, ticks) {
        this.announce(player, ticks);
        this.#resting.set(player.id, { player, until: system.currentTick + ticks });
        player.startItemCooldown(this.#kind.cooldown, ticks);
    }

    /** As if somebody had just joined, for tests. @param {Player} player */
    forget(player) {
        this.#resting.delete(player.id);
    }

    #pass() {
        const now = system.currentTick, { cooldown, pitch = 1, property } = this.#kind;
        for (const [id, { player, until }] of this.#resting) {
            if (!player.isValid) this.#resting.delete(id);
            else if (until <= now) {
                this.#resting.delete(id);
                player.setDynamicProperty(property, undefined);
                // Nobody can use what is still gray
                if (player.getItemCooldown(cooldown) > 0) player.startItemCooldown(cooldown, 0);
                if (isAlive(player)) player.playSound("quality_of_life.katanas.ready", { pitch });
            } else {
                if ((until - now) % 20 === 0) player.setDynamicProperty(property, until - now);
                // While somebody goes to another dimension, what is shown stands still
                if (Math.abs(player.getItemCooldown(cooldown) - (until - now)) > SHOWN_LATE) player.startItemCooldown(cooldown, until - now);
            }
        }
    }

    /** @param {Player} player */
    #goOn(player) {
        // Some leave in the same moment in which they come
        if (!player.isValid) return;
        const left = this.#kind.isBusy(player) ? 0 : this.of(player);
        if (left > 0) this.begin(player, left);
    }
}
