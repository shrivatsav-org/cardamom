package com.shrivatsav.cardamom

import androidx.compose.animation.AnimatedVisibility
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.outlined.Info
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import java.util.UUID

@Composable
fun DocumentIcon(modifier: Modifier = Modifier, tint: Color = C.Yellow) {
    Canvas(modifier.size(24.dp)) {
        val w = size.width
        val h = size.height
        drawRoundRect(
            color = tint,
            topLeft = androidx.compose.ui.geometry.Offset(w * 0.18f, h * 0.12f),
            size = androidx.compose.ui.geometry.Size(w * 0.64f, h * 0.76f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.5f),
        )
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.34f), androidx.compose.ui.geometry.Offset(w * 0.68f, h * 0.34f), strokeWidth = 3f)
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.50f), androidx.compose.ui.geometry.Offset(w * 0.68f, h * 0.50f), strokeWidth = 3f)
        drawLine(tint, androidx.compose.ui.geometry.Offset(w * 0.32f, h * 0.66f), androidx.compose.ui.geometry.Offset(w * 0.54f, h * 0.66f), strokeWidth = 3f)
    }
}

fun getDocumentImages(ctx: Context, doc: WalletDocument): List<Bitmap> {
    return DocumentEngine.renderDocumentPages(ctx, doc)
}

fun getDocumentPdfPages(doc: WalletDocument): List<Bitmap> {
    val pdfFile = listOfNotNull(doc.pdfPath, doc.uriPath)
        .map { File(it) }
        .firstOrNull { it.exists() && it.length() > 50 }
        ?: return emptyList()

    return DocumentEngine.renderPdfPages(pdfFile)
}

