package com.chronicle.journal.core.media

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import com.chronicle.journal.core.common.ChronicleApplication
import kotlinx.coroutines.runBlocking

/**
 * Controlled ContentProvider for opening encrypted attachments in external viewers
 * via temporary read-only pipe grants without exposing private media directories.
 */
class ChronicleAttachmentContentProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? {
        val attachmentId = uri.lastPathSegment ?: return null
        val app = context?.applicationContext as? ChronicleApplication ?: return null
        val entity = runBlocking { app.container.database?.attachmentDao()?.getById(attachmentId) } ?: return null
        return entity.mimeType
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor? {
        val attachmentId = uri.lastPathSegment ?: return null
        val app = context?.applicationContext as? ChronicleApplication ?: return null
        val entity = runBlocking { app.container.database?.attachmentDao()?.getById(attachmentId) } ?: return null
        val cols = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(cols)
        val row = cols.map<String, Any?> { col ->
            when (col) {
                OpenableColumns.DISPLAY_NAME -> entity.originalFileName ?: "${entity.id}.${extFromMime(entity.mimeType)}"
                OpenableColumns.SIZE -> entity.byteSize
                else -> null
            }
        }.toTypedArray()
        cursor.addRow(row)
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        if (mode != "r") throw SecurityException("Read-only access permitted.")
        val attachmentId = uri.lastPathSegment ?: return null
        val app = context?.applicationContext as? ChronicleApplication ?: return null
        val container = app.container
        val entity = runBlocking { container.database?.attachmentDao()?.getById(attachmentId) } ?: return null

        return openPipeHelper(
            uri,
            entity.mimeType,
            null,
            entity,
        ) { output, _, _, _, att ->
            try {
                ParcelFileDescriptor.AutoCloseOutputStream(output).use { stream ->
                    container.mediaStore.readDecryptedOriginalToStream(
                        attachmentId = att!!.id,
                        encryptedFileName = att.encryptedFileName,
                        out = stream,
                    )
                }
            } catch (_: Throwable) {
                // Pipe closed by caller or decryption error; no plaintext file persisted.
            }
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        fun buildUri(packageName: String, attachmentId: String): Uri =
            Uri.parse("content://$packageName.attachments/attachment/$attachmentId")

        private fun extFromMime(mime: String): String = when (mime) {
            "application/pdf" -> "pdf"
            "text/plain" -> "txt"
            "text/markdown" -> "md"
            "text/csv" -> "csv"
            "image/png" -> "png"
            "image/webp" -> "webp"
            "image/jpeg" -> "jpg"
            "audio/mp4" -> "m4a"
            else -> "bin"
        }
    }
}
