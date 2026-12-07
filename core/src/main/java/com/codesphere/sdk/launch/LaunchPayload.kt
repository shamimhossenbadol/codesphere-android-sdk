package com.codesphere.sdk.launch

import com.codesphere.sdk.internal.WireEnumSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

/**
 * The launch payload from `POST /bootstrap` (also returned by sign-up and login). Unknown fields are
 * ignored and unknown enum values fall back to the safest default, so newer consoles never break it.
 */
@Serializable
public data class LaunchPayload(
    val device: LaunchDevice? = null,
    val user: LaunchUser? = null,
    val config: AppConfig = AppConfig(),
    val promotion: Promotion? = null,
    @SerialName("notifications_unread") val notificationsUnread: Int = 0,
    @SerialName("more_apps") val moreApps: MoreApps? = null,
    val received: Received? = null,
)

@Serializable
public data class LaunchDevice(
    val id: Long,
    @SerialName("first_seen_at") val firstSeenAt: String? = null,
    @SerialName("is_new") val isNew: Boolean = false,
    @SerialName("is_reinstall") val isReinstall: Boolean = false,
)

@Serializable
public data class LaunchUser(
    val id: Long,
    val email: String,
    val profile: JsonObject = JsonObject(emptyMap()),
    @SerialName("missing_fields") val missingFields: List<String> = emptyList(),
)

@Serializable
public data class AppConfig(
    val update: UpdateInfo = UpdateInfo(),
    val topics: List<String> = emptyList(),
    val auth: AuthConfig = AuthConfig(),
)

@Serializable
public data class UpdateInfo(
    val status: UpdateStatus = UpdateStatus.NONE,
    @SerialName("latest_version") val latestVersion: Int? = null,
    @SerialName("store_url") val storeUrl: String? = null,
)

@Serializable(with = UpdateStatus.Serializer::class)
public enum class UpdateStatus(internal val wire: String) {
    NONE("none"), SOFT("soft"), FORCE("force");

    internal object Serializer : WireEnumSerializer<UpdateStatus>("UpdateStatus", entries, { it.wire }, NONE)
}

@Serializable
public data class AuthConfig(
    val mode: AuthMode = AuthMode.NONE,
    @SerialName("signup_fields") val signupFields: List<SignupField> = emptyList(),
    val session: SessionState = SessionState.NONE,
)

@Serializable(with = AuthMode.Serializer::class)
public enum class AuthMode(internal val wire: String) {
    NONE("none"), OPTIONAL("optional"), REQUIRED("required");

    internal object Serializer : WireEnumSerializer<AuthMode>("AuthMode", entries, { it.wire }, NONE)
}

@Serializable(with = SessionState.Serializer::class)
public enum class SessionState(internal val wire: String) {
    NONE("none"), VALID("valid"), INVALID("invalid");

    internal object Serializer : WireEnumSerializer<SessionState>("SessionState", entries, { it.wire }, NONE)
}

/** One sign-up field the console defines for this app (it can change at any time). */
@Serializable
public data class SignupField(
    val key: String,
    val label: String = key,
    val type: FieldType = FieldType.TEXT,
    val required: Boolean = false,
    val min: Double? = null,
    val max: Double? = null,
    val options: List<String> = emptyList(),
)

@Serializable(with = FieldType.Serializer::class)
public enum class FieldType(internal val wire: String) {
    TEXT("text"), NUMBER("number"), DATE("date"), PHONE("phone"), CHOICE("choice"), BOOLEAN("boolean");

    /** An unknown type is shown as plain text. */
    internal object Serializer : WireEnumSerializer<FieldType>("FieldType", entries, { it.wire }, TEXT)
}

@Serializable
public data class Promotion(
    val id: Long,
    val title: String,
    val body: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("cta_text") val ctaText: String? = null,
    @SerialName("cta_url") val ctaUrl: String? = null,
)

@Serializable
public data class MoreApps(
    val version: String? = null,
    /** `null` on the wire means "unchanged"; the SDK fills it from its cache before you see it. */
    val items: List<MoreApp>? = null,
)

@Serializable
public data class MoreApp(
    val id: Long,
    val name: String,
    @SerialName("package_name") val packageName: String,
    @SerialName("icon_url") val iconUrl: String? = null,
    val installed: Boolean = false,
    @SerialName("store_url") val storeUrl: String? = null,
)

@Serializable
public data class Received(
    val events: Int = 0,
    val sessions: Int = 0,
    val dropped: Int = 0,
    val duplicate: Boolean = false,
)
