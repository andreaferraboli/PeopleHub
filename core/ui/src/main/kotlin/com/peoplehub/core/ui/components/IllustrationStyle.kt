package com.peoplehub.core.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import androidx.annotation.DrawableRes
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException

enum class IllustrationStyle(
    val id: String,
    val label: String,
) {
    Original("original", "Originale"),
    Anime("anime", "Anime"),
    Wood("legno-dipinto", "Legno dipinto"),
    Cinema("cinema-3d", "Cinema 3D"),
    Ukiyo("ukiyo-e", "Ukiyo-e"),
    Zen("giardino-zen", "Giardino zen"),
    Infrared("infrarosso", "Infrarosso"),
    ;

    fun path(name: String): String? = if (this == Original) null else "illustrations/$id/$name.webp"

    companion object {
        fun parse(id: String?): IllustrationStyle = entries.firstOrNull { it.id == id } ?: Original
    }
}

val LocalIllustrationStyle = compositionLocalOf { IllustrationStyle.Original }
val LocalSelectIllustration = compositionLocalOf<(IllustrationStyle) -> Unit> { {} }

/** Only the active style is decoded. The original remains available while loading and on failure. */
@Composable
fun illustrationBitmap(
    name: String,
    style: IllustrationStyle = LocalIllustrationStyle.current,
    preview: Boolean = false,
): ImageBitmap? {
    val path = style.path(name) ?: return null
    val context = LocalContext.current.applicationContext
    return key(path, preview) {
        val bitmap by produceState<ImageBitmap?>(null, path, preview) {
            value = withContext(Dispatchers.IO) { readIllustration(context, path, preview) }
        }
        bitmap
    }
}

private fun readIllustration(
    context: Context,
    path: String,
    preview: Boolean,
): ImageBitmap? =
    try {
        context.assets.open(path).use { stream ->
            val options = BitmapFactory.Options().apply { inSampleSize = if (preview) 4 else 1 }
            BitmapFactory.decodeStream(stream, null, options)?.asImageBitmap()?.apply { prepareToDraw() }
        }
    } catch (_: IOException) {
        null
    }

@Composable
fun illustrationPainter(
    @DrawableRes original: Int,
    style: IllustrationStyle = LocalIllustrationStyle.current,
    preview: Boolean = false,
): Painter {
    val context = LocalContext.current
    val base = remember(original, context) { context.resources.getResourceEntryName(original) }
    val name = if (base == "scene_hourglass" && isSystemInDarkTheme()) "scene_hourglass_night" else base
    val bitmap = illustrationBitmap(name, style, preview) ?: return painterResource(original)
    return remember(bitmap) { BitmapPainter(bitmap) }
}
