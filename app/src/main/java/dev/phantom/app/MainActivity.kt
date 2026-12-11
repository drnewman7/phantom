package dev.phantom.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import android.widget.Toast
import dev.phantom.app.runtime.GuestResolver
import dev.phantom.app.runtime.Guests
import dev.phantom.app.runtime.IdentityStore
import dev.phantom.app.runtime.PhantomLog
import dev.phantom.app.runtime.SlotTable

class MainActivity : Activity() {

    private class AppEntry(val label: String, val pkg: String)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val header = TextView(this).apply {
            text = "PHANTOM 0.0.4\nTap an app to run it inside PHANTOM."
            textSize = 16f
        }
        val logButton = Button(this).apply {
            text = "Log"
            setOnClickListener { startActivity(Intent(context, LogActivity::class.java)) }
        }
        val list = ListView(this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(header)
            addView(logButton)
            addView(list, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars())
                val pad = (16 * resources.displayMetrics.density).toInt()
                v.setPadding(bars.left + pad, bars.top + pad, bars.right + pad, bars.bottom + pad)
                insets
            }
        }
        setContentView(root)

        val apps = loadApps()
        list.adapter = object : ArrayAdapter<AppEntry>(
            this, android.R.layout.simple_list_item_2, android.R.id.text1, apps,
        ) {
            override fun getView(position: Int, convertView: View?, parent: ViewGroup): View {
                val v = super.getView(position, convertView, parent)
                val e = getItem(position)!!
                v.findViewById<TextView>(android.R.id.text1).text = e.label
                v.findViewById<TextView>(android.R.id.text2).text = e.pkg
                return v
            }
        }
        list.setOnItemClickListener { _, _, position, _ -> launch(apps[position]) }
    }

    private fun loadApps(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return packageManager.queryIntentActivities(intent, 0)
            .map { AppEntry(it.loadLabel(packageManager).toString(), it.activityInfo.packageName) }
            .filter { it.pkg != packageName }
            .distinctBy { it.pkg }
            .sortedBy { it.label.lowercase() }
    }

    private fun launch(app: AppEntry) {
        val spec = GuestResolver.resolve(this, app.pkg)
        val launcher = spec?.launcherActivity
        if (spec == null || launcher == null) {
            Toast.makeText(this, "Cannot read ${app.label}", Toast.LENGTH_LONG).show()
            return
        }
        val slot = SlotTable.assign(this, app.pkg)
        if (slot == null) {
            Toast.makeText(this, "All ${Guests.SLOTS} guest slots are used", Toast.LENGTH_LONG).show()
            return
        }
        val fake = IdentityStore.fakeAndroidId(this, app.pkg)
        PhantomLog.append(this, "launch ${app.pkg} in slot $slot, fake android_id $fake")
        val intent = Intent().setClassName(packageName, Guests.stubClassName(slot))
            .putExtra(Guests.EXTRA_GUEST_CLASS, launcher)
        startActivity(intent)
    }
}
