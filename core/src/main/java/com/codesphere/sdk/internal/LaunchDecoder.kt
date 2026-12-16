package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import com.codesphere.sdk.launch.AuthConfig
import com.codesphere.sdk.launch.AuthMode
import com.codesphere.sdk.launch.FieldType
import com.codesphere.sdk.launch.LaunchDevice
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchUser
import com.codesphere.sdk.launch.MoreApp
import com.codesphere.sdk.launch.Promotion
import com.codesphere.sdk.launch.SessionState
import com.codesphere.sdk.launch.SignupField
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

internal enum class UpdateStatus { NONE, SOFT, FORCE }

internal data class UpdateInfo(
    val status: UpdateStatus = UpdateStatus.NONE,
    val latestVersion: Int? = null,
    val storeUrl: String? = null,
)

internal data class SdkFlags(
    val minVersion: String? = null,
    val push: Boolean = true,
    val analytics: Boolean = true,
    val promotions: Boolean = true,
) {
    fun outdated(version: String): Boolean {
        val min = minVersion?.let(SemVer::parse) ?: return false
        val own = SemVer.parse(version) ?: return false
        return own < min
    }

    fun features(version: String): Features {
        val old = outdated(version)
        return Features(
            outdated = old,
            analytics = !old && analytics,
            push = !old && push,
            promotions = !old && promotions,
        )
    }

    companion object {
        val Default: SdkFlags = SdkFlags()
    }
}

internal data class Features(
    val outdated: Boolean = false,
    val analytics: Boolean = true,
    val push: Boolean = true,
    val promotions: Boolean = true,
)

internal class SemVer(private val parts: List<Int>, private val preRelease: String?) : Comparable<SemVer> {
    override fun compareTo(other: SemVer): Int {
        for (i in 0 until maxOf(parts.size, other.parts.size)) {
            val diff = parts.getOrElse(i) { 0 }.compareTo(other.parts.getOrElse(i) { 0 })
            if (diff != 0) return diff
        }
        return when {
            preRelease == other.preRelease -> 0
            preRelease == null -> 1
            other.preRelease == null -> -1
            else -> preRelease.compareTo(other.preRelease)
        }
    }

    companion object {
        private val PATTERN = Regex("^v?(\\d+(?:\\.\\d+){0,2})(?:-([0-9A-Za-z.-]+))?(?:\\+[0-9A-Za-z.-]+)?$")

        fun parse(text: String): SemVer? {
            val match = PATTERN.matchEntire(text.trim()) ?: return null
            val numbers = match.groupValues[1].split('.').map { it.toIntOrNull() ?: return null }
            return SemVer(numbers, match.groupValues[2].ifEmpty { null })
        }
    }
}

@Serializable
private class WireDevice(
    val id: Long,
    @SerialName("first_seen_at") val firstSeenAt: String? = null,
    @SerialName("is_new") val isNew: Boolean = false,
    @SerialName("is_reinstall") val isReinstall: Boolean = false,
)

@Serializable
private class WireUser(
    val id: Long,
    val email: String,
    val profile: JsonElement? = null,
    @SerialName("missing_fields") val missingFields: JsonElement? = null,
)

@Serializable
private class WireSignupField(
    val key: String,
    val label: String? = null,
    val type: String? = null,
    val required: Boolean = false,
    val min: Double? = null,
    val max: Double? = null,
    val options: JsonElement? = null,
)

@Serializable
private class WirePromotion(
    val id: Long,
    val title: String,
    val body: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("cta_text") val ctaText: String? = null,
    @SerialName("cta_url") val ctaUrl: String? = null,
)

@Serializable
private class WireMoreApp(
    val id: Long,
    val name: String,
    @SerialName("package_name") val packageName: String,
    @SerialName("icon_url") val iconUrl: String? = null,
    val installed: Boolean = false,
    @SerialName("store_url") val storeUrl: String? = null,
)

