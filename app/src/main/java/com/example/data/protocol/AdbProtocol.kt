package com.example.data.protocol

import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Pure Kotlin implementation of the open-source AOSP ADB packet framing specification.
 * Header layout: 24 bytes little-endian (command, arg0, arg1, dataLength, dataCheck, magic).
 */
object AdbProtocol {
    const val HEADER_SIZE = 24
    const val MAX_PAYLOAD_DEFAULT = 256 * 1024
    const val A_VERSION = 0x01000000

    const val CMD_SYNC = 0x434E5953 // "SYNC"
    const val CMD_CNXN = 0x4E584E43 // "CNXN"
    const val CMD_OPEN = 0x4E45504F // "OPEN"
    const val CMD_OKAY = 0x59414B4F // "OKAY"
    const val CMD_CLSE = 0x45534C43 // "CLSE"
    const val CMD_WRTE = 0x45545257 // "WRTE"
    const val CMD_AUTH = 0x48545541 // "AUTH"
    const val CMD_STLS = 0x534C5453 // "STLS"

    const val AUTH_TOKEN = 1
    const val AUTH_SIGNATURE = 2
    const val AUTH_RSAPUBLICKEY = 3

    // Sync subcommands (4-byte ASCII little-endian)
    const val SYNC_ID_SEND = 0x444E4553 // "SEND"
    const val SYNC_ID_DATA = 0x41544144 // "DATA"
    const val SYNC_ID_DONE = 0x454E4F44 // "DONE"
    const val SYNC_ID_OKAY = 0x59414B4F // "OKAY"
    const val SYNC_ID_FAIL = 0x4C494146 // "FAIL"
    const val SYNC_ID_QUIT = 0x54495551 // "QUIT"
    const val SYNC_DATA_MAX = 65536

    data class Packet(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val data: ByteArray = ByteArray(0),
    ) {
        val commandName: String
            get() = when (command) {
                CMD_CNXN -> "CNXN"
                CMD_AUTH -> "AUTH"
                CMD_OPEN -> "OPEN"
                CMD_OKAY -> "OKAY"
                CMD_WRTE -> "WRTE"
                CMD_CLSE -> "CLSE"
                CMD_SYNC -> "SYNC"
                CMD_STLS -> "STLS"
                else -> "0x%08X".format(command)
            }

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Packet) return false
            return command == other.command &&
                arg0 == other.arg0 &&
                arg1 == other.arg1 &&
                data.contentEquals(other.data)
        }

        override fun hashCode(): Int {
            var result = command
            result = 31 * result + arg0
            result = 31 * result + arg1
            result = 31 * result + data.contentHashCode()
            return result
        }
    }

    fun checksum(data: ByteArray): Int {
        var sum = 0
        for (b in data) {
            sum += (b.toInt() and 0xFF)
        }
        return sum
    }

    fun encodeHeader(command: Int, arg0: Int, arg1: Int, data: ByteArray): ByteArray {
        val buf = ByteBuffer.allocate(HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(command)
        buf.putInt(arg0)
        buf.putInt(arg1)
        buf.putInt(data.size)
        buf.putInt(checksum(data))
        buf.putInt(command xor -0x1)
        return buf.array()
    }

    fun decodeHeader(header: ByteArray): ParsedHeader {
        require(header.size == HEADER_SIZE) { "Cabeçalho ADB inválido (${header.size} bytes)" }
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        val command = buf.int
        val arg0 = buf.int
        val arg1 = buf.int
        val dataLength = buf.int
        val dataCheck = buf.int
        val magic = buf.int
        require(magic == (command xor -0x1)) {
            "Magic ADB inválido para comando 0x%08X".format(command)
        }
        require(dataLength >= 0 && dataLength <= 16 * 1024 * 1024) {
            "Tamanho de payload ADB inválido: $dataLength"
        }
        return ParsedHeader(command, arg0, arg1, dataLength, dataCheck)
    }

    data class ParsedHeader(
        val command: Int,
        val arg0: Int,
        val arg1: Int,
        val dataLength: Int,
        val dataCheck: Int,
    )

    fun buildConnectPacket(maxData: Int = MAX_PAYLOAD_DEFAULT): Packet {
        val identity = "host::features=cmd,shell_v2\u0000".toByteArray(Charsets.UTF_8)
        return Packet(CMD_CNXN, A_VERSION, maxData, identity)
    }

    fun buildAuthSignature(signature: ByteArray): Packet =
        Packet(CMD_AUTH, AUTH_SIGNATURE, 0, signature)

    fun buildAuthPublicKey(androidPubKeyNullTerminated: ByteArray): Packet =
        Packet(CMD_AUTH, AUTH_RSAPUBLICKEY, 0, androidPubKeyNullTerminated)

    fun buildOpen(localId: Int, destination: String): Packet {
        val bytes = (destination + "\u0000").toByteArray(Charsets.UTF_8)
        return Packet(CMD_OPEN, localId, 0, bytes)
    }

    fun buildOkay(localId: Int, remoteId: Int): Packet =
        Packet(CMD_OKAY, localId, remoteId)

    fun buildWrite(localId: Int, remoteId: Int, payload: ByteArray): Packet =
        Packet(CMD_WRTE, localId, remoteId, payload)

    fun buildClose(localId: Int, remoteId: Int): Packet =
        Packet(CMD_CLSE, localId, remoteId)

    fun encodeSyncHeader(id: Int, arg: Int): ByteArray {
        return ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(id)
            .putInt(arg)
            .array()
    }
}
