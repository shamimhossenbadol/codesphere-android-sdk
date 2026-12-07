package com.codesphere.sample

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import kotlinx.coroutines.launch

/** The launch promotion as a plain dialog (the ui module brings the animated one) and the More apps list. */
@Composable
internal fun PromotionsDemo() {
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val promotion by Codesphere.promotions.current.collectAsStateWithLifecycle()
    val apps by Codesphere.moreApps.apps.collectAsStateWithLifecycle()

    promotion?.let { p ->
        LaunchedEffect(p.id) { Codesphere.promotions.markShown(p) }
        AlertDialog(
            onDismissRequest = { Codesphere.promotions.close(p) },
            title = { Text(p.title) },
            text = { p.body?.let { Text(it) } },
            confirmButton = {
                TextButton(onClick = { scope.launch { Codesphere.promotions.open(context, p) } }) { Text(p.ctaText ?: "Open") }
            },
            dismissButton = { TextButton(onClick = { Codesphere.promotions.dismiss(p) }) { Text("Not now") } },
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("More apps (${apps.size})", style = MaterialTheme.typography.titleMedium)
        apps.forEach { app ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .clickable { scope.launch { Codesphere.moreApps.open(context, app) } }
                    .padding(vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(app.name, style = MaterialTheme.typography.bodyLarge)
                Text(if (app.installed) "Installed" else "Get", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}
