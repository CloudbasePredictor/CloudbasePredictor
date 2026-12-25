package com.cloudbasepredictor.ui.text

import android.content.Context
import android.content.res.Configuration
import android.os.Build
import android.os.LocaleList
import android.text.format.DateFormat
import androidx.annotation.StringRes
import androidx.appcompat.app.AppCompatDelegate
import com.cloudbasepredictor.data.language.AppLanguage
import com.cloudbasepredictor.ui.screens.forecast.ForecastDate
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/**
 * Resolves Android string resources for state holders that need localized, user-visible text
 * (for example the forecast summary produced by [com.cloudbasepredictor.ui.screens.forecast.ForecastViewModel]).
 *
 * Keeping this behind an interface lets view models emit fully localized text while staying
 * unit-testable with a plain fake instead of a device [Context].
 */
interface AppStringResources {
    fun getString(@StringRes resId: Int): String

    fun getString(@StringRes resId: Int, vararg formatArgs: Any): String

    /** Short weekday of [date], for example "Tue". */
    fun formatWeekday(date: ForecastDate): String

    /** Day and short month of [date] in the order of the language, for example "23 Dec". */
    fun formatDayMonth(date: ForecastDate): String
}

@SingleIn(AppScope::class)
class AndroidStringResources @Inject constructor(
    private val context: Context,
) : AppStringResources {
    override fun getString(resId: Int): String = localizedContext().getString(resId)

    override fun getString(resId: Int, vararg formatArgs: Any): String =
        localizedContext().getString(resId, *formatArgs)

    override fun formatWeekday(date: ForecastDate): String = format(date, textLocale()) { "EEE" }

    override fun formatDayMonth(date: ForecastDate): String =
        format(date, textLocale()) { locale -> DateFormat.getBestDateTimePattern(locale, "dMMM") }

    /** Dates carry no time zone here; the calendar and the format use UTC so the date cannot shift. */
    private fun format(date: ForecastDate, locale: Locale, pattern: (Locale) -> String): String {
        val utc = TimeZone.getTimeZone("UTC")
        val calendar = Calendar.getInstance(utc, Locale.US).apply {
            clear()
            set(date.year, date.month - 1, date.day)
        }
        return SimpleDateFormat(pattern(locale), locale).apply { timeZone = utc }.format(calendar.time)
    }

    /** The locale whose translation is shown: the device can prefer a language the app does not have. */
    private fun textLocale(): Locale {
        val locales = localizedContext().resources.configuration.locales
        return (0 until locales.size()).map(locales::get)
            .firstOrNull { AppLanguage.fromTag(it.toLanguageTag()) != AppLanguage.SYSTEM }
            ?: Locale.ENGLISH
    }

    /** Before Android 13 the language chosen in Settings reaches activities, not the application context. */
    private fun localizedContext(): Context {
        val languageTags = AppCompatDelegate.getApplicationLocales().toLanguageTags()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU || languageTags.isEmpty()) return context
        val configuration = Configuration().apply { setLocales(LocaleList.forLanguageTags(languageTags)) }
        return context.createConfigurationContext(configuration)
    }
}
