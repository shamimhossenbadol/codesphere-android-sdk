package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

@Serializable
internal data class QueuedSession(
    val id: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("duration_seconds") val durationSeconds: Int,
)

@Serializable
internal data class Engagement(
    val read: List<Long> = emptyList(),
    val readAll: Boolean = false,
    val opened: List<Long> = emptyList(),
    val promotionsShown: List<Long> = emptyList(),
    val promotionsDismissed: List<Long> = emptyList(),
) {
    val isEmpty: Boolean
        get() = read.isEmpty() && !readAll && opened.isEmpty() && promotionsShown.isEmpty() && promotionsDismissed.isEmpty()

    operator fun plus(other: Engagement) = Engagement(
        read = (read + other.read).distinct(),
        readAll = readAll || other.readAll,
        opened = (opened + other.opened).distinct(),
        promotionsShown = (promotionsShown + other.promotionsShown).distinct(),
        promotionsDismissed = (promotionsDismissed + other.promotionsDismissed).distinct(),
    )

    fun split(): Pair<Engagement, Engagement> = Engagement(
        read = read.take(MAX_READ),
        readAll = readAll,
        opened = opened.take(MAX_OPENED),
        promotionsShown = promotionsShown.take(MAX_PROMOTIONS),
        promotionsDismissed = promotionsDismissed.take(MAX_PROMOTIONS),
    ) to Engagement(
        read = read.drop(MAX_READ),
        opened = opened.drop(MAX_OPENED),
        promotionsShown = promotionsShown.drop(MAX_PROMOTIONS),
        promotionsDismissed = promotionsDismissed.drop(MAX_PROMOTIONS),
    )

    companion object {
        const val MAX_READ: Int = 200
        const val MAX_OPENED: Int = 50
        const val MAX_PROMOTIONS: Int = 20
        const val MAX_PENDING_IDS: Int = 1_000
    }
}

@Serializable
internal data class Batch(
    val id: String,
    val sessions: List<QueuedSession> = emptyList(),
    val engagement: Engagement = Engagement(),
) {
    val isEmpty: Boolean get() = sessions.isEmpty() && engagement.isEmpty
}

@Serializable
internal data class QueueState(
    val pendingSessions: List<QueuedSession> = emptyList(),
    val pendingEngagement: Engagement = Engagement(),
    val batch: Batch? = null,
)

internal interface LaunchQueue {
    fun prepare(): JsonObject
    fun delivered()
}

internal class EngagementQueue(
    private val store: PayloadStore,
    private val scope: CoroutineScope,
    private val logger: CodesphereLogger,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val writeDelayMillis: Long = 500,
) : LaunchQueue {
    private val lock = Any()
    private var state: QueueState = QueueState()
    private var loaded = false
    private val replay = mutableListOf<(QueueState) -> QueueState>()
    private var pendingWrite: Job? = null
    private var dirty = false

    fun addSession(session: QueuedSession) = mutate {
        it.copy(pendingSessions = (it.pendingSessions + session).takeLast(MAX_PENDING_SESSIONS))
    }

    fun clearSessions() = mutate { s ->
        QueueState(
            pendingEngagement = s.pendingEngagement,
            batch = s.batch?.copy(sessions = emptyList())?.takeUnless { it.isEmpty },
        )
    }

    fun addRead(ids: Collection<Long>) = mutateEngagement { e ->
        e.copy(read = (e.read + ids.filter { it > 0 }).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    fun addReadAll() = mutateEngagement { e -> e.copy(readAll = true, read = emptyList()) }

    fun addOpened(id: Long) = mutateEngagement { e ->
        if (id <= 0) e else e.copy(opened = (e.opened + id).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    fun addPromotionShown(id: Long) = mutateEngagement { e ->
        e.copy(promotionsShown = (e.promotionsShown + id).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    fun addPromotionDismissed(id: Long) = mutateEngagement { e ->
        e.copy(promotionsDismissed = (e.promotionsDismissed + id).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    fun unconfirmedEngagement(): Engagement = synchronized(lock) {
        (state.batch?.engagement ?: Engagement()) + state.pendingEngagement
    }

    override fun prepare(): JsonObject = synchronized(lock) {
        load()
        val batch = state.batch ?: newBatch() ?: return JsonObject(emptyMap())
        toJson(batch)
    }

    override fun delivered() {
        load()
        mutate { it.copy(batch = null) }
    }

    fun flush() {
        val toWrite = synchronized(lock) {
            load()
            pendingWrite?.cancel()
            pendingWrite = null
            if (!dirty) return
            dirty = false
            state
        }
        write(toWrite)
    }

    private fun newBatch(): Batch? {
        val (engagement, later) = state.pendingEngagement.split()
        val batch = Batch(newId(), state.pendingSessions.take(MAX_SESSIONS_PER_BATCH), engagement)
        if (batch.isEmpty) return null
        replace(QueueState(state.pendingSessions.drop(MAX_SESSIONS_PER_BATCH), later, batch))
        return batch
    }

    private fun toJson(batch: Batch): JsonObject = JsonObject(
        buildMap {
            put("batch_id", JsonPrimitive(batch.id))
            if (batch.sessions.isNotEmpty()) {
                put("sessions", JsonArray(batch.sessions.map { CodesphereJson.encodeToJsonElement(QueuedSession.serializer(), it) }))
            }
            val e = batch.engagement
            fun ids(key: String, list: List<Long>) {
                if (list.isNotEmpty()) put(key, JsonArray(list.map { JsonPrimitive(it) }))
            }
            if (e.readAll) put("notifications_read_all", JsonPrimitive(true)) else ids("notifications_read", e.read)
            ids("notifications_opened", e.opened)
            ids("promotions_shown", e.promotionsShown)
            ids("promotions_dismissed", e.promotionsDismissed)
        },
    )

    private fun mutateEngagement(change: (Engagement) -> Engagement) =
        mutate { it.copy(pendingEngagement = change(it.pendingEngagement)) }

    private fun mutate(change: (QueueState) -> QueueState) {
        synchronized(lock) {
            if (!loaded) replay += change
            replace(change(state))
        }
    }

    fun load() {
        synchronized(lock) {
            if (loaded) return
            var next = read()
            for (change in replay) next = change(next)
            val changed = replay.isNotEmpty()
            replay.clear()
            loaded = true
            state = next
            if (changed) dirty = true
        }
    }

    private fun replace(next: QueueState) {
        if (next == state) return
        state = next
        dirty = true
        if (pendingWrite?.isActive != true) {
            pendingWrite = scope.launch {
                delay(writeDelayMillis)
                flush()
            }
        }
    }

    private fun read(): QueueState = runCatching {
        store.read()?.let { CodesphereJson.decodeFromString(QueueState.serializer(), it) }
    }.onFailure { logger.log(CodesphereLogger.Level.WARN, "saved reports unreadable: starting empty", it) }
        .getOrNull()
        ?.let { saved -> saved.copy(batch = saved.batch?.takeUnless { it.isEmpty }) }
        ?: QueueState()

    private fun write(value: QueueState) {
        runCatching { store.write(CodesphereJson.encodeToString(QueueState.serializer(), value)) }
            .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not save the reports", it) }
    }

    internal companion object {
        const val MAX_SESSIONS_PER_BATCH: Int = 20
        const val MAX_PENDING_SESSIONS: Int = 100
    }
}
