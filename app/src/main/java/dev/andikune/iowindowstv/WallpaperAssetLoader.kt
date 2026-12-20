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

    fun defaultBackground(context: Context): Drawable {
        val bitmap = cachedBloom ?: runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.assets.open("windows11/wallpaper-bloom.jpg").use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
            var sample = 1
            while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1200) sample *= 2
            val options = BitmapFactory.Options().apply { inSampleSize = sample }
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
        var sample = 1
        while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1080) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: throw IllegalStateException("Bitmap wallpaper tidak dapat dibaca")
        return BitmapDrawable(context.resources, bitmap).apply { gravity = Gravity.FILL }
    }
}
