package com.peoplehub.feature.people

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.peoplehub.core.domain.model.InvalidOutingSpanException

/**
 * The text shown for a failed attempt to record or edit an outing: a span that does not end after it
 * starts has its own message, any other failure shows its own message, or a generic "could not save"
 * when it has none.
 */
@Composable
internal fun outingSaveErrorMessage(error: Throwable): String =
    when (error) {
        is InvalidOutingSpanException -> stringResource(R.string.outing_error_invalid_span)
        else -> error.message ?: stringResource(R.string.outing_error_save_failed)
    }
