package io.github.pauloslash.aniyomi.glue

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Build
import org.schabi.newpipe.extractor.plugin.PluginPreferences
import java.io.File
import kotlin.concurrent.thread

/**
 * "Apagar todos os dados": a factory reset of the plugin. Uninstalling the plugin keeps its data
 * (PipePipe restores it on reinstall), so this is the way to start from zero: deletes the
 * downloaded extensions, repository indexes, network cache, the list of sources, the settings of
 * every source and every setting of the plugin (the settings password too), then restarts the
 * app. Asked twice. Extension apps installed on the device are not touched.
 */
object ResetScreen {
    const val KEY = "reset_all"
    private const val PLUGIN_ID = "io.github.pauloslash.aniyomi"

    @Volatile private var busy = false

    fun onToggle(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY) || busy) return
        busy = true
        ExtensionPicker.post {
            val activity = ExtensionPicker.frontActivity()
            if (activity == null || activity.isFinishing) {
                done(prefs)
                return@post
            }
            try {
                ask(activity, prefs)
            } catch (e: RuntimeException) {
                done(prefs)
            }
        }
    }

    private fun ask(activity: Activity, prefs: PluginPreferences) {
        var going = false
        AlertDialog.Builder(activity)
            .setTitle("Apagar todos os dados do plugin?")
            .setMessage(
                "Apaga as extensões baixadas, os índices dos repositórios, o cache de rede, a lista de fontes, " +
                    "as configurações de cada fonte (contas, qualidade, servidor…) e todas as configurações do plugin " +
                    "(repositórios, extensões escolhidas, senha das configurações…), como recém-instalado. " +
                    "Extensões instaladas no aparelho como APK não são removidas. O PipePipe reinicia em seguida.",
            )
            .setPositiveButton("Continuar") { _, _ ->
                going = true
                confirm(activity, prefs)
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { if (!going) done(prefs) }
            .show()
    }

    private fun confirm(activity: Activity, prefs: PluginPreferences) {
        AlertDialog.Builder(activity)
            .setTitle("Tem certeza?")
            .setMessage("Não dá para desfazer.")
            .setPositiveButton("Apagar tudo") { _, _ -> reset() }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { done(prefs) }
            .show()
    }

    private fun reset() {
        ExtensionPicker.toast("Aniyomi: apagando os dados…")
        thread(name = "aniyomi-reset") {
            val app = AniyomiRuntime.app
            runCatching { AniyomiRuntime.network.client.cache?.evictAll() }
            for (dir in listOf(
                File(app.cacheDir, "aniyomi-plugin"),
                File(app.cacheDir, "aniyomi_plugin_network_cache"),
                File(app.filesDir, "aniyomi-plugin"),
            )) {
                runCatching { dir.deleteRecursively() }
            }
            // the settings of every source ("source_<id>"), then the plugin's own
            File(app.filesDir.parentFile, "shared_prefs").listFiles { f -> f.name.startsWith("source_") && f.name.endsWith(".xml") }
                ?.forEach { f ->
                    val name = f.name.removeSuffix(".xml")
                    runCatching { app.getSharedPreferences(name, Context.MODE_PRIVATE).edit().clear().commit() }
                    if (Build.VERSION.SDK_INT >= 24) runCatching { app.deleteSharedPreferences(name) }
                }
            runCatching { app.getSharedPreferences("plugin_$PLUGIN_ID", Context.MODE_PRIVATE).edit().clear().commit() }
            ExtensionPicker.post { restart() }
        }
    }

    /** Opens the app again in a new process (nothing of the old state left in memory). */
    private fun restart() {
        val app = AniyomiRuntime.app
        val pm = app.packageManager
        val intent = (pm.getLaunchIntentForPackage(app.packageName) ?: pm.getLeanbackLaunchIntentForPackage(app.packageName))
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        runCatching { if (intent != null) (ExtensionPicker.frontActivity() ?: app).startActivity(intent) }
        ExtensionPicker.postDelayed(500) { Runtime.getRuntime().exit(0) }
    }

    private fun done(prefs: PluginPreferences) {
        busy = false
        runCatching { prefs.putBoolean(KEY, false) }
    }
}
