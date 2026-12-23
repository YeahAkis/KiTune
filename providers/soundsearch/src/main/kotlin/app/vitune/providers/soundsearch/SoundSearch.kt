package app.vitune.providers.soundsearch

import app.vitune.providers.utils.runCatchingCancellable
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.Response
import okio.BufferedSink
import okio.BufferedSource
import okio.IOException
import java.time.Duration

internal const val LANGUAGE = "en-US"
internal const val COUNTRY = "US"
internal const val CLIENT_VERSION = "8.40.54"

private const val API_KEY = "AIzaSyAOghZGza2MQSZkY_zfZ370N-PUdXEo8AI"
private const val URL =
    "https://embeddedassistant.googleapis.com/google.assistant.embedded.v1.EmbeddedAssistant/YTAssist"
private const val AGENT =
    "com.google.android.apps.youtube.music/$CLIENT_VERSION (Linux; U; Android 14) gzip"
private const val STATUS_OK = "0"

class SoundSearchException(message: String) : IOException(message)

object SoundSearch {
    const val SAMPLE_RATE = 16000

    data class Match(
        val videoId: String,
        val score: Int?
    )

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(Duration.ofSeconds(10))
            .readTimeout(Duration.ofSeconds(25))
            .callTimeout(Duration.ofSeconds(45))
            .build()
    }

    suspend fun search(
        audio: Flow<ByteArray>,
        onHeardEnough: () -> Unit = { }
    ) = runCatchingCancellable {
        withContext(Dispatchers.IO) {
            coroutineScope {
                val body = StreamingBody(configRequest())
                val call = client.newCall(request(body))
                val canceller = launch {
                    try {
                        awaitCancellation()
                    } finally {
                        call.cancel()
                    }
                }

                try {
                    call.execute().use { response ->
                        readMatches(
                            response = response,
                            sink = body.sink,
                            audio = audio,
                            onHeardEnough = onHeardEnough
                        )
                    }
                } finally {
                    canceller.cancel()
                }
            }
        }
    }

    private fun request(body: RequestBody) = Request.Builder()
        .url(URL)
        .header("User-Agent", AGENT)
        .header("Accept-Encoding", "identity")
        .header("TE", "trailers")
        .header("X-Goog-Api-Key", API_KEY)
        .post(body)
        .build()

    private suspend fun readMatches(
        response: Response,
        sink: BufferedSink,
        audio: Flow<ByteArray>,
        onHeardEnough: () -> Unit
    ): List<Match> = coroutineScope {
        if (!response.isSuccessful) throw SoundSearchException("HTTP ${response.code}")

        val sender = sendAudio(audio, sink)

        try {
            val source = response.body.source()

            while (!source.exhausted()) {
                val message = source.readMessage().toSoundSearchResponse()

                if (message.heardEnough) {
                    sender.cancel()
                    onHeardEnough()
                }
                if (message.matches.isNotEmpty()) return@coroutineScope message.matches
            }
        } finally {
            sender.cancel()
        }

        val status = response.header("grpc-status") ?: response.trailers()["grpc-status"]
        if (status != STATUS_OK) throw SoundSearchException("gRPC status $status")

        emptyList()
    }

    private fun CoroutineScope.sendAudio(audio: Flow<ByteArray>, sink: BufferedSink) = launch {
        try {
            sink.use {
                audio.collect { sink.writeMessage(audioRequest(it)) }
            }
        } catch (_: IOException) {
            return@launch
        }
    }
}

private class StreamingBody(private val config: ByteArray) : RequestBody() {
    lateinit var sink: BufferedSink
        private set

    override fun contentType() = "application/grpc".toMediaType()

    override fun isDuplex() = true

    override fun writeTo(sink: BufferedSink) {
        this.sink = sink
        sink.writeMessage(config)
    }
}

private fun BufferedSink.writeMessage(message: ByteArray) {
    writeByte(0)
    writeInt(message.size)
    write(message)
    flush()
}

private fun BufferedSource.readMessage() = run {
    if (readByte().toInt() != 0) throw SoundSearchException("Unexpected compressed message")
    readByteString(readInt().toLong())
}
