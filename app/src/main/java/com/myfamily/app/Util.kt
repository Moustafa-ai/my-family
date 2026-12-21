package com.myfamily.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast

fun toast(c: Context, s: String) = Toast.makeText(c, s, Toast.LENGTH_SHORT).show()

fun openUrl(c: Context, url: String) {
    try {
        c.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        toast(c, "مش لاقي برنامج يفتح اللينك ده")
    }
}

fun openMapPoint(c: Context, lat: Double, lng: Double, label: String) {
    val geo = Uri.parse("geo:$lat,$lng?q=$lat,$lng(${Uri.encode(label)})")
    try {
        c.startActivity(Intent(Intent.ACTION_VIEW, geo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        openUrl(c, "https://www.openstreetmap.org/?mlat=$lat&mlon=$lng#map=17/$lat/$lng")
    }
}

fun openAddress(c: Context, address: String) {
    val geo = Uri.parse("geo:0,0?q=${Uri.encode(address)}")
    try {
        c.startActivity(Intent(Intent.ACTION_VIEW, geo).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (e: Exception) {
        openUrl(c, "https://www.openstreetmap.org/search?query=${Uri.encode(address)}")
    }
}

fun timeAgo(t: Long, now: Long = System.currentTimeMillis()): String {
    if (t <= 0L) return "لسه محصلش"
    val d = (now - t) / 1000
    return when {
        d < 60 -> "دلوقتي"
        d < 3600 -> "من ${d / 60} دقيقة"
        d < 86400 -> "من ${d / 3600} ساعة"
        else -> "من ${d / 86400} يوم"
    }
}
