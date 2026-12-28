package io.github.pauloslash.aniyomi.glue

import android.util.Base64
import eu.kanade.tachiyomi.animesource.online.AnimeHttpSource
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.Executors

/**
 * The pictures only the extension itself can give: the extensions made by ExtSmith use inner
 * addresses ([INNER]: covers with labels, the project's own pictures, covers read on the item's
 * page), answered by an interceptor of the source's client. Aniyomi loads the covers with that
 * client; PipePipe loads them itself, so it gets an address of this server on 127.0.0.1, which
 * asks the source. Any other address goes on as before ([PluginVpn.media]).
 */
object Covers {
    private const val INNER = "https://extsmith.invalid/"
    private const val FLAGS = Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING

    private val pool = Executors.newCachedThreadPool { r -> Thread(r, "aniyomi-covers").apply { isDaemon = true } }
    private var server: ServerSocket? = null

    /** Kept with the plugin's files: the app keeps the addresses of pictures from other days. */
    private val secret: ByteArray by lazy {
        val file = File(AniyomiRuntime.app.filesDir, "aniyomi-plugin/covers.key")
        runCatching { file.readBytes() }.getOrNull()?.takeIf { it.size == 16 }
            ?: ByteArray(16).also {
                SecureRandom().nextBytes(it)
                runCatching {
                    file.parentFile?.mkdirs()
                    file.writeBytes(it)
                }
            }
    }

    /** On from the start, for the pictures the app kept (history, bookmarks). */
    fun start() {
        pool.execute { runCatching { port() } }
    }

    /**
     * The address the app loads for a cover of [s]. [whole]: shown whole (the video's page), not
     * small and cut at 16:9 as in the lists: the labels are drawn for the part that is seen.
     */
    fun of(s: LoadedSource, url: String?, whole: Boolean = false): String? {
        if (url == null || !url.startsWith(INNER)) return PluginVpn.media(url)
        val asked = if (url.startsWith(INNER + "badge?")) url + (if (whole) "&r=0" else "&r=1.7778&z=1.6") else url
        return runCatching {
            "http://127.0.0.1:" + port() + "/c/" + sign(s.id, asked) + "/" + s.id + "/" + Base64.encodeToString(asked.toByteArray(), FLAGS)
        }.getOrNull()
    }

    private fun sign(id: Long, url: String): String =
        MessageDigest.getInstance("SHA-256").digest(secret + "$id\n$url".toByteArray()).take(12).joinToString("") { "%02x".format(it.toInt() and 0xff) }

    @Synchronized
    private fun port(): Int {
        server?.takeIf { !it.isClosed }?.let { return it.localPort }
        val local = InetAddress.getByName("127.0.0.1")
        // The same port every time, for the addresses kept; taken by another app: any other
        val s = try {
            ServerSocket(20_000 + (Covers::class.java.name.hashCode() and 0x7fffffff) % 12_000, 32, local)
        } catch (_: IOException) {
            ServerSocket(0, 32, local)
        }
        server = s
        pool.execute {
            while (!s.isClosed) {
                val sock = runCatching { s.accept() }.getOrNull() ?: break
                pool.execute { runCatching { sock.use(::handle) } }
            }
        }
        return s.localPort
    }

    private fun handle(sock: Socket) {
        sock.soTimeout = 30_000
        val input = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
        val out = sock.getOutputStream()
        val first = input.readLine()?.split(" ") ?: return
        while (true) if (input.readLine().isNullOrEmpty()) break
        val head = first[0] == "HEAD"
        val seg = first.getOrElse(1) { "" }.split("/")
        if ((!head && first[0] != "GET") || seg.size != 5 || seg[1] != "c") return none(out)
        val id = seg[3].toLongOrNull() ?: return none(out)
        val url = runCatching { String(Base64.decode(seg[4], FLAGS)) }.getOrNull() ?: return none(out)
        // (only addresses made here: no other app can ask the extensions for anything)
        if (!MessageDigest.isEqual(sign(id, url).toByteArray(), seg[2].toByteArray())) return none(out)
        val got = runCatching { load(id, url) }
            .onFailure { android.util.Log.w("AniyomiPlugin", "Cover not loaded: $it") }.getOrNull() ?: return none(out)
        out.write(
            ("HTTP/1.1 200 OK\r\nContent-Type: ${got.second}\r\nContent-Length: ${got.first.size}\r\n" +
                "Cache-Control: max-age=86400\r\nConnection: close\r\n\r\n").toByteArray(Charsets.ISO_8859_1),
        )
        if (!head) out.write(got.first)
        out.flush()
    }

    /** Asked as Aniyomi asks a cover: the source's client and headers (so through the VPN when on). */
    private fun load(id: Long, url: String): Pair<ByteArray, String>? {
        val source = AniyomiRuntime.source(id).source as? AnimeHttpSource ?: return null
        val request = Request.Builder().url(url).headers(source.headers).build()
        return source.client.newCall(request).execute().use { r ->
            if (!r.isSuccessful) null else r.body.bytes() to (r.header("Content-Type") ?: r.body.contentType()?.toString() ?: "image/jpeg")
        }
    }

    private fun none(out: OutputStream) {
        out.write("HTTP/1.1 404 Not Found\r\nContent-Length: 0\r\nConnection: close\r\n\r\n".toByteArray())
        out.flush()
    }
}
