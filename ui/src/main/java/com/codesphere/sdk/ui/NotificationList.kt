package com.codesphere.sdk.ui

import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.push.NotificationItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

/** Texts of [NotificationList]; `null` uses the built-in English / Bangla strings. */
public class NotificationTexts(
    public val markAllRead: String? = null,
    public val empty: String? = null,
    public val error: String? = null,
    public val retry: String? = null,
)

/**
 * The app's in-app notification list: newest first, more pages as you scroll, pull to refresh,
 * unread items marked, "Mark all as read". A tap marks the item read and opens its deep link
 * (or calls [onItemClick] when you pass one). Items arrive with the soft stagger.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
public fun NotificationList(
    modifier: Modifier = Modifier,
    texts: NotificationTexts = NotificationTexts(),
    contentPadding: PaddingValues = PaddingValues(vertical = 8.dp),
    onItemClick: ((NotificationItem) -> Unit)? = null,
) {
    if (!Codesphere.isInitialized) return
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current
    val unread by Codesphere.notifications.unread.collectAsStateWithLifecycle()
    val items = remember { mutableStateListOf<NotificationItem>() }
    var nextBefore by remember { mutableStateOf<Long?>(null) }
    var loading by remember { mutableStateOf(true) }
    var refreshing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var firstLoad by remember { mutableStateOf(true) }

    suspend fun load(more: Boolean) {
        if (more) loading = true
        failed = false
        when (val r = Codesphere.notifications.page(before = if (more) nextBefore else null)) {
            is ApiResult.Ok -> {
                if (!more) items.clear()
                items += r.data.items.filter { item -> items.none { it.id == item.id } }
                nextBefore = r.data.nextBefore
            }
            is ApiResult.Err -> failed = true
        }
        loading = false
    }

    LaunchedEffect(Unit) {
        load(more = false)
        delay(600)
        firstLoad = false
    }

    val listState = rememberLazyListState()
    val nearEnd by remember {
        derivedStateOf {
            val last = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            last >= listState.layoutInfo.totalItemsCount - 4
        }
    }
    LaunchedEffect(nearEnd, nextBefore, loading, failed) {
        if (nearEnd && nextBefore != null && !loading && !failed) load(more = true)
    }

    PullToRefreshBox(
        isRefreshing = refreshing,
        onRefresh = {
            scope.launch {
                refreshing = true
                load(more = false)
                refreshing = false
            }
        },
        modifier = modifier.fillMaxSize(),
    ) {
        when {
            items.isEmpty() && loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.size(32.dp))
            }
            items.isEmpty() -> Message(
                text = if (failed) texts.error ?: stringResource(R.string.cs_notifications_error)
                else texts.empty ?: stringResource(R.string.cs_notifications_empty),
                action = if (failed) texts.retry ?: stringResource(R.string.cs_retry) else null,
                onAction = { scope.launch { loading = true; load(more = false) } },
            )
            else -> LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
                if (unread > 0) {
                    item(key = "mark_all") {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                            TextButton(onClick = {
                                Codesphere.notifications.markAllRead()
                                items.replaceAll { it.copy(read = true) }
                            }) { Text(texts.markAllRead ?: stringResource(R.string.cs_notifications_mark_all)) }
                        }
                    }
                }
                items(items, key = { it.id }) { item ->
                    val index = items.indexOf(item)
                    Arrive(index = if (firstLoad) index else 0, animate = firstLoad, modifier = Modifier.animateItem()) {
                        NotificationRow(item) {
                            val i = items.indexOfFirst { it.id == item.id }
                            if (i >= 0) items[i] = item.copy(read = true)
                            if (onItemClick != null) {
                                Codesphere.notifications.markRead(item.id)
                                onItemClick(item)
                            } else if (activity != null) {
                                Codesphere.notifications.open(activity, item)
                            } else {
                                Codesphere.notifications.markRead(item.id)
                            }
                        }
                    }
                }
                if (nextBefore != null || (failed && items.isNotEmpty())) {
                    item(key = "footer") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            if (failed) {
                                TextButton(onClick = { scope.launch { load(more = true) } }) {
                                    Text(texts.retry ?: stringResource(R.string.cs_retry))
                                }
                            } else {
                                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(22.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NotificationRow(item: NotificationItem, onClick: () -> Unit) {
    val dot by animateColorAsState(
        if (item.read) Color.Transparent else MaterialTheme.colorScheme.primary,
        animationSpec = CodesphereMotion.fadeIn(220),
        label = "unread",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.padding(top = 7.dp).size(8.dp).clip(CircleShape).background(dot))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (item.read) FontWeight.Normal else FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                relativeTime(item.sentAt)?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (item.body.isNotBlank()) {
                Text(
                    item.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item.imageUrl?.let {
            Spacer(Modifier.width(12.dp))
            RemoteImage(it, size = 56.dp, modifier = Modifier.size(56.dp).clip(RoundedCornerShape(12.dp)))
        }
    }
}

@Composable
private fun Message(text: String, action: String?, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (action != null) {
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onAction) { Text(action) }
            }
        }
    }
}

/** Fades and lifts content in, one item after another on the first load. */
@Composable
internal fun Arrive(index: Int, animate: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val progress = remember { Animatable(if (animate) 0f else 1f) }
    LaunchedEffect(Unit) {
        if (progress.value < 1f) {
            delay(index.coerceAtMost(8) * CodesphereMotion.STAGGER_MILLIS.toLong())
            progress.animateTo(1f, CodesphereMotion.enterSpring())
        }
    }
    val offset = with(LocalDensity.current) { 14.dp.toPx() }
    Box(
        modifier.graphicsLayer {
            alpha = progress.value.coerceIn(0f, 1f)
            translationY = (1f - progress.value) * offset
        },
    ) { content() }
}

private val ISO_FORMATS = listOf("yyyy-MM-dd'T'HH:mm:ss.SSSX", "yyyy-MM-dd'T'HH:mm:ssX")

private fun relativeTime(iso: String?): String? {
    iso ?: return null
    val time = ISO_FORMATS.firstNotNullOfOrNull { pattern ->
        runCatching {
            SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(iso)?.time
        }.getOrNull()
    } ?: return null
    return DateUtils.getRelativeTimeSpanString(time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
}
