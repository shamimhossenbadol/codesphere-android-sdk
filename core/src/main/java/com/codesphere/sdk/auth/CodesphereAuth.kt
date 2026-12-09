package com.codesphere.sdk.auth

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.ErrorCode
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.ResponseMeta
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.LaunchController
import com.codesphere.sdk.internal.TokenStore
import com.codesphere.sdk.launch.AuthConfig
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchUser
import com.codesphere.sdk.launch.SignupField
import com.codesphere.sdk.launch.payloadOrNull
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

public class CodesphereAuth internal constructor(
    private val engine: HttpEngine,
    private val tokens: TokenStore,
    private val launch: LaunchController,
    private val deviceBody: () -> JsonObject,
    scope: CoroutineScope,
) {
    public val user: StateFlow<LaunchUser?> = combine(launch.state, tokens.flow) { state, token ->
        if (token == null) null else state.payloadOrNull?.user
    }.stateIn(scope, SharingStarted.Eagerly, null)

    public val config: StateFlow<AuthConfig?> = launch.state
        .map { it.payloadOrNull?.config?.auth }
        .stateIn(scope, SharingStarted.Eagerly, null)

    public val isSignedIn: Boolean get() = tokens.current() != null

    public suspend fun signUp(email: String, password: String, profile: Map<String, Any?> = emptyMap()): AuthResult {
        localProblems(email, password, checkLength = true)?.let { return AuthResult.Failed(it) }
        val body = deviceBody() + mapOf(
            "email" to JsonPrimitive(email.trim()),
            "password" to JsonPrimitive(password),
            "profile" to profileJson(profile),
        )
        return signIn("auth/signup", JsonObject(body))
    }

    public suspend fun logIn(email: String, password: String, profile: Map<String, Any?>? = null): AuthResult {
        localProblems(email, password, checkLength = false)?.let { return AuthResult.Failed(it) }
        val body = deviceBody() + buildMap {
            put("email", JsonPrimitive(email.trim()))
            put("password", JsonPrimitive(password))
            if (profile != null) put("profile", profileJson(profile))
        }
        return signIn("auth/login", JsonObject(body))
    }

    public suspend fun updateProfile(profile: Map<String, Any?>): ApiResult<ProfileUpdate> {
        val result = call(HttpMethod.PATCH, "me/profile", JsonObject(mapOf("profile" to profileJson(profile))))
        if (result !is ApiResult.Ok) return result as ApiResult.Err
        val data = result.data
        val update = ProfileUpdate(
            profile = data["profile"] as? JsonObject ?: JsonObject(emptyMap()),
            missingFields = (data["missing_fields"] as? JsonArray)?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }.orEmpty(),
        )
        launch.editCached { raw ->
            val user = raw["user"] as? JsonObject ?: return@editCached raw
            val edited = JsonObject(
                user + mapOf(
                    "profile" to update.profile,
                    "missing_fields" to JsonArray(update.missingFields.map(::JsonPrimitive)),
                ),
            )
            JsonObject(raw + ("user" to edited))
        }
        return ApiResult.Ok(update, result.meta)
    }

    public suspend fun requestPasswordReset(email: String): ApiResult<Unit> {
        emailProblem(email)?.let { return ApiResult.Err(it) }
        return call(HttpMethod.POST, "auth/password/forgot", obj("email" to email.trim()), RetryPolicy.None).unit()
    }

    public suspend fun resetPassword(email: String, code: String, newPassword: String): ApiResult<Unit> {
        emailProblem(email)?.let { return ApiResult.Err(it) }
        passwordProblem(newPassword, "password")?.let { return ApiResult.Err(it) }
        if (!CODE.matches(code.trim())) return ApiResult.Err(fieldError("code", "must be the 6-digit code"))
        val result = call(
            HttpMethod.POST, "auth/password/reset",
            obj("email" to email.trim(), "code" to code.trim(), "password" to newPassword),
        ).unit()
        if (result is ApiResult.Ok && tokens.current() != null) signOutLocally()
        return result
    }

    public suspend fun changePassword(currentPassword: String, newPassword: String): ApiResult<Unit> {
        passwordProblem(newPassword, "new_password")?.let { return ApiResult.Err(it) }
        return call(
            HttpMethod.POST, "auth/password/change",
            obj("current_password" to currentPassword, "new_password" to newPassword),
        ).unit()
    }

    public suspend fun logOut(): ApiResult<Unit> {
        if (tokens.current() == null) return ApiResult.Ok(Unit, ResponseMeta(null, null))
        val result = call(HttpMethod.POST, "auth/logout", JsonObject(emptyMap()), RetryPolicy.None).unit()
        signOutLocally()
        return result
    }

    public suspend fun deleteAccount(password: String): ApiResult<Unit> {
        val result = call(HttpMethod.DELETE, "me", obj("password" to password)).unit()
        if (result is ApiResult.Ok) signOutLocally()
        return result
    }

    private suspend fun signIn(path: String, body: JsonObject): AuthResult {
        when (val result = call(HttpMethod.POST, path, body)) {
            is ApiResult.Err -> {
                val error = result.error
                if (error.code == ErrorCode.PROFILE_INCOMPLETE) {
                    val missing = error.profileErrors.keys.toList()
                    val known = config.value?.signupFields.orEmpty()
                    val fields = known.ifEmpty { missing.map { SignupField(key = it, required = true) } }
                    return AuthResult.NeedsProfile(fields, missing)
                }
                return AuthResult.Failed(error)
            }
            is ApiResult.Ok -> {
                val data = result.data
                val token = (data["token"] as? JsonPrimitive)?.contentOrNull
                if (token == null || !TokenStore.TOKEN.matches(token)) {
                    return AuthResult.Failed(
                        ApiError(ErrorCode.INVALID_RESPONSE, ErrorCode.INVALID_RESPONSE.wire, "No token in the answer", 200),
                    )
                }
                tokens.set(token)
                launch.accept(data)
                val user = runCatching { CodesphereJson.decodeFromJsonElement(LaunchPayload.serializer(), data).user }.getOrNull()
                    ?: return AuthResult.Failed(
                        ApiError(ErrorCode.INVALID_RESPONSE, ErrorCode.INVALID_RESPONSE.wire, "No user in the answer", 200),
                    )
                return AuthResult.SignedIn(user)
            }
        }
    }

    private suspend fun signOutLocally() {
        tokens.set(null)
        launch.editCached { raw -> JsonObject(raw + ("user" to JsonNull)) }
    }

    private suspend fun call(
        method: HttpMethod,
        path: String,
        body: JsonObject,
        retry: RetryPolicy = AUTH_RETRY,
    ): ApiResult<JsonObject> = engine.execute(method, path, JsonObject.serializer(), body = body, retry = retry)

    private fun ApiResult<JsonObject>.unit(): ApiResult<Unit> = when (this) {
        is ApiResult.Ok -> ApiResult.Ok(Unit, meta)
        is ApiResult.Err -> this
    }

    private fun localProblems(email: String, password: String, checkLength: Boolean): ApiError? {
        emailProblem(email)?.let { return it }
        if (checkLength) return passwordProblem(password, "password")
        return if (password.isEmpty()) fieldError("password", "is required") else null
    }

    private fun emailProblem(email: String): ApiError? =
        if (EMAIL.matches(email.trim()) && email.trim().length <= 190) null else fieldError("email", "must be a valid email")

    private fun passwordProblem(password: String, field: String): ApiError? = when {
        password.length < PASSWORD_MIN -> fieldError(field, "must be at least $PASSWORD_MIN characters")
        password.length > PASSWORD_MAX -> fieldError(field, "must be at most $PASSWORD_MAX characters")
        else -> null
    }

    private fun fieldError(field: String, message: String) = ApiError(
        ErrorCode.VALIDATION_FAILED, ErrorCode.VALIDATION_FAILED.wire, "$field $message", 0,
        details = mapOf(field to listOf(message)),
    )

    private fun obj(vararg pairs: Pair<String, String>) = JsonObject(pairs.associate { (k, v) -> k to JsonPrimitive(v) })

    internal companion object {
        const val PASSWORD_MIN: Int = 8
        const val PASSWORD_MAX: Int = 128
        private val EMAIL = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")
        private val CODE = Regex("^[0-9]{6}$")
        val AUTH_RETRY: RetryPolicy = RetryPolicy(maxAttempts = 2, maxDelayMillis = 4_000, maxRetryAfterMillis = 0)
        fun profileJson(profile: Map<String, Any?>): JsonObject = JsonObject(
            profile.mapValues { [_, v] ->
                when (v) {
                    null -> JsonNull
                    is JsonElement -> v
                    is String -> JsonPrimitive(v)
                    is Boolean -> JsonPrimitive(v)
                    is Number -> JsonPrimitive(v)
                    else -> JsonPrimitive(v.toString())
                }
            },
        )
    }
}
