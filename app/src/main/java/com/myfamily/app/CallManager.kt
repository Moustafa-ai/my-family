package com.myfamily.app

import android.content.Context
import android.media.AudioManager
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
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
    private var connectedAt = 0L
    @Volatile private var localRelay = false
    @Volatile private var remoteRelay = false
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

    private val stun: PeerConnection.IceServer
        get() = PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
    @Volatile private var turnError = ""

    /** نفس المصنع بيستخدمه نقل الملفات. */
    fun peerFactory(ctx: Context): PeerConnectionFactory? {
        ensureFactory(ctx)
        return factory
    }

    /** STUN + سيرفر التحويل المتسجل في الإعدادات. لو مش متاح بنكمل بالاتصال المباشر. */
    private suspend fun iceServers(): List<PeerConnection.IceServer> = try {
        turnError = ""
        listOf(stun) + TurnConfig.fetch()
    } catch (e: Exception) {
        turnError = e.message ?: ""
        listOf(stun)
    }

    /** اختبار من الإعدادات: هل نقدر ناخد عنوان تحويل (relay) فعلاً؟ من غير ميكروفون. */
    suspend fun testRelay(ctx: Context): String {
        val servers = try { TurnConfig.fetch() } catch (e: Exception) { return "❌ ${e.message}" }
        var conn: PeerConnection? = null
        return try {
            ensureFactory(ctx)
            val found = CompletableDeferred<Boolean>()
            conn = factory?.createPeerConnection(
                PeerConnection.RTCConfiguration(servers).apply {
                    sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
                    iceTransportsType = PeerConnection.IceTransportsType.RELAY
                },
                object : PeerConnection.Observer {
                    override fun onIceCandidate(c: IceCandidate) {
                        if (c.sdp.contains(" typ relay")) found.complete(true)
                    }
                    override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
                    override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {}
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
            val pcTest = conn ?: return "❌ مقدرتش أبدأ الاختبار"
            pcTest.createDataChannel("test", org.webrtc.DataChannel.Init())
            pcTest.createOffer(object : SdpObserver {
                override fun onCreateSuccess(desc: SessionDescription) {
                    pcTest.setLocalDescription(object : SdpObserver {
                        override fun onSetSuccess() {}
                        override fun onSetFailure(e: String?) { found.complete(false) }
                        override fun onCreateSuccess(d: SessionDescription?) {}
                        override fun onCreateFailure(e: String?) {}
                    }, desc)
                }
                override fun onCreateFailure(e: String?) { found.complete(false) }
                override fun onSetSuccess() {}
                override fun onSetFailure(e: String?) {}
            }, MediaConstraints())
            if (withTimeoutOrNull(12_000) { found.await() } == true) "✅ السيرفر شغال، جرّب المكالمة"
            else "❌ البيانات وصلت بس السيرفر ما ردش من الشبكة دي"
        } catch (e: Throwable) {
            "❌ الاختبار فشل على الموبايل ده"
        } finally {
            try { conn?.close() } catch (_: Exception) {}
            try { conn?.dispose() } catch (_: Exception) {}
        }
    }

    /** سبب مفهوم لفشل الاتصال، حسب مين قدر يوصل لسيرفر التحويل. */
    private fun failReason(): String = "فشل الاتصال\n" + when {
        turnError.isNotEmpty() -> turnError
        !localRelay -> "الموبايل ده مقدرش يوصل لسيرفر التحويل"
        !remoteRelay -> "الطرف التاني مقدرش يوصل لسيرفر التحويل"
        else -> "السيرفر شغال بس الصوت ما اتوصلش"
    }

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

    private fun createPeerConnection(ctx: Context, servers: List<PeerConnection.IceServer>) {
        val f = factory ?: return
        val constraints = MediaConstraints()
        val conn = f.createPeerConnection(
            PeerConnection.RTCConfiguration(servers).apply {
                sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN
            },
            object : PeerConnection.Observer {
                override fun onIceCandidate(c: IceCandidate) {
                    if (c.sdp.contains(" typ relay")) localRelay = true
                    val json = JSONObject()
                        .put("mid", c.sdpMid ?: "")
                        .put("mline", c.sdpMLineIndex)
                        .put("cand", c.sdp)
                        .toString()
                    sendSignal(type = "voip_ice", ice = json)
                }

                override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
                override fun onIceConnectionChange(s: PeerConnection.IceConnectionState) {
                    if (s == PeerConnection.IceConnectionState.CONNECTED ||
                        s == PeerConnection.IceConnectionState.COMPLETED
                    ) {
                        scope.launch { onConnected() }
                    } else if (s == PeerConnection.IceConnectionState.FAILED) {
                        scope.launch { endCall(failReason(), notifyPeer = true) }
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
            ringTimeoutJob?.cancel()
            connectedAt = System.currentTimeMillis()
            state.value = CallUiState.InCall(s.callId, s.peerId, s.peerName, s.peerEmoji, connectedAt)
        }
    }

    // ---------------- طالب المكالمة ----------------
    fun startOutgoing(ctx: Context, me: String, toId: String, toName: String, toEmoji: String) {
        if (state.value != CallUiState.Idle) return
        meId = me
        peerId = toId
        callId = UUID.randomUUID().toString()
        incoming = false
        appCtx = ctx.applicationContext
        connectedAt = 0L
        localRelay = false
        remoteRelay = false
        remoteDescSet = false
        pendingRemoteIce.clear()
        val cid = callId
        state.value = CallUiState.Connecting(cid, toId, toName, toEmoji)
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            if (state.value is CallUiState.Connecting) endCall("محدش رد", notifyPeer = true, status = "missed")
        }
        scope.launch {
            val servers = iceServers()
            if (callId == cid) placeOffer(ctx.applicationContext, servers) // ممكن تكون اتلغت أثناء الانتظار
        }
    }

    private fun placeOffer(ctx: Context, servers: List<PeerConnection.IceServer>) {
        try {
            ensureFactory(ctx)
            setAudioMode(ctx, true)
            createPeerConnection(ctx, servers)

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
        } catch (e: Throwable) {
            android.util.Log.e("CallManager", "startOutgoing failed", e)
            endCall("التليفون مش بيدعم المكالمات", notifyPeer = false)
        }
    }

    // ---------------- مكالمة واردة ----------------
    /** لما يوصل عرض مكالمة (voip_offer) وإحنا في وضع الراحة. بيورّي شاشة القبول/الرفض بس. */
    fun incomingOffer(ctx: Context, me: String, fromId: String, fromName: String, fromEmoji: String, cid: String, sdp: String) {
        if (state.value != CallUiState.Idle) {
            // مشغول في مكالمة تانية بالفعل: نرفض تلقائي من غير ما نلمس المكالمة الشغالة
            if (cid != callId) FamilyRepo.send(
                FamilyEvent(
                    type = "voip_end", from = me, fromName = Prefs.name(ctx), to = fromId,
                    callId = cid, text = "busy", ts = System.currentTimeMillis(),
                )
            )
            return
        }
        meId = me
        peerId = fromId
        callId = cid
        pendingOffer = sdp
        incoming = true
        appCtx = ctx.applicationContext
        connectedAt = 0L
        localRelay = false
        remoteRelay = false
        remoteDescSet = false
        pendingRemoteIce.clear()
        try {
            ensureFactory(ctx)
        } catch (e: Throwable) {
            android.util.Log.e("CallManager", "ensureFactory failed", e)
            endCall("التليفون مش بيدعم المكالمات", notifyPeer = true)
            return
        }
        state.value = CallUiState.Ringing(true, cid, fromId, fromName, fromEmoji)
        Ringer.start(ctx)
        Notifier.showIncomingCall(ctx, fromName)
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            if (state.value is CallUiState.Ringing) endCall("فاتت", notifyPeer = true, status = "missed")
        }
    }

    fun accept(ctx: Context) {
        val offer = pendingOffer ?: return
        val s = state.value as? CallUiState.Ringing ?: return
        ringTimeoutJob?.cancel()
        stopRinging()
        val cid = callId
        state.value = CallUiState.Connecting(cid, s.peerId, s.peerName, s.peerEmoji)
        // لو الاتصال ما اكتملش خلال المهلة نقفل بدل ما الشاشة تفضل معلقة
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            if (state.value is CallUiState.Connecting) endCall(failReason(), notifyPeer = true)
        }
        scope.launch {
            val servers = iceServers()
            if (callId == cid) answerOffer(ctx.applicationContext, offer, servers)
        }
    }

    private fun answerOffer(ctx: Context, offer: String, servers: List<PeerConnection.IceServer>) {
        try {
            setAudioMode(ctx, true)
            createPeerConnection(ctx, servers)
        } catch (e: Throwable) {
            android.util.Log.e("CallManager", "accept failed", e)
            endCall("فشل قبول المكالمة", notifyPeer = true)
            return
        }
        pc?.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() {
                scope.launch { remoteDescSet = true; drainRemoteIce() }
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
        endCall("مرفوضة", notifyPeer = true, status = "declined")
    }

    // ---------------- إشارات واردة من الطرف التاني ----------------
    fun onRemoteAnswer(cid: String, sdp: String) {
        if (cid != callId) return
        // الطرف التاني رد: نوقف مهلة "محدش رد" ونبدأ مهلة إتمام الاتصال
        ringTimeoutJob?.cancel()
        ringTimeoutJob = scope.launch {
            delay(RING_TIMEOUT_MS)
            if (state.value is CallUiState.Connecting) endCall(failReason(), notifyPeer = true)
        }
        pc?.setRemoteDescription(object : SdpObserver {
            override fun onSetSuccess() { scope.launch { remoteDescSet = true; drainRemoteIce() } }
            override fun onSetFailure(e: String?) {}
            override fun onCreateSuccess(d: SessionDescription?) {}
            override fun onCreateFailure(e: String?) {}
        }, SessionDescription(SessionDescription.Type.ANSWER, sdp))
    }

    fun onRemoteIce(cid: String, json: String) {
        if (cid != callId) return
        try {
            val j = JSONObject(json)
            if (j.getString("cand").contains(" typ relay")) remoteRelay = true
            val cand = IceCandidate(j.getString("mid"), j.getInt("mline"), j.getString("cand"))
            if (remoteDescSet) pc?.addIceCandidate(cand) else pendingRemoteIce.add(cand)
        } catch (_: Exception) {
        }
    }

    private fun drainRemoteIce() {
        pendingRemoteIce.forEach { pc?.addIceCandidate(it) }
        pendingRemoteIce.clear()
    }

    fun onRemoteEnd(cid: String, why: String) {
        if (callId.isEmpty() || cid != callId) return
        when (why) {
            "declined" -> endCall("مرفوضة", notifyPeer = false, status = "declined")
            "busy" -> endCall("مشغول", notifyPeer = false, status = "busy")
            "missed" -> endCall("محدش رد", notifyPeer = false, status = "missed")
            "failed" -> endCall(failReason(), notifyPeer = false)
            else -> endCall("أنهى المكالمة", notifyPeer = false, status = "cancelled")
        }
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
        // قبل الرد: المتصل "لغى"، والمستقبِل "رفض"
        endCall("انتهت المكالمة", notifyPeer = true, status = if (incoming) "declined" else "cancelled")
    }

    private fun stopRinging() {
        Ringer.stop()
        appCtx?.let { Notifier.cancelIncomingCall(it) }
    }

    private fun sendSignal(type: String, sdp: String? = null, sdpType: String? = null, ice: String? = null, text: String = "") {
        if (meId.isEmpty() || peerId.isEmpty()) return
        FamilyRepo.send(
            FamilyEvent(
                type = type, from = meId, fromName = Prefs.name(appCtx ?: return), to = peerId,
                callId = callId, sdp = sdp, sdpType = sdpType, ice = ice, text = text, ts = System.currentTimeMillis(),
            )
        )
    }

    private fun writeLog(status: String) {
        val ctx = appCtx ?: return
        if (meId.isEmpty() || peerId.isEmpty()) return
        val dur = if (connectedAt > 0) ((System.currentTimeMillis() - connectedAt) / 1000).toInt() else 0
        FamilyRepo.send(
            FamilyEvent(
                type = "calllog", from = meId, fromName = Prefs.name(ctx), to = peerId,
                text = status, durationSec = dur, callId = callId, ts = System.currentTimeMillis(),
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

    private fun endCall(reason: String, notifyPeer: Boolean, status: String = "failed") {
        if (callId.isEmpty()) return // المكالمة اتقفلت بالفعل
        ringTimeoutJob?.cancel()
        stopRinging()
        if (notifyPeer && peerId.isNotEmpty()) sendSignal(type = "voip_end", text = status)
        // المتصل بس هو اللي بيكتب سجل المكالمة، عشان ما يتكتبش مرتين
        if (!incoming) writeLog(if (connectedAt > 0) "answered" else status)
        connectedAt = 0L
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
        scope.launch { delay(if (reason.startsWith("فشل")) 6000L else 1200L); if (state.value is CallUiState.Ended) state.value = CallUiState.Idle }
    }
}
