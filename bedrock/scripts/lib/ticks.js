import { system, world } from "@minecraft/server";

/**
 * Does something every few ticks. One mistake must not stop everything else, so it is written into the log and the next round goes on.
 * Jobs with the same interval are spread over different ticks.
 * @param {number} interval
 * @param {() => void} action
 */
export function every(interval, action) {
    let wrong = 0;
    system.runTimeout(() => system.runInterval(() => {
        try {
            action();
        } catch (error) {
            if (wrong++ < 5) console.error(`Armors, Mushrooms, and Conveniences: ${error} ${error instanceof Error ? error.stack : ""}`);
        }
    }, interval), 1 + Math.floor(Math.random() * interval));
}

/** Does something for every player every few ticks. @param {number} interval @param {(player: import("@minecraft/server").Player) => void} action */
export function everyPlayer(interval, action) {
    every(interval, () => {
        for (const player of world.getAllPlayers()) if (player.isValid) action(player);
    });
}
