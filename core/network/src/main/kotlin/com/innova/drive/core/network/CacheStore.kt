package com.innova.drive.core.network

import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A cached payload and when it was stored (epoch millis). */
data class CacheEntry<T>(val value: T, val savedAtMillis: Long) {
    fun ageMillis(nowMillis: Long): Long = nowMillis - savedAtMillis
    fun isFresh(nowMillis: Long, ttlMillis: Long): Boolean = ageMillis(nowMillis) in 0 until ttlMillis
}

/**
 * "Last good result" store used by every network repository: a small file cache of JSON payloads with a
 * timestamp, plus an in-memory layer. Survives process death so the UI can show stale data offline
 * (labelled as cached). Never stores secrets.
 */
class CacheStore(
    private val directory: File,
    private val json: Json,
    private val io: CoroutineDispatcher = Dispatchers.IO,
    private val maxMemoryEntries: Int = 128,
    /** Runs background refreshes; they outlive the screen that asked, so the answer still lands in the cache. */
    private val refreshScope: CoroutineScope = CoroutineScope(SupervisorJob() + io),
) {
    @Serializable
    private class Envelope(val savedAt: Long, val payload: String)

    private val mutex = Mutex()
    private val memory = object : LinkedHashMap<String, Envelope>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Envelope>?): Boolean = size > maxMemoryEntries
    }

    suspend fun <T> read(key: String, serializer: KSerializer<T>): CacheEntry<T>? {
        val envelope = mutex.withLock { memory[key] } ?: withContext(io) { readFile(key) }?.also { env ->
            mutex.withLock { memory[key] = env }
        } ?: return null
        return runCatching { CacheEntry(json.decodeFromString(serializer, envelope.payload), envelope.savedAt) }.getOrNull()
    }

    suspend fun <T> write(key: String, value: T, serializer: KSerializer<T>, savedAtMillis: Long) {
        val envelope = Envelope(savedAtMillis, json.encodeToString(serializer, value))
        mutex.withLock { memory[key] = envelope }
        withContext(io) {
            runCatching {
                directory.mkdirs()
                val target = fileFor(key)
                val tmp = File(directory, target.name + ".tmp")
                tmp.writeText(json.encodeToString(Envelope.serializer(), envelope))
                if (!tmp.renameTo(target)) {
                    target.delete()
                    tmp.renameTo(target)
                }
            }
        }
    }

    private val refreshing = HashMap<String, Deferred<Any?>>()

    /**
     * Runs [block] (fetch + [write]) at most once at a time per [key]: callers arriving while it runs share the same
     * result instead of sending a duplicate request. The work runs in the store's background scope, so it completes
     * (and fills the cache) even when the caller stops waiting.
     */
    @Suppress("UNCHECKED_CAST")
    fun <T> refresh(key: String, block: suspend () -> T): Deferred<T> = synchronized(refreshing) {
        refreshing[key]?.let { return@synchronized it as Deferred<T> }
        val job = refreshScope.async(start = CoroutineStart.LAZY) { block() }
        refreshing[key] = job as Deferred<Any?>
        job.invokeOnCompletion { synchronized(refreshing) { if (refreshing[key] === job) refreshing.remove(key) } }
        job.start()
        job
    }

    /** Whether a refresh for [key] is running (tests/diagnostics). */
    fun isRefreshing(key: String): Boolean = synchronized(refreshing) { refreshing.containsKey(key) }

    suspend fun remove(key: String) {
        mutex.withLock { memory.remove(key) }
        withContext(io) { runCatching { fileFor(key).delete() } }
    }

    suspend fun clear() {
        mutex.withLock { memory.clear() }
        withContext(io) { runCatching { directory.listFiles()?.forEach { it.delete() } } }
    }

    private fun readFile(key: String): Envelope? = runCatching {
        val f = fileFor(key)
        if (!f.exists()) null else json.decodeFromString(Envelope.serializer(), f.readText())
    }.getOrNull()

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
        val name = digest.take(16).joinToString("") { "%02x".format(it) }
        return File(directory, "$name.json")
    }
}
