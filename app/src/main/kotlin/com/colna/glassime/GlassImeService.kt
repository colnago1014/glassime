package com.colna.glassime

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.text.InputType
import android.util.TypedValue
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import java.util.Random

/** 输入法本体：窗口、输入逻辑、音效震动、剪贴板都在这里串起来。 */
class GlassImeService : InputMethodService() {

    private val random = Random()

    lateinit var prefs: Prefs
        private set
    lateinit var clips: ClipboardStore
        private set

    private lateinit var haptics: Haptics
    private lateinit var sound: SoundFx
    private var imeView: ImeView? = null

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        haptics = Haptics(this)
        sound = SoundFx(this)
        clips = ClipboardStore.get(this)
    }

    override fun onCreateInputView(): View {
        val view = ImeView(this)
        imeView = view
        return view
    }

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        applyGlass()
        haptics.enabled = prefs.hapticsEnabled
        sound.enabled = prefs.soundEnabled
        imeView?.onShow()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        super.onFinishInputView(finishingInput)
        imeView?.onHide()
        RimeEngine.syncUserData()
    }

    private fun applyGlass() {
        val window = window?.window ?: return
        window.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        val params = window.attributes
        params.dimAmount = 0f
        window.attributes = params

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && prefs.blurEnabled) {
            try {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                val radius = TypedValue.applyDimension(
                    TypedValue.COMPLEX_UNIT_DIP,
                    prefs.blurStrength * 1.2f,
                    resources.displayMetrics,
                ).toInt()
                window.setBackgroundBlurRadius(radius)
            } catch (_: Throwable) {
                // 有些 ROM 不开放窗口模糊，退化成半透明玻璃
            }
        }
    }

    fun feedback(view: View?, strength: Int) {
        haptics.enabled = prefs.hapticsEnabled
        haptics.strengthScale = prefs.hapticStrength / 100f
        haptics.tick(view, strength)
        sound.play(0.94f + random.nextFloat() * 0.12f)
    }

    fun commitText(text: String?) {
        text ?: return
        currentInputConnection?.commitText(text, 1)
    }

    /** 弹系统输入法选择器（键盘上的语言键长按会用到）。 */
    fun showImePicker() {
        val manager = getSystemService(INPUT_METHOD_SERVICE) as? android.view.inputmethod.InputMethodManager
        manager?.showInputMethodPicker()
    }

    /** 把正在拼的字放到输入框里（带下划线的组合文本），让用户看得到打了什么。 */
    fun setComposingText(text: String) {
        val connection = currentInputConnection ?: return
        if (text.isEmpty()) {
            connection.finishComposingText()
        } else {
            connection.setComposingText(text, 1)
        }
    }

    fun finishComposing() {
        currentInputConnection?.finishComposingText()
    }

    fun clearComposing() {
        currentInputConnection?.setComposingText("", 1)
    }

    /** 上屏并替换掉输入框里还在的组合文本（拼音），避免拼音和汉字一起留下。 */
    fun commitReplacingComposing(text: String?) {
        text ?: return
        val connection = currentInputConnection ?: return
        connection.setComposingText("", 1)
        connection.commitText(text, 1)
    }

    /** 光标左右移动：成对符号上屏后把光标挪到中间用。负数向左。 */
    fun moveCursorBy(delta: Int) {
        if (delta == 0) return
        val connection = currentInputConnection ?: return
        val key = if (delta < 0) android.view.KeyEvent.KEYCODE_DPAD_LEFT else android.view.KeyEvent.KEYCODE_DPAD_RIGHT
        repeat(Math.abs(delta)) {
            connection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key))
            connection.sendKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key))
        }
    }

    fun backspace() {
        val connection = currentInputConnection ?: return
        val selected = connection.getSelectedText(0)
        if (selected != null && selected.isNotEmpty()) {
            connection.commitText("", 1)
            return
        }
        connection.deleteSurroundingText(1, 0)
    }

    fun enter() {
        val connection = currentInputConnection ?: return
        val info = currentInputEditorInfo
        val multiline = info != null && (info.inputType and InputType.TYPE_TEXT_FLAG_MULTI_LINE) != 0
        val action = info?.let { it.imeOptions and EditorInfo.IME_MASK_ACTION } ?: EditorInfo.IME_ACTION_NONE
        val noEnterAction = info != null && (info.imeOptions and EditorInfo.IME_FLAG_NO_ENTER_ACTION) != 0

        if (!multiline && !noEnterAction &&
            action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
        ) {
            connection.performEditorAction(action)
            return
        }
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))
        connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER))
    }

    fun pasteLatestClip() {
        val latest = clips.latest() ?: return
        commitText(latest)
        feedback(imeView, Haptics.LIGHT)
    }

    /** 光标前最多 max 个字符，用于确认英文补全要不要替换。 */
    fun textBeforeCursor(max: Int): String {
        val connection = currentInputConnection ?: return ""
        val surrounding = connection.getSurroundingText(max, 0, 0)?.text?.toString() ?: return ""
        return if (surrounding.length > max) surrounding.substring(surrounding.length - max) else surrounding
    }

    /** 光标后最多 max 个字符，用于判断收符号是否已经存在。 */
    fun textAfterCursor(max: Int): String {
        val connection = currentInputConnection ?: return ""
        val surrounding = connection.getSurroundingText(0, max, 0)?.text?.toString() ?: return ""
        return if (surrounding.length > max) surrounding.substring(0, max) else surrounding
    }

    fun deleteBefore(count: Int) {
        if (count <= 0) return
        currentInputConnection?.deleteSurroundingText(count, 0)
    }

    /** 空格滑动时移动光标：优先用 ExtractedText 拿位置，拿不到就发方向键。 */
    fun moveCursor(steps: Int) {
        if (steps == 0) return
        val connection = currentInputConnection ?: return
        val text = connection.getExtractedText(android.view.inputmethod.ExtractedTextRequest(), 0)
        if (text == null || text.selectionStart < 0) {
            val keyCode = if (steps < 0) KeyEvent.KEYCODE_DPAD_LEFT else KeyEvent.KEYCODE_DPAD_RIGHT
            repeat(kotlin.math.abs(steps)) {
                connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
                connection.sendKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            }
            return
        }
        val length = text.text?.length ?: 0
        val target = (text.selectionStart + steps).coerceIn(0, length)
        connection.setSelection(target, target)
    }

    fun openSettings() {
        try {
            val intent = Intent(this, SettingsActivity::class.java)
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Throwable) {
            // 后台启动被系统拦了就安静失败
        }
    }
}