internal class LaunchDecoder(private val logger: CodesphereLogger) {
    fun decode(raw: JsonObject): LaunchPayload {
        val config = raw.obj("config")
        val moreApps = raw.obj("more_apps")
        return LaunchPayload(
            device = section("device", raw["device"], WireDevice.serializer())?.let {
                LaunchDevice(it.id, it.firstSeenAt, it.isNew, it.isReinstall)
            },
            user = section("user", raw["user"], WireUser.serializer())?.let {
                LaunchUser(it.id, it.email, it.profile as? JsonObject ?: JsonObject(emptyMap()), strings(it.missingFields))
            },
            auth = auth(config?.obj("auth")),
            promotion = section("promotion", raw["promotion"], WirePromotion.serializer())?.let {
                Promotion(it.id, it.title, it.body, it.imageUrl, it.ctaText, it.ctaUrl)
            },
            notificationsUnread = (raw["notifications_unread"] as? JsonPrimitive)?.intOrNull?.coerceAtLeast(0) ?: 0,
            moreApps = (moreApps?.get("items") as? JsonArray).orEmpty().mapNotNull { item ->
                section("more_apps item", item, WireMoreApp.serializer())?.let {
                    MoreApp(it.id, it.name, it.packageName, it.iconUrl, it.installed, it.storeUrl)
                }
            },
            update = update(config?.obj("update")),
            topics = strings(config?.get("topics")),
            sdk = sdk(config?.obj("sdk")),
            moreAppsVersion = moreApps?.string("version"),
        )
    }

    private fun auth(json: JsonObject?): AuthConfig {
        json ?: return AuthConfig.None
        val fields = (json["signup_fields"] as? JsonArray).orEmpty().mapNotNull { item ->
            section("signup field", item, WireSignupField.serializer())?.let {
                SignupField(
                    key = it.key,
                    label = it.label?.takeIf { label -> label.isNotBlank() } ?: it.key,
                    type = enumOf(it.type, FieldType.TEXT),
                    required = it.required,
                    min = it.min,
                    max = it.max,
                    options = strings(it.options),
                )
            }
        }
        return AuthConfig(
            mode = enumOf(json.string("mode"), AuthMode.NONE),
            signupFields = fields,
            session = enumOf(json.string("session"), SessionState.NONE),
        )
    }

    private fun update(json: JsonObject?): UpdateInfo {
        json ?: return UpdateInfo()
        return UpdateInfo(
            status = enumOf(json.string("status"), UpdateStatus.NONE),
            latestVersion = (json["latest_version"] as? JsonPrimitive)?.intOrNull,
            storeUrl = json.string("store_url"),
        )
    }

    private fun sdk(json: JsonObject?): SdkFlags {
        json ?: return SdkFlags.Default
        fun flag(key: String) = (json[key] as? JsonPrimitive)?.booleanOrNull ?: true
        return SdkFlags(
            minVersion = json.string("min_version")?.takeIf { it.isNotBlank() },
            push = flag("push"),
            analytics = flag("analytics"),
            promotions = flag("promotions"),
        )
    }

    private fun <T> section(name: String, element: JsonElement?, strategy: DeserializationStrategy<T>): T? {
        if (element == null || element is JsonNull) return null
        return try {
            CodesphereJson.decodeFromJsonElement(strategy, element)
        } catch (e: IllegalArgumentException) {
            logger.log(CodesphereLogger.Level.WARN, "launch payload: $name skipped (unexpected shape)", e)
            null
        }
    }

    private fun strings(element: JsonElement?): List<String> =
        (element as? JsonArray).orEmpty().mapNotNull { (it as? JsonPrimitive)?.takeIf { p -> p.isString }?.content }

    private inline fun <reified E : Enum<E>> enumOf(wire: String?, fallback: E): E =
        enumValues<E>().firstOrNull { it.name.equals(wire?.trim(), ignoreCase = true) } ?: fallback

    private fun JsonObject.obj(key: String): JsonObject? = this[key] as? JsonObject

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull
}
