// A real player for experiments: does what the tests tell it with messages like "DO craft {...}".
// Whoever comes back has the same key
const crypto = require("crypto"), fs = require("fs"), KEY = `/tmp/${process.argv[2]}.pem`, make = crypto.generateKeyPairSync;
crypto.generateKeyPairSync = (...how) => {
    if (how[1]?.namedCurve !== "secp384r1" || how[1].privateKeyEncoding) return make(...how);
    if (!fs.existsSync(KEY)) fs.writeFileSync(KEY, make(...how).privateKey.export({ type: "pkcs8", format: "pem" }));
    const privateKey = crypto.createPrivateKey(fs.readFileSync(KEY));
    return { privateKey, publicKey: crypto.createPublicKey(privateKey) };
};
const rak = require.resolve("bedrock-protocol/src/rak.js");
require.cache[rak] = { id: rak, filename: rak, loaded: true, exports: require("./nether.js") };
const { createClient } = require("bedrock-protocol");

const say = (...parts) => console.log("[TEST] note client:", ...parts.map((p) => typeof p === "string" ? p : JSON.stringify(p, (k, v) => typeof v === "bigint" ? String(v) : v)));
const name = process.argv[2] ?? "Eater";
process.on("uncaughtException", (e) => say("broken", String(e.stack).slice(0, 600)));
const idOf = (what) => crypto.createHash("md5").update(`${name} ${what}`).digest("hex").replace(/^(.{8})(.{4}).(.{3}).(.{3})(.{12})$/, "$1-$2-4$3-9$4-$5");
const client = createClient({ host: "127.0.0.1", port: 19132, username: name, offline: true, version: "1.26.70", skipPing: true, skinData: { SelfSignedId: idOf("self"), DeviceId: idOf("device"), ClientRandomId: name.length * 4242 + name.charCodeAt(0) }, conLog: (...a) => say(...a) });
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
let position = { x: 0, y: 0, z: 0 }, tick = 0n, teleported = false, yaw = 0, pitch = 0, runs = false, ran = false, isUsing = false;
/** What the next message about the movement says as well. */
let interaction;
/** The numbers of the blocks that changed since this player came. */
const blocks = new Map();
client.on("update_block", (p) => blocks.set(`${p.position.x} ${p.position.y} ${p.position.z}`, p.block_runtime_id));
client.on("update_subchunk_blocks", (p) => { for (const one of p.blocks) blocks.set(`${one.position.x} ${one.position.y} ${one.position.z}`, one.runtime_id); });
client.on("update_trade", (p) => {
    window = { window_id: p.window_id, window_type: p.window_type };
    const plain = (v) => Array.isArray(v) ? v.map(plain) : v && typeof v === "object" ? "value" in v && "type" in v ? plain(v.value) : Object.fromEntries(Object.entries(v).map(([k, one]) => [k, plain(one)])) : v;
    const { Recipes: recipes = [] } = plain(p.offers), listOf = (r) => r.value ?? r;
    say("trades", p.trade_tier, String(p.villager_unique_id), listOf(recipes).slice(0, 4).map(({ buyA, buyCountA, sell }) => `${buyA?.Count} of ${buyCountA} ${buyA?.Name.split(":")[1]} for ${sell?.Name.split(":")[1]}`));
});
client.on("set_title", (p) => say("title", p.type, p.text));
client.on("container_open", (p) => { window = p; say("opened", p.window_type, p.window_id); });
let window;
client.on("start_game", (p) => { position = p.player_position; });
client.on("move_player", (p) => { if (String(p.runtime_id) === String(client.entityId)) { position = p.position; yaw = p.yaw; pitch = p.pitch; teleported = true; } });
client.on("disconnect", (p) => say("is told to go", p));
client.on("packet_violation_warning", (p) => say("warning", p));
client.on("spawn", () => setInterval(() => {
    if (client.status === 0) return;
    const none = { x: 0, z: 0 }, way = runs ? { x: 0, z: 1 } : none;
    client.write("player_auth_input", { pitch, yaw, position, move_vector: way, head_yaw: yaw, input_data: [...(teleported ? ["handled_teleport"] : []), ...(interaction ? ["item_interact"] : []), ...(isUsing ? ["start_using_item"] : []), ...(runs ? ["sprint_down", "sprinting", "up"] : []), ...(runs && !ran ? ["start_sprinting"] : []), ...(ran && !runs ? ["stop_sprinting"] : []), "block_breaking_delay_enabled"],
        input_mode: "mouse", play_mode: "screen", interaction_model: "crosshair", interact_rotation: none, tick: tick++, delta: { x: 0, y: 0, z: 0 }, transaction: interaction, item_stack_request: undefined, block_action: undefined, vehicle_rotation: undefined, predicted_vehicle: undefined,
        analogue_move_vector: way, camera_orientation: { x: 0, y: 0, z: 1 }, raw_move_vector: way });
    teleported = false;
    ran = runs;
    interaction = undefined;
    isUsing = false;
}, 50));
const legacy = { legacy_request_id: 0, legacy_transactions: undefined };
const use = (action_type, more) => ({ legacy, transaction_type: "item_use", actions: [], transaction_data: { action_type, trigger_type: "player_input", block_position: { x: 0, y: 0, z: 0 }, face: 255, hotbar_slot: 0, hand: "main_hand", held_item: inventory[0] ?? empty, player_pos: position, click_pos: { x: 0, y: 0, z: 0 }, block_runtime_id: 0, client_prediction: "success", client_cooldown_state: "off", ...more } });
const does = {
    /** A click with the right button on somebody. */
    touch(id) {
        const target = numbers.get(id);
        if (target === undefined) return say("doesn't know", id);
        say("touches", inventory[0]?.network_id, inventory[0]?.count);
        client.write("inventory_transaction", { transaction: { legacy, transaction_type: "item_use_on_entity", actions: [], transaction_data: {
            entity_runtime_id: target, action_type: "interact", hotbar_slot: 0, hand: "main_hand", held_item: inventory[0] ?? empty, player_pos: position, click_pos: { x: 0, y: 1, z: 0 } } } });
    },
    /** The right button, with nothing before them. */
    use() {
        isUsing = true;
        client.write("inventory_transaction", { transaction: use("click_air") });
    },
    release() {
        client.write("inventory_transaction", { transaction: { legacy, transaction_type: "item_release", actions: [], transaction_data: { action_type: "release", hotbar_slot: 0, held_item: inventory[0] ?? empty, head_pos: position } } });
    },
    open(where) {
        const [x, y, z] = where.split(" ").map(Number), like = blocks.get(where.split(" ").slice(3).join(" ")), { transaction_data: data, ...rest } = use("click_block", { block_position: { x, y, z }, face: 3, click_pos: { x: 0.5, y: 0.5, z: 1 }, block_runtime_id: like ?? 0 });
        interaction = { legacy, actions: [], data };
        window = undefined;
        say("clicks a block", like, inventory[0]?.network_id, position);
        setTimeout(() => { if (!window) { say("the other way"); client.write("inventory_transaction", { transaction: { ...rest, transaction_data: data } }); } }, 300);
    },
    close() { say("closes", window?.window_id, window?.window_type); if (window) client.write("container_close", { window_id: window.window_id, window_type: window.window_type, server: false }); },
    run(on) { runs = on === "true"; },
    leave() { client.disconnect(); setTimeout(() => process.exit(0), 300); },
};
client.on("text", (p) => {
    let text = String(p.message ?? "");
    try { text = JSON.parse(text).rawtext.map((one) => one.text).join(""); } catch { /* it is plain text */ }
    const found = /DO (\w+) ?(.*)/.exec(text);
    if (!found) return;
    try { does[found[1]](found[2]); } catch (e) { say("failed", found[1], String(e.stack).slice(0, 500)); }
});
setTimeout(() => process.exit(0), 900000);
