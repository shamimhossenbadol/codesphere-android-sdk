package com.codesphere.sdk.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.codesphere.sdk.auth.FieldProblem
import com.codesphere.sdk.launch.FieldType
import com.codesphere.sdk.launch.SignupField
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone

@Composable
public fun SignupFields(
    fields: List<SignupField>,
    values: Map<String, Any?>,
    onValueChange: (key: String, value: Any?) -> Unit,
    modifier: Modifier = Modifier,
    problems: Map<String, FieldProblem> = emptyMap(),
    serverErrors: Map<String, String> = emptyMap(),
    enabled: Boolean = true,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        fields.forEachIndexed { index, field ->
            val error = serverErrors[field.key]?.takeIf { it.isNotBlank() } ?: problems[field.key]?.let { problemText(it, field) }
            val label = field.label + if (field.required) "" else " " + sdkText(R.array.cs_field_optional)
            val imeAction = if (index == fields.lastIndex) ImeAction.Done else ImeAction.Next
            when (field.type) {
                FieldType.TEXT -> TextInput(field, values, onValueChange, label, error, enabled, KeyboardType.Text, imeAction)
                FieldType.NUMBER -> TextInput(field, values, onValueChange, label, error, enabled, KeyboardType.Decimal, imeAction)
                FieldType.PHONE -> TextInput(field, values, onValueChange, label, error, enabled, KeyboardType.Phone, imeAction)
                FieldType.DATE -> DateInput(field, values, onValueChange, label, error, enabled)
                FieldType.CHOICE -> ChoiceInput(field, values, onValueChange, label, error, enabled)
                FieldType.BOOLEAN -> BooleanInput(field, values, onValueChange, label, error, enabled)
            }
        }
    }
}

@Composable
private fun TextInput(
    field: SignupField,
    values: Map<String, Any?>,
    onValueChange: (String, Any?) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
    keyboard: KeyboardType,
    imeAction: ImeAction,
) {
    val max = if (field.type == FieldType.TEXT) minOf(field.max?.toInt() ?: TEXT_MAX, TEXT_MAX) else 40
    val value = values[field.key]?.toString().orEmpty()
    IconField(
        value = value,
        onValueChange = { onValueChange(field.key, it.take(max)) },
        label = label,
        icon = fieldIcon(field.key, field.type),
        error = error,
        enabled = enabled,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, imeAction = imeAction),
        trailing = clearAction(value, enabled) { onValueChange(field.key, "") },
    )
}

@Composable
private fun DateInput(
    field: SignupField,
    values: Map<String, Any?>,
    onValueChange: (String, Any?) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
) {
    var open by remember { mutableStateOf(false) }
    val current = values[field.key] as? String
    Picker(field, current.orEmpty(), label, error, enabled, onClear = { onValueChange(field.key, null) }, onOpen = { open = true })
    if (open) {
        val state = rememberDatePickerState(initialSelectedDateMillis = current?.let(::parseDate))
        DatePickerDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { onValueChange(field.key, formatDate(it)) }
                    open = false
                }) { Text(sdkText(R.array.cs_ok)) }
            },
            dismissButton = { TextButton(onClick = { open = false }) { Text(sdkText(R.array.cs_cancel)) } },
        ) { DatePicker(state = state) }
    }
}

