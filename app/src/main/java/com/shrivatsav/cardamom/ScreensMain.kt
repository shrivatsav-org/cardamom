package com.shrivatsav.cardamom

import java.io.File
import androidx.core.content.FileProvider
import android.content.Intent
import android.graphics.Bitmap
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.core.Camera
import androidx.camera.view.PreviewView
import androidx.compose.foundation.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CreditCard
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.launch
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.LifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

// ---------------- Wallet ----------------

@Composable
private fun PinnedHeaderRow(onUnpin: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Default.PushPin,
                contentDescription = "Pinned",
                tint = C.Accent,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(6.dp))
            Text("Pinned", color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .surfaceCard(RoundedCornerShape(12.dp))
                .clickable(onClick = onUnpin)
                .padding(horizontal = 10.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text("Unpin", color = C.Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun WalletEmptyState(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    val emptyScroll = rememberScrollState()
    Column(
        Modifier
            .fillMaxSize()
            .verticalFadingEdge(emptyScroll, topFade = 16.dp, bottomFade = 24.dp)
            .verticalScroll(emptyScroll)
            .padding(bottom = 120.dp, start = 24.dp, end = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(56.dp).surfaceCard(CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = C.Muted, modifier = Modifier.size(26.dp))
        }
        Spacer(Modifier.height(16.dp))
        Text(title, fontSize = 21.sp, fontWeight = FontWeight.SemiBold)
        Text(
            subtitle,
            color = C.Muted,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
            lineHeight = 20.sp,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Box(
                Modifier
                    .surfaceCard(RoundedCornerShape(20.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 16.dp, vertical = 9.dp),
            ) {
                Text(actionLabel, color = C.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun WalletScreen(
    vm: AppViewModel,
    onAddCard: () -> Unit,
    onAddManualCard: () -> Unit = {},
    onImportApps: () -> Unit = {},
    onAddDocument: () -> Unit,
    onOpenCard: (String) -> Unit,
    onOpenDoc: (String) -> Unit,
    onEditCard: (String) -> Unit = {},
    onShareCard: (String) -> Unit = {},
    onEditDoc: (String) -> Unit = {},
    onSettings: () -> Unit,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val focusManager = LocalFocusManager.current
    val snackbarHostState = remember { SnackbarHostState() }
    val snackbarScope = rememberCoroutineScope()
    val cards by vm.cards.collectAsState()
    val documents by vm.documents.collectAsState()
    val selectedTab = vm.homeTab
    var q by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var expandedCardId by remember { mutableStateOf<String?>(null) }
    var expandedDocId by remember { mutableStateOf<String?>(null) }
    var activeCardToolbar by remember { mutableStateOf<WalletCard?>(null) }
    var cardToDelete by remember { mutableStateOf<WalletCard?>(null) }
    var activeDocToolbar by remember { mutableStateOf<WalletDocument?>(null) }
    var docToDelete by remember { mutableStateOf<WalletDocument?>(null) }
    var showAddCardSheet by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        vm.checkPeriodicSupportPrompt()
    }

    val pinnedCard = remember(cards, vm.pinnedCardId) {
        cards.firstOrNull { it.id == vm.pinnedCardId }
    }
    val otherCards = remember(cards, q, vm.pinnedCardId) {
        cards
            .filter { it.id != vm.pinnedCardId }
            .sortedByDescending { it.createdAt }
            .filter {
                q.isBlank() || it.name.contains(q, true) || it.category.contains(q, true) || it.issuer.contains(q, true)
            }
    }

    val pinnedDoc = remember(documents, vm.pinnedDocId) {
        documents.firstOrNull { it.id == vm.pinnedDocId }
    }
    val otherDocs = remember(documents, q, vm.pinnedDocId) {
        documents
            .filter { it.id != vm.pinnedDocId }
            .sortedByDescending { it.createdAt }
            .filter {
                q.isBlank() || it.title.contains(q, true) || it.docType.contains(q, true) || it.issuer.contains(q, true)
            }
    }

    Box(Modifier.fillMaxSize()) {
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("Wallet", fontSize = 36.sp, fontWeight = FontWeight.Bold)
                CircleIcon(Icons.Default.Settings, "Settings", onClick = onSettings)
            }

            // Two tabs: Cards and Documents
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp, bottom = 4.dp)
                    .surfaceCard(RoundedCornerShape(28.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Choice(
                    text = "Cards",
                    selected = selectedTab == 0,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.homeTab = 0 },
                )
                Choice(
                    text = "Documents",
                    selected = selectedTab == 1,
                    modifier = Modifier.weight(1f),
                    onClick = { vm.homeTab = 1 },
                )
            }

            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 14.dp)
                    .height(50.dp)
                    .surfaceCard(RoundedCornerShape(25.dp))
                    .then(if (searchFocused) Modifier.border(1.5.dp, C.Yellow, RoundedCornerShape(25.dp)) else Modifier)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, "Search", tint = if (searchFocused) C.Accent else C.Muted)
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = q,
                    onValueChange = { q = it },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { focusManager.clearFocus() }),
                    textStyle = TextStyle(color = C.Cream, fontSize = 16.sp, fontFamily = GoogleSansFlexFamily),
                    cursorBrush = SolidColor(C.Yellow),
                    modifier = Modifier
                        .weight(1f)
                        .onFocusChanged { searchFocused = it.isFocused }
                        .semantics { contentDescription = if (selectedTab == 0) "Search cards" else "Search documents" },
                    decorationBox = { inner ->
                        if (q.isEmpty()) Text(if (selectedTab == 0) "Search cards" else "Search documents", color = C.Muted, fontSize = 16.sp)
                        inner()
                    },
                )
                if (q.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .clickable { q = "" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Default.Close, "Clear search", tint = C.Muted, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Animated tab transition: directional slide + fade between
            // Cards (0) and Documents (1), matching the tap direction.
            AnimatedContent(
                targetState = selectedTab,
                transitionSpec = {
                    val direction = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(
                        initialOffsetX = { fullWidth -> fullWidth / 2 * direction },
                        animationSpec = tween(280, easing = FastOutSlowInEasing),
                    ) + fadeIn(tween(200))) togetherWith
                        (slideOutHorizontally(
                            targetOffsetX = { fullWidth -> -fullWidth / 2 * direction },
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                        ) + fadeOut(tween(140)))
                },
                label = "walletTab",
            ) { tab ->
            if (tab == 0) {
                val pinnedMatches = pinnedCard != null && (q.isBlank() || pinnedCard.name.contains(q, true) || pinnedCard.category.contains(q, true) || pinnedCard.issuer.contains(q, true))
                if (cards.isEmpty()) {
                    WalletEmptyState(
                        icon = Icons.Default.CreditCard,
                        title = "No cards yet",
                        subtitle = "Tap + Add card below to scan or import your first one.",
                    )
                } else if (q.isNotBlank() && otherCards.isEmpty() && !pinnedMatches) {
                    WalletEmptyState(
                        icon = Icons.Default.Search,
                        title = "No matches",
                        subtitle = "No cards match \"$q\".",
                        actionLabel = "Clear search",
                        onAction = { q = "" },
                    )
                } else {
                    val cardsListState = rememberLazyListState()
                    LazyColumn(
                        state = cardsListState,
                        modifier = Modifier.verticalFadingEdge(cardsListState, topFade = 18.dp, bottomFade = 0.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 112.dp + navBarBottom),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (pinnedCard != null && (q.isBlank() || pinnedCard.name.contains(q, true) || pinnedCard.category.contains(q, true) || pinnedCard.issuer.contains(q, true))) {
                            item(key = "pinned_${pinnedCard.id}") {
                                Column(modifier = Modifier.fillMaxWidth().animateItem().padding(bottom = 2.dp)) {
                                    PinnedHeaderRow(onUnpin = { vm.togglePinCard(pinnedCard.id) })
                                    val pinnedCardExpanded = if (vm.keepPinnedExpanded) true else (expandedCardId == pinnedCard.id)
                                    CardTile(
                                        card = pinnedCard,
                                        expanded = pinnedCardExpanded,
                                        art = vm.illustrations,
                                        onClick = {
                                            if (vm.keepPinnedExpanded) onOpenCard(pinnedCard.id)
                                            else {
                                                if (pinnedCardExpanded) onOpenCard(pinnedCard.id) else expandedCardId = pinnedCard.id
                                            }
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            activeCardToolbar = pinnedCard
                                        },
                                    )
                                }
                            }
                        }
                        items(otherCards, key = { it.id }) { c ->
                            val open = expandedCardId == c.id
                            CardTile(
                                card = c,
                                expanded = open,
                                art = vm.illustrations,
                                modifier = Modifier.animateItem(),
                                onClick = {
                                    if (open) onOpenCard(c.id) else expandedCardId = c.id
                                },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    activeCardToolbar = c
                                },
                            )
                        }
                    }
                }
            } else {
                val pinnedDocMatches = pinnedDoc != null && (q.isBlank() || pinnedDoc.title.contains(q, true) || pinnedDoc.docType.contains(q, true) || pinnedDoc.issuer.contains(q, true))
                if (documents.isEmpty()) {
                    WalletEmptyState(
                        icon = Icons.Default.Description,
                        title = "No documents yet",
                        subtitle = "Tap + Add document below to scan or import an ID, certificate, or receipt.",
                    )
                } else if (q.isNotBlank() && otherDocs.isEmpty() && !pinnedDocMatches) {
                    WalletEmptyState(
                        icon = Icons.Default.Search,
                        title = "No matches",
                        subtitle = "No documents match \"$q\".",
                        actionLabel = "Clear search",
                        onAction = { q = "" },
                    )
                } else {
                    val docsListState = rememberLazyListState()
                    LazyColumn(
                        state = docsListState,
                        modifier = Modifier.verticalFadingEdge(docsListState, topFade = 18.dp, bottomFade = 0.dp),
                        contentPadding = PaddingValues(top = 4.dp, bottom = 112.dp + navBarBottom),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (pinnedDoc != null && (q.isBlank() || pinnedDoc.title.contains(q, true) || pinnedDoc.docType.contains(q, true) || pinnedDoc.issuer.contains(q, true))) {
                            item(key = "pinned_doc_${pinnedDoc.id}") {
                                Column(modifier = Modifier.fillMaxWidth().animateItem().padding(bottom = 2.dp)) {
                                    PinnedHeaderRow(onUnpin = { vm.togglePinDoc(pinnedDoc.id) })
                                    val pinnedDocExpanded = if (vm.keepPinnedExpanded) true else (expandedDocId == pinnedDoc.id)
                                    DocumentTile(
                                        doc = pinnedDoc,
                                        expanded = pinnedDocExpanded,
                                        onToggleExpand = {
                                            if (vm.keepPinnedExpanded) onOpenDoc(pinnedDoc.id)
                                            else expandedDocId = if (pinnedDocExpanded) null else pinnedDoc.id
                                        },
                                        onViewDetails = { onOpenDoc(pinnedDoc.id) },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            activeDocToolbar = pinnedDoc
                                        },
                                    )
                                }
                            }
                        }
                        items(otherDocs, key = { it.id }) { d ->
                            val open = expandedDocId == d.id
                            DocumentTile(
                                doc = d,
                                expanded = open,
                                modifier = Modifier.animateItem(),
                                onToggleExpand = { expandedDocId = if (open) null else d.id },
                                onViewDetails = { onOpenDoc(d.id) },
                                onLongClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    activeDocToolbar = d
                                },
                            )
                        }
                    }
                }
            }
            } // end AnimatedContent (wallet tab)
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, C.Bg.copy(alpha = 0.92f), C.Bg)
                    )
                )
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 20.dp),
        ) {
            PrimaryButton(
                text = if (selectedTab == 0) "+ Add card" else "+ Add document",
                onClick = {
                    if (selectedTab == 0) showAddCardSheet = true else onAddDocument()
                },
            )
        }

        if (showAddCardSheet) {
            CardamomModal(
                onDismiss = { showAddCardSheet = false },
                title = "Add a card",
                subtitle = "Enter details manually, scan a barcode, or import from another wallet app",
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    AddCardOptionRow(
                        icon = Icons.Default.Edit,
                        title = "Enter manually",
                        subtitle = "Type card name, optional code or extract from a photo",
                        onClick = {
                            showAddCardSheet = false
                            onAddManualCard()
                        },
                    )
                    AddCardOptionRow(
                        icon = Icons.Default.QrCodeScanner,
                        title = "Scan card or barcode",
                        subtitle = "Use camera or pick an image / PDF",
                        onClick = {
                            showAddCardSheet = false
                            onAddCard()
                        },
                    )
                    AddCardOptionRow(
                        icon = Icons.Default.FileDownload,
                        title = "Import from another app",
                        subtitle = "Catima, zCard, .pkpass, Voucher Vault, CSV/JSON",
                        onClick = {
                            showAddCardSheet = false
                            onImportApps()
                        },
                    )
                }
                Spacer(Modifier.height(8.dp))
            }
        }

        if (activeCardToolbar != null) {
            val targetCard = activeCardToolbar!!
            ItemPreviewToolbarModal(
                onDismiss = { activeCardToolbar = null },
                actions = vm.quickActions,
                isPinned = (vm.pinnedCardId == targetCard.id) || targetCard.isPinned,
                onAction = { actionId ->
                    when (actionId) {
                        "delete" -> {
                            cardToDelete = targetCard
                            activeCardToolbar = null
                        }
                        "edit" -> onEditCard(targetCard.id)
                        "share" -> onShareCard(targetCard.id)
                        "pin" -> vm.togglePinCard(targetCard.id)
                        "details" -> onOpenCard(targetCard.id)
                    }
                },
            ) {
                CardTile(
                    card = targetCard,
                    expanded = true,
                    art = vm.illustrations,
                )
            }
        }

        if (cardToDelete != null) {
            val c = cardToDelete!!
            CardamomConfirmModal(
                title = "Delete this card?",
                message = "This card, its barcode, and any stored photos or files will be removed. You can undo right after deleting.",
                confirmText = "Delete card",
                confirmColor = C.Danger,
                onConfirm = {
                    val id = c.id
                    cardToDelete = null
                    vm.delete(id)
                    snackbarScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val res = snackbarHostState.showSnackbar("Card deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
                        if (res == SnackbarResult.ActionPerformed) vm.undoDeleteCard()
                    }
                },
                onDismiss = { cardToDelete = null },
            )
        }

        if (activeDocToolbar != null) {
            val targetDoc = activeDocToolbar!!
            ItemPreviewToolbarModal(
                onDismiss = { activeDocToolbar = null },
                actions = vm.quickActions,
                isPinned = (vm.pinnedDocId == targetDoc.id) || targetDoc.isPinned,
                onAction = { actionId ->
                    when (actionId) {
                        "delete" -> {
                            docToDelete = targetDoc
                            activeDocToolbar = null
                        }
                        "edit" -> onEditDoc(targetDoc.id)
                        "share" -> {
                            vm.external()
                            Share.sendDocument(ctx, targetDoc)
                        }
                        "pin" -> vm.togglePinDoc(targetDoc.id)
                        "details" -> onOpenDoc(targetDoc.id)
                    }
                },
            ) {
                DocumentTile(
                    doc = targetDoc,
                    expanded = true,
                    onToggleExpand = {},
                    onViewDetails = { onOpenDoc(targetDoc.id) },
                )
            }
        }

        if (docToDelete != null) {
            val d = docToDelete!!
            CardamomConfirmModal(
                title = "Delete this document?",
                message = "This document and all its stored pages will be removed. You can undo right after deleting.",
                confirmText = "Delete document",
                confirmColor = C.Danger,
                onConfirm = {
                    val id = d.id
                    docToDelete = null
                    vm.deleteDoc(id)
                    snackbarScope.launch {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        val res = snackbarHostState.showSnackbar("Document deleted", actionLabel = "Undo", duration = SnackbarDuration.Short)
                        if (res == SnackbarResult.ActionPerformed) vm.undoDeleteDoc()
                    }
                },
                onDismiss = { docToDelete = null },
            )
        }

        CardamomSnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp, start = 24.dp, end = 24.dp)
        )
    }
}

