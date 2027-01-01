package io.github.fiendforge.flauncher

import android.app.Activity
import android.content.Context
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.text.InputType
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

// Full-screen editor for a modified (option-carrying) entry.
// Rows are label + input + info button, so filled fields stay legible.
class ShortcutEditActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    private lateinit var store: Store
    private var shortcutId = 0L
    private var pkg = ""
    private var isNew = false

    private lateinit var labelEdit: EditText
    private lateinit var aliasEdit: EditText
    private lateinit var dataEdit: EditText
    private lateinit var actionEdit: EditText
    private lateinit var typeEdit: EditText
    private lateinit var extrasEdit: EditText
    private lateinit var componentEdit: EditText
    private lateinit var priorityEdit: EditText
    private lateinit var hiddenCheck: CheckBox

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        shortcutId = intent.getLongExtra("shortcutId", 0)
        pkg = intent.getStringExtra("pkg") ?: ""
        isNew = intent.getBooleanExtra("isNew", false)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(getColor(R.color.bg))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        root.onBarInsets { top, bottom ->
            root.setPadding(dp(16), top + dp(12), dp(16), bottom + dp(12))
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
            text = getString(if (isNew) R.string.mod_add_title else R.string.mod_edit_title)
            textSize = 20f
            setTextColor(getColor(R.color.text))
        })
        root.addView(titleRow)
        root.addView(TextView(this).apply {
            text = pkg
            textSize = 12f
            setTextColor(getColor(R.color.muted))
            setPadding(0, dp(2), 0, dp(8))
        })

        val scroll = ScrollView(this).apply { isFillViewport = true }
        val form = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(form)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        labelEdit = row(form, getString(R.string.label), intent.getStringExtra("label") ?: "",
            getString(R.string.label_info))
        aliasEdit = row(form, getString(R.string.alias), intent.getStringExtra("alias") ?: "",
            getString(R.string.alias_info))
        aliasEdit.restrictToAliasChars()
        dataEdit = row(form, getString(R.string.uri), intent.getStringExtra("data") ?: "",
            getString(R.string.uri_info),
            extraButton = getString(R.string.file) to { pickFile() })
        actionEdit = row(form, getString(R.string.action), intent.getStringExtra("action") ?: "",
            getString(R.string.action_info),
            extraButton = getString(R.string.candidates) to { pickAction() })
        typeEdit = row(form, getString(R.string.mime_type), intent.getStringExtra("type") ?: "",
            getString(R.string.mime_info))
        extrasEdit = row(form, "extras", intent.getStringExtra("extras") ?: "",
            getString(R.string.extras_info),
            multi = true,
            extraButton = getString(R.string.templates) to { pickExtrasTemplate() })
        componentEdit = row(form, getString(R.string.activity), intent.getStringExtra("component") ?: "",
            getString(R.string.activity_info),
            extraButton = getString(R.string.activity_list) to { pickActivity() })

        priorityEdit = row(form, getString(R.string.priority),
            intent.getIntExtra("priority", 0).toString(),
            getString(R.string.priority_info),
            extraButton = getString(R.string.reset) to { priorityEdit.setText("0") })
        priorityEdit.inputType =
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED

        hiddenCheck = CheckBox(this).apply {
            text = getString(R.string.hide_from_candidates)
            isChecked = intent.getBooleanExtra("hidden", false)
        }
        form.addView(hiddenCheck)

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        if (!isNew) {
            buttons.addView(Button(this).apply {
                text = getString(R.string.delete)
                setOnClickListener {
                    store.deleteShortcut(shortcutId)
                    finish()
                }
            })
        }
        buttons.addView(Button(this).apply {
            text = getString(R.string.cancel)
            setOnClickListener { finish() }
        })
        buttons.addView(Button(this).apply {
            text = getString(R.string.save)
            setOnClickListener { save() }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(buttons)

        setContentView(root)
    }

    // One form row: label, input, optional action button, info button.
    private fun row(
        parent: LinearLayout,
        label: String,
        value: String,
        info: String,
        multi: Boolean = false,
        extraButton: Pair<String, () -> Unit>? = null,
    ): EditText {
        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        line.addView(TextView(this).apply {
            text = label
            textSize = 14f
            setTextColor(getColor(R.color.text))
        }, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        val edit = EditText(this).apply {
            setText(value)
            textSize = 14f
            if (multi) {
                minLines = 2
                gravity = Gravity.TOP
            } else {
                isSingleLine = true
            }
        }
        line.addView(
            edit,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        if (extraButton != null) {
            line.addView(Button(this).apply {
                text = extraButton.first
                textSize = 12f
                setOnClickListener { extraButton.second() }
            })
        }
        line.addView(Button(this).apply {
            text = "ⓘ"
            textSize = 18f
            background = null
            setOnClickListener {
                AlertDialog.Builder(this@ShortcutEditActivity)
                    .setTitle(label)
                    .setMessage(info)
                    .setPositiveButton(getString(R.string.close), null)
                    .show()
            }
        }, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT))
        parent.addView(line)
        return edit
    }

    private fun save() {
        val entry = AppEntry(
            pkg = pkg,
            label = labelEdit.text.toString().trim().ifBlank { pkg },
            alias = sanitizeAlias(aliasEdit.text.toString()).trim(),
            hidden = hiddenCheck.isChecked,
            iconPng = null,
            priority = priorityEdit.text.toString().trim().toIntOrNull() ?: 0,
            lastLaunch = 0,
            shortcutId = shortcutId,
            action = actionEdit.text.toString().trim(),
            data = dataEdit.text.toString().trim(),
            extras = extrasEdit.text.toString().trim(),
            component = componentEdit.text.toString().trim(),
            type = typeEdit.text.toString().trim(),
        )
        if (isNew) store.addShortcut(entry) else store.updateShortcut(entry)
        finish()
    }

    private fun pickFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
            )
        }
        @Suppress("DEPRECATION")
        startActivityForResult(intent, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != 1 || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        } catch (e: Exception) {
            // Read-only grant is still usable for viewing.
            try {
                contentResolver.takePersistableUriPermission(
                    uri, Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (ignored: Exception) {
            }
        }
        dataEdit.setText(uri.toString())
    }

    private fun pickAction() {
        val actions = arrayOf(
            "" to getString(R.string.action_empty),
            "android.intent.action.VIEW" to getString(R.string.action_view),
            "android.intent.action.SEND" to getString(R.string.action_send),
            "android.intent.action.EDIT" to getString(R.string.action_edit),
            "android.intent.action.MAIN" to getString(R.string.action_main),
            "android.intent.action.WEB_SEARCH" to getString(R.string.action_web_search),
            "android.intent.action.SEARCH" to getString(R.string.action_search),
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.action_candidates))
            .setItems(actions.map { it.second }.toTypedArray()) { _, which ->
                actionEdit.setText(actions[which].first)
            }
            .show()
    }

    private fun pickExtrasTemplate() {
        val templates = arrayOf(
            "android.intent.extra.TEXT=" to getString(R.string.tpl_shared_text),
            "query=" to getString(R.string.tpl_query),
            "android.intent.extra.SUBJECT=" to getString(R.string.tpl_subject),
        )
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.extras_templates))
            .setItems(templates.map { it.second }.toTypedArray()) { _, which ->
                val cur = extrasEdit.text.toString()
                extrasEdit.setText(
                    if (cur.isBlank()) templates[which].first
                    else cur.trimEnd() + "\n" + templates[which].first
                )
                extrasEdit.setSelection(extrasEdit.text.length)
            }
            .show()
    }

    // Exported activities of the app = externally reachable functions.
    private fun pickActivity() {
        val activities = try {
            @Suppress("DEPRECATION")
            val info = packageManager.getPackageInfo(
                pkg, android.content.pm.PackageManager.GET_ACTIVITIES
            )
            info.activities?.filter { it.exported }?.map { it.name }?.sorted()
                ?: emptyList()
        } catch (e: Exception) {
            emptyList()
        }
        if (activities.isEmpty()) {
            Toast.makeText(this, getString(R.string.no_exported), Toast.LENGTH_SHORT).show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.exported_activities))
            .setItems(activities.toTypedArray()) { _, which ->
                componentEdit.setText(activities[which])
            }
            .show()
    }
}
