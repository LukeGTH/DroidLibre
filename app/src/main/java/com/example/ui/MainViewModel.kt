package com.example.ui

import android.app.Application
import android.net.Uri
import android.os.ParcelFileDescriptor
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.local.AppDatabase
import com.example.data.local.CommandHistoryEntity
import com.example.data.local.CommandSnippetEntity
import com.example.data.local.LocalToolsRepository
import com.example.data.local.PreferencesRepository
import com.example.data.local.UserPreferences
import com.example.data.protocol.AdbClient
import com.example.data.protocol.AdbCryptoManager
import com.example.data.protocol.FastbootClient
import com.example.data.protocol.OtaInspector
import com.example.data.protocol.TcpAdbTransport
import com.example.data.protocol.UsbAdbTransport
import com.example.data.usb.UsbDeviceCoordinator
import com.example.domain.AppTab
import com.example.domain.ConnectionState
import com.example.domain.DetectedUsbDevice
import com.example.domain.DeviceInfo
import com.example.domain.DeviceProtocol
import com.example.domain.DiscoveredWifiDevice
import com.example.domain.FastbootLogEntry
import com.example.domain.FastbootVar
import com.example.domain.HostCapabilities
import com.example.domain.InspectedPackageFile
import com.example.domain.InstalledAppInfo
import com.example.domain.LogcatLevel
import com.example.domain.RebootTarget
import com.example.domain.RsaKeyDetails
import com.example.domain.TerminalEntry
import com.example.domain.TerminalLineKind
import com.example.domain.ThemeMode
import com.example.domain.TransferProgress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.FileInputStream
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val ctx = application.applicationContext
    private val database = AppDatabase.getInstance(ctx)
    private val localRepo = LocalToolsRepository(database.snippetDao(), database.historyDao())
    private val prefsRepo = PreferencesRepository(ctx)
    private val cryptoManager = AdbCryptoManager(ctx)
    private val usbCoordinator = UsbDeviceCoordinator(ctx)
    private val otaInspector = OtaInspector(ctx)

    private var activeAdbClient: AdbClient? = null
    private var activeFastbootClient: FastbootClient? = null
    private var logcatJob: Job? = null
    private val lineIdCounter = AtomicLong(1L)

    val hostCapabilities: HostCapabilities = usbCoordinator.getHostCapabilities()
    val usbDevices: StateFlow<List<DetectedUsbDevice>> = usbCoordinator.usbDevices
    val wifiDevices: StateFlow<List<DiscoveredWifiDevice>> = usbCoordinator.wifiDevices
    val isScanningWifi: StateFlow<Boolean> = usbCoordinator.isScanningWifi

    val snippets: StateFlow<List<CommandSnippetEntity>> = localRepo.snippets
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val history: StateFlow<List<CommandHistoryEntity>> = localRepo.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())
    val preferences: StateFlow<UserPreferences> = prefsRepo.preferences
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), UserPreferences())

    private val _selectedTab = MutableStateFlow(AppTab.DEVICE)
    val selectedTab: StateFlow<AppTab> = _selectedTab.asStateFlow()

    private val _connectionState = MutableStateFlow<ConnectionState>(ConnectionState.Disconnected)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _deviceInfo = MutableStateFlow(DeviceInfo())
    val deviceInfo: StateFlow<DeviceInfo> = _deviceInfo.asStateFlow()

    private val _isFetchingInfo = MutableStateFlow(false)
    val isFetchingInfo: StateFlow<Boolean> = _isFetchingInfo.asStateFlow()

    private val _rsaKeyDetails = MutableStateFlow<RsaKeyDetails?>(null)
    val rsaKeyDetails: StateFlow<RsaKeyDetails?> = _rsaKeyDetails.asStateFlow()

    private val _terminalEntries = MutableStateFlow<List<TerminalEntry>>(
        listOf(
            TerminalEntry(
                id = lineIdCounter.getAndIncrement(),
                text = "DroidLibre • Motor open source AOSP ADB & Fastboot pronto.",
                kind = TerminalLineKind.SYSTEM,
            ),
            TerminalEntry(
                id = lineIdCounter.getAndIncrement(),
                text = "Conecte um Android via USB OTG ou Wi-Fi TCP (porta 5555) na aba Dispositivo.",
                kind = TerminalLineKind.INFO,
            ),
        )
    )
    val terminalEntries: StateFlow<List<TerminalEntry>> = _terminalEntries.asStateFlow()

    private val _shellInput = MutableStateFlow("")
    val shellInput: StateFlow<String> = _shellInput.asStateFlow()

    private val _isRunningShell = MutableStateFlow(false)
    val isRunningShell: StateFlow<Boolean> = _isRunningShell.asStateFlow()

    private val _isLogcatRunning = MutableStateFlow(false)
    val isLogcatRunning: StateFlow<Boolean> = _isLogcatRunning.asStateFlow()

    private val _logcatLevel = MutableStateFlow(LogcatLevel.VERBOSE)
    val logcatLevel: StateFlow<LogcatLevel> = _logcatLevel.asStateFlow()

    private val _logcatFilter = MutableStateFlow("")
    val logcatFilter: StateFlow<String> = _logcatFilter.asStateFlow()

    private val _logcatLines = MutableStateFlow<List<String>>(emptyList())
    val logcatLines: StateFlow<List<String>> = _logcatLines.asStateFlow()

    private val _fastbootVars = MutableStateFlow<List<FastbootVar>>(emptyList())
    val fastbootVars: StateFlow<List<FastbootVar>> = _fastbootVars.asStateFlow()

    private val _fastbootLogs = MutableStateFlow<List<FastbootLogEntry>>(emptyList())
    val fastbootLogs: StateFlow<List<FastbootLogEntry>> = _fastbootLogs.asStateFlow()

    private val _isBusyFastboot = MutableStateFlow(false)
    val isBusyFastboot: StateFlow<Boolean> = _isBusyFastboot.asStateFlow()

    private val _inspectedFile = MutableStateFlow<InspectedPackageFile?>(null)
    val inspectedFile: StateFlow<InspectedPackageFile?> = _inspectedFile.asStateFlow()

    private val _isInspectingFile = MutableStateFlow(false)
    val isInspectingFile: StateFlow<Boolean> = _isInspectingFile.asStateFlow()

    private val _transferProgress = MutableStateFlow<TransferProgress?>(null)
    val transferProgress: StateFlow<TransferProgress?> = _transferProgress.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _isLoadingApps = MutableStateFlow(false)
    val isLoadingApps: StateFlow<Boolean> = _isLoadingApps.asStateFlow()

    private val _showSystemApps = MutableStateFlow(false)
    val showSystemApps: StateFlow<Boolean> = _showSystemApps.asStateFlow()

    private val _toastMessage = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val toastMessage = _toastMessage.asSharedFlow()

    init {
        usbCoordinator.startMonitoring()
        viewModelScope.launch {
            localRepo.ensureSeeded()
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { cryptoManager.getKeyDetails() }.onSuccess { _rsaKeyDetails.value = it }
        }
    }

    fun selectTab(tab: AppTab) {
        _selectedTab.value = tab
    }

    fun updateShellInput(text: String) {
        _shellInput.value = text
    }

    fun setLogcatLevel(level: LogcatLevel) {
        _logcatLevel.value = level
    }

    fun setLogcatFilter(text: String) {
        _logcatFilter.value = text
    }

    fun refreshUsbDevices() {
        val found = usbCoordinator.refreshUsbDevices()
        if (found.isEmpty()) {
            emitToast("Nenhum dispositivo ADB/Fastboot USB detectado.")
        } else {
            emitToast("${found.size} dispositivo(s) USB detectado(s).")
        }
    }

    fun toggleWifiDiscovery() {
        if (usbCoordinator.isScanningWifi.value) {
            usbCoordinator.stopWifiDiscovery()
        } else {
            usbCoordinator.startWifiDiscovery()
            emitToast("Buscando dispositivos ADB na rede local (mDNS)...")
        }
    }

    fun connectUsbDevice(target: DetectedUsbDevice) {
        if (!target.hasPermission) {
            usbCoordinator.requestPermission(target) { updated, granted ->
                if (granted) {
                    connectUsbWithPermission(updated)
                } else {
                    _connectionState.value = ConnectionState.Error(
                        message = "Permissão USB negada para ${updated.displayTitle}.",
                        target = updated.displayTitle,
                    )
                }
            }
        } else {
            connectUsbWithPermission(target)
        }
    }

    private fun connectUsbWithPermission(target: DetectedUsbDevice) {
        disconnect(silent = true)
        _connectionState.value = ConnectionState.Connecting(target.displayTitle, "Abrindo interface USB OTG...")
        viewModelScope.launch {
            val opened = usbCoordinator.openDeviceConnection(target)
            if (opened == null) {
                _connectionState.value = ConnectionState.Error(
                    "Não foi possível abrir o dispositivo USB. Verifique o cabo OTG.",
                    target.displayTitle,
                )
                return@launch
            }
            val (device, connection, usbInterface, protocol) = opened
            when (protocol) {
                DeviceProtocol.ADB_USB -> {
                    val endpoints = UsbAdbTransport.findAdbEndpoints(usbInterface)
                    if (endpoints == null) {
                        runCatching { connection.close() }
                        _connectionState.value = ConnectionState.Error("Endpoints bulk ADB não encontrados.")
                        return@launch
                    }
                    try {
                        val transport = UsbAdbTransport(device, connection, usbInterface, endpoints.first, endpoints.second)
                        val client = AdbClient(transport, cryptoManager)
                        activeAdbClient = client
                        client.connect(
                            onAwaitingAuth = {
                                _connectionState.value = ConnectionState.AwaitingAuth(target.displayTitle)
                            }
                        ).onSuccess { banner ->
                            _connectionState.value = ConnectionState.Connected(
                                target = target.displayTitle,
                                protocol = DeviceProtocol.ADB_USB,
                                banner = banner,
                                isSideloadMode = client.isSideloadMode,
                            )
                            appendTerminal("Conectado via USB ADB: $banner", TerminalLineKind.SUCCESS)
                            if (!client.isSideloadMode) fetchDeviceInfo()
                        }.onFailure { err ->
                            client.close()
                            activeAdbClient = null
                            _connectionState.value = ConnectionState.Error(err.message ?: "Erro na conexão ADB USB.")
                        }
                    } catch (e: Exception) {
                        runCatching { connection.close() }
                        _connectionState.value = ConnectionState.Error(e.message ?: "Falha ao iniciar transporte ADB.")
                    }
                }
                DeviceProtocol.FASTBOOT_USB -> {
                    val endpoints = FastbootClient.findFastbootEndpoints(usbInterface)
                    if (endpoints == null) {
                        runCatching { connection.close() }
                        _connectionState.value = ConnectionState.Error("Endpoints bulk Fastboot não encontrados.")
                        return@launch
                    }
                    try {
                        val fb = FastbootClient(device, connection, usbInterface, endpoints.first, endpoints.second)
                        activeFastbootClient = fb
                        _connectionState.value = ConnectionState.Connected(
                            target = target.displayTitle,
                            protocol = DeviceProtocol.FASTBOOT_USB,
                            banner = "fastboot::${target.vidPidHex}",
                        )
                        appendFastbootLog("OKAY", "Conectado em modo Fastboot (${target.vidPidHex})")
                        refreshFastbootVars()
                    } catch (e: Exception) {
                        runCatching { connection.close() }
                        _connectionState.value = ConnectionState.Error(e.message ?: "Falha ao abrir Fastboot USB.")
                    }
                }
                else -> {
                    runCatching { connection.close() }
                    _connectionState.value = ConnectionState.Error("Protocolo USB não suportado.")
                }
            }
        }
    }

    fun connectTcp(hostInput: String, portInput: Int) {
        val host = hostInput.trim()
        if (host.isEmpty()) {
            emitToast("Informe o endereço IP ou hostname do dispositivo.")
            return
        }
        val port = portInput.coerceIn(1, 65535)
        disconnect(silent = true)
        _connectionState.value = ConnectionState.Connecting("$host:$port", "Conectando socket TCP ADB...")
        viewModelScope.launch {
            prefsRepo.saveLastTcpTarget(host, port)
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val transport = TcpAdbTransport(host, port)
                    val client = AdbClient(transport, cryptoManager)
                    client to transport
                }
            }
            result.onFailure { err ->
                _connectionState.value = ConnectionState.Error(
                    err.message ?: "Falha ao conectar em $host:$port",
                    "$host:$port",
                )
            }.onSuccess { (client, _) ->
                activeAdbClient = client
                client.connect(
                    onAwaitingAuth = {
                        _connectionState.value = ConnectionState.AwaitingAuth("$host:$port")
                    }
                ).onSuccess { banner ->
                    _connectionState.value = ConnectionState.Connected(
                        target = "$host:$port",
                        protocol = DeviceProtocol.ADB_TCP,
                        banner = banner,
                        isSideloadMode = client.isSideloadMode,
                    )
                    appendTerminal("Conectado via Wi-Fi TCP ($host:$port): $banner", TerminalLineKind.SUCCESS)
                    if (!client.isSideloadMode) fetchDeviceInfo()
                }.onFailure { err ->
                    client.close()
                    activeAdbClient = null
                    _connectionState.value = ConnectionState.Error(
                        err.message ?: "Falha no handshake ADB TCP.",
                        "$host:$port",
                    )
                }
            }
        }
    }

    fun disconnect(silent: Boolean = false) {
        logcatJob?.cancel()
        logcatJob = null
        _isLogcatRunning.value = false
        activeAdbClient?.close()
        activeAdbClient = null
        activeFastbootClient?.close()
        activeFastbootClient = null
        _deviceInfo.value = DeviceInfo()
        _installedApps.value = emptyList()
        _fastbootVars.value = emptyList()
        _connectionState.value = ConnectionState.Disconnected
        if (!silent) {
            appendTerminal("Sessão encerrada.", TerminalLineKind.SYSTEM)
            emitToast("Dispositivo desconectado.")
        }
    }

    fun fetchDeviceInfo() {
        val client = activeAdbClient ?: return
        _isFetchingInfo.value = true
        viewModelScope.launch {
            client.fetchDeviceInfo().onSuccess { info ->
                _deviceInfo.value = info
            }.onFailure { err ->
                emitToast("Erro ao ler informações: ${err.message}")
            }
            _isFetchingInfo.value = false
        }
    }

    fun runShellCommand(rawCommand: String? = null) {
        val command = (rawCommand ?: _shellInput.value).trim()
        if (command.isEmpty()) return
        _shellInput.value = ""
        val client = activeAdbClient
        if (client == null) {
            appendTerminal("$ $command", TerminalLineKind.COMMAND)
            appendTerminal("Nenhum dispositivo ADB conectado. Conecte via USB ou Wi-Fi para executar.", TerminalLineKind.STDERR)
            viewModelScope.launch {
                localRepo.recordHistory(command, "Sem conexão", "ADB", "Dispositivo desconectado", false)
            }
            return
        }
        val state = _connectionState.value
        val target = (state as? ConnectionState.Connected)?.target ?: "ADB"
        val proto = (state as? ConnectionState.Connected)?.protocol?.name ?: "ADB"

        appendTerminal("$ $command", TerminalLineKind.COMMAND)
        _isRunningShell.value = true
        viewModelScope.launch {
            client.executeShell(command).onSuccess { output ->
                if (output.isBlank()) {
                    appendTerminal("(sem saída / código 0)", TerminalLineKind.INFO)
                } else {
                    output.lineSequence().forEach { line ->
                        appendTerminal(line, TerminalLineKind.STDOUT)
                    }
                }
                localRepo.recordHistory(command, target, proto, output.ifBlank { "(ok)" }, true)
            }.onFailure { err ->
                val msg = err.message ?: "Falha ao executar comando."
                appendTerminal("ERRO: $msg", TerminalLineKind.STDERR)
                localRepo.recordHistory(command, target, proto, msg, false)
            }
            _isRunningShell.value = false
        }
    }

    fun clearTerminal() {
        _terminalEntries.value = listOf(
            TerminalEntry(lineIdCounter.getAndIncrement(), "Terminal limpo.", TerminalLineKind.SYSTEM)
        )
    }

    fun clearLogcat() {
        _logcatLines.value = emptyList()
    }

    fun toggleLogcat() {
        if (_isLogcatRunning.value) {
            logcatJob?.cancel()
            logcatJob = null
            _isLogcatRunning.value = false
            return
        }
        val client = activeAdbClient
        if (client == null) {
            emitToast("Conecte um dispositivo ADB para capturar Logcat.")
            return
        }
        val level = _logcatLevel.value.code
        val cmd = "logcat -v time *:$level"
        _isLogcatRunning.value = true
        logcatJob = viewModelScope.launch {
            client.streamLogcat(cmd, maxLines = 400) { line ->
                _logcatLines.update { current ->
                    val next = if (current.size >= 400) current.drop(1) + line else current + line
                    next
                }
            }
            _isLogcatRunning.value = false
        }
    }

    fun refreshFastbootVars() {
        val fb = activeFastbootClient
        if (fb == null) {
            emitToast("Conecte um dispositivo em modo Fastboot USB.")
            return
        }
        _isBusyFastboot.value = true
        viewModelScope.launch {
            fb.getAllVars { prefix, msg -> appendFastbootLog(prefix, msg) }
                .onSuccess { vars ->
                    _fastbootVars.value = vars
                    localRepo.recordHistory("getvar:all", fb.label, "FASTBOOT", "${vars.size} variáveis lidas", true)
                }
                .onFailure { err ->
                    appendFastbootLog("FAIL", err.message ?: "Erro ao ler variáveis")
                    localRepo.recordHistory("getvar:all", fb.label, "FASTBOOT", err.message.orEmpty(), false)
                }
            _isBusyFastboot.value = false
        }
    }

    fun runFastbootCommand(rawCommand: String) {
        val lines = rawCommand.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .toList()
        if (lines.isEmpty()) return
        val blocked = lines.firstOrNull { FastbootClient.isDestructiveCommand(it) }
        if (blocked != null) {
            val msg = "Bloqueado permanentemente por segurança: '$blocked' (comandos lock/erase/format/-w foram removidos)."
            appendFastbootLog("FAIL", msg)
            emitToast(msg)
            return
        }
        val fb = activeFastbootClient
        if (fb == null) {
            appendFastbootLog("FAIL", "Nenhum dispositivo Fastboot conectado via USB OTG.")
            return
        }
        _isBusyFastboot.value = true
        viewModelScope.launch {
            for ((index, cmd) in lines.withIndex()) {
                appendFastbootLog("CMD", "fastboot $cmd")
                val result = fb.sendCommand(cmd) { prefix, msg -> appendFastbootLog(prefix, msg) }
                val ok = result.getOrNull()?.success == true
                result.onSuccess { res ->
                    localRepo.recordHistory(
                        cmd,
                        fb.label,
                        "FASTBOOT",
                        res.okMessage.ifBlank { res.errorMessage.orEmpty() },
                        res.success,
                    )
                }.onFailure { err ->
                    appendFastbootLog("FAIL", err.message ?: "Erro no comando Fastboot")
                    localRepo.recordHistory(cmd, fb.label, "FASTBOOT", err.message.orEmpty(), false)
                }
                if (!ok) {
                    if (index < lines.lastIndex) {
                        appendFastbootLog(
                            "INFO",
                            "Script interrompido na linha ${index + 1}/${lines.size} após falha para evitar danos."
                        )
                        emitToast("Script Fastboot interrompido após erro em: $cmd")
                    }
                    break
                }
            }
            _isBusyFastboot.value = false
        }
    }

    fun flashPartition(partition: String, uriString: String, bootOnly: Boolean = false) {
        val fb = activeFastbootClient
        if (fb == null) {
            emitToast("Conecte o dispositivo em modo Fastboot primeiro.")
            return
        }
        val fileInfo = _inspectedFile.value
        if (fileInfo == null || fileInfo.uriString != uriString) {
            emitToast("Selecione e inspecione novamente a imagem .img antes de flashear.")
            return
        }
        if (!fileInfo.isImage || fileInfo.isZip || fileInfo.isApk) {
            appendFastbootLog(
                "FAIL",
                "Bloqueado: '${fileInfo.displayName}' não é uma imagem (.img/.bin). Proibido flashear .zip/.apk via Fastboot."
            )
            emitToast("Arquivo bloqueado: apenas imagens .img/.bin são permitidas no Fastboot.")
            return
        }
        val imageSize = fileInfo.sizeBytes
        if (imageSize <= 0L) {
            emitToast("Selecione e inspecione um arquivo .img válido primeiro.")
            return
        }
        val maxDownloadSize = FastbootClient.extractMaxDownloadSizeBytes(_fastbootVars.value)
        if (maxDownloadSize != null && imageSize > maxDownloadSize) {
            val msg = "Imagem (${OtaInspector.formatBytes(imageSize)}) excede max-download-size do bootloader (${OtaInspector.formatBytes(maxDownloadSize)}). Flash sparse/dividido ainda não suportado."
            appendFastbootLog("FAIL", msg)
            emitToast(msg)
            return
        }
        val uri = Uri.parse(uriString)
        _isBusyFastboot.value = true
        _transferProgress.value = TransferProgress(
            label = if (bootOnly) "Boot RAM (${fileInfo.displayName})" else "Flash $partition",
            bytesTransferred = 0L,
            totalBytes = imageSize,
            active = true,
            statusMessage = "Abrindo imagem selecionada...",
        )
        viewModelScope.launch {
            try {
                ctx.contentResolver.openInputStream(uri)?.use { stream ->
                    fb.downloadAndFlash(
                        inputStream = stream,
                        imageSize = imageSize,
                        flashPartition = partition.ifBlank { null },
                        bootOnly = bootOnly,
                        onProgress = { done, total, msg ->
                            _transferProgress.value = TransferProgress(
                                label = if (bootOnly) "Boot RAM" else "Flash $partition",
                                bytesTransferred = done,
                                totalBytes = total,
                                active = true,
                                statusMessage = msg,
                            )
                        },
                        onInfo = { prefix, msg -> appendFastbootLog(prefix, msg) },
                    ).onSuccess { res ->
                        val msg = if (res.success) "Operação concluída!" else "Falha: ${res.errorMessage}"
                        emitToast(msg)
                        localRepo.recordHistory(
                            if (bootOnly) "boot ${fileInfo?.displayName}" else "flash:$partition",
                            fb.label,
                            "FASTBOOT",
                            msg,
                            res.success,
                        )
                    }.onFailure { err ->
                        appendFastbootLog("FAIL", err.message ?: "Erro no flash")
                        emitToast("Falha: ${err.message}")
                    }
                } ?: emitToast("Não foi possível abrir o arquivo selecionado.")
            } finally {
                _isBusyFastboot.value = false
                _transferProgress.value = null
            }
        }
    }

    fun rebootDevice(target: RebootTarget) {
        val adb = activeAdbClient
        val fb = activeFastbootClient
        when {
            adb != null -> {
                viewModelScope.launch {
                    adb.reboot(target).onSuccess {
                        emitToast("Comando de reinício (${target.label}) enviado.")
                        localRepo.recordHistory("reboot ${target.adbArg}", "ADB", "ADB", "OK", true)
                        disconnect(silent = true)
                    }.onFailure { emitToast("Erro: ${it.message}") }
                }
            }
            fb != null && target.fastbootCmd.isNotEmpty() -> {
                runFastbootCommand(target.fastbootCmd)
            }
            else -> {
                emitToast("Conecte um dispositivo compatível para reiniciar em ${target.label}.")
            }
        }
    }

    fun inspectPickedFile(uri: Uri) {
        _isInspectingFile.value = true
        viewModelScope.launch {
            otaInspector.inspect(uri)
                .onSuccess { info ->
                    _inspectedFile.value = info
                    emitToast("Inspecionado: ${info.displayName}")
                }
                .onFailure { err ->
                    emitToast("Erro ao inspecionar arquivo: ${err.message}")
                }
            _isInspectingFile.value = false
        }
    }

    fun installInspectedApk() {
        val client = activeAdbClient
        val file = _inspectedFile.value
        if (client == null) {
            emitToast("Conecte um dispositivo ADB para instalar o APK.")
            return
        }
        if (file == null || !file.isApk) {
            emitToast("Selecione um arquivo .apk válido.")
            return
        }
        val safeName = file.displayName.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val remotePath = "/data/local/tmp/$safeName"
        _transferProgress.value = TransferProgress(
            label = "Enviando $safeName",
            bytesTransferred = 0L,
            totalBytes = file.sizeBytes,
            active = true,
            statusMessage = "Transferindo via protocolo ADB sync...",
        )
        viewModelScope.launch {
            try {
                val uri = Uri.parse(file.uriString)
                ctx.contentResolver.openInputStream(uri)?.use { input ->
                    client.pushFile(remotePath, input, file.sizeBytes) { sent, total ->
                        _transferProgress.value = TransferProgress(
                            label = "Enviando $safeName",
                            bytesTransferred = sent,
                            totalBytes = total,
                            active = true,
                            statusMessage = "ADB sync em andamento...",
                        )
                    }.getOrThrow()
                } ?: throw IOException("Não foi possível abrir o APK.")

                _transferProgress.value = TransferProgress(
                    label = "Instalando APK",
                    bytesTransferred = file.sizeBytes,
                    totalBytes = file.sizeBytes,
                    active = true,
                    statusMessage = "Executando pm install -r ...",
                )
                val out = client.executeShell("pm install -r '$remotePath' && rm -f '$remotePath'", timeoutMs = 120_000).getOrThrow()
                val ok = out.contains("Success", ignoreCase = true)
                appendTerminal("pm install: $out", if (ok) TerminalLineKind.SUCCESS else TerminalLineKind.STDERR)
                emitToast(if (ok) "APK instalado com sucesso!" else "Resultado: $out")
                localRepo.recordHistory("install $safeName", "ADB", "ADB_SYNC", out, ok)
            } catch (e: Exception) {
                emitToast("Falha na instalação: ${e.message}")
                appendTerminal("ERRO APK: ${e.message}", TerminalLineKind.STDERR)
            } finally {
                _transferProgress.value = null
            }
        }
    }

    fun startOtaSideload() {
        val client = activeAdbClient
        val file = _inspectedFile.value
        if (client == null) {
            emitToast("Conecte o dispositivo em modo Recovery Sideload.")
            return
        }
        if (!client.isSideloadMode) {
            emitToast("O dispositivo não está em modo Recovery Sideload. Reinicie em Sideload primeiro.")
            appendTerminal("ERRO OTA: Sessão atual não está em modo sideload (banner: ${client.banner}).", TerminalLineKind.STDERR)
            return
        }
        if (file == null || !file.isZip || file.isApk || file.sizeBytes <= 0L) {
            emitToast("Selecione um pacote OTA .zip válido.")
            return
        }
        if (file.zipEntryCount <= 0) {
            val msg = "Arquivo .zip vazio ou corrompido (nenhuma entrada ZIP válida)."
            emitToast(msg)
            appendTerminal("BLOQUEADO: $msg", TerminalLineKind.STDERR)
            return
        }
        val preDevice = file.otaMetadata["pre-device"]?.trim().orEmpty()
        val knownCodename = _deviceInfo.value.codename.trim()
        if (preDevice.isNotEmpty() && knownCodename.isNotEmpty() && knownCodename != "—") {
            val allowedDevices = preDevice.split('|', ',').map { it.trim() }.filter { it.isNotEmpty() }
            if (allowedDevices.isNotEmpty() && allowedDevices.none { it.equals(knownCodename, ignoreCase = true) }) {
                val msg = "OTA incompatível: pre-device='$preDevice', aparelho='$knownCodename'."
                emitToast(msg)
                appendTerminal("BLOQUEADO: $msg", TerminalLineKind.STDERR)
                return
            }
        }
        _transferProgress.value = TransferProgress(
            label = "OTA Sideload",
            bytesTransferred = 0L,
            totalBytes = file.sizeBytes,
            active = true,
            statusMessage = "Aguardando requisições de bloco do Recovery...",
        )
        viewModelScope.launch {
            var pfd: ParcelFileDescriptor? = null
            try {
                pfd = ctx.contentResolver.openFileDescriptor(Uri.parse(file.uriString), "r")
                    ?: throw IOException("Não foi possível abrir o descritor do arquivo OTA.")
                val fis = FileInputStream(pfd.fileDescriptor)
                val channel = fis.channel
                client.sideloadOta(
                    fileSize = file.sizeBytes,
                    readBlock = { offset, len ->
                        val out = ByteArray(len)
                        synchronized(channel) {
                            channel.position(offset)
                            val buf = java.nio.ByteBuffer.wrap(out)
                            var readTotal = 0
                            while (readTotal < len) {
                                val r = channel.read(buf)
                                if (r <= 0) break
                                readTotal += r
                            }
                            if (readTotal != len) {
                                throw IOException("Erro de leitura OTA no offset $offset: esperados $len bytes, lidos $readTotal.")
                            }
                            out
                        }
                    },
                    onProgress = { sent, total, msg ->
                        _transferProgress.value = TransferProgress(
                            label = "OTA Sideload",
                            bytesTransferred = sent,
                            totalBytes = total,
                            active = true,
                            statusMessage = msg,
                        )
                    }
                ).onSuccess { msg ->
                    emitToast(msg)
                    appendTerminal(msg, TerminalLineKind.SUCCESS)
                    localRepo.recordHistory("sideload ${file.displayName}", "Recovery", "OTA", msg, true)
                }.onFailure { err ->
                    emitToast("Sideload falhou: ${err.message}")
                    appendTerminal("ERRO OTA: ${err.message}", TerminalLineKind.STDERR)
                    localRepo.recordHistory("sideload ${file.displayName}", "Recovery", "OTA", err.message.orEmpty(), false)
                }
            } catch (e: Exception) {
                emitToast("Erro ao abrir OTA: ${e.message}")
                appendTerminal("ERRO OTA: ${e.message}", TerminalLineKind.STDERR)
            } finally {
                runCatching { pfd?.close() }
                _transferProgress.value = null
            }
        }
    }

    fun loadInstalledApps(includeSystem: Boolean = _showSystemApps.value) {
        _showSystemApps.value = includeSystem
        val client = activeAdbClient
        if (client == null) {
            emitToast("Conecte um dispositivo ADB para listar pacotes.")
            return
        }
        _isLoadingApps.value = true
        viewModelScope.launch {
            client.listPackages(includeSystem)
                .onSuccess { _installedApps.value = it }
                .onFailure { emitToast("Erro ao listar apps: ${it.message}") }
            _isLoadingApps.value = false
        }
    }

    fun executePackageAction(pkg: String, action: String) {
        val cmd = when (action) {
            "stop" -> "am force-stop $pkg"
            "clear" -> "pm clear $pkg"
            "disable" -> "pm disable-user --user 0 $pkg"
            "enable" -> "pm enable $pkg"
            "uninstall" -> "pm uninstall --user 0 $pkg"
            else -> return
        }
        runShellCommand(cmd)
        if (action == "uninstall") {
            _installedApps.update { list -> list.filterNot { it.packageName == pkg } }
        }
        emitToast("Executado: $cmd")
    }

    fun saveSnippet(snippet: CommandSnippetEntity) {
        viewModelScope.launch {
            localRepo.saveSnippet(snippet)
            emitToast(if (snippet.id == 0L) "Script salvo!" else "Script atualizado!")
        }
    }

    fun toggleSnippetFavorite(snippet: CommandSnippetEntity) {
        viewModelScope.launch { localRepo.toggleFavorite(snippet) }
    }

    fun deleteSnippet(snippet: CommandSnippetEntity) {
        viewModelScope.launch {
            localRepo.deleteSnippet(snippet)
            emitToast("Script removido.")
        }
    }

    fun clearHistory() {
        viewModelScope.launch {
            localRepo.clearHistory()
            emitToast("Histórico limpo.")
        }
    }

    fun runSnippet(snippet: CommandSnippetEntity) {
        if (snippet.isFastboot) {
            _selectedTab.value = AppTab.FASTBOOT
            runFastbootCommand(snippet.command)
        } else {
            _selectedTab.value = AppTab.SHELL
            val lines = snippet.command.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.startsWith("#") }
                .toList()
            if (lines.size <= 1) {
                runShellCommand(snippet.command)
            } else {
                val client = activeAdbClient
                if (client == null) {
                    runShellCommand(snippet.command)
                    return
                }
                val state = _connectionState.value
                val target = (state as? ConnectionState.Connected)?.target ?: "ADB"
                val proto = (state as? ConnectionState.Connected)?.protocol?.name ?: "ADB"
                _isRunningShell.value = true
                viewModelScope.launch {
                    for (cmd in lines) {
                        appendTerminal("$ $cmd", TerminalLineKind.COMMAND)
                        val res = client.executeShell(cmd)
                        res.onSuccess { output ->
                            if (output.isBlank()) {
                                appendTerminal("(sem saída / código 0)", TerminalLineKind.INFO)
                            } else {
                                output.lineSequence().forEach { appendTerminal(it, TerminalLineKind.STDOUT) }
                            }
                            localRepo.recordHistory(cmd, target, proto, output.ifBlank { "(ok)" }, true)
                        }.onFailure { err ->
                            val msg = err.message ?: "Falha ao executar comando."
                            appendTerminal("ERRO: $msg", TerminalLineKind.STDERR)
                            localRepo.recordHistory(cmd, target, proto, msg, false)
                        }
                        if (res.isFailure) {
                            appendTerminal("Script ADB interrompido após erro.", TerminalLineKind.SYSTEM)
                            break
                        }
                    }
                    _isRunningShell.value = false
                }
            }
        }
    }

    fun regenerateRsaKey() {
        viewModelScope.launch(Dispatchers.IO) {
            val details = cryptoManager.regenerateKeyPair()
            _rsaKeyDetails.value = details
            emitToast("Nova chave RSA-2048 gerada.")
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        viewModelScope.launch { prefsRepo.setThemeMode(mode) }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.setDynamicColor(enabled) }
    }

    fun setTerminalFontSp(sizeSp: Int) {
        viewModelScope.launch { prefsRepo.setTerminalFontSp(sizeSp) }
    }

    fun emitToast(message: String) {
        _toastMessage.tryEmit(message)
    }

    private fun appendTerminal(text: String, kind: TerminalLineKind) {
        _terminalEntries.update { current ->
            val next = current + TerminalEntry(lineIdCounter.getAndIncrement(), text, kind)
            if (next.size > 400) next.takeLast(400) else next
        }
    }

    private fun appendFastbootLog(prefix: String, message: String) {
        _fastbootLogs.update { current ->
            val entry = FastbootLogEntry(
                id = lineIdCounter.getAndIncrement(),
                prefix = prefix,
                message = message,
                isError = prefix == "FAIL",
            )
            val next = current + entry
            if (next.size > 300) next.takeLast(300) else next
        }
    }

    override fun onCleared() {
        usbCoordinator.stopMonitoring()
        disconnect(silent = true)
        super.onCleared()
    }
}
