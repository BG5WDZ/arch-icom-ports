// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM macOS port (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asComposeImageBitmap
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo

/**
 * A mutable ARGB pixel buffer that can be drawn by Compose's `drawImage` on Desktop.
 * Replaces the small subset of `android.graphics.Bitmap` the waterfall views used on Android.
 */
class WaterfallImage(val width: Int, val height: Int) {
    private val bitmap = Bitmap().apply { allocN32Pixels(width, height, false) }
    private val bytes = ByteArray(width * height * 4)
    private val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.PREMUL)

    /** The Compose image backed by this buffer (same instance across frames). */
    val imageBitmap: ImageBitmap = bitmap.asComposeImageBitmap()

    // N32 on little-endian macOS is BGRA_8888: an IntArray of 0xAARRGGBB copied straight into memory gives
    // exactly B,G,R,A bytes, so a single bulk copy replaces the per-pixel shift loop (much lower CPU at 30 FPS).
    private val intView = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN).asIntBuffer()

    /** Replace the whole picture with ARGB pixels (0xAARRGGBB), row-major, [width] pixels per row. */
    fun setPixels(pixels: IntArray) {
        val count = minOf(pixels.size, width * height)
        intView.clear()
        intView.put(pixels, 0, count)
        bitmap.installPixels(info, bytes, width * 4)
    }

    /** Compatibility overload matching android.graphics.Bitmap.setPixels for full-frame updates. */
    fun setPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) = setPixels(pixels)
}
