package com.myfamily.app

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.LiveActivity
import com.myfamily.app.data.Member
import com.myfamily.app.data.PhraseSettings
import com.myfamily.app.data.Prefs
import com.myfamily.app.data.Receipt
import com.myfamily.app.ui.MemberColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface Screen {
    data object Home : Screen
    data class Chat(val to: String) : Screen
    data object Chats : Screen
    data object Calls : Screen
    data class Places(val focus: String?) : Screen
    data object Settings : Screen
    data object Permissions : Screen
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Application get() = getApplication()

    val authed = MutableStateFlow(FamilyRepo.signedIn)
    val members = MutableStateFlow<List<Member>>(emptyList())
    val membersLoaded = MutableStateFlow(false)
    val events = MutableStateFlow<List<FamilyEvent>>(emptyList())
    val myId = MutableStateFlow(Prefs.memberId(ctx))
    val receipts = MutableStateFlow<Map<String, Receipt>>(emptyMap())
    /** مين بيكتب أو بيسجّل دلوقتي (id ← فين وإيه). */
    val activities = MutableStateFlow<Map<String, LiveActivity>>(emptyMap())
    private val rawEvents = MutableStateFlow<List<FamilyEvent>>(emptyList())
    private val lastActAt = HashMap<String, Long>()
    private val actExpiry = HashMap<String, Job>()
    private var firstReceipts = true
    val phrases = MutableStateFlow(PhraseSettings())
    val screen = MutableStateFlow<Screen>(Screen.Home)
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val permsDone = MutableStateFlow(Prefs.permsDone(ctx))

    val update = MutableStateFlow<Updater.Info?>(null)
    val updateStatus = MutableStateFlow<String?>(null)
    val updateProgress = MutableStateFlow<Int?>(null)

    private val jobs = mutableListOf<Job>()

    init {
        // اللي الابن مسحه بيتشال من عنده ومن عند إخواته، والأهل بيفضلوا شايفينه
        viewModelScope.launch {
            combine(rawEvents, myId, members) { list, id, ms ->
                val parent = ms.firstOrNull { it.id == id }?.isParent == true
                if (parent) list else list.map {
                    if (!it.hidden || it.deleted) it
                    else it.copy(text = "🗑️ الرسالة اتمسحت", lat = null, lng = null, voice = null, deleted = true)
                }
            }.collect { events.value = it }
        }
        if (authed.value) {
            startListening()
            checkUpdate(false)
        }
    }

    // ---------- التحديث ----------
    fun checkUpdate(manual: Boolean) {
        if (manual) updateStatus.value = "بدوّر على تحديث…"
        viewModelScope.launch {
            try {
                val i = Updater.check(ctx)
                update.value = i
                if (manual) updateStatus.value = if (i == null) "✅ إنت على آخر نسخة" else null
            } catch (e: Exception) {
                if (manual) updateStatus.value = "⚠️ ${e.message ?: "مفيش اتصال"}"
            }
        }
    }

    fun downloadAndInstall() {
        val i = update.value ?: return
        updateProgress.value = 0
        updateStatus.value = null
        viewModelScope.launch {
            try {
                val f = Updater.download(ctx, i) { updateProgress.value = it }
                updateProgress.value = null
                if (!Updater.install(ctx, f)) {
                    updateStatus.value = "اسمح للتطبيق بالتثبيت من الشاشة اللي اتفتحت، وارجع اضغط \"نزّل وثبّت\" تاني."
                }
            } catch (e: Exception) {
                updateProgress.value = null
                updateStatus.value = "⚠️ ${e.message ?: "فشل التنزيل"}"
            }
        }
    }

    private fun startListening() {
        jobs.forEach { it.cancel() }
        jobs.clear()
        jobs += viewModelScope.launch {
            FamilyRepo.membersFlow().catch { }.collect { members.value = it; membersLoaded.value = true }
        }
        jobs += viewModelScope.launch {
            FamilyRepo.eventsFlow(System.currentTimeMillis() - 30L * 24 * 3600_000)
                .catch { }.collect { list ->
                    rawEvents.value = list
                    // رسالة اتمسحت: نمسح ملفها من الموبايل
                    list.filter { it.deleted && it.fileId.isNotEmpty() }.forEach { SharedFiles.remove(ctx, it.fileId) }
                }
        }
        jobs += viewModelScope.launch {
            FamilyRepo.phrasesFlow().catch { }.collect { phrases.value = it }
        }
        jobs += viewModelScope.launch {
            FamilyRepo.receiptsFlow().catch { }.collect { receipts.value = it; updateActivities(it) }
        }
    }

    // ---------- الدخول ----------
    fun login(code: String, create: Boolean) {
        val c = code.trim()
        if (c.length < 6) { error.value = "الكود لازم يكون 6 حروف أو أرقام على الأقل"; return }
        busy.value = true
        error.value = null
        viewModelScope.launch {
            try {
                if (create) FamilyRepo.createFamily(c) else FamilyRepo.joinFamily(c)
                Prefs.setCode(ctx, c)
                authed.value = true
                startListening()
                checkUpdate(false)
            } catch (e: Exception) {
                error.value = friendly(e, create)
            } finally {
                busy.value = false
            }
        }
    }

    private fun friendly(e: Exception, create: Boolean): String = when (e) {
        is FirebaseAuthUserCollisionException -> "العيلة دي متسجلة قبل كده. اضغط \"انضم لعيلتنا\" بنفس الكود."
        is FirebaseAuthInvalidCredentialsException, is FirebaseAuthInvalidUserException ->
            if (create) "الكود مش مقبول" else "الكود غلط، أو العيلة لسه ما اتعملتش (اضغط \"اعمل عيلة جديدة\" أول مرة)."
        is FirebaseAuthWeakPasswordException -> "الكود ضعيف، خليه 6 حروف أو أرقام على الأقل."
        is FirebaseNetworkException -> "مفيش إنترنت دلوقتي 📵"
        else -> "حصلت مشكلة: ${e.localizedMessage ?: e.javaClass.simpleName}"
    }

    fun logout() {
        Perms.stopService(ctx)
        FamilyRepo.signOut()
        Prefs.clearAll(ctx)
        jobs.forEach { it.cancel() }
        jobs.clear()
        members.value = emptyList()
        rawEvents.value = emptyList()
        events.value = emptyList()
        receipts.value = emptyMap()
        activities.value = emptyMap()
        lastActAt.clear()
        firstReceipts = true
        membersLoaded.value = false
        myId.value = ""
        permsDone.value = false
        screen.value = Screen.Home
        authed.value = false
    }

    // ---------- الأعضاء ----------
    fun pickMember(m: Member) {
        Prefs.setMember(ctx, m.id, m.role, m.name)
        myId.value = m.id
        screen.value = Screen.Home
        Perms.startService(ctx)
    }

    fun switchMember() {
        Perms.stopService(ctx)
        Prefs.clearMember(ctx)
        myId.value = ""
        screen.value = Screen.Home
    }

    fun addMember(name: String, role: String, emoji: String, select: Boolean) {
        val color = MemberColors[members.value.size % MemberColors.size]
        val isFirstParent = role == "parent" && members.value.none { it.isParent }
        val m = Member(
            id = FamilyRepo.newMemberId(), name = name, role = role, emoji = emoji, color = color,
            admin = isFirstParent,
        )
        FamilyRepo.addMember(m)
        if (select) pickMember(m)
    }

    fun deleteMember(id: String) = FamilyRepo.deleteMember(id)

    /** لو العيلة لسه مالهاش أدمن، أي حد من الأهل يقدر يبقى الأدمن (بعد كتابة كود العيلة). */
    fun claimAdmin() {
        val m = me() ?: return
        if (m.isParent && members.value.none { it.admin }) FamilyRepo.setAdmin(m.id)
    }

    fun transferAdmin(toId: String) {
        val m = me() ?: return
        if (m.admin) FamilyRepo.setAdmin(toId, m.id)
    }

    fun checkPin(p: String): Boolean {
        val code = Prefs.code(ctx)
        return code.isEmpty() || p.trim() == code
    }

    fun finishPerms() {
        Prefs.setPermsDone(ctx, true)
        permsDone.value = true
        screen.value = Screen.Home
    }

    // ---------- الإرسال ----------
    private fun me(): Member? = members.value.firstOrNull { it.id == myId.value }

    private fun myCoords(): Pair<Double, Double>? {
        Perms.lastKnown(ctx)?.let { return it.latitude to it.longitude }
        val m = me() ?: return null
        return if (m.hasLoc) m.lat!! to m.lng!! else null
    }

    fun sendVoice(to: String, b64: String, durationSec: Int) {
        val m = me() ?: return
        FamilyRepo.send(
            FamilyEvent(
                type = "msg", from = m.id, fromName = m.name, to = to,
                text = "🎤 رسالة صوتية", voice = b64, durationSec = durationSec, ts = System.currentTimeMillis(),
            )
        )
    }

    fun markSeen(thread: String, ts: Long) {
        val id = myId.value
        if (id.isEmpty() || (receipts.value[id]?.seen?.get(thread) ?: 0L) >= ts) return
        FamilyRepo.markSeen(id, thread, ts)
    }

    fun markHeard(eventId: String) {
        val id = myId.value
        if (id.isEmpty() || receipts.value[id]?.heard?.contains(eventId) == true) return
        FamilyRepo.markHeard(id, eventId)
    }

    /** الأهل يمسحوا أي رسالة عند الكل. الابن يمسح رسالته بس، وبتفضل ظاهرة للأهل. */
    fun deleteMessage(id: String) {
        val m = me() ?: return
        val ev = rawEvents.value.firstOrNull { it.id == id } ?: return
        if (m.isParent) FamilyRepo.deleteEvent(id)
        else if (ev.from == m.id) FamilyRepo.hideEvent(id)
    }

    fun savePhrases(lines: List<String>, days: Int) = FamilyRepo.savePhrases(PhraseSettings(lines, days))

    fun sendFile(to: String, uri: android.net.Uri, image: Boolean) {
        val m = me() ?: return
        viewModelScope.launch {
            try {
                val i = withContext(Dispatchers.IO) { SharedFiles.import(ctx, uri, image, to) }
                FamilyRepo.send(
                    FamilyEvent(
                        type = "msg", from = m.id, fromName = m.name, to = to,
                        text = if (image) "📷 صورة" else "📄 ${i.name}",
                        fileId = i.id, fileName = i.name, fileSize = i.size, fileMime = i.mime,
                        ts = System.currentTimeMillis(),
                    )
                )
            } catch (e: Throwable) {
                toast(ctx, e.message ?: "معرفتش أبعت الملف")
            }
        }
    }

    fun downloadFile(ev: FamilyEvent) = FileTransfer.want(ctx, myId.value, ev)

    fun setActivity(thread: String, kind: String) {
        val id = myId.value
        if (id.isNotEmpty()) FamilyRepo.setActivity(id, thread, kind)
    }

    // بنعتمد على وقت وصول التحديث على الجهاز ده، مش على ساعة الجهاز التاني
    private fun updateActivities(map: Map<String, Receipt>) {
        for ((id, r) in map) {
            if (id == myId.value || lastActAt[id] == r.actAt) continue
            lastActAt[id] = r.actAt
            if (firstReceipts) continue
            actExpiry.remove(id)?.cancel()
            if (r.actKind.isEmpty()) activities.update { it - id }
            else {
                activities.update { it + (id to LiveActivity(r.actThread, r.actKind)) }
                actExpiry[id] = viewModelScope.launch { delay(9_000); activities.update { it - id } }
            }
        }
        firstReceipts = false
    }

    fun sendMsg(text: String, to: String, withLoc: Boolean = false) {
        val m = me() ?: return
        if (text.isBlank()) return
        val c = if (withLoc) myCoords() else null
        FamilyRepo.send(
            FamilyEvent(
                type = "msg", from = m.id, fromName = m.name, to = to, text = text.trim(),
                lat = c?.first, lng = c?.second, ts = System.currentTimeMillis()
            )
        )
    }

    fun callMember(id: String) {
        val m = me() ?: return
        FamilyRepo.send(
            FamilyEvent(
                type = "call", from = m.id, fromName = m.name, to = id,
                text = "📣 ${m.name} بينادي عليك!", ts = System.currentTimeMillis()
            )
        )
    }

    fun sos() {
        val m = me() ?: return
        val c = myCoords()
        FamilyRepo.send(
            FamilyEvent(
                type = "sos", from = m.id, fromName = m.name, to = "parents",
                text = "🆘 ${m.name} محتاج مساعدة!", lat = c?.first, lng = c?.second,
                ts = System.currentTimeMillis()
            )
        )
    }

    fun setRingerNormal(id: String) {
        val m = me() ?: return
        FamilyRepo.send(
            FamilyEvent(type = "set_ringer", from = m.id, fromName = m.name, to = id, ts = System.currentTimeMillis())
        )
    }

    fun sendUpdateCommand() {
        val m = me() ?: return
        FamilyRepo.send(
            FamilyEvent(type = "update", from = m.id, fromName = m.name, to = "all", text = "update", ts = System.currentTimeMillis())
        )
    }

    fun toParents(text: String) = sendMsg(text, "parents", withLoc = true)

    // ---------- من الإشعارات ----------
    fun handleIntent(intent: Intent?) {
        val t = intent?.getStringExtra("chat") ?: return
        intent.removeExtra("chat")
        screen.value = if (t == "home") Screen.Home else Screen.Chat(t)
    }
}
