package com.minimalist.launcher.focus

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** No foreground service is started at boot. A reboot interrupts, rather than completes, focus. */
class FocusBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val store = FocusStore.get(context)
                val timer = store.read()
                val restored = timer.tick(SystemClock.elapsedRealtime(), System.currentTimeMillis(), FocusService.bootCount(context))
                if (restored != timer) store.write(restored)
                FocusDnd(context).release()
            } catch (e: Exception) {
                Log.w("FocusBootReceiver", "Focus recovery deferred until next open", e)
            } finally {
                pending.finish()
            }
        }
    }
}
