@file:OptIn(UnstableApi::class)

package app.vitune.android.service

import android.system.ErrnoException
import android.system.OsConstants
import androidx.annotation.OptIn
import androidx.annotation.StringRes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource.HttpDataSourceException
import androidx.media3.datasource.HttpDataSource.InvalidResponseCodeException
import androidx.media3.datasource.cache.Cache
import app.vitune.android.R
import com.chaquo.python.PyException
import io.ktor.client.plugins.ResponseException
import kotlinx.coroutines.TimeoutCancellationException
import org.schabi.newpipe.extractor.exceptions.AccountTerminatedException
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.UnsupportedContentInCountryException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException
import java.io.EOFException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.nio.channels.UnresolvedAddressException
import javax.net.ssl.SSLException

internal const val HTTP_FORBIDDEN = 403
private const val HTTP_TOO_MANY_REQUESTS = 429
private const val MAX_SUMMARY_LENGTH = 140

enum class PlaybackFailure(@StringRes val message: Int) {
    AgeRestricted(R.string.error_age_restricted),
    Private(R.string.error_private),
    Paid(R.string.error_paid),
    RegionBlocked(R.string.error_region_blocked),
    Removed(R.string.error_source_deleted),
    BotCheck(R.string.error_bot_check),
    LoginRequired(R.string.error_server_restrictions),
    Unavailable(R.string.error_unavailable),
    RateLimited(R.string.error_rate_limited),
    IdMismatch(R.string.error_id_mismatch),
    Rejected(R.string.error_rejected),
    ServerError(R.string.error_server),
    Offline(R.string.error_offline),
    Unreachable(R.string.error_network),
    Timeout(R.string.error_timeout),
    SecureConnection(R.string.error_secure_connection),
    ConnectionLost(R.string.error_connection_lost),
    Storage(R.string.error_storage),
    NoAudioFormat(R.string.error_unplayable),
    DamagedData(R.string.error_damaged_data),
    UnsupportedFormat(R.string.error_unsupported_format),
    AudioOutput(R.string.error_audio_output),
    ExtractorFailed(R.string.error_extractor),
    Unknown(R.string.error_unknown_playback)
}

class OfflineException(cause: Throwable) : IOException("No validated network", cause)

class StreamUnavailableException(
    val failure: PlaybackFailure,
    message: String
) : Exception(message)

class ExtractorAttempt(val extractor: String, val error: Throwable)

class StreamResolutionException(val attempts: List<ExtractorAttempt>) :
    Exception("All extractors failed", attempts.firstOrNull()?.error) {
    init {
        attempts.drop(1).forEach { addSuppressed(it.error) }
    }
}

fun playabilityFailure(status: String?, reason: String?) = failureFromText(reason) ?: when (status) {
    "LOGIN_REQUIRED" -> PlaybackFailure.LoginRequired
    "AGE_CHECK_REQUIRED", "AGE_VERIFICATION_REQUIRED", "CONTENT_CHECK_REQUIRED" ->
        PlaybackFailure.AgeRestricted

    "ERROR", "UNPLAYABLE", "LIVE_STREAM_OFFLINE" -> PlaybackFailure.Unavailable
    "OK" -> PlaybackFailure.NoAudioFormat
    else -> PlaybackFailure.ExtractorFailed
}

private val textFailures = listOf(
    PlaybackFailure.NoAudioFormat to listOf("requested format is not available"),
    PlaybackFailure.BotCheck to listOf("not a bot"),
    PlaybackFailure.RateLimited to listOf("error 429", "too many requests", "rate-limit", "try again later"),
    PlaybackFailure.Unreachable to listOf("failed to resolve", "name resolution", "no address associated"),
    PlaybackFailure.Timeout to listOf("timed out"),
    PlaybackFailure.AgeRestricted to listOf("confirm your age", "age-restricted", "inappropriate for some"),
    PlaybackFailure.Private to listOf("private video", "video is private"),
    PlaybackFailure.Paid to listOf("members-only", "members only", "premium", "payment", "purchase"),
    PlaybackFailure.RegionBlocked to listOf("your country", "your location", "your region"),
    PlaybackFailure.Removed to listOf("removed", "terminated", "deleted", "no longer available"),
    PlaybackFailure.Unavailable to listOf("unavailable", "not available"),
    PlaybackFailure.LoginRequired to listOf("sign in")
)

