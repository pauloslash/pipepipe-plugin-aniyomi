package io.github.pauloslash.aniyomi.glue

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import org.schabi.newpipe.extractor.plugin.PluginPreferences
import java.lang.ref.WeakReference
import kotlin.concurrent.thread

/**
 * The "choose extensions" list. PipePipe only shows text and on/off settings for plugins, so the
 * on/off setting [KEY] opens a list with check boxes over the screen in front (the plugin
 * settings), and the choice is written to the "extensions" setting.
 */
object ExtensionPicker {
    const val KEY = "choose_extensions"
    private const val EXTENSIONS = "extensions"
    private const val TAG = "AniyomiPlugin"

    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var front: WeakReference<Activity>? = null
    @Volatile private var watching = false
    @Volatile private var busy = false

    /** Remembers the activity in front, to show the list over it. */
    @Synchronized
    fun watchActivities(app: Application) {
        if (watching) return
        watching = true
        app.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                front = WeakReference(activity)
            }
            override fun onActivityPaused(activity: Activity) {
                if (front?.get() === activity) front = null
            }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
    }

    fun onToggle(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY) || busy) return
        busy = true
        toast("Aniyomi: lendo os repositórios…")
        thread(name = "aniyomi-picker") {
            try {
                val choices = AniyomiRuntime.extensionChoices()
                main.post { show(prefs, choices) }
            } catch (e: Throwable) {
                Log.w(TAG, "picker", e)
                toast("Aniyomi: não foi possível montar a lista (${e.message})")
                done(prefs)
            }
        }
    }

    private fun show(prefs: PluginPreferences, choices: List<ExtensionLoader.Choice>) {
        val activity = front?.get()
        if (activity == null || activity.isFinishing) {
            toast("Aniyomi: abra as configurações do plugin e tente de novo")
            done(prefs)
            return
        }
        if (choices.isEmpty()) {
            toast("Aniyomi: nenhuma extensão encontrada. Confira os repositórios, os idiomas e \"+18\"")
            done(prefs)
            return
        }
        val selection = Selection.from(prefs)
        val all = selection.extensions.isEmpty() || selection.extensions.any { it == "*" }
        val anyInstalled = choices.any { it.installed }
        fun inUse(c: ExtensionLoader.Choice) = when {
            // "*": the installed ones, or every one when none is installed
            all -> c.installed || !anyInstalled
            else -> selection.wantsExtension(c.name, c.pkg, c.lang, c.nsfw) ||
                selection.wantsExtension(c.name, c.pkg, "all", c.nsfw)
        }
        // the ones in use first, then the others (each part in alphabetical order)
        val choices = choices.sortedBy { if (inUse(it)) 0 else 1 }
        val checked = BooleanArray(choices.size) { i -> inUse(choices[i]) }
        val labels = choices.map { c ->
            buildString {
                append(c.name).append("  (").append(c.lang).append(')')
                if (c.nsfw) append("  🔞")
                if (c.installed) append("  • instalada")
            }
        }.toTypedArray()

        AlertDialog.Builder(activity)
            .setTitle("Extensões a usar (${choices.size})")
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Salvar") { _, _ ->
                val picked = choices.filterIndexed { i, _ -> checked[i] }.map { it.pkg }
                if (picked.isEmpty()) {
                    toast("Aniyomi: nenhuma marcada, nada mudou")
                } else {
                    prefs.putString(EXTENSIONS, picked.joinToString(", "))
                    toast("Aniyomi: ${picked.size} extensões escolhidas. Reinicie o app para ver as fontes no menu")
                }
            }
            .setNeutralButton("Usar \"*\"") { _, _ ->
                prefs.putString(EXTENSIONS, "*")
                toast("Aniyomi: usando \"*\" (as instaladas, ou todas se não houver instaladas)")
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener {
                done(prefs)
                // the settings screen keeps the old values on screen: show the new ones
                if (!activity.isFinishing) activity.recreate()
            }
            .show()
    }

    private fun done(prefs: PluginPreferences) {
        busy = false
        prefs.putBoolean(KEY, false)
    }

    private fun toast(msg: String) {
        main.post { runCatching { Toast.makeText(AniyomiRuntime.app, msg, Toast.LENGTH_LONG).show() } }
    }
}
