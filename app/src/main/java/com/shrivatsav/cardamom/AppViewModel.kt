package com.shrivatsav.cardamom

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val repo = CardRepository(app)
    private val prefs = Prefs(app)

    private val settingsManager = AppSettingsManager(app, prefs, viewModelScope)
    private val lockManager = AppLockManager(PrefsLockSettingsStore(prefs), isOnboarded = { settingsManager.onboarded })

    val cards = repo.cards
    private val docRepo = DocumentRepository(app)
    val documents = docRepo.documents
    var draftDoc by mutableStateOf<WalletDocument?>(null)
    private val pendingRemovedDraftDocPaths = mutableSetOf<String>()

    var onboarded: Boolean
        get() = settingsManager.onboarded
        set(value) { settingsManager.onboarded = value }
    var homeTab: Int
        get() = settingsManager.homeTab
        set(value) { settingsManager.homeTab = value }
    var pinnedCardId: String?
        get() = settingsManager.pinnedCardId
        set(value) { settingsManager.pinnedCardId = value }
    var pinnedDocId: String?
        get() = settingsManager.pinnedDocId
        set(value) { settingsManager.pinnedDocId = value }
    var keepPinnedExpanded: Boolean
        get() = settingsManager.keepPinnedExpanded
        set(value) { settingsManager.keepPinnedExpanded = value }

    init {
        settingsManager.initModelStatus()
    }

    val aiModelStatus = settingsManager.aiModelStatus
    val isAiModelReady: Boolean get() = settingsManager.isAiModelReady
    var aiModelSkipped: Boolean
        get() = settingsManager.aiModelSkipped
        set(value) { settingsManager.aiModelSkipped = value }
    var pendingUserName: String
        get() = settingsManager.pendingUserName
        set(value) { settingsManager.pendingUserName = value }
    var pendingLock: Boolean
        get() = lockManager.pendingLock
        set(value) { lockManager.pendingLock = value }
    var pendingAvatarPath: String?
        get() = settingsManager.pendingAvatarPath
        set(value) { settingsManager.pendingAvatarPath = value }
    var currentScriptPack: ModelScriptPack
        get() = settingsManager.currentScriptPack
        set(value) { settingsManager.currentScriptPack = value }

    fun setScriptPack(pack: ModelScriptPack) = settingsManager.setScriptPack(pack)
    var currentOcrEngine: AppOcrEngine
        get() = settingsManager.currentOcrEngine
        set(value) { settingsManager.currentOcrEngine = value }
    var aiOcrEnabled: Boolean
        get() = settingsManager.aiOcrEnabled
        set(value) { settingsManager.aiOcrEnabled = value }
    var autoExtractBarcode: Boolean
        get() = settingsManager.autoExtractBarcode
        set(value) { settingsManager.autoExtractBarcode = value }

    fun setOcrEngine(engine: AppOcrEngine) = settingsManager.setOcrEngine(engine)

    fun updateAiOcrEnabled(enabled: Boolean) = settingsManager.updateAiOcrEnabled(enabled)

    fun updateAutoExtractBarcode(enabled: Boolean) = settingsManager.updateAutoExtractBarcode(enabled)

    fun setPendingSecurity(lock: Boolean) = lockManager.setPendingSecurity(lock)

    fun startManualCard() {
        detected = null
        draft = WalletCard(category = "Loyalty Card")
    }

    fun setPendingProfile(name: String, lock: Boolean, avatar: String?) {
        settingsManager.setPendingProfile(name, avatar)
        lockManager.setPendingSecurity(lock)
    }

    fun skipAiModel() = settingsManager.skipAiModel()

    fun downloadAiModel(simulatedDelay: Boolean = true) = settingsManager.downloadAiModel(simulatedDelay)

    fun cancelAiModelDownload() = settingsManager.cancelAiModelDownload()

    fun deleteAiModel() = settingsManager.deleteAiModel()

    var userName: String
        get() = settingsManager.userName
        set(value) { settingsManager.userName = value }
    var userAvatarPath: String?
        get() = settingsManager.userAvatarPath
        set(value) { settingsManager.userAvatarPath = value }
    var lockEnabled: Boolean
        get() = lockManager.lockEnabled
        set(value) { lockManager.lockEnabled = value }
    var illustrations: Boolean
        get() = settingsManager.illustrations
        set(value) { settingsManager.illustrations = value }
    var fetchLogos: Boolean
        get() = settingsManager.fetchLogos
        set(value) { settingsManager.fetchLogos = value }
    var lastBackup: Long
        get() = settingsManager.lastBackup
        set(value) { settingsManager.lastBackup = value }
    var locked: Boolean
        get() = lockManager.locked
        set(value) { lockManager.locked = value }
    var theme: AppTheme
        get() = settingsManager.theme
        set(value) { settingsManager.theme = value }
    var lockTimeout: LockTimeout
        get() = lockManager.lockTimeout
        set(value) { lockManager.lockTimeout = value }
    var screenSecurity: Boolean
        get() = lockManager.screenSecurity
        set(value) { lockManager.screenSecurity = value }
    var quickActions: Set<String>
        get() = settingsManager.quickActions
        set(value) { settingsManager.quickActions = value }

    var draft by mutableStateOf<WalletCard?>(null)
    var detected by mutableStateOf<Detected?>(null)
    var busyText by mutableStateOf<String?>(null)
    var showPeriodicSupportModal: Boolean
        get() = settingsManager.showPeriodicSupportModal
        set(value) { settingsManager.showPeriodicSupportModal = value }
    var showDonationModal: Boolean
        get() = settingsManager.showDonationModal
        set(value) { settingsManager.showDonationModal = value }

    fun external() = lockManager.external()

    fun lockNow() = lockManager.lockNow()

    fun onBackground() = lockManager.onBackground()

    fun onForeground() {
        lockManager.onForeground()
        checkPeriodicSupportPrompt()
    }

    override fun onCleared() {
        super.onCleared()
    }
    fun checkPeriodicSupportPrompt() = settingsManager.checkPeriodicSupportPrompt(locked)

    fun dismissPeriodicSupportModal() = settingsManager.dismissPeriodicSupportModal()

    fun openDonationFromSupportModal() = settingsManager.openDonationFromSupportModal()


    fun card(id: String): WalletCard? = cards.value.firstOrNull { it.id == id }
    fun save(c: WalletCard) = repo.upsert(c)
    fun delete(id: String) {
        if (pinnedCardId == id) {
            settingsManager.updatePinnedCardId(null)
        }
        pendingDeletedCard = repo.delete(id)
    }

    // Undo-delete: files were moved to trash/, not destroyed.
    var pendingDeletedCard: WalletCard? = null
        private set
    var pendingDeletedDoc: WalletDocument? = null
        private set

    fun undoDeleteCard() {
        pendingDeletedCard?.let { repo.restore(it) }
        pendingDeletedCard = null
    }

    fun undoDeleteDoc() {
        pendingDeletedDoc?.let { docRepo.restore(it) }
        pendingDeletedDoc = null
    }

    fun togglePinCard(id: String) {
        val newPinned = if (pinnedCardId == id) null else id
        settingsManager.updatePinnedCardId(newPinned)
        val updated = cards.value.map { it.copy(isPinned = (it.id == newPinned)) }
        repo.saveAll(updated)
    }
    fun doc(id: String): WalletDocument? = documents.value.firstOrNull { it.id == id }
    fun saveDoc(d: WalletDocument) {
        docRepo.upsert(d)
        val toDelete = pendingRemovedDraftDocPaths.filter { it !in d.pagePaths && it != d.uriPath }
        pendingRemovedDraftDocPaths.clear()
        if (toDelete.isNotEmpty()) {
            viewModelScope.launch(Dispatchers.IO) {
                toDelete.forEach { runCatching { java.io.File(it).delete() } }
            }
        }
    }
    fun deleteDoc(id: String) {
        if (pinnedDocId == id) {
            settingsManager.updatePinnedDocId(null)
        }
        pendingDeletedDoc = docRepo.delete(id)
    }

    /**
     * Wipe all vault data: clears card/document records AND deletes every
     * stored file (photos, doc pages, originals, logos, avatars, models),
     * then resets local prefs. This is the in-app data-deletion path —
     * uninstall alone should not be the only way to erase your data.
     */
    fun wipeAllData() {
        val app = getApplication<Application>()
        settingsManager.cancelAiModelDownload()
        repo.clearMemory()
        docRepo.clearMemory()

        // Reset all in-memory state immediately so the app behaves like a fresh install without restart.
        settingsManager.reset()
        lockManager.reset()
        draft = null
        detected = null
        draftDoc = null
        pendingRemovedDraftDocPaths.clear()
        busyText = null
        pendingDeletedCard = null
        pendingDeletedDoc = null

        VaultIo.enqueue {
            runCatching {
                app.filesDir.listFiles()?.forEach { f ->
                    if (f.isDirectory) f.deleteRecursively() else f.delete()
                }
            }
            runCatching {
                prefs.clearAll()
                app.getSharedPreferences("cardamom", android.content.Context.MODE_PRIVATE)
                    .edit().clear().commit()
                app.getSharedPreferences("cardamom_secure", android.content.Context.MODE_PRIVATE)
                    .edit().clear().commit()
                app.getSharedPreferences("cardamom_widgets", android.content.Context.MODE_PRIVATE)
                    .edit().clear().commit()
            }
            runCatching { CardWidgetProvider.notifyUpdateAll(app) }
            AiModelManager.initStatus(app)
        }
    }

    fun togglePinDoc(id: String) {
        val newPinned = if (pinnedDocId == id) null else id
        settingsManager.updatePinnedDocId(newPinned)
        val updated = documents.value.map { it.copy(isPinned = (it.id == newPinned)) }
        docRepo.saveAll(updated)
    }

    fun finishOnboarding(name: String = pendingUserName, lock: Boolean = pendingLock, avatarPath: String? = pendingAvatarPath) {
        settingsManager.finishOnboarding(name, avatarPath)
        lockManager.applyOnboardingLock(lock)
    }

    fun rename(name: String) = settingsManager.rename(name)
    fun setLock(v: Boolean) = lockManager.setLock(v)
    fun updateIllustrations(v: Boolean) = settingsManager.updateIllustrations(v)
    fun updateFetchLogos(v: Boolean) = settingsManager.updateFetchLogos(v)
    fun updateKeepPinnedExpanded(v: Boolean) = settingsManager.updateKeepPinnedExpanded(v)
    fun markBackup() = settingsManager.markBackup()
    fun setAvatar(path: String?) = settingsManager.setAvatar(path)

    fun updateTheme(t: AppTheme) = settingsManager.updateTheme(t)

    fun updateLockTimeout(t: LockTimeout) = lockManager.updateLockTimeout(t)

    fun updateScreenSecurity(v: Boolean) = lockManager.updateScreenSecurity(v)
    fun toggleQuickAction(id: String) = settingsManager.toggleQuickAction(id)

    fun importCards(list: List<WalletCard>): Int {
        val existing = cards.value
        val have = existing.map { it.id }.toSet()
        val fresh = list.filter { it.id !in have }
        if (fresh.isEmpty()) return 0

        var newPinnedId = pinnedCardId
        val normalizedFresh = fresh.map { card ->
            if (card.isPinned && newPinnedId == null) {
                newPinnedId = card.id
                card
            } else if (card.isPinned) {
                card.copy(isPinned = false)
            } else {
                card
            }
        }
        if (newPinnedId != pinnedCardId) {
            settingsManager.updatePinnedCardId(newPinnedId)
        }
        repo.saveAll(normalizedFresh.reversed() + existing)
        return fresh.size
    }

    /** Restore documents (and any restored page images) from a backup. */
    fun importDocuments(list: List<WalletDocument>): Int {
        val existing = documents.value
        val have = existing.map { it.id }.toSet()
        val fresh = list.filter { it.id !in have }
        if (fresh.isEmpty()) return 0

        var newPinnedId = pinnedDocId
        val normalizedFresh = fresh.map { doc ->
            if (doc.isPinned && newPinnedId == null) {
                newPinnedId = doc.id
                doc
            } else if (doc.isPinned) {
                doc.copy(isPinned = false)
            } else {
                doc
            }
        }
        if (newPinnedId != pinnedDocId) {
            settingsManager.updatePinnedDocId(newPinnedId)
        }
        docRepo.saveAll(normalizedFresh.reversed() + existing)
        return fresh.size
    }

    fun importDocumentFromUri(uri: Uri, onDone: () -> Unit) {
        viewModelScope.launch {
            busyText = "Importing document..."
            try {
                val ctx = getApplication<Application>()
                val processed = withContext(Dispatchers.IO) {
                    DocumentEngine.importDocument(ctx, uri)
                }
                if (processed != null) {
                    val doc = processed.toWalletDocument()
                    pendingRemovedDraftDocPaths.clear()
                    if (aiOcrEnabled && processed.bitmaps.isNotEmpty()) {
                        val aiResult = withContext(Dispatchers.Default) {
                            AiVisionEngine.processBitmaps(ctx, processed.bitmaps)
                        }
                        if (aiResult is AiVisionResult.Success && aiResult.issuer.isNotBlank()) {
                            draftDoc = doc.copy(issuer = aiResult.issuer)
                        } else {
                            draftDoc = doc
                        }
                    } else {
                        draftDoc = doc
                    }
                    onDone()
                } else {
                    android.widget.Toast.makeText(ctx, "Could not read this document", android.widget.Toast.LENGTH_SHORT).show()
                }
            } catch (e: Exception) {
                android.widget.Toast.makeText(getApplication<Application>(), "Couldn't read document: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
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
        viewModelScope.launch {
            busyText = if (aiOcrEnabled) "Reading file on your phone" else "Extracting code on your phone"
            try {
                val d = withContext(Dispatchers.Default) {
                    Importer.analyze(
                        getApplication<Application>(),
                        uri,
                        enableAiOcr = aiOcrEnabled,
                        enableBarcodeExtraction = autoExtractBarcode,
                    )
                }
                detected = d
                draft = d.card.copy(isDocument = false)
                onDone()
            } catch (e: Exception) {
                android.widget.Toast.makeText(getApplication<Application>(), "Couldn't read that file: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun importTwoWay(front: android.graphics.Bitmap, back: android.graphics.Bitmap?, isDocument: Boolean = false, onDone: () -> Unit) {
        viewModelScope.launch {
            busyText = when {
                isDocument && aiOcrEnabled -> "Analyzing document with on-app ML"
                !isDocument && aiOcrEnabled -> "Analyzing card with on-app ML"
                autoExtractBarcode && !isDocument -> "Extracting barcode & saving card"
                else -> "Preparing card"
            }
            try {
                val d = withContext(Dispatchers.Default) {
                    Importer.analyzeTwoWay(
                        getApplication<Application>(),
                        front,
                        back,
                        enableAiOcr = aiOcrEnabled,
                        enableBarcodeExtraction = autoExtractBarcode,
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
                android.widget.Toast.makeText(getApplication<Application>(), "Failed to read: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }
    fun importDocumentPages(bitmaps: List<android.graphics.Bitmap>, onDone: () -> Unit) {
        viewModelScope.launch {
            busyText = "Processing ${bitmaps.size} document page(s)"
            try {
                val ctx = getApplication<Application>()
                val id = java.util.UUID.randomUUID().toString()
                val docDir = Files.dir(ctx, "documents")
                val pagePaths = mutableListOf<String>()
                val totalSize = withContext(Dispatchers.IO) {
                    bitmaps.forEachIndexed { i, bmp ->
                        val pageFile = java.io.File(docDir, "doc_${id}_page_$i.jpg")
                        VaultCrypto.compressEncryptedBitmap(pageFile, bmp, android.graphics.Bitmap.CompressFormat.JPEG, 90)
                        pagePaths.add(pageFile.absolutePath)
                    }
                    pagePaths.sumOf { java.io.File(it).length() }
                }

                val issuer = if (aiOcrEnabled) {
                    val aiResult = withContext(Dispatchers.Default) {
                        AiVisionEngine.processBitmaps(ctx, bitmaps)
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
                android.widget.Toast.makeText(getApplication<Application>(), "Failed to process pages: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun importDocumentUris(uris: List<Uri>, onDone: () -> Unit) {
        viewModelScope.launch {
            busyText = "Importing ${uris.size} document photo(s)"
            try {
                val ctx = getApplication<Application>()
                val id = java.util.UUID.randomUUID().toString()
                val docDir = Files.dir(ctx, "documents")
                val pagePaths = mutableListOf<String>()
                val bitmaps = mutableListOf<android.graphics.Bitmap>()
                val totalSize = withContext(Dispatchers.IO) {
                    uris.forEachIndexed { index, uri ->
                        val dest = java.io.File(docDir, "doc_${id}_page_$index.jpg")
                        try {
                            val buf = java.io.ByteArrayOutputStream()
                            val stream = ctx.contentResolver.openInputStream(uri)
                                ?: throw java.io.IOException("Could not open selected photo")
                            stream.use { input -> Files.copyBounded(input, buf) }
                            val plainBytes = buf.toByteArray()
                            if (plainBytes.isEmpty()) throw java.io.IOException("Selected photo is empty")
                            VaultCrypto.writeEncryptedBytes(dest, plainBytes)
                            pagePaths.add(dest.absolutePath)
                            VaultCrypto.decodeBitmapFile(dest)?.let { bitmaps.add(it) }
                        } catch (e: Exception) {
                            dest.delete()
                            pagePaths.forEach { runCatching { java.io.File(it).delete() } }
                            throw e
                        }
                    }
                    pagePaths.sumOf { java.io.File(it).length() }
                }

                val issuer = if (aiOcrEnabled) {
                    val aiResult = withContext(Dispatchers.Default) {
                        AiVisionEngine.processBitmaps(ctx, bitmaps)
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
                android.widget.Toast.makeText(getApplication<Application>(), "Failed to import photos: ${e.message}", android.widget.Toast.LENGTH_SHORT).show()
            } finally {
                busyText = null
            }
        }
    }

    fun addPagesToDraftDoc(newUris: List<Uri>) {
        if (newUris.isEmpty()) return
        val initialDoc = draftDoc ?: return
        val docId = initialDoc.id
        viewModelScope.launch {
            busyText = "Adding pages..."
            try {
                val ctx = getApplication<Application>()
                val docDir = Files.dir(ctx, "documents")
                val newPaths = withContext(Dispatchers.IO) {
                    val created = mutableListOf<String>()
                    try {
                        newUris.forEach { uri ->
                            val stream = DocumentEngine.openUriStream(ctx, uri)
                                ?: throw java.io.IOException("Could not open selected page")
                            val temp = java.io.File(docDir, "temp_add_${java.util.UUID.randomUUID()}")
                            val pages = try {
                                stream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                                DocumentEngine.renderFilePages(temp)
                            } finally {
                                runCatching { temp.delete() }
                            }
                            try {
                                for (bmp in pages) {
                                    val dest = java.io.File(docDir, "doc_${docId}_page_${java.util.UUID.randomUUID()}.jpg")
                                    VaultCrypto.compressEncryptedBitmap(dest, bmp, android.graphics.Bitmap.CompressFormat.JPEG, 90)
                                    created.add(dest.absolutePath)
                                }
                            } finally {
                                pages.forEach { runCatching { it.recycle() } }
                            }
                        }
                        created
                    } catch (e: Exception) {
                        created.forEach { runCatching { java.io.File(it).delete() } }
                        throw e
                    }
                }
                if (newPaths.isNotEmpty()) {
                    val latest = draftDoc
                    if (latest == null || latest.id != docId) {
                        withContext(Dispatchers.IO) {
                            newPaths.forEach { runCatching { java.io.File(it).delete() } }
                        }
                        return@launch
                    }
                    val mergedPaths = latest.pagePaths + newPaths
                    val totalSize = withContext(Dispatchers.IO) {
                        mergedPaths.sumOf { java.io.File(it).length() }
                    }
                    val latestAfterSize = draftDoc
                    if (latestAfterSize == null || latestAfterSize.id != docId) {
                        withContext(Dispatchers.IO) {
                            newPaths.forEach { runCatching { java.io.File(it).delete() } }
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
                android.widget.Toast.makeText(
                    getApplication<Application>(),
                    "Failed to add pages: ${e.message ?: "Unknown error"}",
                    android.widget.Toast.LENGTH_SHORT,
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
        viewModelScope.launch {
            val totalSize = withContext(Dispatchers.IO) {
                updatedPaths.sumOf { java.io.File(it).length() }
            }
            val latest = draftDoc
            if (latest != null && latest.id == cur.id && latest.pagePaths == updatedPaths) {
                draftDoc = latest.copy(fileSize = totalSize)
            }
        }
    }

    companion object {
        /** 75 days in milliseconds (between 2 and 3 months) */
        const val SUPPORT_INTERVAL_MS = AppSettingsManager.SUPPORT_INTERVAL_MS
        const val EXTERNAL_SKIP_TIMEOUT_MS = AppLockManager.EXTERNAL_SKIP_TIMEOUT_MS
    }
}
