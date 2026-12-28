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

    /** The switch of the settings password (SettingsLock). */
    const val LOCK_KEY = "aniyomi_settings_lock"

    @Volatile
    private var listening = false

    fun init(preferences: PluginPreferences) {
        prefs = preferences
        if (listening) return
        listening = true
        migrate(preferences)
        // the VPN / proxy, before the network is first used
        PluginVpn.init(preferences)
        Covers.start()
        // the settings password (none until set)
        runCatching { SettingsLock.install(preferences, LOCK_KEY, arrayOf("Senha das configurações", "Senha atual", "Nova senha (vazia = sem senha)", "Repita a nova senha", "Senha errada", "As senhas não são iguais", "Senha salva", "Senha removida", "Digite a senha das configurações", "Abra as configurações de novo e tente outra vez")) }
        ExtensionPicker.watchActivities(app)
        preferences.addChangeListener { key ->
            if (key in RELOAD_KEYS) {
                synchronized(lock) { loaded = null }
                // the menu is built from the sources of last time: load the new ones now
                MenuRefresh.schedule()
            }
            if (key == MENU_KEY || key == LIST_KEY) MenuRefresh.markMenuChanged()
            if (key == ExtensionPicker.KEY) ExtensionPicker.onToggle(preferences)
            if (key == ExtensionPicker.KEY_MENU) ExtensionPicker.onToggleMenu(preferences)
            if (key == ExtensionPicker.KEY_LANGUAGES) ExtensionPicker.onToggleLanguages(preferences)
            if (key == ExtensionPicker.KEY_EDIT) ExtensionPicker.onToggleEdit(preferences)
            if (key == SourceSettings.KEY) SourceSettings.onToggle(preferences)
            if (key == StorageScreen.KEY) StorageScreen.onToggle(preferences)
            if (key == ResetScreen.KEY) ResetScreen.onToggle(preferences)
        }
        MenuRefresh.start(app)
    }

    /**
     * 0.3.0: in "Extensões a usar" and "Fontes no menu" an empty value now means none (it meant
     * all, which is "*" now). An empty value saved before becomes "*".
     */
    private fun migrate(p: PluginPreferences) {
        if (p.getBoolean(MIGRATED_KEY)) return
        for (key in listOf("extensions", MENU_KEY)) {
            if (p.getString(key).isNullOrBlank()) p.putString(key, "*")
        }
        p.putBoolean(MIGRATED_KEY, true)
    }

    /** Forgets the loaded sources: the next use loads them again. */
    fun dropLoaded() {
        synchronized(lock) { loaded = null }
    }

    /** Called after a source's own settings were closed: they may change its sources. */
    fun reloadAfterSourceSettings() {
        synchronized(lock) { loaded = null }
        MenuRefresh.schedule(force = true)
    }

    /** The settings and installed extensions the loaded sources come from (see [MenuRefresh]). */
    fun signature(): String {
        if (!::prefs.isInitialized) return ""
        val sel = Selection.from(prefs)
        val installed = if (sel.useInstalled) {
            ExtensionLoader.installedExtensions(app).map { info ->
                @Suppress("DEPRECATION")
                val code = if (android.os.Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                "${info.packageName}:$code:${info.lastUpdateTime}"
            }.sorted()
        } else {
            emptyList()
        }
        return listOf(
            sel.repositories.joinToString(","), sel.extensions.joinToString(","),
            sel.languages.joinToString(","), sel.showNsfw.toString(), sel.useInstalled.toString(),
            installed.joinToString(","),
        ).joinToString("|")
    }

    private val signatureFile: File get() = File(app.filesDir, "aniyomi-plugin/sources.sig")

    fun savedSignature(): String? = runCatching { signatureFile.readText() }.getOrNull()

    fun hasCache(): Boolean = cacheFile.isFile

    /** The extensions to offer in the "choose extensions" list (blocking: reads the repositories). */
    fun extensionChoices(): List<ExtensionLoader.Choice> {
        check(runtimeReady)
        return ExtensionLoader(app, AniyomiRuntime::class.java.classLoader!!, network, json)
            .choices(Selection.from(prefs))
    }

    /** The languages of the extensions on offer, with how many each (blocking: reads the repositories). */
    fun extensionLanguages(): Map<String, Int> {
        check(runtimeReady)
        return ExtensionLoader(app, AniyomiRuntime::class.java.classLoader!!, network, json)
            .languages(Selection.from(prefs))
    }

    /** The loaded sources; loads the extensions on first call (blocking). */
    fun sources(): List<LoadedSource> {
        loaded?.let { return it }
        synchronized(lock) {
            loaded?.let { return it }
            check(runtimeReady)
            val selection = Selection.from(prefs)
            val signature = runCatching { signature() }.getOrNull()
            val list = ExtensionLoader(app, AniyomiRuntime::class.java.classLoader!!, network, json)
                .load(selection)
            Log.i(TAG, "Loaded ${list.size} sources")
            saveCache(list)
            signature?.let { sig -> runCatching { signatureFile.writeText(sig) } }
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

    /**
     * The "Fontes no menu" setting: names or numbers (as in "Fontes"), in the wanted order;
     * "*" = all (the others, where it is); empty = none.
     */
    fun menuSources(): List<String> = if (!::prefs.isInitialized) listOf("*") else
        (prefs.getString(MENU_KEY) ?: "").split(',', ';', '\n')
            .map { it.trim() }.filter { it.isNotEmpty() }

    /**
     * The sources of the menu, in order: [all] numbered as in "Fontes" (adult ones at the end),
     * picked by [wanted] (see [menuSources]).
     */
    fun resolveMenu(all: List<CachedSource>, wanted: List<String> = menuSources()): List<CachedSource> {
        val out = LinkedHashMap<Long, CachedSource>()
        for (w in wanted) {
            val match = when {
                w == "*" -> all
                w.toIntOrNull() != null -> listOfNotNull(all.getOrNull(w.toInt() - 1))
                else -> all.filter { s ->
                    s.name.equals(w, ignoreCase = true) || "${s.name} (${s.lang})".equals(w, ignoreCase = true)
                }.ifEmpty { all.filter { it.name.startsWith(w, ignoreCase = true) } }
            }
            match.forEach { out.putIfAbsent(it.id, it) }
        }
        return out.values.toList()
    }

    /** The "Fontes" list in the menu, with every source (setting [LIST_KEY], on by default). */
    fun listShown(): Boolean = !::prefs.isInitialized || prefs.getBoolean(LIST_KEY)

    /** The sources that may be shown and searched: all, or with the list hidden only the menu ones. */
    fun allowedIds(): Set<Long>? = if (listShown()) null else
        resolveMenu(cachedSources().sortedBy { it.nsfw }).map { it.id }.toSet()

    fun hasRepositories(): Boolean = Selection.from(prefs).let {
        it.repositories.isNotEmpty() || it.useInstalled
    }

    // ---- small cache of the last loaded sources, used to build the kiosk list quickly ----

    @Serializable
    data class CachedSource(
        val id: Long,
        val name: String,
        val lang: String,
        val supportsLatest: Boolean,
        val nsfw: Boolean = false,
        val pkg: String = "",
    )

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
        val items = list.map { CachedSource(it.id, it.name, it.lang, it.source.supportsLatest, it.nsfw, it.pkg) }
        // the side menu is built from this list: rebuild it when the sources changed
        if (items != cachedSources()) MenuRefresh.markMenuChanged()
        cached = items
        runCatching {
            cacheFile.parentFile?.mkdirs()
            cacheFile.writeText(json.encodeToString(items))
        }
    }

    private val RELOAD_KEYS = setOf("repositories", "extensions", "languages", "show_nsfw", "use_installed")
    const val MENU_KEY = "menu_sources"
    /** Off: only the sources of the menu are reachable ("Fontes" and the search show only them). */
    const val LIST_KEY = "show_sources_list"
    private const val MIGRATED_KEY = "empty_means_none"
}
