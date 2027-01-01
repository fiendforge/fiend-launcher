package io.github.fiendforge.flauncher

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// The whole settings page scrolls (title included) so settings can grow.
// A back-to-top button appears at the bottom right once scrolled down.
class SettingsActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    override fun onPause() {
        super.onPause()
        // Any edit here must reach the launcher's process-level cache.
        MainActivity.cacheDirty = true
    }

    private lateinit var store: Store
    private var apps: List<AppEntry> = emptyList()
    private var showFilter = "all" // all / alias / mod
    private lateinit var listBox: LinearLayout
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        setContentView(buildUi())
        reload()
    }

    override fun onResume() {
        super.onResume()
        if (::store.isInitialized) reload()
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    private fun reload() {
        apps = store.loadAll(includeHidden = true, withIcons = true)
            .sortedWith(compareBy({ it.label.lowercase() }, { it.shortcutId }))
        rebuildList()
    }

    private fun rebuildList() {
        if (!::listBox.isInitialized) return
        listBox.removeAllViews()
        for (entry in apps) {
            val visible = when (showFilter) {
                "alias" -> entry.alias.isNotBlank()
                "mod" -> entry.isShortcut
                else -> true
            }
            if (!visible) continue
            listBox.addView(appRow(entry))
        }
    }

    private fun buildUi(): View {
        val frame = FrameLayout(this).apply {
            setBackgroundColor(getColor(R.color.bg))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
        }
        scroll.addView(root)
        frame.addView(scroll)

        val topButton = Button(this).apply {
            text = getString(R.string.back_to_top)
            visibility = View.GONE
            setOnClickListener { scroll.smoothScrollTo(0, 0) }
        }
        frame.addView(
            topButton,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.END
            ).apply { setMargins(0, 0, dp(16), dp(24)) }
        )
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ ->
            topButton.visibility = if (scrollY > dp(400)) View.VISIBLE else View.GONE
        }
        frame.onBarInsets { top, bottom ->
            root.setPadding(dp(12), top + dp(12), dp(12), bottom + dp(12))
        }

        val titleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        titleRow.addView(Button(this).apply {
            text = "←"
            textSize = 20f
            background = null
            contentDescription = getString(R.string.back)
            setOnClickListener { finish() }
        }, LinearLayout.LayoutParams(dp(48), ViewGroup.LayoutParams.WRAP_CONTENT))
        titleRow.addView(TextView(this).apply {
            text = getString(R.string.settings)
            textSize = 20f
            setTextColor(getColor(R.color.text))
        })
        root.addView(titleRow)

        // Language: system / Japanese / English, on one row.
        val languageRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, 0)
        }
        languageRow.addView(TextView(this).apply {
            text = getString(R.string.language)
            textSize = 14f
            setTextColor(getColor(R.color.muted))
        })
        val prefs = getSharedPreferences("prefs", MODE_PRIVATE)
        val current = prefs.getString("language", "system") ?: "system"
        val languages = listOf(
            "system" to getString(R.string.language_system),
            "ja" to getString(R.string.language_ja),
            "en" to getString(R.string.language_en),
        )
        val group = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        for ((value, label) in languages) {
            group.addView(RadioButton(this).apply {
                id = View.generateViewId()
                text = label
                isChecked = value == current
                setOnClickListener {
                    if (value != current) {
                        prefs.edit().putString("language", value).apply()
                        recreate()
                    }
                }
            })
        }
        languageRow.addView(group)
        root.addView(languageRow)

        val updateButton = Button(this).apply {
            text = getString(R.string.update_list)
        }
        updateButton.setOnClickListener {
            updateButton.isEnabled = false
            updateButton.text = getString(R.string.updating)
            Thread {
                val (added, removed, total) = store.refreshFromSystem(this)
                handler.post {
                    updateButton.isEnabled = true
                    updateButton.text = getString(R.string.update_list)
                    Toast.makeText(
                        this,
                        getString(R.string.update_result, added, removed, total),
                        Toast.LENGTH_SHORT
                    ).show()
                    reload()
                }
            }.start()
        }
        root.addView(updateButton)

        root.addView(Button(this).apply {
            text = getString(R.string.clear_priority)
            setOnClickListener {
                AlertDialog.Builder(this@SettingsActivity)
                    .setMessage(getString(R.string.clear_priority_confirm))
                    .setPositiveButton(getString(R.string.clear_priority)) { _, _ ->
                        store.clearPriority()
                        Toast.makeText(
                            this@SettingsActivity, getString(R.string.cleared),
                            Toast.LENGTH_SHORT
                        ).show()
                        reload()
                    }
                    .setNegativeButton(getString(R.string.cancel), null)
                    .show()
            }
        })


        root.addView(Button(this).apply {
            text = getString(R.string.export_json)
            setOnClickListener {
                val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    type = "application/json"
                    putExtra(Intent.EXTRA_TITLE, "fiendlauncher.json")
                }
                startActivityForResult(intent, REQ_EXPORT)
            }
        })
        root.addView(Button(this).apply {
            text = getString(R.string.import_json)
            setOnClickListener {
                // Import is a full replace (reset), so confirm first.
                AlertDialog.Builder(this@SettingsActivity)
                    .setMessage(getString(R.string.import_confirm))
                    .setPositiveButton(getString(R.string.import_json)) { _, _ ->
                        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                            addCategory(Intent.CATEGORY_OPENABLE)
                            type = "*/*"
                        }
                        startActivityForResult(intent, REQ_IMPORT)
                    }
                    .setNegativeButton(getString(R.string.cancel), null)
                    .show()
            }
        })

        val filterRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        filterRow.addView(TextView(this).apply {
            text = getString(R.string.show_label)
            textSize = 14f
            setTextColor(getColor(R.color.muted))
        })
        // Dynamically added RadioButtons need explicit ids, otherwise
        // RadioGroup cannot uncheck the previous one (all share NO_ID).
        val filterValues = listOf("all", "alias", "mod")
        val filterGroup = RadioGroup(this).apply {
            orientation = RadioGroup.HORIZONTAL
        }
        for ((index, value) in filterValues.withIndex()) {
            filterGroup.addView(RadioButton(this).apply {
                id = index + 1
                text = value
            })
        }
        filterGroup.check(filterValues.indexOf(showFilter) + 1)
        filterGroup.setOnCheckedChangeListener { _, checkedId ->
            showFilter = filterValues[checkedId - 1]
            rebuildList()
        }
        filterRow.addView(filterGroup)
        root.addView(filterRow)

        listBox = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(listBox)
        return frame
    }

    private fun appRow(entry: AppEntry): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(6), dp(6), dp(6))
            alpha = if (entry.hidden) 0.45f else 1f
            setOnClickListener {
                if (entry.isShortcut) editShortcut(entry) else editApp(entry)
            }
        }
        val icon = ImageView(this)
        entry.iconPng?.let {
            icon.setImageBitmap(BitmapFactory.decodeByteArray(it, 0, it.size))
        }
        if (entry.isShortcut) {
            val frame = FrameLayout(this)
            frame.addView(icon, FrameLayout.LayoutParams(dp(36), dp(36)))
            val badge = ImageView(this).apply { setImageResource(R.drawable.ic_mod) }
            frame.addView(
                badge,
                FrameLayout.LayoutParams(dp(18), dp(18), Gravity.TOP or Gravity.END)
            )
            row.addView(frame, LinearLayout.LayoutParams(dp(36), dp(36)))
        } else {
            row.addView(icon, LinearLayout.LayoutParams(dp(36), dp(36)))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(10), 0, 0, 0)
        }
        val labelRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        labelRow.addView(TextView(this).apply {
            text = entry.label
            textSize = 15f
            setTextColor(getColor(R.color.text))
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (entry.priority != 0) {
            labelRow.addView(TextView(this).apply {
                text = if (entry.priority > 0) "▲" + entry.priority
                       else "▼" + (-entry.priority)
                textSize = 13f
                setTextColor(
                    getColor(if (entry.priority > 0) R.color.accent else R.color.danger)
                )
            })
        }
        texts.addView(labelRow)
        texts.addView(TextView(this).apply {
            // Package name in muted gray, alias in accent: entries that
            // still need an alias are visible at a glance.
            val sb = android.text.SpannableStringBuilder(entry.pkg)
            if (entry.alias.isNotBlank()) {
                sb.append("  ")
                val start = sb.length
                sb.append(entry.alias)
                sb.setSpan(
                    android.text.style.ForegroundColorSpan(getColor(R.color.accent)),
                    start, sb.length,
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
                sb.setSpan(
                    android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                    start, sb.length,
                    android.text.Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
            text = sb
            textSize = 12f
            setTextColor(getColor(R.color.muted))
        })
        row.addView(texts, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        return row
    }

    private fun editApp(entry: AppEntry) {
        startActivity(
            android.content.Intent(this, AliasEditActivity::class.java).apply {
                putExtra("pkg", entry.pkg)
                putExtra("label", entry.label)
                putExtra("alias", entry.alias)
                putExtra("hidden", entry.hidden)
                putExtra("priority", entry.priority)
            }
        )
    }

    private fun editShortcut(entry: AppEntry, isNew: Boolean = false) {
        val intent = android.content.Intent(this, ShortcutEditActivity::class.java).apply {
            putExtra("shortcutId", entry.shortcutId)
            putExtra("pkg", entry.pkg)
            putExtra("isNew", isNew)
            putExtra("label", if (isNew) entry.label + " " else entry.label)
            putExtra("alias", if (isNew) "" else entry.alias)
            putExtra("data", entry.data)
            putExtra("action", entry.action)
            putExtra("type", entry.type)
            putExtra("extras", entry.extras)
            putExtra("component", entry.component)
            putExtra("hidden", entry.hidden && !isNew)
            putExtra("priority", if (isNew) 0 else entry.priority)
        }
        startActivity(intent)
    }

    @Deprecated("startActivityForResult")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data ?: return
        if (resultCode != RESULT_OK) return
        Thread {
            val message = try {
                when (requestCode) {
                    REQ_EXPORT -> {
                        contentResolver.openOutputStream(uri)?.use {
                            it.write(store.exportJson().toByteArray(Charsets.UTF_8))
                        } ?: throw IllegalStateException("open failed")
                        getString(R.string.exported)
                    }
                    REQ_IMPORT -> {
                        val text = contentResolver.openInputStream(uri)?.use {
                            it.readBytes().toString(Charsets.UTF_8)
                        } ?: throw IllegalStateException("open failed")
                        val (aliases, mods, ignored) = store.importJson(text)
                        getString(R.string.import_result, aliases, mods, ignored)
                    }
                    else -> return@Thread
                }
            } catch (e: Exception) {
                getString(R.string.import_export_failed, e.message ?: e.javaClass.simpleName)
            }
            handler.post {
                Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                reload()
            }
        }.start()
    }

    companion object {
        private const val REQ_EXPORT = 1
        private const val REQ_IMPORT = 2
    }
}
