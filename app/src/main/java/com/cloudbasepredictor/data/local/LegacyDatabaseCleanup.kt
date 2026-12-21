package com.cloudbasepredictor.data.local

import android.content.Context
import com.cloudbasepredictor.di.ApplicationScope
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.io.File
import java.security.KeyStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Deletes the encrypted database of releases up to 1.9.2 together with its passphrase
 * preferences and Keystore keys. That database only held caches and favorites, and the
 * favorites come back from [com.cloudbasepredictor.data.place.FavoritePlacesBackupStore],
 * so nothing is migrated. Each step is independent and failures are only logged.
 */
@SingleIn(AppScope::class)
class LegacyDatabaseCleanup @Inject constructor(
    private val context: Context,
    @param:ApplicationScope private val appScope: CoroutineScope,
) {
    fun schedule() {
        appScope.launch { run() }
    }

    fun run() {
        val prefsDir = File(context.applicationInfo.dataDir, "shared_prefs")
        val hasLegacyState = context.getDatabasePath(LEGACY_DATABASE_NAME).exists() ||
            LEGACY_PREFS_NAMES.any { File(prefsDir, "$it.xml").exists() }
        if (!hasLegacyState) return

        val keysDeleted = step("delete legacy Keystore keys") {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            LEGACY_KEY_ALIASES.filter(keyStore::containsAlias).forEach(keyStore::deleteEntry)
        }
        step("delete legacy database") { context.deleteDatabase(LEGACY_DATABASE_NAME) }
        // The preferences files keep the cleanup pending until the keys are gone too.
        if (keysDeleted) {
            LEGACY_PREFS_NAMES.forEach { name ->
                step("delete $name") { context.deleteSharedPreferences(name) }
            }
        }
    }

    // Keystore and file errors are device specific; none of them may reach startup.
    @Suppress("TooGenericExceptionCaught")
    private inline fun step(name: String, block: () -> Unit): Boolean {
        return try {
            block()
            true
        } catch (e: Exception) {
            Timber.w(e, "Legacy database cleanup: %s failed", name)
            false
        }
    }

    internal companion object {
        const val LEGACY_DATABASE_NAME = "cloudbase_predictor.db"

        /** Passphrase stores of 1.8.0-1.9.2 and of releases before 1.8.0 (Jetpack Security). */
        val LEGACY_PREFS_NAMES = listOf("db_passphrase_store", "db_encryption_prefs")

        /** The passphrase key of 1.8.0-1.9.2 and the Jetpack Security master key. */
        val LEGACY_KEY_ALIASES = listOf("db_passphrase_key", "_androidx_security_master_key_")

        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    }
}
