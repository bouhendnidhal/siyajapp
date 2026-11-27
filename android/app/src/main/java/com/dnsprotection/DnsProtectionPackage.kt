package com.dnsprotection

import android.app.Activity
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.net.Uri
import android.content.Context
import android.Manifest
import android.content.pm.PackageManager
import com.facebook.react.ReactPackage
import com.facebook.react.bridge.ActivityEventListener
import com.facebook.react.bridge.BaseActivityEventListener
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.WritableMap
import com.facebook.react.uimanager.ViewManager
import com.facebook.react.bridge.Arguments
import org.json.JSONObject

class DnsProtectionPackage : ReactPackage {
  override fun createNativeModules(context: ReactApplicationContext) = listOf(DnsProtectionModule(context))
  override fun createViewManagers(context: ReactApplicationContext): List<ViewManager<*, *>> = emptyList()
}

class DnsProtectionModule(private val context: ReactApplicationContext) : ReactContextBaseJavaModule(context) {
  private var pending: Promise? = null
  private val listener: ActivityEventListener = object : BaseActivityEventListener() {
    override fun onActivityResult(activity: Activity, requestCode: Int, resultCode: Int, data: Intent?) {
      if (requestCode != 9211) return
      val promise = pending ?: return
      pending = null
      if (resultCode == Activity.RESULT_OK) startService(promise) else promise.reject("VPN_DENIED", "VPN permission was denied")
    }
  }

  init { context.addActivityEventListener(listener) }
  override fun getName() = "DnsProtection"

  @ReactMethod fun start(promise: Promise) {
    val permission = VpnService.prepare(context)
    if (permission == null) { startService(promise); return }
    val activity = context.currentActivity ?: run { promise.reject("NO_ACTIVITY", "Open the app to grant VPN permission"); return }
    pending = promise
    activity.startActivityForResult(permission, 9211)
  }

  private fun startService(promise: Promise) {
    try {
      context.getSharedPreferences("protection", Context.MODE_PRIVATE).edit().putBoolean("enabled", true).apply()
      val intent = Intent(context, ProtectionVpnService::class.java)
      if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(intent) else context.startService(intent)
      promise.resolve(true)
    } catch (error: Exception) {
      context.getSharedPreferences("protection", Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
      promise.reject("VPN_START", error)
    }
  }

  @ReactMethod fun stop(promise: Promise) {
    context.getSharedPreferences("protection", Context.MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
    context.startService(Intent(context, ProtectionVpnService::class.java).setAction(ProtectionVpnService.ACTION_STOP))
    promise.resolve(true)
  }

  @ReactMethod fun permissions(promise: Promise) {
    val map: WritableMap = Arguments.createMap()
    map.putBoolean("vpn", VpnService.prepare(context) == null)
    map.putBoolean("overlay", Settings.canDrawOverlays(context))
    map.putBoolean("notifications", Build.VERSION.SDK_INT < 33 ||
      context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED)
    val power = context.getSystemService(PowerManager::class.java)
    map.putBoolean("batteryUnrestricted", power.isIgnoringBatteryOptimizations(context.packageName))
    promise.resolve(map)
  }

  @ReactMethod fun openOverlaySettings(promise: Promise) {
    openSettings(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}")), promise)
  }

  @ReactMethod fun openBatterySettings(promise: Promise) {
    openSettings(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS), promise)
  }

  @ReactMethod fun openVpnSettings(promise: Promise) {
    openSettings(Intent("android.settings.VPN_SETTINGS"), promise)
  }

  @ReactMethod fun previewCompanion(promise: Promise) {
    if (ProtectionVpnService.instance?.previewCompanion() == true) promise.resolve(true)
    else promise.reject("OVERLAY_UNAVAILABLE", "Start protection and allow display over other apps first")
  }

  @ReactMethod fun getRiskHistory(promise: Promise) {
    try { promise.resolve(RiskHistory.list(context)) }
    catch (error: Exception) { promise.reject("HISTORY_READ", error) }
  }

  @ReactMethod fun deleteRiskEvent(id: String, promise: Promise) {
    try { RiskHistory.delete(context, id); promise.resolve(true) }
    catch (error: Exception) { promise.reject("HISTORY_DELETE", error) }
  }

  @ReactMethod fun clearRiskHistory(promise: Promise) {
    try { RiskHistory.clear(context); promise.resolve(true) }
    catch (error: Exception) { promise.reject("HISTORY_CLEAR", error) }
  }

  @ReactMethod fun getCompanionSettings(promise: Promise) {
    try { promise.resolve(CompanionPrefs.read(context).toJson().toString()) }
    catch (error: Exception) { promise.reject("SETTINGS_READ", error) }
  }

  @ReactMethod fun setCompanionSettings(raw: String, promise: Promise) {
    try {
      val settings = CompanionPrefs.parse(context, JSONObject(raw))
      CompanionPrefs.save(context, settings)
      ProtectionVpnService.instance?.refreshCompanion()
      promise.resolve(settings.toJson().toString())
    } catch (error: Exception) { promise.reject("SETTINGS_WRITE", error) }
  }

  @ReactMethod fun getCompanionImageDirectory(promise: Promise) {
    try { promise.resolve(CompanionPrefs.imageDirectory(context).absolutePath) }
    catch (error: Exception) { promise.reject("IMAGE_DIR", error) }
  }

  @ReactMethod fun getLanguage(promise: Promise) {
    promise.resolve(LanguagePrefs.read(context))
  }

  @ReactMethod fun setLanguage(language: String, promise: Promise) {
    try {
      LanguagePrefs.save(context, language)
      ProtectionVpnService.instance?.refreshLanguage()
      promise.resolve(language)
    } catch (error: Exception) { promise.reject("LANGUAGE_WRITE", error) }
  }

  private fun openSettings(intent: Intent, promise: Promise) {
    try {
      intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      context.startActivity(intent)
      promise.resolve(true)
    } catch (error: Exception) { promise.reject("SETTINGS", error) }
  }

  @ReactMethod fun status(promise: Promise) {
    val map: WritableMap = Arguments.createMap()
    map.putBoolean("active", ProtectionVpnService.active)
    map.putInt("blocked", ProtectionVpnService.blocked.get())
    map.putInt("warnings", ProtectionVpnService.warnings.get())
    map.putString("lastDomain", ProtectionVpnService.lastDomain)
    map.putString("lastRisk", ProtectionVpnService.lastRisk)
    map.putString("lastFailure", ProtectionVpnService.lastFailure)
    map.putInt("queries", ProtectionVpnService.queries.get())
    map.putInt("forwarded", ProtectionVpnService.forwarded.get())
    map.putInt("upstreamFailures", ProtectionVpnService.upstreamFailures.get())
    map.putInt("dropped", ProtectionVpnService.dropped.get())
    promise.resolve(map)
  }

  @ReactMethod fun allowTemporarily(domain: String, minutes: Int, promise: Promise) {
    val normalized = DomainClassifier.normalize(domain)
    if (normalized == null || minutes !in 1..60) { promise.reject("INVALID_EXCEPTION", "Invalid domain or duration"); return }
    synchronized(ProtectionVpnService.exceptions) {
      ProtectionVpnService.exceptions[normalized] = System.currentTimeMillis() + minutes * 60_000L
    }
    try { RiskHistory.markAction(context, normalized, "allowed_${minutes}m") }
    catch (_: Exception) { }
    promise.resolve(true)
  }
}
