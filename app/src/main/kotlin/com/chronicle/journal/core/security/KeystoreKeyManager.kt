package com.chronicle.journal.core.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import com.chronicle.journal.core.common.ChronicleError
import java.io.File
import java.nio.ByteBuffer
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Abstraction for wrapping/unwrapping the 256-bit database encryption key (DEK_DB).
 * Allows deterministic JVM unit testing of fail-closed initialization states.
 */
interface KeyWrappingBackend {
    fun wrapKey(rawDek: ByteArray): ByteArray
    fun unwrapKey(wrappedBlob: ByteArray): ByteArray
}

interface WrappedKeyStorage {
    fun exists(): Boolean
    fun read(): ByteArray?
    fun write(wrappedBlob: ByteArray)
}

class FileWrappedKeyStorage(
    private val keyFile: File,
) : WrappedKeyStorage {
    override fun exists(): Boolean = keyFile.exists()

    override fun read(): ByteArray? =
        if (keyFile.exists()) keyFile.readBytes() else null

    override fun write(wrappedBlob: ByteArray) {
        keyFile.parentFile?.mkdirs()
        val tmpFile = File(keyFile.parentFile, "${keyFile.name}.tmp")
        tmpFile.writeBytes(wrappedBlob)
        if (!tmpFile.renameTo(keyFile)) {
            keyFile.writeBytes(wrappedBlob)
            tmpFile.delete()
        }
    }
}

class AndroidKeystoreWrappingBackend(
    private val keyAlias: String = MASTER_KEY_ALIAS,
) : KeyWrappingBackend {
    private val keyStore: KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    override fun wrapKey(rawDek: ByteArray): ByteArray {
        val masterKey = getOrCreateMasterKey()
        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(rawDek)
        return ByteBuffer.allocate(4 + iv.size + ciphertext.size)
            .putInt(iv.size)
            .put(iv)
            .put(ciphertext)
            .array()
    }

    override fun unwrapKey(wrappedBlob: ByteArray): ByteArray {
        val masterKey = keyStore.getKey(keyAlias, null) as? SecretKey
            ?: throw IllegalStateException("Android Keystore master key is missing.")
        val buffer = ByteBuffer.wrap(wrappedBlob)
        val ivLength = buffer.int
        require(ivLength in 12..16) { "Invalid IV length in wrapped key blob." }
        val iv = ByteArray(ivLength).also { buffer.get(it) }
        val ciphertext = ByteArray(buffer.remaining()).also { buffer.get(it) }

        val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateMasterKey(): SecretKey {
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec = KeyGenParameterSpec.Builder(
            keyAlias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "chronicle_db_kek_v1"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

sealed interface DatabaseKeyResult {
    class Ready(val dekBytes: ByteArray) : DatabaseKeyResult
    data class Failed(val error: ChronicleError) : DatabaseKeyResult
}

/**
 * Manages DEK_DB lifecycle with strict fail-closed semantics:
 * 1. Fresh install (no DB file and no wrapped key) -> generates and wraps new 256-bit DEK.
 * 2. Existing wrapped key -> unwraps DEK; never regenerates if unwrap fails.
 * 3. Existing DB file without wrapped key -> fails closed and preserves existing DB.
 */
class DatabaseKeyManager(
    private val wrappingBackend: KeyWrappingBackend,
    private val keyStorage: WrappedKeyStorage,
    private val databaseFileExists: () -> Boolean,
    private val secureRandom: SecureRandom = SecureRandom(),
) {
    fun resolveDatabaseKey(): DatabaseKeyResult {
        val dbExists = databaseFileExists()
        val keyExists = keyStorage.exists()

        return when {
            !dbExists && !keyExists -> generateAndPersistFreshKey()
            dbExists && !keyExists -> DatabaseKeyResult.Failed(
                ChronicleError.CryptographicFailure(
                    "Existing encrypted database found, but its key material is missing. Existing data has been preserved.",
                ),
            )
            else -> unwrapExistingKey()
        }
    }

    private fun generateAndPersistFreshKey(): DatabaseKeyResult {
        return runCatching {
            val rawDek = ByteArray(DEK_SIZE_BYTES).also { secureRandom.nextBytes(it) }
            val wrapped = wrappingBackend.wrapKey(rawDek)
            keyStorage.write(wrapped)
            DatabaseKeyResult.Ready(rawDek)
        }.getOrElse {
            DatabaseKeyResult.Failed(
                ChronicleError.CryptographicFailure(
                    "Unable to initialize secure device key storage.",
                ),
            )
        }
    }

    private fun unwrapExistingKey(): DatabaseKeyResult {
        return try {
            val wrapped = keyStorage.read()
                ?: return DatabaseKeyResult.Failed(
                    ChronicleError.CryptographicFailure("Wrapped database key file is unreadable."),
                )
            val dek = wrappingBackend.unwrapKey(wrapped)
            DatabaseKeyResult.Ready(dek)
        } catch (_: KeyPermanentlyInvalidatedException) {
            DatabaseKeyResult.Failed(
                ChronicleError.CryptographicFailure(
                    "Device security key was invalidated. Existing encrypted database has been preserved.",
                ),
            )
        } catch (_: Exception) {
            DatabaseKeyResult.Failed(
                ChronicleError.CryptographicFailure(
                    "Unable to unlock encrypted database key. Existing data has been preserved.",
                ),
            )
        }
    }

    companion object {
        const val DEK_SIZE_BYTES = 32
    }
}
