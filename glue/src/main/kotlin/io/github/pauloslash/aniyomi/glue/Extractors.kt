package io.github.pauloslash.aniyomi.glue

import eu.kanade.tachiyomi.animesource.model.AnimesPage
import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import eu.kanade.tachiyomi.animesource.model.Video
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.Dispatchers
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ListExtractor.InfoItemsPage
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.MultiInfoItemsCollector
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.channel.ChannelExtractor
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItemsCollector
import org.schabi.newpipe.extractor.channel.ChannelTabExtractor
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.kiosk.KioskExtractor
import org.schabi.newpipe.extractor.linkhandler.ChannelTabs
import org.schabi.newpipe.extractor.linkhandler.LinkHandler
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.playlist.PlaylistExtractor
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItemsCollector
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.search.filter.Filter
import org.schabi.newpipe.extractor.search.filter.FilterItem
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.Description
import org.schabi.newpipe.extractor.stream.StreamExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItemsCollector
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream

private fun pageNumber(page: Page?): Int = page?.id?.toIntOrNull() ?: 1

private fun nextPage(url: String, current: Int, hasNext: Boolean): Page? =
    if (hasNext) Page(url, (current + 1).toString()) else null

private fun noSourcesMessage(): String =
    if (!AniyomiRuntime.hasRepositories()) {
        "Adicione um repositório de extensões do Aniyomi em Configurações → Plugins → Aniyomi"
    } else {
        "Nenhuma extensão carregada: confira os repositórios, as extensões e os idiomas " +
            "nas configurações do plugin Aniyomi"
    }

// ---------------------------------------------------------------------------------------------
// Kiosks
// ---------------------------------------------------------------------------------------------

/** "Fontes": every loaded source, as channels. */
class SourcesKiosk(service: StreamingService, linkHandler: ListLinkHandler, kioskId: String) :
    KioskExtractor<ChannelInfoItem>(service, linkHandler, kioskId) {
    private var sources: List<LoadedSource> = emptyList()

    override fun onFetchPage(downloader: Downloader) {
        sources = AniyomiRuntime.sources()
        if (sources.isEmpty()) throw ContentNotAvailableException(noSourcesMessage())
    }

    override fun getName(): String = id

    override fun getInitialPage(): InfoItemsPage<ChannelInfoItem> {
        val collector = ChannelInfoItemsCollector(serviceId)
        // the list hidden by the setting: only the menu sources (with their numbers of the whole list)
        val allowed = AniyomiRuntime.allowedIds()
        menuOrder(sources).forEachIndexed { i, s ->
            if (allowed == null || s.id in allowed) collector.commit(SourceItem(s, i + 1))
        }
        return InfoItemsPage(collector, null)
    }

    override fun getPage(page: Page?): InfoItemsPage<ChannelInfoItem> = InfoItemsPage.emptyPage()
}

/** Popular or latest anime of one source. */
class AnimeListKiosk(
    service: StreamingService,
    linkHandler: ListLinkHandler,
    kioskId: String,
    private val sourceId: Long,
    private val tab: String,
) : KioskExtractor<InfoItem>(service, linkHandler, kioskId) {
    override fun onFetchPage(downloader: Downloader) {}
    override fun getName(): String = id
    override fun getInitialPage(): InfoItemsPage<InfoItem> = getPage(null)

    override fun getPage(page: Page?): InfoItemsPage<InfoItem> {
        val number = pageNumber(page)
        val s = AniyomiRuntime.source(sourceId)
        val result = Anime.list(s, tab, number)
        val collector = MultiInfoItemsCollector(serviceId)
        Singles.items(result.animes.map { s to it }).forEach { collector.commit(it) }
        return InfoItemsPage(collector, nextPage(url, number, result.hasNextPage))
    }
}

// ---------------------------------------------------------------------------------------------
// Source = channel (its anime are in the "Playlists" tab)
// ---------------------------------------------------------------------------------------------

