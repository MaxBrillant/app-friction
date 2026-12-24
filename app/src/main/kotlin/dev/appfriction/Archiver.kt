package dev.appfriction

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller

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
            // Android wants the user to confirm: show its native dialog.
            PackageInstaller.STATUS_PENDING_USER_ACTION ->
                intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
            PackageInstaller.STATUS_SUCCESS -> Prefs(context).resetLeaves(pkg)
            // Cancelled or failed: keep the count, so the next leave asks again.
        }
    }
}
