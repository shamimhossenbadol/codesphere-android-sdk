package com.codesphere.sdk.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

@Composable
public fun EmailField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    imeAction: ImeAction = ImeAction.Next,
) {
    IconField(
        value = value,
        onValueChange = onValueChange,
        label = label ?: sdkText(R.array.cs_email),
        icon = R.drawable.cs_ic_mail,
        error = error,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = imeAction),
        trailing = clearAction(value, enabled) { onValueChange("") },
        modifier = modifier.semantics { contentType = ContentType.EmailAddress },
    )
}

@Composable
public fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    error: String? = null,
    enabled: Boolean = true,
    isNew: Boolean = false,
    imeAction: ImeAction = ImeAction.Done,
) {
    var shown by remember { mutableStateOf(false) }
    IconField(
        value = value,
        onValueChange = onValueChange,
        label = label ?: sdkText(R.array.cs_password),
        icon = R.drawable.cs_ic_lock,
        error = error,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = imeAction),
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            FieldAction(
                icon = if (shown) R.drawable.cs_ic_eye_off else R.drawable.cs_ic_eye,
                description = sdkText(if (shown) R.array.cs_password_hide else R.array.cs_password_show),
            ) { shown = !shown }
        },
        modifier = modifier.semantics { contentType = if (isNew) ContentType.NewPassword else ContentType.Password },
    )
}

@Composable
internal fun clearAction(value: String, enabled: Boolean, onClear: () -> Unit): (@Composable () -> Unit)? =
    if (value.isEmpty() || !enabled) null else {
        { FieldAction(R.drawable.cs_ic_close, sdkText(R.array.cs_field_clear), onClear) }
    }

@Preview(showBackground = true, widthDp = 380)
@Composable
private fun AccountFieldsPreview() {
    MaterialTheme {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            EmailField("rahim@example.com", {})
            PasswordField("password", {})
        }
    }
}
