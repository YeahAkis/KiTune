package app.vitune.android.utils

import android.annotation.SuppressLint
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlin.math.sqrt

private const val CHUNKS_PER_SECOND = 10
private const val BYTES_PER_SAMPLE = 2

@SuppressLint("MissingPermission")
fun microphoneAudio(sampleRate: Int, seconds: Int): Flow<ByteArray> = flow {
    val chunkSize = sampleRate * BYTES_PER_SAMPLE / CHUNKS_PER_SECOND
    val minBufferSize = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    )
    val recorder = AudioRecord(
        MediaRecorder.AudioSource.VOICE_RECOGNITION,
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        AudioFormat.ENCODING_PCM_16BIT,
        maxOf(minBufferSize, chunkSize * 4)
    )

    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED) { "The microphone is not available" }
        recorder.startRecording()

        repeat(seconds * CHUNKS_PER_SECOND) {
            val chunk = ByteArray(chunkSize)
            val read = recorder.read(chunk, 0, chunk.size)
            check(read > 0) { "Reading from the microphone failed: $read" }
            emit(chunk.copyOf(read))
        }
    } finally {
        recorder.release()
    }
}.flowOn(Dispatchers.IO)

val ByteArray.audioLevel: Float
    get() {
        val samples = size / BYTES_PER_SAMPLE
        if (samples == 0) return 0f

        var sum = 0.0
        for (index in 0 until samples) {
            val low = this[index * BYTES_PER_SAMPLE].toInt() and 0xFF
            val high = this[index * BYTES_PER_SAMPLE + 1].toInt()
            val sample = ((high shl 8) or low) / Short.MAX_VALUE.toDouble()
            sum += sample * sample
        }
        return sqrt(sqrt(sum / samples)).toFloat().coerceIn(0f, 1f)
    }
