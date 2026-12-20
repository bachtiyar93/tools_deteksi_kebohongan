package com.tnb.tools_deteksi_kebohongan.ui

import android.content.Context
import org.json.JSONObject
import java.util.Locale

class LanguageAssets private constructor(private val values: JSONObject) {
    fun text(key: String): String = values.getString(key)

    fun formatted(key: String, vararg arguments: Any): String =
        String.format(Locale.getDefault(), text(key), *arguments)

    companion object {
        fun load(context: Context): LanguageAssets {
            val language = if (Locale.getDefault().language == "id") "id" else "en"
            val json = context.assets.open("strings_$language.json").bufferedReader().use {
                it.readText()
            }
            return LanguageAssets(JSONObject(json))
        }
    }
}
