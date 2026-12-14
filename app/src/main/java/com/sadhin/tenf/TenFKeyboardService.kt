package com.sadhin.tenf

import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.inputmethodservice.InputMethodService
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 10F system keyboard: landscape split keyboard at the bottom.
 * Left-hand keys on the left, right-hand keys on the right,
 * like a physical keyboard. Closing the keyboard stops the camera.
 */
class TenFKeyboardService : InputMethodService() {

    companion object {
        @Volatile var instance: TenFKeyboardService? = null
        @Volatile var highlight: String? = null
    }

    private val keyViews = mutableMapOf<String, TextView>()
    private var shift = false

    override fun onCreate() {
        super.onCreate()
        instance = this
    }

    override fun onDestroy() {
        stopCamera()
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onWindowShown() {
        super.onWindowShown()
        startCamera()
    }

    override fun onWindowHidden() {
        // Keyboard closed -> camera and keyboard both go away.
        stopCamera()
        super.onWindowHidden()
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        stopCamera()
        super.onFinishInputView(finishingInput)
    }

    private fun startCamera() {
        try {
            val intent = Intent(this, CameraService::class.java)
            if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
        } catch (_: Exception) {}
    }

    private fun stopCamera() {
        try { stopService(Intent(this, CameraService::class.java)) } catch (_: Exception) {}
    }

    override fun onCreateInputView(): View {
        keyViews.clear()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(8), dp(8), dp(8), dp(8))
            background = GradientDrawable().apply {
                colors = intArrayOf(0xFF0B1226.toInt(), 0xFF12234D.toInt())
                orientation = GradientDrawable.Orientation.TOP_BOTTOM
            }
        }
        for ((left, right) in KeyLayout.rows) {
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            for (ch in left) row.addView(key(ch.toString()), weightParams())
            row.addView(View(this), LinearLayout.LayoutParams(0, 1, 0.9f)) // centre gap
            for (ch in right) row.addView(key(ch.toString()), weightParams())
            if (left.startsWith("Q")) row.addView(key("⌫", "BACKSPACE"), weightParams())
            if (left.startsWith("A")) row.addView(key("⏎", "ENTER"), weightParams())
            root.addView(row)
        }
        val bottom = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        bottom.addView(key("⇧", "SHIFT"), LinearLayout.LayoutParams(0, dp(52), 1.4f))
        bottom.addView(key("SPACE"), LinearLayout.LayoutParams(0, dp(52), 5f))
        bottom.addView(key("⏎", "ENTER"), LinearLayout.LayoutParams(0, dp(52), 1.4f))
        root.addView(bottom)
        return root
    }

    private fun weightParams() = LinearLayout.LayoutParams(0, dp(54), 1f).apply {
        setMargins(dp(3), dp(3), dp(3), dp(3))
    }

    private fun key(label: String, id: String = label): TextView {
        val view = TextView(this).apply {
            text = label
            gravity = Gravity.CENTER
            textSize = if (label.length > 1) 14f else 19f
            typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.WHITE)
            background = keyBackground(false)
            setOnClickListener { onKey(id) }
        }
        keyViews[id] = view
        return view
    }

    private fun keyBackground(hot: Boolean) = GradientDrawable().apply {
        cornerRadius = dp(12).toFloat()
        setColor(if (hot) 0xFF38BDF8.toInt() else 0x33FFFFFF)
        setStroke(dp(1), 0x66FFFFFF)
    }

    fun setHighlight(key: String?) {
        highlight = key
        keyViews.forEach { (id, view) -> view.background = keyBackground(id == key) }
    }

    fun onKey(key: String) {
        val ic = currentInputConnection ?: return
        when (key) {
            "SPACE" -> ic.commitText(" ", 1)
            "BACKSPACE" -> ic.deleteSurroundingText(1, 0)
            "ENTER" -> ic.commitText("\n", 1)
            "SHIFT" -> { shift = !shift; setHighlight(if (shift) "SHIFT" else null) }
            else -> {
                val text = if (shift) key.uppercase() else key.lowercase()
                ic.commitText(text, 1)
                if (shift) shift = false
            }
        }
        vibrate()
    }

    private fun vibrate() {
        try {
            val v = getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= 26) {
                v.vibrate(VibrationEffect.createOneShot(18, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION") v.vibrate(18)
            }
        } catch (_: Exception) {}
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
