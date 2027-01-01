// Lets the tests see and change what can't be seen from outside.
import { system, world } from "@minecraft/server";
import { addReceiver } from "../lib/charge.js";
import { blockAt } from "../lib/places.js";
import { TESTING } from "../lib/testing.js";
import { chargeOf, setCharge } from "./battery.js";
import { isSturdy } from "./faces.js";
import { allFloors } from "./floors.js";
import { recall } from "./network.js";
import { ALL_WAYS, placeKey } from "./parts.js";
import { stunned } from "./stun.js";

if (TESTING) {
    // Stands in for Thor's Hammer and takes two strikes
    /** @type {Map<string, number>} */
    const strikes = new Map();
    /** @param {import("./parts.js").Block} block */
    const countStrikes = (block) => strikes.get(placeKey(block.dimension, block.location)) ?? 0;
    addReceiver("minecraft:lodestone", { wants: (block) => countStrikes(block) < 2, take: (block) => void strikes.set(placeKey(block.dimension, block.location), countStrikes(block) + 1) });
    system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
        if (!id.startsWith("quality_of_life:lightning_")) return;
        if (id.endsWith("_restart")) {
            // All that is only in memory is lost when a world is closed
            stunned.clear();
            recall();
            return;
        }
        const { dimension, x, y, z, charge, number } = JSON.parse(message);
        const block = blockAt(world.getDimension(dimension), { x, y, z });
        if (!block) return;
        if (id.endsWith("_set")) setCharge(block, charge);
        if (!id.endsWith("_ask")) return;
        const floors = allFloors().filter(({ corner }) => Math.hypot(corner.x - x, corner.z - z) < 70).map(({ corner, size, left, open }) => ({ corner, size, left, open: open.join("") }));
        const sturdy = ALL_WAYS.filter((way) => isSturdy(block, way)).map((way) => way.name);
        system.sendScriptEvent("quality_of_life_test:lightning", JSON.stringify({ number, charge: chargeOf(block), strikes: countStrikes(block), floors, sturdy }));
    });
}
