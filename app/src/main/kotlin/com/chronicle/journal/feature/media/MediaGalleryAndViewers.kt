package com.chronicle.journal.feature.media

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.chronicle.journal.core.common.ChronicleId
import com.chronicle.journal.core.designsystem.ChronicleSpacing
import com.chronicle.journal.core.media.ChronicleAttachmentContentProvider
import com.chronicle.journal.core.media.ManagedMediaStore
import com.chronicle.journal.domain.model.EntryAttachment
import com.chronicle.journal.domain.repository.AttachmentRepository
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun PhotoGallerySection(
    photos: List<EntryAttachment>,
    attachmentRepository: AttachmentRepository,
    editable: Boolean,
    onOpenPhoto: (Int) -> Unit,
    onUpdateCaption: ((ChronicleId, String?) -> Unit)? = null,
    onMovePhoto: ((Int, Int) -> Unit)? = null,
    onRemovePhoto: ((ChronicleId) -> Unit)? = null,
) {
    if (photos.isEmpty()) return

    var editingCaptionFor by remember { mutableStateOf<EntryAttachment?>(null) }
    var captionInput by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
        Text("Photographs (${photos.size})", style = MaterialTheme.typography.titleMedium)

        photos.chunked(2).forEachIndexed { rowIdx, pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs),
            ) {
                pair.forEachIndexed { colIdx, photo ->
                    val index = rowIdx * 2 + colIdx
                    var thumbBmp by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
                    var loadFailed by remember(photo.id) { mutableStateOf(false) }

                    LaunchedEffect(photo.id) {
                        val bytes = attachmentRepository.readThumbnailBytes(photo)
                        if (bytes != null) {
                            thumbBmp = withContext(Dispatchers.Default) {
                                BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            }
                        } else {
                            loadFailed = true
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        modifier = Modifier.weight(1f),
                    ) {
                        Column(Modifier.padding(ChronicleSpacing.xs)) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1.2f)
                                    .clip(MaterialTheme.shapes.small)
                                    .clickable { onOpenPhoto(index) },
                                contentAlignment = Alignment.Center,
                            ) {
                                val bmp = thumbBmp
                                when {
                                    bmp != null -> Image(
                                        bitmap = bmp.asImageBitmap(),
                                        contentDescription = photo.caption ?: "Journal photograph",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                    loadFailed -> Icon(
                                        Icons.Outlined.BrokenImage,
                                        contentDescription = "Missing or corrupted photograph",
                                        tint = MaterialTheme.colorScheme.error,
                                    )
                                    else -> CircularProgressIndicator(modifier = Modifier.size(24.dp))
                                }
                            }

                            if (!photo.caption.isNullOrBlank()) {
                                Text(
                                    text = photo.caption,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.padding(top = ChronicleSpacing.xxs),
                                )
                            }

                            if (editable) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.End,
                                ) {
                                    if (onMovePhoto != null && index > 0) {
                                        IconButton(onClick = { onMovePhoto(index, index - 1) }) {
                                            Icon(Icons.Outlined.ArrowUpward, contentDescription = "Move photo earlier")
                                        }
                                    }
                                    if (onMovePhoto != null && index < photos.lastIndex) {
                                        IconButton(onClick = { onMovePhoto(index, index + 1) }) {
                                            Icon(Icons.Outlined.ArrowDownward, contentDescription = "Move photo later")
                                        }
                                    }
                                    IconButton(onClick = {
                                        captionInput = photo.caption.orEmpty()
                                        editingCaptionFor = photo
                                    }) {
                                        Icon(Icons.Outlined.Edit, contentDescription = "Edit photo caption")
                                    }
                                    if (onRemovePhoto != null) {
                                        IconButton(onClick = { onRemovePhoto(photo.id) }) {
                                            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove photograph")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                if (pair.size == 1) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }

    editingCaptionFor?.let { target ->
        AlertDialog(
            onDismissRequest = { editingCaptionFor = null },
            title = { Text("Photo Caption") },
            text = {
                OutlinedTextField(
                    value = captionInput,
                    onValueChange = { captionInput = it },
                    label = { Text("Optional caption") },
                    maxLines = 3,
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateCaption?.invoke(target.id, captionInput.trim().takeIf { it.isNotEmpty() })
                    editingCaptionFor = null
                }) { Text("Save") }
            },
            dismissButton = {
                Row {
                    if (!target.caption.isNullOrBlank()) {
                        TextButton(onClick = {
                            onUpdateCaption?.invoke(target.id, null)
                            editingCaptionFor = null
                        }) { Text("Remove") }
                    }
                    TextButton(onClick = { editingCaptionFor = null }) { Text("Cancel") }
                }
            },
        )
    }
}

@Composable
fun FullScreenPhotoViewerDialog(
    photos: List<EntryAttachment>,
    initialIndex: Int,
    attachmentRepository: AttachmentRepository,
    onDismiss: () -> Unit,
) {
    if (photos.isEmpty()) return
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, photos.lastIndex),
        pageCount = { photos.size },
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black),
        ) {
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize(),
            ) { page ->
                val photo = photos[page]
                var fullBmp by remember(photo.id) { mutableStateOf<Bitmap?>(null) }
                var error by remember(photo.id) { mutableStateOf(false) }
                var scale by remember(photo.id) { mutableFloatStateOf(1f) }
                var offsetX by remember(photo.id) { mutableFloatStateOf(0f) }
                var offsetY by remember(photo.id) { mutableFloatStateOf(0f) }

                LaunchedEffect(photo.id) {
                    val raw = attachmentRepository.readOriginalImageBytes(photo)
                        ?: attachmentRepository.readThumbnailBytes(photo)
                    if (raw != null) {
                        fullBmp = withContext(Dispatchers.Default) {
                            decodeBoundedBitmap(raw, maxDim = 2048)
                        }
                        if (fullBmp == null) error = true
                    } else {
                        error = true
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(photo.id) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                val nextScale = (scale * zoom).coerceIn(1f, 4f)
                                scale = nextScale
                                if (nextScale > 1f) {
                                    offsetX += pan.x
                                    offsetY += pan.y
                                } else {
                                    offsetX = 0f
                                    offsetY = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = fullBmp
                    when {
                        bmp != null -> Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = photo.caption ?: "Full-screen photograph",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer(
                                    scaleX = scale,
                                    scaleY = scale,
                                    translationX = offsetX,
                                    translationY = offsetY,
                                ),
                        )
                        error -> Text("Unable to decrypt photograph.", color = Color.White)
                        else -> CircularProgressIndicator(color = Color.White)
                    }

                    if (!photo.caption.isNullOrBlank()) {
                        Text(
                            text = photo.caption,
                            color = Color.White,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .background(Color.Black.copy(alpha = 0.55f))
                                .padding(ChronicleSpacing.md),
                        )
                    }
                }
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(ChronicleSpacing.md),
            ) {
                Icon(Icons.Outlined.Close, contentDescription = "Close viewer", tint = Color.White)
            }
        }
    }
}

