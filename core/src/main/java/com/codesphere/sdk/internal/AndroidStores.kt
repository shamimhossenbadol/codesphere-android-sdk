package com.codesphere.sdk.internal

import android.content.Context
import androidx.core.util.AtomicFile
import java.io.File
import java.util.Properties

/**
 * Everything the SDK keeps lives in `noBackupFilesDir/codesphere`: excluded from Auto Backup, so a
 * restored phone or a reinstall never reuses this install's id, token or queue.
 */
internal class SdkFiles(context: Context) {
    val dir: File = File(context.applicationContext.noBackupFilesDir, "codesphere").apply { mkdirs() }

    fun file(name: String): AtomicFile = AtomicFile(File(dir, name))
}

/** Small key-value file, written atomically. */
internal class FileKeyValueStore(private val file: AtomicFile) : KeyValueStore {
    private val lock = Any()
    private var cache: Properties? = null

    override fun getString(key: String): String? = synchronized(lock) { load().getProperty(key) }

    override fun putString(key: String, value: String?) {
        synchronized(lock) {
            val props = load()
            if (props.getProperty(key) == value) return
            if (value == null) props.remove(key) else props.setProperty(key, value)
            val out = file.startWrite()
            try {
                props.store(out, null)
                file.finishWrite(out)
            } catch (e: Exception) {
                file.failWrite(out)
                throw e
            }
        }
    }

    private fun load(): Properties = cache ?: Properties().also { props ->
        try {
            file.openRead().use { props.load(it) }
        } catch (_: java.io.IOException) {
            // First run: no file yet.
        }
        cache = props
    }
}

internal class FilePayloadStore(private val file: AtomicFile) : PayloadStore {
    override fun read(): String? = runCatching { String(file.readFully(), Charsets.UTF_8) }.getOrNull()

    override fun write(json: String) {
        val out = file.startWrite()
        try {
            out.write(json.toByteArray(Charsets.UTF_8))
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
    }
}
