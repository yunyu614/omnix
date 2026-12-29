package com.dsh.omnix.core.engines

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * On-demand English -> Simplified Chinese translator for module descriptions
 * with persistent SharedPreferences caching to eliminate repeat network calls.
 */
object TranslationEngine {

    private const val PREF = "omnix_translate_cache_v3"

    fun getCached(context: Context, key: String): String? =
        context.getSharedPreferences(PREF, Context.MODE_PRIVATE).getString(key, null)

    suspend fun translateToZh(context: Context, cacheKey: String, sourceText: String): String =
        withContext(Dispatchers.IO) {
            val clean = sourceText.trim()
            if (clean.isEmpty() || containsMostlyChinese(clean)) return@withContext clean
            getCached(context, cacheKey)?.let { return@withContext it }

            val translated = runCatching {
                val q = URLEncoder.encode(clean.take(500), "UTF-8")
                val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=zh-CN&dt=t&q=$q"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 10_000
                    setRequestProperty("User-Agent", "Mozilla/5.0")
                }
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val arr = JSONArray(raw).getJSONArray(0)
                buildString {
                    for (i in 0 until arr.length()) {
                        append(arr.getJSONArray(i).optString(0, ""))
                    }
                }.trim()
            }.getOrNull().orEmpty()

            if (translated.isNotEmpty()) {
                context.getSharedPreferences(PREF, Context.MODE_PRIVATE)
                    .edit().putString(cacheKey, translated).apply()
                translated
            } else {
                clean
            }
        }

    internal fun containsMostlyChinese(text: String): Boolean {
        val cjk = text.count { it in '\u4E00'..'\u9FFF' }
        return cjk >= 4 && cjk * 3 >= text.length
    }
}
