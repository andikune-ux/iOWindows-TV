package dev.andikune.iowindowstv

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable

internal object WindowsTaskbarIcon {
    fun load(context: Context, fileName: String): Drawable? = runCatching {
        val bytes = context.assets.open("windows11/$fileName.ico").use { it.readBytes() }
        fun u16(offset: Int): Int =
            (bytes[offset].toInt() and 0xff) or ((bytes[offset + 1].toInt() and 0xff) shl 8)
        fun u32(offset: Int): Long =
            (u16(offset).toLong() and 0xffffL) or ((u16(offset + 2).toLong() and 0xffffL) shl 16)

        if (bytes.size < 22 || u16(0) != 0 || u16(2) != 1) return@runCatching null
        val count = u16(4).coerceAtMost((bytes.size - 6) / 16)
        val frames = (0 until count).map { index ->
            val offset = 6 + index * 16
            val width = (bytes[offset].toInt() and 0xff).let { if (it == 0) 256 else it }
            val height = (bytes[offset + 1].toInt() and 0xff).let { if (it == 0) 256 else it }
            Triple(width * height, u32(offset + 8), u32(offset + 12))
        }.sortedByDescending { it.first }
        val bitmap = frames.firstNotNullOfOrNull { frame ->
            val start = frame.third
            val length = frame.second
            if (start > Int.MAX_VALUE || length > Int.MAX_VALUE ||
                start + length > bytes.size || length <= 0L
            ) null else BitmapFactory.decodeByteArray(bytes, start.toInt(), length.toInt())
        }
        bitmap?.let { BitmapDrawable(context.resources, it) }
    }.getOrNull()
}
