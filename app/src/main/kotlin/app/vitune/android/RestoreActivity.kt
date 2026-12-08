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
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

private const val TAG = "Restore"
private const val EXTRA_PROCESS_ID = "process_id"
private const val DATABASE_NAME = "data.db"
private const val MINIMUM_DURATION_MS = 3_200L
private const val LOOP_MS = 3_200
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

            SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READWRITE).use { backup ->
                backup.rawQuery("SELECT id FROM Song LIMIT 1", null).use { it.moveToFirst() }
            }

            if (processId > 0) Process.killProcess(processId)

            File("${database.path}-wal").delete()
            File("${database.path}-shm").delete()
            if (!temp.renameTo(database)) error("Could not move restored database into place")
        } finally {
            SQLiteDatabase.deleteDatabase(temp)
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
    ) else HappyFox()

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

@Composable
private fun HappyFox() {
    val transition = rememberInfiniteTransition(label = "fox")
    val bob by transition.animateFloat(
        initialValue = 0f,
        targetValue = -12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "bob"
    )
    val glance by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 300
                -14f at 550
                -14f at 1000
                14f at 1300
                14f at 1750
                0f at 2000
            }
        ),
        label = "glance"
    )
    val blink by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 2100
                1f at 2200
                0f at 2300
            }
        ),
        label = "blink"
    )
    val leftEar by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 2350
                22f at 2450
                0f at 2550
                14f at 2650
                0f at 2750
            }
        ),
        label = "leftEar"
    )
    val rightEar by transition.animateFloat(
        initialValue = 0f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            keyframes {
                durationMillis = LOOP_MS
                0f at 2500
                22f at 2600
                0f at 2700
                14f at 2800
                0f at 2900
            }
        ),
        label = "rightEar"
    )

    Canvas(modifier = Modifier.size(160.dp)) {
        withTransform({
            scale(scaleX = size.width / 296f, scaleY = size.width / 296f, pivot = Offset.Zero)
            translate(left = -108f, top = -159f + bob)
        }) {
            val face = Path().apply {
                moveTo(130f + leftEar, 172f + leftEar)
                lineTo(216f, 236f)
                lineTo(296f, 236f)
                lineTo(382f - rightEar, 172f + rightEar)
                lineTo(392f, 318f)
                lineTo(256f, 442f)
                lineTo(120f, 318f)
                close()
            }
            drawPath(face, Cream)

            listOf(178f, 292f).forEach { start ->
                val x = start + glance
                val eye = Path().apply {
                    moveTo(x, 312f)
                    quadraticTo(x + 21f, 292f + 20f * blink, x + 42f, 312f)
                }
                drawPath(eye, Charcoal, style = Stroke(width = 16f, cap = StrokeCap.Round))
            }

            drawCircle(Charcoal, radius = 20f, center = Offset(256f + glance / 2, 406f))
        }
    }
}
