package com.shrivatsav.cardamom

import android.graphics.Color as AndroidColor
import android.graphics.drawable.ColorDrawable
import android.os.Bundle
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.fragment.app.FragmentActivity
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()

    private fun applyEdgeToEdge(isDark: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = if (isDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
            navigationBarStyle = if (isDark) SystemBarStyle.dark(AndroidColor.TRANSPARENT)
            else SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT),
        )
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
        window.setBackgroundDrawable(ColorDrawable(if (isDark) 0xFF161616.toInt() else 0xFFF8F6F1.toInt()))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        applyEdgeToEdge(isDark = vm.theme != AppTheme.LIGHT)
        setContent {
            val isDark = when (vm.theme) {
                AppTheme.SYSTEM -> isSystemInDarkTheme()
                AppTheme.DARK -> true
                AppTheme.LIGHT -> false
            }

            DisposableEffect(isDark) {
                applyEdgeToEdge(isDark)
                onDispose {}
            }

            val secure = vm.screenSecurity || vm.locked
            DisposableEffect(secure) {
                if (secure) {
                    window.setFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE, android.view.WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_SECURE)
                }
                onDispose {}
            }

            CardamomTheme(isDark = isDark) {
                Surface(Modifier.fillMaxSize(), color = C.Bg, contentColor = C.Cream) {
                    AppRoot(vm)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        vm.onForeground()
    }

    override fun onStop() {
        super.onStop()
        vm.onBackground()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }
}

