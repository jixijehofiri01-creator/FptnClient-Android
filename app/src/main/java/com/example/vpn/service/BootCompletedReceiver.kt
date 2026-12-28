package com.example.vpn.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import com.example.FptnApplication
import com.example.core.logging.AppLogStore
import com.example.vpn.root.RootShellManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Automatically reconnects FPTN VPN after device reboot when the user explicitly
 * enables "Auto-start VPN on boot" in Settings -> Additional.
 */
class BootCompletedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) {
            return
        }
        val app = context.applicationContext as? FptnApplication ?: return
        val pendingResult = goAsync()
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val repo = app.container.repository
                val settings = repo.getSettings()
                if (!settings.autoStartOnBoot) return@launch
                val hasServers = repo.profilesFlow.first().any { it.enabled && it.servers.isNotEmpty() }
                if (!hasServers) return@launch

                val useStealthRoot = settings.useRootMode &&
                    (RootShellManager.isRootAvailable.value || RootShellManager.hasSuBinaryOnDevice())
                val canStart = useStealthRoot || runCatching { VpnService.prepare(context) == null }.getOrDefault(false)
                if (canStart) {
                    AppLogStore.info("BootReceiver", "Auto-starting FPTN VPN on $action (root=$useStealthRoot)")
                    FptnVpnService.startConnect(context.applicationContext, null)
                } else {
                    AppLogStore.warn("BootReceiver", "Skipping boot auto-start: Android VPN consent is not granted")
                }
            } catch (t: Throwable) {
                AppLogStore.warn("BootReceiver", "Boot auto-start skipped: ${t.message}")
            } finally {
                pendingResult.finish()
            }
        }
    }
}
