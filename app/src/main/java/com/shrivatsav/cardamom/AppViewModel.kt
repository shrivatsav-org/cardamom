package com.shrivatsav.cardamom

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope

/**
 * Thin UI-facing ViewModel facade delegating lock, settings, import,
 * and repository operations to focused domain managers.
 */
class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val repo = CardRepository(app)
    private val docRepo = DocumentRepository(app)

    private val settingsManager = AppSettingsManager(app, prefs, viewModelScope)
    private val lockManager = AppLockManager(PrefsLockSettingsStore(prefs), isOnboarded = { settingsManager.onboarded })
    private val importManager = DocumentImportManager(
        app = app,
        scope = viewModelScope,
        aiOcrEnabled = { settingsManager.aiOcrEnabled },
        autoExtractBarcode = { settingsManager.autoExtractBarcode },
    )

    val cards = repo.cards
    val documents = docRepo.documents

    var draftDoc: WalletDocument?
        get() = importManager.draftDoc
        set(value) { importManager.draftDoc = value }
    var draft: WalletCard?
        get() = importManager.draft
        set(value) { importManager.draft = value }
    var detected: Detected?
        get() = importManager.detected
        set(value) { importManager.detected = value }
    var busyText: String?
        get() = importManager.busyText
        set(value) { importManager.busyText = value }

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
    var currentOcrEngine: AppOcrEngine
        get() = settingsManager.currentOcrEngine
        set(value) { settingsManager.currentOcrEngine = value }
    var aiOcrEnabled: Boolean
        get() = settingsManager.aiOcrEnabled
        set(value) { settingsManager.aiOcrEnabled = value }
    var autoExtractBarcode: Boolean
        get() = settingsManager.autoExtractBarcode
        set(value) { settingsManager.autoExtractBarcode = value }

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

    var showPeriodicSupportModal: Boolean
        get() = settingsManager.showPeriodicSupportModal
        set(value) { settingsManager.showPeriodicSupportModal = value }
    var showDonationModal: Boolean
        get() = settingsManager.showDonationModal
        set(value) { settingsManager.showDonationModal = value }

    // Undo-delete: files were moved to trash/, not destroyed.
    var pendingDeletedCard: WalletCard? = null
        private set
    var pendingDeletedDoc: WalletDocument? = null
        private set

    init {
        settingsManager.initModelStatus()
    }

    // --- Settings & AI model ---
    fun setScriptPack(pack: ModelScriptPack) = settingsManager.setScriptPack(pack)
    fun setOcrEngine(engine: AppOcrEngine) = settingsManager.setOcrEngine(engine)
    fun updateAiOcrEnabled(enabled: Boolean) = settingsManager.updateAiOcrEnabled(enabled)
    fun updateAutoExtractBarcode(enabled: Boolean) = settingsManager.updateAutoExtractBarcode(enabled)
    fun skipAiModel() = settingsManager.skipAiModel()
    fun downloadAiModel(simulatedDelay: Boolean = true) = settingsManager.downloadAiModel(simulatedDelay)
    fun cancelAiModelDownload() = settingsManager.cancelAiModelDownload()
    fun deleteAiModel() = settingsManager.deleteAiModel()
    fun rename(name: String) = settingsManager.rename(name)
    fun updateIllustrations(v: Boolean) = settingsManager.updateIllustrations(v)
    fun updateFetchLogos(v: Boolean) = settingsManager.updateFetchLogos(v)
    fun updateKeepPinnedExpanded(v: Boolean) = settingsManager.updateKeepPinnedExpanded(v)
    fun markBackup() = settingsManager.markBackup()
    fun setAvatar(path: String?) = settingsManager.setAvatar(path)
    fun updateTheme(t: AppTheme) = settingsManager.updateTheme(t)
    fun toggleQuickAction(id: String) = settingsManager.toggleQuickAction(id)

    fun setPendingProfile(name: String, lock: Boolean, avatar: String?) {
        settingsManager.setPendingProfile(name, avatar)
        lockManager.setPendingSecurity(lock)
    }

    fun finishOnboarding(name: String = pendingUserName, lock: Boolean = pendingLock, avatarPath: String? = pendingAvatarPath) {
        settingsManager.finishOnboarding(name, avatarPath)
        lockManager.applyOnboardingLock(lock)
    }

    // --- Lock lifecycle ---
    fun setPendingSecurity(lock: Boolean) = lockManager.setPendingSecurity(lock)
    fun setLock(v: Boolean) = lockManager.setLock(v)
    fun updateLockTimeout(t: LockTimeout) = lockManager.updateLockTimeout(t)
    fun updateScreenSecurity(v: Boolean) = lockManager.updateScreenSecurity(v)
    fun external() = lockManager.external()
    fun lockNow() = lockManager.lockNow()
    fun onBackground() = lockManager.onBackground()
    fun onForeground() {
        lockManager.onForeground()
        checkPeriodicSupportPrompt()
    }

    // --- Support prompts ---
    fun checkPeriodicSupportPrompt() = settingsManager.checkPeriodicSupportPrompt(locked)
    fun dismissPeriodicSupportModal() = settingsManager.dismissPeriodicSupportModal()
    fun openDonationFromSupportModal() = settingsManager.openDonationFromSupportModal()

    // --- Cards & documents ---
    fun card(id: String): WalletCard? = cards.value.firstOrNull { it.id == id }
    fun save(c: WalletCard) = repo.upsert(c)
    fun delete(id: String) {
        if (pinnedCardId == id) settingsManager.updatePinnedCardId(null)
        pendingDeletedCard = repo.delete(id)
    }
    fun undoDeleteCard() {
        pendingDeletedCard?.let { repo.restore(it) }
        pendingDeletedCard = null
    }
    fun togglePinCard(id: String) {
        val newPinned = if (pinnedCardId == id) null else id
        settingsManager.updatePinnedCardId(newPinned)
        repo.saveAll(cards.value.map { it.copy(isPinned = (it.id == newPinned)) })
    }

    fun doc(id: String): WalletDocument? = documents.value.firstOrNull { it.id == id }
    fun saveDoc(d: WalletDocument) {
        docRepo.upsert(d)
        importManager.consumeRemovedPagesOnSave(d)
    }
    fun deleteDoc(id: String) {
        if (pinnedDocId == id) settingsManager.updatePinnedDocId(null)
        pendingDeletedDoc = docRepo.delete(id)
    }
    fun undoDeleteDoc() {
        pendingDeletedDoc?.let { docRepo.restore(it) }
        pendingDeletedDoc = null
    }
    fun togglePinDoc(id: String) {
        val newPinned = if (pinnedDocId == id) null else id
        settingsManager.updatePinnedDocId(newPinned)
        docRepo.saveAll(documents.value.map { it.copy(isPinned = (it.id == newPinned)) })
    }

    /**
     * Wipe all vault data: clears card/document records AND deletes every
     * stored file (photos, doc pages, originals, logos, avatars, models),
     * then resets local prefs so the app behaves like a fresh install without restart.
     */
    fun wipeAllData() {
        val app = getApplication<Application>()
        settingsManager.cancelAiModelDownload()
        repo.clearMemory()
        docRepo.clearMemory()

        settingsManager.reset()
        lockManager.reset()
        importManager.reset()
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
                app.getSharedPreferences("cardamom", Context.MODE_PRIVATE).edit().clear().commit()
                app.getSharedPreferences("cardamom_secure", Context.MODE_PRIVATE).edit().clear().commit()
                app.getSharedPreferences("cardamom_widgets", Context.MODE_PRIVATE).edit().clear().commit()
            }
            runCatching { CardWidgetProvider.notifyUpdateAll(app) }
            AiModelManager.initStatus(app)
        }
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
        if (newPinnedId != pinnedCardId) settingsManager.updatePinnedCardId(newPinnedId)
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
        if (newPinnedId != pinnedDocId) settingsManager.updatePinnedDocId(newPinnedId)
        docRepo.saveAll(normalizedFresh.reversed() + existing)
        return fresh.size
    }

    // --- Imports & drafts ---
    fun startManualCard() = importManager.startManualCard()
    fun importDocumentFromUri(uri: Uri, onDone: () -> Unit) = importManager.importDocumentFromUri(uri, onDone)
    fun importUri(uri: Uri, isDocument: Boolean = false, onDone: () -> Unit) = importManager.importUri(uri, isDocument, onDone)
    fun importTwoWay(front: Bitmap, back: Bitmap?, isDocument: Boolean = false, onDone: () -> Unit) = importManager.importTwoWay(front, back, isDocument, onDone)
    fun importDocumentPages(bitmaps: List<Bitmap>, onDone: () -> Unit) = importManager.importDocumentPages(bitmaps, onDone)
    fun importDocumentUris(uris: List<Uri>, onDone: () -> Unit) = importManager.importDocumentUris(uris, onDone)
    fun addPagesToDraftDoc(newUris: List<Uri>) = importManager.addPagesToDraftDoc(newUris)
    fun removePageFromDraftDoc(index: Int) = importManager.removePageFromDraftDoc(index)

    companion object {
        /** 75 days in milliseconds (between 2 and 3 months) */
        const val SUPPORT_INTERVAL_MS = AppSettingsManager.SUPPORT_INTERVAL_MS
        const val EXTERNAL_SKIP_TIMEOUT_MS = AppLockManager.EXTERNAL_SKIP_TIMEOUT_MS
    }
}
