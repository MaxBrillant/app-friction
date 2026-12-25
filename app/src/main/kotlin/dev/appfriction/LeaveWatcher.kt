package dev.appfriction

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo

/**
 * Tracks which app is in front. Any change away from a watched app counts as one leave:
 * another app, home, the notification shade, a call, or the screen turning off.
 * Windows that aren't a place you can go (keyboards, floating accessibility buttons, the
 * split-screen divider, the magnifier) never count. It also presses Archive on the
 * confirmations Friction itself triggers (see [AutoConfirm]).
 */
class LeaveWatcher : AccessibilityService() {
    private val prefs by lazy { Prefs(this) }
    private val handler = Handler(Looper.getMainLooper())
    private val recheck = Runnable { refresh() }
    private var current: String? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            AutoConfirm.onLockChange(isUnlocked())
            if (intent.action == Intent.ACTION_SCREEN_OFF) moveTo(null) else refresh()
        }
    }

    // A count is "leaves since the app was last restored": start over whenever an app is
    // archived (by Friction or anything else) or uninstalled, but not on a normal update.
    // Android marks archiving as both "replacing" and "archival", so check archival first.
    private val removed = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val pkg = intent.data?.schemeSpecificPart ?: return
            val archived = intent.getBooleanExtra(Intent.EXTRA_ARCHIVAL, false)
            if (archived || !intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) prefs.resetLeaves(pkg)
        }
    }

    override fun onServiceConnected() {
        val screenEvents = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screen, screenEvents, RECEIVER_NOT_EXPORTED)
        val removals = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply { addDataScheme("package") }
        registerReceiver(removed, removals, RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }
        runCatching { unregisterReceiver(removed) }
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    // Events only say "something changed"; the active window says what is really in front.
    // This also catches silent returns (closing the shade, unlocking) that send no app event.
    override fun onAccessibilityEvent(event: AccessibilityEvent) = refresh()

    override fun onInterrupt() {}

    private fun refresh() {
        val window = windows.firstOrNull { it.isActive } ?: return
        if (window.type in NOT_A_PLACE) return
        val root = window.root ?: return
        val front = root.packageName?.toString() ?: return
        if (AutoConfirm.isShowing(front)) {
            // Friction's own archive confirmation: press Archive, and don't count it as leaving.
            // If it's still drawing, look again shortly (stops once the 5 s window ends).
            if (!AutoConfirm.confirm(root)) {
                handler.removeCallbacks(recheck)
                handler.postDelayed(recheck, 150)
            }
            return
        }
        if (front != current) moveTo(front)
    }

    /** [pkg] is now in front (null = screen off). Counts a leave if a watched app was left. */
    private fun moveTo(pkg: String?) {
        val left = current
        current = pkg
        if (left == null || left == pkg) return
        val limit = prefs.limits[left] ?: return
        if (prefs.addLeave(left) >= limit) Archiver.archive(this, left)
    }

    private companion object {
        val NOT_A_PLACE = setOf(
            AccessibilityWindowInfo.TYPE_INPUT_METHOD,
            AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY,
            AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER,
            AccessibilityWindowInfo.TYPE_MAGNIFICATION_OVERLAY,
        )
    }
}
