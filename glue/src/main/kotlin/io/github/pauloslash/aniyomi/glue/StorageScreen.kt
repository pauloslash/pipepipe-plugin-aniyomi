package io.github.pauloslash.aniyomi.glue

import android.app.AlertDialog
import android.util.TypedValue
import android.widget.TextView
import org.schabi.newpipe.extractor.plugin.PluginPreferences
import java.io.File
import kotlin.concurrent.thread

/**
 * "Armazenamento": how much the plugin takes and, per extension, its downloaded APK; clears the
 * checked items or everything that comes back by itself (APKs, repository indexes, network cache).
 * The settings of the plugin and of the sources (data) are never touched.
 */
object StorageScreen {
    const val KEY = "storage"

    @Volatile private var busy = false

    fun size(f: File): Long = when {
        !f.exists() -> 0L
        f.isFile -> f.length()
        else -> f.listFiles()?.sumOf { size(it) } ?: 0L
    }

    fun fmt(n: Long): String {
        var x = n.toDouble()
        for (u in listOf("B", "KB", "MB", "GB")) {
            if (x < 1024 || u == "GB") return if (u == "B") "$n B" else "%.1f %s".format(x, u)
            x /= 1024
        }
        return "$n B"
    }

    private class Ext(val pkg: String, val label: String, val files: List<File>, val size: Long, val used: Boolean)

    private class Report(
        val exts: List<Ext>,
        val repos: Long,
        val network: Long,
        val sourcePrefs: Long,
        val sourceList: Long,
        val appData: Long,
        val appCache: Long,
    )

    private val networkDir: File get() = File(AniyomiRuntime.app.cacheDir, "aniyomi_plugin_network_cache")

    private fun report(): Report {
        val app = AniyomiRuntime.app
        val cached = AniyomiRuntime.cachedSources()
        val used = cached.map { it.pkg }.toSet()
        val names = ExtensionLoader.knownNames(app, AniyomiRuntime.json).toMutableMap()
        cached.forEach { s -> if (s.pkg.isNotEmpty()) names.putIfAbsent(s.pkg, s.name) }
        val byPkg = ExtensionLoader.extDir(app).listFiles().orEmpty().groupBy { ExtensionLoader.pkgOfFile(it.name) ?: "" }
        val exts = byPkg.map { (pkg, files) ->
            Ext(pkg, if (pkg.isEmpty()) "Restos de downloads" else names[pkg] ?: pkg, files, files.sumOf { size(it) }, pkg in used)
        }.sortedWith(compareBy<Ext> { it.used }.thenByDescending { it.size })
        val root = app.filesDir.parentFile
        val cacheNames = setOf("cache", "code_cache")
        val prefsDir = File(root, "shared_prefs")
        return Report(
            exts = exts,
            repos = size(ExtensionLoader.repoDir(app)),
            network = size(networkDir),
            sourcePrefs = prefsDir.listFiles { f -> f.name.startsWith("source_") }.orEmpty().sumOf { it.length() },
            sourceList = size(File(app.filesDir, "aniyomi-plugin")),
            appData = root?.listFiles { f -> f.name !in cacheNames }.orEmpty().sumOf { size(it) },
            appCache = cacheNames.sumOf { size(File(root, it)) },
        )
    }

    fun onToggle(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY) || busy) return
        busy = true
        thread(name = "aniyomi-storage") {
            val r = runCatching { report() }
            ExtensionPicker.post {
                val activity = ExtensionPicker.frontActivity()
                val report = r.getOrNull()
                if (report == null || activity == null || activity.isFinishing) {
                    ExtensionPicker.toast("Aniyomi: ${r.exceptionOrNull()?.message ?: "abra as configurações do plugin e tente de novo"}")
                    done(prefs)
                    return@post
                }
                show(activity, prefs, report)
            }
        }
    }

    /** A line of the list and what clearing it deletes. */
    private class Row(val label: String, val clear: () -> Unit)

    private fun show(activity: android.app.Activity, prefs: PluginPreferences, r: Report) {
        val apks = r.exts.sumOf { it.size }
        val unused = r.exts.filter { !it.used }
        val header = buildString {
            append("Cache (o \"Limpar cache\" do Android também apaga): ").append(fmt(apks + r.repos + r.network)).append('\n')
            append("  extensões baixadas ").append(fmt(apks))
            append(" · índices ").append(fmt(r.repos))
            append(" · rede ").append(fmt(r.network)).append('\n')
            append("Dados (não se limpam aqui): configurações das fontes ").append(fmt(r.sourcePrefs))
            append(" · lista de fontes ").append(fmt(r.sourceList)).append('\n')
            append("PipePipe inteiro (com os outros plugins): dados ").append(fmt(r.appData))
            append(" · cache ").append(fmt(r.appCache)).append('\n')
            append("O que for limpo é baixado de novo quando precisar.")
        }
        val rows = ArrayList<Row>()
        if (unused.isNotEmpty()) {
            rows += Row("Extensões que não estão em uso (${unused.size}) — ${fmt(unused.sumOf { it.size })}") {
                unused.forEach { e -> e.files.forEach { it.deleteRecursively() } }
            }
        }
        if (r.repos > 0) rows += Row("Índices dos repositórios — ${fmt(r.repos)}") { clearRepos() }
        if (r.network > 0) rows += Row("Cache de rede (todas as extensões) — ${fmt(r.network)}") { clearNetwork() }
        r.exts.forEach { e ->
            rows += Row("${e.label} — ${fmt(e.size)}" + if (e.used) "" else "  • não usada") {
                e.files.forEach { it.deleteRecursively() }
            }
        }
        val checked = BooleanArray(rows.size)
        val title = TextView(activity).apply {
            text = header
            val pad = (20 * resources.displayMetrics.density).toInt()
            setPadding(pad, pad, pad, pad / 2)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }
        try {
            val b = AlertDialog.Builder(activity).setCustomTitle(title)
            if (rows.isNotEmpty()) {
                b.setMultiChoiceItems(rows.map { it.label }.toTypedArray(), checked) { _, i, on -> checked[i] = on }
                b.setPositiveButton("Limpar marcados") { _, _ ->
                    val picked = rows.filterIndexed { i, _ -> checked[i] }
                    if (picked.isNotEmpty()) clear { picked.forEach { runCatching { it.clear() } } }
                }
            }
            b.setNeutralButton("Limpar tudo") { _, _ ->
                clear {
                    ExtensionLoader.extDir(AniyomiRuntime.app).listFiles()?.forEach { it.deleteRecursively() }
                    clearRepos()
                    clearNetwork()
                }
            }
                .setNegativeButton("Fechar", null)
                .setOnDismissListener { done(prefs) }
                .show()
        } catch (e: RuntimeException) {
            done(prefs)
        }
    }

    private fun clearRepos() {
        ExtensionLoader.repoDir(AniyomiRuntime.app).listFiles()?.forEach { it.delete() }
    }

    private fun clearNetwork() {
        runCatching { AniyomiRuntime.network.client.cache?.evictAll() }
            .onFailure { networkDir.listFiles()?.forEach { it.deleteRecursively() } }
    }

    /** Runs [block] off the main thread and tells how much was freed. */
    private fun clear(block: () -> Unit) {
        thread(name = "aniyomi-storage-clear") {
            val app = AniyomiRuntime.app
            val before = size(app.cacheDir)
            runCatching(block)
            ExtensionPicker.toast("Aniyomi: liberado ${fmt(maxOf(0L, before - size(app.cacheDir)))}")
        }
    }

    private fun done(prefs: PluginPreferences) {
        busy = false
        prefs.putBoolean(KEY, false)
    }
}
