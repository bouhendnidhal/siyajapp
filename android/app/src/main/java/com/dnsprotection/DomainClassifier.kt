package com.dnsprotection

import android.content.Context
import java.net.IDN
import java.util.Locale

internal enum class Risk {
  ADULT, PHISHING, MALWARE, SUSPICIOUS, UNKNOWN;
  val canBypass: Boolean get() = this == PHISHING || this == MALWARE
}

internal class DomainClassifier(context: Context) {
  private val lists = mapOf(
    Risk.ADULT to load(context, "adult.txt"),
    Risk.PHISHING to load(context, "phishing.txt"),
    Risk.MALWARE to load(context, "malware.txt"),
    Risk.SUSPICIOUS to load(context, "suspicious.txt"),
  )

  fun classify(name: String): Risk {
    val domain = normalize(name) ?: return Risk.UNKNOWN
    for (risk in listOf(Risk.ADULT, Risk.PHISHING, Risk.MALWARE, Risk.SUSPICIOUS)) {
      val entries = lists[risk] ?: continue
      var suffix = domain
      while (true) {
        if (entries.contains(suffix)) return risk
        val dot = suffix.indexOf('.')
        if (dot < 0) break
        suffix = suffix.substring(dot + 1)
      }
    }
    return Risk.UNKNOWN
  }

  private fun load(context: Context, file: String): Set<String> {
    val domains = HashSet<String>()
    context.assets.open("blocklists/$file").bufferedReader().useLines { lines ->
      lines.forEach { raw ->
        var line = raw.substringBefore('#').trim()
        if (line.startsWith("||")) line = line.removePrefix("||").substringBefore('^')
        if (line.startsWith("0.0.0.0 ") || line.startsWith("127.0.0.1 ")) {
          line = line.split(Regex("\\s+")).getOrNull(1).orEmpty()
        }
        normalize(line)?.let(domains::add)
      }
    }
    return domains
  }

  companion object {
    fun normalize(raw: String): String? = try {
      val value = IDN.toASCII(raw.trim().trimEnd('.').lowercase(Locale.ROOT))
      if (value.length > 253 || !value.contains('.') || value.split('.').any {
          it.isEmpty() || it.length > 63 || it.startsWith('-') || it.endsWith('-') ||
            !it.all { c -> c.isLetterOrDigit() || c == '-' }
        }) null else value
    } catch (_: Exception) { null }
  }
}
