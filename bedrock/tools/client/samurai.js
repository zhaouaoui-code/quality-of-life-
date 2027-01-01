// A real player for experiments: does what the tests tell it with messages like "DO craft {...}".
const rak = require.resolve("bedrock-protocol/src/rak.js");
require.cache[rak] = { id: rak, filename: rak, loaded: true, exports: require("./nether.js") };
const { createClient } = require("bedrock-protocol");

const say = (...parts) => console.log("[TEST] note client:", ...parts.map((p) => typeof p === "string" ? p : JSON.stringify(p, (k, v) => typeof v === "bigint" ? String(v) : v)));
const name = process.argv[2] ?? "Samurai";
process.on("uncaughtException", (e) => say("broken", String(e.stack).slice(0, 600)));
const client = createClient({ host: "127.0.0.1", port: 19132, username: name, offline: true, version: "1.26.70", skipPing: true, skinData: { SelfSignedId: "3f8f0c1e-7c52-4d0b-9d4e-1f2a3b4c5d6e", DeviceId: "3f8f0c1e-7c52-4d0b-9d4e-1f2a3b4c5d6f", ClientRandomId: 4242 }, conLog: (...a) => say(...a) });
client.on("error", (e) => say("error", String(e.message ?? e).slice(0, 300)));
client.on("kick", (e) => say("kicked", e));
client.on("close", () => { say("closed"); process.exit(0); });
// the connection itself is encrypted already
client.enableEncryption = () => {};
let heard = 0;
client.on("packet", (p) => { if (heard++ < 0 && false && !["move_entity_delta", "level_chunk", "set_entity_data"].includes(p.data.name)) say("hears", p.data.name, heard > 1 || p.data.name === "play_sound" ? p.data.params : ""); });
client.on("play_status", (p) => { say("status", p.status); if (p.status === "login_success" && client.status < 3) client.status = 3; });
client.on("join", () => say("joined"));
client.on("spawn", () => {
    say("spawned");
    for (const type of [1, 2]) client.write("serverbound_loading_screen", { type, loading_screen_id: undefined });
});


