package com.example.domain

enum class AppTab(val labelRes: Int, val route: String) {
    DEVICE(com.example.R.string.tab_device, "device"),
    SHELL(com.example.R.string.tab_shell, "shell"),
    FASTBOOT(com.example.R.string.tab_fastboot, "fastboot"),
    OTA(com.example.R.string.tab_ota, "ota"),
    SCRIPTS(com.example.R.string.tab_scripts, "scripts"),
}

enum class DeviceProtocol {
    ADB_USB,
    ADB_TCP,
    FASTBOOT_USB,
    UNKNOWN,
}

enum class SnippetCategory(val label: String) {
    ADB("ADB"),
    SHELL("Shell"),
    FASTBOOT("Fastboot"),
    OTA("OTA"),
    PACKAGES("Pacotes"),
    LOGS("Logs"),
}

enum class TerminalLineKind {
    COMMAND,
    STDOUT,
    STDERR,
    INFO,
    SUCCESS,
    SYSTEM,
}

enum class LogcatLevel(val code: String, val label: String) {
    VERBOSE("V", "V"),
    DEBUG("D", "D"),
    INFO("I", "I"),
    WARN("W", "W"),
    ERROR("E", "E"),
    FATAL("F", "F"),
}

enum class ThemeMode(val label: String) {
    SYSTEM("Sistema"),
    DARK("Escuro"),
    LIGHT("Claro"),
}

enum class RebootTarget(val label: String, val adbArg: String, val fastbootCmd: String) {
    SYSTEM("Sistema", "", "reboot"),
    RECOVERY("Recovery", "recovery", "reboot-recovery"),
    BOOTLOADER("Bootloader", "bootloader", "reboot-bootloader"),
    FASTBOOTD("Fastbootd", "fastboot", "reboot-fastboot"),
    SIDELOAD("Sideload", "sideload", ""),
}

data class DetectedUsbDevice(
    val deviceName: String,
    val vendorId: Int,
    val productId: Int,
    val productName: String,
    val manufacturerName: String,
    val serialNumber: String,
    val protocol: DeviceProtocol,
    val hasPermission: Boolean,
    val interfaceIndex: Int,
    val endpointInAddress: Int,
    val endpointOutAddress: Int,
) {
    val displayTitle: String
        get() = productName.ifBlank { manufacturerName.ifBlank { "Dispositivo USB" } }

    val vidPidHex: String
        get() = "%04X:%04X".format(vendorId, productId)
}

data class DiscoveredWifiDevice(
    val serviceName: String,
    val serviceType: String,
    val host: String,
    val port: Int,
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val target: String, val detail: String = "Negociando protocolo...") : ConnectionState
    data class AwaitingAuth(val target: String) : ConnectionState
    data class Connected(
        val target: String,
        val protocol: DeviceProtocol,
        val banner: String,
        val isSideloadMode: Boolean = false,
    ) : ConnectionState
    data class Error(val message: String, val target: String? = null) : ConnectionState
}

data class DeviceInfo(
    val model: String = "—",
    val manufacturer: String = "—",
    val codename: String = "—",
    val androidVersion: String = "—",
    val sdkLevel: String = "—",
    val securityPatch: String = "—",
    val abi: String = "—",
    val serial: String = "—",
    val batteryLevel: Int? = null,
    val batteryStatus: String = "—",
    val batteryTempC: Float? = null,
    val resolution: String = "—",
    val kernel: String = "—",
    val storageSummary: String = "—",
    val bootloaderSlot: String = "—",
    val isRooted: Boolean = false,
    val updatedAtMs: Long = 0L,
)

data class InstalledAppInfo(
    val packageName: String,
    val apkPath: String,
    val isSystem: Boolean,
)

data class TerminalEntry(
    val id: Long,
    val text: String,
    val kind: TerminalLineKind,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class FastbootVar(
    val key: String,
    val value: String,
)

data class FastbootLogEntry(
    val id: Long,
    val prefix: String,
    val message: String,
    val isError: Boolean = false,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class InspectedPackageFile(
    val uriString: String,
    val displayName: String,
    val sizeBytes: Long,
    val sha256: String,
    val isZip: Boolean,
    val isApk: Boolean,
    val isImage: Boolean,
    val otaMetadata: Map<String, String> = emptyMap(),
    val payloadProperties: Map<String, String> = emptyMap(),
    val hasUpdaterScript: Boolean = false,
    val zipEntryCount: Int = 0,
    val inspectedAtMs: Long = System.currentTimeMillis(),
)

data class TransferProgress(
    val label: String,
    val bytesTransferred: Long,
    val totalBytes: Long,
    val active: Boolean,
    val statusMessage: String = "",
) {
    val fraction: Float
        get() = if (totalBytes > 0) (bytesTransferred.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f) else 0f
}

data class RsaKeyDetails(
    val fingerprintSha256: String,
    val publicKeyBase64: String,
    val algorithmLabel: String,
    val createdAtMs: Long,
)

data class HostCapabilities(
    val supportsUsbHost: Boolean,
    val androidVersion: String,
    val sdkInt: Int,
    val deviceModel: String,
    val primaryAbi: String,
)
