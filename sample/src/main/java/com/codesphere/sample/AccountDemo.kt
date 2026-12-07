package com.codesphere.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.auth.AuthResult
import kotlinx.coroutines.launch

/** Minimal account flow: the SDK holds the logic, the app owns the screens. */
@Composable
internal fun AccountDemo() {
    val scope = rememberCoroutineScope()
    val user by Codesphere.auth.user.collectAsStateWithLifecycle()
    val config by Codesphere.auth.config.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    val passwordState = rememberTextFieldState()
    var status by remember { mutableStateOf("") }

    fun show(result: AuthResult) {
        status = when (result) {
            is AuthResult.SignedIn -> "Signed in as ${result.user.email}"
            is AuthResult.NeedsProfile -> "This app needs: ${result.missing.joinToString()} (fill them and log in again)"
            is AuthResult.Failed -> "Failed: ${result.error.rawCode} ${result.error.details}"
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Account (mode: ${config?.mode ?: "?"})", style = MaterialTheme.typography.titleMedium)
        val signedIn = user
        if (signedIn != null) {
            InfoCardText("Signed in", "${signedIn.email}\nprofile: ${signedIn.profile}\nmissing: ${signedIn.missingFields}")
            OutlinedButton(onClick = {
                scope.launch {
                    status = when (val r = Codesphere.auth.logOut()) {
                        is ApiResult.Ok -> "Signed out"
                        is ApiResult.Err -> "Signed out here (server: ${r.error.rawCode})"
                    }
                }
            }) { Text("Log out") }
        } else {
            OutlinedTextField(
                value = email, onValueChange = { email = it }, label = { Text("Email") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth(),
            )
            OutlinedSecureTextField(
                state = passwordState,
                label = { Text("Password") },
                modifier = Modifier.fillMaxWidth(),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { scope.launch { show(Codesphere.auth.logIn(email, passwordState.text.toString())) } }) { Text("Log in") }
                OutlinedButton(onClick = { scope.launch { show(Codesphere.auth.signUp(email, passwordState.text.toString())) } }) { Text("Sign up") }
            }
        }
        if (status.isNotEmpty()) Text(status, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun InfoCardText(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        Text(body, style = MaterialTheme.typography.bodyMedium)
    }
}
