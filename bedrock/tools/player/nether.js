// The way servers talk to players since 1.26.50, in the place of the one that bedrock-protocol knows.
const { createPrivateKey } = require("crypto");

class NetherClient {
    constructor({ host, port }, client) {
        this.address = `${host}:${port}`;
        this.client = client;
        this.connected = false;
    }
    async connect() {
        const { NetherNetClient, NetherNetIdentity, SignalStructure, SignalType } = await import("@jsprismarine/nethernet");
        const key = this.client.ecdhKeyPair.privateKey;
        const identity = new NetherNetIdentity(key.type ? key : createPrivateKey(key), { domain: "self", keyFormat: "der" });
        const { driver } = require("./webrtc.js");
        this.net = new NetherNetClient({
            driver, prepareOffer: (offer) => identity.sign(offer),
            signal: async (signal) => {
                if (signal.type !== SignalType.ConnectRequest) return;
                const answer = await fetch(`http://${this.address}/v1/join/${this.net.networkId}`, { method: "POST", headers: { "Content-Type": "application/sdp" }, body: signal.data });
                const text = await answer.text();
                if (!answer.ok) return console.log("[TEST] note client: refused", answer.status, text.slice(0, 300));
                this.net.handleSignal(new SignalStructure(SignalType.ConnectResponse, signal.connectionId, text));
            },
        });
        this.net.on("connected", () => { this.connected = true; this.onConnected(); });
        this.net.on("encapsulated", (message) => this.onEncapsulated({ buffer: Buffer.concat([Buffer.from([0xfe]), message]) }));
        this.net.on("disconnect", (reason) => { this.connected = false; console.log("[TEST] note client: hangs up", String(reason)); this.onCloseConnection(reason); });
        await this.net.connect();
    }
    close() { setTimeout(() => this.net?.close(), 40); }
    sendReliable(buffer) { this.net.send(buffer.subarray(1)); }
}
module.exports = () => ({ RakClient: NetherClient });
