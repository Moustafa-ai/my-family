package com.myfamily.app

import android.content.Context
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import org.webrtc.DataChannel
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.PeerConnection
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.util.UUID

/**
 * نقل ملف من موبايل لموبايل مباشرة (WebRTC data channel). الملف ما بيتخزنش على السيرفر.
 * المستقبِل هو اللي بيطلب: file_req ← file_offer ← file_answer ← file_ice ← البيانات.
 * كل الحالة بتتعدل على الـ main thread بس.
 */
object FileTransfer {
    /** fileId ← النسبة المئوية لملف بينزل دلوقتي. */
    val progress = MutableStateFlow<Map<String, Int>>(emptyMap())

    private class Session(
        val ctx: Context, val xid: String, val me: String, val peer: String,
        val fileId: String, val sending: Boolean,
    ) {
        var pc: PeerConnection? = null
        var dc: DataChannel? = null
        var name = ""
        var size = 0L
        var received = 0L
        var out: FileOutputStream? = null
        var remoteSet = false
        val pendingIce = mutableListOf<IceCandidate>()
        var watchdog: Job? = null
        var sender: Job? = null
    }

    private val sessions = HashMap<String, Session>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private const val CHUNK = 16 * 1024
    private const val IDLE_MS = 40_000L

    // ---------------- المستقبِل ----------------
    /** سجّل إن فيه ملف محتاج أنزّله، وحاول دلوقتي. */
    fun want(ctx: Context, me: String, ev: FamilyEvent) {
        if (!SharedFiles.validId(ev.fileId) || ev.from == me) return
        if (ev.fileSize <= 0 || ev.fileSize > SharedFiles.MAX_BYTES) return
        val f = SharedFiles.file(ctx, ev.fileId, ev.fileName)
        if (f.exists()) return
        SharedFiles.dir(ctx, ev.fileId).mkdirs()
        File(SharedFiles.dir(ctx, ev.fileId), ".want").writeText(
            JSONObject().put("from", ev.from).put("name", ev.fileName).put("size", ev.fileSize).toString()
        )
        request(ctx, me, ev.fileId)
    }

    /** محاولة تانية لكل الملفات اللي لسه ما نزلتش (لو الراسل كان مقفول). */
    fun retryPending(ctx: Context, me: String) {
        SharedFiles.root(ctx).listFiles()?.forEach {
            if (File(it, ".want").exists()) request(ctx, me, it.name)
        }
    }

    private fun request(ctx: Context, me: String, fileId: String) {
        scope.launch {
            if (me.isEmpty() || sessions.values.any { !it.sending && it.fileId == fileId }) return@launch
            // ملف واحد أو اتنين في المرة
            if (sessions.values.count { !it.sending } >= 2) return@launch
            val want = try {
                JSONObject(File(SharedFiles.dir(ctx, fileId), ".want").readText())
            } catch (e: Exception) {
                return@launch
            }
            val s = Session(ctx.applicationContext, UUID.randomUUID().toString(), me, want.getString("from"), fileId, false)
            s.name = want.getString("name")
            s.size = want.getLong("size")
            sessions[s.xid] = s
            progress.update { it + (fileId to 0) }
            touch(s)
            signal(s, "file_req")
        }
    }

    // ---------------- إشارات واردة ----------------
    fun handle(ctx: Context, me: String, ev: FamilyEvent) {
        val app = ctx.applicationContext
        scope.launch {
            try {
                val old = kotlin.math.abs(System.currentTimeMillis() - ev.ts) > 2 * 60_000L
                when (ev.type) {
                    "file_req" -> if (!old) serve(app, me, ev)
                    "file_offer" -> sessions[ev.callId]?.let { if (!it.sending && !old) answer(it, ev.sdp ?: return@launch) }
                    "file_answer" -> sessions[ev.callId]?.let { if (it.sending) setRemote(it, SessionDescription.Type.ANSWER, ev.sdp ?: return@launch) {} }
                    "file_ice" -> sessions[ev.callId]?.let { addIce(it, ev.ice ?: return@launch) }
                    "file_end" -> sessions[ev.callId]?.let {
                        // الراسل معندوش الملف خلاص: ما نحاولش تاني
                        if (!it.sending) File(SharedFiles.dir(it.ctx, it.fileId), ".want").delete()
                        close(it)
                    }
                }
                Unit
            } catch (e: Throwable) {
                android.util.Log.e("FileTransfer", "signal ${ev.type} failed", e)
            }
        }
    }

