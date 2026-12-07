package com.codesphere.sdk

import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.auth.AuthResult
import com.codesphere.sdk.auth.CodesphereAuth
import com.codesphere.sdk.auth.FieldProblem
import com.codesphere.sdk.auth.SignupForm
import com.codesphere.sdk.auth.profileErrors
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.KeyValueStore
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.PayloadStore
import com.codesphere.sdk.internal.SecretCipher
import com.codesphere.sdk.internal.ServerClock
import com.codesphere.sdk.internal.TokenStore
import com.codesphere.sdk.launch.FieldType
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.SignupField
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AuthTest {
    private val server = MockWebServer()
    private val token = "cs1_" + "a".repeat(43)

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

    /** Stand-in for the Keystore: reversible, and visibly not the plain token. */
    private class XorCipher(var broken: Boolean = false) : SecretCipher {
        override fun encrypt(plain: ByteArray): ByteArray {
            if (broken) throw IllegalStateException("keystore broken")
            return plain.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
        }

        override fun decrypt(data: ByteArray) = data.map { (it.toInt() xor 0x5a).toByte() }.toByteArray()
    }

    private inner class Harness(scope: TestScope) {
        val prefs = MemoryPrefs()
        val tokens = TokenStore(prefs, XorCipher(), CodesphereLogger.Silent)
        val payloads = MemoryStore()
        val engine = HttpEngine(
            OkHttpClient(), server.url("/api/v1/"), { mapOf("X-App-Key" to "k") }, { tokens.current() },
            ServerClock(), CodesphereLogger.Silent, sleep = {}, onAuthRequired = { tokens.set(null) },
        )
        val launch = LaunchController(
            scope = scope.backgroundScope,
            call = { error("no bootstrap in these tests") },
            requestBody = { JsonObject(emptyMap()) },
            payloadStore = payloads,
            prefs = prefs,
            currentVersion = 1,
            logger = CodesphereLogger.Silent,
            onSessionInvalid = { tokens.set(null) },
        )
        val auth = CodesphereAuth(engine, tokens, launch, { buildJsonObject { put("os_version", "15") } }, scope.backgroundScope)
    }

    @Before
    fun setUp() = server.start()

    @After
    fun tearDown() = server.close()

    private val meta = """"meta":{"request_id":"r","server_time":"2026-12-07T10:00:00.000Z"}"""
    private val fields = """[{"key":"name","label":"Name","type":"text","required":true,"min":2,"max":60},
        {"key":"district","label":"District","type":"choice","required":true,"options":["Dhaka","Khulna"]}]"""

    private fun launchData(withToken: Boolean = true, profile: String = """{"name":"Rahim"}""") =
        """{${if (withToken) "\"token\":\"$token\"," else ""}"device":{"id":9},
           "user":{"id":51,"email":"rahim@example.com","profile":$profile,"missing_fields":[]},
           "config":{"auth":{"mode":"optional","session":"valid","signup_fields":$fields}}}"""

    private fun reply(status: Int, body: String, vararg headers: Pair<String, String>) =
        server.enqueue(MockResponse.Builder().code(status).body(body).apply { headers.forEach { addHeader(it.first, it.second) } }.build())

    private fun ok(data: String, status: Int = 200) = reply(status, """{"data":$data,$meta}""")
    private fun err(status: Int, code: String, details: String = "{}", vararg headers: Pair<String, String>) =
        reply(status, """{"error":{"code":"$code","message":"x","details":$details},$meta}""", *headers)

    private fun bodyOf(): JsonObject =
        kotlinx.serialization.json.Json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject

    @Test
    fun `sign up saves an encrypted token, publishes the user and never caches the token`() = runTest {
        val h = Harness(this)
        ok(launchData(), status = 201)

        val result = h.auth.signUp(" rahim@example.com ", "secret-pass", mapOf("name" to "Rahim", "district" to "Dhaka"))
        runCurrent()

        assertEquals(51L, (result as AuthResult.SignedIn).user.id)
        val sent = bodyOf()
        assertEquals("rahim@example.com", sent["email"]!!.jsonPrimitive.content)
        assertEquals("Dhaka", sent["profile"]!!.jsonObject["district"]!!.jsonPrimitive.content)
        assertEquals("15", sent["os_version"]!!.jsonPrimitive.content) // device details ride along
        assertNull(sent["batch_id"]) // the analytics queue does not

        assertTrue(h.auth.isSignedIn)
        assertEquals("rahim@example.com", h.auth.user.value?.email)
        val stored = h.prefs.map["token"]!!
        assertTrue(stored.startsWith("k1:"))
        assertFalse(stored.contains(token))
        assertFalse(h.payloads.json!!.contains(token))
        assertFalse((h.launch.state.value as LaunchState.Ready).fromCache)
    }

    @Test
    fun `local checks fail fast without a request`() = runTest {
        val h = Harness(this)
        val short = h.auth.signUp("a@b.co", "short") as AuthResult.Failed
        assertEquals(ErrorCode.VALIDATION_FAILED, short.error.code)
        assertNotNull(short.error.fieldError("password"))
        val email = h.auth.logIn("not-an-email", "whatever") as AuthResult.Failed
        assertNotNull(email.error.fieldError("email"))
        assertTrue(h.auth.resetPassword("a@b.co", "12ab", "long-enough-1") is ApiResult.Err)
        assertEquals(0, server.requestCount)
    }

    @Test
    fun `first login to this app asks for its fields, then succeeds with them`() = runTest {
        val h = Harness(this)
        // The app already knows its fields from a launch payload.
        h.launch.accept(kotlinx.serialization.json.Json.parseToJsonElement(launchData(withToken = false)).jsonObject)
        h.auth.logOut()
        runCurrent()

        err(422, "profile_incomplete", """{"profile.district":["is required"]}""")
        val needs = h.auth.logIn("rahim@example.com", "secret-pass") as AuthResult.NeedsProfile
        assertEquals(listOf("district"), needs.missing)
        assertEquals(FieldType.CHOICE, needs.fields.first { it.key == "district" }.type)
        assertNull(bodyOf()["profile"])

        ok(launchData())
        val done = h.auth.logIn("rahim@example.com", "secret-pass", mapOf("district" to "Khulna"))
        assertTrue(done is AuthResult.SignedIn)
        assertEquals("Khulna", bodyOf()["profile"]!!.jsonObject["district"]!!.jsonPrimitive.content)
    }

    @Test
    fun `profile step works without a cached field list`() = runTest {
        val h = Harness(this)
        err(422, "profile_incomplete", """{"profile.name":["is required"]}""")
        val needs = h.auth.logIn("a@b.co", "pw") as AuthResult.NeedsProfile
        assertEquals("name", needs.fields.single().key)
        assertTrue(needs.fields.single().required)
    }

    @Test
    fun `wrong password and rate limits come back at once`() = runTest {
        val h = Harness(this)
        err(401, "auth_invalid")
        assertEquals(ErrorCode.AUTH_INVALID, (h.auth.logIn("a@b.co", "pw") as AuthResult.Failed).error.code)

        err(429, "rate_limited", "{}", "Retry-After" to "600")
        val limited = (h.auth.logIn("a@b.co", "pw") as AuthResult.Failed).error
        assertEquals(600L, limited.retryAfterSeconds)
        assertEquals(2, server.requestCount)
        assertFalse(h.auth.isSignedIn)
    }

    @Test
    fun `server field errors map to plain keys`() = runTest {
        val h = Harness(this)
        err(422, "validation_failed", """{"profile.name":["must be at least 2 characters"],"password":["must be at least 8 characters"]}""")
        val error = (h.auth.signUp("a@b.co", "long-enough") as AuthResult.Failed).error
        assertEquals(mapOf("name" to "must be at least 2 characters"), error.profileErrors)
        assertEquals("must be at least 8 characters", error.fieldError("password"))
    }

    @Test
    fun `log out forgets the token even when offline`() = runTest {
        val h = Harness(this)
        ok(launchData())
        h.auth.logIn("a@b.co", "pw")
        runCurrent()
        server.close()

        val result = h.auth.logOut()
        runCurrent()
        assertTrue(result is ApiResult.Err)
        assertFalse(h.auth.isSignedIn)
        assertNull(h.auth.user.value)
        assertNull(h.prefs.map["token"])
    }

    @Test
    fun `auth_required on any call signs out`() = runTest {
        val h = Harness(this)
        ok(launchData())
        h.auth.logIn("a@b.co", "pw")
        runCurrent()
        err(401, "auth_required")
        h.engine.execute(com.codesphere.sdk.api.HttpMethod.GET, "m/islamic-pdf/likes", JsonObject.serializer())
        runCurrent()
        assertFalse(h.auth.isSignedIn)
        assertNull(h.auth.user.value)
    }

    @Test
    fun `profile edit updates the published user`() = runTest {
        val h = Harness(this)
        ok(launchData())
        h.auth.logIn("a@b.co", "pw")
        runCurrent()
        assertNull(server.takeRequest().headers["Authorization"]) // the login itself carries no token

        ok("""{"profile":{"name":"Rahim","district":"Khulna"},"missing_fields":[]}""")
        val update = h.auth.updateProfile(mapOf("district" to "Khulna")) as ApiResult.Ok
        runCurrent()
        assertEquals("Khulna", update.data.profile["district"]!!.jsonPrimitive.content)
        assertEquals("Khulna", h.auth.user.value!!.profile["district"]!!.jsonPrimitive.content)
        val patch = server.takeRequest()
        assertEquals("PATCH", patch.method)
        assertEquals("Bearer $token", patch.headers["Authorization"])
    }

    @Test
    fun `delete account signs out only when the password was right`() = runTest {
        val h = Harness(this)
        ok(launchData())
        h.auth.logIn("a@b.co", "pw")
        runCurrent()

        err(401, "auth_invalid")
        assertTrue(h.auth.deleteAccount("wrong") is ApiResult.Err)
        assertTrue(h.auth.isSignedIn)

        ok("""{"ok":true}""")
        assertTrue(h.auth.deleteAccount("right") is ApiResult.Ok)
        runCurrent()
        assertFalse(h.auth.isSignedIn)
    }

    @Test
    fun `password reset request is not retried when mail is not set up`() = runTest {
        val h = Harness(this)
        err(503, "service_unavailable")
        val result = h.auth.requestPasswordReset("a@b.co") as ApiResult.Err
        assertEquals(ErrorCode.SERVICE_UNAVAILABLE, result.error.code)
        assertEquals(1, server.requestCount)
    }

    // --- token storage ---------------------------------------------------------------------------

    @Test
    fun `token survives a restart and a lost key signs out cleanly`() {
        val prefs = MemoryPrefs()
        TokenStore(prefs, XorCipher(), CodesphereLogger.Silent).set(token)
        assertEquals(token, TokenStore(prefs, XorCipher(), CodesphereLogger.Silent).current())

        prefs.map["token"] = "k1:zz"
        val broken = TokenStore(prefs, XorCipher(), CodesphereLogger.Silent)
        assertNull(broken.current())
        assertNull(prefs.map["token"])
    }

    @Test
    fun `broken keystore falls back to app-private storage`() {
        val prefs = MemoryPrefs()
        TokenStore(prefs, XorCipher(broken = true), CodesphereLogger.Silent).set(token)
        assertTrue(prefs.map["token"]!!.startsWith("p1:"))
        assertEquals(token, TokenStore(prefs, XorCipher(), CodesphereLogger.Silent).current())
    }

    @Test
    fun `tokens in an unknown format are refused`() {
        val prefs = MemoryPrefs()
        val store = TokenStore(prefs, XorCipher(), CodesphereLogger.Silent)
        store.set("Bearer something")
        assertNull(store.current())
        assertTrue(prefs.map.isEmpty())
    }

    // --- sign-up fields ----------------------------------------------------------------------------

    @Test
    fun `sign-up field rules match the console`() {
        val name = SignupField("name", type = FieldType.TEXT, required = true, min = 2.0, max = 5.0)
        val age = SignupField("age", type = FieldType.NUMBER, min = 10.0, max = 99.0)
        val born = SignupField("born", type = FieldType.DATE)
        val phone = SignupField("phone", type = FieldType.PHONE)
        val district = SignupField("district", type = FieldType.CHOICE, required = true, options = listOf("Dhaka", "Khulna"))
        val agree = SignupField("agree", type = FieldType.BOOLEAN)
        val all = listOf(name, age, born, phone, district, agree)

        assertEquals(
            mapOf("name" to FieldProblem.REQUIRED, "district" to FieldProblem.REQUIRED),
            SignupForm.validate(all, emptyMap()),
        )
        assertEquals(
            emptyMap<String, FieldProblem>(),
            SignupForm.validate(all, mapOf("name" to " Ra ", "age" to "42", "born" to "2000-02-29", "phone" to "+880 1711-000000", "district" to "Dhaka", "agree" to true)),
        )
        assertEquals(FieldProblem.TOO_SHORT, SignupForm.check(name, "R"))
        assertEquals(FieldProblem.TOO_LONG, SignupForm.check(name, "Rahimu"))
        assertEquals(FieldProblem.TOO_SMALL, SignupForm.check(age, 9))
        assertEquals(FieldProblem.TOO_LARGE, SignupForm.check(age, 100))
        assertEquals(FieldProblem.NOT_A_NUMBER, SignupForm.check(age, "ten"))
        assertEquals(FieldProblem.INVALID_DATE, SignupForm.check(born, "2001-02-29"))
        assertEquals(FieldProblem.INVALID_DATE, SignupForm.check(born, "29/02/2000"))
        assertEquals(FieldProblem.INVALID_PHONE, SignupForm.check(phone, "12"))
        assertEquals(FieldProblem.NOT_AN_OPTION, SignupForm.check(district, "Sylhet"))
        assertEquals(FieldProblem.NOT_TRUE_OR_FALSE, SignupForm.check(agree, "yes"))
        // Profile edits: only given keys; clearing a required one is refused.
        assertEquals(emptyMap<String, FieldProblem>(), SignupForm.validate(all, mapOf("age" to 30), partial = true))
        assertEquals(mapOf("name" to FieldProblem.REQUIRED), SignupForm.validate(all, mapOf("name" to ""), partial = true))
    }
}
