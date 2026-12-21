package com.myfamily.app

import android.annotation.SuppressLint
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.BatteryManager
import android.os.Bundle
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import com.myfamily.app.data.FamilyEvent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * الخدمة الدايمة: بتسمع للرسائل/النداءات، وبتبعت موقع الجهاز وحالته.
 * بتستخدم LocationManager العادي (مش Google Play Services) عشان تشتغل على هواوي كمان.
 */
class FamilyService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var evJob: Job? = null
    private var hbJob: Job? = null
    private var lm: LocationManager? = null
    private var meId: String = ""
    private var lastAlarmId = ""
    private var updating = false

    private var lastLoc: Location? = null
    private var lastLocAt = 0L
    private var lastWritten: Location? = null
    private var lastWriteAt = 0L

    private val listener = object : LocationListener {
        override fun onLocationChanged(location: Location) { onFix(location) }
        override fun onProviderEnabled(provider: String) {}
        override fun onProviderDisabled(provider: String) {}
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        Notifier.ensureChannels(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        enterForeground()
        val me = Prefs.memberId(this)
        if (me.isEmpty() || !FamilyRepo.signedIn) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        meId = me
        startEvents(me)
        startHeartbeat(me)
        startLocation()
        return START_STICKY
    }

    private fun enterForeground() {
        val n = Notifier.serviceNotification(this)
        val special = ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        val withLoc = ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION or special
        try {
            ServiceCompat.startForeground(
                this, Notifier.ID_SERVICE, n,
                if (Perms.hasLocation(this)) withLoc else special
            )
        } catch (e: Exception) {
            Log.w(TAG, "startForeground (location) failed, retry specialUse", e)
            try {
                ServiceCompat.startForeground(this, Notifier.ID_SERVICE, n, special)
            } catch (e2: Exception) {
                Log.e(TAG, "startForeground failed", e2)
            }
        }
    }

    // ---------------- الأحداث ----------------
    private fun startEvents(me: String) {
        evJob?.cancel()
        val now = System.currentTimeMillis()
        var last = Prefs.lastTs(this)
        if (last == 0L) { last = now; Prefs.setLastTs(this, now) }
        val since = maxOf(last, now - 24L * 3600_000L)
        evJob = scope.launch {
            FamilyRepo.newEvents(since).catch { Log.w(TAG, "events flow", it) }.collect { handle(it, me) }
        }
    }

    private fun handle(ev: FamilyEvent, me: String) {
        if (ev.ts > Prefs.lastTs(this)) Prefs.setLastTs(this, ev.ts)
        if (ev.from == me) return
        val isParent = Prefs.role(this) == "parent"
        val forMe = ev.to == "all" || ev.to == me || (ev.to == "parents" && isParent)
        if (!forMe) return

        val age = System.currentTimeMillis() - ev.ts
        when (ev.type) {
            "update" -> remoteUpdate()
            "call", "sos" -> {
                if (ev.id == lastAlarmId) return
                lastAlarmId = ev.id
                if (age < 3 * 60_000L) fireAlarm(ev) else Notifier.showMissed(this, ev)
            }
            else -> {
                val peer = if (ev.to == "all") "all" else ev.from
                if (UiState.foreground && UiState.openThread == peer) return
                Notifier.showMessage(this, ev)
            }
        }
    }

    /** أمر تحديث من الأهل: نزّل آخر نسخة في الخلفية وجهّزها للتثبيت. */
    private fun remoteUpdate() {
        if (updating) return
        updating = true
        scope.launch {
            try {
                val info = Updater.check(this@FamilyService) ?: return@launch
                val f = Updater.download(this@FamilyService, info) {}
                if (!Updater.install(this@FamilyService, f, openSettings = false)) {
                    Notifier.showInfo(
                        this@FamilyService, "🆕 فيه تحديث للتطبيق",
                        "افتح التطبيق ← الإعدادات ← التحديثات (محتاج تسمح بالتثبيت مرة واحدة)"
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "remote update failed", e)
            } finally {
                updating = false
            }
        }
    }

    private fun fireAlarm(ev: FamilyEvent) {
        AlertPlayer.start(this)
        Notifier.showAlert(this, ev)
        try { startActivity(Notifier.alertIntent(this, ev)) } catch (_: Exception) {}
    }

    // ---------------- نبض الحياة ----------------
    private fun startHeartbeat(me: String) {
        hbJob?.cancel()
        hbJob = scope.launch {
            while (isActive) {
                FamilyRepo.heartbeat(me, battery())
                delay(4 * 60_000L)
            }
        }
    }

    private fun battery(): Int {
        val b = (getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
            .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (b in 0..100) b else -1
    }

    // ---------------- الموقع ----------------
    @SuppressLint("MissingPermission")
    private fun startLocation() {
        val m = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        lm = m
        try { m.removeUpdates(listener) } catch (_: Exception) {}
        if (!Perms.hasLocation(this)) return
        for (p in listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)) {
            try {
                if (m.allProviders.contains(p)) {
                    m.requestLocationUpdates(p, 30_000L, 20f, listener, Looper.getMainLooper())
                    val l = m.getLastKnownLocation(p)
                    if (l != null && System.currentTimeMillis() - l.time < 10 * 60_000L) onFix(l)
                }
            } catch (e: Exception) {
                Log.w(TAG, "location provider $p failed", e)
            }
        }
    }

    private fun onFix(l: Location) {
        val now = System.currentTimeMillis()
        val prev = lastLoc
        // تجاهل قراءة الشبكة الأسوأ بكتير من قراءة GPS لسه جديدة
        if (prev != null && l.provider != prev.provider &&
            l.accuracy > prev.accuracy * 2 && now - lastLocAt < 2 * 60_000L
        ) return
        lastLoc = l
        lastLocAt = now

        if (now - lastWriteAt < 20_000L) return
        val w = lastWritten
        val moved = w == null || l.distanceTo(w) >= 20f
        if (!moved && now - lastWriteAt < 5 * 60_000L) return

        lastWritten = l
        lastWriteAt = now
        val t = if (l.time > 0) l.time else now
        FamilyRepo.updateLocation(meId, l.latitude, l.longitude, l.accuracy, t, battery())
    }

    override fun onDestroy() {
        try { lm?.removeUpdates(listener) } catch (_: Exception) {}
        scope.cancel()
        super.onDestroy()
    }

    companion object { private const val TAG = "FamilyService" }
}