@Composable
private fun ChoiceInput(
    field: SignupField,
    values: Map<String, Any?>,
    onValueChange: (String, Any?) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
) {
    var open by remember { mutableStateOf(false) }
    var width by remember { mutableIntStateOf(0) }
    val current = (values[field.key] as? String).orEmpty()
    Box(Modifier.onSizeChanged { width = it.width }) {
        Picker(field, current, label, error, enabled, onClear = { onValueChange(field.key, null) }, onOpen = { open = true })
        DropdownMenu(
            expanded = open,
            onDismissRequest = { open = false },
            shape = FieldShape,
            modifier = Modifier.width(with(LocalDensity.current) { width.toDp() }),
        ) {
            field.options.forEach { option ->
                val selected = option == current
                DropdownMenuItem(
                    text = { Text(option, fontWeight = if (selected) FontWeight.SemiBold else null) },
                    trailingIcon = if (selected) ({ FieldIcon(R.drawable.cs_ic_check) }) else null,
                    colors = MenuDefaults.itemColors(trailingIconColor = MaterialTheme.colorScheme.primary),
                    onClick = {
                        onValueChange(field.key, option)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun BooleanInput(
    field: SignupField,
    values: Map<String, Any?>,
    onValueChange: (String, Any?) -> Unit,
    label: String,
    error: String?,
    enabled: Boolean,
) {
    val checked = values[field.key] as? Boolean ?: false
    val scheme = MaterialTheme.colorScheme
    Column {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(FieldShape)
                .background(scheme.surfaceContainerLow)
                .border(1.dp, if (error != null) scheme.error else scheme.outlineVariant, FieldShape)
                .clickable(enabled = enabled) { onValueChange(field.key, !checked) }
                .padding(start = 14.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
        ) {
            Icon(
                painterResource(fieldIcon(field.key, field.type)),
                contentDescription = null,
                tint = if (checked) scheme.primary else scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
            Spacer(Modifier.width(14.dp))
            Text(label, style = MaterialTheme.typography.bodyLarge, color = scheme.onSurface, modifier = Modifier.weight(1f))
            Switch(checked = checked, onCheckedChange = { onValueChange(field.key, it) }, enabled = enabled)
        }
        AnimatedVisibility(
            error != null,
            enter = fadeIn(CodesphereMotion.soft()) + expandVertically(CodesphereMotion.soft()),
            exit = fadeOut(CodesphereMotion.exit()) + shrinkVertically(CodesphereMotion.exit()),
        ) {
            Text(
                error.orEmpty(),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.error,
                modifier = Modifier.padding(start = 16.dp, top = 4.dp),
            )
        }
    }
}

@Composable
private fun Picker(
    field: SignupField,
    value: String,
    label: String,
    error: String?,
    enabled: Boolean,
    onClear: () -> Unit,
    onOpen: () -> Unit,
) {
    val clear = clearAction(value, enabled, onClear)
    Box {
        IconField(
            value = value,
            onValueChange = {},
            label = label,
            icon = fieldIcon(field.key, field.type),
            error = error,
            enabled = enabled,
            readOnly = true,
            trailing = clear ?: { FieldIcon(R.drawable.cs_ic_chevron_down) },
        )
        Box(
            Modifier
                .matchParentSize()
                .padding(end = if (clear != null) 52.dp else 0.dp)
                .clip(FieldShape)
                .clickable(enabled = enabled, onClickLabel = label, role = Role.Button, onClick = onOpen),
        )
    }
}

@DrawableRes
internal fun fieldIcon(key: String, type: FieldType): Int = when (type) {
    FieldType.NUMBER -> R.drawable.cs_ic_hash
    FieldType.PHONE -> R.drawable.cs_ic_phone
    FieldType.DATE -> R.drawable.cs_ic_calendar
    FieldType.BOOLEAN -> R.drawable.cs_ic_toggle
    FieldType.TEXT, FieldType.CHOICE -> {
        val words = key.lowercase().split('_', '-')
        when {
            words.any { it in PERSON_WORDS } -> R.drawable.cs_ic_user
            words.any { it in PLACE_WORDS } -> R.drawable.cs_ic_pin
            words.any { it in MAIL_WORDS } -> R.drawable.cs_ic_mail
            type == FieldType.CHOICE -> R.drawable.cs_ic_list
            else -> R.drawable.cs_ic_edit
        }
    }
}

@Composable
private fun problemText(problem: FieldProblem, field: SignupField): String {
    fun n(v: Double?) = v?.let { if (it % 1.0 == 0.0) it.toLong().toString() else it.toString() }.orEmpty()
    return when (problem) {
        FieldProblem.REQUIRED -> sdkText(R.array.cs_field_required)
        FieldProblem.TOO_SHORT -> sdkText(R.array.cs_field_too_short, n(field.min ?: 1.0))
        FieldProblem.TOO_LONG -> sdkText(R.array.cs_field_too_long, n(field.max ?: TEXT_MAX.toDouble()))
        FieldProblem.NOT_A_NUMBER -> sdkText(R.array.cs_field_not_number)
        FieldProblem.TOO_SMALL -> sdkText(R.array.cs_field_too_small, n(field.min))
        FieldProblem.TOO_LARGE -> sdkText(R.array.cs_field_too_large, n(field.max))
        FieldProblem.INVALID_DATE -> sdkText(R.array.cs_field_invalid_date)
        FieldProblem.INVALID_PHONE -> sdkText(R.array.cs_field_invalid_phone)
        FieldProblem.NOT_AN_OPTION -> sdkText(R.array.cs_field_choose)
        FieldProblem.NOT_TRUE_OR_FALSE -> sdkText(R.array.cs_field_required)
    }
}

private const val TEXT_MAX = 500

private val PERSON_WORDS = setOf("name", "fullname", "username", "nickname", "gender", "sex")
private val PLACE_WORDS = setOf("address", "city", "district", "division", "area", "country", "location", "upazila", "thana")
private val MAIL_WORDS = setOf("email", "mail")

private fun dateFormat() = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
    timeZone = TimeZone.getTimeZone("UTC")
    isLenient = false
}

private fun parseDate(text: String): Long? = runCatching { dateFormat().parse(text)?.time }.getOrNull()

private fun formatDate(millis: Long): String = dateFormat().format(millis)
