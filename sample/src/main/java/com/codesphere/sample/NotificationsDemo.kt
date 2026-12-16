package com.codesphere.sample

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.notifications.NotificationItem
import com.codesphere.sdk.push.push
import com.codesphere.sdk.ui.CodesphereDialog
import com.codesphere.sdk.ui.NotificationList
import androidx.compose.foundation.layout.height
import kotlinx.coroutines.launch

@Composable
internal fun NotificationsDemo() {
    val scope = rememberCoroutineScope()
    val activity = LocalActivity.current as? ComponentActivity
    val unread by Codesphere.notifications.unread.collectAsStateWithLifecycle()
    val enabled by Codesphere.push.notificationsEnabled.collectAsStateWithLifecycle()
    val token by Codesphere.push.token.collectAsStateWithLifecycle()
    val items = remember { mutableStateListOf<NotificationItem>() }
    val readHere = remember { mutableStateMapOf<Long, Boolean>() }
    var nextBefore by remember { mutableStateOf<Long?>(null) }
    var status by remember { mutableStateOf("") }
    var showList by remember { mutableStateOf(false) }

    CodesphereDialog(visible = showList, onDismissRequest = { showList = false }) {
        NotificationList(modifier = Modifier.height(480.dp))
    }

    fun load(more: Boolean) {
        scope.launch {
            when (val r = Codesphere.notifications.page(before = if (more) nextBefore else null)) {
                is ApiResult.Ok -> {
                    if (!more) items.clear()
                    items += r.data.items
                    nextBefore = r.data.nextBefore
                    status = if (items.isEmpty()) "No notifications yet" else ""
                }
                is ApiResult.Err -> status = "Failed: ${r.error.rawCode}"
                else -> Unit
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Notifications ($unread unread)", style = MaterialTheme.typography.titleMedium)
        Text(
            buildString {
                append(if (Codesphere.push.isAvailable) "Push on" else "Push off (no google-services.json)")
                append(" · ").append(if (enabled) "allowed" else "not allowed")
                token?.let { append(" · token ").append(it.take(12)).append('…') }
            },
            style = MaterialTheme.typography.bodySmall,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (Codesphere.push.needsPermission && activity != null) {
                Button(onClick = { scope.launch { Codesphere.push.requestPermission(activity) } }) { Text("Allow") }
            }
            Button(onClick = { load(more = false) }) { Text("Load list") }
            OutlinedButton(onClick = { showList = true }) { Text("Ready-made list") }
            OutlinedButton(onClick = {
                Codesphere.notifications.markAllRead()
                items.forEach { readHere[it.id] = true }
            }) { Text("Mark all read") }
        }
        items.forEach { item ->
            Column(
                Modifier
                    .fillMaxWidth()
                    .clickable {
                        activity?.let { Codesphere.notifications.open(it, item) } ?: Codesphere.notifications.markRead(item.id)
                        readHere[item.id] = true
                    }
                    .padding(vertical = 6.dp),
            ) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = if (item.read || readHere[item.id] == true) FontWeight.Normal else FontWeight.SemiBold,
                )
                if (item.body.isNotEmpty()) Text(item.body, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
        }
        if (nextBefore != null) OutlinedButton(onClick = { load(more = true) }) { Text("More") }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}
