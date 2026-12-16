package com.codesphere.sdk

import android.security.keystore.KeyPermanentlyInvalidatedException
import com.codesphere.sdk.internal.MemoryKeyValueStore
import com.codesphere.sdk.internal.SecretCipher
import com.codesphere.sdk.internal.TokenStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.security.KeyStoreException
import javax.crypto.AEADBadTagException

class TokenStoreTest {
    private val token = "cs1_" + "b".repeat(43)

    private class FlakyCipher(var failure: Exception? = null) : SecretCipher {
        var decrypts = 0

        override fun encrypt(plain: ByteArray): ByteArray = plain.reversedArray()

        override fun decrypt(data: ByteArray): ByteArray {
            decrypts++
            failure?.let { throw it }
            return data.reversedArray()
        }
    }

    private fun saved(cipher: FlakyCipher): MemoryKeyValueStore {
        val prefs = MemoryKeyValueStore()
        TokenStore(prefs, cipher, CodesphereLogger.Silent).set(token)
        assertTrue(prefs.getString("token")!!.startsWith("k1:"))
        return prefs
    }

    @Test
    fun `a transient keystore error keeps the token and tries again on the next access`() {
        val cipher = FlakyCipher()
        val prefs = saved(cipher)
        val stored = prefs.getString("token")
        cipher.failure = KeyStoreException("keystore daemon busy")

        val store = TokenStore(prefs, cipher, CodesphereLogger.Silent)
        assertNull(store.currentLoaded())
        assertEquals(stored, prefs.getString("token"))

        cipher.failure = null
        assertEquals(token, store.currentLoaded())
        assertEquals(2, cipher.decrypts)
    }

    @Test
    fun `a permanently invalidated key deletes the token`() {
        listOf(KeyPermanentlyInvalidatedException(), AEADBadTagException("tag mismatch")).forEach { failure ->
            val cipher = FlakyCipher()
            val prefs = saved(cipher)
            cipher.failure = failure
            val store = TokenStore(prefs, cipher, CodesphereLogger.Silent)
            assertNull(store.currentLoaded())
            assertNull(prefs.getString("token"))
            assertNull(store.currentLoaded())
            assertEquals(1, cipher.decrypts)
        }
    }

    @Test
    fun `clearly corrupt data is deleted`() {
        val prefs = MemoryKeyValueStore()
        prefs.putString("token", "k1:not-hex")
        assertNull(TokenStore(prefs, FlakyCipher(), CodesphereLogger.Silent).currentLoaded())
        assertNull(prefs.getString("token"))
    }

    @Test
    fun `reading the token never touches storage until it is loaded off the caller thread`() {
        val prefs = saved(FlakyCipher())
        val store = TokenStore(prefs, FlakyCipher(), CodesphereLogger.Silent)
        assertNull(store.current())
        store.load()
        assertEquals(token, store.current())
    }
}
