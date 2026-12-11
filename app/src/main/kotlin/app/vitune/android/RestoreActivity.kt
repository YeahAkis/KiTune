package app.vitune.android

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.os.Bundle
import android.os.Process
import android.os.SystemClock
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import androidx.room.RoomDatabase
import app.vitune.android.ui.components.HappyFox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "Restore"
private const val EXTRA_PROCESS_ID = "process_id"
private const val MINIMUM_DURATION_MS = 3_200L
private val Charcoal = Color(0xFF1D1B1A)
private val Cream = Color(0xFFF7EFE4)

class RestoreActivity : ComponentActivity() {
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        onBackPressedDispatcher.addCallback(this) { if (failed) openApp() }
        setContent { RestoreScreen(failed = failed, onContinue = ::openApp) }

        val uri = intent.data ?: return openApp()
        val processId = intent.getIntExtra(EXTRA_PROCESS_ID, 0)

        lifecycleScope.launch {
            val start = SystemClock.elapsedRealtime()

            withContext(Dispatchers.IO) { runCatching { restore(uri, processId) } }
                .onSuccess {
                    delay(MINIMUM_DURATION_MS - (SystemClock.elapsedRealtime() - start))
                    openApp()
                }
                .onFailure {
                    Log.e(TAG, "Couldn't restore the database", it)
                    failed = true
                }
        }
    }

    private fun restore(uri: Uri, processId: Int) {
        val database = getDatabasePath(DATABASE_NAME)
        val temp = File(database.parentFile, "$DATABASE_NAME.restoring")

        try {
            contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            } ?: error("Could not open backup file")

            verify(temp)

            if (processId > 0) Process.killProcess(processId)

            File("${database.path}-wal").delete()
            File("${database.path}-shm").delete()
            if (!temp.renameTo(database)) error("Could not move restored database into place")
        } finally {
            SQLiteDatabase.deleteDatabase(temp)
        }
    }

    private fun verify(file: File) {
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READWRITE).use { backup ->
            backup.rawQuery("PRAGMA quick_check", null).use {
                check(it.moveToFirst() && it.getString(0) == "ok") { "The backup is corrupt" }
            }
            backup.rawQuery("SELECT id FROM Song LIMIT 1", null).use { it.moveToFirst() }
        }

        val room = databaseBuilder(applicationContext, file.name)
            .setJournalMode(RoomDatabase.JournalMode.TRUNCATE)
            .build()

        try {
            room.openHelper.writableDatabase
        } finally {
            room.close()
        }
    }

    private fun openApp() {
        packageManager.getLaunchIntentForPackage(packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ?.let(::startActivity)
        finish()
    }

    companion object {
        fun start(context: Context, backup: Uri) = context.startActivity(
            Intent(context, RestoreActivity::class.java)
                .setData(backup)
                .putExtra(EXTRA_PROCESS_ID, Process.myPid())
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TASK or
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
        )
    }
}

@Composable
private fun RestoreScreen(
    failed: Boolean,
    onContinue: () -> Unit
) = Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.Center,
    modifier = Modifier
        .fillMaxSize()
        .background(Charcoal)
        .padding(32.dp)
) {
    val style = TextStyle(
        color = Cream,
        fontFamily = FontFamily(Font(R.font.poppins_w500)),
        fontSize = 18.sp,
        textAlign = TextAlign.Center
    )

    if (failed) Image(
        painter = painterResource(R.drawable.fox_sad),
        contentDescription = null,
        modifier = Modifier.size(144.dp)
    ) else HappyFox(modifier = Modifier.size(160.dp))

    Spacer(modifier = Modifier.height(32.dp))

    BasicText(
        text = stringResource(if (failed) R.string.restore_failed else R.string.restoring),
        style = style
    )

    if (failed) {
        Spacer(modifier = Modifier.height(24.dp))

        BasicText(
            text = stringResource(R.string.restore_back),
            style = style.copy(color = colorResource(R.color.fox_orange)),
            modifier = Modifier
                .clickable(onClick = onContinue)
                .padding(12.dp)
        )
    }
}
