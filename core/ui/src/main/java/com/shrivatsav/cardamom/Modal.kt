package com.shrivatsav.cardamom

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.widget.Toast
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/**
 * Removes native system bar contrast scrims and enables edge-to-edge layout
 * inside full-screen Compose dialogs so overlays match the app seamlessly.
 */
@Composable
fun EdgeToEdgeDialogWindow(
    isDark: Boolean = LocalCardamomPalette.current.isDark,
    clearNativeDim: Boolean = false,
) {
    val view = LocalView.current
    SideEffect {
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
        WindowCompat.setDecorFitsSystemWindows(window, false)
        window.statusBarColor = AndroidColor.TRANSPARENT
        window.navigationBarColor = AndroidColor.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        window.isStatusBarContrastEnforced = false
        if (clearNativeDim) {
            window.setDimAmount(0f)
        }
        val controller = WindowInsetsControllerCompat(window, view)
        controller.isAppearanceLightStatusBars = !isDark
        controller.isAppearanceLightNavigationBars = !isDark
    }
}

/**
 * Signature custom floating modal for Cardamom.
 * All 4 sides disconnected from screen edges, floating over a dimmed backdrop
 * with a clean surface background, crisp border outline, and raised/muted controls.
 */
@Composable
fun CardamomModal(
    onDismiss: () -> Unit,
    title: String? = null,
    subtitle: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val isDark = LocalCardamomPalette.current.isDark
    val modalBg = if (isDark) Color(0xFF1D1D1D) else Color(0xFFFFFFFF)
    val textPrimary = if (isDark) Color(0xFFFBF3E4) else Color(0xFF1A1917)
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible) 0.58f else 0f,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "modalScrim",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        EdgeToEdgeDialogWindow(isDark = true, clearNativeDim = true)
        ProvideTextStyle(TextStyle(fontFamily = GoogleSansFlexFamily)) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss,
                    )
                    .background(Color.Black.copy(alpha = scrimAlpha))
                    .systemBarsPadding()
                    .imePadding()
                    .padding(horizontal = 16.dp, vertical = 20.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                AnimatedVisibility(
                    visible = visible,
                    enter = fadeIn(tween(180)) + slideInVertically(
                        initialOffsetY = { it / 5 },
                        animationSpec = tween(220, easing = FastOutSlowInEasing),
                    ),
                ) {
                    // Floating disconnected sheet
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                        shape = RoundedCornerShape(28.dp),
                        color = modalBg,
                        contentColor = textPrimary,
                        tonalElevation = 0.dp,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 22.dp, vertical = 20.dp),
                        ) {
                            // Small floating indicator pill
                            Box(
                                modifier = Modifier
                                    .size(36.dp, 4.dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(if (isDark) Color(0xFF363636) else Color(0xFFD6D1C7))
                                    .align(Alignment.CenterHorizontally),
                            )
                            Spacer(Modifier.height(16.dp))

                            // Title header
                            if (!title.isNullOrBlank()) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = title,
                                            fontSize = 21.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = textPrimary,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (!subtitle.isNullOrBlank()) {
                                            Spacer(Modifier.height(4.dp))
                                            Text(
                                                text = subtitle,
                                                fontSize = 13.sp,
                                                color = if (isDark) Color(0xFF8E8E93) else Color(0xFF78746B),
                                                lineHeight = 17.sp,
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    CircleIcon(Icons.Default.Close, "Close", onDismiss)
                                }
                                Spacer(Modifier.height(18.dp))
                            }

                            // Main modal content (scrollable when taller than viewport or IME)
                            val modalScroll = rememberScrollState()
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                                    .verticalFadingEdge(modalScroll, topFade = 14.dp, bottomFade = 18.dp)
                                    .verticalScroll(modalScroll),
                                content = content,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Custom selection modal with floating pill-styled options and raised/muted buttons.
 * Used for Theme, Lock Timeout, etc.
 */
@Composable
fun <T> CardamomSelectModal(
    title: String,
    subtitle: String? = null,
    options: List<T>,
    selected: T,
    optionLabel: (T) -> String,
    optionDescription: ((T) -> String?)? = null,
    onSelect: (T) -> Unit,
    onDismiss: () -> Unit,
) {
    CardamomModal(onDismiss = onDismiss, title = title, subtitle = subtitle) {
        val isDark = LocalCardamomPalette.current.isDark

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            options.forEach { item ->
                val isSelected = item == selected
                val desc = optionDescription?.invoke(item)

                val itemBg = when {
                    isSelected && isDark -> Color(0xFF2E2C25)
                    isSelected && !isDark -> Color(0xFFEDE9DF)
                    isDark -> Color(0xFF262626)
                    else -> Color(0xFFF6F3EB)
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(itemBg)
                        .then(
                            if (isSelected) {
                                Modifier.border(
                                    width = 1.5.dp,
                                    color = C.Yellow,
                                    shape = RoundedCornerShape(20.dp),
                                )
                            } else Modifier
                        )
                        .clickable { onSelect(item) }
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = optionLabel(item),
                            fontSize = 16.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = when {
                                isSelected -> C.Accent
                                isDark -> Color(0xFFF5F5F7)
                                else -> Color(0xFF1A1917)
                            },
                        )
                        if (!desc.isNullOrBlank()) {
                            Spacer(Modifier.height(3.dp))
                            Text(
                                text = desc,
                                fontSize = 13.sp,
                                color = if (isDark) Color(0xFF8E8E93) else Color(0xFF78746B),
                                lineHeight = 17.sp,
                            )
                        }
                    }

                    if (isSelected) {
                        Spacer(Modifier.width(12.dp))
                        Box(
                            modifier = Modifier
                                .size(24.dp)
                                .clip(CircleShape)
                                .background(C.Yellow),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = Color.Black,
                                modifier = Modifier.size(15.dp),
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

/**
 * Custom confirmation modal for destructive or high-intent operations.
 */
@Composable
fun CardamomConfirmModal(
    title: String,
    message: String,
    confirmText: String = "Confirm",
    confirmColor: Color = C.Yellow,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    CardamomModal(onDismiss = onDismiss, title = title) {
        val isDark = LocalCardamomPalette.current.isDark

        Text(
            text = message,
            color = if (isDark) Color(0xFF9E9EA4) else Color(0xFF6E6A63),
            fontSize = 15.sp,
            lineHeight = 21.sp,
        )
        Spacer(Modifier.height(24.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SecondaryButton(
                text = "Cancel",
                onClick = onDismiss,
                modifier = Modifier.weight(1f),
            )
            val defaultPrimaryBg = if (isDark) Color(0xFFFBF3E4) else Color(0xFF1A1917)
            val defaultPrimaryFg = if (isDark) Color(0xFF161616) else Color(0xFFFBF3E4)
            val useCustomColor = confirmColor != C.Yellow
            PrimaryButton(
                text = confirmText,
                onClick = onConfirm,
                modifier = Modifier.weight(1f),
                container = if (useCustomColor) confirmColor else defaultPrimaryBg,
                content = if (useCustomColor) (if (isDark) Color(0xFF161616) else Color.White) else defaultPrimaryFg,
            )
        }
        Spacer(Modifier.height(4.dp))
    }
}

/**
 * Custom modal for displaying QR code links or raw code contents with copy button.
 */
@Composable
fun CardamomLinkModal(
    title: String,
    content: String,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val isDark = LocalCardamomPalette.current.isDark

    CardamomModal(onDismiss = onDismiss, title = title) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(if (isDark) Color(0xFF262626) else Color(0xFFF5F3EC))

                .padding(16.dp),
        ) {
            Text(
                text = content,
                color = if (isDark) Color(0xFFF5F5F7) else Color(0xFF1A1917),
                fontSize = 14.sp,
                lineHeight = 20.sp,
            )
        }
        Spacer(Modifier.height(20.dp))
        PrimaryButton(
            text = "Copy to clipboard",
            onClick = {
                val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                clipboard?.setPrimaryClip(ClipData.newPlainText(title, content))
                Toast.makeText(ctx, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                onDismiss()
            },
        )
        Spacer(Modifier.height(4.dp))
    }
}

@Composable
fun ItemPreviewToolbarModal(
    onDismiss: () -> Unit,
    actions: Set<String>,
    onAction: (String) -> Unit,
    isPinned: Boolean = false,
    content: @Composable () -> Unit,
) {
    val isDark = LocalCardamomPalette.current.isDark
    val toolbarBg = if (isDark) Color(0xFF1D1D1D) else Color(0xFFFFFFFF)
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val scale by animateFloatAsState(
        targetValue = if (visible) 1f else 0.94f,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "previewScale",
    )
    val scrimAlpha by animateFloatAsState(
        targetValue = if (visible) 0.62f else 0f,
        animationSpec = tween(180, easing = FastOutSlowInEasing),
        label = "previewScrim",
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        EdgeToEdgeDialogWindow(isDark = true, clearNativeDim = true)
        ProvideTextStyle(TextStyle(fontFamily = GoogleSansFlexFamily)) {
            Box(Modifier.fillMaxSize()) {
                // Backdrop scrim that dismisses on click
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onDismiss,
                        ),
                )

                // Centered preview and action toolbar
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .systemBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 32.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { scaleX = scale; scaleY = scale }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = {},
                            ),
                    ) {
                        // Preview container
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(28.dp)),
                        ) {
                            content()
                        }

                        Spacer(Modifier.height(18.dp))

                        // Floating quick actions toolbar
                        Surface(
                            shape = RoundedCornerShape(28.dp),
                            color = toolbarBg,
                            tonalElevation = 0.dp,
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                val allActions = listOf(
                                    "pin" to ((if (isPinned) "Unpin" else "Pin") to Icons.Default.PushPin),
                                    "edit" to ("Edit" to Icons.Default.Edit),
                                    "share" to ("Share" to Icons.Default.Share),
                                    "details" to ("Details" to Icons.Default.Visibility),
                                    "delete" to ("Delete" to Icons.Default.Delete),
                                )

                                allActions.filter { actions.contains(it.first) }.forEach { (id, pair) ->
                                    val (label, icon) = pair
                                    val isDelete = id == "delete"
                                    val isPin = id == "pin"
                                    val tint = when {
                                        isDelete -> C.Danger
                                        isPin && isPinned -> C.Accent
                                        isDark -> Color(0xFFF5F5F7)
                                        else -> Color(0xFF161616)
                                    }

                                    Box(
                                        modifier = Modifier
                                            .size(46.dp)
                                            .clip(CircleShape)
                                            .clickable {
                                                onAction(id)
                                                onDismiss()
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = label,
                                            tint = tint,
                                            modifier = Modifier.size(22.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
