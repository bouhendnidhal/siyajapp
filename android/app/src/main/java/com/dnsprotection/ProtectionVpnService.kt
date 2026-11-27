package com.dnsprotection

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.net.VpnService
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.util.Log
import java.io.FileInputStream
import java.io.FileOutputStream
import java.net.InetAddress
import java.net.Socket
import java.util.LinkedHashMap
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicInteger
import javax.net.SocketFactory
import okhttp3.Dns
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class ProtectionVpnService : VpnService() {
  private var tunnel: ParcelFileDescriptor? = null
  private val workers = ThreadPoolExecutor(4, 4, 0, TimeUnit.MILLISECONDS, ArrayBlockingQueue(256), ThreadPoolExecutor.AbortPolicy())
  private val writeLock = Any()
  private lateinit var classifier: DomainClassifier
  private lateinit var companion: FloatingCompanion
  private lateinit var client: OkHttpClient
  private lateinit var connectivity: ConnectivityManager
  private val networkCallback = object : ConnectivityManager.NetworkCallback() {
    override fun onAvailable(network: Network) { resetNetworkState() }
    override fun onLost(network: Network) { resetNetworkState() }
  }
  private data class CacheEntry(val bytes: ByteArray, val until: Long)
  private val cache = object : LinkedHashMap<String, CacheEntry>(256, .75f, true) {
    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, CacheEntry>?) = size > 512
  }

  override fun onCreate() {
    super.onCreate()
    instance = this
    companion = FloatingCompanion(
      this,
      onAllowDangerous = { domain ->
        synchronized(exceptions) {
          exceptions[domain] = System.currentTimeMillis() + 10 * 60_000L
        }
        try { RiskHistory.markAction(this, domain, "allowed_10m") }
        catch (error: Exception) { Log.w(TAG, "Could not update risk action", error) }
      },
      onLeave = { domain ->
        try { RiskHistory.markAction(this, domain, "left_site") }
        catch (error: Exception) { Log.w(TAG, "Could not update risk action", error) }
      },
    )
    client = OkHttpClient.Builder()
      .dns(object : Dns {
        override fun lookup(hostname: String): List<InetAddress> =
          if (hostname == "cloudflare-dns.com") listOf(InetAddress.getByName("1.1.1.1"), InetAddress.getByName("1.0.0.1"))
          else Dns.SYSTEM.lookup(hostname)
      })
      .socketFactory(object : SocketFactory() {
        override fun createSocket(): Socket = Socket().also { protect(it) }
        override fun createSocket(host: String, port: Int): Socket = createSocket().also { it.connect(java.net.InetSocketAddress(host, port)) }
        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket = createSocket().also { it.bind(java.net.InetSocketAddress(localHost, localPort)); it.connect(java.net.InetSocketAddress(host, port)) }
        override fun createSocket(host: InetAddress, port: Int): Socket = createSocket().also { it.connect(java.net.InetSocketAddress(host, port)) }
        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket = createSocket().also { it.bind(java.net.InetSocketAddress(localAddress, localPort)); it.connect(java.net.InetSocketAddress(address, port)) }
      })
      .connectTimeout(4, java.util.concurrent.TimeUnit.SECONDS)
      .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
      .build()
    connectivity = getSystemService(ConnectivityManager::class.java)
    try {
      connectivity.registerNetworkCallback(
        NetworkRequest.Builder().addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
          .addCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(),
        networkCallback,
      )
    } catch (error: Exception) { Log.w(TAG, "Network callback unavailable", error) }
  }

  private fun resetNetworkState() {
    if (::client.isInitialized) client.connectionPool.evictAll()
    synchronized(cache) { cache.clear() }
  }

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == ACTION_STOP) {
      getSharedPreferences("protection", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
      closeTunnel(); stopSelf(); return Service.START_NOT_STICKY
    }
    if (tunnel != null) return Service.START_STICKY
    try {
      tunnel = Builder()
        .setSession("DNS Protection")
        .setBlocking(true)
        .setMtu(1500)
        .addAddress("10.111.0.2", 32)
        .addDnsServer("10.111.0.1")
        .addRoute("10.111.0.1", 32)
        .addAddress("fd00:111:111::2", 128)
        .addDnsServer("fd00:111:111::1")
        .addRoute("fd00:111:111::1", 128)
        .establish() ?: throw IllegalStateException("VPN permission revoked")
      showNotification()
      val established = tunnel
      Thread({
        try {
          classifier = DomainClassifier(this)
          if (tunnel !== established) return@Thread
          active = true
          lastFailure = ""
          loop()
        } catch (error: Exception) {
          Log.e(TAG, "DNS reader failed", error)
          lastFailure = "DNS reader: ${error.javaClass.simpleName}: ${error.message}"
          getSharedPreferences("protection", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
          closeTunnel()
          stopSelf()
        }
      }, "dns-vpn-reader").start()
    } catch (error: Exception) {
      Log.e(TAG, "VPN startup failed", error)
      lastFailure = "VPN startup: ${error.javaClass.simpleName}: ${error.message}"
      getSharedPreferences("protection", MODE_PRIVATE).edit().putBoolean("enabled", false).apply()
      closeTunnel()
      stopSelf()
      return Service.START_NOT_STICKY
    }
    return Service.START_STICKY
  }

  private fun showNotification() {
    val arabic = LanguagePrefs.read(this) == "ar"
    val manager = getSystemService(NotificationManager::class.java)
    manager.createNotificationChannel(NotificationChannel("protection",
      if (arabic) "حماية DNS" else "DNS protection", NotificationManager.IMPORTANCE_LOW))
    val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
    val stop = PendingIntent.getService(this, 1,
      Intent(this, ProtectionVpnService::class.java).setAction(ACTION_STOP),
      PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = Notification.Builder(this, "protection")
      .setSmallIcon(android.R.drawable.ic_lock_lock)
      .setContentTitle(if (arabic) "حماية DNS مفعّلة" else "DNS Protection active")
      .setContentText(if (arabic) "تُفحص النطاقات الخطرة على جهازك" else "Risky domains are checked locally")
      .setContentIntent(open)
      .setOngoing(true)
      .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel,
        if (arabic) "إيقاف الحماية" else "Stop protection", stop).build())
      .build()
    if (Build.VERSION.SDK_INT >= 34) startForeground(1001, notification, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED)
    else startForeground(1001, notification)
  }

  private fun loop() {
    val descriptor = tunnel ?: return
    try {
      FileInputStream(descriptor.fileDescriptor).use { input ->
        FileOutputStream(descriptor.fileDescriptor).use { output ->
          val buffer = ByteArray(32767)
          while (active && tunnel === descriptor) {
            val length = input.read(buffer)
            if (length <= 0) break
            val packet = IpPacket.decode(buffer.copyOf(length), length) ?: continue
            try {
              workers.execute {
                val answer = resolve(packet.query) ?: return@execute
                val reply = packet.reply(answer) ?: return@execute
                try { synchronized(writeLock) { output.write(reply) } }
                catch (error: Exception) { Log.e(TAG, "VPN write failed", error); lastFailure = "VPN write failed" }
              }
            } catch (_: RejectedExecutionException) { dropped.incrementAndGet() }
          }
        }
      }
    } catch (error: Exception) {
      if (active) { Log.e(TAG, "VPN read failed", error); lastFailure = "VPN read: ${error.javaClass.simpleName}: ${error.message}" }
    }
    if (tunnel === descriptor) { closeTunnel(); stopSelf() }
  }

  private fun resolve(query: ByteArray): ByteArray? {
    queries.incrementAndGet()
    val question = DnsWire.question(query) ?: return null
    val domain = DomainClassifier.normalize(question.name) ?: return DnsWire.error(query, question, 2)
    val risk = classifier.classify(domain)
    if (risk != Risk.UNKNOWN) {
      val bypass = synchronized(exceptions) { exceptions[domain] ?: 0L }
      if (risk == Risk.ADULT || (risk.canBypass && bypass < System.currentTimeMillis())) {
        blocked.incrementAndGet()
        lastDomain = domain; lastRisk = risk.name
        try { RiskHistory.record(this, domain, risk, "blocked") }
        catch (error: Exception) { Log.w(TAG, "Could not save risk event", error) }
        companion.showRisk(domain, risk)
        return DnsWire.error(query, question, 3)
      }
      if (risk == Risk.SUSPICIOUS) {
        warnings.incrementAndGet()
        lastDomain = domain; lastRisk = risk.name
        try { RiskHistory.record(this, domain, risk, "warned") }
        catch (error: Exception) { Log.w(TAG, "Could not save risk event", error) }
        companion.showRisk(domain, risk)
      }
    }
    val key = query.copyOfRange(2, query.size).joinToString("") { (it.toInt() and 255).toString(16).padStart(2, '0') }
    synchronized(cache) { cache[key]?.takeIf { it.until > System.currentTimeMillis() }?.let { return it.bytes.copyOf().also { copy -> copy[0] = query[0]; copy[1] = query[1] } } }
    return try {
      val request = Request.Builder().url("https://cloudflare-dns.com/dns-query")
        .header("Accept", "application/dns-message")
        .post(query.toRequestBody("application/dns-message".toMediaType())).build()
      client.newCall(request).execute().use { response ->
        val bytes = if (response.isSuccessful) response.body?.bytes() else null
        if (bytes != null && bytes.size >= 12) {
          forwarded.incrementAndGet()
          lastFailure = ""
          synchronized(cache) { cache[key] = CacheEntry(bytes, System.currentTimeMillis() + 30_000) }
          bytes
        } else {
          upstreamFailures.incrementAndGet()
          lastFailure = "DNS resolver returned HTTP ${response.code}"
          DnsWire.error(query, question, 2)
        }
      }
    } catch (error: Exception) {
      upstreamFailures.incrementAndGet()
      lastFailure = "DNS resolver: ${error.javaClass.simpleName}: ${error.message}"
      Log.e(TAG, "DNS resolver failed", error)
      DnsWire.error(query, question, 2)
    }
  }

  private fun closeTunnel() {
    active = false
    if (::companion.isInitialized) companion.close()
    val descriptor = tunnel
    tunnel = null
    try { descriptor?.close() } catch (_: Exception) { }
    try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Exception) { }
  }

  override fun onRevoke() { closeTunnel(); stopSelf() }
  override fun onDestroy() {
    closeTunnel()
    if (instance === this) instance = null
    if (::connectivity.isInitialized) {
      try { connectivity.unregisterNetworkCallback(networkCallback) } catch (_: Exception) { }
    }
    workers.shutdownNow()
    super.onDestroy()
  }

  companion object {
    private const val TAG = "DnsProtectionVpn"
    const val ACTION_STOP = "com.dnsprotection.STOP"
    @Volatile var active = false
    val blocked = AtomicInteger(0)
    val warnings = AtomicInteger(0)
    val queries = AtomicInteger(0)
    val forwarded = AtomicInteger(0)
    val upstreamFailures = AtomicInteger(0)
    val dropped = AtomicInteger(0)
    @Volatile var lastFailure = ""
    @Volatile var lastDomain = ""
    @Volatile var lastRisk = ""
    val exceptions = HashMap<String, Long>()
    @Volatile var instance: ProtectionVpnService? = null
  }

  fun previewCompanion(): Boolean {
    if (!active || !Settings.canDrawOverlays(this)) return false
    companion.showRisk("preview.example", Risk.SUSPICIOUS, true)
    return true
  }

  fun refreshCompanion() {
    if (::companion.isInitialized) companion.refreshSettings()
  }

  fun refreshLanguage() {
    refreshCompanion()
    if (active) showNotification()
  }
}
