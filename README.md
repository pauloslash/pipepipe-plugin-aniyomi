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
| Extensões a usar | Names or package names, separated by commas (`Anime Fire, animegg`). `*` = all extensions of the chosen languages. |
| Escolher extensões da lista | Opens a checklist of the extensions (installed and from the repositories) and fills "Extensões a usar". |
| Fontes no menu | Which sources appear in the side menu and in what order: names or numbers (as in "Fontes"), separated by commas; empty = all. |
| Escolher fontes do menu da lista | Opens a checklist of the loaded sources and fills "Fontes no menu"; the ▲▼ arrows set the menu order. |
| Idiomas | Language codes (`pt-BR, en, all`); empty = all. |
| Editar textos em várias linhas | Opens one of the list settings in a multi-line editor, one item per line (PipePipe itself only shows one line). |
| Mostrar fontes +18 | Load NSFW extensions too. |
| Usar extensões instaladas | Also load extension apps installed on the device (only the ones Android lets PipePipe see: on Android 11+ apps are hidden from each other). |

Changes take effect the next time a list is opened.

## Limitations

- Source preferences (quality, server, language of each source) keep their default values: the
  plugin cannot show Aniyomi's preference screens.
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

## Build

```
./gw.sh assembleRepo     # build/repo/aniyomi-<versionCode>.ppp
./gw.sh :tools:index     # build/repo/index.json, signed with ~/.config/pipepipe-fork/plugin-signing.key
```

Requires JDK 25 (`~/.jdks/jdk-25*` or `JAVA_HOME`) and the Android SDK (`ANDROID_HOME`, platform
`android-37.0`). The plugin API comes from `../../pipepipe/PipePipeExtractor` (override with
`extractorDir=` in `local.properties`).

The signing key is shared by all pauloslash plugins and pinned by PipePipe on first install:
never replace it.

## License

Apache-2.0 for the code taken from Aniyomi (`aniyomi-api/`); GPL-3.0 for the rest, like PipePipe.
