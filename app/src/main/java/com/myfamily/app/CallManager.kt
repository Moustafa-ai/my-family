package com.myfamily.app

import android.content.Context
import android.media.AudioManager
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import org.webrtc.AudioSource
import org.webrtc.AudioTrack
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.util.UUID

sealed interface CallUiState {
    data object Idle : CallUiState
    data class Ringing(val incoming: Boolean, val callId: String, val peerId: String, val peerName: String, val peerEmoji: String) : CallUiState
    data class Connecting(val callId: String, val peerId: String, val peerName: String, val peerEmoji: String) : CallUiState
    data class InCall(val callId: String, val peerId: String, val peerName: String, val peerEmoji: String, val startedAt: Long) : CallUiState
    data class Ended(val reason: String) : CallUiState
}

/**
 * بيدير مكالمة صوتية واحدة بين شخصين (WebRTC). شغّال جوه الخدمة الدايمة
 * عشان المكالمة تفضل شغالة حتى لو الشاشة اتقفلت أو المستخدم فتح تطبيق تاني.
 */
object CallManager {
    val state = MutableStateFlow<CallUiState>(CallUiState.Idle)

    private var appCtx: Context? = null
    private var factory: PeerConnectionFactory? = null
    private var pc: PeerConnection? = null
    private var localAudio: AudioTrack? = null
    private var audioSource: AudioSource? = null
    private var meId = ""
    private var peerId = ""
    private var callId = ""
    private var incoming = false
    private var pendingOffer: String? = null
    private var ringTimeoutJob: Job? = null
    private val pendingRemoteIce = mutableListOf<IceCandidate>()
    private var remoteDescSet = false
    private var muted = false
    private var speakerOn = true

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private const val RING_TIMEOUT_MS = 35_000L

    val isMuted: Boolean get() = muted
    val isSpeakerOn: Boolean get() = speakerOn
    val currentCallId: String get() = callId

    /** صوت بس، من غير فيديو — مفيش داعي لمصنع فيديو ولا EGL context. */
    private fun ensureFactory(ctx: Context) {
        if (factory != null) return
        appCtx = ctx.applicationContext
        PeerConnectionFactory.initialize(
            PeerConnectionFactory.InitializationOptions.builder(appCtx).createInitializationOptions()
        )
        factory = PeerConnectionFactory.builder().createPeerConnectionFactory()
    }

    private fun iceServers(): List<PeerConnection.IceServer> = listOf(
        PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer(),
        // TURN عام مجاني (openrelay) للحالات اللي NAT بيمنع الاتصال المباشر فيها
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:80")
            .setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443")
            .setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
        PeerConnection.IceServer.builder("turn:openrelay.metered.ca:443?transport=tcp")
            .setUsername("openrelayproject").setPassword("openrelayproject").createIceServer(),
    )

    private fun setAudioMode(ctx: Context, inCall: Boolean) {
        try {
            val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            if (inCall) {
                am.mode = AudioManager.MODE_IN_COMMUNICATION
                am.isSpeakerphoneOn = speakerOn
            } else {
                am.mode = AudioManager.MODE_NORMAL
                am.isSpeakerphoneOn = false
            }
        } catch (_: Exception) {
        }
    }

