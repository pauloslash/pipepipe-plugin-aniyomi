package io.github.pauloslash.aniyomi.glue

import android.app.Application
import android.util.Log
import dev.mihon.injekt.patchInjekt
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.plugin.PluginPreferences
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.addSingleton
import uy.kohesive.injekt.api.addSingletonFactory
import java.io.File

/**
 * State shared by the service: the Aniyomi runtime (Injekt, network) and the loaded sources.
 * Nothing here runs when the app starts: the extensions are loaded on first use, from a
 * background thread (extractors always run off the main thread).
 */
object AniyomiRuntime {
    private const val TAG = "AniyomiPlugin"

    private lateinit var prefs: PluginPreferences

    @Volatile
    private var loaded: List<LoadedSource>? = null
    private val lock = Any()

    val app: Application by lazy {
        val activityThread = Class.forName("android.app.ActivityThread")
        activityThread.getMethod("currentApplication").invoke(null) as Application
    }

    val json: Json by lazy { Json { ignoreUnknownKeys = true; explicitNulls = false } }

    private val runtimeReady by lazy {
        patchInjekt()
        Injekt.addSingleton<Application>(app)
        Injekt.addSingletonFactory { NetworkHelper(app) }
        Injekt.addSingletonFactory { json }
        true
    }

    val network: NetworkHelper by lazy {
        check(runtimeReady)
        Injekt.getInstance<NetworkHelper>(NetworkHelper::class.java)
    }

    fun init(preferences: PluginPreferences) {
        prefs = preferences
        ExtensionPicker.watchActivities(app)
        preferences.addChangeListener { key ->
            if (key in RELOAD_KEYS) {
                synchronized(lock) { loaded = null }
            }
            if (key == ExtensionPicker.KEY) ExtensionPicker.onToggle(preferences)
            if (key == ExtensionPicker.KEY_MENU) ExtensionPicker.onToggleMenu(preferences)
            if (key == ExtensionPicker.KEY_EDIT) ExtensionPicker.onToggleEdit(preferences)
        }
    }

    /** The extensions to offer in the "choose extensions" list (blocking: reads the repositories). */
    fun extensionChoices(): List<ExtensionLoader.Choice> {
        check(runtimeReady)
        return ExtensionLoader(app, AniyomiRuntime::class.java.classLoader!!, network, json)
            .choices(Selection.from(prefs))
    }

    /** The loaded sources; loads the extensions on first call (blocking). */
    fun sources(): List<LoadedSource> {
        loaded?.let { return it }
        synchronized(lock) {
            loaded?.let { return it }
            check(runtimeReady)
            val selection = Selection.from(prefs)
            val list = ExtensionLoader(app, AniyomiRuntime::class.java.classLoader!!, network, json)
                .load(selection)
            Log.i(TAG, "Loaded ${list.size} sources")
            saveCache(list)
            loaded = list
            return list
        }
    }

    fun source(id: Long): LoadedSource = sources().firstOrNull { it.id == id }
        ?: throw ContentNotAvailableException(
            "A fonte $id não está carregada: confira as extensões nas configurações do plugin",
        )

    /** The highest video quality for [s] (see [QualityCap]); null: no limit. */
    fun qualityLimit(s: LoadedSource): Int? {
        if (!::prefs.isInitialized) return null
        // same numbering as "Fontes": adult sources at the end
        val number = cachedSources().sortedBy { it.nsfw }.indexOfFirst { it.id == s.id } + 1
        return QualityCap.limitFor(prefs, s, number)
    }

    /** Items with a single episode shown as that video (setting "single_as_video"). */
    fun singlesAsVideos(): Boolean = !::prefs.isInitialized || prefs.getBoolean("single_as_video")

    /** The "Fontes no menu" setting: names or numbers (as in "Fontes"), in the wanted order. */
    fun menuSources(): List<String> = if (!::prefs.isInitialized) emptyList() else
        (prefs.getString("menu_sources") ?: "").split(',', ';', '\n')
            .map { it.trim() }.filter { it.isNotEmpty() }

    fun hasRepositories(): Boolean = Selection.from(prefs).let {
        it.repositories.isNotEmpty() || it.useInstalled
    }

    // ---- small cache of the last loaded sources, used to build the kiosk list quickly ----

    @Serializable
    data class CachedSource(val id: Long, val name: String, val lang: String, val supportsLatest: Boolean, val nsfw: Boolean = false)

    private val cacheFile: File get() = File(app.filesDir, "aniyomi-plugin/sources.json")

    @Volatile
    private var cached: List<CachedSource>? = null

    fun cachedSources(): List<CachedSource> {
        cached?.let { return it }
        val list = runCatching {
            json.decodeFromString<List<CachedSource>>(cacheFile.readText())
        }.getOrDefault(emptyList())
        cached = list
        return list
    }

    private fun saveCache(list: List<LoadedSource>) {
        val items = list.map { CachedSource(it.id, it.name, it.lang, it.source.supportsLatest, it.nsfw) }
        cached = items
        runCatching {
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(json.encodeToString(items))
        }
    }

    private val RELOAD_KEYS = setOf("repositories", "extensions", "languages", "show_nsfw", "use_installed")
}
