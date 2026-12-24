package com.peoplehub

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.peoplehub.core.ui.components.IllustrationStyle
import com.peoplehub.core.ui.components.LocalIllustrationStyle
import com.peoplehub.core.ui.components.LocalSelectIllustration
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.IOException
import javax.inject.Inject

/** Reuse the phone's settings store, scoped to the currently signed-in account. */
class IllustrationPreferences
    @Inject
    constructor(
        private val store: DataStore<Preferences>,
    ) {
        private fun key(uid: String) = stringPreferencesKey("illustration_style_$uid")

        fun styles(uid: String) =
            store.data.map { IllustrationStyle.parse(it[key(uid)]) }.catch {
                if (it is IOException) emit(IllustrationStyle.Original) else throw it
            }

        suspend fun select(
            uid: String,
            style: IllustrationStyle,
        ) {
            store.edit { it[key(uid)] = style.id }
        }

        @Composable
        fun Provide(
            uid: String,
            content: @Composable () -> Unit,
        ) {
            val style by remember(uid) { styles(uid) }.collectAsStateWithLifecycle(IllustrationStyle.Original)
            val scope = rememberCoroutineScope()
            val update: (IllustrationStyle) -> Unit =
                remember(uid, scope) {
                    { next ->
                        scope.launch {
                            try {
                                select(uid, next)
                            } catch (_: IOException) {
                                // Keep displaying the last successfully persisted choice.
                            }
                        }
                    }
                }
            CompositionLocalProvider(
                LocalIllustrationStyle provides style,
                LocalSelectIllustration provides update,
                content = content,
            )
        }
    }
