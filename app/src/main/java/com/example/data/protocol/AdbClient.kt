package com.example.data.protocol

import com.example.domain.DeviceInfo
import com.example.domain.InstalledAppInfo
import com.example.domain.RebootTarget
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicInteger

/**
 * High-level AOSP ADB client implementing handshake/RSA auth, shell execution,
 * streaming logcat, sync push + APK install, OTA sideload, package manager, and reboot.
 */
class AdbClient(
    private val transport: AdbTransport,
    private val cryptoManager: AdbCryptoManager,
) : Closeable {

    private val nextLocalId = AtomicInteger(1)
    private val sessionMutex = Mutex()

    @Volatile
    var maxPayloadBytes: Int = AdbProtocol.MAX_PAYLOAD_DEFAULT
        private set

    @Volatile
    var banner: String = ""
        private set

    val isSideloadMode: Boolean
        get() = banner.startsWith("sideload::", ignoreCase = true) ||
            banner.startsWith("rescue::", ignoreCase = true)

    suspend fun connect(
        onAwaitingAuth: () -> Unit = {},
    ): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            transport.writePacket(AdbProtocol.buildConnectPacket())
            var signatureSent = false
            var publicKeySent = false
            repeat(12) {
                val pkt = transport.readPacket(timeoutMs = if (publicKeySent) 60_000 else 15_000)
                when (pkt.command) {
                    AdbProtocol.CMD_CNXN -> {
                        maxPayloadBytes = pkt.arg1.coerceIn(4096, AdbProtocol.MAX_PAYLOAD_DEFAULT)
                        banner = pkt.data.toString(Charsets.UTF_8).trimEnd('\u0000')
                        return@runCatching banner
                    }
                    AdbProtocol.CMD_STLS -> {
                        throw IOException(
                            "O dispositivo exigiu TLS (pareamento sem fio). Use a porta ADB TCP (5555) após `adb tcpip 5555` ou USB OTG."
                        )
                    }
                    AdbProtocol.CMD_AUTH -> {
                        if (pkt.arg0 == AdbProtocol.AUTH_TOKEN) {
                            if (!signatureSent) {
                                signatureSent = true
                                val sig = cryptoManager.signToken(pkt.data)
                                transport.writePacket(AdbProtocol.buildAuthSignature(sig))
                            } else if (!publicKeySent) {
                                publicKeySent = true
                                onAwaitingAuth()
                                val pubKey = cryptoManager.getAndroidPublicKeyBytes()
                                transport.writePacket(AdbProtocol.buildAuthPublicKey(pubKey))
                            } else {
                                throw IOException("Autorização RSA recusada no dispositivo alvo.")
                            }
                        }
                    }
                }
            }
            throw IOException("Tempo esgotado aguardando resposta CNXN do dispositivo.")
        }
    }

    suspend fun executeShell(command: String, timeoutMs: Int = 25_000): Result<String> =
        withContext(Dispatchers.IO) {
            sessionMutex.withLock {
                runCatching {
                    val localId = nextLocalId.getAndIncrement()
                    transport.writePacket(AdbProtocol.buildOpen(localId, "shell:$command"))
                    val out = ByteArrayOutputStream()
                    var remoteId = 0
                    while (true) {
                        val pkt = transport.readPacket(timeoutMs)
                        when (pkt.command) {
                            AdbProtocol.CMD_OKAY -> {
                                if (pkt.arg1 == localId) remoteId = pkt.arg0
                            }
                            AdbProtocol.CMD_WRTE -> {
                                if (pkt.arg1 == localId) {
                                    remoteId = pkt.arg0
                                    out.write(pkt.data)
                                    transport.writePacket(AdbProtocol.buildOkay(localId, remoteId))
                                }
                            }
                            AdbProtocol.CMD_CLSE -> {
                                if (pkt.arg1 == localId) {
                                    if (remoteId == 0) {
                                        throw IOException("O dispositivo recusou a abertura do canal shell (CLSE imediato).")
                                    }
                                    runCatching {
                                        transport.writePacket(AdbProtocol.buildClose(localId, remoteId))
                                    }
                                    break
                                }
                            }
                        }
                    }
                    out.toString("UTF-8").trimEnd()
                }
            }
        }

    suspend fun streamLogcat(
        command: String,
        maxLines: Int = 200,
        onLine: suspend (String) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            runCatching {
                val localId = nextLocalId.getAndIncrement()
                transport.writePacket(AdbProtocol.buildOpen(localId, "shell:$command"))
                var remoteId = 0
                val leftover = StringBuilder()
                var emitted = 0
                while (emitted < maxLines) {
                    val pkt = try {
                        transport.readPacket(timeoutMs = 10_000)
                    } catch (e: IOException) {
                        break
                    }
                    when (pkt.command) {
                        AdbProtocol.CMD_OKAY -> if (pkt.arg1 == localId) remoteId = pkt.arg0
                        AdbProtocol.CMD_WRTE -> {
                            if (pkt.arg1 == localId) {
                                remoteId = pkt.arg0
                                leftover.append(pkt.data.toString(Charsets.UTF_8))
                                val lines = leftover.toString().split('\n')
                                for (i in 0 until lines.size - 1) {
                                    val clean = lines[i].trimEnd('\r')
                                    if (clean.isNotEmpty()) {
                                        onLine(clean)
                                        emitted++
                                    }
                                }
                                leftover.clear()
                                leftover.append(lines.last())
                                transport.writePacket(AdbProtocol.buildOkay(localId, remoteId))
                            }
                        }
                        AdbProtocol.CMD_CLSE -> {
                            if (pkt.arg1 == localId) {
                                if (remoteId != 0) {
                                    runCatching { transport.writePacket(AdbProtocol.buildClose(localId, remoteId)) }
                                }
                                break
                            }
                        }
                    }
                }
                if (remoteId != 0) {
                    runCatching { transport.writePacket(AdbProtocol.buildClose(localId, remoteId)) }
                }
            }.onFailure {
                if (it is CancellationException) throw it
            }
        }
    }

    suspend fun fetchDeviceInfo(): Result<DeviceInfo> = withContext(Dispatchers.IO) {
        runCatching {
            val script = listOf(
                "echo MODEL=$(getprop ro.product.model)",
                "echo MFG=$(getprop ro.product.manufacturer)",
                "echo CODE=$(getprop ro.product.device)",
                "echo VER=$(getprop ro.build.version.release)",
                "echo SDK=$(getprop ro.build.version.sdk)",
                "echo PATCH=$(getprop ro.build.version.security_patch)",
                "echo ABI=$(getprop ro.product.cpu.abi)",
                "echo SERIAL=$(getprop ro.serialno)",
                "echo SLOT=$(getprop ro.boot.slot_suffix)",
                "echo KERNEL=$(uname -r)",
                "echo WMSIZE=$(wm size 2>/dev/null | tail -n 1)",
                "echo DF=$(df -h /data 2>/dev/null | tail -n 1)",
                "echo BATT=$(dumpsys battery 2>/dev/null | grep -E 'level:|status:|temperature:' | tr '\\n' ';')",
                "echo ROOT=$(which su 2>/dev/null || echo no)",
            ).joinToString("; ")
            val raw = executeShell(script, timeoutMs = 20_000).getOrThrow()
            parseDeviceInfo(raw)
        }
    }

    suspend fun listPackages(includeSystem: Boolean): Result<List<InstalledAppInfo>> =
        withContext(Dispatchers.IO) {
            runCatching {
                val cmd = if (includeSystem) "pm list packages -f" else "pm list packages -f -3"
                val raw = executeShell(cmd, timeoutMs = 25_000).getOrThrow()
                raw.lineSequence()
                    .mapNotNull { line ->
                        val clean = line.trim().removePrefix("package:")
                        val eqIdx = clean.lastIndexOf('=')
                        if (eqIdx <= 0) return@mapNotNull null
                        val path = clean.substring(0, eqIdx)
                        val pkg = clean.substring(eqIdx + 1)
                        val isSystem = path.startsWith("/system") ||
                            path.startsWith("/product") ||
                            path.startsWith("/vendor") ||
                            path.startsWith("/system_ext")
                        InstalledAppInfo(packageName = pkg, apkPath = path, isSystem = isSystem)
                    }
                    .sortedBy { it.packageName }
                    .toList()
            }
        }

    suspend fun reboot(target: RebootTarget): Result<Unit> = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            runCatching {
                val localId = nextLocalId.getAndIncrement()
                val dest = "reboot:${target.adbArg}"
                transport.writePacket(AdbProtocol.buildOpen(localId, dest))
                runCatching { transport.readPacket(timeoutMs = 5_000) }
                Unit
            }
        }
    }

    /**
     * Pushes a file using the open-source ADB `sync:` protocol (SEND/DATA/DONE/QUIT).
     */
    suspend fun pushFile(
        remotePath: String,
        inputStream: InputStream,
        totalBytes: Long,
        onProgress: (Long, Long) -> Unit,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            runCatching {
                val localId = nextLocalId.getAndIncrement()
                transport.writePacket(AdbProtocol.buildOpen(localId, "sync:"))
                var remoteId = 0
                while (remoteId == 0) {
                    val pkt = transport.readPacket(10_000)
                    if (pkt.command == AdbProtocol.CMD_OKAY && pkt.arg1 == localId) {
                        remoteId = pkt.arg0
                    } else if (pkt.command == AdbProtocol.CMD_CLSE && pkt.arg1 == localId) {
                        throw IOException("Canal ADB sync recusado pelo dispositivo.")
                    }
                }

                // Send SEND + path,mode (0644 = 33188 decimal)
                val pathMode = "$remotePath,33188".toByteArray(Charsets.UTF_8)
                val sendHeader = AdbProtocol.encodeSyncHeader(AdbProtocol.SYNC_ID_SEND, pathMode.size)
                sendWriteAndAwaitOkay(localId, remoteId, sendHeader + pathMode)

                // Stream DATA chunks
                val buffer = ByteArray(minOf(AdbProtocol.SYNC_DATA_MAX, maxOf(4096, maxPayloadBytes - 16)))
                var sent = 0L
                while (true) {
                    val read = inputStream.read(buffer)
                    if (read <= 0) break
                    val dataHeader = AdbProtocol.encodeSyncHeader(AdbProtocol.SYNC_ID_DATA, read)
                    val chunk = ByteArray(dataHeader.size + read)
                    System.arraycopy(dataHeader, 0, chunk, 0, dataHeader.size)
                    System.arraycopy(buffer, 0, chunk, dataHeader.size, read)
                    sendWriteAndAwaitOkay(localId, remoteId, chunk)
                    sent += read
                    onProgress(sent, totalBytes)
                }

                // Send DONE + mtime
                val mtime = (System.currentTimeMillis() / 1000L).toInt()
                sendWriteAndAwaitOkay(
                    localId,
                    remoteId,
                    AdbProtocol.encodeSyncHeader(AdbProtocol.SYNC_ID_DONE, mtime),
                )

                // Read final OKAY / FAIL from sync daemon
                val responseBytes = readSyncResponse(localId, remoteId)
                if (responseBytes.size >= 4) {
                    val id = ByteBuffer.wrap(responseBytes, 0, 4).order(ByteOrder.LITTLE_ENDIAN).int
                    if (id == AdbProtocol.SYNC_ID_FAIL) {
                        val msg = if (responseBytes.size > 8) {
                            responseBytes.copyOfRange(8, responseBytes.size).toString(Charsets.UTF_8)
                        } else "Erro desconhecido no sync"
                        throw IOException("Falha no envio ADB sync: $msg")
                    }
                }

                runCatching {
                    transport.writePacket(
                        AdbProtocol.buildWrite(localId, remoteId, AdbProtocol.encodeSyncHeader(AdbProtocol.SYNC_ID_QUIT, 0))
                    )
                    transport.writePacket(AdbProtocol.buildClose(localId, remoteId))
                }
                Unit
            }
        }
    }

    /**
     * Streams an OTA .zip via open-source AOSP `sideload-host:<size>:<blockSize>` protocol.
     * The caller supplies a block reader lambda so random-access seeks work over SAF ParcelFileDescriptor.
     */
    suspend fun sideloadOta(
        fileSize: Long,
        blockSize: Int = 65_536,
        readBlock: (offset: Long, length: Int) -> ByteArray,
        onProgress: (Long, Long, String) -> Unit,
    ): Result<String> = withContext(Dispatchers.IO) {
        sessionMutex.withLock {
            runCatching {
                val localId = nextLocalId.getAndIncrement()
                transport.writePacket(AdbProtocol.buildOpen(localId, "sideload-host:$fileSize:$blockSize"))
                var remoteId = 0
                var sentApprox = 0L
                val maxBlock = ((fileSize + blockSize - 1) / blockSize).coerceAtLeast(1)

                while (true) {
                    val pkt = transport.readPacket(timeoutMs = SIDELOAD_READ_TIMEOUT_MS)
                    when (pkt.command) {
                        AdbProtocol.CMD_OKAY -> if (pkt.arg1 == localId) remoteId = pkt.arg0
                        AdbProtocol.CMD_WRTE -> {
                            if (pkt.arg1 != localId) continue
                            remoteId = pkt.arg0
                            transport.writePacket(AdbProtocol.buildOkay(localId, remoteId))
                            val req = pkt.data.toString(Charsets.US_ASCII).trim()
                            when {
                                req.startsWith("DONEDONE") -> {
                                    onProgress(fileSize, fileSize, "OTA concluído com sucesso pelo recovery.")
                                    runCatching { transport.writePacket(AdbProtocol.buildClose(localId, remoteId)) }
                                    return@runCatching "OTA Sideload concluído (DONEDONE)."
                                }
                                req.startsWith("FAILFAIL") -> {
                                    runCatching { transport.writePacket(AdbProtocol.buildClose(localId, remoteId)) }
                                    throw IOException("O recovery rejeitou o pacote OTA (FAILFAIL).")
                                }
                                else -> {
                                    val blockIdx = req.toLongOrNull() ?: continue
                                    if (blockIdx < 0L || blockIdx > maxBlock + 1L) {
                                        throw IOException("Índice de bloco inválido solicitado pelo recovery: $blockIdx (máx: $maxBlock)")
                                    }
                                    val offset = blockIdx * blockSize
                                    if (offset < 0L || offset > fileSize) {
                                        throw IOException("Offset inválido solicitado pelo recovery: $offset (tamanho: $fileSize)")
                                    }
                                    val len = minOf(blockSize.toLong(), (fileSize - offset).coerceAtLeast(0L)).toInt()
                                    val chunk = if (len > 0) readBlock(offset, len) else ByteArray(0)
                                    if (chunk.size != len) {
                                        throw IOException("Bloco incompleto ao ler OTA: esperado $len bytes, obtido ${chunk.size} bytes.")
                                    }
                                    sendWriteAndAwaitOkay(localId, remoteId, chunk)
                                    sentApprox = (sentApprox + chunk.size).coerceAtMost(fileSize)
                                    val pct = ((blockIdx + 1) * 100 / maxBlock).coerceIn(0, 100)
                                    onProgress(sentApprox, fileSize, "Enviando bloco ${blockIdx + 1}/$maxBlock ($pct%)")
                                }
                            }
                        }
                        AdbProtocol.CMD_CLSE -> {
                            if (pkt.arg1 == localId) {
                                if (remoteId != 0) {
                                    runCatching { transport.writePacket(AdbProtocol.buildClose(localId, remoteId)) }
                                }
                                throw IOException("Sessão de sideload encerrada pelo recovery antes do DONEDONE (transferência incompleta).")
                            }
                        }
                    }
                }
                "Sideload finalizado."
            }
        }
    }

    private fun sendWriteAndAwaitOkay(localId: Int, remoteId: Int, payload: ByteArray) {
        val maxChunk = maxPayloadBytes.coerceIn(4096, AdbProtocol.MAX_PAYLOAD_DEFAULT)
        var offset = 0
        while (offset < payload.size || (offset == 0 && payload.isEmpty())) {
            val len = minOf(maxChunk, payload.size - offset)
            val slice = if (offset == 0 && len == payload.size) payload else payload.copyOfRange(offset, offset + len)
            transport.writePacket(AdbProtocol.buildWrite(localId, remoteId, slice))
            while (true) {
                val ack = transport.readPacket(timeoutMs = 30_000)
                if (ack.command == AdbProtocol.CMD_OKAY && ack.arg1 == localId) break
                if (ack.command == AdbProtocol.CMD_CLSE && ack.arg1 == localId) {
                    throw IOException("Dispositivo fechou o canal durante a transferência.")
                }
            }
            if (payload.isEmpty()) break
            offset += len
        }
    }

    private fun readSyncResponse(localId: Int, remoteId: Int): ByteArray {
        while (true) {
            val pkt = transport.readPacket(timeoutMs = 30_000)
            if (pkt.command == AdbProtocol.CMD_WRTE && pkt.arg1 == localId) {
                transport.writePacket(AdbProtocol.buildOkay(localId, remoteId))
                return pkt.data
            }
            if (pkt.command == AdbProtocol.CMD_CLSE && pkt.arg1 == localId) {
                throw IOException("Canal ADB sync encerrado antes da confirmação (OKAY/FAIL) do dispositivo.")
            }
        }
    }

    override fun close() {
        transport.close()
    }

    companion object {
        const val SIDELOAD_READ_TIMEOUT_MS = 2_700_000 // 45 minutos

        fun parseDeviceInfo(raw: String): DeviceInfo {
            val map = mutableMapOf<String, String>()
            raw.lineSequence().forEach { line ->
                val idx = line.indexOf('=')
                if (idx > 0) {
                    map[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                }
            }
            val battRaw = map["BATT"].orEmpty()
            var battLevel: Int? = null
            var battStatus = "—"
            var battTemp: Float? = null
            battRaw.split(';').forEach { part ->
                val trimmed = part.trim()
                when {
                    trimmed.startsWith("level:") -> battLevel = trimmed.substringAfter(':').trim().toIntOrNull()
                    trimmed.startsWith("temperature:") -> {
                        val tenths = trimmed.substringAfter(':').trim().toFloatOrNull()
                        if (tenths != null) battTemp = tenths / 10f
                    }
                    trimmed.startsWith("status:") -> {
                        battStatus = when (trimmed.substringAfter(':').trim()) {
                            "2" -> "Carregando"
                            "3" -> "Descarregando"
                            "4" -> "Sem carga"
                            "5" -> "Completa"
                            else -> "Desconhecido"
                        }
                    }
                }
            }
            val wmSize = map["WMSIZE"].orEmpty()
                .substringAfter("Override size:", map["WMSIZE"].orEmpty().substringAfter("Physical size:", "—"))
                .trim()
                .ifBlank { "—" }
            val dfTokens = map["DF"].orEmpty().split(Regex("\\s+")).filter { it.isNotBlank() }
            val storageSummary = if (dfTokens.size >= 5) {
                "${dfTokens[2]} usados de ${dfTokens[1]} (${dfTokens[4]})"
            } else "—"
            val rootVal = map["ROOT"].orEmpty()
            return DeviceInfo(
                model = map["MODEL"].orEmpty().ifBlank { "—" },
                manufacturer = map["MFG"].orEmpty().ifBlank { "—" },
                codename = map["CODE"].orEmpty().ifBlank { "—" },
                androidVersion = map["VER"].orEmpty().ifBlank { "—" },
                sdkLevel = map["SDK"].orEmpty().ifBlank { "—" },
                securityPatch = map["PATCH"].orEmpty().ifBlank { "—" },
                abi = map["ABI"].orEmpty().ifBlank { "—" },
                serial = map["SERIAL"].orEmpty().ifBlank { "—" },
                batteryLevel = battLevel,
                batteryStatus = battStatus,
                batteryTempC = battTemp,
                resolution = wmSize,
                kernel = map["KERNEL"].orEmpty().ifBlank { "—" },
                storageSummary = storageSummary,
                bootloaderSlot = map["SLOT"].orEmpty().ifBlank { "N/A" },
                isRooted = rootVal.isNotBlank() && rootVal != "no" && rootVal.contains("su"),
                updatedAtMs = System.currentTimeMillis(),
            )
        }
    }
}
