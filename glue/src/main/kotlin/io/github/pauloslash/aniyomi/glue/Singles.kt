package io.github.pauloslash.aniyomi.glue

import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import org.schabi.newpipe.extractor.InfoItemExtractor
import java.util.concurrent.ConcurrentHashMap

/**
 * Many sources list items that have a single episode (a movie, a loose video): showing them as
 * a playlist with one video is useless, so they become the video itself. Items with several
 * episodes stay playlists. Each item's episode list is read once (in parallel) and remembered.
 */
object Singles {
    private const val PARALLEL = 8
    private const val TIMEOUT_MS = 20_000L
    private const val MAX_CACHE = 3000

    /** sourceId|animeUrl -> the only episode, or [MANY] */
    private val cache = ConcurrentHashMap<String, Any>()
    private val MANY = Any()

    fun items(list: List<Pair<LoadedSource, SAnime>>): List<InfoItemExtractor> {
        if (!AniyomiRuntime.singlesAsVideos()) return list.map { (s, a) -> AnimeItem(s, a) }
        val gate = Semaphore(PARALLEL)
        val kinds: List<Any?> = runBlocking(Dispatchers.IO) {
            list.map { (s, anime) ->
                async {
                    val key = "${s.id}|${anime.url}"
                    cache[key] ?: gate.withPermit {
                        withTimeoutOrNull(TIMEOUT_MS) {
                            runCatching { Anime.episodes(s, anime) }.getOrNull()
                        }
                    }?.let { episodes ->
                        val kind: Any = if (episodes.size == 1) episodes[0] else MANY
                        if (cache.size > MAX_CACHE) cache.clear()
                        // an empty list may be a temporary failure: not remembered
                        if (episodes.isNotEmpty()) cache[key] = kind
                        kind
                    }
                }
            }.awaitAll()
        }
        return list.mapIndexed { i, (s, anime) ->
            when (val kind = kinds[i]) {
                is SEpisode -> EpisodeItem(s, kind, anime.url, anime.title, anime.thumbnail_url, single = true)
                else -> AnimeItem(s, anime)
            }
        }
    }
}
