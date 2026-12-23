package com.shrivatsav.cardamom

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.launch

private const val PAGES = 6

@Composable
private fun CardFan(modifier: Modifier = Modifier) {
    val fanCodes = remember {
        listOf(
            CodeFormat.CODE128 to "CARD${(100000..999999).random()}",
            CodeFormat.QR to "cardamom://card/${java.util.UUID.randomUUID()}",
            CodeFormat.CODE128 to "LOYALTY${(1000..9999).random()}",
            CodeFormat.QR to "https://cardamom.app/${(1000..9999).random()}",
        )
    }
    val fanColors = listOf(C.Orange, C.Mint, C.Sage, C.Purple)
    val fanRotations = listOf(-20f, -10f, 4f, 14f)
    BoxWithConstraints(modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
        val scale = minOf(maxWidth / 270.dp, maxHeight / 280.dp, 1f).coerceAtLeast(0.45f)
        Box(
            Modifier.graphicsLayer {
                scaleX = scale
                scaleY = scale
            },
            contentAlignment = Alignment.Center,
        ) {
            fanColors.forEachIndexed { i, c ->
                val (format, value) = fanCodes[i]
                val bmp = remember(format, value) { Codes.bitmap(value, format, if (format.is2D) 220 else 320, if (format.is2D) 220 else 110) }
                Box(
                    Modifier
                        .size(200.dp, 260.dp)
                        .rotate(fanRotations[i])
                        .clip(RoundedCornerShape(28.dp))
                        .background(c)
                        .padding(18.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(96.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (bmp != null) Image(
                            bmp.asImageBitmap(),
                            "Code",
                            Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit,
                            filterQuality = FilterQuality.None,
                        )
                    }
                }
            }
            Box(Modifier.size(150.dp, 100.dp).rotate(14f).clip(RoundedCornerShape(20.dp)).background(Color.White.copy(alpha = 0.35f)))
        }
    }
}

@Composable
fun OnboardingFlow(
    vm: AppViewModel,
    onStart: () -> Unit,
    onAddFirstCard: () -> Unit,
    onImportApps: () -> Unit,
) {
    val ctx = LocalContext.current
    val pager = rememberPagerState { PAGES }
    val scope = rememberCoroutineScope()
    var lock by rememberSaveable { mutableStateOf(if (vm.onboarded) vm.pendingLock else true) }
    LaunchedEffect(lock) { vm.setPendingSecurity(lock && Auth.available(ctx)) }

    var showDonate by rememberSaveable { mutableStateOf(false) }

    fun go(page: Int) { scope.launch { pager.animateScrollToPage(page) } }
    fun finish(then: () -> Unit) { vm.finishOnboarding(); then() }
    BackHandler(pager.currentPage > 0 && !showDonate) { go(pager.currentPage - 1) }

    Column(Modifier.fillMaxSize().background(C.Bg)) {
        Box(Modifier.statusBarsPadding()) {
            Header(pager) { go(pager.currentPage - 1) }
        }

        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            val pageScroll = rememberScrollState()
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalFadingEdge(pageScroll, topFade = 16.dp, bottomFade = 24.dp)
                    .verticalScroll(pageScroll)
                    .padding(horizontal = 24.dp, vertical = 8.dp),
            ) {
                when (page) {
                    0 -> Welcome()
                    1 -> Scan()
                    2 -> Privacy(vm, lock) { lock = it }
                    3 -> Ocr()
                    4 -> Support(vm) { showDonate = true }
                    else -> Done(vm)
                }
            }
        }

        Column(Modifier.navigationBarsPadding().padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 12.dp)) {
            val last = pager.targetPage == PAGES - 1
            Crossfade(last, label = "main") { done ->
                PrimaryButton(if (done) "Start adding cards" else "Next", onClick = {
                    if (done) finish(onAddFirstCard) else go(pager.currentPage + 1)
                })
            }
            AnimatedVisibility(last, enter = expandVertically() + fadeIn(), exit = shrinkVertically() + fadeOut()) {
                Row(Modifier.fillMaxWidth().padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SecondaryButton("Import cards", onClick = { finish(onImportApps) }, modifier = Modifier.weight(1f))
                    SecondaryButton("Go to wallet", onClick = { finish(onStart) }, modifier = Modifier.weight(1f))
                }
            }
        }
    }

    // Outside the pager, so the modal covers the whole screen
    if (showDonate) DonationModal(onDismiss = { showDonate = false }, vm = vm)
}

/** Back arrow and one continuous bar that follows your finger. */
@Composable
private fun Header(pager: PagerState, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedVisibility(
            pager.targetPage > 0,
            enter = expandHorizontally() + scaleIn() + fadeIn(),
            exit = shrinkHorizontally() + scaleOut() + fadeOut(),
        ) {
            Box(Modifier.padding(end = 16.dp)) {
                FilledIconButton(
                    onBack,
                    Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = C.Muted.copy(alpha = 0.18f)),
                ) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = C.Cream) }
            }
        }
        Box(Modifier.weight(1f).height(6.dp).clip(CircleShape).background(C.Muted.copy(alpha = 0.25f))) {
            val progress = (pager.currentPage + pager.currentPageOffsetFraction + 1) / PAGES
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress.coerceIn(0f, 1f)).clip(CircleShape).background(C.Yellow))
        }
    }
}