// ---------------- Document Tile for Home Screen ----------------
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun DocumentTile(
    doc: WalletDocument,
    expanded: Boolean = false,
    onToggleExpand: () -> Unit,
    onViewDetails: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = listOf(C.Sage, C.Orange, C.Mint, C.Purple, C.Pink)
    val bg = colors[kotlin.math.abs(doc.id.hashCode()).mod(colors.size)]

    val ctx = LocalContext.current
    val allDocPages = remember(doc, expanded) {
        if (!expanded) emptyList<Bitmap>()
        else getDocumentImages(ctx, doc).ifEmpty { getDocumentPdfPages(doc) }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .background(bg)
            .combinedClickable(
                onClick = onToggleExpand,
                onLongClick = onLongClick,
            )
            .padding(18.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = doc.title.ifBlank { doc.docType },
                    color = Color(0xFF161616),
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                val subtitle = if (doc.issuer.isNotBlank()) doc.issuer else doc.docType
                Text(
                    text = subtitle,
                    color = Color(0xFF161616).copy(alpha = 0.75f),
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        AnimatedVisibility(visible = expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            ) {
                // Full width document container taking as much space as image takes (landscape or vertical)
                if (allDocPages.isNotEmpty()) {
                    val tilePagerState = rememberPagerState { allDocPages.size }
                    // Size the container to the page bitmap aspect ratio (like the
                    // detail/full viewers) instead of a fixed height. A fixed-height
                    // box + ContentScale.Fit letterboxes pages with white bars.
                    val firstTileBmp = allDocPages.firstOrNull()
                    val tileAspect = if (firstTileBmp != null && firstTileBmp.height > 0) {
                        (firstTileBmp.width.toFloat() / firstTileBmp.height.toFloat()).coerceIn(0.5f, 2.0f)
                    } else null
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (tileAspect != null) Modifier.aspectRatio(tileAspect)
                                else Modifier.heightIn(min = 200.dp, max = 340.dp)
                            )
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White)
                            .clickable(onClick = onViewDetails),
                        contentAlignment = Alignment.Center,
                    ) {
                        HorizontalPager(
                            state = tilePagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            val bmp = allDocPages[page]
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Document page ${page + 1}",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.High,
                            )
                        }
                    }
                    if (allDocPages.size > 1) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "Page ${tilePagerState.currentPage + 1} of ${allDocPages.size} · Swipe to switch",
                            color = Color(0xFF161616).copy(alpha = 0.75f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF141414))
                            .clickable(onClick = onViewDetails),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(
                                Modifier
                                    .width(70.dp)
                                    .height(12.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFF8B7CF6))
                            )
                            Box(Modifier.fillMaxWidth(0.9f).height(5.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                            Box(Modifier.fillMaxWidth(0.95f).height(5.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                            Box(Modifier.fillMaxWidth(0.8f).height(5.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                            Box(Modifier.fillMaxWidth(0.55f).height(5.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "${doc.pageCount} ${if (doc.pageCount == 1) "page" else "pages"}",
                        color = Color(0xFF161616).copy(alpha = 0.8f),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(percent = 50))
                            .background(Color(0xFF161616))
                            .clickable(onClick = onViewDetails)
                            .padding(horizontal = 24.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "View",
                            color = Color.White,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }
    }
}

// ---------------- Document Scanner & Import Screen ----------------

@Composable
fun DocumentScanScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onScanWithCamera: () -> Unit = {},
    onScanned: () -> Unit,
) {
    // Document and PDF file picker
    val docPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            vm.importDocumentFromUri(uri, onDone = onScanned)
        }
    }

    // Photo gallery picker (supports multiple photos / pages)
    val photoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (!uris.isNullOrEmpty()) {
            vm.importDocumentUris(uris, onDone = onScanned)
        }
    }

    val scanDocScroll = rememberScrollState()
    val scanDocSysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(scanDocScroll)
            .verticalScroll(scanDocScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = scanDocSysBars.calculateTopPadding() + 8.dp,
                bottom = scanDocSysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar("Add document", onBack)
        Spacer(Modifier.height(16.dp))

        Text(
            text = "Scan or import",
            fontSize = 32.sp,
            fontWeight = FontWeight.Bold,
            color = C.Cream,
        )
        Text(
            text = "Tip: on the camera screen, fit your document inside the frame and use the top toggle to switch between portrait and landscape.",
            color = C.Muted,
            fontSize = 15.sp,
            modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
        )

        // 1. Scan with camera (Sage)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFFCFE0CC))
                .clickable {
                    onScanWithCamera()
                }
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.CameraAlt,
                    contentDescription = null,
                    tint = Color(0xFF161616),
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text = "Scan with camera",
                        color = Color(0xFF161616),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Up to 20 pages, saved as PDF",
                        color = Color(0xFF161616).copy(alpha = 0.75f),
                        fontSize = 13.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 2. Import a Document or PDF (Orange)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFFF6B04B))
                .clickable {
                    vm.external()
                    docPicker.launch(arrayOf(
                        "application/pdf",
                        "application/msword",
                        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                        "text/plain",
                        "*/*"
                    ))
                }
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Description,
                    contentDescription = null,
                    tint = Color(0xFF161616),
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text = "Import document or PDF",
                        color = Color(0xFF161616),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Pick PDF, DOC, DOCX, or text from phone or Drive",
                        color = Color(0xFF161616).copy(alpha = 0.75f),
                        fontSize = 13.sp,
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 3. From gallery (Purple)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color(0xFF8B7CF6))
                .clickable {
                    vm.external()
                    photoPicker.launch("image/*")
                }
                .padding(20.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.Image,
                    contentDescription = null,
                    tint = Color(0xFF161616),
                    modifier = Modifier.size(32.dp),
                )
                Spacer(Modifier.width(16.dp))
                Column {
                    Text(
                        text = "From gallery",
                        color = Color(0xFF161616),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Pick one or multiple photos (pages)",
                        color = Color(0xFF161616).copy(alpha = 0.75f),
                        fontSize = 13.sp,
                    )
                }
            }
        }
    }
}

// ---------------- Document Upload & Info Screen ----------------

