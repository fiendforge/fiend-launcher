package io.github.fiendforge.flauncher

import android.text.Editable
import android.text.TextWatcher
import android.widget.EditText

// Aliases are search keys typed on the launcher's own keyboard, so only
// lowercase halfwidth letters, digits and spaces are allowed. Fullwidth
// alphanumerics are converted, uppercase is lowered, and everything
// else (hiragana, kanji, symbols) is dropped as if never typed.
fun sanitizeAlias(input: String): String {
    val out = StringBuilder()
    for (ch in input) {
        val c = when (ch) {
            in 'Ａ'..'Ｚ' -> 'a' + (ch - 'Ａ')
            in 'ａ'..'ｚ' -> 'a' + (ch - 'ａ')
            in '０'..'９' -> '0' + (ch - '０')
            '　' -> ' '
            else -> ch.lowercaseChar()
        }
        if (c in 'a'..'z' || c in '0'..'9' || c == ' ') out.append(c)
    }
    return out.toString()
}

fun EditText.restrictToAliasChars() {
    addTextChangedListener(object : TextWatcher {
        private var rewriting = false
        override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        override fun afterTextChanged(s: Editable?) {
            if (rewriting || s == null) return
            val clean = sanitizeAlias(s.toString())
            if (clean == s.toString()) return
            val cursor = selectionStart.coerceIn(0, s.length)
            val kept = sanitizeAlias(s.substring(0, cursor)).length
            rewriting = true
            setText(clean)
            setSelection(kept.coerceIn(0, clean.length))
            rewriting = false
        }
    })
}
