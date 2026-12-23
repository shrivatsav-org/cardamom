package com.shrivatsav.cardamom

import android.content.ClipboardManager
import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.Color
import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

// ---------------- New card / edit card ----------------

@Composable
fun EditScreen(vm: AppViewModel, id: String, onBack: () -> Unit, onSaved: (String) -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val initial = remember { if (id == "new") (vm.draft ?: WalletCard()) else (vm.card(id) ?: WalletCard()) }
    var c by remember { mutableStateOf(initial) }
    var keepOriginal by remember { mutableStateOf(true) }
    var categoryModal by remember { mutableStateOf(false) }
    var formatModal by remember { mutableStateOf(false) }
    var showDisplayCodeField by remember { mutableStateOf(initial.displayCode.isNotBlank()) }
    var newFieldDialog by remember { mutableStateOf(false) }
    var newFieldLabel by remember { mutableStateOf("") }
    var newFieldValue by remember { mutableStateOf("") }

    val extractPhotoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                vm.busyText = "Extracting barcode / QR..."
                try {
                    val extracted = withContext(Dispatchers.Default) {
                        Importer.extractCodesFromUri(ctx, uri)
                    }
                    val first = extracted.firstOrNull()
                    if (first != null) {
                        c = c.copy(code = first.first, format = first.second)
                        Toast.makeText(ctx, "Extracted ${first.second.label}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(ctx, "No barcode or QR code found in image", Toast.LENGTH_SHORT).show()
                    }
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Couldn't read image: ${e.message}", Toast.LENGTH_SHORT).show()
                } finally {
                    vm.busyText = null
                }
            }
        }
    }
    val editScroll = rememberScrollState()
    val colorScroll = rememberScrollState()
    val sysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(editScroll)
            .imePadding()
            .verticalScroll(editScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = sysBars.calculateTopPadding() + 8.dp,
                bottom = sysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar(
            title = if (id == "new") "New card" else "Edit card",
            onBack = onBack,
        )
        Spacer(Modifier.height(8.dp))
        CardTile(c, expanded = false, art = vm.illustrations)
        Spacer(Modifier.height(16.dp))

        CField("Card name", c.name, { c = c.copy(name = it) }, singleLine = false, maxLines = 4)
        Spacer(Modifier.height(12.dp))
        CField("Institution / Company", c.issuer, { c = c.copy(issuer = it) }, singleLine = false, maxLines = 4)
        Spacer(Modifier.height(12.dp))
        BlockField(
            label = "Category",
            value = c.category,
            placeholder = "Tap to select category",
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = C.Muted) },
            onClick = { categoryModal = true },
        )
        Spacer(Modifier.height(12.dp))
        // Editable Barcode / QR Code + Auto-Extract from photo + Live Digital Preview
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .surfaceCard(RoundedCornerShape(20.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Barcode / QR Code", color = C.Cream, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(C.Yellow.copy(alpha = 0.18f))
                        .clickable { formatModal = true }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(c.format.label, color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.width(2.dp))
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Change format", tint = C.Accent, modifier = Modifier.size(16.dp))
                }
            }

            CField(
                label = "Code value, URL, or address",
                value = c.code,
                onChange = { raw ->
                    val nextFmt = if (c.code.isBlank() && (raw.startsWith("http://", true) || raw.startsWith("https://", true) || raw.length > 48)) {
                        CodeFormat.QR
                    } else c.format
                    c = c.copy(code = raw, format = nextFmt)
                },
                singleLine = false,
                maxLines = 4,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(C.Bg)
                        .clickable {
                            val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = cm?.primaryClip?.getItemAt(0)?.coerceToText(ctx)?.toString()?.trim().orEmpty()
                            if (clip.isNotBlank()) {
                                val nextFmt = if (clip.startsWith("http://", true) || clip.startsWith("https://", true) || clip.length > 48) {
                                    CodeFormat.QR
                                } else c.format
                                c = c.copy(code = clip, format = nextFmt)
                            } else {
                                Toast.makeText(ctx, "Clipboard is empty", Toast.LENGTH_SHORT).show()
                            }
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, tint = C.Accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Paste value", color = C.Cream, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(C.Bg)
                        .clickable {
                            vm.external()
                            extractPhotoPicker.launch("image/*")
                        }
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Default.Image, contentDescription = null, tint = C.Accent, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Extract from photo", color = C.Cream, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }

            if (showDisplayCodeField) {
                CField(
                    label = "Printed card number (optional)",
                    value = c.displayCode,
                    onChange = { c = c.copy(displayCode = it) },
                )
            } else {
                Text(
                    text = "+ Add separate printed card number (if different from code)",
                    color = C.Accent,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.clickable { showDisplayCodeField = true },
                )
            }

            if (c.code.isNotBlank()) {
                CodePanel(c, barHeight = 96.dp, allowCopyModal = false, showText = true)
            }
        }
        if (c.fields.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            Text("Dynamic attributes", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.height(8.dp))
            c.fields.forEachIndexed { i, f ->
                Row(
                    Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CField(
                        label = f.label,
                        value = f.value,
                        onChange = { v ->
                            val list = c.fields.toMutableList()
                            list[i] = f.copy(value = v)
                            c = c.copy(fields = list)
                        },
                        singleLine = false,
                        maxLines = 6,
                        modifier = Modifier.weight(1f),
                    )
                    CircleIcon(Icons.Default.Close, "Remove") {
                        val list = c.fields.toMutableList()
                        list.removeAt(i)
                        c = c.copy(fields = list)
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SecondaryButton("+ Add custom attribute", onClick = {
            newFieldLabel = ""
            newFieldValue = ""
            newFieldDialog = true
        })
        Spacer(Modifier.height(18.dp))
        Text("Card color", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalFadingEdge(colorScroll, startFade = 14.dp, endFade = 18.dp)
                .horizontalScroll(colorScroll),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            C.CardColors.forEachIndexed { i, col ->
                val selected = c.colorIndex == i
                Box(
                    Modifier.size(42.dp).clip(CircleShape).background(col)
                        .then(if (selected) Modifier.border(3.dp, C.Cream, CircleShape) else Modifier)
                        .clickable { c = c.copy(colorIndex = i) },
                    contentAlignment = Alignment.Center,
                ) {
                    if (selected) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = "Selected",
                            tint = Color(0xFF161616),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            }
        }
        if (c.originalPath != null) {
            Spacer(Modifier.height(14.dp))
            ToggleRow("Keep original file", "Stored with the card", keepOriginal) { keepOriginal = it }
        }
        Spacer(Modifier.height(20.dp))
        val canSave = c.name.isNotBlank() && c.category.isNotBlank()
        PrimaryButton("Save card", enabled = canSave, onClick = {
            scope.launch {
                vm.busyText = "Saving"
                var card = c
                if (card.name.isBlank()) {
                    card = card.copy(name = card.issuer.ifBlank { if (card.isDocument) "Document" else "Card" })
                }
                if (!keepOriginal && card.originalPath != null) {
                    card.originalPath?.let { File(it).delete() }
                    card = card.copy(originalPath = null, originalName = null, originalMime = null)
                }
                if (card.logoMode == LogoMode.AUTO && card.website.isNotBlank() && vm.fetchLogos && card.logoPath == null) {
                    val p = withContext(Dispatchers.IO) { Favicon.fetch(ctx, card.id, card.website) }
                    if (p != null) card = card.copy(logoPath = p)
                }
                vm.save(card)
                vm.draft = null; vm.detected = null
                vm.busyText = null
                onSaved(card.id)
            }
        })
        Spacer(Modifier.height(16.dp))
    }


    if (newFieldDialog) {
        CardamomModal(
            onDismiss = { newFieldDialog = false },
            title = "Add custom attribute",
            subtitle = "Define a dynamic field like Department, Seat, or Validity",
        ) {
            CField("Attribute name (e.g. Department, Seat)", newFieldLabel, { newFieldLabel = it })
            Spacer(Modifier.height(12.dp))
            CField("Value", newFieldValue, { newFieldValue = it }, singleLine = false, maxLines = 2)
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "Add attribute",
                onClick = {
                    c = c.copy(fields = c.fields + CardField(newFieldLabel.trim(), newFieldValue.trim()))
                    newFieldDialog = false
                },
                enabled = newFieldLabel.isNotBlank() && newFieldValue.isNotBlank(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    if (categoryModal) {
        CardamomSelectModal(
            title = "Category",
            options = listOf(
                "Loyalty Card",
                "Library Card",
                "Institutional ID",
                "Movie Ticket",
                "Event Ticket",
                "Flight Ticket",
                "Transit Pass",
                "Membership",
                "Coupon",
                "Card",
            ),
            selected = c.category,
            optionLabel = { it },
            onSelect = {
                c = c.copy(category = it)
                categoryModal = false
            },
            onDismiss = { categoryModal = false },
        )
    }
    if (formatModal) {
        CardamomSelectModal(
            title = "Barcode / QR Format",
            subtitle = "Choose how Cardamom renders your digital code",
            options = CodeFormat.values().toList(),
            selected = c.format,
            optionLabel = { it.label },
            optionDescription = { if (it.is2D) "2D matrix code (ideal for links, URLs, & long text)" else "1D linear barcode" },
            onSelect = {
                c = c.copy(format = it)
                formatModal = false
            },
            onDismiss = { formatModal = false },
        )
    }
}

// ---------------- Card detail ----------------

@Composable
fun DetailScreen(vm: AppViewModel, id: String, onBack: () -> Unit, onEdit: () -> Unit, onShare: () -> Unit) {
    val cards by vm.cards.collectAsState()
    val card = cards.firstOrNull { it.id == id }
    val lastKnownCard = remember { mutableStateOf(card) }
    if (card != null) {
        lastKnownCard.value = card
    }
    val displayCard = card ?: lastKnownCard.value
    val ctx = LocalContext.current
    var confirm by remember { mutableStateOf(false) }
    var showFileViewer by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val w = ctx.findActivity()?.window
        if (w != null) { val lp = w.attributes; lp.screenBrightness = 1f; w.attributes = lp }
        onDispose {
            if (w != null) { val lp = w.attributes; lp.screenBrightness = WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE; w.attributes = lp }
        }
    }

    if (displayCard == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    var viewMode by remember { mutableStateOf(0) } // 0 = Digital card, 1 = Photo / File
    var isFlipped by remember { mutableStateOf(false) }
    val cardRotation by animateFloatAsState(
        targetValue = if (isFlipped) 180f else 0f,
        animationSpec = tween(durationMillis = 400, easing = FastOutSlowInEasing),
        label = "CardFlipAnimation"
    )
    var showBackPhoto by remember { mutableStateOf(false) }
    var activeViewerPath by remember { mutableStateOf<String?>(null) }
    var activeViewerName by remember { mutableStateOf<String?>(null) }
    var activeViewerMime by remember { mutableStateOf<String?>(null) }

    val frontBmp = remember(displayCard.frontImagePath) {
        displayCard.frontImagePath?.let { VaultCrypto.decodeBitmapPath(it) }
    }
    val backBmp = remember(displayCard.backImagePath) {
        displayCard.backImagePath?.let { VaultCrypto.decodeBitmapPath(it) }
    }
    val hasPhotoOrFile = (frontBmp != null) || (backBmp != null) || (displayCard.originalPath != null)
    val detailScroll = rememberScrollState()
    val sysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(detailScroll)
            .imePadding()
            .verticalScroll(detailScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = sysBars.calculateTopPadding() + 8.dp,
                bottom = sysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar("Card", onBack, trailing = {
            StarButton(
                pinned = (vm.pinnedCardId == displayCard.id) || displayCard.isPinned,
                desc = if (displayCard.isPinned) "Unpin card" else "Pin to top",
                onClick = {
                    vm.togglePinCard(displayCard.id)
                },
            )
        })
        Spacer(Modifier.height(10.dp))

        // Exactly 2 tabs: Digital card & Photo / File
        if (hasPhotoOrFile) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
                    .surfaceCard(RoundedCornerShape(28.dp))
                    .padding(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Choice("Digital card", viewMode == 0, Modifier.weight(1f)) { viewMode = 0 }
                Choice("Photo / File", viewMode == 1, Modifier.weight(1f)) { viewMode = 1 }
            }
        }

        if (viewMode == 0) {
            val fixedCardHeight = if (displayCard.code.isNotBlank()) 310.dp else 240.dp

            // Digital card with raised right corner + half-exposed circular arrow button underneath on right
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 36.dp, end = 10.dp)
            ) {
                // 1. UNDERNEATH ON RIGHT: Circular container arrow button, prominently exposed
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset(x = 10.dp, y = 28.dp)
                        .size(52.dp)
                        .clip(CircleShape)
                        .background(C.Yellow)
                        .border(2.5.dp, C.Bg, CircleShape)
                        .clickable { isFlipped = !isFlipped },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (!isFlipped) Icons.AutoMirrored.Filled.ArrowForward else Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Flip card",
                        tint = Color(0xFF161616),
                        modifier = Modifier.size(24.dp),
                    )
                }

                // 2. ON TOP: Digital card (raised on the right to reveal the button underneath [card]->)
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(fixedCardHeight)
                        .pointerInput(Unit) {
                            detectHorizontalDragGestures { _, dragAmount ->
                                if (dragAmount < -15f) isFlipped = true
                                else if (dragAmount > 15f) isFlipped = false
                            }
                        }
                        .graphicsLayer {
                            rotationY = cardRotation
                            cameraDistance = 14f * density
                            rotationZ = if (cardRotation <= 90f) -1.2f else 1.2f
                        }
                        .clip(RoundedCornerShape(32.dp))
                        .background(C.CardColors[displayCard.colorIndex.mod(C.CardColors.size)])
                        .clickable { isFlipped = !isFlipped }
                ) {
                    if (vm.illustrations) Illustration(displayCard.seed, Modifier.matchParentSize())

                    if (cardRotation <= 90f) {
                        // FRONT OF DIGITAL CARD (clean, strictly fills fixedCardHeight)
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(22.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        val primaryTitle = displayCard.name.ifBlank { displayCard.category.ifBlank { displayCard.issuer.ifBlank { "Card" } } }
                                        Text(
                                            text = primaryTitle,
                                            color = C.Ink,
                                            fontSize = if (primaryTitle.contains('\n') || primaryTitle.length > 24) 20.sp else 24.sp,
                                            lineHeight = 26.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        val secondaryText = if (displayCard.issuer.isNotBlank() && !displayCard.issuer.equals(primaryTitle, ignoreCase = true)) {
                                            displayCard.issuer
                                        } else if (displayCard.name.isNotBlank() && !displayCard.category.equals(primaryTitle, ignoreCase = true)) {
                                            displayCard.category
                                        } else ""
                                        if (secondaryText.isNotBlank()) {
                                            Text(
                                                text = secondaryText,
                                                color = C.Ink.copy(alpha = 0.75f),
                                                fontSize = 14.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }

                                if (displayCard.code.isNotBlank()) {
                                    Spacer(Modifier.height(18.dp))
                                    CodePanel(displayCard, barHeight = 130.dp, allowCopyModal = true)
                                }

                                // Front attributes (Name, USN, Course, Branch, Validity)
                                val frontFields = displayCard.fields.filterNot { f ->
                                    val l = f.label.lowercase()
                                    l.contains("dob") || l.contains("birth") || l.contains("blood") || l.contains("address") ||
                                    l.contains("mobile") || l.contains("phone") || l.contains("contact") || l.contains("emergency") ||
                                    l.contains("transfer") || l.contains("return")
                                }
                                if (frontFields.isNotEmpty()) {
                                    Spacer(Modifier.height(16.dp))
                                    CardFieldsRow(displayCard.copy(fields = frontFields))
                                } else if (displayCard.points.isNotBlank() || displayCard.status.isNotBlank()) {
                                    Spacer(Modifier.height(16.dp))
                                    PointsRow(displayCard)
                                }
                            }
                        }
                    } else {
                        // BACK OF DIGITAL CARD (clean, mirrored upright, strictly fills fixedCardHeight)
                        Column(
                            modifier = Modifier
                                .graphicsLayer { rotationY = 180f }
                                .fillMaxSize()
                                .padding(22.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = "CARD DETAILS · BACK",
                                            color = C.Ink.copy(alpha = 0.7f),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold,
                                            letterSpacing = 1.sp,
                                        )
                                        val instTitle = displayCard.issuer.ifBlank { displayCard.name.ifBlank { "Institution" } }
                                        Text(
                                            text = instTitle,
                                            color = C.Ink,
                                            fontSize = 20.sp,
                                            lineHeight = 24.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }
                                Spacer(Modifier.height(14.dp))

                                val backFields = displayCard.fields.filter { f ->
                                    val l = f.label.lowercase()
                                    l.contains("dob") || l.contains("birth") || l.contains("blood") || l.contains("address") ||
                                    l.contains("mobile") || l.contains("phone") || l.contains("contact") || l.contains("emergency") ||
                                    l.contains("transfer") || l.contains("return")
                                }.ifEmpty {
                                    if (displayCard.fields.size > 3) displayCard.fields.drop(3) else emptyList()
                                }

                                if (backFields.isNotEmpty()) {
                                    backFields.forEachIndexed { idx, f ->
                                        if (idx > 0) Spacer(Modifier.height(10.dp))
                                        Column {
                                            Text(f.label.uppercase(), color = C.Ink.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp)
                                            Text(f.value, color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                        }
                                    }
                                } else {
                                    Column {
                                        Text("ISSUED BY", color = C.Ink.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text(displayCard.issuer.ifBlank { "Cardamom Private Wallet" }, color = C.Ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
                                        Spacer(Modifier.height(10.dp))
                                        Text("SECURITY & VALIDITY", color = C.Ink.copy(alpha = 0.7f), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        Text("Encrypted locally on device · Offline first", color = C.Ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            // PHOTO / FILE TAB
            Column(Modifier.fillMaxWidth()) {
                val hasBothPhotos = (frontBmp != null && backBmp != null)
                if (hasBothPhotos) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                            .surfaceCard(RoundedCornerShape(24.dp))
                            .padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Choice("Front photo", !showBackPhoto, Modifier.weight(1f)) { showBackPhoto = false }
                        Choice("Back photo", showBackPhoto, Modifier.weight(1f)) { showBackPhoto = true }
                    }
                }

                val currentBmp = if (showBackPhoto && backBmp != null) backBmp else frontBmp
                val currentPath = if (showBackPhoto && backBmp != null) displayCard.backImagePath else displayCard.frontImagePath

                if (currentBmp != null) {
                    val isPortrait = currentBmp.height > currentBmp.width
                    val aspect = (currentBmp.width.toFloat() / currentBmp.height.toFloat()).coerceIn(0.5f, 2.2f)

                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = (if (isPortrait) Modifier.fillMaxWidth(0.72f) else Modifier.fillMaxWidth())
                                .aspectRatio(aspect)
                                .surfaceCard(RoundedCornerShape(20.dp))
                                .clickable {
                                    currentPath?.let { path ->
                                        activeViewerPath = path
                                        activeViewerName = if (showBackPhoto) "Back photo" else "Front photo"
                                        activeViewerMime = "image/jpeg"
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = currentBmp.asImageBitmap(),
                                contentDescription = "Card Photo",
                                modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)),
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.High,
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Tap photo to view full size in app",
                        color = C.Muted,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                if (displayCard.originalPath != null) {
                    Spacer(Modifier.height(14.dp))
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .surfaceCard(RoundedCornerShape(20.dp))
                            .clickable {
                                activeViewerPath = displayCard.originalPath
                                activeViewerName = displayCard.originalName ?: "Original file"
                                activeViewerMime = displayCard.originalMime
                            }
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Default.Visibility, contentDescription = null, tint = C.Accent, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Original file", fontSize = 16.sp, fontWeight = FontWeight.Medium, maxLines = 1)
                            Text(displayCard.originalName ?: "View file in app", color = C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text("Open", color = C.Accent, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
        if (displayCard.code.isNotBlank() || displayCard.displayCode.isNotBlank()) {
            GroupTitle("Saved code & value")
            Group {
                if (displayCard.code.isNotBlank()) {
                    val isUrl = displayCard.code.startsWith("http://", ignoreCase = true) ||
                        displayCard.code.startsWith("https://", ignoreCase = true)
                    Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 14.dp)) {
                        Text(
                            text = if (isUrl) "SAVED LINK / ADDRESS (${displayCard.format.label.uppercase()})"
                            else "RAW CODE VALUE (${displayCard.format.label.uppercase()})",
                            color = C.Muted,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = 0.5.sp,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = displayCard.code,
                            color = C.Cream,
                            fontSize = 15.sp,
                            lineHeight = 20.sp,
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(C.Yellow.copy(alpha = 0.18f))
                                    .clickable { SupportLinks.copy(ctx, "code value", displayCard.code) }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Default.ContentCopy, contentDescription = null, tint = C.Accent, modifier = Modifier.size(14.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Copy value", color = C.Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                            }
                            if (isUrl) {
                                Row(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(C.Mint.copy(alpha = 0.18f))
                                        .clickable { SupportLinks.openUrl(ctx, displayCard.code) }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, tint = C.Mint, modifier = Modifier.size(14.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Open link", color = C.Mint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                    if (displayCard.displayCode.isNotBlank()) Sep()
                }
                if (displayCard.displayCode.isNotBlank()) {
                    CardAttributeRow(
                        label = "Printed Card Number",
                        value = displayCard.displayCode,
                        onClick = { SupportLinks.copy(ctx, "card number", displayCard.displayCode) },
                    )
                }
            }
        }
        if (displayCard.fields.isNotEmpty() || displayCard.issuer.isNotBlank()) {
            GroupTitle("Card attributes")
            Group {
                if (displayCard.issuer.isNotBlank()) {
                    CardAttributeTwoLine(label = "Institution / Company", value = displayCard.issuer)
                    if (displayCard.fields.isNotEmpty()) Sep()
                }
                displayCard.fields.forEachIndexed { i, f ->
                    if (i > 0) Sep()
                    CardAttributeRow(label = f.label, value = f.value)
                }
            }
        }
        Text("Screen brightness boosted for scanning", color = C.Muted, fontSize = 13.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth().padding(vertical = 14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton("Share", onShare, Modifier.weight(1f))
            SecondaryButton("Edit", onEdit, Modifier.weight(1f))
            SecondaryButton("Delete", { confirm = true }, Modifier.weight(1f), color = C.Danger)
        }
        Spacer(Modifier.height(12.dp))
    }
    if (confirm) {
        CardamomConfirmModal(
            title = "Delete this card?",
            message = "This card, its barcode, and any stored photos or files will be permanently removed from this phone.",
            confirmText = "Delete card",
            confirmColor = C.Danger,
            onConfirm = {
                confirm = false
                vm.delete(id)
                onBack()
            },
            onDismiss = { confirm = false },
        )
    }
    if (activeViewerPath != null) {
        InAppFileViewerDialog(
            filePath = activeViewerPath!!,
            fileName = activeViewerName ?: "Card photo",
            mimeType = activeViewerMime,
            onDismiss = { activeViewerPath = null },
        )
    }
}

// ---------------- Share ----------------

@Composable
private fun ShareOption(title: String, sub: String, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(top = 10.dp)
            .surfaceCard(RoundedCornerShape(20.dp))
            .then(if (selected) Modifier.border(2.dp, C.Yellow, RoundedCornerShape(20.dp)) else Modifier)
            .clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp),
    ) {
        Text(title, fontSize = 17.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, maxLines = 1)
        Text(sub, color = C.Muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun ShareScreen(vm: AppViewModel, id: String, onBack: () -> Unit) {
    val cards by vm.cards.collectAsState()
    val card = cards.firstOrNull { it.id == id }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sel by remember { mutableStateOf(0) }
    var include by remember { mutableStateOf(true) }
    var includeLinkData by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }

    if (card == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val hasCode = card.code.isNotBlank()
    val hasPhotos = (card.frontImagePath?.let { File(it).exists() } == true) ||
            (card.backImagePath?.let { File(it).exists() } == true)
    val shareScroll = rememberScrollState()
    val sysBars = WindowInsets.systemBars.asPaddingValues()
    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(shareScroll)
            .verticalScroll(shareScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = sysBars.calculateTopPadding() + 12.dp,
                bottom = sysBars.calculateBottomPadding() + 12.dp,
            ),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Share", fontSize = 36.sp, fontWeight = FontWeight.Bold)
            CircleIcon(Icons.Default.Close, "Close", onBack)
        }
        Text("Send ${card.name} as an image or a file. Nothing is uploaded.", color = C.Muted, fontSize = 17.sp, modifier = Modifier.padding(top = 10.dp))
        Box(Modifier.padding(top = 32.dp, bottom = 28.dp, start = 16.dp, end = 4.dp).rotate(-6f)) {
            CardTile(card, expanded = include && hasCode, art = vm.illustrations, showCodeText = includeLinkData)
        }
        ShareOption("Share as image", "PNG of the card (front & back with details)", sel == 0) { sel = 0 }
        ShareOption("Save to gallery", "Keep a copy on this phone", sel == 1) { sel = 1 }
        if (hasPhotos) {
            ShareOption("Share scanned photos", "Original front and back photos", sel == 3) { sel = 3 }
        }
        ShareOption("Export card file", "Import it on another phone", sel == 2) { sel = 2 }
        Spacer(Modifier.height(10.dp))
        ToggleRow(
            "Include barcode",
            if (hasCode) "${card.format.label} found on this card" else "No code on this card",
            include && hasCode,
        ) { if (hasCode) include = it }
        if (sel != 2 && hasCode && include) {
            Spacer(Modifier.height(8.dp))
            ToggleRow(
                if (card.format.is2D) "Include QR link / data" else "Include barcode data",
                if (card.format.is2D) "Display the actual link or text below the QR code" else "Display the raw data below the barcode",
                includeLinkData,
            ) { includeLinkData = it }
        }
        Spacer(Modifier.height(20.dp))
        PrimaryButton(if (sharing) "Preparing..." else "Share", {
            if (sharing) return@PrimaryButton
            sharing = true
            val showData = includeLinkData && include && hasCode
            val details = Share.cardDetailsText(card)
            val title = card.name.ifBlank { card.category.ifBlank { "Card" } }
            scope.launch {
                try {
                    when (sel) {
                        0 -> {
                            val f = withContext(Dispatchers.IO) {
                                Share.imageFile(ctx, card, include && hasCode, showData)
                            }
                            vm.external()
                            Share.send(ctx, f, "image/png", subject = title, text = details, chooserTitle = "Share card")
                        }
                        1 -> {
                            withContext(Dispatchers.IO) {
                                Share.saveToGallery(ctx, card, include && hasCode, showData)
                            }
                        }
                        3 -> {
                            val files = withContext(Dispatchers.IO) {
                                Share.scannedPhotoFiles(ctx, card)
                            }
                            if (files.isEmpty()) {
                                Toast.makeText(ctx, "No scanned photos available to share", Toast.LENGTH_SHORT).show()
                            } else {
                                vm.external()
                                Share.sendMultiple(ctx, files, "image/*", subject = title, text = details, chooserTitle = "Share card photos")
                            }
                        }
                        else -> {
                            val f = withContext(Dispatchers.IO) {
                                Share.cardFile(ctx, card)
                            }
                            vm.external()
                            Share.send(ctx, f, "application/octet-stream", subject = title, text = details, chooserTitle = "Share card file")
                        }
                    }
                } catch (e: Exception) {
                    Toast.makeText(ctx, "Couldn't share: ${e.message ?: "Unknown error"}", Toast.LENGTH_SHORT).show()
                } finally {
                    sharing = false
                }
            }
        })
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
fun InAppFileViewerDialog(
    filePath: String,
    fileName: String,
    mimeType: String?,
    onDismiss: () -> Unit,
) {
    val file = remember(filePath) { File(filePath) }
    val pdfPages = remember(filePath) {
        if (!file.exists()) emptyList<Bitmap>()
        else DocumentEngine.renderFilePages(file)
    }

    val imageBmp = remember(filePath, pdfPages) {
        if (pdfPages.isNotEmpty() || !file.exists()) null
        else VaultCrypto.decodeBitmapFile(file)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        EdgeToEdgeDialogWindow()
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = C.Bg,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleIcon(Icons.Default.Close, "Close", onDismiss)
                    Text(
                        text = fileName,
                        color = C.Cream,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f).padding(horizontal = 14.dp),
                        textAlign = TextAlign.Center,
                    )
                    Spacer(Modifier.size(48.dp))
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .surfaceCard(RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (pdfPages.isNotEmpty()) {
                        val pdfListState = rememberLazyListState()
                        LazyColumn(
                            state = pdfListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalFadingEdge(pdfListState, topFade = 16.dp, bottomFade = 16.dp)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            items(pdfPages.size) { i ->
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color.White),
                                ) {
                                    ZoomableImage(
                                        bitmap = pdfPages[i].asImageBitmap(),
                                        contentDescription = "Page ${i + 1}",
                                        modifier = Modifier.fillMaxWidth(),
                                        contentScale = ContentScale.FillWidth,
                                    )
                                }
                            }
                        }
                    } else if (imageBmp != null) {
                        ZoomableImage(
                            bitmap = imageBmp.asImageBitmap(),
                            contentDescription = fileName,
                            modifier = Modifier.fillMaxSize().padding(12.dp),
                            contentScale = ContentScale.Fit,
                        )
                    } else {
                        Text("Unable to open file preview", color = C.Muted, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}
