package com.codesphere.sdk.internal

import com.codesphere.sdk.CodesphereLogger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.util.UUID

@Serializable
internal data class QueuedEvent(
    val name: String,
    val at: String,
    val props: JsonObject? = null,
)

@Serializable
internal data class QueuedSession(
    val id: String,
    @SerialName("started_at") val startedAt: String,
    @SerialName("duration_seconds") val durationSeconds: Int,
)

/**
 * Engagement since the last launch (docs/API.md → bootstrap): list reads, push taps and promotion
 * views. It rides under the same `batch_id` as events, so a retried launch never counts it twice.
 * Unlike events it is not analytics: it is sent even when analytics is off.
 */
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

    /** What fits in one launch call (the server's caps), and the rest for the next one. */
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

/** Items sent under one `batch_id`. The id and its items never change until a 2xx (or a 413 split). */
@Serializable
internal data class Batch(
    val id: String,
    val events: List<QueuedEvent> = emptyList(),
    val sessions: List<QueuedSession> = emptyList(),
    val engagement: Engagement = Engagement(),
)

@Serializable
internal data class QueueState(
    val pendingEvents: List<QueuedEvent> = emptyList(),
    val pendingSessions: List<QueuedSession> = emptyList(),
    val pendingEngagement: Engagement = Engagement(),
    val batch: Batch? = null,
)

/** What the launch call needs from the queue. */
internal interface LaunchQueue {
    /** `batch_id`, `events`, `sessions` to add to the body, or nothing when the queue is empty. */
    fun prepare(): JsonObject

    /** The batch reached the server (any 2xx): forget it. */
    fun delivered()

    /**
     * 413: split the batch, or drop it when it is a single item. True when the queue changed and the
     * call should be sent again; false when there was no batch (the body is too large for another reason).
     */
    fun tooLarge(): Boolean
}

/**
 * The analytics queue on disk (docs/API.md → bootstrap). Events and finished sessions wait here and
 * ride on the next `/bootstrap` under a stable `batch_id`, so a retried launch never records twice.
 *
 * - at most [MAX_EVENTS_PER_BATCH] events and [MAX_SESSIONS_PER_BATCH] sessions per launch;
 * - at most [MAX_PENDING_EVENTS] events kept, oldest dropped first;
 * - events older than 7 days are dropped (the server would drop them too);
 * - writes are debounced; [flush] writes now (call it when the app goes to the background).
 */
