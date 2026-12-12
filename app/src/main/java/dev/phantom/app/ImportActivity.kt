package dev.phantom.app

import android.app.Activity
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import dev.phantom.app.runtime.ImportedApps

/** Lists the apps installed on the phone. Tap one to bring it into PHANTOM (or take it out again). */
class ImportActivity : Activity() {

    private class Row(val label: String, val pkg: String)

    private var all: List<Row> = emptyList()
    private var shown: List<Row> = emptyList()
    private var imported: Set<String> = emptySet()
    private val icons = HashMap<String, Drawable?>()

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()
        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val ctx = parent.context
            val row = shown[position]
            val icon = ImageView(ctx).apply {
                layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 40), Ui.dp(ctx, 40))
                setImageDrawable(icons.getOrPut(row.pkg) { try { packageManager.getApplicationIcon(row.pkg) } catch (_: Exception) { null } })
            }
            val texts = LinearLayout(ctx).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = Ui.dp(ctx, 12) }
                addView(Ui.text(ctx, row.label, 15f, Ui.TEXT, bold = true))
                addView(Ui.text(ctx, row.pkg, 11f, Ui.MUTED))
            }
            val state = Ui.text(ctx, if (row.pkg in imported) "Added" else "Add", 12f, if (row.pkg in imported) Ui.GOOD else Ui.ACCENT, bold = true)
            val card = LinearLayout(ctx).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = android.view.Gravity.CENTER_VERTICAL
                background = Ui.glass(ctx, 18)
                val p = Ui.dp(ctx, 12)
                setPadding(p, p, p, p)
                addView(icon)
                addView(texts)
                addView(state)
            }
            return LinearLayout(ctx).apply {
                setPadding(0, 0, 0, Ui.dp(ctx, 8))
                addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
        }
    }

    private var query = ""

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val title = Ui.text(this, "Import apps", 26f, Ui.TEXT, bold = true)
        val sub = Ui.text(this, "Pick phone apps to run inside PHANTOM. The real app is not changed.", 13f, Ui.MUTED)
        val search = EditText(this).apply {
            hint = "Search apps"
            setHintTextColor(Ui.MUTED)
            setTextColor(Ui.TEXT)
            inputType = InputType.TYPE_CLASS_TEXT
            background = Ui.glass(context, 18)
            setPadding(Ui.dp(context, 18), Ui.dp(context, 13), Ui.dp(context, 18), Ui.dp(context, 13))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) { query = s?.toString().orEmpty(); filter() }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        val list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            adapter = this@ImportActivity.adapter
            setOnItemClickListener { _, _, position, _ ->
                val pkg = shown[position].pkg
                if (pkg in imported) ImportedApps.remove(context, pkg) else ImportedApps.add(context, pkg)
                imported = ImportedApps.list(context)
                this@ImportActivity.adapter.notifyDataSetChanged()
            }
        }
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(sub)
            addView(Ui.fullWidth(context, search, 12))
            addView(Ui.gap(context, 12))
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(Ui.screen(this, root))
        imported = ImportedApps.list(this)
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        all = packageManager.queryIntentActivities(intent, 0)
            .map { Row(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) }
            .filter { it.pkg != packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
        filter()
    }

    private fun filter() {
        val q = query.trim().lowercase()
        shown = if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) || it.pkg.contains(q) }
        adapter.notifyDataSetChanged()
    }
}
