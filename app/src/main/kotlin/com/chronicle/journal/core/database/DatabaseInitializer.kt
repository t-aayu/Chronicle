package com.chronicle.journal.core.database

import android.content.Context
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.chronicle.journal.core.common.ChronicleError
import com.chronicle.journal.core.security.AndroidKeystoreWrappingBackend
import com.chronicle.journal.core.security.DatabaseKeyManager
import com.chronicle.journal.core.security.DatabaseKeyResult
import com.chronicle.journal.core.security.FileWrappedKeyStorage
import java.io.File
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

sealed interface DatabaseInitState {
    data class Ready(val database: ChronicleDatabase) : DatabaseInitState
    data class Failed(val error: ChronicleError) : DatabaseInitState
}

/**
 * Fail-closed encrypted Room + SQLCipher initializer.
 * Never falls back to plaintext, never uses destructive migration, and never deletes
 * an existing encrypted database on key or migration failure.
 */
object DatabaseInitializer {
    private const val KEY_DIR_NAME = "security"
    private const val KEY_FILE_NAME = "db_key.wrapped"

    fun initialize(context: Context): DatabaseInitState {
        return try {
            System.loadLibrary("sqlcipher")

            val dbFile = context.getDatabasePath(EncryptedDatabaseContract.DATABASE_FILE_NAME)
            val keyFile = File(File(context.filesDir, KEY_DIR_NAME), KEY_FILE_NAME)

            val keyManager = DatabaseKeyManager(
                wrappingBackend = AndroidKeystoreWrappingBackend(),
                keyStorage = FileWrappedKeyStorage(keyFile),
                databaseFileExists = { dbFile.exists() },
            )

            when (val keyResult = keyManager.resolveDatabaseKey()) {
                is DatabaseKeyResult.Failed -> DatabaseInitState.Failed(keyResult.error)
                is DatabaseKeyResult.Ready -> {
                    val factory = SupportOpenHelperFactory(keyResult.dekBytes)
                    val db = Room.databaseBuilder(
                        context.applicationContext,
                        ChronicleDatabase::class.java,
                        EncryptedDatabaseContract.DATABASE_FILE_NAME,
                    )
                        .openHelperFactory(factory)
                        .addMigrations(
                            ChronicleMigrations.MIGRATION_1_2,
                            ChronicleMigrations.MIGRATION_2_3,
                            ChronicleMigrations.MIGRATION_3_4,
                            ChronicleMigrations.MIGRATION_4_5,
                            ChronicleMigrations.MIGRATION_5_6,
                        )
                        .addCallback(object : RoomDatabase.Callback() {
                            override fun onCreate(db: SupportSQLiteDatabase) {
                                super.onCreate(db)
                                ChronicleMigrations.seedDefaultSpaces(db)
                            }
                        })
                        .build()

                    // Verify DB actually opens and decrypts before reporting Ready
                    db.openHelper.readableDatabase.query("SELECT 1").use { cursor ->
                        cursor.moveToFirst()
                    }
                    DatabaseInitState.Ready(db)
                }
            }
        } catch (_: Throwable) {
            DatabaseInitState.Failed(
                ChronicleError.DatabaseFailure(
                    "Unable to open the encrypted journal database. Existing data has been preserved.",
                ),
            )
        }
    }
}
