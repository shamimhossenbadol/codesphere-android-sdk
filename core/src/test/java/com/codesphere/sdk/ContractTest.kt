package com.codesphere.sdk

import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.Iso8601
import com.codesphere.sdk.launch.AuthMode
import com.codesphere.sdk.launch.FieldType
import com.codesphere.sdk.launch.SessionState
import com.codesphere.sdk.internal.LaunchDecoder
import com.codesphere.sdk.internal.UpdateStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.serialization.json.jsonObject
import kotlin.random.Random

class ContractTest {
    @Test
    fun `launch payload from API md decodes`() {
        val json = """
        {"device":{"id":812,"first_seen_at":"2026-11-22T04:12:00.000Z","is_new":false,"is_reinstall":false},
         "user":{"id":51,"email":"rahim@example.com","profile":{"name":"Rahim"},"missing_fields":[]},
         "config":{"update":{"status":"soft","latest_version":42,"store_url":"https://play.google.com/store/apps/details?id=x"},
           "topics":["all","app_x"],
           "auth":{"mode":"optional","signup_fields":[
             {"key":"name","label":"Name","type":"text","required":true,"min":2,"max":60},
             {"key":"district","label":"District","type":"choice","required":true,"options":["Dhaka","Khulna"]}],"session":"valid"}},
         "promotion":{"id":4,"title":"Read","body":"b","image_url":"https://i","cta_text":"Install","cta_url":"https://c"},
         "notifications_unread":2,
         "more_apps":{"version":"kyta80","items":[{"id":2,"name":"Islamic PDF","package_name":"com.x","icon_url":"https://i","installed":false,"store_url":"https://s"}]},
         "received":{"events":1,"sessions":1,"dropped":0,"duplicate":false}}
        """
        val p = LaunchDecoder(CodesphereLogger.Silent).decode(CodesphereJson.parseToJsonElement(json).jsonObject)
        assertEquals(812L, p.device!!.id)
        assertEquals("Rahim", p.user!!.profile["name"].toString().trim('"'))
        assertEquals(UpdateStatus.SOFT, p.update.status)
        assertEquals(AuthMode.OPTIONAL, p.auth.mode)
        assertEquals(FieldType.CHOICE, p.auth.signupFields[1].type)
        assertEquals(60.0, p.auth.signupFields[0].max)
        assertEquals(SessionState.VALID, p.auth.session)
        assertEquals("Install", p.promotion!!.ctaText)
        assertEquals("com.x", p.moreApps.single().packageName)
    }

    @Test
    fun `unknown fields and enum values fall back to safe defaults`() {
        val json = """{"config":{"update":{"status":"mandatory_v2"},"auth":{"mode":"passkeys","session":"weird",
            "signup_fields":[{"key":"photo","type":"image"}]},"new_block":{"a":1}},"brand_new":true}"""
        val p = LaunchDecoder(CodesphereLogger.Silent).decode(CodesphereJson.parseToJsonElement(json).jsonObject)
        assertEquals(UpdateStatus.NONE, p.update.status)
        assertEquals(AuthMode.NONE, p.auth.mode)
        assertEquals(SessionState.NONE, p.auth.session)
        assertEquals(FieldType.TEXT, p.auth.signupFields.single().type)
        assertEquals("photo", p.auth.signupFields.single().label)
    }

    @Test
    fun `every documented error code maps`() {
        val table = mapOf(
            "bad_request" to 400, "validation_failed" to 422, "profile_incomplete" to 422, "app_unknown" to 401,
            "app_archived" to 410, "auth_required" to 401, "auth_invalid" to 401, "forbidden" to 403,
            "not_found" to 404, "method_not_allowed" to 405, "conflict" to 409, "payload_too_large" to 413,
            "rate_limited" to 429, "server_error" to 500, "service_unavailable" to 503,
        )
        table.keys.forEach { code -> assertEquals(code, ErrorCode.from(code).wire) }
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.from("db_down"))
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.from(null))
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.from("token_revoked"))
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.from("network"))
        assertEquals(ErrorCode.UNKNOWN, ErrorCode.from("not_initialized"))
    }

    @Test
    fun `backoff doubles from 2 s, has jitter and caps at 5 min`() {
        val policy = RetryPolicy(maxAttempts = 50).apply { random = Random(1) }
        for (attempt in 0..20) {
            val ceiling = minOf(300_000L, 2_000L shl attempt)
            val d = policy.delayFor(attempt)
            assertTrue("attempt $attempt → $d", d in ceiling / 2..ceiling)
        }
        assertTrue(policy.delayFor(40) <= 300_000L)
    }

    @Test
    fun `iso time round trip`() {
        val t = Iso8601.parse("2026-11-22T04:12:00.412Z")!!
        assertEquals("2026-11-22T04:12:00.412Z", Iso8601.format(t))
        assertEquals(t, Iso8601.parse("2026-11-22T10:12:00.412+06:00"))
        assertEquals(t - 412, Iso8601.parse("2026-11-22T04:12:00Z"))
        assertEquals(null, Iso8601.parse("yesterday"))
    }
}
