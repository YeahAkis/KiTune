package app.vitune.android.ui.screens.recap

import android.app.DatePickerDialog
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.vitune.android.R
import app.vitune.android.ui.screens.settings.SettingsEntry
import app.vitune.android.ui.screens.settings.SettingsGroup
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

@Composable
fun RecapSettingsGroup() {
    val context = LocalContext.current

    var fromDay by rememberSaveable { mutableLongStateOf(LocalDate.now().withDayOfYear(1).toEpochDay()) }
    var toDay by rememberSaveable { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    var isOpen by rememberSaveable { mutableStateOf(false) }

    val from = LocalDate.ofEpochDay(fromDay)
    val to = LocalDate.ofEpochDay(toDay)
    val format = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG)

    if (isOpen) RecapDialog(
        range = RecapRange(from = from, to = to),
        onDismiss = { isOpen = false }
    )

    SettingsGroup(title = stringResource(R.string.recap)) {
        SettingsEntry(
            title = stringResource(R.string.recap_from),
            text = from.format(format),
            onClick = {
                context.pickDate(from) {
                    fromDay = it.toEpochDay()
                    if (it > to) toDay = it.toEpochDay()
                }
            }
        )

        SettingsEntry(
            title = stringResource(R.string.recap_to),
            text = to.format(format),
            onClick = {
                context.pickDate(to) {
                    toDay = it.toEpochDay()
                    if (it < from) fromDay = it.toEpochDay()
                }
            }
        )

        SettingsEntry(
            title = stringResource(R.string.recap_show),
            text = stringResource(R.string.recap_show_description),
            onClick = { isOpen = true }
        )
    }
}

private fun Context.pickDate(initial: LocalDate, onPick: (LocalDate) -> Unit) = DatePickerDialog(
    this,
    { _, year, month, day -> onPick(LocalDate.of(year, month + 1, day)) },
    initial.year,
    initial.monthValue - 1,
    initial.dayOfMonth
).apply {
    datePicker.maxDate = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
}.show()
