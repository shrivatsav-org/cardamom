package com.shrivatsav.cardamom

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.IOException
import java.text.DateFormat
import java.util.Date
import javax.crypto.AEADBadTagException
import javax.crypto.BadPaddingException

enum class SettingsSheet { LOCK_AFTER, THEME, ACTIONS, ENGINE, PADDLE, DONATE, PRIVACY, TERMS, WIPE }

/** Circular back button and large title on the same row. */
@Composable
fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FilledIconButton(
            onClick = onBack,
            modifier = Modifier.size(44.dp),
            colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.Muted.copy(alpha = 0.18f)),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = C.Cream)
        }
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            fontSize = 34.sp,
            fontWeight = FontWeight.SemiBold,
            color = C.Cream,
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Text(
        text = title,
        color = C.Muted,
        fontSize = 14.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 20.dp, bottom = 8.dp),
    )
    Group { content() }
}

@Composable
private fun Item(
    icon: ImageVector,
    tint: Color,
    title: String,
    sub: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit = {},
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .heightIn(min = 64.dp)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tint.copy(alpha = 0.18f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = C.Cream, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (sub != null) {
                Text(sub, fontSize = 13.sp, color = C.Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        trailing()
    }
}

@Composable
private fun ToggleItem(
    icon: ImageVector,
    tint: Color,
    title: String,
    sub: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Item(
        icon = icon,
        tint = tint,
        title = title,
        sub = sub,
        onClick = { onCheckedChange(!checked) },
        trailing = { AppSwitch(checked = checked, onChange = onCheckedChange) },
    )
}

@Composable
fun SettingsList(
    vm: AppViewModel,
    appVersion: String,
    onBack: () -> Unit,
    onBackup: () -> Unit,
    onImportApps: () -> Unit,
    open: (SettingsSheet) -> Unit,
) {
    val ctx = LocalContext.current
    fun toast(msg: String) = Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
    fun leave(action: () -> Unit) {
        vm.external()
        action()
    }

    val scrollState = rememberScrollState()
    val sysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(scrollState)
            .verticalScroll(scrollState)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = sysBars.calculateTopPadding(),
                bottom = sysBars.calculateBottomPadding(),
            ),
    ) {
        ScreenHeader("Settings", onBack)

        Section("Security") {
            ToggleItem(
                icon = Icons.Default.Lock,
                tint = C.Accent,
                title = "App lock",
                sub = "Fingerprint or PIN",
                checked = vm.lockEnabled,
            ) { on ->
                if (on && !Auth.available(ctx)) toast("Set up a screen lock in Android settings first")
                else vm.setLock(on)
            }
            Sep()
            Item(Icons.Default.Timer, C.Accent, "Lock after", vm.lockTimeout.label, { open(SettingsSheet.LOCK_AFTER) })
            Sep()
            ToggleItem(
                icon = Icons.Default.VisibilityOff,
                tint = C.Accent,
                title = "Hide screen",
                sub = "Block screenshots and recents",
                checked = vm.screenSecurity,
            ) { vm.updateScreenSecurity(it) }
            Sep()
            Item(Icons.Default.EnhancedEncryption, C.Accent, "Encrypt stored files", "Tap to run now", {
                // One-time migration: encrypt legacy plaintext images/docs at rest.
                // Safe to run repeatedly; already-encrypted files are skipped.
                val n = try { VaultCrypto.migrateDir(ctx.filesDir) } catch (_: Exception) { -1 }
                toast(if (n >= 0) "Encrypted $n file(s) at rest" else "Encryption unavailable on this device")
            })
        }

        Section("Appearance") {
            Item(Icons.Default.Palette, C.Purple, "Theme", vm.theme.label, { open(SettingsSheet.THEME) })
            Sep()
            ToggleItem(
                icon = Icons.Default.PushPin,
                tint = C.Purple,
                title = "Enlarge pinned items",
                checked = vm.keepPinnedExpanded,
            ) { vm.updateKeepPinnedExpanded(it) }
            Sep()
            ToggleItem(
                icon = Icons.Default.Image,
                tint = C.Purple,
                title = "Card illustrations",
                checked = vm.illustrations,
            ) { vm.updateIllustrations(it) }
            Sep()
            Item(Icons.Default.Bolt, C.Purple, "Quick actions", "${vm.quickActions.size} active", { open(SettingsSheet.ACTIONS) })
        }

        Section("Recognition") {
            ToggleItem(
                icon = Icons.Default.AutoAwesome,
                tint = C.Mint,
                title = "Text auto-fill",
                sub = if (vm.aiOcrEnabled) "On-device OCR" else "Manual entry only",
                checked = vm.aiOcrEnabled,
            ) { vm.updateAiOcrEnabled(it) }
            Sep()
            ToggleItem(
                icon = Icons.Default.QrCodeScanner,
                tint = C.Mint,
                title = "Code detection",
                sub = "Barcodes and QR from photos",
                checked = vm.autoExtractBarcode,
            ) { vm.updateAutoExtractBarcode(it) }
            AnimatedVisibility(
                visible = vm.aiOcrEnabled,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                Column {
                    Sep()
                    Item(Icons.Default.TextFields, C.Mint, "OCR engine", vm.currentOcrEngine.displayName, { open(SettingsSheet.ENGINE) })
                    AnimatedVisibility(
                        visible = vm.currentOcrEngine == AppOcrEngine.PADDLE,
                        enter = expandVertically() + fadeIn(),
                        exit = shrinkVertically() + fadeOut(),
                    ) {
                        Column {
                            Sep()
                            Item(
                                icon = Icons.Default.Download,
                                tint = C.Mint,
                                title = "PaddleOCR package",
                                sub = if (vm.isAiModelReady) "Installed (16.8 MB)" else "Needs download",
                                onClick = { open(SettingsSheet.PADDLE) },
                            )
                        }
                    }
                }
            }
        }

        Section("Your data") {
            Item(Icons.Default.FileDownload, C.Orange, "Import cards", "Catima, zCard, .pkpass", onImportApps)
            Sep()
            Item(Icons.Default.Backup, C.Orange, "Backup and restore", onClick = onBackup)
        }

        Section("Developer") {
            Item(Icons.Default.Favorite, C.Orange, "Donate", "Ko-fi or UPI", { open(SettingsSheet.DONATE) })
            Sep()
            Item(Icons.Default.Work, C.Sage, "LinkedIn", onClick = { leave { SupportLinks.openUrl(ctx, SupportLinks.LINKEDIN) } })
            Sep()
            Item(Icons.Default.Code, C.Sage, "GitHub", onClick = { leave { SupportLinks.openUrl(ctx, SupportLinks.GITHUB) } })
            Sep()
            Item(Icons.Default.Language, C.Sage, "Website", onClick = { leave { SupportLinks.openUrl(ctx, SupportLinks.WEBSITE) } })
            Sep()
            Item(Icons.Default.Email, C.Sage, "Email", onClick = { leave { SupportLinks.sendEmail(ctx) } })
        }

        Section("About") {
            Item(Icons.Default.PrivacyTip, C.Muted, "Privacy Policy", onClick = { open(SettingsSheet.PRIVACY) })
            Sep()
            Item(Icons.Default.Description, C.Muted, "Terms of Service", onClick = { open(SettingsSheet.TERMS) })
        }

        Section("Danger zone") {
            Item(Icons.Default.Delete, C.Danger, "Wipe all data", "Deletes everything on this phone", { open(SettingsSheet.WIPE) })
        }

        Text(
            text = "Cardamom $appVersion",
            color = C.Muted,
            fontSize = 13.sp,
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .padding(24.dp),
        )
    }
}

