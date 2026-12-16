@file:OptIn(InternalCodesphereApi::class)

package com.codesphere.sdk

import android.app.Activity
import android.content.Context
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.serialization.json.JsonObject
import okhttp3.OkHttpClient

@InternalCodesphereApi
public interface CodesphereHost {
    public val context: Context
    public val logger: CodesphereLogger
    public val scope: CoroutineScope
    public val serial: CoroutineDispatcher
    public val httpClient: OkHttpClient
    public val pushAllowed: Boolean
    public val deviceKnown: Boolean

    public fun getString(key: String): String?

    public fun putString(key: String, value: String?)

    public suspend fun send(method: HttpMethod, path: String, body: JsonObject, retry: RetryPolicy): ApiResult<JsonObject>

    public fun openLink(activity: Activity, link: String): Boolean

    public fun onPushReceived()

    public fun onPushOpened(notificationId: Long)

    public fun install(extension: CodesphereExtension)
}

@InternalCodesphereApi
public interface CodesphereExtension {
    public fun launchFields(): JsonObject

    public suspend fun onLaunchSucceeded(topics: List<String>)

    public fun onActivityResumed(activity: Activity)
}
