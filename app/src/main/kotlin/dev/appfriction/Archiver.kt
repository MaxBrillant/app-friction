package dev.appfriction

import android.app.KeyguardManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.PowerManager
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo

/** Asks Android to archive an app, the same native archiving the Play Store uses. */
object Archiver {
    const val EXTRA_PKG = "dev.appfriction.PKG"

    fun archive(context: Context, pkg: String) {
        val result = Intent(context, ArchiveResult::class.java).putExtra(EXTRA_PKG, pkg)
        val pending = PendingIntent.getBroadcast(
            context, pkg.hashCode(), result,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE, // system adds the status
        )
        // Fails for apps whose store can't restore them; the count stays, so it retries next leave.
        runCatching { context.packageManager.packageInstaller.requestArchive(pkg, pending.intentSender) }
    }
}

/** Android's answer to an archive request. */
class ArchiveResult : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pkg = intent.getStringExtra(Archiver.EXTRA_PKG) ?: return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            // Android wants the user to confirm: show its native dialog, which the watcher then confirms.
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) ?: return
                val pm = context.packageManager
                AutoConfirm.expect(
                    installer = confirm.resolveActivity(pm)?.packageName,
                    label = runCatching { pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString() }.getOrNull(),
                    unlocked = context.isUnlocked(),
                )
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            // Success: the watcher resets the count when Android reports the app archived.
            // Cancelled or failed: keep the count, so the next leave asks again.
        }
    }
}

/**
 * Presses "Archive" on the confirmation Friction itself triggered, so archiving feels like
 * doing it from App info. Strictly scoped: only within a few seconds of Friction's own request,
 * only in the system app showing that confirmation, and only if the dialog names the app being
 * archived. Anything else is never touched; if the button isn't found, the popup simply stays.
 * Throughout the window, the confirmation never counts as leaving the app underneath it.
 * The popup can only appear on an unlocked phone, so the window only runs while it's unlocked
 * (leaving by locking the phone gets the full window once you unlock).
 */
object AutoConfirm {
    private class Expected(val installer: String, val label: String) {
        @Volatile var until = 0L
        @Volatile var pressed = false
    }

    @Volatile private var expected: Expected? = null

    fun expect(installer: String?, label: String?, unlocked: Boolean) {
        if (installer == null || label == null) return
        expected = Expected(installer, label).apply { until = deadline(unlocked) }
    }

    /** Called when the phone locks or unlocks: pauses or (re)starts the window. */
    fun onLockChange(unlocked: Boolean) {
        expected?.takeIf { !it.pressed }?.until = deadline(unlocked)
    }

    private fun deadline(unlocked: Boolean) =
        if (unlocked) SystemClock.uptimeMillis() + 5_000 else Long.MAX_VALUE

    /** Whether [pkg] is showing (or still closing) the confirmation Friction is waiting for. */
    fun isShowing(pkg: String): Boolean {
        val e = expected ?: return false
        if (SystemClock.uptimeMillis() > e.until) expected = null
        return expected != null && pkg == e.installer
    }

    /** Presses Archive once, if [root] is the expected dialog. Returns false if it isn't ready yet. */
    fun confirm(root: AccessibilityNodeInfo): Boolean {
        val e = expected ?: return true
        if (e.pressed) return true
        // Text search matches substrings (and X's name is just "X"), so require an exact match.
        if (root.findAccessibilityNodeInfosByText(e.label).none { it.text?.toString() == e.label }) return false
        val archive = root.findAccessibilityNodeInfosByViewId("android:id/button1").firstOrNull() ?: return false
        if (!archive.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return false
        e.pressed = true
        return true
    }
}

/** Screen on and not on the lock screen. */
fun Context.isUnlocked() =
    getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked
