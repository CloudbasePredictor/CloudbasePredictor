package com.cloudbasepredictor.data.local

import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.database.sqlite.SQLiteDatabaseLockedException
import android.database.sqlite.SQLiteException
import android.database.sqlite.SQLiteFullException
import androidx.core.content.edit
import com.cloudbasepredictor.di.DatabaseHealthPreferences
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import timber.log.Timber

/**
 * Decides what a database failure costs the user.
 *
 * Every database failure turns the forecast cache off for the rest of the session. A full
 * disk or a locked database ends there. Any other failure schedules a reset: the database
 * file is deleted before it is opened on the next start, and favorites come back from the
 * backup. Only a failure that returns after such a reset, before any successful write,
 * raises the blocking dialog.
 */
@SingleIn(AppScope::class)
class DatabaseErrorManager @Inject constructor(
    private val context: Context,
    @param:DatabaseHealthPreferences private val prefs: SharedPreferences,
) {
    private val _showError = MutableStateFlow(false)
    val showError: StateFlow<Boolean> = _showError

    @Volatile
    var isCacheAvailable: Boolean = true
        private set

    fun reportError(error: Throwable) {
        if (!isDatabaseError(error)) return
        Timber.e(error, "Database error reported")
        isCacheAvailable = false
        when {
            isSessionOnlyDatabaseError(error) -> Unit
            prefs.getBoolean(KEY_RESET_DONE, false) -> _showError.value = true
            // Written synchronously: the process may end before an apply() would land.
            else -> prefs.edit(commit = true) { putBoolean(KEY_RESET_PENDING, true) }
        }
    }

    /** A database write succeeded, so an earlier reset fixed the database. */
    fun reportSuccess() {
        if (prefs.getBoolean(KEY_RESET_DONE, false)) {
            prefs.edit(commit = true) { remove(KEY_RESET_DONE) }
        }
    }

    /**
     * Runs the reset scheduled by [reportError]. The database calls it right before it
     * first opens the file, on a background thread.
     */
    fun applyPendingReset() {
        if (!prefs.getBoolean(KEY_RESET_PENDING, false)) return
        Timber.w("Resetting the local database after a failure in the previous session")
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
        prefs.edit(commit = true) {
            remove(KEY_RESET_PENDING)
            putBoolean(KEY_RESET_DONE, true)
        }
    }

    fun clearDatabaseAndRestart() {
        context.deleteDatabase(AppDatabase.DATABASE_NAME)
        val intent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        if (intent != null) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            context.startActivity(intent)
        }
        Runtime.getRuntime().exit(0)
    }

    internal companion object {
        const val PREFS_NAME = "database_health"
        private const val KEY_RESET_PENDING = "reset_pending"
        private const val KEY_RESET_DONE = "reset_done"
    }
}

/**
 * SQLite errors and Room's state errors (failed migration or integrity check, closed
 * database). An [IllegalStateException] counts only because callers report exceptions from
 * database calls alone; class names cannot narrow it further, since R8 renames them.
 */
internal fun isDatabaseError(error: Throwable): Boolean {
    if (error is CancellationException) return false
    return error is SQLiteException || error is IllegalStateException
}

/** A full disk or a locked database is not fixed by deleting the database. */
internal fun isSessionOnlyDatabaseError(error: Throwable): Boolean {
    return generateSequence(error) { it.cause }
        .take(MAX_CAUSE_DEPTH)
        .any { it is SQLiteFullException || it is SQLiteDatabaseLockedException }
}

private const val MAX_CAUSE_DEPTH = 8
