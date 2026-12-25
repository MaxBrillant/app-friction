package dev.appfriction

import android.content.Context
import java.time.LocalDate

/** Everything the app stores, all per app: leave limit, leave count, the day it was last changed, and its name. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("friction", Context.MODE_PRIVATE)

    /** Watched apps and how many leaves each gets before archiving. Stored as "package=limit". */
    val limits: Map<String, Int>
        get() = sp.getStringSet(LIMITS, emptySet())!!
            .associate { it.substringBefore('=') to it.substringAfter('=').toInt() }

    /** Each app's setting can be changed once per calendar day. */
    fun changedToday(pkg: String) = sp.getString(CHANGED + pkg, null) == today()

    /** Sets [pkg]'s limit, or stops watching it when [limit] is null. Uses up today's change. */
    fun setLimit(pkg: String, limit: Int?) {
        val updated = limits.toMutableMap()
        if (limit == null) updated.remove(pkg) else updated[pkg] = limit
        val edit = sp.edit()
            .putStringSet(LIMITS, updated.map { (p, n) -> "$p=$n" }.toSet())
            .putString(CHANGED + pkg, today())
        if (limit == null) edit.remove(COUNT + pkg).remove(LABEL + pkg)
        edit.apply()
    }

    /** Last seen name of a watched app; Android hides archived apps' details from Friction. */
    fun label(pkg: String): String? = sp.getString(LABEL + pkg, null)

    fun rememberLabel(pkg: String, label: String) {
        if (label(pkg) != label) sp.edit().putString(LABEL + pkg, label).apply()
    }

    /** Records one leave and returns the new total. */
    fun addLeave(pkg: String): Int {
        val n = sp.getInt(COUNT + pkg, 0) + 1
        sp.edit().putInt(COUNT + pkg, n).apply()
        return n
    }

    fun resetLeaves(pkg: String) = sp.edit().remove(COUNT + pkg).apply()

    private fun today() = LocalDate.now().toString()

    companion object {
        const val DEFAULT_LIMIT = 3
        const val MAX_LIMIT = 5
        private const val LIMITS = "limits"
        private const val CHANGED = "changed:"
        private const val COUNT = "count:"
        private const val LABEL = "label:"
    }
}
