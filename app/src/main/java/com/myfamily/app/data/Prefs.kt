package com.myfamily.app.data

import android.content.Context

object Prefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("mf", Context.MODE_PRIVATE)

    fun memberId(c: Context): String = sp(c).getString("member", "") ?: ""
    fun role(c: Context): String = sp(c).getString("role", "") ?: ""
    fun name(c: Context): String = sp(c).getString("name", "") ?: ""
    fun code(c: Context): String = sp(c).getString("code", "") ?: ""
    fun lastTs(c: Context): Long = sp(c).getLong("lastTs", 0L)
    fun inboxClearedAt(c: Context): Long = sp(c).getLong("inboxCleared", 0L)
    fun setInboxClearedAt(c: Context, t: Long) { sp(c).edit().putLong("inboxCleared", t).apply() }
    fun permsDone(c: Context): Boolean = sp(c).getBoolean("permsDone", false)

    fun lockEnabled(c: Context): Boolean = sp(c).getBoolean("lock", false)
    fun setLockEnabled(c: Context, v: Boolean) { sp(c).edit().putBoolean("lock", v).apply() }

    fun theme(c: Context): Int = sp(c).getInt("theme", 0)
    fun setTheme(c: Context, v: Int) { sp(c).edit().putInt("theme", v).apply() }
    /** خلفية الشات: 0..n جاهزة، -1 صورة من الموبايل. */
    fun chatBg(c: Context): Int = sp(c).getInt("chatBg", 0)
    fun setChatBg(c: Context, v: Int) { sp(c).edit().putInt("chatBg", v).apply() }
    /** "" = رنة الموبايل، "file" = ملف صوت محفوظ، غير كده URI لرنة من رنات الموبايل. */
    fun ringtone(c: Context): String = sp(c).getString("ringtone", "") ?: ""
    fun ringtoneName(c: Context): String = sp(c).getString("ringtoneName", "") ?: ""
    fun setRingtone(c: Context, v: String, name: String) {
        sp(c).edit().putString("ringtone", v).putString("ringtoneName", name).apply()
    }

    fun setMember(c: Context, id: String, role: String, name: String) {
        sp(c).edit().putString("member", id).putString("role", role).putString("name", name).apply()
    }
    fun clearMember(c: Context) {
        sp(c).edit().remove("member").remove("role").remove("name").apply()
    }
    fun setCode(c: Context, code: String) { sp(c).edit().putString("code", code).apply() }
    fun setLastTs(c: Context, ts: Long) { sp(c).edit().putLong("lastTs", ts).apply() }
    fun setPermsDone(c: Context, v: Boolean) { sp(c).edit().putBoolean("permsDone", v).apply() }
    fun clearAll(c: Context) { sp(c).edit().clear().apply() }
}
