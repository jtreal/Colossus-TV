// Colossus TV. GPL-3.0.
package app.tiviate.player

import androidx.media3.common.C
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.datasource.HttpDataSource

/** Media3 retries loads before reporting them to the app. A 456 needs a manual retry. */
internal object StreamLoadPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long =
        if (httpStatus(info.exception) == 456) C.TIME_UNSET else super.getRetryDelayMsFor(info)
}

/**
 * Failures can contain signed redirect URLs, authentication headers and echoed credentials.
 * Only fixed labels and numbers leave these methods. Never log the response or exception.
 */
internal fun refusalReason(message: String): String? {
    val body = message.lowercase()
    return when {
        "user-agent" in body || "user agent" in body || "user_agent" in body -> "Client identification"
        "expired" in body -> "Expired subscription or link"
        "too many connections" in body || "max connections" in body || "connection limit" in body -> "Connection limit"
        "invalid credentials" in body || "invalid password" in body -> "Sign-in rejected"
        "country" in body || "geo-block" in body -> "Region restriction"
        "ip blocked" in body || "ip banned" in body || "ip address blocked" in body -> "IP restriction"
        "isp lock" in body || "isp mismatch" in body -> "Network restriction"
        "access denied" in body || "forbidden" in body -> "Access denied"
        else -> null
    }
}

internal fun refusalDetail(error: Throwable): String {
    val response = generateSequence(error) { it.cause }.take(12)
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()
    val reply = response?.responseBody ?: ByteArray(0)
    val reason = refusalReason(String(reply, 0, minOf(reply.size, 4096), Charsets.UTF_8))
        ?: response?.responseMessage?.let(::refusalReason)
    return if (reason == null) "HTTP 456 · Check with your provider" else "HTTP 456 · $reason"
}
