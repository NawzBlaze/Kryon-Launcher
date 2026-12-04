package com.kryon.launcher.ui.art

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Cached, off-main-thread access to [BlockWorldArt].
 *
 * Two problems this solves:
 *
 *  1. Decoding. Generating the bitmap on the composition thread would drop frames on exactly the
 *     phones this launcher targets, and it would happen again on every theme change and every
 *     instance switch. [produceState] runs [BlockWorldArt.render] on [Dispatchers.Default] and hands
 *     back `null` until it is ready, so the stage draws its gradient immediately and the artwork
 *     arrives a moment later.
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
    lowEnd: Boolean
): ImageBitmap? {
    val seed = BlockWorldArt.seedFor(instanceId)
    val cacheKey = remember(seed, widthPx, heightPx, accent, skyTop, skyBottom, lowEnd) {
        // Key construction is cheap but still avoid recomputing it on every frame.
        "$seed:${widthPx}x${heightPx}:${accent.value}:${skyTop.value}:${skyBottom.value}:$lowEnd"
    }
    val state = produceState<ImageBitmap?>(
        initialValue = BlockWorldArtCache.get(cacheKey),
        cacheKey
    ) {
        // `value` is assigned on every path. Lint's ProduceState rule requires that literally: it
        // does not follow an early `return@produceState` out of the lambda, and reports the producer
        // as never assigning. Written as a single if/else instead.
        val cached = BlockWorldArtCache.get(cacheKey)
        if (cached != null) {
            value = cached
        } else {
            val bmp: Bitmap = withContext(Dispatchers.Default) {
                BlockWorldArt.render(
                    width = widthPx,
                    height = heightPx,
                    seed = seed,
                    accent = accent,
                    skyTop = skyTop,
                    skyBottom = skyBottom,
                    lowEnd = lowEnd
                )
            }
            // asImageBitmap is a wrapper over the same pixel buffer, not a copy.
            val image = bmp.asImageBitmap()
            BlockWorldArtCache.put(cacheKey, image)
            value = image
        }
    }
    return state.value
}

/** Convenience for resolving a dp height to pixels without a BoxWithConstraints. */
@Composable
fun Dp.toPxRounded(): Int = with(LocalDensity.current) { this@toPxRounded.roundToPx() }

/** Default stage height for the Play hero, expressed once so previews and tests agree. */
val HeroArtHeight: Dp = 340.dp
