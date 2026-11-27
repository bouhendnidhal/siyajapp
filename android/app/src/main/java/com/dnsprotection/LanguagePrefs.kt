package com.dnsprotection

import android.content.Context

internal object LanguagePrefs {
  private const val STORE = "language"
  private const val KEY = "selected"

  fun read(context: Context): String =
    context.getSharedPreferences(STORE, Context.MODE_PRIVATE).getString(KEY, "en") ?: "en"

  fun save(context: Context, language: String) {
    require(language == "en" || language == "ar") { "Unsupported language" }
    context.getSharedPreferences(STORE, Context.MODE_PRIVATE).edit().putString(KEY, language).apply()
  }
}
