package com.codesphere.sample

import android.content.ClipData
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.UpdatePolicy
import com.codesphere.sdk.ui.PromotionDialog
import com.codesphere.sdk.ui.R as SdkR
import com.codesphere.sdk.ui.UpdateGate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            var language by remember { mutableStateOf("english") }
            SampleTheme(language) { Root(language, onLanguage = { language = it }) }
        }
    }
}

@Composable
private fun Root(language: String, onLanguage: (String) -> Unit) {
    var demo by remember { mutableStateOf<UpdatePolicy?>(null) }
    if (demo != null) {
        UpdateGate(policy = demo!!, snoozeHours = 0, onUpdate = { demo = null }) {
            Home(language, onLanguage, onDemo = { demo = it })
        }
    } else if (Codesphere.isInitialized) {
        UpdateGate {
            Home(language, onLanguage, onDemo = { demo = it })
            PromotionDialog()
        }
    } else {
        UpdateGate(policy = UpdatePolicy.None) { Home(language, onLanguage, onDemo = { demo = it }) }
    }
}

@Composable
private fun Home(language: String, onLanguage: (String) -> Unit, onDemo: (UpdatePolicy) -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Header(language, onLanguage)
            if (Codesphere.isInitialized) {
                var installId by remember { mutableStateOf("…") }
                LaunchedEffect(Unit) { installId = Codesphere.installId() }
                StatusSection(installId)
                AccountDemo()
                NotificationsDemo()
                PromotionsDemo()
                ScreensPanel(onDemo)
                ApiPanel()
                DataPanel(installId)
            } else {
                Panel(SdkR.drawable.cs_ic_warning, "Not configured") {
                    Note("Add codesphere.apiKey and codesphere.baseUrl to local.properties, then rebuild.")
                }
                ScreensPanel(onDemo)
            }
        }
    }
}

@Composable
private fun Header(language: String, onLanguage: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
        Column(Modifier.weight(1f)) {
            Text("Codesphere", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Note("SDK ${Codesphere.VERSION} test app")
        }
        Row(Modifier.background(scheme.surfaceContainerHigh, CircleShape).padding(3.dp)) {
            for ((name, label) in listOf("english" to "EN", "bangla" to "বাংলা")) {
                val on = language == name
                Text(
                    label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = if (on) scheme.onPrimary else scheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(if (on) scheme.primary else Color.Transparent)
                        .selectable(selected = on, role = Role.RadioButton) { onLanguage(name) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }
    }
}

@Composable
private fun StatusSection(installId: String) {
    val launch by Codesphere.launch.collectAsStateWithLifecycle()
    val update by Codesphere.update.collectAsStateWithLifecycle()
    val payload = (launch as? LaunchState.Ready)?.payload
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()

    StatusCard(launch)
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        StatTile("${payload?.notificationsUnread ?: 0}", "Unread", Modifier.weight(1f))
        StatTile("${payload?.moreApps?.size ?: 0}", "More apps", Modifier.weight(1f))
        StatTile(if (payload?.promotion == null) "0" else "1", "Promotion", Modifier.weight(1f))
    }
    Panel(R.drawable.ic_device, "This install", badge = if (payload?.device?.isNew == true) "New" else null) {
        InfoRow("Device number", payload?.device?.id?.let { "#$it" } ?: "—")
        InfoRow("Install id", installId) {
            scope.launch { clipboard.setClipEntry(ClipEntry(ClipData.newPlainText("Install id", installId))) }
        }
        InfoRow("Session", payload?.auth?.session?.name?.lowercase() ?: "—")
        InfoRow("Update", if (update == UpdatePolicy.None) "Up to date" else update.toString())
    }
}

@Composable
private fun StatusCard(launch: LaunchState) {
    val shade = Color.White.copy(alpha = 0.08f)
    val (title, detail) = describe(launch)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(BrandColor)
            .drawBehind {
                drawCircle(shade, radius = 96.dp.toPx(), center = Offset(size.width, 0f))
                drawCircle(shade, radius = 56.dp.toPx(), center = Offset(size.width, 0f))
            }
            .padding(20.dp),
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Server", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.85f))
        }
        Spacer(Modifier.width(12.dp))
        IconButton(
            onClick = { Codesphere.refresh() },
            colors = IconButtonDefaults.iconButtonColors(containerColor = Color.White, contentColor = BrandColor),
            modifier = Modifier.size(48.dp),
        ) {
            Icon(painterResource(R.drawable.ic_refresh), contentDescription = "Refresh", modifier = Modifier.size(22.dp))
        }
    }
}

private fun describe(state: LaunchState): Pair<String, String> = when (state) {
    LaunchState.Loading -> "Connecting" to "Waiting for the launch answer"
    is LaunchState.Failed -> "Not connected" to "${state.error.rawCode}: ${state.error.message}"
    is LaunchState.Ready -> {
        val problem = state.lastError
        when {
            problem != null -> "Offline" to "Saved data shown. ${problem.rawCode}"
            state.fromCache -> "Connecting" to "Saved data shown"
            else -> "Connected" to "Fresh data from the console"
        }
    }
    else -> "Unknown" to state.toString()
}

@Composable
private fun ScreensPanel(onDemo: (UpdatePolicy) -> Unit) {
    Panel(SdkR.drawable.cs_ic_sparkle, "Ready-made screens") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ActionRow(SdkR.drawable.cs_ic_update, "Optional update", "A dialog the user can close") {
                onDemo(UpdatePolicy.preview(force = false, latestVersion = 999))
            }
            ActionRow(SdkR.drawable.cs_ic_warning, "Required update", "Blocks the app until it is updated") {
                onDemo(UpdatePolicy.preview(force = true, latestVersion = 999))
            }
            ActionRow(SdkR.drawable.cs_ic_donate, "Donation page", "bKash and Nagad, tap to copy") {
                Codesphere.prompts.showDonation()
            }
        }
    }
}

@Composable
private fun ApiPanel() {
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    Panel(R.drawable.ic_code, "API call") {
        SoftButton("GET /notifications", Modifier.fillMaxWidth()) {
            scope.launch {
                result = when (val answer = Codesphere.api.get<JsonElement>("notifications")) {
                    is ApiResult.Ok -> answer.data.toString().take(400)
                    is ApiResult.Err -> answer.error.toString()
                    else -> "Unexpected result"
                }
            }
        }
        result?.let { CodeBlock(it) }
    }
}
