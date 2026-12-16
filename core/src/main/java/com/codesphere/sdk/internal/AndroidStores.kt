package com.codesphere.sdk.internal

import android.content.Context
import androidx.core.util.AtomicFile
import com.codesphere.sdk.CodesphereLogger
import java.io.File
import java.io.IOException
import java.util.Properties

internal interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}

internal interface PayloadStore {
    fun read(): String?
    fun write(json: String)
}

internal class SdkFiles(context: Context) {
    private val app = context.applicationContext

    private val dir: File by lazy { File(app.noBackupFilesDir, "codesphere").apply { mkdirs() } }

    fun file(name: String): Lazy<AtomicFile> = lazy { AtomicFile(File(dir, name)) }
}

internal class FileKeyValueStore(
    private val file: Lazy<AtomicFile>,
    private val logger: CodesphereLogger,
    private val writer: (Runnable) -> Unit,
) : KeyValueStore {
    private val lock = Any()
    private var cache: Properties? = null
    private var writeQueued = false

    fun warm() {
        synchronized(lock) { load() }
    }

    override fun getString(key: String): String? = synchronized(lock) { load().getProperty(key) }

    override fun putString(key: String, value: String?) {
        synchronized(lock) {
            val props = load()
            if (props.getProperty(key) == value) return
            if (value == null) props.remove(key) else props.setProperty(key, value)
            if (writeQueued) return
            writeQueued = true
        }
        try {
            writer(Runnable { flush() })
        } catch (e: RuntimeException) {
            synchronized(lock) { writeQueued = false }
            logger.log(CodesphereLogger.Level.WARN, "could not schedule a state write", e)
        }
    }

    fun flush() {
        val snapshot = synchronized(lock) {
            writeQueued = false
            Properties().apply { putAll(load()) }
        }
        try {
            val target = file.value
            val out = target.startWrite()
            try {
                snapshot.store(out, null)
                target.finishWrite(out)
            } catch (e: IOException) {
                target.failWrite(out)
                throw e
            }
        } catch (e: IOException) {
            logger.log(CodesphereLogger.Level.WARN, "could not save the SDK state (disk full?)", e)
        }
    }

    private fun load(): Properties = cache ?: Properties().also { props ->
        try {
            file.value.openRead().use { props.load(it) }
        } catch (_: IOException) {
        } catch (e: IllegalArgumentException) {
            logger.log(CodesphereLogger.Level.WARN, "SDK state file unreadable: starting empty", e)
        }
        cache = props
    }
}

internal class FilePayloadStore(private val file: Lazy<AtomicFile>) : PayloadStore {
    override fun read(): String? = try {
        String(file.value.readFully(), Charsets.UTF_8)
    } catch (_: IOException) {
        null
    }

    override fun write(json: String) {
        val target = file.value
        val out = target.startWrite()
        try {
            out.write(json.toByteArray(Charsets.UTF_8))
            target.finishWrite(out)
        } catch (e: IOException) {
            target.failWrite(out)
            throw e
        }
    }
}

internal class MemoryKeyValueStore : KeyValueStore {
    private val values = java.util.concurrent.ConcurrentHashMap<String, String>()

    override fun getString(key: String): String? = values[key]

    override fun putString(key: String, value: String?) {
        if (value == null) values.remove(key) else values[key] = value
    }
}

internal class MemoryPayloadStore : PayloadStore {
    @Volatile
    private var json: String? = null

    override fun read(): String? = json

    override fun write(json: String) {
        this.json = json
    }
}