    private fun createPeerConnection(ctx: Context) {
        val f = factory ?: return
        val constraints = MediaConstraints()
        val conn = f.createPeerConnection(
            PeerConnection.RTCConfiguration(iceServers()).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            },
            object : PeerConnection.Observer {
                override fun onIceCandidate(c: IceCandidate) {
                    val json = JSONObject()
                        .put("mid", c.sdpMid ?: "")
                        .put("mline", c.sdpMLineIndex)
                        .put("cand", c.sdp)
                        .toString()
                    sendSignal(type = "voip_ice", ice = json)
                }

                override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
                override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                    if (s == PeerConnection.IceConnectionState.CONNECTED) {
                        scope.launch { onConnected() }
                    } else if (s == PeerConnection.IceConnectionState.FAILED) {
                        scope.launch { endCall("فشل الاتصال", notifyPeer = true) }
                    }
                }
                override fun onIceConnectionReceivingChange(b: Boolean) {}
                override fun onIceGatheringChange(s: PeerConnection.IceGatheringState) {}
                override fun onSignalingChange(s: PeerConnection.SignalingState) {}
                override fun onAddStream(s: MediaStream) {}
                override fun onRemoveStream(s: MediaStream) {}
                override fun onDataChannel(d: org.webrtc.DataChannel) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(r: org.webrtc.RtpReceiver, s: Array<out MediaStream>) {}
            },
        )
        pc = conn

        val src = f.createAudioSource(MediaConstraints())
        audioSource = src
        val track = f.createAudioTrack("mf_audio", src)
        track.setEnabled(true)
        localAudio = track
        conn?.addTrack(track, listOf("mf_stream"))
    }

    private fun onConnected() {
        val s = state.value
        if (s is CallUiState.Connecting) {
            state.value = CallUiState.InCall(s.callId, s.peerId, s.peerName, s.peerEmoji, System.currentTimeMillis())
        }
    }

    // ---------------- طالب المكالمة ----------------
    fun startOutgoing(ctx: Context, me: String, toId: String, toName: String, toEmoji: String) {
        if (state.value != CallUiState.Idle) return
        meId = me
        peerId = toId
        callId = UUID.randomUUID().toString()
        incoming = false
        remoteDescSet = false
        pendingRemoteIce.clear()
        try {
            ensureFactory(ctx)
            setAudioMode(ctx, true)
            createPeerConnection(ctx)
            state.value = CallUiState.Connecting(callId, toId, toName, toEmoji)

            pc?.createOffer(object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription) {
                    pc?.setLocalDescription(object : SdpObserver {
                        override fun onSetSuccess() {
                            sendSignal(type = "voip_offer", sdp = desc.description, sdpType = "offer")
                        }
                        override fun onSetFailure(e: String?) { endCall("فشل بدء المكالمة", notifyPeer = false) }
                        override fun onCreateSuccess(d: SessionDescription?) {}
                        override fun onCreateFailure(e: String?) {}
                    }, desc)
                }
                override fun onCreateFailure(e: String?) { endCall("فشل بدء المكالمة", notifyPeer = false) }
                override fun onSetSuccess() {}
                override fun onSetFailure(e: String?) {}
            }, MediaConstraints())

            ringTimeoutJob?.cancel()
            ringTimeoutJob = scope.launch {
                delay(RING_TIMEOUT_MS)
                if (state.value is CallUiState.Connecting) endCall("محدش رد", notifyPeer = true)
            }
        } catch (e: Throwable) {
            android.util.Log.e("CallManager", "startOutgoing failed", e)
            endCall("التليفون مش بيدعم المكالمات", notifyPeer = false)
        }
    }

    // ---------------- مكالمة واردة ----------------
    /** لما يوصل عرض مكالمة (voip_offer) وإحنا في وضع الراحة. بيورّي شاشة القبول/الرفض بس. */
    fun incomingOffer(ctx: Context, me: String, fromId: String, fromName: String, fromEmoji: String, cid: String, sdp: String) {
        if (state.value != CallUiState.Idle) {
            // مشغول في مكالمة تانية بالفعل: نرفض تلقائي
            meId = me
            peerId = fromId
            callId = cid
            sendSignal(type = "voip_end")
            return
        }
        meId = me
        peerId = fromId
        callId = cid
        pendingOffer = sdp
        incoming = true
        try {
            ensureFactory(ctx)
        } catch (e: Throwable) {
            android.util.Log.e("CallManager", "ensureFactory failed", e)
            endCall("التليفون مش بيدعم المكالمات", notifyPeer = true)
            return
        }
        state.value = CallUiState.Ringing(true, cid, fromId, fromName, fromEmoji)
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            if (state.value is CallUiState.Ringing) endCall("فاتت", notifyPeer = true)
        }
    }

    fun accept(ctx: Context) {
        val offer = pendingOffer ?: return
        val s = state.value as? CallUiState.Ringing ?: return
        ringTimeoutJob?.cancel()
        try {
            setAudioMode(ctx, true)
            createPeerConnection(ctx)
        } catch (e: Throwable) {
            android.util.Log.e("CallManager", "accept failed", e)
            endCall("فشل قبول المكالمة", notifyPeer = true)
            return
        }
        state.value = CallUiState.Connecting(callId, s.peerId, s.peerName, s.peerEmoji)
        pc?.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                remoteDescSet = true
                drainRemoteIce()
                pc?.createAnswer(object : SdpObserver {
                    override fun onCreateSuccess(desc: SessionDescription) {
                        pc?.setLocalDescription(object : SdpObserver {
                            override fun onSetSuccess() {
                                sendSignal(type = "voip_answer", sdp = desc.description, sdpType = "answer")
                            }
                            override fun onSetFailure(e: String?) {}
                            override fun onCreateSuccess(d: SessionDescription?) {}
                            override fun onCreateFailure(e: String?) {}
                        }, desc)
                    }
                    override fun onCreateFailure(e: String?) { endCall("فشل الرد", notifyPeer = true) }
                    override fun onSetSuccess() {}
                    override fun onSetFailure(e: String?) {}
                }, MediaConstraints())
            }
            override fun onSetFailure(e: String?) { endCall("فشل الرد", notifyPeer = true) }
            override fun onCreateSuccess(d: SessionDescription?) {}
            override fun onCreateFailure(e: String?) {}
        }, SessionDescription(SessionDescription.Type.OFFER, offer))
    }

    fun decline() {
        endCall("مرفوضة", notifyPeer = true)
    }

    // ---------------- إشارات واردة من الطرف التاني ----------------
    fun onRemoteAnswer(cid: String, sdp: String) {
        if (cid != callId) return
        pc?.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() { remoteDescSet = true; drainRemoteIce() }
            override fun onSetFailure(e: String?) {}
            override fun onCreateSuccess(d: SessionDescription?) {}
            override fun onCreateFailure(e: String?) {}
        }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    fun onRemoteIce(cid: String, json: String) {
        if (cid != callId) return
        try {
            val j = JSONObject(json)
            val cand = IceCandidate(j.getString("mid"), j.getInt("mline"), j.getString("cand"))
            if (remoteDescSet) pc?.addIceCandidate(cand) else pendingRemoteIce.add(cand)
        } catch (_: Exception) {
        }
    }

    private fun drainRemoteIce() {
        pendingRemoteIce.forEach { pc?.addIceCandidate(it) }
        pendingRemoteIce.clear()
    }

    fun onRemoteEnd(cid: String) {
        if (cid != callId) return
        endCall("أنهى المكالمة", notifyPeer = false)
    }

    // ---------------- تحكم أثناء المكالمة ----------------
    fun toggleMute(): Boolean {
        muted = !muted
        localAudio?.setEnabled(!muted)
        return muted
    }

    fun toggleSpeaker(ctx: Context): Boolean {
        speakerOn = !speakerOn
        try {
            (ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager).isSpeakerphoneOn = speakerOn
        } catch (_: Exception) {
        }
        return speakerOn
    }

    fun hangup() {
        endCall("انتهت المكالمة", notifyPeer = true)
    }

    private fun sendSignal(type: String, sdp: String? = null, sdpType: String? = null, ice: String? = null) {
        if (meId.isEmpty() || peerId.isEmpty()) return
        FamilyRepo.send(
            FamilyEvent(
                type = type, from = meId, fromName = Prefs.name(appCtx ?: return), to = peerId,
                callId = callId, sdp = sdp, sdpType = sdpType, ice = ice, ts = System.currentTimeMillis(),
            )
        )
    }

    /**
     * شبكة أمان: لو مفيش مكالمة شغالة دلوقتي، يتأكد إن وضع الصوت في النظام طبيعي.
     * بيصلّح أي أثر سايب من محاولة مكالمة فشلت أو اتقفلت فجأة قبل ما تتنضّف صح.
     */
    fun resetAudioIfIdle(ctx: Context) {
        if (state.value == CallUiState.Idle) {
            try {
                val am = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                if (am.mode != AudioManager.MODE_NORMAL) am.mode = AudioManager.MODE_NORMAL
                if (am.isSpeakerphoneOn) am.isSpeakerphoneOn = false
            } catch (_: Exception) {
            }
        }
    }

    private fun endCall(reason: String, notifyPeer: Boolean) {
        ringTimeoutJob?.cancel()
        if (notifyPeer && peerId.isNotEmpty() && callId.isNotEmpty()) sendSignal(type = "voip_end")
        try { pc?.close() } catch (_: Exception) {}
        try { pc?.dispose() } catch (_: Exception) {}
        pc = null
        try { audioSource?.dispose() } catch (_: Exception) {}
        audioSource = null
        localAudio = null
        pendingRemoteIce.clear()
        remoteDescSet = false
        pendingOffer = null
        muted = false
        appCtx?.let { setAudioMode(it, false) }
        peerId = ""
        callId = ""
        state.value = CallUiState.Ended(reason)
        scope.launch { delay(1200); if (state.value is CallUiState.Ended) state.value = CallUiState.Idle }
    }
}
