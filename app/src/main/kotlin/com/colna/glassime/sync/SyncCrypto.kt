package com.colna.glassime.sync

import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.PublicKey
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 跨设备同步的加密层。
 *
 * 握手用 ECDH（P-256）协商出一个共享秘密，再用配对口令做 HKDF 的 salt 派生会话密钥。
 * 这样口令再弱也不怕：攻击者得先破解 ECDH 才能验证口令猜测，而口令本身又挡住了中间人。
 * 会话密钥只用来加密剪贴板内容，AES-GCM 带认证。
 */
object SyncCrypto {

    private const val CURVE = "EC"
    private const val AES = "AES/GCM/NoPadding"
    private const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val KEY_BYTES = 16

    private val random = SecureRandom()

    fun generateKeyPair(): KeyPair {
        val generator = KeyPairGenerator.getInstance(CURVE)
        generator.initialize(256)
        return generator.generateKeyPair()
    }

    fun encodePublicKey(key: PublicKey): ByteArray = key.encoded

    fun decodePublicKey(bytes: ByteArray): PublicKey =
        KeyFactory.getInstance(CURVE).generatePublic(X509EncodedKeySpec(bytes))

    fun sharedSecret(privateKey: PrivateKey, peerPublic: PublicKey): ByteArray {
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(privateKey)
        agreement.doPhase(peerPublic, true)
        return agreement.generateSecret()
    }

    /** 会话密钥 = HKDF-SHA256(ecdhSecret, salt = SHA256(passphrase))，取前 16 字节当 AES 密钥。 */
    fun sessionKey(secret: ByteArray, passphrase: String): SecretKeySpec {
        val salt = MessageDigest.getInstance("SHA-256").digest(passphrase.toByteArray(Charsets.UTF_8))
        val prk = hmac(salt, secret)
        val info = "glassime-sync-v1".toByteArray(Charsets.UTF_8)
        val okm = hmac(prk, info + byteArrayOf(1))
        return SecretKeySpec(okm.copyOf(KEY_BYTES), "AES")
    }

    fun seal(key: SecretKeySpec, plaintext: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE_BYTES)
        random.nextBytes(nonce)
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        return nonce + cipher.doFinal(plaintext)
    }

    fun open(key: SecretKeySpec, data: ByteArray): ByteArray {
        require(data.size > NONCE_BYTES) { "payload too short" }
        val nonce = data.copyOfRange(0, NONCE_BYTES)
        val body = data.copyOfRange(NONCE_BYTES, data.size)
        val cipher = Cipher.getInstance(AES)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce))
        return cipher.doFinal(body)
    }

    /** 给人核对用：公钥指纹，形如 A1B2-C3D4。 */
    fun fingerprint(publicKey: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(publicKey)
        val hex = StringBuilder()
        for (i in 0 until 2) {
            for (j in 0 until 2) {
                hex.append(String.format("%02X", digest[i * 2 + j]))
            }
            if (i == 0) hex.append('-')
        }
        return hex.toString()
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }
}
