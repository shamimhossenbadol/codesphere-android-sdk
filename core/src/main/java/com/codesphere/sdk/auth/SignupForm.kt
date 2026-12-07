package com.codesphere.sdk.auth

import com.codesphere.sdk.api.ApiError
import com.codesphere.sdk.launch.FieldType
import com.codesphere.sdk.launch.SignupField
import java.util.Calendar
import java.util.TimeZone

/** Why a sign-up field value is not accepted. Show your own text for each. */
public enum class FieldProblem {
    REQUIRED,
    TOO_SHORT,
    TOO_LONG,
    NOT_A_NUMBER,
    TOO_SMALL,
    TOO_LARGE,
    INVALID_DATE,
    INVALID_PHONE,
    NOT_AN_OPTION,
    NOT_TRUE_OR_FALSE,
}

/**
 * Checks sign-up field values with the console's own rules, so a form can show errors as the person
 * types. Values: `String` for text, date (`YYYY-MM-DD`), phone and choice; `Number` or numeric
 * `String` for number; `Boolean` for boolean. Blank or `null` counts as empty.
 */
public object SignupForm {
    private const val TEXT_MAX = 500
    private val PHONE = Regex("^\\+?[0-9][0-9 ()-]{5,19}$")
    private val DATE = Regex("^(\\d{4})-(\\d{2})-(\\d{2})$")

    /**
     * Problems by field key; empty means the form can be sent.
     * @param partial only the given keys are checked (profile edits); otherwise every required field must be filled.
     */
    public fun validate(
        fields: List<SignupField>,
        values: Map<String, Any?>,
        partial: Boolean = false,
    ): Map<String, FieldProblem> = buildMap {
        for (field in fields) {
            val given = values.containsKey(field.key)
            val value = values[field.key]
            if (isEmpty(value)) {
                if (field.required && (!partial || given)) put(field.key, FieldProblem.REQUIRED)
                continue
            }
            check(field, value)?.let { put(field.key, it) }
        }
    }

    /** The problem with one value, or `null` when it is fine. Empty values are not checked here. */
    public fun check(field: SignupField, value: Any?): FieldProblem? = when (field.type) {
        FieldType.TEXT -> {
            val text = (value as? String)?.trim()
            val min = field.min?.toInt() ?: if (field.required) 1 else 0
            val max = minOf(field.max?.toInt() ?: TEXT_MAX, TEXT_MAX)
            when {
                text == null -> FieldProblem.TOO_SHORT
                text.length < min -> FieldProblem.TOO_SHORT
                text.length > max -> FieldProblem.TOO_LONG
                else -> null
            }
        }
        FieldType.NUMBER -> {
            val n = when (value) {
                is Number -> value.toDouble()
                is String -> value.trim().toDoubleOrNull()
                else -> null
            }
            when {
                n == null || !n.isFinite() -> FieldProblem.NOT_A_NUMBER
                field.min != null && n < field.min -> FieldProblem.TOO_SMALL
                field.max != null && n > field.max -> FieldProblem.TOO_LARGE
                else -> null
            }
        }
        FieldType.DATE -> if (value is String && isRealDate(value)) null else FieldProblem.INVALID_DATE
        FieldType.PHONE -> if (value is String && PHONE.matches(value.trim())) null else FieldProblem.INVALID_PHONE
        FieldType.CHOICE -> if (value is String && value in field.options) null else FieldProblem.NOT_AN_OPTION
        FieldType.BOOLEAN -> if (value is Boolean) null else FieldProblem.NOT_TRUE_OR_FALSE
    }

    private fun isEmpty(value: Any?) = value == null || (value is String && value.isBlank())

    private fun isRealDate(text: String): Boolean {
        val m = DATE.matchEntire(text) ?: return false
        val (y, mo, d) = m.destructured
        return runCatching {
            Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                isLenient = false
                clear()
                set(y.toInt(), mo.toInt() - 1, d.toInt())
                timeInMillis // throws when the date does not exist
            }
        }.isSuccess
    }
}

/**
 * Field errors the server returned for profile fields (`profile.<key>`), keyed by the plain field key.
 * Use with [com.codesphere.sdk.api.ErrorCode.VALIDATION_FAILED] and `PROFILE_INCOMPLETE`.
 */
public val ApiError.profileErrors: Map<String, String>
    get() = details.entries
        .filter { it.key.startsWith("profile.") }
        .associate { it.key.removePrefix("profile.") to (it.value.firstOrNull() ?: "") }
