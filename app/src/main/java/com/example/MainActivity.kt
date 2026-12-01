package com.example

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import android.view.ViewGroup
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Web
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Web
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.AppTab
import com.example.ui.components.ClearCookiesConfirmDialog
import com.example.ui.components.PipMiniDeck
import com.example.ui.components.SlotConfigDialog
import com.example.ui.components.StealthOledOverlay
import com.example.ui.screens.DeckScreen
import com.example.ui.screens.PowerScreen
import com.example.ui.screens.ViewerOverlayChrome
import com.example.ui.theme.SessionDeckTheme
import com.example.viewmodel.SessionDeckViewModel

class MainActivity : ComponentActivity() {

    private val viewModel: SessionDeckViewModel by viewModels()
    private val isInPipModeState = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val uiState by viewModel.uiState.collectAsStateWithLifecycle()

            LaunchedEffect(uiState.performance.useDarkTheme) {
                val style = if (uiState.performance.useDarkTheme) {
                    SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT
                    )
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
            }

            // Keep screen awake & dim brightness during OLED Stealth Mode
            DisposableEffect(uiState.performance.keepScreenAwake, uiState.isStealthMode) {
                if (uiState.performance.keepScreenAwake || uiState.isStealthMode) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }

                val attrs = window.attributes
                attrs.screenBrightness = if (uiState.isStealthMode) {
                    0.01f
                } else {
                    WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
                }
                window.attributes = attrs

                onDispose {}
            }

            // Sync Android 12+ auto-enter PiP params whenever toggle or online session count changes
            LaunchedEffect(uiState.performance.autoEnterPipOnMinimize, uiState.onlineCount) {
                updatePipParams(
                    autoEnter = uiState.performance.autoEnterPipOnMinimize && uiState.onlineCount > 0
                )
            }

            SessionDeckTheme(darkTheme = uiState.performance.useDarkTheme) {
                SessionDeckRoot(
                    viewModel = viewModel,
                    isInPipMode = isInPipModeState.value,
                    onEnterPipMode = ::enterPipMode,
                    onOpenBatterySettings = ::openSystemBatterySettings
                )
            }
        }
    }

    override fun onPause() {
        // Persist cookies without pausing WebView timers so background sessions stay online
        viewModel.flushCookies()
        super.onPause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        val state = viewModel.uiState.value
        // On Android 8–11, enter PiP from onUserLeaveHint; Android 12+ handles it smoothly via setAutoEnterEnabled
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S &&
            state.performance.autoEnterPipOnMinimize &&
            state.onlineCount > 0 &&
            !isInPictureInPictureMode
        ) {
            enterPipMode()
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        isInPipModeState.value = isInPictureInPictureMode
        viewModel.setPipMode(isInPictureInPictureMode)
    }

    private fun buildPipParams(autoEnter: Boolean): PictureInPictureParams? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return null
        val builder = PictureInPictureParams.Builder()
            .setAspectRatio(Rational(16, 9))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setAutoEnterEnabled(autoEnter)
            builder.setSeamlessResizeEnabled(true)
        }
        return builder.build()
    }

    private fun updatePipParams(autoEnter: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            buildPipParams(autoEnter)?.let { setPictureInPictureParams(it) }
        }
    }

    private fun enterPipMode() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        if (!packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)) return
        runCatching {
            val state = viewModel.uiState.value
            val params = buildPipParams(
                autoEnter = state.performance.autoEnterPipOnMinimize && state.onlineCount > 0
            ) ?: return
            enterPictureInPictureMode(params)
        }
    }

    private fun openSystemBatterySettings() {
        val primaryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        val fallbackIntent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null)
        )
        runCatching {
            startActivity(primaryIntent)
        }.onFailure {
            runCatching { startActivity(fallbackIntent) }
        }
    }
}

