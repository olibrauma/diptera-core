package com.olibrauma.dipteracore.ui.common

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.olibrauma.dipteracore.ui.R
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The locale of the words on screen. The device locale would mix "Mon" into a Japanese screen. */
@Composable
internal fun rememberDisplayLocale(): Locale {
    val tag = stringResource(R.string.locale_tag)
    return remember(tag) { Locale.forLanguageTag(tag) }
}

/** The format itself is a string resource too. Date order differs by language. */
@Composable
internal fun rememberDateFormat(@StringRes pattern: Int, locale: Locale): SimpleDateFormat {
    val text = stringResource(pattern)
    return remember(text, locale) { SimpleDateFormat(text, locale) }
}

/**
 * A function that makes one display of a date and time (to the second) joined together (a session's start and end, for
 * example). How they are joined is also a per-language string resource.
 */
@Composable
internal fun rememberDateTimeFormatter(): (millis: Long) -> String {
    val locale = rememberDisplayLocale()
    val date = rememberDateFormat(R.string.date_format, locale)
    val time = rememberDateFormat(R.string.record_time_format, locale)
    val format = stringResource(R.string.record_date_time)
    return remember(date, time, format) {
        { millis -> String.format(format, date.format(Date(millis)), time.format(Date(millis))) }
    }
}
