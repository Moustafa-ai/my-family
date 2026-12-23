package com.myfamily.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.myfamily.app.data.FamilyEvent

object Notifier {
    const val CH_SVC = "service_v1"
    const val CH_MSG = "messages_v1"
    const val CH_ALERT = "alerts_v1"
    const val CH_CALL = "calls_v1"
    const val ID_CALL = 3
    const val ID_SERVICE = 1
    const val ID_ALERT = 2

    fun ensureChannels(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_SVC, "شغّال في الخلفية", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                description = "عشان العيلة تفضل متصلة ببعض"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MSG, "رسائل العيلة", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_ALERT, "نداء العيلة", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // الصوت بيشغله AlertPlayer بصوت عالي
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
                setBypassDnd(true)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_CALL, "المكالمات", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(null, null) // الرنة بيشغلها Ringer
                enableVibration(false)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
    }

    fun showIncomingCall(c: Context, name: String) {
        val i = Intent(c, CallActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val pi = PendingIntent.getActivity(c, 888, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CH_CALL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("📞 $name بيتصل بيك")
            .setContentText("اضغط عشان تردّ")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        notify(c, ID_CALL, n)
    }

    fun cancelIncomingCall(c: Context) {
        try { c.getSystemService(NotificationManager::class.java).cancel(ID_CALL) } catch (_: Exception) {}
    }

    fun showMissedCall(c: Context, ev: FamilyEvent) {
        val n = NotificationCompat.Builder(c, CH_MSG)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("📞 مكالمة فائتة من ${ev.fromName}")
            .setContentText("اضغط عشان تكلمه")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(c, ev.from))
            .build()
        notify(c, 400 + (ev.from.hashCode() and 0x0FFFFFFF) % 100000, n)
    }

    fun openApp(c: Context, target: String): PendingIntent {
        val i = Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("chat", target)
        return PendingIntent.getActivity(c, target.hashCode(), i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }

    fun serviceNotification(c: Context): Notification =
        NotificationCompat.Builder(c, CH_SVC)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("My Family 💜")
            .setContentText("العيلة كلها بتحب بعض")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openApp(c, "home"))
            .build()

    private fun notify(c: Context, id: Int, n: Notification) {
        try {
            c.getSystemService(NotificationManager::class.java).notify(id, n)
        } catch (_: Exception) {
        }
    }

    fun showMessage(c: Context, ev: FamilyEvent) {
        val target = if (ev.to == "all") "all" else if (ev.to == "parents") "home" else ev.from
        val body = if (ev.lat != null && ev.text.isBlank()) "📍 بعت لك موقعه" else ev.text
        val n = NotificationCompat.Builder(c, CH_MSG)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(if (ev.to == "all") "${ev.fromName} 👨‍👩‍👧‍👦" else ev.fromName)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openApp(c, target))
            .build()
        notify(c, 100 + (ev.from.hashCode() and 0x0FFFFFFF) % 100000, n)
    }

    fun showMissed(c: Context, ev: FamilyEvent) {
        val label = if (ev.type == "sos") "🆘 استغاثة فاتتك من ${ev.fromName}" else "📣 فاتك نداء من ${ev.fromName}"
        val n = NotificationCompat.Builder(c, CH_MSG)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(label)
            .setContentText("اتصل بيه أو ابعتله رسالة")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(c, if (ev.type == "sos") "home" else ev.from))
            .build()
        notify(c, 200 + (ev.from.hashCode() and 0x0FFFFFFF) % 100000, n)
    }

    fun alertIntent(c: Context, ev: FamilyEvent): Intent =
        Intent(c, AlertActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra("from", ev.from)
            .putExtra("name", ev.fromName)
            .putExtra("type", ev.type)
            .putExtra("text", ev.text)
            .putExtra("lat", ev.lat ?: Double.NaN)
            .putExtra("lng", ev.lng ?: Double.NaN)

    fun showAlert(c: Context, ev: FamilyEvent) {
        val pi = PendingIntent.getActivity(
            c, 777, alertIntent(c, ev), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val title = if (ev.type == "sos") "🆘 ${ev.fromName} محتاج مساعدة!" else "📣 ${ev.fromName} بينادي عليك!"
        val n = NotificationCompat.Builder(c, CH_ALERT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText("اضغط عشان تردّ")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setOngoing(true)
            .setAutoCancel(false)
            .setContentIntent(pi)
            .setFullScreenIntent(pi, true)
            .build()
        notify(c, ID_ALERT, n)
    }

    fun showInfo(c: Context, title: String, text: String, target: String = "home") {
        val n = NotificationCompat.Builder(c, CH_MSG)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openApp(c, target))
            .build()
        notify(c, 300, n)
    }

    fun showInstallPrompt(c: Context, confirm: Intent) {
        val pi = PendingIntent.getActivity(c, 900, confirm, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(c, CH_MSG)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("🆕 تحديث My Family جاهز")
            .setContentText("اضغط هنا وبعدها \"تحديث\" عشان يتثبت")
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .build()
        notify(c, 301, n)
    }

    fun cancelAlert(c: Context) {
        try { c.getSystemService(NotificationManager::class.java).cancel(ID_ALERT) } catch (_: Exception) {}
    }
}
