package com.cloudbasepredictor.data.local

import android.content.ContextWrapper
import com.cloudbasepredictor.testing.FakeSharedPreferences
import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseErrorManagerTest {
    private val prefs = FakeSharedPreferences()
    private val deletedDatabases = mutableListOf<String>()
    private val context = object : ContextWrapper(null) {
        override fun deleteDatabase(name: String): Boolean {
            deletedDatabases += name
            return true
        }
    }

    private fun newSession() = DatabaseErrorManager(context, prefs)

    @Test
    fun firstFailure_disablesCacheAndResetsOnNextStartWithoutDialog() {
        val session = newSession()

        session.reportError(IllegalStateException("migration failed"))

        assertFalse(session.isCacheAvailable)
        assertFalse(session.showError.value)
        assertEquals(emptyList<String>(), deletedDatabases)

        newSession().applyPendingReset()

        assertEquals(listOf(AppDatabase.DATABASE_NAME), deletedDatabases)
    }

    @Test
    fun failureAfterReset_showsDialog() {
        newSession().reportError(IllegalStateException("migration failed"))
        val afterReset = newSession().apply { applyPendingReset() }

        afterReset.reportError(IllegalStateException("migration failed"))

        assertTrue(afterReset.showError.value)
    }

    @Test
    fun successfulWriteAfterReset_clearsTheResetMarker() {
        newSession().reportError(IllegalStateException("migration failed"))
        newSession().apply {
            applyPendingReset()
            reportSuccess()
        }
        val later = newSession().apply { applyPendingReset() }

        later.reportError(IllegalStateException("disk image is malformed"))

        assertFalse(later.showError.value)
        assertEquals(1, deletedDatabases.size)
    }

    @Test
    fun applyPendingReset_withoutFailure_keepsDatabase() {
        newSession().applyPendingReset()

        assertEquals(emptyList<String>(), deletedDatabases)
    }

    @Test
    fun nonDatabaseErrors_areIgnored() {
        val session = newSession()

        session.reportError(CancellationException("forecast load cancelled"))
        session.reportError(IllegalArgumentException("bad input"))

        assertTrue(session.isCacheAvailable)
        newSession().applyPendingReset()
        assertEquals(emptyList<String>(), deletedDatabases)
    }
}
