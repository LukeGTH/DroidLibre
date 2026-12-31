package com.example.data.protocol

import android.content.Context
import android.util.Base64
import com.example.domain.RsaKeyDetails
import java.io.File
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher

/**
 * Generates, persists, and formats real AOSP-compatible RSA-2048 keys for ADB AUTH.
 * Keys remain strictly inside app-private internal storage (filesDir).
 */
class AdbCryptoManager(context: Context) {

    private val privateKeyFile = File(context.filesDir, "adbkey.pk8")
    private val publicKeyFile = File(context.filesDir, "adbkey.pub.der")
    private var cachedKeyPair: KeyPair? = null

    @Synchronized
    fun getOrCreateKeyPair(): KeyPair {
        cachedKeyPair?.let { return it }
        if (privateKeyFile.exists() && publicKeyFile.exists()) {
            runCatching {
                val kf = KeyFactory.getInstance("RSA")
                val priv = kf.generatePrivate(PKCS8EncodedKeySpec(privateKeyFile.readBytes()))
                val pub = kf.generatePublic(X509EncodedKeySpec(publicKeyFile.readBytes()))
                return KeyPair(pub, priv).also { cachedKeyPair = it }
            }
        }
        return generateAndSave()
    }

    @Synchronized
    fun regenerateKeyPair(): RsaKeyDetails {
        cachedKeyPair = null
        privateKeyFile.delete()
        publicKeyFile.delete()
        generateAndSave()
        return getKeyDetails()
    }

    private fun generateAndSave(): KeyPair {
        val kpg = KeyPairGenerator.getInstance("RSA")
        kpg.initialize(2048)
        val kp = kpg.generateKeyPair()
        privateKeyFile.writeBytes(kp.private.encoded)
        publicKeyFile.writeBytes(kp.public.encoded)
        cachedKeyPair = kp
        return kp
    }

    /**
     * Signs an ADB 20-byte AUTH TOKEN using raw PKCS#1 v1.5 RSA padding over the
     * ASN.1 SHA-1 DigestInfo prefix, matching AOSP adbd verification exactly.
     */
    fun signToken(token: ByteArray): ByteArray {
        val kp = getOrCreateKeyPair()
        return signWithPrivateKey(token, kp.private)
    }

    fun getAndroidPublicKeyBytes(): ByteArray {
        val kp = getOrCreateKeyPair()
        val encoded = encodeAndroidRsaPublicKey(kp.public as RSAPublicKey)
        val b64 = Base64.encodeToString(encoded, Base64.NO_WRAP)
        return "$b64 $KEY_USER_HOST\u0000".toByteArray(Charsets.US_ASCII)
    }

    fun getKeyDetails(): RsaKeyDetails {
        val kp = getOrCreateKeyPair()
        val encodedStruct = encodeAndroidRsaPublicKey(kp.public as RSAPublicKey)
        val b64 = Base64.encodeToString(encodedStruct, Base64.NO_WRAP)
        val digest = MessageDigest.getInstance("SHA-256").digest(encodedStruct)
        val fingerprint = digest.joinToString(":") { "%02X".format(it) }
        return RsaKeyDetails(
            fingerprintSha256 = fingerprint,
            publicKeyBase64 = "$b64 $KEY_USER_HOST",
            algorithmLabel = "RSA-2048 (AOSP android_pubkey)",
            createdAtMs = if (privateKeyFile.exists()) privateKeyFile.lastModified() else System.currentTimeMillis(),
        )
    }

    companion object {
        private const val KEY_USER_HOST = "droidlibre@android"
        private const val ANDROID_PUBKEY_MODULUS_WORDS = 64 // 2048 bits / 32 bits

        // ASN.1 DER prefix for SHA-1 DigestInfo (RFC 3447 / AOSP adb)
        private val SHA1_DIGEST_INFO_PREFIX = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2B, 0x0E,
            0x03, 0x02, 0x1A, 0x05, 0x00, 0x04, 0x14,
        )

        fun signWithPrivateKey(token: ByteArray, privateKey: PrivateKey): ByteArray {
            val cipher = Cipher.getInstance("RSA/ECB/PKCS1Padding")
            cipher.init(Cipher.ENCRYPT_MODE, privateKey)
            cipher.update(SHA1_DIGEST_INFO_PREFIX)
            return cipher.doFinal(token)
        }

        /**
         * Serializes an RSAPublicKey into the 524-byte little-endian AOSP RSAPublicKey struct:
         * uint32 len, uint32 n0inv, uint32 n[64], uint32 rr[64], uint32 exponent
         */
        fun encodeAndroidRsaPublicKey(publicKey: RSAPublicKey): ByteArray {
            val modulus = publicKey.modulus
            val r32 = BigInteger.ONE.shiftLeft(32)
            val r = BigInteger.ONE.shiftLeft(2048)
            val rr = r.multiply(r).mod(modulus)
            val n0inv = modulus.mod(r32).modInverse(r32).negate().mod(r32)

            val buffer = ByteBuffer.allocate(4 + 4 + 256 + 256 + 4).order(ByteOrder.LITTLE_ENDIAN)
            buffer.putInt(ANDROID_PUBKEY_MODULUS_WORDS)
            buffer.putInt(n0inv.toInt())
            buffer.put(toLittleEndianFixed(modulus, 256))
            buffer.put(toLittleEndianFixed(rr, 256))
            buffer.putInt(publicKey.publicExponent.toInt())
            return buffer.array()
        }

        private fun toLittleEndianFixed(value: BigInteger, size: Int): ByteArray {
            val raw = value.toByteArray()
            val out = ByteArray(size)
            // raw is big-endian two's complement; copy from right to left into LE output
            var outIdx = 0
            for (i in raw.size - 1 downTo 0) {
                if (outIdx >= size) break
                out[outIdx++] = raw[i]
            }
            return out
        }

        fun verifyPublicKeyEncodingSize(publicKey: PublicKey): Boolean {
            val rsa = publicKey as? RSAPublicKey ?: return false
            return encodeAndroidRsaPublicKey(rsa).size == 524
        }
    }
}
