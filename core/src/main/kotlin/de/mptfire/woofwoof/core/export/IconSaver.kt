package de.mptfire.woofwoof.core.export

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/**
 * Icon extraction (baseline parity): save any installed app's icon
 * as PNG/JPEG with resolution + quality options. API 29+ goes to
 * MediaStore Pictures/Woof Woof/; API 28 falls back to this app's
 * external Pictures dir. No storage permission needed on either path.
 */
class IconSaver(private val context: Context) {

    fun save(
        packageName: String,
        format: String = "PNG",      // PNG | JPEG
        sizePx: Int = 192,           // 48 | 96 | 192 | 512
        quality: Int = 95,           // JPEG only
    ): Result<String> = runCatching {
        val pm = context.packageManager
        val ai = pm.getApplicationInfo(packageName, 0)
        val drawable = ai.loadIcon(pm)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        // JPEG has no alpha — flat white behind the icon (kit palette shibaWhite)
        if (format.equals("JPEG", true)) {
            canvas.drawColor(android.graphics.Color.WHITE)
        }
        drawable.setBounds(0, 0, sizePx, sizePx)
        drawable.draw(canvas)

        val mime = "image/${format.lowercase()}"
        val safePkg = packageName.replace(Regex("[^A-Za-z0-9._-]"), "_")
        val name = "woof-$safePkg-${System.currentTimeMillis()}.${format.lowercase()}"

        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, mime)
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/Woof Woof")
            }
            val uri = context.contentResolver
                .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                ?: error("MediaStore insert failed")
            context.contentResolver.openOutputStream(uri)?.use {
                bitmap.compress(compressFormat(format), quality, it)
            } ?: error("stream failed")
            "Pictures/Woof Woof/$name"
        } else {
            val base = context.getExternalFilesDir(Environment.DIRECTORY_PICTURES)
                ?: error("no external pictures dir")
            val dir = File(base, "woof-icons")
            if (!dir.exists()) dir.mkdirs()
            val f = File(dir, name)
            f.outputStream().use { bitmap.compress(compressFormat(format), quality, it) }
            f.absolutePath
        }
    }

    private fun compressFormat(format: String): Bitmap.CompressFormat =
        if (format.equals("JPEG", true)) Bitmap.CompressFormat.JPEG
        else Bitmap.CompressFormat.PNG
}
