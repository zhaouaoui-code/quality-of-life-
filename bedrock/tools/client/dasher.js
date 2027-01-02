// A real player for an experiment with the dash: lets pushes move them, and tells what their game hears.
const rak = require.resolve("bedrock-protocol/src/rak.js");
require.cache[rak] = { id: rak, filename: rak, loaded: true, exports: require("./nether.js") };
const { createClient } = require("bedrock-protocol");
const name = process.argv[2] ?? "Dasher";
const say = (...parts) => console.log(`[TEST] note client ${name}:`, ...parts.map((p) => typeof p === "string" ? p : JSON.stringify(p, (k, v) => typeof v === "bigint" ? String(v) : v)));
process.on("uncaughtException", (e) => say("broken", String(e.stack).slice(0, 600)));
const idOf = (what) => require("crypto").createHash("md5").update(`${name} ${what}`).digest("hex").replace(/^(.{8})(.{4}).(.{3}).(.{3})(.{12})$/, "$1-$2-4$3-9$4-$5");
const client = createClient({ host: "127.0.0.1", port: 19132, username: name, offline: true, version: "1.26.70", skipPing: true, skinData: { SelfSignedId: idOf("self"), DeviceId: idOf("device"), ClientRandomId: name.length * 4242 + name.charCodeAt(0) }, conLog: (...a) => say(...a) });
client.on("error", (e) => say("error", String(e.message ?? e).slice(0, 300)));
const last = [];
client.on("packet", (des) => { last.push(des?.data?.name); if (last.length > 20) last.shift(); });
client.on("disconnect", (p) => say("sent away", p, "after", last.join(" "), "at", position, "heard", heard.slice(-20).join(", ")));
client.on("move_player", (p) => { if (mine(p.runtime_id) && Math.hypot(p.position.x - position.x, p.position.z - position.z) > 30) say("is moved far", p.position, "at", now()); });
client.on("close", () => { say("closed"); process.exit(0); });
client.enableEncryption = () => {};
client.on("play_status", (p) => { if (p.status === "login_success" && client.status < 3) client.status = 3; });
const loaded = (id) => { for (const type of [1, 2]) client.write("serverbound_loading_screen", { type, loading_screen_id: id }); };
client.on("spawn", () => { say("spawned"); loaded(undefined); });
const now = () => performance.now(), round = (n) => Math.round(n * 100) / 100, none = { x: 0, y: 0, z: 0 };
let position = { ...none }, speed = { ...none }, floor = -1e9, yaw = 0, pitch = 0, tick = 0n, teleported = false, late = 0, began = now(), heard = [], inventory = [], walks = false, travels = false, dead = false;
const hear = (what) => heard.push(`${round((now() - began) / 50)} ${what}`);
const mine = (id) => String(id) === String(client.entityId);
client.on("start_game", (p) => { position = { ...p.player_position }; });
client.on("inventory_content", (p) => { if (p.window_id === "inventory") inventory = p.input; });
client.on("inventory_slot", (p) => { if (p.window_id === "inventory") inventory[p.slot] = p.item; });
// What the server says gets here a little later
const later = (action) => late ? setTimeout(action, late) : action();
client.on("move_player", (p) => { if (mine(p.runtime_id)) later(() => { hear(`is moved ${p.mode}`); position = { ...p.position }; yaw = p.yaw; pitch = p.pitch; teleported = true; speed = { ...none }; }); });
client.on("set_entity_motion", (p) => { if (mine(p.runtime_entity_id)) later(() => { speed = { ...p.velocity }; hear(`push ${[speed.x, speed.y, speed.z].map(round).join("/")}`); }); });
client.on("correct_player_move_prediction", (p) => { hear(`is corrected`); position = { ...p.position }; if (p.delta) speed = { ...p.delta }; });
client.on("set_title", (p) => hear(`title ${(/katana\.\w+/.exec(p.text) ?? [`"${p.text}"`])[0]}`));
client.on("client_start_item_cooldown", (p) => hear(`cooldown ${p.category.replace("quality_of_life_", "")} ${p.duration}`));
client.on("spawn_particle_effect", (p) => { if (/dash_cut/.test(p.particle_name)) hear("sees a cut"); });
client.on("play_sound", (p) => { if (/spear|katana/.test(p.name)) hear(`hears ${p.name.split(".").pop()}`); });
client.on("change_dimension", (p) => {
    say("goes to dimension", p, "from", position);
    hear(`goes to dimension ${p.dimension}`);
    position = { ...p.position };
    speed = { ...none };
    floor = position.y;
    travels = true;
    setTimeout(() => {
        say("has loaded it");
        client.write("player_action", { runtime_entity_id: client.entityId, action: "dimension_change_ack", position: none, result_position: none, face: 0 });
        if (p.loading_screen_id !== undefined) loaded(p.loading_screen_id);
        travels = false;
    }, 1000);
});
client.on("respawn", (p) => {
    hear(`respawn ${p.state}`);
    say("respawn", p, dead);
    if (p.state !== 1 || !dead) return;
    dead = false;
    position = { ...p.position };
    speed = { ...none };
    floor = position.y;
    client.write("player_action", { runtime_entity_id: client.entityId, action: "respawn", position: none, result_position: none, face: -1 });
});
client.on("entity_event", (p) => { if (mine(p.runtime_entity_id) && /death/.test(p.event_id)) { hear("dies"); dead = true; setTimeout(() => client.write("respawn", { position: none, state: 2, runtime_entity_id: client.entityId }), 500); } });
function move() {
    const grip = position.y <= floor + 0.001 && speed.y <= 0 ? 0.546 : 0.91, y = Math.max(position.y + speed.y, floor), walk = walks ? 0.13 : 0;
    speed.z += walk;
    position = { x: position.x + speed.x, y, z: position.z + speed.z };
    const delta = { ...speed };
    speed = { x: speed.x * grip, y: y <= floor ? 0 : (speed.y - 0.08) * 0.98, z: speed.z * grip };
    return delta;
}
client.on("spawn", () => setInterval(() => {
    if (client.status === 0 || travels) return;
    const way = { x: 0, z: walks ? 1 : 0 }, delta = teleported ? none : move();
    const data = { pitch, yaw, position: { ...position }, move_vector: way, head_yaw: yaw, input_data: [...(teleported ? ["handled_teleport"] : []), ...(walks ? ["up", "sprint_down", "sprinting"] : []), "block_breaking_delay_enabled"],
        input_mode: "mouse", play_mode: "screen", interaction_model: "crosshair", interact_rotation: { x: 0, z: 0 }, tick: tick++, delta, transaction: undefined, item_stack_request: undefined, block_action: undefined, vehicle_rotation: undefined, predicted_vehicle: undefined,
        analogue_move_vector: way, camera_orientation: { x: 0, y: 0, z: 1 }, raw_move_vector: way };
    client.write("player_auth_input", data);
    teleported = false;
}, 50));
const does = {
    floor(y) { floor = Number(y); },
    late(ms) { late = Number(ms); },
    walk(how) { walks = how === "true"; },
    listen() { heard = []; began = now(); },
    tell(what) { say("HEARD", what, heard.slice(0, 60).join(", ")); },
    use() {
        client.write("inventory_transaction", { transaction: { legacy: { legacy_request_id: 0, legacy_transactions: undefined }, transaction_type: "item_use", actions: [], transaction_data: {
            action_type: "click_air", trigger_type: "player_input", block_position: none, face: 255, hotbar_slot: 0, hand: "main_hand", held_item: inventory[0], player_pos: position, click_pos: none, block_runtime_id: 0, client_prediction: "success", client_cooldown_state: "off" } } });
    },
    block(where) {
        const [x, y, z] = where.split(" ").map(Number);
        client.write("inventory_transaction", { transaction: { legacy: { legacy_request_id: 0, legacy_transactions: undefined }, transaction_type: "item_use", actions: [], transaction_data: {
            action_type: "click_block", trigger_type: "player_input", block_position: { x, y, z }, face: 2, hotbar_slot: 0, hand: "main_hand", held_item: inventory[0], player_pos: position, click_pos: { x: 0.5, y: 0.5, z: 0 }, block_runtime_id: 0, client_prediction: "success", client_cooldown_state: "off" } } });
    },
    leave() { client.disconnect(); setTimeout(() => process.exit(0), 300); },
};
client.on("text", (p) => {
    let text = String(p.message ?? "");
    try { text = JSON.parse(text).rawtext.map((one) => one.text).join(""); } catch { /* it is plain text */ }
    const found = /DO (\w+) ?(.*)/.exec(text);
    if (!found) return;
    try { does[found[1]](found[2]); } catch (e) { say("failed", found[1], String(e.stack).slice(0, 500)); }
});
setTimeout(() => process.exit(0), 1200000);
