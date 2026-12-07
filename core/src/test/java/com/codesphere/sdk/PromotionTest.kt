package com.codesphere.sdk

import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.Iso8601
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.PayloadStore
import com.codesphere.sdk.internal.StoreLinks
import com.codesphere.sdk.promo.CodesphereMoreApps
import com.codesphere.sdk.promo.CodespherePromotions
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PromotionTest {
    private val server = MockWebServer()

    private class MemoryPrefs : KeyValueStore {
        val map = mutableMapOf<String, String>()
        override fun getString(key: String) = map[key]
        override fun putString(key: String, value: String?) {
            if (value == null) map.remove(key) else map[key] = value
        }
    }

    private class MemoryStore(var json: String? = null) : PayloadStore {
        override fun read() = json
        override fun write(json: String) {
            this.json = json
        }
    }

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private val now = Iso8601.parse("2026-12-07T10:00:00.000Z")!!
    private var ids = 0

    private fun promo(id: Long) =
        """{"id":$id,"title":"Read free","body":"b","image_url":null,"cta_text":"Install","cta_url":"https://x/p/$id/c"}"""

    private fun payload(promotion: String?, apps: String = "null", version: String = "v1") =
        """{"device":{"id":9},"promotion":${promotion ?: "null"},"more_apps":{"version":"$version","items":$apps}}"""

    private inner class Harness(scope: TestScope, cached: String? = null) {
        val prefs = MemoryPrefs()
        val queue = AnalyticsQueue(MemoryStore(), scope.backgroundScope, { now }, CodesphereLogger.Silent, {
            "00000000-0000-4000-8000-%012d".format(++ids)
        })
        val launch = LaunchController(
            scope = scope.backgroundScope,
            call = { error("no bootstrap here") },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = MemoryStore(cached),
            prefs = prefs,
            currentVersion = 1,
            logger = CodesphereLogger.Silent,
        )
        val links = StoreLinks(OkHttpClient(), CodesphereLogger.Silent)
        val promotions = CodespherePromotions(queue, prefs, links, launch.state, scope.backgroundScope)
        val moreApps = CodesphereMoreApps(links, launch.state, scope.backgroundScope)

        suspend fun fresh(json: String) = launch.accept(Json.parseToJsonElement(json).jsonObject)

        fun sent(key: String) = queue.prepare()[key]?.jsonArray?.map { it.jsonPrimitive.long }
    }

    @Test
    fun `a fresh promotion is offered, counted shown once and hidden after dismiss for good`() = runTest {
        val h = Harness(this)
        h.fresh(payload(promo(4)))
        runCurrent()
        val p = h.promotions.current.value!!
        assertEquals(4L, p.id)

        h.promotions.markShown(p)
        h.promotions.markShown(p) // recomposition: still one view
        h.promotions.dismiss(p)
        assertNull(h.promotions.current.value)
        assertEquals(listOf(4L), h.sent("promotions_shown"))
        assertEquals(listOf(4L), h.sent("promotions_dismissed"))

        // Even if a later answer offered it again, this phone said "not now".
        h.fresh(payload(promo(4), version = "v2"))
        runCurrent()
        assertNull(h.promotions.current.value)
    }

    @Test
    fun `a closed promotion can come back with a later launch`() = runTest {
        val h = Harness(this)
        h.fresh(payload(promo(5)))
        runCurrent()
        h.promotions.close(h.promotions.current.value!!)
        assertNull(h.promotions.current.value)
        assertEquals(listOf(5L), h.sent("promotions_shown"))

        h.fresh(payload(promo(5), version = "v2"))
        runCurrent()
        assertEquals(5L, h.promotions.current.value?.id)
    }

    @Test
    fun `a promotion from the offline cache is never shown`() = runTest {
        val h = Harness(this, cached = payload(promo(6)))
        h.launch.start()
        runCurrent()
        assertNull(h.promotions.current.value)
    }

    @Test
    fun `more apps come from the cache and keep their list when the version is unchanged`() = runTest {
        val apps = """[{"id":2,"name":"Islamic PDF","package_name":"com.codesphere.islamicpdf","icon_url":null,
            "installed":false,"store_url":"https://x/d/2/c?from=1"}]"""
        val h = Harness(this, cached = payload(null, apps))
        h.launch.start()
        runCurrent()
        assertEquals(listOf("Islamic PDF"), h.moreApps.apps.value.map { it.name })

        h.fresh(payload(null, apps = "null")) // same version: items null on the wire
        runCurrent()
        assertEquals(1, h.moreApps.apps.value.size)
    }

    @Test
    fun `click links are followed by the SDK so the store opens directly`() = runTest {
        server.enqueue(
            MockResponse.Builder().code(302)
                .addHeader("Location", "https://play.google.com/store/apps/details?id=com.codesphere.islamicpdf").build(),
        )
        server.enqueue(MockResponse.Builder().code(404).build())
        val links = StoreLinks(OkHttpClient(), CodesphereLogger.Silent)

        val target = links.resolve(server.url("/api/v1/d/2/c?from=1").toString())
        assertEquals("/api/v1/d/2/c", server.takeRequest().url.encodedPath) // counted by the console
        val url = (target as StoreLinks.Resolved.Target).url
        assertEquals("com.codesphere.islamicpdf", StoreLinks.storePackage(url))
        assertEquals(StoreLinks.Resolved.Gone, links.resolve(server.url("/api/v1/p/9/c").toString()))
        assertEquals(StoreLinks.Resolved.Failed, links.resolve("not a url"))

        assertEquals("com.example.app", StoreLinks.storePackage("market://details?id=com.example.app&x=1"))
        assertNull(StoreLinks.storePackage("https://example.com/store/apps/details?id=com.example.app"))
        assertNull(StoreLinks.storePackage("https://play.google.com/store/apps/details?id=bad id"))
    }
}
