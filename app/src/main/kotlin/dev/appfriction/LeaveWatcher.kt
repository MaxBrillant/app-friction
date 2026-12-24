package dev.appfriction

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

/**
 * Tracks which app is in front. Any change away from a watched app counts as one
 * leave: another app, home, the notification shade, a call, or the screen turning off.
 * The only exception is the keyboard, which draws inside the app you're using.
 */
class LeaveWatcher : AccessibilityService() {
    private val prefs by lazy { Prefs(this) }
    private var current: String? = null

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF) moveTo(null) else refresh()
        }
    }

    override fun onServiceConnected() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        registerReceiver(screen, filter, RECEIVER_NOT_EXPORTED)
        refresh()
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(screen) }
        super.onDestroy()
    }

    // Events only say "something changed"; the active window says what is really in front.
    // This also catches silent returns (closing the shade, unlocking) that send no app event.
    override fun onAccessibilityEvent(event: AccessibilityEvent) = refresh()

    override fun onInterrupt() {}

    private fun refresh() {
        val front = rootInActiveWindow?.packageName?.toString() ?: return
        if (front == current || front == keyboardPackage()) return
        moveTo(front)
    }

    /** [pkg] is now in front (null = screen off). Counts a leave if a watched app was left. */
    private fun moveTo(pkg: String?) {
        val left = current
        current = pkg
        if (left == null || left == pkg) return
        val limit = prefs.limits[left] ?: return
        if (prefs.addLeave(left) >= limit) Archiver.archive(this, left)
    }

    private fun keyboardPackage(): String? =
        Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)
            ?.substringBefore('/')
}
