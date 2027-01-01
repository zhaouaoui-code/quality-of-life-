// A real player for experiments: does what the tests tell it with messages like "DO craft {...}".
const rak = require.resolve("bedrock-protocol/src/rak.js");
require.cache[rak] = { id: rak, filename: rak, loaded: true, exports: require("./nether.js") };
const { createClient } = require("bedrock-protocol");

const say = (...parts) => console.log("[TEST] note client:", ...parts.map((p) => typeof p === "string" ? p : JSON.stringify(p, (k, v) => typeof v === "bigint" ? String(v) : v)));
const name = process.argv[2] ?? "Crafter";
process.on("uncaughtException", (e) => say("broken", String(e.stack).slice(0, 600)));
const client = createClient({ host: "127.0.0.1", port: 19132, username: name, offline: true, version: "1.26.70", skipPing: true, skinData: { SelfSignedId: "3f8f0c1e-7c52-4d0b-9d4e-1f2a3b4c5d6e", DeviceId: "3f8f0c1e-7c52-4d0b-9d4e-1f2a3b4c5d6f", ClientRandomId: 4242 }, conLog: (...a) => say(...a) });
client.on("error", (e) => say("error", String(e.message ?? e).slice(0, 300)));
client.on("kick", (e) => say("kicked", e));
client.on("close", () => { say("closed"); process.exit(0); });
// the connection itself is encrypted already
client.enableEncryption = () => {};
let heard = 0;
client.on("packet", (p) => { if (heard++ < 0 && !["move_entity_delta", "level_chunk", "set_entity_data"].includes(p.data.name)) say("hears", p.data.name, heard > 1 || p.data.name === "play_sound" ? p.data.params : ""); });
client.on("play_status", (p) => { say("status", p.status); if (p.status === "login_success" && client.status < 3) client.status = 3; });
client.on("join", () => say("joined"));
client.on("spawn", () => {
    say("spawned");
    for (const type of [1, 2]) client.write("serverbound_loading_screen", { type, loading_screen_id: undefined });
});

const names = new Map();
const recipes = new Map();
/** What is in the slots: of the inventory 0 to 35, of the rest (cursor 0, grid 28 to 40, result 50) "ui". */
const have = { inventory: [], ui: [] };
const empty = { network_id: 0, count: 0, metadata: 0, has_stack_id: false, block_runtime_id: 0, extra: { has_nbt: "false", can_place_on: [], can_destroy: [] } };
client.on("item_registry", (p) => { for (const one of p.itemstates) names.set(one.runtime_id, one.name); });
client.on("crafting_data", (p) => {
    for (const one of [...p.shaped_recipes, ...p.shapeless_recipes]) if (one.recipe_id.includes("quality_of_life")) recipes.set(one.recipe_id, one);
    say("recipes", recipes.size, [...recipes.keys()].filter((k) => k.includes("popcorn")).length);
});
/** The containers inside bundles: what the server says about them. */
const inside = new Map();
client.on("inventory_content", (p) => {
    if (p.container.container_id === "dynamic") { inside.set(p.container.dynamic_container_id, p.input); say("bundle", p.container.dynamic_container_id, p.input.filter((one) => one.network_id).map((one) => `${names.get(one.network_id)} x${one.count} #${one.stack_id}`)); return; }
    if (have[p.window_id]) have[p.window_id] = p.input;
});
client.on("inventory_slot", (p) => {
    if (p.container?.container_id === "dynamic") { say("bundle slot", p.container.dynamic_container_id, p.slot, `${names.get(p.item.network_id)} x${p.item.count}`); return; }
    if (have[p.window_id]) have[p.window_id][p.slot] = p.item;
});
let window;
client.on("container_open", (p) => { window = p; say("opened", p.window_type, p.window_id); });
client.on("container_close", (p) => say("server closes", p.window_type));
const answers = new Map();
client.on("item_stack_response", (p) => {
    for (const r of p.responses) { answers.get(r.request_id)?.(r); answers.delete(r.request_id); }
});
let position = { x: 0, y: 0, z: 0 };
client.on("start_game", (p) => { position = p.player_position; });
let teleported = false;
/** What the next message about the movement says as well. */
let interaction;
client.on("move_player", (p) => { if (String(p.runtime_id) === String(client.entityId)) { position = p.position; teleported = true; } });
/** The numbers of the blocks that changed since this player came. */
const blocks = new Map();
client.on("update_block", (p) => blocks.set(`${p.position.x} ${p.position.y} ${p.position.z}`, p.block_runtime_id));
client.on("disconnect", (p) => say("is told to go", p));
client.on("packet_violation_warning", (p) => say("warning", p));
let tick = 0n;
client.on("spawn", () => setInterval(() => {
    if (client.status === 0) return;
    const none = { x: 0, z: 0 };
    client.write("player_auth_input", { pitch: 60, yaw: 0, position, move_vector: none, head_yaw: 0, input_data: [...(teleported ? ["handled_teleport"] : []), ...(interaction ? ["item_interact"] : []), "block_breaking_delay_enabled"], input_mode: "mouse", play_mode: "screen", interaction_model: "crosshair", interact_rotation: none,
        tick: tick++, delta: { x: 0, y: 0, z: 0 }, transaction: interaction, item_stack_request: undefined, block_action: undefined, vehicle_rotation: undefined, predicted_vehicle: undefined,
        analogue_move_vector: none, camera_orientation: { x: 0, y: 0, z: 1 }, raw_move_vector: none });
    teleported = false;
    interaction = undefined;
}, 50));