class SourceChannelExtractor(service: StreamingService, linkHandler: ListLinkHandler) :
    ChannelExtractor(service, linkHandler) {
    private lateinit var s: LoadedSource
    private val sourceId = linkHandler.id.toLong()

    override fun onFetchPage(downloader: Downloader) {
        s = AniyomiRuntime.source(sourceId)
    }

    override fun getName(): String = SourceItem.displayName(s)
    override fun getAvatarUrl(): String? = PluginVpn.media(s.iconUrl)
    override fun getSubscriberCount(): Long = UNKNOWN_SUBSCRIBER_COUNT
    override fun getDescription(): String =
        "Extensão ${s.extensionName} (${s.pkg}), idioma ${s.lang}. Os animes estão na aba Playlists."

    override fun getTabs(): List<ListLinkHandler> {
        val factory = service.channelTabLHFactory
        val tabs = mutableListOf(
            factory.fromQuery(
                sourceId.toString(),
                listOf(FilterItem(Filter.ITEM_IDENTIFIER_UNKNOWN, ChannelTabs.PLAYLISTS)),
                null,
            ),
        )
        return tabs
    }

    // the "Videos" tab only holds streams; the anime are playlists, see getTabs()
    override fun getInitialPage(): InfoItemsPage<StreamInfoItem> =
        InfoItemsPage(StreamInfoItemsCollector(serviceId), null)

    override fun getPage(page: Page?): InfoItemsPage<StreamInfoItem> = InfoItemsPage.emptyPage()
}

class SourceTabExtractor(service: StreamingService, linkHandler: ListLinkHandler) :
    ChannelTabExtractor(service, linkHandler) {
    private val sourceId = linkHandler.id.toLong()

    override fun onFetchPage(downloader: Downloader) {}

    override fun getInitialPage(): InfoItemsPage<InfoItem> = getPage(null)

    override fun getPage(page: Page?): InfoItemsPage<InfoItem> {
        val number = pageNumber(page)
        val s = AniyomiRuntime.source(sourceId)
        val tab = if (Urls.parse(url)?.tab == Urls.TAB_LATEST) Urls.TAB_LATEST else Urls.TAB_POPULAR
        val result = Anime.list(s, tab, number)
        val collector = MultiInfoItemsCollector(serviceId)
        Singles.items(result.animes.map { s to it }).forEach { collector.commit(it) }
        return InfoItemsPage(collector, nextPage(url, number, result.hasNextPage))
    }
}

// ---------------------------------------------------------------------------------------------
// Anime = playlist of episodes
// ---------------------------------------------------------------------------------------------

class AnimePlaylistExtractor(service: StreamingService, linkHandler: ListLinkHandler) :
    PlaylistExtractor(service, linkHandler) {
    private val parsed = Urls.parse(linkHandler.url) ?: throw ExtractionException("Bad url")
    private lateinit var s: LoadedSource
    private lateinit var anime: SAnime
    private var episodes: List<SEpisode> = emptyList()

    override fun onFetchPage(downloader: Downloader) {
        s = AniyomiRuntime.source(parsed.sourceId!!)
        val base = Anime.anime(parsed.require("u"), parsed.param("t") ?: "", parsed.param("th"))
        anime = Anime.details(s, base)
        episodes = Anime.episodes(s, anime)
    }

    override fun getName(): String = anime.title
    override fun getThumbnailUrl(): String = Covers.of(s, anime.thumbnail_url) ?: ""
    override fun getBannerUrl(): String = Covers.of(s, anime.background_url) ?: ""
    override fun getUploaderUrl(): String = Urls.source(s.id)
    override fun getUploaderName(): String = s.name
    override fun getUploaderAvatarUrl(): String = PluginVpn.media(s.iconUrl) ?: ""
    override fun isUploaderVerified(): Boolean = false
    override fun getStreamCount(): Long = episodes.size.toLong()

    override fun getInitialPage(): InfoItemsPage<StreamInfoItem> {
        val collector = StreamInfoItemsCollector(serviceId)
        episodes.forEach {
            collector.commit(EpisodeItem(s, it, anime.url, anime.title, anime.thumbnail_url))
        }
        return InfoItemsPage(collector, null)
    }

    override fun getPage(page: Page?): InfoItemsPage<StreamInfoItem> = InfoItemsPage.emptyPage()
}

