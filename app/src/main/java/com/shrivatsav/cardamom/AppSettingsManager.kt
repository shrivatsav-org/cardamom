package com.shrivatsav.cardamom

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Manages persisted user preferences, appearance/recognition settings,
 * pinned item IDs, PaddleOCR model status/lifecycle, and periodic support prompts.
 */
class AppSettingsManager(
    private val app: Application,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) {
    var homeTab by mutableStateOf(0)
    var onboarded by mutableStateOf(prefs.onboarded)
    var pinnedCardId by mutableStateOf(prefs.pinnedCardId)
    var pinnedDocId by mutableStateOf(prefs.pinnedDocId)
    var keepPinnedExpanded by mutableStateOf(prefs.keepPinnedExpanded)
    var illustrations by mutableStateOf(prefs.illustrations)
    var fetchLogos by mutableStateOf(prefs.fetchLogos)
    var lastBackup by mutableStateOf(prefs.lastBackup)
    var theme by mutableStateOf(runCatching { AppTheme.valueOf(prefs.theme) }.getOrDefault(AppTheme.SYSTEM))
    var quickActions by mutableStateOf(prefs.quickActions)

    var aiModelSkipped by mutableStateOf(prefs.aiModelSkipped)
    var currentScriptPack by mutableStateOf(ModelScriptPack.fromId(prefs.aiModelScript))
    var currentOcrEngine by mutableStateOf(AppOcrEngine.fromId(prefs.ocrEngine))
    var aiOcrEnabled by mutableStateOf(prefs.aiOcrEnabled)
    var autoExtractBarcode by mutableStateOf(prefs.autoExtractBarcode)

    var userName by mutableStateOf(prefs.userName)
    var userAvatarPath by mutableStateOf(prefs.userAvatarPath)
    var pendingUserName by mutableStateOf(prefs.userName)
    var pendingAvatarPath by mutableStateOf(prefs.userAvatarPath)

    val aiModelStatus = AiModelManager.status
    val isAiModelReady: Boolean get() = aiModelStatus.value is AiModelStatus.Ready

    var showPeriodicSupportModal by mutableStateOf(false)
    var showDonationModal by mutableStateOf(false)

    fun initModelStatus() {
        scope.launch(Dispatchers.IO) {
            AiModelManager.initStatus(app)
        }
    }

    fun setScriptPack(pack: ModelScriptPack) {
        currentScriptPack = pack
        prefs.aiModelScript = pack.id
    }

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

    fun skipAiModel() {
        aiModelSkipped = true
        prefs.aiModelSkipped = true
    }

    fun downloadAiModel(simulatedDelay: Boolean = true) {
        scope.launch {
            AiModelManager.downloadModel(app, simulatedDelay = simulatedDelay)
        }
    }

    fun cancelAiModelDownload() {
        AiModelManager.cancelDownload()
    }

    fun deleteAiModel() {
        scope.launch(Dispatchers.IO) {
            AiModelManager.deleteModel(app)
        }
    }

    fun updateIllustrations(v: Boolean) {
        illustrations = v
        prefs.illustrations = v
    }

    fun updateFetchLogos(v: Boolean) {
        fetchLogos = v
        prefs.fetchLogos = v
    }

    fun updateKeepPinnedExpanded(v: Boolean) {
        keepPinnedExpanded = v
        prefs.keepPinnedExpanded = v
    }

    fun markBackup() {
        lastBackup = System.currentTimeMillis()
        prefs.lastBackup = lastBackup
    }

    fun rename(name: String) {
        userName = name
        prefs.userName = name
    }

    fun setAvatar(path: String?) {
        userAvatarPath = path
        prefs.userAvatarPath = path
    }

    fun setPendingProfile(name: String, avatar: String?) {
        pendingUserName = name
        pendingAvatarPath = avatar
        userName = name
        userAvatarPath = avatar
    }

    fun updateTheme(t: AppTheme) {
        theme = t
        prefs.theme = t.name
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

    fun updatePinnedCardId(id: String?) {
        pinnedCardId = id
        prefs.pinnedCardId = id
    }

    fun updatePinnedDocId(id: String?) {
        pinnedDocId = id
        prefs.pinnedDocId = id
    }

    fun finishOnboarding(name: String, avatarPath: String?) {
        val finalName = name.ifBlank { pendingUserName }
        userName = finalName
        prefs.userName = finalName
        userAvatarPath = avatarPath
        prefs.userAvatarPath = avatarPath
        onboarded = true
        prefs.onboarded = true
        if (prefs.lastSupportPromptTime == 0L) {
            prefs.lastSupportPromptTime = System.currentTimeMillis()
        }
    }

    fun checkPeriodicSupportPrompt(locked: Boolean) {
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

    fun reset() {
        homeTab = 0
        pinnedCardId = null
        pinnedDocId = null
        keepPinnedExpanded = true
        aiModelSkipped = false
        pendingUserName = ""
        pendingAvatarPath = null
        currentScriptPack = ModelScriptPack.DEVANAGARI_INDIC
        currentOcrEngine = AppOcrEngine.MLKIT
        aiOcrEnabled = true
        autoExtractBarcode = true
        onboarded = false
        userName = ""
        userAvatarPath = null
        illustrations = true
        fetchLogos = true
        lastBackup = 0L
        theme = AppTheme.SYSTEM
        quickActions = setOf("pin", "edit", "share", "delete")
        showPeriodicSupportModal = false
        showDonationModal = false
    }

    companion object {
        /** 75 days in milliseconds (between 2 and 3 months) */
        const val SUPPORT_INTERVAL_MS = 75L * 24 * 60 * 60 * 1000L
    }
}
