package com.example.data.protocol

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import java.io.Closeable
import java.io.DataInputStream
import java.io.IOException
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket

interface AdbTransport : Closeable {
    val label: String
    val isOpen: Boolean

    @Throws(IOException::class)
    fun writePacket(packet: AdbProtocol.Packet)

    @Throws(IOException::class)
    fun readPacket(timeoutMs: Int = 10_000): AdbProtocol.Packet
}

/**
 * Direct ADB over TCP/Wi-Fi transport (standard port 5555 or custom adbd port).
 */
class TcpAdbTransport(
    val host: String,
    val port: Int,
    connectTimeoutMs: Int = 5_000,
) : AdbTransport {

    private val socket = Socket()
    private val input: DataInputStream
    private val output: OutputStream
    private val writeLock = Any()

    override val label: String = "$host:$port"
    override val isOpen: Boolean
        get() = !socket.isClosed && socket.isConnected

    init {
        socket.tcpNoDelay = true
        socket.connect(InetSocketAddress(host, port), connectTimeoutMs)
        input = DataInputStream(socket.getInputStream())
        output = socket.getOutputStream()
    }

    override fun writePacket(packet: AdbProtocol.Packet) {
        val header = AdbProtocol.encodeHeader(packet.command, packet.arg0, packet.arg1, packet.data)
        synchronized(writeLock) {
            output.write(header)
            if (packet.data.isNotEmpty()) {
                output.write(packet.data)
            }
            output.flush()
        }
    }

    override fun readPacket(timeoutMs: Int): AdbProtocol.Packet {
        socket.soTimeout = timeoutMs
        val headerBytes = ByteArray(AdbProtocol.HEADER_SIZE)
        input.readFully(headerBytes)
        val parsed = AdbProtocol.decodeHeader(headerBytes)
        val payload = ByteArray(parsed.dataLength)
        if (parsed.dataLength > 0) {
            input.readFully(payload)
        }
        return AdbProtocol.Packet(parsed.command, parsed.arg0, parsed.arg1, payload)
    }

    override fun close() {
        runCatching { socket.close() }
    }
}

/**
 * Direct ADB over Android USB Host OTG bulk endpoints (class 0xFF, subclass 0x42, protocol 0x01).
 */
class UsbAdbTransport(
    private val device: UsbDevice,
    private val connection: UsbDeviceConnection,
    private val usbInterface: UsbInterface,
    private val endpointIn: UsbEndpoint,
    private val endpointOut: UsbEndpoint,
) : AdbTransport {

    private val writeLock = Any()
    @Volatile
    private var closed = false

    override val label: String = device.productName ?: "USB ${device.vendorId}:${device.productId}"
    override val isOpen: Boolean
        get() = !closed

    init {
        if (!connection.claimInterface(usbInterface, true)) {
            throw IOException("Não foi possível reivindicar a interface USB ADB.")
        }
    }

    override fun writePacket(packet: AdbProtocol.Packet) {
        val header = AdbProtocol.encodeHeader(packet.command, packet.arg0, packet.arg1, packet.data)
        synchronized(writeLock) {
            transferOut(header)
            if (packet.data.isNotEmpty()) {
                transferOut(packet.data)
            }
            // Per AOSP USB spec, send zero-length packet if exact multiple of maxPacketSize
            val maxPacket = endpointOut.maxPacketSize.coerceAtLeast(64)
            if (packet.data.isNotEmpty() && packet.data.size % maxPacket == 0) {
                connection.bulkTransfer(endpointOut, ByteArray(0), 0, 1_000)
            }
        }
    }

    private fun transferOut(data: ByteArray) {
        var offset = 0
        val chunkLimit = 16 * 1024
        while (offset < data.size) {
            val len = minOf(chunkLimit, data.size - offset)
            val slice = if (offset == 0 && len == data.size) data else data.copyOfRange(offset, offset + len)
            val sent = connection.bulkTransfer(endpointOut, slice, len, 10_000)
            if (sent < 0) {
                throw IOException("Falha no envio USB bulk OUT (sent=$sent).")
            }
            offset += sent
        }
    }

    override fun readPacket(timeoutMs: Int): AdbProtocol.Packet {
        val headerBytes = readExact(AdbProtocol.HEADER_SIZE, timeoutMs)
        val parsed = AdbProtocol.decodeHeader(headerBytes)
        val payload = if (parsed.dataLength > 0) readExact(parsed.dataLength, timeoutMs) else ByteArray(0)
        return AdbProtocol.Packet(parsed.command, parsed.arg0, parsed.arg1, payload)
    }

    private fun readExact(length: Int, timeoutMs: Int): ByteArray {
        val result = ByteArray(length)
        var offset = 0
        var zeroReads = 0
        val temp = ByteArray(minOf(maxOf(endpointIn.maxPacketSize, 512), 16 * 1024))
        while (offset < length) {
            if (closed) throw IOException("Transporte USB encerrado.")
            val readLen = minOf(temp.size, length - offset)
            val count = connection.bulkTransfer(endpointIn, temp, readLen, timeoutMs)
            if (count < 0) {
                throw IOException("Timeout ou desconexão na leitura USB bulk IN.")
            }
            if (count == 0) {
                zeroReads++
                if (zeroReads >= MAX_CONSECUTIVE_ZERO_READS) {
                    throw IOException("Leitura USB retornou vazio repetidamente (possível falha de cabo OTG).")
                }
                continue
            }
            zeroReads = 0
            System.arraycopy(temp, 0, result, offset, count)
            offset += count
        }
        return result
    }

    override fun close() {
        closed = true
        runCatching { connection.releaseInterface(usbInterface) }
        runCatching { connection.close() }
    }

    companion object {
        private const val MAX_CONSECUTIVE_ZERO_READS = 32

        fun findAdbEndpoints(usbInterface: UsbInterface): Pair<UsbEndpoint, UsbEndpoint>? {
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
