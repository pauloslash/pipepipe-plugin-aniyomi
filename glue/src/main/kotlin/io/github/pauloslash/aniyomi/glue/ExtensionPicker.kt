package io.github.pauloslash.aniyomi.glue

import android.app.Activity
import android.app.AlertDialog
import android.app.Application
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.Gravity
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.schabi.newpipe.extractor.plugin.PluginPreferences
import java.lang.ref.WeakReference
import java.util.Locale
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

    /** The activity in front (null when the app is in the background). */
    fun frontActivity(): Activity? = front?.get()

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
        val all = selection.allExtensions
        fun inUse(c: ExtensionLoader.Choice) = when {
            // "*": the installed ones
            all -> c.installed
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

        checklist(
            activity, "Extensões a usar (${choices.size})", labels, checked,
            onSave = {
                val picked = choices.filterIndexed { i, _ -> checked[i] }.map { it.pkg }
                prefs.putString(EXTENSIONS, picked.joinToString(", "))
                toast(
                    if (picked.isEmpty()) "Aniyomi: nenhuma extensão em uso"
                    else "Aniyomi: ${picked.size} extensões escolhidas. Carregando as fontes…",
                )
            },
            allLabel = "Só instaladas (*)",
            onAll = {
                prefs.putString(EXTENSIONS, "*")
                toast("Aniyomi: usando \"*\" (só as instaladas no aparelho)")
            },
            onDismiss = {
                done(prefs)
                // the settings screen keeps the old values on screen: show the new ones
                if (!activity.isFinishing) activity.recreate()
            },
        )
    }

    /**
     * A list with check boxes, plus "Marcar todas" and "Nenhuma" above it. [onSave] reads
     * [checked]; [onAll] saves "*" (every one, also the ones that come later).
     */
    private fun checklist(
        activity: Activity,
        title: String,
        labels: Array<String>,
        checked: BooleanArray,
        onSave: () -> Unit,
        allLabel: String,
        onAll: () -> Unit,
        onDismiss: () -> Unit,
        feminine: Boolean = true,
    ) {
        var dialog: AlertDialog? = null
        fun setAll(on: Boolean) {
            checked.fill(on)
            dialog?.listView?.let { list -> for (i in labels.indices) list.setItemChecked(i, on) }
        }
        val header = header(activity, title, onAllChecked = { setAll(true) }, onNone = { setAll(false) }, feminine = feminine)
        dialog = AlertDialog.Builder(activity)
            .setCustomTitle(header)
            .setMultiChoiceItems(labels, checked) { _, which, isChecked -> checked[which] = isChecked }
            .setPositiveButton("Salvar") { _, _ -> onSave() }
            .setNeutralButton(allLabel) { _, _ -> onAll() }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { onDismiss() }
            .show()
    }

    /** A dialog title with the "Marcar todas" and "Nenhuma" buttons under it. */
    private fun header(
        activity: Activity,
        title: String,
        onAllChecked: () -> Unit,
        onNone: () -> Unit,
        feminine: Boolean = true,
    ): View {
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(18), dp(24), 0)
            addView(TextView(activity).apply {
                text = title
                textSize = 20f
            })
            addView(LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                addView(Button(activity).apply {
                    text = if (feminine) "Marcar todas" else "Marcar todos"
                    isAllCaps = false
                    setOnClickListener { onAllChecked() }
                })
                addView(Button(activity).apply {
                    text = if (feminine) "Nenhuma" else "Nenhum"
                    isAllCaps = false
                    setOnClickListener { onNone() }
                })
            })
        }
    }

    // ---- "choose the languages" list ----

    const val KEY_LANGUAGES = "choose_languages"
    private const val LANGUAGES = "languages"

    fun onToggleLanguages(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY_LANGUAGES) || busy) return
        busy = true
        toast("Aniyomi: lendo os repositórios…")
        thread(name = "aniyomi-lang-picker") {
            try {
                val langs = AniyomiRuntime.extensionLanguages()
                main.post { showLanguages(prefs, langs) }
            } catch (e: Throwable) {
                Log.w(TAG, "language picker", e)
                toast("Aniyomi: não foi possível montar a lista (${e.message})")
                done(prefs, KEY_LANGUAGES)
            }
        }
    }

    private fun languageName(code: String): String {
        if (code.equals("all", true)) return "Vários idiomas"
        val name = Locale.forLanguageTag(code).getDisplayName(Locale.getDefault())
        return if (name.isBlank() || name.equals(code, true)) code
        else name.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    private fun showLanguages(prefs: PluginPreferences, counts: Map<String, Int>) {
        val activity = front?.get()
        if (activity == null || activity.isFinishing) {
            toast("Aniyomi: abra as configurações do plugin e tente de novo")
            done(prefs, KEY_LANGUAGES)
            return
        }
        val selection = Selection.from(prefs)
        // the chosen ones are kept even when no repository has them now
        val codes = (counts.keys + selection.languages.filter { it != "*" })
            .distinctBy { it.lowercase() }
        if (codes.isEmpty()) {
            toast("Aniyomi: nenhuma extensão encontrada. Confira os repositórios")
            done(prefs, KEY_LANGUAGES)
            return
        }
        fun chosen(code: String) = selection.allLanguages ||
            selection.languages.any { it.equals(code, ignoreCase = true) }
        // the chosen ones first, then by name
        val items = codes.sortedWith(compareBy({ if (chosen(it)) 0 else 1 }, { languageName(it).lowercase() }))
        val checked = BooleanArray(items.size) { chosen(items[it]) }
        val labels = items.map { code ->
            val n = counts.entries.firstOrNull { it.key.equals(code, true) }?.value ?: 0
            "${languageName(code)}  ($code)  · $n"
        }.toTypedArray()
        checklist(
            activity, "Idiomas (${items.size})", labels, checked,
            onSave = {
                val picked = items.filterIndexed { i, _ -> checked[i] }
                if (picked.isEmpty()) {
                    toast("Aniyomi: marque pelo menos um idioma (ou use \"Todos\"); nada mudou")
                } else {
                    prefs.putString(LANGUAGES, picked.joinToString(", "))
                    toast("Aniyomi: ${picked.size} idiomas escolhidos")
                }
            },
            allLabel = "Todos (*)",
            onAll = {
                prefs.putString(LANGUAGES, "*")
                toast("Aniyomi: todos os idiomas")
            },
            onDismiss = {
                done(prefs, KEY_LANGUAGES)
                if (!activity.isFinishing) activity.recreate()
            },
            feminine = false,
        )
    }

    private fun done(prefs: PluginPreferences, key: String = KEY) {
        busy = false
        prefs.putBoolean(key, false)
    }

    // ---- "choose the menu sources" list ----

    const val KEY_MENU = "choose_menu_sources"
    private const val MENU_SOURCES = "menu_sources"

    fun onToggleMenu(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY_MENU) || busy) return
        busy = true
        toast("Aniyomi: carregando as fontes…")
        thread(name = "aniyomi-menu-picker") {
            val sources = runCatching { AniyomiRuntime.sources() }
                .onFailure { Log.w(TAG, "menu picker", it) }
            // the loaded sources, or the ones of last time if loading failed
            val list = AniyomiRuntime.cachedSources().sortedBy { it.nsfw }
            if (sources.isFailure && list.isEmpty()) {
                toast("Aniyomi: não foi possível carregar as fontes (${sources.exceptionOrNull()?.message})")
                done(prefs, KEY_MENU)
            } else {
                main.post { showMenu(prefs, list) }
            }
        }
    }

    private fun showMenu(prefs: PluginPreferences, all: List<AniyomiRuntime.CachedSource>) {
        val activity = front?.get()
        if (activity == null || activity.isFinishing) {
            toast("Aniyomi: abra as configurações do plugin e tente de novo")
            done(prefs, KEY_MENU)
            return
        }
        if (all.isEmpty()) {
            toast("Aniyomi: nenhuma fonte carregada. Confira as extensões escolhidas")
            done(prefs, KEY_MENU)
            return
        }
        val duplicated = all.groupBy { it.name }.filterValues { it.size > 1 }.keys
        fun key(s: AniyomiRuntime.CachedSource) = if (s.name in duplicated) "${s.name} (${s.lang})" else s.name

        // the ones in the menu now, in their order (same matching as the menu itself)
        val current = AniyomiRuntime.resolveMenu(all)
        // the ones in the menu first (in menu order), then the others
        val items = ArrayList(current + all.filter { s -> current.none { it.id == s.id } })
        val checked = HashSet<Long>(current.map { it.id })
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val rows = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(8), dp(8))
        }
        var render: () -> Unit = {}
        val header = header(
            activity, "Fontes no menu: marque e ordene com ▲▼",
            // the unchecked ones are already below the checked ones: they join the menu in that order
            onAllChecked = { all.forEach { checked += it.id }; render() },
            onNone = { checked.clear(); render() },
        )

        fun arrow(text: String, enabled: Boolean, onClick: () -> Unit) = TextView(activity).apply {
            this.text = text
            textSize = 20f
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(8), dp(12), dp(8))
            isEnabled = enabled
            alpha = if (enabled) 1f else 0.25f
            setOnClickListener { onClick() }
        }

        render = fun() {
            rows.removeAllViews()
            val lastChecked = items.indexOfLast { it.id in checked }
            items.forEachIndexed { i, s ->
                val on = s.id in checked
                val row = LinearLayout(activity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                row.addView(CheckBox(activity).apply {
                    text = buildString {
                        if (on) append(i + 1).append(". ")
                        append(s.name).append("  (").append(s.lang).append(')')
                        if (s.nsfw) append("  🔞")
                    }
                    isChecked = on
                    setOnCheckedChangeListener { _, isOn ->
                        items.remove(s)
                        if (isOn) {
                            // a new one goes to the end of the menu
                            checked += s.id
                            items.add(items.indexOfLast { it.id in checked } + 1, s)
                        } else {
                            // an unchecked one goes below the menu ones
                            checked -= s.id
                            items.add(items.indexOfLast { it.id in checked } + 1, s)
                        }
                        rows.post { render() }
                    }
                }, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
                if (on) {
                    row.addView(arrow("▲", i > 0) {
                        items.add(i - 1, items.removeAt(i)); render()
                    })
                    row.addView(arrow("▼", i < lastChecked) {
                        items.add(i + 1, items.removeAt(i)); render()
                    })
                }
                rows.addView(row)
            }
        }
        render()

        AlertDialog.Builder(activity)
            .setCustomTitle(header)
            .setView(ScrollView(activity).apply { addView(rows) })
            .setPositiveButton("Salvar") { _, _ ->
                val picked = items.filter { it.id in checked }
                prefs.putString(MENU_SOURCES, picked.joinToString(", ") { key(it) })
                toast(
                    if (picked.isEmpty()) "Aniyomi: nenhuma fonte no menu"
                    else "Aniyomi: ${picked.size} fontes no menu",
                )
            }
            .setNeutralButton("Todas (*)") { _, _ ->
                prefs.putString(MENU_SOURCES, "*")
                toast("Aniyomi: todas as fontes no menu")
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener {
                done(prefs, KEY_MENU)
                if (!activity.isFinishing) activity.recreate()
            }
            .show()
    }

    // ---- multi-line editor for the text settings (PipePipe only shows one line) ----

    const val KEY_EDIT = "edit_multiline"

    /** The text settings that hold a list: key to title. */
    private val LISTS = linkedMapOf(
        "repositories" to "Repositórios de extensões",
        "extensions" to "Extensões a usar",
        "languages" to "Idiomas",
        "menu_sources" to "Fontes no menu",
        "max_quality_sources" to "Qualidade máxima por fonte",
    )

    fun onToggleEdit(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY_EDIT) || busy) return
        busy = true
        // let the switch finish its click before covering it
        main.post {
            val activity = front?.get()
            if (activity == null || activity.isFinishing) {
                toast("Aniyomi: abra as configurações do plugin e tente de novo")
                done(prefs, KEY_EDIT)
                return@post
            }
            val keys = LISTS.keys.toList()
            var editing = false
            AlertDialog.Builder(activity)
                .setTitle("Editar em várias linhas")
                .setItems(LISTS.values.toTypedArray()) { _, which ->
                    editing = true
                    showEditor(activity, prefs, keys[which])
                }
                .setNegativeButton("Cancelar", null)
                .setOnDismissListener { if (!editing) done(prefs, KEY_EDIT) }
                .show()
        }
    }

    private fun showEditor(activity: Activity, prefs: PluginPreferences, key: String) {
        val density = activity.resources.displayMetrics.density
        // one item per line
        val lines = (prefs.getString(key) ?: "").split(',', ';', '\n')
            .map { it.trim() }.filter { it.isNotEmpty() }
        val edit = EditText(activity).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            isSingleLine = false
            minLines = 6
            maxLines = 14
            gravity = Gravity.TOP or Gravity.START
            setHorizontallyScrolling(false)
            setText(lines.joinToString("\n"))
            setSelection(text.length)
        }
        val box = LinearLayout(activity).apply {
            val pad = (20 * density).toInt()
            setPadding(pad, (8 * density).toInt(), pad, 0)
            addView(edit, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
        AlertDialog.Builder(activity)
            .setTitle("${LISTS[key]} (um por linha)")
            .setView(box)
            .setPositiveButton("Salvar") { _, _ ->
                val value = edit.text.toString().split('\n', ',', ';')
                    .map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ")
                prefs.putString(key, value)
                toast("Aniyomi: ${LISTS[key]} salvo")
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener {
                done(prefs, KEY_EDIT)
                if (!activity.isFinishing) activity.recreate()
            }
            .show()
    }

    /** Runs [block] on the main thread after [ms]. */
    fun postDelayed(ms: Long, block: () -> Unit) {
        main.postDelayed(block, ms)
    }

    /** Runs [block] on the main thread. */
    fun post(block: () -> Unit) {
        main.post(block)
    }

    fun toast(msg: String) {
        main.post { runCatching { Toast.makeText(AniyomiRuntime.app, msg, Toast.LENGTH_LONG).show() } }
    }
}
