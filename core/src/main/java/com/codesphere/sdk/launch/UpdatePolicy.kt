package com.codesphere.sdk.launch

/** What the console asks this build to do about updating. Collect [com.codesphere.sdk.Codesphere.update]. */
public sealed interface UpdatePolicy {
    public data object None : UpdatePolicy

    /** A newer build exists; suggest it, let the person continue. */
    public data class Soft(val latestVersion: Int?, val storeUrl: String?) : UpdatePolicy

    /** This build is no longer supported; block the app until it is updated. */
    public data class Force(val latestVersion: Int?, val storeUrl: String?) : UpdatePolicy

    public companion object {
        /**
         * Policy for [currentVersion]. A cached `soft`/`force` no longer applies once this build is at or
         * past `latest_version` (the person updated while offline).
         */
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
