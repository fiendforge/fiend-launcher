package io.github.fiendforge.flauncher

import android.os.Build
import android.view.View
import android.view.WindowInsets

// Status/navigation bar and IME insets as (top, bottom). The typed
// WindowInsets API needs API 30; older devices fall back to the
// system window insets (IME height is not separable there, but the
// adjustResize window mode still keeps fields visible).
fun View.onBarInsets(block: (top: Int, bottom: Int) -> Unit) {
    setOnApplyWindowInsetsListener { _, insets ->
        if (Build.VERSION.SDK_INT >= 30) {
            val bars = insets.getInsets(
                WindowInsets.Type.statusBars() or WindowInsets.Type.navigationBars()
            )
            val ime = insets.getInsets(WindowInsets.Type.ime())
            block(bars.top, maxOf(bars.bottom, ime.bottom))
        } else {
            @Suppress("DEPRECATION")
            block(insets.systemWindowInsetTop, insets.systemWindowInsetBottom)
        }
        insets
    }
}
