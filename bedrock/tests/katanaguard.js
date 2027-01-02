import { Difficulty, Direction, EnchantmentType, EntityDamageCause as Cause, EquipmentSlot, GameMode, InputPermissionCategory, ItemStack, system, world } from "@minecraft/server";
import { test } from "./harness.js";

const M = "minecraft:", Q = "quality_of_life:", KATANA = `${Q}katana`, DASH = `${Q}dash_katana`, COOLDOWN = "quality_of_life_katana";
const TICKS = 50, REST = 300;
const round = (n) => Math.round(n * 100) / 100;
const { Mainhand, Offhand } = EquipmentSlot;
const handOf = (player, slot = Mainhand) => player.getComponent("minecraft:equippable").getEquipment(slot);
/** How far each of the two is worn out. The item has to stay there as long as one reads it. @param {any} player */
const wearOf = (player) => [Mainhand, Offhand].map((slot) => {
    const katana = handOf(player, slot);
    return katana?.getComponent("minecraft:durability")?.damage;
});
const healthOf = (e) => e.getComponent("minecraft:health");
const lossOf = (e) => round(healthOf(e).effectiveMax - healthOf(e).currentValue);
const hungerOf = (player) => player.getComponent("minecraft:player.hunger");
const foodOf = (player) => hungerOf(player).currentValue;
const same = (t, value, expected, message) => t.equal(JSON.stringify(value), JSON.stringify(expected), message);

/** A katana that is worn out so far, with or without an enchantment. */
function made(damage = 0, enchantment = "", level = 0, type = KATANA) {
    const stack = new ItemStack(type);
    if (damage) stack.getComponent("minecraft:durability").damage = damage;
    if (enchantment) stack.getComponent("minecraft:enchantable").addEnchantment({ type: new EnchantmentType(enchantment), level });
    return stack;
}
const dashing = () => made(0, "", 0, DASH);
/** @param {any} player @param {any[]} hands what is in them, or else two new katanas */
function arm(player, ...hands) {
    const [main, off] = hands.length ? hands : [made(), made()];
    player.getComponent("minecraft:inventory").container.setItem(player.selectedSlotIndex, main);
    player.getComponent("minecraft:equippable").setEquipment(Offhand, off);
}

/** What the add-on says about somebody. */
const answers = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life_test:guard") return;
    const answer = JSON.parse(message);
    answers.set(answer.player, answer);
});
async function look(t, player) {
    answers.delete(player.id);
    player.runCommand("scriptevent quality_of_life:guard_look");
    await t.until(() => answers.has(player.id), 10, "an answer about the guard");
    return answers.get(player.id);
}
const rest = (player, ticks) => player.runCommand(`scriptevent quality_of_life:guard_rest ${ticks}`);
/** Uses the katana. Simulated players can't do that right after a click, and real ones can. */
const use = (player) => player.runCommand("scriptevent quality_of_life:guard_use");

/** How many a shove has moved, for whoever did it. The sound comes if it is more than none. @type {Map<string, number>} */
const shoved = new Map();
system.afterEvents.scriptEventReceive.subscribe(({ id, message }) => {
    if (id !== "quality_of_life_test:shove") return;
    const { player, moved } = JSON.parse(message);
    shoved.set(player, moved);
});

/** Somebody with two katanas who looks to +z, fed and healthy. */
async function fighter(t, { x = 0, z = 0, mode = GameMode.Survival } = {}) {
    const player = t.player(x, 0, z, { mode });
    await t.wait(12);
    arm(player);
    player.addEffect("saturation", 1, { amplifier: 20, showParticles: false });
    player.teleport(t.at(x + 0.5, 0, z + 0.5), { rotation: { x: 0, y: 0 } });
    await t.wait(3);
    return player;
}
/** Everything as at the beginning, and they use the katanas. @param {any} t @param {any} player @param {{main?: any, off?: any, food?: number, before?: () => any}} [options] before: what happens right before they do */
async function useThem(t, player, { main = made(), off = made(), food = 20, before = () => {} } = {}) {
    if (await isOn(t, player)) {
        player.selectedSlotIndex = 8;
        await t.wait(2);
        player.selectedSlotIndex = 0;
        await t.wait(1);
    }
    rest(player, 0);
    for (const { typeId } of player.getEffects()) if (!/resistance|health_boost/.test(typeId)) player.removeEffect(typeId);
    player.extinguishFire();
    healthOf(player).resetToMaxValue();
    hungerOf(player).setCurrentValue(food);
    player.teleport(player.location, { rotation: { x: 0, y: 0 } });
    arm(player, main, off);
    // Somebody who was just hurt isn't hurt by everything
    await t.wait(12);
    await before();
    player.useItemInSlot(player.selectedSlotIndex);
    await t.wait(1);
}
/** The same, and the katanas are crossed after that. @param {any} t @param {any} player @param {{main?: any, off?: any, food?: number}} [options] */
async function cross(t, player, options) {
    await useThem(t, player, options);
    t.ok((await look(t, player)).guards, "the katanas aren't crossed");
}
const isOn = async (t, player) => (await look(t, player)).guards;
/** Nobody rides a foal, and one in five is one. After its event a zombified piglin is what one in 130 is: no monster for the game. */
const EVENTS = { zombie_pigman: "minecraft:on_calm", horse: "minecraft:spawn_adult", llama: "minecraft:spawn_adult", skeleton_horse: "minecraft:spring_trap" };
/** Somebody who stands there and does nothing by themselves. */
function still(t, type, x, z) {
    const mob = t.spawn(type.includes(":") ? type : M + type, x, 0, z, EVENTS[type] && { spawnEvent: EVENTS[type] });
    mob.addEffect("slowness", 20000, { amplifier: 250, showParticles: false });
    mob.addEffect("weakness", 20000, { amplifier: 250, showParticles: false });
    return mob;
}
/** What a hit costs: health, food and how much each katana wears out. */
const costs = (player) => [lossOf(player), 20 - foodOf(player), ...wearOf(player)];
const hit = (player, damage, cause, by) => player.applyDamage(damage, { cause, damagingEntity: by });

test("crossing them, half a minute of it", async (t) => {
    const player = await fighter(t);
    player.useItemInSlot(0);
    const start = system.currentTick;
    await t.wait(1);
    t.ok(await isOn(t, player), "not at once");
    await t.wait(20);
    player.useItemInSlot(0);
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
    const end = system.currentTick;
    t.near(end - start, TICKS, 2, "how long it lasts");
    t.near(player.getItemCooldown(COOLDOWN), REST, 2, "how long the katanas rest");
    same(t, costs(player), [0, 0, 0, 0], "what it cost without a hit");
    t.near((await look(t, player)).rests, REST, 4, "how long the player rests");
    await t.wait(155);
    // In the air the game itself says no to an item that rests, so it is only heard at a block
    player.useItemInSlot(0);
    await t.wait(2);
    t.ok(!(await isOn(t, player)), "it starts while they rest");
    // Simulated players need a moment until they can use something again
    t.set(0, 0, 2, "minecraft:stone");
    await t.wait(10);
    t.log("used on stone while they rest", player.useItemInSlotOnBlock(0, t.at(0, 0, 2)));
    await t.wait(3);
    const { guards, says } = await look(t, player);
    t.log("after", system.currentTick - end, "ticks it says", says);
    t.ok(!guards, "it starts at a block while they rest");
    t.ok(/^rests [67]$/.test(says), `it says ${says}`);
    await t.until(() => player.getItemCooldown(COOLDOWN) === 0, 200, "the katanas are ready again");
    t.near(system.currentTick - end, REST, 2, "the recharge");
    await t.wait(2);
    player.useItemInSlot(0);
    await t.wait(1);
    t.ok(await isOn(t, player), "it doesn't start again");
}, { ticks: 900 });

test("what else one can hold", async (t) => {
    const player = await fighter(t), none = undefined;
    for (const [name, main, off] of [["one katana", made(), none], ["only in the other hand", none, made()], ["with a shield", made(), new ItemStack("minecraft:shield")], ["a sword and a katana", new ItemStack("minecraft:iron_sword"), made()], ["a katana and a totem", made(), new ItemStack("minecraft:totem_of_undying")]]) {
        arm(player, main, off);
        await t.wait(2);
        player.useItemInSlot(0);
        await t.wait(2);
        const { guards, says } = await look(t, player);
        t.ok(!guards, name);
        t.equal(says, undefined, `what it says with ${name}`);
        t.equal(player.getItemCooldown(COOLDOWN), 0, `the recharge with ${name}`);
    }
    // The shield of the game works as always beside one katana
    const husk = still(t, "husk", 0, 2);
    arm(player, made(), new ItemStack("minecraft:shield"));
    player.isSneaking = true;
    await t.wait(20);
    hit(player, 5, Cause.entityAttack, husk);
    await t.wait(2);
    t.log("with a shield", costs(player));
    t.equal(lossOf(player), 0, "the shield of the game stops it");
});

