package com.codesphere.sdk.push

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** One item of the app's in-app notification list (`GET /notifications`). */
@Serializable
public data class NotificationItem(
    val id: Long,
    val title: String,
    val body: String = "",
    @SerialName("image_url") val imageUrl: String? = null,
    @SerialName("deep_link") val deepLink: String? = null,
    /** ISO 8601 UTC time it was sent. */
    @SerialName("sent_at") val sentAt: String? = null,
    /** Read on the server or on this phone (reads are reported with the next launch). */
    val read: Boolean = false,
)

/** A page of the list, newest first. Pass [nextBefore] to get the next page; `null` means no more. */
@Serializable
public data class NotificationPage(
    val items: List<NotificationItem> = emptyList(),
    /** Unread count, reads made on this phone included. */
    val unread: Int = 0,
    @SerialName("next_before") val nextBefore: Long? = null,
)
