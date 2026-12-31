package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.protocol.AdbClient
import com.example.data.protocol.AdbCryptoManager
import com.example.data.protocol.AdbProtocol
import com.example.data.protocol.AdbTransport
import com.example.data.protocol.FastbootClient
import com.example.domain.FastbootVar
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.io.ByteArrayInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.ArrayDeque

/**
 * Simula falhas reais de ADB, OTA Sideload, Sync/APK e Fastboot direto na lógica do protocolo
 * usando um AdbTransport em memória — sem depender de cabo ou aparelho físico.
 */
@RunWith(RobolectricTestRunner::class)
class ProtocolFailureSimulationTest {

    private class FakeAdbTransport(
        private val incoming: ArrayDeque<AdbProtocol.Packet> = ArrayDeque(),
        private val onReadEmpty: () -> Nothing = { throw IOException("Timeout simulado") },
    ) : AdbTransport {
        val sent = mutableListOf<AdbProtocol.Packet>()
        val timeoutsRequested = mutableListOf<Int>()
        override val label: String = "fake-usb"
        override var isOpen: Boolean = true

        override fun writePacket(packet: AdbProtocol.Packet) {
            if (!isOpen) throw IOException("Cabo desconectado")
            sent.add(packet)
        }

        override fun readPacket(timeoutMs: Int): AdbProtocol.Packet {
            timeoutsRequested.add(timeoutMs)
            if (!isOpen) throw IOException("Cabo desconectado")
            return if (incoming.isNotEmpty()) incoming.removeFirst() else onReadEmpty()
        }

        override fun close() {
            isOpen = false
        }
    }

    private fun newCrypto(): AdbCryptoManager {
        val ctx: Context = ApplicationProvider.getApplicationContext()
        return AdbCryptoManager(ctx)
    }

