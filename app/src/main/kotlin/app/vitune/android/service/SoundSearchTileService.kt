package app.vitune.android.service

import android.annotation.SuppressLint
import android.content.Intent
import android.os.Build
import android.service.quicksettings.TileService
import androidx.annotation.RequiresApi
import app.vitune.android.MainActivity
import app.vitune.android.utils.activityPendingIntent
import app.vitune.android.utils.intent

@RequiresApi(Build.VERSION_CODES.N)
class SoundSearchTileService : TileService() {
    override fun onClick() {
        super.onClick()

        if (isLocked) unlockAndRun(::openSoundSearch) else openSoundSearch()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    @Suppress("DEPRECATION")
    private fun openSoundSearch() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) startActivityAndCollapse(
            activityPendingIntent<MainActivity> { action = MainActivity.ACTION_SOUND_SEARCH }
        ) else startActivityAndCollapse(
            intent<MainActivity>()
                .setAction(MainActivity.ACTION_SOUND_SEARCH)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
