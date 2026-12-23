package app.vitune.android.utils

import android.content.Context
import android.content.Intent
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.vitune.android.MainActivity
import app.vitune.android.R

private const val SOUND_SEARCH_SHORTCUT_ID = "sound_search"

fun Context.updateShortcuts() = runCatching {
    ShortcutManagerCompat.setDynamicShortcuts(
        this,
        listOf(
            ShortcutInfoCompat.Builder(this, SOUND_SEARCH_SHORTCUT_ID)
                .setShortLabel(getString(R.string.sound_search))
                .setIcon(IconCompat.createWithResource(this, R.drawable.shortcut_sound_search))
                .setIntent(
                    intent<MainActivity>()
                        .setAction(MainActivity.ACTION_SOUND_SEARCH)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                .build()
        )
    )
}
