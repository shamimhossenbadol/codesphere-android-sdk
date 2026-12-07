package com.codesphere.sdk.internal

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import com.codesphere.sdk.CodesphereLogger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Encrypts small secrets on the phone. */
internal interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
}

/**
 * AES-256-GCM with a key that never leaves the Android Keystore (hardware-backed where the phone has
 * it). Output is `iv (12 bytes) + ciphertext`.
 */
internal class KeystoreCipher(private val alias: String = "codesphere_token_v1") : SecretCipher {
    private fun key(): SecretKey {
        val store = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        val spec = KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)
            .build()
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).apply { init(spec) }.generateKey()
    }

    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key()) }
        return cipher.iv + cipher.doFinal(plain)
    }

    override fun decrypt(data: ByteArray): ByteArray {
        require(data.size > IV_BYTES) { "ciphertext too short" }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, data, 0, IV_BYTES))
        }
        return cipher.doFinal(data, IV_BYTES, data.size - IV_BYTES)
    }

    private companion object {
        const val KEYSTORE = "AndroidKeyStore"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_BYTES = 12
    }
}

/**
 * The account token (`cs1_…`). Encrypted with [cipher] in the SDK's no-backup storage. If the phone's
 * Keystore is broken (a few old devices), it falls back to app-private storage rather than signing the
 * person out on every start. A token that can no longer be decrypted (key lost) is dropped.
 */
internal class TokenStore(
    private val prefs: KeyValueStore,
    private val cipher: SecretCipher?,
    private val logger: CodesphereLogger,
) {
    private val state = MutableStateFlow<String?>(null)
    private val lock = Any()

    @Volatile
    private var loaded = false

    val flow: StateFlow<String?>
        get() {
            ensureLoaded()
            return state.asStateFlow()
        }

    fun current(): String? {
        ensureLoaded()
        return state.value
    }

    fun set(token: String?): Unit = synchronized(lock) {
        loaded = true
        if (token != null && !TOKEN.matches(token)) {
            logger.log(CodesphereLogger.Level.WARN, "ignored a token in an unknown format", null)
            return
        }
        state.value = token
        prefs.putString(KEY, token?.let(::seal))
    }

    fun ensureLoaded() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            state.value = prefs.getString(KEY)?.let(::open)
            loaded = true
        }
    }

    private fun seal(token: String): String {
        if (cipher != null) {
            try {
                return "k1:" + Hex.encode(cipher.encrypt(token.toByteArray()))
            } catch (e: Exception) {
                logger.log(CodesphereLogger.Level.WARN, "Keystore unavailable; token kept in app-private storage", e)
            }
        }
        return "p1:$token"
    }

    private fun open(stored: String): String? {
        val token = when {
            stored.startsWith("k1:") -> try {
                cipher?.decrypt(Hex.decode(stored.removePrefix("k1:")))?.let { String(it) }
            } catch (e: Exception) {
                logger.log(CodesphereLogger.Level.WARN, "saved token could not be decrypted: signed out", e)
                null
            }
            stored.startsWith("p1:") -> stored.removePrefix("p1:")
            else -> null
        }
        if (token == null || !TOKEN.matches(token)) {
            prefs.putString(KEY, null)
            return null
        }
        return token
    }

    companion object {
        val TOKEN: Regex = Regex("^cs1_[A-Za-z0-9_-]{43}$")
        private const val KEY = "token"
    }
}

internal object Hex {
    private const val DIGITS = "0123456789abcdef"

    fun encode(bytes: ByteArray): String = buildString(bytes.size * 2) {
        for (b in bytes) {
            val v = b.toInt() and 0xff
            append(DIGITS[v ushr 4]).append(DIGITS[v and 0x0f])
        }
    }

    fun decode(text: String): ByteArray {
        require(text.length % 2 == 0) { "odd length" }
        return ByteArray(text.length / 2) { i ->
            ((Character.digit(text[2 * i], 16) shl 4) or Character.digit(text[2 * i + 1], 16)).toByte()
        }
    }
}
