package com.colna.glassime

import android.content.Context

/** 英文单词补全。词表是 google-10000-english，按词频排序，取前 8000 个常用词。 */
object EnglishEngine {

    private const val ASSET = "english.txt"
    private const val MAX_WORDS = 8000

    @Volatile
    private var words: List<String>? = null

    fun suggest(context: Context, prefix: String, limit: Int = 6): List<String> {
        if (prefix.length < 2) return emptyList()
        val list = ensureLoaded(context) ?: return emptyList()
        val lower = prefix.lowercase()
        val out = ArrayList<String>(limit)
        for (w in list) {
            if (w.startsWith(lower)) {
                out.add(w)
                if (out.size >= limit) break
            }
        }
        return out
    }

    private fun ensureLoaded(context: Context): List<String>? {
        words?.let { return it }
        synchronized(this) {
            words?.let { return it }
            return try {
                val loaded = ArrayList<String>(MAX_WORDS)
                context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        val w = line.trim()
                        if (w.length in 2..20 && w.all { it in 'a'..'z' }) {
                            loaded.add(w)
                            if (loaded.size >= MAX_WORDS) break
                        }
                    }
                }
                words = loaded
                loaded
            } catch (_: Throwable) {
                words = emptyList()
                emptyList()
            }
        }
    }
}
