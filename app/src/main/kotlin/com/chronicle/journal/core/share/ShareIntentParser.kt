package com.chronicle.journal.core.share

import android.content.Intent
import android.net.Uri
import android.os.Build

data class IncomingSharePayload(
    val sharedText: String?,
    val sharedSubject: String?,
    val mediaUris: List<SharedMediaItem>,
    val rejectedReason: String? = null,
) {
    val isEmpty: Boolean
        get() = sharedText.isNullOrBlank() && mediaUris.isEmpty()
}

data class SharedMediaItem(
    val uri: Uri,
    val declaredMimeType: String?,
)

/**
 * Validates untrusted incoming Android Share Sheet intents (ACTION_SEND / ACTION_SEND_MULTIPLE).
 * Never auto-fetches URLs, never executes document contents, and restricts URIs to content://.
 */
object ShareIntentParser {
    const val MAX_SHARED_ITEMS = 25

    fun parse(intent: Intent?): IncomingSharePayload? {
        if (intent == null) return null
        val action = intent.action ?: return null
        if (action != Intent.ACTION_SEND && action != Intent.ACTION_SEND_MULTIPLE) return null

        val declaredMime = intent.type?.lowercase()?.trim()
        val subject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.takeIf { it.isNotBlank() }
        val text = intent.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }

        val rawUris = mutableListOf<Uri>()
        if (action == Intent.ACTION_SEND) {
            getParcelableUriExtra(intent, Intent.EXTRA_STREAM)?.let { rawUris.add(it) }
        } else {
            getParcelableUriListExtra(intent, Intent.EXTRA_STREAM)?.let { rawUris.addAll(it) }
        }
        if (rawUris.isEmpty()) {
            val clip = intent.clipData
            if (clip != null) {
                for (i in 0 until clip.itemCount) {
                    clip.getItemAt(i).uri?.let { rawUris.add(it) }
                }
            }
        }

        if (rawUris.size > MAX_SHARED_ITEMS) {
            return IncomingSharePayload(
                sharedText = text,
                sharedSubject = subject,
                mediaUris = emptyList(),
                rejectedReason = "Too many shared items (${rawUris.size}). Maximum $MAX_SHARED_ITEMS items per share.",
            )
        }

        val validUris = rawUris
            .distinct()
            .filter { uri -> isAllowedUriScheme(uri) }
            .map { uri -> SharedMediaItem(uri = uri, declaredMimeType = declaredMime) }

        val rejectedCount = rawUris.distinct().size - validUris.size
        val rejectedNote = if (rejectedCount > 0 && validUris.isEmpty() && text == null) {
            "Shared file URI scheme is not supported. Only content:// URIs are accepted."
        } else null

        val payload = IncomingSharePayload(
            sharedText = text,
            sharedSubject = subject,
            mediaUris = validUris,
            rejectedReason = rejectedNote,
        )
        return if (payload.isEmpty && payload.rejectedReason == null) null else payload
    }

    fun isAllowedUriScheme(uri: Uri): Boolean =
        uri.scheme?.lowercase() == "content"

    @Suppress("DEPRECATION")
    private fun getParcelableUriExtra(intent: Intent, name: String): Uri? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(name, Uri::class.java)
        } else {
            intent.getParcelableExtra(name)
        }

    @Suppress("DEPRECATION")
    private fun getParcelableUriListExtra(intent: Intent, name: String): List<Uri>? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableArrayListExtra(name, Uri::class.java)
        } else {
            intent.getParcelableArrayListExtra(name)
        }
}
