package com.codesphere.sample

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.launch.LaunchState
import com.codesphere.sdk.launch.UpdatePolicy
import com.codesphere.sdk.ui.LocalCodesphereLanguage
import com.codesphere.sdk.ui.PromotionDialog
import com.codesphere.sdk.ui.UpdateGate
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonElement

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            var language by remember { mutableStateOf("english") }
            SampleTheme(language) { Root(onLanguage = { language = it }) }
        }
    }
}

@Composable
private fun Root(onLanguage: (String) -> Unit) {
    var demo by remember { mutableStateOf<UpdatePolicy?>(null) }
    if (demo != null) {
        UpdateGate(policy = demo!!, snoozeHours = 0, onUpdate = { demo = null }) {
            Home(onLanguage, onDemo = { demo = it })
        }
    } else if (Codesphere.isInitialized) {
        UpdateGate {
            Home(onLanguage, onDemo = { demo = it })
            PromotionDialog()
        }
    } else {
        UpdateGate(policy = UpdatePolicy.None) { Home(onLanguage, onDemo = { demo = it }) }
    }
}

@Composable
private fun Home(onLanguage: (String) -> Unit, onDemo: (UpdatePolicy) -> Unit) {
    val scope = rememberCoroutineScope()
    var apiResult by remember { mutableStateOf("—") }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.safeDrawingPadding().padding(20.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text("Codesphere SDK ${Codesphere.VERSION}", style = MaterialTheme.typography.headlineSmall)

            if (!Codesphere.isInitialized) {
                InfoCard("Not configured", "Add codesphere.apiKey (and codesphere.baseUrl) to local.properties, then rebuild.")
            } else {
                val launch by Codesphere.launch.collectAsStateWithLifecycle()
                val update by Codesphere.update.collectAsStateWithLifecycle()
                InfoCard("Launch", describe(launch))
                InfoCard("Update policy", update.toString())
                var installId by remember { mutableStateOf("…") }
                LaunchedEffect(Unit) { installId = Codesphere.installId() }
                InfoCard("Install id", installId)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { Codesphere.refresh() }) { Text("Refresh launch") }
                    OutlinedButton(onClick = {
                        scope.launch {
                            apiResult = when (val r = Codesphere.api.get<JsonElement>("notifications")) {
                                is ApiResult.Ok -> r.data.toString().take(400)
                                is ApiResult.Err -> r.error.toString()
                                else -> "Unexpected result"
                            }
                        }
                    }) { Text("GET /notifications") }
                }
                InfoCard("API result", apiResult)

                var tracked by remember { mutableStateOf(0) }
                var analyticsOn by remember { mutableStateOf(Codesphere.analyticsEnabled) }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = {
                        if (Codesphere.track("sample_tap", mapOf("count" to tracked + 1, "screen" to "home"))) tracked++
                    }) { Text("Track event") }
                    Text("Analytics", style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = analyticsOn, onCheckedChange = {
                        Codesphere.analyticsEnabled = it
                        analyticsOn = it
                    })
                }
                InfoCard("Events tracked here", "$tracked (sent with the next launch: refresh, or reopen after 30 min)")

                AccountDemo()
                NotificationsDemo()
                PromotionsDemo()
            }

            Text("Prompts and language", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { Codesphere.prompts.showDonation("sample") }) { Text("Donation") }
                OutlinedButton(onClick = { onLanguage("bangla") }) { Text("বাংলা") }
                OutlinedButton(onClick = { onLanguage("english") }) { Text("English") }
            }

            Text("Preview the update UI", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onDemo(UpdatePolicy.preview(force = false, latestVersion = 999)) }) { Text("Soft update") }
                OutlinedButton(onClick = { onDemo(UpdatePolicy.preview(force = true, latestVersion = 999)) }) { Text("Force update") }
            }
        }
    }
}

private fun describe(state: LaunchState): String = when (state) {
    LaunchState.Loading -> "Loading…"
    is LaunchState.Failed -> "Failed: ${state.error}"
    is LaunchState.Ready -> buildString {
        append(if (state.fromCache) "Ready (cached)" else "Ready (fresh)")
        state.lastError?.let { append("\nlast error: ").append(it.rawCode) }
        val p = state.payload
        append("\ndevice: ").append(p.device?.id).append(if (p.device?.isNew == true) " (new)" else "")
        append("\nauth: ").append(p.auth.mode).append(" / session ").append(p.auth.session)
        append("\nunread: ").append(p.notificationsUnread)
        append("\npromotion: ").append(p.promotion?.title ?: "none")
        append("\nmore apps: ").append(p.moreApps.size)
    }
    else -> state.toString()
}

@Composable
private fun InfoCard(title: String, body: String) {
    Card(shape = RoundedCornerShape(20.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Text(body, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
        }
    }
}

@Composable
private fun SampleTheme(language: String, content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        dark -> darkColorScheme()
        else -> lightColorScheme()
    }
    CompositionLocalProvider(LocalCodesphereLanguage provides language) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
