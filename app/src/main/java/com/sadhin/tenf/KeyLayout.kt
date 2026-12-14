package com.sadhin.tenf

/** Split physical-keyboard layout: left-hand keys left, right-hand keys right. */
object KeyLayout {
    val rows: List<Pair<String, String>> = listOf(
        "12345" to "67890",
        "QWERT" to "YUIOP",
        "ASDFG" to "HJKL;",
        "ZXCVB" to "NM,."
    )

    /** Map a fingertip (nx, ny in 0..1, mirrored) to a key label, or null. */
    fun keyAt(nx: Float, ny: Float): String? {
        if (ny > 0.88f) return "SPACE"
        if (ny < 0.30f) return null
        val row = ((ny - 0.30f) / 0.145f).toInt()
        if (row !in rows.indices) return null
        val (left, right) = rows[row]
        return when {
            nx < 0.46f -> {
                val col = (nx / 0.46f * left.length).toInt().coerceIn(0, left.length - 1)
                left[col].toString()
            }
            nx > 0.54f -> {
                if (row == 2 && nx > 0.93f) return "ENTER"
                if (row == 1 && nx > 0.93f) return "BACKSPACE"
                val col = ((nx - 0.54f) / 0.46f * right.length).toInt().coerceIn(0, right.length - 1)
                right[col].toString()
            }
            else -> null // centre gap between hands
        }
    }
}
