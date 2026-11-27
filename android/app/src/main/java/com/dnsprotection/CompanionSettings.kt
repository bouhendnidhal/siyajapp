package com.dnsprotection

import android.content.Context
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File

internal data class CompanionSettings(
  val character: String = "shield",
  val size: String = "medium",
  val position: String = "right",
  val animations: Boolean = true,
  val imagePath: String = "",
) {
  fun toJson() = JSONObject()
    .put("character", character)
    .put("size", size)
    .put("position", position)
    .put("animations", animations)
    .put("imagePath", imagePath)
}

internal object CompanionPrefs {
  private fun file(context: Context) = AtomicFile(File(context.filesDir, "companion-settings.json"))
  fun imageDirectory(context: Context): File =
    File(context.filesDir, "companion-images").also { it.mkdirs() }

  @Synchronized fun read(context: Context): CompanionSettings = try {
    val raw = String(file(context).openRead().use { it.readBytes() }, Charsets.UTF_8)
    parse(context, JSONObject(raw))
  } catch (_: Exception) { CompanionSettings() }

  @Synchronized fun save(context: Context, settings: CompanionSettings) {
    val target = file(context)
    val stream = target.startWrite()
    try {
      stream.write(settings.toJson().toString().toByteArray(Charsets.UTF_8))
      target.finishWrite(stream)
    } catch (error: Exception) {
      target.failWrite(stream)
      throw error
    }
  }

  fun parse(context: Context, raw: JSONObject): CompanionSettings {
    val character = raw.optString("character").takeIf {
      it in setOf("shield", "bear", "robot", "cat", "ghost", "custom")
    } ?: "shield"
    val size = raw.optString("size").takeIf { it in setOf("small", "medium", "large") } ?: "medium"
    val position = raw.optString("position").takeIf { it == "left" || it == "right" } ?: "right"
    val path = raw.optString("imagePath")
    val directory = imageDirectory(context).canonicalFile
    val safePath = try {
      File(path).canonicalFile.takeIf {
        path.isNotEmpty() && it.parentFile == directory && it.isFile && it.length() <= 6_000_000L
      }?.absolutePath ?: ""
    } catch (_: Exception) { "" }
    return CompanionSettings(
      character = if (character == "custom" && safePath.isEmpty()) "shield" else character,
      size = size,
      position = position,
      animations = raw.optBoolean("animations", true),
      imagePath = safePath,
    )
  }
}
