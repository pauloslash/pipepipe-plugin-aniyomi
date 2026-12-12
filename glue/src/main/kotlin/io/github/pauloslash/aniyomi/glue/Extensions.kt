package io.github.pauloslash.aniyomi.glue

import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import dalvik.system.DexClassLoader
import eu.kanade.tachiyomi.animesource.AnimeCatalogueSource
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.animesource.AnimeSourceFactory
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.zip.ZipFile

/** One source of a loaded extension. */
class LoadedSource(
    val source: AnimeCatalogueSource,
    val extensionName: String,
    val pkg: String,
    val libVersion: Double,
    val iconUrl: String?,
    val nsfw: Boolean,
) {
    val id: Long get() = source.id
    val name: String get() = source.name
    val lang: String get() = source.lang
}

/** Entry of an Aniyomi extension repository (index.min.json). */
@Serializable
data class RepoExtension(
    val name: String,
    val pkg: String,
    val apk: String,
    val lang: String = "all",
    val code: Long = 0,
    val version: String = "",
    val nsfw: Int = 0,
    val sources: List<RepoSource> = emptyList(),
)

@Serializable
data class RepoSource(
    val name: String = "",
    val lang: String = "",
    val id: String = "",
    val baseUrl: String = "",
)

/** What the user chose in the plugin settings. */
class Selection(
    val repositories: List<String>,
    val extensions: List<String>,
    val languages: List<String>,
    val showNsfw: Boolean,
    val useInstalled: Boolean,
) {
    /** "*" (or nothing) in the languages: every language. */
    val allLanguages: Boolean get() = languages.isEmpty() || languages.any { it == "*" }

    /** "*" in the extensions: the ones installed on the device (empty: none). */
    val allExtensions: Boolean get() = extensions.any { it == "*" }

    fun wantsLanguage(lang: String): Boolean =
        allLanguages || languages.any { it.equals(lang, ignoreCase = true) }

    fun wantsExtension(name: String, pkg: String, lang: String, nsfw: Boolean): Boolean {
        if (nsfw && !showNsfw) return false
        if (!wantsLanguage(lang)) return false
        if (allExtensions) return true
        val shortName = name.removePrefix("Aniyomi: ").trim()
        return extensions.any { wanted ->
            wanted.equals(pkg, ignoreCase = true) ||
                pkg.endsWith(".$wanted", ignoreCase = true) ||
                wanted.equals(shortName, ignoreCase = true) ||
                wanted.equals(name, ignoreCase = true)
        }
    }

    fun wantsSourceLang(lang: String): Boolean =
        allLanguages || lang.equals("all", true) ||
            languages.any { it.equals(lang, ignoreCase = true) || it.equals("all", true) }

    companion object {
        private fun split(value: String?) =
            (value ?: "").split(',', ';', '\n', ' ').map { it.trim() }.filter { it.isNotEmpty() }

        fun from(prefs: org.schabi.newpipe.extractor.plugin.PluginPreferences) = Selection(
            repositories = split(prefs.getString("repositories")),
            extensions = split(prefs.getString("extensions")),
            languages = split(prefs.getString("languages")),
            showNsfw = prefs.getBoolean("show_nsfw"),
            useInstalled = prefs.getBoolean("use_installed"),
        )
    }
}

/**
 * Finds, downloads and loads Aniyomi extensions:
 * - from the repositories in the settings: the APK is downloaded into the app cache and loaded
 *   without installing it (Android's "Clear cache" may delete it: it is downloaded again);
 * - from extension apps installed on the device, when Android lets the app see them.
 */
