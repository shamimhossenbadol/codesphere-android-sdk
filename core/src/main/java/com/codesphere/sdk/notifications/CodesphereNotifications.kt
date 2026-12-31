package com.codesphere.sdk.notifications

import android.app.Activity
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.api.HttpMethod
import com.codesphere.sdk.api.RetryPolicy
import com.codesphere.sdk.internal.EngagementQueue
import com.codesphere.sdk.internal.CodesphereJson
import com.codesphere.sdk.internal.Engagement
import com.codesphere.sdk.internal.HttpEngine
import com.codesphere.sdk.internal.LinkOpener
import com.codesphere.sdk.launch.LaunchPayload
import com.codesphere.sdk.launch.LaunchState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

public class CodesphereNotifications internal constructor(
    private val engine: HttpEngine,
    private val queue: EngagementQueue,
    launchState: StateFlow<LaunchState>,
    private val retry: RetryPolicy,
    private val links: LinkOpener,
    scope: CoroutineScope,
) {
    private val lock = Any()

    private var baseline = 0

    private val serverRead = HashSet<Long>()
    private var lastPayload: LaunchPayload? = null

    private val _unread = MutableStateFlow(0)

    public val unread: StateFlow<Int> = _unread.asStateFlow()

    init {
        scope.launch {
            launchState.collect { state ->
                val ready = state as? LaunchState.Ready ?: return@collect
                synchronized(lock) {
                    if (ready.payload === lastPayload || (ready.fromCache && lastPayload != null)) return@collect
                    lastPayload = ready.payload
                    baseline = ready.payload.notificationsUnread
                }
                recompute()
            }
        }
    }

    public suspend fun page(before: Long? = null): ApiResult<NotificationPage> {
        val result = engine.execute(
            HttpMethod.GET, "notifications", WireNotificationPage.serializer(),
            query = mapOf("before" to before), retry = retry,
        )
        if (result !is ApiResult.Ok) return result as ApiResult.Err
        val items = result.data.decodeItems { element ->
            runCatching { CodesphereJson.decodeFromJsonElement(WireNotificationItem.serializer(), element) }.getOrNull()
        }
        synchronized(lock) {
            items.forEach { if (it.read) serverRead += it.id else serverRead -= it.id }
            baseline = result.data.unread
        }
        val count = recompute()
        val local = queue.unconfirmedEngagement()
        val page = NotificationPage(
            items = items.map { if (!it.read && isLocallyRead(it.id, local)) it.asRead() else it },
            unread = count,
            nextBefore = result.data.nextBefore,
        )
        return ApiResult.Ok(page, result.meta)
    }

    public fun isRead(item: NotificationItem): Boolean = item.read || isLocallyRead(item.id, queue.unconfirmedEngagement())

    public fun markRead(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        queue.addRead(ids)
        recompute()
    }

    public fun markRead(id: Long): Unit = markRead(listOf(id))

    public fun markAllRead() {
        queue.addReadAll()
        recompute()
    }

    public fun open(activity: Activity, item: NotificationItem): Boolean {
        markRead(item.id)
        val link = item.deepLink?.takeIf { it.isNotBlank() } ?: return false
        return links.open(activity, link)
    }

    internal fun onPushReceived() {
        synchronized(lock) { baseline++ }
        recompute()
    }

    internal fun onPushOpened() {
        recompute()
    }

    private fun isLocallyRead(id: Long, local: Engagement) = local.readAll || id in local.read || id in local.opened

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
