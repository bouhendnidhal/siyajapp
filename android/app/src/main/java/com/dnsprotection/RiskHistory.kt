package com.dnsprotection

import android.content.Context
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal object RiskHistory {
  private const val LIMIT = 300
  private const val DEDUPE_MS = 60_000L

  private fun file(context: Context) = AtomicFile(File(context.filesDir, "risk-history.json"))

  private fun read(context: Context): JSONArray = try {
    JSONArray(String(file(context).openRead().use { it.readBytes() }, Charsets.UTF_8))
  } catch (_: Exception) { JSONArray() }

  private fun write(context: Context, items: JSONArray) {
    val target = file(context)
    val stream = target.startWrite()
    try {
      stream.write(items.toString().toByteArray(Charsets.UTF_8))
      target.finishWrite(stream)
    } catch (error: Exception) {
      target.failWrite(stream)
      throw error
    }
  }

  @Synchronized fun list(context: Context): String = read(context).toString()

  @Synchronized fun record(context: Context, domain: String, risk: Risk, action: String) {
    if (risk == Risk.UNKNOWN) return
    val now = System.currentTimeMillis()
    val current = read(context)
    for (index in 0 until current.length()) {
      val item = current.optJSONObject(index) ?: continue
      if (item.optString("domain") == domain && item.optString("category") == risk.name &&
        now - item.optLong("timestamp") < DEDUPE_MS) return
    }
    val event = JSONObject()
      .put("id", UUID.randomUUID().toString())
      .put("domain", domain)
      .put("category", risk.name)
      .put("action", action)
      .put("timestamp", now)
    val next = JSONArray()
    next.put(event)
    for (index in 0 until minOf(current.length(), LIMIT - 1)) next.put(current.getJSONObject(index))
    write(context, next)
  }

  @Synchronized fun markAction(context: Context, domain: String, action: String) {
    val items = read(context)
    for (index in 0 until items.length()) {
      val item = items.optJSONObject(index) ?: continue
      if (item.optString("domain") == domain && System.currentTimeMillis() - item.optLong("timestamp") < 10 * 60_000L) {
        item.put("action", action)
        write(context, items)
        return
      }
    }
  }

  @Synchronized fun delete(context: Context, id: String) {
    val current = read(context)
    val next = JSONArray()
    for (index in 0 until current.length()) {
      val item = current.optJSONObject(index) ?: continue
      if (item.optString("id") != id) next.put(item)
    }
    write(context, next)
  }

  @Synchronized fun clear(context: Context) { write(context, JSONArray()) }
}
