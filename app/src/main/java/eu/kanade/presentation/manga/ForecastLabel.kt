package eu.kanade.presentation.manga

// KMK -->
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import tachiyomi.domain.manga.interactor.ReleaseForecast
import tachiyomi.i18n.kmk.KMR
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
internal fun ForecastLabel(uploads: List<Long>) {
    val today = LocalDate.now().toEpochDay()
    val forecast = remember(uploads, today) {
        val zone = ZoneId.systemDefault()
        ReleaseForecast.fromDays(
            uploads.filter { it > 0 }.map { Instant.ofEpochMilli(it).atZone(zone).toLocalDate().toEpochDay() }.filter { it <= today },
        )
    } ?: return
    val date = LocalDate.ofEpochDay(forecast.due).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
    val confidence = stringResource(
        when (forecast.confidence) {
            2 -> KMR.strings.release_high
            1 -> KMR.strings.release_medium
            else -> KMR.strings.release_low
        },
    )
    Text(
        when {
            today - forecast.due >= maxOf(14L, 2 * forecast.interval) -> stringResource(KMR.strings.release_pause, date)
            today > forecast.due -> stringResource(KMR.strings.release_late, date, confidence)
            else -> stringResource(KMR.strings.release_expected, date, confidence)
        },
        modifier = Modifier.padding(horizontal = MaterialTheme.padding.medium),
        style = MaterialTheme.typography.bodyMedium,
    )
}
// KMK <--
