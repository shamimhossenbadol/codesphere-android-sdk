package com.codesphere.sample

import androidx.activity.ComponentActivity
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import com.codesphere.sdk.ui.R as SdkR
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

    Panel(SdkR.drawable.cs_ic_bell, "Notifications", badge = "$unread unread") {
        InfoRow("Push", if (Codesphere.push.isAvailable) "Ready" else "No google-services.json")
        InfoRow("Permission", if (enabled) "Allowed" else "Not allowed")
        InfoRow("Token", token?.let { "${it.take(12)}…" } ?: "None yet")
        if (Codesphere.push.needsPermission && activity != null) {
            SolidButton("Allow notifications", Modifier.fillMaxWidth()) {
                scope.launch { Codesphere.push.requestPermission(activity) }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            SolidButton("Load list", Modifier.weight(1f)) { load(more = false) }
            SoftButton("Mark all read", Modifier.weight(1f)) {
                Codesphere.notifications.markAllRead()
                items.forEach { readHere[it.id] = true }
            }
        }
        ActionRow(SdkR.drawable.cs_ic_list, "Ready-made list", "The SDK's own notification screen") { showList = true }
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
        if (nextBefore != null) SoftButton("Load more", Modifier.fillMaxWidth()) { load(more = true) }
        if (status.isNotEmpty()) Note(status)
    }
}
