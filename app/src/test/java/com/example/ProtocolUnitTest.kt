package com.example

import com.example.data.protocol.AdbClient
import com.example.data.protocol.AdbCryptoManager
import com.example.data.protocol.AdbProtocol
import com.example.data.protocol.FastbootClient
import com.example.data.protocol.OtaInspector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyPairGenerator

class ProtocolUnitTest {

    @Test
    fun adbHeaderRoundTripAndChecksum() {
        val payload = "host::features=cmd,shell_v2\u0000".toByteArray(Charsets.UTF_8)
        val header = AdbProtocol.encodeHeader(
            command = AdbProtocol.CMD_CNXN,
            arg0 = AdbProtocol.A_VERSION,
            arg1 = AdbProtocol.MAX_PAYLOAD_DEFAULT,
            data = payload,
        )
        assertEquals(AdbProtocol.HEADER_SIZE, header.size)
        val decoded = AdbProtocol.decodeHeader(header)
        assertEquals(AdbProtocol.CMD_CNXN, decoded.command)
        assertEquals(AdbProtocol.A_VERSION, decoded.arg0)
        assertEquals(payload.size, decoded.dataLength)
        assertEquals(AdbProtocol.checksum(payload), decoded.dataCheck)
    }

    @Test
    fun adbPublicKeyStructMatches524Bytes() {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        assertTrue(AdbCryptoManager.verifyPublicKeyEncodingSize(kp.public))

        val fakeToken = ByteArray(20) { it.toByte() }
        val signature = AdbCryptoManager.signWithPrivateKey(fakeToken, kp.private)
        assertEquals(256, signature.size)
    }

    @Test
    fun adbDeviceInfoParsesPropsAndBattery() {
        val raw = """
            MODEL=Pixel 9 Pro
            MFG=Google
            CODE=caiman
            VER=15
            SDK=35
            PATCH=2026-01-05
            ABI=arm64-v8a
            SERIAL=ABC12345
            SLOT=_a
            KERNEL=6.1.75
            WMSIZE=Physical size: 1280x2856
            DF=/dev/block/dm-5 110G 42G 68G 39% /data
            BATT=level: 84;status: 2;temperature: 315;
            ROOT=no
        """.trimIndent()
        val info = AdbClient.parseDeviceInfo(raw)
        assertEquals("Pixel 9 Pro", info.model)
        assertEquals("15", info.androidVersion)
        assertEquals("35", info.sdkLevel)
        assertEquals(84, info.batteryLevel)
        assertEquals("Carregando", info.batteryStatus)
        assertEquals(31.5f, info.batteryTempC)
        assertEquals("1280x2856", info.resolution)
        assertEquals("_a", info.bootloaderSlot)
    }

    @Test
    fun fastbootParsesGetVarAllAndFrames() {
        val frame = FastbootClient.parseResponseFrame("DATA04000000")
        assertEquals("DATA", frame.prefix)
        assertEquals("04000000", frame.message)

        val vars = FastbootClient.parseGetVarAll(
            listOf(
                "(bootloader) product: caiman",
                "(bootloader) current-slot: a",
                "(bootloader) unlocked: yes",
            )
        )
        assertEquals(3, vars.size)
        assertEquals("product", vars[0].key)
        assertEquals("caiman", vars[0].value)
        assertEquals("a", vars[1].value)
        assertEquals("yes", vars[2].value)
    }

    @Test
    fun otaInspectorParsesMetadataAndFormatsBytes() {
        val out = mutableMapOf<String, String>()
        OtaInspector.parseKeyValue(
            """
            # AOSP OTA metadata
            ota-type=AB
            pre-device=caiman
            post-sdk-level=35
            """.trimIndent(),
            out,
        )
        assertEquals("AB", out["ota-type"])
        assertEquals("35", out["post-sdk-level"])
        assertEquals("1.00 MB", OtaInspector.formatBytes(1024L * 1024L))
    }

    @Test
    fun fastbootSafetyHelpersAndHardenedLimits() {
        assertTrue(FastbootClient.isDestructiveCommand("flashing lock"))
        assertTrue(FastbootClient.isDestructiveCommand("oem lock"))
        assertTrue(FastbootClient.isDestructiveCommand("erase:userdata"))
        assertTrue(FastbootClient.isDestructiveCommand("format:cache"))
        assertTrue(!FastbootClient.isDestructiveCommand("getvar:all"))
        assertTrue(!FastbootClient.isDestructiveCommand("set_active:a"))

        val vars = listOf(com.example.domain.FastbootVar("max-download-size", "0x20000000"))
        assertEquals(536_870_912L, FastbootClient.extractMaxDownloadSizeBytes(vars))
        assertEquals(16 * 1024, FastbootClient.DOWNLOAD_CHUNK_BYTES)
        assertEquals(300_000, FastbootClient.FLASH_RESPONSE_TIMEOUT_MS)
        assertEquals(2_700_000, AdbClient.SIDELOAD_READ_TIMEOUT_MS)
    }
}
