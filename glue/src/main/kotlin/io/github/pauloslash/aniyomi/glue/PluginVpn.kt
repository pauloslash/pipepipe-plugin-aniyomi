package io.github.pauloslash.aniyomi.glue

import com.grack.nanojson.JsonParser
import eu.kanade.tachiyomi.network.NetworkHelper
import okhttp3.Headers.Companion.toHeaders
import org.schabi.newpipe.extractor.plugin.PluginPreferences

/**
 * The plugin's VPN / proxy (ExtSmithVpn.kt, the same as the ExtSmith extensions'), with no change
 * to the app: every request of the extensions (the one client of NetworkHelper) goes through it,
 * and what the app loads itself (covers, videos, HLS, subtitles) is given to it as addresses of a
 * server of the plugin on 127.0.0.1, fetched through it. While on, nothing goes out directly.
 * Settings: on/off (with its state and last result), when the app opens, the kind, the proxy
 * address and a test; turned on or changed, it is tested at once and the IP shown.
 */
object PluginVpn {
    private const val TEST = "extsmith_vpn_test"
    private const val VPNS = "extsmith_vpn_vpns"
    private const val RETRY = "Abra as configurações de novo e tente outra vez"

    private val TEXTS = arrayOf(
        "A VPN do Android está desligada: ligue-a no app de VPN, ou desative a VPN do plugin nas configurações",
        "O endereço do proxy não é válido: socks5://usuário:senha@servidor:porta ou http://servidor:porta",
        "Testando a VPN…",
        "Funcionando: os sites veem o IP {0}",
        "Atenção: os sites veem o mesmo IP de sem a VPN ({0})",
        "Não conectou: {0}",
        "Ativa",
        "Desativada",
        "testando…",
        "conectada, os sites veem o IP {0} (às {1})",
        "conectada, mas os sites veem o mesmo IP de sem a VPN: {0} (às {1})",
        "não conectou: {0} (às {1})",
        "caiu: {0} (às {1}). Nada é acessado até ela voltar",
        "conectada de novo (às {1})",
        "VPN caiu: nada é acessado até ela voltar ou até você desativá-la nas configurações do plugin ({0})",
        "VPN conectada de novo",
        "Ativa: tudo o que as extensões acessam (páginas, capas, vídeos, legendas, repositórios) passa pela VPN. Se ela cair, nada é acessado até ela voltar ou até você desativá-la aqui",
    )

    private const val PICKERS = """[
      {"key": "extsmith_vpn_start", "title": "VPN ao abrir o app", "hint": "toque para escolher",
       "labels": ["Lembrar o último estado", "Sempre com a VPN ativa", "Sempre com a VPN desativada"], "values": ["last", "on", "off"]},
      {"key": "extsmith_vpn_mode", "title": "Tipo de VPN", "hint": "toque para escolher",
       "labels": ["Proxy (SOCKS5 / HTTP)", "VPN do Android (ligada num app de VPN)"], "values": ["proxy", "system"]}
    ]"""

    @Volatile
    private var vpn: ExtSmithVpn? = null

    /** Before the network is first used: its client is made through the VPN. */
    fun init(p: PluginPreferences) {
        if (vpn != null) return
        val v = ExtSmithVpn(
            { "aniyomi" },
            { k -> if (k == ExtSmithVpn.ON) (if (p.getBoolean(k)) "1" else "0") else p.getString(k).orEmpty() },
            { k, value -> if (k == ExtSmithVpn.ON) p.putBoolean(k, value == "1") else p.putString(k, value) },
            TEXTS,
            { AniyomiRuntime.network.client },
        )
        vpn = v
        NetworkHelper.wrap = { v.builder(it).build() }
        runCatching {
            Pickers.marker = AniyomiRuntime.LOCK_KEY
            Pickers.install(p, JsonParser.array().from(PICKERS), RETRY)
            Pickers.action(p, TEST, null, null, RETRY) { v.test() }
            Pickers.action(p, VPNS, null, null, RETRY) { Pickers.openVpnSettings() }
            Pickers.summary(ExtSmithVpn.ON) { v.summary() }
            v.bindSummary { Pickers.refreshNow() }
        }
        p.addChangeListener { k -> if (k.startsWith("extsmith_vpn_") && k != TEST && k != VPNS) v.changedSoon() }
        // The choice for when the app opens, and a quiet test when on
        v.on
    }

    /** An address the app loads itself: through the plugin's server while the VPN is on. */
    fun media(url: String?, headers: Map<String, String>? = null): String? {
        val v = vpn ?: return url
        if (url.isNullOrBlank()) return url
        return v.media(url, headers?.toHeaders())
    }
}
