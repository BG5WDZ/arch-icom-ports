// SPDX-License-Identifier: GPL-3.0-only
// ARCH-ICOM Android (modified from ARCH-ICOM by BG2GA, 2026-12); see LICENSE and NOTICE.md.
package uk.hamdigital.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * A mutable ARGB pixel buffer that Compose's `drawImage` can draw on Android.
 * Same small API as the macOS Skia implementation, so IcomScopeView is shared between both ports.
 */
class WaterfallImage(val width: Int, val height: Int) {
    private val bitmap: Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val imageBitmap: ImageBitmap = bitmap.asImageBitmap()

    /** Replace the whole picture with ARGB pixels (0xAARRGGBB), row-major, [width] pixels per row. */
    fun setPixels(pixels: IntArray) {
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
    }

    /** Compatibility overload matching android.graphics.Bitmap.setPixels for full-frame updates. */
    fun setPixels(pixels: IntArray, offset: Int, stride: Int, x: Int, y: Int, w: Int, h: Int) {
        bitmap.setPixels(pixels, offset, stride, x, y, w, h)
    }
}