@Composable
private fun Title(title: AnnotatedString, sub: String) {
    Text(title, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.SemiBold, color = C.Cream)
    Text(sub, color = C.Muted, fontSize = 16.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 12.dp, bottom = 24.dp))
}

@Composable
private fun Title(title: String, sub: String) = Title(AnnotatedString(title), sub)

@Composable
private fun Info(rows: List<Pair<String, String>>) = Group {
    rows.forEachIndexed { i, (title, sub) ->
        if (i > 0) Sep()
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Cream)
            Text(sub, fontSize = 13.sp, color = C.Muted)
        }
    }
}

@Composable
private fun Welcome() {
    Title(buildAnnotatedString {
        append("Keep your\nloyalty ")
        withStyle(SpanStyle(background = C.Yellow, color = C.Ink)) { append(" safe ") }
    }, "Every store card and code in one place, private on your phone.")
    Box(Modifier.fillMaxWidth().height(300.dp)) { CardFan() }
}

@Composable
private fun Scan() {
    Title("Scan it once,\nuse it anywhere", "Cards stay only on your phone.")
    // Your artwork, unchanged
    Box(Modifier.fillMaxWidth().height(200.dp).clipToBounds(), contentAlignment = Alignment.Center) {
        Corners(Modifier.fillMaxSize())
        Column(Modifier.rotate(-5f).size(220.dp, 130.dp).clip(RoundedCornerShape(24.dp)).background(C.Orange).padding(16.dp)) {
            Text("Bloom & Ember", color = C.Ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(10.dp))
            Box(Modifier.fillMaxWidth().height(50.dp).clip(RoundedCornerShape(12.dp)).background(Color.White.copy(alpha = 0.85f)).padding(6.dp)) {
                val bmp = remember { Codes.bitmap("BLOOM482910", CodeFormat.CODE128, 400, 120) }
                if (bmp != null) Image(bmp.asImageBitmap(), "Code", Modifier.fillMaxSize(), contentScale = ContentScale.Fit, filterQuality = FilterQuality.None)
            }
        }
    }
    Spacer(Modifier.height(16.dp))
    Info(listOf("Use your camera" to "Any barcode or QR", "Or add it yourself" to "Pick a photo or type the number"))
}

@Composable
private fun Privacy(vm: AppViewModel, lock: Boolean, onLock: (Boolean) -> Unit) {
    val available = Auth.available(LocalContext.current)
    Title("Private by\ndesign", "No account needed. You can change these later in Settings.")
    ToggleRow("App lock", if (available) "Fingerprint or PIN" else "Set up a screen lock in Android first", lock && available) { onLock(it) }
    Spacer(Modifier.height(8.dp))
    ToggleRow("Text auto-fill", "Read card names from photos", vm.aiOcrEnabled) { vm.updateAiOcrEnabled(it) }
    Spacer(Modifier.height(8.dp))
    ToggleRow("Code detection", "Make digital codes from photos", vm.autoExtractBarcode) { vm.updateAutoExtractBarcode(it) }
}

@Composable
private fun Ocr() {
    Title("Reads cards on\nyour phone", "Nothing is sent to a server.")
    val mint = if (LocalCardamomPalette.current.isDark) C.Mint else Color(0xFF1E7E45)
    Group {
        Feature(Icons.Default.Lock, C.Accent, C.Yellow, "Offline and private", "No servers, no tracking")
        Sep()
        Feature(Icons.Default.Language, C.Orange, C.Orange, "Many scripts", "Latin, Devanagari and more")
        Sep()
        Feature(Icons.Default.AutoAwesome, mint, C.Mint, "Finds the details", "Names, dates and ID numbers")
        Sep()
        Feature(Icons.Default.Storage, C.Purple, C.Purple, "Ready now", "ML Kit built in, PaddleOCR optional in Settings")
    }
}

@Composable
private fun Feature(icon: ImageVector, tint: Color, bg: Color, title: String, sub: String) {
    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clip(RoundedCornerShape(10.dp)).background(bg.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = tint, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = C.Cream)
            Text(sub, fontSize = 13.sp, color = C.Muted)
        }
    }
}