// ---------------------------------------------------------------------------------------------
// Episode = stream
// ---------------------------------------------------------------------------------------------

class EpisodeStreamExtractor(service: StreamingService, linkHandler: LinkHandler) :
    StreamExtractor(service, linkHandler) {
    private val parsed = Urls.parse(linkHandler.url) ?: throw ExtractionException("Bad url")
    private lateinit var s: LoadedSource
    private var videos: List<Video> = emptyList()
    private var hlsByUrl: Map<String, Boolean> = emptyMap()

    override fun onFetchPage(downloader: Downloader) {
        s = AniyomiRuntime.source(parsed.sourceId!!)
        val episode = SEpisode.create().apply {
            url = parsed.require("u")
            name = parsed.param("n") ?: ""
        }
        val found = Anime.videos(s, episode)
        val limit = AniyomiRuntime.qualityLimit(s)
        hlsByUrl = Anime.probeHls(found.take(PROBE_LIMIT).map { it.videoUrl to headersOf(it) })
        // with a quality limit, an HLS playlist is split into its resolutions
        val expanded = if (limit == null) found else Anime.expandHls(found, { hlsByUrl[it.videoUrl] == true }, ::headersOf)
        // the resolutions of a split playlist are HLS too
        hlsByUrl = hlsByUrl + expanded.filter { it !in found }.associate { it.videoUrl to true }
        videos = QualityCap.apply(expanded, limit)
        if (videos.isEmpty()) {
            throw ContentNotAvailableException("A fonte ${s.name} não encontrou vídeos para este episódio")
        }
    }

    override fun getName(): String =
        episodeTitle(parsed.param("t") ?: "", parsed.param("n") ?: "")

    override fun getThumbnailUrl(): String = Covers.of(s, parsed.param("th"), whole = true) ?: ""
    override fun getUploaderUrl(): String = Urls.source(s.id)
    override fun getUploaderName(): String = parsed.param("t")?.takeIf { it.isNotBlank() } ?: s.name
    override fun getUploaderAvatarUrl(): String = PluginVpn.media(s.iconUrl) ?: ""
    override fun getDescription(): Description =
        Description("${s.name} · ${s.extensionName}", Description.PLAIN_TEXT)
    override fun getStreamType(): StreamType = StreamType.VIDEO_STREAM
    override fun getLength(): Long = 0
    override fun getAudioStreams(): List<AudioStream> = emptyList()
    override fun getVideoOnlyStreams(): List<VideoStream> = emptyList()
    override fun isSupportComments(): Boolean = false
    override fun isSupportRelatedItems(): Boolean = false
    override fun getRelatedStreams(): StreamInfoItemsCollector? = null

    private fun headersOf(video: Video): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        s.source.let { src ->
            (src as? eu.kanade.tachiyomi.animesource.online.AnimeHttpSource)?.headers?.forEach { (k, v) -> map[k] = v }
        }
        video.headers?.forEach { (k, v) -> map[k] = v }
        return map
    }

    override fun getVideoStreams(): List<VideoStream> = videos.mapIndexed { index, video ->
        val url = video.videoUrl
        val path = url.substringBefore('?').lowercase()
        // many hosts disguise HLS playlists (e.g. as .jpg): trust the probe when there is one
        val hls = hlsByUrl[url] ?: (".m3u8" in path || "m3u8" in url.lowercase())
        VideoStream.Builder()
            .setId("aniyomi-$index")
            // through the plugin's server while the VPN is on (the app's player loads it itself)
            .setContent(PluginVpn.media(url, headersOf(video)) ?: url, true)
            .setDeliveryMethod(if (hls) DeliveryMethod.HLS else DeliveryMethod.PROGRESSIVE_HTTP)
            .setMediaFormat(
                when {
                    // (HLS as the app's own: without a format its download window closes the app)
                    !hls && path.endsWith(".webm") -> MediaFormat.WEBM
                    else -> MediaFormat.MPEG_4
                },
            )
            .setCodec(if (hls) "hls" else "")
            .setIsVideoOnly(false)
            .setResolution(video.videoTitle.ifBlank { video.resolution?.let { "${it}p" } ?: "?" })
            .setRequestHeaders(headersOf(video))
            .build()
    }

    override fun getSubtitlesDefault(): List<SubtitlesStream> {
        val seen = HashSet<String>()
        return videos.flatMap { video -> video.subtitleTracks.map { video to it } }
            .filter { (_, track) -> seen.add(track.url) }
            .mapIndexedNotNull { index, (video, track) ->
                val lower = track.url.substringBefore('?').lowercase()
                val format = when {
                    lower.endsWith(".srt") -> MediaFormat.SRT
                    lower.endsWith(".ttml") || lower.endsWith(".xml") -> MediaFormat.TTML
                    else -> MediaFormat.VTT
                }
                runCatching {
                    SubtitlesStream.Builder()
                        .setId("sub-$index")
                        .setContent(PluginVpn.media(track.url, headersOf(video)) ?: track.url, true)
                        .setMediaFormat(format)
                        .setDeliveryMethod(DeliveryMethod.PROGRESSIVE_HTTP)
                        .setLanguageCode(track.lang.ifBlank { "und" })
                        .setAutoGenerated(false)
                        .setRequestHeaders(headersOf(video))
                        .build()
                }.getOrNull()
            }
    }
}