test("which two can be crossed", async (t) => {
    const player = await fighter(t), cow = still(t, "cow", 0, 2);
    cow.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    t.set(4, 0, 1, "minecraft:chest");
    t.set(4, 0, 2, "minecraft:stone");
    for (const [name, main, off, does] of /** @type {[string, () => any, () => any, string][]} */ ([["two Slash Katanas", made, made, "block"], ["two Dash Katanas", dashing, dashing, "dash"], ["a Slash and a Dash Katana", made, dashing, ""], ["a Dash and a Slash Katana", dashing, made, ""]])) {
        // Any two cut
        const losses = [];
        player.runCommand("scriptevent quality_of_life:katana_next 0");
        arm(player, main(), off());
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        for (let i = 0; i < 3; i++) {
            cow.teleport(t.at(0.5, 0, 2.5));
            await t.wait(12);
            healthOf(cow).resetToMaxValue();
            player.lookAtEntity(cow);
            player.attackEntity(cow);
            await t.wait(9);
            losses.push(lossOf(cow));
        }
        same(t, losses, [7, 14, 21], `three clicks with ${name}`);
        cow.teleport(t.at(0.5, 0, -9.5));
        for (const where of ["in the air", "at a block", "at a chest", "in the air again"]) {
            rest(player, 0);
            player.runCommand("scriptevent quality_of_life:dash_rest 0");
            arm(player, main(), off());
            hungerOf(player).setCurrentValue(20);
            const from = { x: where.includes("block") || where.includes("chest") ? 2.5 : 0.5, z: where.includes("chest") ? 1.5 : 2.5 };
            player.teleport(t.at(from.x, 0, from.z), { rotation: { x: 0, y: from.x > 1 ? -90 : 0 } });
            await t.wait(12);
            const used = where.startsWith("in") ? player.useItemInSlot(0) : player.useItemInSlotOnBlock(0, t.at(4, 0, where.includes("chest") ? 1 : 2));
            await t.wait(3);
            const { guards, says } = await look(t, player), waits = [COOLDOWN, "quality_of_life_dash_katana"].map((kind) => player.getItemCooldown(kind));
            await t.wait(14);
            const far = round(flat(t.relative(player.location), from)), paid = [20 - foodOf(player), ...wearOf(player)], starts = !where.includes("chest");
            t.log(name, where, { used, guards, says, far, paid, waits });
            t.equal(guards, starts && does === "block", `whether ${name} block ${where}`);
            if (where.startsWith("in")) t.near(far, does === "dash" ? 7 : 0, 0.4, `how far one gets with ${name} ${where}`);
            else t.equal(paid[0], Number(starts && does === "dash"), `what it costs with ${name} ${where}`);
            t.equal(says, starts && !does ? "same" : undefined, `what it says with ${name} ${where}`);
            if (!does || !starts) same(t, [paid, waits], [[0, 0, 0], [0, 0]], `what ${name} cost ${where}`);
            player.selectedSlotIndex = 8;
            await t.wait(3);
            player.selectedSlotIndex = 0;
        }
    }
}, { ticks: 1500 });

test("what goes first", async (t) => {
    const player = await fighter(t);
    for (const [type, states, starts] of /** @type {[string, any, boolean][]} */ ([["stone", {}, true], ["grass_block", {}, true], ["chest", {}, false], ["lever", {}, false], ["stone_button", { facing_direction: 1 }, false], ["wooden_door", {}, false], ["wooden_button", { facing_direction: 1 }, false], ["iron_door", {}, true], [`${Q}battery`, {}, false]])) {
        rest(player, 0);
        t.set(0, 0, 2, type.includes(":") ? type : M + type, states);
        await t.wait(3);
        const used = player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
        await t.wait(4);
        const guards = await isOn(t, player);
        t.log(type, { used, guards });
        t.equal(guards, starts, `whether it starts at ${type}`);
        player.selectedSlotIndex = 1;
        await t.wait(2);
        player.selectedSlotIndex = 0;
        t.set(0, 0, 2, "minecraft:air");
    }
    // A chest doesn't open while somebody sneaks
    rest(player, 0);
    t.set(0, 0, 2, "minecraft:chest");
    player.isSneaking = true;
    await t.wait(3);
    player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
    await t.wait(4);
    t.log("a chest while sneaking", await isOn(t, player));
}, { ticks: 900 });

test("on a touch screen only the button counts", async (t) => {
    const player = await fighter(t), seen = [];
    const hooks = [world.beforeEvents.itemUse.subscribe(({ source }) => { if (source.id === player.id) seen.push("use"); }), world.beforeEvents.playerInteractWithBlock.subscribe((event) => { if (event.player.id === player.id) seen.push("block"); })];
    t.cleanup.push(() => world.beforeEvents.itemUse.unsubscribe(hooks[0]), () => world.beforeEvents.playerInteractWithBlock.unsubscribe(hooks[1]));
    t.set(0, 0, 2, "minecraft:grass_block");
    await t.wait(3);
    // With a mouse a click on the ground does it
    player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
    await t.wait(4);
    t.log("a click on the ground", seen.splice(0));
    t.ok(await isOn(t, player), "a click on the ground doesn't do it");
    player.selectedSlotIndex = 8;
    await t.wait(2);
    player.selectedSlotIndex = 0;
    rest(player, 0);
    system.sendScriptEvent("quality_of_life:coffee_touch", JSON.stringify({ player: player.name }));
    for (const [katanas, off] of /** @type {[string, any][]} */ ([["two", made()], ["one", undefined], ["one of each", dashing()]])) {
        arm(player, made(), off);
        for (let i = 0; i < 3; i++) {
            await t.wait(10);
            player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
            await t.wait(1);
            // If the game also says that the same tap used the katana
            use(player);
            await t.wait(3);
            const { guards, says } = await look(t, player);
            t.log("a tap on the ground with", katanas, seen.splice(0), { guards, says });
            t.ok(!guards, "a tap on the ground starts it");
            t.equal(says, undefined, `what it says after a tap with ${katanas}`);
            t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge after a tap");
        }
        await t.wait(10);
        player.useItemInSlot(0);
        await t.wait(2);
        const { guards, says } = await look(t, player);
        t.equal(guards, katanas === "two", `whether the button does it with ${katanas}`);
        t.equal(says, katanas === "two" ? undefined : "same", `what the button says with ${katanas}`);
        if (guards) {
            player.selectedSlotIndex = 8;
            await t.wait(2);
            player.selectedSlotIndex = 0;
            rest(player, 0);
        }
    }
    // The button also works right after a tap
    arm(player);
    await t.wait(10);
    player.useItemInSlotOnBlock(0, t.at(0, 0, 2));
    await t.wait(4);
    use(player);
    await t.wait(1);
    t.ok(await isOn(t, player), "the button doesn't do it after a tap");
});

test("a click on somebody", async (t) => {
    const player = await fighter(t), other = t.player(3, 0, 2, { mode: GameMode.Survival });
    await t.wait(10);
    /** Who it is, whether it starts, and what happens to them before. @type {[string, boolean, ((mob: any) => void)?][]} */
    const cases = [["villager_v2", false], ["wandering_trader", false], [`${Q}barista`, false], ["horse", false], ["boat", false], ["chest_boat", false], ["minecart", false], ["chest_minecart", false], ["hopper_minecart", false], ["armor_stand", false], ["allay", false], ["llama", false],
        ["pig", false, (pig) => pig.triggerEvent("minecraft:on_saddled")], ["wolf", false, (wolf) => wolf.getComponent("minecraft:tameable").tame(player)], ["goat", false, (goat) => goat.getComponent("minecraft:tameable").tame(player)], ["cow", false, (cow) => cow.getComponent("minecraft:leashable").leashTo(player)],
        ["husk", true], ["zombie", true], ["spider", true], ["ravager", true], ["skeleton", true], ["warden", true], [`${Q}graze`, true], ["cow", true], ["chicken", true], ["pig", true], ["wolf", true], ["goat", true], ["iron_golem", true], ["player", true]];
    const wrong = [];
    for (const [type, starts, before] of cases) {
        rest(player, 0);
        const mob = type === "player" ? other : still(t, type, 0, 2);
        await t.wait(2);
        before?.(mob);
        await t.wait(2);
        arm(player);
        player.runCommand(`scriptevent quality_of_life:guard_click ${mob.id}`);
        await t.wait(1);
        const wantsSeat = mob.getComponent("minecraft:rideable")?.getFamilyTypes();
        // The same click can also use the katana, and that changes nothing
        if (!starts) player.runCommand("scriptevent quality_of_life:guard_use");
        await t.wait(2);
        const guards = await isOn(t, player);
        t.log(type, before ? "(tame, saddled or tied up)" : "", { guards, wantsSeat });
        if (guards !== starts) wrong.push(type);
        if (mob !== other) mob.remove();
        player.selectedSlotIndex = 1;
        await t.wait(12);
        player.selectedSlotIndex = 0;
    }
    t.equal(wrong.join(), "", "where it goes wrong");
}, { ticks: 1500 });

/** Everything that the game knows, and whether a shield stops it. */
const CAUSES = {
    entityAttack: true, projectile: true, entityExplosion: true, blockExplosion: true, ramAttack: true, maceSmash: true, fireworks: true,
    anvil: false, campfire: false, contact: false, drowning: false, fall: false, fallingBlock: false, fire: false, fireTick: false, flyIntoWall: false, freezing: false, lava: false, lightning: false, magic: false, magma: false,
    override: false, piston: false, sonicBoom: false, soulCampfire: false, stalactite: false, stalagmite: false, starve: false, suffocation: false, temperature: false, thorns: false, void: false, wither: false,
};
test("everything that hurts", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    await cross(t, player);
    for (const [cause, stopped] of Object.entries(CAUSES)) {
        if (!(cause in Cause)) { t.log("there is no", cause); continue; }
        await cross(t, player);
        healthOf(player).resetToMaxValue();
        husk.teleport(t.at(0.5, 0, 2.5));
        try {
            hit(player, 4, cause, husk);
        } catch { t.log("a script can't hurt anybody with", cause); continue; }
        await t.wait(2);
        const lost = lossOf(player), paid = costs(player).slice(1);
        if (stopped) same(t, [lost, ...paid], [0, 1, 2, 2], `${cause} from the front`);
        else if (lost === 0) t.log(cause, "does nothing at all to them");
        if (!stopped) same(t, paid, [0, 0, 0], `what ${cause} costs`);
    }
    for (const cause of Object.values(Cause)) if (!(cause in CAUSES)) t.log("another one:", cause);
}, { ticks: 3000 });

