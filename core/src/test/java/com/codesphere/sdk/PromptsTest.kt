package com.codesphere.sdk

import com.codesphere.sdk.internal.DeepLinks
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.MemoryKeyValueStore
import com.codesphere.sdk.internal.StoreLinks
import com.codesphere.sdk.prompt.CodespherePrompts
import com.codesphere.sdk.prompt.DonationConfig
import com.codesphere.sdk.prompt.Prompt
import kotlinx.coroutines.flow.MutableStateFlow
import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(InternalCodesphereApi::class)
class PromptsTest {
    private val prefs = MemoryKeyValueStore()
    private val tracked = mutableListOf<Pair<String, Any?>>()
    private val numbers = DonationConfig { bkash = "01700000000" }

    private fun prompts(donation: DonationConfig? = null, store: KeyValueStore = prefs): CodespherePrompts {
        val logger = CodesphereLogger.Silent
        return CodespherePrompts(
            prefs = store,
            links = StoreLinks(OkHttpClient(), logger, DeepLinks(emptySet(), false, null, logger)),
            donation = MutableStateFlow(donation),
            track = { name, props -> tracked += name to props["source"] },
        )
    }

    private fun openApp(times: Int, donation: DonationConfig? = null): List<Prompt?> =
        List(times) { prompts(donation).apply { onAppOpened() }.current.value }

    @Test
    fun `review comes on the third open and donation on the sixth`() {
        val seen = openApp(12, numbers)
        assertEquals(listOf(null, null, Prompt.REVIEW, null, null, Prompt.DONATION), seen.take(6))
        assertEquals(seen.take(6), seen.drop(6))
        assertEquals(listOf<Pair<String, Any?>>("donation_opened" to "automatic", "donation_opened" to "automatic"), tracked)
    }

    @Test
    fun `an app without donation is only asked for a review`() {
        assertEquals(listOf(null, null, Prompt.REVIEW, null, null, null), openApp(6))
        assertFalse(prompts().showDonation())
    }

    @Test
    fun `a reviewer is never asked again`() {
        prompts().markReviewed()
        assertTrue(openApp(12).all { it == null })
    }

    @Test
    fun `a button opens donation without counting as an automatic ask`() {
        val prompts = prompts(numbers)
        assertTrue(prompts.showDonation("menu"))
        assertEquals(Prompt.DONATION, prompts.current.value)
        assertFalse(prompts.hasAsked)
        assertFalse(prompts.showDonation("menu"))
        prompts.close()
        assertNull(prompts.current.value)
        assertEquals(listOf<Pair<String, Any?>>("donation_opened" to "menu"), tracked)
    }

    @Test
    fun `an automatic ask is remembered after it closes`() {
        openApp(2)
        val prompts = prompts().apply { onAppOpened() }
        prompts.close()
        assertTrue(prompts.hasAsked)
    }

    @Test
    fun `review and donation never show at the same time`() {
        openApp(2)
        val prompts = prompts(numbers).apply { onAppOpened() }
        assertEquals(Prompt.REVIEW, prompts.current.value)
        assertFalse(prompts.showDonation("menu"))
        assertEquals(Prompt.REVIEW, prompts.current.value)
    }

    @Test
    fun `blank numbers are refused`() {
        assertThrows(IllegalArgumentException::class.java) { DonationConfig { nagad = " " } }
        assertNull(DonationConfig { bkash = " 01700000000 "; nagad = "" }.nagad)
    }
}
