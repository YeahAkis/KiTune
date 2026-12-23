package app.vitune.android.ui.screens.soundsearch

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import app.vitune.android.R
import app.vitune.android.ui.components.themed.Scaffold
import app.vitune.android.ui.screens.GlobalRoutes
import app.vitune.android.ui.screens.Route
import app.vitune.compose.persist.PersistMapCleanup
import app.vitune.compose.routing.RouteHandler
import java.util.UUID

@Route
@Composable
fun SoundSearchScreen() {
    val saveableStateHolder = rememberSaveableStateHolder()

    val tag = rememberSaveable { "soundSearch/${UUID.randomUUID()}" }

    PersistMapCleanup(prefix = tag)

    RouteHandler {
        GlobalRoutes()

        Content {
            Scaffold(
                key = "soundsearch",
                topIconButtonId = R.drawable.chevron_back,
                onTopIconButtonClick = pop,
                tabIndex = 0,
                onTabChange = { },
                tabColumnContent = {
                    tab(0, R.string.sound_search, R.drawable.mic, canHide = false)
                }
            ) { currentTabIndex ->
                saveableStateHolder.SaveableStateProvider(currentTabIndex) {
                    SoundSearch(tag = tag)
                }
            }
        }
    }
}
