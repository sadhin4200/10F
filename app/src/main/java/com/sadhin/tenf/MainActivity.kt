package com.sadhin.tenf

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

/** 10F setup screen (landscape). */
class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        try {
            if (checkSelfPermission(Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.CAMERA), 1)
            }
        } catch (_: Exception) {}
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(32), dp(24), dp(32), dp(24))
            background = GradientDrawable().apply {
                colors = intArrayOf(0xFF0B1226.toInt(), 0xFF12234D.toInt(), 0xFF0E3A5D.toInt())
                orientation = GradientDrawable.Orientation.TL_BR
            }
        }
        root.addView(label("10F", 54f, true, 0xFF38BDF8.toInt()))
        root.addView(label("Type on any table with all 10 fingers", 18f, false, Color.WHITE))
        root.addView(label(
            "1. Enable 10F in keyboard settings\n" +
            "2. Switch to 10F keyboard in any app\n" +
            "3. Keep the phone landscape, hands on the table, and type",
            15f, false, 0xFFCBD5E1.toInt()))
        root.addView(button("Enable 10F Keyboard") {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        })
        root.addView(button("Switch Keyboard") {
            val imm = getSystemService(InputMethodManager::class.java)
            imm?.showInputMethodPicker()
        })
        root.addView(label("Developer: MD SADIQUL ISLAM", 13f, false, 0xFF94A3B8.toInt()))
        setContentView(root)
    }

    private fun label(text: String, size: Float, bold: Boolean, color: Int) = TextView(this).apply {
        this.text = text
        textSize = size
        gravity = Gravity.CENTER
        setTextColor(color)
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun button(text: String, onClick: () -> Unit) = Button(this).apply {
        this.text = text
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(28).toFloat()
            colors = intArrayOf(0xFF2563EB.toInt(), 0xFF38BDF8.toInt())
            orientation = GradientDrawable.Orientation.LEFT_RIGHT
        }
        setPadding(dp(28), dp(14), dp(28), dp(14))
        val params = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        params.setMargins(0, dp(10), 0, dp(10))
        layoutParams = params
        setOnClickListener { onClick() }
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
}