test("only from the front", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    for (const [angle, stopped] of [[0, true], [45, true], [85, true], [-85, true], [95, false], [-95, false], [135, false], [180, false]]) {
        await cross(t, player);
        const way = Number(angle) * Math.PI / 180;
        husk.teleport({ x: player.location.x - Math.sin(way) * 2, y: player.location.y, z: player.location.z + Math.cos(way) * 2 });
        hit(player, 4, Cause.entityAttack, husk);
        await t.wait(2);
        same(t, costs(player), stopped ? [0, 1, 2, 2] : [4, 0, 0, 0], `from ${angle} degrees`);
    }
    // Where they look counts, also up and down, and also if they turn meanwhile
    for (const [pitch, yaw, stopped] of [[-89, 0, true], [89, 0, true], [0, 180, false], [0, 90, true]]) {
        await cross(t, player);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: pitch, y: yaw } });
        await t.wait(1);
        husk.teleport(t.at(0.4, 0, 2.5));
        const view = player.getRotation(), { guards } = await look(t, player);
        hit(player, 4, Cause.entityAttack, husk);
        await t.wait(2);
        t.log("looking", view, guards, t.relative(husk.location), t.relative(player.location), costs(player));
        if (yaw !== 90) t.equal(lossOf(player) === 0, stopped, `looking ${pitch} ${yaw}`);
    }
}, { ticks: 1500 });

test("what each hit costs", async (t) => {
    const player = await fighter(t), husks = [-1, 0, 1, 2, -2, 3].map((x) => still(t, "husk", x, 3)), [husk] = husks;
    await cross(t, player);
    hit(player, 9.5, Cause.entityAttack, husk);
    await t.wait(2);
    same(t, costs(player), [0, 1, 2, 2], "a hit with 9.5");
    hit(player, 10, Cause.entityAttack, husks[1]);
    await t.wait(2);
    same(t, costs(player), [0, 4, 8, 8], "and one with 10");
    hit(player, 30, Cause.entityAttack, husks[2]);
    await t.wait(2);
    same(t, costs(player), [0, 6, 14, 14], "and one with 30: no more food than 6");
    hit(player, 30, Cause.entityAttack, husks[3]);
    await t.wait(2);
    same(t, costs(player), [0, 6, 20, 20], "and another one");
    // Several in one tick are all stopped
    await cross(t, player);
    for (const one of husks.slice(0, 4)) hit(player, 3, Cause.entityAttack, one);
    await t.wait(2);
    same(t, costs(player), [0, 4, 8, 8], "four in one tick");
    // Whoever hits again and again only counts twice in a second, as it would hurt
    await cross(t, player);
    for (let i = 0; i < 20; i++) {
        hit(player, 3, Cause.entityAttack, husk);
        await t.wait(1);
    }
    await t.wait(2);
    same(t, costs(player), [0, 2, 4, 4], "the same one in each of 20 ticks");
    // It is hidden nowhere: the saturation is full and stays so
    await cross(t, player);
    const saturation = player.getComponent("minecraft:player.saturation");
    saturation.setCurrentValue(10);
    hit(player, 3, Cause.entityAttack, husk);
    await t.wait(2);
    t.equal(foodOf(player), 19, "food with saturation");
    t.equal(saturation.currentValue, 10, "the saturation");
    // The armor doesn't make it cheaper
    for (const [slot, piece] of [["Head", "helmet"], ["Chest", "chestplate"], ["Legs", "leggings"], ["Feet", "boots"]]) t.wear(player, slot, `minecraft:netherite_${piece}`);
    for (const [damage, food] of [[9, 1], [11, 3]]) {
        await cross(t, player);
        hit(player, damage, Cause.entityAttack, husk);
        await t.wait(2);
        t.equal(20 - foodOf(player), food, `food for ${damage} with netherite armor`);
    }
    for (const slot of ["Head", "Chest", "Legs", "Feet"]) player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot[slot], undefined);
    // Unbreaking
    let worn = 0;
    for (let i = 0; i < 6; i++) {
        await cross(t, player, { main: made(0, "unbreaking", 3), off: made(0, "unbreaking", 3) });
        for (const one of husks) hit(player, 20, Cause.entityAttack, one);
        await t.wait(2);
        worn += wearOf(player)[0] + wearOf(player)[1];
    }
    t.log("with Unbreaking III it is worn by", worn, "instead of", 6 * 6 * 6 * 2);
    t.near(worn / (6 * 6 * 6 * 2), 0.25, 0.1, "how much Unbreaking III leaves");
}, { ticks: 3000 });

test("with little food and with none", async (t) => {
    const player = await fighter(t), husks = [-1, 0, 1].map((x) => still(t, "husk", x, 3));
    const saturation = player.getComponent("minecraft:player.saturation");
    saturation.setCurrentValue(0);
    await cross(t, player, { food: 1 });
    saturation.setCurrentValue(0);
    for (const one of husks) hit(player, 3, Cause.entityAttack, one);
    await t.wait(2);
    t.equal(foodOf(player), 0, "the last food");
    t.equal(lossOf(player), 0, "it still stops everything without food");
    same(t, wearOf(player), [6, 6], "the katanas");
    rest(player, 0);
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
    rest(player, 0);
    await t.wait(3);
    player.useItemInSlot(0);
    await t.wait(2);
    const { guards, says } = await look(t, player);
    t.ok(!guards, "it starts without food");
    t.equal(says, "hungry", "what it says then");
    t.equal(player.getItemCooldown(COOLDOWN), 0, "the recharge then");
});

test("without hunger and wear: creative and peaceful", async (t) => {
    const builder = await fighter(t, { mode: GameMode.Creative }), player = await fighter(t, { x: 10 }), husk = still(t, "husk", 0, 2);
    builder.useItemInSlot(0);
    await t.wait(1);
    t.ok(await isOn(t, builder), "not in creative mode");
    hit(builder, 5, Cause.entityAttack, husk);
    await t.wait(2);
    same(t, wearOf(builder), [0, 0], "the katanas in creative mode");
    const before = world.getDifficulty();
    t.cleanup.push(() => world.setDifficulty(before));
    world.setDifficulty(Difficulty.Peaceful);
    await t.wait(2);
    await cross(t, player, { food: 10 });
    const food = foodOf(player);
    builder.teleport(t.at(10.5, 0, 2.5));
    await t.wait(1);
    // Mobs do nothing to anybody in peaceful, but other players do
    hit(player, 5, Cause.entityAttack, builder);
    await t.wait(2);
    t.log("in peaceful", lossOf(player), food, foodOf(player), wearOf(player));
    t.ok(foodOf(player) >= food, "food in peaceful");
    same(t, wearOf(player), [2, 2], "the katanas in peaceful");
}, { alone: true });

test("when a katana breaks", async (t) => {
    const player = await fighter(t), husks = [-1, 0, 1].map((x) => still(t, "husk", x, 3));
    for (const [main, off, left] of [[made(249), made(), [undefined, 2]], [made(), made(249), [2, undefined]], [made(249), made(249), [undefined, undefined]]]) {
        await cross(t, player, { main, off });
        hit(player, 5, Cause.entityAttack, husks[0]);
        await t.wait(2);
        t.equal(lossOf(player), 0, "the hit that broke it is stopped");
        same(t, wearOf(player), left, "what is left of them");
        t.ok(!(await isOn(t, player)), "it goes on with one katana");
        t.near(player.getItemCooldown(COOLDOWN), REST, 5, "the recharge");
        hit(player, 5, Cause.entityAttack, husks[1]);
        await t.wait(2);
        t.equal(lossOf(player), 5, "the next hit isn't");
    }
});

test("an axe", async (t) => {
    const player = await fighter(t), other = t.player(0, 0, 2, { mode: GameMode.Survival });
    await t.wait(15);
    for (const [item, ends] of [["minecraft:iron_sword", false], ["minecraft:iron_axe", true], ["minecraft:netherite_axe", true], ["minecraft:iron_pickaxe", false]]) {
        t.hold(other, item);
        await cross(t, player);
        other.teleport(t.at(0.5, 0, 2.5));
        other.lookAtEntity(player);
        await t.wait(2);
        const answer = other.attackEntity(player);
        await t.wait(3);
        t.log(item, { answer, cost: costs(player) });
        same(t, costs(player), [0, 1, 2, 2], `a hit with ${item}`);
        t.equal(!(await isOn(t, player)), ends, `whether ${item} ends it`);
        if (ends) t.near(player.getItemCooldown(COOLDOWN), REST, 6, "the recharge after an axe");
    }
    const vindicator = still(t, "vindicator", 2, 2);
    await cross(t, player);
    hit(player, 13, Cause.entityAttack, vindicator);
    await t.wait(2);
    same(t, costs(player), [0, 3, 6, 6], "a vindicator");
    t.ok(!(await isOn(t, player)), "a vindicator doesn't end it");
}, { ticks: 900 });

test("they can't do anything else", async (t) => {
    const player = await fighter(t), cow = still(t, "cow", 0, 2);
    t.set(2, 0, 1, "minecraft:dirt");
    t.set(-2, 0, 1, "minecraft:chest");
    t.set(-2, 1, 1, "minecraft:air");
    t.set(-2, 0, 2, "minecraft:stone");
    t.set(-2, 1, 2, "minecraft:lever", { lever_direction: "up_north_south" });
    await cross(t, player);
    player.lookAtEntity(cow);
    await t.wait(1);
    player.attackEntity(cow);
    await t.wait(2);
    t.equal(lossOf(cow), 0, "they hit somebody");
    same(t, wearOf(player), [0, 0], "the katanas wear out from a hit that does nothing");
    player.breakBlock(t.at(2, 0, 1), Direction.Up);
    // Only this one tells the scripts about it, and the other one doesn't
    await t.wait(10);
    player.useItemInSlotOnBlock(0, t.at(-2, 1, 2));
    await t.wait(18);
    t.equal(t.block(-2, 1, 2).permutation.getState("open_bit"), false, "the lever");
    t.equal(t.block(2, 0, 1).typeId, "minecraft:dirt", "the block that they dig");
    t.ok(await isOn(t, player), "something ended it");
    player.stopBreakingBlock();
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
    // The recharge has nothing to do with attacking
    player.lookAtEntity(cow);
    await t.wait(2);
    player.attackEntity(cow);
    await t.wait(2);
    t.equal(lossOf(cow), 7, "a hit afterwards");
    player.interactWithBlock(t.at(-2, 1, 2));
    await t.wait(2);
    t.equal(t.block(-2, 1, 2).permutation.getState("open_bit"), true, "the lever afterwards");
    player.breakBlock(t.at(2, 0, 1), Direction.Up);
    await t.until(() => t.block(2, 0, 1).typeId === "minecraft:air", 60, "they can dig again");
    await t.wait(3);
});