@Composable
fun AppRoot(vm: AppViewModel) {
    val nav = rememberNavController()
    val start = remember { if (!vm.onboarded) "onboarding" else "wallet" }
    val idArg = listOf(navArgument("id") { type = NavType.StringType })
    val ctx = androidx.compose.ui.platform.LocalContext.current

    LaunchedEffect(vm.onboarded) {
        if (!vm.onboarded && nav.currentDestination?.route != "onboarding") {
            nav.navigate("onboarding") {
                popUpTo(0) { inclusive = true }
            }
        }
    }

    LaunchedEffect(vm.locked) {
        val act = ctx.findActivity()
        if (!vm.locked && vm.onboarded) {
            val cardId = act?.intent?.getStringExtra("open_card_id")
            if (!cardId.isNullOrBlank()) {
                act.intent.removeExtra("open_card_id")
                nav.navigate("detail/$cardId")
            } else if (act?.intent?.getStringExtra("shortcut") == "scan") {
                act.intent.removeExtra("shortcut")
                nav.navigate("scan")
            }
            vm.checkPeriodicSupportPrompt()
        }
    }
    Box(Modifier.fillMaxSize()) {
        if (vm.locked) {
            UnlockScreen(vm)
        } else {
            NavHost(
                navController = nav,
                startDestination = start,
                modifier = Modifier.fillMaxSize(),
                enterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { it / 12 },
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ) + fadeIn(tween(180))
                },
                exitTransition = {
                    slideOutHorizontally(
                        targetOffsetX = { -it / 16 },
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(140))
                },
                popEnterTransition = {
                    slideInHorizontally(
                        initialOffsetX = { -it / 12 },
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ) + fadeIn(tween(180))
                },
                popExitTransition = {
                    slideOutHorizontally(
                        targetOffsetX = { it / 16 },
                        animationSpec = tween(200, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(140))
                },
            ) {
                composable("onboarding") {
                    OnboardingFlow(
                        vm = vm,
                        onStart = {
                            nav.navigate("wallet") {
                                popUpTo(0) { inclusive = true }
                            }
                        },
                        onAddFirstCard = {
                            nav.navigate("wallet") {
                                popUpTo(0) { inclusive = true }
                            }
                            nav.navigate("scan")
                        },
                        onImportApps = {
                            nav.navigate("wallet") {
                                popUpTo(0) { inclusive = true }
                            }
                            nav.navigate("import_apps")
                        },
                    )
                }
                composable("wallet") {
                    WalletScreen(
                        vm = vm,
                        onAddCard = { nav.navigate("scan") },
                        onAddManualCard = {
                            vm.startManualCard()
                            nav.navigate("edit/new")
                        },
                        onImportApps = { nav.navigate("import_apps") },
                        onAddDocument = { nav.navigate("scan_doc") },
                        onOpenCard = { nav.navigate("detail/$it") },
                        onOpenDoc = { nav.navigate("doc_detail/$it") },
                        onEditCard = { nav.navigate("edit/$it") },
                        onShareCard = { nav.navigate("share/$it") },
                        onEditDoc = { nav.navigate("doc_edit/$it") },
                        onSettings = { nav.navigate("settings") },
                    )
                }
                composable("scan") {
                    ScanScreen(vm, isDocument = false, onBack = { nav.popBackStack() }, onCode = { nav.navigate("edit/new") }, onImported = { nav.navigate("review") })
                }
                composable(
                    "scan?doc={doc}",
                    arguments = listOf(navArgument("doc") { type = NavType.BoolType; defaultValue = false }),
                ) { e ->
                    val isDoc = e.arguments?.getBoolean("doc") ?: false
                    ScanScreen(
                        vm = vm,
                        isDocument = isDoc,
                        onBack = { nav.popBackStack() },
                        onCode = { nav.navigate(if (isDoc) "doc_upload" else "edit/new") },
                        onImported = { nav.navigate(if (isDoc) "doc_upload" else "review") },
                    )
                }
                composable("review") { ReviewScreen(vm, onBack = { nav.popBackStack() }, onNext = { nav.navigate("edit/new") }) }
                composable("edit/{id}", arguments = idArg) { e ->
                    val routeId = e.arguments?.getString("id") ?: "new"
                    EditScreen(
                        vm = vm,
                        id = routeId,
                        onBack = { nav.popBackStack() },
                        onSaved = { savedId ->
                            if (routeId == "new") {
                                nav.navigate("detail/$savedId") {
                                    popUpTo("wallet") { inclusive = false }
                                }
                            } else {
                                nav.popBackStack()
                            }
                        },
                    )
                }
                composable("detail/{id}", arguments = idArg) { e ->
                    val id = e.arguments?.getString("id") ?: ""
                    DetailScreen(
                        vm = vm,
                        id = id,
                        onBack = {
                            nav.navigate("wallet") {
                                popUpTo("wallet") { inclusive = true }
                            }
                        },
                        onEdit = { nav.navigate("edit/$id") },
                        onShare = { nav.navigate("share/$id") }
                    )
                }
                composable("share/{id}", arguments = idArg) { e ->
                    ShareScreen(vm, e.arguments?.getString("id") ?: "", onBack = { nav.popBackStack() })
                }
                composable("scan_doc") {
                    DocumentScanScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onScanWithCamera = { nav.navigate("scan?doc=true") },
                        onScanned = {
                            nav.navigate("doc_upload")
                        },
                    )
                }
                composable("doc_upload") {
                    DocumentUploadScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onUploaded = { id ->
                            nav.navigate("doc_detail/$id") {
                                popUpTo("wallet")
                            }
                        },
                    )
                }
                composable("doc_detail/{id}", arguments = idArg) { e ->
                    val id = e.arguments?.getString("id") ?: ""
                    DocumentDetailScreen(
                        vm = vm,
                        id = id,
                        onBack = {
                            nav.navigate("wallet") {
                                popUpTo("wallet") { inclusive = true }
                            }
                        },
                        onEdit = { nav.navigate("doc_edit/$id") },
                    )
                }
                composable("doc_edit/{id}", arguments = idArg) { e ->
                    val id = e.arguments?.getString("id") ?: ""
                    DocumentEditScreen(
                        vm = vm,
                        id = id,
                        onBack = { nav.popBackStack() },
                        onSaved = { nav.popBackStack() },
                    )
                }
                composable("settings") {
                    SettingsScreen(
                        vm,
                        onBack = { nav.popBackStack() },
                        onBackup = { nav.navigate("backup") },
                        onImportApps = { nav.navigate("import_apps") },
                    )
                }
                composable("backup") { BackupScreen(vm, onBack = { nav.popBackStack() }) }
                composable("import_apps") {
                    ImportAppsScreen(
                        vm = vm,
                        onBack = { nav.popBackStack() },
                        onDone = {
                            nav.navigate("wallet") {
                                popUpTo("wallet") { inclusive = true }
                            }
                        },
                    )
                }
            }
        }
        vm.busyText?.let { BusyOverlay(it) }
        if (vm.showPeriodicSupportModal && !vm.locked && vm.onboarded) {
            PeriodicSupportModal(
                onDismiss = { vm.dismissPeriodicSupportModal() },
                onSupport = { vm.openDonationFromSupportModal() },
                onConnect = {
                    vm.dismissPeriodicSupportModal()
                    vm.external()
                    SupportLinks.openUrl(ctx, SupportLinks.LINKEDIN)
                },
            )
        }
        if (vm.showDonationModal) {
            DonationModal(
                onDismiss = { vm.showDonationModal = false },
                vm = vm,
            )
        }
    }
}