// ---------------- Scan ----------------

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
fun CameraPreview(
    onPreviewViewReady: (PreviewView) -> Unit,
    onBarcodeDetected: ((String, Int) -> Unit)? = null,
    onCameraReady: ((Camera) -> Unit)? = null,
    enableBarcodeAnalysis: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val ctx = LocalContext.current
    val owner = ctx.findActivity() as LifecycleOwner
    val previewView = remember {
        PreviewView(ctx).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    LaunchedEffect(previewView) { onPreviewViewReady(previewView) }

    DisposableEffect(enableBarcodeAnalysis) {
        val future = ProcessCameraProvider.getInstance(ctx)
        val executor = Executors.newSingleThreadExecutor()
        val scanner = if (enableBarcodeAnalysis) BarcodeScanning.getClient() else null
        var provider: ProcessCameraProvider? = null
        future.addListener({
            val p = future.get()
            provider = p
            val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
            p.unbindAll()
            val camera = if (enableBarcodeAnalysis && scanner != null) {
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                analysis.setAnalyzer(executor) { proxy ->
                    val media = proxy.image
                    if (media == null) {
                        proxy.close()
                        return@setAnalyzer
                    }
                    val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                    scanner.process(input)
                        .addOnSuccessListener { codes ->
                            val hit = codes.firstOrNull { !it.rawValue.isNullOrEmpty() }
                            if (hit != null) onBarcodeDetected?.invoke(hit.rawValue!!, hit.format)
                        }
                        .addOnCompleteListener { proxy.close() }
                }
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
            } else {
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_BACK_CAMERA, preview)
            }
            onCameraReady?.invoke(camera)
        }, ContextCompat.getMainExecutor(ctx))
        onDispose {
            provider?.unbindAll()
            executor.shutdown()
            scanner?.close()
        }
    }
    AndroidView(factory = { previewView }, modifier = modifier)
}

