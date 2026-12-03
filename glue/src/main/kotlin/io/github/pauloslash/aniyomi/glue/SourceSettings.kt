package io.github.pauloslash.aniyomi.glue

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.SharedPreferences
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.SeekBarPreference
import androidx.preference.TwoStatePreference
import eu.kanade.tachiyomi.animesource.ConfigurableAnimeSource
import org.schabi.newpipe.extractor.plugin.PluginPreferences
import kotlin.concurrent.thread

/**
 * The settings of each source, as Aniyomi shows them (⚙ of the extension). PipePipe only shows
 * the plugin's own settings, so the on/off setting [KEY] opens a list of the sources that have
 * settings, and then the chosen source's screen, drawn here from the preferences the extension
 * describes (androidx.preference, see aniyomi-api).
 */
object SourceSettings {
    const val KEY = "source_settings"
    private const val TAG = "AniyomiPlugin"

    private val main by lazy { Handler(Looper.getMainLooper()) }
    @Volatile private var busy = false

    fun onToggle(prefs: PluginPreferences) {
        if (!prefs.getBoolean(KEY) || busy) return
        busy = true
        ExtensionPicker.toast("Aniyomi: carregando as fontes…")
        thread(name = "aniyomi-source-settings") {
            val sources = runCatching { AniyomiRuntime.sources() }
                .onFailure { Log.w(TAG, "source settings", it) }
            main.post {
                sources.fold(
                    { pickSource(prefs, it) },
                    {
                        ExtensionPicker.toast("Aniyomi: não foi possível carregar as fontes (${it.message})")
                        done(prefs)
                    },
                )
            }
        }
    }

    private fun done(prefs: PluginPreferences) {
        busy = false
        prefs.putBoolean(KEY, false)
    }

    private fun pickSource(prefs: PluginPreferences, sources: List<LoadedSource>) {
        val activity = ExtensionPicker.frontActivity()
        if (activity == null || activity.isFinishing) {
            ExtensionPicker.toast("Aniyomi: abra as configurações do plugin e tente de novo")
            done(prefs)
            return
        }
        // same numbers as in "Fontes": adult sources at the end
        val numbered = sources.sortedBy { it.nsfw }
        val configurable = numbered.withIndex().filter { it.value.source is ConfigurableAnimeSource }
        if (configurable.isEmpty()) {
            ExtensionPicker.toast("Aniyomi: nenhuma das fontes carregadas tem configurações")
            done(prefs)
            return
        }
        val labels = configurable.map { (i, s) ->
            buildString {
                append(i + 1).append(". ").append(s.name).append("  (").append(s.lang).append(')')
                if (s.nsfw) append("  🔞")
            }
        }.toTypedArray()
        var opened = false
        AlertDialog.Builder(activity)
            .setTitle("Configurações de qual fonte?")
            .setItems(labels) { _, which ->
                opened = true
                open(activity, prefs, configurable[which].value)
            }
            .setNegativeButton("Cancelar", null)
            .setOnDismissListener { if (!opened) done(prefs) }
            .show()
    }

    /** The extension's preferences of [s], built off the main thread (some extensions block there). */
    private fun open(activity: Activity, prefs: PluginPreferences, s: LoadedSource) {
        val source = s.source as ConfigurableAnimeSource
        ExtensionPicker.toast("Aniyomi: abrindo as configurações de ${s.name}…")
        thread(name = "aniyomi-source-screen") {
            val built = runCatching {
                val store = sourcePrefs(source, s.id)
                val screen = PreferenceScreen(activity, store)
                try {
                    source.setupPreferenceScreen(screen)
                } catch (e: RuntimeException) {
                    // an extension that needs the main thread (a Handler, a Toast...)
                    if (e.message?.contains("Looper") != true) throw e
                    val again = PreferenceScreen(activity, store)
                    runOnMainBlocking { source.setupPreferenceScreen(again) }
                    return@runCatching again
                }
                screen
            }
            main.post {
                built.fold(
                    { show(activity, prefs, s, it) },
                    {
                        Log.w(TAG, "setupPreferenceScreen of ${s.name}", it)
                        ExtensionPicker.toast("Aniyomi: as configurações de ${s.name} falharam (${it.message ?: it.javaClass.simpleName})")
                        done(prefs)
                    },
                )
            }
        }
    }

