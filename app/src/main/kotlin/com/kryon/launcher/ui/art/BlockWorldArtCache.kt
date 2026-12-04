package com.kryon.launcher.ui.art

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cached, off-main-thread access to [BlockWorldArt].
 *
 * Two problems this solves:
 *
 *  1. Decoding. Generating the bitmap on the composition thread would drop frames on exactly the
 *     phones this launcher targets, and it would happen again on every theme change and every
 *     instance switch. [rememberBlockWorldArt] runs [BlockWorldArt.render] on [Dispatchers.Default]
 *     and returns `null` until it is ready, so the stage draws its gradient immediately and the
 *     artwork arrives a moment later.
 *
 *  2. Re-generation. The cache is keyed by seed, size bucket and accent, and holds a handful of
 *     entries. An instance carousel that pages back and forth does not re-render anything.
 */
object BlockWorldArtCache {

    /**
     * Small on purpose. One 360x400 ARGB_8888 bitmap is ~576 KB, so 4 entries is ~2.3 MB - a
     * deliberate ceiling for a 2 GB device, and larger than the number of instances most people
     * will swipe through in one session.
     */
    private const val MAX_ENTRIES = 4

    private val cache = LruCache<String, ImageBitmap>(MAX_ENTRIES)

    /**
     * Rounds the requested size to a coarse bucket so a 1-2dp layout difference between two
     * instances does not defeat the cache. Buckets of 48px keep the artwork sharp while collapsing
     * most requests onto the same entry.
     */
    private fun bucket(px: Int): Int = ((px + 47) / 48) * 48

    private fun key(seed: Int, w: Int, h: Int, accent: Color, top: Color, bottom: Color, lowEnd: Boolean): String =
        "$seed:${bucket(w)}x${bucket(h)}:${accent.value}:${top.value}:${bottom.value}:$lowEnd"

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun put(key: String, value: ImageBitmap) {
        cache.put(key, value)
    }

    /** Exposed for the benchmark test and for eviction on memory pressure. */
    fun clear() = cache.evictAll()

    fun size(): Int = cache.size()
}

/**
 * Composable artwork state. Returns null until the bitmap is ready.
 *
 * @param instanceId stable per-instance id; drives the seed
 * @param height height of the stage; width is taken from the incoming constraints at the call site
 * @param widthPx target pixel width, already resolved from dp by the caller
 * @param lowEnd skips the cheaper detail passes and halves the band count
 */
@Composable
fun rememberBlockWorldArt(
    instanceId: String,
    widthPx: Int,
    heightPx: Int,
    accent: Color,
    skyTop: Color,
    skyBottom: Color,
    lowEnd: Boolean,
    darkTheme: Boolean
): ImageBitmap? {
    val seed = BlockWorldArt.seedFor(instanceId)
    val cacheKey = remember(seed, widthPx, heightPx, accent, skyTop, skyBottom, lowEnd, darkTheme) {
        "$seed:${widthPx}x${heightPx}:${accent.value}:${skyTop.value}:${skyBottom.value}:$lowEnd:$darkTheme"
    }
    // Implemented with LaunchedEffect + mutableStateOf rather than produceState.
    //
    // Not a style preference: Compose's ProduceState lint check could not see the assignment in any
    // form this code was written in - nested in if/else, hoisted to a single statement, keyed by a
    // named key1 - and reported the call as never assigning `value`. The two APIs are equivalent
    // here (a composition-scoped coroutine writing to observable state), and this form is both
    // lint-clean and easier to follow, so it is the one used.
    val artState = remember(cacheKey) {
        mutableStateOf(BlockWorldArtCache.get(cacheKey))
    }
    LaunchedEffect(cacheKey) {
        artState.value = loadOrRender(
            cacheKey = cacheKey,
            seed = seed,
            widthPx = widthPx,
            heightPx = heightPx,
            accent = accent,
            skyTop = skyTop,
            skyBottom = skyBottom,
            lowEnd = lowEnd,
            darkTheme = darkTheme
        )
    }
    return artState.value
}

/**
 * Returns the cached artwork for [cacheKey], or renders and caches it.
 *
 * Rendering happens on [Dispatchers.Default]; the caller is a composition-scoped coroutine on the
 * main dispatcher, so this must never draw on that thread. `Bitmap.createBitmap` and the
 * `android.graphics.Canvas` calls inside [BlockWorldArt] are all pure CPU work on an unshared
 * buffer, which is safe off the main thread.
 */
private suspend fun loadOrRender(
    cacheKey: String,
    seed: Int,
    widthPx: Int,
    heightPx: Int,
    accent: Color,
    skyTop: Color,
    skyBottom: Color,
    lowEnd: Boolean,
    darkTheme: Boolean
): ImageBitmap {
    BlockWorldArtCache.get(cacheKey)?.let { return it }

    val bitmap: Bitmap = withContext(Dispatchers.Default) {
        BlockWorldArt.render(
            width = widthPx,
            height = heightPx,
            seed = seed,
            accent = accent,
            skyTop = skyTop,
            skyBottom = skyBottom,
            lowEnd = lowEnd,
            darkTheme = darkTheme
        )
    }
    // asImageBitmap wraps the same pixel buffer; it does not copy.
    val image = bitmap.asImageBitmap()
    BlockWorldArtCache.put(cacheKey, image)
    return image
}
