import { system } from "@minecraft/server";

const said = new Map();
const at = (b) => `${b.typeId.split(":")[1]}@${b.location.x % 160},${b.location.y},${b.location.z}`;
const say = (kind, ...parts) => {
    const n = (said.get(kind) ?? 0) + 1;
    said.set(kind, n);
    if (n < 40) console.info(`[TEST] hook ${system.currentTick} ${kind} ${parts.map((p) => (typeof p === "string" ? p : JSON.stringify(p))).join(" ")}`);
};
system.beforeEvents.startup.subscribe(({ blockComponentRegistry }) => {
    for (const name of ["wire", "coil", "battery", "resistor"]) {
        const hooks = {
            beforeOnPlayerPlace: (e) => say(name + " beforePlace", at(e.block), e.face),
            onPlace: (e) => say(name + " onPlace", at(e.block), e.previousBlock.type.id, e.block.permutation.getAllStates()),
            onBreak: (e) => say(name + " onBreak", at(e.block), e.brokenBlockPermutation.type.id, e.entitySource?.typeId ?? "-", e.blockDestructionSource?.typeId ?? "-"),
            onPlayerBreak: (e) => say(name + " onPlayerBreak", at(e.block)),
            onNeighborChanged: (e) => say(name + " neighbor", at(e.block), e.getChanges().map((c) => [c.direction, c.previousPermutation.type.id, c.blockPermutation.type.id])),
            onRedstoneUpdate: (e) => say(name + " redstone", at(e.block), e.previousPowerLevel, e.powerLevel),
            onNamedTick: (e) => say(name + " named", at(e.block), e.name),
            onTick: (e) => say(name + " tick", at(e.block)),
        };
        if (name === "battery") hooks.onPlayerInteract = (e) => say(name + " interact", at(e.block), e.face);
        blockComponentRegistry.registerCustomComponent(`quality_of_life:${name}`, hooks);
    }
});
