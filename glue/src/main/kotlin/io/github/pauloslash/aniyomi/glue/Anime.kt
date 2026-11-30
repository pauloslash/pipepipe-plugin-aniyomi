package io.github.pauloslash.aniyomi.glue

import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.FetchType
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.schabi.newpipe.extractor.exceptions.ExtractionException

/** Blocking calls into the extensions (extractors already run on background threads). */
object Anime {
    private const val TIMEOUT_MS = 60_000L
    private const val MAX_HOSTERS = 10
    private const val MAX_SEASONS = 30

    fun <T> call(what: String, block: suspend () -> T): T = try {
        runBlocking { withTimeout(TIMEOUT_MS) { block() } }
    } catch (e: ExtractionException) {
        throw e
    } catch (e: Exception) {
        throw ExtractionException("$what: ${e.message ?: e.javaClass.simpleName}", e)
    }

    fun list(s: LoadedSource, tab: String, page: Int): AnimesPage = call("Lista de ${s.name}") {
        if (tab == Urls.TAB_LATEST) s.source.getLatestUpdates(page) else s.source.getPopularAnime(page)
    }

    fun anime(url: String, title: String, thumbnail: String?): SAnime = SAnime.create().apply {
        this.url = url
        this.title = title
        this.thumbnail_url = thumbnail
    }

    fun details(s: LoadedSource, anime: SAnime): SAnime = runCatching {
        call("Detalhes") { s.source.getAnimeDetails(anime) }
    }.getOrNull()?.also {
        // details may leave out what the list had
        // (extensions often return a new SAnime with only the details set)
        if (runCatching { it.url }.getOrNull().isNullOrEmpty()) it.url = anime.url
        if (runCatching { it.title }.getOrNull().isNullOrEmpty()) it.title = anime.title
        if (it.thumbnail_url.isNullOrEmpty()) it.thumbnail_url = anime.thumbnail_url
    } ?: anime

    /** Episodes in watching order (first episode first). */
    fun episodes(s: LoadedSource, anime: SAnime): List<SEpisode> = call("Episódios") {
        val list = if (anime.fetch_type == FetchType.Seasons) {
            s.source.getSeasonList(anime).take(MAX_SEASONS).flatMap { season ->
                runCatching { s.source.getEpisodeList(season) }.getOrDefault(emptyList())
            }
        } else {
            s.source.getEpisodeList(anime)
        }
        if (list.size > 1 && list.all { it.episode_number >= 0 } &&
            list.map { it.episode_number }.distinct().size == list.size
        ) {
            list.sortedBy { it.episode_number }
        } else if (list.size > 1 && list.first().episode_number > list.last().episode_number) {
            list.reversed()
        } else {
            list
        }
    }

    /** The playable videos of an episode, best first as the extension sorts them. */
    fun videos(s: LoadedSource, episode: SEpisode): List<Video> = call("Vídeos") {
        val source = s.source
        suspend fun viaVideos(): List<Video> = source.getVideoList(episode)
        suspend fun viaHosters(): List<Video> {
            var hosters = source.getHosterList(episode)
            if (source is AnimeHttpSource) hosters = with(source) { hosters.sortHosters() }
            return hosters.take(MAX_HOSTERS).flatMap { hoster ->
                runCatching { hoster.videoList ?: source.getVideoList(hoster) }
                    .getOrDefault(emptyList())
            }
        }
        val primary: suspend () -> List<Video>
        val fallback: suspend () -> List<Video>
        if (s.libVersion >= 16) {
            primary = ::viaHosters
            fallback = ::viaVideos
        } else {
            primary = ::viaVideos
            fallback = ::viaHosters
        }
        var videos = try {
            primary()
        } catch (e: UnsupportedOperationException) {
            fallback()
        } catch (e: IllegalStateException) {
            fallback()
        }
        if (source is AnimeHttpSource) {
            videos = with(source) { videos.sortVideos() }
        }
        videos.mapNotNull { video ->
            if (hasUrl(video)) return@mapNotNull video
            val http = source as? AnimeHttpSource ?: return@mapNotNull null
            val resolved = runCatching { http.resolveVideo(video) }.getOrNull() ?: video
            if (!hasUrl(resolved)) {
                runCatching { http.getVideoUrl(resolved) }.getOrNull()
                    ?.let { resolved.videoUrl = it }
            }
            resolved.takeIf { hasUrl(it) }
        }
    }

    /**
     * Whether each url serves an HLS playlist, read from its first bytes (null when the probe
     * failed). Hosts often serve HLS under misleading names such as ".jpg".
     */
    fun probeHls(videos: List<Pair<String, Map<String, String>>>): Map<String, Boolean> {
        val client = AniyomiRuntime.network.client.newBuilder()
            .callTimeout(10, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        return runBlocking(kotlinx.coroutines.Dispatchers.IO) {
            videos.distinctBy { it.first }.map { (url, headers) ->
                async {
                    url to runCatching {
                        val request = okhttp3.Request.Builder().url(url).apply {
                            headers.forEach { (k, v) -> header(k, v) }
                            header("Range", "bytes=0-1023")
                        }.build()
                        client.newCall(request).execute().use { response ->
                            val type = response.header("Content-Type").orEmpty().lowercase()
                            val start = response.body.source().let { src ->
                                src.request(16)
                                src.buffer.snapshot().utf8().take(16)
                            }
                            "mpegurl" in type || start.trimStart().startsWith("#EXTM3U")
                        }
                    }.getOrNull()
                }
            }.awaitAll().mapNotNull { (url, hls) -> hls?.let { url to it } }.toMap()
        }
    }

    private fun hasUrl(video: Video) = video.videoUrl.isNotBlank() && video.videoUrl != "null"
}
