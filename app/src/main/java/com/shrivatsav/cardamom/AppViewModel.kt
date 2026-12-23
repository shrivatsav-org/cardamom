package com.shrivatsav.cardamom

import android.app.Application
import android.net.Uri
import android.os.SystemClock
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

    val cards = repo.cards
    private val docRepo = DocumentRepository(app)
    val documents = docRepo.documents
    var draftDoc by mutableStateOf<WalletDocument?>(null)
    private val pendingRemovedDraftDocPaths = mutableSetOf<String>()
    var homeTab by mutableStateOf(0)
    var pinnedCardId by mutableStateOf(prefs.pinnedCardId)
    var pinnedDocId by mutableStateOf(prefs.pinnedDocId)
    var keepPinnedExpanded by mutableStateOf(prefs.keepPinnedExpanded)

    init {
        AiModelManager.initStatus(app)
    }

    val aiModelStatus = AiModelManager.status
    val isAiModelReady: Boolean get() = AiModelManager.isModelReady(getApplication())
    var aiModelSkipped by mutableStateOf(prefs.aiModelSkipped)
    var pendingUserName by mutableStateOf(prefs.userName)
    var pendingLock by mutableStateOf(prefs.lockEnabled)
    var pendingAvatarPath by mutableStateOf(prefs.userAvatarPath)
    var currentScriptPack by mutableStateOf(ModelScriptPack.fromId(prefs.aiModelScript))

    fun setScriptPack(pack: ModelScriptPack) {
        currentScriptPack = pack
        prefs.aiModelScript = pack.id
    }
    var currentOcrEngine by mutableStateOf(AppOcrEngine.fromId(prefs.ocrEngine))
    var aiOcrEnabled by mutableStateOf(prefs.aiOcrEnabled)
    var autoExtractBarcode by mutableStateOf(prefs.autoExtractBarcode)

    fun setOcrEngine(engine: AppOcrEngine) {
        currentOcrEngine = engine
        prefs.ocrEngine = engine.id
    }

    fun updateAiOcrEnabled(enabled: Boolean) {
        aiOcrEnabled = enabled
        prefs.aiOcrEnabled = enabled
    }

    fun updateAutoExtractBarcode(enabled: Boolean) {
        autoExtractBarcode = enabled
        prefs.autoExtractBarcode = enabled
    }

    fun setPendingSecurity(lock: Boolean) {
        pendingLock = lock
        lockEnabled = lock
    }

    fun startManualCard() {
        detected = null
        draft = WalletCard(category = "Loyalty Card")
    }

    fun setPendingProfile(name: String, lock: Boolean, avatar: String?) {
        pendingUserName = name
        pendingLock = lock
        pendingAvatarPath = avatar
        userName = name
        lockEnabled = lock
        userAvatarPath = avatar
    }

    fun skipAiModel() {
        aiModelSkipped = true
        prefs.aiModelSkipped = true
    }

    fun downloadAiModel(simulatedDelay: Boolean = true) {
        viewModelScope.launch {
            AiModelManager.downloadModel(getApplication(), simulatedDelay = simulatedDelay)
        }
    }

    fun cancelAiModelDownload() {
        AiModelManager.cancelDownload()
    }

    fun deleteAiModel() {
        AiModelManager.deleteModel(getApplication())
    }


    var onboarded by mutableStateOf(prefs.onboarded)
    var userName by mutableStateOf(prefs.userName)
    var userAvatarPath by mutableStateOf(prefs.userAvatarPath)
    var lockEnabled by mutableStateOf(prefs.lockEnabled)
    var illustrations by mutableStateOf(prefs.illustrations)
    var fetchLogos by mutableStateOf(prefs.fetchLogos)
    var lastBackup by mutableStateOf(prefs.lastBackup)
    var locked by mutableStateOf(prefs.onboarded && prefs.lockEnabled)
    var theme by mutableStateOf(runCatching { AppTheme.valueOf(prefs.theme) }.getOrDefault(AppTheme.SYSTEM))
    var lockTimeout by mutableStateOf(
        LockTimeout.values().firstOrNull { it.seconds == prefs.lockTimeoutSeconds } ?: LockTimeout.IMMEDIATELY
    )
    var screenSecurity by mutableStateOf(prefs.screenSecurity)
    var quickActions by mutableStateOf(prefs.quickActions)
    private var backgroundTimestamp: Long = -1L

    var draft by mutableStateOf<WalletCard?>(null)
    var detected by mutableStateOf<Detected?>(null)
    var busyText by mutableStateOf<String?>(null)
    var showPeriodicSupportModal by mutableStateOf(false)
    var showDonationModal by mutableStateOf(false)

    internal var elapsedClock: () -> Long = { SystemClock.elapsedRealtime() }

    /** Set before launching a system picker / share sheet so leaving the app doesn't re-lock it. */
    private var externalRequestAtMs: Long = -1L
    private var ignoringExternalCycle = false

    private fun consumeValidExternalSkip(nowMs: Long = elapsedClock()): Boolean {
        val requestedAt = externalRequestAtMs
        externalRequestAtMs = -1L
        return requestedAt >= 0L && (nowMs - requestedAt) in 0L..EXTERNAL_SKIP_TIMEOUT_MS
    }

    fun external() {
        externalRequestAtMs = elapsedClock()
    }

    fun lockNow() {
        if (consumeValidExternalSkip()) {
            ignoringExternalCycle = true
            return
        }
        if (lockEnabled && onboarded) locked = true
    }

    fun onBackground() {
        val now = elapsedClock()
        backgroundTimestamp = now
        if (consumeValidExternalSkip(now)) {
            ignoringExternalCycle = true
            return
        }
        ignoringExternalCycle = false
        if (lockTimeout == LockTimeout.IMMEDIATELY) {
            lockNow()
        }
    }

    fun onForeground() {
        val now = elapsedClock()
        if (ignoringExternalCycle || consumeValidExternalSkip(now)) {
            ignoringExternalCycle = false
            backgroundTimestamp = -1L
            checkPeriodicSupportPrompt()
            return
        }
        if (lockEnabled && onboarded && !locked && backgroundTimestamp >= 0L) {
            val elapsedSec = (now - backgroundTimestamp) / 1000
            if (elapsedSec >= lockTimeout.seconds) {
                locked = true
            }
        }
        backgroundTimestamp = -1L
        checkPeriodicSupportPrompt()
    }

    override fun onCleared() {
        super.onCleared()
    }
    fun checkPeriodicSupportPrompt() {
        if (!onboarded || locked) return
        val now = System.currentTimeMillis()
        val last = prefs.lastSupportPromptTime
        if (last == 0L) {
            prefs.lastSupportPromptTime = now
            return
        }
        if (now - last >= SUPPORT_INTERVAL_MS) {
            showPeriodicSupportModal = true
        }
    }

    fun dismissPeriodicSupportModal() {
        showPeriodicSupportModal = false
        prefs.lastSupportPromptTime = System.currentTimeMillis()
    }

    fun openDonationFromSupportModal() {
        showPeriodicSupportModal = false
        prefs.lastSupportPromptTime = System.currentTimeMillis()
        showDonationModal = true
    }


    fun card(id: String): WalletCard? = cards.value.firstOrNull { it.id == id }
    fun save(c: WalletCard) = repo.upsert(c)
    fun delete(id: String) {
        if (pinnedCardId == id) {
            pinnedCardId = null
            prefs.pinnedCardId = null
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
        pinnedCardId = newPinned
        prefs.pinnedCardId = newPinned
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
            pinnedDocId = null
            prefs.pinnedDocId = null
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
        // Delete per-item files first (repo.delete removes files per item),
        // then clear the encrypted records themselves.
        cards.value.map { it.id }.toList().forEach { runCatching { repo.delete(it) } }
        documents.value.map { it.id }.toList().forEach { runCatching { docRepo.delete(it) } }
        repo.saveAll(emptyList())
        docRepo.saveAll(emptyList())
        // Belt-and-braces: remove any orphaned files left in app storage,
        // including the undo trash (wipe must be a true erase, not a move).
        runCatching {
            val dir = getApplication<Application>().filesDir
            dir.listFiles()?.forEach { f ->
                if (f.isDirectory) f.deleteRecursively() else f.delete()
            }
        }
        // Reset preferences (onboarding, pins, lock).
        // Includes the EncryptedSharedPreferences file ("cardamom_secure").
        runCatching {
            prefs.clearAll()
            getApplication<Application>()
                .getSharedPreferences("cardamom", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
            getApplication<Application>()
                .getSharedPreferences("cardamom_secure", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
            getApplication<Application>()
                .getSharedPreferences("cardamom_widgets", android.content.Context.MODE_PRIVATE)
                .edit().clear().commit()
        }
        AiModelManager.cancelDownload()
        AiModelManager.initStatus(getApplication())

        // Reset all in-memory state so the app behaves like a fresh install without restart.
        homeTab = 0
        pinnedCardId = null
        pinnedDocId = null
        keepPinnedExpanded = true
        aiModelSkipped = false
        pendingUserName = ""
        pendingLock = false
        pendingAvatarPath = null
        currentScriptPack = ModelScriptPack.DEVANAGARI_INDIC
        currentOcrEngine = AppOcrEngine.MLKIT
        aiOcrEnabled = true
        autoExtractBarcode = true
        onboarded = false
        userName = ""
        userAvatarPath = null
        lockEnabled = false
        illustrations = true
        fetchLogos = true
        lastBackup = 0L
        locked = false
        theme = AppTheme.SYSTEM
        lockTimeout = LockTimeout.IMMEDIATELY
        screenSecurity = false
        quickActions = setOf("pin", "edit", "share", "delete")
        backgroundTimestamp = -1L
        externalRequestAtMs = -1L
        ignoringExternalCycle = false
        draft = null
        detected = null
        draftDoc = null
        pendingRemovedDraftDocPaths.clear()
        busyText = null
        pendingDeletedCard = null
        pendingDeletedDoc = null
        showPeriodicSupportModal = false
        showDonationModal = false
    }

    fun togglePinDoc(id: String) {
        val newPinned = if (pinnedDocId == id) null else id
        pinnedDocId = newPinned
        prefs.pinnedDocId = newPinned
        val updated = documents.value.map { it.copy(isPinned = (it.id == newPinned)) }
        docRepo.saveAll(updated)
    }

    fun finishOnboarding(name: String = pendingUserName, lock: Boolean = pendingLock, avatarPath: String? = pendingAvatarPath) {
        val finalName = name.ifBlank { pendingUserName }
        userName = finalName; prefs.userName = finalName
        lockEnabled = lock; prefs.lockEnabled = lock
        userAvatarPath = avatarPath; prefs.userAvatarPath = avatarPath
        onboarded = true; prefs.onboarded = true
        if (prefs.lastSupportPromptTime == 0L) {
            prefs.lastSupportPromptTime = System.currentTimeMillis()
        }
    }

    fun rename(name: String) { userName = name; prefs.userName = name }
    fun setLock(v: Boolean) { lockEnabled = v; prefs.lockEnabled = v }
    fun updateIllustrations(v: Boolean) { illustrations = v; prefs.illustrations = v }
    fun updateFetchLogos(v: Boolean) { fetchLogos = v; prefs.fetchLogos = v }
    fun updateKeepPinnedExpanded(v: Boolean) { keepPinnedExpanded = v; prefs.keepPinnedExpanded = v }
    fun markBackup() { lastBackup = System.currentTimeMillis(); prefs.lastBackup = lastBackup }
    fun setAvatar(path: String?) {
        userAvatarPath = path
        prefs.userAvatarPath = path
    }

    fun updateTheme(t: AppTheme) {
        theme = t
        prefs.theme = t.name
    }

    fun updateLockTimeout(t: LockTimeout) {
        lockTimeout = t
        prefs.lockTimeoutSeconds = t.seconds
    }

    fun updateScreenSecurity(v: Boolean) {
        screenSecurity = v
        prefs.screenSecurity = v
    }
    fun toggleQuickAction(id: String) {
        val current = quickActions.toMutableSet()
        if (current.contains(id)) {
            if (current.size > 1) current.remove(id)
        } else {
            current.add(id)
        }
        quickActions = current
        prefs.quickActions = current
    }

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
            pinnedCardId = newPinnedId
            prefs.pinnedCardId = newPinnedId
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
            pinnedDocId = newPinnedId
            prefs.pinnedDocId = newPinnedId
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
                withContext(Dispatchers.IO) {
                    bitmaps.forEachIndexed { i, bmp ->
                        val pageFile = java.io.File(docDir, "doc_${id}_page_$i.jpg")
                        VaultCrypto.compressEncryptedBitmap(pageFile, bmp, android.graphics.Bitmap.CompressFormat.JPEG, 90)
                        pagePaths.add(pageFile.absolutePath)
                    }
                }

                val issuer = if (aiOcrEnabled) {
                    val aiResult = withContext(Dispatchers.Default) {
                        AiVisionEngine.processBitmaps(ctx, bitmaps)
                    }
                    if (aiResult is AiVisionResult.Success) aiResult.issuer else ""
                } else ""

                val totalSize = pagePaths.sumOf { java.io.File(it).length() }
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
                withContext(Dispatchers.IO) {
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
                }

                val issuer = if (aiOcrEnabled) {
                    val aiResult = withContext(Dispatchers.Default) {
                        AiVisionEngine.processBitmaps(ctx, bitmaps)
                    }
                    if (aiResult is AiVisionResult.Success) aiResult.issuer else ""
                } else ""

                val totalSize = pagePaths.sumOf { java.io.File(it).length() }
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
        val totalSize = updatedPaths.sumOf { java.io.File(it).length() }
        draftDoc = cur.copy(
            uriPath = primaryPath,
            pagePaths = updatedPaths,
            pageCount = updatedPaths.size.coerceAtLeast(1),
            fileSize = totalSize,
        )
    }

    companion object {
        /** 75 days in milliseconds (between 2 and 3 months) */
        const val SUPPORT_INTERVAL_MS = 75L * 24 * 60 * 60 * 1000L
        const val EXTERNAL_SKIP_TIMEOUT_MS = 5_000L
    }
}
