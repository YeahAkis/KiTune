package app.vitune.providers.soundsearch

import okio.ByteString
import kotlin.io.encoding.Base64

private const val ENCODING_PCM = 1
private const val PLATFORM_MOBILE = 21
private const val ANDROID_SDK = 34
private const val EVENT_END_OF_UTTERANCE = 1L
private const val MAX_DEPTH = 60

private const val VIDEO_KEY_PREFIX = "EhF2aWRlb1"
private const val VIDEO_KEY_LENGTH = 28
private const val VIDEO_ID_OFFSET = 8
private const val VIDEO_ID_LENGTH = 11

private val matchRegex = "^(\\d{1,3})% match$".toRegex()

internal fun audioRequest(audio: ByteArray) = proto { bytes(1, audio) }

internal fun configRequest() = proto {
    message(2) {
        message(1) {
            int(1, ENCODING_PCM)
            int(2, SoundSearch.SAMPLE_RATE)
        }
        message(2) {
            int(1, ENCODING_PCM)
            int(2, SoundSearch.SAMPLE_RATE)
            int(3, 100)
        }
        message(3) { string(2, LANGUAGE) }
        message(4) {
            string(1, "PLACEHOLDER")
            string(2, "PLACEHOLDER")
        }
        message(10) {
            message(15) {
                message(1) { musicContext() }
                message(4) { soundSearchContext() }
            }
        }
    }
}

private fun ProtoWriter.musicContext() {
    message(1) {
        message(1) {
            string(1, "en")
            string(2, COUNTRY)
            int(16, PLATFORM_MOBILE)
            string(17, CLIENT_VERSION)
            string(18, "Android")
            string(19, "14")
            int(64, ANDROID_SDK)
        }
    }
    bool(4, false)
    message(10) {
        message(1) { bool(13, false) }
        message(3) { }
        message(8) {
            bool(2, false)
            bool(4, false)
        }
        message(13) {
            bool(1, false)
            string(2, "")
        }
    }
    int(11, 1)
    float(13, 0.7f)
    message(19) {
        string(2, LANGUAGE)
        bool(4, true)
    }
    message(24) {
        bool(1, false)
        message(2) {
            int(1, 0)
            int(2, 0)
        }
    }
}

private fun ProtoWriter.soundSearchContext() {
    message(1) {
        int(2, 0)
        string(4, LANGUAGE)
        string(7, COUNTRY)
        int(13, 10)
    }
    message(2) {
        int(1, 5)
        int(2, 0)
    }
}

internal data class SoundSearchResponse(
    val heardEnough: Boolean,
    val matches: List<SoundSearch.Match>
)

internal fun ByteString.toSoundSearchResponse(): SoundSearchResponse {
    val fields = protoFields().orEmpty()

    return SoundSearchResponse(
        heardEnough = fields.any { it.number == 4 && it.varint == EVENT_END_OF_UTTERANCE },
        matches = fields
            .filter { it.number == 7 }
            .flatMap { it.bytes?.strings().orEmpty() }
            .toMatches()
    )
}

private fun List<String>.toMatches(): List<SoundSearch.Match> {
    var score: Int? = null

    return buildList {
        this@toMatches.forEach { text ->
            val percentage = matchRegex.find(text)?.groupValues?.get(1)?.toInt()

            if (percentage != null) score = maxOf(score ?: 0, percentage)
            else text.toVideoId()?.let {
                add(SoundSearch.Match(videoId = it, score = score))
                score = null
            }
        }
    }
        .distinctBy { it.videoId }
        .sortedByDescending { it.score ?: Int.MAX_VALUE }
}

private fun String.toVideoId(): String? {
    if (!startsWith(VIDEO_KEY_PREFIX) || length < VIDEO_KEY_LENGTH) return null

    return runCatching {
        Base64.UrlSafe
            .decode(take(VIDEO_KEY_LENGTH))
            .decodeToString(VIDEO_ID_OFFSET, VIDEO_ID_OFFSET + VIDEO_ID_LENGTH)
    }.getOrNull()
}

private fun ByteString.strings(): List<String> = buildList { collectStrings(this@strings, depth = 0) }

private fun MutableList<String>.collectStrings(bytes: ByteString, depth: Int) {
    if (depth > MAX_DEPTH) return

    bytes.protoFields()?.forEach { field ->
        val value = field.bytes ?: return@forEach

        if (value.size > 1 && value.isPrintable()) add(value.utf8())
        else collectStrings(value, depth + 1)
    }
}

private fun ByteString.isPrintable(): Boolean {
    for (index in 0 until size) if (this[index] !in 0x20..0x7E) return false
    return true
}