const sleep = (ms) => new Promise((done) => setTimeout(done, ms));
const kinds = ["take", "place", "swap", "drop", "destroy", "consume", "create", "lab_table_combine", "beacon_payment", "mine_block", "craft_recipe", "craft_recipe_auto", "craft_creative", "optional", "craft_grindstone_request", "craft_loom_request", "craft_disc_press", "non_implemented", "results_deprecated"];
let next = -1;
/** The number of the last bundle that was in the grid. */
let last = 0;
const swapped = (n) => { const b = Buffer.alloc(4); b.writeUInt32LE(n); return b.readUInt32BE(); };
const bundleId = (item) => item?.extra?.nbt?.nbt?.value?.bundle_id?.value;
/** A place: 0 to 35 in the inventory, "cursor", "grid 4", "result". */
function place(where) {
    if (typeof where === "number") return { slot_type: { container_id: where < 9 ? "hotbar" : "inventory" }, slot: where, stack_id: have.inventory[where]?.stack_id ?? 0 };
    const [kind, n, id] = where.split(" ");
    if (kind === "in") return { slot_type: { container_id: "dynamic", dynamic_container_id: swapped(Number(id ?? last)) }, slot: Number(n), stack_id: inside.get(swapped(Number(id ?? last)))?.[Number(n)]?.stack_id ?? 0 };
    if (kind === "cursor") return { slot_type: { container_id: "cursor" }, slot: 0, stack_id: have.ui[0]?.stack_id ?? 0 };
    if (kind === "grid") return { slot_type: { container_id: "crafting_input" }, slot: 32 + Number(n), stack_id: have.ui[32 + Number(n)]?.stack_id ?? 0 };
    return { slot_type: { container_id: "creative_output" }, slot: 50, stack_id: next };
}
/** Sends a request, and keeps in mind what the server says about the slots. */
async function request(actions, title) {
    const request_id = next;
    const answer = new Promise((done) => { answers.set(request_id, done); setTimeout(() => done({ status: "nothing" }), 3000); });
    client.write("item_stack_request", { requests: [{ request_id, actions: actions.map((a) => ({ ...a, legacy_type_id: kinds.indexOf(a.type_id) + (kinds.indexOf(a.type_id) > 6 ? 2 : 0) })), custom_names: [], cause: "chat_public" }] });
    next -= 2;
    const result = await answer;
    for (const { slot_type, slots } of result.containers ?? []) {
        const ui = ["cursor", "crafting_input", "creative_output"].includes(slot_type.container_id);
        for (const s of slots) {
            const list = slot_type.container_id === "dynamic" ? inside.get(slot_type.dynamic_container_id) ?? [] : ui ? have.ui : have.inventory;
            list[s.slot] = s.count ? { ...(list[s.slot] ?? empty), count: s.count, stack_id: s.item_stack_id ?? 0 } : { ...empty, stack_id: 0 };
        }
    }
    say(title, result.status, (result.containers ?? []).map((c) => [c.slot_type.container_id, c.slots.map((s) => `${s.slot}:${s.count}#${s.item_stack_id}`)]));
    return result.status;
}
const does = {
    /** Uses a block, such as a crafting table. */
    async use({ x, y, z }) {
        say("uses", x, y, z, blocks.get(`${x} ${y} ${z}`), "from", position);
        const legacy = { legacy_request_id: 0, legacy_transactions: undefined };
        const data = { action_type: "click_block", trigger_type: "player_input", block_position: { x, y, z }, face: 1, hotbar_slot: 0, hand: "main_hand", held_item: have.inventory[0] ?? empty,
                player_pos: position, click_pos: { x: 0.5, y: 1, z: 0.5 }, block_runtime_id: blocks.get(`${x} ${y} ${z}`) ?? 0, client_prediction: "success", client_cooldown_state: "off" };
        window = undefined;
        heard = -4;
        interaction = { legacy, actions: [], data };
        await sleep(300);
        if (window) return;
        say("the other way");
        heard = -4;
        client.write("inventory_transaction", { transaction: { legacy, transaction_type: "item_use", actions: [], transaction_data: data } });
        await sleep(300);
    },
    async close() { client.write("container_close", { window_id: window?.window_id ?? "inventory", window_type: window?.window_type ?? "inventory", server: false }); window = undefined; },
    /** Moves items: [from, to, count] each. */
    async move({ moves }) { for (const [from, to, count] of moves) await request([{ type_id: "place", count, source: place(from), destination: place(to) }], `move ${from} to ${to}`); },
    async drop({ from, count }) { await request([{ type_id: "drop", count, source: place(from), randomly: false }], `drop ${from}`); },
    async swap({ a, b }) { await request([{ type_id: "swap", source: place(a), destination: place(b) }], `swap ${a} ${b}`); },
    /** Crafts out of the grid, or out of the inventory like the recipe book, which takes one of each given slot. */
    async craft({ recipe, from, to, auto, makes = "quality_of_life:shuriken_pouch", count: made = 1, more }) {
        const found = recipes.get(recipe);
        if (!found) return say("no recipe", recipe);
        const ingredients = found.input.filter((one) => one.type === "valid").map((one) => ({ type: "name", legacy_type: 1, name: one.name, metadata: one.metadata, count: one.count }));
        const output = { type: "name", legacy_type: 1, name: makes, metadata: 0, count: made, block_runtime_id: 0, extra: empty.extra };
        const together = Object.values(Object.groupBy(ingredients, (one) => one.name)).map((list) => ({ ...list[0], count: list.length }));
        const kinds = { "one by one": ingredients, together, "with any number": together.map((one) => ({ ...one, metadata: 0 })), "one by one 0": ingredients.map((one) => ({ ...one, metadata: 0 })), none: [] };
        if (auto) say("needs", kinds);
        for (const [kind, list] of Object.entries(auto ? kinds : { "": [] })) {
        const first = auto ? { type_id: "craft_recipe_auto", recipe_network_id: found.network_id, times_crafted: 1, ingredients: list } : { type_id: "craft_recipe", recipe_network_id: found.network_id, times_crafted: 1 };
        const answer = await request([first, { type_id: "results_deprecated", result_items: [output, ...(more ? [{ ...output, name: more[0], count: 1 }] : [])], times_crafted: 1 },
            ...from.map(([where, count]) => ({ type_id: "consume", count, source: auto ? { ...place(where), slot_type: { container_id: "hotbar_and_inventory" } } : place(where) })),
            ...(more ? [{ type_id: "create", result_slot_id: 1 }, { type_id: "place", count: 1, source: place("result"), destination: place(more[1]) }, { type_id: "create", result_slot_id: 0 }] : []),
            { type_id: to === "cursor" ? "take" : "place", count: made, source: place("result"), destination: from.some(([where]) => where === to) ? { ...place(to), stack_id: 0 } : place(to) }], `craft ${auto ? "from the book" : "from the grid"} ${kind}`);
        if (answer === "ok") break;
        }
    },
    async bundle({ slot }) { last = bundleId(have.inventory[slot]) ?? 0; say("the bundle is", last, have.inventory[slot]?.extra?.nbt); },
    async show() { say("has", have.inventory.map((one, i) => one?.network_id ? `${i}: ${names.get(one.network_id) ?? one.network_id} x${one.count} #${one.stack_id}` : "").filter(Boolean), "ui", have.ui.map((one, i) => one?.network_id ? `${i}: ${names.get(one.network_id) ?? one.network_id} x${one.count} #${one.stack_id}` : "").filter(Boolean)); },
    async leave() { client.disconnect(); await sleep(300); process.exit(0); },
};
client.on("packet", ({ data: { name, params } }) => { if (/sound|block_event/.test(name) && !/^(step|hit|fall|land)$/i.test(params.sound_id ?? "")) say("hears", name, params); });
let queue = Promise.resolve();
client.on("text", (p) => {
    let text = String(p.message ?? "");
    try { text = JSON.parse(text).rawtext.map((one) => one.text).join(""); } catch { /* it is plain text */ }
    const found = /DO (\w+) ?(.*)/.exec(text);
    if (!found) return say("reads", p.type, String(p.message).slice(0, 200));
    const [, what, how] = found;
    queue = queue.then(() => does[what](how ? JSON.parse(how) : {})).catch((e) => say("failed", what, String(e.stack).slice(0, 500)));
});
setTimeout(() => process.exit(0), 600000);
