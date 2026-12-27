package app.vitune.providers.innertube.requests

import app.vitune.providers.innertube.Innertube
import app.vitune.providers.innertube.models.Context
import app.vitune.providers.innertube.models.PlayerResponse
import app.vitune.providers.innertube.models.bodies.PlayerBody
import app.vitune.providers.utils.runCatchingCancellable
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.request.parameter
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.util.generateNonceSuspend
import kotlinx.coroutines.CancellationException

private suspend fun Innertube.requestPlayer(
    body: PlayerBody,
    refreshVisitorData: Boolean = false,
    baseContext: Context = Context.DefaultVisionOS
): PlayerResponse {
    val context = visitorData(context = baseContext, refresh = refreshVisitorData)
        ?.let { baseContext.copy(client = baseContext.client.copy(defaultVisitorData = it)) }
        ?: baseContext
    val cpn = generateNonceSuspend(16)

    return client.post(if (context.client.music) PLAYER_MUSIC else PLAYER) {
        setBody(
            body.copy(
                context = context,
                cpn = cpn
            )
        )

        context.apply()

        parameter("t", generateNonceSuspend(12))
        header("X-Goog-Api-Format-Version", "2")
        parameter("id", body.videoId)
    }.body<PlayerResponse>().copy(
        cpn = cpn,
        context = context
    )
}

private val PlayerResponse.isValid
    get() = playabilityStatus?.status == "OK" &&
        streamingData?.adaptiveFormats?.any { it.url != null } == true

private val PlayerResponse.isUnplayable
    get() = playabilityStatus?.status == "UNPLAYABLE"

suspend fun Innertube.player(body: PlayerBody): Result<PlayerResponse>? = runCatchingCancellable {
    val first = runCatchingCancellable { requestPlayer(body) }
        ?.getOrNull()

    val fallback = first?.takeIf { it.isUnplayable }?.let {
        runCatchingCancellable { requestPlayer(body, baseContext = Context.DefaultIOSProducer) }
            ?.getOrNull()
    }

    first?.takeIf { it.isValid }
        ?: fallback?.takeIf { it.isValid }
        ?: runCatchingCancellable { requestPlayer(body, refreshVisitorData = true) }
            ?.getOrElse { first ?: throw it }
        ?: throw CancellationException()
}