// ---------------------------------------------------------------------------------------------
// Search: every source at once
// ---------------------------------------------------------------------------------------------

private const val PROBE_LIMIT = 8

class AniyomiSearchExtractor(service: StreamingService, linkHandler: SearchQueryHandler) :
    SearchExtractor(service, linkHandler) {

    override fun onFetchPage(downloader: Downloader) {}
    override fun getSearchSuggestion(): String = ""
    override fun isCorrectedSearch(): Boolean = false

    override fun getInitialPageInternal(): InfoItemsPage<InfoItem> {
        // the source filter of the search screen (none: every source)
        val only = Urls.parse(url)?.param("s")?.toLongOrNull()
        return search(1, AniyomiRuntime.sources().map { it.id }.filter { only == null || it == only })
    }

    override fun getPageInternal(page: Page?): InfoItemsPage<InfoItem> {
        val ids = page?.ids?.mapNotNull { it.toLongOrNull() } ?: emptyList()
        return search(pageNumber(page), ids)
    }

    private fun search(number: Int, sourceIds: List<Long>): InfoItemsPage<InfoItem> {
        val allowed = AniyomiRuntime.allowedIds()
        val sources = AniyomiRuntime.sources().filter { it.id in sourceIds && (allowed == null || it.id in allowed) }
        if (sources.isEmpty() && number == 1) throw ContentNotAvailableException(noSourcesMessage())
        val query = searchString
        val gate = Semaphore(PARALLEL)
        val results: List<Pair<LoadedSource, AnimesPage?>> = runBlocking(Dispatchers.IO) {
            sources.map { s ->
                async {
                    s to gate.withPermit {
                        withTimeoutOrNull(TIMEOUT_MS) {
                            runCatching {
                                s.source.getSearchAnime(number, query, s.source.getFilterList())
                            }.getOrNull()
                        }
                    }
                }
            }.awaitAll()
        }
        val collector = MultiInfoItemsCollector(serviceId)
        // interleave the sources, so that the first results of each one come first
        val lists = results.mapNotNull { (s, page) -> page?.let { s to it.animes } }
        val longest = lists.maxOfOrNull { it.second.size } ?: 0
        val ordered = ArrayList<Pair<LoadedSource, SAnime>>()
        for (i in 0 until longest) {
            for ((s, animes) in lists) {
                animes.getOrNull(i)?.let { ordered += s to it }
            }
        }
        Singles.items(ordered).forEach { collector.commit(it) }
        val withMore = results.filter { it.second?.hasNextPage == true }.map { it.first.id.toString() }
        val next = if (withMore.isEmpty()) null else {
            Page(url, (number + 1).toString(), withMore, null, null)
        }
        return InfoItemsPage(collector, next)
    }

    companion object {
        private const val PARALLEL = 6
        private const val TIMEOUT_MS = 25_000L
    }
}
