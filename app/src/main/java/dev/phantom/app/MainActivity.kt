package dev.phantom.app

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.drawable.Drawable
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import dev.phantom.app.runtime.GuestControl
import dev.phantom.app.runtime.SettingsStore
import dev.phantom.app.runtime.SlotTable
import dev.phantom.app.runtime.VirtualApps
import dev.phantom.app.runtime.ImportedApps

class MainActivity : Activity() {

    private class Row(val label: String, val pkg: String)

    private class Holder(val icon: ImageView, val title: TextView, val sub: TextView, val badge: TextView)

    private var all: List<Row> = emptyList()
    private var shown: List<Row> = emptyList()
    private var slots: Map<Int, String> = emptyMap()
    private val icons = HashMap<String, Drawable?>()
    private var query = ""

    private val adapter = object : BaseAdapter() {
        override fun getCount() = shown.size
        override fun getItem(position: Int) = shown[position]
        override fun getItemId(position: Int) = position.toLong()

        override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
            val ctx = parent.context
            val holder: Holder
            val view: View
            if (convertView == null) {
                val icon = ImageView(ctx).apply {
                    layoutParams = LinearLayout.LayoutParams(Ui.dp(ctx, 44), Ui.dp(ctx, 44))
                }
                val title = Ui.text(ctx, "", 16f, Ui.TEXT, bold = true)
                val sub = Ui.text(ctx, "", 12f, Ui.MUTED)
                val texts = LinearLayout(ctx).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                        .apply { marginStart = Ui.dp(ctx, 12) }
                    addView(title)
                    addView(sub)
                }
                val badge = Ui.text(ctx, "", 11f, Ui.GOOD, bold = true).apply {
                    background = Ui.glass(ctx, 12, 1.2f)
                    setPadding(Ui.dp(ctx, 8), Ui.dp(ctx, 3), Ui.dp(ctx, 8), Ui.dp(ctx, 3))
                }
                val row = LinearLayout(ctx).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = Ui.glass(ctx, 20)
                    val p = Ui.dp(ctx, 14)
                    setPadding(p, p, p, p)
                    addView(icon)
                    addView(texts)
                    addView(badge)
                }
                // ListView needs a wrapper to keep a gap between cards.
                view = LinearLayout(ctx).apply {
                    setPadding(0, 0, 0, Ui.dp(ctx, 8))
                    addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                    Motion.pressable(row)
                }
                holder = Holder(icon, title, sub, badge)
                view.tag = holder
            } else {
                view = convertView
                holder = convertView.tag as Holder
            }

            val row = shown[position]
            holder.title.text = row.label
            holder.icon.setImageDrawable(icons.getOrPut(row.pkg) {
                if (VirtualApps.has(ctx, row.pkg)) VirtualApps.icon(ctx, row.pkg) else try { packageManager.getApplicationIcon(row.pkg) } catch (_: Exception) { null }
            })
            val slot = slots.entries.firstOrNull { it.value == row.pkg }?.key
            if (slot != null) {
                val gen = SettingsStore.load(ctx, row.pkg).generation
                holder.sub.text = "Identity #${gen + 1}"
                holder.badge.text = "Slot ${slot + 1}"
                holder.badge.visibility = View.VISIBLE
            } else {
                holder.sub.text = if (VirtualApps.has(ctx, row.pkg)) "${row.pkg}  ·  installed in PHANTOM" else row.pkg
                holder.badge.visibility = View.GONE
            }
            return view
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val title = Ui.text(this, "PHANTOM", 28f, Ui.TEXT, bold = true)
        val subtitle = Ui.text(this, "Run apps in a private space.", 13f, Ui.MUTED)
        val logButton = Ui.button(this, "Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
        val installButton = Ui.button(this, "Install APK", primary = true) { pickApk() }
        val importButton = Ui.button(this, "Import apps") { startActivity(Intent(this, ImportActivity::class.java)) }
        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                addView(title)
                addView(subtitle)
            }
            addView(texts)
            addView(logButton)
        }

        val search = EditText(this).apply {
            hint = "Search apps"
            setHintTextColor(Ui.MUTED)
            setTextColor(Ui.TEXT)
            inputType = InputType.TYPE_CLASS_TEXT
            background = Ui.glass(context, 18)
            setPadding(Ui.dp(context, 18), Ui.dp(context, 13), Ui.dp(context, 18), Ui.dp(context, 13))
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    query = s?.toString().orEmpty()
                    applyFilter()
                }
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            })
        }

        val list = ListView(this).apply {
            divider = null
            dividerHeight = 0
            this.adapter = this@MainActivity.adapter
            setOnItemLongClickListener { _, _, position, _ ->
                val row = shown[position]
                if (slots.containsValue(row.pkg)) {
                    AlertDialog.Builder(context)
                        .setTitle("Remove ${row.label}?")
                        .setMessage("Wipes its data, identity and settings inside PHANTOM. The real app stays installed.")
                        .setPositiveButton("Remove") { _, _ ->
                            GuestControl.remove(context, row.pkg)
                            onResume()
                        }
                        .setNegativeButton("Cancel", null)
                        .show()
                } else {
                    Toast.makeText(context, "${row.label} is not in PHANTOM yet", Toast.LENGTH_SHORT).show()
                }
                true
            }
            setOnItemClickListener { _, _, position, _ ->
                startActivity(Intent(context, AppDetailActivity::class.java).putExtra("pkg", shown[position].pkg))
            }
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(top)
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(importButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = Ui.dp(context, 8) })
                addView(installButton, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            }.let { Ui.fullWidth(context, it, 12) })
            addView(Ui.fullWidth(context, search, 12))
            addView(Ui.gap(context, 14))
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        }
        setContentView(Ui.screen(this, root))
        Motion.rise(listOf(top, search, list))

        all = loadApps()
        applyFilter()

        // Test hook for automated compatibility runs. Only works in debuggable builds.
        if ((applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
            intent.getStringExtra("phantom.autorun")?.let { pkg ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    GuestControl.launch(this, pkg)?.let { dev.phantom.app.runtime.PhantomLog.append(this, "autorun failed: $it") }
                }
            }
        }
    }

    private fun pickApk() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/vnd.android.package-archive", "application/zip", "application/octet-stream", "*/*"))
        }
        startActivityForResult(i, 77)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (requestCode != 77 || resultCode != RESULT_OK || uri == null) return
        Toast.makeText(this, "Installing into PHANTOM…", Toast.LENGTH_SHORT).show()
        Thread {
            val msg = try {
                val pkg = VirtualApps.install(this, uri)
                "Installed ${VirtualApps.label(this, pkg) ?: pkg} in PHANTOM"
            } catch (t: Throwable) {
                dev.phantom.app.runtime.PhantomLog.append(this, "APK install failed: ${dev.phantom.app.runtime.PhantomLog.describe(t)}")
                "Install failed: ${t.message ?: t.javaClass.simpleName}"
            }
            runOnUiThread {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
                all = loadApps()
                icons.clear()
                onResume()
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        val locked = dev.phantom.app.runtime.AppLock.gate(this)
        findViewById<View>(android.R.id.content).visibility = if (locked) View.INVISIBLE else View.VISIBLE
        if (locked) return
        slots = SlotTable.all(this)
        all = loadApps()
        icons.clear()
        applyFilter()
    }

    private fun applyFilter() {
        val q = query.trim().lowercase()
        val matching = if (q.isEmpty()) all else all.filter { it.label.lowercase().contains(q) || it.pkg.contains(q) }
        shown = matching.sortedBy { if (slots.containsValue(it.pkg)) 0 else 1 }
        adapter.notifyDataSetChanged()
    }

    private fun loadApps(): List<Row> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val keep = VirtualApps.list(this).toSet() + ImportedApps.list(this) + SlotTable.all(this).values
        val virtual = VirtualApps.list(this).map { Row(VirtualApps.label(this, it) ?: it, it) }
        return (virtual + packageManager.queryIntentActivities(intent, 0)
            .map { Row(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) })
            .filter { it.pkg != packageName && it.pkg in keep }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }
}
