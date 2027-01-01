package io.github.fiendforge.flauncher

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    companion object {
        // Survives finish() while the process stays cached; a warm call
        // then skips the DB entirely. Settings sets cacheDirty on exit.
        var cachedApps: MutableList<AppEntry>? = null
        var cacheDirty = true
        val cachedIcons = mutableMapOf<String, Bitmap?>()
    }

    private lateinit var store: Store
    private var apps: List<AppEntry> = emptyList()
    private var results: List<AppEntry> = emptyList()
    private var input = ""
    private var cursor = 0
    private var selected = 0 // index into results, 0 = best (shown at bottom)

    private lateinit var listView: ListView
    private lateinit var inputText: TextView
    private lateinit var keyboardBox: LinearLayout
    private val iconCache get() = cachedIcons
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Stopper: this activity is exported for the launcher icon,
        // but arguments from other apps are never honored. Any data,
        // extras or non-MAIN action on the incoming intent is dropped
        // so external apps cannot drive the launcher.
        setIntent(Intent(Intent.ACTION_MAIN))
        store = Store(this)
        // Edge-to-edge, no insets padding: keyboard and bottom bar sit
        // flush with the screen edges as before. The gear is shifted
        // left instead, out of the right-edge back-gesture zone that
        // swallowed its taps in landscape.
        setContentView(buildUi())
        if (cachedApps != null && !cacheDirty) {
            apps = cachedApps!!
            refreshResults()
            buildKeyboard()
        } else if (store.isEmpty()) {
            inputText.text = getString(R.string.building_list)
            Thread {
                store.refreshFromSystem(this)
                handler.post { reload() }
            }.start()
        } else {
            reload()
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(Intent(Intent.ACTION_MAIN))
    }

    override fun onResume() {
        super.onResume()
        // Reload only after settings changed something; the plain
        // onCreate -> onResume path must not load the DB twice.
        if (cacheDirty && ::store.isInitialized && !store.isEmpty()) reload()
    }

    private fun reload() {
        apps = store.loadAll()
        cachedApps = apps.toMutableList()
        cacheDirty = false
        iconCache.clear()
        refreshResults()
        buildKeyboard()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()
    private fun color(id: Int): Int = getColor(id)

    private fun roundedBg(fill: Int, radiusDp: Int = 8, stroke: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(fill)
            cornerRadius = dp(radiusDp).toFloat()
            if (stroke != null) setStroke(dp(1), stroke)
        }

    private fun buildUi(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(color(R.color.bg))
        }

        listView = ListView(this).apply {
            divider = null
            setStackFromBottom(true)
            setOnItemClickListener { _, _, position, _ ->
                // List is displayed reversed: position 0 is the worst match.
                val entry = results[results.size - 1 - position]
                launch(entry)
            }
        }
        root.addView(
            listView,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // Input display box (no OS IME; the custom keyboard edits it).
        val inputRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(color(R.color.surface), 12, color(R.color.border))
            setPadding(dp(14), dp(10), dp(6), dp(10))
        }
        inputText = TextView(this).apply {
            textSize = 19f
            setTextColor(color(R.color.text))
            letterSpacing = 0.05f
        }
        inputRow.addView(
            inputText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        val clear = TextView(this).apply {
            text = "×"
            textSize = 20f
            setTextColor(color(R.color.muted))
            setPadding(dp(10), dp(2), dp(10), dp(2))
            setOnClickListener { setInput("") }
        }
        inputRow.addView(clear)
        root.addView(
            inputRow,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(6); bottomMargin = dp(6) }
        )

        keyboardBox = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(color(R.color.kb_bg), 12)
            setPadding(dp(4), dp(4), dp(4), dp(2))
        }
        root.addView(keyboardBox)

        // Bottom bar: left slot reserved (undecided), settings on the right.
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundedBg(color(R.color.kb_bg), 12)
            setPadding(dp(2), dp(2), dp(2), dp(2))
        }
        bar.addView(
            View(this),
            LinearLayout.LayoutParams(0, dp(40), 1f)
        )
        val gear = ImageButton(this).apply {
            isFocusable = false
            setImageResource(R.drawable.ic_settings)
            setColorFilter(color(R.color.text))
            contentDescription = getString(R.string.settings)
            background = null
            setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
            }
        }
        bar.addView(
            gear,
            LinearLayout.LayoutParams(dp(56), dp(44)).apply {
                rightMargin = dp(20)
            }
        )
        root.addView(bar)

        return root
    }

    private fun keyboardRows(): List<List<String>> = listOf(
        "1234567890".map { it.toString() },
        "QWERTYUIOP".map { it.toString() },
        "ASDFGHJKL".map { it.toString() } + "BS",
        "ZXCVBNM".map { it.toString() } + listOf("←→", "ENT"),
    )

    private fun buildKeyboard() {
        keyboardBox.removeAllViews()
        for (row in keyboardRows()) {
            val rowLayout = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                // Without this, LinearLayout aligns children by text
                // baseline, pushing the smaller-text function keys down.
                isBaselineAligned = false
            }
            for (key in row) {
                val isFn = key.length > 1 || key in listOf("*", "↑", "↓", "←", "→")
                val button = Button(this).apply {
                    isFocusable = false
                    text = key
                    textSize = if (isFn) 15f else 23f
                    setTextColor(
                        if (key == "ENT") color(R.color.on_accent) else color(R.color.key_text)
                    )
                    background = roundedBg(
                        when {
                            key == "ENT" -> color(R.color.accent)
                            isFn -> color(R.color.key_fn)
                            else -> color(R.color.key)
                        }
                    )
                    stateListAnimator = null
                    elevation = dp(1).toFloat()
                    setPadding(0, 0, 0, 0)
                    gravity = Gravity.CENTER
                    includeFontPadding = false
                }
                val weight = if (key == "←→" || key == "ENT") 1.5f else 1f
                val lp = LinearLayout.LayoutParams(0, keyHeight(), weight).apply {
                    setMargins(dp(2), dp(2), dp(2), dp(2))
                }
                if (key == "BS") {
                    setupBackspaceRepeat(button)
                } else if (key == "←→") {
                    setupFlickCursor(button)
                } else {
                    button.setOnClickListener { onKey(key) }
                }
                rowLayout.addView(button, lp)
            }
            keyboardBox.addView(rowLayout)
        }
    }

    // Key height: 56dp normally; in landscape keyboard + bottom bar
    // together are capped at 50% of the screen height.
    // Bottom bar is 44dp gear + 4dp padding = 48dp.
    private fun keyHeight(): Int {
        val dm = resources.displayMetrics
        if (dm.widthPixels <= dm.heightPixels) return dp(56)
        val cap = (dm.heightPixels * 0.5f).toInt()
        val perRow = (cap - dp(48) - dp(6)) / 4 - dp(4)
        return minOf(dp(56), perRow)
    }

    private fun setupBackspaceRepeat(button: Button) {
        var repeating = false
        val repeat = object : Runnable {
            override fun run() {
                if (!repeating) return
                backspace()
                handler.postDelayed(this, 60)
            }
        }
        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    backspace()
                    repeating = true
                    handler.postDelayed(repeat, 400)
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    button.performClick()
                    repeating = false
                    handler.removeCallbacks(repeat)
                    true
                }
                else -> false
            }
        }
    }

    // 4-row cursor key: flick up/down moves candidate selection,
    // flick left/right moves the input cursor. Fires repeatedly
    // per threshold distance while swiping.
    private fun setupFlickCursor(button: Button) {
        var startX = 0f
        var startY = 0f
        var accX = 0f
        var accY = 0f
        val threshold = dp(24).toFloat()
        button.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.x; startY = event.y; accX = 0f; accY = 0f
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    accX = event.x - startX
                    accY = event.y - startY
                    if (kotlin.math.abs(accX) >= threshold &&
                        kotlin.math.abs(accX) >= kotlin.math.abs(accY)
                    ) {
                        onKey(if (accX > 0) "→" else "←")
                        startX = event.x; startY = event.y
                    } else if (kotlin.math.abs(accY) >= threshold) {
                        onKey(if (accY < 0) "↑" else "↓")
                        startX = event.x; startY = event.y
                    }
                    true
                }
                else -> true
            }
        }
    }


    // Hardware keyboard: letters/digits type, arrows move the cursor
    // and candidate selection, Enter launches, Esc clears (or exits
    // when already empty).
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(event)
        if (event.isCtrlPressed || event.isMetaPressed) return super.dispatchKeyEvent(event)
        when (event.keyCode) {
            in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> {
                insert(('a' + (event.keyCode - KeyEvent.KEYCODE_A)).toString())
                return true
            }
            in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9 -> {
                insert(('0' + (event.keyCode - KeyEvent.KEYCODE_0)).toString())
                return true
            }
            KeyEvent.KEYCODE_DEL -> { backspace(); return true }
            KeyEvent.KEYCODE_FORWARD_DEL -> {
                if (cursor < input.length) {
                    input = input.removeRange(cursor, cursor + 1)
                    selected = 0
                    renderInput()
                    refreshResults()
                }
                return true
            }
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> {
                onKey("ENT"); return true
            }
            KeyEvent.KEYCODE_DPAD_UP -> { moveSelection(1); return true }
            KeyEvent.KEYCODE_DPAD_DOWN -> { moveSelection(-1); return true }
            KeyEvent.KEYCODE_DPAD_LEFT -> { onKey("←"); return true }
            KeyEvent.KEYCODE_DPAD_RIGHT -> { onKey("→"); return true }
            KeyEvent.KEYCODE_MOVE_HOME -> { cursor = 0; renderInput(); return true }
            KeyEvent.KEYCODE_MOVE_END -> {
                cursor = input.length; renderInput(); return true
            }
            KeyEvent.KEYCODE_ESCAPE -> {
                if (input.isNotEmpty()) setInput("") else finish()
                return true
            }
            KeyEvent.KEYCODE_SPACE -> return true // no space in queries
        }
        return super.dispatchKeyEvent(event)
    }

    private fun onKey(key: String) {
        when (key) {
            "ENT" -> results.getOrNull(selected)?.let { launch(it) }
                        "↑" -> moveSelection(1)
            "↓" -> moveSelection(-1)
            "←" -> if (cursor > 0) { cursor--; renderInput() }
            "→" -> if (cursor < input.length) { cursor++; renderInput() }
            // SYM / ALT / 4-row selection swipe: layout only for now.
            "SYM", "ALT", "←→" -> {}
            else -> insert(key.lowercase())
        }
    }

    private fun insert(s: String) {
        input = input.substring(0, cursor) + s + input.substring(cursor)
        cursor += s.length
        selected = 0
        renderInput()
        refreshResults()
    }

    private fun backspace() {
        if (cursor == 0) return
        input = input.substring(0, cursor - 1) + input.substring(cursor)
        cursor--
        selected = 0
        renderInput()
        refreshResults()
    }

    private fun setInput(s: String) {
        input = s
        cursor = s.length
        selected = 0
        renderInput()
        refreshResults()
    }

    // Vertical bar cursor drawn over the left edge of the character
    // cell at the cursor. It takes no width of its own, so the text
    // does not shift when the cursor moves.
    private inner class BarCursorSpan : android.text.style.ReplacementSpan() {
        override fun getSize(
            paint: android.graphics.Paint, text: CharSequence,
            start: Int, end: Int, fm: android.graphics.Paint.FontMetricsInt?
        ): Int {
            fm?.let {
                val pfm = paint.fontMetricsInt
                it.top = pfm.top; it.ascent = pfm.ascent
                it.descent = pfm.descent; it.bottom = pfm.bottom
            }
            return paint.measureText(text, start, end).toInt()
        }

        override fun draw(
            canvas: android.graphics.Canvas, text: CharSequence,
            start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int,
            paint: android.graphics.Paint
        ) {
            canvas.drawText(text, start, end, x, y.toFloat(), paint)
            val barPaint = android.graphics.Paint(paint).apply {
                color = color(R.color.accent)
                strokeWidth = dp(2).toFloat()
            }
            val fm = paint.fontMetrics
            canvas.drawLine(x, y + fm.ascent, x, y + fm.descent, barPaint)
        }
    }

    private fun renderInput() {
        val shown = if (cursor < input.length) input else input + " "
        val span = android.text.SpannableString(shown)
        span.setSpan(
            BarCursorSpan(),
            cursor, cursor + 1, android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        inputText.text = span
    }

    private fun moveSelection(delta: Int) {
        if (results.isEmpty()) return
        selected = (selected + delta).coerceIn(0, results.size - 1)
        (listView.adapter as? CandidateAdapter)?.notifyDataSetChanged()
        // Scroll only when the selection leaves the visible range.
        // setSelection unconditionally would pin it to the top edge
        // when moving back down.
        val index = results.size - 1 - selected
        if (index < listView.firstVisiblePosition) {
            listView.setSelection(index)
        } else {
            // lastVisiblePosition includes partially visible rows, so
            // check the actual bottom edge after layout: the selected
            // row must be fully inside, not cut off below the fold.
            listView.post {
                val child = listView.getChildAt(
                    index - listView.firstVisiblePosition
                )
                val limit = listView.height - listView.paddingBottom
                if (child == null || child.bottom > limit) {
                    val rowHeight = child?.height
                        ?: listView.getChildAt(0)?.height ?: dp(52)
                    listView.setSelectionFromTop(index, limit - rowHeight)
                }
            }
        }
    }

    private fun refreshResults() {
        results = search(apps, input)
        if (selected >= results.size) selected = maxOf(0, results.size - 1)
        listView.adapter = CandidateAdapter()
        if (results.isNotEmpty()) listView.setSelection(results.size - 1 - selected)
        renderInput()
    }

    private fun launch(entry: AppEntry) {
        val intent = buildIntent(entry)
        if (intent == null) {
            Toast.makeText(this, getString(R.string.cannot_launch, entry.label), Toast.LENGTH_SHORT).show()
            return
        }
        store.recordLaunch(entry)
        cachedApps?.let { list ->
            val i = list.indexOfFirst {
                it.pkg == entry.pkg && it.shortcutId == entry.shortcutId
            }
            if (i >= 0) list[i] = list[i].copy(
                priority = minOf(list[i].priority + 1, 128),
                lastLaunch = System.currentTimeMillis()
            )
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, getString(R.string.launch_failed, e.message), Toast.LENGTH_LONG).show()
            return
        }
        // Purpose is launching: remove the task so back from the
        // launched app cannot return here. Process stays cached.
        finishAndRemoveTask()
    }

    private fun buildIntent(entry: AppEntry): Intent? {
        val base = packageManager.getLaunchIntentForPackage(entry.pkg) ?: return null
        if (!entry.isShortcut) {
            return base.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val intent = Intent(base)
        if (entry.component.isNotBlank()) {
            intent.setClassName(entry.pkg, entry.component.trim())
        }
        if (entry.action.isNotBlank()) {
            intent.action = entry.action.trim()
            intent.setPackage(entry.pkg)
        }
        if (entry.data.isNotBlank()) {
            val uri = android.net.Uri.parse(entry.data.trim())
            if (entry.type.isNotBlank()) {
                intent.setDataAndType(uri, entry.type.trim())
            } else {
                intent.data = uri
            }
            if (entry.action.isBlank()) intent.action = Intent.ACTION_VIEW
            intent.setPackage(entry.pkg)
        } else if (entry.type.isNotBlank()) {
            intent.type = entry.type.trim()
        }
        // Extras: one key=value per line; true/false/int/long are typed.
        for (line in entry.extras.lines()) {
            val eq = line.indexOf('=')
            if (eq <= 0) continue
            val key = line.substring(0, eq).trim()
            val value = line.substring(eq + 1).trim()
            when {
                value == "true" || value == "false" ->
                    intent.putExtra(key, value.toBoolean())
                value.toIntOrNull() != null ->
                    intent.putExtra(key, value.toInt())
                value.toLongOrNull() != null ->
                    intent.putExtra(key, value.toLong())
                else -> intent.putExtra(key, value)
            }
        }
        intent.addFlags(
            Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        )
        return intent
    }

    private val iconJobs = mutableSetOf<String>()
    private val iconExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    private fun requestIcon(pkg: String) {
        if (!iconJobs.add(pkg)) return
        iconExecutor.execute {
            val png = store.iconPng(pkg)
            val bmp = png?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            handler.post {
                iconJobs.remove(pkg)
                if (bmp != null) {
                    iconCache[pkg] = bmp
                    (listView.adapter as? CandidateAdapter)?.notifyDataSetChanged()
                }
            }
        }
    }

    private inner class CandidateAdapter : BaseAdapter() {
        override fun getCount(): Int = if (results.isEmpty()) 1 else results.size
        override fun getItem(position: Int): Any = position
        override fun getItemId(position: Int): Long = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup?): View {
            if (results.isEmpty()) {
                return TextView(this@MainActivity).apply {
                    text = getString(R.string.no_match)
                    gravity = Gravity.CENTER
                    setTextColor(color(R.color.muted))
                    setPadding(0, dp(12), 0, dp(12))
                }
            }
            val rank = results.size - 1 - position
            val entry = results[rank]
            val row = LinearLayout(this@MainActivity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(8))
                if (rank == selected) background = roundedBg(color(R.color.accent), 12)
            }
            val icon = ImageView(this@MainActivity)
            val bmp = iconCache[entry.pkg]
            if (bmp != null) {
                icon.setImageBitmap(bmp)
            } else {
                // Placeholder keeps row height; icon fills in async.
                icon.background = roundedBg(color(R.color.key_fn), 10)
                requestIcon(entry.pkg)
            }
            if (entry.isShortcut) {
                val frame = android.widget.FrameLayout(this@MainActivity)
                frame.addView(icon, android.widget.FrameLayout.LayoutParams(dp(40), dp(40)))
                val badge = ImageView(this@MainActivity).apply {
                    setImageResource(R.drawable.ic_mod)
                }
                frame.addView(
                    badge,
                    android.widget.FrameLayout.LayoutParams(
                        dp(18), dp(18), Gravity.TOP or Gravity.END
                    )
                )
                row.addView(frame, LinearLayout.LayoutParams(dp(40), dp(40)))
            } else {
                row.addView(icon, LinearLayout.LayoutParams(dp(40), dp(40)))
            }
            val label = TextView(this@MainActivity).apply {
                text = entry.label
                textSize = 16f
                setTextColor(
                    if (rank == selected) color(R.color.on_accent) else color(R.color.text)
                )
                setPadding(dp(12), 0, 0, 0)
            }
            row.addView(
                label,
                LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            )
            if (entry.alias.isNotBlank()) {
                row.addView(TextView(this@MainActivity).apply {
                    text = entry.alias
                    textSize = 11f
                    setTextColor(
                        if (rank == selected) color(R.color.on_accent)
                        else color(R.color.muted)
                    )
                })
            }
            return row
        }
    }
}
