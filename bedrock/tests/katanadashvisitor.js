// What visitors of a world can do with a Dash Katana. They can't hurt anybody with a click either.
// players: visitor
import { GameMode, PlayerPermissionLevel } from "@minecraft/server";
import { test } from "./harness.js";

test("a visitor hurts nobody", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Survival }), other = t.player(0, 0, 4, { mode: GameMode.Survival });
    await t.wait(20);
    t.equal(player.playerPermissionLevel, PlayerPermissionLevel.Visitor, "what they may do");
    t.hold(player, "quality_of_life:dash_katana");
    t.wear(player, "Offhand", "quality_of_life:dash_katana");
    player.addEffect("saturation", 1, { amplifier: 20, showParticles: false });
    const husk = t.spawn("minecraft:husk", 0, 0, 2);
    for (const effect of ["slowness", "weakness"]) husk.addEffect(effect, 2000, { amplifier: 250, showParticles: false });
    t.set(1, 0, 1, "minecraft:stone");
    const healths = () => [husk, other].map((one) => t.health(one)).join(" "), before = healths();
    let bad = "", far = 0;
    for (const [name, act] of /** @type {[string, () => any][]} */ ([
        ["a click on somebody", () => player.attackEntity(husk)],
        ["using it in the air", () => player.useItemInSlot(0)],
        ["using it at a block", () => player.useItemInSlotOnBlock(0, t.at(1, 0, 1))],
        // However it may start in the game
        ["the dash itself", () => player.runCommand("scriptevent quality_of_life:guard_use")],
    ])) {
        player.runCommand("scriptevent quality_of_life:dash_rest 0");
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await t.wait(8);
        const answer = act();
        await t.wait(50);
        far = t.relative(player.location).z - 0.5;
        t.log(name, "answers", answer, "way", far, "the others have", healths());
        if (healths() !== before) bad += `${name}: ${healths()}. `;
    }
    t.equal(bad, "", "what the others have left");
    t.near(far, 7, 0.3, "the way of a visitor who dashes");
});
