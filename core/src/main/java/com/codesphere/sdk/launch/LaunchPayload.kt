package com.codesphere.sdk.launch

import com.codesphere.sdk.internal.SdkFlags
import com.codesphere.sdk.internal.UpdateInfo
import kotlinx.serialization.json.JsonObject
import java.util.Objects

public class LaunchPayload internal constructor(
    public val device: LaunchDevice?,
    public val user: LaunchUser?,
    public val auth: AuthConfig,
    public val promotion: Promotion?,
    public val notificationsUnread: Int,
    public val moreApps: List<MoreApp>,
    internal val update: UpdateInfo,
    internal val topics: List<String>,
    internal val sdk: SdkFlags,
    internal val moreAppsVersion: String?,
) {
    override fun equals(other: Any?): Boolean = other is LaunchPayload &&
        device == other.device && user == other.user && auth == other.auth && promotion == other.promotion &&
        notificationsUnread == other.notificationsUnread && moreApps == other.moreApps && update == other.update &&
        topics == other.topics && sdk == other.sdk && moreAppsVersion == other.moreAppsVersion

    override fun hashCode(): Int =
        Objects.hash(device, user, auth, promotion, notificationsUnread, moreApps, update, topics, sdk, moreAppsVersion)

    override fun toString(): String =
        "LaunchPayload(device=$device, user=$user, auth=$auth, promotion=$promotion, " +
            "notificationsUnread=$notificationsUnread, moreApps=$moreApps)"
}

public class LaunchDevice internal constructor(
    public val id: Long,
    public val firstSeenAt: String?,
    public val isNew: Boolean,
    public val isReinstall: Boolean,
) {
    override fun equals(other: Any?): Boolean = other is LaunchDevice &&
        id == other.id && firstSeenAt == other.firstSeenAt && isNew == other.isNew && isReinstall == other.isReinstall

    override fun hashCode(): Int = Objects.hash(id, firstSeenAt, isNew, isReinstall)

    override fun toString(): String = "LaunchDevice(id=$id, firstSeenAt=$firstSeenAt, isNew=$isNew, isReinstall=$isReinstall)"
}

public class LaunchUser internal constructor(
    public val id: Long,
    public val email: String,
    public val profile: JsonObject,
    public val missingFields: List<String>,
) {
    override fun equals(other: Any?): Boolean = other is LaunchUser &&
        id == other.id && email == other.email && profile == other.profile && missingFields == other.missingFields

    override fun hashCode(): Int = Objects.hash(id, email, profile, missingFields)

    override fun toString(): String = "LaunchUser(id=$id, email=$email, profile=$profile, missingFields=$missingFields)"
}

public class AuthConfig internal constructor(
    public val mode: AuthMode,
    public val signupFields: List<SignupField>,
    public val session: SessionState,
) {
    override fun equals(other: Any?): Boolean = other is AuthConfig &&
        mode == other.mode && signupFields == other.signupFields && session == other.session

    override fun hashCode(): Int = Objects.hash(mode, signupFields, session)

    override fun toString(): String = "AuthConfig(mode=$mode, signupFields=$signupFields, session=$session)"

    internal companion object {
        val None: AuthConfig = AuthConfig(AuthMode.NONE, emptyList(), SessionState.NONE)
    }
}

public enum class AuthMode { NONE, OPTIONAL, REQUIRED }

public enum class SessionState { NONE, VALID, INVALID }

public enum class FieldType { TEXT, NUMBER, DATE, PHONE, CHOICE, BOOLEAN }

public class SignupField internal constructor(
    public val key: String,
    public val label: String = key,
    public val type: FieldType = FieldType.TEXT,
    public val required: Boolean = false,
    public val min: Double? = null,
    public val max: Double? = null,
    public val options: List<String> = emptyList(),
) {
    override fun equals(other: Any?): Boolean = other is SignupField &&
        key == other.key && label == other.label && type == other.type && required == other.required &&
        min == other.min && max == other.max && options == other.options

    override fun hashCode(): Int = Objects.hash(key, label, type, required, min, max, options)

    override fun toString(): String =
        "SignupField(key=$key, label=$label, type=$type, required=$required, min=$min, max=$max, options=$options)"
}

public class Promotion internal constructor(
    public val id: Long,
    public val title: String,
    public val body: String?,
    public val imageUrl: String?,
    public val ctaText: String?,
    public val ctaUrl: String?,
) {
    override fun equals(other: Any?): Boolean = other is Promotion &&
        id == other.id && title == other.title && body == other.body && imageUrl == other.imageUrl &&
        ctaText == other.ctaText && ctaUrl == other.ctaUrl

    override fun hashCode(): Int = Objects.hash(id, title, body, imageUrl, ctaText, ctaUrl)

    override fun toString(): String =
        "Promotion(id=$id, title=$title, body=$body, imageUrl=$imageUrl, ctaText=$ctaText, ctaUrl=$ctaUrl)"
}

public class MoreApp internal constructor(
    public val id: Long,
    public val name: String,
    public val packageName: String,
    public val iconUrl: String?,
    public val installed: Boolean,
    public val storeUrl: String?,
) {
    override fun equals(other: Any?): Boolean = other is MoreApp &&
        id == other.id && name == other.name && packageName == other.packageName && iconUrl == other.iconUrl &&
        installed == other.installed && storeUrl == other.storeUrl

    override fun hashCode(): Int = Objects.hash(id, name, packageName, iconUrl, installed, storeUrl)

    override fun toString(): String =
        "MoreApp(id=$id, name=$name, packageName=$packageName, iconUrl=$iconUrl, installed=$installed, storeUrl=$storeUrl)"
}
