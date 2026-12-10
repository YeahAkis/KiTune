package app.vitune.android.ui.screens.recap

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.vitune.android.Database
import app.vitune.android.R
import app.vitune.android.preferences.UIStatePreferences
import app.vitune.android.ui.components.HappyFox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.Month

private const val MINIMUM_PLAYS = 10

private fun recapSeasonYear(today: LocalDate = LocalDate.now()) = when (today.month) {
    Month.DECEMBER -> today.year
    Month.JANUARY -> today.year - 1
    else -> null
}

@Composable
fun RecapBanner(modifier: Modifier = Modifier) {
    val year = remember { recapSeasonYear() } ?: return
    var available by remember { mutableStateOf(false) }
    var isOpen by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(year) {
        available = withContext(Dispatchers.IO) {
            val range = RecapRange.ofYear(year)
            Database.recapSongs(range.startMillis, range.endMillis).sumOf { it.plays } >= MINIMUM_PLAYS
        }
    }

    if (isOpen) RecapDialog(
        range = RecapRange.ofYear(year),
        onDismiss = { isOpen = false }
    )

    AnimatedVisibility(visible = available && UIStatePreferences.dismissedRecapYear != year) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            modifier = modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(RecapColors.Orange)
                .clickable { isOpen = true }
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 4.dp)
        ) {
            HappyFox(modifier = Modifier.size(44.dp))

            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = stringResource(R.string.format_recap_banner, year.toString()),
                    style = recapStyle(16, RecapColors.Charcoal).copy(textAlign = TextAlign.Start)
                )
                BasicText(
                    text = stringResource(R.string.format_recap_banner_description, year.toString()),
                    style = recapStyle(12, RecapColors.Charcoal, bold = false).copy(textAlign = TextAlign.Start)
                )
            }

            Image(
                painter = painterResource(R.drawable.close),
                contentDescription = null,
                colorFilter = ColorFilter.tint(RecapColors.Charcoal),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { UIStatePreferences.dismissedRecapYear = year }
                    .padding(12.dp)
                    .size(16.dp)
            )
        }
    }
}
