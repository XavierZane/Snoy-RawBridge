package com.rawbridge.app

import androidx.compose.animation.Crossfade
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.rawbridge.backend.TransferBackend
import kotlinx.coroutines.delay

@Composable
fun RawBridgeApp(
    transferBackend: TransferBackend,
    uiPreferencesRepository: RawBridgeUiPreferencesRepository,
    viewModel: RawBridgeViewModel = viewModel(
        factory = RawBridgeViewModel.factory(transferBackend, uiPreferencesRepository),
    ),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val colors = MaterialTheme.colorScheme
    val showSecondaryTopBar = uiState.currentScreen == RawBridgeScreen.Setup &&
        (
            uiState.setupDestination == SetupDestination.About ||
                uiState.setupDestination == SetupDestination.UsbDebugLogs
            )

    LaunchedSnackBar(uiState.snackbarMessage, snackbarHostState, viewModel::consumeSnackbar)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            if (showSecondaryTopBar) {
                RawBridgeTopBar(
                    title = uiState.topBarSupportingText,
                    onBack = {
                        when (uiState.setupDestination) {
                            SetupDestination.About -> viewModel.closeSetupAbout()
                            SetupDestination.UsbDebugLogs -> viewModel.closeUsbDebugLogs()
                            SetupDestination.Main -> Unit
                        }
                    },
                )
            }
        },
        bottomBar = {
            RawBridgeBottomBar(
                currentScreen = uiState.currentScreen,
                onScreenSelected = viewModel::selectScreen,
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        containerColor = colors.background,
        contentWindowInsets = WindowInsets.statusBars,
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.background)
                .padding(innerPadding),
        ) {
            Crossfade(
                targetState = uiState.currentScreen,
                label = "rawbridge-screen",
            ) { screen ->
                when (screen) {
                    RawBridgeScreen.Home -> HomeScreen(
                        uiState = uiState,
                        onRunTransfer = viewModel::runImportSelected,
                        onExportPhoto = viewModel::exportPhoto,
                        onShareHandled = viewModel::shareHandled,
                        onClearExport = viewModel::clearPhotoExport,
                        onVisibleCaptures = viewModel::loadPreviews,
                        onColumnsChanged = viewModel::setGalleryColumns,
                        onStopTransfer = viewModel::stopReceiver,
                        onCaptureFilterSelected = viewModel::selectCaptureFilter,
                        onFocusedCaptureChanged = viewModel::focusCapture,
                        onCaptureSelectionToggled = viewModel::toggleCaptureSelection,
                        onSelectVisibleCaptures = viewModel::selectAllVisibleCaptures,
                        onClearSelection = viewModel::clearSelectedCaptures,
                        onToggleMultiSelect = viewModel::toggleMultiSelectMode,
                    )

                    RawBridgeScreen.Setup -> SetupScreen(
                        uiState = uiState,
                        onThemeModeChanged = viewModel::setThemeMode,
                        onDirectoryChanged = viewModel::updateDirectory,
                        onAutoDateFolderChanged = viewModel::setAutoDateFolder,
                        onSplitStorageChanged = viewModel::setSplitStorage,
                        onClearPreviewCacheOnDisconnectChanged = viewModel::setClearPreviewCacheOnDisconnect,
                        onRefreshPreviewCacheSize = viewModel::refreshPreviewCacheSize,
                        onClearPreviewCache = viewModel::clearPreviewCache,
                        onSave = viewModel::saveConfiguration,
                        onTestConnection = viewModel::runConnectionCheck,
                        onRefreshCatalog = viewModel::refreshCatalog,
                        onOpenAbout = viewModel::openSetupAbout,
                        onOpenUsbDebugLogs = viewModel::openUsbDebugLogs,
                        onClearUsbDebugLogs = viewModel::clearUsbDebugLogs,
                        onBackHome = { viewModel.selectScreen(RawBridgeScreen.Home) },
                    )

                    RawBridgeScreen.History -> HistoryScreen(
                        uiState = uiState,
                        onFilterSelected = viewModel::selectHistoryFilter,
                        onRecordExpanded = viewModel::toggleRecordExpanded,
                        onClearHistory = viewModel::clearHistory,
                    )
                }
            }

            ConnectionNoticeHost(
                notice = uiState.connectionNotice,
                onConsumed = viewModel::consumeConnectionNotice,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
            )
        }
    }
}

@Composable
private fun LaunchedSnackBar(
    message: String?,
    snackbarHostState: SnackbarHostState,
    onConsumed: () -> Unit,
) {
    LaunchedEffect(message) {
        if (message != null) {
            snackbarHostState.showSnackbar(message)
            onConsumed()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun RawBridgeTopBar(
    title: String,
    onBack: () -> Unit,
) {
    TopAppBar(
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
            )
        },
        navigationIcon = {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                    contentDescription = "\u8fd4\u56de",
                )
            }
        },
    )
}

@Composable
private fun ConnectionNoticeHost(
    notice: ConnectionNotice?,
    onConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (notice == null) {
        return
    }

    LaunchedEffect(notice.id) {
        delay(2500)
        onConsumed()
    }

    val containerColor = when (notice.kind) {
        ConnectionNoticeKind.Connected -> Color(0xFF2E7D32)
        ConnectionNoticeKind.Disconnected -> Color(0xFFC62828)
    }
    val icon = when (notice.kind) {
        ConnectionNoticeKind.Connected -> Icons.Outlined.CheckCircleOutline
        ConnectionNoticeKind.Disconnected -> Icons.Outlined.ErrorOutline
    }

    Surface(
        modifier = modifier.widthIn(max = 360.dp),
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        contentColor = Color.White,
        shadowElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
            )
            Text(
                text = notice.message,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun RawBridgeBottomBar(
    currentScreen: RawBridgeScreen,
    onScreenSelected: (RawBridgeScreen) -> Unit,
) {
    NavigationBar(
        modifier = Modifier.height(78.dp),
        containerColor = MaterialTheme.colorScheme.background,
        tonalElevation = 0.dp,
    ) {
        RawBridgeScreen.entries.forEach { screen ->
            NavigationBarItem(
                selected = currentScreen == screen,
                onClick = { onScreenSelected(screen) },
                icon = { Icon(screen.icon, contentDescription = screen.label) },
                label = {
                    Text(
                        text = screen.label,
                        maxLines = 1,
                    )
                },
            )
        }
    }
}