/** What is in the slots of the inventory. */
let inventory = [];
const empty = { network_id: 0, count: 0, metadata: 0, has_stack_id: false, block_runtime_id: 0, extra: { has_nbt: "false", can_place_on: [], can_destroy: [] } };
client.on("inventory_content", (p) => { if (p.window_id === "inventory") inventory = p.input; });
client.on("inventory_slot", (p) => { if (p.window_id === "inventory") inventory[p.slot] = p.item; });
/** The number that the game uses for somebody, by the one that scripts use. */
const numbers = new Map();
for (const name of ["add_entity", "add_player"]) client.on(name, (p) => numbers.set(String(p.unique_id), p.runtime_id));
let position = { x: 0, y: 0, z: 0 }, tick = 0n, teleported = false, runs = false, ran = false, yaw = 0, pitch = 10;
client.on("start_game", (p) => { position = p.player_position; });
client.on("move_player", (p) => { if (String(p.runtime_id) === String(client.entityId)) { position = p.position; yaw = p.yaw; pitch = p.pitch; teleported = true; } });
client.on("disconnect", (p) => say("is told to go", p));
client.on("packet_violation_warning", (p) => say("warning", p));
client.on("spawn", () => setInterval(() => {
    if (client.status === 0) return;
    const none = { x: 0, z: 0 }, way = runs === "forward" ? { x: 0, z: 1 } : none;
    client.write("player_auth_input", { pitch, yaw, position, move_vector: way, head_yaw: yaw, input_data: [...(teleported ? ["handled_teleport"] : []), ...(runs ? ["sprint_down", "sprinting", "up"] : []), ...(runs && !ran ? ["start_sprinting"] : []), ...(ran && !runs ? ["stop_sprinting"] : []), "block_breaking_delay_enabled"],
        input_mode: "mouse", play_mode: "screen", interaction_model: "crosshair", interact_rotation: none, tick: tick++, delta: { x: 0, y: 0, z: 0 }, transaction: undefined, item_stack_request: undefined, block_action: undefined, vehicle_rotation: undefined, predicted_vehicle: undefined,
        analogue_move_vector: way, camera_orientation: { x: 0, y: 0, z: 1 }, raw_move_vector: way });
    teleported = false;
    ran = runs;
}, 50));
let watched;
for (const name of ["move_entity", "move_entity_delta", "set_entity_motion"]) client.on(name, (p) => {
    if (!watched || String(p.runtime_entity_id) !== watched.number) return;
    const { x, y, z } = p.position ?? p.velocity ?? p;
    watched.heard.push(`${Math.round(performance.now() - watched.at)}${name === "move_entity" ? "!" : name === "set_entity_motion" ? "v" : ":"}${[x, y, z].map((n) => n === undefined ? "-" : Math.round(n * 100) / 100).join("/")}${p.flags !== undefined ? `(${JSON.stringify(p.flags)})` : ""}`);
});
const does = {
    hit(id) {
        const target = numbers.get(id);
        if (target === undefined) return say("doesn't know", id);
        client.write("animate", { action_id: "swing_arm", runtime_entity_id: client.entityId, data: 0, has_swing_source: true, swing_source: "attack", hand: "main_hand" });
        client.write("inventory_transaction", { transaction: { legacy: { legacy_request_id: 0, legacy_transactions: undefined }, transaction_type: "item_use_on_entity", actions: [], transaction_data: {
            entity_runtime_id: target, action_type: "attack", hotbar_slot: 0, hand: "main_hand", held_item: inventory[0] ?? empty, player_pos: position, click_pos: { x: 0, y: 1, z: 0 } } } });
    },
    run(how) { runs = how === "false" ? false : how; },
    watch(id) { watched = { number: String(id === "self" ? client.entityId : numbers.get(id)), at: performance.now(), heard: [] }; setTimeout(() => { say("where", watched.heard.join(" ")); watched = undefined; }, 1000); },
    leave() { client.disconnect(); setTimeout(() => process.exit(0), 300); },
};
// What the arm of this player does on the screen
let begin = 0, ready, began = -1e9, down = 0, seen = [];
const now = () => performance.now();
const short = (text) => text.split(".").pop();
client.on("animate_entity", (p) => {
    const name = short(p.animation);
    if (p.animation.includes(".katana.")) setTimeout(() => {
        if (name.startsWith("ready")) { ready = name === "ready" ? undefined : short(p.next_state); if (p.next_state !== undefined) seen.push(`(${Math.round((now() - begin) / 5) / 10} ${ready})`); }
        else if (name.endsWith("_late") && now() - began > 350) { began = now(); seen.push(`${name}+${Math.round((now() - seen.at) / 50)}`); ready = undefined; }
    }, down);
});
/** Clicks by the own clock: so many ticks between two of them. Each one takes so many ticks more on its way. */
does.clicks = (how) => {
    const { id, gaps, up, down: later } = JSON.parse(how);
    down = later * 50;
    seen = [];
    let time = 0;
    const start = now();
    begin = start;
    gaps.forEach((gap, i) => {
        setTimeout(() => {
            const sees = ready ?? "normal";
            if (ready) began = now();
            ready = undefined;
            seen.push(`${i + 1}:${sees}@${Math.round((now() - begin) / 5) / 10}`);
            seen.at = now();
            setTimeout(() => does.hit(id), up[i] * 50);
        }, start + time * 50 - now());
        time += gap;
    });
    setTimeout(() => say("saw", seen.join(" ")), time * 50 + 600);
};
client.on("text", (p) => {
    let text = String(p.message ?? "");
    try { text = JSON.parse(text).rawtext.map((one) => one.text).join(""); } catch { /* it is plain text */ }
    const found = /DO (\w+) ?(.*)/.exec(text);
    if (!found) return;
    try { does[found[1]](found[2]); } catch (e) { say("failed", found[1], String(e.stack).slice(0, 500)); }
});
setTimeout(() => process.exit(0), 1800000);
