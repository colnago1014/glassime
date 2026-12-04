package com.colna.glassime

import android.content.Context

/** 拼音候选。词典是构建时从 Rime 的 luna_pinyin 压出来的 assets/pinyin.tsv。 */
object PinyinEngine {

    private const val ASSET = "pinyin.tsv"

    @Volatile
    private var table: Map<String, Array<String>>? = null

    @Volatile
    private var loading = false

    private var onLoaded: (() -> Unit)? = null

    /** 词典加载完通知一次，界面好刷新候选。 */
    fun setOnLoaded(callback: () -> Unit) {
        onLoaded = callback
        if (table != null) callback()
    }

    fun candidates(context: Context, pinyin: String): List<String> {
        if (pinyin.isEmpty()) return emptyList()
        val map = ensureLoaded(context) ?: return emptyList()
        return map[pinyin]?.toList() ?: emptyList()
    }

    /** 预热，别等第一次输入才去读文件。 */
    fun warmUp(context: Context) {
        if (table != null || loading) return
        loading = true
        Thread { ensureLoaded(context.applicationContext) }.apply { isDaemon = true }.start()
    }

    private fun ensureLoaded(context: Context): Map<String, Array<String>>? {
        table?.let { return it }
        synchronized(this) {
            table?.let { return it }
            return try {
                val started = System.currentTimeMillis()
                val loaded = HashMap<String, Array<String>>(24000)
                context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        val tab = line.indexOf('\t')
                        if (tab <= 0) continue
                        val key = line.substring(0, tab)
                        val words = line.substring(tab + 1).split(' ').filter { it.isNotEmpty() }
                        if (words.isNotEmpty()) loaded[key] = words.toTypedArray()
                    }
                }
                table = loaded
                android.util.Log.d(
                    "GlassIME",
                    "pinyin dict loaded ${loaded.size} in ${System.currentTimeMillis() - started}ms",
                )
                onLoaded?.let { cb ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post(cb)
                }
                loaded
            } catch (t: Throwable) {
                android.util.Log.e("GlassIME", "pinyin dict load failed", t)
                table = emptyMap()
                emptyMap()
            } finally {
                loading = false
            }
        }
    }
}