internal class AnalyticsQueue(
    private val store: PayloadStore,
    private val scope: CoroutineScope,
    private val now: () -> Long,
    private val logger: CodesphereLogger,
    private val newId: () -> String = { UUID.randomUUID().toString() },
    private val writeDelayMillis: Long = 500,
) : LaunchQueue {
    private val lock = Any()
    private var state: QueueState = load()
    private var pendingWrite: Job? = null
    private var dirty = false

    fun addEvent(event: QueuedEvent) = mutate {
        val events = (it.pendingEvents + event).let { list ->
            if (list.size > MAX_PENDING_EVENTS) {
                logger.log(CodesphereLogger.Level.WARN, "analytics queue full: oldest event dropped", null)
                list.drop(list.size - MAX_PENDING_EVENTS)
            } else {
                list
            }
        }
        it.copy(pendingEvents = events)
    }

    fun addSession(session: QueuedSession) = mutate {
        it.copy(pendingSessions = (it.pendingSessions + session).takeLast(MAX_PENDING_SESSIONS))
    }

    /** Notifications read in the in-app list. */
    fun addRead(ids: Collection<Long>) = mutateEngagement { e ->
        e.copy(read = (e.read + ids.filter { it > 0 }).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    /** "Mark all as read": supersedes single reads queued so far. */
    fun addReadAll() = mutateEngagement { e -> e.copy(readAll = true, read = emptyList()) }

    /** A push tapped (the server also marks it read). */
    fun addOpened(id: Long) = mutateEngagement { e ->
        if (id <= 0) e else e.copy(opened = (e.opened + id).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    fun addPromotionShown(id: Long) = mutateEngagement { e ->
        e.copy(promotionsShown = (e.promotionsShown + id).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    fun addPromotionDismissed(id: Long) = mutateEngagement { e ->
        e.copy(promotionsDismissed = (e.promotionsDismissed + id).distinct().takeLast(Engagement.MAX_PENDING_IDS))
    }

    /** Engagement the server does not know yet: waiting, or in a batch that has not had a 2xx. */
    fun unconfirmedEngagement(): Engagement = synchronized(lock) {
        (state.batch?.engagement ?: Engagement()) + state.pendingEngagement
    }

    override fun prepare(): JsonObject = synchronized(lock) {
        val batch = state.batch ?: newBatch() ?: return JsonObject(emptyMap())
        toJson(batch)
    }

    override fun delivered() = mutate { it.copy(batch = null) }

    override fun tooLarge(): Boolean = synchronized(lock) {
        val batch = state.batch ?: return false
        val total = batch.events.size + batch.sessions.size
        // Engagement is a few hundred ids at most: it is never the reason for a 413.
        if (total == 0) return false
        if (total == 1) {
            logger.log(CodesphereLogger.Level.WARN, "analytics item too large for one request: dropped", null)
            // Keep the engagement: it goes with the next batch.
            replace(state.copy(batch = null, pendingEngagement = batch.engagement + state.pendingEngagement))
            return true
        }
        // Keep the first half in a new batch (new id: the old one never reached the server's records);
        // the rest goes back to the front of the queue for the next launch.
        val keepEvents = batch.events.size / 2
        val keepSessions = if (batch.events.isEmpty()) batch.sessions.size / 2 else batch.sessions.size
        val kept = Batch(newId(), batch.events.take(keepEvents), batch.sessions.take(keepSessions), batch.engagement)
        replace(
            state.copy(
                batch = kept,
                pendingEvents = batch.events.drop(keepEvents) + state.pendingEvents,
                pendingSessions = batch.sessions.drop(keepSessions) + state.pendingSessions,
            ),
        )
        true
    }

    /** Count of events waiting, in a batch or not (tests, debugging). */
    val size: Int get() = synchronized(lock) { state.pendingEvents.size + (state.batch?.events?.size ?: 0) }

    internal fun snapshot(): QueueState = synchronized(lock) { state }

    fun clear() = mutate { QueueState() }

    /**
     * Analytics turned off: drops events and sessions, keeps engagement. A batch keeps its id: if the
     * server already has it, a resend is a no-op; if not, it records only what is left.
     */
    fun clearAnalytics() = mutate { s ->
        QueueState(
            pendingEngagement = s.pendingEngagement,
            batch = s.batch?.takeUnless { it.engagement.isEmpty }?.copy(events = emptyList(), sessions = emptyList()),
        )
    }

    /** Writes now if anything changed. */
    fun flush() {
        val toWrite = synchronized(lock) {
            pendingWrite?.cancel()
            pendingWrite = null
            if (!dirty) return
            dirty = false
            state
        }
        write(toWrite)
    }

    private fun newBatch(): Batch? {
        val cutoff = now() - MAX_EVENT_AGE_MILLIS
        val fresh = state.pendingEvents.filter { (Iso8601.parse(it.at) ?: Long.MAX_VALUE) >= cutoff }
        val freshSessions = state.pendingSessions.filter { (Iso8601.parse(it.startedAt) ?: Long.MAX_VALUE) >= cutoff }
        val (engagement, laterEngagement) = state.pendingEngagement.split()
        if (fresh.isEmpty() && freshSessions.isEmpty() && engagement.isEmpty) {
            if (state.pendingEvents.isNotEmpty() || state.pendingSessions.isNotEmpty()) replace(QueueState())
            return null
        }
        var batch = Batch(newId(), fresh.take(MAX_EVENTS_PER_BATCH), freshSessions.take(MAX_SESSIONS_PER_BATCH), engagement)
        // Stay well under the 256 KB body cap: halve until it fits.
        while (encodedSize(batch) > MAX_BATCH_BYTES && batch.events.size > 1) {
            batch = batch.copy(events = batch.events.take(batch.events.size / 2))
        }
        replace(
            QueueState(
                pendingEvents = fresh.drop(batch.events.size),
                pendingSessions = freshSessions.drop(batch.sessions.size),
                pendingEngagement = laterEngagement,
                batch = batch,
            ),
        )
        return batch
    }

    private fun toJson(batch: Batch): JsonObject = JsonObject(
        buildMap {
            put("batch_id", JsonPrimitive(batch.id))
            if (batch.events.isNotEmpty()) {
                put("events", JsonArray(batch.events.map { CodesphereJson.encodeToJsonElement(QueuedEvent.serializer(), it) }))
            }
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

    private fun encodedSize(batch: Batch): Int =
        CodesphereJson.encodeToString(JsonElement.serializer(), toJson(batch)).toByteArray().size

    private inline fun mutateEngagement(change: (Engagement) -> Engagement) =
        mutate { it.copy(pendingEngagement = change(it.pendingEngagement)) }

    private inline fun mutate(change: (QueueState) -> QueueState) {
        synchronized(lock) { replace(change(state)) }
    }

    /** Caller holds [lock]. */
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

    private fun load(): QueueState = runCatching {
        store.read()?.let { CodesphereJson.decodeFromString(QueueState.serializer(), it) }
    }.onFailure { logger.log(CodesphereLogger.Level.WARN, "analytics queue unreadable: starting empty", it) }
        .getOrNull() ?: QueueState()

    private fun write(value: QueueState) {
        runCatching { store.write(CodesphereJson.encodeToString(QueueState.serializer(), value)) }
            .onFailure { logger.log(CodesphereLogger.Level.WARN, "could not save the analytics queue", it) }
    }

    companion object {
        const val MAX_EVENTS_PER_BATCH: Int = 100
        const val MAX_SESSIONS_PER_BATCH: Int = 20
        const val MAX_PENDING_EVENTS: Int = 1_000
        const val MAX_PENDING_SESSIONS: Int = 100
        const val MAX_EVENT_AGE_MILLIS: Long = 7 * 24 * 60 * 60 * 1_000L
        const val MAX_BATCH_BYTES: Int = 200 * 1024
    }
}
