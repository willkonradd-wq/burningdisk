package com.burningdisk.app.cast

import android.content.Context
import android.graphics.Bitmap
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.PixelCopy
import android.view.SurfaceView
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import com.google.android.gms.cast.CastDevice
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.DefaultVideoEncoderFactory
import org.webrtc.EglBase
import org.webrtc.IceCandidate
import org.webrtc.JavaI420Buffer
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpSender
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoFrame
import org.webrtc.VideoSource
import org.webrtc.VideoTrack
import org.webrtc.YuvHelper
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Casts the game picture to a Google Cast TV.
 *
 * Google Cast only opens our page on the TV (docs/cast/index.html) and carries
 * a few small setup messages. The picture itself travels over a direct WebRTC
 * connection on the Wi-Fi: each emulator frame is copied off the GPU, encoded
 * in hardware as H.264 and played by the TV with its buffer turned down to
 * nothing, so there's none of the seconds-long buffering normal casting has.
 */
internal class CastTvCaster(private val context: Context, private val appId: String) : TvCaster {

    private companion object {
        const val TAG = "TvCast"
        const val NAMESPACE = "urn:x-cast:com.burningdisk.screen"

        var webrtcReady = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val _status = MutableStateFlow(CastStatus())
    override val status: StateFlow<CastStatus> = _status.asStateFlow()
    private val _devices = MutableStateFlow<List<TvDevice>>(emptyList())
    override val devices: StateFlow<List<TvDevice>> = _devices.asStateFlow()

    private val castContext: CastContext? = runCatching {
        CastContext.getSharedInstance(context).also { it.setReceiverApplicationId(appId) }
    }.onFailure { Log.w(TAG, "Cast unavailable", it) }.getOrNull()

    private val router = MediaRouter.getInstance(context)
    // List every Cast screen, not only ones already known to run our receiver.
    // Filtering by our app ID hides TVs until Google has synced the new ID to
    // them, and guest-mode TVs often never report it. Picking a TV still
    // opens our receiver (CastContext launches [appId]); if that fails we say why.
    private val selector = MediaRouteSelector.Builder()
        .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
        .build()

    private var session: CastSession? = null
    /** Which copy of the TV page we're talking to (it picks a new one each time it loads). */
    private var receiverId: String? = null
    /** Numbers each video setup, so late replies to an old one are ignored. */
    private var offerId = 0
    private var showTvStats = true
    // Retro games are tiny; a small picture encodes and decodes fastest.
    @Volatile private var maxW = 640
    @Volatile private var maxH = 480
    private var maxBitrate = 4_000_000
    private var codec = "H264"

    // WebRTC
    private var egl: EglBase? = null
    private var factory: PeerConnectionFactory? = null
    private var peer: PeerConnection? = null
    private var source: VideoSource? = null
    private var track: VideoTrack? = null
    private var sender: RtpSender? = null
    private val pendingCandidates = mutableListOf<IceCandidate>()
    private var remoteSet = false
    @Volatile private var streaming = false

    // Frame capture
    private var view: SurfaceView? = null
    private val captureThread = HandlerThread("tv-capture").apply { start() }
    private val captureHandler = Handler(captureThread.looper)
    private val copying = AtomicBoolean(false)
    private var bitmap: Bitmap? = null
    private var rgba: ByteBuffer? = null
    @Volatile private var captureMsAvg = 0.0

    // Latest numbers from the TV and from our own encoder.
    private var tvJitterMs: Double? = null
    private var tvDecodeMs: Double? = null
    private var tvFps: Int? = null
    private var tvSize: String? = null
    private var rttMs: Double? = null
    private var encodeMs: Double? = null
    private val statsTick = object : Runnable {
        override fun run() {
            pollStats()
            main.postDelayed(this, 1000)
        }
    }

    private val sessionListener = object : SessionManagerListener<CastSession> {
        override fun onSessionStarting(s: CastSession) = setPhase(CastPhase.CONNECTING, "Opening BurningDisk on the TV…")
        override fun onSessionStarted(s: CastSession, sessionId: String) = onSession(s)
        override fun onSessionStartFailed(s: CastSession, error: Int) =
            fail(
                "The TV found BurningDisk's screen page but couldn't open it (code $error). " +
                    "Check the receiver ID in Settings, that it's published, and that the TV itself has internet.",
            )
        override fun onSessionEnding(s: CastSession) {}
        override fun onSessionEnded(s: CastSession, error: Int) {
            teardown()
            _status.value = CastStatus(message = "Disconnected from the TV.")
        }
        override fun onSessionResuming(s: CastSession, sessionId: String) {}
        override fun onSessionResumed(s: CastSession, wasSuspended: Boolean) = onSession(s)
        override fun onSessionResumeFailed(s: CastSession, error: Int) {}
        override fun onSessionSuspended(s: CastSession, reason: Int) = setPhase(CastPhase.CONNECTING, "Lost the TV for a moment…")
    }

    private val routerCallback = object : MediaRouter.Callback() {
        override fun onRouteAdded(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices()
        override fun onRouteRemoved(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices()
        override fun onRouteChanged(router: MediaRouter, route: MediaRouter.RouteInfo) = refreshDevices()
    }

    init {
        if (castContext == null) {
            _status.value = CastStatus(CastPhase.ERROR, message = "Casting needs Google Play services, which isn't available on this phone.")
        } else {
            castContext.sessionManager.addSessionManagerListener(sessionListener, CastSession::class.java)
            castContext.sessionManager.currentCastSession?.takeIf { it.isConnected }?.let(::onSession)
        }
    }

    // ------------------------------------------------------------ discovery

    override fun startDiscovery() {
        if (castContext == null) return
        router.addCallback(selector, routerCallback, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        refreshDevices()
    }

    override fun stopDiscovery() {
        router.removeCallback(routerCallback)
    }

    private fun refreshDevices() {
        _devices.value = router.routes
            .filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) }
            .map { TvDevice(it.id, it.name) }
    }

    override fun connect(device: TvDevice) {
        val route = router.routes.firstOrNull { it.id == device.id } ?: return fail("That TV isn't available any more.")
        _status.value = CastStatus(CastPhase.CONNECTING, device.name, "Connecting to ${device.name}…")
        route.select()
    }

    override fun disconnect() {
        castContext?.sessionManager?.endCurrentSession(true)
        teardown()
        _status.value = CastStatus()
    }

    // ------------------------------------------------------------ session + signalling

    private fun onSession(s: CastSession) {
        session = s
        val name = s.castDevice?.friendlyName
        _status.update { it.copy(phase = CastPhase.CONNECTING, deviceName = name, message = "Setting up the picture…") }
        runCatching {
            s.setMessageReceivedCallbacks(NAMESPACE) { _: CastDevice, _: String, message: String -> onMessage(message) }
        }.onFailure { return fail("Couldn't talk to the TV: ${it.message}") }
        // The page answers with "ready", which starts the video. It also says
        // "ready" by itself when it loads, in case this message arrives first.
        receiverId = null
        send(JSONObject().put("type", "hello"))
    }

    private fun send(json: JSONObject) {
        val s = session ?: return
        main.post { runCatching { s.sendMessage(NAMESPACE, json.toString()) }.onFailure { Log.w(TAG, "send failed", it) } }
    }

    private fun onMessage(message: String) {
        val json = runCatching { JSONObject(message) }.getOrNull() ?: return
        val type = json.optString("type")
        if ((type == "answer" || type == "candidate") && json.optInt("id", -1) != offerId) return
        when (type) {
            "answer" -> peer?.setRemoteDescription(
                sdpObserver("remote answer") {
                    remoteSet = true
                    pendingCandidates.forEach { peer?.addIceCandidate(it) }
                    pendingCandidates.clear()
                },
                SessionDescription(SessionDescription.Type.ANSWER, json.getString("sdp")),
            )
            "candidate" -> {
                val c = IceCandidate(json.optString("sdpMid"), json.optInt("sdpMLineIndex"), json.getString("candidate"))
                if (remoteSet) peer?.addIceCandidate(c) else pendingCandidates += c
            }
            "stats" -> {
                tvFps = json.optDouble("fps").takeIf { !it.isNaN() }?.roundToInt()
                tvJitterMs = json.optDouble("jitterMs").takeIf { !it.isNaN() }
                tvDecodeMs = json.optDouble("decodeMs").takeIf { !it.isNaN() }
                tvSize = json.optString("size").ifBlank { null }
                publishNumbers()
            }
            // The page reloaded on the TV (or opened late): start again.
            "ready" -> {
                val rid = json.optString("rid")
                if (rid != receiverId) {
                    receiverId = rid
                    startPeer()
                }
            }
        }
    }

    // ------------------------------------------------------------ WebRTC

    private fun startPeer() {
        closePeer()
        if (!webrtcReady) {
            PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
            webrtcReady = true
        }
        val eglBase = this.egl ?: EglBase.create().also { this.egl = it }
        val factory = this.factory ?: PeerConnectionFactory.builder()
            .setVideoEncoderFactory(DefaultVideoEncoderFactory(eglBase.eglBaseContext, true, true))
            .setVideoDecoderFactory(DefaultVideoDecoderFactory(eglBase.eglBaseContext))
            .createPeerConnectionFactory()
            .also { this.factory = it }

        val config = PeerConnection.RTCConfiguration(
            listOf(PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()),
        ).apply {
            sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            continualGatheringPolicy = PeerConnection.ContinualGatheringPolicy.GATHER_CONTINUALLY
        }
        val pc = factory.createPeerConnection(config, peerObserver) ?: return fail("Couldn't start the video stream.")
        peer = pc
        remoteSet = false
        val id = ++offerId

        val src = factory.createVideoSource(false)
        src.capturerObserver.onCapturerStarted(true)
        source = src
        val t = factory.createVideoTrack("game", src)
        track = t
        val transceiver = pc.addTransceiver(
            t,
            RtpTransceiver.RtpTransceiverInit(RtpTransceiver.RtpTransceiverDirection.SEND_ONLY, listOf("game")),
        )
        // Put the chosen codec first; the TV picks the first one it supports.
        runCatching {
            val codecs = factory.getRtpSenderCapabilities(MediaStreamTrack.MediaType.MEDIA_TYPE_VIDEO).codecs
            transceiver.setCodecPreferences(codecs.sortedBy { if (it.name.equals(codec, true)) 0 else 1 })
        }.onFailure { Log.w(TAG, "codec preference", it) }
        sender = transceiver.sender
        runCatching {
            val params = transceiver.sender.parameters
            params.encodings.forEach {
                it.maxBitrateBps = maxBitrate
                it.maxFramerate = 60
            }
            transceiver.sender.setParameters(params)
        }

        pc.createOffer(
            sdpObserver("offer") { offer ->
                offer ?: return@sdpObserver
                pc.setLocalDescription(sdpObserver("local offer") {
                    send(JSONObject().put("type", "offer").put("id", id).put("sdp", offer.description).put("stats", showTvStats))
                }, offer)
            },
            MediaConstraints(),
        )
        main.removeCallbacks(statsTick)
        main.postDelayed(statsTick, 1000)
    }

    private val peerObserver = object : PeerConnection.Observer {
        override fun onIceCandidate(c: IceCandidate) {
            send(JSONObject().put("type", "candidate").put("id", offerId).put("candidate", c.sdp).put("sdpMid", c.sdpMid).put("sdpMLineIndex", c.sdpMLineIndex))
        }

        override fun onConnectionChange(state: PeerConnection.PeerConnectionState) {
            when (state) {
                PeerConnection.PeerConnectionState.CONNECTED -> {
                    streaming = true
                    setPhase(CastPhase.STREAMING, null)
                }
                PeerConnection.PeerConnectionState.FAILED -> fail(
                    "The phone can't reach the TV directly. Both must be on the same Wi-Fi, " +
                        "and some guest networks block devices from talking to each other.",
                )
                PeerConnection.PeerConnectionState.DISCONNECTED -> setPhase(CastPhase.CONNECTING, "Picture interrupted, reconnecting…")
                else -> {}
            }
        }

        override fun onSignalingChange(state: PeerConnection.SignalingState) {}
        override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {}
        override fun onIceConnectionReceivingChange(receiving: Boolean) {}
        override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
        override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) {}
        override fun onAddStream(stream: MediaStream) {}
        override fun onRemoveStream(stream: MediaStream) {}
        override fun onDataChannel(channel: DataChannel) {}
        override fun onRenegotiationNeeded() {}
    }

    private fun sdpObserver(what: String, onSuccess: (SessionDescription?) -> Unit) = object : SdpObserver {
        override fun onCreateSuccess(desc: SessionDescription) = onSuccess(desc)
        override fun onSetSuccess() = onSuccess(null)
        override fun onCreateFailure(error: String) = fail("Video setup failed ($what): $error")
        override fun onSetFailure(error: String) = fail("Video setup failed ($what): $error")
    }

    private fun pollStats() {
        val pc = peer ?: return
        pc.getStats { report ->
            for (stat in report.statsMap.values) {
                val m = stat.members
                when (stat.type) {
                    "outbound-rtp" -> if (m["kind"] == "video") {
                        val frames = (m["framesEncoded"] as? Number)?.toDouble() ?: 0.0
                        val total = (m["totalEncodeTime"] as? Number)?.toDouble()
                        if (frames > 0 && total != null) encodeMs = total / frames * 1000
                    }
                    "remote-inbound-rtp" -> (m["roundTripTime"] as? Number)?.let { rttMs = it.toDouble() * 1000 }
                }
            }
            publishNumbers()
        }
    }

    /** Adds up each step a frame goes through on its way to the TV. */
    private fun publishNumbers() {
        val parts = listOfNotNull(
            "grab" to captureMsAvg,
            encodeMs?.let { "encode" to it },
            rttMs?.let { "Wi-Fi" to it / 2 },
            tvJitterMs?.let { "TV buffer" to it },
            tvDecodeMs?.let { "TV decode" to it },
            "TV display" to 16.7,
        )
        val total = parts.sumOf { it.second }
        val complete = encodeMs != null && rttMs != null && tvJitterMs != null
        _status.update {
            it.copy(
                tvFps = tvFps,
                latencyMs = if (complete) total.roundToInt() else null,
                detail = parts.joinToString(" · ") { (k, v) -> "$k ${v.roundToInt()}" } + " ms",
                resolution = tvSize,
            )
        }
    }

    private fun closePeer() {
        streaming = false
        main.removeCallbacks(statsTick)
        runCatching { peer?.close() }
        runCatching { peer?.dispose() }
        peer = null
        sender = null
        runCatching { track?.dispose() }
        track = null
        runCatching { source?.dispose() }
        source = null
        pendingCandidates.clear()
        tvFps = null; tvJitterMs = null; tvDecodeMs = null; rttMs = null; encodeMs = null; tvSize = null
    }

    private fun teardown() {
        closePeer()
        runCatching { session?.removeMessageReceivedCallbacks(NAMESPACE) }
        session = null
        receiverId = null
    }

    // ------------------------------------------------------------ frames

    override fun attach(view: SurfaceView) {
        this.view = view
    }

    override fun onFrame() {
        val v = view ?: return
        val src = source ?: return
        if (!streaming || v.width < 2 || v.height < 2 || !v.holder.surface.isValid) return
        if (!copying.compareAndSet(false, true)) return  // previous frame still on its way: skip this one
        val scale = min(1f, min(maxW.toFloat() / v.width, maxH.toFloat() / v.height))
        val w = max(2, (v.width * scale).toInt() and 1.inv())
        val h = max(2, (v.height * scale).toInt() and 1.inv())
        val bmp = bitmap?.takeIf { it.width == w && it.height == h }
            ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bitmap = it; rgba = null }
        val started = SystemClock.elapsedRealtimeNanos()
        try {
            PixelCopy.request(v, bmp, { result ->
                try {
                    if (result == PixelCopy.SUCCESS) push(src, bmp, started)
                } catch (e: Exception) {
                    Log.w(TAG, "frame", e)
                } finally {
                    copying.set(false)
                }
            }, captureHandler)
        } catch (e: Exception) {
            copying.set(false)
        }
    }

