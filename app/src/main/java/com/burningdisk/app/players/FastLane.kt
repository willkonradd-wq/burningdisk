package com.burningdisk.app.players

import android.content.Context
import android.util.Log
import com.burningdisk.app.net.WebRtc
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpReceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription

/**
 * A second, faster path for a friend's button presses: a WebRTC data channel set to
 * "unordered, never resend". The WebSocket the page starts on runs over TCP, so one
 * lost Wi-Fi packet holds up every press after it until it's resent (often 50–200 ms).
 * Each controller message carries the whole pad state, so a lost one doesn't matter:
 * the next one, a few milliseconds later, says it all again. The WebSocket stays open
 * for joining, the heartbeat and as the fallback if the fast lane can't connect.
 *
 * Signalling rides on that WebSocket: the page sends {"t":"rtc-offer","sdp":…} with
 * its candidates already gathered, and gets {"t":"rtc-answer","sdp":…} back.
 * Local network only: no STUN or TURN servers, nothing leaves the Wi-Fi/hotspot.
 */
class FastLane(
    context: Context,
    /** (player id, message, reply) for each message that arrives on the fast lane. */
    private val onText: (String, String, (String) -> Unit) -> Unit,
) {
    private val factory: PeerConnectionFactory by lazy {
        WebRtc.init(context)
        PeerConnectionFactory.builder().createPeerConnectionFactory()
    }
    private val peers = HashMap<String, PeerConnection>()
    /** Closing waits on WebRTC's own thread, so it never runs inside the caller's locks. */
    private val closer = java.util.concurrent.Executors.newSingleThreadExecutor()

    /** Handles an rtc-offer from player [id]; [reply] sends a message back over their WebSocket. */
    fun offer(id: String, sdp: String, reply: (String) -> Unit) {
        close(id)
        val config = PeerConnection.RTCConfiguration(emptyList()).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
        }
        var pc: PeerConnection? = null
        val observer = object : PeerConnection.Observer {
            override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
                // Send the answer once our candidates are in it: one message, no trickle.
                if (state == PeerConnection.IceGatheringState.COMPLETE) {
                    pc?.localDescription?.let { reply(JSONObject().put("t", "rtc-answer").put("sdp", it.description).toString()) }
                }
            }
            override fun onDataChannel(dc: DataChannel) {
                dc.registerObserver(object : DataChannel.Observer {
                    override fun onBufferedAmountChange(previous: Long) {}
                    override fun onStateChange() {}
                    override fun onMessage(buffer: DataChannel.Buffer) {
                        val bytes = ByteArray(buffer.data.remaining()).also { buffer.data.get(it) }
                        onText(id, String(bytes, Charsets.UTF_8)) { text ->
                            runCatching { dc.send(DataChannel.Buffer(java.nio.ByteBuffer.wrap(text.toByteArray()), false)) }
                        }
                    }
                })
            }
            override fun onSignalingChange(state: PeerConnection.SignalingState) {}
            override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {}
            override fun onIceConnectionReceivingChange(receiving: Boolean) {}
            override fun onIceCandidate(candidate: IceCandidate) {}
            override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
            override fun onAddStream(stream: MediaStream) {}
            override fun onRemoveStream(stream: MediaStream) {}
            override fun onRenegotiationNeeded() {}
            override fun onAddTrack(receiver: RtpReceiver, streams: Array<out MediaStream>) {}
        }
        pc = runCatching { factory.createPeerConnection(config, observer) }.getOrNull() ?: return
        synchronized(peers) { peers[id] = pc }
        val p = pc
        p.setRemoteDescription(object : Sdp() {
            override fun onSetSuccess() {
                p.createAnswer(object : Sdp() {
                    override fun onCreateSuccess(desc: SessionDescription) {
                        p.setLocalDescription(Sdp(), desc)
                    }
                }, MediaConstraints())
            }
        }, SessionDescription(SessionDescription.Type.OFFER, sdp))
    }

    fun close(id: String) {
        val pc = synchronized(peers) { peers.remove(id) } ?: return
        closer.execute { runCatching { pc.dispose() }.onFailure { Log.w("FastLane", "close", it) } }
    }

    fun closeAll() {
        val all = synchronized(peers) { peers.values.toList().also { peers.clear() } }
        closer.execute { all.forEach { runCatching { it.dispose() } } }
    }

    private open class Sdp : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) {}
        override fun onSetSuccess() {}
        override fun onCreateFailure(error: String?) { Log.w("FastLane", "sdp create: $error") }
        override fun onSetFailure(error: String?) { Log.w("FastLane", "sdp set: $error") }
    }
}
