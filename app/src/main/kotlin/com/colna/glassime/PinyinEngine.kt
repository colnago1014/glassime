package com.colna.glassime

import android.content.Context
import kotlin.math.log10

/**
 * 拼音联想。词典 assets/pinyin.tsv 是词条级的：
 *   每行 = 音节（空格分隔） <TAB> 词 <TAB> 词频
 *
 * 输入会先切成音节片段（整音节或首字母缩写），再和词条音节逐一比对；
 * 排序主要看词自己的词频，再按「整音节命中 / 只打了前缀」做加减分，
 * 多出来的片段如果是语气词（呀/啊/吗…）会拼成「你好呀」这种。
 */
object PinyinEngine {

    private const val ASSET = "pinyin.tsv"
    private const val MAX_SCAN = 80000
    private const val LIMIT = 9

    private class Entry(
        val syllables: Array<String>,
        val word: String,
        val score: Int,
    )

    private class Node(val text: String, val score: Int)

    /** 每个词的代价：用词频量级做惩罚，词数越多总代价越高，避免「共死」压过「公司」。 */
    private val wordPenalty = 9000
    private val beam = 8

    private val particles = listOf(
        "呀" to "ya", "啊" to "a", "吧" to "ba",
        "呢" to "ne", "吗" to "ma", "哦" to "o", "哈" to "ha",
    )

    @Volatile
    private var entries: List<Entry>? = null

    @Volatile
    private var syllables: Set<String>? = null

    @Volatile
    private var byFirst: Map<String, List<Entry>>? = null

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

        // 长拼音先做整句切词（「woyaoqugongsi」→「我要去公司」）
        if (tokens.size >= 2) {
            val sentences = sentenceCandidates(tokens, limit)
            if (sentences.isNotEmpty()) {
                val extra = wordCandidates(tokens, limit)
                return (sentences + extra).distinct().take(limit)
            }
        }
        return wordCandidates(tokens, limit)
    }

    /** 整句切词：在音节序列上做 beam search，取总代价最低的几种切法。 */
    private fun sentenceCandidates(tokens: List<String>, limit: Int): List<String> {
        val index = byFirst ?: return emptyList()
        val k = tokens.size
        val best = Array(k + 1) { ArrayList<Node>() }
        best[0].add(Node("", 0))

        for (i in 0 until k) {
            if (best[i].isEmpty()) continue
            val entries = index[tokens[i]] ?: continue
            for (entry in entries) {
                val n = entry.syllables.size
                if (i + n > k) continue
                var ok = true
                for (j in 1 until n) {
                    if (tokens[i + j] != entry.syllables[j]) {
                        ok = false
                        break
                    }
                }
                if (!ok) continue
                // 最后一个音节可以只打了前缀
                if (i + n == k && !entry.syllables[n - 1].startsWith(tokens[k - 1])) continue
                val add = entry.score - wordPenalty
                val target = best[i + n]
                for (node in best[i]) {
                    target.add(Node(node.text + entry.word, node.score + add))
                }
                target.sortByDescending { it.score }
                while (target.size > beam) {
                    target.removeAt(target.size - 1)
                }
            }
        }

        if (best[k].isEmpty()) return emptyList()
        val out = ArrayList<String>(limit)
        val seen = HashSet<String>()
        for (node in best[k]) {
            if (seen.add(node.text)) {
                out.add(node.text)
                if (out.size >= limit) break
            }
        }
        return out
    }

    /** 单词级候选：短输入、或者整句切不出来时用。 */
    private fun wordCandidates(tokens: List<String>, limit: Int): List<String> {
        val list = entries ?: return emptyList()
        val scored = HashMap<String, Int>(32)
        val scan = minOf(list.size, MAX_SCAN)
        for (i in 0 until scan) {
            val entry = list[i]
            val n = entry.syllables.size
            val k = tokens.size
            if (k <= n) {
                var exact = true
                var matched = true
                for (j in 0 until k) {
                    val syl = entry.syllables[j]
                    if (!syl.startsWith(tokens[j])) {
                        matched = false
                        break
                    }
                    if (syl != tokens[j]) exact = false
                }
                if (!matched) continue
                val score = entry.score + if (exact) 3000 else -2000
                if ((scored[entry.word] ?: Int.MIN_VALUE) < score) scored[entry.word] = score
            } else {
                var matched = true
                for (j in 0 until n) {
                    if (!entry.syllables[j].startsWith(tokens[j])) {
                        matched = false
                        break
                    }
                }
                if (!matched) continue
                // 单字 + 语气词没意义（打 nih 不该出「你哈」）
                if (entry.word.length < 2) continue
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
                val word = entry.word + tail
                val score = entry.score - 1000
                if ((scored[word] ?: Int.MIN_VALUE) < score) scored[word] = score
            }
        }

        if (scored.isEmpty()) return emptyList()
        return scored.entries
            .sortedByDescending { it.value }
            .take(limit)
            .map { it.key }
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
                    for (line in lines) {
                        val first = line.indexOf('\t')
                        if (first <= 0) continue
                        val second = line.indexOf('\t', first + 1)
                        if (second <= 0) continue
                        val syl = line.substring(0, first).split(' ').filter { it.isNotEmpty() }
                        val word = line.substring(first + 1, second)
                        // 词典里存的就是对数分数，直接用
                        val score = line.substring(second + 1).toIntOrNull() ?: continue
                        if (syl.isEmpty() || word.isEmpty()) continue
                        sylSet.addAll(syl)
                        list.add(Entry(syl.toTypedArray(), word, score))
                    }
                }
                entries = list
                syllables = sylSet
                val index = HashMap<String, MutableList<Entry>>(1024)
                for (e in list) {
                    index.getOrPut(e.syllables[0]) { ArrayList() }.add(e)
                }
                byFirst = index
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
