package com.peoplehub

import androidx.datastore.core.okio.OkioStorage
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.PreferencesSerializer
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import com.peoplehub.core.ui.components.IllustrationStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okio.FileSystem
import okio.Path.Companion.toOkioPath
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.security.MessageDigest

class IllustrationPreferencesTest {
    // DataStore's default JVM File.renameTo cannot replace an existing file on Windows.
    private fun open(file: File, job: Job) =
        PreferenceDataStoreFactory.create(
            storage = OkioStorage(FileSystem.SYSTEM, PreferencesSerializer) { file.toOkioPath() },
            scope = CoroutineScope(Dispatchers.IO + job),
        )

    @Test
    fun profileSettingsSurviveRestart(
        @TempDir dir: File,
    ) =
        runBlocking {
            val file = File(dir, "test.preferences_pb")
            val unrelated = booleanPreferencesKey("use_exact_alarms")
            val job = Job()
            val store = open(file, job)
            try {
                store.edit { it[unrelated] = true }
                val settings = IllustrationPreferences(store)
                assertEquals(IllustrationStyle.Original, settings.styles("a").first())
                settings.select("a", IllustrationStyle.Zen)
                assertEquals(IllustrationStyle.Zen, settings.styles("a").first())
                assertEquals(IllustrationStyle.Original, settings.styles("b").first())
            } finally {
                job.cancelAndJoin()
            }

            val restarted = Job()
            try {
                val reopened = open(file, restarted)
                val settings = IllustrationPreferences(reopened)
                assertEquals(IllustrationStyle.Zen, settings.styles("a").first())
                settings.select("a", IllustrationStyle.Original)
                assertEquals(IllustrationStyle.Original, settings.styles("a").first())
                assertEquals(true, reopened.data.first()[unrelated])
            } finally {
                restarted.cancelAndJoin()
            }
        }

    @Test
    fun allIllustrationsArePackaged() {
        val ui = File("../core/ui/src/main")
        val scenes = File(ui, "res/drawable").listFiles().orEmpty().filter { it.name.startsWith("scene_") }
        val games = File("../feature/games/src/main/res/drawable-nodpi").listFiles().orEmpty().filter { it.name.startsWith("games_") }
        val layers =
            listOf(
                "scene_hourglass_night",
                "motion_lock",
                "motion_flame",
                "motion_gift",
                "motion_miss",
                "trophy_gold",
                "trophy_silver",
                "trophy_bronze",
                "trophy_consolation",
            )
        val subjects = (scenes + games).map { it.nameWithoutExtension } + layers
        assertEquals(28, subjects.size)
        val hashes = mutableSetOf<List<Byte>>()
        for (style in IllustrationStyle.entries) {
            for (name in subjects) {
                val path = style.path(name) ?: continue
                val bytes = File(ui, "assets/$path").readBytes()
                assertEquals("RIFF", String(bytes, 0, 4), path)
                assertEquals("WEBP", String(bytes, 8, 4), path)
                hashes.add(MessageDigest.getInstance("SHA-256").digest(bytes).toList())
            }
        }
        assertEquals(28 * 6, hashes.size)
    }

    @Test
    fun logicalIdsAreStable() {
        assertNull(IllustrationStyle.Original.path("scene_lock"))
        assertEquals(IllustrationStyle.Original, IllustrationStyle.parse("unknown"))
        assertEquals(
            6,
            IllustrationStyle.entries
                .mapNotNull { it.path("scene_lock") }
                .toSet()
                .size,
        )
        IllustrationStyle.entries.forEach { assertEquals(it, IllustrationStyle.parse(it.id)) }
    }
}
