package io.github.pauloslash.aniyomi.glue

import org.schabi.newpipe.extractor.exceptions.ParsingException
import org.schabi.newpipe.extractor.linkhandler.LinkHandlerFactory
import org.schabi.newpipe.extractor.linkhandler.ListLinkHandlerFactory
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandlerFactory
import org.schabi.newpipe.extractor.search.filter.FilterItem

/** Accepts the urls of one kind (see [Urls]); the id is the url without the host. */
private fun accepts(url: String?, kind: String): Boolean = Urls.parse(url)?.kind == kind

class EpisodeLinkHandlerFactory : LinkHandlerFactory() {
    override fun getId(url: String): String = Urls.idOf(url)
    override fun getUrl(id: String): String = Urls.fromId(id)
    override fun onAcceptUrl(url: String): Boolean = accepts(url, "episode")
}

class SourceLinkHandlerFactory : ListLinkHandlerFactory() {
    override fun getId(url: String): String =
        Urls.parse(url)?.sourceId?.toString() ?: throw ParsingException("Not a source: $url")

    override fun getUrl(id: String, contentFilter: List<FilterItem>?, sortFilter: List<FilterItem>?): String =
        Urls.source(id.toLong())

    override fun onAcceptUrl(url: String): Boolean =
        Urls.parse(url)?.let { it.kind == "source" && it.tab == null } == true
}

/** Tabs of a source page; the tab name is the first content filter. */
class SourceTabLinkHandlerFactory : ListLinkHandlerFactory() {
    override fun getId(url: String): String =
        Urls.parse(url)?.sourceId?.toString() ?: throw ParsingException("Not a source tab: $url")

    override fun getUrl(id: String, contentFilter: List<FilterItem>?, sortFilter: List<FilterItem>?): String {
        val tab = contentFilter?.firstOrNull()?.name
        return Urls.sourceTab(id.toLong(), if (tab == Urls.TAB_LATEST) Urls.TAB_LATEST else Urls.TAB_POPULAR)
    }

    override fun onAcceptUrl(url: String): Boolean =
        Urls.parse(url)?.let { it.kind == "source" && it.tab != null } == true
}

class AnimeLinkHandlerFactory : ListLinkHandlerFactory() {
    override fun getId(url: String): String = Urls.idOf(url)
    override fun getUrl(id: String, contentFilter: List<FilterItem>?, sortFilter: List<FilterItem>?): String =
        Urls.fromId(id)

    override fun onAcceptUrl(url: String): Boolean = accepts(url, "anime")
}

/** One factory per kiosk, so that a kiosk url only matches its own kiosk. */
class KioskLinkHandlerFactory(private val kioskId: String) : ListLinkHandlerFactory() {
    override fun getId(url: String): String = kioskId
    override fun getUrl(id: String, contentFilter: List<FilterItem>?, sortFilter: List<FilterItem>?): String =
        Urls.kiosk(kioskId)

    override fun onAcceptUrl(url: String): Boolean =
        Urls.parse(url)?.let { it.kind == "kiosk" && it.tab == kioskId } == true
}

class AniyomiSearchQueryHandlerFactory : SearchQueryHandlerFactory() {
    override fun getUrl(query: String, selectedContentFilter: List<FilterItem>?, selectedSortFilter: List<FilterItem>?): String =
        Urls.search(query)

    override fun getSearchString(url: String): String = Urls.parse(url)?.param("q") ?: ""
}
