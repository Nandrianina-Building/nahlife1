package com.os2027.app.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.os2027.app.ui.theme.Os
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Stockage privé des photos : profil (profile.jpg) et éléments des modules (images/item_ID.jpg). */
object ImageStore {
    fun itemFile(ctx: Context, id: Long): File {
        val d = File(ctx.filesDir, "images")
        d.mkdirs()
        return File(d, "item_$id.jpg")
    }

    fun profileFile(ctx: Context): File = File(ctx.filesDir, "profile.jpg")

    fun tempFile(ctx: Context): File = File(ctx.cacheDir, "pick_" + System.nanoTime() + ".jpg")

    /** Copie l'image choisie vers [dest] : réduite à [maxSide] pixels, orientation corrigée, en JPEG. */
    fun importTo(ctx: Context, uri: Uri, dest: File, maxSide: Int = 1024): Boolean {
        try {
            val resolver = ctx.contentResolver
            val bounds = BitmapFactory.Options()
            bounds.inJustDecodeBounds = true
            resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return false
            var sample = 1
            while (bounds.outWidth / sample > maxSide * 2 || bounds.outHeight / sample > maxSide * 2) sample *= 2
            val opts = BitmapFactory.Options()
            opts.inSampleSize = sample
            var bmp = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) } ?: return false
            val orientation = resolver.openInputStream(uri)?.use { ins ->
                ExifInterface(ins).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
            val rotation = when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
            val scale = maxSide / maxOf(bmp.width, bmp.height).toFloat()
            val m = Matrix()
            if (scale < 1f) m.postScale(scale, scale)
            if (rotation != 0f) m.postRotate(rotation)
            if (!m.isIdentity) bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
            dest.parentFile?.mkdirs()
            dest.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 86, it) }
            return true
        } catch (e: Exception) {
            return false
        }
    }
}

private val imageCache = LruCache<String, ImageBitmap>(30)

/** Charge une image locale hors du fil principal ; [stamp] force le rechargement quand l'image change. */
@Composable
fun rememberLocalImage(file: File, stamp: Long = 0L): ImageBitmap? {
    val key = file.path + ":" + stamp
    val state = produceState<ImageBitmap?>(imageCache.get(key), key) {
        if (value == null) {
            value = withContext(Dispatchers.IO) {
                if (!file.exists()) null
                else BitmapFactory.decodeFile(file.path)?.asImageBitmap()?.also { imageCache.put(key, it) }
            }
        }
    }
    return state.value
}

/** Photo de profil en rond ; à défaut, l'initiale du prénom. [tick] relance le chargement après un changement. */
@Composable
fun ProfileAvatar(name: String, tick: Int, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val file = ImageStore.profileFile(ctx)
    val img = rememberLocalImage(file, file.lastModified() + tick)
    Box(modifier.size(size).clip(CircleShape).background(Os.c.ink), contentAlignment = Alignment.Center) {
        if (img != null) {
            Image(
                bitmap = img, contentDescription = "Photo de profil",
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                name.trim().firstOrNull()?.uppercase() ?: "?",
                style = if (size >= 60.dp) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleMedium,
                color = Os.c.solid
            )
        }
    }
}
