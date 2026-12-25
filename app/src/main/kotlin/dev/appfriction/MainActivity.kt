package dev.appfriction

import android.app.Activity
import android.app.AlertDialog
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.InsetDrawable
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowInsets
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView

/**
 * The only screen: what Friction does, then either the button to turn the watcher on,
 * or the app list. Tap an app to set how many leaves it gets. Each app can be changed once a day.
 *
 * Layout: sizes in dp/sp only. One side margin for everything (24dp, growing on wide
 * screens so content stays ~600dp wide and centered). The list spans the full width so
 * its scrollbar sits at the screen edge, clear of the values.
 */
class MainActivity : Activity() {
    private var margin = 0
    private val accent by lazy { themeColor(android.R.attr.colorAccent) }
    private val secondary by lazy { themeColor(android.R.attr.textColorSecondary) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        requestWindowFeature(Window.FEATURE_NO_TITLE) // own title, so all spacing is ours
    }

    // Re-checked every time the screen comes back, e.g. from Accessibility settings.
    override fun onResume() {
        super.onResume()
        render()
    }

    private fun render() {
        margin = dp(maxOf(24, (resources.configuration.screenWidthDp - 600) / 2))
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setOnApplyWindowInsetsListener { v, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
                v.setPadding(bars.left, bars.top, bars.right, 0) // the list handles the bottom
                insets
            }
        }
        root.addView(text("Friction", 28f).apply { setPadding(margin, dp(24), margin, dp(8)) })
        root.addView(text(
            "Apps you choose get archived after you leave them a set number of times. " +
                "To use one again, you'll re-download it.\n\n" +
                "Leaving = anything that takes you out of the app: switching apps, " +
                "notifications, going home or locking your phone. You can change each app once a day.",
            14f, secondary,
        ).apply { setPadding(margin, 0, margin, dp(16)) })
        if (watcherOn()) showApps(root) else showTurnOn(root)
        setContentView(root)
    }

    private fun showTurnOn(root: LinearLayout) {
        root.addView(text("To see when you leave an app, Friction needs Accessibility access.", 16f)
            .apply { setPadding(margin, 0, margin, dp(8)) })
        root.addView(Button(this).apply {
            text = "Open settings"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
            .apply { marginStart = margin })
    }

    private fun showApps(root: LinearLayout) {
        val prefs = Prefs(this)
        var limits = prefs.limits
        val apps = installedApps(prefs, limits.keys).sortedBy { it.pkg !in limits } // watched first

        val adapter = object : BaseAdapter() {
            override fun getCount() = apps.size
            override fun getItem(i: Int) = apps[i]
            override fun getItemId(i: Int) = i.toLong()
            override fun getView(i: Int, convertView: View?, parent: ViewGroup): View {
                val row = convertView as? LinearLayout ?: newRow()
                val limit = limits[apps[i].pkg]
                (row.getChildAt(0) as TextView).text = apps[i].label
                (row.getChildAt(1) as TextView).apply {
                    text = limit?.let(::leaves) ?: "Off"
                    setTextColor(if (limit != null) accent else secondary)
                    setTypeface(null, if (limit != null) Typeface.BOLD else Typeface.NORMAL)
                }
                return row
            }
        }

        root.addView(ListView(this).apply {
            this.adapter = adapter
            // Plain 1dp dividers that line up exactly with the text (the theme's own has extra inset).
            divider = InsetDrawable(ColorDrawable((secondary and 0xFFFFFF) or 0x33000000), margin, 0, margin, 0)
            dividerHeight = dp(1)
            clipToPadding = false // rows scroll under the gesture bar instead of stopping above it
            setOnApplyWindowInsetsListener { v, insets ->
                v.setPadding(0, 0, 0, insets.getInsets(WindowInsets.Type.systemBars()).bottom)
                insets
            }
            setOnItemClickListener { _, _, i, _ ->
                val app = apps[i]
                if (prefs.changedToday(app.pkg)) {
                    AlertDialog.Builder(context)
                        .setMessage("You can change ${app.label} again tomorrow.")
                        .setPositiveButton("OK", null)
                        .show()
                    return@setOnItemClickListener
                }
                val choices = (1..Prefs.MAX_LIMIT).map(::leaves) + "Off"
                val current = limits[app.pkg]
                AlertDialog.Builder(context)
                    .setTitle("Archive ${app.label} after…")
                    // Highlights the current limit; apps that are off suggest the default.
                    .setSingleChoiceItems(choices.toTypedArray(), (current ?: Prefs.DEFAULT_LIMIT) - 1) { picker, choice ->
                        picker.dismiss()
                        val limit = (choice + 1).takeIf { it <= Prefs.MAX_LIMIT }
                        if (limit == current) return@setSingleChoiceItems
                        AlertDialog.Builder(context)
                            .setTitle(limit?.let { "Archive ${app.label} after ${leaves(it)}?" } ?: "Stop archiving ${app.label}?")
                            .setMessage("You can't change this again until tomorrow.")
                            .setPositiveButton("Save") { _, _ ->
                                prefs.setLimit(app.pkg, limit)
                                if (limit != null) prefs.rememberLabel(app.pkg, app.label)
                                limits = prefs.limits
                                adapter.notifyDataSetChanged()
                            }
                            .setNegativeButton("Cancel", null)
                            .show()
                    }
                    .show()
            }
        }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
    }

    private fun leaves(n: Int) = if (n == 1) "1 leave" else "$n leaves"

    /** A list row: app name on the left (up to 2 lines), its setting right-aligned. Grows with font size. */
    private fun newRow() = LinearLayout(this).apply {
        gravity = Gravity.CENTER_VERTICAL
        minimumHeight = dp(56)
        setPadding(margin, dp(8), margin, dp(8))
        addView(text("", 16f).apply {
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
        }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
        addView(text("", 14f).apply { setPadding(dp(16), 0, 0, 0) })
    }

    private fun watcherOn(): Boolean {
        val me = ComponentName(this, LeaveWatcher::class.java)
        return Settings.Secure.getString(contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == me } == true
    }

    private data class App(val pkg: String, val label: String)

    /**
     * Apps Android can actually archive, plus watched apps that aren't launchable right now
     * (e.g. already archived, shown by their remembered name). Same rules as Android's own
     * archiving: not a system app, and installed by a store that can restore it (e.g. Play Store).
     */
    private fun installedApps(prefs: Prefs, watched: Set<String>): List<App> {
        val pm = packageManager
        val restorers = pm.queryBroadcastReceivers(Intent(Intent.ACTION_UNARCHIVE_PACKAGE), PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.packageName }.toSet()
        fun archivable(info: ApplicationInfo): Boolean {
            if (info.flags and (ApplicationInfo.FLAG_SYSTEM or ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0) return false
            val source = runCatching { pm.getInstallSourceInfo(info.packageName) }.getOrNull() ?: return false
            return (source.updateOwnerPackageName ?: source.installingPackageName) in restorers
        }
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val launchable = pm.queryIntentActivities(launcher, PackageManager.ResolveInfoFlags.of(0))
            .map { it.activityInfo.applicationInfo }
            .filter { it.packageName != packageName }
            .distinctBy { it.packageName }
            .filter { it.packageName in watched || archivable(it) }
            .map { App(it.packageName, it.loadLabel(pm).toString()) }
            .onEach { if (it.pkg in watched) prefs.rememberLabel(it.pkg, it.label) }
        val others = (watched - launchable.map { it.pkg }.toSet()).map { App(it, prefs.label(it) ?: it) }
        return (launchable + others).sortedBy { it.label.lowercase() }
    }

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    private fun themeColor(attr: Int): Int {
        val value = TypedValue().also { theme.resolveAttribute(attr, it, true) }
        return if (value.resourceId != 0) getColor(value.resourceId) else value.data
    }

    private fun text(s: String, sp: Float, color: Int? = null) = TextView(this).apply {
        text = s
        textSize = sp
        color?.let(::setTextColor)
    }
}
