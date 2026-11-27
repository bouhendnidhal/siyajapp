package com.dnsprotection

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.util.Log

class ProtectionBootReceiver : BroadcastReceiver() {
  override fun onReceive(context: Context, intent: Intent) {
    if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
    val desired = context.getSharedPreferences("protection", Context.MODE_PRIVATE).getBoolean("enabled", false)
    if (!desired || VpnService.prepare(context) != null) return
    try {
      val service = Intent(context, ProtectionVpnService::class.java)
      if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(service) else context.startService(service)
    } catch (error: Exception) {
      Log.w("DnsProtectionVpn", "Background VPN restart was denied by Android", error)
    }
  }
}