private data class ScannerFrameRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val containerWidth: Float,
    val containerHeight: Float,
) {
    val leftFrac: Float get() = if (containerWidth > 0f) left / containerWidth else 0f
    val topFrac: Float get() = if (containerHeight > 0f) top / containerHeight else 0f
    val widthFrac: Float get() = if (containerWidth > 0f) width / containerWidth else 1f
    val heightFrac: Float get() = if (containerHeight > 0f) height / containerHeight else 1f
}

private fun computeScannerFrameRect(
    containerWidthPx: Float,
    containerHeightPx: Float,
    density: Float,
    isDocument: Boolean,
    isLandscape: Boolean,
): ScannerFrameRect {
    if (containerWidthPx <= 0f || containerHeightPx <= 0f) {
        return ScannerFrameRect(0f, 0f, 0f, 0f, 1f, 1f)
    }
    val sidePad = 24f * density
    val topPad = 22f * density
    val bottomLabelReserve = 46f * density
    val availW = (containerWidthPx - 2f * sidePad).coerceAtLeast(10f)
    val availH = (containerHeightPx - topPad - bottomLabelReserve).coerceAtLeast(10f)

    val targetAspect = if (isDocument) {
        if (isLandscape) 1.35f else (1f / 1.35f)
    } else {
        if (isLandscape) 1.586f else (1f / 1.586f)
    }

    val frameW: Float
    val frameH: Float
    if (availW / availH > targetAspect) {
        frameH = availH
        frameW = frameH * targetAspect
    } else {
        frameW = availW
        frameH = frameW / targetAspect
    }
    val left = (containerWidthPx - frameW) / 2f
    val top = topPad + (availH - frameH) / 2f
    return ScannerFrameRect(
        left = left,
        top = top,
        width = frameW,
        height = frameH,
        containerWidth = containerWidthPx,
        containerHeight = containerHeightPx,
    )
}

