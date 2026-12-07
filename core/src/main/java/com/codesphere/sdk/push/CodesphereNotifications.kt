package com.codesphere.sdk.push

import android.app.Activity
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.AnalyticsQueue
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.LinkOpener
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The app's in-app notification list (docs/API.md → notifications). Reads are kept on the phone and
 * reported with the next launch call, so marking an item read never costs a request; [unread] counts
 * them at once.
 *
 * ```kotlin
 * val unread by Codesphere.notifications.unread.collectAsStateWithLifecycle()
 * when (val r = Codesphere.notifications.page()) {           // newest 20
 *     is ApiResult.Ok -> show(r.data.items, more = r.data.nextBefore)
 *     is ApiResult.Err -> showError(r.error)
 * }
 * Codesphere.notifications.open(activity, item)              // marks it read, opens its deep link
 * ```
 */
public class CodesphereNotifications internal constructor(
    private val engine: HttpEngine,
    private val queue: AnalyticsQueue,
    launchState: StateFlow<LaunchState>,
    private val retry: RetryPolicy,
    private val links: LinkOpener,
    scope: CoroutineScope,
) {
    private val lock = Any()

    /** The server's last unread count (launch payload or list page) plus pushes seen since. */
    private var baseline = 0

    /** Ids the server reported as read: reading them again on the phone changes no count. */
    private val serverRead = HashSet<Long>()
    private var lastPayload: LaunchPayload? = null

    private val _unread = MutableStateFlow(0)

    /** Unread items in this app's list, reads made on this phone included. */
    public val unread: StateFlow<Int> = _unread.asStateFlow()

    init {
        scope.launch {
            launchState.collect { state ->
                val ready = state as? LaunchState.Ready ?: return@collect
                synchronized(lock) {
                    // A fresh payload is the server's count after the reads it just received.
                    if (ready.payload === lastPayload || (ready.fromCache && lastPayload != null)) return@collect
                    lastPayload = ready.payload
                    baseline = ready.payload.notificationsUnread
                }
                recompute()
            }
        }
    }

    /**
     * One page of the list, newest first (20 per page). [before] is the previous page's
     * [NotificationPage.nextBefore]; `null` for the first page. Items read on this phone come back read.
     */
    public suspend fun page(before: Long? = null): ApiResult<NotificationPage> {
        val result = engine.execute(
            HttpMethod.GET, "notifications", NotificationPage.serializer(),
            query = mapOf("before" to before), retry = retry,
        )
        if (result !is ApiResult.Ok) return result
        synchronized(lock) {
            result.data.items.forEach { if (it.read) serverRead += it.id else serverRead -= it.id }
            baseline = result.data.unread
        }
        val count = recompute()
        val local = queue.unconfirmedEngagement()
        val page = result.data.copy(
            items = result.data.items.map { if (!it.read && isLocallyRead(it.id, local)) it.copy(read = true) else it },
            unread = count,
        )
        return ApiResult.Ok(page, result.meta)
    }

    /** True when [item] is read on the server or on this phone. */
    public fun isRead(item: NotificationItem): Boolean = item.read || isLocallyRead(item.id, queue.unconfirmedEngagement())

    /** Marks items read; reported with the next launch call. */
    public fun markRead(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        queue.addRead(ids)
        recompute()
    }

    public fun markRead(id: Long): Unit = markRead(listOf(id))

    /** Marks every item read; reported with the next launch call. */
    public fun markAllRead() {
        queue.addReadAll()
        recompute()
    }

    /**
     * The person tapped [item]: marks it read and opens its deep link (see
     * [PushConfig.onOpen]). Returns true when a link was opened.
     */
    public fun open(activity: Activity, item: NotificationItem): Boolean {
        markRead(item.id)
        val link = item.deepLink?.takeIf { it.isNotBlank() } ?: return false
        return links.open(activity, link)
    }

    /** A push arrived while the app was open: one more unread until the next count from the server. */
    internal fun onPushReceived() {
        synchronized(lock) { baseline++ }
        recompute()
    }

    /** A push was tapped (queued as opened, which the server also counts as read). */
    internal fun onPushOpened() {
        recompute()
    }

    private fun isLocallyRead(id: Long, local: com.codesphere.sdk.internal.Engagement) =
        local.readAll || id in local.read || id in local.opened

    private fun recompute(): Int {
        val local = queue.unconfirmedEngagement()
        val value = synchronized(lock) {
            if (local.readAll) {
                0
            } else {
                val readHere = (local.read + local.opened).toSet() - serverRead
                (baseline - readHere.size).coerceAtLeast(0)
            }
        }
        _unread.value = value
        return value
    }
}
