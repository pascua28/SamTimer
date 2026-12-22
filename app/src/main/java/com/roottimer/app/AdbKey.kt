package com.roottimer.app

import android.content.Context
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.math.BigInteger
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.Signature
import java.security.interfaces.RSAPrivateCrtKey
import java.security.interfaces.RSAPublicKey
import java.security.spec.PKCS8EncodedKeySpec
import java.security.spec.RSAPublicKeySpec
import javax.crypto.Cipher

/**
 * The app's own RSA-2048 ADB identity, ported from Time-My-Galaxy.
 * Root appends the public key to /data/misc/adb/adb_keys once, allowing
 * SamTimer to open a uid-2000 shell over 127.0.0.1:2071 without Shizuku
 * and across reboots.
 */
internal class AdbKey private constructor(
    private val key: PrivateKey,
    val publicBlob: ByteArray,
) {
    /** One line formatted for /data/misc/adb/adb_keys. */
    fun publicLine(): String =
        "${Base64.encodeToString(publicBlob, Base64.NO_WRAP)} $COMMENT"

    /**
     * Sign the 20-byte token adbd sends. adbd verifies with
     * RSA_verify(NID_sha1, token, 20, ...) treating the token as the digest.
     */
    fun sign(token: ByteArray): ByteArray {
        val digest = ByteArray(SHA1_DIGEST_INFO.size + token.size)
        System.arraycopy(SHA1_DIGEST_INFO, 0, digest, 0, SHA1_DIGEST_INFO.size)
        System.arraycopy(token, 0, digest, SHA1_DIGEST_INFO.size, token.size)
        return try {
            Signature.getInstance("NONEwithRSA").run {
                initSign(key)
                update(digest)
                sign()
            }
        } catch (_: java.security.NoSuchAlgorithmException) {
            Cipher.getInstance("RSA/ECB/PKCS1Padding").run {
                init(Cipher.ENCRYPT_MODE, key)
                doFinal(digest)
            }
        }
    }

    companion object {
        private const val FILE = "adb-key.pk8"
        private const val WORDS = 64
        private const val STRUCT = 4 + 4 + WORDS * 4 + WORDS * 4 + 4
        const val COMMENT = "samtimer"

        private val SHA1_DIGEST_INFO = byteArrayOf(
            0x30, 0x21, 0x30, 0x09, 0x06, 0x05, 0x2b, 0x0e,
            0x03, 0x02, 0x1a, 0x05, 0x00, 0x04, 0x14,
        )

        @Synchronized
        fun load(context: Context): AdbKey {
            val file = File(context.filesDir, FILE)
            if (file.isFile) {
                try {
                    return fromPkcs8(read(file))
                } catch (_: Exception) {
                    // Replace corrupted key and reset setup state so it re-provisions cleanly.
                    file.delete()
                    AdbBridge.setSetupDone(context, false)
                    AdbBridge.invalidate()
                }
            }
            val generator = KeyPairGenerator.getInstance("RSA")
            generator.initialize(2048)
            val pkcs8 = generator.generateKeyPair().private.encoded
            FileOutputStream(file).use { out ->
                out.write(pkcs8)
                out.fd.sync()
            }
            return fromPkcs8(pkcs8)
        }

        private fun fromPkcs8(pkcs8: ByteArray): AdbKey {
            val factory = KeyFactory.getInstance("RSA")
            val privateKey = factory.generatePrivate(PKCS8EncodedKeySpec(pkcs8))
            val crt = privateKey as RSAPrivateCrtKey
            val pub = factory.generatePublic(
                RSAPublicKeySpec(crt.modulus, crt.publicExponent)
            ) as RSAPublicKey
            return AdbKey(privateKey, encode(pub))
        }

        private fun encode(pub: RSAPublicKey): ByteArray {
            val n = pub.modulus
            val r = BigInteger.ONE.shiftLeft(2048)
            val rr = r.multiply(r).mod(n)
            val n0 = n.and(BigInteger.valueOf(0xFFFFFFFFL)).toInt()
            var inv = n0
            repeat(5) { inv *= 2 - n0 * inv }
            return ByteBuffer.allocate(STRUCT).order(ByteOrder.LITTLE_ENDIAN).apply {
                putInt(WORDS)
                putInt(-inv)
                put(le(n, WORDS * 4))
                put(le(rr, WORDS * 4))
                putInt(pub.publicExponent.toInt())
            }.array()
        }

        private fun le(value: BigInteger, length: Int): ByteArray {
            val raw = value.toByteArray()
            val out = ByteArray(length)
            val copy = minOf(raw.size, length)
            for (i in 0 until copy) {
                out[i] = raw[raw.size - 1 - i]
            }
            return out
        }

        private fun read(file: File): ByteArray =
            FileInputStream(file).use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(4096)
                while (true) {
                    val n = input.read(buf)
                    if (n <= 0) break
                    out.write(buf, 0, n)
                }
                out.toByteArray()
            }
    }
}