class ExtensionLoader(
    private val context: Context,
    private val implLoader: ClassLoader,
    private val network: NetworkHelper,
    private val json: Json,
) {
    private val extDir = extDir(context)
    private val repoDir = repoDir(context)

    fun load(selection: Selection): List<LoadedSource> {
        moveOldFiles(context)
        extDir.mkdirs()
        repoDir.mkdirs()
        val result = LinkedHashMap<Long, LoadedSource>()
        val loadedPkgs = HashSet<String>()

        // The repositories first: an installed extension older than the one in a repository is
        // skipped (old versions often point to a site address that no longer works)
        val repoEntries = selection.repositories.mapNotNull { repoUrl ->
            runCatching { repoUrl to repoIndex(repoUrl) }
                .onFailure { Log.w(TAG, "Could not read repository $repoUrl", it) }
                .getOrNull()
        }
        val repoCodes = HashMap<String, Long>()
        repoEntries.forEach { (_, list) ->
            list.forEach { repoCodes[it.pkg] = maxOf(repoCodes[it.pkg] ?: 0L, it.code) }
        }

        val installed = if (selection.useInstalled) installedExtensions() else emptyList()
        val installedPkgs = installed.mapTo(HashSet()) { it.packageName }
        // "*" = the extensions installed on the device: the repositories only bring newer versions
        // of those, never every extension of the repository (none installed: none). Extensions
        // of a repository are only used when chosen by name.
        val onlyUpdates = selection.allExtensions

        if (selection.useInstalled) {
            for (info in installed) {
                @Suppress("DEPRECATION")
                val installedCode = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                if ((repoCodes[info.packageName] ?: 0L) > installedCode) continue
                val app = info.applicationInfo ?: continue
                val name = app.loadLabel(context.packageManager).toString()
                val nsfw = app.metaData?.getInt(META_NSFW, 0) == 1
                if (!selection.wantsExtension(name, info.packageName, "all", nsfw) &&
                    !selection.wantsExtension(name, info.packageName, langOfPkg(info.packageName), nsfw)
                ) {
                    continue
                }
                runCatching {
                    loadApk(File(app.sourceDir), info, app.nativeLibraryDir, name, null, nsfw)
                }.onSuccess { sources ->
                    loadedPkgs += info.packageName
                    sources.forEach { result[it.id] = it }
                }.onFailure { Log.w(TAG, "Could not load installed ${info.packageName}", it) }
            }
        }

        for ((repoUrl, entries) in repoEntries) {
            val base = indexUrl(repoUrl).substringBeforeLast('/')
            for (ext in entries) {
                if (ext.pkg in loadedPkgs) continue
                if (onlyUpdates && ext.pkg !in installedPkgs) continue
                if (!selection.wantsExtension(ext.name, ext.pkg, ext.lang, ext.nsfw == 1)) continue
                runCatching {
                    val apk = download(ext, base)
                    val info = context.packageManager.getPackageArchiveInfo(
                        apk.path, PackageManager.GET_META_DATA,
                    ) ?: error("Not an APK: ${apk.name}")
                    info.applicationInfo?.let {
                        it.sourceDir = apk.path
                        it.publicSourceDir = apk.path
                    }
                    loadApk(
                        apk, info, extractNativeLibs(apk, ext.pkg), ext.name,
                        "$base/icon/${ext.pkg}.png", ext.nsfw == 1,
                    )
                }.onSuccess { sources ->
                    loadedPkgs += ext.pkg
                    sources.forEach { result[it.id] = it }
                }.onFailure { Log.w(TAG, "Could not load ${ext.pkg} from $repoUrl", it) }
            }
        }
        removeUnused(loadedPkgs)
        return result.values.filter { selection.wantsSourceLang(it.lang) }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.lang }))
    }

    /** APKs of extensions no longer chosen (and leftovers of failed downloads) are deleted. */
    private fun removeUnused(loadedPkgs: Set<String>) {
        extDir.listFiles()?.forEach { f ->
            val pkg = pkgOfFile(f.name)
            if (pkg == null || pkg !in loadedPkgs) {
                Log.i(TAG, "removing unused ${f.name}")
                f.deleteRecursively()
            }
        }
    }

    /** An extension shown in the "choose extensions" list. */
    data class Choice(val name: String, val pkg: String, val lang: String, val nsfw: Boolean, val installed: Boolean)

    /**
     * Every extension that could be used: the installed ones and those of the repositories,
     * within the chosen languages (and without +18 ones unless they are shown).
     */
    fun choices(selection: Selection): List<Choice> {
        val fromRepos = LinkedHashMap<String, RepoExtension>()
        for (url in selection.repositories) {
            val entries = runCatching { repoIndex(url) }
                .onFailure { Log.w(TAG, "Could not read repository $url", it) }
                .getOrNull() ?: continue
            for (e in entries) fromRepos.putIfAbsent(e.pkg, e)
        }
        val map = LinkedHashMap<String, Choice>()
        if (selection.useInstalled) {
            for (info in installedExtensions()) {
                val app = info.applicationInfo ?: continue
                val name = app.loadLabel(context.packageManager).toString().removePrefix("Aniyomi: ").trim()
                val nsfw = app.metaData?.getInt(META_NSFW, 0) == 1
                // the package only says "pt"; the repository says "pt-BR"
                val lang = fromRepos[info.packageName]?.lang ?: langOfPkg(info.packageName)
                map[info.packageName] = Choice(name, info.packageName, lang, nsfw, true)
            }
        }
        for (e in fromRepos.values) {
            if (e.pkg in map) continue
            map[e.pkg] = Choice(e.name.removePrefix("Aniyomi: ").trim(), e.pkg, e.lang, e.nsfw == 1, false)
        }
        return map.values
            .filter { !it.nsfw || selection.showNsfw }
            // installed ones are always offered (they are used whatever their language)
            .filter { c -> c.installed || selection.wantsLanguage(c.lang) }
            .sortedWith(compareBy({ it.name.lowercase() }, { it.lang }))
    }

    /**
     * The languages of every extension that could be used (installed and of the repositories,
     * whatever the chosen languages), with how many extensions each one has.
     */
    fun languages(selection: Selection): Map<String, Int> {
        val any = Selection(
            selection.repositories, listOf("*"), listOf("*"), selection.showNsfw, selection.useInstalled,
        )
        return choices(any).groupingBy { it.lang }.eachCount()
    }

    private fun langOfPkg(pkg: String): String =
        pkg.removePrefix("eu.kanade.tachiyomi.animeextension.").substringBefore('.')

    private fun installedExtensions(): List<PackageInfo> = installedExtensions(context)

    /**
     * Reads a repository index, falling back to the last copy when offline. The repository may
     * be given by its index.min.json, its repo.json, its index.pb or its folder: the list is
     * always read from the index.min.json. Manga (Tachiyomi/Mihon) extensions are left out.
     */
    private fun repoIndex(repoUrl: String): List<RepoExtension> {
        val url = indexUrl(repoUrl)
        val cache = File(repoDir, Integer.toHexString(url.hashCode()) + ".json")
        val text = runCatching {
            network.client.newCall(GET(url)).execute().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body.string()
            }.also { cache.writeText(it) }
        }.getOrElse { e -> if (cache.isFile) cache.readText() else throw e }
        return json.decodeFromString<List<RepoExtension>>(text)
            .filter { it.pkg.startsWith(ANIME_PKG) }
    }

    /** The APK of an extension version, downloaded once; older versions are removed. */
    private fun download(ext: RepoExtension, base: String): File {
        val target = File(extDir, "${ext.pkg}-${ext.code}.apk")
        if (target.isFile) return target
        val tmp = File(extDir, "${ext.pkg}.tmp")
        network.client.newCall(GET("$base/apk/${ext.apk}")).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code} for ${ext.apk}")
            tmp.outputStream().use { out -> response.body.byteStream().copyTo(out) }
        }
        extDir.listFiles { f -> f.name.startsWith("${ext.pkg}-") }?.forEach { it.delete() }
        // Android 14+ refuses to load writable code
        tmp.setReadOnly()
        if (!tmp.renameTo(target)) error("Could not save ${target.name}")
        return target
    }

    /** Native libraries of a downloaded APK, for the device ABI (null if it has none). */
    private fun extractNativeLibs(apk: File, pkg: String): String? {
        val dir = File(extDir, "$pkg-lib")
        ZipFile(apk).use { zip ->
            val abi = Build.SUPPORTED_ABIS.firstOrNull { abi ->
                zip.entries().asSequence().any { it.name.startsWith("lib/$abi/") }
            } ?: return null
            val stamp = File(dir, ".from-${apk.name}")
            if (stamp.isFile) return dir.path
            dir.deleteRecursively()
            dir.mkdirs()
            zip.entries().asSequence()
                .filter { it.name.startsWith("lib/$abi/") && it.name.endsWith(".so") }
                .forEach { entry ->
                    val out = File(dir, entry.name.substringAfterLast('/'))
                    zip.getInputStream(entry).use { input ->
                        out.outputStream().use { input.copyTo(it) }
                    }
                    out.setReadOnly()
                }
            stamp.createNewFile()
            return dir.path
        }
    }

    private fun loadApk(
        apk: File,
        info: PackageInfo,
        nativeLibDir: String?,
        name: String,
        iconUrl: String?,
        nsfw: Boolean,
    ): List<LoadedSource> {
        val meta = info.applicationInfo?.metaData ?: error("No metadata")
        val classes = meta.getString(META_CLASS) ?: error("Not an Aniyomi extension")
        val libVersion = info.versionName?.substringBeforeLast('.')?.toDoubleOrNull() ?: 0.0
        if (libVersion < LIB_MIN) error("Extension lib $libVersion is too old")
        val loader = classLoaderFor(apk, nativeLibDir)
        val shortName = name.removePrefix("Aniyomi: ").trim()
        return classes.split(';').map { it.trim() }.filter { it.isNotEmpty() }.flatMap { cls ->
            val fullName = if (cls.startsWith(".")) info.packageName + cls else cls
            when (val obj = Class.forName(fullName, false, loader).getDeclaredConstructor().newInstance()) {
                is AnimeSource -> listOf(obj)
                is AnimeSourceFactory -> obj.createSources()
                else -> error("Unknown class $fullName")
            }
        }.filterIsInstance<AnimeCatalogueSource>().map {
            LoadedSource(it, shortName, info.packageName, libVersion, iconUrl, nsfw)
        }
    }

    /**
     * One class loader per APK file (and version): loading the sources again reuses it, so the
     * extension keeps its static state (a native library can only be opened by one loader).
     */
    private fun classLoaderFor(apk: File, nativeLibDir: String?): ClassLoader {
        val key = "${apk.path}:${apk.lastModified()}:${apk.length()}:$nativeLibDir"
        synchronized(loaders) {
            return loaders.getOrPut(key) { DexClassLoader(apk.path, null, nativeLibDir, implLoader) }
        }
    }

    companion object {
        private val loaders = HashMap<String, ClassLoader>()

        /** Downloaded extension APKs ("<pkg>-<code>.apk") and their native libraries ("<pkg>-lib"). */
        fun extDir(context: Context) = File(context.cacheDir, "aniyomi-plugin/ext")

        /** Last copy of each repository index (used offline). */
        fun repoDir(context: Context) = File(context.cacheDir, "aniyomi-plugin/repos")

        /** The package of a file of [extDir] (null: a leftover). */
        fun pkgOfFile(name: String): String? = when {
            name.endsWith(".apk") -> name.removeSuffix(".apk").substringBeforeLast('-').takeIf { it.isNotEmpty() && it != name }
            name.endsWith("-lib") -> name.removeSuffix("-lib")
            else -> null
        }

        /**
         * Up to 0.4.0 the APKs and indexes were kept with the app data, where "Clear cache" does
         * not reach: they are deleted once (downloaded again into the cache when needed).
         */
        fun moveOldFiles(context: Context) {
            runCatching {
                val old = File(context.filesDir, "aniyomi-plugin")
                for (name in listOf("ext", "repos")) File(old, name).takeIf { it.exists() }?.deleteRecursively()
            }
        }

        /** Extension names and languages from the saved repository indexes (pkg -> "Name (lang)"). */
        fun knownNames(context: Context, json: Json): Map<String, String> {
            val out = HashMap<String, String>()
            repoDir(context).listFiles()?.forEach { f ->
                runCatching { json.decodeFromString<List<RepoExtension>>(f.readText()) }.getOrNull()
                    ?.forEach { e -> out.putIfAbsent(e.pkg, "${e.name.removePrefix("Aniyomi: ")} (${e.lang})") }
            }
            return out
        }

        /** Extension apps installed on the device (only the ones Android lets the app see). */
        @Suppress("DEPRECATION")
        fun installedExtensions(context: Context): List<PackageInfo> {
            val flags = PackageManager.GET_CONFIGURATIONS or PackageManager.GET_META_DATA
            return runCatching { context.packageManager.getInstalledPackages(flags) }
                .getOrDefault(emptyList())
                .filter { pkg -> pkg.reqFeatures.orEmpty().any { it.name == FEATURE } }
        }

        /** The index.min.json of a repository given by any of its addresses. */
        fun indexUrl(repoUrl: String): String {
            val url = repoUrl.trim().substringBefore('?').trimEnd('/')
            val last = url.substringAfterLast('/')
            return when {
                last.equals("index.min.json", true) -> url
                last.endsWith(".json", true) || last.endsWith(".pb", true) ->
                    url.substringBeforeLast('/') + "/index.min.json"
                else -> "$url/index.min.json"
            }
        }

        private const val ANIME_PKG = "eu.kanade.tachiyomi.animeextension."
        private const val TAG = "AniyomiPlugin"
        const val FEATURE = "tachiyomi.animeextension"
        private const val META_CLASS = "tachiyomi.animeextension.class"
        private const val META_NSFW = "tachiyomi.animeextension.nsfw"
        private const val LIB_MIN = 12.0
    }
}
