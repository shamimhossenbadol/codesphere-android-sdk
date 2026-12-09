package com.codesphere.sdk.launch

public sealed interface UpdatePolicy {
    public data object None : UpdatePolicy

    public data class Soft(val latestVersion: Int?, val storeUrl: String?) : UpdatePolicy

    public data class Force(val latestVersion: Int?, val storeUrl: String?) : UpdatePolicy

    public companion object {
        public fun from(info: UpdateInfo, currentVersion: Int): UpdatePolicy {
            val latest = info.latestVersion
            if (latest != null && currentVersion >= latest) return None
            return when (info.status) {
                UpdateStatus.NONE -> None
                UpdateStatus.SOFT -> Soft(latest, info.storeUrl)
                UpdateStatus.FORCE -> Force(latest, info.storeUrl)
            }
        }
    }
}
