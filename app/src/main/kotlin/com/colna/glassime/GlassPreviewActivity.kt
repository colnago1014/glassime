package com.colna.glassime

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/** 纯装饰的彩色背景 + 一个输入框，专门用来看磨砂玻璃透出来的效果。 */
class GlassPreviewActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this)
        root.addView(
            Backdrop(this),
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT),
        )

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(48f), dp(60f), dp(48f), 0)
        }

        val title = TextView(this).apply {
            text = "玻璃预览"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 28f)
            setTextColor(0xFFFFFFFF.toInt())
            setShadowLayer(6f, 0f, 2f, 0x66000000.toInt())
        }
        val hintView = TextView(this).apply {
            text = "点下面的输入框把键盘唤出来，看看背后的彩色有没有被磨砂糊掉。"
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 14f)
            setTextColor(0xF2FFFFFF.toInt())
            setShadowLayer(4f, 0f, 1f, 0x66000000.toInt())
            setPadding(0, dp(8f), 0, dp(24f))
        }

        val input = EditText(this).apply {
            this.hint = "在这里随便打点字"
            setSingleLine(true)
            setTextColor(0xFF1B1D24.toInt())
            setHintTextColor(0x99000000.toInt())
            setTextSize(android.util.TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(18f), dp(14f), dp(18f), dp(14f))
            background = android.graphics.drawable.GradientDrawable().apply {
                cornerRadius = dp(14f).toFloat()
                setColor(0xF2FFFFFF.toInt())
            }
            layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        }

        column.addView(title)
        column.addView(hintView)
        column.addView(input)

        root.addView(
            column,
            FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )

        setContentView(root)
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
        input.requestFocus()
        input.postDelayed({
            val manager = getSystemService(INPUT_METHOD_SERVICE) as? InputMethodManager
            manager?.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }, 250)
    }

    private fun dp(value: Float) = (value * resources.displayMetrics.density).toInt()

    private class Backdrop(context: Context) : View(context) {

        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)

        override fun onDraw(canvas: Canvas) {
            val w = width.toFloat()
            val h = height.toFloat()
            paint.shader = LinearGradient(
                0f, 0f, w, h,
                intArrayOf(
                    0xFF1B4B8F.toInt(),
                    0xFF7B2FF7.toInt(),
                    0xFFF107A3.toInt(),
                    0xFFFF8A00.toInt(),
                ),
                null,
                Shader.TileMode.CLAMP,
            )
            canvas.drawRect(0f, 0f, w, h, paint)

            // 棋盘格 + 圆点：高频细节，磨砂糊没糊一眼能看出来
            paint.shader = null
            val cell = 42f * resources.displayMetrics.density
            var row = 0
            var y = 0f
            while (y < h) {
                var col = 0
                var x = 0f
                while (x < w) {
                    val even = (row + col) % 2 == 0
                    paint.color = if (even) 0xCCFFFFFF.toInt() else 0xB3101010.toInt()
                    canvas.drawRect(x, y, x + cell, y + cell, paint)
                    col++
                    x += cell
                }
                row++
                y += cell
            }

            paint.color = 0xFF00C2A8.toInt()
            canvas.drawCircle(w * 0.25f, h * 0.85f, h * 0.12f, paint)
            paint.color = 0xFFFFD400.toInt()
            canvas.drawCircle(w * 0.75f, h * 0.8f, h * 0.1f, paint)
        }
    }
}
