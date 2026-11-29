package com.chronicle.journal.core.database

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.security.AndroidKeystoreWrappingBackend
import com.chronicle.journal.core.security.DatabaseKeyManager
import com.chronicle.journal.core.security.DatabaseKeyResult
import com.chronicle.journal.core.security.FileWrappedKeyStorage
import java.io.File
import kotlinx.coroutines.runBlocking
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Mandatory Phase 1A runtime security & FTS verification suite.
 * Covers SQLCipher DB creation, reopening, wrong-key rejection, unkeyed SQLite rejection,
 * WAL/sidecar plaintext inspection, Room transactions, FTS4 English/Hindi indexing, and Keystore wrapping.
 */
@RunWith(AndroidJUnit4::class)
class EncryptedDatabaseInstrumentedTest {
    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        System.loadLibrary("sqlcipher")
    }

    @Test
    fun sqlcipherAndFts_encryptAtRestAndRejectWrongKeys(): Unit = runBlocking {
        val dbName = "phase1a_gate_test.db"
        context.deleteDatabase(dbName)
        val dbFile = context.getDatabasePath(dbName)
        val key = ByteArray(32) { (it + 1).toByte() }
        val wrongKey = ByteArray(32) { (it + 99).toByte() }

        val sentinelEnglish = "SYNTHETIC_SECRET_PARADE_TOKEN_98765"
        val sentinelHindi = "सिंथेटिक_हिन्दी_परीक्षण"
        val entryId = ChronicleId.random().value

        // 1. Create encrypted DB, insert record, verify FTS English & Hindi
        val db = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key))
            .build()

        db.withTransaction {
            db.journalEntryDao().upsert(
                JournalEntryEntity(
                    id = entryId,
                    title = "Gate Test",
                    markdownBody = "$sentinelEnglish and $sentinelHindi",
                    entryType = "daily_journal",
                    occurredDate = "2026-11-27",
                    occurredTime = null,
                    occurredZoneId = "Asia/Kolkata",
                    createdAtUtc = 1_000L,
                    updatedAtUtc = 1_000L,
                    publishedAtUtc = 1_000L,
                    status = "PUBLISHED",
                    templateId = null,
                    templateVersion = null,
                ),
            )
        }

        val englishHits = db.journalEntryDao().searchPublishedFts("SYNTHETIC_SECRET_PARADE_TOKEN_98765")
        val hindiHits = db.journalEntryDao().searchPublishedFts(sentinelHindi)
        assertEquals(1, englishHits.size)
        assertEquals(1, hindiHits.size)
        db.close()

        // 2. Verify raw DB & WAL/sidecar files do not contain plaintext
        assertTrue(dbFile.exists())
        val rawDbText = dbFile.readBytes().decodeToString()
        assertFalse(rawDbText.contains(sentinelEnglish))
        val walFile = File("${dbFile.absolutePath}-wal")
        if (walFile.exists()) {
            assertFalse(walFile.readBytes().decodeToString().contains(sentinelEnglish))
        }

        // 3. Verify ordinary unkeyed SQLite cannot read encrypted DB
        val unkeyedFailed = runCatching {
            SQLiteDatabase.openDatabase(dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { plain ->
                plain.rawQuery("SELECT count(*) FROM journal_entries", null).use { it.moveToFirst() }
            }
        }.isFailure
        assertTrue(unkeyedFailed)

        // 4. Verify wrong key is rejected
        val wrongKeyFailed = runCatching {
            val badDb = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
                .openHelperFactory(SupportOpenHelperFactory(wrongKey))
                .build()
            badDb.openHelper.readableDatabase.query("SELECT count(*) FROM journal_entries").use { it.moveToFirst() }
            badDb.close()
        }.isFailure
        assertTrue(wrongKeyFailed)

        // 5. Reopen with correct key and verify data persists
        val reopened = Room.databaseBuilder(context, ChronicleDatabase::class.java, dbName)
            .openHelperFactory(SupportOpenHelperFactory(key))
            .build()
        val fetched = reopened.journalEntryDao().getById(entryId)
        assertNotNull(fetched)
        assertTrue(fetched!!.markdownBody.contains(sentinelHindi))
        reopened.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun androidKeystore_wrapsAndUnwrapsDatabaseKey() {
        val keyFile = File(context.cacheDir, "test_db_key.wrapped").apply { delete() }
        val manager = DatabaseKeyManager(
            wrappingBackend = AndroidKeystoreWrappingBackend("chronicle_test_kek"),
            keyStorage = FileWrappedKeyStorage(keyFile),
            databaseFileExists = { false },
        )

        val first = manager.resolveDatabaseKey() as DatabaseKeyResult.Ready
        val second = manager.resolveDatabaseKey() as DatabaseKeyResult.Ready
        assertArrayEquals(first.dekBytes, second.dekBytes)
        keyFile.delete()
    }
}
