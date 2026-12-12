package com.pptier.remote.net

import android.util.Base64
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** The cryptography of the Wi-Fi link: docs/specs/wifi-link.md, sections 4 and 5. */
internal object LanCrypto {
    fun base64(b: ByteArray): String = Base64.encodeToString(b, Base64.NO_WRAP)
    fun unbase64(s: String): ByteArray = Base64.decode(s, Base64.DEFAULT)

    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run { parts.forEach { update(it) }; digest() }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); parts.forEach { update(it) }; doFinal() }

    fun same(a: ByteArray, b: ByteArray): Boolean = MessageDigest.isEqual(a, b)

    /** A fresh P-256 key pair. `public.encoded` is the SubjectPublicKeyInfo that goes over the wire. */
    fun newKeyPair(): KeyPair =
        KeyPairGenerator.getInstance("EC").run { initialize(ECGenParameterSpec("secp256r1")); generateKeyPair() }

    /** The raw shared secret (the X coordinate). */
    fun agree(mine: PrivateKey, theirs: ByteArray): ByteArray {
        val pub = KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(theirs))
        return KeyAgreement.getInstance("ECDH").run { init(mine); doPhase(pub, true); generateSecret() }
    }

    /** HKDF-SHA256 (RFC 5869). */
    fun hkdf(secret: ByteArray, salt: ByteArray, info: String, length: Int): ByteArray {
        val prk = hmac(salt, secret)
        val out = ByteArray(length)
        var block = ByteArray(0)
        var done = 0
        var n = 1
        while (done < length) {
            block = hmac(prk, block, info.toByteArray(Charsets.UTF_8), byteArrayOf(n.toByte()))
            val take = minOf(block.size, length - done)
            block.copyInto(out, done, 0, take)
            done += take
            n++
        }
        return out
    }

    /**
     * Who this phone is, for one laptop only. Over a network the hello goes out before the laptop has proved anything,
     * so a fake one must not learn the id this phone uses over Bluetooth.
     */
    fun phoneId(installId: String, laptopId: String): String =
        sha256("puppetier-phone|$installId|$laptopId".toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }.take(32)

    /** The four digits both screens show. */
    fun code(secret: ByteArray, transcript: ByteArray): String {
        val b = hkdf(secret, transcript, "code", 4)
        val n = b.fold(0L) { acc, x -> (acc shl 8) or (x.toLong() and 0xFF) }
        return (n % 10_000).toString().padStart(4, '0')
    }

    /** AES-256-GCM in one direction. The nonce is a counter, so every frame must arrive exactly once and in order. */
    class Channel(key: ByteArray) {
        private val key = SecretKeySpec(key, "AES")
        private var counter = 0L

        fun seal(plain: ByteArray): ByteArray = run(Cipher.ENCRYPT_MODE, plain)
        fun open(sealed: ByteArray): ByteArray = run(Cipher.DECRYPT_MODE, sealed)

        private fun run(mode: Int, data: ByteArray): ByteArray {
            val nonce = ByteArray(12)
            val n = counter++
            for (i in 0 until 8) nonce[11 - i] = (n ushr (8 * i)).toByte()
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(mode, key, GCMParameterSpec(128, nonce))
            return cipher.doFinal(data)
        }
    }
}
