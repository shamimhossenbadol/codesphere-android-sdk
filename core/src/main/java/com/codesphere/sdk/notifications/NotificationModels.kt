package com.codesphere.sdk.notifications

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import java.util.Objects

public class NotificationItem internal constructor(
    public val id: Long,
    public val title: String,
    public val body: String,
    public val imageUrl: String?,
    public val deepLink: String?,
    public val sentAt: String?,
    public val read: Boolean,
) {
    override fun equals(other: Any?): Boolean = other is NotificationItem &&
        id == other.id && title == other.title && body == other.body && imageUrl == other.imageUrl &&
        deepLink == other.deepLink && sentAt == other.sentAt && read == other.read

    override fun hashCode(): Int = Objects.hash(id, title, body, imageUrl, deepLink, sentAt, read)

    override fun toString(): String =
        "NotificationItem(id=$id, title=$title, body=$body, imageUrl=$imageUrl, deepLink=$deepLink, sentAt=$sentAt, read=$read)"

    internal fun asRead(): NotificationItem =
        if (read) this else NotificationItem(id, title, body, imageUrl, deepLink, sentAt, true)
}

public class NotificationPage internal constructor(
    public val items: List<NotificationItem>,
    public val unread: Int,
    public val nextBefore: Long?,
) {
    override fun equals(other: Any?): Boolean = other is NotificationPage &&
        items == other.items && unread == other.unread && nextBefore == other.nextBefore

    override fun hashCode(): Int = Objects.hash(items, unread, nextBefore)

    override fun toString(): String = "NotificationPage(items=$items, unread=$unread, nextBefore=$nextBefore)"
}

@Serializable
internal class WireNotificationItem(
    val id: Long,
    val title: String,
    val body: String? = null,
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("deep_link") val deepLink: String? = null,
    @SerialName("sent_at") val sentAt: String? = null,
    val read: Boolean = false,
) {
    fun toItem(): NotificationItem = NotificationItem(id, title, body.orEmpty(), imageUrl, deepLink, sentAt, read)
}

@Serializable
internal class WireNotificationPage(
    val items: JsonArray = JsonArray(emptyList()),
    val unread: Int = 0,
    @SerialName("next_before") val nextBefore: Long? = null,
) {
    fun decodeItems(decode: (JsonElement) -> WireNotificationItem?): List<NotificationItem> =
        items.mapNotNull { decode(it)?.toItem() }
}
