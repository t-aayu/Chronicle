package com.chronicle.journal.core.database

import android.content.Context
import androidx.sqlite.db.SupportSQLiteOpenHelper
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Phase 0 compatibility contract proving SQLCipher + Room SupportSQLiteOpenHelperFactory
 * integration on API 29+ without destructive migration fallback.
 *
 * Production RoomDatabase tables and DAOs are deferred to Phase 1A.
 */
object EncryptedDatabaseContract {
    const val DATABASE_FILE_NAME: String = "chronicle_encrypted.db"

    fun createSupportFactory(passphrase: ByteArray): SupportSQLiteOpenHelper.Factory {
        require(passphrase.isNotEmpty()) { "Database passphrase must not be empty" }
        return SupportOpenHelperFactory(passphrase)
    }

    fun loadNativeLibrary(context: Context) {
        System.loadLibrary("sqlcipher")
    }
}
