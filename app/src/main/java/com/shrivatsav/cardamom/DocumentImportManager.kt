package com.shrivatsav.cardamom

import android.app.Application
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * Handles card and document import workflows, draft editing state,
 * encrypted page storage, and deferred removal of deleted draft pages.
 */
class DocumentImportManager(
    private val app: Application,
    private val scope: CoroutineScope,
    private val aiOcrEnabled: () -> Boolean,
    private val autoExtractBarcode: () -> Boolean,
) {
    var draft by mutableStateOf<WalletCard?>(null)
    var detected by mutableStateOf<Detected?>(null)
    var draftDoc by mutableStateOf<WalletDocument?>(null)
    var busyText by mutableStateOf<String?>(null)

    private val pendingRemovedDraftDocPaths = mutableSetOf<String>()

    fun startManualCard() {
        detected = null
        draft = WalletCard(category = "Loyalty Card")
    }

    fun importDocumentFromUri(uri: Uri, onDone: () -> Unit) {
        scope.launch {
            busyText = "Importing document..."
            try {
                val processed = withContext(Dispatchers.IO) {
                    DocumentEngine.importDocument(app, uri)
                }
                if (processed != null) {
                    val doc = processed.toWalletDocument()
                    pendingRemovedDraftDocPaths.clear()
                    draftDoc = if (aiOcrEnabled() && processed.bitmaps.isNotEmpty()) {
                        val aiResult = withContext(Dispatchers.Default) {
                            AiVisionEngine.processBitmaps(app, processed.bitmaps)
                        }
                        if (aiResult is AiVisionResult.Success && aiResult.issuer.isNotBlank()) {
                            doc.copy(issuer = aiResult.issuer)
                        } else {
                            doc
                        }
                    } else {
                        doc
                    }
                    onDone()
                } else {
                    Toast.makeText(app, "Could not read this document", Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                Toast.makeText(app, "Couldn't read document: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun importUri(uri: Uri, isDocument: Boolean = false, onDone: () -> Unit) {
        if (isDocument) {
            importDocumentFromUri(uri, onDone)
            return
        }
        val ocrEnabled = aiOcrEnabled()
        val extractBarcode = autoExtractBarcode()
        scope.launch {
            busyText = if (ocrEnabled) "Reading file on your phone" else "Extracting code on your phone"
            try {
                val d = withContext(Dispatchers.Default) {
                    Importer.analyze(
                        app,
                        uri,
                        enableAiOcr = ocrEnabled,
                        enableBarcodeExtraction = extractBarcode,
                    )
                }
                detected = d
                draft = d.card.copy(isDocument = false)
                onDone()
            } catch (e: Exception) {
                Toast.makeText(app, "Couldn't read that file: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun importTwoWay(front: Bitmap, back: Bitmap?, isDocument: Boolean = false, onDone: () -> Unit) {
        val ocrEnabled = aiOcrEnabled()
        val extractBarcode = autoExtractBarcode()
        scope.launch {
            busyText = when {
                isDocument && ocrEnabled -> "Analyzing document with on-app ML"
                !isDocument && ocrEnabled -> "Analyzing card with on-app ML"
                extractBarcode && !isDocument -> "Extracting barcode & saving card"
                else -> "Preparing card"
            }
            try {
                val d = withContext(Dispatchers.Default) {
                    Importer.analyzeTwoWay(
                        app,
                        front,
                        back,
                        enableAiOcr = ocrEnabled,
                        enableBarcodeExtraction = extractBarcode,
                    )
                }
                detected = d
                draft = d.card.copy(isDocument = isDocument)
                if (isDocument) {
                    pendingRemovedDraftDocPaths.clear()
                    draftDoc = WalletDocument(
                        id = d.card.id,
                        title = "",
                        docType = "Document",
                        issuer = d.card.issuer,
                        uriPath = d.card.frontImagePath ?: "",
                        mimeType = "image/jpeg",
                        pageCount = 1,
                        pagePaths = listOfNotNull(d.card.frontImagePath),
                        fields = d.card.fields,
                    )
                }
                onDone()
            } catch (e: Exception) {
                Toast.makeText(app, "Failed to read: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun importDocumentPages(bitmaps: List<Bitmap>, onDone: () -> Unit) {
        scope.launch {
            busyText = "Processing ${bitmaps.size} document page(s)"
            try {
                val id = UUID.randomUUID().toString()
                val docDir = Files.dir(app, "documents")
                val pagePaths = mutableListOf<String>()
                val totalSize = withContext(Dispatchers.IO) {
                    bitmaps.forEachIndexed { i, bmp ->
                        val pageFile = File(docDir, "doc_${id}_page_$i.jpg")
                        VaultCrypto.compressEncryptedBitmap(pageFile, bmp, Bitmap.CompressFormat.JPEG, 90)
                        pagePaths.add(pageFile.absolutePath)
                    }
                    pagePaths.sumOf { File(it).length() }
                }

                val issuer = if (aiOcrEnabled()) {
                    val aiResult = withContext(Dispatchers.Default) {
                        AiVisionEngine.processBitmaps(app, bitmaps)
                    }
                    if (aiResult is AiVisionResult.Success) aiResult.issuer else ""
                } else ""

                pendingRemovedDraftDocPaths.clear()
                draftDoc = WalletDocument(
                    id = id,
                    title = "",
                    docType = "Document",
                    issuer = issuer,
                    uriPath = pagePaths.firstOrNull() ?: "",
                    mimeType = "image/jpeg",
                    pageCount = pagePaths.size.coerceAtLeast(1),
                    pagePaths = pagePaths,
                    fileSize = totalSize,
                    fields = emptyList(),
                )
                onDone()
            } catch (e: Exception) {
                Toast.makeText(app, "Failed to process pages: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun importDocumentUris(uris: List<Uri>, onDone: () -> Unit) {
        scope.launch {
            busyText = "Importing ${uris.size} document photo(s)"
            try {
                val id = UUID.randomUUID().toString()
                val docDir = Files.dir(app, "documents")
                val pagePaths = mutableListOf<String>()
                val bitmaps = mutableListOf<Bitmap>()
                val totalSize = withContext(Dispatchers.IO) {
                    uris.forEachIndexed { index, uri ->
                        val dest = File(docDir, "doc_${id}_page_$index.jpg")
                        try {
                            val buf = ByteArrayOutputStream()
                            val stream = app.contentResolver.openInputStream(uri)
                                ?: throw IOException("Could not open selected photo")
                            stream.use { input -> Files.copyBounded(input, buf) }
                            val plainBytes = buf.toByteArray()
                            if (plainBytes.isEmpty()) throw IOException("Selected photo is empty")
                            VaultCrypto.writeEncryptedBytes(dest, plainBytes)
                            pagePaths.add(dest.absolutePath)
                            VaultCrypto.decodeBitmapFile(dest)?.let { bitmaps.add(it) }
                        } catch (e: Exception) {
                            dest.delete()
                            pagePaths.forEach { runCatching { File(it).delete() } }
                            throw e
                        }
                    }
                    pagePaths.sumOf { File(it).length() }
                }

                val issuer = if (aiOcrEnabled()) {
                    val aiResult = withContext(Dispatchers.Default) {
                        AiVisionEngine.processBitmaps(app, bitmaps)
                    }
                    if (aiResult is AiVisionResult.Success) aiResult.issuer else ""
                } else ""

                pendingRemovedDraftDocPaths.clear()
                draftDoc = WalletDocument(
                    id = id,
                    title = "",
                    docType = "Document",
                    issuer = issuer,
                    uriPath = pagePaths.firstOrNull() ?: "",
                    mimeType = "image/jpeg",
                    pageCount = pagePaths.size.coerceAtLeast(1),
                    pagePaths = pagePaths,
                    fileSize = totalSize,
                    fields = emptyList(),
                )
                onDone()
            } catch (e: Exception) {
                Toast.makeText(app, "Failed to import photos: ${e.message}", Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun addPagesToDraftDoc(newUris: List<Uri>) {
        if (newUris.isEmpty()) return
        val initialDoc = draftDoc ?: return
        val docId = initialDoc.id
        scope.launch {
            busyText = "Adding pages..."
            try {
                val docDir = Files.dir(app, "documents")
                val newPaths = withContext(Dispatchers.IO) {
                    val created = mutableListOf<String>()
                    try {
                        newUris.forEach { uri ->
                            val stream = DocumentEngine.openUriStream(app, uri)
                                ?: throw IOException("Could not open selected page")
                            val temp = File(docDir, "temp_add_${UUID.randomUUID()}")
                            val pages = try {
                                stream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                                DocumentEngine.renderFilePages(temp)
                            } finally {
                                runCatching { temp.delete() }
                            }
                            try {
                                for (bmp in pages) {
                                    val dest = File(docDir, "doc_${docId}_page_${UUID.randomUUID()}.jpg")
                                    VaultCrypto.compressEncryptedBitmap(dest, bmp, Bitmap.CompressFormat.JPEG, 90)
                                    created.add(dest.absolutePath)
                                }
                            } finally {
                                pages.forEach { runCatching { it.recycle() } }
                            }
                        }
                        created
                    } catch (e: Exception) {
                        created.forEach { runCatching { File(it).delete() } }
                        throw e
                    }
                }
                if (newPaths.isNotEmpty()) {
                    val latest = draftDoc
                    if (latest == null || latest.id != docId) {
                        withContext(Dispatchers.IO) {
                            newPaths.forEach { runCatching { File(it).delete() } }
                        }
                        return@launch
                    }
                    val mergedPaths = latest.pagePaths + newPaths
                    val totalSize = withContext(Dispatchers.IO) {
                        mergedPaths.sumOf { File(it).length() }
                    }
                    val latestAfterSize = draftDoc
                    if (latestAfterSize == null || latestAfterSize.id != docId) {
                        withContext(Dispatchers.IO) {
                            newPaths.forEach { runCatching { File(it).delete() } }
                        }
                        return@launch
                    }
                    val finalPaths = latestAfterSize.pagePaths + newPaths
                    draftDoc = latestAfterSize.copy(
                        uriPath = latestAfterSize.uriPath.ifBlank { finalPaths.firstOrNull() ?: "" },
                        pagePaths = finalPaths,
                        pageCount = finalPaths.size.coerceAtLeast(1),
                        fileSize = totalSize,
                    )
                }
            } catch (e: Exception) {
                Toast.makeText(
                    app,
                    "Failed to add pages: ${e.message ?: "Unknown error"}",
                    Toast.LENGTH_SHORT,
                ).show()
            } finally {
                busyText = null
            }
        }
    }

    fun removePageFromDraftDoc(index: Int) {
        val cur = draftDoc ?: return
        if (index !in cur.pagePaths.indices) return
        val pathToRemove = cur.pagePaths[index]
        pendingRemovedDraftDocPaths.add(pathToRemove)
        val updatedPaths = cur.pagePaths.toMutableList().apply { removeAt(index) }
        val primaryPath = updatedPaths.firstOrNull() ?: ""
        draftDoc = cur.copy(
            uriPath = primaryPath,
            pagePaths = updatedPaths,
            pageCount = updatedPaths.size.coerceAtLeast(1),
        )
        scope.launch {
            val totalSize = withContext(Dispatchers.IO) {
                updatedPaths.sumOf { File(it).length() }
            }
            val latest = draftDoc
            if (latest != null && latest.id == cur.id && latest.pagePaths == updatedPaths) {
                draftDoc = latest.copy(fileSize = totalSize)
            }
        }
    }

    fun consumeRemovedPagesOnSave(savedDoc: WalletDocument) {
        val toDelete = pendingRemovedDraftDocPaths.filter { it !in savedDoc.pagePaths && it != savedDoc.uriPath }
        pendingRemovedDraftDocPaths.clear()
        if (toDelete.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                toDelete.forEach { runCatching { File(it).delete() } }
            }
        }
    }

    fun reset() {
        draft = null
        detected = null
        draftDoc = null
        pendingRemovedDraftDocPaths.clear()
        busyText = null
    }
}