test("doors and levers while they rest", async (t) => {
    const player = await fighter(t), seen = [];
    const hook = world.beforeEvents.playerInteractWithBlock.subscribe(({ player: one, block, isFirstEvent }) => { if (one.id === player.id) seen.push(`${block.typeId.replace(M, "")} ${isFirstEvent}`); });
    t.cleanup.push(() => world.beforeEvents.playerInteractWithBlock.unsubscribe(hook));
    t.set(0, 0, 2, "minecraft:stone");
    t.set(0, 1, 2, "minecraft:lever", { lever_direction: "up_north_south" });
    t.set(1, 0, 2, "minecraft:stone");
    await t.wait(3);
    const isOpen = () => t.block(0, 1, 2).permutation.getState("open_bit");
    for (const ticks of [0, 200]) for (const way of ["useItemInSlotOnBlock", "interactWithBlock"]) {
        rest(player, ticks);
        await t.wait(8);
        const before = isOpen();
        seen.length = 0;
        const answer = way === "interactWithBlock" ? player.interactWithBlock(t.at(0, 1, 2)) : player.useItemInSlotOnBlock(0, t.at(0, 1, 2));
        await t.wait(10);
        const turned = isOpen() !== before, guards = await isOn(t, player);
        const stone = way === "interactWithBlock" ? player.interactWithBlock(t.at(1, 0, 2)) : player.useItemInSlotOnBlock(0, t.at(1, 0, 2));
        await t.wait(3);
        t.log(ticks ? "resting" : "ready", way, { answer, turned, guards, stone, seen }, await look(t, player));
        if (await isOn(t, player)) {
            player.selectedSlotIndex = 8;
            await t.wait(2);
            player.selectedSlotIndex = 0;
        }
        if (way === "interactWithBlock") t.ok(turned, `a lever doesn't work while the katanas are ${ticks ? "resting" : "ready"}`);
    }
});

test("a click right before it", async (t) => {
    const player = await fighter(t), cow = still(t, "cow", 0, 2), next = (step) => player.runCommand(`scriptevent quality_of_life:katana_next ${step}`);
    cow.addEffect("health_boost", 20000, { amplifier: 9, showParticles: false });
    await t.wait(2);
    /** What the cow loses from a click and the cuts after it. */
    const click = async (then) => {
        healthOf(cow).resetToMaxValue();
        player.teleport(t.at(0.5, 0, 0.5));
        cow.teleport(t.at(0.5, 0, 2.5));
        player.lookAtEntity(cow);
        await t.wait(12);
        next(2);
        await t.wait(1);
        player.attackEntity(cow);
        await then?.();
        await t.wait(12);
        return lossOf(cow);
    };
    const whole = await click(), first = await click(async () => {
        await t.wait(1);
        // Simulated players can't do that right after a click, and real ones can
        player.runCommand("scriptevent quality_of_life:guard_use");
        await t.wait(1);
        t.ok(await isOn(t, player), "it doesn't start after a click");
    });
    t.log("a click does", whole, "and", first, "if they cross them then");
    t.ok(whole > 7, "the click alone has no cuts");
    t.equal(first, 7, "the cuts that were still to come");
}, { ticks: 400 });

test("as fast as always, but they can't run", async (t) => {
    const player = await fighter(t, { z: -14 }), movement = player.getComponent("minecraft:movement");
    const speed = async () => {
        const from = player.location.z;
        await t.wait(10);
        return round((player.location.z - from) / 10 * 1000) / 1000;
    };
    /** @param {boolean} runs @param {boolean} guards */
    const walk = async (runs, guards) => {
        rest(player, 0);
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        player.isSprinting = runs;
        await t.wait(3);
        player.moveRelative(0, 1, 1);
        await t.wait(10);
        if (guards) player.useItemInSlot(0);
        await t.wait(4);
        const made = { speed: await speed(), movement: round(movement.currentValue * 1000) / 1000, sprints: player.isSprinting };
        return made;
    };
    const walking = await walk(false, false), running = await walk(true, false);
    t.log("walking", walking, "running", running);
    for (const armor of [undefined, `${Q}swift_iron_chestplate`]) {
        if (armor) t.wear(player, "Chest", armor);
        await t.wait(10);
        const walks = await walk(false, false), runs = await walk(true, false), guards = await walk(true, true);
        // To the end, and some time longer
        await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        await t.wait(2);
        player.moveRelative(0, 1, 1);
        await t.wait(8);
        const after = await speed(), slow = await walk(false, true);
        await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        await t.wait(2);
        player.moveRelative(0, 1, 1);
        await t.wait(8);
        const end = await speed();
        t.log(armor ?? "no armor", { walks, runs, guards, after, slow, end });
        t.near(guards.speed, walks.speed, 0.012, "running while they are crossed");
        t.near(after, runs.speed, 0.012, "running on after the end");
        t.near(slow.speed, walks.speed, 0.012, "walking while they are crossed");
        t.near(end, walks.speed, 0.012, "walking after the end");
        // They stop running in the middle of it, and go on walking
        await walk(true, true);
        player.isSprinting = false;
        await t.wait(4);
        t.near(movement.currentValue, walks.movement, 0.0005, "the speed of somebody who stops running meanwhile");
        player.teleport(t.at(0.5, 0, -14.5), { rotation: { x: 0, y: 0 } });
        await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 60, "it ends");
        await t.wait(6);
        t.near(movement.currentValue, walks.movement, 0.0005, "and after the end");
    }
    player.stopMoving();
    player.getComponent("minecraft:equippable").setEquipment(EquipmentSlot.Chest, undefined);
    await t.wait(10);
    t.near(movement.currentValue, walking.movement, 0.0005, "the speed in the end");
}, { ticks: 3000 });

test("running jumps get them no further", async (t) => {
    const player = await fighter(t, { z: -14 });
    /** Jumps again and again, and tells how fast that is and how high. @param {boolean} runs @param {boolean} guards @param {boolean} [jumps] */
    const hop = async (runs, guards, jumps = true) => {
        rest(player, 0);
        player.stopMoving();
        player.teleport(t.at(0.5, 0, -16.5), { rotation: { x: 0, y: 0 } });
        player.isSprinting = runs;
        await t.wait(5);
        if (guards) player.useItemInSlot(0);
        await t.wait(1);
        player.moveRelative(0, 1, 1);
        await t.wait(1);
        let top = 0, from = player.location, steps = [];
        for (let i = 0; i < 46; i++) {
            if (jumps && player.isOnGround) player.jump();
            await t.wait(1);
            if (i === 5) from = player.location;
            top = Math.max(top, player.location.y - t.origin.y);
            steps.push(round(player.getVelocity().z));
        }
        if (guards) t.ok(await isOn(t, player), "it ended early");
        const speed = round((player.location.z - from.z) / 40 * 1000) / 1000, aside = round(player.location.x - t.at(0.5, 0, 0).x);
        if (guards) await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 20, "it ends");
        t.log(runs ? "running" : "walking", jumps ? "and jumping" : "", guards ? "with crossed katanas" : "", { speed, top: round(top), aside }, steps.slice(0, 30).join(" "));
        return { speed, top };
    };
    const walks = await hop(false, false, false), jumps = await hop(false, false), leaps = await hop(true, false), slow = await hop(false, true), held = await hop(true, true);
    t.ok(leaps.speed > walks.speed * 1.4, "running jumps are no faster here at all");
    t.near(slow.speed, jumps.speed, 0.012, "walking jumps with crossed katanas");
    t.ok(held.speed < walks.speed * 1.06 && held.speed > jumps.speed * 0.9, `running jumps with crossed katanas: ${held.speed}, and walking is ${walks.speed}`);
    t.near(held.top, jumps.top, 0.05, "how high they jump");
    player.stopMoving();
    player.isSprinting = false;
}, { ticks: 900 });

test("whoever is stunned", async (t) => {
    const player = await fighter(t), other = t.player(0, 0, -4, { mode: GameMode.Survival }), husk = still(t, "husk", 0, 2);
    await t.wait(15);
    t.hold(other, "minecraft:iron_sword");
    t.set(2, 0, -4, `${Q}tesla_coil`, { [`${Q}lit`]: true });
    await t.wait(3);
    other.useItemInSlotOnBlock(0, t.at(2, 0, -4));
    await t.wait(3);
    t.log("the sword", JSON.stringify(t.held(other).getRawLore()));
    await cross(t, player);
    await t.wait(5);
    other.teleport(t.at(0.5, 0, -1.2), { rotation: { x: 0, y: 0 } });
    husk.teleport(t.at(0.5, 0, 2.5));
    other.lookAtEntity(player);
    await t.wait(1);
    const from = husk.location;
    shoved.delete(player.id);
    t.ok(other.attackEntity(player), "the other one hits nobody");
    await t.wait(3);
    t.ok(lossOf(player) > 0, "a blow from behind is stopped");
    t.ok(!player.inputPermissions.isPermissionCategoryEnabled(InputPermissionCategory.Movement), "they aren't stunned");
    t.ok(!(await isOn(t, player)), "they go on blocking");
    t.near(player.getItemCooldown(COOLDOWN), REST, 6, "the recharge");
    await t.wait(50);
    t.ok(!shoved.has(player.id) && flat(husk.location, from) < 0.3, "and shove somebody");
});

