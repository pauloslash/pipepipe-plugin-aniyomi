package io.github.pauloslash.aniyomi.glue

import eu.kanade.tachiyomi.animesource.model.SAnime
import eu.kanade.tachiyomi.animesource.model.SEpisode
import org.schabi.newpipe.extractor.channel.ChannelInfoItemExtractor
import org.schabi.newpipe.extractor.localization.DateWrapper
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItemExtractor
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor
import org.schabi.newpipe.extractor.stream.StreamType
import java.util.Calendar
import java.util.TimeZone

/** A source, shown as a channel. */
class SourceItem(private val s: LoadedSource, private val number: Int = 0) : ChannelInfoItemExtractor {
    /** With its number in "Fontes", usable in the "Fontes no menu" setting. */
    override fun getName(): String =
        if (number > 0) (if (s.nsfw) ADULT_MARK else "") + "$number · ${s.name} (${s.lang})" else displayName(s)
    override fun getUrl(): String = Urls.source(s.id)
    override fun getThumbnailUrl(): String? = PluginVpn.media(s.iconUrl)
    override fun getDescription(): String = "${s.extensionName} · ${s.lang}"
    override fun getSubscriberCount(): Long = -1
    override fun getStreamCount(): Long = -1
    override fun isVerified(): Boolean = false

    companion object {
        fun displayName(s: LoadedSource): String = (if (s.nsfw) ADULT_MARK else "") + "${s.name} (${s.lang})"
    }
}

/** An anime, shown as a playlist whose items are its episodes. */
class AnimeItem(private val s: LoadedSource, private val anime: SAnime) : PlaylistInfoItemExtractor {
    override fun getName(): String = anime.title
    override fun getUrl(): String = Urls.anime(s.id, anime.url, anime.title, anime.thumbnail_url)
    override fun getThumbnailUrl(): String? = PluginVpn.media(anime.thumbnail_url)
    override fun getUploaderName(): String = s.name
    override fun getUploaderUrl(): String = Urls.source(s.id)
    override fun getStreamCount(): Long = -1
}

/** An episode, shown as a video. */
class EpisodeItem(
    private val s: LoadedSource,
    private val episode: SEpisode,
    private val animeUrl: String,
    private val animeTitle: String,
    private val thumbnail: String?,
    /** The only episode of its anime: shown with the anime's name. */
    private val single: Boolean = false,
) : StreamInfoItemExtractor {
    override fun getName(): String =
        if (single && animeTitle.isNotBlank()) animeTitle else episodeTitle(animeTitle, episode.name)
    override fun getUrl(): String =
        Urls.episode(s.id, episode.url, episode.name, animeUrl, animeTitle, thumbnail)
    override fun getThumbnailUrl(): String? =
        PluginVpn.media(if (single) thumbnail ?: episode.preview_url else episode.preview_url ?: thumbnail)
    override fun getStreamType(): StreamType = StreamType.VIDEO_STREAM
    override fun getDuration(): Long = -1
    override fun getViewCount(): Long = -1
    override fun getUploaderName(): String = if (single) s.name else animeTitle
    override fun getUploaderUrl(): String = Urls.source(s.id)
    override fun getTextualUploadDate(): String? = null
    override fun getUploadDate(): DateWrapper? = dateOf(episode.date_upload)
    override fun getShortDescription(): String? = episode.summary ?: episode.scanlator
}

/** "Anime — Episode 3", unless the episode name already says which anime it is. */
fun episodeTitle(animeTitle: String, episodeName: String): String =
    if (animeTitle.isBlank() || episodeName.contains(animeTitle, ignoreCase = true)) {
        episodeName
    } else {
        "$animeTitle — $episodeName"
    }

fun dateOf(millis: Long): DateWrapper? {
    if (millis <= 0) return null
    val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"))
    calendar.timeInMillis = millis
    return DateWrapper(calendar)
}

/** Prefix of adult (NSFW) sources in the menu and lists. */
const val ADULT_MARK = "\uD83D\uDD1E "

/** Order of the sources in "Fontes" and in the menu: adult ones at the end. */
fun menuOrder(list: List<LoadedSource>): List<LoadedSource> = list.sortedBy { it.nsfw }
