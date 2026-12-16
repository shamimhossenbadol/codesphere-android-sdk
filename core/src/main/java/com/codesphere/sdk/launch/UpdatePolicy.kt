package com.codesphere.sdk.launch

import com.codesphere.sdk.internal.UpdateInfo
import com.codesphere.sdk.internal.UpdateStatus
import java.util.Objects

public sealed interface UpdatePolicy {
    public object None : UpdatePolicy {
        override fun toString(): String = "None"
    }

    public class Soft internal constructor(public val latestVersion: Int?, public val storeUrl: String?) : UpdatePolicy {
        override fun equals(other: Any?): Boolean = other is Soft && latestVersion == other.latestVersion && storeUrl == other.storeUrl

        override fun hashCode(): Int = Objects.hash("soft", latestVersion, storeUrl)

        override fun toString(): String = "Soft(latestVersion=$latestVersion, storeUrl=$storeUrl)"
    }

    public class Force internal constructor(public val latestVersion: Int?, public val storeUrl: String?) : UpdatePolicy {
        override fun equals(other: Any?): Boolean = other is Force && latestVersion == other.latestVersion && storeUrl == other.storeUrl

        override fun hashCode(): Int = Objects.hash("force", latestVersion, storeUrl)

        override fun toString(): String = "Force(latestVersion=$latestVersion, storeUrl=$storeUrl)"
    }

    public companion object {
        public fun preview(force: Boolean, latestVersion: Int? = null): UpdatePolicy =
            if (force) Force(latestVersion, null) else Soft(latestVersion, null)

        internal fun from(info: UpdateInfo, currentVersion: Int): UpdatePolicy {
            val latest = info.latestVersion
            if (latest != null && currentVersion >= latest) return None
            return when (info.status) {
                UpdateStatus.SOFT -> Soft(latest, info.storeUrl)
                UpdateStatus.FORCE -> Force(latest, info.storeUrl)
                UpdateStatus.NONE -> None
            }
        }
    }
}
