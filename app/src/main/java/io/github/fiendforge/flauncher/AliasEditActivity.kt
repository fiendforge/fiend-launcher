package io.github.fiendforge.flauncher

import android.app.Activity
import android.content.Context
import android.app.AlertDialog
import android.content.Intent
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.text.InputType
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

// Full-screen editor for a base entry, same row style as the mod editor.
class AliasEditActivity : Activity() {

    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LocaleHelper.wrap(newBase))
    }

    private fun dp(v: Int): Int = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(this)
        val pkg = intent.getStringExtra("pkg") ?: ""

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
            text = intent.getStringExtra("label") ?: ""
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

        val line = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        line.addView(TextView(this).apply {
            text = getString(R.string.alias)
            textSize = 14f
            setTextColor(getColor(R.color.text))
        }, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        val aliasEdit = EditText(this).apply {
            setText(intent.getStringExtra("alias") ?: "")
            textSize = 14f
            isSingleLine = true
        }
        aliasEdit.restrictToAliasChars()
        line.addView(
            aliasEdit,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        line.addView(Button(this).apply {
            text = "ⓘ"
            textSize = 18f
            background = null
            setOnClickListener {
                AlertDialog.Builder(this@AliasEditActivity)
                    .setTitle(getString(R.string.alias))
                    .setMessage(
                        getString(R.string.alias_info)
                    )
                    .setPositiveButton(getString(R.string.close), null)
                    .show()
            }
        }, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT))
        form.addView(line)

        val priorityLine = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(6), 0, dp(6))
        }
        priorityLine.addView(TextView(this).apply {
            text = getString(R.string.priority)
            textSize = 14f
            setTextColor(getColor(R.color.text))
        }, LinearLayout.LayoutParams(dp(84), ViewGroup.LayoutParams.WRAP_CONTENT))
        val priorityEdit = EditText(this).apply {
            setText(intent.getIntExtra("priority", 0).toString())
            textSize = 14f
            isSingleLine = true
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        priorityLine.addView(
            priorityEdit,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        )
        priorityLine.addView(Button(this).apply {
            text = getString(R.string.reset)
            textSize = 12f
            setOnClickListener { priorityEdit.setText("0") }
        })
        priorityLine.addView(Button(this).apply {
            text = "ⓘ"
            textSize = 18f
            background = null
            setOnClickListener {
                AlertDialog.Builder(this@AliasEditActivity)
                    .setTitle(getString(R.string.priority))
                    .setMessage(getString(R.string.priority_info))
                    .setPositiveButton(getString(R.string.close), null)
                    .show()
            }
        }, LinearLayout.LayoutParams(dp(44), ViewGroup.LayoutParams.WRAP_CONTENT))
        form.addView(priorityLine)

        val hiddenCheck = CheckBox(this).apply {
            text = getString(R.string.hide_from_candidates)
            isChecked = intent.getBooleanExtra("hidden", false)
        }
        form.addView(hiddenCheck)

        val buttons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, dp(10), 0, 0)
        }
        buttons.addView(Button(this).apply {
            text = getString(R.string.add_mod)
            setOnClickListener {
                startActivity(
                    Intent(this@AliasEditActivity, ShortcutEditActivity::class.java).apply {
                        putExtra("pkg", pkg)
                        putExtra("isNew", true)
                        putExtra("label", (intent.getStringExtra("label") ?: "") + " ")
                    }
                )
            }
        })
        buttons.addView(Button(this).apply {
            text = getString(R.string.cancel)
            setOnClickListener { finish() }
        })
        buttons.addView(Button(this).apply {
            text = getString(R.string.save)
            setOnClickListener {
                store.updateAlias(
                    pkg,
                    sanitizeAlias(aliasEdit.text.toString()).trim(),
                    hiddenCheck.isChecked
                )
                store.setPriority(
                    pkg, 0,
                    priorityEdit.text.toString().trim().toIntOrNull() ?: 0
                )
                finish()
            }
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        form.addView(buttons)

        setContentView(root)
    }
}
