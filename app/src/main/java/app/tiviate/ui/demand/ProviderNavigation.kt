// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.selects.onTimeout
import kotlinx.coroutines.selects.select

/** These are metadata requests for a single episode. Only the selected video starts playback. */
internal data class ResolvedChoice(val host: Title, val videos: List<Title>)

private fun denied(e: Exception): Boolean =
    listOf("401", "403", "429", "subscription").any { e.message.orEmpty().contains(it, true) }

@OptIn(ExperimentalCoroutinesApi::class)
internal suspend fun chooseServer(
    preferred: Title, others: List<Title>, automatic: Boolean, slowHosts: Boolean,
    load: suspend (Title) -> List<Title>
): ResolvedChoice = coroutineScope {
    val candidates = (listOf(preferred) + if (automatic) others else emptyList())
        .filter { it.kind == "server" }.distinctBy { it.link }.take(5)
    val answers = Channel<Pair<Title, Result<List<Title>>>>(candidates.size)
    var failure: Exception? = null
    val jobs = mutableListOf<Job>()
    var pending = 0
    fun start() {
        val item = candidates[jobs.size]
        pending++
        jobs += launch {
            val data = try {
                Result.success(load(item))
            } catch (e: CancellationException) {
                currentCoroutineContext().ensureActive()
                Result.failure(Problem("This server stopped responding."))
            } catch (e: Exception) {
                Result.failure(e)
            }
            answers.send(item to data)
        }
    }
    try {
        if (candidates.isNotEmpty()) start()
        while (pending > 0) {
            // Start one more metadata lookup only if the preferred AsiaFlix server is slow.
            val canOverlap = slowHosts && pending < 3 && jobs.size < candidates.size
            // Select atomically so a reply arriving at the deadline cannot be lost.
            val result = select<Pair<Title, Result<List<Title>>>?> {
                answers.onReceive { it }
                if (canOverlap) onTimeout(1500L) { null }
            }
            if (result == null) {
                start()
                continue
            }
            pending--
            val (host, outcome) = result
            val error = outcome.exceptionOrNull() as? Exception
            if (error != null) {
                if (denied(error)) throw error
                if (failure == null) failure = error
            }
            val files = outcome.getOrNull().orEmpty()
            if (files.isNotEmpty()) return@coroutineScope ResolvedChoice(host, files)
            if (jobs.size < candidates.size) start()
        }
        throw failure ?: Problem("No playable video was available. Try a different episode.")
    } finally {
        jobs.forEach { it.cancel() }
    }
}

/** Preserve the full episode number, including specials such as 10.5. */
private fun Title.episodeCode() = link.substringAfterLast("/ep-", "").substringBefore("-")
internal fun matchingEpisode(ref: Title, group: List<Title>): Title? {
    val code = ref.episodeCode()
    if (ref.source != "kaa" || code.isBlank()) return null
    return group.singleOrNull {
        it.kind == "episode" && it.source == ref.source &&
        it.link.substringBeforeLast("/ep-") == ref.link.substringBeforeLast("/ep-") &&
        it.episodeCode() == code
    }
}

internal fun alternateQuery(term: String): String? {
    val match = Regex("""(?i)^(dr|mr|mrs|ms|prof|st)(?:\.\s*|\s+)(.+)$""").matchEntire(term.trim()) ?: return null
    val name = match.groupValues[1].lowercase().replaceFirstChar { it.uppercase() }
    val rest = match.groupValues[2].replaceFirstChar { it.uppercase() }
    return "$name. $rest".takeIf { it != term }
}

/** A second language may be listed as a separate release. Match the same season and exact episode. */
internal suspend fun Sources.alternateEdition(request: PlayRequest, failover: Boolean): PlayRequest {
    val ref = request.ref
    require(request.owner.id == "kaa" && ref.kind == "episode" && request.offline == null)
    val url = ref.link.substringBeforeLast("/ep-", "")
    require(url.isNotBlank() && ref.type in setOf("English", "Japanese"))
    val english = ref.type == "Japanese"
    val show = Title(ref.detail.substringAfter(" · "), "show", url, image = ref.image, source = ref.source)
    val series = browse(request.owner, show, dub = english)
    val item = matchingEpisode(ref, series)?.takeIf {
        it.type == (if (english) "English" else "Japanese") && it.link != ref.link
    } ?: throw Problem("No matching language version for this episode.")
    val other = resolveEpisode(request.owner, item, series, failover, english)
    if (other.item.kind != "play") throw Problem("No native player for this version.")
    // Keep the original soft captions available when the dub has no matching language.
    val video = other.item.media ?: return other
    val missing = request.item.media?.subtitleTracks.orEmpty().filter { old ->
        old.url.startsWith("https://") && video.subtitleTracks.none { it.lang.equals(old.lang, true) }
    }
    if (missing.isEmpty()) return other
    return other.copy(item = other.item.copy(media = video.copy(subtitleTracks = video.subtitleTracks + missing)))
}
