package com.colna.glassime

import android.content.Context

/** 拼音候选。词典是构建时从 Rime 的 luna_pinyin 压出来的 assets/pinyin.tsv。 */
object PinyinEngine {

    private const val ASSET = "pinyin.tsv"

    @Volatile
    private var table: Map<String, Array<String>>? = null

    /** 文件里是按词频排过序的，保留这个顺序，前缀联想时优先出高频词。 */
    @Volatile
    private var order: List<String>? = null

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

    /** 前缀联想：输入 nih 就能联想到 nihao 的词。按词频顺序扫，扫够就停。 */
    fun prefixCandidates(context: Context, prefix: String, limit: Int = 9): List<String> {
        if (prefix.length < 2) return emptyList()
        val map = ensureLoaded(context) ?: return emptyList()
        val keys = order ?: return emptyList()
        val out = ArrayList<String>(limit)
        val seen = HashSet<String>()
        var scanned = 0
        for (k in keys) {
            if (++scanned > 60000) break
            if (!k.startsWith(prefix)) continue
            val words = map[k] ?: continue
            for (w in words) {
                if (seen.add(w)) {
                    out.add(w)
                    if (out.size >= limit) return out
                }
            }
        }
        return out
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
                val keys = ArrayList<String>(90000)
                context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    for (line in lines) {
                        val tab = line.indexOf('\t')
                        if (tab <= 0) continue
                        val key = line.substring(0, tab)
                        val words = line.substring(tab + 1).split(' ').filter { it.isNotEmpty() }
                        if (words.isNotEmpty()) {
                            loaded[key] = words.toTypedArray()
                            keys.add(key)
                        }
                    }
                }
                table = loaded
                order = keys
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