private fun failureFromText(text: String?): PlaybackFailure? {
    val lowercase = text?.lowercase() ?: return null
    return textFailures.firstOrNull { (_, needles) -> needles.any { it in lowercase } }?.first
}

private fun failureFromStatus(status: Int) = when (status) {
    HTTP_FORBIDDEN -> PlaybackFailure.Rejected
    HTTP_TOO_MANY_REQUESTS -> PlaybackFailure.RateLimited
    else -> PlaybackFailure.ServerError
}

private val Throwable.directFailure: PlaybackFailure?
    get() = when (this) {
        is OfflineException -> PlaybackFailure.Offline
        is StreamUnavailableException -> failure
        is UnknownHostException, is UnresolvedAddressException,
        is ConnectException, is NoRouteToHostException -> PlaybackFailure.Unreachable

        is AgeRestrictedContentException -> PlaybackFailure.AgeRestricted
        is PrivateContentException -> PlaybackFailure.Private
        is PaidContentException, is YoutubeMusicPremiumContentException -> PlaybackFailure.Paid
        is GeographicRestrictionException, is UnsupportedContentInCountryException ->
            PlaybackFailure.RegionBlocked

        is AccountTerminatedException -> PlaybackFailure.Removed
        is ContentNotAvailableException -> failureFromText(message) ?: PlaybackFailure.Unavailable
        is SignInConfirmNotBotException -> PlaybackFailure.BotCheck
        is ReCaptchaException -> PlaybackFailure.RateLimited
        is InvalidResponseCodeException -> failureFromStatus(responseCode)
        is ResponseException -> failureFromStatus(response.status.value)
        is SocketTimeoutException, is TimeoutCancellationException -> PlaybackFailure.Timeout
        is SSLException -> PlaybackFailure.SecureConnection
        is SocketException, is EOFException, is HttpDataSourceException -> PlaybackFailure.ConnectionLost
        is Cache.CacheException -> PlaybackFailure.Storage
        is ErrnoException -> PlaybackFailure.Storage.takeIf { errno == OsConstants.ENOSPC }
        is PyException -> failureFromText(message)
        else -> null
    }

private fun Throwable.related(): Sequence<Throwable> = sequence {
    val seen = mutableSetOf<Throwable>()
    val pending = ArrayDeque(listOf(this@related))

    while (pending.isNotEmpty()) {
        val next = pending.removeFirst()
        if (!seen.add(next)) continue

        yield(next)
        next.cause?.let(pending::add)
        pending.addAll(next.suppressed)
    }
}

private val PlaybackException.codeFailure
    get() = when (errorCode) {
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED -> PlaybackFailure.ConnectionLost
        PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> PlaybackFailure.Timeout
        PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED -> PlaybackFailure.DamagedData
        in PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED..
            PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED -> PlaybackFailure.UnsupportedFormat

        PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED,
        PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED -> PlaybackFailure.AudioOutput

        else -> null
    }

val PlaybackException.failure: PlaybackFailure
    get() {
        val related = related().toList()

        return related.mapNotNull { it.directFailure }.minOrNull()
            ?: codeFailure
            ?: PlaybackFailure.ExtractorFailed.takeIf { related.any { it is StreamResolutionException } }
            ?: PlaybackFailure.Unknown
    }

private val urlRegex = Regex("""https?://\S+""")

val Throwable.summary: String
    get() {
        val root = generateSequence(this) { it.cause }.take(16).last()
        val text = root.message?.lineSequence()?.firstOrNull().orEmpty().replace(urlRegex, "<url>")
        val name = root.javaClass.simpleName.takeUnless { root is StreamUnavailableException }

        return listOfNotNull(name, text.takeIf { it.isNotBlank() })
            .joinToString(": ")
            .take(MAX_SUMMARY_LENGTH)
    }

val PlaybackException.detail: String
    get() = related().filterIsInstance<StreamResolutionException>().firstOrNull()
        ?.attempts
        ?.joinToString("\n") { "${it.extractor}: ${it.error.summary}" }
        ?: "$errorCodeName\n$summary"
