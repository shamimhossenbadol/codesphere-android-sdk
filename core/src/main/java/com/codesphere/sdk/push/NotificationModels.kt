package com.codesphere.sdk.push

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
public data class NotificationItem(
    val id: Long,
    val title: String,
    val body: String = "",
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("deep_link") val deepLink: String? = null,
    @SerialName("sent_at") val sentAt: String? = null,
    val read: Boolean = false,
)

@Serializable
public data class NotificationPage(
    val items: List<NotificationItem> = emptyList(),
    val unread: Int = 0,
    @SerialName("next_before") val nextBefore: Long? = null,
)