test("what ends it", async (t) => {
    const player = await fighter(t), container = player.getComponent("minecraft:inventory").container, husk = still(t, "husk", 0, 2);
    const ways = {
        "another slot": () => void (player.selectedSlotIndex = 3),
        "a swap to another katana": () => { container.setItem(4, made()); player.selectedSlotIndex = 4; },
        "a swap to a Dash Katana": () => { container.setItem(4, dashing()); player.selectedSlotIndex = 4; },
        "a Dash Katana in the main hand": () => container.setItem(0, dashing()),
        "a Dash Katana in the other hand": () => player.getComponent("minecraft:equippable").setEquipment(Offhand, dashing()),
        "two Dash Katanas": () => arm(player, dashing(), dashing()),
        "nothing in the other hand": () => player.getComponent("minecraft:equippable").setEquipment(Offhand, undefined),
        "dropping it": () => void player.dropSelectedItem(),
        "sleeping soundly": undefined,
    };
    for (const [name, act] of Object.entries(ways)) {
        if (!act) continue;
        player.selectedSlotIndex = 0;
        await cross(t, player);
        await t.wait(8);
        act();
        await t.wait(2);
        t.ok(!(await isOn(t, player)), `${name} doesn't end it`);
        t.near(player.getItemCooldown(COOLDOWN), REST, 5, `the recharge after ${name}`);
        // It was in front of them, and isn't stopped any more
        hit(player, 4, Cause.entityAttack, husk);
        await t.wait(2);
        t.equal(lossOf(player), 4, `a hit after ${name}`);
        // New katanas are no way around it
        player.selectedSlotIndex = 0;
        arm(player);
        await t.wait(2);
        player.useItemInSlot(0);
        await t.wait(2);
        t.ok(!(await isOn(t, player)), `others start it again after ${name}`);
    }
}, { ticks: 1500 });

test("dying and other dimensions", async (t) => {
    const player = await fighter(t);
    await cross(t, player);
    await t.wait(5);
    player.applyDamage(1000, { cause: Cause.void });
    await t.until(() => healthOf(player).currentValue <= 0 || !player.isValid, 20, "they die");
    await t.wait(20);
    player.respawn();
    await t.wait(20);
    const back = await look(t, player);
    t.log("after death", back, "shown", player.getItemCooldown(COOLDOWN));
    t.ok(!back.guards, "it goes on after death");
    t.near(back.rests, REST - 42, 12, "the recharge after death");
    t.near(player.getItemCooldown(COOLDOWN), back.rests, 4, "what is shown of it");
    arm(player);
    await t.wait(3);
    player.teleport(t.at(0.5, 0, 0.5), { dimension: t.dimension });
    await t.wait(5);
    await cross(t, player);
    await t.wait(5);
    const end = world.getDimension("the_end");
    player.teleport({ x: 0.5, y: 100, z: 0.5 }, { dimension: end });
    await t.wait(40);
    const there = await look(t, player);
    t.log("in the end", there, "shown", player.getItemCooldown(COOLDOWN), player.dimension.id);
    t.ok(!there.guards, "it goes on in another dimension");
    t.near(there.rests, REST - 40, 8, "the recharge there");
    t.near(player.getItemCooldown(COOLDOWN), there.rests, 4, "what is shown of it there");
    player.teleport(t.at(0.5, 0, 0.5), { dimension: t.dimension });
    await t.wait(10);
    t.near((await look(t, player)).rests, REST - 52, 10, "the recharge back here");
}, { ticks: 900 });

// Simulated players who come back are somebody else for the game, so this only makes the add-on forget what it knows
test("as if they had left", async (t) => {
    const player = await fighter(t);
    await cross(t, player);
    await t.until(() => player.getItemCooldown(COOLDOWN) > 100, 70, "it ends");
    await t.wait(40);
    player.runCommand("scriptevent quality_of_life:guard_forget");
    player.startItemCooldown(COOLDOWN, 0);
    await t.wait(25);
    const { rests } = await look(t, player);
    t.near(rests, REST - 65, 25, "the recharge after coming back");
    t.near(player.getItemCooldown(COOLDOWN), rests, 3, "what is shown of it");
    player.useItemInSlot(0);
    await t.wait(2);
    t.ok(!(await isOn(t, player)), "it starts right after coming back");
    player.disconnect();
});