    private fun push(src: VideoSource, bmp: Bitmap, startedNs: Long) {
        if (!streaming) return
        val w = bmp.width
        val h = bmp.height
        val buf = rgba?.takeIf { it.capacity() == w * h * 4 }
            ?: ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder()).also { rgba = it }
        buf.rewind()
        bmp.copyPixelsToBuffer(buf)
        buf.rewind()
        val i420 = JavaI420Buffer.allocate(w, h)
        YuvHelper.ABGRToI420(buf, w * 4, i420.dataY, i420.strideY, i420.dataU, i420.strideU, i420.dataV, i420.strideV, w, h)
        val frame = VideoFrame(i420, 0, startedNs)
        src.capturerObserver.onFrameCaptured(frame)
        frame.release()
        val ms = (SystemClock.elapsedRealtimeNanos() - startedNs) / 1e6
        captureMsAvg = if (captureMsAvg == 0.0) ms else captureMsAvg * 0.95 + ms * 0.05
    }

    // ------------------------------------------------------------ misc

    override fun configure(maxWidth: Int, maxHeight: Int, bitrate: Int, codec: String) {
        maxW = maxWidth
        maxH = maxHeight
        maxBitrate = bitrate
        this.codec = codec
    }

    override fun restartVideo() {
        main.post { if (session != null) startPeer() }
    }

    override fun setTvStats(show: Boolean) {
        showTvStats = show
        send(JSONObject().put("type", "showStats").put("show", show))
    }

    private fun setPhase(phase: CastPhase, message: String?) {
        _status.update { it.copy(phase = phase, message = message) }
    }

    private fun fail(message: String) {
        Log.w(TAG, message)
        _status.update { it.copy(phase = CastPhase.ERROR, message = message) }
    }

    override fun release() {
        stopDiscovery()
        castContext?.sessionManager?.removeSessionManagerListener(sessionListener, CastSession::class.java)
        disconnect()
        runCatching { factory?.dispose() }
        factory = null
        runCatching { egl?.release() }
        egl = null
        captureThread.quitSafely()
    }
}