@Composable
fun DocumentAttachmentsSection(
    documents: List<EntryAttachment>,
    mediaStore: ManagedMediaStore,
    editable: Boolean,
    onUpdateLabel: ((ChronicleId, String?) -> Unit)? = null,
    onRemoveDocument: ((ChronicleId) -> Unit)? = null,
) {
    if (documents.isEmpty()) return
    val context = LocalContext.current

    var renaming by remember { mutableStateOf<EntryAttachment?>(null) }
    var renameInput by remember { mutableStateOf("") }
    var pdfToPreview by remember { mutableStateOf<EntryAttachment?>(null) }
    var externalNoticeFor by remember { mutableStateOf<EntryAttachment?>(null) }
    var openError by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(ChronicleSpacing.xs)) {
        Text("Documents (${documents.size})", style = MaterialTheme.typography.titleMedium)
        openError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }

        documents.forEach { doc ->
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(ChronicleSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(ChronicleSpacing.sm),
                ) {
                    Icon(
                        imageVector = if (doc.mimeType == "application/pdf") Icons.Outlined.PictureAsPdf else Icons.Outlined.Description,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Column(Modifier.weight(1f)) {
                        Text(doc.effectiveTitle, style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${doc.mimeType} · ${formatByteSize(doc.byteSize)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (doc.mimeType == "application/pdf") {
                        TextButton(onClick = { pdfToPreview = doc }) { Text("View") }
                    }
                    IconButton(onClick = { externalNoticeFor = doc }) {
                        Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = "Open in external app")
                    }
                    if (editable) {
                        IconButton(onClick = {
                            renameInput = doc.effectiveTitle
                            renaming = doc
                        }) {
                            Icon(Icons.Outlined.Edit, contentDescription = "Rename document")
                        }
                        if (onRemoveDocument != null) {
                            IconButton(onClick = { onRemoveDocument(doc.id) }) {
                                Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove document")
                            }
                        }
                    }
                }
            }
        }
    }

    renaming?.let { target ->
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename Document Label") },
            text = {
                OutlinedTextField(
                    value = renameInput,
                    onValueChange = { renameInput = it },
                    label = { Text("Display label") },
                    singleLine = true,
                )
            },
            confirmButton = {
                Button(onClick = {
                    onUpdateLabel?.invoke(target.id, renameInput.trim().takeIf { it.isNotEmpty() })
                    renaming = null
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } },
        )
    }

    externalNoticeFor?.let { doc ->
        AlertDialog(
            onDismissRequest = { externalNoticeFor = null },
            title = { Text("Open in External App?") },
            text = {
                Text(
                    "Chronicle will grant temporary read-only access to '${doc.effectiveTitle}'. " +
                        "The receiving application may retain its own unencrypted copy.",
                )
            },
            confirmButton = {
                Button(onClick = {
                    externalNoticeFor = null
                    val uri = ChronicleAttachmentContentProvider.buildUri(context.packageName, doc.id.value)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, doc.mimeType)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    try {
                        context.startActivity(Intent.createChooser(intent, "Open document"))
                        openError = null
                    } catch (_: Throwable) {
                        openError = "No compatible external application is installed for ${doc.mimeType}."
                    }
                }) { Text("Open") }
            },
            dismissButton = { TextButton(onClick = { externalNoticeFor = null }) { Text("Cancel") } },
        )
    }

    pdfToPreview?.let { pdf ->
        LocalPdfViewerDialog(
            attachment = pdf,
            mediaStore = mediaStore,
            onDismiss = { pdfToPreview = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LocalPdfViewerDialog(
    attachment: EntryAttachment,
    mediaStore: ManagedMediaStore,
    onDismiss: () -> Unit,
) {
    var tempFile by remember(attachment.id) { mutableStateOf<File?>(null) }
    var pageBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var pageIndex by remember { mutableIntStateOf(0) }
    var pageCount by remember { mutableIntStateOf(0) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    DisposableEffect(attachment.id) {
        onDispose {
            tempFile?.delete()
        }
    }

    LaunchedEffect(attachment.id, pageIndex) {
        withContext(Dispatchers.IO) {
            val file = tempFile ?: mediaStore.createControlledTempFile("pdf_view", ".pdf").also { target ->
                if (!mediaStore.exportDecryptedToFile(attachment.id.value, attachment.encryptedFileName, target)) {
                    errorMsg = "Unable to decrypt PDF document."
                    return@withContext
                }
                tempFile = target
            }
            try {
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        pageCount = renderer.pageCount
                        if (renderer.pageCount > 0) {
                            val clamped = pageIndex.coerceIn(0, renderer.pageCount - 1)
                            renderer.openPage(clamped).use { page ->
                                val w = (page.width * 2).coerceAtMost(1600)
                                val h = (page.height * 2).coerceAtMost(2400)
                                val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
                                bmp.eraseColor(android.graphics.Color.WHITE)
                                page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                pageBitmap = bmp
                            }
                        }
                    }
                }
            } catch (_: Throwable) {
                errorMsg = "Unable to render PDF pages."
            }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = onDismiss) {
                            Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "Close PDF")
                        }
                    },
                    title = { Text(attachment.effectiveTitle) },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(ChronicleSpacing.md),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    val bmp = pageBitmap
                    when {
                        errorMsg != null -> Text(errorMsg!!, color = MaterialTheme.colorScheme.error)
                        bmp != null -> Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "PDF page ${pageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                        else -> CircularProgressIndicator()
                    }
                }
                if (pageCount > 1) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedButton(
                            onClick = { if (pageIndex > 0) pageIndex-- },
                            enabled = pageIndex > 0,
                        ) { Text("Previous") }
                        Text("Page ${pageIndex + 1} of $pageCount")
                        OutlinedButton(
                            onClick = { if (pageIndex < pageCount - 1) pageIndex++ },
                            enabled = pageIndex < pageCount - 1,
                        ) { Text("Next") }
                    }
                }
            }
        }
    }
}

private fun decodeBoundedBitmap(bytes: ByteArray, maxDim: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    var sample = 1
    while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
        sample *= 2
    }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
}

fun formatByteSize(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> "%.1f MiB".format(bytes / (1024.0 * 1024.0))
    bytes >= 1024L -> "%.1f KiB".format(bytes / 1024.0)
    else -> "$bytes B"
}