    // ---------------- الراسل ----------------
    private suspend fun serve(ctx: Context, me: String, ev: FamilyEvent) {
        val fileId = ev.text
        if (!SharedFiles.validId(fileId) || sessions.containsKey(ev.callId)) return
        if (sessions.values.count { it.sending } >= 3) return
        val dir = SharedFiles.dir(ctx, fileId)
        val allowed = try { File(dir, ".to").readText() } catch (e: Exception) { "" }
        val file = dir.listFiles()?.firstOrNull { !it.name.startsWith(".") && !it.name.endsWith(".part") }
        val s = Session(ctx, ev.callId, me, ev.from, fileId, true)
        if (file == null || (allowed != "all" && allowed != ev.from)) {
            signal(s, "file_end")
            return
        }
        s.name = file.name
        s.size = file.length()
        sessions[s.xid] = s
        touch(s)
        val conn = connect(s) ?: return close(s)
        val dc = conn.createDataChannel("f", DataChannel.Init().apply { ordered = true })
        s.dc = dc
        dc.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previous: Long) {}
            override fun onStateChange() {
                scope.launch { if (sessions[s.xid] === s && s.sender == null && dc.state() == DataChannel.State.OPEN) stream(s, file) }
            }
            override fun onMessage(buffer: DataChannel.Buffer) {
                // المستقبِل بيبعت "ok" لما الملف يوصل كامل
                scope.launch { if (sessions[s.xid] === s) close(s) }
            }
        })
        conn.createOffer(sdp(onCreate = { desc ->
            conn.setLocalDescription(sdp(onSet = { scope.launch { if (sessions[s.xid] === s) signal(s, "file_offer", sdp = desc.description) } }), desc)
        }), MediaConstraints())
    }

    private fun stream(s: Session, file: File) {
        s.sender = scope.launch {
            try {
                file.inputStream().use { input ->
                    val buf = ByteArray(CHUNK)
                    while (true) {
                        val n = withContext(Dispatchers.IO) { input.read(buf) }
                        if (n < 0) break
                        val dc = s.dc ?: return@launch
                        while (dc.bufferedAmount() > 1_000_000L) delay(30)
                        if (!dc.send(DataChannel.Buffer(ByteBuffer.wrap(buf.copyOf(n)), true))) error("send failed")
                        touch(s)
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("FileTransfer", "send failed", e)
                close(s)
            }
        }
    }

    private suspend fun answer(s: Session, offer: String) {
        if (s.pc != null) return
        val conn = connect(s) ?: return close(s)
        setRemote(s, SessionDescription.Type.OFFER, offer) {
            conn.createAnswer(sdp(onCreate = { desc ->
                conn.setLocalDescription(sdp(onSet = { scope.launch { if (sessions[s.xid] === s) signal(s, "file_answer", sdp = desc.description) } }), desc)
            }), MediaConstraints())
        }
    }

    private fun onChunk(s: Session, bytes: ByteArray) {
        try {
            val dir = SharedFiles.dir(s.ctx, s.fileId).apply { mkdirs() }
            val part = File(dir, SharedFiles.safeName(s.name) + ".part")
            val out = s.out ?: FileOutputStream(part).also { s.out = it }
            out.write(bytes)
            s.received += bytes.size
            if (s.received > s.size) error("bigger than expected")
            touch(s)
            val pct = (s.received * 100 / s.size).toInt()
            if (progress.value[s.fileId] != pct) progress.update { it + (s.fileId to pct) }
            if (s.received == s.size) {
                out.close()
                s.out = null
                if (!part.renameTo(SharedFiles.file(s.ctx, s.fileId, s.name))) error("rename failed")
                File(dir, ".want").delete()
                s.dc?.send(DataChannel.Buffer(ByteBuffer.wrap("ok".toByteArray()), false))
                // نستنى شوية عشان الـ ok توصل قبل ما نقفل
                scope.launch {
                    delay(2_000)
                    close(s)
                    retryPending(s.ctx, s.me)
                }
                progress.update { it - s.fileId }
            }
        } catch (e: Exception) {
            android.util.Log.w("FileTransfer", "receive failed", e)
            close(s)
        }
    }

    // ---------------- مشترك ----------------
    private suspend fun connect(s: Session): PeerConnection? {
        val stun = PeerConnection.IceServer.builder("stun:stun.l.google.com:19302").createIceServer()
        val servers = try { listOf(stun) + TurnConfig.fetch() } catch (e: Exception) { listOf(stun) }
        if (sessions[s.xid] !== s) return null
        val factory = CallManager.peerFactory(s.ctx) ?: return null
        val conn = factory.createPeerConnection(
            PeerConnection.RTCConfiguration(servers).apply { sdpSemantics = PeerConnection.SdpSemantics.UNIFIED_PLAN },
            object : PeerConnection.Observer {
                override fun onIceCandidate(c: IceCandidate) {
                    val json = JSONObject().put("mid", c.sdpMid ?: "").put("mline", c.sdpMLineIndex).put("cand", c.sdp).toString()
                    scope.launch { if (sessions[s.xid] === s) signal(s, "file_ice", ice = json) }
                }
                override fun onDataChannel(d: DataChannel) {
                    // المستقبِل
                    d.registerObserver(object : DataChannel.Observer {
                        override fun onBufferedAmountChange(previous: Long) {}
                        override fun onStateChange() {}
                        override fun onMessage(buffer: DataChannel.Buffer) {
                            // البيانات صالحة جوه الدالة دي بس، فبننسخها
                            val bytes = ByteArray(buffer.data.remaining())
                            buffer.data.get(bytes)
                            scope.launch { if (sessions[s.xid] === s) onChunk(s, bytes) }
                        }
                    })
                    scope.launch { if (sessions[s.xid] === s) s.dc = d }
                }
                override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) {
                    if (state == PeerConnection.IceConnectionState.FAILED) scope.launch { close(s) }
                }
                override fun onIceCandidatesRemoved(c: Array<out IceCandidate>) {}
                override fun onIceConnectionReceivingChange(b: Boolean) {}
                override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {}
                override fun onSignalingChange(state: PeerConnection.SignalingState) {}
                override fun onAddStream(stream: MediaStream) {}
                override fun onRemoveStream(stream: MediaStream) {}
                override fun onRenegotiationNeeded() {}
                override fun onAddTrack(r: org.webrtc.RtpReceiver, streams: Array<out MediaStream>) {}
            },
        )
        s.pc = conn
        return conn
    }

    private fun setRemote(s: Session, type: SessionDescription.Type, desc: String, then: () -> Unit) {
        s.pc?.setRemoteDescription(sdp(onSet = {
            scope.launch {
                if (sessions[s.xid] !== s) return@launch
                s.remoteSet = true
                s.pendingIce.forEach { s.pc?.addIceCandidate(it) }
                s.pendingIce.clear()
                then()
            }
        }), SessionDescription(type, desc))
    }

    private fun addIce(s: Session, json: String) {
        val j = JSONObject(json)
        val c = IceCandidate(j.getString("mid"), j.getInt("mline"), j.getString("cand"))
        if (s.remoteSet) s.pc?.addIceCandidate(c) else s.pendingIce.add(c)
    }

    private fun sdp(onCreate: (SessionDescription) -> Unit = {}, onSet: () -> Unit = {}) = object : SdpObserver {
        override fun onCreateSuccess(d: SessionDescription) = onCreate(d)
        override fun onSetSuccess() = onSet()
        override fun onCreateFailure(e: String?) {}
        override fun onSetFailure(e: String?) {}
    }

    private fun signal(s: Session, type: String, sdp: String? = null, ice: String? = null) {
        FamilyRepo.send(
            FamilyEvent(
                type = type, from = s.me, fromName = Prefs.name(s.ctx), to = s.peer,
                text = s.fileId, callId = s.xid, sdp = sdp, ice = ice, ts = System.currentTimeMillis(),
            )
        )
    }

    /** لو مفيش أي تقدم لمدة طويلة نقفل (الراسل غالباً مش متصل). */
    private fun touch(s: Session) {
        s.watchdog?.cancel()
        s.watchdog = scope.launch { delay(IDLE_MS); close(s) }
    }

    private fun close(s: Session) {
        if (sessions[s.xid] !== s) return
        sessions.remove(s.xid)
        s.watchdog?.cancel()
        s.sender?.cancel()
        try { s.out?.close() } catch (_: Exception) {}
        s.out = null
        try { s.dc?.unregisterObserver() } catch (_: Exception) {}
        try { s.dc?.close() } catch (_: Exception) {}
        try { s.dc?.dispose() } catch (_: Exception) {}
        s.dc = null
        try { s.pc?.close() } catch (_: Exception) {}
        try { s.pc?.dispose() } catch (_: Exception) {}
        s.pc = null
        if (!s.sending) progress.update { it - s.fileId }
    }
}
