package com.peoplehub.feature.games.ui

import android.content.Context
import android.util.Log
import androidx.annotation.DrawableRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** Share the nodpi covers across navigation transitions, without retaining an Activity or a View. */
internal object GameAssets {
    private val images = ConcurrentHashMap<Int, ImageBitmap>()
    private var file: File? = null
    private var users = 0

    fun artwork(context: Context, @DrawableRes id: Int): ImageBitmap =
        images.computeIfAbsent(id) {
            ImageBitmap.imageResource(context.resources, it).apply { prepareToDraw() }
        }

    @Synchronized
    fun animations(context: Context): File? {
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

    @Synchronized
    private fun clear() {
        images.clear()
        file?.release()
        file = null
    }

    @Composable
    fun Preload(includeAnimations: Boolean) {
        if (LocalInspectionMode.current) return
        val context = LocalContext.current.applicationContext
        val fonts = LocalFontFamilyResolver.current
        LaunchedEffect(context, fonts, includeAnimations) {
            // The dashboard card, hub and games can overlap during navigation. Only the last
            // composition releases our reference. Each RiveAnimationView owns its own reference.
            users++
            try {
                withContext(Dispatchers.IO) {
                    if (includeAnimations) launch { animations(context) }
                    artwork(context, R.drawable.games_hero)
                    GameEntries.forEach {
                        ensureActive()
                        artwork(context, it.artwork)
                    }
                    try {
                        fonts.preload(PeopleHubFonts.Display)
                        fonts.preload(PeopleHubFonts.Body)
                    } catch (error: IllegalStateException) {
                        ensureActive()
                        Log.w("GameAssets", "Unable to preload game fonts", error)
                    }
                }
                awaitCancellation()
            } finally {
                users--
                if (users == 0) clear()
            }
        }
    }
}
