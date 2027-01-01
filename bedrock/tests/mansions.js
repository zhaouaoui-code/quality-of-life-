// world: normal
import { system, world } from "@minecraft/server";
import { test } from "./harness.js";

test("where they are", async (t) => {
    for (const name of ["mansion", "monument"]) console.info(`[CONSOLE] locate structure ${name}`);
    await t.wait(40);
    const at = t.at(0, 20, 0);
    for (const name of ["mansion", "monument"]) {
        try { t.log("place", name, t.dimension.runCommand(`place structure ${name} ${at.x} ${at.y} ${at.z}`).successCount); } catch (error) { t.log("place", name, String(error)); }
    }
    await t.wait(100);
});
