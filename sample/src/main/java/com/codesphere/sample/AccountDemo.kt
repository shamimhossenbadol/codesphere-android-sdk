package com.codesphere.sample

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.codesphere.sdk.Codesphere
import com.codesphere.sdk.api.ApiResult
import com.codesphere.sdk.auth.AuthResult
import com.codesphere.sdk.auth.FieldProblem
import com.codesphere.sdk.auth.SignupForm
import com.codesphere.sdk.auth.profileErrors
import com.codesphere.sdk.ui.EmailField
import com.codesphere.sdk.ui.PasswordField
import com.codesphere.sdk.ui.R as SdkR
import com.codesphere.sdk.ui.SignupFields
import kotlinx.coroutines.launch

@Composable
internal fun AccountDemo() {
    val scope = rememberCoroutineScope()
    val user by Codesphere.auth.user.collectAsStateWithLifecycle()
    val config by Codesphere.auth.config.collectAsStateWithLifecycle()
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var profile by remember { mutableStateOf(mapOf<String, Any?>()) }
    var problems by remember { mutableStateOf(mapOf<String, FieldProblem>()) }
    var serverErrors by remember { mutableStateOf(mapOf<String, String>()) }

    fun show(result: AuthResult) {
        status = when (result) {
            is AuthResult.SignedIn -> "Signed in as ${result.user.email}"
            is AuthResult.NeedsProfile -> "This app needs: ${result.missing.joinToString()} (fill them and log in again)"
            is AuthResult.Failed -> {
                serverErrors = result.error.profileErrors
                "Failed: ${result.error.rawCode} ${result.error.details}"
            }
            else -> "Unexpected result: $result"
        }
    }

    Panel(SdkR.drawable.cs_ic_user, "Account", badge = config?.mode?.name?.lowercase()?.replaceFirstChar(Char::uppercase)) {
        val signedIn = user
        if (signedIn != null) {
            InfoRow("Email", signedIn.email)
            signedIn.profile.forEach { (key, value) -> InfoRow(key, value.toString()) }
            if (signedIn.missingFields.isNotEmpty()) InfoRow("Missing", signedIn.missingFields.joinToString())
            SoftButton("Log out", Modifier.fillMaxWidth()) {
                scope.launch {
                    status = when (val r = Codesphere.auth.logOut()) {
                        is ApiResult.Ok -> "Signed out"
                        is ApiResult.Err -> "Signed out here (server: ${r.error.rawCode})"
                        else -> "Signed out"
                    }
                }
            }
        } else {
            EmailField(email, { email = it })
            PasswordField(password, { password = it })
            val fields = config?.signupFields.orEmpty()
            SignupFields(
                fields = fields,
                values = profile,
                onValueChange = { key, value -> profile = profile + (key to value); serverErrors = serverErrors - key },
                problems = problems,
                serverErrors = serverErrors,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                SolidButton("Log in", Modifier.weight(1f)) {
                    scope.launch { show(Codesphere.auth.logIn(email, password, profile.takeIf { it.isNotEmpty() })) }
                }
                SoftButton("Sign up", Modifier.weight(1f)) {
                    problems = SignupForm.validate(config?.signupFields.orEmpty(), profile)
                    if (problems.isEmpty()) scope.launch { show(Codesphere.auth.signUp(email, password, profile)) }
                }
            }
        }
        if (status.isNotEmpty()) Note(status)
    }
}