const flat = (a, b) => Math.hypot(a.x - b.x, a.z - b.z);
/** Nobody flies so far in a tick, in blocks. Endermen go away by themselves like that. */
const FAR_AWAY = 3;
/** Waits until the blades go down, and tells how far each of them gets within 20 ticks, and how high. Who flies can be on the way back by then. left: whether somebody went away by themselves before the shove or right after it. @param {any} t @param {any} player @param {any[]} mobs */
async function letDown(t, player, mobs, place = () => {}) {
    await t.wait(40);
    t.ok(await isOn(t, player), "it ended early");
    place();
    await t.wait(1);
    const from = mobs.map((mob) => mob.location), health = mobs.map((mob) => healthOf(mob)?.currentValue);
    const up = mobs.map(() => 0), far = mobs.map(() => 0), last = [...from], left = mobs.map(() => false);
    const watch = () => mobs.forEach((mob, n) => {
        if (!mob.isValid) return;
        left[n] ||= flat(mob.location, last[n]) > FAR_AWAY;
        last[n] = mob.location;
    });
    await t.until(() => {
        watch();
        return player.getItemCooldown(COOLDOWN) > 100;
    }, 15, "it ends");
    for (let i = 0; i < 20; i++) {
        await t.wait(1);
        // The shove looks one tick later how many it has moved
        if (i < 2) watch();
        mobs.forEach((mob, n) => {
            if (!mob.isValid) return;
            up[n] = Math.max(up[n], mob.location.y - from[n].y);
            far[n] = Math.max(far[n], flat(mob.location, from[n]));
        });
    }
    return mobs.map((mob, n) => mob.isValid ? { far: round(far[n]), up: round(up[n]), away: round(flat(mob.location, player.location) - flat(from[n], player.location)), lost: round((health[n] ?? 0) - (healthOf(mob)?.currentValue ?? 0)), left: left[n] } : { gone: true });
}
/** Several players far apart from each other, each with one of them in front. @param {any} t @param {[string, string, ((mob: any, player: any, t: any) => void)?][]} cases what, whether it is thrown "far", a "little" or "not", and what happens before */
async function each(t, cases) {
    t.fill(-40, 8, -6, 40, 8, 10, "minecraft:stone");
    const todo = [...cases];
    while (todo.length) {
        const some = todo.splice(0, 5), players = [];
        for (const n of some.keys()) players.push(t.players[n] ?? await fighter(t, { x: -32 + n * 16 }));
        for (const [n, player] of players.entries()) player.teleport(t.at(-31.5 + n * 16, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await Promise.all(players.map((player) => cross(t, player)));
        const mobs = some.map(([type], n) => still(t, type, -32 + n * 16, 9));
        await t.wait(2);
        for (const [n, [, , before]] of some.entries()) before?.(mobs[n], players[n], t);
        for (const player of players) shoved.delete(player.id);
        const moved = (await Promise.all(players.map((player, n) => letDown(t, player, [mobs[n]], () => mobs[n].isValid && mobs[n].teleport(t.at(-31.5 + n * 16, 0, 2.5)))))).map(([one]) => one);
        for (const [n, [type, how]] of some.entries()) t.log(type, how, moved[n], "moves", shoved.get(players[n].id));
        for (const [n, [type, how]] of some.entries()) {
            const { left, lost } = moved[n];
            // A bee flies, so now and then it goes up more than away
            const far = type === "bee" ? Math.hypot(moved[n].far, moved[n].up) : moved[n].far;
            // Once more, until it stays there
            if (left) {
                todo.push(some[n]);
                continue;
            }
            // Some also go away by themselves, and a spider that is just jumping at the player flies higher and not as far
            t.ok(how === "far" ? far >= (type === "spider" ? 2 : 2.5) && (far <= 6 || /^(enderman|bee|breeze)$/.test(type)) : how === "little" ? far < 2.5 : far < 0.3, `${type} should be thrown ${how}, and was ${far}`);
            // A wave can't breathe here
            t.ok(lost <= 0 || type === `${Q}wave`, `${type} lost ${lost}`);
            t.equal(shoved.get(players[n].id), Number(far > 0.3), `how many the shove moves with ${type}, so whether one hears it`);
        }
        for (const mob of mobs) if (mob.isValid) mob.remove();
    }
}
// Five at a time, and no hoglin together with a piglin, who hunts them
test("the shove at the end: monsters", (t) => each(t, [["husk", "far"], ["zombie", "far"], ["hoglin", "little"], ["spider", "far"], ["witch", "far"], ["pillager", "far"], ["enderman", "far"], ["piglin", "far"], ["skeleton", "far"], ["slime", "far"], ["creeper", "far"], ["vindicator", "far"], ["breeze", "far"], ["ravager", "little"], ["warden", "not"]]), { ticks: 1500 });
test("the shove at the end: the mobs of this add-on", (t) => each(t, [[`${Q}graze`, "far"], [`${Q}wave`, "far"], [`${Q}coal_gremlin`, "not"], [`${Q}ore_jock`, "little"], [`${Q}shroomlord`, "not"]]), { ticks: 900 });
const angry = (mob, player) => hit(player, 2, Cause.entityAttack, mob);
test("the shove at the end: whom it spares", (t) => each(t, [["cow", "not"], ["villager_v2", "not"], ["wandering_trader", "not"], [`${Q}barista`, "not"], ["snow_golem", "not"], ["wolf", "not"], ["iron_golem", "not"], ["armor_stand", "not"],
    ["wolf", "not", (mob, player) => mob.getComponent("minecraft:tameable").tame(player)], ["hoglin", "not", (mob, player) => mob.getComponent("minecraft:leashable").leashTo(player)], ["zombie_pigman", "far"],
    ["wolf", "far", angry], ["bee", "far", angry], ["iron_golem", "little", angry]]), { ticks: 1500 });

test("how far the shove gets", async (t) => {
    const player = await fighter(t);
    /** @param {number} angle @param {number} far */
    const at = (angle, far) => ({ x: player.location.x - Math.sin(angle * Math.PI / 180) * far, y: player.location.y, z: player.location.z + Math.cos(angle * Math.PI / 180) * far });
    // Nobody is in the way of somebody else
    const places = [[0, 4.2, true], [-35, 4.6, false], [45, 2, true], [85, 3.2, true], [-85, 3.2, true], [100, 2, false], [-100, 2, false], [180, 1.5, false], [-20, 1.2, true]];
    await cross(t, player);
    // A few young husks look for somebody to ride on, and fly along with them
    const husks = places.map(([angle, far]) => t.dimension.spawnEntity("minecraft:husk", at(Number(angle), Number(far)), { spawnEvent: "minecraft:as_adult" }));
    for (const husk of husks) for (const effect of ["slowness", "weakness"]) husk.addEffect(effect, 20000, { amplifier: 250, showParticles: false });
    const moved = await letDown(t, player, husks, () => husks.forEach((husk, n) => husk.teleport(at(Number(places[n][0]), Number(places[n][1])))));
    t.log("how far the husks flew", places.map(([angle, far], n) => [angle, far, moved[n]]));
    for (const [n, [angle, far, hits]] of places.entries()) t.equal(Number(moved[n].far) > 2, hits, `a husk at ${angle} degrees, ${far} blocks away`);
    t.near(Number(moved[0].away), 4, 1, "how far a husk flies");
    t.ok(moved.every(({ lost }) => !lost), "the shove hurts somebody");
    same(t, costs(player).slice(0, 2), [0, costs(player)[1]], "the player");
});

test("the shove and whoever rides", async (t) => {
    const player = await fighter(t), wrong = [];
    const baby = () => t.dimension.spawnEntity(`${M}zombie`, t.at(3.5, 0, 9.5), { spawnEvent: "minecraft:as_baby" });
    /** What carries whom, and whether both fly. @type {[string, () => any, boolean][]} */
    const cases = [["boat", () => still(t, "husk", 3, 9), false], ["minecart", () => still(t, "husk", 3, 9), false], ["minecart", () => still(t, "villager_v2", 3, 9), false], ["spider", baby, true], ["skeleton_horse", () => still(t, "skeleton", 3, 9), true]];
    for (const [type, make, flies] of cases) {
        await cross(t, player);
        const mount = still(t, type, 0, 9), rider = make();
        await t.wait(1);
        const sits = mount.getComponent("minecraft:rideable").addRider(rider);
        shoved.delete(player.id);
        const [moved] = await letDown(t, player, [mount], () => mount.teleport(t.at(0.5, 0, 2.5)));
        const goesOn = rider.getComponent("minecraft:riding")?.entityRidingOn?.id === mount.id;
        t.log(rider.typeId, "on", type, { sits, goesOn, moves: shoved.get(player.id) }, moved);
        if (!sits || !goesOn || (flies ? Number(moved.far) < 2.5 : Number(moved.far) > 0.3) || shoved.get(player.id) !== Number(flies)) wrong.push(`${rider.typeId} on ${type}`);
        for (const one of [mount, rider]) if (one.isValid) one.remove();
    }
    // A player isn't pushed off a horse
    const other = t.player(4, 0, 9, { mode: GameMode.Survival });
    await t.wait(20);
    await cross(t, player);
    const horse = still(t, "horse", 0, 9);
    horse.getComponent("minecraft:tamemount")?.tameToPlayer(false, other);
    await t.wait(1);
    const sits = horse.getComponent("minecraft:rideable").addRider(other);
    const [moved] = await letDown(t, player, [horse], () => horse.teleport(t.at(0.5, 0, 2.5)));
    t.log("a player on a horse", { sits, moves: shoved.get(player.id) }, moved);
    if (!sits || Number(moved.far) > 0.3 || shoved.get(player.id) !== 0) wrong.push("a player on a horse");
    t.equal(wrong.join(), "", "where it goes wrong");
}, { ticks: 900 });

test("walls, edges and many at once", async (t) => {
    const player = await fighter(t);
    await cross(t, player);
    t.fill(-3, 0, 2, 3, 3, 2, "minecraft:stone");
    const behind = still(t, "husk", 0, 3);
    const [wall] = await letDown(t, player, [behind]);
    t.log("behind a wall", wall);
    t.ok(Number(wall.far) < 0.3, "it goes through a wall");
    t.fill(-3, 0, 2, 3, 3, 2, "minecraft:air");
    behind.remove();
    // The edge of a tower
    t.fill(-4, 0, -4, 4, 5, 3, "minecraft:stone");
    player.teleport(t.at(0.5, 6, 0.5), { rotation: { x: 0, y: 0 } });
    await cross(t, player);
    const falls = t.spawn("minecraft:husk", 0, 6, 2);
    falls.addEffect("weakness", 2000, { amplifier: 250 });
    await letDown(t, player, [falls], () => falls.teleport(t.at(0.5, 6, 2.5)));
    await t.wait(20);
    t.log("from a tower", t.relative(falls.location));
    t.ok(t.relative(falls.location).y < 1, "it stays on the tower");
    falls.remove();
    t.fill(-4, 0, -4, 4, 5, 3, "minecraft:air");
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
    await cross(t, player);
    const crowd = Array.from({ length: 30 }, (_, i) => still(t, "husk", i % 5 - 2, 2 + Math.floor(i / 5) % 2));
    for (const one of crowd) one.addEffect("resistance", 2000, { amplifier: 10, showParticles: false });
    const moved = await letDown(t, player, crowd);
    const flew = moved.filter(({ away }) => Number(away) > 1).length;
    t.log("of 30 flew", flew, "on average", round(moved.reduce((sum, { away }) => sum + Number(away ?? 0), 0) / 30));
    t.ok(flew >= 27, `only ${flew} of 30 flew`);
}, { ticks: 900 });

test("no shove if something else ended it", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    const ways = {
        "another slot": () => void (player.selectedSlotIndex = 3),
        "a Dash Katana in the other hand": () => player.getComponent("minecraft:equippable").setEquipment(Offhand, dashing()),
        "a katana that breaks": () => hit(player, 5, Cause.entityAttack, still(t, "zombie", 2, 2)),
        "an axe": () => hit(player, 5, Cause.entityAttack, still(t, "vindicator", -2, 2)),
        "death": () => player.applyDamage(1000, { cause: Cause.void }),
    };
    for (const [name, act] of Object.entries(ways)) {
        player.selectedSlotIndex = 0;
        await cross(t, player, name.startsWith("a katana") ? { main: made(249) } : {});
        husk.teleport(t.at(0.5, 0, 2.5));
        await t.wait(5);
        const from = husk.location;
        act();
        await t.wait(15);
        t.ok(flat(husk.location, from) < 0.3, `${name} shoves somebody`);
        for (const mob of [...t.entities("minecraft:zombie"), ...t.entities("minecraft:vindicator")]) mob.remove();
    }
}, { ticks: 900 });

test("the shove in water, and players", async (t) => {
    const player = await fighter(t), other = t.player(0, 0, 2, { mode: GameMode.Survival });
    await t.wait(20);
    await cross(t, player);
    const [met] = await letDown(t, player, [other], () => other.teleport(t.at(0.5, 0, 2.5)));
    t.log("another player", met);
    t.ok(Number(met.far) > 2, "it does nothing to other players");
    t.equal(met.lost, 0, "what the other player lost");
    world.gameRules.pvp = false;
    t.cleanup.push(() => { world.gameRules.pvp = true; });
    await cross(t, player);
    const [spared] = await letDown(t, player, [other], () => other.teleport(t.at(0.5, 0, 2.5)));
    world.gameRules.pvp = true;
    t.ok(Number(spared.far) < 0.3, `without PvP a player flies ${spared.far}`);
    other.teleport(t.at(20.5, 0, 0.5));
    t.fill(-5, 0, -5, 5, 2, 7, "minecraft:water");
    await t.wait(20);
    await cross(t, player);
    const drowned = still(t, "drowned", 0, 2);
    const [wet] = await letDown(t, player, [drowned], () => drowned.teleport(t.at(0.5, 0, 2.5)));
    t.log("in water", wet);
    t.ok(Number(wet.far) > 0.7, "it does nothing in water");
    t.equal(t.block(0, 0, 3).typeId, "minecraft:water", "the water");
}, { alone: true });

// Real attackers

const BAD = /poison|wither|slowness|weakness|hunger|levitation|darkness|blindness/;
/** Somebody below a roof with a lot of health. */
async function brave(t) {
    t.fill(-16, 9, -16, 16, 9, 16, "minecraft:stone");
    const player = await fighter(t);
    player.addEffect("health_boost", 20000, { amplifier: 20, showParticles: false });
    await t.wait(2);
    return player;
}
const names = new Set();
world.beforeEvents.effectAdd.subscribe(({ effectType }) => {
    if (names.has(effectType)) return;
    names.add(effectType);
    console.info(`[TEST] note an effect is called ${effectType}`);
});
/** What got past the katanas of somebody although it came from the front, and what came from behind. @type {Map<string, {front: string[], behind: string[]}>} */
const passed = new Map();
/** Whether the last hit on somebody came from the front, which only the event before it still knows. @type {Map<string, boolean>} */
const ahead = new Map();
world.beforeEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingEntity: by, damagingProjectile: shot } }) => {
    if (!passed.has(hurtEntity.id)) return;
    const speed = shot?.isValid ? shot.getVelocity() : { x: 0, z: 0 };
    ahead.set(hurtEntity.id, Math.hypot(speed.x, speed.z) > 0.05 ? speed.z < 0 : !by?.isValid || by.location.z > hurtEntity.location.z);
});
/** When something last hurt somebody. @type {Map<string, number>} */
const hurtAt = new Map();
world.afterEvents.entityHurt.subscribe(({ hurtEntity, damage, damageSource: { cause } }) => {
    if (damage > 0) hurtAt.set(hurtEntity.id, system.currentTick);
    // No shield stops a sonic boom, or a fall into the hole that a wither made
    if (damage > 0 && cause !== Cause.sonicBoom && cause !== Cause.fall) passed.get(hurtEntity.id)?.[ahead.get(hurtEntity.id) ? "front" : "behind"].push(`${cause} ${round(damage)}`);
});
/** As if nothing had hit them yet. @param {any} player */
function clean(player) {
    player.extinguishFire();
    for (const { typeId } of player.getEffects()) if (BAD.test(typeId)) player.removeEffect(typeId);
    healthOf(player).resetToMaxValue();
    hungerOf(player).setCurrentValue(20);
}
/** Lets somebody attack until the katanas have stopped something, and tells how that was. @param {any} t @param {any} player @param {() => any} make @param {{rounds?: number, wait?: number}} [options] wait: how long before they cross them */
async function attacked(t, player, make, { rounds = 15, wait = 0 } = {}) {
    let mob;
    const list = { front: [], behind: [] };
    // It has to come from the front
    const place = () => {
        const { x, z } = mob?.isValid ? t.relative(mob.location) : { x: 0, z: 2 };
        if (z < 1 || z > 12 || Math.abs(x) > 4) mob.teleport(t.at(0.5, mob.location.y - t.origin.y, 3.5));
    };
    // Whatever hit them before that doesn't count, and neither does the fire around them or what flies there already
    const forget = () => {
        t.fill(-4, 0, -4, 4, 4, 6, "minecraft:air");
        for (const shot of t.dimension.getEntities({ location: player.location, maxDistance: 24 })) if (shot.hasComponent("minecraft:projectile")) shot.remove();
        place();
        clean(player);
    };
    // For half a second after a hit the game doesn't say that there is another one, and its fire and its effect come all the same
    const before = async () => {
        for (let n = 0; n < 80 && system.currentTick - (hurtAt.get(player.id) ?? 0) < 12; n++) await t.wait(1);
        forget();
    };
    for (let i = 0; i < rounds; i++) {
        passed.delete(player.id);
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        // It has to be angry already, because nobody can hit it later
        const isNew = !mob?.isValid;
        if (isNew) mob = make();
        // Not always at the same moment, or whoever shoots every three seconds does that in between each time
        await t.wait(4 + wait + (isNew ? 0 : i * 23 % 70));
        await useThem(t, player, { before });
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        arm(player);
        forget();
        passed.set(player.id, list);
        // One hears of a hit a moment later
        const isCrossed = await isOn(t, player);
        if (list.front.length || list.behind.length) t.log("at the same moment", list);
        list.front.length = list.behind.length = 0;
        // An axe can have ended it right away
        if (!isCrossed && foodOf(player) === 20) continue;
        for (let tick = 0; tick < 38 && !list.behind.length; tick++) {
            place();
            await t.wait(1);
            if (foodOf(player) === 20) continue;
            // The next shot can come meanwhile, and its fire is out a moment later
            let burnt = 0;
            for (let n = 0; n < 6; n++) {
                await t.wait(1);
                burnt = player.hasComponent("minecraft:onfire") ? burnt + 1 : 0;
            }
            if (list.behind.length) break;
            passed.delete(player.id);
            return { stopped: true, passed: list.front, food: 20 - foodOf(player), wear: wearOf(player), fire: burnt > 1, blocks: t.count(-3, 0, -3, 3, 2, 4, "minecraft:fire"), effects: player.getEffects().filter(({ typeId }) => BAD.test(typeId)).map(({ typeId }) => typeId), moved: round(flat(player.location, t.at(0.5, 0, 0.5))) };
        }
        if (list.front.length) break;
    }
    passed.delete(player.id);
    return { stopped: false, passed: list.front };
}
/** What is wrong with that. @param {string} name @param {any} all @returns {string[]} */
function wrongWith(name, all) {
    // A shield stops only the damage of the Shroomlord's spores
    if (name.endsWith("shroomlord")) return all.passed.filter((hit) => /^(entityAttack|projectile)/.test(hit)).map((hit) => `${name} ${hit}`);
    // What a ghast blows up burns afterwards, and so does whoever stands there, also with a shield
    const isLit = name === "ghast", isBlast = isLit || name === "wither", hits = all.passed.filter((hit) => !isLit || !hit.startsWith("fire"));
    // What explodes right at the blades pushes a little, as with a shield
    return hits.length || all.fire && !isLit || all.effects?.length || all.moved > (isBlast ? 1.2 : 0.8) ? [`${name} ${JSON.stringify(all)}`] : [];
}
/** @param {[string, ((mob: any, player: any) => void)?][]} names @param {number} [z] how far away they begin */
const attackers = (names, z = 3) => async (t) => {
    const player = await brave(t), wrong = [];
    let met = 0;
    for (const [type, before] of names) {
        const all = await attacked(t, player, () => {
            const mob = t.spawn(type.includes(":") ? type : M + type, 0, type === "phantom" ? 3 : 0, z);
            before?.(mob, player);
            return mob;
        });
        t.log(type, all);
        wrong.push(...wrongWith(type, all));
        met += Number(all.stopped);
        for (const e of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 40, excludeTypes: ["minecraft:player"] })) try { e.remove(); } catch { /* gone */ }
        t.fill(-4, 0, -4, 4, 4, 6, "minecraft:air");
        t.fill(-4, -1, -4, 4, -1, 6, "minecraft:grass_block");
    }
    t.equal(wrong.join("; "), "", "what went wrong");
    // Not everybody gets to it in time
    t.ok(met >= names.length - 2, `only ${met} of ${names.length} hit the katanas`);
};
/** So that it is after the player. */
const provoke = (mob, player) => void system.runTimeout(() => mob.isValid && mob.applyDamage(0.5, { cause: Cause.entityAttack, damagingEntity: player }), 3);
const holding = (item) => (mob) => mob.getComponent("minecraft:equippable")?.setEquipment(Mainhand, new ItemStack(item));
test("blows of mobs", attackers([["husk"], ["zombie", (mob) => mob.setOnFire(60)], ["wither_skeleton"], ["bee", provoke], ["wolf", provoke], ["piglin_brute"], ["vindicator", holding("minecraft:iron_axe")]]), { ticks: 3600 });
test("blows of big mobs", attackers([["ravager"], ["iron_golem", provoke], ["hoglin"], ["slime"], ["phantom"], ["enderman", provoke]]), { ticks: 3600 });
test("blows of the mobs of this add-on", attackers([[`${Q}shroomlord`], [`${Q}graze`], [`${Q}ore_jock`]]), { ticks: 3000 });
test("shots of mobs", attackers([["skeleton"], ["stray"], ["bogged"], ["pillager"], ["blaze"], ["shulker"], ["wither"]], 6), { ticks: 9000 });