@Composable
private fun Support(vm: AppViewModel, onDonate: () -> Unit) {
    val ctx = LocalContext.current
    fun open(action: () -> Unit) {
        vm.external()
        action()
    }
    Title("Meet the\ndeveloper", "Hi there! I am a college student building Cardamom independently. I'd love to connect, get feedback, and network!")
    Group {
        SettingLinkRow(title = "LinkedIn", subtitle = SupportLinks.LINKEDIN_DISPLAY, onClick = { open { SupportLinks.openUrl(ctx, SupportLinks.LINKEDIN) } })
        Sep()
        SettingLinkRow(title = "GitHub", subtitle = SupportLinks.GITHUB_DISPLAY, onClick = { open { SupportLinks.openUrl(ctx, SupportLinks.GITHUB) } })
        Sep()
        SettingLinkRow(title = "Personal Website", subtitle = SupportLinks.WEBSITE_DISPLAY, onClick = { open { SupportLinks.openUrl(ctx, SupportLinks.WEBSITE) } })
        Sep()
        SettingLinkRow(title = "Email", subtitle = SupportLinks.EMAIL, onClick = { open { SupportLinks.sendEmail(ctx) } })
    }
    Spacer(Modifier.height(10.dp))
    Row(
        Modifier.fillMaxWidth().surfaceCard(RoundedCornerShape(14.dp)).clickable(onClick = onDonate).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Default.Favorite, null, tint = C.Orange, modifier = Modifier.size(16.dp))
        Spacer(Modifier.width(10.dp))
        Text("Want to support Cardamom?", fontSize = 13.sp, color = C.Muted, modifier = Modifier.weight(1f))
        Text("Donate", color = C.Accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Done(vm: AppViewModel) {
    Box(Modifier.size(64.dp).clip(RoundedCornerShape(20.dp)).background(C.Yellow), contentAlignment = Alignment.Center) {
        Icon(Icons.Default.Check, "Setup complete", tint = C.Ink, modifier = Modifier.size(32.dp))
    }
    Spacer(Modifier.height(24.dp))
    Title("You’re all set", "Your wallet is ready.")
    Group {
        Row2("App lock") { Text(if (vm.pendingLock) "Fingerprint / PIN" else "Off", color = if (vm.pendingLock) C.Mint else C.Muted) }
        Sep()
        Row2("Text entry") { Text(if (vm.aiOcrEnabled) "On-device OCR" else "Manual", color = if (vm.aiOcrEnabled) C.Mint else C.Accent) }
        Sep()
        Row2("Barcode and QR") { Text(if (vm.autoExtractBarcode) "Auto-extract" else "Manual", color = if (vm.autoExtractBarcode) C.Mint else C.Muted) }
    }
    Text(
        "Tip: enter cards manually, scan codes, or import from Catima, zCard, .pkpass and more.",
        color = C.Muted, fontSize = 13.sp, modifier = Modifier.padding(top = 16.dp),
    )
}

@Composable
fun UnlockScreen(vm: AppViewModel) {
    val ctx = LocalContext.current
    val act = ctx.findActivity() as? FragmentActivity
    val authenticatorAvailable = Auth.available(ctx)
    var showNoAuthenticator by remember { mutableStateOf(!authenticatorAvailable) }
    fun go(credentialOnly: Boolean) {
        if (!Auth.available(ctx)) { showNoAuthenticator = true; return }
        if (act == null) { showNoAuthenticator = true; return }
        Auth.prompt(act, credentialOnly) { vm.locked = false }
    }
    LaunchedEffect(Unit) { if (authenticatorAvailable) go(false) }

    if (showNoAuthenticator) {
        // Fail-closed UI: do NOT silently unlock. The user must explicitly
        // choose to continue without a lock (e.g. no PIN/biometric enrolled),
        // which is a conscious downgrade, not an automatic bypass.
        val noAuthScroll = rememberScrollState()
        Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp)) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                val minH = maxHeight
                Column(
                    Modifier
                        .fillMaxWidth()
                        .verticalFadingEdge(noAuthScroll, topFade = 16.dp, bottomFade = 20.dp)
                        .verticalScroll(noAuthScroll)
                        .defaultMinSize(minHeight = minH),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    AppIcon(80.dp)
                    Text(
                        text = "No screen lock set up",
                        fontSize = 28.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 24.dp),
                    )
                    Text(
                        "Cardamom lock is on, but this device has no PIN, password or biometrics enrolled. Set one up in Android Settings, or continue without the app lock.",
                        color = C.Muted, fontSize = 16.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.padding(top = 10.dp, bottom = 16.dp),
                    )
                }
            }
            PrimaryButton("Continue without app lock", { vm.locked = false })
            Spacer(Modifier.height(10.dp))
            SecondaryButton("Try again", { go(false) })
        }
        return
    }

    val unlockScroll = rememberScrollState()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 28.dp, vertical = 24.dp)) {
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val minH = maxHeight
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalFadingEdge(unlockScroll, topFade = 16.dp, bottomFade = 20.dp)
                    .verticalScroll(unlockScroll)
                    .defaultMinSize(minHeight = minH),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                AppIcon(80.dp)
                Text(
                    text = "Welcome back",
                    fontSize = 32.sp,
                    lineHeight = 38.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 24.dp),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    "Unlock to see your cards",
                    color = C.Muted,
                    fontSize = 17.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Spacer(Modifier.height(40.dp))
                Column(Modifier.clip(RoundedCornerShape(16.dp)).clickable { go(false) }.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    FingerprintIcon()
                    Spacer(Modifier.height(12.dp))
                    Text("Unlock with fingerprint", fontSize = 17.sp, maxLines = 1, textAlign = TextAlign.Center)
                }
            }
        }
        SecondaryButton("Use PIN instead", onClick = { go(true) })
    }
}
