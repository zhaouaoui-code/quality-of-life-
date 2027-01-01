// WebRTC in plain JavaScript, the way @jsprismarine/nethernet wants to use it.
const { RTCPeerConnection } = require("werift");

const channelOf = (channel) => ({
    label: channel.label,
    get readyState() { return channel.readyState; },
    get bufferedAmount() { return channel.bufferedAmount ?? 0; },
    send: (data) => { channel.send(Buffer.from(data)); return true; },
    close: () => channel.close(),
    onOpen: (listener) => channel.stateChanged.subscribe((state) => { if (state === "open") listener(); }),
    onClose: (listener) => channel.stateChanged.subscribe((state) => { if (state === "closed") listener(); }),
    onMessage: (listener) => channel.onMessage.subscribe((data) => listener(Buffer.from(data))),
});
/** A description with every candidate, once all of them are known. */
async function described(peer, description) {
    await peer.setLocalDescription(description);
    for (let i = 0; i < 100 && peer.iceGatheringState !== "complete"; i++) await new Promise((done) => setTimeout(done, 20));
    return peer.localDescription.sdp;
}
exports.driver = {
    createPeer() {
        const peer = new RTCPeerConnection({ iceServers: [] });
        let answer;
        return {
            get state() { return peer.connectionState; },
            get iceState() { return peer.iceConnectionState; },
            setRemoteDescription(type, sdp) {
                const done = peer.setRemoteDescription({ type, sdp }).catch((e) => console.log("[TEST] note client: description", String(e)));
                if (type === "offer") answer = done.then(async () => described(peer, await peer.createAnswer()));
            },
            addRemoteCandidate: (candidate, sdpMid) => void peer.addIceCandidate({ candidate, sdpMid }),
            createDataChannel: (label, { unordered, maxRetransmits } = {}) => channelOf(peer.createDataChannel(label, { ordered: !unordered, maxRetransmits })),
            localDescription: async () => answer ?? described(peer, await peer.createOffer()),
            onDataChannel: (listener) => peer.onDataChannel.subscribe((channel) => listener(channelOf(channel))),
            onStateChange: (listener) => peer.connectionStateChange.subscribe(listener),
            onIceStateChange: (listener) => peer.iceConnectionStateChange.subscribe(listener),
            remoteAddress: () => undefined, localAddress: () => undefined, close: () => void peer.close(),
        };
    },
};