test("more mobs", attackers([["warden", provoke], ["drowned", holding("minecraft:trident")], ["breeze"], ["ghast"], ["vex", holding("minecraft:iron_sword")], ["silverfish"], ["cave_spider"]], 4), { ticks: 9000 });

test("explosions", async (t) => {
    const player = await brave(t), wrong = [];
    /** @type {[string, () => any][]} */
    const ways = [["creeper", () => t.spawn(`${M}creeper`, 0, 0, 3)], ["tnt", () => t.spawn(`${M}tnt`, 0, 0, 3)],
        ["a script", () => void system.runTimeout(() => t.dimension.createExplosion(t.at(0.5, 0.5, 3.5), 3, { breaksBlocks: false }), 30)],
        ["end crystal", () => { const crystal = t.spawn(`${M}ender_crystal`, 0, 0, 3); system.runTimeout(() => crystal.applyDamage(1), 30); }]];
    for (const [name, make] of ways) {
        const all = await attacked(t, player, make, { rounds: 3, wait: name === "tnt" ? 45 : 0 });
        t.log(name, all);
        wrong.push(...wrongWith(name, all));
        for (const e of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 40, excludeTypes: ["minecraft:player"] })) try { e.remove(); } catch { /* gone */ }
        t.fill(-5, 0, -5, 5, 4, 7, "minecraft:air");
        t.fill(-5, -2, -5, 5, -1, 7, "minecraft:grass_block");
    }
    // From behind, which only the blocks tell
    await cross(t, player);
    player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 180 } });
    await t.wait(1);
    t.dimension.createExplosion(t.at(0.5, 0.5, 3.5), 3, { breaksBlocks: true });
    await t.wait(2);
    t.ok(lossOf(player) > 0, "an explosion behind them is stopped");
    t.equal(wrong.join("; "), "", "what went wrong");
}, { ticks: 1800 });

test("whoever hits them goes back a little", async (t) => {
    const player = await fighter(t), far = {};
    for (const type of ["husk", "spider", "enderman", "iron_golem"]) {
        await cross(t, player);
        const mob = still(t, type, 0, 1.5);
        await t.wait(2);
        // An enderman can be behind them by now
        mob.teleport(t.at(0.5, 0, 2));
        const from = mob.location;
        hit(player, 4, Cause.entityAttack, mob);
        await t.wait(14);
        far[type] = round(flat(mob.location, from));
        mob.remove();
    }
    t.log("how far they go back", far);
    t.near(far.husk, 1, 0.6, "a husk");
    t.equal(far.iron_golem, 0, "an iron golem");
});

