package com.codesphere.sdk.internal

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/**
 * Checks an event against the console's rules before it is queued (docs/API.md → bootstrap), so a bad
 * call fails here with a clear reason instead of being dropped silently on the server.
 */
internal object EventFactory {
    private val NAME = Regex("^[a-z][a-z0-9_]{0,59}$")
    private val PROP_KEY = Regex("^[a-z][a-z0-9_]{0,39}$")
    const val MAX_PROPS: Int = 20
    const val MAX_STRING: Int = 200
    const val MAX_PROPS_JSON: Int = 2_000

    sealed interface Result {
        data class Ok(val event: QueuedEvent) : Result
        data class Invalid(val reason: String) : Result
    }

    fun create(name: String, props: Map<String, Any?>, atMillis: Long): Result {
        if (!NAME.matches(name)) {
            return Result.Invalid("event name \"$name\" must be snake_case: a–z first, then a–z, 0–9 or _, up to 60 characters")
        }
        val values = props.filterValues { it != null }
        if (values.size > MAX_PROPS) return Result.Invalid("event \"$name\" has ${values.size} props; the limit is $MAX_PROPS")
        val json = LinkedHashMap<String, JsonElement>()
        for ((key, value) in values) {
            if (!PROP_KEY.matches(key)) {
                return Result.Invalid("prop \"$key\" of \"$name\" must be snake_case, up to 40 characters")
            }
            json[key] = when (value) {
                is String -> if (value.length <= MAX_STRING) {
                    JsonPrimitive(value)
                } else {
                    return Result.Invalid("prop \"$key\" of \"$name\" is longer than $MAX_STRING characters")
                }
                is Boolean -> JsonPrimitive(value)
                is Double -> if (value.isFinite()) JsonPrimitive(value) else return Result.Invalid("prop \"$key\" is not a finite number")
                is Float -> if (value.isFinite()) JsonPrimitive(value) else return Result.Invalid("prop \"$key\" is not a finite number")
                is Number -> JsonPrimitive(value)
                is Enum<*> -> JsonPrimitive(value.name.lowercase())
                else -> return Result.Invalid("prop \"$key\" of \"$name\" must be a string, number or boolean")
            }
        }
        val propsJson = if (json.isEmpty()) null else JsonObject(json)
        if (propsJson != null && propsJson.toString().length > MAX_PROPS_JSON) {
            return Result.Invalid("props of \"$name\" are over $MAX_PROPS_JSON characters as JSON")
        }
        return Result.Ok(QueuedEvent(name, Iso8601.format(atMillis), propsJson))
    }
}
