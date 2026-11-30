package dev.hyprdroid.launcher.data

/**
 * Identity of one decoded icon. Density and pixel size belong to the key so a density or display
 * size change never reuses a bitmap that belongs to another configuration. The catalogue only
 * [variant] names the theme rendering (shape and monochrome style), so a theme change re-renders
 * every icon once and [CatalogIconCache.retain] drops the previous variant. The catalogue only
 * queries `Process.myUserHandle()`, so a profile switch cannot reuse icons either: it either
 * restarts the process or asks the launcher for another user's activities, which never match.
 */
internal data class IconKey(val componentId: String, val densityDpi: Int, val sizePx: Int, val variant: String = IconRender.SYSTEM.variant)

/**
 * Independent version parts of one icon: the public shortcut change and the package update time.
 * Both are compared as separate parts, never merged with each other.
 */
internal data class IconStamp(val shortcutChanged: Long = 0, val packageUpdated: Long? = null)

/**
 * In-memory icon store limited by decoded bytes. Values are never recycled: Compose may still draw
 * the previous catalogue while the next one is being built.
 */
internal class CatalogIconCache<T : Any>(private val maxBytes: Long) {
    internal data class Entry<T>(val value: T, val stamp: IconStamp, val bytes: Int)

    private val entries = LinkedHashMap<IconKey, Entry<T>>()
    private var bytes = 0

    @Synchronized fun get(key: IconKey, stamp: IconStamp): T? = entries[key]?.takeIf { it.stamp == stamp }?.value

    @Synchronized fun put(key: IconKey, stamp: IconStamp, valueBytes: Int, value: T) {
        entries.remove(key)?.let { bytes -= it.bytes }
        entries[key] = Entry(value, stamp, valueBytes)
        bytes += valueBytes
    }

    /**
     * Keeps only the keys that the current catalogue still uses, then drops the oldest entries until
     * the byte budget is met. Dropped icons are decoded again on the next load instead of growing
     * the cache without a bound.
     */
    @Synchronized fun retain(keys: Set<IconKey>): Int {
        entries.keys.filterNot { it in keys }.forEach { stale -> entries.remove(stale)?.let { bytes -= it.bytes } }
        val iterator = entries.entries.iterator()
        while (bytes > maxBytes && iterator.hasNext()) {
            bytes -= iterator.next().value.bytes
            iterator.remove()
        }
        return bytes
    }

    @get:Synchronized val sizeBytes: Int get() = bytes
    @get:Synchronized val size: Int get() = entries.size
}