test("arrows that only touch a side", async (t) => {
    const player = await brave(t), wrong = [], passes = {};
    /** Those that got through: from where and how fast they flew, and where they touched the player. One doesn't hear of the others here. @type {{from: number, fast: number, at: number[]}[]} */
    let through = [];
    const hook = world.beforeEvents.entityHurt.subscribe(({ hurtEntity, damageSource: { damagingProjectile: shot } }) => {
        if (hurtEntity.id !== player.id || !shot?.isValid) return;
        const speed = shot.getVelocity(), { x, z } = shot.location;
        through.push({ from: round(Math.atan2(speed.x, -speed.z) * 180 / Math.PI), fast: round(Math.hypot(speed.x, speed.z)), at: [round(x - player.location.x), round(z - player.location.z)] });
    });
    t.cleanup.push(() => world.beforeEvents.entityHurt.unsubscribe(hook));
    let begins = -Infinity;
    /** One arrow from somewhere, to a place so far beside the middle of the player. Tells how often it was stopped and how it got through, or nothing if it missed. @param {number} angle @param {number} aside @param {number} far @param {boolean} isStraight whether it flies along, or comes from one place */
    const shoot = async (angle, aside, far, isStraight, fast = 1.6) => {
        if (system.currentTick - begins > 32) {
            await cross(t, player);
            begins = system.currentTick;
        }
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        const way = angle * Math.PI / 180, back = { x: -Math.sin(way), z: Math.cos(way) }, side = { x: back.z * aside, z: -back.x * aside };
        const goal = { x: 0.5 + side.x, z: 0.5 + side.z }, from = { x: 0.5 + back.x * far + (isStraight ? side.x : 0), z: 0.5 + back.z * far + (isStraight ? side.z : 0) };
        const arrow = t.dimension.spawnEntity(`${M}arrow`, t.at(from.x, 1.1, from.z)), long = Math.hypot(goal.x - from.x, goal.z - from.z);
        arrow.getComponent("minecraft:projectile").shoot({ x: (goal.x - from.x) / long * fast, y: 0.05, z: (goal.z - from.z) / long * fast });
        const before = wearOf(player)[0], stopped = () => (wearOf(player)[0] - before) / 2;
        through = [];
        for (let i = 0; i < 9 && !through.length && !stopped(); i++) await t.wait(1);
        // It can come back
        await t.wait(4);
        if (arrow.isValid) arrow.remove();
        if (!through.length && !stopped()) return undefined;
        // Whoever was hurt can't be hurt again for a moment
        if (through.length) {
            await t.wait(8);
            healthOf(player).resetToMaxValue();
        }
        return { aside, stopped: stopped(), through };
    };
    for (const angle of [0, 30, 45, 60, 85, -30, -60, -85, 95, 110, 135, -135, 180]) for (const [name, far, isStraight, fast] of /** @type {[string, number, boolean, number?][]} */ ([["along", 5, true], ["from 1", 1.2, false], ["from 2", 2, false], ["from 6", 6, false], ["fast, from 6", 6, false, 3.2]])) {
        // How far the body goes to the side, seen from there
        const found = [], way = angle * Math.PI / 180, edge = 0.3 * (Math.abs(Math.sin(way)) + Math.abs(Math.cos(way)));
        for (const part of [-0.95, -0.8, -0.5, 0, 0.5, 0.8, 0.95]) {
            const all = await shoot(angle, round(part * edge), far, isStraight, fast);
            if (all) found.push(all);
        }
        const passed = found.filter(({ through }) => through.length);
        passes[`${angle} ${name}`] = `${passed.length} of ${found.length}`;
        t.log(angle, name, found.map(({ aside, stopped, through }) => `${aside}: ${stopped}${through.map(({ from, fast, at }) => ` THROUGH ${from} deg ${fast} at ${at}`).join()}`).join("; "));
        if (Math.abs(angle) < 90 ? passed.length || found.some(({ stopped }) => stopped !== 1) : Math.abs(angle) > 100 && passed.length < found.length) wrong.push(`${angle} ${name}`);
        if (found.length < 5) wrong.push(`only ${found.length} ${angle} ${name}`);
    }
    t.log("so many of the arrows got through", passes);
    t.equal(wrong.join(), "", "where it goes wrong");
}, { ticks: 9000 });

test("arrows bounce off", async (t) => {
    const player = await brave(t);
    const shoot = (x = 0) => {
        const arrow = t.dimension.spawnEntity(`${M}arrow`, t.at(0.5 + x, 1, 7));
        arrow.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: -1.5 });
        return arrow;
    };
    await cross(t, player);
    const arrow = shoot();
    await t.until(() => foodOf(player) < 20, 20, "an arrow hits the katanas");
    const back = arrow.getVelocity();
    t.log("an arrow flies back", back, costs(player));
    t.ok(back.z > 0, "the arrow goes on");
    same(t, costs(player), [0, 1, 2, 2], "one arrow");
    await cross(t, player);
    for (const x of [-0.2, 0, 0.2]) shoot(x);
    await t.wait(20);
    same(t, costs(player), [0, 3, 6, 6], "three arrows at once");
    await cross(t, player);
    const burning = shoot();
    burning.setOnFire(20, false);
    await t.wait(20);
    same(t, costs(player), [0, 1, 2, 2], "a burning arrow");
    t.ok(!player.hasComponent("minecraft:onfire"), "a burning arrow sets them on fire");
    await cross(t, player);
    const ball = t.dimension.spawnEntity(`${M}snowball`, t.at(0.5, 1, 5));
    ball.getComponent("minecraft:projectile").shoot({ x: 0, y: 0.05, z: -1.2 });
    await t.wait(20);
    same(t, costs(player), [0, 0, 0, 0], "a snowball costs something");
});

test("what other players throw", async (t) => {
    const player = await fighter(t), other = t.player(0, 0, 7, { mode: GameMode.Survival }), wrong = [];
    await t.wait(20);
    for (const [item, holds] of /** @type {[string, number][]} */ ([[`${Q}obsidian_shuriken`, 0], [`${M}trident`, 25], [`${Q}wave_ball`, 0], [`${Q}graze_ball`, 0], [`${M}bow`, 25], [`${Q}dynamite`, 0]])) {
        other.teleport(t.at(0.5, 0, 7.5), { rotation: { x: 0, y: 180 } });
        t.hold(other, item, item.includes("trident") || item.includes("bow") ? 1 : 8);
        other.getComponent("minecraft:inventory").container.setItem(9, new ItemStack("minecraft:arrow", 16));
        player.teleport(t.at(0.5, 0, 0.5), { rotation: { x: 0, y: 0 } });
        await cross(t, player);
        other.lookAtEntity(player);
        await t.wait(2);
        const list = { front: [], behind: [] };
        passed.set(player.id, list);
        const used = other.useItemInSlot(0);
        if (holds) await t.wait(holds);
        other.stopUsingItem();
        // The quake isn't a blow with what they hold by then
        if (item.includes("graze")) t.hold(other, "minecraft:iron_axe");
        for (let n = 0; n < (holds ? 15 : 40) && foodOf(player) === 20; n++) await t.wait(1);
        await t.wait(4);
        passed.delete(player.id);
        // Nothing throws whoever did that back, because they are far away
        const moved = round(flat(player.location, t.at(0.5, 0, 0.5))), back = round(flat(other.location, t.at(0.5, 0, 7.5)));
        t.log(item, { used, cost: costs(player), list, moved, back });
        if (item.includes("graze") && !(await isOn(t, player))) wrong.push(`${item} breaks the block`);
        if (back > 0.1) wrong.push(`${item} pushes the one who used it by ${back}`);
        if (foodOf(player) === 20 && !item.includes("dynamite")) wrong.push(`${item} never hit the katanas`);
        if (list.front.length || moved > 0.8) wrong.push(`${item} ${list.front.join()} ${moved}`);
        for (const e of t.dimension.getEntities({ location: t.at(0, 0, 0), maxDistance: 40, excludeTypes: ["minecraft:player"] })) try { e.remove(); } catch { /* gone */ }
        t.fill(-5, 0, -5, 5, 4, 10, "minecraft:air");
        t.fill(-5, -2, -5, 5, -1, 10, "minecraft:grass_block");
    }
    t.equal(wrong.join("; "), "", "what went wrong");
}, { ticks: 1500 });

test("yellow hearts, riding, swimming", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    const strike = async (name) => {
        husk.teleport(t.at(0.5, player.location.y - t.origin.y, 2.5));
        hit(player, 5, Cause.entityAttack, husk);
        await t.wait(2);
        same(t, costs(player), [0, 1, 2, 2], name);
    };
    await cross(t, player);
    player.addEffect("absorption", 400, { amplifier: 1, showParticles: false });
    await t.wait(1);
    await strike("with yellow hearts");
    // Something that isn't stopped still takes them first
    hit(player, 3, Cause.magic);
    await t.wait(2);
    t.equal(lossOf(player), 0, "the yellow hearts are still there");
    const cart = t.spawn(`${M}minecart`, 0, 0, 0);
    await cross(t, player);
    t.log("rides", cart.getComponent("minecraft:rideable")?.addRider(player));
    await t.wait(2);
    await strike("in a minecart");
    cart.getComponent("minecraft:rideable")?.ejectRider(player);
    cart.remove();
    await t.wait(3);
    t.fill(-4, 0, -4, 4, 2, 6, "minecraft:water");
    await cross(t, player);
    player.swim();
    await t.wait(2);
    await strike("in water");
}, { ticks: 900 });

test("gliding", async (t) => {
    const player = await fighter(t), husk = still(t, "husk", 0, 2);
    t.wear(player, "Chest", "minecraft:elytra");
    await cross(t, player);
    player.selectedSlotIndex = 8;
    await t.wait(2);
    player.selectedSlotIndex = 0;
    rest(player, 0);
    await t.wait(10);
    player.teleport(t.at(0.5, 30, -20.5), { rotation: { x: 0, y: 0 } });
    await t.wait(4);
    t.log("glides", player.glide(), player.isGliding);
    await t.wait(2);
    player.useItemInSlot(0);
    await t.wait(2);
    t.ok(await isOn(t, player), "the katanas aren't crossed");
    t.ok(player.isGliding, "they don't glide on");
    const { x, y, z } = player.location;
    husk.teleport({ x, y, z: z + 2.5 });
    hit(player, 5, Cause.entityAttack, husk);
    await t.wait(2);
    same(t, costs(player), [0, 1, 2, 2], "a hit from the front");
    t.ok(player.isGliding, "a hit that was stopped ends the flight");
    const from = player.location;
    await t.wait(10);
    t.log("flies on", flat(player.location, from), "blocks in 10 ticks");
    t.ok(flat(player.location, from) > 2, "the flight is stopped");
    player.stopGliding();
});

test("the lines below the name", async (t) => {
    const player = await fighter(t);
    await t.wait(5);
    const keys = () => t.held(player)?.getRawLore().map((line) => JSON.stringify(line).match(/katana\.(\w+)/)?.[1]).join();
    t.equal(keys(), "lore,guard,shove", "a new katana");
    const older = made();
    older.setLore([{ translate: "quality_of_life.katana.lore" }, "From far away"]);
    t.hold(player, older);
    await t.wait(5);
    t.equal(keys(), "lore,guard,shove,", "one from before");
});
