package com.myfamily.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (Prefs.memberId(context).isNotEmpty() && FamilyRepo.signedIn) {
            Perms.startService(context)
        }
    }
}
