package eu.kanade.tachiyomi.network

import android.content.Context
import eu.kanade.tachiyomi.network.interceptor.UncaughtExceptionInterceptor
import eu.kanade.tachiyomi.network.interceptor.UserAgentInterceptor
import okhttp3.Cache
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The network helper extensions get from Injekt, with the public API of Aniyomi's one
 * (client, cloudflareClient, cookieJar/cookieManager, defaultUserAgentProvider).
 *
 * Differences: no Cloudflare WebView bypass, no DNS over HTTPS, no verbose logging.
 */
class NetworkHelper(
    context: Context,
) {

    val cookieJar = AndroidCookieJar()

    /** Name used by older extensions. */
    val cookieManager: AndroidCookieJar
        get() = cookieJar

    val client: OkHttpClient = wrap(OkHttpClient.Builder()
        .cookieJar(cookieJar)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .callTimeout(2, TimeUnit.MINUTES)
        .cache(Cache(File(context.cacheDir, "aniyomi_plugin_network_cache"), 5L * 1024 * 1024))
        .addInterceptor(UncaughtExceptionInterceptor())
        .addInterceptor(UserAgentInterceptor(::defaultUserAgentProvider))
        .build())

    @Deprecated("The regular client handles Cloudflare by default")
    @Suppress("UNUSED")
    val cloudflareClient: OkHttpClient = client

    fun defaultUserAgentProvider(): String = DEFAULT_USER_AGENT

    companion object {
        /** Set by the plugin before the first use: the client through its VPN / proxy. */
        @JvmStatic
        @Volatile
        var wrap: (OkHttpClient) -> OkHttpClient = { it }

        const val DEFAULT_USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) " +
                "Chrome/131.0.0.0 Mobile Safari/537.36"
    }
}
