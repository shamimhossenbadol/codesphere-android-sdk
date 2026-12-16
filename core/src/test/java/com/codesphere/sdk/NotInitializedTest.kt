package com.codesphere.sdk

import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.auth.AuthResult
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.UpdatePolicy
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotInitializedTest {
    @Test
    fun `every entry point is a safe no-op before init`() = runTest {
        assertFalse(Codesphere.isInitialized)
        assertFalse(Codesphere.track("book_open"))
        Codesphere.analyticsEnabled = false
        assertFalse(Codesphere.analyticsEnabled)
        Codesphere.refresh()
        assertEquals("", Codesphere.installId())
        assertEquals(UpdatePolicy.None, Codesphere.update.value)
        assertEquals(ErrorCode.NOT_INITIALIZED, (Codesphere.launch.value as LaunchState.Failed).error.code)
        assertEquals(0, Codesphere.notifications.unread.value)
        assertTrue(Codesphere.moreApps.apps.value.isEmpty())
        assertEquals(null, Codesphere.promotions.current.value)
        assertFalse(Codesphere.auth.isSignedIn)
    }

    @Test
    fun `suspend calls before init return NOT_INITIALIZED instead of throwing`() = runTest {
        val api = Codesphere.api.get<JsonObject>("m/islamic-pdf/home")
        assertEquals(ErrorCode.NOT_INITIALIZED, (api as ApiResult.Err).error.code)
        val page = Codesphere.notifications.page()
        assertEquals(ErrorCode.NOT_INITIALIZED, (page as ApiResult.Err).error.code)
        val login = Codesphere.auth.logIn("rahim@example.com", "secret-password")
        assertEquals(ErrorCode.NOT_INITIALIZED, (login as AuthResult.Failed).error.code)
    }
}