    private fun sourcePrefs(source: ConfigurableAnimeSource, id: Long): SharedPreferences =
        runCatching { source.getSourcePreferences() }.getOrNull()
            ?: AniyomiRuntime.app.getSharedPreferences("source_$id", Context.MODE_PRIVATE)

    private fun runOnMainBlocking(block: () -> Unit) {
        val lock = Object()
        var error: Throwable? = null
        var finished = false
        main.post {
            try {
                block()
            } catch (e: Throwable) {
                error = e
            }
            synchronized(lock) {
                finished = true
                lock.notifyAll()
            }
        }
        synchronized(lock) { while (!finished) lock.wait() }
        error?.let { throw it }
    }

    private fun show(activity: Activity, prefs: PluginPreferences, s: LoadedSource, screen: PreferenceScreen) {
        if (activity.isFinishing) {
            done(prefs)
            return
        }
        val density = activity.resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()
        val rows = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, dp(4), 0, dp(4))
        }
        val clickable = TypedValue().also {
            activity.theme.resolveAttribute(android.R.attr.selectableItemBackground, it, true)
        }.resourceId

        lateinit var render: () -> Unit
        var renderQueued = false
        // extensions change titles and summaries from other threads (e.g. a sign-in status)
        val listener = PreferenceManager.OnChangeListener {
            if (!renderQueued) {
                renderQueued = true
                main.post { renderQueued = false; render() }
            }
        }

        fun row(p: Preference): View {
            val enabled = p.isEnabled
            val line = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(24), dp(12), dp(16), dp(12))
                if (clickable != 0) setBackgroundResource(clickable)
                isFocusable = enabled
                isClickable = enabled
                alpha = if (enabled) 1f else 0.45f
                if (enabled) setOnClickListener { edit(activity, p) { render() } }
            }
            val texts = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(activity).apply {
                text = p.title ?: p.key ?: ""
                textSize = 16f
            })
            val summary = runCatching { p.summary }.getOrNull()
            if (!summary.isNullOrBlank()) {
                texts.addView(TextView(activity).apply {
                    text = summary
                    textSize = 13f
                    alpha = 0.7f
                })
            }
            line.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (p is TwoStatePreference) {
                line.addView(CheckBox(activity).apply {
                    isChecked = p.isChecked
                    isClickable = false
                    isFocusable = false
                })
            }
            return line
        }

        fun category(p: PreferenceCategory) = TextView(activity).apply {
            text = p.title ?: ""
            textSize = 14f
            setTypeface(typeface, Typeface.BOLD)
            setPadding(dp(24), dp(16), dp(16), dp(4))
        }

        fun addAll(group: PreferenceGroup) {
            for (p in group.children) {
                if (!p.isVisible) continue
                when (p) {
                    is PreferenceCategory -> {
                        if (!p.title.isNullOrBlank()) rows.addView(category(p))
                        addAll(p)
                    }
                    is PreferenceGroup -> addAll(p)
                    else -> rows.addView(row(p))
                }
            }
        }

        render = {
            val focused = rows.findFocus()?.let { rows.indexOfChild(it) } ?: -1
            rows.removeAllViews()
            addAll(screen)
            if (rows.childCount == 0) {
                rows.addView(TextView(activity).apply {
                    text = "Esta fonte não mostrou nenhuma configuração."
                    setPadding(dp(24), dp(12), dp(24), dp(12))
                })
            }
            // keep the remote control's place after a change
            if (focused >= 0) rows.getChildAt(focused.coerceAtMost(rows.childCount - 1))?.requestFocus()
        }
        render()
        screen.preferenceManager.addOnChangeListener(listener)

        AlertDialog.Builder(activity)
            .setTitle("${s.name} (${s.lang}): configurações")
            .setView(ScrollView(activity).apply { addView(rows) })
            .setPositiveButton("Fechar", null)
            .setOnDismissListener {
                screen.preferenceManager.removeOnChangeListener(listener)
                done(prefs)
                // the extension may have made new sources (e.g. a chat added as a source) or
                // read its settings only when created: load the sources again
                AniyomiRuntime.reloadAfterSourceSettings()
                ExtensionPicker.toast("Aniyomi: atualizando as fontes…")
            }
            .show()
    }

    /** What a tap on [p] does, as in Aniyomi's settings screen. */
    private fun edit(activity: Activity, p: Preference, changed: () -> Unit) {
        val title = (p as? androidx.preference.DialogPreference)?.dialogTitle ?: p.title
        val message = (p as? androidx.preference.DialogPreference)?.dialogMessage
        when (p) {
            is TwoStatePreference -> {
                val v = !p.isChecked
                if (p.callChangeListener(v)) p.isChecked = v
                changed()
            }
            is ListPreference -> {
                val entries = p.entries ?: emptyArray()
                val values = p.entryValues ?: emptyArray()
                if (entries.isEmpty() || values.isEmpty()) {
                    ExtensionPicker.toast("Aniyomi: lista vazia")
                    return
                }
                AlertDialog.Builder(activity)
                    .setTitle(title)
                    .setSingleChoiceItems(entries, p.findIndexOfValue(p.value)) { d, which ->
                        d.dismiss()
                        val v = values.getOrNull(which)?.toString() ?: return@setSingleChoiceItems
                        if (p.callChangeListener(v)) p.value = v
                        changed()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            is MultiSelectListPreference -> {
                val entries = p.entries ?: emptyArray()
                val values = p.entryValues ?: emptyArray()
                val current = p.values
                val checked = BooleanArray(values.size) { values[it].toString() in current }
                AlertDialog.Builder(activity)
                    .setTitle(title)
                    .setMultiChoiceItems(entries, checked) { _, which, on -> checked[which] = on }
                    .setPositiveButton("OK") { _, _ ->
                        val v = values.filterIndexed { i, _ -> checked[i] }.map { it.toString() }.toSet()
                        if (p.callChangeListener(v)) p.values = v
                        changed()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            is EditTextPreference -> {
                val input = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_TEXT
                    setText(p.text ?: "")
                }
                runCatching { p.onBindEditTextListener?.onBindEditText(input) }
                    .onFailure { Log.w(TAG, "onBindEditText", it) }
                input.setSelection(input.text.length)
                AlertDialog.Builder(activity)
                    .setTitle(title)
                    .apply { if (!message.isNullOrBlank()) setMessage(message) }
                    .setView(padded(activity, input))
                    .setPositiveButton("OK") { _, _ ->
                        val v = input.text.toString()
                        if (p.callChangeListener(v)) p.text = v
                        changed()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            is SeekBarPreference -> {
                val input = EditText(activity).apply {
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
                    setText(p.value.toString())
                    hint = "${p.min} a ${p.max}"
                }
                AlertDialog.Builder(activity)
                    .setTitle(title)
                    .setMessage("De ${p.min} a ${p.max}")
                    .setView(padded(activity, input))
                    .setPositiveButton("OK") { _, _ ->
                        val v = input.text.toString().trim().toIntOrNull()?.coerceIn(p.min, p.max)
                            ?: return@setPositiveButton
                        if (p.callChangeListener(v)) p.value = v
                        changed()
                    }
                    .setNegativeButton("Cancelar", null)
                    .show()
            }
            else -> {
                p.performClick()
                changed()
            }
        }
    }

    private fun padded(activity: Activity, view: View): View {
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        return LinearLayout(activity).apply {
            setPadding(pad, pad / 2, pad, 0)
            addView(view, LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT,
            ))
        }
    }
}
