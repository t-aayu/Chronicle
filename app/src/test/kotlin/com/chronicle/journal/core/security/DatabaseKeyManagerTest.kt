package com.chronicle.journal.core.security

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DatabaseKeyManagerTest {
    @Test
    fun resolveDatabaseKey_freshInstall_generatesAndWrapsKey() {
        val storage = InMemoryWrappedKeyStorage()
        val backend = FakeKeyWrappingBackend()
        val manager = DatabaseKeyManager(
            wrappingBackend = backend,
            keyStorage = storage,
            databaseFileExists = { false },
        )

        val result = manager.resolveDatabaseKey()
        assertTrue(result is DatabaseKeyResult.Ready)
        assertTrue(storage.exists())
        assertTrue((result as DatabaseKeyResult.Ready).dekBytes.size == DatabaseKeyManager.DEK_SIZE_BYTES)
    }

    @Test
    fun resolveDatabaseKey_existingDbAndKey_unwrapsSameKey() {
        val storage = InMemoryWrappedKeyStorage()
        val backend = FakeKeyWrappingBackend()
        var dbExists = false
        val manager = DatabaseKeyManager(backend, storage, { dbExists })

        val first = manager.resolveDatabaseKey() as DatabaseKeyResult.Ready
        dbExists = true
        val second = manager.resolveDatabaseKey() as DatabaseKeyResult.Ready

        assertArrayEquals(first.dekBytes, second.dekBytes)
    }

    @Test
    fun resolveDatabaseKey_existingDbWithoutKey_failsClosedWithoutGeneratingKey() {
        val storage = InMemoryWrappedKeyStorage()
        val backend = FakeKeyWrappingBackend()
        val manager = DatabaseKeyManager(
            wrappingBackend = backend,
            keyStorage = storage,
            databaseFileExists = { true },
        )

        val result = manager.resolveDatabaseKey()
        assertTrue(result is DatabaseKeyResult.Failed)
        assertFalse(storage.exists())
    }

    @Test
    fun resolveDatabaseKey_corruptedOrInvalidatedKey_failsClosedWithoutOverwriting() {
        val storage = InMemoryWrappedKeyStorage().apply { write(byteArrayOf(1, 2, 3)) }
        val backend = FakeKeyWrappingBackend(shouldFailUnwrap = true)
        val manager = DatabaseKeyManager(
            wrappingBackend = backend,
            keyStorage = storage,
            databaseFileExists = { true },
        )

        val result = manager.resolveDatabaseKey()
        assertTrue(result is DatabaseKeyResult.Failed)
        assertArrayEquals(byteArrayOf(1, 2, 3), storage.read())
    }
}

private class InMemoryWrappedKeyStorage : WrappedKeyStorage {
    private var blob: ByteArray? = null
    override fun exists(): Boolean = blob != null
    override fun read(): ByteArray? = blob?.copyOf()
    override fun write(wrappedBlob: ByteArray) {
        blob = wrappedBlob.copyOf()
    }
}

private class FakeKeyWrappingBackend(
    private val shouldFailUnwrap: Boolean = false,
) : KeyWrappingBackend {
    override fun wrapKey(rawDek: ByteArray): ByteArray = rawDek.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    override fun unwrapKey(wrappedBlob: ByteArray): ByteArray {
        if (shouldFailUnwrap) throw IllegalStateException("Simulated keystore invalidation")
        return wrappedBlob.map { (it.toInt() xor 0x5A).toByte() }.toByteArray()
    }
}
