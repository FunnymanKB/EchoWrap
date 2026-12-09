package com.echowrap.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.echowrap.app.EchoWrapApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Automatically rebinds MediaTrackerService and restarts the silent keep-alive
 * monitor after phone reboot or app update.
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED &&
            action != "android.intent.action.QUICKBOOT_POWERON"
        ) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val hasNotifAccess = context.packageName in
                    NotificationManagerCompat.getEnabledListenerPackages(context)
                if (hasNotifAccess) {
                    MediaTrackerService.requestServiceRebind(context)
                    val app = context.applicationContext as? EchoWrapApp
                    val cfg = app?.preferences?.configFlow?.first()
                    if (cfg?.trackingEnabled == true && cfg.keepAliveMonitor) {
                        MonitorKeepAliveService.start(context)
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
