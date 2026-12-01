package io.github.pauloslash.aniyomi.glue

import eu.kanade.tachiyomi.animesource.model.Video
import org.schabi.newpipe.extractor.plugin.PluginPreferences

/**
 * Highest video quality: the videos above it are left out, so the player cannot open them
 * (its own "default resolution" would otherwise pick e.g. 720p). One limit for every source
 * ("max_quality") and, optionally, one per source ("max_quality_sources": "Anime Fire=480, 3=720",
 * names or numbers as in "Fontes").
 */
object QualityCap {
    const val PREF = "max_quality"
    const val PREF_SOURCES = "max_quality_sources"

    /** The limit for [s] in lines of video height (null: no limit). */
    fun limitFor(prefs: PluginPreferences, s: LoadedSource, number: Int): Int? {
        val perSource = (prefs.getString(PREF_SOURCES) ?: "")
            .split(',', ';', '\n')
            .mapNotNull { part ->
                val i = part.indexOf('=').takeIf { it > 0 } ?: part.indexOf(':').takeIf { it > 0 } ?: return@mapNotNull null
                part.substring(0, i).trim() to part.substring(i + 1).trim()
            }
            .firstOrNull { (who, _) ->
                who.toIntOrNull()?.let { it == number }
                    ?: (who.equals(s.name, true) || who.equals("${s.name} (${s.lang})", true) ||
                        who.equals(s.extensionName.removePrefix("Aniyomi: ").trim(), true))
            }?.second
        return parse(perSource ?: prefs.getString(PREF))
    }

    /** "max"/empty: no limit; "1080", "720p"...: that height; "min": the lowest one. */
    private fun parse(v: String?): Int? {
        val s = v?.trim()?.lowercase()?.removeSuffix("p") ?: return null
        if (s.isEmpty() || s == "max") return null
        if (s == "min") return 0
        return s.toIntOrNull()
    }

    /** The height of a video, from its resolution or its title ("720p", "FullHD"...), or null. */
    fun heightOf(v: Video): Int? {
        v.resolution?.takeIf { it > 0 }?.let { return it }
        val t = v.videoTitle
        Regex("""(\d{3,4})\s*[pP]""").findAll(t).map { it.groupValues[1].toInt() }.maxOrNull()?.let { return it }
        val u = t.uppercase()
        return when {
            "4K" in u || "2160" in u -> 2160
            "FHD" in u || "FULLHD" in u || "FULL HD" in u -> 1080
            Regex("""\bHD\b""").containsMatchIn(u) -> 720
            Regex("""\bSD\b""").containsMatchIn(u) -> 480
            else -> null
        }
    }

    /**
     * The videos within [limit]. Videos of unknown height are kept. When every known one is above
     * the limit, the lowest known one is kept instead (better than nothing).
     */
    fun apply(videos: List<Video>, limit: Int?): List<Video> {
        if (limit == null || videos.size < 2) return videos
        val known = videos.filter { heightOf(it) != null }
        val kept = if (known.isEmpty()) {
            videos
        } else {
            val lowest = known.minOf { heightOf(it)!! }
            val cap = if (limit == 0) lowest else maxOf(limit, lowest)
            videos.filter { v -> heightOf(v)?.let { it <= cap } ?: true }
        }
        return byWords(kept, limit)
    }

    /**
     * Qualities named only by words ("High", "Low", "Alta", "Baixa"...): with a limit of 480 or
     * less, the higher ones are left out when a lower one exists.
     */
    private fun byWords(videos: List<Video>, limit: Int): List<Video> {
        if (limit >= 720) return videos
        val ranked = videos.filter { heightOf(it) == null }.associateWith { rankOf(it.videoTitle) }
            .filterValues { it != null }
        if (ranked.isEmpty()) return videos
        val lowest = ranked.values.minOf { it!! }
        return videos.filter { v -> ranked[v]?.let { it == lowest } ?: true }
    }

    private fun rankOf(title: String): Int? {
        val u = title.lowercase()
        fun has(vararg w: String) = w.any { Regex("""\b$it\b""").containsMatchIn(u) }
        return when {
            has("low", "baixa", "baixo", "lq", "mobile", "lite") -> 0
            has("medium", "média", "media", "médio", "medio", "mq", "normal") -> 1
            has("high", "alta", "alto", "hq", "best", "max") -> 2
            else -> null
        }
    }
}