@Composable
fun DocumentUploadScreen(
    vm: AppViewModel,
    onBack: () -> Unit,
    onUploaded: (String) -> Unit,
) {
    val draft = vm.draftDoc
    if (draft == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }
    val ctx = LocalContext.current
    var title by remember { mutableStateOf(draft.title) }
    var docType by remember { mutableStateOf(draft.docType.ifBlank { "Document" }) }
    var issuer by remember { mutableStateOf(draft.issuer) }
    var typeModal by remember { mutableStateOf(false) }
    var docFields by remember { mutableStateOf(draft.fields) }
    var newAttrDialog by remember { mutableStateOf(false) }
    var newAttrLabel by remember { mutableStateOf("") }
    var newAttrValue by remember { mutableStateOf("") }
    var selectedPageIndex by remember { mutableStateOf(0) }

    val addMorePhotos = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (!uris.isNullOrEmpty()) {
            vm.addPagesToDraftDoc(uris)
        }
    }

    val docTypes = listOf(
        "National ID",
        "Passport / Visa",
        "Educational Certificate",
        "Receipt / Invoice",
        "Exit Permit",
        "Health / Vaccine Record",
        "Insurance Policy",
        "Work Permit / Contract",
        "Document",
    )

    val pageCount = draft.pagePaths.size.coerceAtLeast(1)
    val safePageIndex = selectedPageIndex.coerceIn(0, pageCount - 1)
    val uploadScroll = rememberScrollState()
    val uploadSysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(uploadScroll)
            .imePadding()
            .verticalScroll(uploadScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = uploadSysBars.calculateTopPadding() + 8.dp,
                bottom = uploadSysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar("New document", onBack)
        Spacer(Modifier.height(16.dp))

        val uploadPageCount = draft.pagePaths.size.coerceAtLeast(1)
        val uploadPagerState = rememberPagerState { uploadPageCount }
        LaunchedEffect(uploadPagerState.currentPage) {
            selectedPageIndex = uploadPagerState.currentPage
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val firstPageAspect = remember(draft.pagePaths.firstOrNull()) {
                val path = draft.pagePaths.firstOrNull()
                if (path != null && File(path).exists()) {
                    val bytes = try { VaultCrypto.readDecryptedBytes(File(path)) } catch (_: Exception) { null }
                    if (bytes != null) {
                        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                        if (opts.outWidth > 0 && opts.outHeight > 0) {
                            (opts.outWidth.toFloat() / opts.outHeight.toFloat()).coerceIn(0.5f, 2.0f)
                        } else null
                    } else null
                } else null
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (firstPageAspect != null) Modifier.aspectRatio(firstPageAspect)
                        else Modifier.height(290.dp)
                    )
                    .surfaceCard(RoundedCornerShape(20.dp)),
                contentAlignment = Alignment.Center,
            ) {
                HorizontalPager(
                    state = uploadPagerState,
                    modifier = Modifier.fillMaxSize(),
                ) { page ->
                    val pageBmp = remember(page, draft) {
                        val path = draft.pagePaths.getOrNull(page)
                        if (path != null && File(path).exists()) {
                            VaultCrypto.decodeBitmapPath(path)
                        } else {
                            DocumentEngine.renderSinglePage(ctx, draft, page)
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.White),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (pageBmp != null) {
                            Image(
                                bitmap = pageBmp.asImageBitmap(),
                                contentDescription = "Document preview page ${page + 1}",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp)),
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.High,
                            )
                        } else {
                            Column(
                                modifier = Modifier.fillMaxSize().padding(14.dp),
                                verticalArrangement = Arrangement.Center,
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                DocumentIcon(modifier = Modifier.size(36.dp), tint = C.Yellow)
                                Spacer(Modifier.height(8.dp))
                                Text("Page ${page + 1}", color = Color.Gray, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            if (draft.pagePaths.size > 1) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Page ${uploadPagerState.currentPage + 1} of ${draft.pagePaths.size} · Swipe to switch",
                    color = C.Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .surfaceCard(RoundedCornerShape(16.dp))
                        .clickable {
                            vm.external()
                            addMorePhotos.launch("image/*")
                        }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = C.Accent, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Add more pages", color = C.Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    }
                }
                if (draft.pagePaths.size > 1) {
                    Spacer(Modifier.width(12.dp))
                    Box(
                        modifier = Modifier
                            .surfaceCard(RoundedCornerShape(16.dp))
                            .clickable {
                                vm.removePageFromDraftDoc(safePageIndex)
                                if (selectedPageIndex >= draft.pagePaths.size - 1) {
                                    selectedPageIndex = (draft.pagePaths.size - 2).coerceAtLeast(0)
                                }
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Delete, contentDescription = null, tint = C.Danger, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Remove page", color = C.Danger, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        }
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
                        if (!vm.aiOcrEnabled) "AI OCR disabled · Type document fields manually."
                        else "Manual entry: On-device AI model not downloaded. Type document fields manually.",
                        color = C.Cream,
                        fontSize = 12.sp,
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))

        CField("Document title *", title, { title = it }, singleLine = false, maxLines = 4)
        Spacer(Modifier.height(12.dp))
        BlockField(
            label = "Document type",
            value = docType,
            placeholder = "Tap to select document type",
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = C.Muted) },
            onClick = { typeModal = true },
        )
        Spacer(Modifier.height(12.dp))
        CField("Issuing authority", issuer, { issuer = it }, singleLine = false, maxLines = 4)

        // Suggested Attributes section
        val suggestedAttrs = listOf("Document No", "Date of Issue", "Expiry Date", "Holder Name", "Account No", "Reference No")
        val availableSuggestions = suggestedAttrs.filter { sug -> docFields.none { it.label.equals(sug, true) } }

        if (availableSuggestions.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Suggested attributes", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            val uploadSuggScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalFadingEdge(uploadSuggScroll, startFade = 14.dp, endFade = 18.dp)
                    .horizontalScroll(uploadSuggScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableSuggestions.forEach { label ->
                    Box(
                        modifier = Modifier
                            .surfaceCard(RoundedCornerShape(12.dp))
                            .clickable {
                                docFields = docFields + CardField(label, "")
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = C.Accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(label, color = C.Cream, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        // Custom attributes list
        if (docFields.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Document attributes", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            docFields.forEachIndexed { index, field ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CField(
                        label = field.label,
                        value = field.value,
                        onChange = { newVal ->
                            val updatedList = docFields.toMutableList()
                            updatedList[index] = field.copy(value = newVal)
                            docFields = updatedList
                        },
                        modifier = Modifier.weight(1f),
                    )
                    CircleIcon(Icons.Default.Close, "Remove field") {
                        val updatedList = docFields.toMutableList()
                        updatedList.removeAt(index)
                        docFields = updatedList
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SecondaryButton("+ Add custom attribute", onClick = {
            newAttrLabel = ""
            newAttrValue = ""
            newAttrDialog = true
        })

        Spacer(Modifier.height(24.dp))

        PrimaryButton("Save document", enabled = title.isNotBlank() && docType.isNotBlank(), onClick = {
            val updated = draft.copy(
                title = title.trim(),
                docType = docType,
                issuer = issuer.trim(),
                fields = docFields,
            )
            vm.saveDoc(updated)
            onUploaded(updated.id)
        })
        Spacer(Modifier.height(16.dp))
    }
    if (newAttrDialog) {
        CardamomModal(
            onDismiss = { newAttrDialog = false },
            title = "Add custom attribute",
            subtitle = "Store details like Document No, Expiry Date, or Reference",
        ) {
            CField("Attribute name", newAttrLabel, { newAttrLabel = it })
            Spacer(Modifier.height(12.dp))
            CField("Value", newAttrValue, { newAttrValue = it }, singleLine = false, maxLines = 2)
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "Add attribute",
                onClick = {
                    docFields = docFields + CardField(newAttrLabel.trim(), newAttrValue.trim())
                    newAttrDialog = false
                },
                enabled = newAttrLabel.isNotBlank() && newAttrValue.isNotBlank(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    if (typeModal) {
        CardamomSelectModal(
            title = "Document type",
            options = docTypes,
            selected = docType,
            optionLabel = { it },
            onSelect = {
                docType = it
                typeModal = false
            },
            onDismiss = { typeModal = false },
        )
    }
}

// ---------------- Document Detail & Full View Screen ----------------

@Composable
fun DocumentDetailScreen(
    vm: AppViewModel,
    id: String,
    onBack: () -> Unit,
    onEdit: () -> Unit,
) {
    val documents by vm.documents.collectAsState()
    val doc = documents.firstOrNull { it.id == id }
    val lastKnownDoc = remember { mutableStateOf(doc) }
    if (doc != null) lastKnownDoc.value = doc
    val displayDoc = doc ?: lastKnownDoc.value
    val ctx = LocalContext.current
    var confirmDelete by remember { mutableStateOf(false) }
    var showFullViewer by remember { mutableStateOf(false) }

    if (displayDoc == null) {
        LaunchedEffect(Unit) { onBack() }
        return
    }

    val allPages = remember(displayDoc) { getDocumentImages(ctx, displayDoc) }
    val docDetailScroll = rememberScrollState()
    val docDetailSysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(docDetailScroll)
            .imePadding()
            .verticalScroll(docDetailScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = docDetailSysBars.calculateTopPadding() + 8.dp,
                bottom = docDetailSysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar(
            title = displayDoc.title.ifBlank { displayDoc.docType },
            onBack = onBack,
            trailing = {
                StarButton(
                    pinned = (vm.pinnedDocId == displayDoc.id) || displayDoc.isPinned,
                    desc = if (displayDoc.isPinned) "Unpin document" else "Pin to top",
                    onClick = {
                        vm.togglePinDoc(displayDoc.id)
                    },
                )
            },
        )

        Spacer(Modifier.height(12.dp))

        // Details Card (TYPE and ISSUER) placed above the preview
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .surfaceCard(RoundedCornerShape(22.dp))
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "TYPE",
                        color = C.Muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = displayDoc.docType,
                        color = C.Cream,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                ) {
                    Text(
                        text = "ISSUER",
                        color = C.Muted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.5.sp,
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        text = displayDoc.issuer.ifBlank { "-" },
                        color = C.Cream,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Primary Document Container with true aspect ratio and swipeable pager
        val detailPagerState = rememberPagerState { allPages.size.coerceAtLeast(1) }
        val firstBmp = allPages.firstOrNull()
        val docAspect = if (firstBmp != null && firstBmp.height > 0) {
            (firstBmp.width.toFloat() / firstBmp.height.toFloat()).coerceIn(0.5f, 2.0f)
        } else (3f / 4f)

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .surfaceCard(RoundedCornerShape(26.dp))
                .clickable { showFullViewer = true }
                .padding(14.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(docAspect)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    if (allPages.isNotEmpty()) {
                        HorizontalPager(
                            state = detailPagerState,
                            modifier = Modifier.fillMaxSize(),
                        ) { page ->
                            Image(
                                bitmap = allPages[page].asImageBitmap(),
                                contentDescription = "Page ${page + 1}",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.High,
                            )
                        }
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize().padding(16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Box(Modifier.width(80.dp).height(14.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFF8B7CF6)))
                            Spacer(Modifier.height(14.dp))
                            Box(Modifier.fillMaxWidth(0.9f).height(6.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth(0.95f).height(6.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth(0.8f).height(6.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                            Spacer(Modifier.height(8.dp))
                            Box(Modifier.fillMaxWidth(0.55f).height(6.dp).clip(RoundedCornerShape(2.dp)).background(Color(0xFFD0C8B8)))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = if (allPages.size > 1) {
                        "Page ${detailPagerState.currentPage + 1} of ${allPages.size} · Swipe or tap to zoom"
                    } else {
                        "1 page · Tap to zoom"
                    },
                    color = C.Muted,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
        if (displayDoc.fields.isNotEmpty()) {
            GroupTitle("Attributes")
            Group {
                displayDoc.fields.forEachIndexed { idx, f ->
                    if (idx > 0) Sep()
                    CardAttributeRow(label = f.label, value = f.value)
                }
            }
        }
        Spacer(Modifier.height(28.dp))

        // Action buttons: Share (cream pill), Edit (dark pill), Delete (dark pill with red text)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PrimaryButton(
                text = "Share",
                onClick = {
                    vm.external()
                    Share.sendDocument(ctx, displayDoc)
                },
                modifier = Modifier.weight(1.2f),
            )
            SecondaryButton(
                text = "Edit",
                onClick = onEdit,
                modifier = Modifier.weight(1f),
            )
            SecondaryButton(
                text = "Delete",
                onClick = { confirmDelete = true },
                modifier = Modifier.weight(1f),
                color = C.Danger,
            )
        }
        Spacer(Modifier.height(16.dp))
    }

    if (confirmDelete) {
        CardamomConfirmModal(
            title = "Delete this document?",
            message = "This document and its stored files will be permanently removed from this phone.",
            confirmText = "Delete document",
            confirmColor = C.Danger,
            onConfirm = {
                confirmDelete = false
                vm.deleteDoc(displayDoc.id)
                onBack()
            },
            onDismiss = { confirmDelete = false },
        )
    }

    if (showFullViewer) {
        DocumentFullViewerDialog(
            doc = displayDoc,
            pages = allPages,
            onDismiss = { showFullViewer = false },
        )
    }
}

@Composable
fun DocumentFullViewerDialog(
    doc: WalletDocument,
    pages: List<Bitmap>,
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        EdgeToEdgeDialogWindow(isDark = true)
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = Color(0xFF0A0A0A),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .systemBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircleIcon(Icons.Default.Close, "Close", onDismiss)
                    Text(
                        text = doc.title.ifBlank { doc.docType },
                        color = Color.White,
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
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    if (pages.isNotEmpty()) {
                        val viewerListState = rememberLazyListState()
                        LazyColumn(
                            state = viewerListState,
                            modifier = Modifier
                                .fillMaxSize()
                                .verticalFadingEdge(viewerListState, topFade = 16.dp, bottomFade = 16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            items(pages.size) { i ->
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Box(
                                        Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color.White),
                                    ) {
                                        ZoomableImage(
                                            bitmap = pages[i].asImageBitmap(),
                                            contentDescription = "Page ${i + 1}",
                                            modifier = Modifier.fillMaxWidth(),
                                            contentScale = ContentScale.FillWidth,
                                        )
                                    }
                                    if (pages.size > 1) {
                                        Text(
                                            text = "Page ${i + 1} of ${pages.size}",
                                            color = Color.Gray,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(top = 6.dp),
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            DocumentIcon(modifier = Modifier.size(40.dp), tint = C.Yellow)
                            Spacer(Modifier.height(10.dp))
                            Text("No preview available", color = C.Muted, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

// ---------------- Document Edit Screen ----------------

@Composable
fun DocumentEditScreen(
    vm: AppViewModel,
    id: String,
    onBack: () -> Unit,
    onSaved: () -> Unit,
) {
    val initial = remember { vm.doc(id) ?: WalletDocument() }
    var d by remember { mutableStateOf(initial) }
    var typeModal by remember { mutableStateOf(false) }
    var newAttrDialog by remember { mutableStateOf(false) }
    var newAttrLabel by remember { mutableStateOf("") }
    var newAttrValue by remember { mutableStateOf("") }

    val docTypes = listOf(
        "National ID",
        "Passport / Visa",
        "Educational Certificate",
        "Receipt / Invoice",
        "Exit Permit",
        "Health / Vaccine Record",
        "Insurance Policy",
        "Work Permit / Contract",
        "Document",
    )

    val docEditScroll = rememberScrollState()
    val docEditSysBars = WindowInsets.systemBars.asPaddingValues()

    Column(
        Modifier
            .fillMaxSize()
            .verticalSystemBarFadingEdge(docEditScroll)
            .imePadding()
            .verticalScroll(docEditScroll)
            .padding(
                start = 24.dp,
                end = 24.dp,
                top = docEditSysBars.calculateTopPadding() + 8.dp,
                bottom = docEditSysBars.calculateBottomPadding() + 8.dp,
            ),
    ) {
        TopBar("Edit document", onBack)
        Spacer(Modifier.height(16.dp))

        CField("Document title", d.title, { d = d.copy(title = it) }, singleLine = false, maxLines = 4)
        Spacer(Modifier.height(12.dp))
        BlockField(
            label = "Document type",
            value = d.docType,
            placeholder = "Tap to select document type",
            trailing = { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = null, tint = C.Muted) },
            onClick = { typeModal = true },
        )
        Spacer(Modifier.height(12.dp))
        CField("Issuing authority", d.issuer, { d = d.copy(issuer = it) }, singleLine = false, maxLines = 4)

        val suggestedAttrs = listOf("Document No", "Date of Issue", "Expiry Date", "Holder Name", "Account No", "Reference No")
        val availableSuggestions = suggestedAttrs.filter { sug -> d.fields.none { it.label.equals(sug, true) } }
        if (availableSuggestions.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Suggested attributes", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            val editSuggScroll = rememberScrollState()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalFadingEdge(editSuggScroll, startFade = 14.dp, endFade = 18.dp)
                    .horizontalScroll(editSuggScroll),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                availableSuggestions.forEach { label ->
                    Box(
                        modifier = Modifier
                            .surfaceCard(RoundedCornerShape(12.dp))
                            .clickable { d = d.copy(fields = d.fields + CardField(label, "")) }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = C.Accent, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(label, color = C.Cream, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                }
            }
        }

        if (d.fields.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            Text("Attributes", color = C.Muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(8.dp))
            d.fields.forEachIndexed { index, field ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CField(
                        label = field.label,
                        value = field.value,
                        onChange = { newVal ->
                            val updated = d.fields.toMutableList()
                            updated[index] = field.copy(value = newVal)
                            d = d.copy(fields = updated)
                        },
                        modifier = Modifier.weight(1f),
                    )
                    CircleIcon(Icons.Default.Close, "Remove field") {
                        val updated = d.fields.toMutableList()
                        updated.removeAt(index)
                        d = d.copy(fields = updated)
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        SecondaryButton("+ Add custom attribute", onClick = {
            newAttrLabel = ""
            newAttrValue = ""
            newAttrDialog = true
        })

        Spacer(Modifier.height(24.dp))

        PrimaryButton("Save", enabled = d.title.isNotBlank() && d.docType.isNotBlank(), onClick = {
            vm.saveDoc(d)
            onSaved()
        })
        Spacer(Modifier.height(16.dp))
    }

    if (newAttrDialog) {
        CardamomModal(
            onDismiss = { newAttrDialog = false },
            title = "Add custom attribute",
            subtitle = "Store details like Document No, Expiry Date, or Reference",
        ) {
            CField("Attribute name", newAttrLabel, { newAttrLabel = it })
            Spacer(Modifier.height(12.dp))
            CField("Value", newAttrValue, { newAttrValue = it }, singleLine = false, maxLines = 2)
            Spacer(Modifier.height(20.dp))
            PrimaryButton(
                text = "Add attribute",
                onClick = {
                    d = d.copy(fields = d.fields + CardField(newAttrLabel.trim(), newAttrValue.trim()))
                    newAttrDialog = false
                },
                enabled = newAttrLabel.isNotBlank() && newAttrValue.isNotBlank(),
            )
            Spacer(Modifier.height(8.dp))
        }
    }
    if (typeModal) {
        CardamomSelectModal(
            title = "Document type",
            options = docTypes,
            selected = d.docType,
            optionLabel = { it },
            onSelect = {
                d = d.copy(docType = it)
                typeModal = false
            },
            onDismiss = { typeModal = false },
        )
    }
}
