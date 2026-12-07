package io.github.pauloslash.aniyomi.glue

import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.StreamingService.ServiceInfo.MediaCapability
import org.schabi.newpipe.extractor.channel.ChannelExtractor
import org.schabi.newpipe.extractor.channel.ChannelTabExtractor
import org.schabi.newpipe.extractor.comments.CommentsExtractor
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.kiosk.KioskList
import org.schabi.newpipe.extractor.linkhandler.LinkHandler
import org.schabi.newpipe.extractor.linkhandler.LinkHandlerFactory
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandler
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory
import org.schabi.newpipe.extractor.playlist.PlaylistExtractor
import org.schabi.newpipe.extractor.plugin.PluginContext
import org.schabi.newpipe.extractor.search.SearchExtractor
import org.schabi.newpipe.extractor.stream.StreamExtractor
import org.schabi.newpipe.extractor.subscription.SubscriptionExtractor
import org.schabi.newpipe.extractor.suggestion.SuggestionExtractor

/** Called by the shim through reflection; must stay cheap (it runs when the app starts). */
object AniyomiServiceFactory {
    @JvmStatic
    fun create(serviceId: Int, context: PluginContext): StreamingService {
        AniyomiRuntime.init(context.preferences)
        return AniyomiService(serviceId)
    }
}

class AniyomiService(id: Int) : StreamingService(id, NAME, listOf(MediaCapability.VIDEO)) {
    private val streamLH = EpisodeLinkHandlerFactory()
    private val channelLH = SourceLinkHandlerFactory()
    private val channelTabLH = SourceTabLinkHandlerFactory()
    private val playlistLH = AnimeLinkHandlerFactory()
    private val searchQH = AniyomiSearchQueryHandlerFactory()

    override fun getBaseUrl(): String = Urls.BASE
    override fun getStreamLHFactory(): LinkHandlerFactory = streamLH
    override fun getChannelLHFactory(): ListLinkHandlerFactory = channelLH
    override fun getChannelTabLHFactory(): ListLinkHandlerFactory = channelTabLH
    override fun getPlaylistLHFactory(): ListLinkHandlerFactory = playlistLH
    override fun getSearchQHFactory(): SearchQueryHandlerFactory = searchQH
    override fun getCommentsLHFactory(): ListLinkHandlerFactory? = null

    override fun getSearchExtractor(queryHandler: SearchQueryHandler): SearchExtractor =
        AniyomiSearchExtractor(this, queryHandler)

    override fun getSuggestionExtractor(): SuggestionExtractor? = null
    override fun getSubscriptionExtractor(): SubscriptionExtractor? = null

    /**
     * "Fontes" (unless hidden) plus, for every menu source loaded last time, its popular and latest lists.
     * Built from a small cache file, so that it is cheap even on the main thread.
     */
    override fun getKioskList(): KioskList {
        val list = KioskList(this)
        try {
            // "Fontes" hidden by the setting: only the menu sources (it stays when there is none)
            var first: String? = null
            val addSources = {
                list.addKioskEntry(
                    { service, _, kioskId ->
                        SourcesKiosk(service, KioskLinkHandlerFactory(kioskId).fromId(kioskId), kioskId)
                    },
                    KioskLinkHandlerFactory(KIOSK_SOURCES),
                    KIOSK_SOURCES,
                )
            }
            val listShown = AniyomiRuntime.listShown()
            if (listShown) addSources()
            val cached = AniyomiRuntime.cachedSources()
            val duplicated = cached.groupBy { it.name }.filterValues { it.size > 1 }.keys
            val used = HashSet<String>()
            // adult sources marked and at the end of the menu (same order and numbers as "Fontes")
            val all = cached.sortedBy { it.nsfw }
            val shown = AniyomiRuntime.resolveMenu(all)
            for (s in shown) {
                val label = (if (s.nsfw) ADULT_MARK else "") +
                    if (s.name in duplicated) "${s.name} (${s.lang})" else s.name
                val tabs = if (s.supportsLatest) listOf(Urls.TAB_POPULAR, Urls.TAB_LATEST) else listOf(Urls.TAB_POPULAR)
                for (tab in tabs) {
                    val kioskId = "$label · ${if (tab == Urls.TAB_LATEST) "Recentes" else "Populares"}"
                    if (!used.add(kioskId)) continue
                    if (first == null) first = kioskId
                    val sourceId = s.id
                    list.addKioskEntry(
                        { service, _, id ->
                            AnimeListKiosk(service, KioskLinkHandlerFactory(id).fromId(id), id, sourceId, tab)
                        },
                        KioskLinkHandlerFactory(kioskId),
                        kioskId,
                    )
                }
            }
            if (!listShown && first == null) addSources()
            list.setDefaultKiosk(if (listShown || first == null) KIOSK_SOURCES else first)
        } catch (e: Exception) {
            throw ExtractionException(e)
        }
        return list
    }

    override fun getChannelExtractor(linkHandler: ListLinkHandler): ChannelExtractor =
        SourceChannelExtractor(this, linkHandler)

    override fun getChannelTabExtractor(linkHandler: ListLinkHandler): ChannelTabExtractor =
        SourceTabExtractor(this, linkHandler)

    override fun getPlaylistExtractor(linkHandler: ListLinkHandler): PlaylistExtractor =
        AnimePlaylistExtractor(this, linkHandler)

    override fun getStreamExtractor(linkHandler: LinkHandler): StreamExtractor =
        EpisodeStreamExtractor(this, linkHandler)

    override fun getCommentsExtractor(linkHandler: ListLinkHandler): CommentsExtractor =
        throw ExtractionException("Sem comentários")

    companion object {
        const val NAME = "Aniyomi"
        const val KIOSK_SOURCES = "Fontes"
    }
}
