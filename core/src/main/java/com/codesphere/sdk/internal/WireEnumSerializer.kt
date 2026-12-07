package com.codesphere.sdk.internal

import kotlinx.serialization.KSerializer
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Enum by wire string; an unknown value becomes [fallback] instead of failing (ADR-027). */
internal open class WireEnumSerializer<E : Enum<E>>(
    name: String,
    values: List<E>,
    private val wire: (E) -> String,
    private val fallback: E,
) : KSerializer<E> {
    private val byWire = values.associateBy(wire)

    override val descriptor: SerialDescriptor =
        PrimitiveSerialDescriptor("com.codesphere.sdk.$name", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: E) = encoder.encodeString(wire(value))

    override fun deserialize(decoder: Decoder): E = byWire[decoder.decodeString()] ?: fallback
}
