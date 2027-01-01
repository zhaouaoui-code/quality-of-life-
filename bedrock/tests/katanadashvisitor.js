// What visitors of a world can do with a Dash Katana. They can't hurt anybody in any other way either.
// players: visitor
import { EquipmentSlot, GameMode, ItemStack, PlayerPermissionLevel } from "@minecraft/server";
import { test } from "./harness.js";

test("a visitor dashes and hurts nobody", async (t) => {
    const player = t.player(0, 0, 0, { mode: GameMode.Survival }), other = t.player(0, 0, 4, { mode: GameMode.Survival });
    await t.wait(20);
    t.equal(player.playerPermissionLevel, PlayerPermissionLevel.Visitor, "what they may do");
    t.hold(player, "quality_of_life:dash_katana");
    t.wear(player, "Offhand", "quality_of_life:dash_katana");
    player.addEffect("saturation", 1, { amplifier: 20, showParticles: false });
    const husk = t.spawn("minecraft:husk", 0, 0, 2);
    for (const effect of ["slowness", "weakness"]) husk.addEffect(effect, 2000, { amplifier: 250, showParticles: false });
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(5);
    const healths = () => [husk, other].map((one) => t.health(one)), before = healths();
    player.attackEntity(husk);
    await t.wait(5);
    t.log("after a click", before, healths(), "where they are", t.relative(player.location).z);
    player.useItemInSlot(0);
    await t.wait(4);
    player.applyDamage(3);
    await t.wait(50);
    const far = t.relative(player.location).z - 0.5, worn = [EquipmentSlot.Mainhand, EquipmentSlot.Offhand].map((slot) => {
        const katana = player.getComponent("minecraft:equippable").getEquipment(slot);
        return katana.getComponent("minecraft:durability").damage;
    });
    t.log("after the dash", healths(), "way", far, "worn", worn, "health", t.health(player));
    t.near(far, 7, 0.3, "the way");
    t.equal(JSON.stringify(healths()), JSON.stringify(before), "what the others have left");
    t.equal(JSON.stringify(worn), "[2,2]", "how much the katanas are worn");
    t.equal(t.health(player), 20, "what hurt them on the way");
});
