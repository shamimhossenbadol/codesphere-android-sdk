package com.codesphere.sdk.internal

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import com.codesphere.sdk.CodesphereLogger
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal interface SecretCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
}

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
        if (data.size <= IV_BYTES) throw CorruptTokenException("ciphertext too short")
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

internal class CorruptTokenException(message: String) : Exception(message)

internal class TokenStore(
    private val prefs: KeyValueStore,
    private val cipher: SecretCipher?,
    private val logger: CodesphereLogger,
    private val io: CoroutineDispatcher = Dispatchers.IO,
) {
    private val state = MutableStateFlow<String?>(null)
    private val lock = Any()

    @Volatile
    private var loaded = false

    val flow: StateFlow<String?> = state.asStateFlow()

    fun current(): String? = state.value

    fun currentLoaded(): String? {
        load()
        return state.value
    }

    suspend fun ensureLoaded() {
        if (!loaded) withContext(io) { load() }
    }

    suspend fun update(token: String?) {
        withContext(io) { set(token) }
    }

    fun set(token: String?): Unit = synchronized(lock) {
        if (token != null && !TOKEN.matches(token)) {
            logger.log(CodesphereLogger.Level.WARN, "ignored a token in an unknown format", null)
            return
        }
        loaded = true
        state.value = token
        prefs.putString(KEY, token?.let(::seal))
    }

    fun load() {
        if (loaded) return
        synchronized(lock) {
            if (loaded) return
            val stored = prefs.getString(KEY)
            if (stored == null) {
                loaded = true
                return
            }
            when (val opened = open(stored)) {
                is Opened.Token -> {
                    state.value = opened.value
                    loaded = true
                }
                Opened.Corrupt -> {
                    prefs.putString(KEY, null)
                    state.value = null
                    loaded = true
                }
                Opened.TryLater -> state.value = null
            }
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

    private sealed interface Opened {
        class Token(val value: String) : Opened
        data object Corrupt : Opened
        data object TryLater : Opened
    }

    private fun open(stored: String): Opened {
        val token = when {
            stored.startsWith("k1:") -> {
                val sealed = Hex.decodeOrNull(stored.removePrefix("k1:")) ?: return Opened.Corrupt
                val cipher = cipher ?: return Opened.TryLater
                try {
                    String(cipher.decrypt(sealed))
                } catch (e: Exception) {
                    return if (isPermanent(e)) {
                        logger.log(CodesphereLogger.Level.WARN, "saved token can never be decrypted: signed out", e)
                        Opened.Corrupt
                    } else {
                        logger.log(CodesphereLogger.Level.WARN, "Keystore busy: token kept, trying again on the next call", e)
                        Opened.TryLater
                    }
                }
            }
            stored.startsWith("p1:") -> stored.removePrefix("p1:")
            else -> return Opened.Corrupt
        }
        return if (TOKEN.matches(token)) Opened.Token(token) else Opened.Corrupt
    }

    private fun isPermanent(e: Throwable): Boolean = e is KeyPermanentlyInvalidatedException ||
        e is AEADBadTagException ||
        e is UnrecoverableKeyException ||
        e is CorruptTokenException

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

    fun decodeOrNull(text: String): ByteArray? {
        if (text.length % 2 != 0) return null
        return ByteArray(text.length / 2) { i ->
            val hi = Character.digit(text[2 * i], 16)
            val lo = Character.digit(text[2 * i + 1], 16)
            if (hi < 0 || lo < 0) return null
            ((hi shl 4) or lo).toByte()
        }
    }
}
