package com.cloudbasepredictor.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper

/**
 * Runs [beforeOpen] once, right before the database file is first opened. Room opens the
 * file lazily on its query thread, so the work stays off the main thread even when the
 * database object is created there.
 */
internal class BeforeOpenHelperFactory(
    private val delegate: SupportSQLiteOpenHelper.Factory,
    private val beforeOpen: () -> Unit,
) : SupportSQLiteOpenHelper.Factory {
    override fun create(configuration: SupportSQLiteOpenHelper.Configuration): SupportSQLiteOpenHelper =
        BeforeOpenHelper(delegate.create(configuration), beforeOpen)
}

private class BeforeOpenHelper(
    private val delegate: SupportSQLiteOpenHelper,
    beforeOpen: () -> Unit,
) : SupportSQLiteOpenHelper by delegate {
    private val prepared = lazy(LazyThreadSafetyMode.SYNCHRONIZED, beforeOpen)

    override val writableDatabase: SupportSQLiteDatabase
        get() {
            prepared.value
            return delegate.writableDatabase
        }

    override val readableDatabase: SupportSQLiteDatabase
        get() {
            prepared.value
            return delegate.readableDatabase
        }
}
