// A real player for the tests, in contrast to simulated ones: the server knows them again when they come back, with everything that they have.
// They stand where the server puts them, and do what a message tells them that begins with "DO ".
//     node player.js <name>
// Ends with an error if they never got there, because the server was not ready yet.
const rak = require.resolve("bedrock-protocol/src/rak.js");
require.cache[rak] = { id: rak, filename: rak, loaded: true, exports: require("./nether.js") };
const { createClient } = require("bedrock-protocol");

const name = process.argv[2];
const say = (...parts) => console.log(`[TEST] note player ${name}:`, ...parts.map((part) => (typeof part === "string" ? part : JSON.stringify(part, (_, value) => (typeof value === "bigint" ? String(value) : value)))));
let isThere = false;
process.on("uncaughtException", (error) => {
    say("broken", String(error.stack).slice(0, 600), String(error.cause ?? ""));
    if (!isThere) process.exit(1);
});
setTimeout(() => isThere || process.exit(1), 30000);
const idOf = (what) => require("crypto").createHash("md5").update(`${name} ${what}`).digest("hex").replace(/^(.{8})(.{4}).(.{3}).(.{3})(.{12})$/, "$1-$2-4$3-9$4-$5");
const client = createClient({
    host: "127.0.0.1", port: 19132, username: name, offline: true, version: "1.26.70", skipPing: true, conLog: (...parts) => say(...parts),
    skinData: { SelfSignedId: idOf("self"), DeviceId: idOf("device"), ClientRandomId: name.length * 4242 + name.charCodeAt(0) },
});
const leave = () => {
    client.disconnect();
    setTimeout(() => process.exit(0), 300);
};
process.on("SIGTERM", leave);
client.on("unlocked_recipes", ({ unlock_type: type, recipes }) => say("recipes", type, recipes.length, recipes.filter((one) => one.includes("spore"))));
client.on("error", (error) => say("error", String(error.message ?? error).slice(0, 300)));
client.on("close", () => process.exit(isThere ? 0 : 1));
client.enableEncryption = () => {};
client.on("play_status", ({ status }) => {
    if (status === "login_success" && client.status < 3) client.status = 3;
});
client.on("resource_packs_info", ({ texture_packs: packs = [] }) => say("is told to take", packs.map(({ uuid, version }) => `${uuid} ${version}`).join(", ") || "no packs"));

const NONE = { x: 0, y: 0, z: 0 };
let position = { ...NONE }, yaw = 0, pitch = 0, tick = 0n, isMoved = false, runs = false, wasRunning = false, inventory = [];
const isMe = (id) => String(id) === String(client.entityId);
const loaded = (id) => { for (const type of [1, 2]) client.write("serverbound_loading_screen", { type, loading_screen_id: id }); };
client.on("start_game", (packet) => void (position = { ...packet.player_position }));
client.on("inventory_content", ({ window_id: id, input }) => { if (id === "inventory") inventory = input; });
client.on("inventory_slot", ({ window_id: id, slot, item }) => { if (id === "inventory") inventory[slot] = item; });
client.on("move_player", (packet) => {
    if (!isMe(packet.runtime_id)) return;
    position = { ...packet.position };
    [yaw, pitch, isMoved] = [packet.yaw, packet.pitch, true];
});
client.on("correct_player_move_prediction", (packet) => void (position = { ...packet.position }));
client.on("respawn", (packet) => {
    if (packet.state !== 1) return;
    position = { ...packet.position };
    client.write("player_action", { runtime_entity_id: client.entityId, action: "respawn", position: NONE, result_position: NONE, face: -1 });
});
client.on("spawn", () => {
    isThere = true;
    say("is there");
    loaded(undefined);
    setInterval(() => {
        if (client.status === 0) return;
        const still = { x: 0, z: 0 }, ahead = { x: 0, z: runs ? 1 : 0 }, does = ["block_breaking_delay_enabled"];
        if (isMoved) does.push("handled_teleport");
        // In a circle, and the server says where that leads
        if (runs) {
            does.push("up", "sprint_down", "sprinting");
            yaw = (yaw + 20) % 360;
        }
        if (runs !== wasRunning) does.push(runs ? "start_sprinting" : "stop_sprinting");
        client.write("player_auth_input", {
            pitch, yaw, position, move_vector: ahead, head_yaw: yaw, input_data: does, input_mode: "mouse", play_mode: "screen", interaction_model: "crosshair",
            interact_rotation: still, tick: tick++, delta: NONE, transaction: undefined, item_stack_request: undefined, block_action: undefined, vehicle_rotation: undefined, predicted_vehicle: undefined,
            analogue_move_vector: ahead, camera_orientation: { x: 0, y: 0, z: 1 }, raw_move_vector: ahead,
        });
        [isMoved, wasRunning] = [false, runs];
    }, 50);
});

/** Uses what is in the first slot. */
const use = (how) => client.write("inventory_transaction", { transaction: { legacy: { legacy_request_id: 0, legacy_transactions: undefined }, transaction_type: "item_use", actions: [], transaction_data: {
    trigger_type: "player_input", hotbar_slot: 0, hand: "main_hand", held_item: inventory[0], player_pos: position, block_runtime_id: 0, client_prediction: "success", client_cooldown_state: "off", ...how,
} } });
const does = {
    use: () => use({ action_type: "click_air", block_position: NONE, face: 255, click_pos: NONE }),
    /** Uses it on the north side of a block. */
    block(where) {
        const [x, y, z] = where.split(" ").map(Number);
        use({ action_type: "click_block", block_position: { x, y, z }, face: 2, click_pos: { x: 0.5, y: 0.5, z: 0 } });
    },
    run: () => void (runs = true),
    walk: () => void (runs = false),
    respawn: () => client.write("respawn", { position: NONE, state: 2, runtime_entity_id: client.entityId }),
    leave,
};
client.on("text", ({ message }) => {
    let text = String(message ?? "");
    try { text = JSON.parse(text).rawtext.map((part) => part.text).join(""); } catch { /* it is plain text */ }
    const wanted = /DO (\w+) ?(.*)/.exec(text);
    if (!wanted) return;
    try { does[wanted[1]](wanted[2]); } catch (error) { say("failed", wanted[1], String(error.stack).slice(0, 500)); }
});