@Composable
fun CardFrameOverlay(
    step: Int,
    liveCode: String?,
    isDocument: Boolean = false,
    isPortraitCard: Boolean = false,
    isLandscapeDoc: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val isLandscape = if (isDocument) isLandscapeDoc else !isPortraitCard
    val isDetected = !isDocument && liveCode != null
    val bracketColor = if (isDetected) C.Mint else Color.White

    BoxWithConstraints(modifier = modifier) {
        val targetRect = computeScannerFrameRect(
            containerWidthPx = constraints.maxWidth.toFloat(),
            containerHeightPx = constraints.maxHeight.toFloat(),
            density = density.density,
            isDocument = isDocument,
            isLandscape = isLandscape,
        )
        val animLeft by animateFloatAsState(
            targetValue = targetRect.left,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "frameLeft",
        )
        val animTop by animateFloatAsState(
            targetValue = targetRect.top,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "frameTop",
        )
        val animWidth by animateFloatAsState(
            targetValue = targetRect.width,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "frameWidth",
        )
        val animHeight by animateFloatAsState(
            targetValue = targetRect.height,
            animationSpec = tween(200, easing = FastOutSlowInEasing),
            label = "frameHeight",
        )

        Canvas(Modifier.fillMaxSize()) {
            val left = animLeft
            val top = animTop
            val cw = animWidth
            val ch = animHeight
            val right = left + cw
            val bottom = top + ch
            val cornerR = minOf(14.dp.toPx(), minOf(cw, ch) * 0.14f)
            val armLen = minOf(20.dp.toPx(), minOf(cw, ch) * 0.20f)

            val frameRect = Rect(left, top, right, bottom)
            val fullRect = Rect(0f, 0f, size.width, size.height)
            val scrimPath = Path().apply {
                addRect(fullRect)
                addRoundRect(RoundRect(frameRect, CornerRadius(cornerR, cornerR)))
                fillType = PathFillType.EvenOdd
            }
            drawPath(scrimPath, Color.Black.copy(alpha = 0.36f))

            val bracketStroke = Stroke(
                width = 3.5.dp.toPx(),
                cap = StrokeCap.Round,
                join = StrokeJoin.Round,
            )

            // Top-Left rounded corner bracket
            val tl = Path().apply {
                moveTo(left, top + cornerR + armLen)
                lineTo(left, top + cornerR)
                quadraticTo(left, top, left + cornerR, top)
                lineTo(left + cornerR + armLen, top)
            }
            drawPath(tl, bracketColor, style = bracketStroke)

            // Top-Right rounded corner bracket
            val tr = Path().apply {
                moveTo(right - cornerR - armLen, top)
                lineTo(right - cornerR, top)
                quadraticTo(right, top, right, top + cornerR)
                lineTo(right, top + cornerR + armLen)
            }
            drawPath(tr, bracketColor, style = bracketStroke)

            // Bottom-Left rounded corner bracket
            val bl = Path().apply {
                moveTo(left, bottom - cornerR - armLen)
                lineTo(left, bottom - cornerR)
                quadraticTo(left, bottom, left + cornerR, bottom)
                lineTo(left + cornerR + armLen, bottom)
            }
            drawPath(bl, bracketColor, style = bracketStroke)

            // Bottom-Right rounded corner bracket
            val br = Path().apply {
                moveTo(right - cornerR - armLen, bottom)
                lineTo(right - cornerR, bottom)
                quadraticTo(right, bottom, right, bottom - cornerR)
                lineTo(right, bottom - cornerR - armLen)
            }
            drawPath(br, bracketColor, style = bracketStroke)
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(46.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = when {
                    isDetected -> "Barcode detected"
                    isDocument -> "Fit the page inside the frame"
                    step == 1 -> "Fit the front of card inside the frame"
                    else -> "Fit the back of card inside the frame"
                },
                color = if (isDetected) C.Mint else Color.White.copy(alpha = 0.92f),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun OrientationTogglePill(
    isPortrait: Boolean,
    onSelectPortrait: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalCardamomPalette.current.isDark
    val activeBg = if (isDark) Color(0xFFFBF3E4) else Color(0xFF1A1917)
    val activeTint = if (isDark) Color(0xFF161616) else Color(0xFFFBF3E4)
    val inactiveTint = C.Muted

    Row(
        modifier = modifier
            .surfaceCard(CircleShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OrientationPillOption(
            selected = isPortrait,
            isPortraitIcon = true,
            desc = "Portrait orientation",
            activeBg = activeBg,
            activeTint = activeTint,
            inactiveTint = inactiveTint,
            onClick = { onSelectPortrait(true) },
        )
        OrientationPillOption(
            selected = !isPortrait,
            isPortraitIcon = false,
            desc = "Landscape orientation",
            activeBg = activeBg,
            activeTint = activeTint,
            inactiveTint = inactiveTint,
            onClick = { onSelectPortrait(false) },
        )
    }
}

@Composable
private fun OrientationPillOption(
    selected: Boolean,
    isPortraitIcon: Boolean,
    desc: String,
    activeBg: Color,
    activeTint: Color,
    inactiveTint: Color,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        targetValue = if (selected) activeBg else Color.Transparent,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "orientBg",
    )
    val tint by animateColorAsState(
        targetValue = if (selected) activeTint else inactiveTint,
        animationSpec = tween(220, easing = FastOutSlowInEasing),
        label = "orientTint",
    )
    Box(
        modifier = Modifier
            .size(width = 48.dp, height = 34.dp)
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick)
            .semantics { contentDescription = desc },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(
            modifier = if (isPortraitIcon) Modifier.size(width = 13.dp, height = 17.dp)
            else Modifier.size(width = 17.dp, height = 13.dp)
        ) {
            drawRoundRect(
                color = tint,
                cornerRadius = CornerRadius(2.5.dp.toPx(), 2.5.dp.toPx()),
                style = Stroke(width = 1.8.dp.toPx()),
            )
        }
    }
}

@Composable
private fun ScannerShutterButton(
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val isDark = LocalCardamomPalette.current.isDark
    val ringColor = if (isDark) Color(0xFFFBF3E4) else Color(0xFF1A1917)
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.92f else 1f,
        animationSpec = tween(100, easing = FastOutSlowInEasing),
        label = "shutterScale",
    )

    Box(
        modifier = modifier
            .size(74.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.45f
            }
            .clip(CircleShape)
            .border(3.dp, ringColor, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            )
            .semantics { contentDescription = "Capture" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(60.dp)
                .clip(CircleShape)
                .background(ringColor)
        )
    }
}

@Composable
fun ScanScreen(
    vm: AppViewModel,
    isDocument: Boolean = false,
    onBack: () -> Unit,
    onCode: () -> Unit,
    onImported: () -> Unit,
) {
    val ctx = LocalContext.current
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val scanScope = rememberCoroutineScope()
    var granted by remember { mutableStateOf(ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) perm.launch(Manifest.permission.CAMERA) }
    val photo = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> if (uri != null) vm.importUri(uri, isDocument = isDocument, onDone = onImported) }
    val file = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) vm.importUri(uri, isDocument = isDocument, onDone = onImported) }
    val docPages = remember { mutableStateListOf<Bitmap>() }
    val multiPhoto = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (!uris.isNullOrEmpty()) {
            if (isDocument) {
                vm.importDocumentUris(uris, onDone = onImported)
            } else {
                uris.firstOrNull()?.let { vm.importUri(it, isDocument = false, onDone = onImported) }
            }
        }
    }
    var step by remember { mutableStateOf(1) }
    var frontBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var liveCode by remember { mutableStateOf<String?>(null) }
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var cameraRef by remember { mutableStateOf<Camera?>(null) }
    var torchOn by remember { mutableStateOf(false) }
    var isCapturing by remember { mutableStateOf(false) }
    var isPortraitCard by remember { mutableStateOf(false) }
    var isLandscapeDoc by remember { mutableStateOf(false) }
    var captureFlashAlpha by remember { mutableStateOf(0f) }
    var lastCapturedPage by remember { mutableStateOf<Int?>(null) }

    BackHandler(enabled = !isDocument && step == 2) {
        step = 1
        liveCode = null
    }

    fun cropCardFrame(): Bitmap? {
        val pv = previewViewRef ?: return null
        if (pv.width <= 0 || pv.height <= 0) return null
        val full = pv.bitmap ?: return null
        if (full.width <= 0 || full.height <= 0) return null
        val isLandscape = if (isDocument) isLandscapeDoc else !isPortraitCard
        val rect = computeScannerFrameRect(
            containerWidthPx = pv.width.toFloat(),
            containerHeightPx = pv.height.toFloat(),
            density = density.density,
            isDocument = isDocument,
            isLandscape = isLandscape,
        )
        val left = (rect.leftFrac * full.width).toInt().coerceIn(0, full.width - 1)
        val top = (rect.topFrac * full.height).toInt().coerceIn(0, full.height - 1)
        val targetW = (rect.widthFrac * full.width).toInt().coerceIn(1, full.width - left)
        val targetH = (rect.heightFrac * full.height).toInt().coerceIn(1, full.height - top)
        return Bitmap.createBitmap(full, left, top, targetW, targetH)
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp)) {
        // Top bar: Back | Title | Flashlight
        Row(
            Modifier.fillMaxWidth().height(56.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CircleIcon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Back", onClick = {
                if (!isDocument && step == 2) {
                    step = 1
                    liveCode = null
                } else {
                    onBack()
                }
            })
            Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = if (isDocument) "Document" else "Card",
                    fontSize = 19.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = C.Cream,
                )
                if (!isDocument) {
                    Text(
                        text = buildAnnotatedString {
                            withStyle(SpanStyle(color = C.Accent, fontWeight = FontWeight.SemiBold)) {
                                append(if (step == 1) "Step 1 of 2" else "Step 2 of 2")
                            }
                            withStyle(SpanStyle(color = C.Muted)) {
                                append(if (step == 1) " · Front" else " · Back")
                            }
                        },
                        fontSize = 12.sp,
                    )
                }
            }
            CircleIcon(
                if (torchOn) Icons.Default.FlashOn else Icons.Default.FlashOff,
                "Flashlight",
                onClick = {
                    torchOn = !torchOn
                    cameraRef?.cameraControl?.enableTorch(torchOn)
                },
            )
        }

        Spacer(Modifier.height(6.dp))

        // Portrait / Landscape orientation pill
        Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            OrientationTogglePill(
                isPortrait = if (isDocument) !isLandscapeDoc else isPortraitCard,
                onSelectPortrait = { wantPortrait ->
                    if (isDocument) {
                        isLandscapeDoc = !wantPortrait
                    } else {
                        isPortraitCard = wantPortrait
                    }
                },
            )
        }

        Spacer(Modifier.height(14.dp))

        // Camera viewfinder frame — camera only renders inside this rounded frame
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .then(
                    if (granted) {
                        Modifier.clip(RoundedCornerShape(26.dp)).background(Color.Black)
                    } else {
                        Modifier.surfaceCard(RoundedCornerShape(26.dp))
                    }
                )
        ) {
            if (granted) {
                CameraPreview(
                    onPreviewViewReady = { previewViewRef = it },
                    onBarcodeDetected = { code, format ->
                        if (liveCode == null) haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        liveCode = "${CodeFormat.fromMl(format).label}: $code"
                    },
                    onCameraReady = { cameraRef = it },
                    enableBarcodeAnalysis = !isDocument,
                    modifier = Modifier.fillMaxSize(),
                )
                CardFrameOverlay(
                    step = step,
                    liveCode = liveCode,
                    isDocument = isDocument,
                    isPortraitCard = isPortraitCard,
                    isLandscapeDoc = isLandscapeDoc,
                    modifier = Modifier.fillMaxSize(),
                )
                if (captureFlashAlpha > 0.01f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.White.copy(alpha = captureFlashAlpha))
                    )
                }
                androidx.compose.animation.AnimatedVisibility(
                    visible = lastCapturedPage != null && isDocument,
                    enter = fadeIn() + slideInVertically { it / 2 },
                    exit = fadeOut() + slideOutVertically { it / 2 },
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 50.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(C.Mint)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Check, contentDescription = null, tint = C.StaticInk, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(
                            "Page $lastCapturedPage captured",
                            color = C.StaticInk,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            } else {
                val permScroll = rememberScrollState()
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalFadingEdge(permScroll, topFade = 14.dp, bottomFade = 14.dp)
                        .verticalScroll(permScroll)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text("Camera access is needed to scan", textAlign = TextAlign.Center, fontSize = 17.sp)
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton("Allow camera", { perm.launch(Manifest.permission.CAMERA) })
                }
            }
        }

        // Captured-pages thumbnail filmstrip (Document mode)
        AnimatedVisibility(visible = isDocument && docPages.isNotEmpty()) {
            Column(Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(12.dp))
                val stripState = rememberLazyListState()
                androidx.compose.foundation.lazy.LazyRow(
                    state = stripState,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    contentPadding = PaddingValues(horizontal = 2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(78.dp)
                        .horizontalFadingEdge(stripState, startFade = 14.dp, endFade = 18.dp),
                ) {
                    itemsIndexed(docPages, key = { _, bmp -> System.identityHashCode(bmp) }) { index, bmp ->
                        Box(modifier = Modifier.size(width = 64.dp, height = 76.dp)) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomStart)
                                    .size(width = 58.dp, height = 70.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(C.Surface),
                            ) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Captured page ${index + 1}",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop,
                                )
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(26.dp)
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                                            )
                                        )
                                )
                                Text(
                                    text = "${index + 1}",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(start = 6.dp, bottom = 4.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFF1E1E1E))
                                    .clickable { docPages.removeAt(index) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Delete page ${index + 1}",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp),
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Bottom control bar: Gallery | Shutter | Done / File / Skip
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
        ) {
            // Left: Gallery picker
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .size(52.dp)
                    .surfaceCard(CircleShape)
                    .clickable {
                        vm.external()
                        if (isDocument) {
                            multiPhoto.launch("image/*")
                        } else {
                            photo.launch("image/*")
                        }
                    }
                    .semantics { contentDescription = "Pick from gallery" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Default.Image,
                    contentDescription = null,
                    tint = C.Cream,
                    modifier = Modifier.size(22.dp),
                )
            }

            // Center: Shutter button
            ScannerShutterButton(
                enabled = granted && !isCapturing,
                onClick = {
                    if (isDocument) {
                        isCapturing = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val b = cropCardFrame()
                        if (b != null) {
                            docPages.add(b)
                            lastCapturedPage = docPages.size
                            captureFlashAlpha = 0.85f
                            scanScope.launch {
                                kotlinx.coroutines.delay(90)
                                captureFlashAlpha = 0f
                                kotlinx.coroutines.delay(1100)
                                lastCapturedPage = null
                            }
                        }
                        isCapturing = false
                    } else if (step == 1) {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val b = cropCardFrame()
                        if (b != null) {
                            frontBitmap = b
                            step = 2
                            liveCode = null
                            captureFlashAlpha = 0.7f
                            scanScope.launch {
                                kotlinx.coroutines.delay(90)
                                captureFlashAlpha = 0f
                            }
                        }
                    } else {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val back = cropCardFrame()
                        frontBitmap?.let { f ->
                            vm.importTwoWay(f, back, isDocument = false, onDone = onImported)
                        }
                    }
                },
                modifier = Modifier.align(Alignment.Center),
            )

            // Right: Done (Document) | File / Skip (Card)
            Box(modifier = Modifier.align(Alignment.CenterEnd)) {
                if (isDocument) {
                    val hasPages = docPages.isNotEmpty()
                    if (hasPages) {
                        Row(
                            modifier = Modifier
                                .height(52.dp)
                                .defaultMinSize(minWidth = 76.dp)
                                .clip(CircleShape)
                                .background(C.Mint)
                                .clickable(enabled = !isCapturing) {
                                    isCapturing = true
                                    vm.importDocumentPages(docPages.toList(), onDone = onImported)
                                }
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = C.StaticInk,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "${docPages.size}",
                                color = C.StaticInk,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .size(52.dp)
                                .surfaceCard(CircleShape)
                                .semantics { contentDescription = "Done" },
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Default.Check,
                                contentDescription = null,
                                tint = C.Muted.copy(alpha = 0.45f),
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                } else if (step == 1) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .surfaceCard(CircleShape)
                            .clickable {
                                vm.external()
                                file.launch(
                                    arrayOf(
                                        "application/pdf",
                                        "application/msword",
                                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                                        "text/plain",
                                        "image/*",
                                        "*/*",
                                    )
                                )
                            }
                            .semantics { contentDescription = "Import PDF or file" },
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Description,
                            contentDescription = null,
                            tint = C.Cream,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .height(52.dp)
                            .surfaceCard(CircleShape)
                            .clickable {
                                frontBitmap?.let { f ->
                                    vm.importTwoWay(f, null, isDocument = false, onDone = onImported)
                                }
                            }
                            .padding(horizontal = 18.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Skip",
                            color = C.Cream,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ReviewScreen(vm: AppViewModel, onBack: () -> Unit, onNext: () -> Unit) {
    val d = vm.detected
    val draft = vm.draft
    if (d == null || draft == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var showBackThumb by remember { mutableStateOf(false) }
    val reviewScroll = rememberScrollState()
    val sysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(reviewScroll)
            .imePadding()
            .verticalScroll(reviewScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = sysBars.calculateTopPadding() + 8.dp,
                bottom = sysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar("Review card", onBack)
        Spacer(Modifier.height(10.dp))

        // Front / Back Pill Switcher (only shown if back side was actually scanned)
        val hasBack = (d.backThumb != null) || (draft.backImagePath != null)
        if (hasBack) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .surfaceCard(RoundedCornerShape(24.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Choice("Front", !showBackThumb, Modifier.weight(1f)) { showBackThumb = false }
                Choice("Back", showBackThumb, Modifier.weight(1f)) { showBackThumb = true }
            }
            Spacer(Modifier.height(16.dp))
        }

        // Card Preview - formatted to match the scanned image's true aspect ratio
        val currentThumb = if (showBackThumb && d.backThumb != null) d.backThumb else (d.frontThumb ?: d.thumb)
        val isPortrait = currentThumb != null && currentThumb.height > currentThumb.width
        val aspect = if (currentThumb != null && currentThumb.height > 0) {
            (currentThumb.width.toFloat() / currentThumb.height.toFloat()).coerceIn(0.5f, 2.2f)
        } else 1.586f

        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            if (currentThumb != null) {
                Box(
                    modifier = (if (isPortrait) Modifier.fillMaxWidth(0.68f) else Modifier.fillMaxWidth())
                        .aspectRatio(aspect)
                        .surfaceCard(RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    Image(
                        bitmap = currentThumb.asImageBitmap(),
                        contentDescription = "Card photo",
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(22.dp)),
                        contentScale = ContentScale.Fit,
                        filterQuality = FilterQuality.High,
                    )
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxSize().padding(20.dp),
                    verticalArrangement = Arrangement.SpaceBetween,
                ) {
                    val primaryTitle = draft.name.ifBlank { draft.category.ifBlank { draft.issuer.ifBlank { "Card" } } }
                    val secondaryText = if (draft.issuer.isNotBlank() && !draft.issuer.equals(primaryTitle, ignoreCase = true)) {
                        draft.issuer
                    } else if (draft.name.isNotBlank() && !draft.category.equals(primaryTitle, ignoreCase = true)) {
                        draft.category
                    } else ""
                    Text(
                        text = primaryTitle,
                        color = C.Ink,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (secondaryText.isNotBlank()) {
                        Text(
                            text = secondaryText,
                            color = C.Ink.copy(alpha = 0.75f),
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }

        val isEngineReady = vm.aiOcrEnabled && ((vm.currentOcrEngine == AppOcrEngine.MLKIT) || vm.isAiModelReady)
        if (!isEngineReady) {
            Spacer(Modifier.height(14.dp))
            Box(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(C.Yellow.copy(alpha = 0.15f))
                    .padding(12.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.Info, contentDescription = null, tint = C.Accent, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        if (!vm.aiOcrEnabled) "AI OCR is disabled. Barcodes/QR still extract automatically; enter text fields manually."
                        else "Manual entry: PaddleOCR package not downloaded. Download in Settings to enable auto-fill.",
                        color = C.Cream,
                        fontSize = 12.sp,
                    )
                }
            }
        }

        val readyColor = if (LocalCardamomPalette.current.isDark) C.Mint else Color(0xFF1E7E45)
        Text(
            if (isEngineReady) "Auto-filled with on-device AI" else "Manual entry mode",
            color = if (isEngineReady) readyColor else C.Muted,
            fontSize = 14.sp,
            fontWeight = if (isEngineReady) FontWeight.Medium else FontWeight.Normal,
            modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
        )
        // Attributes container
        Group {
            Row2("Category") { MutedText(draft.category) }
            if (draft.issuer.isNotBlank()) {
                Sep()
                CardAttributeRow(label = "Issuer", value = draft.issuer)
            }
            if (draft.fields.isNotEmpty()) {
                draft.fields.forEach { f ->
                    Sep()
                    CardAttributeRow(label = f.label, value = f.value)
                }
            }
            Sep()
            Row2("Code found") {
                MutedText(if (draft.code.isBlank()) "None detected" else draft.format.label)
            }
            if (draft.code.isNotBlank()) {
                Sep()
                CardAttributeRow(label = "Extracted value", value = draft.code)
            }
        }

        Text(
            "Check these before saving. Title and ID number stay blank for you.",
            color = C.Muted,
            fontSize = 13.sp,
            modifier = Modifier.padding(top = 12.dp, bottom = 24.dp),
        )

        PrimaryButton("Continue", onNext)
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun AddCardOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .surfaceCard(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(C.Yellow.copy(alpha = 0.16f)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = C.Accent, modifier = Modifier.size(20.dp))
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = C.Cream, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, color = C.Muted, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}
