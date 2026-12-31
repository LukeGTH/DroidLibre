package com.example.data.protocol

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import com.example.domain.FastbootVar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.Closeable
import java.io.IOException
import java.io.InputStream

/**
 * Pure Kotlin implementation of the open-source AOSP Fastboot USB protocol.
 * Supports INFO/TEXT/OKAY/FAIL/DATA responses, getvar:all, download + flash, erase, set_active, reboot.
 */
class FastbootClient(
    private val device: UsbDevice,
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val endpointIn: UsbEndpoint,
    private val endpointOut: UsbEndpoint,
) : Closeable {

    private val mutex = Mutex()
    val label: String = device.productName ?: "Fastboot ${device.vendorId}:${device.productId}"

    init {
        if (!connection.claimInterface(usbInterface, true)) {
            throw IOException("Não foi possível reivindicar a interface USB Fastboot.")
        }
    }

    data class CommandResult(
        val success: Boolean,
        val okMessage: String,
        val infoLines: List<String>,
        val errorMessage: String? = null,
    )

    suspend fun sendCommand(
        command: String,
        timeoutMs: Int = 15_000,
        onInfo: (prefix: String, message: String) -> Unit = { _, _ -> },
    ): Result<CommandResult> = withContext(Dispatchers.IO) {
        if (isDestructiveCommand(command)) {
            val msg = "Comando destrutivo bloqueado por segurança: $command"
            onInfo("FAIL", msg)
            return@withContext Result.failure(SecurityException(msg))
        }
        mutex.withLock {
            runCatching {
                val cmdBytes = command.toByteArray(Charsets.US_ASCII)
                val sent = connection.bulkTransfer(endpointOut, cmdBytes, cmdBytes.size, timeoutMs)
                if (sent < 0) throw IOException("Falha ao enviar comando Fastboot: $command")
                readResponses(timeoutMs, onInfo)
            }
        }
    }

    suspend fun getAllVars(
        onInfo: (prefix: String, message: String) -> Unit = { _, _ -> },
    ): Result<List<FastbootVar>> = withContext(Dispatchers.IO) {
        sendCommand("getvar:all", timeoutMs = 20_000, onInfo = onInfo).map { result ->
            parseGetVarAll(result.infoLines)
        }
    }

    /**
     * Executes Fastboot download (`download:%08x`), streams raw bytes from [inputStream],
     * and optionally flashes [flashPartition] right after OKAY.
     */
    suspend fun downloadAndFlash(
        inputStream: InputStream,
        imageSize: Long,
        flashPartition: String?,
        bootOnly: Boolean = false,
        onProgress: (Long, Long, String) -> Unit,
        onInfo: (prefix: String, message: String) -> Unit = { _, _ -> },
    ): Result<CommandResult> = withContext(Dispatchers.IO) {
        mutex.withLock {
            runCatching {
                val dlCmd = "download:%08x".format(imageSize)
                val cmdBytes = dlCmd.toByteArray(Charsets.US_ASCII)
                if (connection.bulkTransfer(endpointOut, cmdBytes, cmdBytes.size, 15_000) < 0) {
                    throw IOException("Falha ao iniciar $dlCmd")
                }
                val buf = ByteArray(256)
                val respLen = connection.bulkTransfer(endpointIn, buf, buf.size, 15_000)
                if (respLen < 4) throw IOException("Resposta inválida ao comando download.")
                val resp = String(buf, 0, respLen, Charsets.US_ASCII)
                val parsed = parseResponseFrame(resp)
                if (parsed.prefix == "FAIL") {
                    throw IOException(parsed.message.ifBlank { "Bootloader recusou o download." })
                }
                if (parsed.prefix != "DATA") {
                    throw IOException("Esperado DATA, recebido: $resp")
                }
                val expectedSize = parsed.message.trim().toLongOrNull(16) ?: imageSize
                onInfo("DATA", "Bootloader pronto para receber $expectedSize bytes.")

                val chunk = ByteArray(DOWNLOAD_CHUNK_BYTES)
                var transferred = 0L
                while (transferred < expectedSize) {
                    val toRead = minOf(chunk.size.toLong(), expectedSize - transferred).toInt()
                    val read = inputStream.read(chunk, 0, toRead)
                    if (read <= 0) {
                        throw IOException("Fim prematuro ao ler imagem Fastboot ($transferred / $expectedSize bytes).")
                    }
                    var offset = 0
                    while (offset < read) {
                        val slice = if (offset == 0 && read == chunk.size) chunk else chunk.copyOfRange(offset, read)
                        val wrote = connection.bulkTransfer(endpointOut, slice, slice.size, 30_000)
                        if (wrote <= 0) throw IOException("Erro de transferência USB durante download Fastboot.")
                        offset += wrote
                    }
                    transferred += read
                    onProgress(transferred, expectedSize, "Enviando imagem via Fastboot...")
                }

                val dlDone = readResponses(DOWNLOAD_ACK_TIMEOUT_MS, onInfo)
                if (!dlDone.success) return@runCatching dlDone

                val postCmd = when {
                    bootOnly -> "boot"
                    !flashPartition.isNullOrBlank() -> "flash:$flashPartition"
                    else -> return@runCatching dlDone
                }
                onProgress(expectedSize, expectedSize, "Executando $postCmd... Não desconecte o cabo.")
                val postBytes = postCmd.toByteArray(Charsets.US_ASCII)
                if (connection.bulkTransfer(endpointOut, postBytes, postBytes.size, 30_000) < 0) {
                    throw IOException("Falha ao enviar $postCmd")
                }
                readResponses(FLASH_RESPONSE_TIMEOUT_MS, onInfo)
            }
        }
    }

    private fun readResponses(
        timeoutMs: Int,
        onInfo: (prefix: String, message: String) -> Unit,
    ): CommandResult {
        val infoLines = mutableListOf<String>()
        val buf = ByteArray(256)
        repeat(2048) {
            val len = connection.bulkTransfer(endpointIn, buf, buf.size, timeoutMs)
            if (len < 0) throw IOException("Timeout ou desconexão na leitura Fastboot.")
            if (len == 0) return@repeat
            val raw = String(buf, 0, len, Charsets.US_ASCII).trimEnd('\u0000')
            val frame = parseResponseFrame(raw)
            when (frame.prefix) {
                "INFO", "TEXT" -> {
                    infoLines.add(frame.message)
                    onInfo(frame.prefix, frame.message)
                }
                "OKAY" -> {
                    onInfo("OKAY", frame.message.ifBlank { "Concluído" })
                    return CommandResult(true, frame.message, infoLines)
                }
                "FAIL" -> {
                    onInfo("FAIL", frame.message.ifBlank { "Falha desconhecida" })
                    return CommandResult(false, "", infoLines, frame.message)
                }
                else -> {
                    infoLines.add(raw)
                    onInfo("RAW", raw)
                }
            }
        }
        return CommandResult(false, "", infoLines, "Número máximo de respostas excedido.")
    }

    override fun close() {
        runCatching { connection.releaseInterface(usbInterface) }
        runCatching { connection.close() }
    }

    data class ResponseFrame(val prefix: String, val message: String)

    companion object {
        const val DOWNLOAD_CHUNK_BYTES = 16 * 1024
        const val DOWNLOAD_ACK_TIMEOUT_MS = 60_000
        const val FLASH_RESPONSE_TIMEOUT_MS = 300_000

        fun isDestructiveCommand(rawCommand: String): Boolean {
            val normalized = rawCommand.trim().lowercase()
            return normalized.contains("flashing lock") ||
                normalized.contains("flashing lock_critical") ||
                normalized.contains("oem lock") ||
                normalized.startsWith("erase") ||
                normalized.contains(" erase:") ||
                normalized.startsWith("format") ||
                normalized.contains(" format:") ||
                Regex("(^|\\s)-w(\\s|$)").containsMatchIn(normalized)
        }

        fun extractMaxDownloadSizeBytes(vars: List<FastbootVar>): Long? {
            val raw = vars.firstOrNull { it.key.equals("max-download-size", ignoreCase = true) }
                ?.value
                ?.trim()
                ?: return null
            val parsed = if (raw.startsWith("0x", ignoreCase = true)) {
                raw.substring(2).toLongOrNull(16)
            } else {
                raw.toLongOrNull(10) ?: raw.toLongOrNull(16)
            }
            return parsed?.takeIf { it > 0L }
        }

        fun parseResponseFrame(raw: String): ResponseFrame {
            if (raw.length < 4) return ResponseFrame("RAW", raw)
            return ResponseFrame(raw.substring(0, 4), raw.substring(4))
        }

        fun parseGetVarAll(infoLines: List<String>): List<FastbootVar> {
            return infoLines.mapNotNull { line ->
                val cleaned = line.removePrefix("(bootloader)").trim()
                val idx = cleaned.indexOf(':')
                if (idx <= 0) return@mapNotNull null
                val key = cleaned.substring(0, idx).trim()
                val value = cleaned.substring(idx + 1).trim()
                if (key.isEmpty()) null else FastbootVar(key, value)
            }
        }

        fun findFastbootEndpoints(usbInterface: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
            var epIn: UsbEndpoint? = null
            var epOut: UsbEndpoint? = null
            for (i in 0 until usbInterface.endpointCount) {
                val ep = usbInterface.getEndpoint(i)
                if (ep.type == UsbConstants.USB_ENDPOINT_XFER_BULK) {
                    if (ep.direction == UsbConstants.USB_DIR_IN) epIn = ep
                    else epOut = ep
                }
            }
            return if (epIn != null && epOut != null) epIn to epOut else null
        }
    }
}
