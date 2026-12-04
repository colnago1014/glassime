package com.colna.glassime

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONArray

/** 本机剪贴板历史。跨设备同步是下一步，这里先把数据层留好接口。 */
class ClipboardStore private constructor(context: Context) {

    companion object {
        private const val MAX_ITEMS = 30
        private const val KEY = "items"

        @Volatile
        private var instance: ClipboardStore? = null

        /** 输入法和同步服务共用一个实例，历史才是同一份。 */
        fun get(context: Context): ClipboardStore =
            instance ?: synchronized(this) {
                instance ?: ClipboardStore(context.applicationContext).also { instance = it }
            }
    }

    private val context: Context = context.applicationContext
    private val clipboardManager =
        this.context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    private val prefs = this.context.getSharedPreferences("glassime_clipboard", Context.MODE_PRIVATE)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val items = ArrayList<String>()
    private val listeners = ArrayList<() -> Unit>()

    init {
        load()
        clipboardManager?.addPrimaryClipChangedListener { onSystemClipboardChanged() }
    }

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    fun items(): List<String> = ArrayList(items)

    fun latest(): String? = items.firstOrNull()

    fun clear() {
        items.clear()
        save()
        notifyListeners()
    }

    fun add(value: String) {
        items.remove(value)
        items.add(0, value)
        while (items.size > MAX_ITEMS) {
            items.removeAt(items.size - 1)
        }
        save()
        notifyListeners()
    }

    private fun onSystemClipboardChanged() {
        try {
            val clip = clipboardManager?.primaryClip ?: return
            if (clip.itemCount == 0) return
            val text = clip.getItemAt(0).coerceToText(context) ?: return
            val value = text.toString().trim()
            if (value.isEmpty() || value.length > 20000) return
            add(value)
        } catch (_: Throwable) {
            // 某些输入框会抛 SecurityException，忽略
        }
    }

    private fun notifyListeners() {
        mainHandler.post {
            ArrayList(listeners).forEach { it.invoke() }
        }
    }

    private fun load() {
        try {
            val raw = prefs.getString(KEY, null) ?: return
            val array = JSONArray(raw)
            for (i in 0 until minOf(array.length(), MAX_ITEMS)) {
                val value = array.optString(i, "")
                if (value.isNotEmpty()) items.add(value)
            }
        } catch (_: Throwable) {
            // 历史损坏就直接从空开始
        }
    }

    private fun save() {
        val array = JSONArray()
        items.forEach { array.put(it) }
        prefs.edit().putString(KEY, array.toString()).apply()
    }
}
