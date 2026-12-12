# Aniyomi plugin for PipePipe

Watch what [Aniyomi](https://github.com/aniyomiorg/aniyomi) anime extensions offer inside
[PipePipe](https://github.com/InfinityLoop1308/PipePipe), without the Aniyomi app.

- **Sources** ("Fontes"): every loaded source, as a channel. Its anime are in the *Playlists* tab.
- After the first load, every source also gets two kiosks in the drawer: *Populares* and
  *Recentes*.
- An **anime** is a playlist whose videos are its episodes (first episode first).
- An **episode** plays the videos the extension finds (all qualities/servers, with the headers
  the extension asks for, and its subtitles).
- **Search** asks every loaded source at once.

## Settings (PipePipe → Settings → Plugins → Aniyomi)

| Setting | Meaning |
|---|---|
| Repositórios de extensões | URLs of Aniyomi (anime) extension repositories (`.../index.min.json`, `.../repo.json` or `.../index.pb`), separated by commas or spaces. Manga (Tachiyomi/Mihon) repositories are ignored. The APKs are downloaded into PipePipe and loaded without installing them. |
| Extensões a usar | Names or package names, separated by commas (`Anime Fire, animegg`). `*` (the default) = only the extensions installed on the device as APKs (repositories only bring newer versions of them; none installed = none); empty = none. Repository extensions are used only when chosen by name (or with *Marcar todas* in the list). |
| Escolher extensões da lista | Opens a checklist of the extensions (installed and from the repositories) and fills "Extensões a usar". |
| Idiomas | Language codes (`pt-BR, en, all`); `*` = all. |
| Escolher idiomas da lista | Opens a checklist of the languages of the extensions on offer (with how many each has) and fills "Idiomas". |
| Fontes no menu | Which sources appear in the side menu and in what order: names or numbers (as in "Fontes"), separated by commas; `*` = all (the remaining ones, where it is: `3, *`); empty = none. |
| Escolher fontes do menu da lista | Opens a checklist of the loaded sources and fills "Fontes no menu"; the ▲▼ arrows set the menu order. |
| Configurações das extensões (fontes) | Pick a source and open its own settings, the ones Aniyomi shows under the extension's ⚙ (quality, server, account, channels...). |
| Editar textos em várias linhas | Opens one of the list settings in a multi-line editor, one item per line (PipePipe itself only shows one line). |
| Mostrar fontes +18 | Load NSFW extensions too. |
| Usar extensões instaladas | Also load extension apps installed on the device (only the ones Android lets PipePipe see: on Android 11+ apps are hidden from each other). |
| Mostrar a lista "Fontes" no menu | On by default. Off: the side menu shows only the sources of "Fontes no menu" (no "Fontes" list) and the search looks only in them. With the settings password, nobody can reach other sources. |
| Armazenamento: ver e limpar | Shows what the plugin takes (downloaded extension APKs, repository indexes, network cache; the source settings and the whole PipePipe app for reference) with each extension's size, and clears the checked items or everything. Whatever is cleared is downloaded again when needed; settings are never deleted. |
| Apagar todos os dados (restaurar padrão) | Factory reset (uninstalling the plugin keeps its data): deletes the downloaded extensions, caches, the list of sources, every source's settings and every plugin setting (the password too), then restarts PipePipe. Extensions installed as APKs stay. Asked twice. |
| Senha das configurações | Sets, changes or removes a password (none by default). With one, these settings ask for it every time they open: cancelled or wrong, the screen closes. It does not stop uninstalling the plugin or clearing PipePipe's data. |

Every list has *Marcar todas* / *Nenhuma* buttons and a `*` button (all, also the ones that come
later). The side menu follows the sources by itself: when the settings change, an extension app is
installed, updated or removed, or a source's settings make new sources (e.g. a Telegram chat added as
a source), the sources are loaded again in the background and PipePipe's main screen is rebuilt.

Upgrading from 0.2.x: an empty "Extensões a usar" or "Fontes no menu" (which meant all) becomes `*`.
Since 0.5.0, `*` in "Extensões a usar" no longer means every extension of the repositories when none
is installed: a first install loads only the installed extensions until others are chosen.

## Limitations

- Source settings are drawn by the plugin from the extension's androidx.preference objects (its own
  copy of that API, `aniyomi-api/src/main/java/androidx/preference`): text, list, multi-choice,
  on/off and number settings, categories and click actions. Custom preference widgets are not drawn.
- No Cloudflare bypass through a WebView: sources behind an interactive Cloudflare challenge fail.
- Torrent sources and sources that need Aniyomi's own services (tracking, JavaScript engine) do not
  work.
- Sources that serve video from a local server (`http://127.0.0.1`) need a host that allows
  cleartext traffic to localhost (the pauloslash fork does; the official PipePipe does not).
- Android 8.0 or newer.

## How it works

The package holds a tiny Java entry class and `aniyomi-impl.zip`: Aniyomi's source API (from
aniyomiorg/aniyomi, Apache-2.0, trimmed: `aniyomi-api/`) plus the libraries extensions link to
(Kotlin, coroutines, kotlinx.serialization, OkHttp, RxJava 1, Injekt, jsoup, NanoHTTPD) and the
PipePipe service (`glue/`). The entry class loads it with a child-first class loader, because the
host's copies of these libraries are shrunk by R8. Extension APKs are loaded on top of it.

Nothing is loaded when the app starts beyond registering the service; extensions are loaded the
first time a list is opened.

Downloaded APKs and repository indexes live in the app **cache** (Android's "Clear cache" empties it;
they are downloaded again on the next load); APKs of extensions that are no longer chosen are deleted
after each load. Only the settings and the list of sources stay in the app data. Up to 0.4.0 the APKs
were kept in the app data: 0.5.0 deletes those once.

## Build

```
./gw.sh assembleRepo     # build/repo/aniyomi-<versionCode>.ppp
./gw.sh :tools:index     # build/repo/index.json, signed with ~/.config/extsmith/signing/repos/pp-default/plugin-signing.key
```

Requires JDK 25 (`~/.jdks/jdk-25*` or `JAVA_HOME`) and the Android SDK (`ANDROID_HOME`, platform
`android-37.0`). The plugin API comes from `../../pipepipe/PipePipeExtractor` (override with
`extractorDir=` in `local.properties`).

The signing key is the one of the pauloslash/pipepipe-plugins repository (ExtSmith's `pp-default`),
shared by all its plugins and pinned by PipePipe on first install: never replace it. (0.5.0 moved to
it from the old key: uninstall the old plugin and install it again; settings and data are kept.)

## License

Apache-2.0 for the code taken from Aniyomi (`aniyomi-api/`); GPL-3.0 for the rest, like PipePipe.
