package dev.andikune.iowindowstv

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.view.Gravity

internal object WallpaperAssetLoader {
    private var cachedBloom: Bitmap? = null

    internal fun sampleSize(width: Int, height: Int, maxWidth: Int, maxHeight: Int): Int {
        if (width <= 0 || height <= 0 || maxWidth <= 0 || maxHeight <= 0) return 1
        var sample = 1
        while (width / sample > maxWidth || height / sample > maxHeight) {
            if (sample > (1 shl 29)) break
            sample *= 2
        }
        return sample
    }

    fun defaultBackground(context: Context): Drawable {
        val bitmap = cachedBloom ?: runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open("windows11/wallpaper-bloom.jpg").use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            val options = BitmapFactory.Options().apply {
                inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, 1920, 1200)
            }
            context.assets.open("windows11/wallpaper-bloom.jpg").use {
                BitmapFactory.decodeStream(it, null, options)
            }
        }.getOrNull()
        if (bitmap != null) {
            cachedBloom = bitmap
            return BitmapDrawable(context.resources, bitmap).apply { gravity = Gravity.FILL }
        }
        return GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(0xFF183E63.toInt(), 0xFF10131D.toInt(), 0xFF20243D.toInt())
        )
    }

    fun loadCustom(context: Context, uri: Uri): Drawable {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        } ?: throw IllegalStateException("Stream wallpaper tidak tersedia")
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IllegalStateException("Berkas wallpaper tidak valid")
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, 1920, 1080)
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("Bitmap wallpaper tidak dapat dibaca")
        return BitmapDrawable(context.resources, bitmap).apply { gravity = Gravity.FILL }
    }
}
