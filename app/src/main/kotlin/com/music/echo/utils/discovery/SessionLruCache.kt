package iad1tya.echo.music.utils.discovery

/**
 * A small least-recently-used map for the discovery session caches (owner 2026-12-03, after an OutOfMemoryError: they were unbounded
 * for the whole process): at most [capacity] entries, the least recently read or written dropped first, and [clear] under memory
 * pressure. Every value is a network answer read again on demand, so dropping one costs a request, never data. Thread-safe.
 */
internal class SessionLruCache<K : Any, V : Any>(private val capacity: Int) {

    private val map = object : LinkedHashMap<K, V>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<K, V>?): Boolean = size > capacity
    }

    @Synchronized
    operator fun get(key: K): V? = map[key]

    @Synchronized
    operator fun set(key: K, value: V) {
        map[key] = value
    }

    @Synchronized
    fun clear() = map.clear()
}
