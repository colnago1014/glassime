package com.colna.glassime

import android.content.Context

/**
 * 拼音联想。词典是构建时压出来的 assets/pinyin.tsv：
 *   每行 = 完整拼音 <TAB> 音节（空格分隔） <TAB> 候选词（空格分隔）
 *
 * 匹配是音节级的：把输入切成音节片段（整音节或首字母缩写），
 * 再和词条的音节逐一比对，所以 ni / nih / nihy / nihaoma 都能出对应结果。
 * 多出来的片段如果是语气词（呀/啊/吗…），会动态拼成「你好呀」这种。
 */
object PinyinEngine {

    private const val ASSET = "pinyin.tsv"
    private const val MAX_SCAN = 60000
    private const val LIMIT = 9

    private class Entry(
        val syllables: Array<String>,
        val words: Array<String>,
        val score: Int,
    )

    private val particles = listOf(
        "呀" to "ya", "啊" to "a", "吧" to "ba",
        "呢" to "ne", "吗" to "ma", "哦" to "o", "哈" to "ha",
    )

    @Volatile
    private var entries: List<Entry>? = null

    @Volatile
    private var syllables: Set<String>? = null

    @Volatile
    private var loading = false

    private var onLoaded: (() -> Unit)? = null

    fun setOnLoaded(callback: () -> Unit) {
        onLoaded = callback
        if (entries != null) callback()
    }

    fun warmUp(context: Context) {
        if (entries != null || loading) return
        loading = true
        Thread { ensureLoaded(context.applicationContext) }.apply { isDaemon = true }.start()
    }

    fun suggest(context: Context, input: String, limit: Int = LIMIT): List<String> {
        if (input.isEmpty()) return emptyList()
        val list = ensureLoaded(context) ?: return emptyList()
        val sylSet = syllables ?: return emptyList()
        val tokens = segment(input, sylSet)
        if (tokens.isEmpty()) return emptyList()

        val scored = HashMap<String, Int>(32)
        val scan = minOf(list.size, MAX_SCAN)
        for (i in 0 until scan) {
            val entry = list[i]
            val n = entry.syllables.size
            val k = tokens.size
            if (k <= n) {
                if (!prefixMatch(entry.syllables, tokens, k)) continue
                for (w in entry.words) {
                    if ((scored[w] ?: 0) < entry.score) scored[w] = entry.score
                }
            } else {
                if (!prefixMatch(entry.syllables, tokens, n)) continue
                // 单字 + 语气词没意义（打 nih 不该出「你哈」）
                if (entry.words[0].length < 2) continue
                val extras = k - n
                if (extras > 2) continue
                val tail = StringBuilder()
                var ok = true
                for (j in n until k) {
                    val ch = particleOf(tokens[j])
                    if (ch == null) {
                        ok = false
                        break
                    }
                    tail.append(ch)
                }
                if (!ok) continue
                for (w in entry.words.take(3)) {
                    val word = w + tail
                    if ((scored[word] ?: 0) < entry.score) scored[word] = entry.score
                }
            }
        }

        if (scored.isEmpty()) return emptyList()
        return scored.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
    }

    private fun prefixMatch(syllables: Array<String>, tokens: List<String>, count: Int): Boolean {
        for (i in 0 until count) {
            if (!syllables[i].startsWith(tokens[i])) return false
        }
        return true
    }

    private fun particleOf(token: String): String? {
        for ((ch, py) in particles) {
            if (py.startsWith(token)) return ch
        }
        return null
    }

    private fun segment(input: String, set: Set<String>): List<String> {
        val out = ArrayList<String>(4)
        var i = 0
        while (i < input.length) {
            var matched = false
            val maxLen = minOf(6, input.length - i)
            for (len in maxLen downTo 1) {
                val candidate = input.substring(i, i + len)
                if (set.contains(candidate)) {
                    out.add(candidate)
                    i += len
                    matched = true
                    break
                }
            }
            if (!matched) {
                out.add(input.substring(i, i + 1))
                i += 1
            }
        }
        return out
    }

    private fun ensureLoaded(context: Context): List<Entry>? {
        entries?.let { return it }
        synchronized(this) {
            entries?.let { return it }
            return try {
                val started = System.currentTimeMillis()
                val list = ArrayList<Entry>(90000)
                val sylSet = HashSet<String>(800)
                context.assets.open(ASSET).bufferedReader(Charsets.UTF_8).useLines { lines ->
                    var index = 0
                    for (line in lines) {
                        val first = line.indexOf('\t')
                        if (first <= 0) continue
                        val second = line.indexOf('\t', first + 1)
                        if (second <= 0) continue
                        val syl = line.substring(first + 1, second).split(' ').filter { it.isNotEmpty() }
                        val words = line.substring(second + 1).split(' ').filter { it.isNotEmpty() }
                        if (syl.isEmpty() || words.isEmpty()) continue
                        sylSet.addAll(syl)
                        list.add(Entry(syl.toTypedArray(), words.toTypedArray(), 1_000_000 - index))
                        index++
                    }
                }
                entries = list
                syllables = sylSet
                android.util.Log.d(
                    "GlassIME",
                    "pinyin dict loaded ${list.size} in ${System.currentTimeMillis() - started}ms",
                )
                onLoaded?.let { cb ->
                    android.os.Handler(android.os.Looper.getMainLooper()).post(cb)
                }
                list
            } catch (t: Throwable) {
                android.util.Log.e("GlassIME", "pinyin dict load failed", t)
                entries = emptyList()
                emptyList()
            } finally {
                loading = false
            }
        }
    }
}
