package com.codesphere.sdk.ui

import android.text.format.DateUtils
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.notifications.NotificationItem
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.time.Duration.Companion.milliseconds

public class NotificationTexts(
    public val markAllRead: String? = null,
    public val empty: String? = null,
    public val error: String? = null,
    public val retry: String? = null,
)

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
    val readHere = remember { mutableStateMapOf<Long, Boolean>() }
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
        delay(600.milliseconds)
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
                CircularProgressIndicator(strokeWidth = 2.5.dp, modifier = Modifier.size(28.dp))
            }
            items.isEmpty() -> Message(
                text = if (failed) texts.error ?: stringResource(R.string.cs_notifications_error)
                else texts.empty ?: stringResource(R.string.cs_notifications_empty),
                failed = failed,
                action = if (failed) texts.retry ?: stringResource(R.string.cs_retry) else null,
                onAction = { scope.launch { loading = true; load(more = false) } },
            )
            else -> LazyColumn(state = listState, contentPadding = contentPadding, modifier = Modifier.fillMaxSize()) {
                if (unread > 0) {
                    item(key = "mark_all") {
                        Box(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.CenterEnd) {
                            TextButton(
                                onClick = {
                                    Codesphere.notifications.markAllRead()
                                    items.forEach { readHere[it.id] = true }
                                },
                                shape = ButtonShape,
                            ) {
                                Text(
                                    texts.markAllRead ?: stringResource(R.string.cs_notifications_mark_all),
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                }
                itemsIndexed(items, key = { _, it -> it.id }) { index, item ->
                    Arrive(index = index, animate = firstLoad, modifier = Modifier.animateItem()) {
                        Column {
                            if (index > 0) {
                                HorizontalDivider(
                                    Modifier.padding(start = 32.dp, end = 16.dp),
                                    thickness = 1.dp,
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                            NotificationRow(RowData(item, read = item.read || readHere[item.id] == true)) {
                                readHere[item.id] = true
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
                }
                if (nextBefore != null || (failed && items.isNotEmpty())) {
                    item(key = "footer") {
                        Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                            if (failed) {
                                TextButton(onClick = { scope.launch { load(more = true) } }, shape = ButtonShape) {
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

private class RowData(
    val title: String,
    val body: String,
    val imageUrl: String?,
    val sentAt: String?,
    val read: Boolean,
) {
    constructor(item: NotificationItem, read: Boolean) : this(item.title, item.body, item.imageUrl, item.sentAt, read)
}

@Composable
private fun NotificationRow(item: RowData, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val dot by animateFloatAsState(
        targetValue = if (item.read) 0f else 1f,
        animationSpec = CodesphereMotion.soft(CodesphereMotion.BASE_MILLIS),
        label = "unread",
    )
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 16.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier
                .padding(top = 7.dp)
                .size(8.dp)
                .graphicsLayer { alpha = dot }
                .clip(CircleShape)
                .background(scheme.primary),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (item.read) FontWeight.Medium else FontWeight.SemiBold,
                    color = scheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                relativeTime(item.sentAt)?.let {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        it,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            if (item.body.isNotBlank()) {
                Text(
                    item.body,
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurfaceVariant,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        item.imageUrl?.takeIf { it.isNotBlank() }?.let {
            Spacer(Modifier.width(12.dp))
            RemoteImage(
                it,
                size = 52.dp,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .border(1.dp, scheme.outlineVariant, RoundedCornerShape(12.dp)),
            )
        }
    }
}

@Composable
private fun Message(text: String, failed: Boolean, action: String?, onAction: () -> Unit) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Staggered(0) { Gem(if (failed) R.drawable.cs_ic_warning else R.drawable.cs_ic_bell, 52.dp, solid = false) }
            Spacer(Modifier.height(14.dp))
            Staggered(1) {
                Text(
                    text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
            }
            if (action != null) {
                Spacer(Modifier.height(8.dp))
                Staggered(2) {
                    TextButton(onClick = onAction, shape = ButtonShape) {
                        Text(action, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun NotificationRowPreview() {
    MaterialTheme {
        Column {
            NotificationRow(RowData("New chapter is out", "Chapter 12 of your book is ready to read.", null, null, read = false)) {}
            HorizontalDivider(Modifier.padding(start = 32.dp), thickness = 1.dp, color = MaterialTheme.colorScheme.outlineVariant)
            NotificationRow(RowData("Welcome", "Thanks for joining.", null, null, read = true)) {}
        }
    }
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
