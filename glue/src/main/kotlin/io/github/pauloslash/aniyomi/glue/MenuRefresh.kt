package io.github.pauloslash.aniyomi.glue

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Keeps the side menu in step with the extensions.
 *
 * PipePipe builds the side menu once, when its main screen is created, from the kiosk list; the
 * plugin builds that list from the sources loaded last time (a small cache). So when the
 * extensions change (settings, an extension app installed, updated or removed) the plugin loads
 * them again in the background and, when the sources changed, has the main screen rebuilt.
 */
object MenuRefresh {
    private const val TAG = "AniyomiPlugin"

    /** PipePipe's main screen recreates itself on resume when this flag is set. */
    private const val HOST_RECREATE_FLAG = "key_theme_change"
    private const val HOST_MAIN_ACTIVITY = "org.schabi.newpipe.MainActivity"

    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val exec = Executors.newSingleThreadScheduledExecutor { r ->
        Thread(r, "aniyomi-refresh").apply { isDaemon = true }
    }
    private var pending: ScheduledFuture<*>? = null
    @Volatile private var started = false

    /** Watches extension apps, and checks once (a bit after the app starts) for changes. */
    @Synchronized
    fun start(app: Application) {
        if (started) return
        started = true
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REPLACED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addDataScheme("package")
        }
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val pkg = intent.data?.schemeSpecificPart ?: return
                // an update sends REMOVED (replacing) and then ADDED/REPLACED: one is enough
                if (intent.action == Intent.ACTION_PACKAGE_REMOVED &&
                    intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)
                ) {
                    return
                }
                if (isExtension(context, pkg)) {
                    Log.i(TAG, "Extension app changed: $pkg (${intent.action})")
                    schedule()
                }
            }
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= 33) {
                app.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                app.registerReceiver(receiver, filter)
            }
        }.onFailure { Log.w(TAG, "Could not watch extension apps", it) }
        // extensions installed or removed while the app was closed: only when the sources were
        // loaded before (the cache exists), so that nothing is loaded for someone not using it
        schedule(delayMs = 8_000, onlyIfUsed = true)
    }

    /** An extension app now, or one whose sources were loaded last time. */
    private fun isExtension(context: Context, pkg: String): Boolean {
        if (AniyomiRuntime.cachedSources().any { it.pkg == pkg }) return true
        return runCatching {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, PackageManager.GET_CONFIGURATIONS)
                .reqFeatures.orEmpty().any { it.name == ExtensionLoader.FEATURE }
        }.getOrDefault(false)
    }

    /**
     * Loads the sources again in the background (after [delayMs], so that several changes in a
     * row load once) when the settings or the installed extensions changed since the last load
     * ([force]: always), and rebuilds the menu when the sources changed.
     */
    @Synchronized
    fun schedule(delayMs: Long = 1_500, force: Boolean = false, onlyIfUsed: Boolean = false) {
        pending?.cancel(false)
        pending = exec.schedule({ refresh(force, onlyIfUsed) }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun refresh(force: Boolean, onlyIfUsed: Boolean) {
        try {
            if (onlyIfUsed && !AniyomiRuntime.hasCache()) return
            if (!force && AniyomiRuntime.signature() == AniyomiRuntime.savedSignature()) return
            AniyomiRuntime.dropLoaded()
            // saving the new list rebuilds the menu when the sources changed
            Log.i(TAG, "Sources reloaded: ${AniyomiRuntime.sources().size}")
        } catch (e: Throwable) {
            Log.w(TAG, "Could not reload the sources", e)
        }
    }

    /**
     * Has PipePipe's main screen rebuilt (and with it the side menu): right away when it is in
     * front, otherwise when the user goes back to it.
     */
    fun markMenuChanged() {
        main.post {
            runCatching {
                val front = ExtensionPicker.frontActivity()
                if (front != null && front.javaClass.name == HOST_MAIN_ACTIVITY && !front.isFinishing) {
                    front.recreate()
                } else {
                    val app = AniyomiRuntime.app
                    app.getSharedPreferences(app.packageName + "_preferences", Context.MODE_PRIVATE)
                        .edit().putBoolean(HOST_RECREATE_FLAG, true).apply()
                }
            }.onFailure { Log.w(TAG, "Could not refresh the menu", it) }
        }
    }
}
