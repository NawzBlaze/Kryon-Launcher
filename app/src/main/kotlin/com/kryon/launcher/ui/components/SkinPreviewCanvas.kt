package com.kryon.launcher.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.model.SkinModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.roundToInt

private object SkinBitmapCache {
    private val cache = LruCache<String, ImageBitmap>(24)

    fun get(key: String): ImageBitmap? = synchronized(cache) { cache.get(key) }

    fun put(key: String, bitmap: ImageBitmap) {
        synchronized(cache) { cache.put(key, bitmap) }
    }
}

@Composable
private fun rememberSkinBitmap(localFilePath: String?): ImageBitmap? {
    val initial = localFilePath?.takeIf { it.isNotBlank() }?.let { SkinBitmapCache.get(it) }
    val bitmap by produceState<ImageBitmap?>(initialValue = initial, key1 = localFilePath) {
        if (localFilePath.isNullOrBlank()) {
            value = null
            return@produceState
        }
        SkinBitmapCache.get(localFilePath)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(localFilePath)
                if (file.isFile) {
                    BitmapFactory.decodeFile(file.absolutePath)?.asImageBitmap()?.also {
                        SkinBitmapCache.put(localFilePath, it)
                    }
                } else null
            }.getOrNull()
        }
    }
    return bitmap
}

/**
 * Crisp pixel-art head avatar rendered on Compose Canvas with zero OpenGL overhead.
 */
@Composable
fun SkinHeadPreview(
    localFilePath: String?,
    size: Dp = 52.dp,
    modifier: Modifier = Modifier
) {
    val imageBitmap = rememberSkinBitmap(localFilePath)

    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap != null) {
            Canvas(modifier = Modifier.size(size)) {
                val dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt())
                drawImage(
                    image = imageBitmap,
                    srcOffset = IntOffset(8, 8),
                    srcSize = IntSize(8, 8),
                    dstOffset = IntOffset.Zero,
                    dstSize = dstSize,
                    filterQuality = FilterQuality.None
                )
                if (imageBitmap.width >= 48 && imageBitmap.height >= 16) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset(40, 8),
                        srcSize = IntSize(8, 8),
                        dstOffset = IntOffset.Zero,
                        dstSize = dstSize,
                        filterQuality = FilterQuality.None
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = "Default Avatar",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(size * 0.56f)
            )
        }
    }
}

/**
 * Full-body Minecraft front character renderer (Head + Torso + Arms + Legs + Overlays)
 * using pure Compose Canvas pixel sampling—zero 3D lag even on 2 GB RAM devices.
 */
@Composable
fun SkinFullBodyPreview(
    localFilePath: String?,
    model: SkinModel = SkinModel.CLASSIC,
    height: Dp = 160.dp,
    modifier: Modifier = Modifier
) {
    val imageBitmap = rememberSkinBitmap(localFilePath)
    val aspectWidth = height * 0.55f

    Box(
        modifier = modifier
            .width(aspectWidth)
            .height(height),
        contentAlignment = Alignment.Center
    ) {
        if (imageBitmap == null) {
            Icon(
                imageVector = Icons.Default.Person,
                contentDescription = "Default Skin",
                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.7f),
                modifier = Modifier.size(height * 0.55f)
            )
        } else {
            Canvas(modifier = Modifier.width(aspectWidth).height(height)) {
                // 1 Minecraft pixel unit in canvas space (total height = 32 mc px)
                val px = size.height / 32f
                val armW = if (model == SkinModel.SLIM) 3 else 4
                val centerX = size.width / 2f

                fun blit(sx: Int, sy: Int, sw: Int, sh: Int, dx: Float, dy: Float, dw: Float, dh: Float) {
                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset(sx, sy),
                        srcSize = IntSize(sw, sh),
                        dstOffset = IntOffset(dx.roundToInt(), dy.roundToInt()),
                        dstSize = IntSize(dw.roundToInt().coerceAtLeast(1), dh.roundToInt().coerceAtLeast(1)),
                        filterQuality = FilterQuality.None
                    )
                }

                // Head (8x8)
                blit(8, 8, 8, 8, centerX - 4 * px, 0f, 8 * px, 8 * px)
                if (imageBitmap.width >= 48 && imageBitmap.height >= 16) {
                    blit(40, 8, 8, 8, centerX - 4 * px, 0f, 8 * px, 8 * px)
                }

                // Torso (8x12)
                blit(20, 20, 8, 12, centerX - 4 * px, 8 * px, 8 * px, 12 * px)
                if (imageBitmap.height >= 48) {
                    blit(20, 36, 8, 12, centerX - 4 * px, 8 * px, 8 * px, 12 * px)
                }

                // Right Arm (viewer's left)
                blit(44, 20, armW, 12, centerX - (4 + armW) * px, 8 * px, armW * px, 12 * px)
                if (imageBitmap.height >= 48) {
                    blit(44, 36, armW, 12, centerX - (4 + armW) * px, 8 * px, armW * px, 12 * px)
                }

                // Left Arm (viewer's right)
                if (imageBitmap.height >= 64) {
                    blit(36, 52, armW, 12, centerX + 4 * px, 8 * px, armW * px, 12 * px)
                    blit(52, 52, armW, 12, centerX + 4 * px, 8 * px, armW * px, 12 * px)
                } else {
                    blit(44, 20, armW, 12, centerX + 4 * px, 8 * px, armW * px, 12 * px)
                }

                // Right Leg (viewer's left)
                blit(4, 20, 4, 12, centerX - 4 * px, 20 * px, 4 * px, 12 * px)
                if (imageBitmap.height >= 48) {
                    blit(4, 36, 4, 12, centerX - 4 * px, 20 * px, 4 * px, 12 * px)
                }

                // Left Leg (viewer's right)
                if (imageBitmap.height >= 64) {
                    blit(20, 52, 4, 12, centerX, 20 * px, 4 * px, 12 * px)
                    blit(4, 52, 4, 12, centerX, 20 * px, 4 * px, 12 * px)
                } else {
                    blit(4, 20, 4, 12, centerX, 20 * px, 4 * px, 12 * px)
                }
            }
        }
    }
}