@Composable
fun SettingsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onBackup: () -> Unit,
    onImportApps: () -> Unit = {},
) {
    val ctx = LocalContext.current
    var activeSheet by remember { mutableStateOf<SettingsSheet?>(null) }
    var confirmDeleteAiModel by remember { mutableStateOf(false) }
    val aiStatus by vm.aiModelStatus.collectAsState()
    val appVersion = remember(ctx) {
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "1.0.5"
    }

    SettingsList(
        vm = vm,
        appVersion = appVersion,
        onBack = onBack,
        onBackup = onBackup,
        onImportApps = onImportApps,
        open = { activeSheet = it },
    )

    when (activeSheet) {
        SettingsSheet.WIPE -> {
            CardamomConfirmModal(
                title = "Wipe all data?",
                message = "This permanently deletes ALL cards, documents, photos and settings from this phone. This cannot be undone. Export a backup first if you need it.",
                confirmText = "Wipe everything",
                confirmColor = C.Danger,
                onConfirm = {
                    activeSheet = null
                    vm.wipeAllData()
                    Toast.makeText(ctx, "All data wiped", Toast.LENGTH_LONG).show()
                    onBack()
                },
                onDismiss = { activeSheet = null },
            )
        }

        SettingsSheet.THEME -> {
            CardamomSelectModal(
                title = "Theme",
                subtitle = "Choose how Cardamom looks on your phone",
                options = AppTheme.values().toList(),
                selected = vm.theme,
                optionLabel = { it.label },
                optionDescription = {
                    when (it) {
                        AppTheme.SYSTEM -> "Match your Android device appearance"
                        AppTheme.DARK -> "Rich obsidian surface with cream accents"
                        AppTheme.LIGHT -> "Warm clean canvas with crisp typography"
                    }
                },
                onSelect = {
                    vm.updateTheme(it)
                    activeSheet = null
                },
                onDismiss = { activeSheet = null },
            )
        }

        SettingsSheet.LOCK_AFTER -> {
            CardamomSelectModal(
                title = "Lock after",
                subtitle = "Automatically lock wallet when app is in the background",
                options = LockTimeout.values().toList(),
                selected = vm.lockTimeout,
                optionLabel = { it.label },
                optionDescription = {
                    when (it) {
                        LockTimeout.IMMEDIATELY -> "Lock as soon as you leave the app"
                        LockTimeout.SECS_15 -> "Lock after 15 seconds in the background"
                        LockTimeout.MIN_1 -> "Lock after 1 minute in the background"
                        LockTimeout.MIN_5 -> "Lock after 5 minutes in the background"
                    }
                },
                onSelect = {
                    vm.updateLockTimeout(it)
                    activeSheet = null
                },
                onDismiss = { activeSheet = null },
            )
        }

        SettingsSheet.ACTIONS -> {
            CardamomModal(
                onDismiss = { activeSheet = null },
                title = "Floating quick actions",
                subtitle = "Customise the actions shown when long-pressing a card or document",
            ) {
                listOf(
                    "delete" to ("Delete" to "Remove card or document from wallet"),
                    "edit" to ("Edit" to "Open editor directly"),
                    "share" to ("Share" to "Export image, file, or send"),
                    "pin" to ("Pin / Unpin" to "Toggle pin status on home screen"),
                    "details" to ("View details" to "Open full detail viewer"),
                ).forEach { (id, info) ->
                    val (title, sub) = info
                    val isChecked = vm.quickActions.contains(id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { vm.toggleQuickAction(id) }
                            .padding(vertical = 10.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = C.Cream)
                            Text(sub, fontSize = 13.sp, color = C.Muted)
                        }
                        AppSwitch(checked = isChecked, onChange = { vm.toggleQuickAction(id) })
                    }
                    Spacer(Modifier.height(4.dp))
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton("Done", onClick = { activeSheet = null })
                Spacer(Modifier.height(8.dp))
            }
        }

        SettingsSheet.PADDLE -> {
            val catalog = AiModelManager.catalog
            val isReady = aiStatus is AiModelStatus.Ready || vm.isAiModelReady
            val isDownloading = aiStatus is AiModelStatus.Downloading || aiStatus is AiModelStatus.Verifying
            val isError = aiStatus is AiModelStatus.Error

            CardamomModal(
                onDismiss = { activeSheet = null },
                title = "On-Device AI Engine",
                subtitle = "Transcribe photos & auto-fill dynamic fields locally",
            ) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp)) {
                    Group {
                        Row(
                            Modifier.fillMaxWidth().padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(catalog.name, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                                Text("v${catalog.version} • Open Source (${catalog.license})", color = C.Muted, fontSize = 12.sp)
                            }
                            val readyColor = if (LocalCardamomPalette.current.isDark) C.Mint else Color(0xFF1E7E45)
                            Box(
                                Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(
                                        when {
                                            isReady -> C.Mint.copy(alpha = 0.2f)
                                            isDownloading -> C.Yellow.copy(alpha = 0.2f)
                                            isError -> C.Danger.copy(alpha = 0.2f)
                                            else -> C.Outline.copy(alpha = 0.4f)
                                        }
                                    )
                                    .padding(horizontal = 10.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = when {
                                        isReady -> "Active"
                                        aiStatus is AiModelStatus.Downloading -> "${((aiStatus as AiModelStatus.Downloading).progress * 100).toInt()}%"
                                        aiStatus is AiModelStatus.Verifying -> "Verifying"
                                        isError -> "Error"
                                        else -> "Not installed"
                                    },
                                    color = when {
                                        isReady -> readyColor
                                        isDownloading -> C.Accent
                                        isError -> C.Danger
                                        else -> C.Muted
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Medium,
                                )
                            }
                        }

                        if (isDownloading) {
                            val s = aiStatus
                            if (s is AiModelStatus.Downloading) {
                                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                                    LinearProgressIndicator(
                                        progress = { s.progress },
                                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                                        color = C.Yellow,
                                        trackColor = C.Outline.copy(alpha = 0.45f),
                                    )
                                    Spacer(Modifier.height(8.dp))
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        val downloadedMb = s.downloadedBytes / (1024f * 1024f)
                                        val totalMb = s.totalBytes / (1024f * 1024f)
                                        val speedMb = s.speedBps / (1024f * 1024f)
                                        Text(String.format("%.1f MB / %.1f MB", downloadedMb, totalMb), color = C.Muted, fontSize = 12.sp)
                                        Text(String.format("%.1f MB/s", speedMb), color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                    }
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    Text(
                        "This on-device AI model powers image text transcription and dynamic field extraction (cardholder names, member IDs, expiration dates, loyalty points, tiers, and travel attributes). Everything stays private on your phone.",
                        color = C.Muted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                    )
                    Spacer(Modifier.height(20.dp))

                    if (isReady) {
                        SecondaryButton("Remove AI model (Free up 16.8 MB)", onClick = {
                            confirmDeleteAiModel = true
                        })
                    } else if (isDownloading) {
                        SecondaryButton("Cancel download", onClick = { vm.cancelAiModelDownload() })
                    } else {
                        PrimaryButton("Download AI model (16.8 MB)", onClick = { vm.downloadAiModel() })
                    }
                    Spacer(Modifier.height(8.dp))
                }
            }
        }

        SettingsSheet.ENGINE -> {
            CardamomSelectModal(
                title = "OCR Engine",
                subtitle = "Choose text recognition engine for cards and documents",
                options = AppOcrEngine.values().toList(),
                selected = vm.currentOcrEngine,
                optionLabel = { it.displayName },
                optionDescription = { it.subtitle },
                onSelect = { selectedEngine ->
                    vm.setOcrEngine(selectedEngine)
                    activeSheet = if (selectedEngine == AppOcrEngine.PADDLE && !vm.isAiModelReady) {
                        SettingsSheet.PADDLE
                    } else {
                        null
                    }
                },
                onDismiss = { activeSheet = null },
            )
        }

        SettingsSheet.PRIVACY -> {
            CardamomModal(
                onDismiss = { activeSheet = null },
                title = "Privacy Policy",
                subtitle = "Zero tracking. Local encryption. Your data stays on your phone.",
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Cardamom is designed from the ground up as a private, offline-first digital wallet and document organizer.\n\n" +
                            "1. Zero Cloud Transmission\n" +
                            "Your cards, documents, barcodes, images, and personal attributes are stored strictly on your local device. We run zero remote servers, maintain zero analytics, and collect zero telemetry.\n\n" +
                            "2. Hardware-Backed Encryption\n" +
                            "All vault data is encrypted using AES-256-GCM with keys managed by the hardware-backed Android Keystore. Encrypted records cannot be accessed outside the authenticated application context.\n\n" +
                            "3. On-Device AI & OCR\n" +
                            "All document scanning, image transcription, and barcode detection operate 100% on your device using on-device ML Kit and local models. No camera frames or images ever leave your device.\n\n" +
                            "4. Backups & Portability\n" +
                            "When you export a backup, the encrypted payload is encrypted with PBKDF2-SHA256 and AES-GCM using your custom password. You maintain total custody and sovereignty over your backup files.\n\n" +
                            "5. Data Deletion\n" +
                            "Deleting a card, document, or wiping the app permanently removes the plaintext and associated image files from your phone.",
                        color = C.Cream,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("Close", onClick = { activeSheet = null })
                }
            }
        }

        SettingsSheet.TERMS -> {
            CardamomModal(
                onDismiss = { activeSheet = null },
                title = "Terms of Service",
                subtitle = "Open source, personal wallet software.",
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Welcome to Cardamom. By using this application, you agree to the following terms:\n\n" +
                            "1. License & Ownership\n" +
                            "Cardamom is open-source software provided under the Apache 2.0 license. You are granted the right to run, inspect, and modify the application for personal and non-commercial use.\n\n" +
                            "2. Personal Custody & Device Security\n" +
                            "Cardamom is a self-custody wallet. You are solely responsible for securing your physical device, biometric authentication, and backup passwords. The developers cannot recover lost passwords or forgotten credentials.\n\n" +
                            "3. As-Is Provision\n" +
                            "The application is provided \"as is\", without warranty of any kind, express or implied. In no event shall the developers be liable for any data loss, device issues, or barcode scanning discrepancies.\n\n" +
                            "4. Offline Usage\n" +
                            "Cardamom requires no user account, subscription, or recurring payments to unlock its features.",
                        color = C.Cream,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                    )
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("Close", onClick = { activeSheet = null })
                }
            }
        }

        SettingsSheet.DONATE -> {
            DonationModal(
                onDismiss = { activeSheet = null },
                vm = vm,
            )
        }

        null -> Unit
    }

    if (confirmDeleteAiModel) {
        CardamomConfirmModal(
            onDismiss = { confirmDeleteAiModel = false },
            title = "Delete on-device AI model?",
            message = "Removing the AI model will free 16.8 MB of storage, but automatic OCR and dynamic field filling will be disabled. You will have to pre-fill all fields manually.",
            confirmText = "Delete model",
            confirmColor = C.Danger,
            onConfirm = {
                vm.deleteAiModel()
                confirmDeleteAiModel = false
                Toast.makeText(ctx, "AI model removed", Toast.LENGTH_SHORT).show()
            },
        )
    }
}

