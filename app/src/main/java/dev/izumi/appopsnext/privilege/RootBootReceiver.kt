package dev.izumi.appopsnext.privilege

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Enabled only in root mode. In Shizuku mode Shizuku wakes the app when it
 * starts. In root mode nothing does, so the boot broadcast starts the process,
 * and the application then asks for root and starts what the user turned on.
 */
class RootBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
