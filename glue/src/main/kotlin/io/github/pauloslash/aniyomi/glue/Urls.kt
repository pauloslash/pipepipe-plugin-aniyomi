package io.github.pauloslash.aniyomi.glue

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Stable pseudo-URLs for everything the service shows. They are stored by the app (history,
 * playlists, subscriptions), so their format must not change.
 *
 * - source (channel):  BASE/source/<sourceId>
 * - source tab:        BASE/source/<sourceId>/popular | /latest
 * - anime (playlist):  BASE/anime/<sourceId>?u=<anime url>&t=<title>&th=<thumbnail>
 * - episode (stream):  BASE/episode/<sourceId>?u=<episode url>&n=<name>&a=<anime url>&t=<anime title>&th=<thumbnail>
 * - kiosk:             BASE/kiosk/<kiosk id>
 * - search:            BASE/search?q=<query>
 */
object Urls {
    const val HOST = "aniyomi.pipepipe.plugin"
    const val BASE = "https://$HOST"

    const val TAB_POPULAR = "popular"
    const val TAB_LATEST = "latest"

    fun enc(s: String?): String = URLEncoder.encode(s ?: "", "UTF-8")
    fun dec(s: String?): String = URLDecoder.decode(s ?: "", "UTF-8")

    fun source(sourceId: Long) = "$BASE/source/$sourceId"
    fun sourceTab(sourceId: Long, tab: String) = "$BASE/source/$sourceId/$tab"

    fun anime(sourceId: Long, animeUrl: String, title: String, thumbnail: String?) =
        "$BASE/anime/$sourceId?u=${enc(animeUrl)}&t=${enc(title)}" +
            (if (thumbnail.isNullOrEmpty()) "" else "&th=${enc(thumbnail)}")

    fun episode(
        sourceId: Long,
        episodeUrl: String,
        episodeName: String,
        animeUrl: String,
        animeTitle: String,
        thumbnail: String?,
    ) = "$BASE/episode/$sourceId?u=${enc(episodeUrl)}&n=${enc(episodeName)}" +
        "&a=${enc(animeUrl)}&t=${enc(animeTitle)}" +
        (if (thumbnail.isNullOrEmpty()) "" else "&th=${enc(thumbnail)}")

    fun kiosk(kioskId: String) = "$BASE/kiosk/${enc(kioskId)}"

    fun search(query: String, sourceId: Long? = null) =
        "$BASE/search?q=${enc(query)}" + (sourceId?.let { "&s=$it" } ?: "")

    /** The parsed form of one of the urls above. */
    class Parsed(val kind: String, val sourceId: Long?, val tab: String?, val params: Map<String, String>) {
        fun param(name: String): String? = params[name]
        fun require(name: String): String =
            params[name] ?: throw IllegalArgumentException("Missing $name")
    }

    fun parse(url: String?): Parsed? {
        if (url == null) return null
        val rest = url.removePrefix("http://").removePrefix("https://")
        if (!rest.startsWith("$HOST/")) return null
        val pathAndQuery = rest.substring(HOST.length + 1)
        val path = pathAndQuery.substringBefore('?').trimEnd('/')
        val query = if ('?' in pathAndQuery) pathAndQuery.substringAfter('?') else ""
        val params = query.split('&').filter { it.isNotEmpty() }.associate {
            dec(it.substringBefore('=')) to dec(it.substringAfter('=', ""))
        }
        val segments = path.split('/')
        val kind = segments.getOrNull(0) ?: return null
        return when (kind) {
            "source", "anime", "episode" -> {
                val id = segments.getOrNull(1)?.toLongOrNull() ?: return null
                Parsed(kind, id, segments.getOrNull(2), params)
            }
            "kiosk" -> Parsed(kind, null, segments.getOrNull(1)?.let { dec(it) }, params)
            "search" -> Parsed(kind, null, null, params)
            else -> null
        }
    }

    /** The part after BASE, used as link handler id. */
    fun idOf(url: String): String = "/" + url.removePrefix("http://").removePrefix("https://")
        .removePrefix(HOST).trimStart('/')

    fun fromId(id: String): String = BASE + (if (id.startsWith("/")) id else "/$id")
}