@Composable
fun BackupScreen(vm: AppViewModel, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val cards by vm.cards.collectAsState()
    val documents by vm.documents.collectAsState()
    var protect by remember { mutableStateOf(true) }
    var exportDialog by remember { mutableStateOf(false) }
    var importUri by remember { mutableStateOf<Uri?>(null) }
    var password by remember { mutableStateOf("") }
    var showPassword by remember { mutableStateOf(false) }
    var pendingPass by remember { mutableStateOf<CharArray?>(null) }

    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val pass = pendingPass
        pendingPass = null
        if (uri != null) {
            scope.launch {
                vm.busyText = "Creating backup..."
                try {
                    withContext(Dispatchers.IO) {
                        val out = ctx.contentResolver.openOutputStream(uri)
                            ?: throw IOException("Could not open destination file")
                        out.use { Backup.exportToStream(cards, documents, it, pass) }
                    }
                    vm.markBackup()
                    Toast.makeText(ctx, "Backup saved", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Couldn't save the backup", Toast.LENGTH_SHORT).show()
                } finally {
                    pass?.fill('\u0000')
                    vm.busyText = null
                }
            }
        } else {
            pass?.fill('\u0000')
        }
    }

    fun finishImport(uri: Uri, pass: CharArray?) {
        scope.launch {
            vm.busyText = "Restoring backup..."
            try {
                val existingCardIds = cards.map { it.id }.toSet()
                val existingDocIds = documents.map { it.id }.toSet()
                val result = withContext(Dispatchers.IO) {
                    val stream = ctx.contentResolver.openInputStream(uri)
                        ?: throw IOException("Could not open backup file")
                    stream.use { Backup.importFromStream(ctx, it, pass, existingCardIds, existingDocIds) }
                }
                val n = vm.importCards(result.cards)
                val m = vm.importDocuments(result.documents)
                val msg = if (result.isLegacyMetadataOnly) {
                    "Imported $n card(s) and $m document(s) (metadata only)"
                } else {
                    "Imported $n card(s), $m document(s), and ${result.restoredAssetCount} image(s)"
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
                importUri = null
            } catch (e: Exception) {
                val msg = when (e) {
                    is AEADBadTagException, is BadPaddingException -> "Wrong password or tampered backup"
                    is EOFException, is IllegalArgumentException, is org.json.JSONException, is java.util.zip.ZipException ->
                        "Invalid or corrupted backup file"
                    else -> "Couldn't read backup file"
                }
                Toast.makeText(ctx, msg, Toast.LENGTH_LONG).show()
            } finally {
                pass?.fill('\u0000')
                vm.busyText = null
            }
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val encrypted = try {
                    withContext(Dispatchers.IO) {
                        val head = ByteArray(9)
                        val read = ctx.contentResolver.openInputStream(uri)?.use { input ->
                            var total = 0
                            while (total < head.size) {
                                val r = input.read(head, total, head.size - total)
                                if (r < 0) break
                                total += r
                            }
                            total
                        } ?: throw IOException("Could not open backup file")
                        read == head.size && Backup.isEncryptedHeader(head)
                    }
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Couldn't open backup file", Toast.LENGTH_LONG).show()
                    null
                }
                if (encrypted == true) {
                    password = ""
                    showPassword = false
                    importUri = uri
                } else if (encrypted == false) {
                    finishImport(uri, null)
                }
            }
        }
    }

    val backupScroll = rememberScrollState()

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        Box(Modifier.statusBarsPadding()) {
            ScreenHeader("Backup", onBack)
        }

        Column(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalFadingEdge(backupScroll, topFade = 16.dp, bottomFade = 24.dp)
                .verticalScroll(backupScroll),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                listOf(cards.size to "Cards", documents.size to "Documents").forEach { (count, label) ->
                    Column(
                        Modifier
                            .weight(1f)
                            .surfaceCard(RoundedCornerShape(24.dp))
                            .padding(20.dp),
                    ) {
                        Text("$count", fontSize = 34.sp, fontWeight = FontWeight.SemiBold, color = C.Cream)
                        Text(label, color = C.Muted, fontSize = 14.sp)
                    }
                }
            }

            val date = if (vm.lastBackup == 0L) "never" else DateFormat.getDateInstance().format(Date(vm.lastBackup))
            Text(
                text = "Last backup: $date",
                color = C.Muted,
                fontSize = 14.sp,
                modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
            )

            ToggleRow("Protect with a password", "Encrypts the backup file", protect) { protect = it }

            Text(
                text = "Includes card and document details, attributes, card photos, logos, and document page images. Raw attached files stay on this phone.",
                color = C.Muted,
                fontSize = 13.sp,
                lineHeight = 19.sp,
                modifier = Modifier.padding(top = 12.dp, bottom = 16.dp),
            )
        }

        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 8.dp, bottom = 12.dp)) {
            PrimaryButton("Export backup file", {
                if (protect) {
                    password = ""
                    showPassword = false
                    exportDialog = true
                } else {
                    vm.external()
                    pendingPass = null
                    create.launch("cardamom-backup.cardamom")
                }
            })
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Import backup file", { vm.external(); open.launch(arrayOf("*/*")) })
        }
    }

    if (exportDialog) {
        val submitExport = {
            if (password.length >= 12) {
                pendingPass = password.toCharArray()
                exportDialog = false
                vm.external()
                create.launch("cardamom-backup.cardamom")
            }
        }
        CardamomModal(
            onDismiss = { exportDialog = false },
            title = "Set backup password",
            subtitle = "Choose a password with at least 12 characters to encrypt your backup",
        ) {
            CField(
                label = "Password",
                value = password,
                onChange = { password = it },
                keyboard = KeyboardType.Password,
                imeAction = ImeAction.Done,
                singleLine = true,
                maxLines = 1,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                            tint = C.Muted,
                        )
                    }
                },
                onImeAction = submitExport,
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "Encrypt & export",
                onClick = submitExport,
                enabled = password.length >= 12,
            )
            Spacer(Modifier.height(8.dp))
        }
    }

    importUri?.let { uri ->
        val submitImport = {
            if (password.isNotEmpty()) {
                finishImport(uri, password.toCharArray())
            }
        }
        CardamomModal(
            onDismiss = { importUri = null },
            title = "Enter backup password",
            subtitle = "This backup is password-protected. Enter the password to restore.",
        ) {
            CField(
                label = "Password",
                value = password,
                onChange = { password = it },
                keyboard = KeyboardType.Password,
                imeAction = ImeAction.Done,
                singleLine = true,
                maxLines = 1,
                visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = { showPassword = !showPassword }) {
                        Icon(
                            imageVector = if (showPassword) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showPassword) "Hide password" else "Show password",
                            tint = C.Muted,
                        )
                    }
                },
                onImeAction = submitImport,
            )
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "Unlock & import",
                onClick = submitImport,
                enabled = password.isNotEmpty(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
fun ImportAppsScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onDone: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var activeSource by remember { mutableStateOf(ExternalAppSource.AUTO) }
    var previewResult by remember { mutableStateOf<ExternalImportResult?>(null) }
    var editableItems by remember { mutableStateOf<List<ImportedCardItem>>(emptyList()) }
    var selectedIndices by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var formatPickerIndex by remember { mutableStateOf<Int?>(null) }

    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                vm.busyText = "Reading ${activeSource.title}..."
                try {
                    val fileName = Files.displayName(ctx, uri)
                    val result = withContext(Dispatchers.IO) {
                        val stream = ctx.contentResolver.openInputStream(uri)
                            ?: throw IOException("Could not open selected file")
                        stream.use { input ->
                            ExternalImporters.parseStream(
                                input = input,
                                source = activeSource,
                                fileName = fileName,
                            ) { cardId, side, bytes ->
                                val bmp = android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return@parseStream null
                                if (side == "logo") {
                                    val dest = java.io.File(Files.dir(ctx, "logos"), "custom_$cardId.png")
                                    VaultCrypto.compressEncryptedBitmap(dest, bmp, android.graphics.Bitmap.CompressFormat.PNG, 100)
                                    dest.absolutePath
                                } else {
                                    Files.saveCardSide(ctx, cardId, side, bmp)
                                }
                            }
                        }
                    }
                    if (result.items.isEmpty()) {
                        Toast.makeText(ctx, "No cards found in that file", Toast.LENGTH_LONG).show()
                    } else {
                        previewResult = result
                        editableItems = result.items
                        selectedIndices = result.items.indices.toSet()
                    }
                } catch (e: Exception) {
                    Toast.makeText(ctx, e.message ?: "Couldn't read export file", Toast.LENGTH_LONG).show()
                } finally {
                    vm.busyText = null
                }
            }
        }
    }

    val supportedSources = remember { ExternalAppSource.values().filter { it != ExternalAppSource.AUTO } }
    val sourceScroll = rememberScrollState()
    val previewScroll = rememberScrollState()

    Column(
        Modifier
            .fillMaxSize()
            .imePadding()
            .padding(horizontal = 24.dp),
    ) {
        Box(Modifier.statusBarsPadding()) {
            ScreenHeader("Import cards", onBack)
        }

        AnimatedContent(
            targetState = previewResult,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            transitionSpec = {
                (fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(220, easing = FastOutSlowInEasing)) { it / 16 }) togetherWith
                    fadeOut(tween(150))
            },
            label = "importAppsContent",
        ) { res ->
            if (res == null) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalFadingEdge(sourceScroll, topFade = 16.dp, bottomFade = 24.dp)
                        .verticalScroll(sourceScroll),
                ) {
                    Text(
                        text = "Bring your cards from another wallet app. Everything stays offline on your phone.",
                        color = C.Muted,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        modifier = Modifier.padding(bottom = 16.dp),
                    )
                    Text(
                        text = "Supported apps",
                        color = C.Muted,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
                    )
                    Group {
                        supportedSources.forEachIndexed { idx, src ->
                            if (idx > 0) Sep()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        activeSource = src
                                        vm.external()
                                        openFile.launch(arrayOf("*/*"))
                                    }
                                    .heightIn(min = 64.dp)
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(C.Accent.copy(alpha = 0.18f)),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(Icons.Default.FileDownload, contentDescription = null, tint = C.Accent, modifier = Modifier.size(18.dp))
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = src.title,
                                            color = C.Cream,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            text = src.extensions,
                                            color = C.Accent,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    Spacer(Modifier.height(2.dp))
                                    Text(
                                        text = src.instructions,
                                        color = C.Muted,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Text(
                        text = "Detected: ${res.sourceLabel} · ${editableItems.size} card(s)",
                        color = C.Cream,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (res.warnings.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(C.Yellow.copy(alpha = 0.15f))
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(Icons.Outlined.Info, contentDescription = null, tint = C.Accent, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(res.warnings.joinToString(" "), color = C.Cream, fontSize = 12.sp, lineHeight = 16.sp)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text("${selectedIndices.size} selected", color = C.Muted, fontSize = 13.sp)
                        Text(
                            text = if (selectedIndices.size == editableItems.size) "Deselect all" else "Select all",
                            color = C.Accent,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.clickable {
                                selectedIndices = if (selectedIndices.size == editableItems.size) emptySet() else editableItems.indices.toSet()
                            },
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Column(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .verticalFadingEdge(previewScroll, topFade = 16.dp, bottomFade = 24.dp)
                            .verticalScroll(previewScroll),
                    ) {
                        Group {
                            editableItems.forEachIndexed { idx, item ->
                                if (idx > 0) Sep()
                                val checked = idx in selectedIndices
                                val card = item.card
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            selectedIndices = if (checked) selectedIndices - idx else selectedIndices + idx
                                        }
                                        .heightIn(min = 64.dp)
                                        .padding(horizontal = 14.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(22.dp)
                                            .clip(CircleShape)
                                            .background(if (checked) C.Yellow else C.Bg)
                                            .border(1.5.dp, if (checked) C.Yellow else C.Outline, CircleShape),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (checked) {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = C.Ink, modifier = Modifier.size(14.dp))
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = card.name,
                                            color = C.Cream,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (card.code.isNotBlank()) {
                                            Text(
                                                text = card.code,
                                                color = C.Muted,
                                                fontSize = 13.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(8.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (item.needsFormatCheck) C.Yellow.copy(alpha = 0.24f) else C.Bg)
                                            .clickable { formatPickerIndex = idx }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = card.format.label,
                                            color = if (item.needsFormatCheck) C.Accent else C.Cream,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                }
                            }
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }
        }

        AnimatedContent(
            targetState = previewResult != null,
            modifier = Modifier.fillMaxWidth().navigationBarsPadding().padding(top = 8.dp, bottom = 12.dp),
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "importAppsActions",
        ) { hasPreview ->
            if (!hasPreview) {
                PrimaryButton("Auto-detect and pick file", onClick = {
                    activeSource = ExternalAppSource.AUTO
                    vm.external()
                    openFile.launch(arrayOf("*/*"))
                })
            } else {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Pick another", onClick = {
                        previewResult = null
                        editableItems = emptyList()
                        selectedIndices = emptySet()
                    }, modifier = Modifier.weight(1f))
                    PrimaryButton(
                        text = "Import ${selectedIndices.size}",
                        enabled = selectedIndices.isNotEmpty(),
                        onClick = {
                            val toImport = editableItems
                                .filterIndexed { idx, _ -> idx in selectedIndices }
                                .map { it.card }
                            val count = vm.importCards(toImport)
                            Toast.makeText(ctx, "Imported $count card(s)", Toast.LENGTH_LONG).show()
                            onDone()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }

    formatPickerIndex?.let { idx ->
        val target = editableItems.getOrNull(idx)
        if (target != null) {
            CardamomSelectModal(
                title = "Barcode format for ${target.card.name}",
                options = CodeFormat.values().toList(),
                selected = target.card.format,
                optionLabel = { it.label },
                onSelect = { fmt ->
                    val updated = editableItems.toMutableList()
                    updated[idx] = target.copy(
                        card = target.card.copy(format = fmt),
                        needsFormatCheck = false,
                    )
                    editableItems = updated
                    formatPickerIndex = null
                },
                onDismiss = { formatPickerIndex = null },
            )
        }
    }
}
