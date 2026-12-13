package com.peoplehub.feature.games.ui

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.imageResource
import androidx.startup.AppInitializer
import app.rive.runtime.kotlin.RiveInitializer
import app.rive.runtime.kotlin.core.File
import app.rive.runtime.kotlin.core.errors.RiveException
import com.peoplehub.core.ui.theme.PeopleHubFonts
import com.peoplehub.feature.games.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/** Share the nodpi covers across navigation transitions, without retaining an Activity or a View. */
internal object GameAssets {
    private val images = ConcurrentHashMap<Int, ImageBitmap>()
    private val watchingMemory = AtomicBoolean(false)

    // The covers are only a warm cache: drop them once the UI is hidden or memory runs low.
    // Screens still showing a cover keep their own reference until they leave composition.
    private val trimImages =
        object : ComponentCallbacks2 {
            override fun onTrimMemory(level: Int) {
                if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) images.clear()
            }

            override fun onConfigurationChanged(newConfig: Configuration) = Unit

            @Deprecated("Superseded by onTrimMemory")
            override fun onLowMemory() {
                images.clear()
            }
        }

    // Keep the original reference for the process. Views acquire their own.
    @Volatile
    private var file: File? = null

    // Both computeIfAbsent and the native importer may block on a concurrent preload.
    // Only consult the finished values synchronously from composition.
    private fun artwork(
        context: Context,
        @DrawableRes id: Int,
    ): ImageBitmap {
        if (watchingMemory.compareAndSet(false, true)) {
            context.applicationContext.registerComponentCallbacks(trimImages)
        }
        return images.computeIfAbsent(id) {
            ImageBitmap.imageResource(context.resources, it).apply { prepareToDraw() }
        }
    }

    @Synchronized
    private fun animations(context: Context): File? {
        file?.let { return it }
        AppInitializer.getInstance(context).initializeComponent(RiveInitializer::class.java)
        val bytes = context.resources.openRawResource(R.raw.peoplehub_games).use { it.readBytes() }
        return try {
            File(bytes).also { file = it }
        } catch (error: RiveException) {
            Log.w("GameAssets", "Unable to load game animations", error)
            null
        }
    }

    @Composable
    fun rememberArtwork(
        @DrawableRes id: Int,
    ): ImageBitmap? {
        // Keep this screen's own reference: a cache trim must not flash the placeholder on recomposition.
        remember(id) { images[id] }?.let { return it }
        val context = LocalContext.current.applicationContext
        return key(id) {
            val bitmap by produceState<ImageBitmap?>(null, context, id) {
                value = withContext(Dispatchers.IO) { artwork(context, id) }
            }
            bitmap
        }
    }

    @Composable
    fun rememberAnimations(onError: () -> Unit): File? {
        file?.let { return it }
        val context = LocalContext.current.applicationContext
        val loaded by produceState<File?>(null, context) {
            value = withContext(Dispatchers.IO) { animations(context) }
            if (value == null) onError()
        }
        return loaded
    }

    @Composable
    fun Preload(includeAnimations: Boolean) {
        if (LocalInspectionMode.current) return
        val context = LocalContext.current.applicationContext
        val fonts = LocalFontFamilyResolver.current
        LaunchedEffect(context, fonts, includeAnimations) {
            if (RIVE_ENABLED && includeAnimations) launch(Dispatchers.IO) { animations(context) }
            launch(Dispatchers.IO) {
                artwork(context, R.drawable.games_hero)
                GameEntries.forEach {
                    ensureActive()
                    artwork(context, it.artwork)
                }
            }
            withContext(Dispatchers.IO) {
                try {
                    fonts.preload(PeopleHubFonts.Display)
                    fonts.preload(PeopleHubFonts.Body)
                } catch (error: IllegalStateException) {
                    ensureActive()
                    Log.w("GameAssets", "Unable to preload game fonts", error)
                }
            }
        }
    }
}