    @Test
    fun adbConnectRejectsWirelessTlsStlsGracefully() = runTest {
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(listOf(AdbProtocol.Packet(AdbProtocol.CMD_STLS, 0, 0)))
        )
        val client = AdbClient(transport, newCrypto())
        val result = client.connect()
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("TLS"))
    }

    @Test
    fun adbConnectFailsWhenUserDeniesRsaPopupRepeatedly() = runTest {
        val token = ByteArray(20) { (it + 1).toByte() }
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_AUTH, AdbProtocol.AUTH_TOKEN, 0, token),
                    AdbProtocol.Packet(AdbProtocol.CMD_AUTH, AdbProtocol.AUTH_TOKEN, 0, token),
                    AdbProtocol.Packet(AdbProtocol.CMD_AUTH, AdbProtocol.AUTH_TOKEN, 0, token),
                )
            )
        )
        var promptedAuth = false
        val client = AdbClient(transport, newCrypto())
        val result = client.connect(onAwaitingAuth = { promptedAuth = true })

        assertTrue(promptedAuth)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message.orEmpty().contains("recusada"))
        assertEquals(AdbProtocol.AUTH_SIGNATURE, transport.sent[1].arg0)
        assertEquals(AdbProtocol.AUTH_RSAPUBLICKEY, transport.sent[2].arg0)
    }

    @Test
    fun adbShellFailsOnImmediateCloseRejection() = runTest {
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_CLSE, 99, 1)
                )
            )
        )
        val client = AdbClient(transport, newCrypto())
        val result = client.executeShell("getprop ro.product.model")
        assertTrue("CLSE imediato sem OKAY deve falhar", result.isFailure)
    }

    @Test
    fun adbHeaderRejectsCorruptedMagicAndHugePayload() {
        val badMagic = AdbProtocol.encodeHeader(AdbProtocol.CMD_CNXN, 1, 2, byteArrayOf(1, 2, 3))
        badMagic[20] = (badMagic[20].toInt() xor 0xFF).toByte()
        val magicFailed = runCatching { AdbProtocol.decodeHeader(badMagic) }.isFailure
        assertTrue(magicFailed)

        val hugeBuf = ByteBuffer.allocate(AdbProtocol.HEADER_SIZE).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(AdbProtocol.CMD_WRTE)
            .putInt(1)
            .putInt(2)
            .putInt(50 * 1024 * 1024) // 50 MB > limite 16 MB
            .putInt(0)
            .putInt(AdbProtocol.CMD_WRTE xor -1)
            .array()
        assertTrue(runCatching { AdbProtocol.decodeHeader(hugeBuf) }.isFailure)
    }

    @Test
    fun adbSyncPushFailsWhenDeviceClosesChannelBeforeAck() = runTest {
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1), // abre sync:
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1), // ack SEND
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1), // ack DATA
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1), // ack DONE
                    AdbProtocol.Packet(AdbProtocol.CMD_CLSE, 77, 1), // fecha sem OKAY/FAIL!
                )
            )
        )
        val client = AdbClient(transport, newCrypto())
        val res = client.pushFile(
            remotePath = "/data/local/tmp/test.apk",
            inputStream = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
            totalBytes = 4L,
            onProgress = { _, _ -> },
        )
        assertTrue("CLSE antes de OKAY/FAIL deve retornar erro", res.isFailure)
    }

    @Test
    fun adbSyncPushReportsRemoteFailMessage() = runTest {
        val msgBytes = "No space left on device".toByteArray(Charsets.UTF_8)
        val failPayload = ByteBuffer.allocate(8 + msgBytes.size).order(ByteOrder.LITTLE_ENDIAN)
            .putInt(AdbProtocol.SYNC_ID_FAIL)
            .putInt(msgBytes.size)
            .put(msgBytes)
            .array()
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 77, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 77, 1, failPayload),
                )
            )
        )
        val client = AdbClient(transport, newCrypto())
        val res = client.pushFile(
            remotePath = "/data/local/tmp/big.apk",
            inputStream = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
            totalBytes = 4L,
            onProgress = { _, _ -> },
        )
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull()?.message.orEmpty().contains("No space left on device"))
    }

    @Test
    fun otaSideloadFailsIfCableDropsBeforeDoneDone() = runTest {
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "00000000".toByteArray()),
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1), // ack bloco 0
                    AdbProtocol.Packet(AdbProtocol.CMD_CLSE, 55, 1), // desconectou sem DONEDONE!
                )
            )
        )
        val client = AdbClient(transport, newCrypto())
        val res = client.sideloadOta(
            fileSize = 100L,
            blockSize = 64,
            readBlock = { _, len -> ByteArray(len) { 0x42 } },
            onProgress = { _, _, _ -> },
        )
        assertTrue("Desconexão antes de DONEDONE deve falhar", res.isFailure)
        assertTrue(transport.timeoutsRequested.contains(AdbClient.SIDELOAD_READ_TIMEOUT_MS))
    }

    @Test
    fun otaSideloadFailsOnFailFailAndOutOfBoundsAndShortRead() = runTest {
        // FAILFAIL do recovery (assinatura inválida / device errado)
        val failTransport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "FAILFAIL".toByteArray()),
                )
            )
        )
        val failRes = AdbClient(failTransport, newCrypto()).sideloadOta(
            fileSize = 128L,
            blockSize = 64,
            readBlock = { _, len -> ByteArray(len) },
            onProgress = { _, _, _ -> },
        )
        assertTrue(failRes.isFailure)
        assertTrue(failRes.exceptionOrNull()?.message.orEmpty().contains("FAILFAIL"))

        // Bloco fora do limite do arquivo
        val oobTransport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "00000999".toByteArray()),
                )
            )
        )
        val oobRes = AdbClient(oobTransport, newCrypto()).sideloadOta(
            fileSize = 128L,
            blockSize = 64,
            readBlock = { _, len -> ByteArray(len) },
            onProgress = { _, _, _ -> },
        )
        assertTrue(oobRes.isFailure)

        // Leitura curta (nunca enviar zeros silenciosamente!)
        val shortTransport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "00000000".toByteArray()),
                )
            )
        )
        val shortRes = AdbClient(shortTransport, newCrypto()).sideloadOta(
            fileSize = 128L,
            blockSize = 64,
            readBlock = { _, _ -> ByteArray(10) }, // retornou só 10 bytes em vez de 64!
            onProgress = { _, _, _ -> },
        )
        assertTrue(shortRes.isFailure)
        assertTrue(shortRes.exceptionOrNull()?.message.orEmpty().contains("incompleto"))
    }

    @Test
    fun otaSideloadRandomAccessSeekAndDoneDoneSucceeds() = runTest {
        val fakeOta = ByteArray(150) { it.toByte() }
        val transport = FakeAdbTransport(
            incoming = ArrayDeque(
                listOf(
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    // Pede bloco 2 (último, parcial: 22 bytes), depois bloco 0 (64 bytes), depois DONEDONE
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "00000002".toByteArray()),
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "00000000".toByteArray()),
                    AdbProtocol.Packet(AdbProtocol.CMD_OKAY, 55, 1),
                    AdbProtocol.Packet(AdbProtocol.CMD_WRTE, 55, 1, "DONEDONE".toByteArray()),
                )
            )
        )
        val res = AdbClient(transport, newCrypto()).sideloadOta(
            fileSize = fakeOta.size.toLong(),
            blockSize = 64,
            readBlock = { offset, len -> fakeOta.copyOfRange(offset.toInt(), offset.toInt() + len) },
            onProgress = { _, _, _ -> },
        )
        assertTrue(res.isSuccess)
        val block2Sent = transport.sent.first { it.command == AdbProtocol.CMD_WRTE }.data
        assertEquals(22, block2Sent.size)
        assertEquals(128.toByte(), block2Sent[0])
    }

    @Test
    fun fastbootRejectsInvalidDownloadSizesAndHandlesBadFrames() {
        assertNull(FastbootClient.extractMaxDownloadSizeBytes(listOf(FastbootVar("max-download-size", "0x0"))))
        assertNull(FastbootClient.extractMaxDownloadSizeBytes(listOf(FastbootVar("max-download-size", "-1"))))
        assertNull(FastbootClient.extractMaxDownloadSizeBytes(listOf(FastbootVar("max-download-size", "abcxyz"))))
        assertEquals(
            536_870_912L,
            FastbootClient.extractMaxDownloadSizeBytes(listOf(FastbootVar("max-download-size", "536870912")))
        )
        assertEquals("RAW", FastbootClient.parseResponseFrame("OK").prefix)
        assertTrue(FastbootClient.isDestructiveCommand("flashing lock_critical"))
        assertTrue(FastbootClient.isDestructiveCommand("fastboot -w reboot"))
        assertTrue(!FastbootClient.isDestructiveCommand("flash:boot"))
        assertTrue(!FastbootClient.isDestructiveCommand("flashing get_unlock_ability"))
    }
}
