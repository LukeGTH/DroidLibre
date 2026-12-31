package com.example.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.ui.layout.layout
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Devices
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.SystemUpdate
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.domain.AppTab
import com.example.domain.RebootTarget
import com.example.ui.components.ConnectionStatusPill
import com.example.ui.components.RsaKeyBottomSheet
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.screens.DeviceScreen
import com.example.ui.screens.FastbootScreen
import com.example.ui.screens.OtaApkScreen
import com.example.ui.screens.ScriptsScreen
import com.example.ui.screens.ShellScreen

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DroidLibreApp(
    viewModel: MainViewModel,
) {
    val selectedTab by viewModel.selectedTab.collectAsStateWithLifecycle()
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val deviceInfo by viewModel.deviceInfo.collectAsStateWithLifecycle()
    val isFetchingInfo by viewModel.isFetchingInfo.collectAsStateWithLifecycle()
    val usbDevices by viewModel.usbDevices.collectAsStateWithLifecycle()
    val wifiDevices by viewModel.wifiDevices.collectAsStateWithLifecycle()
    val isScanningWifi by viewModel.isScanningWifi.collectAsStateWithLifecycle()
    val rsaKeyDetails by viewModel.rsaKeyDetails.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val snippets by viewModel.snippets.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val terminalEntries by viewModel.terminalEntries.collectAsStateWithLifecycle()
    val shellInput by viewModel.shellInput.collectAsStateWithLifecycle()
    val isRunningShell by viewModel.isRunningShell.collectAsStateWithLifecycle()
    val isLogcatRunning by viewModel.isLogcatRunning.collectAsStateWithLifecycle()
    val logcatLevel by viewModel.logcatLevel.collectAsStateWithLifecycle()
    val logcatFilter by viewModel.logcatFilter.collectAsStateWithLifecycle()
    val logcatLines by viewModel.logcatLines.collectAsStateWithLifecycle()
    val fastbootVars by viewModel.fastbootVars.collectAsStateWithLifecycle()
    val fastbootLogs by viewModel.fastbootLogs.collectAsStateWithLifecycle()
    val isBusyFastboot by viewModel.isBusyFastboot.collectAsStateWithLifecycle()
    val inspectedFile by viewModel.inspectedFile.collectAsStateWithLifecycle()
    val isInspectingFile by viewModel.isInspectingFile.collectAsStateWithLifecycle()
    val transferProgress by viewModel.transferProgress.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingApps by viewModel.isLoadingApps.collectAsStateWithLifecycle()
    val showSystemApps by viewModel.showSystemApps.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    var showRsaSheet by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    LaunchedEffect(viewModel) {
        viewModel.toastMessage.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    if (showRsaSheet) {
        RsaKeyBottomSheet(
            keyDetails = rsaKeyDetails,
            onRegenerate = viewModel::regenerateRsaKey,
            onCopied = { viewModel.emitToast("Chave pública copiada.") },
            onDismiss = { showRsaSheet = false },
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            preferences = preferences,
            onThemeModeChange = viewModel::setThemeMode,
            onDynamicColorChange = viewModel::setDynamicColor,
            onTerminalFontSizeChange = viewModel::setTerminalFontSp,
            onOpenRsaSheet = { showRsaSheet = true },
            onDismiss = { showSettingsSheet = false },
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useRail = maxWidth >= 700.dp
        val imeInsets = WindowInsets.ime
        val navInsets = WindowInsets.navigationBars

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing.exclude(WindowInsets.ime),
            snackbarHost = { SnackbarHost(snackbarHostState) },
            topBar = {
                TopAppBar(
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground,
                    ),
                    title = {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    actions = {
                        ConnectionStatusPill(
                            state = connectionState,
                            modifier = Modifier.padding(end = 4.dp),
                        )
                        IconButton(
                            onClick = { showRsaSheet = true },
                            modifier = Modifier.testTag("topbar_rsa_button"),
                        ) {
                            Icon(Icons.Outlined.Key, contentDescription = stringResource(R.string.cd_rsa_key))
                        }
                        IconButton(
                            onClick = { showSettingsSheet = true },
                            modifier = Modifier.testTag("topbar_settings_button"),
                        ) {
                            Icon(Icons.Outlined.Settings, contentDescription = stringResource(R.string.cd_settings))
                        }
                    },
                )
            },
            bottomBar = {
                if (!useRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                },
                                modifier = Modifier.testTag("nav_${tab.route}"),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .layout { measurable, constraints ->
                        // Read IME height strictly in layout phase (no recomposition jitter).
                        // Subtract bottom chrome already consumed by Scaffold (NavigationBar or navBars).
                        val imeBottom = imeInsets.getBottom(this)
                        val alreadyPadded = if (useRail) {
                            navInsets.getBottom(this)
                        } else {
                            innerPadding.calculateBottomPadding().roundToPx()
                        }
                        val extraBottom = (imeBottom - alreadyPadded).coerceAtLeast(0)
                        val adjustedHeight = (constraints.maxHeight - extraBottom).coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(
                                minHeight = constraints.minHeight.coerceAtMost(adjustedHeight),
                                maxHeight = adjustedHeight,
                            )
                        )
                        layout(placeable.width, constraints.maxHeight) {
                            placeable.placeRelative(0, 0)
                        }
                    },
            ) {
                if (useRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        modifier = Modifier.fillMaxHeight(),
                    ) {
                        AppTab.entries.forEach { tab ->
                            val selected = selectedTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { viewModel.selectTab(tab) },
                                icon = {
                                    Icon(
                                        imageVector = tabIcon(tab, selected),
                                        contentDescription = stringResource(tab.labelRes),
                                    )
                                },
                                label = {
                                    Text(
                                        text = stringResource(tab.labelRes),
                                        maxLines = 1,
                                    )
                                },
                                modifier = Modifier.testTag("rail_${tab.route}"),
                            )
                        }
                    }
                }

                when (selectedTab) {
                    AppTab.DEVICE -> DeviceScreen(
                        connectionState = connectionState,
                        deviceInfo = deviceInfo,
                        isFetchingInfo = isFetchingInfo,
                        usbDevices = usbDevices,
                        wifiDevices = wifiDevices,
                        isScanningWifi = isScanningWifi,
                        hostCapabilities = viewModel.hostCapabilities,
                        rsaKeyDetails = rsaKeyDetails,
                        lastTcpHost = preferences.lastTcpHost,
                        lastTcpPort = preferences.lastTcpPort,
                        recentHistory = history,
                        onRefreshUsb = viewModel::refreshUsbDevices,
                        onConnectUsb = viewModel::connectUsbDevice,
                        onConnectTcp = viewModel::connectTcp,
                        onToggleWifiScan = viewModel::toggleWifiDiscovery,
                        onDisconnect = { viewModel.disconnect(silent = false) },
                        onRefreshInfo = viewModel::fetchDeviceInfo,
                        onReboot = viewModel::rebootDevice,
                        onOpenRsaSheet = { showRsaSheet = true },
                        onJumpToShell = { viewModel.selectTab(AppTab.SHELL) },
                        onJumpToFastboot = { viewModel.selectTab(AppTab.FASTBOOT) },
                        onJumpToOta = { viewModel.selectTab(AppTab.OTA) },
                    )
                    AppTab.SHELL -> ShellScreen(
                        terminalEntries = terminalEntries,
                        shellInput = shellInput,
                        isRunningShell = isRunningShell,
                        terminalFontSp = preferences.terminalFontSp,
                        quickSnippets = snippets,
                        isLogcatRunning = isLogcatRunning,
                        logcatLevel = logcatLevel,
                        logcatFilter = logcatFilter,
                        logcatLines = logcatLines,
                        onShellInputChange = viewModel::updateShellInput,
                        onExecuteCommand = viewModel::runShellCommand,
                        onClearTerminal = viewModel::clearTerminal,
                        onToggleLogcat = viewModel::toggleLogcat,
                        onLogcatLevelChange = viewModel::setLogcatLevel,
                        onLogcatFilterChange = viewModel::setLogcatFilter,
                        onClearLogcat = viewModel::clearLogcat,
                        onCopied = { viewModel.emitToast("Conteúdo copiado.") },
                    )
                    AppTab.FASTBOOT -> FastbootScreen(
                        connectionState = connectionState,
                        fastbootVars = fastbootVars,
                        fastbootLogs = fastbootLogs,
                        inspectedFile = inspectedFile,
                        transferProgress = transferProgress,
                        isBusy = isBusyFastboot,
                        onPickImageFile = viewModel::inspectPickedFile,
                        onRefreshVars = viewModel::refreshFastbootVars,
                        onRunCommand = viewModel::runFastbootCommand,
                        onFlashPartition = viewModel::flashPartition,
                        onReboot = viewModel::rebootDevice,
                    )
                    AppTab.OTA -> OtaApkScreen(
                        connectionState = connectionState,
                        inspectedFile = inspectedFile,
                        isInspectingFile = isInspectingFile,
                        transferProgress = transferProgress,
                        onPickFile = viewModel::inspectPickedFile,
                        onInstallApk = viewModel::installInspectedApk,
                        onStartOtaSideload = viewModel::startOtaSideload,
                        onRebootToSideload = { viewModel.rebootDevice(RebootTarget.SIDELOAD) },
                        onCopied = { viewModel.emitToast("Hash SHA-256 copiado.") },
                    )
                    AppTab.SCRIPTS -> ScriptsScreen(
                        connectionState = connectionState,
                        snippets = snippets,
                        history = history,
                        installedApps = installedApps,
                        isLoadingApps = isLoadingApps,
                        showSystemApps = showSystemApps,
                        onRunSnippet = viewModel::runSnippet,
                        onToggleFavorite = viewModel::toggleSnippetFavorite,
                        onSaveSnippet = viewModel::saveSnippet,
                        onDeleteSnippet = viewModel::deleteSnippet,
                        onClearHistory = viewModel::clearHistory,
                        onLoadApps = viewModel::loadInstalledApps,
                        onPackageAction = viewModel::executePackageAction,
                        onCopied = { viewModel.emitToast("Comando copiado.") },
                    )
                }
            }
        }
    }
}

private fun tabIcon(tab: AppTab, selected: Boolean): ImageVector {
    return when (tab) {
        AppTab.DEVICE -> if (selected) Icons.Filled.Devices else Icons.Outlined.Devices
        AppTab.SHELL -> if (selected) Icons.Filled.Terminal else Icons.Outlined.Terminal
        AppTab.FASTBOOT -> if (selected) Icons.Filled.Bolt else Icons.Outlined.Bolt
        AppTab.OTA -> if (selected) Icons.Filled.SystemUpdate else Icons.Outlined.SystemUpdate
        AppTab.SCRIPTS -> if (selected) Icons.Filled.Code else Icons.Outlined.Code
    }
}