@Composable
private fun SessionDeckRoot(
    viewModel: SessionDeckViewModel,
    isInPipMode: Boolean,
    onEnterPipMode: () -> Unit,
    onOpenBatterySettings: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        // Service still functions cleanly even if notification permission is declined
    }

    fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissSnackbar()
    }

    // Back handling for stealth mode, viewer backstack, and secondary tabs
    BackHandler(enabled = uiState.isStealthMode || uiState.currentTab != AppTab.DECK) {
        when {
            uiState.isStealthMode -> viewModel.toggleStealthMode(false)
            uiState.currentTab == AppTab.VIEWER -> {
                if (!viewModel.goBackInCurrentViewer()) {
                    viewModel.selectTab(AppTab.DECK)
                }
            }
            else -> viewModel.selectTab(AppTab.DECK)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val useNavigationRail = maxWidth >= 720.dp

            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets.safeDrawing,
                snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                bottomBar = {
                    if (!useNavigationRail && !uiState.isStealthMode && !isInPipMode) {
                        NavigationBar(
                            containerColor = MaterialTheme.colorScheme.surface
                        ) {
                            NavigationBarItem(
                                selected = uiState.currentTab == AppTab.DECK,
                                onClick = { viewModel.selectTab(AppTab.DECK) },
                                icon = {
                                    BadgedBox(
                                        badge = {
                                            if (uiState.onlineCount > 0) {
                                                Badge { Text("${uiState.onlineCount}") }
                                            }
                                        }
                                    ) {
                                        Icon(
                                            imageVector = if (uiState.currentTab == AppTab.DECK) {
                                                Icons.Rounded.GridView
                                            } else {
                                                Icons.Outlined.GridView
                                            },
                                            contentDescription = stringResource(R.string.nav_deck)
                                        )
                                    }
                                },
                                label = { Text(stringResource(R.string.nav_deck)) },
                                modifier = Modifier.testTag("nav_tab_deck")
                            )

                            NavigationBarItem(
                                selected = uiState.currentTab == AppTab.VIEWER,
                                onClick = { viewModel.selectTab(AppTab.VIEWER) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.currentTab == AppTab.VIEWER) {
                                            Icons.Rounded.Web
                                        } else {
                                            Icons.Outlined.Web
                                        },
                                        contentDescription = stringResource(R.string.nav_viewer)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_viewer)) },
                                modifier = Modifier.testTag("nav_tab_viewer")
                            )

                            NavigationBarItem(
                                selected = uiState.currentTab == AppTab.POWER,
                                onClick = { viewModel.selectTab(AppTab.POWER) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.currentTab == AppTab.POWER) {
                                            Icons.Rounded.Bolt
                                        } else {
                                            Icons.Outlined.Bolt
                                        },
                                        contentDescription = stringResource(R.string.nav_power)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_power)) },
                                modifier = Modifier.testTag("nav_tab_power")
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    if (useNavigationRail && !uiState.isStealthMode && !isInPipMode) {
                        NavigationRail(
                            containerColor = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.fillMaxHeight()
                        ) {
                            NavigationRailItem(
                                selected = uiState.currentTab == AppTab.DECK,
                                onClick = { viewModel.selectTab(AppTab.DECK) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.currentTab == AppTab.DECK) {
                                            Icons.Rounded.GridView
                                        } else {
                                            Icons.Outlined.GridView
                                        },
                                        contentDescription = stringResource(R.string.nav_deck)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_deck)) },
                                modifier = Modifier.testTag("rail_tab_deck")
                            )
                            NavigationRailItem(
                                selected = uiState.currentTab == AppTab.VIEWER,
                                onClick = { viewModel.selectTab(AppTab.VIEWER) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.currentTab == AppTab.VIEWER) {
                                            Icons.Rounded.Web
                                        } else {
                                            Icons.Outlined.Web
                                        },
                                        contentDescription = stringResource(R.string.nav_viewer)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_viewer)) },
                                modifier = Modifier.testTag("rail_tab_viewer")
                            )
                            NavigationRailItem(
                                selected = uiState.currentTab == AppTab.POWER,
                                onClick = { viewModel.selectTab(AppTab.POWER) },
                                icon = {
                                    Icon(
                                        imageVector = if (uiState.currentTab == AppTab.POWER) {
                                            Icons.Rounded.Bolt
                                        } else {
                                            Icons.Outlined.Bolt
                                        },
                                        contentDescription = stringResource(R.string.nav_power)
                                    )
                                },
                                label = { Text(stringResource(R.string.nav_power)) },
                                modifier = Modifier.testTag("rail_tab_power")
                            )
                        }
                    }

                    // Main Viewport Stack:
                    // Layer 0: Permanently mounted 6-WebView host container (NEVER detaches on tab change!)
                    // Layer 1: Active screen UI (opaque on Deck/Power, transparent viewport hole on Viewer)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        var viewerHeaderHeightPx by remember { mutableIntStateOf(0) }
                        val viewerTopPadding = with(LocalDensity.current) {
                            if (uiState.currentTab == AppTab.VIEWER) viewerHeaderHeightPx.toDp() else 0.dp
                        }

                        AndroidView(
                            factory = {
                                val host = viewModel.sessionPool.hostContainer
                                (host.parent as? ViewGroup)?.removeView(host)
                                host
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = viewerTopPadding)
                                .testTag("webview_host_container")
                        )

                        if (!isInPipMode) {
                            when (uiState.currentTab) {
                                AppTab.DECK -> {
                                    DeckScreen(
                                        uiState = uiState,
                                        onStartAll = {
                                            requestNotificationPermissionIfNeeded()
                                            viewModel.startAllSlots()
                                        },
                                        onStopAll = viewModel::stopAllSlots,
                                        onCyclePowerPreset = viewModel::cycleQuickPowerPreset,
                                        onEnterStealthMode = { viewModel.toggleStealthMode(true) },
                                        onEnterPipMode = onEnterPipMode,
                                        onStartSlot = { slotIndex ->
                                            requestNotificationPermissionIfNeeded()
                                            viewModel.startSlot(slotIndex)
                                        },
                                        onStopSlot = viewModel::stopSlot,
                                        onOpenSlot = { slotIndex ->
                                            viewModel.selectViewerSlot(slotIndex, openViewer = true)
                                        },
                                        onReloadSlot = viewModel::reloadSlot,
                                        onConfigureSlot = viewModel::openSlotConfigDialog
                                    )
                                }

                                AppTab.VIEWER -> {
                                    ViewerOverlayChrome(
                                        uiState = uiState,
                                        onHeaderHeightMeasured = { viewerHeaderHeightPx = it },
                                        onSelectSlot = { slotIndex ->
                                            viewModel.selectViewerSlot(slotIndex, openViewer = true)
                                        },
                                        onStartSlot = { slotIndex ->
                                            requestNotificationPermissionIfNeeded()
                                            viewModel.startSlot(slotIndex)
                                        },
                                        onStopSlot = viewModel::stopSlot,
                                        onReloadSlot = viewModel::reloadSlot,
                                        onToggleMute = viewModel::toggleSlotMute,
                                        onToggleDesktopUa = viewModel::toggleSlotDesktopUa,
                                        onToggleBoostViewed = {
                                            viewModel.updatePerformance {
                                                it.copy(boostViewedTab = !it.boostViewedTab)
                                            }
                                        },
                                        onConfigureSlot = viewModel::openSlotConfigDialog
                                    )
                                }

                                AppTab.POWER -> {
                                    PowerScreen(
                                        uiState = uiState,
                                        onSelectPreset = viewModel::selectPowerPreset,
                                        onUpdatePerformance = viewModel::updatePerformance,
                                        onToggleForegroundService = { enabled ->
                                            if (enabled) requestNotificationPermissionIfNeeded()
                                            viewModel.updatePerformance {
                                                it.copy(foregroundGuardEnabled = enabled)
                                            }
                                        },
                                        onEnterStealthMode = { viewModel.toggleStealthMode(true) },
                                        onEnterPipMode = onEnterPipMode,
                                        onOpenBatterySettings = onOpenBatterySettings
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Compact dark OLED PiP Mini-Deck overlay (keeps hostContainer attached & resumed underneath!)
        if (isInPipMode) {
            PipMiniDeck(uiState = uiState)
        }

        // Full-screen OLED Black Stealth Power Saver Overlay
        if (uiState.isStealthMode && !isInPipMode) {
            StealthOledOverlay(
                uiState = uiState,
                onExitStealth = { viewModel.toggleStealthMode(false) }
            )
        }

        // Slot Configuration Modal Dialog
        val editingIndex = uiState.editingSlotIndex
        if (editingIndex != null) {
            val editingSlot = uiState.slotConfigs.firstOrNull { it.slotIndex == editingIndex }
            if (editingSlot != null) {
                SlotConfigDialog(
                    slot = editingSlot,
                    onDismiss = viewModel::closeSlotConfigDialog,
                    onSave = viewModel::saveSlotConfig,
                    onClearCookies = {
                        viewModel.closeSlotConfigDialog()
                        viewModel.requestClearSlotCookies(editingSlot.slotIndex)
                    }
                )
            }
        }

        // Isolated Cookie Clear Confirmation Dialog
        val clearingIndex = uiState.clearingCookiesSlotIndex
        if (clearingIndex != null) {
            val clearingSlot = uiState.slotConfigs.firstOrNull { it.slotIndex == clearingIndex }
            if (clearingSlot != null) {
                ClearCookiesConfirmDialog(
                    slot = clearingSlot,
                    onDismiss = viewModel::cancelClearSlotCookies,
                    onConfirm = viewModel::confirmClearSlotCookies
                )
            }
        }
    }
}
