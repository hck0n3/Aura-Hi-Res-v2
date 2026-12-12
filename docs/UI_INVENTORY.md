# Inventario completo de la interfaz — Aura Hi-Res Player

> **Para qué existe este documento.** Antes de reescribir una sola línea de la interfaz hay que saber
> exactamente qué botones, acciones, gestos y pantallas expone la app HOY. Cada fila de este inventario
> es una función que el rediseño tiene que colocar en algún sitio de forma explícita. Lo que no aparezca
> en el diseño nuevo y esté en esta lista, se habrá perdido en silencio.
>
> Este documento **no propone ningún diseño** y **no sugiere quitar nada**. Sólo enumera.
>
> **Nota (2026-11-22, D-002, decisión del dueño):** el reproductor CLÁSICO (`ui/player/Player.kt`,
> `BottomSheetPlayer`) se borró: con `SINGLE_UI = true` ya no se podía abrir desde ningún sitio. Las filas de
> este inventario que citan `ui/player/Player.kt` describen ese reproductor; su equivalente vivo es
> `ui/newui/AuraPlayer.kt`. `InlineLyricsView` sigue existiendo, ahora en `ui/player/InlineLyricsView.kt`.
>
> Desde la reconciliación del 2026-11-23 (fila 775 del registro), cada fila que cita `ui/player/Player.kt` lleva
> **[RETIRADO D-002]**: esa cita ya no existe. Los controles vivos del reproductor Aura que no tenían fila están en §2.3b.
> Las filas de archivos borrados después (chat de sala, Qobuz, `Preference.kt`, `SearchBar.kt`, `IntegrationScreen.kt`,
> visualizador de espectro) llevan **[RETIRADO: …]** con el motivo; se conservan para que se vea qué se quitó.

---

## Cómo leer este inventario

**Fuente de las etiquetas.** La carpeta `app/src/main/res/values/` está en **inglés** (es el idioma base).
El texto que el dueño ve en el móvil viene de `app/src/main/res/values-es/`. Comprobado:
**1.598 strings en inglés, 1.599 en español, 0 sin traducir.** Todas las etiquetas de abajo se han
resuelto contra `values-es/strings.xml` y `values-es/echo_strings.xml`.

Marcas que aparecen en la columna *Nombre*:

| Marca | Significado |
|---|---|
| `(R.string.x)` | La etiqueta viene de recursos y está traducida. |
| `(hardcoded)` | El texto está escrito a mano en Kotlin. **No es traducible**: si algún día se añade otro idioma, se quedará como está. |
| `(hardcoded, en inglés)` | Igual, pero además el usuario español ve inglés hoy mismo. |
| `(solo icono)` | El control no tiene texto; se indica su `contentDescription` si existe. |

**Columna Tipo**
- *acción primaria* — el motivo por el que existe la pantalla.
- *acción secundaria* — útil pero no es el eje de la pantalla.
- *conmutador* — enciende/apaga o cicla entre estados.
- *navegación* — lleva a otra pantalla, menú o diálogo.
- *destructiva* — borra, quita o interrumpe algo difícil de deshacer.
- *informativo* — no se pulsa; muestra estado. Se incluye porque si el rediseño lo borra, el usuario pierde información.

**Columna Frecuencia** — cuántas veces lo toca un usuario normal: *constante* (varias veces por sesión),
*diaria*, *ocasional* (algunas veces al mes), *rara* (se configura una vez o casi nunca).

**Columna Condicional** — `siempre` significa que el control está visible en todos los estados.
Cualquier otra cosa es una condición: ese control **no sale en una captura de pantalla normal** y es
justo el tipo de cosa que un mockup se come sin que nadie lo note.

**Rutas.** Todas las rutas son relativas a la raíz del repo. Ojo con el desfase entre paquete y disco:
el paquete Kotlin es `iad1tya.echo.music` pero la carpeta en disco es `com/music/echo/`.

---

## Índice

**El inventario, pantalla por pantalla**

1. [Esqueleto de la app y mapa de navegación](#1-esqueleto-de-la-app-y-mapa-de-navegación) — las 70 rutas, la barra inferior, el rail, las puertas de términos y licencia, el onboarding, la migración
2. [**Reproductor**](#2-reproductor) — 13 superficies distintas
3. [Reproductor > menú «Más»](#3-reproductor--menú-más-chip--oldplayermenu)
4. [Cola](#4-cola)
5. [Cola > menú ⋮](#5-cola--menú---playermenu)
6. [Cola > menú de canción](#6-cola--menú-de-canción--queuemenu)
7. [Letras](#7-letras)
8. [Diálogos auxiliares del reproductor](#8-diálogos-auxiliares-del-reproductor)
9. [Menús de elemento](#9-menús-de-elemento-canción-álbum-artista-lista)
10. [Inicio](#10-inicio)
11. [Búsqueda](#11-búsqueda)
12. [Descubrimiento](#12-descubrimiento-explorar-géneros-novedades-podcasts)
13. [Historial, Estadísticas, Cuenta, Sesión](#13-historial-estadísticas-cuenta-sesión)
14. [Escuchar juntos y chat](#14-escuchar-juntos-y-chat)
15. [Reconocer música](#15-reconocer-música)
16. [Modo Ambiente](#16-modo-ambiente)
17. [Biblioteca, Artista, Álbum y Listas](#17-biblioteca-artista-álbum-y-listas-de-reproducción)
18. [Ajustes](#18-ajustes) — 31 pantallas

**Las cuatro listas que el rediseño necesita**

19. [**Recuento total**](#19-recuento-total) — cuántos controles hay exactamente
20. [**Controles condicionales**](#20-controles-condicionales--los-más-fáciles-de-perder) — los que no salen en una captura normal
21. [**Gestos**](#21-gestos--lo-que-ningún-mockup-puede-enseñar) — pulsación larga, deslizar, arrastrar, doble toque
22. [Diálogos y hojas modales](#22-diálogos-y-hojas-modales-apéndice)
23. [**Controles muertos y placebos**](#23-controles-muertos-pantallas-inalcanzables-y-placebos)
24. [Lo que no se ha podido determinar](#24-lo-que-no-se-ha-podido-determinar)
25. [Anexo: widgets, mosaico, atajos, notificación y Android Auto](#25-anexo--superficies-fuera-de-la-interfaz-compose)

---

# 1. ESQUELETO DE LA APP Y MAPA DE NAVEGACIÓN

## 1.1 Cadena de arranque (qué envuelve a qué)

`MainActivity.onCreate` → `setContent` (`app/src/main/kotlin/com/music/echo/MainActivity.kt:568-582`):

```
TermsGate            (legal/TermsScreens.kt:99)     ← bloquea TODA la app si no se han aceptado los términos
  └─ LicenseGate     (license/LicenseGate.kt:19)    ← bloquea TODA la app según el estado de la licencia
       └─ echomusicApp                              (MainActivity.kt:588)
            └─ Scaffold
                 ├─ topBar    = TopAppBar                     (MainActivity.kt:1224-1347)
                 ├─ bottomBar = BottomSheetPlayer + FloatingNavigationToolbar   (móvil, :1375-1436)
                 │              o solo BottomSheetPlayer                        (tablet/TV, :1437-1490)
                 └─ content   = [ AppNavigationRail? | NowPlayingSidePanel? | NavHost | NowPlayingSidePanel? ]
                 + BottomSheetMenu (:1663) + BottomSheetPage (:1668) + capa PiP (:1677) + 5 diálogos
```

**Consecuencia para el rediseño:** el reproductor NO es una pantalla del `NavHost`. Es una hoja
(`BottomSheet`) que vive en el `bottomBar` del `Scaffold` y se superpone a cualquier pantalla.
Cambiar eso cambia el esqueleto entero.

## 1.2 Destinos de la barra inferior

Definidos en `ui/screens/Screens.kt:17-47`. La etiqueta solo se dibuja en el ítem **seleccionado**
(`ui/component/FloatingNavigationToolbar.kt:131`, `:451-486`).

| Orden | Ruta | Etiqueta (ES) | Icono inactivo / activo | archivo:línea |
|---|---|---|---|---|
| 1 | `home` | **Inicio** | `home_outlined` / `home_filled` | `ui/screens/Screens.kt:17-22` |
| 2 | `search_input` | **Buscar** | `search` / `search` (idéntico) | `ui/screens/Screens.kt:24-29` |
| 3 | `listen_together` | **Juntos** | `group_outlined` / `group_filled` | `ui/screens/Screens.kt:31-36` |
| 4 | `library` | **Biblioteca** | `library_music_outlined` / `library_music_filled` | `ui/screens/Screens.kt:38-43` |

**Ojo:** «Juntos» solo aparece en la barra si el ajuste *«Escuchar juntos en la barra superior»* está
**desactivado**. Por defecto está ACTIVADO, así que **la barra que ve el dueño hoy tiene 3 ítems, no 4**.

## 1.3 Personalización del esqueleto que el usuario SÍ puede cambiar

| Ajuste (ES) | Efecto | Preferencia | Se define en | Se aplica en |
|---|---|---|---|---|
| **Escuchar juntos en la barra superior** | Mueve «Juntos» de la barra inferior a un icono del top bar (barra de 3 ítems) | `ListenTogetherInTopBarKey` (ON por defecto) | `ui/screens/settings/AppearanceSettings.kt:1818-1819` | `MainActivity.kt:792-799`, icono `:1273-1284` |
| **Pestaña abierta predeterminada** (Inicio / Buscar / Biblioteca) | Cambia el destino de arranque | `DefaultOpenTabKey` (HOME) | `ui/screens/settings/AppearanceSettings.kt:1747-1754` | `MainActivity.kt:801-803`, `:1557-1562` |
| **Tipo de aparato** (Automático / Móvil / Tablet / Plegable / TV) — NUEVO 2026-11-26, fila 895 | Elige la forma de la interfaz. «Automático» (por defecto) es la detección de siempre; con «TV» (o una Android TV real en Automático) sale la interfaz de TV (desde 2026-12-03, la barra de arriba al estilo de Spotify en Google TV y las pantallas de `ui/tv`; antes, el riel lateral con etiquetas y «Ajustes»), sin barra de abajo, y el reproductor a pantalla completa; «Móvil» quita la interfaz ancha, «Tablet» la pone, «Plegable» la deja al pliegue. Ninguna elección apaga el anillo del mando en una TV real. Una caja de TV que no se anuncia como TV (Android normal, sin táctil) sigue en «Automático» con la interfaz de tablet/móvil y el anillo del mando: la interfaz de TV la da elegir «TV» a mano | `DeviceFormChoiceKey` (AUTO) | `ui/screens/settings/AppearanceSettings.kt` (grupo «Varios», tras «Pestaña abierta predeterminada») | `ui/utils/DeviceFormUi.kt` (`ProvideDeviceForm`, en `MainActivity` `setContent`) → `TvUi.kt` (`rememberIsTvOrCar`, `rememberIsWideShell`), `MainActivity.kt` (`tvShell`, `showRail`, `auraWideBottom`) |
| **Vista dividida estilo Spotify** | Fuerza rail lateral + panel a cualquier ancho | `ForceSplitViewKey` | `ui/screens/settings/PerformanceSettings.kt:147` | `ui/utils/TvUi.kt:60-63`, `:98-101` |
| **Mostrar el panel del reproductor** | Muestra/oculta `NowPlayingSidePanel` | `ShowNowPlayingPanelKey` (ON) | `ui/screens/settings/PerformanceSettings.kt:200` | `MainActivity.kt:879`, `:900-903` |
| **Panel del reproductor a la izquierda** | Mueve el panel al lado izquierdo | `SidePanelOnLeftKey` (OFF) | `ui/screens/settings/PerformanceSettings.kt:174` | `MainActivity.kt:878`, `:1540`, `:1648` |

**No configurable:** el orden de los destinos, sus iconos, ni añadir o quitar otros.

**Barra ↔ rail automático** (`MainActivity.kt:867-870`): el rail sustituye a la barra inferior cuando
la ventana es apaisada o ≥ 600 dp de ancho, salvo en la pantalla de Búsqueda y en el Modo Ambiente.

## 1.4 Las 70 rutas registradas

Todas en `app/src/main/kotlin/com/music/echo/ui/screens/NavigationBuilder.kt`.

| # | Ruta | Pantalla | Registro | ¿Alcanzable? |
|---|---|---|---|---|
| 1 | `home` | `HomeScreen` | `:76` | sí (barra/rail, arranque) |
| 2 | `search_input` | `SearchScreen` | `:80` | sí (barra/rail, atajo de app) |
| 3 | `library` | `LibraryScreen` | `:96` | sí (barra/rail, atajo de app) |
| 4 | `listen_together` | `ListenTogetherScreen` | `:100` | sí (top bar / barra) |
| 5 | `listen_together_from_topbar` | `ListenTogetherScreen` (con top bar) | `:105` | ⚠️ **NO — ruta muerta** |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** 6 | `listen_together/chat` | `CommentTogetherScreen` | `:110` | sí (`ListenTogetherScreen.kt:736`) |
| 7 | `history` | `HistoryScreen` | `:114` | sí (`MainActivity.kt:1286`) |
| 8 | `local_songs` | `LocalSongScreen` | `:118` | sí (Biblioteca Mix) |
| 9 | `favorite_albums` | `FavoriteAlbumsScreen` | `:122` | sí (Biblioteca Mix) |
| 10 | `release_radar` | `ReleaseRadarScreen` | `:126` | sí (Biblioteca Mix) |
| 11 | `stats` | `StatsScreen` | `:130` | sí (`SettingsScreen.kt:293`) |
| 12 | `mood_and_genres` | `MoodAndGenresScreen` | `:134` | sí (Inicio) |
| 13 | `account` | `AccountScreen` | `:138` | sí (`HomeScreen.kt:1881`) |
| 14 | `new_release` | `NewReleaseScreen` | `:142` | ⚠️ **NO — ruta muerta** |
| 15 | `browse/{browseId}` | `BrowseScreen` | `:148` | sí (Inicio, deep link) |
| 16 | `search/{query}` | `OnlineSearchResult` | `:163` | sí (25 sitios) |
| 17 | `album/{albumId}` | `AlbumScreen` | `:194` | sí (~35 sitios + deep links) |
| 18 | `artist/{artistId}` | `ArtistScreen` | `:205` | sí (~45 sitios + deep links) |
| 19 | `artist/{id}/songs` | `ArtistSongsScreen` | `:216` | sí |
| 20 | `artist/{id}/albums` | `ArtistAlbumsScreen` | `:227` | sí |
| 21 | `artist/{id}/items?...` | `ArtistItemsScreen` | `:238` | sí |
| 22 | `artist/section_buffer` | `ArtistAlbumsGridScreen` | `:257` | sí |
| 23 | `online_playlist/{id}` | `OnlinePlaylistScreen` | `:261` | sí (+ widget, deep links) |
| 24 | `local_playlist/{id}` | `LocalPlaylistScreen` | `:272` | sí (+ widget) |
| 25 | `auto_playlist/{playlist}` | `AutoPlaylistScreen` | `:283` | sí (`liked`/`downloaded`/`exported`/`uploaded`) |
| 26 | `cache_playlist/{playlist}` | `CachePlaylistScreen` | `:294` | sí (`cached`) |
| 27 | `top_playlist/{top}` | `TopPlaylistScreen` | `:305` | sí (+ widget) |
| 28 | `youtube_browse/{id}?params=` | `YouTubeBrowseScreen` | `:316` | sí |
| 29 | `settings` | `SettingsScreen` | `:332` | sí |
| 30 | `settings/update` | `UpdateSettings` | `:336` | sí |
| 31 | `settings/accounts` | `AccountsScreen` | `:342` | sí |
| 31b | `settings/accounts/subscription_cleanup` | `SubscriptionCleanupScreen` (fila 813) | NavigationBuilder | sí (Ajustes ▸ Cuentas, con sesión iniciada) |
| 31c | `settings/accounts/tv_link_receive` | `TvLinkReceiveScreen` (fila 907) | NavigationBuilder | sí (Ajustes ▸ Cuentas ▸ «Iniciar sesión con el móvil», en la TV o sin sesión) |
| 31d | `settings/accounts/tv_link_send?code={code}` | `TvLinkSendScreen` (fila 907) | NavigationBuilder | sí (Ajustes ▸ Cuentas ▸ «Iniciar sesión en la TV», con sesión; y el QR `echomusic://tvlogin?c=…` leído con la cámara) |
| 32 | `settings/lastfm` | `LastFMSettingsScreen` | `:346` | sí |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** 33 | `settings/qobuz` | `QobuzSettingsScreen` | `:350` | sí |
| 34 | `settings/appearance` | `AppearanceSettings` | `:354` | sí |
| 35 | `settings/appearance/theme` | `ThemeScreen` | `:358` | sí |
| 36 | `settings/appearance/liquidglass` | `GlassEffectSettings` | `:362` | sí (solo si el dispositivo es elegible) |
| 37 | `settings/content` | `ContentSettings` | `:366` | sí |
| 38 | `uptime` | `UptimeScreen` | `:370` | sí (`ContentSettings.kt:1361`) |
| 39 | `settings/content/romanization` | `RomanizationSettings` | `:374` | sí |
| 40 | `settings/ai` | `AiSettings` | `:378` | sí |
| 41 | `settings/player` | `PlayerSettings` | `:382` | sí |
| 42 | `settings/youtube_decryption` | `YoutubeDecryptionSettings` | `:386` | sí |
| 43 | `settings/sound` | `SoundSettings` | `:390` | sí (+ menú del reproductor) |
| 44 | `settings/performance` | `PerformanceSettings` | `:394` | sí |
| 45 | `settings/sound/autoeq` | `AutoEqScreen` | `:398` | sí |
| 46 | `settings/storage?...` | `StorageSettings` | `:402` | sí |
| 47 | `settings/equalizer` | `AxionEqScreen` | `:420` | sí (Ajustes, chip «Audio» del reproductor, menú de la cola) |
| 48 | `settings/privacy` | `PrivacySettings` | `:424` | sí |
| 49 | `settings/backup_restore` | `BackupAndRestore` | `:428` | sí |
| 50 | `settings/spotify_import?...` | `SpotifyImportScreen` | `:435` | sí |
| 51 | `migration` | `MigrationScreen` | `:451` | sí |
| 52 | `migration/tidal` | `MigrationTidalScreen` | `:455` | sí |
| 53 | `migration/apple` | `MigrationAppleScreen` | `:459` | sí |
| 53b | `migration/amazon` | `AuraMigrationAmazonScreen` (filas 844-845; sin gemela clásica) | NavigationBuilder | sí (Migración > «Amazon Music») |
| 54 | `settings/ytm_sync?...` | `YtmSyncScreen` | `:463` | sí |
| 55 | `settings/integrations/listen_together` | `ListenTogetherSettings` | `:474` | sí |
| 56 | `settings/about` | `AboutScreen` | `:478` | sí |
| 56b | `settings/feedback` | `FeedbackScreen` | NavigationBuilder | sí (Ajustes / Acerca de) |
| 57 | `settings/terms` | `TermsScreen` | `:482` | sí (Acerca de) |
| 57b | `settings/privacy_policy` | `legal/TermsScreens.kt` `PrivacyPolicyScreen` (fila 774) | NavigationBuilder | sí (Privacidad / Acerca de) |
| 58 | `settings/logs` | `LogsScreen` | `:486` | sí |
| 59 | `update` | `UpdateScreen` | `:490` | sí |
| 60 | `login` | `LoginScreen` | `:494` | sí |
| 61 | `onboarding_artists` | `OnboardingArtistsScreen` | `:619` | sí (**desde la fila 871**: Ajustes > Contenido > «Artistas favoritos»; ya no está en la bienvenida) |
| 62 | `onboarding_genres` | `OnboardingGenresScreen` | `:623` | sí (**desde la fila 871**: Ajustes > Contenido > «Géneros que te gustan») |
| 63 | `onboarding_spotify` | `OnboardingSpotifyScreen` | `:627` | ⚠️ **NO desde la fila 871** — ruta registrada (la fija el guardián de la fila 494) pero nada navega a ella; lo que hacía (importar Spotify) está en «Conecta tu música» y en Ajustes > Copia de seguridad > Importar |
| 64 | `onboarding_youtube` | `OnboardingYouTubeScreen` | `:631` | ⚠️ **NO desde la fila 871** — igual; sincronizar con la cuenta de Google está en «Conecta tu música», la hoja de cuenta y Ajustes > Copia de seguridad > Importar |
| 64b | `onboarding_connect` | `ui/screens/welcome/WelcomeConnectScreen.kt` `WelcomeConnectScreen` («Conecta tu música», fila 871) | `:636` | sí (solo instalación nueva, tras la licencia) |
| 64c | `onboarding_done` | `WelcomeDoneScreen` («Listo», fila 871) | `:640` | sí (desde «Conecta tu música») |
| 65 | `podcasts?feedUrl=` | `PodcastScreen` | `:514` | sí |
| 66 | `recognition?autoStart=` | `RecognitionScreen` | `:527` | sí (FAB micrófono, tile, widget) |
| 67 | `recognition_history` | `RecognitionHistoryScreen` | `:542` | sí |
| 68 | `settings/changelog` | `ChangelogScreen` | `:545` | sí |
| 69 | `settings/commits` | `CommitScreen` | `:548` | ⚠️ **NO — ruta muerta** |
| 70 | `ambient_mode` | `AmbientModeScreen` | `:553` | sí (menú de la cola) |
| 71 | `settings/content/hidden` | `HiddenItemsScreen` («Ocultos», fila 811) | `:439` | sí (Ajustes > Contenido > Inicio y descubrimiento) |
| 71b | `settings/cloud` | `ui/screens/settings/CloudAccountsScreen.kt` `CloudAccountsScreen` («Nube (OneDrive y Dropbox)», fila 890) | NavigationBuilder | sí (Ajustes ▸ Cuentas y sincronización; en pantalla ancha, en el panel derecho) |

## 1.5 Barra superior del esqueleto

Visible solo en `home`, `library` y `listen_together` — nunca en Ajustes (`MainActivity.kt:1043-1050`).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Wordmark «AURA HI-RES» | Barra superior | `MainActivity.kt:1226-1258` | informativo | constante | solo en `home` |
| Título de pantalla («Buscar» / «Biblioteca» / «Juntos») | Barra superior | `MainActivity.kt:1128-1134`, `:1259-1267` | informativo | constante | en el resto de pantallas principales |
| **Juntos** | Barra superior | `MainActivity.kt:1273-1284` | navegación | ocasional | solo si `ListenTogetherInTopBar` ON (por defecto sí) |
| **Historial** | Barra superior | `MainActivity.kt:1285-1292` | navegación | diaria | solo si no está pausado el historial o hay eventos |
| **Modo sin conexión** *(icono nube/offline + snackbar)* | Barra superior | `MainActivity.kt:1293-1308` | conmutador | ocasional | siempre |
| **Cuenta** *(avatar remoto o engranaje)* → `SettingDialoge` | Barra superior | `MainActivity.kt:1309-1327` | navegación | diaria | siempre; avatar solo si hay imagen de cuenta |

## 1.6 Barra inferior flotante

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Inicio** | Barra flotante | `ui/component/FloatingNavigationToolbar.kt:366-487` · `MainActivity.kt:1402` | navegación | constante | siempre |
| **Buscar** | Barra flotante | ídem | navegación | constante | siempre |
| **Juntos** | Barra flotante | ídem | navegación | diaria | solo si `ListenTogetherInTopBar` OFF |
| **Biblioteca** | Barra flotante | ídem | navegación | constante | siempre |
| **Reconocimiento** *(FAB micrófono)* → `recognition?autoStart=true` | Barra flotante > FAB | `ui/component/FloatingNavigationToolbar.kt:314-330` · handler `MainActivity.kt:929-940` | acción primaria | ocasional | siempre |
| Píldora deslizante del ítem activo | Barra flotante | `ui/component/FloatingNavigationToolbar.kt:222-252` | informativo | constante | siempre |

**Comportamiento oculto:** tocar el ítem YA seleccionado **no navega** — hace *scroll-to-top* de la
pantalla y resetea la barra superior (`MainActivity.kt:1358-1362`, `:1503-1507`).

## 1.7 Rail lateral (pantalla ancha / TV / coche)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Inicio / Buscar / Juntos / Biblioteca *(solo icono, sin etiqueta)* | Rail lateral | `ui/component/AppNavigation.kt:105-121` | navegación | constante | pantalla ancha o apaisada, fuera de `update` |
| **Mantener pulsado en «Buscar» → Reconocimiento** | Rail lateral | `ui/component/AppNavigation.kt:80-103` · handler `MainActivity.kt:1520-1527` | acción secundaria | rara | **solo en el rail — la barra inferior NO tiene este gesto** |
| Anillo de foco D-pad | Rail lateral | `ui/utils/TvUi.kt:142-154` | informativo | — | solo TV/coche |
| **[RETIRADO 2026-12-03: el modo TV se rehízo al estilo de Spotify; ver «Anexo 2026-12-03: modo TV al estilo de Spotify en Google TV»]** **Riel del modo TV** *(NUEVO 2026-11-26, fila 895)*: Inicio · Novedades · Biblioteca · Buscar (· Juntos si no está arriba) con **icono grande y etiqueta**, y **Ajustes** al final | Rail lateral izquierdo (el MISMO `AppNavigationRail`, `tvStyle = true`) | `ui/component/AppNavigation.kt` · `MainActivity.kt` (`tvShell`, `tvRail`, `onRailSettingsClick`) | navegación | constante | solo con «Tipo de aparato» = TV o una Android TV real en Automático; se oculta en la bienvenida, `update`, Modo Ambiente y los inicios de sesión (las pantallas de ventana completa). Recibe la MISMA lista `navigationItems` que la barra del móvil y la cápsula; la pulsación larga en «Buscar» sigue abriendo Reconocer; recuerda el último destino al volver con el mando (`tvFocusRestorer`). En el modo TV no hay barra de abajo ni cápsula, ni reproductor dividido: el minirreproductor sigue abajo, a la derecha del riel, y el reproductor se abre a pantalla completa |

## 1.8 Hoja de cuenta (`SettingDialoge`, se abre desde el avatar)

**Todo el texto está escrito a mano en Kotlin.** Hay una mezcla de idiomas (dos grupos en inglés).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «Aura Hi-Res Player» *(hardcoded)* | Hoja de cuenta > cabecera | `ui/screens/SettingDialoge.kt:88-96` | informativo | constante | siempre |
| Cerrar ✕ *(contentDescription «Close», hardcoded en inglés)* | Hoja de cuenta > cabecera | `ui/screens/SettingDialoge.kt:98-108` | acción secundaria | diaria | siempre |
| Grupo **«Cuenta»** *(hardcoded)* | Hoja de cuenta | `ui/screens/SettingDialoge.kt:115` | informativo | — | solo sin sesión |
| **«Iniciar sesión»** *(hardcoded)* → `login` | Hoja de cuenta | `ui/screens/SettingDialoge.kt:119-122` | navegación | rara | solo sin sesión |
| Grupo **«Preferences»** *(hardcoded, en inglés)* | Hoja de cuenta | `ui/screens/SettingDialoge.kt:129` | informativo | — | solo con sesión |
| **«Usar la cuenta para explorar»** *(hardcoded)* + interruptor | Hoja de cuenta | `ui/screens/SettingDialoge.kt:132-150` | conmutador | rara | solo con sesión |
| **«Sincronización con tu cuenta de Google»** *(hardcoded)* + interruptor | Hoja de cuenta | `ui/screens/SettingDialoge.kt:151-162` | conmutador | rara | solo con sesión |
| **«Sincronizar biblioteca ahora»** *(hardcoded)* — desc. «Toda la biblioteca con tu cuenta. Sigue en segundo plano aunque cierres la app.» | Hoja de cuenta | `ui/screens/SettingDialoge.kt:302-320` | acción primaria | rara | solo con sesión; encola `YtmSyncWorker.TYPE_ALL` |
| **«Estado y programación de la sincronización»** *(hardcoded; hasta la fila 858 «Programar sincronización»)* — desc. «Cada 3 días por defecto, o elige cuándo» → `settings/ytm_sync` | Hoja de cuenta | `ui/screens/SettingDialoge.kt:393-404` | navegación | rara | solo con sesión |
| Grupo **«App»** *(hardcoded)* | Hoja de cuenta | `ui/screens/SettingDialoge.kt:168` | informativo | — | siempre |
| **«Ajustes»** *(hardcoded)* → `settings` | Hoja de cuenta | `ui/screens/SettingDialoge.kt:171-175` | navegación | diaria | siempre |
| **«Acerca de»** *(hardcoded)* + número de versión → `settings/about` | Hoja de cuenta | `ui/screens/SettingDialoge.kt:176-181` | navegación | rara | siempre |

> **Hoja de cuenta «C · Dial» (fila 1112, dueño 2026-12-12) — solo en el teléfono con el diseño nuevo**
> (`rememberAuraSearchDialPhone()`; tableta, ventana ancha, TV, coche y diseño anterior siguen con la tabla de arriba).
> No se quita ni se oculta nada; qué se movió y adónde (`SettingDialogeDialBody`):
> - La hoja es **opaca con placas** (antes cristal); sigue con su barrita, atrás y toque fuera para cerrar, y además
>   gana la **✕ en círculo** de la cabecera («Cerrar»), la misma acción que la ✕ de la ventana clásica.
> - **Cabecera** en placa: foto, nombre (o «Cuenta») y correo; sin sesión, «Aura Hi-Res Player · Cuenta» y el botón
>   turquesa **«Iniciar sesión»** (sustituye al grupo «Cuenta» con su fila; mismo destino `login`).
> - **PREFERENCIAS** (con sesión): «Usar la cuenta para explorar» y «Sincronización con tu cuenta de Google» pasan de
>   filas con interruptor a **baldosas** que se encienden y apagan con un toque (mismo ajuste).
> - **SINCRONIZACIÓN** (con sesión): «Sincronizar biblioteca ahora» (píldora «Ahora») y «Estado y programación de la
>   sincronización» ya **no se despliegan**: están siempre a la vista; la segunda dice a la derecha la frecuencia guardada
>   en su página (Desactivada / Cada día / Cada 3 días / Cada semana). La flecha de desplegar desaparece (ya no hace falta).
> - **APP**: las mismas 7 filas, en el mismo orden y con el mismo destino, con cuadrado de color; «Acerca de» con la versión.

## 1.9 Diálogos del esqueleto (arranque)

### `WelcomeDialog` — bienvenida y novedades
Se muestra en la primera ejecución **y en cada actualización** (`MainActivity.kt:1072-1076`). **Todo el texto es hardcoded en español.**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «¡Bienvenido a AURA HI-RES» + «Tu música, tu sonido, tu estilo.» + chip de versión | Bienvenida > cabecera | `ui/screens/WelcomeDialog.kt:184-251` | informativo | rara | siempre que se muestre |
| «Todo lo que puedes hacer» + **15 filas de características** (Música ilimitada, Audio de alta calidad, Transiciones suaves, Ecualizador a tu medida, Letras sincronizadas, Aleatorio que no repite, Descubrimiento con IA, Tu biblioteca de siempre, Migra desde otros servicios, Sin conexión y ahorro de datos, Reconocer canción y buscar por voz, Escuchar juntos, Video/fondos animados y temas, En el coche/la tele/pantalla de inicio, Podcasts y música local) | Bienvenida > cuerpo | `ui/screens/WelcomeDialog.kt:75-165` | informativo | rara | siempre |
| **«Cerrar»** | Bienvenida | `ui/screens/WelcomeDialog.kt:167-177` · efecto `MainActivity.kt:1756-1769` | acción primaria | rara | siempre. El recorrido sale AL LLEGAR A INICIO, al final de la bienvenida (fila 209 e); desde la fila 871 la primera ejecución pasa antes por «Conecta tu música» → «Listo» (`MainActivity.kt:1755`), ya no por `onboarding_artists` |
| Viñeta «Limitador y margen automático opcional; sin «mejoras» inventadas sobre Opus» (grupo «Sonido» del recorrido) — desde la fila 773 es `R.string.welcome_sound_limiter_bullet` (es + en, mismo texto en español); el resto del recorrido sigue escrito en el código | Bienvenida > «Qué puede hacer Aura» | `ui/screens/WelcomeDialog.kt` | informativo | rara | siempre |

### `BackgroundReliabilityDialog` — batería y arranque automático — **RETIRADO 2026-11-23 (fila 677)**
**Ya no existe:** el dueño pidió quitar el aviso automático al arrancar (el de una vez y el semanal tras una matanza del fabricante). Las dos acciones siguen en Ajustes ▸ Contenido («Evitar que el sistema cierre la app» y «Ajustes del sistema de la app») y en Ajustes ▸ Sincronizar dispositivos. Tabla conservada como histórico.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «Que Aura no se corte en segundo plano» + cuerpo explicativo | Diálogo de fiabilidad | `ui/screens/BackgroundReliabilityDialog.kt:35`, `:38-42` | informativo | rara | siempre que se muestre |
| **«1) Permitir batería sin restricción»** | Diálogo de fiabilidad | `ui/screens/BackgroundReliabilityDialog.kt:51-55` · handler `MainActivity.kt:1773-1778` | acción primaria | rara | igual |
| **«2) Activar "Inicio automático"»** | Diálogo de fiabilidad | `ui/screens/BackgroundReliabilityDialog.kt:43-48` · handler `MainActivity.kt:1779-1783` | acción secundaria | rara | igual |
| **«Ahora no»** | Diálogo de fiabilidad | `ui/screens/BackgroundReliabilityDialog.kt:56-60` | acción secundaria | rara | igual |

## 1.10 Puerta legal (`TermsGate`) — bloquea toda la app

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Wordmark «AURA HI-RES» *(hardcoded)* | Aceptación de términos | `legal/TermsScreens.kt:150-161` | informativo | rara | solo si la versión aceptada < versión actual de los términos |
| **Términos y condiciones** *(título)* | Aceptación de términos | `legal/TermsScreens.kt:163-168` | informativo | rara | igual |
| Documento completo, scrollable (renderizador markdown propio) | Aceptación de términos | `legal/TermsScreens.kt:171-177` · renderizador `:322-433` | informativo | rara | igual; el texto vive en `assets/legal/TERMINOS_Y_CONDICIONES.md` |
| **Salir** *(cierra la app)* | Aceptación de términos | `legal/TermsScreens.kt:185-193` | destructiva | rara | igual |
| **Aceptar y continuar** | Aceptación de términos | `legal/TermsScreens.kt:195-215` | acción primaria | rara | igual; recibe el foco inicial en TV/coche |
| Volver *(solo icono; **pulsación larga = volver a la pantalla principal**)* | Ajustes > Acerca de > Términos | `legal/TermsScreens.kt:257-264` | navegación | rara | siempre |
| **«Aceptados el %1$s (términos v%2$d)»** | Ajustes > Acerca de > Términos | `legal/TermsScreens.kt:290-298` | informativo | rara | solo si ya se aceptaron |

**Términos v5 (dueño, 2026-12-04):** todos vuelven a ver la aceptación una vez. Aceptar otra vez conserva la versión de la app
de la PRIMERA aceptación (`legal/LegalNotices.firstAcceptanceBuild`), que es la marca de `WelcomeFlow` para no enseñar la
bienvenida a quien venía de antes.

### Aviso «Política de privacidad actualizada» (dueño, 2026-12-04)

Una sola vez por versión de la política (`legal/PrivacyPolicyInfo.POLICY_VERSION`, hoy 8), para quien aceptó los términos
antes de esa versión; una instalación nueva la da por leída al aceptar los términos. Sale con la app ya abierta (no encima
de la bienvenida) y antes del aviso de abrir enlaces de música.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Política de privacidad actualizada** + texto con la versión | Diálogo al abrir la app | `legal/PrivacyPolicyNotice.kt` · `MainActivity.kt` (`policyNoticeOwed`) | informativo | una vez | versión vista < versión actual |
| **Leer la política** *(abre `settings/privacy_policy`; foco inicial en TV)* | Ídem | `legal/PrivacyPolicyNotice.kt` | acción primaria | una vez | igual |
| **Entendido** *(o Atrás)* | Ídem | `legal/PrivacyPolicyNotice.kt` | acción secundaria | una vez | igual |

## 1.10b Paso de permisos de la bienvenida (`WelcomePermissionsGate`) — NUEVO 2026-11-25, fila 872

Va **entre** la puerta legal y la de licencia (`MainActivity.kt:679`: `TermsGate` → este paso → `LicenseGate`) y, como la
legal, se dibuja EN LUGAR de todo lo demás. **Solo en una instalación nueva** (`ui/screens/welcome/WelcomeFlow.kt`, fila 871):
quien venía de la beta12 o anterior no lo ve nunca. Desaparece al tocar «Continuar» y no vuelve. Nada se quita ni se
oculta: cada permiso sigue pidiéndose también donde se usa (reconocer, buscar por voz, música local, salida de audio,
proxy/Cast en Android 17) y el aviso de notificaciones de siempre al abrir la app (`MainActivity.kt:475`) sigue igual para
quien venía de antes; en una instalación nueva espera a que termine toda la bienvenida y no vuelve a salir si en la tarjeta
de notificaciones se dejó sin conceder («Ahora no», «No permitir» o «Continuar» sin tocarla): se puede activar luego desde
los ajustes de Android de la app.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Permisos»** *(título)* + «Aura pide cada uno solo para lo que se explica aquí. Decir que no nunca te impide seguir…» | Paso de permisos | `ui/screens/welcome/WelcomePermissionsScreen.kt:162`, `:167` | informativo | rara | solo instalación nueva, hasta «Continuar» |
| Tarjeta **«Notificaciones»** — «Para avisarte de las descargas, las actualizaciones de la app y los estrenos de tus artistas.» | Paso de permisos | `WelcomePermissionsScreen.kt` (`WelcomeFlow.Permission.NOTIFICATIONS`) | acción primaria | rara | solo Android 13+ |
| Tarjeta **«Música del móvil»** — «Para encontrar y reproducir las canciones guardadas en tu móvil.» | Paso de permisos | ídem (`MUSIC_FILES` en Android 13+, `MUSIC_FILES_LEGACY` hasta Android 12) | acción primaria | rara | siempre |
| Tarjeta **«Micrófono»** — «Para reconocer la canción que suena, buscar por voz y que el visualizador siga la música.» | Paso de permisos | ídem (`MICROPHONE`) | acción primaria | rara | siempre |
| Tarjeta **«Dispositivos Bluetooth»** — «Para mostrar tus auriculares y altavoces Bluetooth en la lista de salidas de audio.» | Paso de permisos | ídem (`BLUETOOTH`) | acción primaria | rara | solo Android 12+ |
| Tarjeta **«Dispositivos de tu red»** — «Para conectar con aparatos de tu red de casa, como una tele o un proxy propio.» | Paso de permisos | ídem (`LOCAL_NETWORK`) | acción primaria | rara | solo Android 17+ |
| **«Permitir»** *(en cada tarjeta; abre el diálogo del sistema)* | Paso de permisos > tarjeta | `WelcomePermissionsScreen.kt:241` | acción primaria | rara | mientras el permiso no esté concedido (también tras «Ahora no») |
| **«Ahora no»** *(en cada tarjeta)* | Paso de permisos > tarjeta | `WelcomePermissionsScreen.kt:233` | acción secundaria | rara | mientras no esté concedido ni omitido |
| «Concedido» (con ✓) / «Sin conceder. Puedes darlo luego en los ajustes del sistema.» | Paso de permisos > tarjeta | `WelcomePermissionsScreen.kt:213` / `:221` | informativo | rara | según la respuesta |
| **«Continuar»** *(siempre activo: un permiso denegado nunca bloquea)* | Paso de permisos > pie | `WelcomePermissionsScreen.kt:263` | acción primaria | rara | siempre en este paso; sigue la puerta de licencia, sin cambios |

## 1.11 Puerta de licencia (`LicenseGate`) — bloquea toda la app

Es la superficie que sostiene el negocio. **Todo el texto está hardcoded en español**, salvo el precio.
Estados posibles: `FIRST_RUN`, `DEMO`, `SUBSCRIPTION_ACTIVE`, `DEMO_EXPIRED`, `SUBSCRIPTION_EXPIRED`,
`DEVICE_BLOCKED`, `NEEDS_CONNECTION` (`license/LicenseLogic.kt:71-87`).
Con `-Pnosub=true` la puerta se salta entera (`license/LicenseGate.kt:21-24`).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «Verificando licencia…» | Carga a pantalla completa | `license/LicenseScreens.kt:253` | informativo | rara | primera ejecución, sin estado cacheado |
| «Bienvenido» / «Tu prueba terminó» *(subtítulo)* | Activación | `license/LicenseScreens.kt:266` | informativo | rara | según sea `FIRST_RUN` o `DEMO_EXPIRED` |
| «Prueba gratis 3 días, sin tarjeta y sin cobros automáticos. Después… una suscripción: mensual, trimestral, semestral o anual.» / «Tu demo de 3 días terminó. Para seguir usando Aura…» | Activación | `license/LicenseScreens.kt:270` / `:268` | informativo | rara | igual |
| **«Ya me suscribí»** | Activación | `license/LicenseScreens.kt:273` | acción primaria | rara | siempre en esta pantalla |
| **«Probar gratis (3 días)»** | Activación | `license/LicenseScreens.kt:274-277` | acción primaria | rara | **solo en `FIRST_RUN`** |
| «Activar suscripción» + explicación | Alta de suscripción | `license/LicenseScreens.kt:356-357` | informativo | rara | siempre |
| **Clave de licencia** *(campo, teclado en mayúsculas)* | Alta de suscripción | `license/LicenseScreens.kt:359-366` | acción primaria | rara | siempre |
| **«Correo de la compra (opcional)»** *(campo, teclado de correo)* + «Con el mismo correo puedes usar la licencia en hasta 3 equipos.» (fila 530) | Alta de suscripción | `license/LicenseScreens.kt:383-390` | acción secundaria | rara | siempre |
| **«Activar»** / «Verificando…» | Alta de suscripción | `license/LicenseScreens.kt:409-414` | acción primaria | rara | habilitado solo con la clave escrita |
| Lista de planes: «Mensual: US$3.74 al mes + impuestos» / «Trimestral: US$10 cada 3 meses + impuestos (US$3.33 al mes)» / «Semestral: US$15 cada 6 meses + impuestos (US$2.50 al mes)» | Alta de suscripción | `license/LicenseScreens.kt:417` | informativo | rara | siempre |
| «Anual: US$24 al año + impuestos (US$2 al mes, casi a mitad de precio)» *(destacado en turquesa)* | Alta de suscripción | `license/LicenseScreens.kt:427` | informativo | rara | siempre |
| **«Suscribirme (eliges el plan al pagar)»** *(abre Gumroad en Chrome Custom Tab; el periodo se elige allí)* | Alta de suscripción | `license/LicenseScreens.kt:436` | acción primaria | rara | siempre |
| «Se renueva sola según el plan que elijas, hasta que la canceles (en Gumroad o escribiendo a aurahires@gmail.com)… No hay reembolsos.» *(nota bajo el botón)* | Alta de suscripción | `license/LicenseScreens.kt:443` | informativo | rara | siempre |
| **«Volver»** | Alta de suscripción | `license/LicenseScreens.kt:450` | navegación | rara | siempre |
| «Licencia detectada, activando…» | Alta de suscripción | `license/LicenseScreens.kt:346` | informativo | rara | al volver a la app con una clave en el portapapeles |
| Mensajes de error: cancelada/vencida, clave en otro equipo (sin correo) / máximo de equipos (con correo), correo que no es el de la compra, clave inválida, sin conexión | Alta de suscripción | `license/LicenseScreens.kt:308`, `:313` / `:316`, `:321`, `:325`, `:329` | informativo | rara | según el resultado |
| «Suscripción vencida» + «Tu suscripción no está activa. Renuévala para seguir usando Aura…» (`:463`) + **«Renovar en Gumroad»** + **«Ya pagué, reintentar»** | Renovación | `license/LicenseScreens.kt:462`, `:469`, `:471-484` | acción primaria | rara | solo `SUBSCRIPTION_EXPIRED` |
| «Conéctate a internet» + **«Reintentar»** | Sin conexión | `license/LicenseScreens.kt:491-494` | acción primaria | rara | solo `NEEDS_CONNECTION` |
| «Suscripción en otro equipo» + explicación (un equipo sin correo, hasta 3 con el correo de la compra) + **«Escribir el correo de la compra»** + **«Reintentar»** + **«Suscribirme (mensual, trimestral, semestral o anual: US$24 al año, renovación automática)»** | Equipo bloqueado | `license/LicenseScreens.kt:502-505`, `:507`, `:509`, `:511-516` | acción primaria | rara | solo `DEVICE_BLOCKED` |

## 1.12 Bienvenida nueva (fila 871): Términos → Permisos → Licencia/demo → «Conecta tu música» → Listo

Solo en una **instalación nueva** (`ui/screens/welcome/WelcomeFlow.kt`): quien venía de la beta12 o anterior no ve
ningún paso (se decide con claves que solo pudo escribir una versión anterior; nada se migra). Términos (§1.10) y
licencia/demo (§1.11) **no cambian**. Permisos: §1.10b. Después de la licencia, la primera ejecución abre
«Conecta tu música» (`MainActivity.kt:1765`) y, desde «Listo», Inicio, donde sale el recorrido de siempre (§1.9).

**Qué se movió y adónde (nada se pierde):**
- **Artistas favoritos** y **Géneros que te gustan** (antes pasos 1/4 y 2/4) → Ajustes > Contenido > «Inicio y
  descubrimiento» (§18.9) y en la búsqueda de Ajustes. Son las mismas pantallas; ahora «Guardar» / «Cancelar» vuelven a
  Ajustes, y la de géneros abre con los ya guardados.
- **Migra tu Spotify** (antes 3/4) → fila «Spotify u otro servicio» de «Conecta tu música»; sigue en Ajustes > Copia de
  seguridad > Importar y en Biblioteca > Importar.
- **Tu cuenta de Google** (antes 4/4) → fila «Inicia sesión con tu cuenta de Google»; sigue en la hoja de cuenta y en
  Ajustes > Copia de seguridad > Importar.
- **Nuevo:** «Carpeta del móvil» (abre Música local) y «Restaurar una copia» (abre Copia de seguridad y restauración).
- **Nube privada:** todavía no existe (fase 5 del plan, beta 4); no se añade una fila sin nada detrás.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «Conecta tu música» *(título)* + «Todo es opcional: trae lo que ya tienes, ahora o más tarde desde Ajustes.» | Conecta tu música | `ui/screens/welcome/WelcomeConnectScreen.kt:80`, `:107` | informativo | rara | solo instalación nueva |
| **«Inicia sesión con tu cuenta de Google»** — «Trae tus me gusta, listas, álbumes y artistas.» → `settings/ytm_sync?onboarding=true` | Conecta tu música | `WelcomeConnectScreen.kt:113-115` | navegación | rara | igual |
| **«Carpeta del móvil»** — «Añade la música guardada en tu teléfono.» → `local_songs` | Conecta tu música | `WelcomeConnectScreen.kt:119-121` | navegación | rara | igual |
| **«Spotify u otro servicio»** — «Trae tus listas de Spotify, Tidal, Deezer, Apple Music, Amazon Music o un archivo.» con **«Spotify»** → `settings/spotify_import?onboarding=true` y **«Otro servicio»** → `migration` | Conecta tu música | `WelcomeConnectScreen.kt:125-142` | navegación | rara | igual |
| **«Restaurar una copia»** — «Recupera tu biblioteca y tus ajustes desde una copia de Aura.» → `settings/backup_restore` | Conecta tu música | `WelcomeConnectScreen.kt:148-150` | navegación | rara | igual |
| **«Más tarde»** / **«Continuar»** *(«Continuar» en cuanto se abrió alguna opción)* → «Listo» | Conecta tu música > pie | `WelcomeConnectScreen.kt:86-89` | acción primaria | rara | igual |
| **«Volver a Conecta tu música»** | Sincronizar con tu cuenta / Importar Spotify > pie | `ui/screens/settings/YtmSyncScreen.kt:121` · `ui/screens/SpotifyImportScreen.kt:152` | navegación | rara | solo abiertos desde la bienvenida (`onboarding=true`); sustituyen a «Comenzar a usar Aura» y «Continuar (siguiente paso)» |
| «Listo» + «Aura está lista. Todo lo que viste aquí sigue en Ajustes; tus artistas y géneros favoritos están en Ajustes ▸ Contenido.» | Listo | `WelcomeConnectScreen.kt:243`, `:250` | informativo | rara | al llegar (marca la bienvenida como hecha) |
| **«Empezar a escuchar»** → Inicio (y el recorrido) | Listo > pie | `WelcomeConnectScreen.kt:213-223` | acción primaria | rara | igual |

### Onboarding antiguo (4 pasos, todo hardcoded en español) — **fuera de la bienvenida desde la fila 871**

Las dos primeras pantallas siguen vivas desde Ajustes > Contenido (ver arriba); la tercera y la cuarta quedan registradas
sin entrada (su contenido está en «Conecta tu música»). Tabla conservada como histórico; donde cambió algo se indica.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «Elige tus artistas favoritos» + «Mínimo 3…» | Onboarding 1/4 | `ui/screens/OnboardingArtistsScreen.kt:80-85` | informativo | rara | solo primera ejecución |
| **«Buscar artista»** *(campo)* | Onboarding 1/4 | `ui/screens/OnboardingArtistsScreen.kt:125-132` | acción primaria | rara | igual |
| 8 chips de sugerencia (Pop, Rock, Reggaetón, Hip-Hop, Electrónica, Latina, K-Pop, Cristiana) | Onboarding 1/4 | `ui/screens/OnboardingArtistsScreen.kt:60-62`, `:147-154` | acción secundaria | rara | solo con el campo vacío |
| Rejilla de artistas (círculo + check) | Onboarding 1/4 | `ui/screens/OnboardingArtistsScreen.kt:166-211` | conmutador | rara | solo con resultados |
| «Seleccionados: N (faltan M)» | Onboarding 1/4 | `ui/screens/OnboardingArtistsScreen.kt:91-98` | informativo | rara | siempre |
| **«Guardar»** / «Guardando…» *(hasta la fila 871 «Siguiente»; ahora vuelve a Ajustes)* | Artistas favoritos | `ui/screens/OnboardingArtistsScreen.kt:117` | acción primaria | rara | habilitado a partir de 3 artistas |
| **«Cancelar»** *(hasta la fila 871 «Omitir»)* | Artistas favoritos | `ui/screens/OnboardingArtistsScreen.kt:121-124` | acción secundaria | rara | siempre |
| «¿Qué géneros te gustan?» + **24 chips de género** | Onboarding 2/4 | `ui/screens/OnboardingGenresScreen.kt:41-45`, `:104-112` | conmutador | rara | siempre |
| **«Guardar»** / **«Cancelar»** *(hasta la fila 871 «Continuar» / «Omitir»; ahora vuelven a Ajustes y la pantalla abre con los géneros guardados)* | Géneros que te gustan | `ui/screens/OnboardingGenresScreen.kt:99` / `:104` | acción primaria / secundaria | rara | siempre |
| «Migra tu Spotify» + **«Conectar Spotify y elegir qué migrar»** | Onboarding 3/4 | `ui/screens/OnboardingSpotifyScreen.kt:43`, `:48-51` | acción primaria | rara | siempre |
| **«Siguiente: tu cuenta de Google»** | Onboarding 3/4 | `ui/screens/OnboardingSpotifyScreen.kt:53-58` | acción secundaria | rara | siempre |
| «Trae tu biblioteca de la nube» + **«Sincronizar con tu cuenta de Google»** | Onboarding 4/4 | `ui/screens/OnboardingYouTubeScreen.kt:45`, `:50-55` | acción primaria | rara | siempre |
| **«Comenzar»** *(limpia todo el onboarding y va a Inicio)* | Onboarding 4/4 | `ui/screens/OnboardingYouTubeScreen.kt:57-64` | acción primaria | rara | siempre |

## 1.13 Migración (pantalla de 6 fases)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Migrar lista»** + volver *(pulsación larga = ir a la principal)* | Migración > barra | `ui/screens/migration/MigrationScreen.kt:65-81` | navegación | rara | siempre |
| Aviso «Inicia sesión con tu cuenta de Google…» + **«Iniciar sesión con Google»** | Migración > fase Elegir | `ui/screens/migration/MigrationScreen.kt:229-235` | acción primaria | rara | solo sin sesión de YouTube; **oculta todas las fuentes** |
| **«Archivo (CSV, M3U, JSPF)»** | Migración > fase Elegir | `ui/screens/migration/MigrationScreen.kt:249-254` | navegación | rara | solo con sesión |
| **«Deezer»** | Migración > fase Elegir | `ui/screens/migration/MigrationScreen.kt:255-260` | navegación | rara | igual |
| **«Tidal»** | Migración > fase Elegir | `ui/screens/migration/MigrationScreen.kt:261-266` | navegación | rara | igual |
| **«Apple Music»** | Migración > fase Elegir | `ui/screens/migration/MigrationScreen.kt:267-272` | navegación | rara | igual |
| Diálogo Deezer: campo de enlace + **«Continuar»** / **«Cancelar»** | Migración > Deezer | `ui/screens/migration/MigrationScreen.kt:154-189` | acción primaria | rara | al elegir Deezer |
| Fase Colección: filas de colección + **«Elegir otro origen»** | Migración > Colección | `ui/screens/migration/MigrationScreen.kt:336-393`, `:324-326` | navegación | rara | solo con perfil Deezer |
| Fase Confirmar: recuento, destino, avisos + **«Cancelar»** / **«Continuar»** | Migración > Confirmar | `ui/screens/migration/MigrationScreen.kt:420-464` | acción primaria | rara | fase CONFIRM |
| Fase Migrando: «%1$d de %2$d» + pista actual + barra | Migración > Migrando | `ui/screens/migration/MigrationScreen.kt:484-510` | informativo | rara | fase RUNNING |
| Fase Hecho: recuentos + **«Revisar %d ambiguas»** / **«Abrir en Biblioteca»** / **«Migrar otra»** | Migración > Hecho | `ui/screens/migration/MigrationScreen.kt:584-613` | acción primaria | rara | fase DONE |
| Revisión de ambiguas: candidatas con radio + **«Omitir»** + **«Añadir seleccionadas»** | Migración > Revisión | `ui/screens/migration/MigrationScreen.kt:666-793` | acción primaria | rara | solo si hay ambiguas |
| Diálogo «Error de migración» + **«Aceptar»** | Migración | `ui/screens/migration/MigrationScreen.kt:193-211` | informativo | rara | fase ERROR |
| **Tidal**: campo Client ID, **«Abrir panel»**, **«Guardar»**, **«Cambiar»**, **«Iniciar sesión en Tidal»**, **«Cerrar sesión de Tidal»**, **«Recargar listas»**, campo de enlace, **«Importar»** | Migración > Tidal | `ui/screens/migration/MigrationTidalScreen.kt:158-370` | acción primaria | rara | según estado de sesión |
| **Apple Music**: guía de pasos + **«Abrir privacy.apple.com»** + limitaciones | Migración > Apple | `ui/screens/migration/MigrationAppleScreen.kt:77-152` | navegación | rara | siempre |
| **2026-11-24 (fila 844):** **«Amazon Music»** — desc. «Inicia sesión dentro de la app; solo lectura». Solo en la interfaz nueva (la clásica no se dibuja con `SINGLE_UI`) | Migración > fase Elegir, debajo de «Apple Music» | `ui/newui/AuraMigrationScreen.kt` (`auraPickerContent`, `ActionId.MIG_SOURCE_AMAZON`) | navegación | rara | solo con sesión de Google, como las demás fuentes |
| **2026-11-24 (filas 844-845):** **Amazon Music**: texto de solo lectura, «Tienda: music.amazon.xx» + **«Cambiar tienda»** (diálogo con las 15 tiendas + **«Cancelar»**), **«Iniciar sesión en Amazon Music»**; con sesión: «Conectado a Amazon Music» + tienda, **«Cerrar sesión de Amazon»**, «Elige qué migrar» con «Canciones que te gustan» (insignia de Biblioteca → Me gusta) y cada lista propia, **«Recargar listas»**; aviso de error + **«Aceptar»** | Migración > Amazon Music | `ui/newui/AuraMigrationScreen.kt` (`AuraMigrationAmazonScreen`, `AuraAmazonConnectedCard`) | acción primaria | rara | según estado de sesión |
| **2026-11-24 (fila 844):** ventana de inicio de sesión de Amazon: **«←»**, título «Amazon Music», **«Ya inicié sesión»**, línea de estado y la página real de Amazon | Migración > Amazon Music > Iniciar sesión | `migration/AmazonMusicLoginActivity.kt` | acción primaria | rara | al pulsar «Iniciar sesión en Amazon Music» |

## 1.14 Importación desde Spotify

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Importar desde Spotify»** + volver *(long-press = principal)* | Spotify > barra | `ui/screens/SpotifyImportScreen.kt:102-110` | navegación | ocasional | siempre |
| **«Volver a Conecta tu música»** *(hasta la fila 871 «Continuar (siguiente paso)», hardcoded)* | Spotify > barra inferior | `ui/screens/SpotifyImportScreen.kt:152` | navegación | rara | solo abierto desde la bienvenida |
| **«Conectar Spotify»** → hoja WebView de login | Spotify | `ui/screens/SpotifyImportScreen.kt:144-150` | acción primaria | rara | solo sin sesión |
| **«Importar lista por link»** | Spotify | `ui/screens/SpotifyImportScreen.kt:153-159`, `:189-195` | acción primaria | ocasional | con y sin sesión |
| «Conectado como %1$s» | Spotify | `ui/screens/SpotifyImportScreen.kt:163-176` | informativo | ocasional | solo con sesión |
| **«Seleccionar listas de Spotify»** | Spotify | `ui/screens/SpotifyImportScreen.kt:177-188` | navegación | ocasional | habilitado solo si hay fuentes |
| **«Importar seleccionadas»** | Spotify | `ui/screens/SpotifyImportScreen.kt:196-202` | acción primaria | ocasional | habilitado solo si se puede importar |
| **«Actualizar biblioteca de Spotify»** | Spotify | `ui/screens/SpotifyImportScreen.kt:203-209` | acción secundaria | ocasional | habilitado sin importación en curso |
| **«Finalizar sesión»** | Spotify | `ui/screens/SpotifyImportScreen.kt:210-215` | destructiva | rara | solo con sesión |
| **«Frecuencia»** *(Diaria / Semanal / Desactivada)* | Spotify > Sincronización programada | `ui/screens/SpotifyImportScreen.kt:230-236` | navegación | rara | solo con sesión |
| **«Listas a sincronizar»** | Spotify > Sincronización programada | `ui/screens/SpotifyImportScreen.kt:237-248` | navegación | rara | habilitado solo si hay fuentes; la hoja ofrece solo playlists y «Canciones que te gustan», nunca «Artistas que sigues» ni «Álbumes guardados» (fila 830) |
| Hoja de login (WebView), diálogo de enlace, hoja de selección (**Limpiar** / **Seleccionar todo** / casillas; desde la fila 830 ninguna casilla viene marcada al cargar), diálogo de frecuencia, hoja de listas programadas, diálogos de error/resumen/progreso (**Segundo plano** / **Cancelar**) | Spotify > diálogos | `ui/screens/SpotifyImportScreen.kt:266-298`, `:314-344`, `:375-398`, `:402-503`, `:546-630`, `:633-687`, `:788-854` | acción primaria | ocasional | según estado |

## 1.15 Pantalla de fallo (`CrashActivity`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«La app falló»** | Fallo > barra | `ui/screens/CrashActivity.kt:129` | informativo | rara | solo tras un fallo |
| **«Copiar registros»** | Fallo > barra | `ui/screens/CrashActivity.kt:134-139` | acción secundaria | rara | siempre |
| **«Cerrar»** *(cierra la app)* | Fallo > barra | `ui/screens/CrashActivity.kt:140-145` | destructiva | rara | siempre |
| **«Compartir registros»** *(FAB; genera `aura_crash_<ts>.txt`)* | Fallo | `ui/screens/CrashActivity.kt:152-165` | acción primaria | rara | siempre |
| Bloque monoespaciado con el registro | Fallo > cuerpo | `ui/screens/CrashActivity.kt:184-201` | informativo | rara | siempre |

## 1.16 Actualizaciones (`UpdateScreen`, `ChangelogScreen`)

> ⚠️ **`app/src/main/res/values/updater_strings.xml` (77 cadenas) NO tiene traducción al español.**
> Toda esta pantalla se ve en inglés.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «New update <versión>» / «Check for updates» *(en inglés)* | Actualizar > barra | `echomusic/updater/echomusicupdater.kt:245-258` | informativo | ocasional | según haya o no actualización |
| **Cancelar** *(volver)* | Actualizar > barra | `echomusic/updater/echomusicupdater.kt:264-270` | navegación | ocasional | siempre |
| **«Check for update»** *(en inglés)* | Actualizar | `echomusic/updater/echomusicupdater.kt:295-300` | acción primaria | ocasional | solo si no hay actualización pendiente |
| **«Later»** *(en inglés)* | Actualizar | `echomusic/updater/echomusicupdater.kt:308-314` | acción secundaria | ocasional | solo con actualización disponible |
| **«Update» / «Install» / «NN%»** *(en inglés)* | Actualizar | `echomusic/updater/echomusicupdater.kt:315-374` | acción primaria | ocasional | solo con actualización disponible |
| Permiso «instalar apps desconocidas» | Actualizar | `echomusic/updater/echomusicupdater.kt:328-333` | navegación | rara | Android 8+ sin el permiso |
| Metadatos (fecha, tamaño), imagen, descripción con enlaces, changelog agregado, barra de descarga | Actualizar > cuerpo | `echomusic/updater/echomusicupdater.kt:471-560` | informativo | ocasional | solo con actualización disponible |
| **«Registro de cambios»** + chips de versión + tirar para refrescar + badge «En caché» | Registro de cambios | `echomusic/changelog/changelogscreen.kt:278-453` | navegación | rara | siempre |
| Diálogo «Información de la actualización» + **«Aceptar»** | Ajustes > Actualizaciones > ⓘ | `echomusic/component/UpdateInfoDialog.kt:92-166` | informativo | rara | al tocar el icono ⓘ |

# 2. REPRODUCTOR

Es la pantalla que se rediseña y la que más profundidad oculta tiene. Se divide aquí en 13 superficies
porque el reproductor **cambia de forma** según ajustes (`useNewPlayerDesign`, estilo de barra, diseño del
mini reproductor), según el contenido (audio / vídeo / canvas), según la orientación y según el dispositivo
(móvil / tablet / TV / coche). Un mockup solo puede enseñar una de esas formas.

## 2.1 Reproductor > cabecera

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Miniatura 56 dp → reproducir/pausar *(solo icono, sin contentDescription)* | Reproductor > cabecera, modo letras | `app/.../ui/player/Player.kt:1633` | acción primaria | ocasional | solo con letras abiertas (`showInlineLyrics`) **y** `isFullScreen` **y** ajuste `EnableLyricsThumbnailPlayPause` ON **y** `!hidePlayerThumbnail` |
| **[RETIRADO D-002]** Pantalla completa de letras *(solo icono `fullscreen`)* | Reproductor > cabecera | `app/.../ui/player/Player.kt:1698` | conmutador | ocasional | solo si `showInlineLyrics` **y** `useNewPlayerDesign` (por defecto true) |
| **[RETIRADO D-002]** Descargar / quitar descarga *(solo icono `download`/`offline`)* | Reproductor > cabecera | `app/.../ui/player/Player.kt:1714` | conmutador | diaria | solo si `!showInlineLyrics` **y** `useNewPlayerDesign` |
| **[RETIRADO D-002]** Menú de letras *(solo icono `more_horiz`)* | Reproductor > cabecera, modo letras | `app/.../ui/player/Player.kt:1782` | navegación | ocasional | solo si `showInlineLyrics` **y** `useNewPlayerDesign` |
| **[RETIRADO D-002]** Pantalla completa de letras — diseño antiguo | Reproductor > cabecera | `app/.../ui/player/Player.kt:1828` | conmutador | ocasional | solo si `showInlineLyrics` **y** `!useNewPlayerDesign` |
| **[RETIRADO D-002]** Menú de letras — diseño antiguo | Reproductor > cabecera | `app/.../ui/player/Player.kt:1855` | navegación | ocasional | solo si `showInlineLyrics` **y** `!useNewPlayerDesign` |

## 2.2 Reproductor > título y artista

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Título de la canción → abre el álbum | Reproductor > bloque de título | `app/.../ui/player/Player.kt:1926` | navegación | ocasional | solo si se resuelve un álbum (`rememberResolvedAlbum` ≠ null); oculto en vídeo inmersivo |
| **[RETIRADO D-002]** Copiar título *(mantener pulsado; Toast «Título copiado»)* | Reproductor > bloque de título | `app/.../ui/player/Player.kt:1932` | acción secundaria | rara | siempre que haya título |
| **[RETIRADO D-002]** Nombre del artista → abre el artista | Reproductor > bloque de título | `app/.../ui/player/Player.kt:1958` | navegación | diaria | solo si algún artista tiene id y la lista no está vacía |
| **[RETIRADO D-002]** Copiar artista *(mantener pulsado; Toast «Artista copiado»)* | Reproductor > bloque de título | `app/.../ui/player/Player.kt:1964` | acción secundaria | rara | siempre que haya artista |
| **[RETIRADO D-002]** Cambiar a vídeo / volver a audio *(solo icono `videocam`/`music_note`)* | Reproductor > fin de la fila del título | `app/.../ui/player/Player.kt:1990` | conmutador | ocasional | solo si hay vídeo (`isVideoSong` o `podcastVideoUrl`) **y** (`!highPerfMode` **o** pantalla ancha/TV) |

## 2.3 Reproductor > fila de chips de acción

Fila con scroll horizontal y degradado en el borde derecho. **Todas las etiquetas están escritas a mano en Kotlin**, no en recursos: no son traducibles.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** **Me gusta** *(mitad izquierda de un pill dividido)* | Reproductor > chips | `app/.../ui/player/Player.kt:3655` (comp.) · llamada `:2036`/`:2042` | conmutador | diaria | siempre |
| **[RETIRADO D-002]** **No me gusta** *(mitad derecha del pill)* | Reproductor > chips | `app/.../ui/player/Player.kt:3678` (comp.) · llamada `:2043` | conmutador | ocasional | siempre |
| **[RETIRADO D-002]** **Agregar** *(hardcoded)* → diálogo de listas | Reproductor > chips | `app/.../ui/player/Player.kt:2047` | acción secundaria | diaria | siempre |
| **[RETIRADO D-002]** **Compartir** *(hardcoded)* → chooser de Android | Reproductor > chips | `app/.../ui/player/Player.kt:2050` | acción secundaria | ocasional | siempre |
| **[RETIRADO D-002]** **Descargar** *(hardcoded)* → descarga / cancela | Reproductor > chips | `app/.../ui/player/Player.kt:2064` | conmutador | diaria | siempre |
| **[RETIRADO D-002]** **Mix** *(hardcoded)* → radio infinita (`startRadioSeamlessly`) | Reproductor > chips | `app/.../ui/player/Player.kt:2091` | acción primaria | diaria | siempre; el chip se rellena cuando `mixActive` |
| **[RETIRADO D-002]** **Audio** *(hardcoded)* → ecualizador (`settings/equalizer`), colapsa el reproductor | Reproductor > chips | `app/.../ui/player/Player.kt:2095` | navegación | ocasional | siempre |
| **[RETIRADO D-002]** **Más** *(hardcoded, icono `add`)* → abre `OldPlayerMenu` (§3) | Reproductor > chips | `app/.../ui/player/Player.kt:2109` | navegación | diaria | siempre |

## 2.3b Reproductor Aura > fila de acciones del artista (VIVA, añadida 2026-11-23, fila 775)

Se abre al tocar el nombre del artista bajo el título y aparece DEBAJO de la fila del título; se parte en varias
líneas (`FlowRow`) porque con «Suscribirme» hay hasta cuatro chips. Todas las etiquetas vienen de recursos. Cada
diálogo pertenece a la canción para la que se abrió: si la canción cambia, se cierra (`chooserIsCurrent`,
`ui/newui/AuraPlayer.kt:879-887`).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Tocar el nombre del artista → abre / cierra la fila *(mantener pulsado copia el artista)* | Reproductor Aura > bloque de título | `ui/newui/AuraPlayer.kt:1728-1731` (copiar `:1734`) | conmutador | diaria | solo si algún artista tiene nombre (`hasArtists`, `:1574`) |
| **Ver álbum** (R.string.view_album) | Reproductor Aura > fila del artista | `ui/newui/AuraPlayer.kt:1780` | navegación | ocasional | solo si se resuelve un álbum (`resolvedAlbum != null`) |
| **Ver artista** (R.string.view_artist) → página del artista (o búsqueda por nombre si no se resuelve) | Reproductor Aura > fila del artista | `ui/newui/AuraPlayer.kt:1790` → `goToArtist` `:1609-1630` | navegación | diaria | siempre con la fila abierta |
| Diálogo **elegir artista** (lista de nombres) → navega a ese artista | Reproductor Aura > Ver artista | `ui/newui/AuraPlayer.kt:993-1027` | navegación | ocasional | solo con más de un artista con nombre |
| **Suscribirme** / **Suscrito** (R.string.subscribe / subscribed) — un artista | Reproductor Aura > fila del artista | `ui/newui/AuraPlayer.kt:1808` · `ui/newui/PlayerArtistFollow.kt:128` (`toggleFollowIfStillShown`) | conmutador | ocasional | solo con UN artista con nombre; la fila sigue abierta y el chip cambia a «Suscrito» |
| **Suscribirme** / **Suscrito a N de M** (R.string.player_artists_some_subscribed) / **Suscrito** — varios artistas → abre el selector | Reproductor Aura > fila del artista | `ui/newui/AuraPlayer.kt:1826-1845` · `PlayerArtistFollow.kt:93` (`several`) | navegación | ocasional | solo con más de un artista con nombre; el texto dice cuántos sigue ya |
| Selector de artistas para suscribirse: nombre + chip **Suscribirme / Suscrito** por fila | Reproductor Aura > «Suscribirme» con varios artistas | `ui/newui/AuraPlayer.kt:960-992` (chip `:984`) | conmutador | ocasional | sigue abierto: cada fila cambia en su sitio, así se pueden seguir varios en una visita |
| Diálogo **«¿Suscribirte a X?»** (R.string.player_subscribe_confirm) con la foto del canal + **Cancelar** / **Suscribirme** | Reproductor Aura > tras «Suscribirme» | `ui/newui/AuraPlayer.kt:1053-1084` (foto `:1074`) | acción primaria | rara | solo si el canal se encontró por NOMBRE y aún no se sigue (fila 646); nada se suscribe sin confirmar |
| Toast «No se encontró en el catálogo de Aura» / «No se pudo cargar el artista. Revisa tu conexión.» | Reproductor Aura > tras «Suscribirme» | `ui/newui/AuraPlayer.kt:918` / `:921` | informativo | rara | canal no encontrado / búsqueda fallida (sin conexión) |
| **Ir a la lista** (R.string.go_to_playlist) — una lista → la abre | Reproductor Aura > fila del artista | `ui/newui/AuraPlayer.kt:1853` · `ui/newui/PlayerPlaylistRoute.kt:38-44` (`door`) | navegación | ocasional | solo si la canción está en UNA de TUS listas (`isUsersPlaylist`, `PlayerPlaylistRoute.kt:29`), suene desde donde suene |
| **Ir a la lista** — varias listas → selector | Reproductor Aura > fila del artista | `ui/newui/AuraPlayer.kt:1862-1871` | navegación | ocasional | solo si la canción está en más de una de tus listas |
| Selector **Ir a la lista** (nombres de tus listas) → abre `local_playlist/{id}` | Reproductor Aura > Ir a la lista | `ui/newui/AuraPlayer.kt:1030-1050` · `PlayerPlaylistRoute.kt:36` (`route`) | navegación | ocasional | en vivo: una lista de la que sale la canción con el selector abierto desaparece de él |
| Línea «Reproduciendo desde» de la cabecera = **título de la cola** → abre la lista de la que salió (tuya o no: lista, lista de YouTube, álbum, artista, Me gusta, Descargas, Exportadas, En caché, Mi top, listas de Spotify / Apple / «This Is» / descubrimiento, «ver todos» del artista) | Reproductor Aura > cabecera, bajo la insignia de calidad | `ui/newui/AuraPlayer.kt` (`sourceDoor`, `openSource`) · `ui/newui/PlayerPlaylistRoute.kt` (`sourceRoute`) | navegación | ocasional | solo con lista de origen (que siga existiendo) y título de cola, sin Escuchar juntos, control de otro aparato ni cola tomada de otro aparato; si no, la línea es la de antes (álbum o cola) y no se toca (fila 995) |

## 2.4 Reproductor > barra de progreso, tiempos e indicadores

La barra tiene **cuatro implementaciones distintas** según el ajuste de estilo. Hoy es una preferencia visible del usuario.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Barra de progreso — estilo **DEFAULT** | Reproductor > línea de tiempo | `app/.../ui/player/Player.kt:2140` | acción primaria | constante | `SliderStyle = DEFAULT`; deshabilitada si `isListenTogetherGuest` |
| **[RETIRADO D-002]** Barra ondulada **«squiggly»** | Reproductor > línea de tiempo | `app/.../ui/player/Player.kt:2178` (impl. `ui/component/SquigglySlider.kt:40`) | acción primaria | constante | `SliderStyle = WAVY` **y** `SquigglySlider` ON **y** sin Modo Rendimiento |
| **[RETIRADO D-002]** Barra ondulada **M3 «wavy»** | Reproductor > línea de tiempo | `app/.../ui/player/Player.kt:2207` (impl. `ui/component/WavySlider.kt:37`) | acción primaria | constante | `SliderStyle = WAVY` **y** `SquigglySlider` OFF (o Modo Rendimiento) |
| **[RETIRADO D-002]** Barra fina **SLIM** (engorda al tocarla) | Reproductor > línea de tiempo | `app/.../ui/player/Player.kt:2253` | acción primaria | constante | `SliderStyle = SLIM`; deshabilitada si `isListenTogetherGuest` |
| **[RETIRADO D-002]** Tiempo transcurrido | Reproductor > bajo la barra, izq. | `app/.../ui/player/Player.kt:2305` | informativo | constante | siempre |
| **[RETIRADO D-002]** Duración total | Reproductor > bajo la barra, der. | `app/.../ui/player/Player.kt:2448` | informativo | constante | solo si `duration != C.TIME_UNSET` |
| **[RETIRADO D-002]** Chip **«Fundido cruzado»** (parpadea) | Reproductor > bajo la barra, centro | `app/.../ui/player/Player.kt:2333` | informativo | ocasional | solo mientras `isCrossfading` |
| **[RETIRADO D-002]** Chip del temporizador (cuenta atrás) → abre el diálogo | Reproductor > bajo la barra, centro | `app/.../ui/player/Player.kt:2379` | navegación | rara | solo si `!useNewPlayerDesign` **y** temporizador activo |
| **[RETIRADO D-002]** Códec / bitrate / **«Lossless»** | Reproductor > bajo la barra, centro | `app/.../ui/player/Player.kt:2419-2445` | informativo | ocasional | solo si `ShowCodecOnPlayer` ON y hay texto de formato |
| **[RETIRADO: el visualizador de espectro (`SpectrumVisualizer`) y su ajuste se borraron]** Visualizador de espectro | Reproductor > sobre la barra | `app/.../ui/player/Player.kt:2131` | informativo | rara | `SpectrumVisualizerEnabled` ON y sin throttling — ⚠️ **hoy no dibuja nada, ver §23** |

## 2.5 Reproductor > barra de transporte

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Anterior *(solo icono `skip_previous`)* | Reproductor > transporte, diseño nuevo | `app/.../ui/player/Player.kt:2513` | acción primaria | constante | `useNewPlayerDesign`; deshabilitado si `!canSkipPrevious` o invitado de Escuchar juntos |
| **[RETIRADO D-002]** Reproducir / Pausar *(o Silenciar / Activar sonido como invitado)* | Reproductor > transporte, diseño nuevo | `app/.../ui/player/Player.kt:2536` | acción primaria | constante | `useNewPlayerDesign`; como invitado de Escuchar juntos silencia en vez de pausar; con Cast controla el dispositivo remoto; si `STATE_ENDED` reinicia |
| **[RETIRADO D-002]** Siguiente *(solo icono `skip_next`)* | Reproductor > transporte, diseño nuevo | `app/.../ui/player/Player.kt:2591` | acción primaria | constante | `useNewPlayerDesign`; deshabilitado si `!canSkipNext` o invitado |
| **[RETIRADO D-002]** Anterior *(icono `apple_skip_previous`)* | Reproductor > transporte, diseño antiguo | `app/.../ui/player/Player.kt:2650` | acción primaria | constante | `!useNewPlayerDesign` |
| **[RETIRADO D-002]** Reproducir / Pausar / Reiniciar | Reproductor > transporte, diseño antiguo | `app/.../ui/player/Player.kt:2663` | acción primaria | constante | `!useNewPlayerDesign` |
| **[RETIRADO D-002]** Siguiente *(icono `apple_skip_next`)* | Reproductor > transporte, diseño antiguo | `app/.../ui/player/Player.kt:2722` | acción primaria | constante | `!useNewPlayerDesign` |
| **[RETIRADO D-002]** Volumen del sistema (deslizador) | Reproductor > bajo el transporte | `app/.../ui/player/Player.kt:2806` | acción secundaria | diaria | solo si `!useNewPlayerDesign` **y** `!hidePlayerSlider`; con Cast cambia el volumen remoto |
| **[RETIRADO D-002]** Iconos de volumen mín./máx. | Reproductor > fila de volumen | `app/.../ui/player/Player.kt:2793` y `:2832` | informativo | diaria | igual que arriba |
| **[RETIRADO D-002]** Nombre del dispositivo Bluetooth + icono (altavoz / auriculares / buds) | Reproductor > bajo el volumen | `app/.../ui/player/Player.kt:2852-2894` | informativo | ocasional | solo si `!useNewPlayerDesign` y hay dispositivo BT conectado |

## 2.6 Reproductor > portada y carrusel

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Carrusel de portadas *(anterior · actual · siguiente)* — deslizar cambia de canción | Reproductor > portada | `app/.../ui/player/Thumbnail.kt:525` (grid), `:529` (scroll), `:363-371` (salto) | acción primaria | constante | `SwipeThumbnail` ON **y** reproductor expandido **y** no invitado |
| **«Reproduciendo»** (cabecera de portada) | Reproductor > cabecera de portada | `app/.../ui/player/Thumbnail.kt:616` | informativo | constante | solo en retrato; con sala activa muestra *«Hosting Listen Together» / «Listening Together»* **(hardcoded, en inglés)** en `:610` |
| Origen de la reproducción (álbum o título de la cola) | Reproductor > cabecera de portada | `app/.../ui/player/Thumbnail.kt:621-635` | informativo | constante | solo si hay álbum o `queueTitle` |
| Placeholder con logo (miniatura oculta) | Reproductor > portada | `app/.../ui/player/Thumbnail.kt:786` (impl. `:953`) | informativo | rara | solo si `HidePlayerThumbnail` ON |
| Portada animada (canvas Apple/Tidal) | Reproductor > portada | `app/.../ui/player/Thumbnail.kt:938` · `ui/player/CanvasArtworkPlayer.kt:65` | informativo | ocasional | `CanvasThumbnailAnimation` ON, sin throttling, sin portada giratoria, es la canción actual y existe canvas |
| Indicador de carga de vídeo | Reproductor > sobre la portada | `app/.../ui/player/Thumbnail.kt:437` | informativo | ocasional | `videoMode` ON y todavía sin URL |
| **Vídeo en recuadro + botón de calidad + «Pantalla completa»** *(NUEVO 2026-12-08)* — el vídeo sale en un recuadro 16:9 con esquinas redondeadas; arriba a la derecha, la calidad que suena («4K», «2K», «FullHD», «HD», «480p»…) y el botón de pantalla completa (gira a horizontal; en una pantalla grande con Android 16 o más, o en pantalla dividida, el vídeo a pantalla completa se abre sin girar; Atrás vuelve). Tocar la calidad abre **«Calidad de vídeo»**: «Automática» (con la calidad actual y ✓) y solo las calidades que tiene ese vídeo y que este móvil puede mostrar; la elegida se guarda para todos los vídeos y el vídeo que suena se recarga en ella desde el mismo segundo | Reproductor (teléfono y tableta, interfaz Aura) > vídeo | `ui/newui/AuraPlayer.kt` · `ui/newui/AuraVideoQuality.kt` | acción secundaria | ocasional | `videoMode` con URL, sin PiP, en vertical. La TV no lo muestra: su calidad sigue siendo automática |
| Portada giratoria (forma trébol) | Reproductor > portada | `app/.../ui/player/Thumbnail.kt:774-780` | informativo | rara | `RotatingThumbnail` ON (limitado por rendimiento) |
| **«Reproducción fallida»** + mensaje + código + **«Reintentar»** | Reproductor > sobre la portada | `app/.../ui/player/Thumbnail.kt:457` → `ui/player/PlaybackError.kt:121` | acción primaria | rara | solo si `playerConnection.error != null` |
| Mensaje en lenguaje llano según la clase de fallo (P22A, fila 732): «Sin conexión…», «El modo sin conexión está activado…», «La conexión falló…», edad (cuenta / sin cuenta), «Tu sesión de YouTube caducó…», «YouTube no ofrece esta canción en tu país o para tu cuenta…» (+ el motivo de YouTube debajo), «YouTube rechazó esta canción…», «Aura no pudo cargar esta canción» (+ motivo), «No se pudo reproducir esta canción…» | Reproductor > tarjeta de error | `ui/player/PlaybackErrorAdvice.kt` (`kindOf`) → `ui/player/PlaybackError.kt` (`playbackErrorMessageRes`) | informativo | rara | según `PlaybackErrorClassifier`; la línea «Code: …» y el `ERR_BR` del registro no cambian |
| **«Ver música sin conexión»** (abre Descargadas) / **«Iniciar sesión»** (abre Ajustes ▸ Cuentas) + «Reintentar» debajo como botón secundario | Reproductor > tarjeta de error | `ui/player/PlaybackError.kt` (botón principal + `TextButton`) ← `Thumbnail.kt` `onPlaybackErrorNavigate` ← `ui/newui/AuraPlayer.kt` (`navigateOnce` + `collapseAfterNavigate`) | navegación | rara | «Ver música sin conexión»: sin internet o modo sin conexión; «Iniciar sesión»: sesión rechazada o edad sin cuenta. En los demás casos el botón principal sigue siendo «Reintentar» |
| Aviso **«Tu sesión de YouTube caducó…»** + botón **«Volver a entrar»** (abre Ajustes ▸ Cuentas) — fila 805, decisión H8; antes era un toast sin botón | Barra de avisos de la app (snackbar del `Scaffold` de `MainActivity`, el mismo de «Cola cerrada · Deshacer») | `playback/ActionNotices.kt` ← `MusicService.kt` (`onPlayerError`) → `MainActivity.kt` (colector de `ActionNotices.events`) | acción primaria | rara | tras una racha de canciones rechazadas por sesión caducada; **con la app en segundo plano, el reproductor expandido u otro aviso ya en pantalla sigue siendo el toast de siempre** (sin botón; en el reproductor la tarjeta de error ya trae «Iniciar sesión») |
| Aviso **«No hay nada que reproducir: tus filtros de contenido…»** + botón **«Ver filtros»** (abre Ajustes ▸ Contenido, donde está «Ocultar vídeos») — fila 805, decisión H8; antes era un toast sin botón | Barra de avisos de la app (mismo snackbar) | `playback/ActionNotices.kt` ← `MusicService.kt` (`playQueue`) → `MainActivity.kt` | acción primaria | rara | cuando los filtros quitaron todas las canciones de la cola pedida (nunca al restaurar); igual: toast de siempre en segundo plano, con el reproductor expandido o con otro aviso ya en pantalla. El ahorro de datos, que también oculta vídeos, vive en Ajustes ▸ Reproductor |
| Overlay **«−N segundos hacia atrás» / «+N segundos hacia adelante»** | Reproductor > centro de la portada | `app/.../ui/player/Thumbnail.kt:580` (impl. `:1036`) | informativo | ocasional | 1 s tras un doble toque lateral |

## 2.7 Reproductor > vídeo inmersivo (retrato)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Superficie de vídeo | Reproductor > vídeo retrato | `app/.../ui/player/Player.kt:3394` · impl. `ui/player/PlayerVideoSurface.kt:32` | informativo | ocasional | `videoMode` con URL y sin PiP |
| **[RETIRADO D-002]** Volver a audio *(solo icono `music_note`, esquina inf. der.)* | Reproductor > vídeo retrato | `app/.../ui/player/Player.kt:3401` | conmutador | ocasional | solo con controles visibles y sin PiP |
| **[RETIRADO D-002]** Título + artista sobre el vídeo | Reproductor > vídeo retrato | `app/.../ui/player/Player.kt:3356-3373` | informativo | ocasional | con controles visibles o en PiP |
| **[RETIRADO D-002]** Controles completos superpuestos (los mismos chips + barra + transporte) | Reproductor > vídeo retrato | `app/.../ui/player/Player.kt:3440` | — | ocasional | con controles visibles y sin PiP |

## 2.8 Reproductor > vídeo a pantalla completa (apaisado)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Vídeo a pantalla completa (recortado, sin barras del sistema) | Reproductor > vídeo apaisado | `app/.../ui/player/Player.kt:2973` | informativo | ocasional | landscape real + `videoMode` con URL + sin PiP |
| **[RETIRADO D-002]** Anterior *(solo icono)* | Reproductor > vídeo apaisado, barra inferior | `app/.../ui/player/Player.kt:3035` | acción primaria | ocasional | con controles visibles y sin PiP |
| **[RETIRADO D-002]** Reproducir / Pausar *(solo icono)* | Reproductor > vídeo apaisado, barra inferior | `app/.../ui/player/Player.kt:3041` | acción primaria | ocasional | igual |
| **[RETIRADO D-002]** Siguiente *(solo icono)* | Reproductor > vídeo apaisado, barra inferior | `app/.../ui/player/Player.kt:3049` | acción primaria | ocasional | igual |
| **[RETIRADO D-002]** Salir del modo vídeo *(solo icono `music_note`)* | Reproductor > vídeo apaisado, barra inferior | `app/.../ui/player/Player.kt:3056` | conmutador | ocasional | igual |
| **[RETIRADO D-002]** Título + artista (vista limpia PiP) | Reproductor > vídeo apaisado en PiP | `app/.../ui/player/Player.kt:2996-3011` | informativo | rara | solo en PiP |

## 2.9 Reproductor > canvas inmersivo al rotar (opcional)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Anterior *(solo icono)* | Reproductor > canvas apaisado | `app/.../ui/player/Player.kt:3121` | acción primaria | rara | hay canvas **y** `ImmersiveCanvasOnRotate` ON (por defecto OFF) **y** landscape **y** controles visibles |
| **[RETIRADO D-002]** Reproducir / Pausar *(solo icono)* | Reproductor > canvas apaisado | `app/.../ui/player/Player.kt:3127` | acción primaria | rara | igual |
| **[RETIRADO D-002]** Siguiente *(solo icono)* | Reproductor > canvas apaisado | `app/.../ui/player/Player.kt:3135` | acción primaria | rara | igual |

## 2.10 Reproductor > diseño ancho / dividido (tablet, TV, coche, plegable abierto)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** Fila de la cola → salta a esa canción (o pausa/reanuda si ya es la actual) | Reproductor ancho > panel izquierdo | `app/.../ui/player/Player.kt:3736` · `:3775` | acción primaria | diaria | `isWideLayout` **y** sin letras **y** sin vídeo |
| **[RETIRADO D-002]** Portada grande (máx. 420 dp) | Reproductor ancho > panel derecho | `app/.../ui/player/Player.kt:3218` | informativo | constante | solo pantalla ancha |
| **[RETIRADO D-002]** Controles completos (mismo bloque `controlsContent`) | Reproductor ancho > panel derecho | `app/.../ui/player/Player.kt:3228` / `:3277` | — | constante | landscape real o pantalla ancha sin vídeo |
| **[RETIRADO D-002]** Letras a pantalla partida | Reproductor apaisado > panel izquierdo | `app/.../ui/player/Player.kt:3250` | informativo | ocasional | `showInlineLyrics` en landscape/ancho |
| **[RETIRADO 2026-12-03: el reproductor de la TV tiene «Letra» y «Vídeo» propios; ver el anexo del modo TV]** **«Pantalla · Portada / Letra / Vídeo»** *(NUEVO 2026-11-26, fila 896)* — cambia lo que se ve: portada → letra → vídeo → portada | Reproductor Aura en modo TV > fila de datos técnicos, delante del chip «Vídeo»/«Canción» | `ui/newui/AuraPlayer.kt` (`showScreenCycle`) · `ui/newui/AuraScreenMode.kt` | conmutador | ocasional | **solo en el modo TV** (fila 895). Usa los mismos estados de siempre (letra abierta, modo vídeo): la letra y el vídeo siguen abriéndose por sus botones de siempre y nada se quita. «Vídeo» solo entra en el ciclo si la canción tiene vídeo (las mismas condiciones del chip «Vídeo»: vídeo compatible o vídeo de pódcast); sin vídeo, letra → portada. No se ofrece en vídeo cuando el audio de canción está rechazado (como el chip «Canción»). Con el vídeo a pantalla completa, el botón «Volver a audio» de esos controles es el paso vídeo → portada. El reproductor en modo TV es siempre a pantalla completa (nunca dividido), el foco inicial cae en reproducir/pausar y los controles del vídeo no se ocultan solos |

## 2.11 Reproductor > botón Cast (superpuesto)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO D-002]** **Cast** / **Stop casting** *(hardcoded, en inglés — contentDescription)* | Reproductor > esquina sup. der., todos los layouts | colocación `app/.../ui/player/Player.kt:3549` · onClick `app/src/gms/kotlin/com/music/echo/ui/component/CastButton.kt:138` | navegación | ocasional | **solo en la compilación `gms`** (en FOSS es un stub vacío), `EnableGoogleCast` ON, SDK disponible, sin PiP, cola no expandida, controles visibles |
| Selector de dispositivos Cast (hoja) | Reproductor > Cast | `app/src/gms/kotlin/com/music/echo/ui/component/CastButton.kt:186` | navegación | ocasional | igual |
| **Permiso «Dispositivos cercanos» / red local** *(diálogo del sistema; NUEVO 2026-11-25, fila 864)* | Reproductor > Cast > al elegir una tele en el selector | `app/src/gms/kotlin/com/music/echo/ui/component/CastButton.kt:85` (lanzador) · `:219` (petición) | acción secundaria | rara | **solo gms**, **solo Android 17+** y solo si `ACCESS_LOCAL_NETWORK` no está concedido (si ya se concedió Bluetooth, mismo grupo, el sistema no pregunta). La conexión a la tele sigue sea cual sea la respuesta; sin permiso, un vídeo que la tele no puede pedir por sí misma se envía como audio con el aviso «Este vídeo no se puede enviar al TV. Se reproduce solo el audio.» (`CastConnectionHandler.kt:796`); si el permiso se concede después, el interruptor vuelve a Vídeo y la tele recibe el vídeo (`CastConnectionHandler.kt:670`). Nada se oculta ni se quita |
| **Cast** *(overlay TopEnd; ÚNICO botón de esa esquina)* | Reproductor Aura > cabecera | `ui/newui/AuraPlayer.kt:1845-1848` | navegación | ocasional | mismas condiciones que el clásico |
| Títulos con reserva de 40 dp para no correr bajo el Cast | Reproductor Aura > cabecera central | `ui/newui/AuraPlayer.kt:902-910` | informativo | constante | la reserva se anula con la letra abierta |
| **⋯ Menú de la letra** *(solo con letra abierta; el «Más opciones» trasero se eliminó — petición del dueño)* | Reproductor Aura > cabecera | `ui/newui/AuraPlayer.kt:938-965` | acción secundaria | ocasional | **solo con `showInlineLyrics`**; el menú del reproductor sigue vivo vía «Más opciones» de la cola (`Queue.kt`) y el botón more de la barra de cola (`QueueHost onMore`) |

## 2.12 Mini reproductor

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Tocar la barra → abrir el reproductor completo | Mini reproductor (toda la barra) | `app/.../ui/component/BottomSheet.kt:136-139` · contenido `ui/player/MiniPlayer.kt:165` | navegación | constante | siempre que haya canción |
| Anterior *(solo icono)* | Mini reproductor, diseño nuevo | `app/.../ui/player/MiniPlayer.kt:440` | acción primaria | constante | `UseNewMiniPlayerDesign` ON (por defecto); deshabilitado si `!canSkipPrevious` o invitado |
| Reproducir / Pausar *(o silenciar como invitado)* | Mini reproductor | `app/.../ui/player/MiniPlayer.kt:445` → impl. `:818` | acción primaria | constante | siempre |
| Siguiente *(solo icono)* | Mini reproductor, diseño nuevo | `app/.../ui/player/MiniPlayer.kt:456` | acción primaria | constante | deshabilitado si `!canSkipNext` o invitado |
| Siguiente *(solo icono)* | Mini reproductor, diseño legacy | `app/.../ui/player/MiniPlayer.kt:773` | acción primaria | constante | solo si `UseNewMiniPlayerDesign` OFF |
| Anillo de progreso alrededor de la miniatura | Mini reproductor, diseño nuevo | `app/.../ui/player/MiniPlayer.kt:486-516` | informativo | constante | diseño nuevo |
| Barra de progreso inferior de 2 dp | Mini reproductor, legacy | `app/.../ui/player/MiniPlayer.kt:737` | informativo | constante | diseño legacy |
| Título + artista (marquesina) | Mini reproductor | `app/.../ui/player/MiniPlayer.kt:566`/`:581` (nuevo), `:920`/`:931` (legacy) | informativo | constante | siempre |
| Insignia **Explicit** | Mini reproductor | `app/.../ui/player/MiniPlayer.kt:579` | informativo | ocasional | solo si `metadata.explicit` |
| **«Error al reproducir»** | Mini reproductor | `app/.../ui/player/MiniPlayer.kt:594` | informativo | rara | solo con error de reproducción |
| Icono de error sobre la carátula | Mini reproductor, legacy | `app/.../ui/player/MiniPlayer.kt:896-911` | informativo | rara | legacy + error |
| **«Casting»** *(hardcoded, en inglés)* | Mini reproductor | `app/.../ui/player/MiniPlayer.kt:429-433` | informativo | rara | solo si `isCasting` |
| Vídeo en miniatura circular | Mini reproductor | `app/.../ui/player/MiniPlayer.kt:534` (nuevo) / `:881` (legacy) | informativo | rara | `videoMode` con URL **y** hoja totalmente colapsada **y** sin PiP |

## 2.13 Panel lateral «Sonando ahora» (pantalla ancha)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Portada → abre el reproductor completo | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:104` | navegación | diaria | solo pantalla ancha (colocado desde `MainActivity.kt:1545`/`:1652`) con canción activa |
| Barra de progreso / buscar | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:135` | acción primaria | diaria | igual |
| No me gusta | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:168` | conmutador | ocasional | igual |
| Anterior | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:179` | acción primaria | constante | igual |
| Reproducir / Pausar | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:188` | acción primaria | constante | igual |
| Siguiente | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:200` | acción primaria | constante | igual |
| Me gusta | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:207` | conmutador | diaria | igual |
| Tiempos transcurrido / total | Panel lateral derecho | `app/.../ui/player/NowPlayingSidePanel.kt:148`/`:153` | informativo | constante | igual |
| (Interfaz nueva, ventana ancha) Inicio · Novedades · Biblioteca · Buscar | Cápsula flotante de abajo | `app/.../ui/newui/AuraShell.kt` (`AuraWideNavCapsule`) | navegación | constante | **2026-10-15:** sustituye al riel lateral y al panel «sonando ahora» (que se retiraron) con la interfaz nueva; en pantalla ancha comparte fila con el minirreproductor. Mismo contrato `onItemClick` que la barra del móvil. |
| (Interfaz nueva, ventana ancha) Alternar reproductor dividido / pantalla completa | Cabecera del reproductor, arriba a la izquierda | `app/.../ui/newui/AuraPlayer.kt` (`AuraIcons.SplitView/FullView`) | conmutador (`AuraWidePlayerSplitKey`, por defecto dividido) | ocasional | Solo en ventanas ≥ 600 dp con la interfaz nueva. El reproductor expandido es un panel derecho; el panel «sonando ahora» clásico solo se sigue colocando con el shell clásico. |
| (Interfaz nueva, ventana ancha) Cápsula con liquid glass y reproductor dividido en dos tarjetas | Cápsula de abajo + panel derecho | `app/.../ui/newui/AuraShell.kt` (`AuraWideNavCapsule`, `liquidGlassInteractive`) · `AuraWideChrome.kt` (`AuraSplitCardsFrame`) | informativo | constante | **2026-10-15 (betas 6-9):** la cápsula usa el MISMO liquid glass que la píldora del minirreproductor (mismo interruptor `interactive && globalEnabled && isGlassSupported()`, mismos respaldos). Con el reproductor dividido abierto, la pantalla de la izquierda y el reproductor se ven como dos tarjetas de 22 dp con 10 dp de hueco (capa sin medidas ni toques). Nada se quitó. |
| (Interfaz nueva, ventana ancha) El reproductor dividido NO se minimiza al navegar | Barra de abajo, «Ir al álbum», «Ir al artista», Ajustes, Ecualizador, Sonido, podcast, búsqueda rápida | `ui/component/BottomSheet.kt` (`keepOpenWhenNavigating`, `collapseAfterNavigate`, `splitBackHandler`) | navegación | constante | **2026-10-15 (beta 8):** abrir cualquiera de esos destinos con el panel dividido abierto lo muestra en la pantalla de la IZQUIERDA y deja el reproductor; solo el chevron (minimizar) y el Modo ambiente lo cierran. «Atrás» saca primero la pantalla de la izquierda. En móvil y en pantalla completa, igual que siempre. |
| Inicio · Novedades · Biblioteca · Buscar (cualquier ventana, interfaz nueva) | Barra de abajo | `MainActivity.kt` (`onNavItemClick`, `goHomeAlways`, `navigateToTab`) | navegación | constante | **2026-10-15 (beta 8):** Inicio ya llega SIEMPRE a Inicio (antes `navigateAsTab` restauraba la pila que se acababa de dejar si Inicio no era el destino inicial del grafo). Las demás pestañas que ya están en la pila aterrizan en su raíz. |
| Botones de la cabecera (reconocer, escuchar juntos, historial, sin conexión, cuenta) | Cabecera de Inicio, Buscar y Novedades | `AuraContent.kt` `AuraCollapsibleHeader` | botón chevrón que muestra/oculta la fila | **2026-10-15 (beta 10):** ocultos por defecto tras UN botón (orden del dueño: estorbaban al título); NO se quitó ninguno — la fila sale al pulsarlo. El saludo va debajo del nombre. |
| Tasa de refresco | Automática (Ajustes > Apariencia > alta tasa de refresco) | `RefreshRatePlanning`, `MainActivity.applyPreferredRefreshRate` | conmutador existente | **2026-10-15 (beta 10):** máxima del panel en frío; 90 Hz con calor moderado; 60 Hz con calor severo o ahorro de batería; se reajusta al cambiar el panel. **2026-11-26 (fila 899, beta16):** la tasa alta solo mientras se toca, se desplaza o se pulsan teclas/mando (y 3 s después); en reposo 60 Hz o el modo más bajo ≥ 60 del panel, sin cambio de modo que apague la imagen. Sigue alta mientras hay un diálogo, una hoja o un menú abiertos, con el teclado en pantalla, con un vídeo sonando y (fila 1096) mientras una lista sigue deslizándose sola tras soltar el dedo; por debajo de Android 12 no baja nunca. Con el interruptor apagado, 60 Hz siempre (sin cambio). **2026-12-12 (fila 1097):** el Modo alto rendimiento ya no fija 60 Hz en teléfonos y tabletas (antes lo hacía sin decirlo); en TV y auto sigue en 60 Hz. Nada se quita ni se oculta. |
| Modo alto rendimiento («ultra rendimiento») | Ajustes > Rendimiento; se enciende solo en gama baja | `utils/LeanMode.kt` · `HighPerformanceModeKey` | conmutador | constante | **2026-10-15 (beta 10):** además de lo que ya recortaba, ahora: cambio de pantalla sin animación; sin desenfoque en héroes de álbum/artista/lista ni en el fondo del reproductor y la cola; sin transición compartida de portada; portadas de menor resolución (384/800) y sin fundido; letras refrescadas a 8 Hz; marquesina e indicador «sonando» quietos; SponsorBlock apagado; buffer de audio de 60 s; Inicio sin descargar los carruseles ocultos. Con el modo apagado, todo igual que antes. |
| (Interfaz nueva) Cuándo se usa la interfaz ancha (cápsula, reproductor dividido, tarjetas) | Toda la app | `ui/utils/TvUi.kt` (`rememberIsWideShell`, `isWideLayoutWindow`) | informativo | constante | **2026-10-15 (beta 10):** ventana ≥ 600 dp de ancho **y** ≥ 480 dp de alto. Un móvil girado (≈ 800 × 360) conserva la interfaz de móvil; el Z Fold 7 abierto y las tabletas, en cualquier orientación, la ancha. |
| Cabecera de pantalla: título + 5 botones (reconocer, escuchar juntos, historial, sin conexión, cuenta) | Inicio, Novedades, Buscar | `ui/newui/AuraContent.kt` (`AuraScreenHeader`, `AuraHeaderLayout`) | informativo + navegación | constante | **2026-10-15 (beta 9):** si el título cabe junto a los botones, una sola fila como siempre; si no (móvil), los botones van a su propia línea encima y el título ocupa todo el ancho, completo. No se quitó ni se encogió nada. Biblioteca ya tenía el título en su propia fila. |
| Cambio Vídeo ↔ Canción | Reproductor > chip «Vídeo»/«Canción» y menú | `playback/MusicService.kt` (`trySoftVideoExit`, `trySoftVideoReenter`) · `VideoModeCoordinator.kt` | conmutador | ocasional | **2026-10-15 (beta 7):** Vídeo → Canción apaga solo la pista de vídeo y el audio sigue sin cortes; volver a Vídeo la reactiva. Con vídeo muxed, Cast, crossfade o reproductor cargando se conserva la reconstrucción. |
| Portadas de álbumes, EPs, singles, vídeos y listas | Todas las pantallas con portada | `ui/newui/AuraPrimitives.kt` (`auraArtworkEdge`, `AuraShapes.Artwork`) · `AuraPalette.kt` (`ArtworkRing`, `auraArtworkCornerDp`) | informativo | constante | **2026-10-15 (betas 5-9):** marco como Apple Music: línea opaca de ~1,7 px sobre la portada y esquinas que crecen con el tamaño (3-14 dp). Aplicado a tarjetas, carteles, miniaturas de lista, mosaicos, vídeos y las portadas grandes de álbum/lista. |
| «Artistas destacados» (fotos de todos los artistas) | Lista de reproducción (local / sincronizada) > pie | `viewmodels/LocalPlaylistViewModel.kt` (`init`) · `ui/screens/playlist/AddMusicComponents.kt` | navegación | ocasional | **2026-10-15 (beta 6):** las fotos que faltaban se piden a YouTube una vez por artista y se guardan. |

---

# 3. REPRODUCTOR > MENÚ «Más» (chip `+`) — `OldPlayerMenu`

> **Aviso importante para el rediseño.** Existen DOS menús de reproductor y **los dos están vivos**, pero
> sus nombres engañan:
>
> | Composable | Se abre desde | ¿Vivo? |
> |---|---|---|
> | **[RETIRADO D-002]** `OldPlayerMenu` | chip **«Más»** del reproductor (`ui/player/Player.kt:2111`) | **SÍ — es el menú real del REPRODUCTOR** |
> | `PlayerMenu` | botón ⋮ de la barra de la cola (`ui/player/Queue.kt:475`) y ⋮ de la cabecera de la Cola (`Queue.kt:891`) | **SÍ — pero solo desde la COLA** |
> | `MoreActionsButton` (`Player.kt:3918`) y `PlayerMoreMenuButton` (`Player.kt:3960`) | nada | **NO — huérfanos** |
>
> Los dos menús tienen contenidos **parecidos pero no idénticos**: el de la cola tiene *Modo Ambiente*,
> *Ecualizador* y *Avanzado (tempo y tono)*; el del reproductor tiene *Aleatorio*, *Repetir* y *Sonido*.
> Si el rediseño unifica en un solo menú hay que fusionar ambas listas o se perderán entradas.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Transmitiendo a %s | Reproductor > menú «Más» > cabecera | `ui/menu/OldPlayerMenu.kt:239` | informativo | rara | solo si `isCasting && castDeviceName != null` |
| Deslizador de volumen *(solo icono)* | Reproductor > menú «Más» > cabecera | `ui/menu/OldPlayerMenu.kt:246` | acción primaria | diaria | siempre (controla el volumen de Cast si `isCasting`) |
| Iniciar radio | Reproductor > menú «Más» > rejilla | `ui/menu/OldPlayerMenu.kt:289` | acción primaria | diaria | solo si no eres invitado de Escuchar juntos |
| Añadir a lista de reproducción | Reproductor > menú «Más» > rejilla | `ui/menu/OldPlayerMenu.kt:306` | acción primaria | diaria | siempre |
| Compartir | Reproductor > menú «Más» > rejilla | `ui/menu/OldPlayerMenu.kt:318` | acción secundaria | ocasional | siempre |
| Aleatorio | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:348` | conmutador | diaria | solo si no eres invitado |
| Eliminar descarga | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:370` | destructiva | ocasional | solo si `download.state == COMPLETED` |
| Descargando *(pulsar cancela)* | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:388` | destructiva | rara | solo si `QUEUED`/`DOWNLOADING` |
| Descargar | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:402` | acción primaria | diaria | si no hay descarga en curso ni completada |
| Exportando | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:428` | informativo (`onClick` vacío) | rara | solo si `enableExportAsMp3` y el id está en `ExportingSongIds` |
| Exportado | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:440` | informativo (`onClick` vacío) | rara | solo si `enableExportAsMp3` y el id está en `ExportedSongIds` |
| Exportar | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:453` | acción secundaria | rara | solo si `enableExportAsMp3` |
| Repetir *(cicla off → todo → una)* | Reproductor > menú «Más» > grupo 1 | `ui/menu/OldPlayerMenu.kt:490` | conmutador (3 estados) | diaria | solo si no eres invitado |
| Ver artista | Reproductor > menú «Más» > grupo 2 | `ui/menu/OldPlayerMenu.kt:524` | navegación | diaria | solo si `artists.isNotEmpty()` |
| Ver álbum | Reproductor > menú «Más» > grupo 2 | `ui/menu/OldPlayerMenu.kt:559` | navegación | diaria | solo si `resolvedAlbum != null` |
| Ir al podcast | Reproductor > menú «Más» > grupo 2 | `ui/menu/OldPlayerMenu.kt:587` | navegación | rara | solo si el id empieza por `http` (episodio de podcast) |
| Quitar de la biblioteca / Añadir a la biblioteca | Reproductor > menú «Más» > grupo 2 | `ui/menu/OldPlayerMenu.kt:625-626` | conmutador | diaria | siempre; texto e icono según `inLibrary` |
| Cargar de nuevo *(«Obtener los metadatos más recientes de Aura Hi-Res»)* | Reproductor > menú «Más» > grupo 2 | `ui/menu/OldPlayerMenu.kt:650` | acción secundaria | rara | siempre |
| Establecer como tono de llamada | Reproductor > menú «Más» > grupo 3 | `ui/menu/OldPlayerMenu.kt:680` | acción secundaria | rara | siempre |
| Escuchar juntos | Reproductor > menú «Más» > grupo 4 | `ui/menu/OldPlayerMenu.kt:710` | navegación (diálogo) | ocasional | siempre |
| Re sincronizar | Reproductor > menú «Más» > grupo 4 | `ui/menu/OldPlayerMenu.kt:724` | acción secundaria | rara | solo si eres invitado de Escuchar juntos |
| Detalles *(«Ver la información de la canción»)* | Reproductor > menú «Más» > grupo 5 | `ui/menu/OldPlayerMenu.kt:751` | navegación | ocasional | siempre |
| **Sonido** *(hardcoded)* — «Ajustes de audio y efectos» → `settings/sound` | Reproductor > menú «Más» > grupo 5 | `ui/menu/OldPlayerMenu.kt:769-770` | navegación | ocasional | siempre |
| Ajustes → `settings` | Reproductor > menú «Más» > grupo 5 | `ui/menu/OldPlayerMenu.kt:789` | navegación | ocasional | siempre |
| *(nombre del artista)* — diálogo de selección | Reproductor > menú «Más» > Ver artista | `ui/menu/OldPlayerMenu.kt:188-197` | navegación | ocasional | solo si la canción tiene más de un artista |

---

# 4. COLA

## 4.1 Cola > barra colapsada — diseño NUEVO (por defecto)

Es la fila de iconos que se ve siempre bajo los controles del reproductor.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Abrir cola *(icono `queue_music`, sin contentDescription)* | Reproductor > barra de la cola | `ui/player/Queue.kt:366-368` | navegación | constante | siempre |
| Temporizador de apagado *(icono `bedtime`; muestra el tiempo restante cuando está activo)* | Reproductor > barra de la cola | `ui/player/Queue.kt:379-398` | conmutador | ocasional | `enabled` solo si no eres invitado; si está activo lo cancela, si no abre el diálogo |
| Letras *(icono `lyrics`)* | Reproductor > barra de la cola | `ui/player/Queue.kt:400-411` | conmutador | diaria | siempre |
| Comentarios *(icono `chat_msg`)* → `CommentSheet` | Reproductor > barra de la cola | `ui/player/Queue.kt:413-426` | navegación | ocasional | **solo si `ShowCommentButton` está ON (por defecto OFF)** |
| Aleatorio *(icono `shuffle`)* | Reproductor > barra de la cola | `ui/player/Queue.kt:429-443` | conmutador | constante | `enabled` solo si no eres invitado |
| Repetir *(icono `repeat`/`repeat_one`)* | Reproductor > barra de la cola | `ui/player/Queue.kt:446-464` | conmutador (3 estados) | constante | `enabled` solo si no eres invitado |
| Más *(icono `more_vert`)* → `PlayerMenu` (§5) | Reproductor > barra de la cola | `ui/player/Queue.kt:468-498` | navegación | diaria | siempre |

## 4.2 Cola > barra colapsada — diseño ANTIGUO

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Abrir cola *(icono `apple_queue`)* | Reproductor > barra de la cola (antiguo) | `ui/player/Queue.kt:513-537` | navegación | constante | solo si `!useNewPlayerDesign` |
| **Salida de audio / dispositivo** *(icono `headset_applemusic` / `speaker_apple`)* → `AudioDeviceBottomSheet` | Reproductor > barra de la cola (antiguo) | `ui/player/Queue.kt:543-566` | navegación | ocasional | ⚠️ **único acceso al selector de dispositivo de audio en toda la app**, y solo existe en el diseño antiguo |
| Temporizador de apagado *(icono `sleep_timer` + tiempo restante)* | Reproductor > barra de la cola (antiguo) | `ui/player/Queue.kt:568-609` | conmutador | ocasional | acción bloqueada si eres invitado |
| Letras *(icono `apple_music_me`)* | Reproductor > barra de la cola (antiguo) | `ui/player/Queue.kt:612-638` | conmutador | diaria | solo si `!useNewPlayerDesign` |

## 4.3 Cola > diálogo «Temporizador de apagado»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Temporizador de apagado *(título)* | Cola > diálogo del temporizador | `ui/player/Queue.kt:653` | informativo | ocasional | solo si el diálogo está abierto |
| «%d minutos» | Cola > diálogo del temporizador | `ui/player/Queue.kt:674-678` | informativo | ocasional | igual |
| Deslizador 5–120 min (pasos de 5) | Cola > diálogo del temporizador | `ui/player/Queue.kt:684-690` | acción primaria | ocasional | igual |
| Al finalizar la canción | Cola > diálogo del temporizador | `ui/player/Queue.kt:694-701` | acción primaria | ocasional | igual |
| Confirmar / Cancelar / Restablecer | Cola > diálogo del temporizador | `ui/player/Queue.kt:661` / `:665` / `:668` | acción primaria / navegación / destructiva | ocasional | igual; «Restablecer» vuelve a 30 min |

*(El reproductor tiene además su PROPIO diálogo de temporizador, definido en `ui/player/Player.kt:861-918` **[RETIRADO D-002]**
con slider 5–120 min, «Al finalizar la canción» `:913` y Aceptar/Cancelar `:879`/`:885`. Son dos diálogos
distintos para la misma función.)*

## 4.4 Cola > cabecera de la hoja

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Portada + título + artistas de la canción actual | Cola > cabecera | `ui/player/Queue.kt:817-841` | informativo | constante | siempre |
| Me gusta / Quitar me gusta *(icono + tooltip)* | Cola > cabecera | `ui/player/Queue.kt:844-863` | conmutador | diaria | siempre |
| **Bloquear cola / Desbloquear cola** *(icono + tooltip; persiste en `QueueEditLock`)* | Cola > cabecera | `ui/player/Queue.kt:865-879` | conmutador | ocasional | siempre; bloquea reordenar y deslizar |
| Más opciones *(icono `more_vert` + tooltip)* → `PlayerMenu` | Cola > cabecera | `ui/player/Queue.kt:882-912` | navegación | diaria | siempre |
| Pestaña **SIGUIENTE** | Cola > pestañas | `ui/player/Queue.kt:942`, `:946-953` | navegación | constante | siempre (por defecto) |
| Pestaña **LETRA** | Cola > pestañas | `ui/player/Queue.kt:943`, `:946-953` | navegación | diaria | siempre |
| Pestaña **RELACIONADOS** | Cola > pestañas | `ui/player/Queue.kt:944`, `:946-953` | navegación | ocasional | siempre |

## 4.5 Cola > pestaña SIGUIENTE

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Aleatorio | Cola > Siguiente > barra de acciones | `ui/player/Queue.kt:969-998` (texto `:993`) | conmutador | constante | `enabled` solo si no eres invitado |
| Repetir | Cola > Siguiente > barra de acciones | `ui/player/Queue.kt:1000-1035` (texto `:1030`) | conmutador (3 estados) | constante | `enabled` solo si no eres invitado |
| Radio | Cola > Siguiente > barra de acciones | `ui/player/Queue.kt:1037-1069` (texto `:1063`) | acción primaria | diaria | `enabled` solo si no eres invitado; toast «Iniciando radio» |
| Continuar reproduciendo / Siguiente en la cola | Cola > Siguiente > cabecera de lista | `ui/player/Queue.kt:1085` / `:1090` | informativo | constante | siempre |
| «%d canciones» + duración total | Cola > Siguiente > cabecera de lista | `ui/player/Queue.kt:1101-1113` | informativo | constante | siempre |
| Tocar una fila → reproducir esa canción (o pausar/reanudar si ya es la actual) | Cola > Siguiente > fila | `ui/player/Queue.kt:1416-1452` | acción primaria | constante | bloqueado si eres invitado; ruta distinta con Cast |
| Menú de la canción *(icono `more_vert`)* → `QueueMenu` (§6) | Cola > Siguiente > fila | `ui/player/Queue.kt:1373-1396` | navegación | diaria | solo fuera del modo selección **y** si no eres invitado |
| Asa de arrastre *(icono `drag_handle`)* | Cola > Siguiente > fila | `ui/player/Queue.kt:1399-1407` | acción secundaria (gesto) | ocasional | solo si la cola no está bloqueada, no eres invitado y no estás en selección |
| Snackbar «Eliminado «%s» de la lista de reproducción» | Cola > Siguiente | `ui/player/Queue.kt:1325-1328` | informativo | ocasional | tras deslizar para eliminar |
| **Deshacer** *(restaura la canción en su posición)* | Cola > Siguiente > snackbar | `ui/player/Queue.kt:1329` | acción primaria | ocasional | igual |

## 4.6 Cola > pestaña SIGUIENTE, modo selección

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Salir de la selección *(icono `close`)* | Cola > barra de selección | `ui/player/Queue.kt:1136-1143` | navegación | ocasional | solo en modo selección |
| «%d seleccionadas» | Cola > barra de selección | `ui/player/Queue.kt:1145` | informativo | ocasional | igual |
| Seleccionar todo / ninguno *(casilla)* | Cola > barra de selección | `ui/player/Queue.kt:1148-1160` | conmutador | ocasional | igual |
| Acciones de selección *(icono `more_vert`)* → `SelectionMediaMetadataMenu` | Cola > barra de selección | `ui/player/Queue.kt:1161-1179` | navegación | ocasional | `enabled` solo si hay algo seleccionado |
| Casilla de la fila | Cola > Siguiente > fila | `ui/player/Queue.kt:1367-1370` | conmutador | ocasional | solo en modo selección |

## 4.7 Cola > pie «Reproducción automática» y pestaña RELACIONADOS

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Reproducción automática *(título)* | Cola > Siguiente > pie | `ui/player/Queue.kt:1498` | informativo | constante | solo si no eres invitado o hay automix |
| Interruptor de reproducción automática | Cola > Siguiente > pie | `ui/player/Queue.kt:1505-1513` | conmutador | ocasional | solo si no eres invitado. **Es la MISMA preferencia que Ajustes → «Cargar más canciones automáticamente»** |
| Chips de orientación del autoplay *(etiquetas dinámicas del servicio)* | Cola > Siguiente > pie | `ui/player/Queue.kt:1523-1530` | conmutador / filtro | ocasional | solo si no eres invitado, autoplay ON y hay chips |
| «Las canciones relacionadas aparecerán aquí cuando la reproducción automática las cargue» | Cola > Relacionados (vacío) | `ui/player/Queue.kt:1227` | informativo | ocasional | solo si el automix está vacío |
| *(Interfaz nueva, fila 581)* Filas de vista previa del automix bajo «Reproducción automática» | Cola > Siguiente > pie | `ui/newui/AuraQueue.kt` | **QUITADAS por repetidas**: son el mismo conjunto y la misma fila de la pestaña RELACIONADOS. El título, «Siguiendo: …» y los chips se conservan | — | — |
| Reproducir a continuación *(icono `playlist_play`)* | Cola > Relacionados > fila | `ui/player/Queue.kt:1614-1626` | acción primaria | ocasional | solo si no eres invitado |
| Añadir a la cola *(icono `queue_music`)* | Cola > Relacionados > fila | `ui/player/Queue.kt:1627-1639` | acción primaria | ocasional | solo si no eres invitado |

## 4.8 Cola > pestaña LETRA

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Vista de letras completa (`InlineLyricsView`, mismos gestos que en el reproductor) | Cola > Letra | `ui/player/Queue.kt:1206-1210` | acción primaria (contenedor) | diaria | solo con la pestaña 1 activa y la hoja no colapsada |

---

# 5. COLA > MENÚ ⋮ — `PlayerMenu`

Se abre desde `ui/player/Queue.kt:475` (barra colapsada) y `ui/player/Queue.kt:891` (cabecera de la Cola).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Transmitiendo a %s | Cola > menú ⋮ > cabecera | `ui/menu/PlayerMenu.kt:291` | informativo | rara | solo con Cast activo |
| Deslizador de volumen *(solo icono)* | Cola > menú ⋮ > cabecera | `ui/menu/PlayerMenu.kt:298` | acción primaria | diaria | solo si `isQueueTrigger != true` (hoy siempre visible) |
| Iniciar radio | Cola > menú ⋮ > rejilla | `ui/menu/PlayerMenu.kt:344` | acción primaria | diaria | solo si no eres invitado (la rejilla pasa de 3 a 2 columnas si lo eres) |
| Añadir a lista de reproducción | Cola > menú ⋮ > rejilla | `ui/menu/PlayerMenu.kt:361` | acción primaria | diaria | siempre |
| Compartir | Cola > menú ⋮ > rejilla | `ui/menu/PlayerMenu.kt:373` | acción secundaria | ocasional | siempre |
| Ver artista | Cola > menú ⋮ > grupo 1 | `ui/menu/PlayerMenu.kt:399` | navegación | diaria | solo si hay artistas |
| Ver álbum | Cola > menú ⋮ > grupo 1 | `ui/menu/PlayerMenu.kt:434` | navegación | diaria | solo si se resuelve el álbum |
| Ir al podcast | Cola > menú ⋮ > grupo 1 | `ui/menu/PlayerMenu.kt:462` | navegación | rara | solo si el id empieza por `http` |
| Quitar de la biblioteca / Añadir a la biblioteca | Cola > menú ⋮ > grupo 1 | `ui/menu/PlayerMenu.kt:498-501` | conmutador | diaria | siempre |
| Cargar de nuevo | Cola > menú ⋮ > grupo 1 | `ui/menu/PlayerMenu.kt:524` | acción secundaria | rara | siempre |
| Eliminar descarga | Cola > menú ⋮ > grupo 2 | `ui/menu/PlayerMenu.kt:555` | destructiva | ocasional | solo si `COMPLETED` |
| Descargando *(pulsar cancela)* | Cola > menú ⋮ > grupo 2 | `ui/menu/PlayerMenu.kt:578` | destructiva | rara | solo si `QUEUED`/`DOWNLOADING` |
| Descargar | Cola > menú ⋮ > grupo 2 | `ui/menu/PlayerMenu.kt:598` | acción primaria | diaria | resto |
| Exportando | Cola > menú ⋮ > grupo 3 | `ui/menu/PlayerMenu.kt:637` | informativo (`onClick` vacío) | rara | solo si `enableExportAsMp3` |
| Exportado | Cola > menú ⋮ > grupo 3 | `ui/menu/PlayerMenu.kt:647` | informativo (`onClick` vacío) | rara | igual |
| Exportar *(«Exportar como MP3»)* | Cola > menú ⋮ > grupo 3 | `ui/menu/PlayerMenu.kt:657` | acción secundaria | rara | igual |
| Establecer como tono de llamada | Cola > menú ⋮ > grupo 4 | `ui/menu/PlayerMenu.kt:695` | acción secundaria | rara | siempre |
| Escuchar juntos *(+ badge numérico de sugerencias)* | Cola > menú ⋮ > grupo 5 | `ui/menu/PlayerMenu.kt:727` (badge `:736-751`) | navegación (diálogo) | ocasional | siempre; el badge solo si hay sugerencias pendientes |
| Re sincronizar | Cola > menú ⋮ > grupo 5 | `ui/menu/PlayerMenu.kt:760` | acción secundaria | rara | solo si eres invitado |
| Detalles *(«Ver la información de la canción»)* | Cola > menú ⋮ > grupo 6 | `ui/menu/PlayerMenu.kt:786` | navegación | ocasional | siempre |
| **Modo Ambiente** *(«Vista a pantalla completa con un resplandor animado»)* → `ambient_mode` | Cola > menú ⋮ > grupo 6 | `ui/menu/PlayerMenu.kt:805` | navegación | ocasional | siempre |
| **Ecualizador** *(«Ajustar el ecualizador de audio»)* → `settings/equalizer` | Cola > menú ⋮ > grupo 6 | `ui/menu/PlayerMenu.kt:825` | navegación | ocasional | solo si `isQueueTrigger != true` |
| **Avanzado** *(«Cambiar el tempo y el tono de la canción»)* | Cola > menú ⋮ > grupo 6 | `ui/menu/PlayerMenu.kt:845` | navegación (diálogo) | rara | solo si `isQueueTrigger != true` |
| *(nombre del artista)* — diálogo de selección | Cola > menú ⋮ > Ver artista | `ui/menu/PlayerMenu.kt:218-234` | navegación | ocasional | solo si hay más de un artista |

## 5.1 Diálogo «Tempo y tono»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Tempo y tono *(título)* | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:886` | informativo | rara | siempre |
| Restablecer *(a ×1 / 0 semitonos)* | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:896` | destructiva | rara | siempre |
| Aceptar | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:903` | acción primaria | rara | siempre |
| **Velocidad ×0,25 … ×2,0** | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:909-919` | acción primaria | rara | **solo si NO estás en una sala de Escuchar juntos** |
| «La velocidad se queda en 1,0× mientras estás en una sala de Escuchar juntos…» *(en lugar del control de velocidad; fila 744: en la sala todos suenan a 1,0× y al salir vuelve la velocidad que tenías)* | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt` (`listen_together_tempo_locked`) | informativo | rara | **solo si estás en una sala de Escuchar juntos** |
| **Tono ±12 semitonos** | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:921-930` | acción primaria | rara | siempre |
| «El Modo Fidelidad está activo: el tempo y el tono se quedan en 1,0× para no alterar el audio. Desactívalo en Ajustes ▸ Sonido para cambiarlos.» *(NUEVO fila 902: en lugar de los dos controles, que el servicio devolvería a 1,0× al momento; los controles vuelven al apagar el modo)* | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt` (`fidelity_mode_tempo_locked`) | informativo | rara | **solo con el Modo Fidelidad activo, también dentro de una sala** (en la sala sustituye a la nota de velocidad: el servicio deja en 1,0 el tono y mantiene la velocidad de la sala) |
| − *(decrementar)* | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:956-966` | acción secundaria | rara | deshabilitado en el primer valor |
| + *(incrementar)* | Cola > menú ⋮ > Avanzado | `ui/menu/PlayerMenu.kt:975-985` | acción secundaria | rara | deshabilitado en el último valor |

## 5.2 Diálogo «Escuchar juntos» *(compartido por ambos menús)*

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Aceptar | Escuchar juntos > estado «no configurado» | `ui/menu/PlayerMenu.kt:1037` | acción primaria | rara | solo si no hay gestor |
| **Expulsar** *(«Eliminar a esta persona de la sesión»)* | Escuchar juntos > Administrar usuario | `ui/menu/PlayerMenu.kt:1140` (fila `:1117`) | destructiva | rara | solo el anfitrión, al tocar el avatar de otro |
| **Bloquear permanentemente** | Escuchar juntos > Administrar usuario | `ui/menu/PlayerMenu.kt:1189` (fila `:1163`) | destructiva | rara | igual |
| **Transferir propiedad** *(«Convertir a esta persona en el anfitrión»)* | Escuchar juntos > Administrar usuario | `ui/menu/PlayerMenu.kt:1235` (fila `:1212`) | destructiva | rara | igual |
| Conectar | Escuchar juntos > tarjeta de estado | `ui/menu/PlayerMenu.kt:1406` | acción primaria | ocasional | solo si desconectado o error |
| Desconectar | Escuchar juntos > tarjeta de estado | `ui/menu/PlayerMenu.kt:1416` | destructiva | ocasional | solo si conectado/conectando |
| **Reconectar** *(hardcoded)* | Escuchar juntos > tarjeta de estado | `ui/menu/PlayerMenu.kt:1422` | acción secundaria | rara | igual |
| Copiar enlace | Escuchar juntos > sala | `ui/menu/PlayerMenu.kt:1509` | acción secundaria | ocasional | solo en sala y siendo anfitrión |
| Copiar código | Escuchar juntos > sala | `ui/menu/PlayerMenu.kt:1528` | acción secundaria | ocasional | igual |
| Avatar de usuario conectado → «Administrar usuario» | Escuchar juntos > usuarios | `ui/menu/PlayerMenu.kt:1566-1572` | navegación | rara | `enabled` solo si eres anfitrión y no eres tú |
| Aprobar solicitud | Escuchar juntos > Solicitudes pendientes | `ui/menu/PlayerMenu.kt:1733-1737` | acción primaria | rara | solo anfitrión con solicitudes |
| Rechazar solicitud | Escuchar juntos > Solicitudes pendientes | `ui/menu/PlayerMenu.kt:1743-1747` | destructiva | rara | igual |
| Aprobar sugerencia | Escuchar juntos > Sugerencias pendientes | `ui/menu/PlayerMenu.kt:1819-1823` | acción primaria | rara | solo anfitrión con sugerencias |
| Rechazar sugerencia | Escuchar juntos > Sugerencias pendientes | `ui/menu/PlayerMenu.kt:1829-1833` | destructiva | rara | igual |
| Cancelar | Escuchar juntos > pie (en sala) | `ui/menu/PlayerMenu.kt:1858` | navegación | ocasional | solo en sala |
| **Salir de la sala** | Escuchar juntos > pie (en sala) | `ui/menu/PlayerMenu.kt:1878` | destructiva | ocasional | solo en sala |
| Nombre de usuario *(campo, «Ingresar nombre de usuario»)* | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:1905-1908` | acción primaria | rara | solo fuera de sala |
| Limpiar nombre *(solo icono)* | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:1919-1920` | acción secundaria | rara | solo si el campo no está vacío |
| Código de sala *(campo, «ABC234», contador n/6 desde la fila 601; fila 818: pegar un código de 8 caracteres de Metrolist vacía el campo y muestra «Ese código no es de una sala de Aura…»)* | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:1943-1946` | acción primaria | rara | solo fuera de sala |
| Crear | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:2067` | acción primaria | ocasional | `enabled` solo con nombre de usuario |
| Unirse | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:2104` | acción primaria | ocasional | `enabled` solo con código de 6 caracteres y nombre (filas 601 y 818) |
| Cancelar | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:2114` | navegación | ocasional | solo fuera de sala |
| Esperando la aprobación del anfitrión | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:1986` | informativo | rara | mientras te unes |
| *(mensaje de error de unión)* | Escuchar juntos > alta | `ui/menu/PlayerMenu.kt:2013` | informativo | rara | solo si hay error |

---

# 6. COLA > MENÚ DE CANCIÓN — `QueueMenu`

Se abre con el ⋮ de una fila de la cola (`ui/player/Queue.kt:1376`) y con una pulsación larga en la pestaña Relacionados (`Queue.kt:1649`).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Me gusta / quitar me gusta *(solo icono)* | Cola > menú de canción > cabecera | `ui/menu/QueueMenu.kt:213-241` | conmutador | diaria | siempre |
| Iniciar radio | Cola > menú de canción > rejilla | `ui/menu/QueueMenu.kt:273` | acción primaria | diaria | siempre |
| Añadir a lista de reproducción | Cola > menú de canción > rejilla | `ui/menu/QueueMenu.kt:290` | acción primaria | diaria | siempre |
| Compartir | Cola > menú de canción > rejilla | `ui/menu/QueueMenu.kt:302` | acción secundaria | ocasional | siempre |
| Reproducir a continuación *(«Añadir al inicio de la cola»)* | Cola > menú de canción > grupo 1 | `ui/menu/QueueMenu.kt:326` | acción primaria | diaria | siempre |
| Añadir a la cola *(«Añadir al final de la cola»)* | Cola > menú de canción > grupo 1 | `ui/menu/QueueMenu.kt:344` | acción primaria | diaria | siempre |
| **«Menos de esto»** *(hardcoded)* — «Se recomendará menos parecido a esto» (fila 861) | Cola > menú de canción > grupo 1 | `ui/menu/QueueMenu.kt:363-365` | conmutador (feedback) | ocasional | **solo canciones de YouTube** (mismo criterio que en `SongMenu`); no sale en archivos del teléfono. Mismo efecto y mismo aviso con «Deshacer» que en el menú online (filas 721/803/852). La canción sigue en la cola y sigue con su «me gusta» |
| Eliminar descarga | Cola > menú de canción > grupo 2 | `ui/menu/QueueMenu.kt:375` | destructiva | ocasional | solo si `COMPLETED` |
| Descargando *(pulsar cancela)* | Cola > menú de canción > grupo 2 | `ui/menu/QueueMenu.kt:397` | destructiva | rara | solo si `QUEUED`/`DOWNLOADING` |
| Descargar *(«Hacer disponible para reproducir sin conexión»)* | Cola > menú de canción > grupo 2 | `ui/menu/QueueMenu.kt:417` | acción primaria | diaria | resto |
| Ver artista | Cola > menú de canción > grupo 3 | `ui/menu/QueueMenu.kt:459` | navegación | diaria | solo si hay artistas |
| Ver álbum | Cola > menú de canción > grupo 3 | `ui/menu/QueueMenu.kt:494` | navegación | diaria | solo si se resuelve el álbum |
| Cargar de nuevo | Cola > menú de canción > grupo 4 | `ui/menu/QueueMenu.kt:529` | acción secundaria | rara | siempre; también purga el audio cacheado |
| Detalles | Cola > menú de canción > grupo 4 | `ui/menu/QueueMenu.kt:566` | navegación | ocasional | siempre |
| *(nombre del artista, con miniatura)* | Cola > menú de canción > Ver artista | `ui/menu/QueueMenu.kt:164-204` | navegación | ocasional | solo si hay más de un artista |

---

# 7. LETRAS

## 7.1 Letras > menú ⋯ — `LyricsMenu`

Se abre con el botón `more_horiz` del reproductor **solo cuando las letras están visibles** (`ui/player/Player.kt:1784` diseño nuevo, `:1857` diseño antiguo). **[RETIRADO D-002]**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Editar | Letras > menú ⋯ > rejilla | `ui/menu/LyricsMenu.kt:401` | acción secundaria | rara | siempre |
| Cargar de nuevo | Letras > menú ⋯ > rejilla | `ui/menu/LyricsMenu.kt:415` | acción secundaria | ocasional | siempre |
| Buscar | Letras > menú ⋯ > rejilla | `ui/menu/LyricsMenu.kt:430` | navegación (diálogo) | ocasional | siempre |
| **Traducción de letras con IA** *(fila + interruptor)* | Letras > menú ⋯ > grupo 1 | `ui/menu/LyricsMenu.kt:447` (interruptor `:471-488`) | conmutador | ocasional | **siempre salvo proveedor DeepL sin clave propia** (keyless: Google → SimpMusic → Worker; con clave: el proveedor configurado) |
| Desfase de la letra *(+ valor «±NNN ms»)* | Letras > menú ⋯ > grupo 1 | `ui/menu/LyricsMenu.kt:496` (valor `:509`) | navegación (diálogo) | ocasional | siempre |
| Romanizar la pista actual *(fila + interruptor)* | Letras > menú ⋯ > grupo 1 | `ui/menu/LyricsMenu.kt:519` (interruptor `:535-545`) | conmutador | ocasional | siempre |

### Diálogo de edición de letra

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Campo multilínea *(título = nombre de la canción; guarda como proveedor «Manual»)* | Letras > menú ⋯ > Editar | `ui/menu/LyricsMenu.kt:117-134` | acción primaria | rara | solo si el diálogo está abierto |

### Diálogo «Buscar letra»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Buscar letra *(título)* | Letras > menú ⋯ > Buscar (y, desde P22A, el botón «Buscar letra» de «Letras no encontradas») | `ui/menu/LyricsMenu.kt:177` | informativo | ocasional | siempre en el diálogo |
| Cancelar | Letras > menú ⋯ > Buscar | `ui/menu/LyricsMenu.kt:182` | navegación | ocasional | igual |
| **Buscar en línea** *(abre el navegador con `ACTION_WEB_SEARCH`)* | Letras > menú ⋯ > Buscar | `ui/menu/LyricsMenu.kt:204` | navegación externa | rara | igual |
| Aceptar | Letras > menú ⋯ > Buscar | `ui/menu/LyricsMenu.kt:228` | acción primaria | ocasional | igual; toast «No hay conexión a internet» si no hay red |
| Título *(campo)* | Letras > menú ⋯ > Buscar | `ui/menu/LyricsMenu.kt:232-237` | acción primaria | ocasional | igual |
| Artistas *(campo)* | Letras > menú ⋯ > Buscar | `ui/menu/LyricsMenu.kt:241-246` | acción primaria | ocasional | igual |

### Diálogo de resultados

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Tocar un resultado → aplica esa letra | Letras > resultados | `ui/menu/LyricsMenu.kt:266-278` | acción primaria | ocasional | siempre en el diálogo |
| Proveedor + icono `sync` si está sincronizada | Letras > resultados | `ui/menu/LyricsMenu.kt:302-317` | informativo | ocasional | icono solo si la letra lleva marcas de tiempo |
| Expandir / contraer resultado | Letras > resultados | `ui/menu/LyricsMenu.kt:322-331` | acción secundaria | ocasional | por cada resultado |
| Letras no encontradas | Letras > resultados | `ui/menu/LyricsMenu.kt:349` | informativo | ocasional | si no hay resultados |

## 7.2 Letras > vista

Alcanzable desde el Reproductor, desde Cola > pestaña LETRA y desde el Modo Ambiente.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Traduciendo letras... | Letras > banner | `ui/component/Lyrics.kt:927` | informativo | ocasional | mientras traduce |
| *(mensaje de error de traducción)* | Letras > banner | `ui/component/Lyrics.kt:954` | informativo | rara | si falla |
| Letras traducidas | Letras > banner | `ui/component/Lyrics.kt:981` | informativo | ocasional | si tuvo éxito |
| Letras no encontradas | Letras > cuerpo | `ui/component/Lyrics.kt:1000` | informativo | ocasional | si no hay letra |
| Letras no encontradas + **«Buscar letra»** (P22A, fila 732) — abre el menú de la letra directamente en su diálogo «Buscar letra»; cancelar ese diálogo cierra también el menú | Letras > cuerpo (Reproductor, pantalla de Letra, Cola > Letra, Modo Ambiente) | `ui/player/InlineLyricsView.kt` (rama `LYRICS_NOT_FOUND`) → `ui/menu/LyricsMenu.kt` (`startWithSearch`) | acción primaria | ocasional | si no hay letra y hay canción sonando |
| **«Acerca del artista»** (dueño 2026-12-03, «como Spotify») — tarjeta bajo la última línea de la letra (nunca bajo «Letras no encontradas», que deja sus gestos al reproductor): foto y nombre del artista, oyentes mensuales (los de Spotify de la página del artista; si no, los de YouTube Music) y las 3 primeras líneas de la biografía con su fuente; **tocarla abre la página del artista** (`UI.PLR.INFO_ARTIST`) | Letras > pie (Reproductor, pantalla de Letra, Cola > Letra; no en TV, coche ni Modo Ambiente) | `ui/newui/AuraPlayerInfo.kt` (`AuraLyricsFooter`, `AuraAboutArtistCard`) ← `ui/component/Lyrics.kt` (`footer`), `ui/player/InlineLyricsView.kt` | navegación | diaria | solo artistas con página de YouTube Music (id `UC…`); los oyentes, con «Oyentes mensuales» activado; la biografía, con «Mostrar descripción» activado |
| **«Créditos»** (dueño 2026-12-03) — bajo «Acerca del artista»: intérpretes, composición y letra, producción e ingeniería de Apple Music (la misma fuente y caché que «Información» de la canción) + «Fuente: Apple Music» | Letras > pie (Reproductor, pantalla de Letra, Cola > Letra; no en TV, coche ni Modo Ambiente) | `ui/newui/AuraPlayerInfo.kt` (`AuraSongCreditsCards`) ← `utils/AppleMusicSongCredits.kt` | informativo | diaria | solo si Apple Music tiene la canción y algún crédito |
| **«Sobre el álbum»** (dueño 2026-12-03; pedido como «Sobre esta canción») — notas del editor de Apple Music del álbum de la canción (las páginas de canción de Apple no traen nota propia), plegadas a 4 líneas; **tocar despliega o pliega** (`UI.PLR.INFO_ALBUM_NOTES`) + «Fuente: Apple Music» | Letras > pie (igual que «Créditos») | `ui/newui/AuraPlayerInfo.kt` (`AuraSongCreditsCards`, `AppleAlbumNotes`) | conmutador | diaria | solo si Apple encontró la canción y su álbum tiene notas |
| **«Lyrics from <proveedor>»** *(hardcoded, en inglés)* | Letras > primera fila | `ui/component/Lyrics.kt:1061` | informativo | constante | si hay proveedor y no estás en selección |
| Letra de un archivo **`.lrc`** junto a la canción del móvil (fila 884) — proveedor **«LRC»**; se usa antes que cualquier proveedor en línea y sin conexión, y encabeza la lista de «Buscar» del menú | Letras > cuerpo (y la lista de resultados del menú ⋯) | `lyrics/LyricsHelper.kt` (`localSidecarLyrics`), `lyrics/LocalLrcReader.kt`, `ui/player/InlineLyricsView.kt` (sustituye un «Letras no encontradas» guardado) | informativo | ocasional | solo canciones del móvil con un `<mismo nombre>.lrc`/`.LRC` legible en su carpeta. **En Android 11 o posterior, lo esperable es que solo se lea dentro de una carpeta concedida con el selector del sistema** (una carpeta añadida en Biblioteca ▸ Local ▸ escaneo ▸ carpetas desde la beta14, fila 881, o la carpeta de exportación MP3); el permiso de música no suele dejar ver archivos `.lrc` [NO VERIFICADO en el dispositivo] |
| **«¿Traducir la letra?»** *(hardcoded)* | Letras > diálogo | `ui/component/Lyrics.kt:650-651` | informativo | rara | solo si `AskTranslateLyricsOnOpen` (por defecto OFF), la letra parece inglés, el idioma destino no es inglés y no se ha respondido antes esta sesión |
| **Traducir** *(hardcoded)* | Letras > diálogo | `ui/component/Lyrics.kt:657` | acción primaria | rara | igual |
| **No** *(hardcoded)* | Letras > diálogo | `ui/component/Lyrics.kt:663` | navegación | rara | igual |
| **Volver a sincronizar** *(botón flotante)* | Letras > pie | `ui/component/Lyrics.kt:2090-2103` | acción primaria | diaria | solo si el auto-scroll está desactivado, la letra está sincronizada y no estás en selección |
| Cancelar selección *(icono `close`)* | Letras > pie (selección) | `ui/component/Lyrics.kt:2115-2126` | navegación | ocasional | solo en modo selección |
| Compartir selección *(icono `share`)* | Letras > pie (selección) | `ui/component/Lyrics.kt:2127-2156` | acción primaria | ocasional | `enabled` solo con líneas seleccionadas |
| Toast «Límite máximo de selección» | Letras | `ui/component/Lyrics.kt:749` | informativo | rara | al intentar seleccionar más de 5 líneas |
| Generando imagen / Por favor, espera | Letras > diálogo de progreso | `ui/component/Lyrics.kt:2170` | informativo | rara | mientras genera la imagen |

### Diálogo «Compartir letra»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Compartir letra *(título)* | Letras > Compartir | `ui/component/Lyrics.kt:2193` | informativo | ocasional | siempre en el diálogo |
| Compartir como texto | Letras > Compartir | `ui/component/Lyrics.kt:2233` | acción primaria | ocasional | igual |
| Compartir como imagen | Letras > Compartir | `ui/component/Lyrics.kt:2258` | navegación | ocasional | igual |
| Cancelar | Letras > Compartir | `ui/component/Lyrics.kt:2271` | navegación | ocasional | igual |

### Diálogo «Personalizar colores» (previo a compartir como imagen)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Personalizar colores *(título)* | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2377` | informativo | rara | siempre en el diálogo |
| Estilo de fondo del reproductor *(etiqueta)* | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2385` | informativo | rara | igual |
| **Sólido / Desenfoque / Gradiente** *(chips)* | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2392-2402` | conmutador | rara | igual |
| Vista previa de la tarjeta | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2413-2421` | informativo | rara | igual |
| Color de fondo *(12 círculos, scroll horizontal)* | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2426` / clic `:2434` | conmutador | rara | igual; los primeros salen de la paleta de la portada |
| Color del texto | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2445` / clic `:2453` | conmutador | rara | igual |
| Color del texto secundario | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2464` / clic `:2472` | conmutador | rara | igual |
| Compartir *(genera el PNG y abre el selector)* | Letras > Compartir como imagen | `ui/component/Lyrics.kt:2484-2530` | acción primaria | rara | igual |

---

# 8. DIÁLOGOS AUXILIARES DEL REPRODUCTOR

## 8.1 «Información de la canción» (Detalles)

Abierto desde «Detalles» de cualquiera de los tres menús. **Cada dato se copia al portapapeles al tocarlo.**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Información de la canción *(título)* | Detalles > cabecera | `ui/utils/ShowMediaInfo.kt:105` | informativo | ocasional | siempre |
| Listo *(cierra)* | Detalles > cabecera | `ui/utils/ShowMediaInfo.kt:111` | navegación | ocasional | siempre |
| Portada grande | Detalles | `ui/utils/ShowMediaInfo.kt:128-133` | informativo | ocasional | siempre |
| Título / Artista | Detalles > datos | `ui/utils/ShowMediaInfo.kt:149` / `:154` | informativo + copiar | ocasional | siempre |
| Duración / ID multimedia | Detalles > datos | `ui/utils/ShowMediaInfo.kt:173` / `:178` | informativo + copiar | ocasional | siempre |
| Visitas / Me gustas | Detalles > datos | `ui/utils/ShowMediaInfo.kt:191` / `:197` | informativo + copiar | ocasional | «N/A» si no hay datos |
| No me gustas / Suscriptores | Detalles > datos | `ui/utils/ShowMediaInfo.kt:209` / `:214` | informativo + copiar | ocasional | igual |
| Itag / Intensidad | Detalles > datos | `ui/utils/ShowMediaInfo.kt:226` / `:231` | informativo + copiar | ocasional | igual |
| Tipo de MIME / Tasa de bits | Detalles > datos | `ui/utils/ShowMediaInfo.kt:243` / `:248` | informativo + copiar | ocasional | igual |
| Códecs / Frecuencia | Detalles > datos | `ui/utils/ShowMediaInfo.kt:260` / `:265` | informativo + copiar | ocasional | igual |
| Tamaño del archivo / Volumen | Detalles > datos | `ui/utils/ShowMediaInfo.kt:277` / `:284` | informativo + copiar | ocasional | igual |
| Descripción *(o «No hay descripción disponible»)* | Detalles | `ui/utils/ShowMediaInfo.kt:298` / `:316` | informativo | ocasional | indicador de carga mientras llega |

## 8.2 «Desfase de la letra»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Desfase de la letra *(título)* | Letras > Desfase | `ui/utils/ShowOffsetDialog.kt:86` | informativo | ocasional | siempre |
| Campo numérico ±9999 con sufijo «ms» *(guarda al vuelo)* | Letras > Desfase | `ui/utils/ShowOffsetDialog.kt:98-157` | acción primaria | ocasional | siempre |
| Restablecer a 0 *(contentDescription «Reset», en inglés)* | Letras > Desfase | `ui/utils/ShowOffsetDialog.kt:171-182` | destructiva | ocasional | **solo si el desfase no es 0** |
| −50 ms *(contentDescription «Decrease», en inglés)* | Letras > Desfase | `ui/utils/ShowOffsetDialog.kt:192-202` | acción secundaria | ocasional | siempre; límite −3000 |
| Deslizador −3000…+3000 ms (pasos de 100) | Letras > Desfase | `ui/utils/ShowOffsetDialog.kt:204-214` | acción primaria | ocasional | siempre |
| +50 ms *(contentDescription «Increase», en inglés)* | Letras > Desfase | `ui/utils/ShowOffsetDialog.kt:216-226` | acción secundaria | ocasional | siempre; límite +3000 |

## 8.3 Tono de llamada (recortador + progreso)

Alcanzable desde «Establecer como tono de llamada» de ambos menús (`PlayerMenu.kt:707`, `OldPlayerMenu.kt:689`); los diálogos están montados en `MainActivity.kt:1721` y `:1732`.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Trim Ringtone»** *(hardcoded, en inglés)* | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:94` | informativo | rara | siempre en el diálogo |
| **«Select the part of "…" to use as ringtone»** *(hardcoded, en inglés)* | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:102` | informativo | rara | igual |
| Reproducir / Pausar la previsualización *(contentDescription en inglés)* | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:117-134` | acción primaria | rara | oculto mientras carga |
| Selector de rango inicio/fin | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:156-168` | acción primaria | rara | siempre |
| **«Selected duration: …»** *(hardcoded, en inglés; rojo si supera 40 s)* | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:174` | informativo | rara | siempre |
| **Establecer como tono** *(hardcoded)* | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:188` | acción primaria | rara | siempre |
| **Cancelar** *(hardcoded)* | Tono > recortador | `ui/component/RingtoneTrimmerDialog.kt:196` | navegación | rara | siempre |
| **«Setting Ringtone…» / «Success!» / «Failed»** *(hardcoded, en inglés)* | Tono > progreso | `ui/component/RingtoneProgressDialog.kt:36-38` | informativo | rara | siempre en el diálogo |
| Barra de progreso | Tono > progreso | `ui/component/RingtoneProgressDialog.kt:53-56` | informativo | rara | mientras no termina |
| Conceder permiso *(pide WRITE_SETTINGS)* | Tono > progreso | `ui/component/RingtoneProgressDialog.kt:75` | acción primaria | rara | solo si terminó con éxito y no se aplicó directo |
| **«Open Settings» / «Close»** *(hardcoded, en inglés)* | Tono > progreso | `ui/component/RingtoneProgressDialog.kt:83` | navegación | rara | solo al terminar |
| **Cerrar** *(hardcoded)* | Tono > progreso | `ui/component/RingtoneProgressDialog.kt:91` | navegación | rara | solo al terminar con éxito |

---

# 9. MENÚS DE ELEMENTO (canción, álbum, artista, lista)

Todos estos menús se muestran dentro de **una única hoja modal global**
(`BottomSheetMenu`, montada en `MainActivity.kt:1663`). Se abren de dos formas equivalentes en casi
todas las pantallas: el botón **⋯** de la fila **y** una **pulsación larga** sobre ella.

## 9.1 Canción local — `SongMenu`

Alcanzable desde 24 sitios: Álbum, Artista, Artista > Canciones, Historial, Inicio, Sin conexión,
Estadísticas, Biblioteca > Canciones, Biblioteca > Local, auto-listas (Me gustan / Descargadas / Subidas),
Caché, Lista local, Top, Búsqueda local.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Me gusta *(corazón, solo icono)* | Canción > menú > cabecera | `ui/menu/SongMenu.kt:338` | conmutador | constante | siempre |
| Iniciar radio | Canción > menú > rejilla | `ui/menu/SongMenu.kt:387` | acción primaria | diaria | solo si no eres invitado de Escuchar juntos |
| Añadir a lista de reproducción | Canción > menú > rejilla | `ui/menu/SongMenu.kt:403` | acción primaria | diaria | siempre |
| Compartir | Canción > menú > rejilla | `ui/menu/SongMenu.kt:415` | acción secundaria | ocasional | siempre |
| Sugerir alojar | Canción > menú > grupo 1 | `ui/menu/SongMenu.kt:436` | acción primaria | rara | solo en una sala de Escuchar juntos siendo invitado |
| Editar *(«Editar canción»)* | Canción > menú > grupo 1 | `ui/menu/SongMenu.kt:459-460` | navegación | ocasional | siempre |
| Reproducir a continuación | Canción > menú > grupo 1 | `ui/menu/SongMenu.kt:473-474` | acción primaria | diaria | solo si no eres invitado |
| Añadir a la cola | Canción > menú > grupo 1 | `ui/menu/SongMenu.kt:489-490` | acción primaria | diaria | solo si no eres invitado |
| **«Menos de esto»** *(hardcoded)* — «Se recomendará menos parecido a esto» (fila 861) | Canción > menú > grupo 1 | `ui/menu/SongMenu.kt:692-694` | conmutador (feedback) | ocasional | **solo canciones de YouTube** (id de vídeo de YouTube de 11 caracteres y no archivo del teléfono: `SoftDislikeUndoRule.isYouTubeCatalogueSong`); no sale en canciones locales. Mismo efecto y mismo aviso «Se recomendará menos a X · Deshacer» que en el menú online (filas 721/803/852). La canción NO se quita de «Me gusta», de la biblioteca ni de la lista: Inicio y la radio la recomiendan menos, a ella y a su artista |
| Fijar / Quitar de marcación rápida | Canción > menú > grupo 2 | `ui/menu/SongMenu.kt:516` | conmutador | ocasional | siempre |
| Añadir / Quitar de la biblioteca | Canción > menú > grupo 2 | `ui/menu/SongMenu.kt:552-557` | conmutador | diaria | siempre |
| Eliminar del historial | Canción > menú > grupo 2 | `ui/menu/SongMenu.kt:588` | destructiva | rara | **solo si el menú se abrió desde el Historial** |
| Quitar de la lista de reproducción | Canción > menú > grupo 2 | `ui/menu/SongMenu.kt:607` | destructiva | ocasional | **solo si se abrió desde una lista** |
| Eliminar de la caché | Canción > menú > grupo 2 | `ui/menu/SongMenu.kt:642` | destructiva | rara | **solo si se abrió desde la lista de Caché** |
| Eliminar descarga | Canción > menú > grupo 3 | `ui/menu/SongMenu.kt:670` | destructiva | ocasional | solo si está descargada |
| Descargando *(pulsar cancela)* | Canción > menú > grupo 3 | `ui/menu/SongMenu.kt:691` | destructiva | ocasional | solo mientras descarga |
| Descargar | Canción > menú > grupo 3 | `ui/menu/SongMenu.kt:710-711` | acción primaria | diaria | solo si no está descargada |
| Exportando / Exportado *(`onClick` vacío)* | Canción > menú > grupo 4 | `ui/menu/SongMenu.kt:746` / `:756` | informativo | rara | solo con «Exportar como MP3» activado |
| Exportar | Canción > menú > grupo 4 | `ui/menu/SongMenu.kt:766-767` | acción secundaria | rara | solo con «Exportar como MP3» activado (OFF por defecto) |
| Establecer como tono de llamada | Canción > menú > grupo 5 | `ui/menu/SongMenu.kt:804` | acción secundaria | rara | siempre |
| Ver artista | Canción > menú > grupo 6 | `ui/menu/SongMenu.kt:831-832` | navegación | ocasional | siempre |
| Ver álbum | Canción > menú > grupo 6 | `ui/menu/SongMenu.kt:856-859` | navegación | ocasional | solo si se resuelve el álbum |
| Cargar de nuevo | Canción > menú > grupo 6 | `ui/menu/SongMenu.kt:877-878` | acción secundaria | rara | siempre |
| Detalles | Canción > menú > grupo 6 | `ui/menu/SongMenu.kt:913-914` | informativo | ocasional | siempre |
| Diálogo **Editar canción**: campos Título y Nombre del artista | Canción > menú > Editar | `ui/menu/SongMenu.kt:186-224` | acción primaria | ocasional | al pulsar Editar |
| Diálogo **elegir artista** | Canción > menú > Ver artista | `ui/menu/SongMenu.kt:282-330` | navegación | ocasional | solo con más de un artista |

## 9.2 Canción online — `YouTubeSongMenu`

Idéntico al anterior salvo lo indicado. Alcanzable desde Búsqueda online, Inicio, Charts, Historial,
Artista, Lista online, Explorar, y desde un **enlace compartido** (`MainActivity.kt:1709`).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Me gusta *(corazón)* | Canción online > cabecera | `ui/menu/YouTubeSongMenu.kt:243` | conmutador | constante | siempre |
| Iniciar radio | Canción online > rejilla | `ui/menu/YouTubeSongMenu.kt:300` | acción primaria | diaria | solo si no eres invitado |
| Añadir a lista de reproducción | Canción online > rejilla | `ui/menu/YouTubeSongMenu.kt:316` | acción primaria | diaria | siempre |
| Compartir | Canción online > rejilla | `ui/menu/YouTubeSongMenu.kt:330` | acción secundaria | ocasional | siempre |
| Sugerir alojar | Canción online > grupo 1 | `ui/menu/YouTubeSongMenu.kt:352` | acción primaria | rara | solo como invitado en una sala |
| Reproducir a continuación | Canción online > grupo 1 | `ui/menu/YouTubeSongMenu.kt:376-377` | acción primaria | diaria | solo si no eres invitado |
| Añadir a la cola | Canción online > grupo 1 | `ui/menu/YouTubeSongMenu.kt:392-393` | acción primaria | diaria | solo si no eres invitado |
| **«Menos de esto»** *(hardcoded)* — «Se recomendará menos parecido a esto» | Canción online > grupo 1 | `ui/menu/YouTubeSongMenu.kt:410-411` | conmutador (feedback) | ocasional | siempre; **fila 803:** en vez del toast, aviso «Se recomendará menos a X · Deshacer» (6 s, desde `MainActivity`; sin artista: «Se mostrará menos de esto»; sin «Deshacer» si la canción y el artista ya estaban marcados) que quita solo lo que marcó ese toque; **fila 852:** con el reproductor abierto (también el panel derecho en pantalla ancha y la búsqueda rápida del reproductor), o si ya hay en pantalla un aviso con acción («¿Continuar la cola anterior?», «Cola cerrada · Deshacer»), ya no sale como toast sin botón: el mismo aviso con «Deshacer» aparece abajo del todo, por encima del reproductor y del menú (encima de la barra de navegación), sin apartar ese otro aviso. **Fila 861:** la misma opción, con el mismo aviso y el mismo «Deshacer», está también en el menú de canciones de la biblioteca (`SongMenu`) y en el de cada canción de la cola (`QueueMenu`), solo para canciones de YouTube; sigue sin estar en el menú del reproductor (`AuraPlayerMenu`) |
| Eliminar del historial | Canción online > grupo 2 | `ui/menu/YouTubeSongMenu.kt:442` | destructiva | rara | solo si el ítem trae token de historial |
| Fijar / Quitar de marcación rápida | Canción online > grupo 2 | `ui/menu/YouTubeSongMenu.kt:464` | conmutador | ocasional | siempre |
| Añadir / Quitar de la biblioteca | Canción online > grupo 2 | `ui/menu/YouTubeSongMenu.kt:488-490` | conmutador | diaria | siempre |
| Eliminar descarga / Descargando / Descargar | Canción online > grupo 3 | `ui/menu/YouTubeSongMenu.kt:537` / `:558` / `:577-578` | destructiva / destructiva / primaria | diaria | según estado |
| Exportando / Exportado / Exportar | Canción online > grupo 4 | `ui/menu/YouTubeSongMenu.kt:615` / `:625` / `:635-636` | acción secundaria | rara | solo con «Exportar como MP3» activado |
| Establecer como tono de llamada | Canción online > grupo 5 | `ui/menu/YouTubeSongMenu.kt:673` | acción secundaria | rara | siempre |
| Ver artista | Canción online > grupo 6 | `ui/menu/YouTubeSongMenu.kt:701-702` | navegación | ocasional | solo si hay artistas |
| Ver álbum | Canción online > grupo 6 | `ui/menu/YouTubeSongMenu.kt:727-728` | navegación | ocasional | solo si se resuelve el álbum |
| Detalles | Canción online > grupo 6 | `ui/menu/YouTubeSongMenu.kt:744-745` | informativo | ocasional | siempre |

## 9.3 Álbum local — `AlbumMenu`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Guardar álbum *(corazón; descarga automática si el ajuste lo pide)* | Álbum > menú > cabecera | `ui/menu/AlbumMenu.kt:318` | conmutador | diaria | siempre |
| Reproducir | Álbum > menú > rejilla | `ui/menu/AlbumMenu.kt:372` | acción primaria | diaria | solo si no eres invitado |
| Aleatorio | Álbum > menú > rejilla | `ui/menu/AlbumMenu.kt:395` | acción primaria | diaria | solo si no eres invitado; puede abrir el diálogo de memoria de aleatorio |
| Compartir | Álbum > menú > rejilla | `ui/menu/AlbumMenu.kt:408` | acción secundaria | ocasional | siempre |
| Reproducir a continuación | Álbum > menú > grupo 1 | `ui/menu/AlbumMenu.kt:429-430` | acción primaria | diaria | solo si no eres invitado |
| Añadir a la cola | Álbum > menú > grupo 1 | `ui/menu/AlbumMenu.kt:445-446` | acción primaria | diaria | solo si no eres invitado |
| Añadir a lista de reproducción | Álbum > menú > grupo 1 | `ui/menu/AlbumMenu.kt:460-461` | acción primaria | diaria | siempre |
| Fijar / Quitar de marcación rápida | Álbum > menú > grupo 1 | `ui/menu/AlbumMenu.kt:475` | conmutador | ocasional | siempre |
| Eliminar descarga / Descargando / Descargar | Álbum > menú > grupo 2 | `ui/menu/AlbumMenu.kt:519` / `:542` / `:563-564` | destructiva / destructiva / primaria | diaria | según estado |
| Ver artista | Álbum > menú > grupo 3 | `ui/menu/AlbumMenu.kt:600-601` | navegación | ocasional | siempre |
| Cargar de nuevo | Álbum > menú > grupo 3 | `ui/menu/AlbumMenu.kt:622-623` | acción secundaria | rara | siempre |

*(La rejilla superior pasa de 3 a 1 columna si eres invitado de Escuchar juntos, `ui/menu/AlbumMenu.kt:421`.)*

## 9.4 Álbum online — `YouTubeAlbumMenu`

Igual que el anterior, más: **No recomendar** («Ocultar este álbum de tus recomendaciones»,
`ui/menu/YouTubeAlbumMenu.kt:412-413`, destructiva, rara) y **Ver álbum** (`:557-558`).
Guardar `:251`, Reproducir `:298`, Aleatorio `:317`, Compartir `:349`, Reproducir a continuación `:375-376`,
Añadir a la cola `:394-395`, Añadir a lista `:428-429`, Fijar `:443`,
descarga `:477`/`:500`/`:521-522`, Ver artista `:580-581` (solo si el álbum trae artistas).

## 9.5 Artista local — `ArtistMenu`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Reproducir | Artista > menú | `ui/menu/ArtistMenu.kt:148` | acción primaria | diaria | solo si no eres invitado **y** el artista tiene canciones |
| Aleatorio | Artista > menú | `ui/menu/ArtistMenu.kt:179` | acción primaria | diaria | igual; puede abrir el diálogo de memoria de aleatorio |
| Fijar / Quitar de marcación rápida | Artista > menú | `ui/menu/ArtistMenu.kt:196` | conmutador | ocasional | siempre |
| Compartir | Artista > menú | `ui/menu/ArtistMenu.kt:229` | acción secundaria | ocasional | **solo si es artista de YouTube** |
| Suscribirme / Suscrito | Artista > menú | `ui/menu/ArtistMenu.kt:256` | conmutador | ocasional | siempre |

## 9.6 Artista online — `YouTubeArtistMenu`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Iniciar radio | Artista online > menú | `ui/menu/YouTubeArtistMenu.kt:98` | acción primaria | diaria | solo si no eres invitado y el artista trae endpoint de radio |
| Fijar / Quitar de marcación rápida | Artista online > menú | `ui/menu/YouTubeArtistMenu.kt:118` | conmutador | ocasional | siempre |
| Compartir | Artista online > menú | `ui/menu/YouTubeArtistMenu.kt:142` | acción secundaria | ocasional | siempre |
| Suscribirme / Suscrito | Artista online > menú | `ui/menu/YouTubeArtistMenu.kt:165` | conmutador | ocasional | siempre |
| No recomendar | Artista online > menú | `ui/menu/YouTubeArtistMenu.kt:198-199` | destructiva | rara | siempre |

## 9.7 Lista local — `PlaylistMenu`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Guardar lista *(corazón)* | Lista > menú > cabecera | `ui/menu/PlaylistMenu.kt:421` | conmutador | ocasional | **solo si la lista NO es editable** (listas ajenas o suscritas) |
| Reproducir | Lista > menú > rejilla | `ui/menu/PlaylistMenu.kt:469` | acción primaria | diaria | solo si no eres invitado |
| Aleatorio | Lista > menú > rejilla | `ui/menu/PlaylistMenu.kt:491` | acción primaria | constante | igual; puede abrir el diálogo de memoria de aleatorio |
| Compartir | Lista > menú > rejilla | `ui/menu/PlaylistMenu.kt:504` | acción secundaria | ocasional | siempre |
| **«Exportar playlist»** *(hardcoded)* — «Guardar las canciones en un archivo» (JSON) | Lista > menú > grupo 1 | `ui/menu/PlaylistMenu.kt:526-527` | acción secundaria | rara | siempre |
| **«Exportar CSV»** *(hardcoded)* — «Título y artistas (para hojas de cálculo)» | Lista > menú > grupo 1 | `ui/menu/PlaylistMenu.kt:542-543` | acción secundaria | rara | siempre |
| Iniciar radio | Lista > menú > grupo 1 | `ui/menu/PlaylistMenu.kt:560-561` | acción primaria | ocasional | solo si no eres invitado **y** la lista está sincronizada |
| Sincronizar ahora | Lista > menú > grupo 1 | `ui/menu/PlaylistMenu.kt:589-590` | acción secundaria | ocasional | igual; sin sesión muestra «Inicia sesión con tu cuenta de Google» |
| Reproducir a continuación | Lista > menú > grupo 1 | `ui/menu/PlaylistMenu.kt:633-634` | acción primaria | diaria | solo si no eres invitado |
| Añadir a la cola | Lista > menú > grupo 1 | `ui/menu/PlaylistMenu.kt:653-654` | acción primaria | diaria | solo si no eres invitado |
| Editar *(«Cambiar el título o el artista»)* | Lista > menú > grupo 2 | `ui/menu/PlaylistMenu.kt:680-681` | navegación | ocasional | solo si la lista es editable, no es auto-lista y no eres invitado |
| Fijar / Quitar de marcación rápida | Lista > menú > grupo 2 | `ui/menu/PlaylistMenu.kt:698` | conmutador | ocasional | siempre |
| Eliminar descarga / Descargando / Descargar | Lista > menú > grupo 2 | `ui/menu/PlaylistMenu.kt:734` / `:750` / `:764-765` | destructiva / destructiva / primaria | diaria | según estado |
| **Eliminar** *(«Eliminar este elemento de forma permanente»)* | Lista > menú > grupo 2 | `ui/menu/PlaylistMenu.kt:796-797` | destructiva | ocasional | solo si no es auto-lista y no eres invitado |
| Diálogo **Editar lista**: campo + Aceptar/Cancelar | Lista > menú > Editar | `ui/menu/PlaylistMenu.kt:235-260` | acción primaria | ocasional | al pulsar Editar |
| Diálogo **Eliminar descarga**: Cancelar / Aceptar | Lista > menú | `ui/menu/PlaylistMenu.kt:266-305` | destructiva | ocasional | al pulsar Eliminar descarga |
| Diálogo **Eliminar lista**: **«Eliminar también de YouTube»** / **«Solo eliminar de la app»** / Cancelar / Aceptar | Lista > menú > Eliminar | `ui/menu/PlaylistMenu.kt:311-415` (`:386`, `:392`, `:402`, `:410`) | destructiva | ocasional | las dos primeras solo si la lista está sincronizada |

## 9.8 Lista online — `YouTubePlaylistMenu`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Guardar lista *(corazón)* | Lista online > cabecera | `ui/menu/YouTubePlaylistMenu.kt:150` | conmutador | diaria | solo si no es «Me gusta» y no es editable |
| Reproducir | Lista online > rejilla | `ui/menu/YouTubePlaylistMenu.kt:363` | acción primaria | diaria | solo si no eres invitado y hay endpoint |
| Aleatorio | Lista online > rejilla | `ui/menu/YouTubePlaylistMenu.kt:382` | acción primaria | diaria | igual |
| Iniciar radio | Lista online > rejilla | `ui/menu/YouTubePlaylistMenu.kt:401` | acción primaria | ocasional | igual |
| No recomendar | Lista online > grupo 1 | `ui/menu/YouTubePlaylistMenu.kt:419-420` | destructiva | rara | siempre |
| Reproducir a continuación | Lista online > grupo 1 | `ui/menu/YouTubePlaylistMenu.kt:436-437` | acción primaria | diaria | solo si no eres invitado |
| Añadir a la cola | Lista online > grupo 1 | `ui/menu/YouTubePlaylistMenu.kt:469-470` | acción primaria | diaria | solo si no eres invitado |
| Añadir a lista de reproducción | Lista online > grupo 1 | `ui/menu/YouTubePlaylistMenu.kt:498-499` | acción primaria | diaria | siempre |
| Fijar / Quitar de marcación rápida | Lista online > grupo 1 | `ui/menu/YouTubePlaylistMenu.kt:513` | conmutador | ocasional | siempre |
| Eliminar descarga / Descargando / Descargar | Lista online > grupo 2 | `ui/menu/YouTubePlaylistMenu.kt:549` / `:565` / `:579-580` | destructiva / destructiva / primaria | diaria | solo si la lista trae canciones |
| Compartir | Lista online > grupo 2 | `ui/menu/YouTubePlaylistMenu.kt:609-610` | acción secundaria | ocasional | siempre |
| Seleccionar todo | Lista online > grupo 2 | `ui/menu/YouTubePlaylistMenu.kt:631` | acción secundaria | — | ⚠️ **MUERTO — ver §23** |

## 9.9 Menús ⋯ de la cabecera de las pantallas de lista

### Lista local (`LocalPlaylistMenu`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Editar | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:95-96` | navegación | ocasional | siempre |
| **Editar con IA** *(«Describe un cambio y revísalo antes de aplicarlo»)* | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:113-114` | acción primaria | rara | solo con IA activada, lista editable y **puramente local** (no sincronizada) |
| Sincronizar | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:133-134` | acción secundaria | ocasional | solo si es lista de YouTube |
| Añadir a la cola | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:152-153` | acción primaria | diaria | solo si no eres invitado |
| Eliminar descarga / Descargando / Descargar | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:47-48` / `:61-62` / `:75-76` | destructiva / destructiva / primaria | diaria | según estado |
| Compartir | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:172-173` | acción secundaria | ocasional | siempre |
| **Eliminar** | Lista local > ⋯ | `ui/menu/PlaylistScreenMenus.kt:200-201` | destructiva | ocasional | siempre |

### Auto-listas (`AutoPlaylistMenu`) — Me gustan / Descargadas / Subidas

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Sincronizar *(«Traer los últimos cambios de tu cuenta de Google», hardcoded)* | Auto-lista > ⋯ | `ui/menu/PlaylistScreenMenus.kt:280-281` | acción secundaria | ocasional | solo en Me gustan / Subidas |
| Añadir a la cola | Auto-lista > ⋯ | `ui/menu/PlaylistScreenMenus.kt:296-297` | acción primaria | diaria | solo si no eres invitado |
| Eliminar descarga / Descargando / Descargar | Auto-lista > ⋯ | `ui/menu/PlaylistScreenMenus.kt:233` / `:247` / `:261` | destructiva / destructiva / primaria | diaria | según estado |

### Top N (`TopPlaylistMenu`) y Caché (`CachePlaylistMenu`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Añadir a la cola | Top > ⋯ | `ui/menu/PlaylistScreenMenus.kt:375-376` | acción primaria | diaria | solo si no eres invitado |
| Eliminar descarga / Descargando / Descargar | Top > ⋯ | `ui/menu/PlaylistScreenMenus.kt:328` / `:342` / `:356` | destructiva / destructiva / primaria | diaria | según estado |
| Añadir a la cola | Caché > ⋯ | `ui/menu/PlaylistScreenMenus.kt:454-455` | acción primaria | diaria | solo si no eres invitado |
| Descargar | Caché > ⋯ | `ui/menu/PlaylistScreenMenus.kt:435` | acción primaria | ocasional | en la práctica es la **única** opción de descarga que aparece aquí (ver §23) |

## 9.10 Menús de selección múltiple

### Canciones locales (`SelectionSongMenu`) — Álbum, Auto-lista, Caché, Lista local, Top

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Reproducir | Selección > rejilla | `ui/menu/SelectionSongsMenu.kt:210` | acción primaria | ocasional | solo si no eres invitado |
| Aleatorio | Selección > rejilla | `ui/menu/SelectionSongsMenu.kt:231` | acción primaria | ocasional | igual |
| Añadir a lista de reproducción | Selección > rejilla | `ui/menu/SelectionSongsMenu.kt:252` | acción primaria | ocasional | siempre |
| Reproducir a continuación | Selección > grupo 1 | `ui/menu/SelectionSongsMenu.kt:267-268` | acción primaria | ocasional | solo si no eres invitado |
| Aleatorio *(duplicado de la rejilla; descripción equivocada)* | Selección > grupo 1 | `ui/menu/SelectionSongsMenu.kt:284-285` | acción primaria | ocasional | igual |
| Añadir a la cola | Selección > grupo 1 | `ui/menu/SelectionSongsMenu.kt:306-307` | acción primaria | ocasional | igual |
| Añadir a lista de reproducción *(duplicado de la rejilla)* | Selección > grupo 1 | `ui/menu/SelectionSongsMenu.kt:324-325` | acción primaria | ocasional | siempre |
| Añadir / Quitar de la biblioteca | Selección > grupo 1 | `ui/menu/SelectionSongsMenu.kt:341-343` | conmutador | ocasional | siempre |
| Eliminar descarga / Descargando / Descargar | Selección > grupo 2 | `ui/menu/SelectionSongsMenu.kt:400` / `:416` / `:430` | destructiva / destructiva / primaria | ocasional | según estado |
| Me gusta a todo / No me gusta a todo | Selección > grupo 2 | `ui/menu/SelectionSongsMenu.kt:461-463` | conmutador | ocasional | siempre |
| **Eliminar** | Selección > grupo 2 | `ui/menu/SelectionSongsMenu.kt:492` | destructiva | ocasional | **solo si se abrió desde una lista de reproducción** |

### Cola e Historial (`SelectionMediaMetadataMenu`) — sin rejilla superior

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Eliminar** | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:653` | destructiva | ocasional | solo desde la Cola y si no eres invitado |
| Reproducir | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:679` | acción primaria | ocasional | solo si no eres invitado |
| Aleatorio | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:700` | acción primaria | ocasional | igual |
| Reproducir a continuación | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:722` | acción primaria | ocasional | igual |
| Añadir a la cola | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:738` | acción primaria | ocasional | igual |
| Añadir a lista de reproducción | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:756` | acción primaria | ocasional | siempre |
| Me gusta a todo | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:781` | conmutador | ocasional | siempre — ⚠️ el texto nunca cambia a «No me gusta a todo» aunque el icono sí |
| Eliminar descarga / Descargando / Descargar | Selección (Cola/Historial) | `ui/menu/SelectionSongsMenu.kt:824` / `:845` / `:859` | destructiva / destructiva / primaria | ocasional | según estado |

### Canciones online (`YouTubeSelectionSongMenu`) — solo Lista online

Reproducir `:220`, Aleatorio `:234`, Reproducir a continuación `:248`, Añadir a la cola `:257`,
Añadir a lista `:266`, Añadir/Quitar de la biblioteca `:274-276`,
descarga `:325`/`:341`/`:355`, Me gusta a todo / No me gusta a todo `:386-388`
(todos en `ui/menu/YouTubeSelectionSongMenu.kt`; los de cola requieren no ser invitado).

## 9.11 Diálogos de listas

### «Añadir a lista de reproducción» (`AddToPlaylistDialog`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Crear lista de reproducción** | Añadir a lista > primera fila | `ui/menu/AddToPlaylistDialog.kt:133` | acción primaria | ocasional | siempre |
| **Buscar** *(campo)* | Añadir a lista | `ui/menu/AddToPlaylistDialog.kt:156` | acción secundaria | diaria | solo si hay listas |
| Limpiar búsqueda ✕ | Añadir a lista | `ui/menu/AddToPlaylistDialog.kt:170` | acción secundaria | ocasional | solo con texto escrito |
| Ordenar: **Fecha añadida / Nombre / Número de canciones / Fecha de actualización** + invertir ↑↓ | Añadir a lista > cabecera | `ui/menu/AddToPlaylistDialog.kt:202-212` | conmutador | ocasional | solo si hay listas |
| Fila de lista *(pulsable)* | Añadir a lista > cuerpo | `ui/menu/AddToPlaylistDialog.kt:234-257` | acción primaria | diaria | siempre |
| Diálogo **Duplicados**: **Saltar duplicados** / **Añadir de todas formas** / Cancelar | Añadir a lista > Duplicados | `ui/menu/AddToPlaylistDialog.kt:299` / `:322` / `:330` | acción primaria | ocasional | solo si la lista ya contiene esas canciones |

### «Añadir a lista» versión online (`AddToPlaylistDialogOnline`)

Mismos controles (`ui/menu/AddToPlaylistDialogOnline.kt:133-297`) más una fila final
**«Canciones que te gustan»** (`:362`, marca «me gusta» en vez de añadir a una lista) y una nota sobre
listas sincronizadas (`:377`). Se usa desde la selección múltiple online y desde la importación de Spotify.

### «Crear lista de reproducción» (`CreatePlaylistDialog`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Crear lista de reproducción *(campo + Aceptar/Cancelar)* | Crear lista | `ui/component/CreatePlaylistDialog.kt:75` | acción primaria | diaria | siempre |
| **Sincronizar lista de reproducción** *(interruptor)* — «Esto NO se puede cambiar más tarde» | Crear lista | `ui/component/CreatePlaylistDialog.kt:123-135` | conmutador | ocasional | **solo si la sincronización global con tu cuenta de Google está DESACTIVADA**; con ella activa el interruptor no sale y la lista se sube en silencio |

### «Lista AI» (`AiPlaylistDialog`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Lista AI *(título)* | Lista AI | `ui/component/AiPlaylistDialog.kt:104` | informativo | ocasional | siempre |
| «Describe tu playlist (ej. rock para correr de noche)» *(campo)* | Lista AI | `ui/component/AiPlaylistDialog.kt:110` | acción primaria | ocasional | deshabilitado mientras genera |
| Número de canciones: **10 / 20 / 30 / 50** *(chips)* | Lista AI | `ui/component/AiPlaylistDialog.kt:118-129` | conmutador | ocasional | igual |
| «Consultando a la IA…» / «Buscando canciones %1$d/%2$d…» | Lista AI | `ui/component/AiPlaylistDialog.kt:135` / `:140` | informativo | ocasional | mientras genera |
| **Abrir Ajustes de IA** | Lista AI | `ui/component/AiPlaylistDialog.kt:155` | navegación | rara | solo con error de servicio o proveedor no compatible |
| **Generar** | Lista AI | `ui/component/AiPlaylistDialog.kt:171` | acción primaria | ocasional | habilitado con texto y sin generación en curso |
| Cancelar | Lista AI | `ui/component/AiPlaylistDialog.kt:179` | acción secundaria | ocasional | deshabilitado mientras genera |

### Portada personalizada (`CustomThumbnailMenu`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Elija de la biblioteca | Lista local > lápiz de la portada | `ui/menu/CustomThumbnailMenu.kt:40` | acción primaria | rara | **solo si la lista es editable Y ya tiene portada personalizada**; si no, el lápiz abre el selector directamente |
| Eliminar imagen personalizada | Lista local > lápiz de la portada | `ui/menu/CustomThumbnailMenu.kt:57` | destructiva | rara | igual |

### Importación CSV (`CsvColumnMappingDialog`) — desde Ajustes > Copia de seguridad

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Mapear columnas CSV *(título)* | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:70` | informativo | rara | siempre |
| **«Preview»** *(hardcoded, en inglés)* | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:86` | informativo | rara | solo con filas de muestra |
| La primera fila es el encabezado *(casilla)* | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:140-145` | conmutador | rara | siempre |
| Columna de nombre del artista / de título / de URL de YouTube (opcional) | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:153` / `:160` / `:167` | conmutador | rara | siempre |
| **Ninguno** *(dentro del selector de URL)* | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:234`/`:241` | conmutador | rara | solo en el selector de URL |
| **Col %d** *(un botón por columna detectada)* | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:253`/`:263` | conmutador | rara | una por columna |
| Cancelar / **Continuar** | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:182` / `:197` | secundaria / primaria | rara | siempre |
| Diálogo de progreso «Importar CSV» + % + «Recientemente convertidos» | Importar CSV | `ui/menu/CsvColumnMappingDialog.kt:295-324` | informativo | rara | ⚠️ **no se puede cerrar manualmente** (sin botones, sin descarte) |

## 9.12 Controles que aportan las filas y tarjetas compartidas (`Items.kt`)

Estas piezas se reutilizan en TODAS las listas de la app. Si el rediseño cambia `Items.kt`, cambia
la app entera de golpe.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Ranura del botón **⋯** (`trailingContent`) | Todas las filas | `ui/component/Items.kt:146, 453, 609, 706, 858, 1023, 1077` | acción secundaria | constante | siempre |
| Toque en la portada de la fila (`onThumbnailClick`) | «Añadir música» | `ui/component/Items.kt:487` / `:1133` | acción secundaria | ocasional | **solo lo usa la hoja «Añadir música»**, donde alterna la previsualización |
| **Deslizar fila a la derecha → «Reproducir a continuación»** *(+ toast)* | Todas las listas de canciones | `ui/component/Items.kt:1732-1736` | acción primaria | ocasional | **solo si «Deslizar canción» está ON (OFF por defecto)** |
| **Deslizar fila a la izquierda → «Añadir a la cola»** *(+ toast)* | Todas las listas de canciones | `ui/component/Items.kt:1738-1742` | acción primaria | ocasional | igual |
| (Interfaz nueva) Los mismos dos deslizamientos en las filas Aura (`AuraSwipeSongBox`): derecha = «Reproducir a continuación», izquierda = «Añadir a la cola» — mientras se desliza, una píldora centrada sobre la fila dice la acción con **icono y texto** («Reproducir a continuación» / «Añadir a la cola», fila 806, decisión H1) — umbral **100 dp** desde la fila 773 (antes 300 px: la distancia cambiaba con la densidad de la pantalla) | Listas de canciones de la interfaz nueva | `ui/newui/AuraContent.kt` (`AuraSwipeSongBox`) | acción primaria | ocasional | igual («Deslizar canción», OFF por defecto) |
| (Interfaz nueva) Deslizar fila en listas de biblioteca (`AuraLibrarySwipeActionsBox`): derecha = **«Me gusta» / «Quitar me gusta»** según la canción, izquierda = **«Añadir a lista de reproducción»** — mientras se desliza, la misma píldora con **icono y texto** de la acción (fila 806, decisión H1; antes solo icono); vibra al cruzar cada umbral (200 px) | Álbum, Lista online, Lista local, Artista ▸ canciones, colecciones (`AuraCollectionScreens`) | `ui/newui/AuraContent.kt` (`AuraLibrarySwipeActionsBox`, `AuraSwipeActionLabel`) | acción primaria | ocasional | siempre que la pantalla lo active |
| Botón ▶ sobre la portada del álbum | Rejilla de álbumes | `ui/component/Items.kt:807-819` (def. `:1679-1706`) | acción primaria | diaria | solo si el álbum no está sonando |
| Botón ▶ sobre la portada del álbum online | Rejilla online | `ui/component/Items.kt:1243-1261` | acción primaria | diaria | solo si es álbum y no está sonando |
| Botón ▶ **decorativo** (sin acción) | Tarjetas de canción y de miniatura local | `ui/component/Items.kt:584`, `:1238`, `:1485-1508`, `:1510-1533` | informativo | constante | ⚠️ no es pulsable; el toque lo captura la tarjeta |
| Botón lápiz sobre la portada | Lista local | `ui/component/Items.kt:1646-1676` | acción secundaria | rara | solo en la portada de una lista editable |
| Insignia **LOSSLESS** *(hardcoded)* | Fila de canción | `ui/component/Items.kt:405` | informativo | ocasional | solo si el códec es FLAC |
| Insignia **320KBPS** *(hardcoded)* | Fila de canción | `ui/component/Items.kt:419` | informativo | ocasional | solo si es AAC ≥ 320 kbps |
| Insignias: corazón, explícito (E), en biblioteca, descarga/spinner, sin conexión | Todas las filas | `ui/component/Items.kt:434-445`, `:188`, `:1815-1858` | informativo | constante | según estado |
| **Check «Ya reproducida en aleatorio»** *(hardcoded)* + fila atenuada al 50 % | Fila de canción | `ui/component/Items.kt:496-503`, alpha `:507` | informativo | diaria | solo con el Aleatorio Mejorado y si no es la canción activa |
| Check de selección sobre la portada | Todas las filas | `ui/component/Items.kt:1409-1423` | informativo | ocasional | solo en modo selección |
| «%d canción / %d canciones» | Artista, Álbum, Lista | `ui/component/Items.kt:612, 644, 711, 866-876, 959-969` | informativo | constante | siempre |
| Placeholder de portada de auto-lista: Canciones que me gustan / Descargado / En caché / Subidas | Listas | `ui/component/Items.kt:887-892`, `:989-994` | informativo | ocasional | según la auto-lista |

---

# 10. INICIO

Ruta `home`. Todas las secciones son **condicionales**: cada una aparece solo si su fuente de datos trae
algo. Una captura de pantalla nunca muestra más de la mitad.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Chips de estado de ánimo de YouTube *(texto dinámico)* | Inicio > fila de chips | `ui/screens/HomeScreen.kt:1094-1100` | conmutador | diaria | solo si YouTube devuelve chips |
| **Tus podcasts** *(cabecera)* | Inicio > podcasts fijados | `ui/screens/HomeScreen.kt:1107` | informativo | diaria | solo con podcasts fijados |
| **Descubrimiento semanal** *(cabecera «Nueva cada lunes», abre la lista; sin «Reproducir todo» propio: lo tiene la lista)* — NUEVO 2026-12-03 | Inicio (Aura) > junto a «Recomendado para ti (IA)» | `ui/newui/AuraHomeScreen.kt:1377-1413` | navegación + acción primaria | semanal | ajuste ON y la lista existe; regla «ya mostrado» de Inicio (oculto con < 3) |
| Tarjeta de «Descubrimiento semanal» → reproduce la lista desde esa canción; pulsación larga → menú | Inicio (Aura) > Descubrimiento semanal | `ui/newui/AuraHomeScreen.kt:1392-1408` | acción primaria | semanal | igual |
| Estante «Descubrimiento semanal» + «Ver todo» | Inicio de la TV | `ui/tv/TvHomeScreen.kt:508-513` | navegación + acción primaria | semanal | igual |
| **Estante de la época del año** *(cabecera según la época: «Para esta Navidad», «Para recibir el Año Nuevo», «Para San Valentín», «Para Semana Santa», «Para el Día de las Madres», «Música para el verano / el otoño / el invierno / la primavera»; sin «Reproducir todo»)* — NUEVO 2026-12-08, orden del dueño | Inicio (Aura) > justo después de «Tus mixes» y antes de «Descubre» | `ui/newui/AuraHomeScreen.kt:1190-1209` · datos `viewmodels/SeasonalHomeViewModel.kt` · calendario y regla `reco/SeasonalShelf.kt` | acción primaria | diaria | listas de YouTube Music de la época, cristianas, seculares o las dos según los últimos 30 días de escucha (más de la mitad cristiana → cristianas; menos de una quinta parte → seculares; entre medias → las dos). Se pide una vez al día (después guarda la respuesta del día); no en Modo Rendimiento ni sin conexión; regla «ya mostrado» de Inicio (oculto con < 3) |
| Tarjeta de lista del estante de la época → **empieza a sonar al momento**; pulsación larga → menú de la lista de siempre | Inicio (Aura) > estante de la época | `ui/newui/AuraHomeScreen.kt` (`playSeasonalList`, `auraPlaySeasonalList`) | acción primaria | diaria | igual |
| Estante de la época del año (OK → suena la lista; pulsación larga → menú) | Inicio de la TV, después de «Tus mixes» | `ui/tv/TvHomeScreen.kt:552-554` (`TV_SEASONAL_KEY`) | acción primaria | diaria | igual |
| Lista «Descubrimiento semanal» (solo lectura, id fijo `AURA_WEEKLY`) | Biblioteca > listas | `reco/WeeklyDiscoveryWorker.kt` (marcada en la biblioteca al crearla; `showInLibrary` la quita al apagar el ajuste y la devuelve al encenderlo) | navegación | semanal | ajuste ON y al menos una semana generada |
| Tarjeta de podcast fijado → `podcasts?feedUrl=` | Inicio > podcasts fijados | `ui/screens/HomeScreen.kt:1121-1123` | navegación | diaria | igual |
| **Reproducido recientemente** *(cabecera)* | Inicio > recientes | `ui/screens/HomeScreen.kt:1149` | informativo | constante | solo si hay recientes. **2026-12-02 (Aura): ya no es un estante, solo el último respaldo del héroe — ver el anexo de esa fecha** |
| **Reproducir todo** | Inicio > recientes | `ui/screens/HomeScreen.kt:1152-1159` | acción primaria | diaria | igual |
| Portada reciente → reproducir / pausar | Inicio > recientes | `ui/screens/HomeScreen.kt:1180-1184` | acción primaria | diaria | igual |
| Portada reciente *(pulsación larga)* → menú de canción | Inicio > recientes | `ui/screens/HomeScreen.kt:1185-1194` | acción secundaria | ocasional | igual |
| **Marcación rápida** *(cabecera)* | Inicio > marcación rápida | `ui/screens/HomeScreen.kt:1247` | informativo | diaria | **solo si el ajuste está ON (por defecto OFF)** y hay elementos. **2026-12-02 (Aura): las listas fijadas son baldosas del Acceso rápido (con su pulsación larga) — ver el anexo de esa fecha** |
| Baldosa de marcación rápida → reproducir / abrir álbum, artista o lista | Inicio > marcación rápida | `ui/screens/HomeScreen.kt:1341-1354` | acción primaria | diaria | igual |
| Baldosa *(pulsación larga)* → menú según el tipo | Inicio > marcación rápida | `ui/screens/HomeScreen.kt:1355-1381` | acción secundaria | ocasional | igual |
| Insignia de fijado | Inicio > marcación rápida | `ui/component/SpeedDialGridItem.kt:59-69` | informativo | constante | solo si está fijado |
| **Botón «aleatorio» de 5 puntos** | Inicio > marcación rápida, última celda de la pág. 1 | `ui/screens/HomeScreen.kt:1297-1321` | acción primaria | ocasional | solo en la primera página; **pulsarlo mientras carga lo cancela** |
| **Acceso rápido** *(4 baldosas bajo el saludo: Canciones que me gustan · Descargado · Mi top · Aleatorio)* | Inicio (interfaz nueva), justo DEBAJO de Pedir música y antes de los chips (2026-10-19, sexta ronda: baldosas verticales de alto fijo, 2×2 en móvil y una fila de cuatro en pantalla ancha) | `ui/newui/AuraHomeLayout.kt` `AuraQuickAccess` | navegación (`auto_playlist/liked`, `auto_playlist/downloaded`, `top_playlist/<n>`) | diaria | siempre en línea; 2 columnas en móvil, 1 fila de 4 en ventana ancha. **2026-10-19:** el «aleatorio» ya no existía en la interfaz nueva y vuelve aquí. **Sin redundancias:** «Historial» NO se repite aquí (sigue en las acciones de la cabecera) y su lugar lo ocupa «Mi top»; los estantes de Inicio no repiten lo que ya muestra el carrusel «Para ti» (recientes, favoritas olvidadas, mix de género) y la lista IA no sale dos veces si es el carrusel. **Fila 855 (2026-11-25):** el número de «Descargado · N canciones» cuenta las mismas filas que la lista que abre (`song.isDownloaded`, sin los vídeos si «Ocultar vídeos» está activo), no el índice de descargas de Media3, que sumaba la descarga de vídeo aparte (`<id>::video`) y registros que la biblioteca ya no lista (prueba 18 del dueño: 21 en Inicio, 20 en la lista) |
| **Pedir música** *(tarjeta de entrada: abre la hoja con el campo, el micrófono y las sugerencias; spinner mientras busca)* | Inicio, encima del Acceso rápido (solo en línea) | `ui/newui/AuraMusicRequest.kt` `AuraMusicRequestCard` → `AuraHomeLayout.kt` `AuraHomeInviteCard` | acción primaria | diaria | 2026-10-19: mismo material que las baldosas (relleno, borde, esquinas, cuadro de icono con el degradado del botón de play) con el borde del acento; conserva todas sus acciones |
| **«Tu AAAA en Aura ya está listo»** *(tarjeta, NUEVO 2026-11-27, fila 910)* → `wrapped/AAAA` + **✕ «Ocultar esta tarjeta»** | Inicio (interfaz Aura) > bajo el Acceso rápido, antes de los chips | `ui/newui/AuraWrappedScreen.kt` (`AuraWrappedHomeCard`) en `AuraHomeScreen.kt` | navegación / descartar | rara | solo en diciembre y los 7 primeros días de enero, si ese año tiene al menos 10 reproducciones y 30 minutos (la misma regla que la pantalla: nunca abre «Aún no hay suficiente música») y el usuario no la ocultó ese año (vuelve el diciembre siguiente); no en el modo sin conexión (Inicio se sustituye entero, 10.1), donde el resumen sigue en Estadísticas |
| **Botón «aleatorio»** *(baldosa «Aleatorio / Algo de tu gusto»)* | Inicio > Acceso rápido | `ui/newui/AuraHomeLayout.kt` + `AuraHomeScreen.kt` (`onSurprise`) | acción primaria | ocasional | misma elección que el botón de 5 puntos (`HomeViewModel.getRandomItem`); **pulsarlo mientras carga lo cancela** |
| Saludo con el nombre de la cuenta *(«BUENAS TARDES, ROBERTO»)* | Cabecera de Inicio | `ui/newui/AuraHomeScreen.kt` `auraGreetingFor` | informativo | constante | solo con cuenta con nombre; invitado, vacío o un correo mantienen el saludo sin nombre |
| Filas de canción en dos columnas | Inicio > secciones de canciones, favoritas olvidadas, recomendado IA | `ui/newui/AuraHomeLayout.kt` `AuraRowsInColumns` | informativo | diaria | solo en ventana ancha (≥ 600 dp útiles); en móvil, una columna como siempre |
| Puntos de paginación | Inicio > marcación rápida | `ui/screens/HomeScreen.kt:1393-1415` | informativo | diaria | solo con más de una página |
| **Para ti** *(cabecera)* + **Reproducir todo** | Inicio > Para ti | `ui/screens/HomeScreen.kt:1425`, `:1428-1435` | acción primaria | diaria | solo si hay recomendaciones |
| Portada del carrusel héroe → reproducir / pausar | Inicio > Para ti | `ui/screens/HomeScreen.kt:1514-1520` | acción primaria | constante | **solo si NO está el Modo Rendimiento** |
| Portada héroe *(pulsación larga)* → menú de canción | Inicio > Para ti | `ui/screens/HomeScreen.kt:1521-1530` | acción secundaria | diaria | igual |
| Insignia «sonando» | Inicio > Para ti | `ui/screens/HomeScreen.kt:1560-1579` | informativo | diaria | solo en la canción actual |
| Portada compacta «Para ti» → reproducir / pausar | Inicio > Para ti | `ui/screens/HomeScreen.kt:1457-1460` | acción primaria | constante | **solo con el Modo Rendimiento**; sin pulsación larga |
| **De la comunidad** *(cabecera)* | Inicio > comunidad | `ui/screens/HomeScreen.kt:1611` | informativo | ocasional | solo si el Inicio no está en «solo mi gusto» |
| Tarjeta de lista comunitaria → `online_playlist/{id}` | Inicio > comunidad | `ui/screens/HomeScreen.kt:1625-1627` | navegación | ocasional | igual |
| Fila de canción dentro de la tarjeta → reproducir | Inicio > comunidad | `ui/screens/HomeScreen.kt:324` (uso `:1628-1635`) | acción primaria | ocasional | las 3 primeras |
| Reproducir lista *(solo icono)* | Inicio > comunidad | `ui/screens/HomeScreen.kt:361-377` | acción primaria | ocasional | solo si la lista trae endpoint de reproducción |
| Radio de la lista *(solo icono)* | Inicio > comunidad | `ui/screens/HomeScreen.kt:379-395` | acción secundaria | ocasional | solo si trae endpoint de radio |
| Guardar / quitar lista *(solo icono)* | Inicio > comunidad | `ui/screens/HomeScreen.kt:397-451` | conmutador | ocasional | siempre en la tarjeta |
| **Mix diario N** + **Porque escuchas %s** + **Reproducir todo** | Inicio > mixes diarios | `ui/screens/HomeScreen.kt:1648`, `:1651-1654`, `:1656-1669` | acción primaria | diaria | hasta 3 mixes; con Modo Rendimiento solo el primero |
| Tarjeta de descubrimiento diario → reproducir | Inicio > mixes diarios | `ui/screens/HomeScreen.kt:1729-1740` | acción primaria | constante | solo sin Modo Rendimiento |
| Tarjeta diaria *(pulsación larga)* → menú de canción online | Inicio > mixes diarios | `ui/screens/HomeScreen.kt:479-490` | acción secundaria | ocasional | igual, y solo si es canción |
| Frase «Suena como / Porque escuchas / Similar a / Basado en / Para fans de %s» | Inicio > mixes diarios | `ui/screens/HomeScreen.kt:549-567` | informativo | constante | solo si la tarjeta mide más de 200 dp |
| Portada compacta de mix diario → reproducir | Inicio > mixes diarios | `ui/screens/HomeScreen.kt:1687-1693` | acción primaria | constante | **solo con Modo Rendimiento** |
| **Seguir escuchando** + **Reproducir todo** | Inicio > seguir escuchando | `ui/screens/HomeScreen.kt:1752`, `:1755-1763` | acción primaria | diaria | solo si hay datos |
| Tarjeta ancha «▶ Título» → reproducir / abrir álbum / abrir artista | Inicio > seguir escuchando | `ui/screens/HomeScreen.kt:1804-1812` | acción primaria | diaria | igual; **sin pulsación larga, sin menú** |
| **Sus listas de reproducción de YouTube** | Inicio > listas de la cuenta | `ui/screens/HomeScreen.kt:1853` | informativo | ocasional | solo con listas de cuenta |
| Cabecera de cuenta *(avatar + nombre)* → `account` | Inicio > listas de la cuenta | `ui/screens/HomeScreen.kt:1880-1882` | navegación | ocasional | igual |
| Tarjeta de lista de la cuenta → `online_playlist/{id}` | Inicio > listas de la cuenta | `ui/screens/HomeScreen.kt:827` (uso `:1898`) | navegación | ocasional | igual |
| **Novedades de tus artistas** + tarjeta → `album/{id}` | Inicio > novedades de artistas | `ui/screens/HomeScreen.kt:1908`, `:825` (uso `:1923`) | navegación | diaria | solo si hay novedades |
| **Álbumes recién lanzados** + tarjeta → `album/{id}` | Inicio > nuevos lanzamientos | `ui/screens/HomeScreen.kt:1936`, `:825` (uso `:1951`) | navegación | diaria | solo sin Modo Rendimiento |
| **Mix de la mañana / de la tarde / de la noche** + **Reproducir todo** | Inicio > mix por hora | `ui/screens/HomeScreen.kt:1962-1968`, `:1972-1980` | acción primaria | diaria | el texto cambia con la franja horaria |
| Tarjeta local del mix por hora → reproducir *(y pulsación larga → menú)* | Inicio > mix por hora | `ui/screens/HomeScreen.kt:728-748` (uso `:1995`) | acción primaria | diaria | igual |
| Título de la lista de IA → `local_playlist/{id}` | Inicio > Recomendado (IA) | `ui/screens/HomeScreen.kt:2019-2024` | navegación | diaria | solo si hay recomendaciones de IA |
| **«Actualizado: hace X»** *(hardcoded)* | Inicio > Recomendado (IA) | `ui/screens/HomeScreen.kt:2012-2018` | informativo | constante | solo si hay marca de tiempo |
| **Reproducir todo** + tarjetas | Inicio > Recomendado (IA) | `ui/screens/HomeScreen.kt:2025-2032`, `:2048` | acción primaria | diaria | igual |
| **Tu mix de %s** + **Reproducir todo** + tarjetas | Inicio > mix de género | `ui/screens/HomeScreen.kt:2058`, `:2062-2069`, `:2084` | acción primaria | diaria | solo si hay mix de género |
| **Favoritos olvidados** + **Reproducir todo** | Inicio > favoritos olvidados | `ui/screens/HomeScreen.kt:2094`, `:2098-2105` | acción primaria | ocasional | solo si hay datos |
| Fila → reproducir / pausar; pulsación larga → menú; **⋯** | Inicio > favoritos olvidados | `ui/screens/HomeScreen.kt:2164-2184`, `:2141-2159` | acción primaria / secundaria | ocasional | igual |
| **Similares a** + cabecera navegable + **Reproducir todo** + tarjetas | Inicio > similares | `ui/screens/HomeScreen.kt:2200-2248` | acción primaria | ocasional | máx. 3 secciones; **la cabecera solo es pulsable si la semilla es álbum o artista** |
| Cabecera de sección cruda de YouTube + navegación + **Reproducir todo** | Inicio > secciones de YouTube | `ui/screens/HomeScreen.kt:2265-2304` | navegación | ocasional | **solo si «solo mi gusto» está OFF** (por defecto está ON → ocultas) |
| Fila de canción de sección → reproducir; pulsación larga → menú; **⋯** | Inicio > secciones de YouTube | `ui/screens/HomeScreen.kt:2334-2373` | acción primaria / secundaria | ocasional | solo si la sección es 100 % canciones |
| Tarjeta mixta de sección → navegar según tipo | Inicio > secciones de YouTube | `ui/screens/HomeScreen.kt:2389` | navegación | ocasional | si la sección no es solo canciones |
| **Estado de ánimo y géneros** *(cabecera)* → `mood_and_genres` + botones de género | Inicio > géneros | `ui/screens/HomeScreen.kt:2400-2421` | navegación | ocasional | **solo si «solo mi gusto» está OFF** |
| **«Parece que no tienes conexión a internet.»** + **«Continuar sin conexión»** | Inicio > superposición sin conexión | `ui/screens/HomeScreen.kt:2504-2518` | acción primaria | rara | solo sin red y sin datos cargados |

## 10.1 Inicio sin conexión

Sustituye el cuerpo entero del Inicio cuando el modo sin conexión está activo. Textos en `strings.xml` (traducidos).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Modo sin conexión»** *(banner)* | Inicio sin conexión | `ui/screens/OfflineHome.kt:185` (banner completo `:162-203`, colocado `:82-86`) | informativo | constante | siempre en este modo |
| **«Solo descargas. La reproducción no usará internet.»** + botón **«Volver online»** *(desactiva el modo desde la propia pantalla)* | Inicio sin conexión | `ui/screens/OfflineHome.kt:192`, `:197-199` | informativo / acción | constante | siempre |
| Botón **«Reintentar en línea»** *(termina la sesión sin conexión del reproductor, registro 690)* | Inicio sin conexión > banner | `ui/screens/OfflineHome.kt` `OfflineStatusCard` | acción | rara | solo automático + sesión del reproductor activa + hay red |
| **«Aún no tienes canciones descargadas…»** — sin botón de acción | Inicio sin conexión > vacío | `ui/screens/OfflineHome.kt:88-95` | informativo | rara | sin descargas |
| **Renglón Apple** de canción → reproducir la cola «Descargas» | Inicio sin conexión | `ui/screens/OfflineHome.kt:104-155` (fila `AuraSongRow` dentro de `AuraAppleListRowFrame`; misma estética que Local — petición del dueño, v2.0.16) | acción primaria | constante | con descargas |
| Fila *(pulsación larga)* → menú de canción; **⋯** | Inicio sin conexión | `ui/screens/OfflineHome.kt:135-153` | acción secundaria | diaria | igual |

---

# 11. BÚSQUEDA

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Campo **«Buscar en Aura Hi-Res…»** / **«Buscar en la biblioteca…»** | Búsqueda > barra | `ui/screens/search/SearchScreen.kt:366-389` | acción primaria | constante | el texto depende de la fuente activa |
| Acción «Buscar» del teclado | Búsqueda > barra | `ui/screens/search/SearchScreen.kt:369-373` | acción primaria | constante | ⚠️ sin conexión no navega ni cierra la barra |
| Descartar / lupa *(solo icono)* | Búsqueda > barra | `ui/screens/search/SearchScreen.kt:391-404` | navegación | constante | siempre |
| Borrar texto *(solo icono)* | Búsqueda > barra | `ui/screens/search/SearchScreen.kt:409-415` | acción secundaria | diaria | solo con texto |
| **Búsqueda por voz** *(micrófono)* | Búsqueda > barra | `ui/screens/search/SearchScreen.kt:417-438` | acción primaria | ocasional | siempre |
| **Conmutar fuente Online / Local** *(solo icono)* | Búsqueda > barra | `ui/screens/search/SearchScreen.kt:439-455` | conmutador | ocasional | siempre visible; sin efecto visible en modo sin conexión |
| Pestaña **Explorar** | Búsqueda > pestañas | `ui/screens/search/SearchScreen.kt:516-522` | navegación | diaria | solo con la búsqueda inactiva |
| Pestaña **Sugerencias** | Búsqueda > pestañas | `ui/screens/search/SearchScreen.kt:523-529` | navegación | diaria | igual |
| Pestaña **Álbum** | Búsqueda > pestañas | `ui/screens/search/SearchScreen.kt:530-536` | navegación | diaria | igual |
| Diálogo **Búsqueda por voz** + **Cancelar** | Búsqueda > diálogo | `ui/screens/search/SearchScreen.kt:341-358` | informativo | rara | respaldo para Android TV |
| Baldosa de género/mood → `youtube_browse/…` | Búsqueda > Explorar | `ui/screens/search/SearchScreen.kt:637-641` | navegación | diaria | por elemento |
| **«No se pudieron cargar las recomendaciones…»** + **Reintentar** | Búsqueda > Explorar > vacío | `ui/screens/search/SearchScreen.kt:673`, `:677-679` | acción primaria | rara | solo si falla la carga |
| **«No se pudieron cargar los nuevos lanzamientos…»** / **«No hay nuevos lanzamientos por ahora.»** + **Reintentar** | Búsqueda > Álbum > vacío | `ui/screens/search/SearchScreen.kt:728-736` | acción primaria | rara | según el motivo |
| Tarjeta de álbum → `album/{id}` *(pulsación larga → menú)* | Búsqueda > Álbum | `ui/screens/search/SearchScreen.kt:762-774` | navegación | diaria | por álbum |

> **Buscar «C · Dial» (fila 1110, dueño 2026-12-12) — solo en el teléfono con el diseño nuevo** (`rememberAuraSearchDialPhone()`
> en `ui/newui/AuraSearchScreen.kt`: diseño nuevo, ventana `Compact` no apaisada; tableta, ventana ancha, TV, coche y diseño
> anterior siguen como antes). Nada se quita; esto es lo que cambia de sitio:
> - **Pestañas** Explorar / Tendencias / Álbum → selector con iconos **Explorar · Tendencias · Álbumes nuevos** (`AuraSearchIconDial`,
>   mismas pestañas, mismos `SEARCH_TAB_*`).
> - **Conmutar fuente Online / Local** → con el campo vacío, fila **«Buscar en [Aura | Biblioteca]»** al principio de cada pestaña
>   (`AuraSearchSourceRow`, `SEARCH_SOURCE_TOGGLE`); al escribir, etiqueta **«Aura» / «Biblioteca»** dentro del campo (tocarla la
>   cambia) o **«Sin conexión»** fija (`AuraSearchSourceTag`).
> - **Búsquedas recientes** (la tira de chips de la fila 976) → grupo **«RECIENTES»** bajo «Buscar en», con ✕ por fila, **«Borrar
>   todo»** (pregunta antes), **«Ver las N búsquedas ›» / «Ver menos»** y la misma pulsación larga (Quitar / Borrar todo)
>   (`AuraRecentSearchesGroup`, `SEARCH_HISTORY_EXPAND`).
> - **Explorar**: categorías y géneros en 3 columnas, baldosas compactas, bajo rótulos en versalitas (`AuraSearchGroupLabel`).
> - **Mientras se escribe** (`AuraLiveSearchResults`): los chips de tipo → selector con iconos **Todo · Canciones · Artistas · Álbumes
>   · Listas · Vídeos** (solo los tipos que trae la respuesta, como los chips); dentro de «Listas», dos chips para **Listas de la
>   comunidad / Listas destacadas**; el indicador de carga, a la derecha del selector. Historial, **«MEJOR RESULTADO»**, **«DE TU
>   BIBLIOTECA»** y cada tipo en su grupo con rótulo; el **›** del rótulo de cada tipo hace lo mismo que su chip.

## 11.1 Panel de sugerencias e historial de búsqueda

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Historial de búsqueda** *(cabecera)* | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:139` | informativo | constante | solo con historial |
| Entrada de historial → buscar | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:153-156` | acción primaria | diaria | por entrada |
| **Borrar entrada del historial** *(solo icono)* | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:392-400` | destructiva | ocasional | solo en el historial |
| Rellenar el campo con la sugerencia *(flecha diagonal)* | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:403-411` | acción secundaria | ocasional | en cada fila |
| **Sugerencias** *(cabecera)* + sugerencia → buscar | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:179`, `:193-196` | acción primaria | diaria | solo si YouTube devuelve sugerencias |
| **Mejor resultado** / **Desde enlace** + resultado directo | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:214`, `:284-308` | acción primaria | diaria | solo si hay resultado directo |
| **⋯** y pulsación larga → menú del elemento | Búsqueda > panel | `ui/screens/search/OnlineSearchScreen.kt:236-281`, `:310-347` | acción secundaria | ocasional | en cada resultado |

## 11.2 Resultados de búsqueda online

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Campo de búsqueda + descartar + borrar + voz + acción del teclado | Resultados > barra | `ui/screens/search/OnlineSearchResult.kt:325-387` | acción primaria | constante | siempre |
| Chip **Todo** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:420` | conmutador | diaria | siempre |
| Chip **Canciones** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:421` | conmutador | diaria | siempre |
| Chip **Vídeos** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:424` | conmutador | ocasional | siempre (ignora a propósito el ajuste «ocultar vídeos») |
| Chip **Álbumes** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:425` | conmutador | diaria | siempre |
| Chip **Artistas** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:426` | conmutador | diaria | siempre |
| Chip **Listas de la comunidad** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:427` | conmutador | ocasional | siempre |
| Chip **Listas destacadas** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:428` | conmutador | ocasional | siempre |
| Chip **Podcasts** | Resultados > filtros | `ui/screens/search/OnlineSearchResult.kt:429` | conmutador | rara | siempre |
| Resultado → reproducir / navegar; **⋯**; pulsación larga → menú | Resultados > lista | `ui/screens/search/OnlineSearchResult.kt:292-310`, `:279-288`, `:234-266` | acción primaria / secundaria | constante | según el tipo |
| **Podcasts** *(sección)* + fila → `podcasts?feedUrl=` | Resultados > lista | `ui/screens/search/OnlineSearchResult.kt:486`, `:492-494` | navegación | rara | solo con filtro «Todo» |
| **No se han encontrado resultados** | Resultados > vacío | `ui/screens/search/OnlineSearchResult.kt:521`, `:547` | informativo | ocasional | sin resultados |

## 11.3 Búsqueda local

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Chips **Todo / Canciones / Álbumes / Artistas / Listas de reproducción** | Búsqueda local > filtros | `ui/screens/search/LocalSearchScreen.kt:131-135` | conmutador | diaria | siempre |
| Cabecera de grupo + chevron → aplica ese filtro | Búsqueda local > lista | `ui/screens/search/LocalSearchScreen.kt:145-174` | navegación | diaria | solo con el filtro «Todo» |
| Canción → reproducir la cola «Canciones buscadas» | Búsqueda local > lista | `ui/screens/search/LocalSearchScreen.kt:213-228` | acción primaria | constante | por canción |
| **⋯** y pulsación larga *(sin háptica)* → menú de canción | Búsqueda local > fila | `ui/screens/search/LocalSearchScreen.kt:190-209`, `:230-242` | acción secundaria | diaria | igual |
| Álbum / Artista / Lista → su pantalla | Búsqueda local > lista | `ui/screens/search/LocalSearchScreen.kt:252-275` | navegación | diaria | según el tipo |
| **No se han encontrado resultados** | Búsqueda local > vacío | `ui/screens/search/LocalSearchScreen.kt:286` | informativo | ocasional | sin resultados |

## 11.4 Búsqueda > pestaña Sugerencias

⚠️ Es la pantalla con más texto **sin traducir** de la app y muestra **cifras de reproducciones inventadas** (ver §23).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Deslizar hacia abajo para actualizar | Sugerencias | `ui/screens/search/suggestions/TabNewsSuggestion.kt:99-113` | acción primaria | diaria | siempre |
| **«Top global»** *(hardcoded)* + fila de canción → reproducir | Sugerencias > Top global | `ui/screens/search/suggestions/TabNewsSuggestion.kt:136-141` | acción primaria | diaria | 29 primeras |
| **«Ver más»** *(hardcoded)* → navegador | Sugerencias > Top global | `ui/screens/search/suggestions/TabNewsSuggestion.kt:142-144`, `:305` | navegación externa | rara | solo con ≥29 pistas |
| **«Apple Music Top 100»** *(hardcoded, en inglés)* + filas + **«Ver más en Apple Music»** | Sugerencias > Apple | `ui/screens/search/suggestions/TabNewsSuggestion.kt:262`, `:154-161` | acción primaria | diaria | solo con datos |
| **«#rank» + «X.XM plays»** *(hardcoded, en inglés)* | Sugerencias > filas | `ui/screens/search/suggestions/TabNewsSuggestion.kt:319-329` | informativo | constante | ⚠️ **cifras fabricadas, ver §23** |
| **«Previous» / «Next»** *(en inglés)* + **«%1$d de %2$d»** | Sugerencias > paginador | `ui/screens/search/suggestions/TabNewsSuggestion.kt:351-357` | navegación | ocasional | siempre |
| **«Álbumes populares»** *(hardcoded)* + tarjeta → `album/{id}` + **«Más»** | Sugerencias > Álbumes | `ui/screens/search/suggestions/TabNewsSuggestion.kt:424`, `:170-177` | navegación | diaria | solo con datos |
| (Interfaz nueva, `AuraSearchTabs`) Toast «Cargando {nombre}...» al tocar una canción, álbum o artista de las estanterías de tendencias — desde la fila 773 es `R.string.aura_trending_loading_item` (es «Cargando %1$s...», en «Loading %1$s...»); el de `TabNewsSuggestion.kt` sigue escrito en el código | Buscar > tendencias | `ui/newui/AuraSearchTabs.kt` (4 toasts) | informativo | diaria | al tocar |
| **«Trending Artists»** *(hardcoded, en inglés)* + círculo → `artist/{id}` | Sugerencias > Artistas | `ui/screens/search/suggestions/TabNewsSuggestion.kt:372`, `:186-189` | navegación | diaria | solo con datos |
| **«Trending Music Videos»** *(en inglés)* + **«More»** + tarjeta → reproducir | Sugerencias > Vídeos | `ui/screens/search/suggestions/TabNewsSuggestion.kt:516`, `:198-205` | acción primaria | diaria | solo con datos |
| **«No suggestions available at the moment.»** *(en inglés)* + **«Actualizar»** | Sugerencias > vacío | `ui/screens/search/suggestions/TabNewsSuggestion.kt:218`, `:223-225` | acción primaria | rara | si todo falla |
| **«Data from Apple Music» / «echo-music»** *(en inglés)* | Sugerencias > pie | `ui/screens/search/suggestions/TabNewsSuggestion.kt:239`, `:244` | informativo | constante | ⚠️ «echo-music» contradice la marca «solo Aura» |

## 11.5 Hoja de región de sugerencias

⚠️ **No se abre desde Búsqueda.** Su único punto de entrada es **Ajustes > Contenido > «Región de sugerencias»**. Todo el texto está en inglés.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Choose Suggestions Region»** *(en inglés)* | Región de sugerencias | `ui/screens/search/suggestions/SuggestionRegionSheet.kt:52` | informativo | rara | siempre |
| **«Buscar regiones...»** *(campo, hardcoded)* | Región de sugerencias | `ui/screens/search/suggestions/SuggestionRegionSheet.kt:56-78` | acción secundaria | rara | siempre |
| **«System»** + **«Predeterminado del sistema»** | Región de sugerencias | `ui/screens/search/suggestions/SuggestionRegionSheet.kt:90`, `:98-109` | acción primaria | rara | siempre |
| **«Countries & Regions»** *(en inglés)* + fila de país | Región de sugerencias | `ui/screens/search/suggestions/SuggestionRegionSheet.kt:119`, `:130-147` | acción primaria | rara | según la búsqueda |

---

# 12. DESCUBRIMIENTO (Explorar, Géneros, Novedades, Podcasts)

## 12.1 Explorar genérico

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Título dinámico + flecha atrás *(pulsación larga = volver al inicio)* | Explorar > cabecera | `ui/screens/BrowseScreen.kt:137-147` | navegación | constante | siempre |
| Tarjeta de álbum / lista / artista → su pantalla | Explorar > rejilla | `ui/screens/BrowseScreen.kt:83-85` | navegación | constante | según el tipo |
| Pulsación larga *(sin háptica)* → menú del elemento | Explorar > rejilla | `ui/screens/BrowseScreen.kt:91-114` | acción secundaria | ocasional | igual |

## 12.2 Explorar YouTube

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Título dinámico + flecha atrás *(pulsación larga = inicio)* | Explorar YT > cabecera | `ui/screens/YouTubeBrowseScreen.kt:151-161` | navegación | constante | siempre |
| Tarjeta de canción → radio / pausar | Explorar YT > rejilla | `ui/screens/YouTubeBrowseScreen.kt:100-108` | acción primaria | constante | si es canción |
| Tarjeta de álbum / artista / lista → su pantalla | Explorar YT > rejilla | `ui/screens/YouTubeBrowseScreen.kt:109-111` | navegación | constante | según el tipo |
| Pulsación larga *(con háptica)* → menú | Explorar YT > rejilla | `ui/screens/YouTubeBrowseScreen.kt:114-143` | acción secundaria | diaria | siempre |

> **Fila 1114 (2026-12-12, «C · Dial», solo teléfono con el diseño nuevo):** el ‹ flotante pasa a círculo de cristal; la portada y el título van en una placa bajo él; los títulos de las secciones salen en versalitas, las canciones en columnas de 4 dentro de una placa con su ⋯ y las listas como portadas (`AuraBitChordHomeScope`). Mismas pulsaciones, menú largo, ▶ de álbum, listas de Spotify / Apple Music al final y estados de carga / error. Tableta, ancha, TV y diseño anterior sin cambios.

## 12.3 Estado de ánimo y géneros

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Estado de ánimo y géneros** + flecha atrás *(long-press = inicio)* | Géneros > cabecera | `ui/screens/MoodAndGenresScreen.kt:108-118` | navegación | constante | siempre |
| Título de bloque *(dinámico)* | Géneros | `ui/screens/MoodAndGenresScreen.kt:79-81` | informativo | constante | siempre |
| Botón de género/mood → `youtube_browse/…` | Géneros > cuadrícula | `ui/screens/MoodAndGenresScreen.kt:85-94` (clic real `:136`) | navegación | constante | 3 columnas en horizontal |

> **Fila 1114 (2026-12-12, «C · Dial», solo teléfono con el diseño nuevo):** ‹ en círculo de cristal con el título grande (`AuraDetailHeader(big)`), títulos de bloque en versalitas (`AuraSearchGroupLabel`) y baldosas compactas de Buscar a 3 columnas (2 con letra grande). Cargando igual; el error con «Reintentar» en una placa.

## 12.4 Podcasts

**Todo el texto está escrito a mano en Kotlin.**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Podcasts»** / título del programa | Podcasts > cabecera | `ui/screens/PodcastScreen.kt:86` | informativo | constante | según haya programa abierto |
| Flecha atrás → cerrar programa o salir | Podcasts > cabecera | `ui/screens/PodcastScreen.kt:88-90` | navegación | constante | siempre |
| **Guardar** *(corazón)* | Podcasts > cabecera | `ui/screens/PodcastScreen.kt:94-100` | conmutador | ocasional | solo con programa abierto |
| Campo **«Buscar podcast»** *(hardcoded)* | Podcasts > catálogo | `ui/screens/PodcastScreen.kt:108-117` | acción primaria | diaria | solo sin programa abierto; ⚠️ **la búsqueda solo se dispara con la tecla del teclado, no al escribir** |
| Fila de resultado → abrir programa | Podcasts > resultados | `ui/screens/PodcastScreen.kt:127-129` (clic `:386`) | navegación | diaria | con texto y resultados |
| **«Lo más escuchado en: {País}»** *(hardcoded)* → diálogo de región | Podcasts > catálogo | `ui/screens/PodcastScreen.kt:133-146` | navegación | rara | con el buscador vacío |
| **«Continuar escuchando»** *(hardcoded)* + tarjeta → reanudar en su minuto | Podcasts > catálogo | `ui/screens/PodcastScreen.kt:154`, `:160-172` | acción primaria | diaria | máx. 15 episodios empezados |
| **«Guardados»** *(hardcoded)* + tarjeta → abrir | Podcasts > catálogo | `ui/screens/PodcastScreen.kt:178`, `:181` | navegación | diaria | solo con guardados |
| Cabecera de categoría + tarjeta en tendencia → abrir | Podcasts > catálogo | `ui/screens/PodcastScreen.kt:186-187` | navegación | diaria | por categoría con resultados |
| **«No se pudieron cargar los episodios.»** *(hardcoded)* — ⚠️ sin reintento | Podcasts > programa | `ui/screens/PodcastScreen.kt:201` | informativo | rara | feed sin episodios |
| **«Temporada N»** / **«Ep. N · N min»** / **«✓ Finalizado»** / **«▶ Continuar (min N)»** | Podcasts > episodio | `ui/screens/PodcastScreen.kt:208`, `:241-247` | informativo | constante | según el feed y el progreso |
| Fila de episodio → reproducir desde ahí reanudando el minuto | Podcasts > lista | `ui/screens/PodcastScreen.kt:217-230` | acción primaria | diaria | siempre |
| **«Región de los podcasts»** + fila de país + **«Cerrar»** | Podcasts > diálogo de región | `ui/screens/PodcastScreen.kt:272-291` | acción primaria | rara | con el diálogo abierto |

> **Fila 1114 (2026-12-12, «C · Dial», solo teléfono con el diseño nuevo):** ‹ y «Guardar» (corazón) en círculos de cristal; campo redondeado (sigue buscando solo con la tecla del teclado); NUEVO selector con iconos de las categorías que salta a su estante (todas siguen listadas debajo); «Lo más escuchado en: País» es una fila como «País» de Radio que abre la misma lista de regiones; «Continuar escuchando» en placa con barra de avance (solo si hay minuto y duración guardados); «Tus podcasts» (antes «Guardados» en el diseño clásico) y categorías bajo versalitas; resultados en placa. Programa abierto: placa con portada, título y autor; NUEVO selector de temporadas (con 2 o más) que salta a cada una; episodios en placas por temporada con los mismos textos y el ▶ dibujado; «No se pudieron cargar los episodios.» en una placa. Diálogo de región igual.

---

# 13. HISTORIAL, ESTADÍSTICAS, CUENTA, SESIÓN

## 13.1 Historial

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Chip **Local** | Historial > chips | `ui/screens/HistoryScreen.kt:215` | conmutador | ocasional | siempre |
| Chip **Remoto** | Historial > chips | `ui/screens/HistoryScreen.kt:216` | conmutador | ocasional | **solo con sesión de YouTube iniciada** |
| Fila remota → reproducir; pulsación larga → menú; **⋯** | Historial remoto | `ui/screens/HistoryScreen.kt:247-300` (⋯ `:253-271`) | acción primaria / secundaria | diaria | solo en modo Remoto; **se queda con el diseño clásico a propósito: los elementos de YouTube pueden llevar portadas de vídeo** |
| **Hoy / Ayer / Esta semana / La semana pasada / `aaaa/MM`** *(cabeceras pegajosas)* | Historial local | `ui/screens/HistoryScreen.kt:304-311` | informativo | constante | solo en modo Local |
| **Día · Semana · Mes · Año** + **‹ ›** (periodo anterior / siguiente) + cifras (Escuchado, Reproducciones, Canciones, Artistas, Álbumes) + **Lo más escuchado** (canción → la reproduce; artista → su página; álbum) + gráfico (por hora / día de la semana / día del mes / mes) *(NUEVO 2026-12-12, fila 1081)* | Historial local, arriba | `ui/newui/AuraHistoryPeriod.kt` (`AuraHistoryPeriodPanel`), montado en `ui/screens/HistoryScreen.kt` (`periodView`) | conmutador / navegación / informativo | diaria | solo con el diseño nuevo y en modo Local; debajo, las canciones del periodo con cabeceras por día (Hoy, Ayer, «sábado, 5 dic.»); con algo escrito, la búsqueda mira todo el historial (como antes) y el panel se oculta; la selección, el aleatorio y el ⋯ siguen, sobre lo que se ve. Diseño anterior, TV, coche y Remoto: como antes (salvo que la lista ya no queda bajo la barra de arriba)
| **Renglón Apple** local → reproducir / marcar | Historial local | `ui/screens/HistoryScreen.kt:329-383` (fila `AuraSongRow` dentro de `AuraAppleListRowFrame`; misma estética que Local/Descargas — petición del dueño, v2.0.16) | acción primaria | diaria | siempre |
| Fila local *(pulsación larga)* → entra en modo selección | Historial local | `ui/screens/HistoryScreen.kt:365-372` | acción secundaria | ocasional | fuera del modo selección |
| Casilla de selección *(nativa de `AuraSongRow`, parámetro `selected`)* / **⋯** de fila | Historial local | `ui/screens/HistoryScreen.kt:347-348`, `:373-382` | conmutador / secundaria | diaria | según el modo |
| **FAB aleatorio** | Historial > FAB | `ui/screens/HistoryScreen.kt:391-421` | acción primaria | diaria | solo con resultados y al desplazar hacia arriba |
| **Historial** *(título)* / **%d seleccionadas** / campo **Buscar** | Historial > barra | `ui/screens/HistoryScreen.kt:451`, `:426`, `:428-449` | informativo / primaria | constante | según el modo |
| Cerrar selección / Volver *(long-press = inicio)* / Seleccionar todo / Acciones de selección / Buscar | Historial > barra | `ui/screens/HistoryScreen.kt:453-479`, `:482-492`, `:493-512`, `:514-522` | navegación / conmutador / primaria | ocasional | según el modo; **acciones deshabilitadas con selección vacía** |

## 13.2 Estadísticas

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Chip desplegable de modo → **Continuo / Semanas / Meses / Años** | Estadísticas > chips | `ui/screens/StatsScreen.kt:186`, `:225-228` | conmutador | ocasional | siempre |
| Chips **1 semana / 1 mes / 3 meses / 6 meses / 1 año / Todo** | Estadísticas > periodo | `ui/screens/StatsScreen.kt:194-219` | conmutador | ocasional | **solo en modo Continuo** |
| Chips de semana / mes / año concretos | Estadísticas > periodo | `ui/screens/StatsScreen.kt:189-191` | conmutador | ocasional | según el modo y si hay historial |
| **N Canciones** + tarjeta → reproducir *(pulsación larga → menú)* | Estadísticas > canciones | `ui/screens/StatsScreen.kt:242`, `:271-292` | acción primaria | diaria | siempre |
| **N Artistas** + tarjeta → `artist/{id}` *(pulsación larga → menú)* | Estadísticas > artistas | `ui/screens/StatsScreen.kt:302`, `:328-340` | navegación | ocasional | siempre |
| **N Álbumes** + tarjeta → `album/{id}` *(pulsación larga → menú)* | Estadísticas > álbumes | `ui/screens/StatsScreen.kt:350`, `:380-392` | navegación | ocasional | solo si hay álbumes |
| **FAB aleatorio** | Estadísticas > FAB | `ui/screens/StatsScreen.kt:404-416` | acción primaria | diaria | solo con canciones y al desplazar hacia arriba |
| Volver *(long-press = inicio)* | Estadísticas > barra | `ui/screens/StatsScreen.kt:422-430` | navegación | diaria | siempre |
| **Resumen de escucha** *(icono historial)* → hoja | Estadísticas > barra | `ui/screens/StatsScreen.kt:433-440` | acción secundaria | ocasional | siempre |
| **«Tu año en Aura AAAA»** y **«Tu mes»** *(chips, NUEVO 2026-11-27, fila 910)* → `wrapped/AAAA` / `wrapped/AAAA-MM` | Estadísticas (interfaz Aura) > justo debajo del selector de periodo | `ui/newui/AuraWrappedScreen.kt` (`AuraStatsWrappedEntries`) | navegación | ocasional | siempre. El año es el actual (el que acaba de terminar durante los 7 primeros días de enero); el mes, el actual (el anterior durante los 7 primeros días de un mes). Funciona sin conexión |
| **«Tus hábitos»** *(NUEVO 2026-11-27, fila 909)*: «N días con música», «Racha actual: N días», «Racha más larga: N días», «N artistas nuevos», «La que más veces pusiste: … · N veces», barras **«Por hora del día»** (0 · 6 · 12 · 18) y **«Por día de la semana»** (iniciales del idioma del móvil), **«Géneros más escuchados»** con su tiempo; sin nada en el periodo, «Aún no has escuchado nada en este periodo.» | Estadísticas (interfaz Aura) > al final, tras los álbumes | `ui/newui/AuraStatsHabits.kt` (`AuraStatsHabits`) · cálculo `stats/ListeningStats.kt` | informativo | ocasional | para el periodo de los chips; aparece cuando termina el cálculo. «Racha actual» es la racha real de hoy (o hasta ayer), contada sobre todos los días con música, sea cual sea el chip; solo si es > 0, «artistas nuevos» solo si hay, «Géneros» solo con géneros que el móvil ya conoce (no se busca nada). Barras estáticas, sin animación |
| **N Artistas / N Canciones / N Álbumes** y los números de la hoja «Resumen de escucha» *(cambio 2026-11-27, fila 909)* | Estadísticas | `viewmodels/StatsViewModel.kt` · `ui/newui/AuraStatsScreen.kt` | — | — | **Cambia lo que cuentan, nada se quita:** los artistas del móvil y de la nube ya salen (antes solo los de YouTube); una canción, artista o álbum que está en el móvil, la nube y en línea cuenta una vez (sus veces y su tiempo se suman). Tocar una canción del móvil o de la nube la reproduce (antes intentaba una radio de YouTube con un id que no lo es). Los chips de semana, mes y año empiezan a medianoche |

> **Estadísticas «B · Panel de cifras» (fila 1119, dueño 2026-12-12) — solo en el teléfono con el diseño nuevo**
> (`rememberAuraSearchDialPhone()`, la regla de Buscar «C · Dial»: diseño nuevo, ventana `Compact` no apaisada; tableta, ventana
> ancha, TV —también «Gestionar»—, coche y diseño anterior siguen con los estantes de siempre). Nada se quita; esto es lo que
> cambia de sitio (`ui/newui/AuraStatsScreen.kt`):
> - **Cabecera**: ‹, el título grande «Estadísticas» y el reloj **«Resumen de escucha»** en una línea (la hoja sigue igual).
> - **Menú «Continuo ▾»** → pestañas de texto subrayadas **Continuo · Semanas · Meses · Años** (`AuraStatsModeTabs`, `Role.Tab`,
>   `STATS_PERIOD_PICK`; los mismos valores; con letra grande se deslizan de lado). Los **chips de periodo**, igual.
> - **Baldosa «TIEMPO TOTAL DE ESCUCHA»**: el total del periodo («41h 12m», el formato de la hoja), «N canciones · N artistas ·
>   N álbumes» (los números de la hoja) y las barras **«Por hora del día»** con la hora pico en verde (salen de «Tus hábitos»).
> - **Baldosas** (dos por fila; una por fila con letra grande): **DÍAS CON MÚSICA**, **RACHA ACTUAL** con «Racha más larga: N días»
>   debajo (sin racha actual, la baldosa es **RACHA MÁS LARGA**), **ARTISTAS NUEVOS** y **DESCUBRIDOR N/100** · Popularidad. Una
>   baldosa sin dato no sale: los hábitos solo con escuchas en el periodo, los artistas nuevos solo si hay, el descubridor solo
>   cuando «Popularidad» tiene nota (no en TV ni sin conexión).
> - **«Tu año en Aura AAAA» y «Tu mes»** → dos botones anchos con icono (`AuraStatsWrappedEntries(wide = true)`), misma acción.
> - **N Canciones / N Artistas / N Álbumes** → listas numeradas (número grande en verde, portada, «N veces • 2:31:04»; tocar,
>   pulsación larga y las barras de «sonando» como en las tarjetas). Se ven **10 filas** y debajo **«Mostrar más» / «Mostrar
>   menos»** (`STATS_LIST_EXPAND`), porque las listas no tienen tope. **Popularidad** va entre artistas y álbumes, con
>   «Descubridor: N/100» a la derecha, la explicación y «TUS ARTISTAS MENOS CONOCIDOS» como filas.
> - **«Tus hábitos»** al final, sin lo que ya está en las baldosas: «La que más veces pusiste…», «Por día de la semana» y
>   «Géneros más escuchados»; sin escuchas, «Aún no has escuchado nada en este periodo.». El botón aleatorio, igual.

### Hoja «Resumen de escucha»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Resumen de escucha** + etiqueta de periodo | Resumen > cabecera | `ui/screens/ActivityHistory.kt:75`, `:83` | informativo | constante | con la hoja abierta |
| **Cerrar** | Resumen > cabecera | `ui/screens/ActivityHistory.kt:91-97` | navegación | ocasional | siempre |
| **Tiempo total de escucha** + duración del periodo | Resumen > tarjeta principal | `ui/screens/ActivityHistory.kt:122`, `:131` | informativo | constante | siempre |
| Segmentos **Canciones / Artistas / Álbumes** | Resumen > fila segmentada | `ui/screens/ActivityHistory.kt:169-333` | informativo | constante | siempre |
| **Desde siempre** + tiempo total histórico | Resumen > tarjeta inferior | `ui/screens/ActivityHistory.kt:369-403` | informativo | constante | siempre |

### «Tu año en Aura» / «Tu mes» (`wrapped/{periodo}`, NUEVO 2026-11-27, fila 910)

Pantalla completa sin barra de navegación; todo se calcula en el móvil (sin IA ni red). Funciona sin conexión.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **✕ Cerrar** | Resumen > esquina superior derecha | `ui/newui/AuraWrappedScreen.kt` (`AuraWrappedScreen`) | navegación | ocasional | siempre (también en «Aún no hay suficiente música») |
| Barra de progreso *(un segmento por tarjeta; TalkBack: «Tarjeta N de M»)* | Resumen > arriba | `AuraWrappedScreen.kt` (`AuraWrappedPager`) | informativo | constante | con tarjetas |
| Tarjetas, en orden: **Tu año en Aura / Tu mes en Aura** + año o mes + «Toca o desliza para seguir» · **Escuchaste N minutos** + «Reproducciones · Días con música · Canciones · Artistas» · **Tus artistas / canciones / álbumes / géneros más escuchados** (top 5 con su tiempo) · **Tu día con más música** · **Tu racha más larga** (N días seguidos + fechas) · **Artistas que descubriste** · **Tu personalidad musical** (Búho nocturno, Madrugador, Fan incondicional, Explorador, Maratoniano o Todoterreno, con su frase) · **resumen final** | Resumen > tarjeta | `AuraWrappedScreen.kt` (`AuraWrappedCard`) · datos `stats/WrappedBuilder.kt` | informativo | ocasional | géneros solo si el móvil los conoce; racha solo si es de 2 días o más; artistas descubiertos solo si hay |
| Pasar tarjeta: **deslizar**, **tocar** el tercio izquierdo (anterior) o el resto (siguiente); mando: **← / →** y **OK** | Resumen | `AuraWrappedScreen.kt` (`AuraWrappedPager`) | navegación | constante | siempre; con «menos movimiento», sin animación |
| **«Compartir como imagen»** + «Hecho en tu móvil. Solo sale de él esta imagen, y solo si la compartes.» | Resumen > tarjeta final | `AuraWrappedScreen.kt` (`AuraWrappedFinal`) · imagen `utils/WrappedImage.kt` | acción primaria | rara | solo en la tarjeta final; abre el menú de compartir del sistema (la imagen va en la caché privada de la app, un único archivo que se sobrescribe; nunca en Imágenes ni en la galería) |
| **«Aún no hay suficiente música»** + texto con el mínimo (10 reproducciones y 30 minutos) + lo que hay | Resumen | `AuraWrappedScreen.kt` (`AuraWrappedTooLittle`) | informativo | rara | con menos de 10 reproducciones o 30 minutos en el periodo |

## 13.3 Cuenta

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Chips **Listas de reproducción / Álbumes / Artistas** | Cuenta > chips | `ui/screens/AccountScreen.kt:73-75` | conmutador | ocasional | siempre |
| Tarjeta de lista / álbum / artista → su pantalla *(pulsación larga → menú)* | Cuenta > cuadrícula | `ui/screens/AccountScreen.kt:93-176` | navegación / secundaria | diaria | según el chip activo |
| Volver *(long-press = inicio)* | Cuenta > barra | `ui/screens/AccountScreen.kt:195-203` | navegación | diaria | siempre |

## 13.4 Inicio de sesión de YouTube

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| WebView de Google *(email, contraseña, 2FA — contenido remoto)* | Sesión > cuerpo | `ui/screens/LoginScreen.kt:124-252` | acción primaria | rara | siempre |
| Zoom con pellizco | Sesión > cuerpo | `ui/screens/LoginScreen.kt:229-231` | acción secundaria | rara | siempre |
| Volver *(long-press = inicio)* | Sesión > barra | `ui/screens/LoginScreen.kt:257-265` | navegación | rara | siempre |
| **Usar cuenta del teléfono** → selector del sistema | Sesión > barra | `ui/screens/LoginScreen.kt:271-273` | acción secundaria | rara | siempre; ⚠️ **falla en silencio** si el selector no existe |

---

# 14. ESCUCHAR JUNTOS Y CHAT

## 14.1 Pantalla «Juntos»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Conectar** / **Desconectar** / indicador de conexión | Juntos > barra | `ui/screens/ListenTogetherScreen.kt:487-501` | acción primaria | ocasional | según el estado |
| Aviso de desconexión al crear sala sin música | Juntos > aviso | `ui/screens/ListenTogetherScreen.kt:282` | informativo | ocasional | conectado y sin sala |
| **Código de sala** *(texto grande)* — ⚠️ **no es copiable al tocarlo** | Juntos > tarjeta de sala | `ui/screens/ListenTogetherScreen.kt:707-721` | informativo | constante | solo en sala |
| **Eres el anfitrión** / **Eres un invitado** | Juntos > tarjeta de sala | `ui/screens/ListenTogetherScreen.kt:724-727` | informativo | constante | igual |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** **Comentarios** *(icono chat)* → `listen_together/chat` | Juntos > tarjeta de sala | `ui/screens/ListenTogetherScreen.kt:735-754` | navegación | diaria | solo en sala |
| **Copiar enlace** | Juntos > tarjeta de sala | `ui/screens/ListenTogetherScreen.kt:768-786` | acción secundaria | ocasional | **solo el anfitrión** |
| **Copiar código** | Juntos > tarjeta de sala | `ui/screens/ListenTogetherScreen.kt:788-804` | acción secundaria | ocasional | **solo el anfitrión** |
| **Usuarios conectados (N)** + avatar → diálogo de gestión | Juntos > usuarios | `ui/screens/ListenTogetherScreen.kt:859-906` (llamada `:324-330`) | acción secundaria | ocasional | el avatar solo es pulsable siendo anfitrión y sobre otro usuario |
| Insignias **Anfitrión** / **Tú** | Juntos > avatar | `ui/screens/ListenTogetherScreen.kt:1008-1023` | informativo | constante | según el rol |
| **«Cargando…»** *(bajo el nombre del avatar)* | Juntos > avatar | `ui/screens/ListenTogetherScreen.kt:1025-1033` (cálculo `:900`, estado `bufferingUsers` `:135`/`:329`) | informativo | ocasional | solo mientras ESE usuario está en buffering (coincidencia por ID o nombre); añadido v2.0.16 |
| **Solicitudes de conexión** + **Aprobar** / **Rechazar** | Juntos > solicitudes | `ui/screens/ListenTogetherScreen.kt:969-1023` | acción primaria / destructiva | ocasional | solo anfitrión con solicitudes |
| **Sugerencias pendientes** + **Aprobar** / **Rechazar** | Juntos > sugerencias | `ui/screens/ListenTogetherScreen.kt:1047-1100` | acción primaria / destructiva | ocasional | solo anfitrión con sugerencias |
| Pestañas **Crear** / **Unirse** | Juntos > selector | `ui/screens/ListenTogetherScreen.kt:1146-1181` | navegación | diaria | solo fuera de sala |
| Campo **Nombre de usuario** + borrar | Juntos > formulario | `ui/screens/ListenTogetherScreen.kt:1184-1214`, `:1196-1202` | acción primaria | diaria | igual |
| Campo **Código de sala** *(máx. 6 desde la fila 601, mayúsculas; fila 818: pegar un código de 8 caracteres de Metrolist vacía el campo y muestra «Ese código no es de una sala de Aura…»)* + borrar | Juntos > formulario | `ui/screens/ListenTogetherScreen.kt:1221-1252` | acción primaria | diaria | **solo en la pestaña Unirse** |
| **Esperando la aprobación del anfitrión** | Juntos > banner | `ui/screens/ListenTogetherScreen.kt:1255-1287` | informativo | ocasional | mientras te unes |
| Banner de error: **Solicitud de unión denegada** / **Código de sala no válido** / **No se pudo conectar…** / **El anfitrión te expulsó** / **Ese código no es de una sala de Aura…** *(fila 818: código o enlace que no es de Aura)* | Juntos > banner | `ui/screens/ListenTogetherScreen.kt:1289-1322` | informativo | ocasional | según el error |
| **Crear** | Juntos > acción | `ui/screens/ListenTogetherScreen.kt:1328-1344` | acción primaria | diaria | habilitado solo con nombre de usuario |
| **Unirse** | Juntos > acción | `ui/screens/ListenTogetherScreen.kt:1346-1362` | acción primaria | diaria | habilitado solo con nombre y código de 6 caracteres (filas 601 y 818) |
| **Salir de la sala** | Juntos > acción | `ui/screens/ListenTogetherScreen.kt:344-362` | destructiva | ocasional | solo en sala |
| Toast **«La sala está en pausa: solo el anfitrión puede reanudar»** *(nuevo, fila 817: antes la sala volvía a pausar al invitado en silencio)* | Cualquier pantalla (lo muestra el servicio) | `listentogether/ListenTogetherPlaybackBridge.kt` (`listen_together_room_paused_host_only`) | informativo | ocasional | invitado que pulsa reproducir con la sala en pausa |
| Toast **«No se pudo reproducir esta canción en este aparato; toca play para reintentar»** *(nuevo, fila 821: antes la sala volvía a dar play al invitado cada 15 s sin límite tras un fallo de reproducción)* | Cualquier pantalla (lo muestra el servicio) | `listentogether/ListenTogetherPlaybackBridge.kt` (`failureResumeMayPlay`, `listen_together_guest_retry_exhausted`) | informativo | rara | invitado cuyo aparato no pudo reproducir la canción de la sala: tras 3 reintentos automáticos (15 s, 30 s, 60 s) o, sin reintentos, si el sistema rechazó el arranque en primer plano; una vez por comando de la sala |
| **Ajustes** → `settings/integrations/listen_together` | Juntos > tarjeta de ajustes | `ui/screens/ListenTogetherScreen.kt:422-426`, `:1369-1379` | navegación | ocasional | siempre |
| **«How it Works»** + 3 pasos *(hardcoded, en inglés)* | Juntos > ayuda | `ui/screens/ListenTogetherScreen.kt:444-464` | informativo | rara | solo fuera de sala |
| Diálogo **Administrar usuario**: **Expulsar** / **Bloquear permanentemente** / **Transferir propiedad** / **Cancelar** | Juntos > diálogo | `ui/screens/ListenTogetherScreen.kt:1399-1523` | destructiva | ocasional | ⚠️ **las tres acciones destructivas se ejecutan a un solo toque, sin confirmación** |
| Diálogo **«¿Unirte a la sala X?»** + **Unirme** / **Cancelar** (fila 804, decisión H9) — al abrir un enlace de invitación (`echomusic://listen?code=…` o el enlace https de la sala) ya no entra solo: pregunta antes. El enlace solo lleva el código, así que el diálogo no puede nombrar al anfitrión. Atrás o tocar fuera = Cancelar | Cualquier pantalla > diálogo | `MainActivity.kt` (`pendingListenInvite`, diálogo junto a `OpenLinksDefaultPrompt`) | acción primaria | rara | solo al abrir un enlace de invitación |

> **Escuchar juntos «B · Entrada y tarjeta grande» (fila 1117, dueño 2026-12-12) — solo en el teléfono con el diseño nuevo**
> (`rememberAuraSearchDialPhone()`, la misma puerta que Buscar y Sin conexión; tableta, ventana ancha, TV, coche y diseño
> anterior siguen con las tarjetas de antes). Nada se quita; esto es lo que cambia de sitio en `ui/screens/ListenTogetherScreen.kt`:
> - **Barra:** atrás y «Escuchar juntos» igual; «Desconectar» / «Conectar» pasan a una píldora con borde del acento (el círculo
>   de «conectando» sigue igual).
> - **Fuera de una sala, de arriba abajo:** las pestañas Crear / Unirse son dos tarjetas grandes (`RoomChoiceCard`,
>   `selectable(role = Role.RadioButton)` en un `selectableGroup`; la elegida con borde del acento) → la franja de error (la misma,
>   `JoinErrorBanner`) → «Nombre de usuario» con su ✕ (`UsernameField`) → «Código de sala» con su ✕ y una casilla por carácter
>   (`RoomCodeBoxes`: debajo es UN solo campo de texto —pegar, borrar, el teclado y TalkBack lo tratan entero—; tantas casillas
>   como `RoomCodes.length`: 6 con las salas de Aura) solo en Unirse → el botón ancho «Crear» / «Unirse» (mismas condiciones para
>   activarse) → «Conéctate primero…» → la nota de desconexión (antes arriba del todo) → «Cómo funciona» con números grandes
>   (`HowItWorksSteps`; antes debajo de Ajustes) → «Ajustes» como tarjeta con › (`SettingsRow`). La tarjeta «Esperando la
>   aprobación del anfitrión» y el aviso de «no configurado» no cambian.
> - **En una sala:** el aviso «Esperando a …» es una franja ámbar (`BufferBarrierStrip`); la tarjeta de la sala es una «entrada»
>   (`RoomTicketCard`): código grande, «Eres el anfitrión» / «X controla la reproducción» y, solo el anfitrión, «Copiar enlace» y
>   «Copiar código» en píldoras y el QR (104 dp, oscuro sobre blanco con su margen) en la parte cortada, con su explicación debajo
>   de la tarjeta; con letra grande la parte del QR baja debajo. Los usuarios son burbujas grandes (`RoomMemberBubbles`) con la
>   inicial, el nombre, el punto y el texto de estado; el anfitrión toca la burbuja de otro para «Administrar usuario» (el mismo
>   diálogo). «Solicitudes de conexión» y «Sugerencias pendientes» son tarjetas con ✓ / ✕ (`DecisionCard`); «Salir de la sala» es
>   un botón con borde rojo; «Ajustes» sigue al final.

## 14.2 Chat de la sala — **RETIRADO (`CommentTogether.kt` borrado; la ruta `listen_together/chat` ya no existe)**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** **Comentarios** + **«Room: {código}»** *(hardcoded, en inglés)* | Chat > barra | `ui/screens/CommentTogether.kt:74-85` | informativo | constante | siempre |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** Flecha atrás | Chat > barra | `ui/screens/CommentTogether.kt:88-92` | navegación | diaria | siempre |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** Previsualización de respuesta + cancelar | Chat > barra inferior | `ui/screens/CommentTogether.kt:112-157` | acción secundaria | ocasional | solo respondiendo |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** Campo **«Escribe un mensaje…»** *(máx. 4 líneas)* + **Enviar** | Chat > entrada | `ui/screens/CommentTogether.kt:332-366` | acción primaria | constante | siempre |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** Enlace de YouTube Music dentro de un mensaje → reproduce | Chat > burbuja | `ui/screens/CommentTogether.kt:430-450` | navegación | ocasional | solo si el mensaje trae esa URL |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** **«No messages yet» / «Start the conversation!»** *(en inglés)* | Chat > vacío | `ui/screens/CommentTogether.kt:400-410` | informativo | ocasional | sin mensajes |

## 14.3 Comentarios de YouTube

⚠️ Solo alcanzable si el ajuste `ShowCommentButton` está activado — **por defecto está apagado**.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Comentarios** + **Cerrar** | Comentarios > cabecera | `ui/screens/CommentSheet.kt:108-130` | navegación | ocasional | con la hoja abierta |
| **No se encontraron comentarios** — sin acción | Comentarios > vacío | `ui/screens/CommentSheet.kt:146-164` | informativo | ocasional | error o lista vacía |
| Fila de comentario → abre respuestas | Comentarios > lista | `ui/screens/CommentSheet.kt:182-189`, `:239-243` | navegación | ocasional | siempre |
| Contador de «me gusta» — ⚠️ **no es un botón** | Comentarios > comentario | `ui/screens/CommentSheet.kt:286-301` | informativo | ocasional | si hay votos |
| **«Replies»** *(en inglés)* → abre respuestas | Comentarios > comentario | `ui/screens/CommentSheet.kt:304-326` | navegación | ocasional | si hay respuestas |
| **«Back» / «N Replies»** *(en inglés)* | Comentarios > respuestas | `ui/screens/CommentSheet.kt:371-381` | navegación | ocasional | con un hilo abierto |

---

# 15. RECONOCER MÚSICA

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Reconocer música** + flecha atrás *(long-press = inicio)* | Reconocimiento > barra | `ui/screens/recognition/RecognitionScreen.kt:344-354` | navegación | constante | siempre |
| **Historial de reconocimiento** → `recognition_history` | Reconocimiento > barra | `ui/screens/recognition/RecognitionScreen.kt:357-362` | navegación | ocasional | siempre |
| Botón circular del micrófono → iniciar escucha | Reconocimiento > centro | `ui/screens/recognition/RecognitionScreen.kt:452` | acción primaria | diaria | estado listo |
| **Tap para reconocer** | Reconocimiento > centro | `ui/screens/recognition/RecognitionScreen.kt:472` | informativo | constante | igual |
| Botón pulsante → **cancelar** + **Escuchando…** + **Cancelar** | Reconocimiento > escuchando | `ui/screens/recognition/RecognitionScreen.kt:527-547` | acción secundaria | ocasional | mientras escucha |
| **Procesando…** | Reconocimiento > procesando | `ui/screens/recognition/RecognitionScreen.kt:599` | informativo | ocasional | mientras procesa |
| Portada + título + artista + álbum del resultado | Reconocimiento > resultado | `ui/screens/recognition/RecognitionScreen.kt:716-761` | informativo | constante | con resultado |
| **Reproducir en Aura Hi-Res Player** | Reconocimiento > resultado | `ui/screens/recognition/RecognitionScreen.kt:770-781` | acción primaria | diaria | igual |
| **Me gusta** | Reconocimiento > resultado | `ui/screens/recognition/RecognitionScreen.kt:789-809` | conmutador | ocasional | **habilitado solo cuando la canción se ha resuelto** |
| **Añadir a lista de reproducción** | Reconocimiento > resultado | `ui/screens/recognition/RecognitionScreen.kt:811-828` | acción secundaria | ocasional | igual |
| **Volver a escuchar** / **Cerrar** | Reconocimiento > resultado | `ui/screens/recognition/RecognitionScreen.kt:831-856` | acción secundaria | ocasional | igual |
| **No se encontró ninguna coincidencia** + **Inténtalo de nuevo** | Reconocimiento > sin coincidencia | `ui/screens/recognition/RecognitionScreen.kt:886`, `:899-906` | acción primaria | ocasional | sin coincidencia |
| **Error de reconocimiento** + **Inténtalo de nuevo** | Reconocimiento > error | `ui/screens/recognition/RecognitionScreen.kt:936`, `:949-956` | acción primaria | rara | con error |

## 15.1 Historial de reconocimiento

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Historial de reconocimiento** + flecha atrás *(long-press = inicio)* | Historial recon. > barra | `ui/screens/recognition/RecognitionHistoryScreen.kt:188-196` | navegación | constante | siempre |
| **Borrar historial de reconocimiento** | Historial recon. > barra | `ui/screens/recognition/RecognitionHistoryScreen.kt:202-205` | destructiva | rara | solo con historial |
| Campo **Buscar** + borrar texto | Historial recon. > buscador | `ui/screens/recognition/RecognitionHistoryScreen.kt:219-260` | acción primaria | ocasional | siempre |
| Cabecera de fecha *(pegajosa)* | Historial recon. > lista | `ui/screens/recognition/RecognitionHistoryScreen.kt:322-329` | informativo | constante | solo sin búsqueda activa |
| Fila → `search/{título artista}` | Historial recon. > lista | `ui/screens/recognition/RecognitionHistoryScreen.kt:336-357` | navegación | diaria | siempre |
| **Eliminar del historial** *(por fila)* | Historial recon. > fila | `ui/screens/recognition/RecognitionHistoryScreen.kt:433-437` | destructiva | ocasional | siempre |
| **«No recognition history» / «No results for …»** *(en inglés)* | Historial recon. > vacío | `ui/screens/recognition/RecognitionHistoryScreen.kt:281`, `:305` | informativo | rara | según el caso |
| Diálogo de borrado total: **Limpiar** / **Cancelar** | Historial recon. > diálogo | `ui/screens/recognition/RecognitionHistoryScreen.kt:124-144` | destructiva | rara | al pulsar borrar |
| Diálogo de borrado de un elemento: **Eliminar** / **Cancelar** | Historial recon. > diálogo | `ui/screens/recognition/RecognitionHistoryScreen.kt:156-180` | destructiva | ocasional | ⚠️ **usa el texto de confirmación de borrar una LISTA DE REPRODUCCIÓN** |

> **Reconocer música «A · Como el iPhone» (fila 1115, dueño 2026-12-12) — solo en el teléfono con el diseño nuevo y suelo oscuro**
> (`skin.darkGround && rememberAuraNewHomeScale() != null`, ventana `Compact` no apaisada; la tarjeta ancha, tableta, TV —también
> «Gestionar»—, coche y suelo claro siguen como antes). Nada se quita; esto es lo que cambia de sitio o de aspecto:
> - **Ventana:** título en negrita; **Historial** y **✕** en círculos grises (mismos toques, mismo cierre que apaga el micrófono).
>   **Listo:** círculo grande con degradado (170 dp en un halo de 250 dp) y «Tap para reconocer» en negrita. **Escuchando:** el
>   mismo círculo con dos anillos que laten (tocarlo cancela) + «Escuchando…» + **Cancelar** en píldora con borde.
>   **Procesando**, **Sin coincidencia** (+ «Inténtalo de nuevo») y **Error** (+ «Inténtalo de nuevo») sin cambios.
> - **Resultado:** portada grande, título en negrita, artista en el color de acento, álbum; las cinco acciones siguen en una
>   lista gris con icono por fila (Reproducir en Aura Hi-Res Player · Me gusta · Añadir a lista de reproducción · Volver a
>   escuchar · Cerrar). Me gusta y Añadir siguen apagadas hasta encontrar la canción, ahora las dos con su círculo de carga.
> - **Historial:** la barra solo lleva **‹** y la **papelera** (borrar todo, solo con historial, mismo diálogo); el título grande
>   y el campo **Buscar** (con su ✕) van al principio de la lista y se van al desplazar. Las cabeceras de fecha (Hoy / Ayer /
>   Esta semana / mes) siguen fijas al desplazar; cada fecha es un grupo gris. Fila: portada, título, artista, fecha y papelera
>   (mismo diálogo); tocarla busca la canción. Vacío y «Sin resultados para «…»» en el mismo sitio, bajo el campo.

---

# 16. MODO AMBIENTE

Solo se llega desde **Cola > menú ⋮ > Modo Ambiente**.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Portada grande *(contentDescription «Album Art», en inglés)* — **doble toque = reproducir/pausar** | Modo ambiente > izquierda | `ui/screens/ambient/AmbientModeScreen.kt:136-151` | conmutador | diaria | siempre |
| Letras sincronizadas en vivo | Modo ambiente > derecha | `ui/screens/ambient/AmbientModeScreen.kt:162-166` | informativo | constante | siempre |
| Fondo de resplandor animado | Modo ambiente > fondo | `ui/screens/ambient/AmbientGlowBackground.kt:38` | informativo | constante | siempre |
| Bloqueo en horizontal + pantalla siempre encendida + barras ocultas | Modo ambiente > efecto | `ui/screens/ambient/AmbientModeScreen.kt:50-71` | informativo | constante | mientras esté abierto |

---

# 17. BIBLIOTECA, ARTISTA, ÁLBUM Y LISTAS DE REPRODUCCIÓN

Las cinco pantallas de Biblioteca (hub, Canciones, Artistas, Álbumes, Listas) **no tienen ruta propia**:
viven dentro de `LibraryScreen` y se cambian con los chips de filtro.

## 17.1 BIBLIOTECA

### 17.1.1 Biblioteca (hub) — `LibraryScreen` (ruta `library`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Listas de reproducción (chip) | Biblioteca > fila de chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:79 | navegación | diaria | siempre |
| Canciones (chip) | Biblioteca > fila de chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:80 | navegación | diaria | siempre |
| Álbumes (chip) | Biblioteca > fila de chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:81 | navegación | diaria | siempre |
| Artistas (chip) | Biblioteca > fila de chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:82 | navegación | diaria | siempre |
| Local (chip) — **solo interfaz clásica; en la interfaz nueva se QUITÓ el chip (2026-10-31, orden del dueño: nada repetido) y queda la tesela «Local» del hub, que abre la misma lista** | Biblioteca > fila de chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:83 | navegación | ocasional | siempre |
| (tocar el chip activo → vuelve al hub) | Biblioteca > fila de chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:86-93 | navegación | diaria | solo si el chip pulsado ya es `filterType` |
| Lista AI (solo icono, FAB pequeño) | Biblioteca > botones flotantes | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:177-188 (cD :185) | acción primaria | ocasional | `AiPlaylistEnabledKey` ON (:176) y `filterType ∈ {LIBRARY, PLAYLISTS}` (:102) |
| Crear lista de reproducción (FAB extendido) | Biblioteca > botones flotantes | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:191-198 (texto :192) | acción primaria | diaria | solo si `filterType ∈ {LIBRARY, PLAYLISTS}` |
| Importar lista de reproducción (FAB extendido) | Biblioteca > botones flotantes | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:201-208 (texto :202) | acción secundaria | ocasional | solo si `filterType ∈ {LIBRARY, PLAYLISTS}` |
| Importar desde Spotify | Biblioteca > menú del FAB Importar | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:214-220 | acción secundaria | ocasional | solo con el menú abierto |
| Importar desde un enlace de YouTube | Biblioteca > menú del FAB Importar | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:221-227 | acción secundaria | ocasional | solo con el menú abierto |
| Migrar lista → `migration` | Biblioteca > menú del FAB Importar | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:228-234 | navegación | rara | solo con el menú abierto |
| (Atrás del sistema → vuelve al hub) | Biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryScreen.kt:70-72 | navegación | diaria | solo si `filterType != LIBRARY` |

### 17.1.2 Biblioteca > contenido del hub — `LibraryMixScreen` (código duplicado lista/cuadrícula)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (botón de orden) | Biblioteca > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:263 | acción secundaria | ocasional | siempre |
| Fecha añadida (orden) | Biblioteca > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:270 | conmutador | ocasional | solo con el desplegable abierto |
| Fecha de actualización (orden) | Biblioteca > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:271 | conmutador | ocasional | solo con el desplegable abierto |
| Nombre (orden) | Biblioteca > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:272 | conmutador | ocasional | solo con el desplegable abierto |
| "Toggle sort order" (hardcoded, sin traducir) — invertir asc/desc | Biblioteca > cabecera | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-119 | conmutador | ocasional | siempre |
| Canciones que me gustan → `auto_playlist/liked` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:333-339 (lista) / :655-661 (cuadrícula) | navegación | diaria | solo si `ShowLikedPlaylistKey` ON |
| Descargado → `auto_playlist/downloaded` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:342-348 / :664-670 | navegación | diaria | solo si `ShowDownloadedPlaylistKey` ON |
| Exportado → `auto_playlist/exported` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:351-357 / :673-679 | navegación | ocasional | solo si `ShowExportedPlaylistKey` ON · **fila 801:** lista solo los MP3 exportados cuyo archivo sigue en el teléfono (mismo filtro que Descargadas) |
| En caché → `cache_playlist/cached` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:360-366 / :682-688 | navegación | ocasional | solo si `ShowCachedPlaylistKey` ON |
| Subidas → `auto_playlist/uploaded` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:369-375 / :691-697 | navegación | rara | solo si `ShowUploadedPlaylistKey` ON |
| Mi Top {N} → `top_playlist/{N}` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:378-384 / :700-706 | navegación | ocasional | solo si `ShowTopPlaylistKey` ON |
| Álbumes favoritos → `favorite_albums` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:386-392 / :708-714 | navegación | ocasional | siempre |
| **(Interfaz clásica solamente)** Novedades → `release_radar` — **en la interfaz nueva se QUITÓ de Biblioteca (2026-10-31, orden del dueño: nada repetido): lo cubre la pestaña Novedades de la barra, que muestra las mismas filas del radar y recarga al arrastrar (también el radar, row 571)** | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:393-399 / :715-721 | navegación | ocasional | siempre |
| Podcasts → `podcasts` | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:400-406 / :722-728 | navegación | ocasional | siempre |
| Local → `local_songs` (media fila) | Biblioteca > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:407-415 / :729-737 | navegación | diaria | siempre (duplica el chip "Local") |
| **Local (tesela del hub Aura, junto a Podcasts)** → activa el chip LOCAL in situ (misma `LocalSongScreen` embebida, misma hoja de escaneo; sin segunda ruta) | Biblioteca > hub Aura | app/src/main/kotlin/com/music/echo/ui/newui/AuraLibraryTabs.kt:483-488 (`AuraLibraryHub` :318; tesela Podcasts :473-477) | navegación | diaria | siempre — **visible nada más abrir Biblioteca (petición del dueño, v2.0.16; antes solo era alcanzable vía el último chip de la fila)** |
| Artistas (título de sección) | Biblioteca > separador | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:421-426 / :743-748 | informativo | constante | solo si `artistItems.isNotEmpty()` |
| Fila/tarjeta de artista → `artist/{id}` | Biblioteca > sección Artistas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:447 / :761 | navegación | diaria | siempre que haya artistas |
| ⋯ del artista → `ArtistMenu` (solo icono, cD = null) | Biblioteca > sección Artistas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:436-442 | acción secundaria | ocasional | solo en vista lista |
| Listas de reproducción (título de sección) | Biblioteca > separador | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:464-469 / :779-784 | informativo | constante | siempre (la sección contiene listas y álbumes) |
| Fila/tarjeta de lista → abrir lista | Biblioteca > sección Listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:503-505 / :801-803 | navegación | diaria | siempre que haya listas |
| ⋯ de la lista → `PlaylistMenu` (solo icono, cD = null) | Biblioteca > sección Listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:482-497 | acción secundaria | ocasional | solo en vista lista |
| Fila/tarjeta de álbum → `album/{id}` | Biblioteca > sección Listas (mezclada) | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:591-593 / :856-858 | navegación | diaria | siempre que haya álbumes |
| ⋯ del álbum → `AlbumMenu` (solo icono, cD = null) | Biblioteca > sección Listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryMixScreen.kt:570-585 | acción secundaria | ocasional | solo en vista lista |
| ▶ sobre la portada del álbum (solo icono, cD = null) | Biblioteca > tarjeta de álbum | app/src/main/kotlin/com/music/echo/ui/component/Items.kt:807-819 (desde LibraryMixScreen.kt:846) | acción primaria | diaria | solo en cuadrícula y solo si el álbum no suena |

### 17.1.3 Biblioteca > Canciones — `LibrarySongsScreen`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Canciones (chip con ✕; cD = "" vacío) | Canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:192-205 (✕ :199-202) | navegación | diaria | siempre |
| Me gusta (sub-filtro) | Canciones > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:209 | conmutador | diaria | siempre |
| Biblioteca (sub-filtro) | Canciones > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:210 | conmutador | diaria | siempre |
| Subido (sub-filtro) | Canciones > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:211 | conmutador | ocasional | siempre |
| Descargado (sub-filtro) | Canciones > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:212 | conmutador | diaria | siempre |
| Exportado (sub-filtro) | Canciones > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:213 | conmutador | ocasional | siempre · **fila 801:** solo los MP3 exportados cuyo archivo sigue en el teléfono; mientras se comprueban, la lista sale vacía (no la del filtro anterior) |
| Buscar en la biblioteca… (campo) | Canciones > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:225-244 (placeholder :239) | acción primaria | diaria | siempre |
| (borrar búsqueda) (solo icono, cD = null) | Canciones > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:234-236 | acción secundaria | diaria | solo si `searchQuery.isNotEmpty()` |
| (botón de orden) | Canciones > cabecera de lista | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:253-266 | acción secundaria | ocasional | siempre |
| Fecha añadida (orden) | Canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:260 | conmutador | ocasional | solo con el desplegable abierto |
| Nombre (orden) | Canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:261 | conmutador | ocasional | solo con el desplegable abierto |
| Artista (orden) | Canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:262 | conmutador | ocasional | solo con el desplegable abierto |
| Tiempo de reproducción (orden) | Canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:263 | conmutador | ocasional | solo con el desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-119 | conmutador | ocasional | siempre |
| «%d canciones» (contador) | Canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:270-278 | informativo | constante | siempre |
| Vista lista (solo icono, cD = null) | Canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:280-283 | conmutador | ocasional | siempre |
| Vista cuadrícula (solo icono, cD = null) | Canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:280-283 | conmutador | ocasional | siempre |
| "Aleatorio mejorado · X/Y reproducidas" (hardcoded en español) | Canciones > píldora | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:286-297 → EnhancedShuffleIndicator.kt:79 | informativo | constante | `libraryContextId != null` (sin búsqueda) + `EnhancedShuffleKey` ON + lista no vacía |
| Fila de canción → reproducir / pausar | Canciones > vista lista | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:369-382 | acción primaria | constante | solo en vista lista |
| ⋯ de canción → `SongMenu` (solo icono, cD = null) | Canciones > fila | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:349-364 | acción secundaria | diaria | solo en vista lista |
| Tarjeta de canción → reproducir / pausar | Canciones > cuadrícula | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:442-455 | acción primaria | constante | solo en cuadrícula |
| ✓ "Ya reproducida en aleatorio" (hardcoded, cD) + fila atenuada | Canciones > fila | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:346 → Items.kt:495-504 | informativo | constante | solo si la canción está en la memoria del contexto |
| Aleatorio (FAB, cD = null) | Canciones > FAB | app/src/main/kotlin/com/music/echo/ui/screens/library/LibrarySongsScreen.kt:502-507 (lista) / :510-515 (cuadrícula) | acción primaria | diaria | solo si `filteredSongs.isNotEmpty()` y `isScrollingUp` |

### 17.1.4 Biblioteca > Artistas — `LibraryArtistsScreen`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Artistas (chip con ✕; cD = "" vacío) | Artistas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:106-116 | navegación | diaria | siempre |
| Me gusta (sub-filtro) | Artistas > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:120 | conmutador | diaria | siempre |
| Biblioteca (sub-filtro) | Artistas > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:121 | conmutador | diaria | siempre |
| Buscar en la biblioteca… (campo) | Artistas > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:130-149 | acción primaria | diaria | siempre |
| (borrar búsqueda) (solo icono, cD = null) | Artistas > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:139-141 | acción secundaria | diaria | solo si `searchQuery.isNotEmpty()` |
| (botón de orden) | Artistas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:184-197 | acción secundaria | ocasional | siempre |
| Fecha añadida (orden) | Artistas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:191 | conmutador | ocasional | solo con el desplegable abierto |
| Nombre (orden) | Artistas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:192 | conmutador | ocasional | solo con el desplegable abierto |
| Número de canciones (orden) | Artistas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:193 | conmutador | ocasional | solo con el desplegable abierto |
| Tiempo de reproducción (orden) | Artistas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:194 | conmutador | ocasional | solo con el desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Artistas > cabecera | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-119 | conmutador | ocasional | siempre |
| «%d artistas» (contador) | Artistas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:201-209 | informativo | constante | siempre |
| Vista lista (solo icono, cD = null) | Artistas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:211-214 | conmutador | ocasional | siempre |
| Vista cuadrícula (solo icono, cD = null) | Artistas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:211-214 | conmutador | ocasional | siempre |
| Fila de artista → `artist/{id}` | Artistas > vista lista | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:259-265 → Library.kt:55-57 | navegación | diaria | solo en vista lista |
| ⋯ del artista → `ArtistMenu` (solo icono, cD = null) | Artistas > fila | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:36-51 | acción secundaria | ocasional | solo en vista lista |
| Tarjeta de artista → `artist/{id}` | Artistas > cuadrícula | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:318-324 → Library.kt:74-76 | navegación | diaria | solo en cuadrícula |
| No se han encontrado resultados | Artistas > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:247 / :306 | informativo | rara | lista vacía y hay texto de búsqueda |
| Los artistas de la biblioteca aparecerán aquí | Artistas > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryArtistsScreen.kt:248 / :307 | informativo | rara | lista vacía y búsqueda en blanco |

### 17.1.5 Biblioteca > Álbumes — `LibraryAlbumsScreen` (sin campo de búsqueda)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Álbumes (chip con ✕; cD = "" vacío) | Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:105-115 | navegación | diaria | siempre |
| Me gusta (sub-filtro) | Álbumes > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:119 | conmutador | diaria | siempre |
| Biblioteca (sub-filtro) | Álbumes > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:120 | conmutador | diaria | siempre |
| Subido (sub-filtro) | Álbumes > chips | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:121 | conmutador | ocasional | siempre |
| (botón de orden) | Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:163-179 | acción secundaria | ocasional | siempre |
| Fecha añadida (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:170 | conmutador | ocasional | solo con el desplegable abierto |
| Nombre (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:171 | conmutador | ocasional | solo con el desplegable abierto |
| Artista (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:172 | conmutador | ocasional | solo con el desplegable abierto |
| Año (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:173 | conmutador | ocasional | solo con el desplegable abierto |
| Número de canciones (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:174 | conmutador | ocasional | solo con el desplegable abierto |
| Duración (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:175 | conmutador | ocasional | solo con el desplegable abierto |
| Tiempo de reproducción (orden) | Álbumes > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:176 | conmutador | ocasional | solo con el desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-119 | conmutador | ocasional | siempre |
| «%d álbumes» (contador) | Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:183-187 | informativo | constante | siempre |
| Vista lista (solo icono, cD = null) — escribe `AlbumViewTypeKey`, que también gobierna el hub | Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:189-192 | conmutador | ocasional | siempre |
| Vista cuadrícula (solo icono, cD = null) — ídem | Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:189-192 | conmutador | ocasional | siempre |
| Fila de álbum → `album/{id}` | Álbumes > vista lista | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:241-249 → Library.kt:121-123 | navegación | diaria | solo en vista lista |
| ⋯ del álbum → `AlbumMenu` (solo icono, cD = null) | Álbumes > fila | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:102-117 | acción secundaria | ocasional | solo en vista lista |
| Tarjeta de álbum → `album/{id}` | Álbumes > cuadrícula | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:301-310 → Library.kt:147-149 | navegación | diaria | solo en cuadrícula |
| Los álbumes de la biblioteca aparecerán aquí | Álbumes > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryAlbumsScreen.kt:225 / :285 | informativo | rara | solo si `albums.isEmpty()` |

### 17.1.6 Biblioteca > Listas — `LibraryPlaylistsScreen` (sin conmutador lista/cuadrícula; la rama lista es inalcanzable)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (fila de chips de Biblioteca) | Listas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:310 / :442 (definidos en LibraryScreen.kt:74-97) | navegación | diaria | siempre |
| Buscar en tus playlists (campo) | Listas > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:235-259 (placeholder :255) | acción primaria | diaria | siempre; solo filtra las listas del usuario, no las automáticas |
| (borrar búsqueda) (solo icono, cD = null) | Listas > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:247-252 | acción secundaria | diaria | solo si hay texto |
| (botón de orden) | Listas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:264-277 | acción secundaria | ocasional | siempre |
| Fecha añadida (orden) | Listas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:271 | conmutador | ocasional | solo con el desplegable abierto |
| Nombre (orden) | Listas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:272 | conmutador | ocasional | solo con el desplegable abierto |
| Número de canciones (orden) | Listas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:273 | conmutador | ocasional | solo con el desplegable abierto |
| Fecha de actualización (orden) | Listas > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:274 | conmutador | ocasional | solo con el desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Listas > cabecera | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-119 | conmutador | ocasional | siempre |
| «%d listas de reproducción» (contador) | Listas > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:281-289 | informativo | constante | siempre |
| Canciones que me gustan (tarjeta) | Listas > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:468-474 (duplicado muerto :334-340) | navegación | diaria | solo si `ShowLikedPlaylistKey` ON |
| Descargado (tarjeta) | Listas > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:477-483 (muerto :343-349) | navegación | diaria | solo si `ShowDownloadedPlaylistKey` ON |
| Exportado (tarjeta) | Listas > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:486-492 (muerto :352-358) | navegación | ocasional | solo si `ShowExportedPlaylistKey` ON |
| En caché (tarjeta) | Listas > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:495-501 (muerto :361-367) | navegación | ocasional | solo si `ShowCachedPlaylistKey` ON |
| Subidas (tarjeta) | Listas > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:504-510 (muerto :370-376) | navegación | ocasional | solo si `ShowUploadedPlaylistKey` ON |
| Mi Top {N} (tarjeta) | Listas > rejilla de auto-listas | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:513-521 (muerto :379-387) | navegación | ocasional | solo si `ShowTopPlaylistKey` ON |
| "Playlists" (hardcoded, sin traducir) | Listas > cabecera de sección | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:531-536 (muerto :396-401) | informativo | constante | siempre |
| Tarjeta de lista → abrir lista | Listas > cuadrícula | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:550-556 → Library.kt:242-247 | navegación | diaria | bifurcación online/local |
| Fila de lista + ⋯ | Listas > vista lista (INALCANZABLE) | app/src/main/kotlin/com/music/echo/ui/screens/library/LibraryPlaylistsScreen.kt:415-421 | navegación | rara | rama muerta |

### 17.1.7 Local — `LocalSongScreen` (ruta `local_songs` y empotrada en el chip "Local")

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Local (título) | Local > barra superior grande | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:337-342 | informativo | constante | solo si `!isSearchActive` |
| (atrás) (solo icono, cD = null) | Local > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:345-350 | navegación | constante | `!isSearchActive`; empotrada vuelve al hub, en ruta propia `navigateUp` |
| Buscar (solo icono) | Local > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:353-358 | acción secundaria | diaria | solo si `!isSearchActive` |
| Ajustes (solo icono) — abre la hoja de escaneo | Local > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:359-364 | navegación | ocasional | solo si `!isSearchActive` |
| Buscar en la biblioteca… (campo) | Local > barra de búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:288-333 (placeholder :297) | acción primaria | diaria | solo si `isSearchActive` |
| Atrás (cD traducido) — cierra la búsqueda | Local > barra de búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:300-310 | navegación | diaria | solo si `isSearchActive` |
| Cerrar — borra el texto | Local > barra de búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:312-320 | acción secundaria | diaria | `isSearchActive` y texto no vacío |
| (acción "buscar" del teclado) | Local > barra de búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:292 | acción primaria | diaria | solo si `isSearchActive` |
| (botón de orden) | Local > tarjeta de controles | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:531 | acción secundaria | ocasional | siempre |
| Fecha de actualización (orden) | Local > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:538 | conmutador | ocasional | solo con el desplegable abierto |
| Nombre (orden) | Local > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:539 | conmutador | ocasional | solo con el desplegable abierto |
| Artista (orden) | Local > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:540 | conmutador | ocasional | solo con el desplegable abierto |
| Álbum (orden) | Local > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:541 | conmutador | ocasional | solo con el desplegable abierto. **Desde la fila 879:** dentro de cada álbum, disco y luego pista (lo que escribe el escaneo en `song_album_map.index`); «descendente» invierte solo el orden de los álbumes, nunca el de sus canciones |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Local > tarjeta de controles | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-119 | conmutador | ocasional | siempre |
| «%d canciones» | Local > tarjeta de controles | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:548-552 | informativo | constante | siempre |
| No se encontraron canciones locales | Local > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:580 | informativo | ocasional | lista vacía y búsqueda en blanco — sin botón |
| Abre los ajustes desde la barra superior y ejecuta un escaneo del dispositivo… | Local > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:589 | informativo | ocasional | ídem |
| No hay canciones locales que coincidan | Local > estado vacío de búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:582 | informativo | ocasional | lista vacía y hay texto |
| Prueba con otro nombre de canción, artista o álbum. | Local > estado vacío de búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:591 | informativo | ocasional | ídem |
| Fila de canción → reproducir / pausar | Local > lista | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:449-465 | acción primaria | constante | cola "Local" o "Canciones buscadas" (:455-459) |
| ⋯ de canción → `SongMenu` (solo icono, cD = null) | Local > fila | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:429-444 | acción secundaria | diaria | siempre |
| Escanear canciones locales (título de la hoja) | Local > hoja de escaneo | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:716 | informativo | ocasional | solo con la hoja abierta |
| Actualiza las canciones de este dispositivo y los metadatos de la biblioteca local. | Local > hoja de escaneo | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:725 | informativo | ocasional | solo con la hoja abierta |
| Escaneando dispositivo… (banner) | Local > hoja de escaneo | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:750-760 | informativo | rara | solo si `scanState.isScanning` |
| Acceso al almacenamiento + Permitido / No permitido | Local > hoja > fila de estado | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:773-820 | informativo | ocasional | siempre en la hoja |
| Último escaneo + estado dinámico — «Último escaneo: N canciones encontradas, M eliminadas» y, solo si las hay, «· V vídeos (en Vídeos exportados)», «· U omitidas (formato no compatible)», «· C omitidas (demasiado cortas o sin duración)» (fila 855: N son los audios que lista Local, ya no audios + vídeos) | Local > hoja | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:833-850 (texto :650-660) | informativo | ocasional | siempre en la hoja; cada añadido solo si su cuenta es > 0 |
| «N canciones locales ya no están en el teléfono… y se conservan» (fila 694) | Local > hoja | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:1209-1216 | informativo | rara | solo si el último escaneo conservó canciones que no ve y no hay error |
| «Quitar de Aura las canciones locales que ya no están en el teléfono» → diálogo de confirmación («Quitar» / «Cancelar») (fila 694) | Local > hoja | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:1218-1248 | acción destructiva | rara | solo si el último escaneo conservó canciones (escaneo vacío o volumen ausente); borra solo al confirmar |
| Filtros de escaneo | Local > hoja | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:849-853 | informativo | ocasional | siempre en la hoja |
| Los cambios se aplican la próxima vez que escanees este dispositivo. | Local > hoja | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:855-858 | informativo | ocasional | siempre en la hoja |
| Excluir canciones cortas | Local > hoja > tarjeta de duración | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:862 | informativo | ocasional | siempre en la hoja |
| Omite las canciones más cortas que la duración seleccionada. | Local > hoja > tarjeta de duración | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:863 | informativo | ocasional | siempre en la hoja |
| Desactivado / «%d segundos» (valor actual) | Local > hoja > tarjeta de duración | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:622-626, :865-870 | informativo | ocasional | "Desactivado" si el valor ≤ 0 (reutiliza `R.string.dark_theme_off`) |
| (deslizador de duración mínima, 0-180 s, 11 pasos) | Local > hoja > tarjeta de duración | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:871-878 | conmutador | ocasional | deshabilitado mientras escanea (:876) |
| Carpetas excluidas | Local > hoja > tarjeta de carpetas | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:883 | informativo | ocasional | siempre en la hoja |
| Omite las canciones guardadas en carpetas que coincidan con cualquiera de estas rutas. | Local > hoja > tarjeta de carpetas | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:884 | informativo | ocasional | siempre en la hoja |
| Añadir carpeta — abre el selector SAF | Local > hoja > tarjeta de carpetas | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:885-890 (lanzador :248-261) | acción secundaria | rara | no hace nada mientras escanea (:887). **Fila 881:** guarda el permiso de lectura de la carpeta elegida y el escaneo la recorre de verdad (también encuentra el audio que MediaStore no indexa, p. ej. en una carpeta con `.nomedia`); las carpetas elegidas antes de este cambio solo filtran por ruta hasta volver a elegirlas |
| Aún no hay carpetas excluidas. | Local > hoja > tarjeta de carpetas | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:892-897 | informativo | rara | solo si no hay carpetas |
| (chip de carpeta excluida con la ruta) | Local > hoja > tarjeta de carpetas | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:905-916 → :1114-1161 | informativo | rara | una por carpeta |
| (✕ quitar carpeta) (solo icono, cD = null) | Local > hoja > chip de carpeta | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:908-915 / :1140-1157 | destructiva | rara | deshabilitado mientras escanea; quita también la carpeta de las que se recorren (fila 881, `:323-330`) |
| Escanear dispositivo (botón principal) | Local > hoja > botón inferior | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:926-986 (texto :663) | acción primaria | ocasional | solo con permiso; deshabilitado mientras escanea |
| Permitir (botón principal) | Local > hoja > botón inferior | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:926-986 (texto :665) | acción primaria | rara | solo si NO hay permiso |
| **Auto-escaneo al conceder el permiso** *(sin segundo toque: conceder el permiso del sistema arranca el escaneo solo)* | Local > hoja de escaneo | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:226-234 (acción primaria de la hoja :310-317) | acción primaria | rara | solo la primera vez — añadido v2.0.16 |
| Escaneando dispositivo… (texto del botón) | Local > hoja > botón inferior | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:977 | informativo | rara | solo si escanea |
| **Volver a leer todos los archivos** (escaneo completo) + «El escaneo solo vuelve a abrir los archivos que cambiaron desde el anterior. Úsalo si una canción sigue mostrando datos antiguos.» (fila 881: «Escanear dispositivo» ya es incremental) | Local > hoja > bajo el botón principal | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:1189-1204 | acción secundaria | rara | solo con permiso; deshabilitado mientras escanea — añadido beta 3 de 7 |
| **Escaneo automático** *(sin botón: al abrir la app y tras un cambio de MediaStore, 30 s después del último aviso; solo si ya usas música local y hay permiso; nunca quita canciones, solo las añade, las actualiza o las muda)* | (fondo) | app/src/main/kotlin/com/music/echo/localmedia/LocalLibraryAutoScan.kt | informativo | rara | fila 881 |
| (banner de error crudo) | Local > hoja > pie | app/src/main/kotlin/com/music/echo/ui/screens/library/LocalSongScreen.kt:988-1019 | informativo | rara | solo si `scanState.errorMessage != null` |

### 17.1.8 Álbumes favoritos — `FavoriteAlbumsScreen` (ruta `favorite_albums`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Álbumes favoritos (título) | Álbumes favoritos > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/FavoriteAlbumsScreen.kt:63 | informativo | constante | siempre |
| (atrás) (solo icono, cD = null) | Álbumes favoritos > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/FavoriteAlbumsScreen.kt:65-70 | navegación | constante | siempre |
| Los álbumes de la biblioteca aparecerán aquí | Álbumes favoritos > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/FavoriteAlbumsScreen.kt:89-93 | informativo | rara | solo si `albums.isEmpty()` — sin botón |
| Tarjeta de álbum → `album/{id}` | Álbumes favoritos > rejilla | app/src/main/kotlin/com/music/echo/ui/screens/library/FavoriteAlbumsScreen.kt:102-110 → Library.kt:147-149 | navegación | diaria | siempre que haya álbumes |
| ⋯ del álbum (pulsación larga → `AlbumMenu`) | Álbumes favoritos > tarjeta | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:150-158 | acción secundaria | ocasional | siempre |
| ▶ sobre la portada (solo icono, cD = null) | Álbumes favoritos > tarjeta | app/src/main/kotlin/com/music/echo/ui/component/Items.kt:807-819 | acción primaria | diaria | solo si el álbum no suena |

### 17.1.9 Novedades — `ReleaseRadarScreen` (ruta `release_radar`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Novedades (título) | Novedades > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt:77 | informativo | constante | siempre |
| (atrás) (solo icono, cD = null) | Novedades > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt:79-84 | navegación | constante | siempre |
| Actualizando… (solo icono; es el cD del botón refrescar) | Novedades > acciones | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt:87-101 (cD :99) | acción secundaria | ocasional | siempre; lanza `ReleaseRadarWorker.runNow` + Toast |
| Aún no hay novedades | Novedades > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt:117-120 | informativo | ocasional | solo si `releases.isEmpty()` — sin botón |
| Estás al día (2026-11-23, fila 674) | Novedades > estado vacío (esta pantalla y la pestaña Novedades, `AuraNovedadesScreen`) | `ReleaseRadarScreen.kt` (`caughtUp`), `ui/newui/AuraNovedadesScreen.kt` (`radarCaughtUp`) | informativo | ocasional | en lugar de «Aún no hay novedades» cuando el radar ya tuvo estrenos y todos están vistos y escuchados o pasaron de 60 días; la pestaña conserva «Reintentar» |
| Fila de estreno → `album/{playId}` | Novedades > lista | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt:128-141 (nav :137-139) | navegación | diaria | la fila es clicable siempre, pero solo navega si `playId` no está en blanco |
| Título + "Tipo · Artista · Año" — el tipo (Sencillo/EP/Álbum) es el MISMO texto que las tarjetas de Novedades (`novedadesTypeLabel(auraContentKind(…))` con `NovedadesShelves.typeHint(item.type)`, filas 653/710/773); es la pantalla a la que lleva la notificación del radar | Novedades > fila | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt (`typeLabel`) | informativo | constante | siempre |
| Reproducir (solo icono) — reproduce el estreno completo | Novedades > fila | app/src/main/kotlin/com/music/echo/ui/screens/library/ReleaseRadarScreen.kt:176-204 (cD :202) | acción primaria | diaria | solo si `item.playId.isNotBlank()` |

---

## 17.2 ARTISTA

`isGuest` = invitado en sala de Escuchar Juntos (ArtistScreen.kt:169). `showLocal` (:225) = artista local o fila de biblioteca sin página de YouTube.

### 17.2.1 Artista — `ArtistScreen` (ruta `artist/{artistId}`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| No se pudo cargar el artista. Revisa tu conexión. | Artista > error | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:247 | informativo | rara | `artistPage == null && !showLocal && hasFailed` |
| Reintentar | Artista > error | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:251-253 | acción primaria | rara | ídem |
| (vídeo de fondo del artista, clic SIN efecto) | Artista > hero | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:387-391 | acción secundaria (NO-OP) | ocasional | `showArtistBackgroundVideo` y hay `backgroundVideoUrl` |
| (miniatura de vídeo 45×45 → reproduce radio/vídeo) (solo icono, cD = null) | Artista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:432-444 | acción primaria | ocasional | `showArtistVideo` + sin vídeo de fondo + `artistVideoUrl != null` + `radioEndpoint != null` |
| Nombre del artista (o "Unknown" hardcoded) | Artista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:452-460 | informativo | constante | siempre |
| «N Suscriptores» (chip) | Artista > chips | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:472-495 (:488) | informativo | constante | `ShowArtistSubscriberCountKey` ON y hay dato |
| «N Mensuales» (chip) | Artista > chips | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:500-523 (:516) | informativo | constante | `ShowMonthlyListenersKey` ON y hay dato |
| Acerca de | Artista > descripción | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:538-543 | informativo | ocasional | `!showLocal && showArtistDescription && artistPage != null` y hay descripción |
| (descripción expandible + Mostrar más/menos + enlaces) | Artista > descripción | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:545-554 → ExpandableText.kt:85-112 | conmutador / navegación | ocasional | solo si desborda 3 líneas |
| Suscribirme / Suscrito | Artista > botonera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:569-626 (etiqueta :615-621) | conmutador | diaria | siempre; texto según `bookmarkedAt != null` |
| Radio | Artista > botonera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:631-655 (:650) | acción primaria | diaria | `!showLocal && !isGuest` y `radioEndpoint != null` |
| Aleatorio (endpoint de YouTube) | Artista > botonera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:662-690 (:685) | acción primaria | diaria | `!showLocal && !isGuest` y `shuffleEndpoint != null` |
| Aleatorio (catálogo local, memoria `AR:`) | Artista > botonera (rama else) | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:738-760 (:755) | acción primaria | diaria | (`showLocal` o sin `shuffleEndpoint`) + `allLibrarySongs.isNotEmpty()` + `!isGuest` |
| Canciones (título de sección + flecha "ver todo") | Artista > sección biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:772-780 | navegación | diaria | `showLocal && librarySongs.isNotEmpty()` |
| **«En tu móvil»** y **«En tu nube»** (dos títulos de sección en lugar de «Canciones», misma flecha «ver todo») (fila 894) | Artista (interfaz Aura, `ui/newui/AuraArtistScreen.kt`, rama `showLocal`) | AuraArtistScreen.kt (`songSections`) | navegación | ocasional | solo cuando el artista tiene canciones del móvil Y de la nube; si no, «Canciones» como siempre. Con las dos, las canciones en línea de la biblioteca (me gusta, listas, descargas) van en una tercera sección «Canciones», nunca bajo «En tu móvil». Todas las copias se listan; al tocar una, suena la mejor copia de esa canción (`BestSourcePolicy`) |
| **«Videos musicales»** (estantería; dueño 2026-12-03) — los videos oficiales del artista: la estantería de vídeos de YouTube Music («Vídeos» / «Videos oficiales», conserva su título y su «ver todos») con los de la estantería «Music Videos» de la página pública de Apple Music unidos detrás, cada uno emparejado con su vídeo oficial de YouTube; sin pareja no sale, ninguno dos veces. Tocar uno lo reproduce en modo vídeo (el que ya suena como audio pasa a vídeo sin pausarse) | Artista (interfaz Aura `ui/newui/AuraArtistScreen.kt` y TV `ui/tv/TvArtistScreen.kt`) | `ui/screens/artist/ArtistMusicVideos.kt` (`withAppleVideos`, `isMusicVideosShelf`), `ui/newui/ArtistMusicVideosUi.kt` | acción primaria | ocasional | página en línea; con «Ocultar vídeos» activo no se añade ninguno de Apple; si la página no trae estantería de vídeos y Apple sí tiene alguno emparejado, sale una nueva titulada «Videos musicales» (su «ver todos» abre esos mismos videos en rejilla, y allí también se reproducen en modo vídeo). El «ver todos» de la de YouTube Music sigue abriendo la lista de YouTube Music, que puede no traer los añadidos de Apple |
| Fila de canción local → reproducir / pausar | Artista > canciones (biblioteca) | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:817-830 | acción primaria | constante | ídem; oculta explícitas si `HideExplicitKey` ON (:782-786) |
| ⋯ de canción → `SongMenu` (solo icono, cD = null) | Artista > canciones (biblioteca) | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:798-813 | acción secundaria | diaria | ídem |
| Álbumes (título de sección + flecha) | Artista > sección biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:848-856 | navegación | ocasional | `showLocal && libraryAlbums.isNotEmpty()` |
| Tarjeta de álbum local → `album/{id}` | Artista > carrusel de álbumes | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:877-880 | navegación | diaria | ídem |
| ▶ sobre la portada (solo icono, cD = null) | Artista > carrusel de álbumes | app/src/main/kotlin/com/music/echo/ui/component/Items.kt:807-819 | acción primaria | ocasional | solo si el álbum no suena |
| Título de sección de YouTube (dinámico) + flecha "ver todo" | Artista > secciones online | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:901-919 | navegación | diaria | `!showLocal` y sección no vacía; va a `artist/{id}/items` si hay `moreEndpoint`, si no a `artist/section_buffer` |
| Fila de canción de YouTube → reproducir la sección desde ahí | Artista > sección de canciones online | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:958-978 | acción primaria | constante | `!showLocal` y todos los items son `SongItem` con `album != null` |
| ⋯ → `YouTubeSongMenu` (solo icono, cD = null) | Artista > sección de canciones online | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:940-955 | acción secundaria | diaria | ídem |
| Tarjeta de sección online → reproducir / abrir álbum / artista / lista | Artista > carruseles online | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:1017-1032 | navegación / acción primaria | constante | `!showLocal` y la sección no es 100 % canciones-con-álbum |
| (atrás) (solo icono, cD = null) | Artista > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:1225-1233 | navegación | constante | siempre |
| (copiar enlace → Toast "Enlace copiado al portapapeles") (solo icono, cD = null) | Artista > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:1236-1250 (toast :1242) | acción secundaria | ocasional | siempre visible; solo actúa si hay `shareLink` |
| Título de la barra (nombre) | Artista > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistScreen.kt:1223 | informativo | constante | solo tras desplazar > 100 px |

### 17.2.2 Artista > lista completa de sección — `ArtistItemsScreen` (ruta `artist/{artistId}/items?browseId=…&params=…`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Reintentar | Sección completa > error | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:133-135 | acción primaria | rara | `itemsPage == null && hasFailed` |
| Fila de canción → reproducir | Sección completa > vista lista | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:202-221 | acción primaria | constante | solo en vista lista (el primer item es `SongItem`) |
| Fila de álbum/artista/lista → navegar | Sección completa > vista lista | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:217-219 | navegación | ocasional | ídem |
| ⋯ del item (solo icono, cD = null) | Sección completa > fila | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:160-198 | acción secundaria | diaria | solo en vista lista |
| Tarjeta de item → reproducir / navegar | Sección completa > cuadrícula | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:265-278 | navegación / acción primaria | constante | solo en cuadrícula; orden fijo por año desc. (:249) |
| (atrás) (solo icono, cD = null) | Sección completa > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:328-336 | navegación | constante | siempre |
| Título de la barra (título de sección de YouTube) | Sección completa > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistItemsScreen.kt:326 | informativo | constante | siempre |

### 17.2.3 Artista > canciones — `ArtistSongsScreen` (ruta `artist/{artistId}/songs`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (botón de orden) | Artista > canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:109-122 | navegación | diaria | siempre |
| Fecha añadida (orden) | Artista > canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:116 | conmutador | diaria | solo con el desplegable abierto |
| Nombre (orden) | Artista > canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:117 | conmutador | diaria | solo con el desplegable abierto |
| Tiempo de reproducción (orden) | Artista > canciones > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:118 | conmutador | diaria | solo con el desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Artista > canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:85-118 | conmutador | diaria | siempre |
| «%d canciones» | Artista > canciones > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:126-129 | informativo | constante | siempre |
| **Renglón Apple** de canción → reproducir toda la lista desde ahí | Artista > canciones | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:140-190 (fila `AuraSongRow` dentro de `AuraAppleListRowFrame`; misma estética que Local — petición del dueño, v2.0.16) | acción primaria | constante | cola "Todas las canciones" (:164) |
| ⋯ de canción + pulsación larga → `SongMenu` | Artista > canciones > fila | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:171-189 | acción secundaria | diaria | siempre |
| (atrás) (solo icono, cD = null) | Artista > canciones > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:195-208 | navegación | constante | siempre |
| Aleatorio (FAB, memoria `AR:`) (cD = null) | Artista > canciones > FAB | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistSongsScreen.kt:210-242 | acción primaria | diaria | solo mientras `isScrollingUp` |

### 17.2.4 Artista > álbumes — `ArtistAlbumsScreen` (ruta `artist/{artistId}/albums`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (foto circular del artista) | Artista > álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsScreen.kt:130-139 | informativo | constante | solo si hay `thumbnailUrl` |
| Álbumes (título) | Artista > álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsScreen.kt:142-146 | informativo | constante | siempre |
| «%d álbumes» | Artista > álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsScreen.kt:147-151 | informativo | constante | siempre |
| Tarjeta de álbum → `album/{id}` | Artista > álbumes (cuadrícula) | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsScreen.kt:161-170 → Library.kt:147-149 | navegación | constante | orden fijo por año desc. (:157); subtítulo solo el año (:168) |
| ▶ sobre la portada (solo icono, cD = null) | Artista > álbumes > tarjeta | app/src/main/kotlin/com/music/echo/ui/component/Items.kt:807-819 | acción primaria | diaria | solo si el álbum no suena |
| (atrás) (solo icono, cD = null) | Artista > álbumes > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsScreen.kt:177-185 | navegación | constante | siempre |

### 17.2.5 Sección de artista en cuadrícula — `ArtistAlbumsGridScreen` (ruta `artist/section_buffer`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Título de la barra (`ArtistSectionBuffer.title`) | Sección en cuadrícula > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsGridScreen.kt:68 | informativo | constante | siempre |
| (atrás) (solo icono, cD = null) | Sección en cuadrícula > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsGridScreen.kt:70-72 | navegación | constante | siempre |
| Tarjeta de item → reproducir / abrir álbum / artista / lista | Sección en cuadrícula | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsGridScreen.kt:106-115 | navegación / acción primaria | constante | orden fijo por año desc. (:90) |
| (pulsación larga SIN efecto) | Sección en cuadrícula > tarjeta | app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistAlbumsGridScreen.kt:116 | — | — | `onLongClick = {}` (ver MUERTO) |

---

## 17.3 ÁLBUM — `AlbumScreen` (ruta `album/{albumId}`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (atrás) (solo icono, cD = null) | Álbum > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:991-1009 | navegación | constante | solo si `!inSelectMode` |
| Compartir (solo icono) | Álbum > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:1064-1087 (cD :1084) | acción secundaria | ocasional | `!inSelectMode` y `albumWithSongs != null` |
| Más opciones (solo icono) → `AlbumMenu` | Álbum > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:1089-1109 (cD :1106) | acción secundaria | diaria | ídem |
| «%d seleccionadas» | Álbum > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:979 | informativo | ocasional | solo en modo selección |
| (✕ cerrar selección) (cD = null) | Álbum > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:984-989 | navegación | ocasional | modo selección |
| (casilla seleccionar todo / ninguno) | Álbum > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:1014-1024 | conmutador | ocasional | modo selección |
| (⋯ acciones de selección → `SelectionSongMenu`) (cD = null) | Álbum > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:1025-1043 | acción primaria | ocasional | modo selección; deshabilitado si la selección está vacía |
| (portada, no clicable) | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:293-298 | informativo | constante | con datos |
| (Canvas animado del álbum) | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:300-307 | informativo | constante | `AlbumCanvasEnabledKey` ON (OFF con Ahorro de datos) y hay `canvasArtwork` |
| Título del álbum | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:375-385 / :457-465 | informativo | constante | con datos |
| Fila artista (foto + nombre) → `artist/{id}` | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:387-412 | navegación | diaria | solo si hay 1 artista |
| "Por " + artistas (cada nombre enlaza) | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:722-744 | navegación | ocasional | solo si hay varios artistas |
| "Álbum • año • N Tracks • Xh Ym" ("Tracks"/"h"/"m" hardcoded en inglés) | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:353-367 (render :419-424 / :473-478) | informativo | constante | con datos |
| Explícito (insignia) | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:431-442 / :485-496 | informativo | ocasional | solo si `album.explicit` |
| Guardar / Guardado (solo icono ♥) | Álbum > botonera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:513-551 (cD :542) | conmutador | diaria | con datos |
| Reproducir / Pausar | Álbum > botonera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:554-613 (:604-606) | acción primaria | constante | con datos |
| Aleatorio (solo icono; memoria `AL:`) | Álbum > botonera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:663-680 (cD :675) | acción primaria | diaria | con datos |
| Acerca de (título) | Álbum > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:699-705 | informativo | constante | con datos |
| Descripción + Mostrar más/menos + enlaces | Álbum > Acerca de | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:707-716 → ExpandableText.kt:97-112 | conmutador / navegación | ocasional | texto de YouTube o texto estático hardcoded en inglés (:688-692) |
| Canciones (título de sección) | Álbum > lista | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:752-755 | informativo | constante | `filteredSongs.isNotEmpty()` |
| Fila de canción → reproducir / pausar / marcar | Álbum > lista | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:806-823 | acción primaria | constante | en selección alterna la casilla |
| (casilla de la fila) | Álbum > fila | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:779-782 | conmutador | ocasional | solo en modo selección |
| ⋯ de canción → `SongMenu` (cD = null) | Álbum > fila | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:784-799 | acción secundaria | diaria | solo si `!inSelectMode` |
| Otras versiones (título) | Álbum > sección | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:838-841 | informativo | ocasional | `otherVersions.isNotEmpty()` |
| Tarjeta → `album/{id}` | Álbum > Otras versiones | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:851-872 | navegación | ocasional | ídem |
| Lanzamientos para ti (título) | Álbum > sección | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:880-883 | informativo | ocasional | `releasesForYou.isNotEmpty()` |
| Tarjeta → `album/{id}` | Álbum > Lanzamientos para ti | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:893-914 | navegación | ocasional | ídem |
| Este álbum ya no está disponible. | Álbum > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:934-937 | informativo | rara | solo si `notFound` |
| No se pudo cargar el álbum. Revisa tu conexión. | Álbum > error | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:951-955 | informativo | rara | `hasFailed && !notFound` |
| Reintentar | Álbum > error | app/src/main/kotlin/com/music/echo/ui/screens/AlbumScreen.kt:956-958 | acción primaria | rara | ídem |

---

## 17.4 LISTAS DE REPRODUCCIÓN

### 17.4.1 Lista local — `LocalPlaylistScreen` (ruta `local_playlist/{playlistId}`) — barra, lista y pie

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «%d seleccionadas» | Lista local > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:894 | informativo | ocasional | solo en modo selección |
| Buscar (campo) | Lista local > barra superior (búsqueda) | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:896-918 (:901) | acción primaria | diaria | solo si `isSearching` |
| Nombre de la lista (título al desplazar) | Lista local > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:919-921 | informativo | constante | `firstVisibleItemIndex > 0` y ni búsqueda ni selección |
| (✕ cerrar selección) (cD = null) | Lista local > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:925-930 | navegación | ocasional | modo selección |
| (atrás / salir de la búsqueda) (cD = null) | Lista local > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:932-951 | navegación | constante | solo si `!inSelectMode` |
| (casilla seleccionar todo / ninguno) | Lista local > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:956-966 | conmutador | ocasional | modo selección |
| (⋯ acciones de selección → `SelectionSongMenu`) (cD = null) | Lista local > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:967-988 | acción primaria | ocasional | deshabilitado si la selección está vacía |
| (lupa: buscar dentro de la lista) (cD = null) | Lista local > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:991-998 | navegación | diaria | `!inSelectMode && !isSearching` |
| La lista de reproducción está vacía | Lista local > estado vacío | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:595-601 | informativo | rara | `songCount == 0 && remoteSongCount == 0` |
| (botón de orden) | Lista local > fila de controles | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:630-645 | acción secundaria | ocasional | solo si la lista no está vacía |
| Orden personalizado | Lista local > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:637 | conmutador | ocasional | siempre |
| Fecha añadida | Lista local > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:638 | conmutador | ocasional | siempre |
| Nombre | Lista local > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:639 | conmutador | ocasional | siempre |
| Artista | Lista local > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:640 | conmutador | ocasional | siempre |
| Tiempo de reproducción | Lista local > desplegable de orden | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:641 | conmutador | ocasional | siempre |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Lista local > fila de controles | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:84-119 | conmutador | ocasional | solo si `sortType != CUSTOM`; con orden personalizado pasa a "Show sort options" |
| "Lock playlist" / "Unlock playlist" (hardcoded, sin traducir) — candado que bloquea la reordenación | Lista local > fila de controles | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:646-671 (texto :647) | conmutador | ocasional | solo si `editable` |
| Fila de canción → reproducir / pausar / marcar | Lista local > lista | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:794-814 | acción primaria | constante | en selección alterna la casilla |
| (casilla de la fila) | Lista local > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:753-756 | conmutador | ocasional | solo en modo selección |
| ⋯ de canción → `SongMenu` (con contexto de lista) (cD = null) | Lista local > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:758-775 | acción secundaria | diaria | solo si `!inSelectMode` |
| (asa de arrastre) (cD = null; `onClick` vacío intencional, el gesto es `draggableHandle`) | Lista local > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:777-787 | acción secundaria | ocasional | `sortType == CUSTOM && !locked && !inSelectMode && !isSearching && editable` |
| (marca "ya reproducida" del Aleatorio Mejorado) | Lista local > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:746 | informativo | diaria | memoria `PL:{id}` + `EnhancedShuffleKey` ON |
| Agregar música | Lista local > pie | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:843-850 → AddMusicComponents.kt:66-88 | acción primaria | diaria | `editable && !isSearching && !inSelectMode` |
| (sección Canciones sugeridas) | Lista local > pie | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:852-859 | acción secundaria | diaria | ídem |
| (sección Artistas destacados) | Lista local > pie | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:860-866 | navegación | ocasional | ídem |

### 17.4.1b Lista local > cabecera — `LocalPlaylistHeader`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Portada / mosaico 2×2 / placeholder | Lista local > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1222-1356 | informativo | constante | siempre |
| (lápiz sobre la portada) (cD = null) | Lista local > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1247-1289 / :1311-1353 | acción secundaria | rara | solo si `editable`; abre `CustomThumbnailMenu` si ya hay portada personalizada, si no el diálogo de aviso |
| Nombre de la lista | Lista local > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1360-1368 | informativo | constante | siempre |
| «%d canciones • duración» | Lista local > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1373-1388 | informativo | constante | duración solo si `playlistLength > 0` |
| Reproducir | Lista local > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1401-1432 (:1428) | acción primaria | constante | siempre |
| Aleatorio (memoria `PL:`) | Lista local > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1464-1489 (:1483) | acción primaria | constante | siempre |
| (⋯ menú de la lista) (cD = null) | Lista local > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1492-1589 | acción secundaria | diaria | siempre |
| "Aleatorio mejorado · X/Y reproducidas" (hardcoded en español) | Lista local > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1594-1604 | informativo | constante | `EnhancedShuffleKey` ON y hay canciones |
| Acerca de + descripción (texto hardcoded en inglés) + Mostrar más/menos | Lista local > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1608-1633 | informativo / conmutador | constante | descripción siempre visible |

### 17.4.1c Lista local > menú ⋯ — `LocalPlaylistMenu` (`ui/menu/PlaylistScreenMenus.kt`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Editar / *Editar lista de reproducción* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:93-108 (cableado LocalPlaylistScreen.kt:1501) | acción secundaria | ocasional | siempre |
| Editar con IA / *Describe un cambio y revísalo antes de aplicarlo* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:110-127 (gate LocalPlaylistScreen.kt:353) | acción secundaria | ocasional | `aiPlaylistEnabled && editable && browseId == null` |
| Sincronizar / *Sincronizar lista de reproducción con tu cuenta de Google* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:130-147 | acción secundaria | ocasional | solo si `browseId != null` |
| Añadir a la cola / *Añadir al final de la cola* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:149-166 | acción secundaria | ocasional | solo si `!isGuest` |
| Descargar / *Descargar todas las canciones para reproducirlas sin conexión* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:74-87 | acción secundaria | ocasional | `downloadState` ni COMPLETED ni DOWNLOADING |
| Descargando / *La descarga está en proceso* (tocar = cancelar) | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:60-73 | destructiva | rara | `downloadState == QUEUED/DOWNLOADING` |
| Eliminar descarga / *Eliminar todas las canciones descargadas de esta lista de reproducción* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:46-59 | destructiva | ocasional | `downloadState == COMPLETED` |
| Compartir / *Compartir esta lista de reproducción con otros* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:170-196 | acción secundaria | ocasional | siempre |
| Eliminar / *Eliminar esta lista de reproducción de forma permanente* | Lista local > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:198-213 | destructiva | rara | siempre |

### 17.4.1d Lista local > diálogos propios

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Editar lista de reproducción (título) + campo + Cancelar/Aceptar | Diálogo renombrar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:315-345 (título :324) | acción primaria | ocasional | "Aceptar" deshabilitado si el nombre está vacío; renombra también en YouTube si hay `browseId` (:340) |
| ¿Realmente quiere quitar todas las canciones … del almacenamiento de canciones descargadas? | Diálogo quitar descarga | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:376-383 | informativo | rara | `showRemoveDownloadDialog` |
| Cancelar | Diálogo quitar descarga | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:386-390 | acción secundaria | rara | ídem |
| Aceptar | Diálogo quitar descarga | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:392-411 | destructiva | rara | además vacía la lista si `!editable` (:395-399) |
| ¿Confirma que quiere eliminar la lista de reproducción «%s»? | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:448-455 | informativo | rara | `showDeletePlaylistDialog` |
| Esta lista solo existe en Aura … así que no hay nada que eliminar allí. | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:460-468 | informativo | rara | solo si `browseId == null` |
| Eliminar también de YouTube | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:473-495 | destructiva | rara | solo si `browseId != null` |
| Solo eliminar de la app | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:496-504 | destructiva | rara | solo si `browseId != null` |
| Cancelar | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:508-514 | acción secundaria | rara | siempre |
| Aceptar (eliminar lista local) | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:516-525 | destructiva | rara | solo si `browseId == null` |
| La lista se eliminó de la app, pero YouTube rechazó eliminarla de tu cuenta. (Toast) | Diálogo eliminar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:482-486 | informativo | rara | fallo del borrado remoto |
| Editar la portada de la lista de reproducción + Nota: Tu cuenta debe estar vinculada… + Después de seleccionar una imagen, espera… + Cancelar/Aceptar | Diálogo aviso de portada | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1182-1207 | informativo / acción primaria | rara | la "Nota" solo si `browseId != null` |
| Elija de la biblioteca | Menú de portada personalizada | app/src/main/kotlin/com/music/echo/ui/menu/CustomThumbnailMenu.kt:38-52 (cableado LocalPlaylistScreen.kt:1255-1259 / :1319-1323) | acción primaria | rara | `editable` y ya hay portada personalizada |
| Eliminar imagen personalizada | Menú de portada personalizada | app/src/main/kotlin/com/music/echo/ui/menu/CustomThumbnailMenu.kt:54-69 | destructiva | rara | ídem |
| Inicia sesión con tu cuenta de Google (Toast) | Menú ⋯ > Sincronizar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1506-1510 | informativo | rara | `browseId != null` y NO `isLoggedIn` |
| Sincronizando… (Toast) | Menú ⋯ > Sincronizar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1512-1516 | informativo | ocasional | al lanzar la sincronización |
| Lista de reproducción sincronizada / No se pudo sincronizar (snackbar) | Menú ⋯ > Sincronizar | app/src/main/kotlin/com/music/echo/ui/screens/playlist/LocalPlaylistScreen.kt:1523-1529 | informativo | ocasional | al terminar |

### 17.4.2 Lista online — `OnlinePlaylistScreen` (ruta `online_playlist/{playlistId}`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (atrás / cerrar) (cD = null) | Lista online > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:517-540 | navegación | constante | icono `close` si `inSelectMode` |
| Buscar (solo icono, cD = null) | Lista online > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:574-581 | acción secundaria | ocasional | `!inSelectMode && !isSearching` |
| Buscar (campo, placeholder) | Lista online > barra superior (búsqueda) | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:479-501 | acción secundaria | ocasional | solo si `isSearching` |
| «%d canciones» (contador de selección) | Lista online > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:474-477 | informativo | ocasional | modo selección |
| (casilla seleccionar todo / ninguno) | Lista online > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:544-554 | conmutador | ocasional | modo selección |
| (⋯ → `YouTubeSelectionSongMenu`) (cD = null) | Lista online > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:555-572 | acción secundaria | ocasional | deshabilitado si la selección está vacía |
| Título de la lista (barra) | Lista online > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:503-513 | informativo | constante | solo tras desplazar (`!transparentAppBar`) |
| No se pudo cargar la lista. Revisa tu conexión. | Lista online > error | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:285 | informativo | rara | `playlist == null && !isLoading` |
| (causa cruda del error) | Lista online > error | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:292-297 | informativo | rara | ídem |
| Reintentar | Lista online > error | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:300-302 | acción primaria | rara | ídem |
| (portada grande + fondo desenfocado) | Lista online > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:635-642, :660-670 | informativo | constante | 320 dp máx. en pantalla ancha |
| Título de la lista (cabecera) | Lista online > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:681-687 | informativo | constante | siempre |
| Guardar / Guardado (guardar la lista en la biblioteca) | Lista online > botones principales | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:701-785 (:778-783) | conmutador | ocasional | deshabilitado salvo `songs.isNotEmpty() \|\| dbPlaylist != null` |
| Reproducir / Pausar | Lista online > botones principales | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:788-829 (:822-827) | acción primaria | constante | siempre |
| Compartir (solo icono) | Lista online > botones principales | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:832-856 | acción secundaria | ocasional | siempre |
| "Explicit" (hardcoded, cD) (insignia) | Lista online > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:862-887 (:874) | informativo | ocasional | alguna canción explícita |
| «%d canciones • Xh Ym» | Lista online > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:892-915 | informativo | constante | siempre |
| Nombre del autor/canal (NO es pulsable) | Lista online > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:918-927 | informativo | constante | solo si hay autor |
| Guardar / Guardando / Guardado (descargar toda la lista; cD "Descargar"/"Guardado") | Lista online > grupo de 3 | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:939-1013 (:1005-1012) | conmutador | ocasional | deshabilitado si `songs.isEmpty()` |
| Aleatorio (cD "Aleatorio") | Lista online > grupo de 3 | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:1016-1051 | acción primaria | diaria | siempre (no hace nada si no hay canciones) |
| Más (cD "Más opciones") → `YouTubePlaylistMenu` | Lista online > grupo de 3 | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:1054-1079 | navegación | ocasional | siempre |
| Fila de canción → reproducir / pausar / marcar | Lista online > lista | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:341-357 | acción primaria | constante | NO pulsable si `hideExplicit && songItem.explicit` (:340) |
| (casilla de la fila) | Lista online > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:369-372 | conmutador | ocasional | modo selección |
| ⋯ de canción → `YouTubeSongMenu` (cD = null) | Lista online > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:374-380 | navegación | diaria | `!inSelectMode` |
| Lista relacionada (título de sección) | Lista online > relacionados | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:401-404 | informativo | ocasional | `relatedItems.isNotEmpty() && !isSearching` |
| Tarjeta relacionada → navegar / reproducir | Lista online > relacionados | app/src/main/kotlin/com/music/echo/ui/screens/playlist/OnlinePlaylistScreen.kt:420-430 | navegación | ocasional | ídem |

### 17.4.3 Auto-lista — `AutoPlaylistScreen` (ruta `auto_playlist/{playlist}`)

Título según ruta (:140-145): `liked` → Canciones que me gustan, `uploaded` → Subidas, `exported` → Exportado, resto → Descargado.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (atrás / cerrar) (cD = null) | Auto-lista > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:546-574 | navegación | constante | icono `close` si `inSelectMode` |
| Buscar (solo icono) | Auto-lista > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:607-614 | acción secundaria | ocasional | `!inSelectMode && !isSearching` |
| Buscar (campo) | Auto-lista > barra superior (búsqueda) | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:513-535 | acción secundaria | ocasional | `isSearching` |
| «%d canciones» (selección) | Auto-lista > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:507-510 | informativo | ocasional | modo selección |
| (casilla seleccionar todo / ninguno) | Auto-lista > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:578-588 | conmutador | ocasional | modo selección |
| (⋯ → `SelectionSongMenu`) (cD = null) | Auto-lista > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:589-605 | acción secundaria | ocasional | deshabilitado si la selección está vacía |
| La lista de reproducción está vacía | Auto-lista > cuerpo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:336-341 | informativo | rara | `songs != null && songs.isEmpty()` |
| (portada = primera canción) | Auto-lista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:656-665 | informativo | constante | 320 dp máx. en pantalla ancha |
| (icono ♥ junto al título) | Auto-lista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:675-683 | informativo | constante | solo si es "Canciones que me gustan" |
| Aleatorio | Auto-lista > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:735-765 (:758-763) | acción primaria | diaria | siempre |
| Reproducir | Auto-lista > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:768-804 (:799-802) | acción primaria | constante | siempre |
| (⋯ → `AutoPlaylistMenu`) (cD = null) | Auto-lista > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:807-869 | navegación | ocasional | siempre |
| Sincronizar / "Traer los últimos cambios de tu cuenta de Google" (hardcoded en español) | Auto-lista > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:278-293 (texto :281) | acción secundaria | ocasional | `isLoggedIn` y `playlistType == LIKE \|\| UPLOADED` |
| Añadir a la cola / *Añadir al final de la cola* | Auto-lista > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:294-309 | acción secundaria | ocasional | `!isGuest` |
| Descargar / *Descargar todas las canciones…* | Auto-lista > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:260-273 | acción secundaria | ocasional | ni COMPLETED ni DOWNLOADING |
| Descargando / *La descarga está en proceso* (cancela) | Auto-lista > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:246-259 | destructiva | rara | QUEUED/DOWNLOADING |
| Eliminar descarga / *Eliminar todas las canciones descargadas…* | Auto-lista > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:232-245 | destructiva | rara | COMPLETED |
| "Sincronizando con tu cuenta de Google…" (hardcoded, Toast) | Auto-lista | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:361-365 | informativo | ocasional | tras pulsar Sincronizar |
| «%d canciones • Xh Ym» | Auto-lista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:875-885 | informativo | constante | siempre |
| "Aleatorio mejorado · X/Y reproducidas" (hardcoded) | Auto-lista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:888-896 | informativo | constante | `EnhancedShuffleKey` ON y `total != 0` |
| Acerca de + descripción (hardcoded en inglés) + Mostrar más/menos | Auto-lista > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:900-924 | informativo / conmutador | constante | siempre |
| (botón de orden) | Auto-lista > cabecera de canciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:380-394 | navegación | ocasional | solo si hay canciones |
| Fecha añadida (orden) | Auto-lista > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:387 | conmutador | ocasional | desplegable abierto |
| Nombre (orden) | Auto-lista > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:388 | conmutador | ocasional | desplegable abierto |
| Artista (orden) | Auto-lista > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:389 | conmutador | ocasional | desplegable abierto |
| Tiempo de reproducción (orden) | Auto-lista > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:390 | conmutador | ocasional | desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | Auto-lista > cabecera de canciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:384 → SortHeader.kt:91-118 | conmutador | ocasional | siempre |
| Fila de canción → reproducir / pausar / marcar | Auto-lista > lista | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:447-463 | acción primaria | constante | siempre |
| (casilla de la fila) | Auto-lista > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:421-424 | conmutador | ocasional | modo selección |
| ⋯ de canción → `SongMenu` (cD = null) | Auto-lista > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:426-441 | navegación | diaria | `!inSelectMode` |
| (marca "ya reproducida", memoria `AP:`) | Auto-lista > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:417 | informativo | diaria | `EnhancedShuffleKey` ON |
| Cancelar (quitar descargas) | Auto-lista > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:268-272 | acción secundaria | rara | `showRemoveDownloadDialog` |
| Aceptar (quitar descargas) | Auto-lista > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AutoPlaylistScreen.kt:274-288 | destructiva | rara | ídem |

### 17.4.4 En caché — `CachePlaylistScreen` (ruta `cache_playlist/{playlist}`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (atrás / cerrar) (cD = null) | En caché > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:396-421 | navegación | constante | icono `close` si `inSelectMode` |
| Buscar (solo icono) | En caché > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:453-459 | acción secundaria | ocasional | `!inSelectMode && !isSearching` |
| Buscar (campo) | En caché > barra superior (búsqueda) | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:363-385 | acción secundaria | ocasional | `isSearching` |
| En caché (título) | En caché > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:387-392 | informativo | constante | `!inSelectMode && !isSearching` |
| «%d canciones» (selección) | En caché > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:356-361 | informativo | ocasional | modo selección |
| (casilla seleccionar todo / ninguno) | En caché > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:425-435 | conmutador | ocasional | modo selección |
| (⋯ → `SelectionSongMenu`) (cD = null) | En caché > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:436-452 | acción secundaria | ocasional | deshabilitado si la selección está vacía |
| La lista de reproducción está vacía | En caché > cuerpo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:208-214 | informativo | rara | vacía y sin búsqueda |
| No se han encontrado resultados | En caché > cuerpo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:218-224 | informativo | ocasional | vacía y con búsqueda |
| (portada + icono `cached` + título) | En caché > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:486-523 | informativo | constante | siempre |
| «%d canciones • Xh Ym» | En caché > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:528-538 | informativo | constante | siempre |
| Reproducir | En caché > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:551-581 (:576-580) | acción primaria | constante | siempre |
| Aleatorio | En caché > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:612-636 (:629-635) | acción primaria | diaria | siempre |
| (⋯ → `CachePlaylistMenu`) (cD = null) | En caché > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:639-683 | navegación | ocasional | siempre |
| Añadir a la cola / *Añadir al final de la cola* | En caché > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:452-466 | acción secundaria | ocasional | `!isGuest` |
| Descargar / *Descargar todas las canciones…* | En caché > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:434-447 | acción secundaria | ocasional | siempre (`downloadState` fijo a `STATE_STOPPED`, :643) |
| Acerca de + descripción (hardcoded en inglés) + Mostrar más/menos | En caché > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:688-713 | informativo / conmutador | constante | siempre |
| (botón de orden) | En caché > cabecera de canciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:246-260 | navegación | ocasional | solo si hay canciones |
| Fecha añadida (orden) | En caché > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:253 | conmutador | ocasional | desplegable abierto |
| Nombre (orden) | En caché > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:254 | conmutador | ocasional | desplegable abierto |
| Artista (orden) | En caché > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:255 | conmutador | ocasional | desplegable abierto |
| Tiempo de reproducción (orden) | En caché > desplegable | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:256 | conmutador | ocasional | desplegable abierto |
| "Toggle sort order" (hardcoded) — invertir asc/desc | En caché > cabecera de canciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:250 → SortHeader.kt:91-118 | conmutador | ocasional | siempre |
| Fila de canción → reproducir / pausar / marcar | En caché > lista | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:307-323 | acción primaria | constante | cola titulada "Cache Songs" (hardcoded, inglés) (:316) |
| (casilla de la fila) | En caché > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:282-285 | conmutador | ocasional | modo selección |
| ⋯ de canción → `SongMenu` (`isFromCache = true`) (cD = null) | En caché > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/CachePlaylistScreen.kt:287-301 | navegación | diaria | `!inSelectMode` |

### 17.4.5 Mi Top — `TopPlaylistScreen` (ruta `top_playlist/{top}`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (atrás / cerrar) (cD = null) | Mi Top > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:449-477 | navegación | constante | icono `close` si `inSelectMode` |
| Buscar (solo icono) | Mi Top > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:509-517 | acción secundaria | ocasional | `!inSelectMode && !isSearching` |
| Buscar (campo) | Mi Top > barra superior (búsqueda) | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:419-441 | acción secundaria | ocasional | `isSearching` |
| Mi Top {N} (título) | Mi Top > barra superior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:443-445 (fuente :183) | informativo | constante | `!inSelectMode && !isSearching` |
| «%d canciones» (selección) | Mi Top > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:412-417 | informativo | ocasional | modo selección |
| (casilla seleccionar todo / ninguno) | Mi Top > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:481-491 | conmutador | ocasional | modo selección |
| (⋯ → `SelectionSongMenu`) (cD = null) | Mi Top > barra de selección | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:492-508 | acción secundaria | ocasional | deshabilitado si la selección está vacía |
| La lista de reproducción está vacía | Mi Top > cuerpo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:265-270 | informativo | rara | `songs != null && songs.isEmpty()` |
| (portada + icono `queue_music` + título) | Mi Top > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:549-593 | informativo | constante | siempre |
| Aleatorio | Mi Top > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:632-659 (:652-657) | acción primaria | diaria | siempre |
| Reproducir | Mi Top > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:662-696 (:691-694) | acción primaria | constante | siempre |
| (⋯ → `TopPlaylistMenu`) (cD = null) | Mi Top > botonera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:699-757 | navegación | ocasional | siempre |
| Añadir a la cola / *Añadir al final de la cola* | Mi Top > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:373-388 | acción secundaria | ocasional | `!isGuest` |
| Descargar / *Descargar todas las canciones…* | Mi Top > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:355-368 | acción secundaria | ocasional | ni COMPLETED ni DOWNLOADING |
| Descargando / *La descarga está en proceso* (cancela) | Mi Top > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:341-354 | destructiva | rara | QUEUED/DOWNLOADING |
| Eliminar descarga / *Eliminar todas las canciones descargadas…* | Mi Top > menú ⋯ | app/src/main/kotlin/com/music/echo/ui/menu/PlaylistScreenMenus.kt:327-340 | destructiva | rara | COMPLETED |
| «%d canciones • Xh Ym» | Mi Top > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:763-773 | informativo | constante | siempre |
| Acerca de + descripción (hardcoded en inglés) + Mostrar más/menos | Mi Top > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:781-791 | informativo / conmutador | constante | siempre |
| (selector de periodo — botón principal) | Mi Top > selector de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:292-310 | navegación | ocasional | solo si hay canciones |
| Desde siempre (periodo) | Mi Top > desplegable de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:301 | conmutador | ocasional | desplegable abierto |
| Últimas 24 horas (periodo) | Mi Top > desplegable de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:302 | conmutador | ocasional | desplegable abierto |
| Semana pasada (periodo) | Mi Top > desplegable de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:303 | conmutador | ocasional | desplegable abierto |
| Mes pasado (periodo) | Mi Top > desplegable de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:304 | conmutador | ocasional | desplegable abierto |
| Año pasado (periodo) | Mi Top > desplegable de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:305 | conmutador | ocasional | desplegable abierto |
| "Show sort options" (hardcoded) — desplegar periodos | Mi Top > selector de periodo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:309 (`showDescending = false`) → SortHeader.kt:121-148 | navegación | ocasional | aquí NO hay toggle asc/desc |
| Fila de canción → reproducir / pausar / marcar | Mi Top > lista | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:363-379 | acción primaria | constante | siempre |
| (casilla de la fila) | Mi Top > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:338-341 | conmutador | ocasional | modo selección |
| ⋯ de canción → `SongMenu` (cD = null) | Mi Top > fila | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:343-358 | navegación | diaria | `!inSelectMode` |
| Cancelar (quitar descargas) | Mi Top > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:229-233 | acción secundaria | rara | `showRemoveDownloadDialog` |
| Aceptar (quitar descargas) | Mi Top > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/TopPlaylistScreen.kt:235-249 | destructiva | rara | ídem |

### 17.4.6 Hoja «Agregar música» — `AddMusicSheet` (sin pestañas, sin chips de filtro, sin ordenación)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (asa de arrastre de la hoja) | Agregar música > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:103 | navegación | constante | siempre |
| Agregar música (título) | Agregar música > cabecera | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:108 | informativo | constante | siempre |
| Buscar en Aura Hi-Res (campo) | Agregar música > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:114-119 | acción primaria | constante | siempre |
| Cerrar (solo icono — borra la búsqueda, NO cierra la hoja) | Agregar música > búsqueda | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:128-133 | acción secundaria | diaria | `query.isNotEmpty()` |
| Fila de resultado → vista previa | Agregar música > resultados | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:168 | acción primaria | diaria | `query.isNotBlank()` |
| Portada del resultado → vista previa | Agregar música > resultados | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:171 | acción primaria | diaria | ídem |
| Agregar música / Listo (botón +) | Agregar música > resultados | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:161-166 | acción primaria | diaria | ídem; "Listo" si ya está añadida |
| Sin resultados | Agregar música > resultados | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:186 | informativo | ocasional | sin resultados y sin cargar |
| Canciones sugeridas (carrusel) | Agregar música > secciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:95, :196-205 | informativo | constante | `query.isBlank()` y hay sugerencias |
| Desde Replay (carrusel) | Agregar música > secciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:96, :207-216 | informativo | constante | `query.isBlank()` y hay datos |
| Agregado recientemente (carrusel) | Agregar música > secciones | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:97, :218-227 | informativo | constante | ídem |
| Fila del carrusel → vista previa | Agregar música > carruseles | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:347 | acción primaria | diaria | sección no vacía |
| Portada del carrusel → vista previa | Agregar música > carruseles | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:350 | acción primaria | diaria | ídem |
| Agregar música / Listo (botón + del carrusel) | Agregar música > carruseles | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:342-345 | acción primaria | diaria | ídem |
| Tu biblioteca (sección) | Agregar música > biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:98, :230-232 | informativo | constante | `query.isBlank()` y hay biblioteca |
| Fila de biblioteca → vista previa | Agregar música > biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:256 | acción primaria | diaria | ídem |
| Portada de biblioteca → vista previa | Agregar música > biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:259 | acción primaria | diaria | ídem |
| Agregar música / Listo (botón +) | Agregar música > biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:243-248 | acción primaria | diaria | ídem |
| (casilla de selección múltiple, sin etiqueta) | Agregar música > biblioteca | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:249-254 | conmutador | diaria | ídem |
| Agregar (N) | Agregar música > barra inferior | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicSheet.kt:268-283 (texto :280) | acción primaria | diaria | `selection.isNotEmpty()` |

NOTA: no existe "seleccionar todo" ni "limpiar selección" en esta hoja.

### 17.4.6b Pie de la lista local — `AddMusicComponents`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Agregar música (botón ancho) | Lista local > pie | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:66-88 (texto :84) | acción primaria | diaria | `editable && !isSearching && !inSelectMode` |
| Listo (check inerte, `enabled = false`) | Cualquier fila ya añadida | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:101-107 | informativo | diaria | `added == true` |
| Agregar música (botón +) | Cualquier fila no añadida | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:109-114 | acción primaria | diaria | `added == false` |
| Canciones sugeridas (título) | Lista local > pie > Sugeridas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:151-155 | informativo | constante | `suggestions.isNotEmpty() \|\| showShimmer` |
| Actualizar (solo icono) — refresca sugerencias | Lista local > pie > Sugeridas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:160-167 (cD :166) | acción secundaria | diaria | siempre que la sección se muestre (nunca se deshabilita, comentario :156-159) |
| Fila sugerida → REPRODUCE de verdad en el reproductor | Lista local > pie > Sugeridas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:197-231 | acción primaria | diaria | hay sugerencias |
| Portada de la fila sugerida → VISTA PREVIA | Lista local > pie > Sugeridas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:194 | acción primaria | diaria | ídem |
| Agregar música / Listo (botón +) | Lista local > pie > Sugeridas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:186-191 | acción primaria | diaria | ídem |
| «Mejorar» (chip, activa/quita la vista mejorada) — NUEVO 2026-12-03 | Lista propia (Aura) > cabecera, fila secundaria (tras ⋯) | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1437 | acción secundaria | ocasional | `editable` |
| Sugerencia intercalada (marca «Sugerida», fondo turquesa) → reproduce | Lista propia (Aura) > vista «Mejorar», 1 cada 5 canciones | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1052, :1639 | acción primaria | ocasional | `enhanced && editable && !isSearching && !inSelectMode` y hay sugerencias |
| «+» de la sugerencia → la añade a la lista (y a YouTube si está sincronizada) | ídem | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1668 | acción primaria | ocasional | ídem |
| «✕» de la sugerencia → la deja fuera de las sugerencias durante la sesión y su hueco se rellena con la siguiente (no se guarda nada en la lista) | ídem | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1674 | acción secundaria | ocasional | ídem |
| «Aleatorio»: pulsación larga → menú con «Mezcla inteligente» (+ «Aleatorio con canciones nuevas que encajan con esta lista») — NUEVO 2026-12-04 (el toque normal sigue siendo el «Aleatorio» de siempre; se mantiene aunque desde 2026-12-04 haya botón visible, fila siguiente) | Lista propia (Aura) > cabecera, botón «Aleatorio» | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1469-1514 | acción secundaria | ocasional | `editable` |
| Botón visible «Mezcla inteligente» — NUEVO 2026-12-04 (orden del dueño «botón visible»); desde 2026-12-06 (fila 986, orden del dueño «un icono diferente en vez de todo el nombre») es un círculo solo con su icono propio (flechas de aleatorio + chispa) en la fila secundaria, entre «Descargar» y «Más» (la fila baja «Mejorar» a una segunda línea si no cabe) (nombre en la pulsación larga y para TalkBack); teléfono, plegable, tableta y TV (anillo de foco); misma acción que la entrada del menú; al empezar la mezcla avisa «Mezcla inteligente: tu lista en aleatorio con canciones nuevas que encajan con ella. Las sugerencias van marcadas en la cola.» | Lista propia (Aura) > cabecera | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1645-1666 | acción primaria | ocasional | `editable` |
| «Mezcla inteligente» → misma pregunta de vuelta que «Aleatorio» y reproduce la lista sin repetir + 1 canción nueva cada 3 (hasta 30); sin sugerencias: aviso «No hay sugerencias ahora mismo; se mezcla tu lista» y el aleatorio normal (si quedan menos de 3 canciones por escuchar no hay hueco para ninguna: aviso «Quedan muy pocas canciones por escuchar para sugerir; se mezcla tu lista»); mientras este dispositivo controla otro, no hay mezcla: va el aleatorio normal a ese dispositivo (limitación); mientras se prepara, el botón «Mezcla inteligente» muestra un indicador y ni él ni «Aleatorio» responden (como mucho 5 s de espera en línea) | ídem, botón «Mezcla inteligente» o menú de «Aleatorio» | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:720-760, :1443-1459 | acción primaria | ocasional | `editable` |
| Marca «Sugerencia» junto al título de una canción sugerida (desaparece al añadirla a la lista) | Cola (hoja y columna ancha) | app/src/main/kotlin/com/music/echo/ui/newui/AuraQueue.kt:1046-1049, :2070-2072 | informativo | ocasional | cola de una «Mezcla inteligente» con sugerencias pendientes |
| «+» de la sugerencia → «Añadir a <lista>» (también en YouTube si la lista está sincronizada) | Cola > fila | app/src/main/kotlin/com/music/echo/ui/newui/AuraQueue.kt:1072-1085 | acción primaria | ocasional | ídem, no invitado |
| «Quitar todas las sugerencias» (las pendientes, menos la que suena; las ya añadidas con «+» se quedan) | Cola > cabecera de la lista | app/src/main/kotlin/com/music/echo/ui/newui/AuraQueue.kt:913-929 | destructiva | rara | ídem, no invitado |
| Marca «Sugerencia» + «Añadir a <lista>» + ✕ «Quitar sugerencia» (la saca de la cola y suena la siguiente) | Reproductor (teléfono: primera de la fila de chips bajo el título; TV: bajo el artista) | app/src/main/kotlin/com/music/echo/ui/newui/AuraSmartMix.kt, AuraPlayer.kt:1830-1835, ui/tv/TvNowPlaying.kt:388-399 | acción primaria | ocasional | la canción que suena es una sugerencia pendiente, no invitado |
| Pie «Canciones sugeridas» — se OCULTA mientras «Mejorar» está activo (sus canciones están ya intercaladas en la lista); vuelve al quitarlo | Lista propia (Aura) > pie | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt:1092 | informativo | — | `!enhancedNow` |
| Arrastrar para reordenar — desactivado mientras «Mejorar» está activo; vuelve al quitarlo | Lista propia (Aura) | app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt (`canDrag`) | — | — | `!enhancedNow` |
| Artistas destacados (título) | Lista local > pie > Artistas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:252-257 | informativo | constante | `artists.isNotEmpty()` |
| Avatar de artista → `artist/{id}` | Lista local > pie > Artistas | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AddMusicComponents.kt:263-266, :280 | navegación | ocasional | ídem |

### 17.4.7 Diálogo «Editar con IA» — `AiModifyPlaylistDialog`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Editar con IA (título) | Editar con IA > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:118 | informativo | ocasional | siempre |
| ¿Qué quieres cambiar? (ej. quita las lentas y añade 3 parecidas) (campo) | Editar con IA > estado A | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:127-135 (:130) | acción primaria | ocasional | `pendingPlan == null`; `enabled = !busy` |
| Consultando a la IA… | Editar con IA > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:142-143 | informativo | ocasional | `state == Planning` |
| Aplicando cambios… | Editar con IA > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:145-146 | informativo | ocasional | `state == Applying` |
| (mensaje de error: 4 variantes) | Editar con IA > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:148-154 (resolución :263-274) | informativo | rara | `state is Error` |
| Abrir Ajustes de IA → `settings/ai` | Editar con IA > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:155-159 | navegación | rara | error `AiServiceUnavailable` o `UnsupportedProvider` (:259-261) |
| Revisar | Editar con IA > estado A | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:169-184 (:183) | acción primaria | ocasional | `pendingPlan == null`; habilitado si `!busy && prompt.isNotBlank()` |
| Aplicar | Editar con IA > estado B | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:186-191 (:190) | destructiva | ocasional | `pendingPlan != null`; `enabled = !busy` |
| Cancelar | Editar con IA > diálogo | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:195-197 | acción secundaria | ocasional | siempre; `enabled = !busy` |
| Revisa los cambios. No se aplica nada hasta que confirmes. | Editar con IA > previsualización | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:205-208 | informativo | ocasional | `pendingPlan != null` |
| Se quitarán (N) + líneas `− Título — Artista` (formato hardcoded) | Editar con IA > previsualización | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:211-222 | informativo | ocasional | hay eliminaciones |
| Se añadirán (N) + líneas `+ Título — Artistas` (formato hardcoded) | Editar con IA > previsualización | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:226-236 | informativo | ocasional | hay adiciones |
| Se descartaron %1$d canciones sugeridas… | Editar con IA > previsualización | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:239-246 | informativo | ocasional | `skippedAdditions > 0` |
| %1$d quitadas, %2$d añadidas (Toast) | Editar con IA | app/src/main/kotlin/com/music/echo/ui/screens/playlist/AiModifyPlaylistDialog.kt:90-105 | informativo | ocasional | `state is Applied`; cierra el diálogo |

NOTA: no hay chips ni presets de instrucción; el único ejemplo está incrustado en la etiqueta del campo.

### 17.4.8 `SongPreviewController` — no expone ningún control propio

Comportamiento visible que el rediseño debe preservar:

- Tocar para previsualizar / volver a tocar para parar (solo una a la vez) — SongPreviewController.kt:109-115
- Pausa el reproductor principal al empezar y lo reanuda al parar (solo si estaba sonando) — :128, :200-215, :340-348
- Estado visual de la fila (activa + spinner) — :56, :60
- Auto-parada al terminar / al fallar — :308-311, :313-319
- Toast «Vista previa no disponible por ahora» — :104-106 (disparo :178 y :317)
- Volumen fijo 0.85 — :302
- Instanciado en AddMusicSheet.kt:74 y LocalPlaylistScreen.kt:215

---

## 17.5 COMPONENTES COMPARTIDOS

### 17.5.1 `SortHeader.kt` (cabecera de orden, usada por 8 pantallas)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (botón izquierdo: muestra el criterio activo, abre el desplegable) | Cualquier pantalla > cabecera de orden | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:65-81 | navegación | diaria | siempre |
| "Toggle sort order" (hardcoded, sin traducir) — invertir asc/desc; stateDescription "Descending"/"Ascending" (hardcoded) (solo icono) | Cabecera de orden > botón derecho | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:84-119 (tooltip :85-89, toggle :93) | conmutador | diaria | solo si `showDescending == true` y `sortType != PlaylistSongSortType.CUSTOM` (:61) |
| "Show sort options" (hardcoded, sin traducir) — abre/cierra el desplegable; stateDescription "Expanded"/"Collapsed" (solo icono) | Cabecera de orden > botón derecho (variante) | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:120-148 (cD :132) | navegación | ocasional | solo si `showDescending == false` (Mi Top) o `sortType == CUSTOM` (Lista local) |
| (una opción por valor del enum, con radio marcado) | Cabecera de orden > desplegable | app/src/main/kotlin/com/music/echo/ui/component/SortHeader.kt:159-181 | conmutador | diaria | solo con el desplegable abierto |

### 17.5.2 `LibraryViewToggle.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Vista lista (solo icono, `contentDescription = null` → sin etiqueta accesible) | Canciones / Artistas / Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/component/LibraryViewToggle.kt:39-58 (icono `R.drawable.list` :52) | conmutador | ocasional | siempre donde se instancia (LibrarySongsScreen.kt:280, LibraryArtistsScreen.kt:211, LibraryAlbumsScreen.kt:189) |
| Vista cuadrícula (solo icono, `contentDescription = null`) | Canciones / Artistas / Álbumes > cabecera | app/src/main/kotlin/com/music/echo/ui/component/LibraryViewToggle.kt:39-58 (icono `R.drawable.grid_view` :53) | conmutador | ocasional | ídem |

### 17.5.3 `HideOnScrollFAB.kt` (3 sobrecargas: LazyListState / LazyGridState / ScrollState)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Lista AI (solo icono) | FAB pequeño superior | app/src/main/kotlin/com/music/echo/ui/component/HideOnScrollFAB.kt:61-72 / :128-139 / :195-206 (cD :69/:136/:203) | acción primaria | ocasional | solo si `onAiPlaylistClick != null` — ningún llamante lo pasa (ver MUERTO) |
| Reconocer música (solo icono) | FAB pequeño intermedio | app/src/main/kotlin/com/music/echo/ui/component/HideOnScrollFAB.kt:76-87 / :143-154 / :209-220 (cD :84/:151/:219) | acción primaria | ocasional | solo si `onRecognitionClick != null` — ningún llamante lo pasa (ver MUERTO) |
| (FAB principal, icono variable; `contentDescription = null`) | FAB inferior | app/src/main/kotlin/com/music/echo/ui/component/HideOnScrollFAB.kt:90-97 / :157-164 / :224-231 | acción primaria | diaria | `visible` del llamante y la lista se desplaza hacia arriba (`isScrollingUp`, :45/:112/:179) |

### 17.5.4 `EmptyPlaceholder.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (icono + texto de estado vacío; SIN ningún botón) | Estados vacíos de 8 pantallas | app/src/main/kotlin/com/music/echo/ui/component/EmptyPlaceholder.kt:22-49 | informativo | rara | según pantalla |

### 17.5.4b `AuraEmpty` (interfaz nueva) — siguiente paso de los estados vacíos (P22A, fila 732)

`AuraEmpty` (`ui/newui/AuraContent.kt`) acepta `actionLabel` + `onAction`: una ficha seleccionada (la misma que «Sincronizar» de Artistas) que solo ejecuta acciones que ya existían. Los textos de los vacíos no cambian.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **«Buscar música»** (= la pestaña «Buscar» de la barra, `navigateToTab`) | Biblioteca > Álbumes > vacío | `ui/newui/AuraLibraryTabs.kt` (`aura_albums_empty`) | navegación | rara | solo si `albums.isEmpty()` |
| **«Crear lista de reproducción»** (= el `CreatePlaylistDialog` del menú «+») | Biblioteca > Listas > vacío | `ui/newui/AuraLibraryTabs.kt` (`aura_playlists_empty`, `onCreatePlaylist`) ← `ui/newui/AuraLibraryScreen.kt` | acción primaria | rara | solo sin listas y sin texto en la búsqueda (buscando sin resultados: solo el texto, como antes) |
| **«Ver todos los resultados»** (= la ficha «Todo») | Búsqueda > resultados con filtro > vacío (lista y cuadrícula) | `ui/newui/AuraSearchResultScreen.kt` (`aura_results_empty_filtered` ×2) | acción primaria | ocasional | solo con un filtro activo sin resultados; sin filtro sigue siendo solo «No se han encontrado resultados» |
| **«Buscar música»** (= la pestaña «Buscar», `navigateToTab`) | Descargadas / Me gusta > vacío | `ui/newui/AuraDownloadsScreen.kt` (`emptyActionLabel`) → `ui/newui/AuraCollectionScreens.kt` (`aura_coll_empty`) | navegación | rara | solo en Descargadas y Me gusta (Exportadas, Vídeos exportados, Mi top y En caché, sin botón) |
| «Letras no encontradas» + **«Buscar letra»** | ver §7.2 | `ui/player/InlineLyricsView.kt` | acción primaria | ocasional | ver §7.2 |
| Novedades «Estás al día» | sin cambio (fila 674) | `ui/newui/AuraNovedadesScreen.kt` | informativo | ocasional | ya decía el siguiente paso |

### 17.5.5 `DraggableScrollBarOverlay.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (barra de desplazamiento rápido arrastrable) | Lista local / Auto-lista / En caché / Mi Top > borde derecho | app/src/main/kotlin/com/music/echo/ui/component/DraggableScrollBarOverlay.kt:81-159 | navegación (gesto) | ocasional | solo si `contentCount > 15` y `contentCount > visibles` (:67-77) |

### 17.5.6 `ExpandableText.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (tocar el texto = expandir/contraer) | Artista / Álbum / Listas > "Acerca de" | app/src/main/kotlin/com/music/echo/ui/component/ExpandableText.kt:85-94 | conmutador | ocasional | solo si `hasOverflow` (> 3 líneas) |
| (tocar un enlace = abrir navegador externo) | ídem | app/src/main/kotlin/com/music/echo/ui/component/ExpandableText.kt:86-90 | navegación externa | rara | solo si hay `LinkSegment` con `url` |
| Mostrar más / Mostrar menos | ídem > chip bajo el texto | app/src/main/kotlin/com/music/echo/ui/component/ExpandableText.kt:97-112 (texto :107) | conmutador | ocasional | solo si `hasOverflow` |

### 17.5.7 `NavigationTitle.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| (fila entera del título de sección → "ver todo") + flecha `arrow_forward` | Artista / Álbum / Lista online > títulos de sección | app/src/main/kotlin/com/music/echo/ui/component/NavigationTitle.kt:50-52 (clic), :98-104 (flecha) | navegación | diaria | solo si `onClick != null` |
| Reproducir todo | Título de sección > botón contorneado | app/src/main/kotlin/com/music/echo/ui/component/NavigationTitle.kt:79-95 (texto :92) | acción primaria | ocasional | solo si `onPlayAllClick != null` — ningún llamante de estos ficheros lo pasa (ver MUERTO) |

### 17.5.8 `Library.kt` (filas/tarjetas de biblioteca)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Fila de artista → `artist/{id}` | Artistas > vista lista | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:55-57 | navegación | diaria | siempre |
| ⋯ del artista → `ArtistMenu` (solo icono, cD = null) | Artistas > fila | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:36-51 | acción secundaria | ocasional | siempre |
| Tarjeta de artista → `artist/{id}` | Artistas > cuadrícula | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:74-76 | navegación | diaria | siempre |
| (pulsación larga en tarjeta de artista → `ArtistMenu`) | Artistas > cuadrícula | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:77-85 | acción secundaria | ocasional | siempre |
| Fila de álbum → `album/{id}` | Álbumes > vista lista | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:121-123 | navegación | diaria | siempre |
| ⋯ del álbum → `AlbumMenu` (solo icono, cD = null) | Álbumes > fila | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:102-117 | acción secundaria | ocasional | siempre |
| Tarjeta de álbum → `album/{id}` | Álbumes / Álbumes favoritos > cuadrícula | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:147-149 | navegación | diaria | siempre |
| (pulsación larga en tarjeta de álbum → `AlbumMenu`) | Álbumes > cuadrícula | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:150-158 | acción secundaria | ocasional | siempre |
| Fila de lista → `online_playlist/…` o `local_playlist/…` | Listas > vista lista | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:220-225 | navegación | diaria | va a `online_playlist` solo si `!isEditable && songCount == 0 && remoteSongCount != 0`; si no, `local_playlist` |
| ⋯ de la lista → `PlaylistMenu` o `YouTubePlaylistMenu` (solo icono, cD = null) | Listas > fila | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:172-216 (bifurcación :175) | acción secundaria | diaria | `PlaylistMenu` si `isEditable \|\| songCount != 0`; si no `YouTubePlaylistMenu` y solo si hay `browseId` |
| Tarjeta de lista → abrir lista | Listas > cuadrícula | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:242-247 | navegación | diaria | misma bifurcación |
| (pulsación larga en tarjeta de lista → `PlaylistMenu` / `YouTubePlaylistMenu`) | Listas > cuadrícula | app/src/main/kotlin/com/music/echo/ui/component/Library.kt:248-286 | acción secundaria | ocasional | misma bifurcación |

---


---

# 18. AJUSTES

## 18.1 Ajustes (raíz) — `settings`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/SettingsScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Buscar (campo de búsqueda de ajustes) | Ajustes | SettingsScreen.kt:131 | acción secundaria | ocasional | siempre |
| Borrar búsqueda (icono X) | Ajustes | SettingsScreen.kt:144 | acción secundaria | ocasional | solo si `searchQuery.isNotEmpty()` |
| Suscripción Pro (hardcoded) — desc. «Suscríbete o ingresa tu clave de licencia» (hardcoded) | Ajustes | SettingsScreen.kt:161 | navegación | rara | solo si `BuildConfig.REQUIRE_SUBSCRIPTION && subState != SUBSCRIPTION_ACTIVE` |
| Cuentas (hardcoded) | Ajustes | SettingsScreen.kt:171 | navegación | ocasional | siempre |
| Scrobbling — desc. «Last.fm & ListenBrainz» (hardcoded) | Ajustes | SettingsScreen.kt:179 | navegación | ocasional | siempre |
| Apariencia | Ajustes | SettingsScreen.kt:189 | navegación | ocasional | siempre |
| Aura Hi-Res Update (hardcoded) — desc. «Cambios de esta versión y nuevas actualizaciones» (hardcoded) | Ajustes | SettingsScreen.kt:199 | navegación | ocasional | siempre |
| Ajustes del reproductor (hardcoded) | Ajustes | SettingsScreen.kt:209 | navegación | ocasional | siempre |
| Sonido y ecualización (hardcoded) | Ajustes | SettingsScreen.kt:217 | navegación | ocasional | siempre |
| Rendimiento (hardcoded) | Ajustes | SettingsScreen.kt:226 | navegación | rara | siempre |
| Escuchar juntos | Ajustes | SettingsScreen.kt:235 | navegación | ocasional | siempre — OJO: navega a `Screens.ListenTogether.route` = `"listen_together"` (pantalla principal), NO a `settings/integrations/listen_together` |
| Contenido | Ajustes | SettingsScreen.kt:244 | navegación | ocasional | siempre |
| Traducción de letras con IA | Ajustes | SettingsScreen.kt:253 | navegación | ocasional | siempre |
| Privacidad | Ajustes | SettingsScreen.kt:262 | navegación | rara | siempre |
| Almacenamiento | Ajustes | SettingsScreen.kt:271 | navegación | ocasional | siempre |
| Copias de seguridad y restauración | Ajustes | SettingsScreen.kt:280 | navegación | rara | siempre |
| Estadísticas | Ajustes | SettingsScreen.kt:289 | navegación | ocasional | siempre |
| Registros — desc. «Consulta, copia y comparte los registros de la app y el último informe de fallos» | Ajustes | SettingsScreen.kt:298 | navegación | rara | siempre |
| Acerca de | Ajustes | SettingsScreen.kt:308 | navegación | rara | siempre |
| Resultados de sub-ajustes indexados (una fila por coincidencia, ~400 entradas) — abre la pantalla desplazada hasta esa fila y la ilumina ~1,5 s (fila 735, `ui/utils/SettingsSearchJump.kt`) | Ajustes (búsqueda) | SettingsScreen.kt:355 | navegación | ocasional | solo si `searchQuery.isNotEmpty()` |
| «No se encontraron ajustes para "%1$s"» | Ajustes (búsqueda) | SettingsScreen.kt:340 | informativo | rara | solo si lista vacía y hay consulta |
| Atrás (flecha barra superior) | Ajustes | SettingsScreen.kt:369 | navegación | constante | siempre |

> **Índice del diseño nuevo, «C · Dial» (dueño 2026-12-12, fila 1111, `ui/newui/AuraSettingsScreen.kt`) — qué se movió y
> adónde.** No se quita ni se oculta ningún destino: los 24 siguen ahí, con la misma ruta, y ya **nada se pliega** (los
> desplegables y el rótulo «MÁS» desaparecen; todo se ve abierto bajo su rótulo).
> - **Atrás** (círculo de cristal) y el título «Ajustes» en la misma línea; el buscador debajo, igual que antes (sin tildes,
>   ✕, salto a la fila exacta). No hay barra con el título al bajar (fila 1037).
> - **Cuentas** → es la primera fila de la tarjeta de arriba: dice el nombre de la cuenta (o «Cuentas» sin sesión) y
>   «Cuenta de Google · sincronizado hace X» (o «Inicia sesión con tu cuenta de Google»); abre `settings/accounts`.
> - **Suscripción Pro** → segunda fila de esa tarjeta, con la píldora «Suscribirme» y, en la demo, «Prueba gratis · quedan
>   N días»; misma condición (solo si la app pide suscripción y no está activa) y misma pantalla de clave y planes.
> - **Nuevo, «AJUSTES RÁPIDOS»**: Sin conexión, Ahorro de datos y Alto rendimiento (interruptores) y Calidad con Wi-Fi /
>   con datos móviles (Alta | Ahorro). Son atajos: cada uno sigue también en su página (Contenido, Reproductor, Rendimiento).
> - Grupos: **Reproductor y sonido** (Rendimiento muestra la clase en uso a la derecha) · **Contenido y letras** ·
>   **Cuentas y sincronización** (Estado y programación de la sincronización, Scrobbling, Nube) · **Escuchar juntos**
>   (Escuchar juntos, «Ajustes» ahora se llama «Ajustes de Escuchar juntos», Sincronizar dispositivos, Servicios Aura) ·
>   **Almacenamiento y copias** (Almacenamiento, Copias de seguridad y restauración, Migrar lista; antes «Copias y
>   migración») · **Aspecto y privacidad** (Apariencia, que estaba en «MÁS», y Privacidad) · **Ayuda e información**
>   (Estadísticas, Registros, Reporte de errores y sugerencias, Actualizaciones, Acerca de; antes «MÁS»).
> - Pantalla ancha: lo mismo en el panel izquierdo, con la fila de la página de la derecha marcada (también la de la cuenta).

### 1.1 Suscripción Pro (sub-pantalla en línea, no es ruta)

Archivo: `app/src/main/kotlin/com/music/echo/license/LicenseScreens.kt` (invocada desde `SettingsScreen.kt:84`)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Clave de licencia (campo de texto) (hardcoded) | Ajustes > Suscripción Pro | LicenseScreens.kt:359 | acción secundaria | rara | siempre (dentro de la sub-pantalla) |
| Correo de la compra (opcional) (campo de texto) (hardcoded, fila 530) | Ajustes > Suscripción Pro | LicenseScreens.kt:383 | acción secundaria | rara | siempre (dentro de la sub-pantalla) |
| Activar / «Verificando…» (hardcoded) | Ajustes > Suscripción Pro | LicenseScreens.kt:409 | acción primaria | rara | habilitado solo si `!loading && key.isNotBlank()` |
| Lista de los 4 planes (anual destacado) + Suscribirme (eliges el plan al pagar) (hardcoded) | Ajustes > Suscripción Pro | LicenseScreens.kt:417-436 | acción primaria | rara | siempre |
| Volver (hardcoded) | Ajustes > Suscripción Pro | LicenseScreens.kt:450 | navegación | rara | siempre |
| Autodetección de clave desde el portapapeles al volver a la app | Ajustes > Suscripción Pro | LicenseScreens.kt:338-353 | acción automática (informativo) | rara | ON_RESUME y clave detectada distinta a la ya probada |

---

## 18.2 Ajustes > Apariencia — `settings/appearance`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/AppearanceSettings.kt`

### Grupo «Tema»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Tema — desc. «Personaliza el tema de la app» | Ajustes > Apariencia | AppearanceSettings.kt:996 | navegación | ocasional | siempre |
| Habilitar alta frecuencia de actualización — desc. «Forzar a la pantalla a funcionar a la frecuencia de actualización más alta permitida (p. ej., 120Hz)» | Ajustes > Apariencia | AppearanceSettings.kt:1004 | conmutador | rara | siempre |
| Respuesta háptica — desc. «Vibra al tocar en toda la app» (antes «…y al desplazarte»: desde la fila 806 el desplazamiento tiene su propio interruptor) | Ajustes > Apariencia | AppearanceSettings.kt (`GlobalHapticsKey`) | conmutador | rara | siempre |
| **Vibrar al desplazarte** — desc. «Un toque suave cada 100 ms mientras arrastras una lista. Apagado por defecto; necesita «Vibración» activada» (fila 806, decisión H2) | Ajustes > Apariencia (justo debajo de «Vibración») | AppearanceSettings.kt (`ScrollHapticsKey`) | conmutador | rara | siempre visible; **atenuado y sin efecto con «Vibración» apagada**; APAGADO por defecto |
| Habilitar tema dinámico | Ajustes > Apariencia | AppearanceSettings.kt:1053 | conmutador | ocasional | solo si `!isUsingCustomColor` (sin color personalizado elegido) |

### Grupo «Minirreproductor»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Estilo de fondo del minirreproductor | Ajustes > Apariencia | AppearanceSettings.kt:1085 | navegación (abre diálogo enum) | rara | siempre |

### Grupo «Reproductor»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Diseño nuevo (estilo Tidal)** (antes «Nuevo diseño del reproductor y de Inicio»; renombrado 2026-12-09, fila 1022, porque también colorea toda la app) — desc. «Reproductor como Tidal, Inicio con videos musicales y listas de cuatro en cuatro, y los colores de toda la app según la portada que suena. Apagado: el diseño anterior» (dueño 2026-12-08, fila 1018; ver el anexo 2026-12-08 «diseño nuevo del reproductor e Inicio») | Ajustes > Apariencia (primera fila del grupo) | AppearanceSettings.kt:1135 (`AuraNewDesignKey`) | conmutador | rara | oculto en TV y coche (la TV no cambia); ENCENDIDO por defecto |
| Inspirado en Apple Music (hardcoded) | Ajustes > Apariencia | AppearanceSettings.kt:1120 | conmutador | ocasional | siempre |
| Ocultar control de volumen (hardcoded) — desc. «Oculta el control de volumen en el reproductor estilo Apple Music» (hardcoded) | Ajustes > Apariencia | AppearanceSettings.kt:1151 | conmutador | rara | solo si `!useNewPlayerDesign` |
| Estilo de fondo del reproductor | Ajustes > Apariencia | AppearanceSettings.kt:1172 | navegación (diálogo enum) | ocasional | siempre |
| Liquid Glass (Beta) — desc. «Superficies de cristal para el reproductor, el mini reproductor y la barra de navegación» / «No disponible en este dispositivo» | Ajustes > Apariencia | AppearanceSettings.kt:1196 | navegación | rara | fila SIEMPRE visible; habilitada solo si `glassEligible` (API ≥ 31, gama no baja, no TV/coche, Modo rendimiento OFF) |
| Ocultar miniatura del reproductor — desc. «Reemplazar la carátula del álbum con el logotipo de la aplicación en el reproductor» | Ajustes > Apariencia | AppearanceSettings.kt:1210 | conmutador | rara | siempre |
| Radio de esquina de la miniatura — desc. «Cambia el radio de las esquinas de la miniatura de la portada del álbum» | Ajustes > Apariencia | AppearanceSettings.kt:1231 | navegación (abre selector) | rara | siempre |
| Recortar portada del álbum — desc. «Forzar una relación de aspecto cuadrada recortando miniaturas de vídeo» | Ajustes > Apariencia | AppearanceSettings.kt:1244 | conmutador | rara | siempre |
| Colores de los botones del reproductor | Ajustes > Apariencia | AppearanceSettings.kt:1265 | navegación (diálogo enum) | rara | siempre |
| Estilo de la barra del reproductor | Ajustes > Apariencia | AppearanceSettings.kt:1279 | navegación (diálogo enum) | rara | siempre |
| Habilitar deslizar para cambiar de canción | Ajustes > Apariencia | AppearanceSettings.kt:1295 | conmutador | ocasional | siempre |
| Canvas (lienzo) — desc. «Muestra portadas animadas (video) en el reproductor y los álbumes cuando estén disponibles» | Ajustes > Apariencia | AppearanceSettings.kt:1315 | conmutador | ocasional | siempre |
| Miniatura giratoria — desc. «Activa un efecto de animación de miniatura giratoria» | Ajustes > Apariencia | AppearanceSettings.kt:1336 | conmutador | rara | siempre |
| Mostrar lienzo del álbum — desc. «Muestra el lienzo animado en el álbum» | Ajustes > Apariencia | AppearanceSettings.kt:1357 | conmutador | rara | siempre |
| Mostrar botón de comentarios — desc. «Muestra un botón para ver comentarios en la cola del reproductor» | Ajustes > Apariencia | AppearanceSettings.kt:1378 | conmutador | rara | siempre |
| Mostrar códec en el reproductor (hardcoded) — desc. «Muestra la información del códec de audio debajo de la línea de tiempo (diseño anterior; el diseño nuevo la muestra siempre entre los tiempos)» (hardcoded) | Ajustes > Apariencia | AppearanceSettings.kt:1399 | conmutador | rara | siempre |
| Sensibilidad al deslizar el mini reproductor | Ajustes > Apariencia | AppearanceSettings.kt:1423 | navegación (abre diálogo con slider) | rara | solo si `swipeThumbnail` está activado |

### Grupo «Letra»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Posición de la letra de la canción | Ajustes > Apariencia | AppearanceSettings.kt:1522 | navegación (diálogo enum: Izquierda/Centro/Derecha) | rara | siempre |
| Estilo de animación de la letra | Ajustes > Apariencia | AppearanceSettings.kt:1536 | navegación (diálogo enum) | rara | siempre |
| Habilitar efecto de brillo de la letra — desc. «Añadir animación de brillo y efecto de rebote a la letra activa» | Ajustes > Apariencia | AppearanceSettings.kt:1557 | conmutador | rara | siempre |
| Desenfoque de letras Apple Music — desc. «Aplica desenfoque a las líneas de letra inactivas para un efecto de enfoque premium» | Ajustes > Apariencia | AppearanceSettings.kt:1579 | conmutador | rara | solo si `lyricsAnimationStyle == LyricsAnimationStyle.echomusic_1` |
| Desenfoque de letras estándar — desc. reutiliza «Aplica desenfoque a las líneas de letra inactivas…» | Ajustes > Apariencia | AppearanceSettings.kt:1601 | conmutador | rara | siempre |
| Tamaño del texto de la letra — desc. «{n} sp» | Ajustes > Apariencia | AppearanceSettings.kt:1622 | navegación (diálogo con slider) | rara | siempre |
| Interlineado de la letra — desc. «{n}x» | Ajustes > Apariencia | AppearanceSettings.kt:1628 | navegación (diálogo con slider) | rara | siempre |
| Cambiar letra al hacer clic | Ajustes > Apariencia | AppearanceSettings.kt:1634 | conmutador | rara | siempre |
| Desplazamiento automático de la letra | Ajustes > Apariencia | AppearanceSettings.kt:1654 | conmutador | rara | siempre |
| Desliza para cambiar de canción — desc. «Desliza a la izquierda o a la derecha en la sección del artista y el nombre de la canción en las letras a pantalla completa…» | Ajustes > Apariencia | AppearanceSettings.kt:1674 | conmutador | rara | siempre |
| Mostrar reproducir/pausar en la miniatura — desc. «Muestra un botón de reproducir/pausar superpuesto en la miniatura…» | Ajustes > Apariencia | AppearanceSettings.kt:1695 | conmutador | rara | siempre |
| Ocultar la barra de estado en pantalla completa — desc. «Oculta la barra de estado cuando el modo de letras a pantalla completa está activo» | Ajustes > Apariencia | AppearanceSettings.kt:1716 | conmutador | rara | siempre |

### Grupo «Más ajustes de letras» (2026-11-23, fila 735)

Las cuatro pantallas donde viven los ajustes de letras se enlazan entre sí; **no se movió ni se quitó nada**. Las cuatro filas aparecen en las cuatro pantallas (`LyricsSettingsLinks.kt`); la de la pantalla actual dice «Estás aquí» y no hace nada. El buscador de Ajustes devuelve las cuatro con «letras».

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Letras: aspecto | Ajustes > Apariencia | AppearanceSettings.kt:1931 | informativo («Estás aquí») | rara | siempre |
| Letras: fuentes | Ajustes > Apariencia | AppearanceSettings.kt:1931 | navegación → `settings/content` | rara | siempre |
| Letras: romanización | Ajustes > Apariencia | AppearanceSettings.kt:1931 | navegación → `settings/content/romanization` | rara | siempre |
| Letras: traducción con IA | Ajustes > Apariencia | AppearanceSettings.kt:1931 | navegación → `settings/ai` | rara | siempre |

### Grupo «Otros»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Pestaña abierta predeterminada | Ajustes > Apariencia | AppearanceSettings.kt:1745 | navegación (diálogo enum: Inicio/Buscar/Biblioteca…) | rara | siempre |
| Tipo de aparato — desc. «Automático (ahora: Tablet)» o la forma elegida *(NUEVO 2026-11-26, fila 895)* | Ajustes > Apariencia | AppearanceSettings.kt (`deviceFormChoiceText`) | navegación (diálogo enum: Automático/Móvil/Tablet/Plegable/TV) | rara | siempre; también en la búsqueda de Ajustes |
| Cambiar chip de biblioteca predeterminado | Ajustes > Apariencia | AppearanceSettings.kt:1759 | navegación (diálogo enum: Álbumes/Artistas/Listas/Canciones/Local) | rara | siempre |
| Deslizar la canción a la derecha para reproducirla a continuación o a la izquierda para añadirla a la cola | Ajustes > Apariencia | AppearanceSettings.kt:1776 | conmutador | rara | siempre |
| Deslizar la canción para quitarla de la lista de reproducción | Ajustes > Apariencia | AppearanceSettings.kt:1796 | conmutador | rara | siempre |
| Escuchar juntos en la barra superior — desc. «Mostrar Escuchar juntos en la barra superior en lugar de en la barra de navegación» | Ajustes > Apariencia | AppearanceSettings.kt:1816 | conmutador | rara | siempre |
| Tamaño de la celda de la cuadrícula | Ajustes > Apariencia | AppearanceSettings.kt:1837 | navegación (diálogo enum: Pequeño/Grande) | rara | siempre |

### Grupo «Listas de reproducción automáticas»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Ver lista de reproducción "Canciones que me gustan" | Ajustes > Apariencia | AppearanceSettings.kt:1866 | conmutador | rara | siempre |
| Ver lista de reproducción "Descargado" | Ajustes > Apariencia | AppearanceSettings.kt:1886 | conmutador | rara | siempre |
| Exportado | Ajustes > Apariencia | AppearanceSettings.kt:1906 | conmutador | rara | siempre |
| Ver lista de reproducción "Top" | Ajustes > Apariencia | AppearanceSettings.kt:1926 | conmutador | rara | siempre |
| Ver lista de reproducción "En caché" | Ajustes > Apariencia | AppearanceSettings.kt:1946 | conmutador | rara | siempre |
| Mostrar lista de reproducción "Subidas" | Ajustes > Apariencia | AppearanceSettings.kt:1966 | conmutador | rara | siempre |

### Barra superior

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener pulsado) | Ajustes > Apariencia | AppearanceSettings.kt:1996 | navegación | constante | siempre |

---

## 18.3 Ajustes > Apariencia > Tema y colores — `settings/appearance/theme`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/ThemeScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (barra superior «Tema y colores») | Ajustes > Apariencia > Tema | ThemeScreen.kt:235 | navegación | constante | siempre |
| Modo de tema (encabezado de sección) | Ajustes > Apariencia > Tema | ThemeScreen.kt:262 | informativo | — | siempre |
| Tema del sistema (tarjeta) | Ajustes > Apariencia > Tema | ThemeScreen.kt:275 | acción primaria (selección exclusiva) | ocasional | siempre |
| Light (hardcoded) (tarjeta) | Ajustes > Apariencia > Tema | ThemeScreen.kt:285 | acción primaria (selección exclusiva) | ocasional | siempre |
| Dark (hardcoded) (tarjeta) | Ajustes > Apariencia > Tema | ThemeScreen.kt:297 | acción primaria (selección exclusiva) | ocasional | siempre |
| AMOLED (hardcoded) (tarjeta) — activa además negro puro en el minirreproductor | Ajustes > Apariencia > Tema | ThemeScreen.kt:304 | acción primaria (selección exclusiva) | ocasional | siempre |
| Paleta de colores (encabezado) | Ajustes > Apariencia > Tema | ThemeScreen.kt:323 | informativo | — | siempre |
| 44 muestras de color (una fila de control por muestra) — ver lista abajo | Ajustes > Apariencia > Tema | ThemeScreen.kt:347 (bucle) / definidas en ThemeScreen.kt:129-177 | acción primaria (selección exclusiva) | ocasional | siempre |
| Intensidad del color (encabezado + texto explicativo variable) | Ajustes > Apariencia > Tema | ThemeScreen.kt:425 | informativo | — | siempre; el texto cambia si hay preset activo / si no hay color elegido |
| Suave — «Tonos de Material (predeterminado)» | Ajustes > Apariencia > Tema | ThemeScreen.kt:453 | acción primaria (selección exclusiva) | rara | siempre (inerte si preset activo o color = dinámico) |
| Vívido — «Saturación completa» | Ajustes > Apariencia > Tema | ThemeScreen.kt:453 | acción primaria (selección exclusiva) | rara | ídem |
| Fiel — «Tu color exacto» | Ajustes > Apariencia > Tema | ThemeScreen.kt:453 | acción primaria (selección exclusiva) | rara | ídem |
| Color personalizado (encabezado) — «Escribe un código hexadecimal. #RRGGBB o el corto #RGB…» | Ajustes > Apariencia > Tema | ThemeScreen.kt:563 | informativo | — | siempre |
| Vista previa del color (recuadro «Aa») | Ajustes > Apariencia > Tema | ThemeScreen.kt:603 | informativo | — | siempre |
| Código hexadecimal (campo de texto, máx. 9 caracteres) | Ajustes > Apariencia > Tema | ThemeScreen.kt:616 | acción secundaria | rara | siempre; muestra «Código no válido. Usa #RRGGBB o #RGB.» si no parsea |
| Aplicar color (botón) | Ajustes > Apariencia > Tema | ThemeScreen.kt:640 | acción primaria | rara | habilitado solo si el hex parsea (`parsed != null`) |

Muestras de la paleta (ThemeScreen.kt:129-177), en orden: Dinámico · Muestreo · Carmesí · Rosa · Morado · Púrpura intenso · Índigo · Azul · Celeste · Cian · Verde azulado · Verde · Verde claro · Lima · Amarillo · Ámbar · Naranja · Naranja intenso · Marrón · Gris · Gris azulado · Rojo vivo · Naranja vivo · Ámbar vivo · Amarillo vivo · Lima vivo · Verde vivo · Menta vivo · Cian vivo · Azul vivo · Violeta vivo · Magenta vivo · Rosa vivo · Rojo oscuro · Ámbar oscuro · Verde oscuro · Verde azulado oscuro · Azul marino · Violeta oscuro · Ciruela · Carbón · Marfil. (44 controles individuales.)

---

## 18.4 Ajustes > Apariencia > Liquid Glass (Beta) — `settings/appearance/liquidglass`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/GlassEffectSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Activar Liquid Glass — desc. «Renderizar el cristal líquido consume muchos recursos…» / «No disponible en este dispositivo», y debajo (fila 1051) la nota del diseño nuevo en el teléfono (la de «Mini reproductor de cristal») | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:168 | conmutador | rara | fila visible siempre; habilitada solo si `glassEligible` |
| Viveza — «Aumenta la saturación del fondo del cristal» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:209 | navegación (diálogo con slider 0–2) | rara | siempre; habilitada con Liquid Glass + «Cristal interactivo» o, desde la fila 1051, con el diseño nuevo en el teléfono sin Modo alto rendimiento (lo usan la barra y el mini); igual Radio de desenfoque y Aberración cromática |
| Radio de desenfoque — «Cantidad de desenfoque en la superficie de cristal» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:215 | navegación (diálogo con slider 0–100) | rara | siempre |
| Altura de refracción de la lente | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:221 | navegación (diálogo con slider 0–1) | rara | siempre |
| Cantidad de refracción de la lente | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:226 | navegación (diálogo con slider 0–1) | rara | siempre |
| Aberración cromática | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:231 | conmutador | rara | siempre |
| Efecto de profundidad | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:251 | conmutador | rara | siempre |
| Tinte de la superficie — «Color de tinte aplicado a la superficie de cristal…» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:279 | navegación (abre selector de color) | rara | siempre |
| Opacidad de la superficie — «Opacidad del tinte del cristal para mejorar la legibilidad» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:285 | navegación (diálogo con slider 0–1) | rara | siempre |
| Color del texto sobre cristal | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:291 | navegación (abre selector de color) | rara | siempre |
| Reproductor de cristal — desc. «Aún no disponible — el reproductor a pantalla completa no usa el efecto de cristal» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:309 | conmutador (DESHABILITADO en código: `enabled = false`, `onCheckedChange = null`) | rara | nunca operable |
| Mini reproductor de cristal — desc. (fila 1051) «Con el diseño nuevo en el teléfono, la barra de abajo y el mini reproductor llevan siempre cristal (salvo con el Modo alto rendimiento); este interruptor se aplica al diseño anterior y a las ventanas anchas» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:237 | conmutador | rara | siempre |
| Barra de navegación de cristal — desc. (fila 1051) la misma que «Mini reproductor de cristal» | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:262 | conmutador | rara | siempre |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:515 | navegación | constante | siempre |

Botones dentro de cada diálogo de slider (Viveza / Radio / Altura lente / Cantidad lente / Opacidad): **Restablecer** (GlassEffectSettings.kt:385, 404, 423, 442, 461), **Cancelar** (387, 406, 425, 444, 463), **OK [SIN TRADUCIR]** (388, 407, 426, 445, 464). El slider en sí: 394, 413, 432, 451, 471.

---

## 18.5 Ajustes > Ajustes del reproductor — `settings/player`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/PlayerSettings.kt`

> **Revisado contra el código (2026-11-23, P19):** líneas al día. Cuatro filas ya NO están en esta pantalla y se
> conservan tachadas como histórico: «Calidad de sonido» y «Calidad de descarga» (los selectores se quitaron y
> la pantalla fija las preferencias antiguas en YouTube/Opus, `PlayerSettings.kt:101-105`), «Búsqueda
> progresiva» (siempre activa por orden del dueño, `PlayerSettings.kt:722-724`) y «Cargar automáticamente más
> canciones» (fila 294). Se añade «Ofrecer volver a la cola anterior» (fila 115), que faltaba. La transición
> suave ya no depende de `isLosslessSelected`. Título de la pantalla: «Reproductor y sonido»
> (`R.string.player_and_audio`, `PlayerSettings.kt:1052`).

### Grupo «Ahorro de datos» (hardcoded)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Modo ahorro de datos (hardcoded) — desc. «Fuerza el audio en Opus y desactiva letras automáticas, videos, precarga, canvas y scrobbling para gastar el mínimo de datos» (hardcoded) | Ajustes > Reproductor | PlayerSettings.kt:415 | conmutador | ocasional | siempre |
| **Calidad con Wi-Fi** — desc. la calidad elegida: «Alta (la mejor disponible)» o «Ahorro (gasta menos datos)»; con el modo ahorro de datos activado, «Ahorro: lo fija el modo ahorro de datos» (fila 811). Vale para toda red que no sea de datos móviles | Ajustes > Reproductor | PlayerSettings.kt:472 (diálogo 391) | navegación (EnumDialog de 2 opciones) | rara | siempre |
| **Calidad con datos móviles** — desc. igual que la fila anterior (fila 811) | Ajustes > Reproductor | PlayerSettings.kt:478 (diálogo 391) | navegación (EnumDialog de 2 opciones) | rara | siempre |

### Grupo «Reproductor»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| ~~Calidad de sonido~~ — **ya no está en la pantalla**: sin selector; `AudioQualityKey` se fuerza a `OPUS` al abrirla. Su entrada del buscador de Ajustes sigue apuntando aquí (`SearchableSettings.kt:378`) | Ajustes > Reproductor | PlayerSettings.kt:92-105 | — | — | — |
| ~~Calidad de descarga~~ — **ya no está en la pantalla**: sin selector; `DownloadQualityKey` se fuerza a `YOUTUBE` al abrirla. Su entrada del buscador sigue apuntando aquí (`SearchableSettings.kt:379`) | Ajustes > Reproductor | PlayerSettings.kt:92-105 | — | — | — |
| Transición suave — desc. «Transición suave entre canciones» (con insignia) | Ajustes > Reproductor | PlayerSettings.kt:462 | conmutador | ocasional | siempre; al activar muestra el diálogo «Función beta» (`PlayerSettings.kt:384`) |
| Duración de la transición suave (slider en línea, 1–15 s) | Ajustes > Reproductor | PlayerSettings.kt:497 (slider 503) | acción secundaria (slider) | ocasional | solo si `crossfadeEnabled` |
| Estilo de transición (hardcoded) — desc. muestra la curva activa. La curva 4 (la de por defecto) se llama **«Cruce natural (una baja mientras la otra sube)»** desde la fila 812 (antes «Ascenso (entra rápido, sale lento)»); el valor guardado sigue siendo 4 | Ajustes > Reproductor | PlayerSettings.kt:561 (diálogo 377) | navegación (EnumDialog de 9 curvas) | ocasional | solo si `crossfadeEnabled` |
| Desactivar para álbumes sin pausas — desc. «No hacer transición suave si el álbum es sin pausas» | Ajustes > Reproductor | PlayerSettings.kt:518 | conmutador | rara | solo si `crossfadeEnabled` |
| Entrada suave al cambiar de canción (hardcoded) — desc. «Al saltar o elegir otra canción a mano, la nueva entra enseguida con un fundido muy corto (estilo AIMP) en vez de golpe» (hardcoded) | Ajustes > Reproductor | PlayerSettings.kt:543 | conmutador | ocasional | siempre |
| «En pausa: el Modo Fidelidad está activo (Ajustes ▸ Sonido)» (NUEVO, fila 902) — línea bajo la descripción de «Transición suave» y de «Entrada suave al cambiar de canción»; los interruptores siguen visibles y editables | Ajustes > Reproductor | PlayerSettings.kt (`FidelityPausedNote`) | informativo | ocasional | solo con el Modo Fidelidad activo |
| *(comportamiento, sin control nuevo — fila 903)* Con «Transición suave» activa, dos canciones seguidas del mismo álbum en su orden (pista n y n+1, sin aleatorio ni repetir una) pasan **sin fundido** (sin pausas), aunque «Desactivar para álbumes sin pausas» esté apagado; si no se conoce el orden del álbum, el fundido sigue como siempre | Ajustes > Reproductor | `playback/CrossfadeEngine.kt` (`isAlbumInOrderPair`) | — | — | — |
| Duración del historial (slider en línea, 5–120 s) | Ajustes > Reproductor | PlayerSettings.kt:556 (slider 565) | acción secundaria (slider) | rara | siempre |
| Activar descarga (offload) — desc. larga + motivos de bloqueo («Desactivado porque la transición suave está activa» / «…el ecualizador está activo» / «…el Volumen seguro está activo» / «…el audio espacial está activo» / «…mientras estás en una sala de Escuchar juntos» / «…el compresor suave, la protección del altavoz del teléfono, los graves para altavoces pequeños (fila 920) o un ancho estéreo cambiado están activos»; fila 714: el motivo sale de `AudioOffloadGate.blockReason`, la misma decisión que el servicio) | Ajustes > Reproductor | PlayerSettings.kt:589 | conmutador | rara | operable solo si `offloadBlockedReason == null` |
| Precargar la siguiente canción (hardcoded) — desc. «Almacena en caché la siguiente canción para reproducción sin cortes» (hardcoded) | Ajustes > Reproductor | PlayerSettings.kt:615 | conmutador | ocasional | siempre |
| Saltar segmentos sin música — desc. «Salta patrocinios, autopromoción y partes sin música usando la base comunitaria SponsorBlock…» | Ajustes > Reproductor | PlayerSettings.kt:637 | conmutador | ocasional | siempre |
| Límite de precarga (hardcoded) (slider en línea 1–10, 9 pasos) | Ajustes > Reproductor | PlayerSettings.kt:660 (slider 664) | acción secundaria (slider) | rara | solo si `preloadNextSongEnabled` |
| Precargar letras (hardcoded) — desc. «También almacena en caché las letras de las canciones precargadas» (hardcoded) | Ajustes > Reproductor | PlayerSettings.kt:676 | conmutador | rara | solo si `preloadNextSongEnabled` |
| Transmitir con Google Cast — desc. «Habilitar la transmisión de audio a Chromecast y otros dispositivos compatibles con Cast» | Ajustes > Reproductor | PlayerSettings.kt:700 | conmutador | rara | solo si `BuildConfig.CAST_AVAILABLE` |
| ~~Búsqueda progresiva~~ — **ya no es un interruptor**: siempre activa por orden del dueño (2026-09-16); el comportamiento vive en `Thumbnail.kt` | Ajustes > Reproductor | PlayerSettings.kt:722-724 | — | — | — |

### Grupo «Cola»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Cola persistente — desc. «Restaura tu última cola al iniciar la aplicación» | Ajustes > Reproductor | PlayerSettings.kt:733 | conmutador | rara | siempre |
| ~~Cargar automáticamente más canciones~~ — **ya no es un interruptor (fila 294)**: la continuación de la cola está siempre activa (`MusicService.autoLoadMoreHint` fijo en `true`) | Ajustes > Reproductor | — | — | — | — |
| Deshabilitar cargar más al repetir todo — desc. «No cargar automáticamente más canciones ni contenido similar cuando el modo repetir todo esté habilitado» | Ajustes > Reproductor | PlayerSettings.kt:754 | conmutador | rara | siempre |
| Habilitar contenido similar — desc. «Añadir automáticamente más canciones similares cuando se alcance el final de la cola» | Ajustes > Reproductor | PlayerSettings.kt:775 | conmutador | ocasional | siempre |
| Aleatorio mejorado (hardcoded) — desc. «El aleatorio recuerda qué canciones ya sonaron en cada álbum, EP, playlist tuya, playlist que sigues y en la biblioteca, y no repite ninguna hasta haberlas puesto todas…» (hardcoded) | Ajustes > Reproductor | PlayerSettings.kt:796 | conmutador | ocasional | siempre |
| Aleatorio persistente — desc. «Mantener la reproducción aleatoria habilitada al iniciar nuevas canciones o listas de reproducción» | Ajustes > Reproductor | PlayerSettings.kt:817 | conmutador | ocasional | siempre |
| Recuerda mezclar y repetir — desc. «Recuerda el modo aleatorio y repetir al reiniciar la aplicación» | Ajustes > Reproductor | PlayerSettings.kt:838 | conmutador | rara | siempre |
| Aleatorizar lista de reproducción/álbum primero — desc. «Al reproducir aleatoriamente, reproduce primero todas las canciones de la lista de reproducción/álbum original y luego…» | Ajustes > Reproductor | PlayerSettings.kt:859 | conmutador | rara | siempre |
| Evitar pistas duplicadas en la cola — desc. «Al agregar una pista a la cola, elimínela de su posición anterior si ya está presente» | Ajustes > Reproductor | PlayerSettings.kt:880 | conmutador | rara | siempre |
| Ofrecer volver a la cola anterior — desc. «Cuando dejes una lista o tu biblioteca para poner un álbum o un artista, un aviso te ofrece volver a la cola que dejaste, a la misma canción y el mismo segundo…» (fila 115) | Ajustes > Reproductor | PlayerSettings.kt:901 | conmutador | rara | siempre |
| Saltar automáticamente a la siguiente canción cuando se produce un error — desc. «Asegura una experiencia de reproducción continua» | Ajustes > Reproductor | PlayerSettings.kt:922 | conmutador | rara | siempre |

### Grupo «Otros»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Detener la música cuando se cierre la aplicación | Ajustes > Reproductor | PlayerSettings.kt:951 | conmutador | rara | siempre |
| Pausar la música cuando se silencia el medio | Ajustes > Reproductor | PlayerSettings.kt:971 | conmutador | rara | siempre |
| Reanudar al conectar Bluetooth | Ajustes > Reproductor | PlayerSettings.kt:991 | conmutador | rara | siempre |
| Mantener la pantalla encendida cuando el reproductor está expandido | Ajustes > Reproductor | PlayerSettings.kt:1011 | conmutador | rara | siempre |

### Grupo «Avanzado» (hardcoded)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Descifrado de reproducción — desc. «Descifrado autorreparable de las transmisiones» | Ajustes > Reproductor | PlayerSettings.kt:1039 | navegación | rara | siempre |
| Atrás (tap; la pulsación larga «Ir al inicio» se eliminó en 0.6.145, fila 111) | Ajustes > Reproductor | PlayerSettings.kt:1054 | navegación | constante | siempre |

---

## 18.6 Ajustes > Sonido y ecualización — `settings/sound`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/SoundSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Ecualizador — desc. «Activa o desactiva el procesamiento de audio profesional» | Ajustes > Sonido | SoundSettings.kt:69 | navegación | ocasional | siempre |
| Auto-EQ (por auricular) (hardcoded) — desc. «Busca tu modelo y aplica su perfil AutoEq» (hardcoded) | Ajustes > Sonido | SoundSettings.kt:75 | navegación | rara | siempre |
| Volumen seguro — desc. «Iguala el volumen entre temas: baja los muy fuertes y sube los silenciosos (hasta +12 dB), con un limitador suave. Activado por defecto.» (fila 713; desde la fila 773 en `res/values*/sound_texts_strings.xml`, es + en, mismo texto en español) | Ajustes > Sonido | SoundSettings.kt:125 | conmutador | ocasional | siempre (por defecto ON) |
| ~~Simulador Tidal~~ — **movido (fila 358)**: era el mismo interruptor que «Firma de sonido Tidal» del Ecualizador (misma clave `TidalSimulationEnabledKey`, depende del interruptor del EQ). Sigue en Ajustes > Sonido > Ecualizador > Efectos y en la búsqueda de Ajustes. | — | — | — | — | — |
| Compresor suave (pegamento) — desc. «Compresión 2:1 por encima de −12 dB, sin ganancia de compensación: baja un poco los pasajes fuertes para unir la mezcla. Apagado por defecto.» (desde la fila 773 en `res/values*/sound_texts_strings.xml`, es + en, mismo texto en español) | Ajustes > Sonido > Masterización | SoundSettings.kt:196 | conmutador | rara | siempre (por defecto **OFF**, `GlueCompressorDefault`; fila 712) |
| Dither de salida (hardcoded) — desc. **cambia con «Procesado en 32 bits»**: apagado, explica que actúa cuando la salida es de 16 bits (lo normal con Opus/AAC/MP3) y que el Hi-Res en gama media/alta ya sale en 32 bits; encendido, que solo actúa cuando la salida vuelve a 16 bits (tempo/tono, Escuchar juntos, gama baja). **Sigue visible y activo en los dos estados** — no es un control inerte: el dither sigue actuando en esos casos (plan A3, fila 336) | Ajustes > Sonido > Masterización | SoundSettings.kt:177 | conmutador | rara | siempre (por defecto ON) |
| **Procesado en 32 bits (experimental)** (hardcoded, NUEVO plan A3) — desc. «El ecualizador y la salida trabajan en coma flotante de 32 bits también con audio de 16 bits (Opus, AAC, MP3)… Se aplica desde la siguiente canción. Vuelve a 16 bits si cambias tempo o tono y en Escuchar juntos. Sin efecto en equipos de gama baja…» | Ajustes > Sonido > Masterización | SoundSettings.kt:204 | conmutador | rara | siempre (por defecto **OFF**, `Float32ProcessingDefault`; fila 336) |
| Proteger el altavoz del teléfono (hardcoded) | Ajustes > Sonido > Masterización | SoundSettings.kt:225 | conmutador | rara | siempre (por defecto OFF, fila 325) |
| **Graves para altavoces pequeños** (NUEVO, fila 920; `sound_virtual_bass_title`/`_desc`, es + en; indexada en la búsqueda de Ajustes) — desc. «Hace oír los graves que el altavoz del teléfono no puede dar: quita los que no reproduce (por debajo de ≈150 Hz) y añade sus armónicos. Solo actúa en el altavoz del teléfono; nunca con auriculares, Bluetooth, un DAC USB ni en Modo Fidelidad. Apagado por defecto.» + línea «Recomendado ahora: la música sale por el altavoz del teléfono.» (`sound_virtual_bass_suggested`) solo con el interruptor apagado y la música saliendo por el altavoz del teléfono (se relee en cada alta/baja de salida, sin sondeo) | Ajustes > Sonido > Volumen y protección (tras «Proteger el altavoz del teléfono») | SoundSettings.kt (`VirtualBassEnabledKey`) | conmutador | rara | siempre (por defecto **OFF**, `VirtualBassDefault`); lleva «En pausa» con el Modo Fidelidad |
| Headroom automático (hardcoded) | Ajustes > Sonido > Masterización | SoundSettings.kt:240 | conmutador | rara | siempre (por defecto OFF) |
| **Graves y agudos a volumen bajo** (NUEVO, fila 918; `loudness_comp_title`/`_desc`, es + en, indexada en la búsqueda de Ajustes) — desc. «A volumen bajo el oído pierde graves y algo de agudos (curvas de igual sonoridad ISO 226). Esto los sube según el volumen de Android: hasta +8 dB de graves y +3 dB de agudos, nada al máximo. Aura no sabe cuánto suena de verdad tu salida: con el volumen absoluto del Bluetooth o con un amplificador sigue la posición del volumen, no los decibelios reales. Con «Headroom automático» encendido baja el resto lo mismo para no saturar. Android 9 o superior.» + línea «En pausa…» del Modo Fidelidad | Ajustes > Sonido > Volumen y protección (última fila, debajo de «Proteger el altavoz del teléfono») | SoundSettings.kt (`LoudnessCompensationEnabledKey`) | conmutador | rara | siempre (por defecto **OFF**, `LoudnessCompensationDefault`) |
| «Intensidad: N %» + deslizador 0-100 % en pasos de 10 (NUEVO, fila 918; `loudness_comp_intensity`) dentro de la misma fila | Ajustes > Sonido > Volumen y protección | SoundSettings.kt (`LoudnessCompensationIntensityKey`) | deslizador | rara | **siempre visible**; solo se puede mover con el interruptor encendido (por defecto 100 %, `LoudnessCompensationIntensityDefault`) |
| Ancho estéreo: N % (hardcoded) — deslizador 50-150 %; tocar la fila lo devuelve a 100 % | Ajustes > Sonido > Masterización | SoundSettings.kt:255 | deslizador | rara | siempre |
| **Modo Fidelidad** (NUEVO, fila 902, decisión H17) — desc. «Envía el audio a la salida sin tocarlo. Mientras está activo no se aplican el ecualizador, Volumen seguro, el ancho estéreo, el compresor, los graves para altavoces pequeños (fila 920), el fundido entre canciones, la entrada suave al cambiar de canción ni el tempo y el tono. El Hi-Res sigue saliendo en 32 bits en coma flotante. Con un DAC USB en Android 14 o posterior la app pide salida bit-perfect, que solo se aplica si el DAC ofrece el formato exacto de la pista: un DAC sin modo de 32 bits en coma flotante solo puede darla en las pistas de 16 bits. Tus ajustes se guardan y vuelven al apagarlo.» (`fidelity_mode_title`/`_desc`, es + en; indexada en la búsqueda de Ajustes) | Ajustes > Sonido > Calidad de salida (primera fila) | SoundSettings.kt (`FidelityModeKey`) | conmutador | rara | siempre (por defecto **OFF**) |
| «En pausa: el Modo Fidelidad está activo (Ajustes ▸ Sonido)» (NUEVO, fila 902, `fidelity_mode_paused`) — línea bajo la descripción de Ecualizador, Volumen seguro, Headroom automático, Ancho estéreo, Compresor suave, Procesado en 32 bits, Dither de salida y (fila 920) Graves para altavoces pequeños. **Los controles siguen visibles y editables** (se guarda lo que elijas y se aplica al apagar el modo); «Proteger el altavoz del teléfono» no la lleva: el modo la conserva | Ajustes > Sonido | SoundSettings.kt (`FidelityPausedNote`) | informativo | rara | solo con el Modo Fidelidad activo |

Nota: esta pantalla NO tiene barra superior ni botón Atrás propios (`SoundSettings.kt` no declara `TopAppBar`).

**Fila 358 (2026-10-08) — orden nuevo de esta pantalla:** Ecualizador → **Volumen y protección** (Volumen seguro, Headroom automático, Proteger el altavoz del teléfono) → **Espacio y dinámica** (Ancho estéreo, Compresor suave) → **Calidad de salida** (Procesado en 32 bits, Dither de salida). Los números de línea de la tabla son anteriores a esta reordenación. La fila «Auto-EQ» de la tabla ya no está aquí desde antes: vive dentro del Ecualizador.
**Fila 902 (2026-11-27):** «Calidad de salida» empieza ahora por **Modo Fidelidad** (Modo Fidelidad → Procesado en 32 bits → Dither de salida). No se quitó ni se ocultó nada.
**Fila 918 (2026-11-27):** «Volumen y protección» suma al final **Graves y agudos a volumen bajo** (con su deslizador de intensidad); la lista de filas con la nota «En pausa» del Modo Fidelidad pasa a 8. No se quitó, movió ni ocultó nada.

---

## 18.7 Ajustes > Sonido > Ecualizador — `settings/equalizer`

**Fila 358 (2026-10-08) — orden nuevo:** interruptor del ecualizador → Preamplificación (+ medidor FFT si está activo) → curva + presets de fábrica → presets guardados → Auto-EQ → Gráfico/Paramétrico + bandas → Guardar → **Efectos** (Firma de sonido Tidal, Audio espacial) → **Herramientas** (Medidor FFT en vivo, Verificar ecualizador) → EQ por dispositivo → Exportar / Importar. «Volumen Seguro» SALE de esta pantalla (era el mismo interruptor que el de Ajustes > Sonido, donde sigue). Fila 357: quedan 14 presets de fábrica (ver `FactoryPreset`); fila 912: 15, con «Aura Referencia» al final. Los números de línea de la tabla son anteriores.

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/equalizer/axion/AxionEqScreen.kt`
(También accesible desde el reproductor: `ui/menu/PlayerMenu.kt:838` y `ui/player/Player.kt:2100`.) **[RETIRADO D-002]**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (barra superior «Ecualizador») | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:128 | navegación | constante | siempre |
| «El ecualizador está en pausa» + «El Modo Fidelidad está activo, así que nada de esta pantalla cambia lo que oyes. Tus ajustes se guardan y vuelven a aplicarse al apagarlo en Ajustes ▸ Sonido.» (NUEVO, fila 902; aviso bajo el de «El ecualizador no está sonando», `ui/component/FidelityModeNotice.kt` `FidelityModeEqBanner`) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt (`FidelityModeEqBanner()`) | informativo | rara | solo con el Modo Fidelidad activo |
| Ecualizador (activar/desactivar) — desc. «Activa o desactiva el procesamiento de audio profesional» | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:299 | conmutador | ocasional | siempre |
| «Auto-EQ activo — tu EQ se suma encima» (chip informativo) (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:346 | informativo | ocasional | solo si hay un perfil Auto-EQ aplicado |
| Quitar Auto-EQ (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:349 | destructiva | rara | solo si hay un perfil Auto-EQ aplicado · **fila 802:** devuelve el preamp que había antes de activar Auto-EQ |
| Guardar (preajuste) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:392 | acción primaria | ocasional | siempre |
| Exportar perfiles (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:424 | acción secundaria | rara | siempre (abre SAF `aura-eq-perfiles.json`) |
| Importar (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:429 | acción secundaria | rara | siempre (abre SAF `application/json`) |
| EQ por dispositivo (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:437 | navegación (abre diálogo) | rara | siempre |
| Preamplificación (slider, rango −20 dB … +9 dB; fila 790) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:653 | acción secundaria (slider) | ocasional | siempre (inerte si EQ desactivado) |
| Chips de preajustes (fila con scroll horizontal; uno por preajuste) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:719 | acción primaria (selección) | ocasional | `onClick` solo actúa `if (enabled)` |
| Chip «Aura Referencia» (NUEVO, fila 912; `FactoryPreset.AURA_REFERENCIA`, el último de la enumeración: ahora son 15 presets de fábrica y no se quitó ninguno, «Aura Hi-Res v3» sigue) — desc. «Referencia neutra: un toque de cuerpo en los graves y ningún realce en los agudos. Voces limpias, detalle sin arena y sin cansar, también en streaming.» | Ajustes > Sonido > Ecualizador | `eq/data/EqConstants.kt` (`AURA_REFERENCIA`), mostrado por el bucle de chips de AxionEqScreen.kt | acción primaria (selección) | ocasional | siempre; es la curva con la que arranca una instalación NUEVA (las existentes no cambian) |
| Diálogo «Verificar ecualizador», línea de headroom (CAMBIA, fila 911): «salida» es ahora el **pico real** (4x) tras el limitador de pico real; aprueba hasta −0,8 dBTP (antes −0,2 dBFS de pico de muestra) y la nota dice «el limitador de pico real (techo −1 dBTP) lo contiene en la salida» (antes «techo −0.3 dBFS») | Ajustes > Sonido > Ecualizador > Herramientas > Verificar ecualizador | `EqVerificationDialog.kt:62-69`, `AxionEqViewModel.kt` (`HEADROOM_LIMIT_DBFS`) | informativo | rara | tras pulsar «Verificar ecualizador» |
| 10 sliders de banda: 31 / 62 / 125 / 250 / 500 / 1k / 2k / 4k / 8k / 16k Hz | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:808 (bucle) — slider en 1366; etiquetas en `eq/data/EqConstants.kt:9-12` | acción primaria (slider ×10) | diaria | modo Gráfico; inerte si EQ desactivado |
| Restablecer (EQ gráfico) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:821 | destructiva | ocasional | habilitado solo si EQ activo |
| Gráfico (hardcoded) (botón segmentado) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:838 | acción primaria (cambio de modo) | ocasional | `onClick` solo `if (enabled)` |
| Paramétrico (hardcoded) (botón segmentado) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:844 | acción primaria (cambio de modo) | ocasional | `onClick` solo `if (enabled)` |
| Curva paramétrica interactiva (arrastre de bandas sobre el gráfico) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1088 (`pointerInput`) | acción primaria (gesto) | diaria | solo en modo Paramétrico |
| Q (slider de la banda paramétrica seleccionada) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1224 | acción secundaria (slider) | ocasional | solo modo Paramétrico, con banda seleccionada |
| Quitar banda (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1245 | destructiva | ocasional | habilitado solo si `canRemove` |
| Añadir banda (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1263 | acción primaria | ocasional | solo modo Paramétrico |
| Restablecer (paramétrico) (hardcoded) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1273 | destructiva | ocasional | solo modo Paramétrico |
| Tipo de filtro: PK / LSC / HSC (hardcoded, 3 botones segmentados) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1332 (bucle) | acción primaria (selección) | ocasional | `onClick` solo `if (enabled)` |
| Personalizado — icono de editar (gestionar preajustes) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1423 | navegación (abre diálogo) | rara | siempre |
| Fila de preajuste guardado (aplicar) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1446 (bucle) | acción primaria | ocasional | `onClick` solo `if (enabled)` |
| **2026-11-23 (fila 793):** «De-esser (control de eses)» — desc. **(CAMBIA, fila 917)** «Baja hasta 6 dB la zona de 5 a 9 kHz solo mientras las eses sobresalen del resto de la mezcla; sin eses el sonido no se toca. Solo con el ecualizador activado.» (antes «Baja hasta 5 dB la zona de 6,5 kHz solo cuando las eses suenan fuertes…»; mismo título, misma clave, mismo valor por defecto: el interruptor no se mueve ni se oculta) Grupo **Efectos**, debajo de «Firma de sonido Tidal»; clave `DeEsserEnabledKey`, **activado por defecto** (antes no tenía interruptor y sonaba siempre con el EQ encendido). Los textos del grupo Efectos (título, Firma de sonido Tidal y su descripción) pasan a `res/values*/eq_effects_strings.xml` (ES + EN), mismo texto en español. También en la búsqueda de Ajustes | Ajustes > Sonido > Ecualizador > Efectos | AxionEqScreen.kt (grupo «Efectos», `DeEsserEnabledKey`) | conmutador | rara | siempre (solo suena con el EQ activado) |
| **2026-11-23 (fila 793):** «De-esser (control de eses)» — desc. «Baja hasta 5 dB la zona de 6,5 kHz solo cuando las eses suenan fuertes. Solo con el ecualizador activado.» Grupo **Efectos**, debajo de «Firma de sonido Tidal»; clave `DeEsserEnabledKey`, **activado por defecto** (antes no tenía interruptor y sonaba siempre con el EQ encendido). Los textos del grupo Efectos (título, Firma de sonido Tidal y su descripción) pasan a `res/values*/eq_effects_strings.xml` (ES + EN), mismo texto en español. También en la búsqueda de Ajustes | Ajustes > Sonido > Ecualizador > Efectos | AxionEqScreen.kt (grupo «Efectos», `DeEsserEnabledKey`) | conmutador | rara | siempre (solo suena con el EQ activado) |
| **Fila 921 (2026-11-27):** «Comparar A/B (mantén presionado para oír B)» (`eq_ab_compare_button`, ES+EN) — mientras se mantiene suena la referencia B (sin bandas, sin Firma Tidal, sin espacial, sin de-esser: lo mismo que apaga el interruptor del EQ) **con el nivel igualado** al de tu sonido A (ruido rosa sobre la curva + preamp/headroom automático); al soltar vuelve A. No guarda nada. **Sustituye** al botón «Mantén presionado para escuchar sin EQ» (texto en el código, solo en modo Gráfico, dentro del panel de la banda seleccionada, sin nivel igualado y no listado antes aquí): ahora está debajo del editor de bandas en **los dos modos** (Gráfico y Paramétrico) | Ajustes > Sonido > Ecualizador, debajo de las bandas y encima de «Guardar» | AxionEqScreen.kt:1003 (`AbCompareCard`, definido en :1719) | acción secundaria (mantener) | ocasional | operable con el EQ activado y sin Modo Fidelidad |
| **Fila 921:** línea bajo «Comparar A/B»: en reposo «A es tu sonido. B es la misma canción sin el ecualizador ni sus efectos, al mismo nivel (igualado con ruido rosa, ±0,5 dB)… No se guarda nada.» (`eq_ab_compare_desc`); mientras se oye B «Escuchando B: sin ecualizador ni efectos, nivel igualado en ±X,X dB» (`eq_ab_compare_listening_b`); con el EQ apagado «Activa el ecualizador para comparar.» (`eq_ab_compare_needs_eq`); con el Modo Fidelidad «No disponible en Modo Fidelidad: el ecualizador y sus efectos ya están fuera, así que lo que oyes es la referencia.» (`eq_ab_compare_unavailable_fidelity`) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt (`AbCompareCard`) | informativo | ocasional | siempre (el texto depende del estado) |

---

## 18.8 Ajustes > Sonido > Auto-EQ (por auricular) — `settings/sound/autoeq`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/equalizer/autoeq/AutoEqScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Auto-EQ activado (tarjeta de estado, hardcoded) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:171 | informativo | ocasional | solo si hay un perfil aplicado · **fila 802:** al apagarlo vuelve el preamp que había antes de activar Auto-EQ; al encenderlo, el del perfil |
| «Para corrección pura, elige el preset Bypass» (pista, `autoeq_bypass_hint` ES+EN, fila 792) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:208 | informativo | ocasional | siempre |
| «Catálogo: N modelos» / «Catálogo no cargado» (hardcoded) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:191 | informativo | ocasional | siempre |
| Actualizar base de datos / «Actualizando…» (hardcoded) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:196 | acción secundaria | rara | siempre |
| Buscar (ej. WH-1000XM5) (campo de texto, hardcoded) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:204 | acción secundaria | ocasional | siempre |
| «No se pudo cargar el catálogo AutoEq. Pulsa 'Actualizar base de datos'.» (hardcoded) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:216 | informativo | rara | solo si el catálogo falló |
| Favorito (estrella) por modelo | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:234 | acción secundaria (conmutador) | ocasional | una por fila del catálogo |
| Fila de auricular (aplicar perfil) | Ajustes > Sonido > AutoEQ | AutoEqScreen.kt:242 | acción primaria | rara | `clickable(enabled = eqEnabled)` — inerte si el ecualizador está apagado · **fila 916:** el perfil sale del catálogo incluido en la app (sin red); solo un modelo que no esté en él se descarga como antes |
| **Fila 916:** «Créditos de los perfiles de auriculares: AutoEq de Jaakko Pasanen (licencia MIT), con mediciones de oratory1990, crinacle, Rtings…» (`autoeq_credits`, ES+EN) | Ajustes > Sonido > AutoEQ, debajo de la pista de Bypass | AutoEqScreen.kt:216 | informativo | rara | siempre |
| **Fila 915:** «Este auricular» (título) + «Corrección automática: <modelo> (<fuente>)» / «Medición encontrada: <modelo> (<fuente>)» / «No hay medición para el auricular Bluetooth conectado…» (`autoeq_device_*`, ES+EN) | Ajustes > Sonido > AutoEQ, debajo de los créditos | AutoEqDeviceOffer.kt:166 (desde AutoEqScreen.kt:222) | informativo | ocasional | solo con un auricular Bluetooth como salida |
| **Fila 915:** «Quitar» (la corrección automática de este auricular) | Ajustes > Sonido > AutoEQ > Este auricular | AutoEqDeviceOffer.kt:192 | destructiva | rara | solo si el auricular conectado tiene corrección asignada · devuelve lo que había (tu Auto-EQ o ninguno, y tu preamp) |
| **Fila 915:** «Corregir automáticamente» | Ajustes > Sonido > AutoEQ > Este auricular | AutoEqDeviceOffer.kt:199 | acción primaria | rara | solo si el nombre del auricular está en el catálogo y no tiene corrección · sigue disponible aunque se haya rechazado el aviso · inactivo (con la nota «Aplicar automáticamente… está apagado», `autoeq_device_auto_apply_off`) si el interruptor de EQ por dispositivo está apagado |
| **Fila 915:** «Realce máximo de la corrección automática» + chips **+3 dB / +6 dB / +9 dB** (por defecto +6) | Ajustes > Sonido > AutoEQ > Este auricular | AutoEqDeviceOffer.kt:211-214 | conmutador (selección) | rara | solo con un auricular Bluetooth como salida · cambia la corrección al momento si está encendida |
| **Fila 915:** Diálogo **«Corregir el sonido para <modelo>»** + **Corregir** / **Ahora no** (`autoeq_offer_*`, ES+EN) | Cualquier pantalla > diálogo (`MainActivity.kt:3196` → `AutoEqDeviceOffer.kt:129`) | — | acción primaria | rara | una sola vez por auricular Bluetooth cuyo nombre está en el catálogo, sin corrección asignada y con «Aplicar automáticamente» encendido; tocar fuera = «Ahora no». La misma opción queda en Ajustes > Sonido > AutoEQ > Este auricular. **Fila 919:** no aparece si la salida Bluetooth es un altavoz, una barra de sonido o un coche (clase Bluetooth o, sin permiso, el nombre: `OutputClassifier.isHeadphones`); la sección «Este auricular» de la pantalla no cambia |

---

## 18.9 Ajustes > Contenido — `settings/content`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/ContentSettings.kt`

### Grupo «General»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Idioma de contenido predeterminado | Ajustes > Contenido | ContentSettings.kt:631 | navegación (diálogo de lista) | rara | siempre |
| País de contenido predeterminado | Ajustes > Contenido | ContentSettings.kt:641 | navegación (diálogo de lista) | rara | siempre |
| Región de sugerencias (hardcoded) | Ajustes > Contenido | ContentSettings.kt:651 | navegación (hoja inferior) | rara | siempre |
| Ocultar contenido explícito | Ajustes > Contenido | ContentSettings.kt:661 | conmutador | rara | siempre |
| Ocultar canciones de vídeo | Ajustes > Contenido | ContentSettings.kt:681 | conmutador | rara | siempre |
| Ocultar Shorts | Ajustes > Contenido | ContentSettings.kt:702 | conmutador | rara | siempre |

### Grupo «Página del Artista»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Mostrar descripción del artista | Ajustes > Contenido | ContentSettings.kt:730 | conmutador | rara | siempre |
| Ver numero de suscriptores | Ajustes > Contenido | ContentSettings.kt:750 | conmutador | rara | siempre |
| Ver oyentes mensuales | Ajustes > Contenido | ContentSettings.kt:770 | conmutador | rara | siempre |
| Mostrar video lienzo del artista — desc. «Muestra un video en bucle junto al nombre del artista en su página» | Ajustes > Contenido | ContentSettings.kt:790 | conmutador | rara | siempre |
| Mostrar video de fondo del artista — desc. «Muestra un video artístico en movimiento en bucle detrás de la imagen del artista» | Ajustes > Contenido | ContentSettings.kt:811 | conmutador | rara | siempre |

### Grupo «Música local» *(NUEVO, fila 880; entre «Configuración del catálogo en línea» e «Idioma de la aplicación»)*

Cómo se leen las etiquetas de artista de los archivos del móvil (Biblioteca ▸ Local, sus artistas y álbumes). Se aplica en el
siguiente escaneo; quien ya usa música local recibe uno automático 30 s después de cambiarlo (fila 881, sin reabrir archivos).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **Separar artistas** — desc. «Qué separa varios artistas en las etiquetas de tus archivos. Se aplica en el próximo escaneo de tu música local.» | Ajustes > Contenido > Música local | `ui/screens/settings/ContentSettings.kt` (fila del grupo «Música local») | navegación (diálogo) | rara | siempre |
| Diálogo «Separar artistas»: una casilla por separador, escrito tal cual («;», « / », « feat. », « ft. », « & », «, », « x »); por defecto todos menos « & »; nota «« & » viene desactivado…»; Guardar / Cancelar | Ajustes > Contenido > Música local > Separar artistas | `ContentSettings.kt` (`showArtistSeparatorsDialog`) · separadores en `localmedia/LocalArtistSplit.kt` | conmutador (casillas) + acción primaria | rara | solo con el diálogo abierto |
| **Nombres que no se separan** — desc. «AC/DC, Simon & Garfunkel… Añade los tuyos, uno por línea.» | Ajustes > Contenido > Música local | `ContentSettings.kt` (fila del grupo «Música local») | navegación (diálogo) | rara | siempre |
| Diálogo «Nombres que no se separan»: campo de texto de varias líneas («Un nombre por línea»), la lista de los que ya vienen incluidos («Ya incluidos: …», `BuiltInArtistNameExceptions`); Guardar / Cancelar | Ajustes > Contenido > Música local > Nombres que no se separan | `ContentSettings.kt` (`showArtistExceptionsDialog`) | entrada de texto + acción primaria | rara | solo con el diálogo abierto |

### Grupo «Idioma de la aplicación»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Idioma de la aplicación (abre los ajustes de idioma per-app del sistema) | Ajustes > Contenido | ContentSettings.kt:841 | navegación | rara | solo Android 13+ (`SDK_INT >= TIRAMISU`) |
| Idioma de la aplicación (diálogo interno de selección) | Ajustes > Contenido | ContentSettings.kt:854 | navegación (diálogo de lista) | rara | solo Android 12 o anterior |

### Grupo «Proxy»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Versión IP de la red (Automático / IPv4 forzado / IPv6 forzado) | Ajustes > Contenido | ContentSettings.kt:873 | navegación (diálogo enum) | rara | siempre |
| Activar «proxy» | Ajustes > Contenido | ContentSettings.kt:888 | conmutador | rara | siempre |
| Configurar proxy | Ajustes > Contenido | ContentSettings.kt:911 | navegación (diálogo) | rara | solo si `proxyEnabled` |
| **Permiso «Dispositivos cercanos» / red local para el proxy** *(diálogo del sistema; NUEVO 2026-11-25, fila 864)* | Ajustes > Contenido > al guardar «Configurar proxy» o al activar «proxy» | `ui/screens/settings/ContentSettings.kt:156` (lanzador) · `:341` (guardar) · `:945,957` (activar) | acción secundaria | rara | **solo Android 17+**, solo si el host del proxy está en la red local (IP privada, de enlace local o IPv6 ULA, también si un nombre resuelve a una) y `ACCESS_LOCAL_NETWORK` no está concedido. El ajuste se guarda sea cual sea la respuesta; sin permiso, Android 17 bloquea el proxy y el registro compartido dice `PROXY_LAN_BLOCKED` al arrancar. Nada se oculta ni se quita |
| **Línea «Android pide permiso de red local para usar este proxy. Toca para darlo.»** (icono de aviso; R.string.proxy_local_network_needed) *(NUEVO 2026-11-25, fila 864)* | Ajustes > Contenido > Proxy, justo bajo «Activar proxy» | `ui/screens/settings/ContentSettings.kt:998` (fila) · `:193` (lanzador) · `:186` (comprobación) | acción secundaria | rara | **solo Android 17+**, con el proxy activo, en la red local y sin `ACCESS_LOCAL_NETWORK`; desaparece en cuanto se concede (se comprueba al cambiar el proxy y al volver a la pantalla). El toque abre el diálogo del sistema; si el sistema ya no lo muestra, abre la página de Aura en los ajustes del sistema |

### Grupo «Letra»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Activar proveedor de letras LrcLib | Ajustes > Contenido | ContentSettings.kt:926 | conmutador | rara | siempre |
| Activar proveedor de letras KuGou | Ajustes > Contenido | ContentSettings.kt:946 | conmutador | rara | siempre |
| Habilitar Better Lyrics — desc. «Usar el proveedor Better Lyrics para obtener letras sincronizadas palabra por palabra» | Ajustes > Contenido | ContentSettings.kt:966 | conmutador | rara | siempre |
| Habilitar letras de SimpMusic — desc. «Utiliza el proveedor SimpMusic Lyrics para sincronizar las letras» | Ajustes > Contenido | ContentSettings.kt:987 | conmutador | rara | siempre |
| YouLyPlus (hardcoded) — desc. «Proveedor multiservidor LyricsPlus (backend de la extensión YouLy+)» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1008 | conmutador | rara | siempre |
| PaxSenix (hardcoded) — desc. «Letras sincronizadas con calidad Apple Music y precisión por sílaba» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1029 | conmutador | rara | siempre |
| Unison (hardcoded) — desc. «Base de letras colaborativa (unison.boidu.dev); ultimo recurso, su catalogo aun es escaso» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1050 | conmutador | rara | siempre |
| Limusic (hardcoded) — desc. «Letras palabra por palabra de Limusic (lyrics.limusic.app), buscadas por el vídeo» (hardcoded) | Ajustes > Contenido | ContentSettings.kt (tras Unison) | conmutador | rara | siempre |
| Netease Cloud Music (hardcoded) — desc. «Letras sincronizadas de Netease Cloud Music (music.163.com)» (hardcoded) | Ajustes > Contenido | ContentSettings.kt (tras Limusic) | conmutador | rara | siempre |
| QQ Music (hardcoded) — desc. «Letras sincronizadas de QQ Music (y.qq.com)» (hardcoded) | Ajustes > Contenido | ContentSettings.kt (tras Netease) | conmutador | rara | siempre |
| **Aura Hi-Res (subtítulos)** (hardcoded) — desc. «Subtítulos del vídeo como letra. Apagado por defecto: ahora mismo no se están entregando» (hardcoded) *(NUEVO 2026-12-10, fila 1062)* | Ajustes > Contenido | ContentSettings.kt (tras QQ Music) | conmutador | rara | siempre; **apagado por defecto** (antes la fuente se preguntaba siempre y no tenía interruptor) |
| Prioridad de proveedores de letras — desc. «Arrastra para reordenar qué proveedor se intenta primero» | Ajustes > Contenido | ContentSettings.kt:1071 | navegación (diálogo con lista arrastrable) | rara | siempre |
| Romanización de letras | Ajustes > Contenido | ContentSettings.kt:1077 | navegación | rara | siempre |

### Grupo «Más ajustes de letras» (2026-11-23, fila 735)

Las cuatro pantallas donde viven los ajustes de letras se enlazan entre sí; **no se movió ni se quitó nada**. Las cuatro filas aparecen en las cuatro pantallas (`LyricsSettingsLinks.kt`); la de la pantalla actual dice «Estás aquí» y no hace nada. El buscador de Ajustes devuelve las cuatro con «letras».

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Letras: aspecto | Ajustes > Contenido | ContentSettings.kt:1136 | navegación → `settings/appearance` | rara | siempre |
| Letras: fuentes | Ajustes > Contenido | ContentSettings.kt:1136 | informativo («Estás aquí») | rara | siempre |
| Letras: romanización | Ajustes > Contenido | ContentSettings.kt:1136 | navegación → `settings/content/romanization` | rara | siempre |
| Letras: traducción con IA | Ajustes > Contenido | ContentSettings.kt:1136 | navegación → `settings/ai` | rara | siempre |

### Grupo «Inicio y descubrimiento» (hardcoded)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Solo recomendaciones por mis gustos (hardcoded) — desc. «El inicio muestra solo lo basado en tus gustos: artistas seguidos, lo que escuchas y tus favoritos…» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1118 | conmutador | ocasional | siempre |
| Inicio enriquecido (hardcoded) — desc. «Carátulas más grandes y presentación editorial en el inicio…» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1139 | conmutador | ocasional | siempre |
| Mantener el estilo en autoplay (hardcoded) — desc. «El reproductor automático intenta seguir en la misma línea…» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1160 | conmutador | ocasional | siempre |
| Aprender géneros con datos móviles — desc. «Usa datos móviles para aprender los géneros de tus artistas… Desactivado = solo con WiFi.» | Ajustes > Contenido | ContentSettings.kt:1181 | conmutador | rara | siempre |
| Ordenar la pantalla de inicio al azar — desc. «Reordena al azar las secciones de inicio con prioridades ponderadas» | Ajustes > Contenido | ContentSettings.kt:1202 | conmutador | rara | siempre |
| **Descubrimiento semanal** — desc. «Una lista en Inicio y en tu Biblioteca con unas 30 canciones que aún no conoces, renovada cada lunes…» *(NUEVO 2026-12-03)* | Ajustes > Contenido | ContentSettings.kt:1602 | conmutador (por defecto ON) | rara | siempre; apagado quita el estante de Inicio y la lista de la Biblioteca (`WeeklyDiscoveryWorker.showInLibrary`, sin borrar sus canciones); al encenderlo la lista vuelve y lanza `WeeklyDiscoveryWorker.runNow(force = false)` |
| **Actualizar ahora** — desc. «Vuelve a crear la lista de esta semana en segundo plano.» *(NUEVO 2026-12-03)* | Ajustes > Contenido | ContentSettings.kt:1627 | acción secundaria | rara | deshabilitado con «Descubrimiento semanal» apagado |
| **Ocultos** — desc. «Lo que ocultaste con «No me gusta», «No recomendar» o «Menos de esto». Desde aquí lo deshaces» (fila 811) | Ajustes > Contenido | ContentSettings.kt:1279 | navegación → `settings/content/hidden` | rara | siempre |
| **Artistas favoritos** — desc. «Elige artistas para afinar tu inicio y tus recomendaciones» *(NUEVO 2026-11-25, fila 871: antes solo era el paso 1 de la bienvenida)* | Ajustes > Contenido | ContentSettings.kt:1367 | navegación → `onboarding_artists` | rara | siempre |
| **Géneros que te gustan** — desc. «Opcional: ayuda a afinar tus recomendaciones» *(NUEVO 2026-11-25, fila 871: antes solo era el paso 2 de la bienvenida)* | Ajustes > Contenido | ContentSettings.kt:1373 | navegación → `onboarding_genres` | rara | siempre |

#### Pantalla «Ocultos» — `settings/content/hidden` (fila 811)

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/HiddenItemsScreen.kt`. Sigue en vivo el `DislikeStore`: un
grupo por tipo (solo los que tienen algo), en este orden: «Canciones («No me gusta»)», «Artistas («No recomendar»)», «Álbumes
(«No recomendar»)», «Listas («No recomendar»)», «Canciones («Menos de esto»)», «Artistas («Menos de esto»)». Cada fila muestra
el nombre que tiene la base local o, si no lo tiene, el identificador con la nota «No está en tu biblioteca: se muestra su
identificador»; a la derecha, el botón **Deshacer** (quita solo esa entrada; en una canción con «No me gusta» también quita el
pulgar abajo de la cuenta, como el deshacer del reproductor). Sin nada oculto: «No has ocultado nada». Barra superior: título
«Ocultos» y flecha atrás.

### Grupo «Otros»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Modo sin conexión (hardcoded) — desc. «Muestra solo el contenido descargado…» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1231 | conmutador | ocasional | siempre |
| Evitar que el sistema cierre la app (hardcoded) — desc. «Quita la app de la optimización de batería…» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1252 | acción primaria (abre diálogo del sistema) | rara | siempre |
| Ajustes del sistema de la app (hardcoded) — desc. «Abre la ficha de la app para activar Inicio automático/Autostart…» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1260 | navegación (fuera de la app) | rara | siempre |
| Longitud de la lista Mi Top | Ajustes > Contenido | ContentSettings.kt:1268 | navegación (diálogo) | rara | siempre |
| Establecer selecciones rápidas | Ajustes > Contenido | ContentSettings.kt:1274 | navegación (diálogo) | rara | siempre |
| Marcación rápida (hardcoded) — desc. «Mostrar la marcación rápida en la pantalla de inicio» (hardcoded) | Ajustes > Contenido | ContentSettings.kt:1287 | conmutador | rara | siempre |

### Grupo «Abrir enlaces»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Abrir enlaces — desc. «Abre «Abrir de forma predeterminada» de Android: Android no deja que una app active sus propios enlaces» | Ajustes > Contenido | ContentSettings.kt:1400 | navegación (ajustes del sistema) | rara | siempre |
| **2026-11-23 (fila 676):** «YouTube y YouTube Music» y «song.link y album.link» — siempre activos, sin interruptor; la descripción dice lo que Android tiene elegido en «Abrir de forma predeterminada» (todos / algunos / aún sin permitir / Android pregunta) | Ajustes > Contenido | `ui/screens/settings/OpenLinkServicesSettings.kt` | informativo | rara | siempre |
| **2026-11-23 (fila 676):** «Enlaces de Spotify / Apple Music / Deezer / Tidal / SoundCloud / Amazon Music» — un interruptor por servicio, **apagados por defecto** (activan su `activity-alias`); encendido, la descripción dice el estado en «Abrir de forma predeterminada» | Ajustes > Contenido | `ui/screens/settings/OpenLinkServicesSettings.kt` | conmutador | rara | siempre |

### Grupo «Diagnóstico» (hardcoded)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Registros de reproducción — desc. «Consulta en tiempo real la resolución de los streams y los eventos de mitigación de bots» | Ajustes > Contenido | ContentSettings.kt:1351 | navegación (diálogo) | rara | siempre |
| Estado del servicio — desc. «Comprueba el estado de los proveedores de música» | Ajustes > Contenido | ContentSettings.kt:1357 | navegación (ruta `uptime`) | rara | siempre |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Contenido | ContentSettings.kt:1373 | navegación | constante | siempre |

---

## 18.10 Ajustes > Traducción de letras con IA — `settings/ai`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/AiSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Lista por texto — desc. «Mostrar el botón Lista AI en tu biblioteca» (grupo «Lista AI») | Ajustes > IA | AiSettings.kt:406 | conmutador | rara | siempre |
| Playlist "Recomendado para ti (IA)" (hardcoded) | Ajustes > IA | AiSettings.kt:429 | conmutador | rara | siempre; al activarlo lanza `AutoRecoPlaylistWorker.runNow` |
| Refrescar ahora (hardcoded) — desc. «Vuelve a generar las recomendaciones en segundo plano.» (hardcoded) | Ajustes > IA | AiSettings.kt:456 | acción primaria | rara | siempre |
| Proveedor — desc. muestra el proveedor activo | Ajustes > IA | AiSettings.kt:478 | navegación (diálogo de lista) | rara | siempre |
| Obtener Llaves API (icono de ayuda ⓘ junto a Proveedor) | Ajustes > IA | AiSettings.kt:484 | acción secundaria (abre diálogo) | rara | siempre |
| URL base — desc. valor o «No establecido» | Ajustes > IA | AiSettings.kt:494 | navegación (diálogo con campo de texto) | rara | solo si `aiProvider == "Custom"` |
| DeepL Clave API (hardcoded + recurso) | Ajustes > IA | AiSettings.kt:513 | navegación (diálogo con campo de texto) | rara | solo si `aiProvider == "DeepL"` |
| Formalidad (Predeterminado / Menos formal / Más formal) | Ajustes > IA | AiSettings.kt:528 | navegación (diálogo de lista) | rara | solo si `aiProvider == "DeepL"` |
| Clave API | Ajustes > IA | AiSettings.kt:546 | navegación (diálogo con campo de texto) | rara | solo si `aiProvider != "DeepL"` |
| Modelo — desc. valor o «No establecido» | Ajustes > IA | AiSettings.kt:567 | navegación (diálogo/lista o campo si es Custom) | rara | solo si `aiProvider != "DeepL"` |
| Modo de traducción (Traducción / Transcrito) | Ajustes > IA | AiSettings.kt:591 | navegación (diálogo de lista) | rara | solo si `aiProvider != "DeepL"` |
| Ayuda del modo de traducción (icono ⓘ) | Ajustes > IA | AiSettings.kt:605 | acción secundaria (abre diálogo) | rara | solo si `aiProvider != "DeepL"` |
| Idioma de destino | Ajustes > IA | AiSettings.kt:617 | navegación (diálogo de lista) | rara | siempre |
| Preguntar traducir la letra al abrir (hardcoded) | Ajustes > IA | AiSettings.kt:625 | conmutador | rara | siempre |
| Traducir la información de artistas y álbumes (hardcoded; 2026-12-03, por defecto activado) | Ajustes > IA | AiSettings.kt (tras «Traducir letra automáticamente») | conmutador | rara | siempre; está en el buscador de Ajustes |
| Atrás (barra superior) | Ajustes > IA | AiSettings.kt:649 | navegación | constante | siempre |

### Línea «Traducido del … · Ver original» (dueño, 2026-12-03)

La biografía del artista y las notas del álbum que solo existen en otro idioma se muestran traducidas (Google Translate) con
esta línea debajo; tocarla (o OK en la TV) alterna con el original («Ver traducción»). No aparece si el texto ya está en el
idioma de la app, si la traducción falló o si el ajuste de arriba está apagado. La línea «Fuente: …» sigue igual encima.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Traducido del <idioma> · Ver original / Ver traducción | Artista (teléfono y tableta) > Acerca de | AuraArtistScreen.kt (`AboutTranslationLine`) | conmutador | ocasional | solo con texto traducido |
| Ídem | Álbum (teléfono y tableta) > Acerca de este álbum | AuraAlbumScreen.kt (`AboutTranslationLine`) | conmutador | ocasional | solo con texto traducido (nunca la frase estática) |
| Ídem (parada de foco propia) | TV > Artista (bajo la tarjeta «Acerca de») | TvArtistScreen.kt (`TvAboutTranslationLine`) | conmutador | ocasional | solo con texto traducido |
| Ídem (parada de foco propia) | TV > Álbum (fila tras «Acerca de este álbum») | TvCollectionScreens.kt (`TvAboutTranslationLine`) | conmutador | ocasional | solo con texto traducido |
| Ídem (parada de foco propia) | TV > Reproductor > Información (bajo la biografía) | TvArtistInfo.kt (`TvAboutTranslationLine`) | conmutador | ocasional | solo con texto traducido |
| Ídem | Reproductor (teléfono, plegable, tableta) > bajo la letra > «Acerca del artista» y «Sobre el álbum» | AuraPlayerInfo.kt (`AboutTranslationLine`) | conmutador | ocasional | solo con texto traducido |

### Grupo «Más ajustes de letras» (2026-11-23, fila 735)

Las cuatro pantallas donde viven los ajustes de letras se enlazan entre sí; **no se movió ni se quitó nada**. Las cuatro filas aparecen en las cuatro pantallas (`LyricsSettingsLinks.kt`); la de la pantalla actual dice «Estás aquí» y no hace nada. El buscador de Ajustes devuelve las cuatro con «letras».

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Letras: aspecto | Ajustes > IA | AiSettings.kt:675 | navegación → `settings/appearance` | rara | siempre |
| Letras: fuentes | Ajustes > IA | AiSettings.kt:675 | navegación → `settings/content` | rara | siempre |
| Letras: romanización | Ajustes > IA | AiSettings.kt:675 | navegación → `settings/content/romanization` | rara | siempre |
| Letras: traducción con IA | Ajustes > IA | AiSettings.kt:675 | informativo («Estás aquí») | rara | siempre |

Texto de ayuda mostrado en la pantalla: «Opcional: usa tu propia clave/modelo; sin clave, Aura usa su IA integrada.» (`ai_key_optional_hint`).

---

## 18.11 Ajustes > Contenido > Romanización de letras — `settings/content/romanization`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/RomanizationSettings.kt`

### Grupo «General»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Mostrar letras romanizadas como principales | Ajustes > Contenido > Romanización | RomanizationSettings.kt:85 | conmutador | rara | siempre |
| Romanizar letras japonesas | Ajustes > Contenido > Romanización | RomanizationSettings.kt:105 | conmutador | rara | siempre |
| Romanizar letras coreanas | Ajustes > Contenido > Romanización | RomanizationSettings.kt:125 | conmutador | rara | siempre |
| Romanizar letras chinas | Ajustes > Contenido > Romanización | RomanizationSettings.kt:145 | conmutador | rara | siempre |
| ↳ Texto romanizado del chino (**fila 866**, 2026-11-25): pinyin sin tonos en minúsculas, «ü» escrita «v» (`LyricsUtils.romanizeChinese`, ahora con pinyin4j en vez de tinypinyin). Sale igual que antes salvo 这, que pasa de «zhei» a «zhe» | Letras (línea romanizada) | lyrics/LyricsUtils.kt | informativo | ocasional | con el conmutador activo y letra en chino |
| Romanizar letras en hindi | Ajustes > Contenido > Romanización | RomanizationSettings.kt:165 | conmutador | rara | siempre |
| Romanizar letras en panyabí | Ajustes > Contenido > Romanización | RomanizationSettings.kt:185 | conmutador | rara | siempre |

### Grupo «Cirílico»

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Romanizar letras en ruso | Ajustes > Contenido > Romanización | RomanizationSettings.kt:213 | conmutador | rara | siempre |
| Romanizar letras en ucraniano | Ajustes > Contenido > Romanización | RomanizationSettings.kt:233 | conmutador | rara | siempre |
| Romanizar letras en serbio | Ajustes > Contenido > Romanización | RomanizationSettings.kt:253 | conmutador | rara | siempre |
| Romanizar letras en búlgaro | Ajustes > Contenido > Romanización | RomanizationSettings.kt:273 | conmutador | rara | siempre |
| Romanizar letras en bielorruso | Ajustes > Contenido > Romanización | RomanizationSettings.kt:293 | conmutador | rara | siempre |
| Romanizar la letra del kirguís | Ajustes > Contenido > Romanización | RomanizationSettings.kt:313 | conmutador | rara | siempre |
| Romanizar letras en macedonio | Ajustes > Contenido > Romanización | RomanizationSettings.kt:333 | conmutador | rara | siempre |
| EXPERIMENTAL: Detectar el lenguaje línea por línea — desc. «El idioma cirílico se detectará línea por línea en lugar de toda la canción.» | Ajustes > Contenido > Romanización | RomanizationSettings.kt:353 | conmutador | rara | siempre; al activarlo abre el diálogo «¿Está seguro?» |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Contenido > Romanización | RomanizationSettings.kt:407 | navegación | constante | siempre |

### Grupo «Más ajustes de letras» (2026-11-23, fila 735)

Las cuatro pantallas donde viven los ajustes de letras se enlazan entre sí; **no se movió ni se quitó nada**. Las cuatro filas aparecen en las cuatro pantallas (`LyricsSettingsLinks.kt`); la de la pantalla actual dice «Estás aquí» y no hace nada. El buscador de Ajustes devuelve las cuatro con «letras».

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Letras: aspecto | Ajustes > Contenido > Romanización | RomanizationSettings.kt:388 | navegación → `settings/appearance` | rara | siempre |
| Letras: fuentes | Ajustes > Contenido > Romanización | RomanizationSettings.kt:388 | navegación → `settings/content` | rara | siempre |
| Letras: romanización | Ajustes > Contenido > Romanización | RomanizationSettings.kt:388 | informativo («Estás aquí») | rara | siempre |
| Letras: traducción con IA | Ajustes > Contenido > Romanización | RomanizationSettings.kt:388 | navegación → `settings/ai` | rara | siempre |

---

## 18.12 Ajustes > Privacidad — `settings/privacy`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/PrivacySettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Pausar historial de reproducciones (grupo «Historial de reproducciones») | Ajustes > Privacidad | PrivacySettings.kt:157 | conmutador | rara | siempre |
| Borrar historial de reproducciones | Ajustes > Privacidad | PrivacySettings.kt:177 | destructiva | rara | siempre; pide confirmación «¿Confirma que quiere borrar todo el historial de reproducciones?» |
| Pausar historial de búsquedas (grupo «Historial de búsqueda») | Ajustes > Privacidad | PrivacySettings.kt:190 | conmutador | rara | siempre |
| Borrar historial de búsquedas | Ajustes > Privacidad | PrivacySettings.kt:210 | destructiva | rara | siempre; pide confirmación |
| Desactivar captura de pantalla — desc. «Cuando esta opción está activada, las capturas de pantalla y la vista de la aplicación en Recientes estará deshabilitada.» (grupo «Otros») | Ajustes > Privacidad | PrivacySettings.kt:223 | conmutador | rara | siempre |
| **Política de privacidad** (grupo propio, NUEVO fila 774) — desc. «Qué datos salen de tu dispositivo, a dónde van y cómo pedir que se borren» → `settings/privacy_policy` | Ajustes > Privacidad | PrivacySettings.kt | navegación | rara | siempre |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Privacidad | PrivacySettings.kt:254 | navegación | constante | siempre |

---

## 18.13 Ajustes > Rendimiento — `settings/performance`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/PerformanceSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Modo alto rendimiento (hardcoded) (grupo «Rendimiento», hardcoded) | Ajustes > Rendimiento | PerformanceSettings.kt:96 | conmutador | rara | siempre |
| Hardware detectado → **«Clase detectada: Entrada / Equilibrada / Premium»** (con « · Android TV» / « · pantalla de auto» en esos aparatos; traducido, `R.string.perf_class_detected*`; antes «Dispositivo detectado: gama …» fijo en español) — desc. «Se activa solo en el primer inicio en hardware de gama realmente baja, incluidos TV boxes y pantallas de auto modestos…» (hardcoded, sin cambio) | Ajustes > Rendimiento | PerformanceSettings.kt (`title = { Text(detected) }`) | informativo (`onClick = {}`, no hace nada) | rara | siempre · **fila 898 (2026-11-26):** mismo sitio, solo cambia el texto |
| **Clase de rendimiento** — desc. «En uso: %s. Al elegir una clase se aplican sus ajustes (Modo alto rendimiento, lienzo animado y Liquid Glass); después puedes cambiar cada uno.» → diálogo **Automático (clase detectada) / Entrada / Equilibrada / Premium** | Ajustes > Rendimiento, debajo de «Clase detectada» | PerformanceSettings.kt (`perf_class_choice_title`, `EnumDialog`) | navegación → diálogo de opciones | rara | siempre · **NUEVO, fila 898 (2026-11-26).** Elegir una opción aplica a la vez: Entrada = Modo alto rendimiento ON, lienzo de portada y de álbum OFF, Liquid Glass OFF; Equilibrada = Modo alto rendimiento OFF, lienzos ON, Liquid Glass sin tocar; Premium = como Equilibrada + Liquid Glass y cristal interactivo ON donde se puede dibujar (API 31+, gama media o alta, no TV/auto; en los demás el cristal no se toca). Cada interruptor sigue en su sitio y se puede cambiar después. La búsqueda de Ajustes la encuentra. Toque registrado `UI.SETPERF.CLASS` |
| Vista dividida estilo Spotify (hardcoded) (grupo «Pantalla grande», hardcoded) | Ajustes > Rendimiento | PerformanceSettings.kt:145 | conmutador | rara | siempre |
| Panel del reproductor a la izquierda (hardcoded) | Ajustes > Rendimiento | PerformanceSettings.kt:172 | conmutador | rara | siempre |
| Mostrar el panel del reproductor (hardcoded) | Ajustes > Rendimiento | PerformanceSettings.kt:198 | conmutador | rara | siempre |
| Fondo animado a pantalla completa en horizontal — desc. «Al girar a horizontal, muestra solo el fondo animado y los controles de reproducción…» | Ajustes > Rendimiento | PerformanceSettings.kt:228 | conmutador | rara | siempre |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Rendimiento | PerformanceSettings.kt:259 | navegación | constante | siempre |

---

## 18.14 Ajustes > Almacenamiento — `settings/storage?autoOpenExportPicker={bool}`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/StorageSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Canciones descargadas — desc. tamaño ocupado (grupo «Almacenamiento») | Ajustes > Almacenamiento | StorageSettings.kt:360 | informativo | ocasional | siempre |
| Borrar todas las descargas | Ajustes > Almacenamiento | StorageSettings.kt:367 | destructiva | rara | siempre; confirma «¿Estás seguro de que quieres borrar todas las descargas?» |
| Carpeta de exportación — desc. ruta o «No establecido» | Ajustes > Almacenamiento | StorageSettings.kt:374 | acción secundaria (abre selector SAF) | rara | siempre; si no hay selector muestra «Este dispositivo no tiene selector de carpetas». Se abre solo al entrar si `autoOpenExportPicker == true` |
| Descargar automáticamente al dar me gusta — desc. «Descargar canciones automáticamente al darle a me gusta» (grupo «Descargas», hardcoded) | Ajustes > Almacenamiento | StorageSettings.kt:395 | conmutador | ocasional | siempre |
| Exportar como MP3 — desc. «Mostrar 'Exportar como MP3' en los menús» (hardcoded) | Ajustes > Almacenamiento | StorageSettings.kt:416 | conmutador | rara | siempre |
| Tamaño máximo del caché de canciones (selector de tamaño; incluye «Ilimitado» y «Deshabilitar») (grupo «Caché de canciones») | Ajustes > Almacenamiento | StorageSettings.kt:443 | navegación (menú de opciones) | rara | siempre; si el nuevo límite es menor al uso actual muestra el diálogo «¡Espera!» → «Continuar» |
| Borrar caché de canciones | Ajustes > Almacenamiento | StorageSettings.kt:500 | destructiva | rara | siempre; confirma «¿Estás seguro de que quieres borrar todas las canciones en caché?» |
| Tamaño máximo de la caché de la imagen (grupo «Caché de imágenes») | Ajustes > Almacenamiento | StorageSettings.kt:513 | navegación (menú de opciones) | rara | siempre; mismo diálogo «¡Espera!» |
| Borrar caché de imágenes | Ajustes > Almacenamiento | StorageSettings.kt:561 | destructiva | rara | siempre; confirma «¿Estás seguro de que deseas borrar todas las imágenes almacenadas en caché?» |

---

## 18.15 Ajustes > Copias de seguridad y restauración — `settings/backup_restore`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/BackupAndRestore.kt`
Pantalla con dos sub-vistas (`BackupSubScreen.MAIN` / `BackupSubScreen.IMPORT`) intercambiadas con `Crossfade`; el botón Atrás vuelve primero a MAIN.

### Sub-vista principal

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Copia de seguridad local (hardcoded) — desc. «Crea una copia de seguridad ZIP manual de tus datos» (hardcoded) | Ajustes > Copias de seguridad | BackupAndRestore.kt:220 | acción primaria (abre selector SAF) | rara | solo en `BackupSubScreen.MAIN` |
| Migración selectiva (Aura) (hardcoded) — desc. «Elige qué playlists migrar, y/o todos los artistas y todos los presets de EQ» (hardcoded) | Ajustes > Copias de seguridad | BackupAndRestore.kt:233 | acción primaria | rara | solo en MAIN |
| **Copia automática** + interruptor — desc. «Guarda la misma copia que «Copia de seguridad local» en una carpeta que elijas, cada día o cada semana, y conserva las 5 últimas. Sin tu sesión de Google, cookies ni licencia.» (apagada) / «Activada: la primera copia se hace en cuanto la batería y el espacio lo permitan» / «Última copia: fecha» / «La última copia no se pudo guardar: vuelve a elegir la carpeta» (NUEVA, fila 908) | Ajustes > Copias de seguridad | BackupAndRestore.kt (grupo tras «Migración selectiva») | conmutador | rara | solo en MAIN; **apagada por defecto**; encenderla sin carpeta abre antes el selector de carpeta (SAF) |
| **Frecuencia** — «Cada día» / «Cada semana» (toque alterna; semanal por defecto) (NUEVA, fila 908) | Ajustes > Copias de seguridad | BackupAndRestore.kt | conmutador | rara | solo en MAIN |
| **Carpeta** — nombre de la carpeta o «Elige una carpeta» (abre el selector de carpetas del sistema) (NUEVA, fila 908) | Ajustes > Copias de seguridad | BackupAndRestore.kt | acción primaria | rara | solo en MAIN |
| Aviso (toast) «Este dispositivo no tiene selector de carpetas» (NUEVO, fila 908; el mismo texto de Almacenamiento) | Ajustes > Copias de seguridad | BackupAndRestore.kt (`pickAutoBackupFolder`) | informativo | rara | al tocar «Copia automática» sin carpeta o «Carpeta» en un aparato sin selector (algunas TV, Android Go); la copia automática sigue apagada |
| Texto «Para restaurar una: Importar ▸ Importar desde archivo local, y elige un archivo Aura_auto.» (NUEVO, fila 908) | Ajustes > Copias de seguridad | BackupAndRestore.kt | informativo | — | solo en MAIN |
| Importar (hardcoded) — desc. «Restaura datos desde copias de seguridad u otras fuentes» (hardcoded) | Ajustes > Copias de seguridad | BackupAndRestore.kt:245 | navegación (a la sub-vista Import) | rara | solo en MAIN |

### Sub-vista «Import» / grupo «Import Data» (hardcoded, sin traducir)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Importar desde Spotify (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:258 | navegación | rara | solo en `BackupSubScreen.IMPORT` |
| Migrar playlists (Tidal, Deezer, archivo) (hardcoded) — desc. «Inicia sesión en Tidal para traer toda tu biblioteca, o importa por enlace/archivo» (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:267 | navegación | rara | solo en IMPORT |
| Sincronizar desde tu cuenta de Google (hardcoded) — desc. «Trae tu me gusta, álbumes, artistas, suscripciones y playlists de tu cuenta» (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:273 | navegación (`settings/ytm_sync`) | rara | solo en IMPORT |
| Importar desde archivo local (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:279 | acción primaria (selector SAF) | rara | solo en IMPORT |
| Importar lista 'm3u' (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:289 | acción primaria (selector SAF) | rara | solo en IMPORT |
| Importar lista 'csv' (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:296 | acción primaria (selector SAF) | rara | solo en IMPORT |
| Importar lista de Aura Hi-Res Player (hardcoded) — desc. «.jrpl.json exported from the desktop app» (hardcoded, EN) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:303 | acción primaria (selector SAF) | rara | solo en IMPORT |
| Importar migración selectiva (Aura) (hardcoded) — desc. «Playlists, artistas y presets exportados de Aura — aditivo, no borra nada» (hardcoded) | Ajustes > Copias de seguridad > Import | BackupAndRestore.kt:311 | acción primaria (selector SAF) | rara | solo en IMPORT |
| Atrás (tap: vuelve a MAIN o sale) / Ir al inicio (mantener) | Ajustes > Copias de seguridad | BackupAndRestore.kt:333 (`onLongClick` en 341) | navegación | constante | siempre |

---

## 18.16 Ajustes > Cuentas — `settings/accounts`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/AccountsScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Cuentas | AccountsScreen.kt:130 (`onLongClick` 132) | navegación | constante | siempre |
| Fila Cuenta de Google (nombre de la cuenta o «Cuenta»; sin sesión, «Inicia sesión con tu cuenta de Google») — grupo «Cuenta de Google» (hardcoded; fila 815) | Ajustes > Cuentas | AccountsScreen.kt:156 | navegación | ocasional | tocar la fila navega a `settings/ytm_sync` solo si `ytLoggedIn` |
| Finalizar sesión / Cuenta (botón YouTube) | Ajustes > Cuentas | AccountsScreen.kt:188 | destructiva / acción primaria | rara | «Finalizar sesión» si `ytLoggedIn`, si no «Cuenta» (login) |
| Revisar suscripciones — desc. «Encuentra y quita las suscripciones de YouTube que probablemente no hiciste tú» — grupo «YouTube Music» (NUEVA, fila 813) | Ajustes > Cuentas | AccountsScreen.kt:203-209 | navegación (`settings/accounts/subscription_cleanup`) | rara | solo si `ytLoggedIn` |
| **Iniciar sesión con el móvil** — desc. «Muestra un código QR: tu móvil te envía su sesión, sin escribir la contraseña en la TV» — grupo «Cuenta de Google» (NUEVA, fila 907) | Ajustes > Cuentas | AccountsScreen.kt (tras «Revisar suscripciones») | navegación (`settings/accounts/tv_link_receive`) | rara | sin sesión iniciada, o en la forma TV (`rememberIsTvShell`, fila 895) |
| **Iniciar sesión en la TV** — desc. «Envía la sesión de este móvil a una TV que muestre un código de Aura» — grupo «Cuenta de Google» (NUEVA, fila 907) | Ajustes > Cuentas | AccountsScreen.kt (tras la anterior) | navegación (`settings/accounts/tv_link_send`) | rara | solo si `ytLoggedIn` |
| Fila Spotify — grupo «Spotify» (hardcoded) | Ajustes > Cuentas | AccountsScreen.kt:215 | navegación | ocasional | siempre |
| Conectar / Finalizar sesión (botón Spotify) | Ajustes > Cuentas | AccountsScreen.kt:243 | acción primaria / destructiva | rara | según estado de sesión |
| Fila Last.fm — grupo «Last.fm» (hardcoded) | Ajustes > Cuentas | AccountsScreen.kt:269 | navegación | ocasional | siempre |
| Conectar / Finalizar sesión (botón Last.fm) | Ajustes > Cuentas | AccountsScreen.kt:284 | acción primaria / destructiva | rara | según estado de sesión |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Fila Qobuz — «Hi-Res con tu suscripción — activo» / «Sesión no iniciada» — grupo «Qobuz» (hardcoded) | Ajustes > Cuentas | AccountsScreen.kt:310 | navegación (`settings/qobuz`) | rara | siempre |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Administrar / Conectar (botón Qobuz) | Ajustes > Cuentas | AccountsScreen.kt:326 | acción primaria | rara | `settings/qobuz` |
| Fila ListenBrainz — grupo «ListenBrainz» (hardcoded) | Ajustes > Cuentas | AccountsScreen.kt:350 | navegación | rara | siempre |
| Conectar / Finalizar sesión (botón ListenBrainz) | Ajustes > Cuentas | AccountsScreen.kt:371 | acción primaria / destructiva | rara | según estado |

Diálogos de cierre de sesión (título «Cerrar sesión», mensaje «¿Deseas conservar todas las bibliotecas y los demás datos?»):

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Cancelar (diálogo YouTube) | Diálogo: Cerrar sesión YouTube | AccountsScreen.kt:401 | acción secundaria | rara | solo si `showYtLogoutDialog` |
| Borrar datos (diálogo YouTube) | Diálogo: Cerrar sesión YouTube | AccountsScreen.kt:410 | destructiva | rara | ídem |
| Conservar datos (diálogo YouTube) | Diálogo: Cerrar sesión YouTube | AccountsScreen.kt:425 | acción primaria | rara | ídem |
| Cancelar (diálogo Spotify) | Diálogo: Cerrar sesión Spotify | AccountsScreen.kt:457 | acción secundaria | rara | solo si `showSpotifyLogoutDialog` |
| Finalizar sesión (diálogo Spotify) | Diálogo: Cerrar sesión Spotify | AccountsScreen.kt:466 | destructiva | rara | ídem |
| Cancelar (diálogo Last.fm) | Diálogo: Cerrar sesión Last.fm | AccountsScreen.kt:501 | acción secundaria | rara | solo si `showLastFmLogoutDialog` |
| Finalizar sesión (diálogo Last.fm) | Diálogo: Cerrar sesión Last.fm | AccountsScreen.kt:510 | destructiva | rara | ídem |

## 18.16b Ajustes > Cuentas > Revisar suscripciones — `settings/accounts/subscription_cleanup` (NUEVA, filas 813/814)

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/SubscriptionCleanupScreen.kt` (ViewModel `viewmodels/SubscriptionCleanupViewModel.kt`). Lee UNA vez, al abrir, la lista de suscripciones de la cuenta (`FEmusic_library_corpus_artists`, paginada hasta el final, tope 400 páginas; fila 837: si se corta antes, lo dice). No quita nada sin selección y confirmación. Fila 838: la tanda ya no es de la pantalla sino de la app (`utils/SubscriptionCleanupRunner.kt`): sigue aunque se salga de la pantalla o de la app, y al volver la pantalla muestra su progreso actual.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) | Revisar suscripciones | SubscriptionCleanupScreen.kt:86 | navegación | constante | siempre |
| Texto «Estos son los artistas a los que está suscrita tu cuenta de YouTube…» | Revisar suscripciones | SubscriptionCleanupScreen.kt:105 | informativo | — | siempre |
| «Leyendo tus suscripciones…» | Revisar suscripciones | SubscriptionCleanupScreen.kt:115 | informativo | rara | mientras carga |
| «Inicia sesión para revisar tus suscripciones.» + **Cuenta** (abre `login`) | Revisar suscripciones | SubscriptionCleanupScreen.kt:120-121 | acción primaria | rara | sin sesión |
| «No se pudieron leer tus suscripciones…» + **Reintentar** | Revisar suscripciones | SubscriptionCleanupScreen.kt:126-127 | acción primaria | rara | si la lectura falla |
| Cabecera «N suscripciones · S sugeridas» / «Al menos N suscripciones · S sugeridas» (NUEVA, fila 856; N = filas de la lista, S = lo que selecciona «Seleccionar las sugeridas (S)»; «Al menos» si la lectura se cortó, fila 837) | Revisar suscripciones | SubscriptionCleanupScreen.kt:133-149 | informativo | rara | con lista (no vacía), también durante una tanda |
| «Lista incompleta: YouTube devolvió solo N; vuelve a cargar para ver el resto» (en rojo) + **Volver a cargar la lista** (NUEVO, fila 837) | Revisar suscripciones | SubscriptionCleanupScreen.kt:133-145 | informativo / acción secundaria | rara | solo si la lectura se cortó antes del final (una página falló o se llegó al tope de 400 páginas); oculto mientras se quitan |
| «Se detuvo: X de N; toca Continuar» (en rojo) + **Continuar** / **Descartar** (NUEVO, fila 839) | Revisar suscripciones | SubscriptionCleanupScreen.kt:146-166 | acción primaria / secundaria | rara | solo si la app se cerró a la fuerza (sistema, «forzar detención») con una tanda en marcha, la cuenta es la misma y no hay tanda activa; **Continuar** habilitado con la lista leída |
| Progreso «Quitando N de M…» / «Deteniendo…», barra, «Quitadas · Fallidas», «Sigue aunque salgas de esta pantalla o de la app; vuelve aquí para ver el progreso» (fila 838), «Ya se están quitando suscripciones; espera a que termine o detenla» (en rojo, fila 838) y **Detener** | Revisar suscripciones | SubscriptionCleanupScreen.kt:167-200 | informativo / acción secundaria | rara | mientras se quitan, también al volver a la pantalla con la tanda en marcha; el aviso en rojo solo si se pidió otra tanda con una activa |
| Resumen «Quitadas · Fallidas · Sin intentar» + **Reintentar las fallidas** + **Volver a cargar la lista** | Revisar suscripciones | SubscriptionCleanupScreen.kt:153-173 | acción primaria / secundaria | rara | tras una tanda («Reintentar» solo si hubo fallidas); fila 838: también al volver a abrir la pantalla si la tanda terminó mientras tanto; «Volver a cargar la lista» lo quita |
| «Tu cuenta no está suscrita a ningún artista.» / «Leyendo tus suscripciones…» (fila 838: al volver con la tanda en marcha, mientras se relee la lista) | Revisar suscripciones | SubscriptionCleanupScreen.kt:203-216 | informativo | rara | lista vacía / lista aún leyéndose con la tanda en marcha |
| **Seleccionar las sugeridas (N)** / **Quitar la selección** | Revisar suscripciones | SubscriptionCleanupScreen.kt:182-187 | acción secundaria | rara | con lista; deshabilitados si no hay sugeridas / selección |
| **Quitar N suscripciones** → diálogo | Revisar suscripciones | SubscriptionCleanupScreen.kt:189-195 | destructiva | rara | habilitado con al menos una seleccionada |
| Fila de artista: casilla, avatar, nombre; «Quitada» / «Falló» (fila 838: lo que la tanda en curso o la última ya hizo con esa fila; van antes que las demás marcas; solo sobre la lista leída antes de que esa tanda acabara, nunca sobre una lectura posterior); «Probablemente no la hiciste tú» + «Sin me gusta, fuera de tus listas y de tu biblioteca, casi sin escuchas» (sugeridas) o «Ya la quitaste en Aura; falta que YouTube lo confirme» / «Ya quitada y confirmada; YouTube puede tardar en reflejarlo» (no seleccionables) o «YouTube confirmó la baja hace más de 24 h pero aún la lista; puedes seleccionarla para volver a enviarla» (seleccionable solo con su propio toque; «Seleccionar las sugeridas» no la marca; fila 829) | Revisar suscripciones | SubscriptionCleanupScreen.kt:199-253 | conmutador (selección) | rara | una por suscripción; sugeridas primero |
| Diálogo «¿Quitar N suscripciones?» — «Se quitan de tu cuenta de YouTube una a una. Solo las que seleccionaste.» + **Quitar** / **Cancelar** | Diálogo: Revisar suscripciones | SubscriptionCleanupScreen.kt:309-327 | destructiva / acción secundaria | rara | solo tras tocar «Quitar N suscripciones» |
| Notificación «Revisar suscripciones» — «Quitando suscripciones: X de N» / «Deteniendo…» con barra (NUEVA, fila 838; canal silencioso «Sincronización de biblioteca») + acción **Detener** (fila 839; igual que el «Detener» de la pantalla) | Barra de notificaciones | `utils/SubscriptionCleanupWorker.kt` (`foregroundInfo`) | informativo / acción secundaria | rara | solo mientras se quitan (trabajo en primer plano que termina con la tanda); **Detener** oculto mientras se detiene |


## 18.16b2 Ajustes > Cuentas > Iniciar sesión con el móvil — `settings/accounts/tv_link_receive` (NUEVA, fila 907)

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/TvLinkScreens.kt` (`TvLinkReceiveScreen`). Pensada para la TV: un código de un solo uso (25 letras) en QR y en texto; espera la sesión del móvil por UN socket mientras la pantalla está abierta y la importa con el mismo `completeLogin` del inicio de sesión normal.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) | Iniciar sesión con el móvil | TvLinkScreens.kt (`TvLinkScaffold`) | navegación | constante | siempre |
| Texto «En tu móvil, con la sesión iniciada en Aura, escanea este QR con la cámara. O abre Ajustes ▸ Cuentas ▸ Iniciar sesión en la TV y escribe el código.» | Iniciar sesión con el móvil | TvLinkScreens.kt | informativo | — | siempre |
| QR (`echomusic://tvlogin?c=…`) y el código en texto `ABCDE-FGHJK-…` | Iniciar sesión con el móvil | TvLinkScreens.kt | informativo | — | siempre |
| Estado: «Conectando…» / «Esperando a tu móvil…» / «Sesión recibida de «X». Iniciando sesión…» / «El código caducó.» / «Este código ya se usó.» / «Se perdió la conexión.» / «No se pudo comprobar la sesión…» | Iniciar sesión con el móvil | TvLinkScreens.kt | informativo | — | según el estado |
| **Reconectar** | Iniciar sesión con el móvil | TvLinkScreens.kt | acción primaria | rara | solo si se perdió la conexión (mismo código) |
| **Código nuevo** | Iniciar sesión con el móvil | TvLinkScreens.kt | acción secundaria | rara | código caducado, ya usado, inválido, sesión que no se pudo comprobar o conexión perdida |
| Texto «El código sirve una sola vez y caduca en 2 minutos. Solo esta TV puede abrir lo que envía tu móvil…» | Iniciar sesión con el móvil | TvLinkScreens.kt | informativo | — | siempre |
| Aviso (toast) «Sesión iniciada con la de «X»» y vuelve a Cuentas (solo si esta pantalla sigue delante: si el usuario ya salió, no se cierra otra) | Iniciar sesión con el móvil | TvLinkScreens.kt | informativo | rara | al validarse la sesión |

## 18.16b3 Ajustes > Cuentas > Iniciar sesión en la TV — `settings/accounts/tv_link_send?code={code}` (NUEVA, fila 907)

Archivo: `TvLinkScreens.kt` (`TvLinkSendScreen`). El móvil escribe el código (o llega del QR leído con la cámara: `MainActivity` solo abre esta pantalla con el código puesto) y antes de enviar nada enseña qué aparato lo pide.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) | Iniciar sesión en la TV | TvLinkScreens.kt (`TvLinkScaffold`) | navegación | constante | siempre |
| «Inicia sesión con tu cuenta de Google» + **Iniciar sesión** (abre `login`) | Iniciar sesión en la TV | TvLinkScreens.kt | acción primaria | rara | sin sesión en este móvil |
| Texto «En la TV, abre Ajustes ▸ Cuentas ▸ Iniciar sesión con el móvil; luego escanea su QR…» | Iniciar sesión en la TV | TvLinkScreens.kt | informativo | — | con sesión |
| Campo «Código que muestra la TV» (guiones solos cada cinco letras) | Iniciar sesión en la TV | TvLinkScreens.kt | campo de texto | rara | con sesión |
| **Continuar** / «Comprobando el código…» | Iniciar sesión en la TV | TvLinkScreens.kt | acción primaria | rara | con un código completo; al abrir desde el QR se comprueba solo |
| ««X» quiere iniciar sesión con tu cuenta de Google. Envía la sesión solo si ese aparato es tuyo y lo tienes delante.» + **Enviar sesión** / **Cancelar** | Iniciar sesión en la TV | TvLinkScreens.kt | acción primaria / secundaria | rara | tras comprobar el código; es el ÚNICO sitio que envía la sesión |
| «Sesión enviada a «X».» / «Sesión lista para «X»: la TV la recibe en cuanto se reconecte…» | Iniciar sesión en la TV | TvLinkScreens.kt | informativo | rara | tras enviar |
| Errores en rojo: «Ninguna TV espera con ese código…» / «Ese código no coincide con el de la TV.» / «Ese código ya se usó…» / «No se pudo conectar con el servidor de Aura…» + **Continuar** (reintenta) | Iniciar sesión en la TV | TvLinkScreens.kt | informativo / acción primaria | rara | si falla |
| Aviso (toast) «Ese QR no es un código de TV válido» | Fuera de la app → Aura | `MainActivity.kt` (rama `tvlogin`) | informativo | rara | QR `echomusic://tvlogin` con un código incompleto |

## 18.16c Ajustes ▸ Cuentas y sincronización ▸ Nube (OneDrive y Dropbox) — `settings/cloud` (NUEVA, fila 890)

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/CloudAccountsScreen.kt` (ViewModel `viewmodels/CloudAccountsViewModel.kt`, lógica `cloud/CloudRepository.kt` y `cloud/CloudLogin.kt`). Fila del índice: Ajustes ▸ **Cuentas y sincronización** ▸ «Nube (OneDrive y Dropbox)» — desc. «Escucha la música de tu OneDrive o tu Dropbox» (`ui/newui/AuraSettingsScreen.kt`, tras Scrobbling). Al abrirla comprueba las cuentas (arranca el proceso de la nube solo mientras hace falta, fila 888). Solo lectura: nada de esta pantalla escribe en la nube. Salir de la página cancela un inicio de sesión a medias. Ola 2 (filas 891-894): por cada cuenta, «Elegir carpetas de música» y «Actualizar música de la nube»; la música de esas carpetas entra en la Biblioteca (artistas, álbumes, búsqueda), NO en Biblioteca ▸ Local, que sigue siendo lo del móvil (fila 855).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) | Nube | CloudAccountsScreen.kt:94 | navegación | constante | siempre |
| Texto «Conecta tu OneDrive o tu Dropbox… Aura solo lee tus archivos: nunca sube, cambia ni borra nada en tu nube.» | Nube | CloudAccountsScreen.kt:110-115 | informativo | — | siempre |
| «La nube no está disponible en este aparato.» (en rojo) | Nube | CloudAccountsScreen.kt:118 | informativo | rara | solo si el paquete no trae el programa de la nube para el procesador del móvil; las filas de conectar quedan deshabilitadas |
| «Comprobando tus cuentas…» con indicador | Nube | CloudAccountsScreen.kt:119-123 | informativo | ocasional | mientras comprueba |
| «Algo falló. Inténtalo de nuevo.» + **Reintentar** | Nube | CloudAccountsScreen.kt:124-129 | acción secundaria | rara | si no se pudieron leer las cuentas |
| Fila **«Conectar OneDrive»** — desc. «Aura le pide a OneDrive solo permiso de lectura» | Nube | CloudAccountsScreen.kt:204-210 | acción primaria | rara | sin cuenta de OneDrive; deshabilitada sin programa, mientras comprueba o con otro inicio de sesión en marcha |
| Fila **«Conectar Dropbox»** — desc. «Dropbox pide acceso completo en su página; Aura igualmente solo lee» | Nube | CloudAccountsScreen.kt:204-210 | acción primaria | rara | sin cuenta de Dropbox; igual |
| Fila **«OneDrive»** / **«Dropbox»** — desc. «Conectado» o «No se pudo comprobar ahora» + botón **Desconectar** | Nube | CloudAccountsScreen.kt:223-233 | informativo / destructiva | rara | con la cuenta conectada («No se pudo comprobar ahora»: sin red u otro fallo que no es de la cuenta) |
| Fila **«Conectar OneDrive / Dropbox»** — desc. en rojo «Vuelve a conectar: la cuenta dejó de responder» + botón **Desconectar** | Nube | CloudAccountsScreen.kt:211-222 | acción primaria / destructiva | rara | si el permiso se retiró o caducó |
| «Preparando el inicio de sesión…» con indicador + **Cancelar** | Nube | CloudAccountsScreen.kt:246-256 | acción secundaria | rara | tras tocar «Conectar», hasta que se abre la pestaña |
| Pestaña del navegador con la página de inicio de sesión de Microsoft o Dropbox (se abre sola una vez) | Navegador (pestaña personalizada; si no hay, el navegador) | CloudAccountsScreen.kt:79-87, :285-289 | navegación | rara | al conectar |
| «Inicia sesión en la pestaña del navegador que se abrió y vuelve aquí.» + **Abrir de nuevo** + **Cancelar** | Nube | CloudAccountsScreen.kt:257-263 | acción primaria / secundaria | rara | mientras se espera al navegador (máx. 5 min) |
| «Comprobando la cuenta…» con indicador | Nube | CloudAccountsScreen.kt:246-256 | informativo | rara | tras volver del navegador |
| «OneDrive conectado.» / «Dropbox conectado.» | Nube | CloudAccountsScreen.kt:264 | informativo | rara | al terminar bien |
| Aviso en rojo (sin conexión · cancelado · tardó demasiado · no se dio permiso · hay que volver a conectar · algo falló) + **Reintentar** | Nube | CloudAccountsScreen.kt:265-270 | acción primaria | rara | si el inicio de sesión no salió («no disponible en este aparato» sin Reintentar) |
| Diálogo «¿Desconectar OneDrive?» / «¿Desconectar Dropbox?» — «Aura olvida el acceso a esta cuenta. Tus archivos no se tocan…» + **Desconectar** / **Cancelar** | Diálogo: Nube | CloudAccountsScreen.kt:163-181 | destructiva / acción secundaria | rara | tras tocar «Desconectar» |
| Fila **«Elegir carpetas de música»** (una por cuenta) — desc. «OneDrive · Ninguna carpeta elegida» / «OneDrive · Carpetas elegidas: N» (igual con Dropbox) (fila 891) | Nube | CloudAccountsScreen.kt:166-183, :276-287 | acción primaria | rara | con la cuenta conectada o «No se pudo comprobar ahora»; deshabilitada mientras se busca la música |
| Fila **«Actualizar música de la nube»** — desc. «Busca canciones nuevas en las carpetas elegidas» · «Buscando tu música en la nube…» con indicador · «N canciones en tu nube» (+ «Algunas carpetas no se pudieron leer; se conserva lo que había.») · «Algo falló. Inténtalo de nuevo.» (fila 891) | Nube | CloudAccountsScreen.kt:176-183, :290-314 | acción primaria | rara | con al menos una carpeta elegida; deshabilitada mientras busca |
| Diálogo **«Elegir carpetas de música»**: dónde estás («OneDrive / Música/Rock»), **Subir**, casilla **«Toda la nube»** (arriba del todo) o **«Esta carpeta»**, lista de carpetas (casilla para marcarla, tocar el nombre entra en ella; solo carpetas, como mucho 300 con el aviso «Se muestran las primeras 300 carpetas»), «No hay carpetas aquí», indicador mientras lista, «Algo falló. Inténtalo de nuevo.» si no se pudo listar + **Guardar** (guarda y busca la música) / **Cancelar** (fila 891) | Diálogo: Nube | CloudAccountsScreen.kt:189-198, :320-378 | acción primaria / secundaria | rara | tras tocar «Elegir carpetas de música» |

---

## 18.17 Cuenta (pantalla `account`) — `AccountSettingsScreen.kt`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/AccountSettingsScreen.kt`
Ruta `account` registrada en `NavigationBuilder.kt:138`. **No se llega desde Ajustes** (el menú raíz va a `settings/accounts`); se abre desde otros puntos de la app.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener) | Cuenta | AccountSettingsScreen.kt:77 (`onLongClick` 79) | navegación | constante | siempre |
| Fila de cuenta (grupo «Ajustes») | Cuenta | AccountSettingsScreen.kt:104 | informativo / navegación | ocasional | siempre |
| Finalizar sesión / Cuenta | Cuenta | AccountSettingsScreen.kt:127 | destructiva / acción primaria | rara | según estado de sesión |
| Más contenido (grupo «Reproductor y contenido») | Cuenta | AccountSettingsScreen.kt:158 | conmutador | rara | solo si hay sesión iniciada |
| Sincronización automática con la cuenta | Cuenta | AccountSettingsScreen.kt:185 | conmutador | rara | solo si hay sesión iniciada |
| Sincronizar biblioteca ahora (hardcoded) | Cuenta | AccountSettingsScreen.kt | acción primaria | rara | solo si hay sesión iniciada; encola `YtmSyncWorker.TYPE_ALL` |
| Programar sincronización (hardcoded) → `settings/ytm_sync` | Cuenta | AccountSettingsScreen.kt | navegación | rara | solo si hay sesión iniciada |
| Espejar favoritos desde mi cuenta (hardcoded) — desc. «Deja tus favoritos del app idénticos a los de tu cuenta de YouTube. Puede quitar los que ya no estén en tu cuenta.» (hardcoded) | Cuenta | AccountSettingsScreen.kt:205 | conmutador | rara | solo si hay sesión iniciada |
| Cancelar / Borrar datos / Conservar datos (diálogo Cerrar sesión) | Diálogo: Cerrar sesión | AccountSettingsScreen.kt:228 / 238 / 254 | acción secundaria / destructiva / acción primaria | rara | solo con el diálogo abierto |
| Cancelar / Finalizar sesión (segundo diálogo) | Diálogo: Cerrar sesión (2) | AccountSettingsScreen.kt:286 / 295 | acción secundaria / destructiva | rara | solo con el diálogo abierto |

---

## 18.18 Ajustes > Scrobbling — `settings/lastfm`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/LastFMSettingsScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Fila de cuenta Last.fm — nombre de usuario o «Sesión no iniciada» (grupo «Cuenta») | Ajustes > Scrobbling | LastFMSettingsScreen.kt:336 | informativo | ocasional | siempre |
| Finalizar sesión | Ajustes > Scrobbling | LastFMSettingsScreen.kt:345 | destructiva | rara | solo si hay sesión |
| Acceder (abre el diálogo de inicio de sesión) | Ajustes > Scrobbling | LastFMSettingsScreen.kt:353 | acción primaria | rara | solo si NO hay sesión |
| Nombre de usuario (campo, diálogo de acceso) | Diálogo: Acceder a Last.fm | LastFMSettingsScreen.kt:168 | acción secundaria | rara | solo con el diálogo abierto |
| Contraseña (campo, diálogo de acceso) | Diálogo: Acceder a Last.fm | LastFMSettingsScreen.kt:178 | acción secundaria | rara | ídem |
| Botones del diálogo de acceso («Iniciando sesión…» / Cancelar) | Diálogo: Acceder a Last.fm | LastFMSettingsScreen.kt:219, 282 | acción primaria / secundaria | rara | ídem |
| Habilitar scrobbling (grupo «Opciones») | Ajustes > Scrobbling | LastFMSettingsScreen.kt:368 | conmutador | rara | siempre |
| Enviar Reproduciendo ahora | Ajustes > Scrobbling | LastFMSettingsScreen.kt:389 | conmutador | rara | siempre |
| ~~Mejorar recomendaciones con Last.fm (hardcoded)~~ **ELIMINADO (2026-12-04, orden del dueño: Last.fm fuera del código; ver el anexo de esa fecha)** | Ajustes > Scrobbling | LastFMSettingsScreen.kt | conmutador | rara | — |
| Scrobble a canciones más largas que — desc. duración formateada (grupo «Configuración de scrobbling») | Ajustes > Scrobbling | LastFMSettingsScreen.kt:656 | navegación (diálogo con slider) | rara | siempre |
| Porcentaje de retraso de Scrobble — desc. «%d%%» | Ajustes > Scrobbling | LastFMSettingsScreen.kt:662 | navegación (diálogo con slider) | rara | siempre |
| Minutos de retraso de Scrobble — desc. duración formateada | Ajustes > Scrobbling | LastFMSettingsScreen.kt:668 | navegación (diálogo con slider) | rara | siempre |
| Botones de los tres diálogos de slider (Restablecer / Cancelar / OK) | Diálogos de scrobbling | LastFMSettingsScreen.kt:467, 477, 485 · 532, 542, 550 · 597, 607, 615 | acción secundaria / primaria | rara | solo con el diálogo abierto |
| ListenBrainz — desc. «Envía tus reproducciones a ListenBrainz. Requiere un token de usuario…» (grupo «ListenBrainz») | Ajustes > Scrobbling | LastFMSettingsScreen.kt:683 | conmutador | rara | siempre |
| Configurar token de ListenBrainz / «Token de ListenBrainz configurado» | Ajustes > Scrobbling | LastFMSettingsScreen.kt:713 | navegación (diálogo con campo de texto) | rara | siempre |
| Mejorar recomendaciones con ListenBrainz — desc. «Usa tus artistas más escuchados…» / «Aún no sincronizado…» / «✓ Última sincronización: …» (grupo «ListenBrainz»; también en la búsqueda de Ajustes) | Ajustes > Scrobbling | LastFMSettingsScreen.kt:730 | conmutador | rara | activo solo con token de ListenBrainz |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Scrobbling | LastFMSettingsScreen.kt:735 (`onLongClick` 737) | navegación | constante | siempre |

`ListenBrainzManager.kt` no declara pantalla propia: aporta la lógica del token que consume esta pantalla.

---

## 18.19 Ajustes > Cuentas > Qobuz — `settings/qobuz` — **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]**

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/QobuzSettingsScreen.kt` **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Atrás (tap) / Ir al inicio (mantener) | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:55 (`onLongClick` 57) | navegación | constante | siempre |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Texto introductorio «Reproduce en calidad Qobuz (FLAC Hi-Res) con TU propia suscripción…» | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:80 | informativo | — | siempre |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** «Conectado a Qobuz» + plan («Plan: %s», «Hi-Res 24-bit disponible» / «Cuenta estándar/sin pérdida») | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:86 | informativo | ocasional | solo si `state.linked` |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Cerrar sesión | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:135 | destructiva | rara | solo si `state.linked` |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Usar mi suscripción Qobuz — desc. «Cuando está activo, las pistas sin pérdida se reproducen desde tu Qobuz (FLAC Hi-Res) en vez del proxy.» | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:177 (Switch 186) | conmutador | rara | solo si `state.linked` |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Token (user_auth_token) (campo de texto) — hint «Pega tu user_auth_token de Qobuz (recomendado, sin contraseña).» | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:221 | acción secundaria | rara | solo si NO hay sesión |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Usar token (botón) | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:229 | acción primaria | rara | solo si NO hay sesión |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Correo electrónico (campo) — sección «O inicia sesión con tu correo y contraseña» | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:253 | acción secundaria | rara | solo si NO hay sesión |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Contraseña (campo) | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:262 | acción secundaria | rara | solo si NO hay sesión |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Iniciar sesión (botón) | Ajustes > Cuentas > Qobuz | QobuzSettingsScreen.kt:272 | acción primaria | rara | solo si NO hay sesión |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** OK [SIN TRADUCIR] (diálogo de aviso, p. ej. «No activamos "Usar mi suscripción Qobuz": tu plan no incluye 24-bit…») | Diálogo: aviso Qobuz | QobuzSettingsScreen.kt:304 | acción primaria | rara | solo con el diálogo abierto |

---

## 18.20 Sincronizar desde tu cuenta de Google — `settings/ytm_sync?onboarding={bool}`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/YtmSyncScreen.kt`
Se llega desde Ajustes > Cuentas (fila YouTube), Ajustes > Copias de seguridad > Import, el onboarding y `MainActivity.kt:1115`. **No está en el menú raíz de Ajustes.**

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:80 | navegación | constante | siempre |
| Volver a Conecta tu música *(hasta la fila 871 «Comenzar a usar Aura», hardcoded)* | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:121 | navegación | rara | solo si `onboarding == true` (abierta desde la bienvenida) |
| Cuenta (botón de inicio de sesión) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:122 | acción primaria | rara | solo si `!isLoggedIn` |
| Sincronizar todo (hardcoded) — desc. «Me gusta, álbumes, artistas, suscripciones, playlists y biblioteca» (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:148 | acción primaria | rara | siempre |
| Me gusta (canciones) (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:159 | acción primaria | rara | siempre |
| Álbumes favoritos (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:164 | acción primaria | rara | siempre |
| Artistas y suscripciones (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:169 | acción primaria | rara | siempre |
| Playlists guardadas (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:174 | acción primaria | rara | siempre |
| Biblioteca (canciones) (hardcoded) — desc. «Incluye tus me gusta (favoritos)» (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:179 | acción primaria | rara | siempre |
| Subidas (canciones y álbumes) (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:192 | acción primaria | rara | siempre |
| Desactivada (frecuencia de auto-sincronización) (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt | acción primaria (selección) | rara | siempre |
| Cada 3 días (hardcoded, recomendada; default si la clave no existe) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt | acción primaria (selección) | rara | siempre |
| Cada día (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt | acción primaria (selección) | rara | siempre |
| Cada semana (hardcoded) | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt | acción primaria (selección) | rara | siempre |
| Sincronizar mi biblioteca con mi cuenta — desc. «Tus playlists, artistas seguidos, me gusta y álbumes se guardan en tu cuenta de Google…» (sección «Copia de seguridad en tu cuenta de Google») | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:454 (Switch `:462`) | conmutador | rara | siempre; al ENCENDER pasa por `requestUploadEnabled` (`:351`), que puede abrir el diálogo de la fila siguiente |
| Diálogo **«Sincronizar mi biblioteca con mi cuenta»** — «%1$d artistas que sigues en Aura aún no están en tu cuenta de Google. Al activarlo, tu cuenta se suscribirá a ellos.» + **Habilitar** / **Cancelar** | Sincronizar desde tu cuenta de Google > al encender el conmutador | YtmSyncScreen.kt:370-388 | acción primaria | rara | solo si hay artistas seguidos en Aura pendientes de subir (sin contar los importados que esperan confirmación o quedaron «Solo en Aura»); si no hay ninguno, se enciende sin preguntar |
| **«%d artistas esperan tu confirmación para suscribirse en tu cuenta»** (R.plurals.ytm_upload_import_awaiting) → abre el diálogo de la fila siguiente | Sincronizar desde tu cuenta de Google > «Copia de seguridad en tu cuenta de Google» | YtmSyncScreen.kt:470-476 | navegación | rara | solo si hay artistas importados esperando confirmación (`ImportFollowsAwaitingConfirmKey`) |
| Diálogo de los artistas importados (fila 831): mismo texto + «Marca los artistas que quieras…» + **Marcar todos / Desmarcar todos** (un toque marca la lista entera o la vacía; dice «Desmarcar todos» cuando ya están todos marcados) + **lista de cada artista retenido por su nombre, con casilla, ninguna marcada al abrir** + **Suscribir a los marcados** (sube a tu cuenta solo los marcados) / **Descartar los marcados** (deja los marcados solo en la app, como el antiguo «Solo en Aura»; se deshace con «volver a preguntar»). Los dos botones están apagados mientras no hay ninguno marcado; los no marcados siguen esperando | Sincronizar desde tu cuenta de Google > fila «… esperan tu confirmación» | YtmSyncScreen.kt:407-495 | acción primaria | rara | igual que la fila anterior |
| «%d artistas solo en Aura — volver a preguntar» (sección «Copia de seguridad en tu cuenta de Google») | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:477-500 | acción secundaria | rara | solo si hay artistas importados que el usuario dejó «Solo en Aura»; los devuelve a la espera de confirmación |
| Sincronizar toda mi biblioteca ahora — desc. «Sube todo lo que falte. Corre en segundo plano, por tandas, y continúa donde se quedó.» | Sincronizar desde tu cuenta de Google | YtmSyncScreen.kt:504 | acción primaria | rara | siempre; muestra «Activa "Sincronizar mi biblioteca…"» si el conmutador está apagado y «Primero inicia sesión con tu cuenta de Google» sin sesión |
| Filas por categoría **Playlists / Artistas que sigues / Me gusta (canciones) / Álbumes que te gustan**: a la derecha «Sincronizando…» / «Lista incompleta» (en rojo, fila 841) / «Nada que sincronizar» / «Listo» / «faltan %1$d»; debajo «%1$d de %2$d sincronizadas» + barra de progreso, o **«Al menos %1$d sincronizadas · lista incompleta»** sin barra cuando la última lectura de esa lista en la cuenta no llegó al final (fila 841: un número que no es exacto ya no se muestra como si lo fuera) | Sincronizar desde tu cuenta de Google > «Copia de seguridad en tu cuenta de Google» | YtmSyncScreen.kt `UploadCategoryRow` | informativo | rara | siempre; la forma «al menos» solo si la lista está en `YtmAccountReadsIncompleteKey` |
| Resumen bajo las categorías: «Sincronizando…» / **«YouTube no devolvió entera alguna de tus listas, así que esos números son un mínimo. Vuelve a sincronizar para ver los reales.»** (en rojo, fila 841, + «Faltan %1$d elementos por sincronizar» si queda algo) / «Toda tu biblioteca ya está en tu cuenta de Google» / «Faltan %1$d elementos por sincronizar» + «Continúa en segundo plano…» | Sincronizar desde tu cuenta de Google > «Copia de seguridad en tu cuenta de Google» | YtmSyncScreen.kt (tras las cuatro `UploadCategoryRow`) | informativo | rara | siempre; el aviso de lista incompleta va antes que «todo sincronizado», que ya no sale mientras alguna lista esté incompleta |

---

## 18.21 Ajustes > Reproductor > Descifrado de reproducción — `settings/youtube_decryption`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/YoutubeDecryptionSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Forzar actualización del descifrado — desc. «Obtiene ahora la configuración más reciente del reproductor» | Ajustes > Reproductor > Descifrado | YoutubeDecryptionSettings.kt:138 | acción primaria | rara | siempre; en enfriamiento muestra «Espera %s antes de volver a actualizar» |
| Configuraciones activas — desc. «%d configuración(es) autorreparable(s) aplicada(s)» | Ajustes > Reproductor > Descifrado | YoutubeDecryptionSettings.kt:206 | informativo | rara | siempre |
| Última actualización — desc. «Cargado (auto-reparación activa)» / «Aún nunca (se actualiza al abrir la app)» | Ajustes > Reproductor > Descifrado | YoutubeDecryptionSettings.kt:217 | informativo | rara | siempre |
| Atrás | Ajustes > Reproductor > Descifrado | YoutubeDecryptionSettings.kt:255 | navegación | constante | siempre |

Texto explicativo de la pantalla: «Aura mantiene la reproducción por sí sola: actualiza el descifrado al abrir la app y se repara automáticamente cuando el proveedor de streaming cambia su reproductor…» (`youtube_decryption_info`).

---

## 18.22 Ajustes > Aura Hi-Res Update — `settings/update`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/UpdateSettings.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| System update [SIN TRADUCIR] — desc. «Version %s» / «Up to date» / «Update» [SIN TRADUCIR] | Ajustes > Update | UpdateSettings.kt:94 | navegación (ruta `update`) | ocasional | siempre |
| Versión y variante — «{arch} - {variant} · Ver cambios de esta versión» (hardcoded) | Ajustes > Update | UpdateSettings.kt:109 | navegación (`settings/changelog`) | ocasional | siempre |
| Automatic update check [SIN TRADUCIR] — desc. «Automatically check for updates when opening the update screen» [SIN TRADUCIR] | Ajustes > Update | UpdateSettings.kt:122 | conmutador | rara | siempre |
| Habilitar notificaciones de actualización — desc. «Show a notification when a new update is found» [SIN TRADUCIR] | Ajustes > Update | UpdateSettings.kt:156 | conmutador | rara | siempre (pide permiso POST_NOTIFICATIONS en Android 13+) |
| Borrar actualizaciones descargadas — desc. «Elimina los archivos APK descargados para liberar espacio» | Ajustes > Update | UpdateSettings.kt:183 | destructiva | rara | acción real solo si `apkCount > 0` |
| Icono de información (junto a «Borrar actualizaciones descargadas») | Ajustes > Update | UpdateSettings.kt:200 | acción secundaria (abre diálogo) | rara | siempre |
| Atrás | Ajustes > Update | UpdateSettings.kt:239 | navegación | constante | siempre |

---

## 18.23 Ajustes > Acerca de — `settings/about`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/AboutScreen.kt`
Pantalla mayoritariamente informativa: tarjetas de funciones sin interacción salvo la fila legal.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Acerca de | AboutScreen.kt:163 (`onLongClick` 165) | navegación | constante | siempre |
| Reproducción y calidad de audio (hardcoded) — tarjeta informativa | Ajustes > Acerca de | AboutScreen.kt:198 | informativo | rara | siempre |
| Ecualizador y sonido (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:203 | informativo | rara | siempre |
| Descubrimiento y cola inteligente (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:208 | informativo | rara | siempre |
| Letras (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:213 | informativo | rara | siempre |
| Biblioteca y listas (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:218 | informativo | rara | siempre |
| Importar y migrar (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:223 | informativo | rara | siempre |
| Escuchar juntos (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:228 | informativo | rara | siempre |
| En el coche, en la tele y en tu pantalla de inicio (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:233 | informativo | rara | siempre |
| Reconocer y buscar (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:238 | informativo | rara | siempre |
| Apariencia y personalización (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:243 | informativo | rara | siempre |
| Privacidad, control y estabilidad (hardcoded) | Ajustes > Acerca de | AboutScreen.kt:248 | informativo | rara | siempre |
| Información legal (hardcoded) — tarjeta contenedora | Ajustes > Acerca de | AboutScreen.kt:253 | informativo | rara | siempre |
| Términos y condiciones / Información legal — desc. «Los términos que aceptaste al empezar a usar la app…» | Ajustes > Acerca de | AboutScreen.kt:254 (fila en 273) | navegación (`settings/terms`) | rara | siempre |
| **Política de privacidad** — desc. «Qué datos salen de tu dispositivo, a dónde van y cómo pedir que se borren» (NUEVO, fila 774) | Ajustes > Acerca de (tarjeta «Información legal», debajo de los términos) | AboutScreen.kt (`settings/privacy_policy`) | navegación | rara | siempre |
| Motor de audio Superpowered (hardcoded) — «El ecualizador y el Volumen Seguro usan el SDK de audio de Superpowered…» | Ajustes > Acerca de | AboutScreen.kt:326 | informativo | rara | siempre |

### 23.1 Términos y condiciones — `settings/terms`

Archivo: `app/src/main/kotlin/com/music/echo/legal/TermsScreens.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Acerca de > Términos | TermsScreens.kt:258 | navegación | constante | siempre |
| «Aceptados el %s (términos v%d)» (pie de página) | Ajustes > Acerca de > Términos | TermsScreens.kt:291 | informativo | rara | solo si `acceptedAt > 0` |

### 23.2 Política de privacidad — `settings/privacy_policy` (NUEVO, fila 774)

Archivo: `app/src/main/kotlin/com/music/echo/legal/TermsScreens.kt` (`PrivacyPolicyScreen`, el mismo lector que los términos)

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Título «Política de privacidad» + texto completo, solo lectura (sin botón de aceptar ni pie) — `assets/legal/PRIVACIDAD.md` con la app en español, `assets/legal/PRIVACY_POLICY.md` en cualquier otro idioma; copias exactas de los archivos de la raíz (`PrivacyPolicyAssetTest`). Las tablas se leen fila a fila (celdas separadas por «·») | Ajustes > Privacidad / Acerca de > Política de privacidad | TermsScreens.kt (`PrivacyPolicyScreen`, `LegalReaderScreen`) | informativo | rara | siempre |
| Atrás | Ajustes > … > Política de privacidad | TermsScreens.kt (`LegalReaderScreen`) | navegación | constante | siempre |

---

## 18.24 Ajustes > Registros — `settings/logs`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/LogsScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Registros | LogsScreen.kt:87 (`onLongClick` 89) | navegación | constante | siempre |
| Copiar (registro al portapapeles) | Ajustes > Registros | LogsScreen.kt:95 | acción primaria | rara | siempre |
| Compartir (registro) | Ajustes > Registros | LogsScreen.kt:98 | acción secundaria | rara | siempre |
| Borrar todos los registros (botón de abajo, pide confirmación; ya NO está junto a Compartir) | Ajustes > Registros | LogsScreen.kt (botón inferior + diálogo) | destructiva | rara | solo con registro |
| Registro de la app (pestaña) | Ajustes > Registros | LogsScreen.kt:133 | acción primaria (selección) | rara | siempre |
| Último fallo (pestaña) | Ajustes > Registros | LogsScreen.kt:138 | acción primaria (selección) | rara | siempre |
| Cierres del sistema (pestaña) | Ajustes > Registros | LogsScreen.kt:143 | acción primaria (selección) | rara | siempre |
| «Aún no hay registros» | Ajustes > Registros | LogsScreen.kt (cuerpo) | informativo | rara | solo si la pestaña está vacía |

---

## 18.25 Ajustes > Contenido > Estado del servicio — `uptime`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/UptimeScreen.kt`

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Atrás | Estado del servicio | UptimeScreen.kt:99 | navegación | constante | siempre |
| Proveedores de música (sección con estado En línea / Sin conexión / Comprobando…) | Estado del servicio | UptimeScreen.kt:118 | informativo | rara | siempre |
| Proveedores de Canvas (sección) | Estado del servicio | UptimeScreen.kt:161 | informativo | rara | siempre |

Pantalla puramente informativa: no tiene conmutadores ni acciones más allá de Atrás.

---

## 18.26 Ajustes > Escuchar juntos (ajustes) — `settings/integrations/listen_together`

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/integrations/ListenTogetherSettings.kt`
**No se llega desde el menú raíz de Ajustes**: la fila «Escuchar juntos» de Ajustes va a la pantalla principal `listen_together`. El único acceso es `ui/screens/ListenTogetherScreen.kt:424`.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Usuarios bloqueados — desc. «%d usuario(s) bloqueado(s)» / «No hay usuarios bloqueados» (grupo «Ajustes») | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:347 | navegación (diálogo) | rara | siempre |
| **[RETIRADO: decisión B1 del dueño (2026-11-24, fila 818): las salas de Escuchar juntos van solo al servidor propio de Aura; ya no hay servidor compartido de Metrolist/SimpMusic que elegir]** **Salas de Aura** — desc. «Usa las salas propias de Aura… solo con otros usuarios de Aura» (beta 8, por defecto apagado: con el apagado todo sigue como antes, servidor compartido) | Ajustes > Escuchar juntos | ListenTogetherSettings.kt (fila antes de «URL del servidor») | conmutador | rara | bloqueado mientras se está en una sala |
| **[RETIRADO: decisión B1 del dueño (2026-11-24, fila 818): las salas de Escuchar juntos van solo al servidor propio de Aura; ya no hay servidor compartido de Metrolist/SimpMusic que elegir]** URL del servidor — desc. valor o «No establecido» | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:362 | navegación (diálogo «Elegir servidor») | rara | siempre |
| Nombre de usuario | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:376 | navegación (diálogo con campo) | rara | bloqueado con «No se puede editar el nombre de usuario mientras se está en una sala» |
| Aprobar automáticamente solicitudes de conexión — desc. «…en lugar de revisarlas manualmente» | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:388 (Switch 393) | conmutador | rara | siempre |
| Sincronizar volumen del anfitrión — desc. «Los invitados siguen el nivel de volumen del anfitrión» | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:414 (Switch 419) | conmutador | rara | siempre |
| Resincronización inteligente de red — desc. «Ponte al día automáticamente con el anfitrión tras una caída de la conexión» | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:437 (Switch 442) | conmutador | rara | siempre |
| Ver registros — desc. «Depurar conexión y mensajes» | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:460 | navegación (diálogo) | rara | siempre |
| Atrás (tap) / Ir al inicio (mantener) | Ajustes > Escuchar juntos | ListenTogetherSettings.kt:476 (`onLongClick` 478) | navegación | constante | siempre |

Controles dentro de los diálogos de esta pantalla:

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Campo «Nombre de usuario» | Diálogo: Nombre de usuario | ListenTogetherSettings.kt:183 | acción secundaria | rara | diálogo abierto |
| Borrar texto (X) | Diálogo: Nombre de usuario | ListenTogetherSettings.kt:192 | acción secundaria | rara | diálogo abierto |
| Restablecer / Guardar | Diálogo: Nombre de usuario | ListenTogetherSettings.kt:174 / 178 | acción secundaria / primaria | rara | diálogo abierto |
| Campo «Código de la sala» + Cancelar/Crear | Diálogo: Crear sala | ListenTogetherSettings.kt:240 · 211 / 215 | acción secundaria / primaria | rara | diálogo abierto |
| Campos de unión + Cancelar/Unirse | Diálogo: Unirse a la sala | ListenTogetherSettings.kt:287, 297 · 262 / 266 | acción secundaria / primaria | rara | diálogo abierto |
| Copiar / Limpiar / OK (registros) | Diálogo: Registros de conexión | ListenTogetherSettings.kt:510 / 531 / 535 | acción primaria / destructiva / secundaria | rara | diálogo abierto |
| **[RETIRADO: decisión B1 del dueño (2026-11-24, fila 818): las salas de Escuchar juntos van solo al servidor propio de Aura; ya no hay servidor compartido de Metrolist/SimpMusic que elegir]** Servidor personalizado (campo + botón) | Diálogo: Elegir servidor | ListenTogetherSettings.kt:654 / 664 | acción secundaria / primaria | rara | diálogo abierto |
| Desbloquear (por usuario) / Cerrar | Diálogo: Usuarios bloqueados | ListenTogetherSettings.kt:802 · 750 | destructiva / secundaria | rara | diálogo abierto |

---

## 18.27 Diálogo de Ajustes rápido (`SettingDialoge`)

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/SettingDialoge.kt`
Se abre desde el icono de la barra superior en `MainActivity.kt:1309` (no desde la pantalla de Ajustes).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Cerrar (X) | Diálogo: Ajustes rápidos | SettingDialoge.kt:99 | acción secundaria | ocasional | siempre |
| Iniciar sesión (hardcoded) — grupo «Cuenta» (hardcoded) | Diálogo: Ajustes rápidos | SettingDialoge.kt:119 | navegación (`login`) | rara | siempre |
| Usar la cuenta para explorar (hardcoded) — grupo «Preferences» (hardcoded, sin traducir) | Diálogo: Ajustes rápidos | SettingDialoge.kt:133 | conmutador | rara | siempre |
| Sincronización con tu cuenta de Google (hardcoded) | Diálogo: Ajustes rápidos | SettingDialoge.kt:152 | conmutador | rara | siempre |
| Sincronizar biblioteca ahora (hardcoded) | Diálogo: Ajustes rápidos | SettingDialoge.kt:302 | acción primaria | rara | solo con sesión; encola `YtmSyncWorker.TYPE_ALL` |
| Estado y programación de la sincronización (hardcoded; antes «Programar sincronización», fila 858) → `settings/ytm_sync` | Diálogo: Ajustes rápidos | SettingDialoge.kt:395 | navegación | rara | solo con sesión |
| Ajustes (hardcoded) — grupo «App» (hardcoded) | Diálogo: Ajustes rápidos | SettingDialoge.kt:172 | navegación (`settings`) | ocasional | siempre |
| Acerca de (hardcoded) — muestra `BuildConfig.VERSION_NAME` a la derecha | Diálogo: Ajustes rápidos | SettingDialoge.kt:177 | navegación (`settings/about`) | rara | siempre |

---

## 18.28 Diálogo «Que Aura no se corte en segundo plano» (`BackgroundReliabilityDialog`) — **RETIRADO 2026-11-23 (fila 677)**

Archivo borrado; las acciones siguen en Ajustes ▸ Contenido y Ajustes ▸ Sincronizar dispositivos. Tabla conservada como histórico.

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/BackgroundReliabilityDialog.kt`
Se muestra desde `MainActivity.kt:1772` cuando `showBatteryReliabilityDialog` es true (fabricantes con matanza de apps en segundo plano).

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| «Que Aura no se corte en segundo plano» (título, hardcoded) | Diálogo: fiabilidad en segundo plano | BackgroundReliabilityDialog.kt:35 | informativo | rara | diálogo visible |
| 1) Permitir batería sin restricción (hardcoded) | Diálogo: fiabilidad en segundo plano | BackgroundReliabilityDialog.kt:52 | acción primaria (abre ajuste del sistema) | rara | diálogo visible |
| 2) Activar "Inicio automático" (hardcoded) | Diálogo: fiabilidad en segundo plano | BackgroundReliabilityDialog.kt:44 | acción primaria (abre ficha de la app) | rara | diálogo visible |
| Ahora no (hardcoded) | Diálogo: fiabilidad en segundo plano | BackgroundReliabilityDialog.kt:57 | acción secundaria | rara | diálogo visible |

---

## 18.29 `RingtoneViewModel` (sin pantalla propia)

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/RingtoneViewModel.kt`
Vive en `ui/screens/settings/` pero **no dibuja ninguna pantalla de ajustes**. Se expone vía `LocalRingtoneViewModel` (`MainActivity.kt:1197`) y se dispara desde el menú del reproductor (`ui/menu/OldPlayerMenu.kt:113`).

| Acción (ES) | Dónde se dispara | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Abrir el recortador de tono | Menú de canción del reproductor | RingtoneViewModel.kt:46 | acción primaria | rara | desde `OldPlayerMenu` |
| Cerrar el recortador | Diálogo del recortador | RingtoneViewModel.kt:58 | acción secundaria | rara | recortador abierto |
| Establecer como tono de llamada | Diálogo del recortador | RingtoneViewModel.kt:66 | acción primaria | rara | requiere permiso WRITE_SETTINGS |
| Cerrar el progreso | Diálogo de progreso | RingtoneViewModel.kt:115 | acción secundaria | rara | progreso visible |
| Abrir los ajustes de tono del sistema | Diálogo del recortador | RingtoneViewModel.kt:119 | navegación (fuera de la app) | rara | siempre |
| Pedir permiso de ajustes (WRITE_SETTINGS) | Diálogo del recortador | RingtoneViewModel.kt:128 | acción primaria | rara | solo si `!hasSettingsPermission` |

---

## 18.30 Primitivas de componente que el rediseño debe reimplementar

### 30.1 `ui/component/Material3SettingsGroup.kt` — el contenedor real de TODOS los ajustes

| Elemento | archivo:línea | Interacción que ofrece | Notas |
|---|---|---|---|
| `Material3SettingsGroup(title, items)` | Material3SettingsGroup.kt:43 | agrupa filas con esquinas conectadas | `title` opcional |
| `Material3SettingsItemRow` | Material3SettingsGroup.kt:98 | tap en toda la fila | dibuja icono + título + descripción + `trailingContent` |
| `data class Material3SettingsItem` | Material3SettingsGroup.kt:232 | — | campos: `icon`, `title`, `description`, `trailingContent` (236), `onClick`, `enabled` (241) |

**No expone `onLongClick`.** Ninguna fila de ajustes tiene pulsación larga; la única pulsación larga de todo el árbol es la flecha Atrás.

### 30.2 `ui/component/EnumDialog.kt`

| Elemento | archivo:línea | Interacción | Notas |
|---|---|---|---|
| `EnumDialog(title, values, valueText, onValueSelected, onDismiss)` | EnumDialog.kt:20 | tap en una fila = selección | fila con radio (`onClick = null` en el radio, EnumDialog.kt:46; el tap va en la fila) |

### 30.3 `ui/component/ColorPicker.kt`

| Nombre (ES) | archivo:línea | Tipo | Condicional |
|---|---|---|---|
| Panel saturación/valor (tap + arrastre) | ColorPicker.kt:322 (tap 335, arrastre 343) | acción primaria (gesto) | siempre |
| Barra de tono (tap + arrastre) | ColorPicker.kt:369 (tap 382, arrastre 387) | acción primaria (gesto) | siempre |
| Campo hexadecimal (con prefijo «#») | ColorPicker.kt:251 | acción secundaria | siempre |
| Muestras predefinidas (`PresetSwatch`, dos filas) | ColorPicker.kt:280 y 289 (definición 297, tap 317) | acción primaria | siempre |
| Restablecer | ColorPicker.kt:189 | acción secundaria | solo si `defaultColor != null || onReset != null` |
| Cancelar | ColorPicker.kt:202 | acción secundaria | siempre |
| OK [SIN TRADUCIR] | ColorPicker.kt:205 | acción primaria | siempre |

### 30.4 `ui/component/ThumbnailCornerRadiusSelector.kt`

| Nombre (ES) | archivo:línea | Tipo | Condicional |
|---|---|---|---|
| Cuadrícula de chips de radio predefinido (`FilterChip`) | ThumbnailCornerRadiusSelector.kt:149 (cuadrícula 132/336) | acción primaria (selección) | siempre |
| Slider de radio personalizado | ThumbnailCornerRadiusSelector.kt:226 | acción secundaria (slider) | siempre |
| Restablecer | ThumbnailCornerRadiusSelector.kt:277 | acción secundaria | siempre |
| Cancelar | ThumbnailCornerRadiusSelector.kt:293 | acción secundaria | siempre |
| OK [SIN TRADUCIR] | ThumbnailCornerRadiusSelector.kt:303 | acción primaria | siempre |

Único invocador: `AppearanceSettings.kt:1507`.

### 30.5 `ui/component/PlaybackLogsDialog.kt`

| Nombre (ES) | archivo:línea | Tipo | Condicional |
|---|---|---|---|
| Copiar (registros al portapapeles) | PlaybackLogsDialog.kt:61 | acción primaria | siempre |
| Limpiar | PlaybackLogsDialog.kt:82 | destructiva | siempre |
| OK [SIN TRADUCIR] | PlaybackLogsDialog.kt:86 | acción secundaria | siempre |

Único invocador: `ContentSettings.kt:607`.

### 30.6 `ui/component/IntegrationCard.kt`

| Elemento | archivo:línea | Interacción | Notas |
|---|---|---|---|
| `IntegrationCard(...)` | IntegrationCard.kt:36 | contenedor de filas | único invocador: `ListenTogetherSettings.kt:342` |
| `IntegrationCardItemRow` | IntegrationCard.kt:86 | tap en la fila | `trailingContent` en 169 |
| `data class IntegrationCardItem` | IntegrationCard.kt:177 | — | `trailingContent` en 181 |

### 30.7 `ui/component/UpdaterComponents.kt`

| Elemento | archivo:línea | Interacción | Invocador |
|---|---|---|---|
| `AnimatedActionButton(text, enabled…)` | UpdaterComponents.kt:52 | tap | `echomusic/updater/echomusicupdater.kt:295, 308, 315` |
| `ExpressiveIconButton(enabled…)` | UpdaterComponents.kt:108 | tap | `echomusicupdater.kt:264` |
| `ErrorSnackbar(hostState)` | UpdaterComponents.kt:145 | informativo | `echomusicupdater.kt:381` |
| `leadingItemShape` / `middleItemShape` / `endItemShape` / `detachedItemShape` | UpdaterComponents.kt:168 / 175 / 177 / 184 | — (forma) | usados por el actualizador |
| `String.parseMarkdown()` | UpdaterComponents.kt:187 | — | render del changelog |
| `ChangelogItem(text, shape)` | UpdaterComponents.kt:256 | informativo | `echomusicupdater.kt:527` |

### 30.8 `ui/component/Preference.kt` — **NO SE USA EN NINGÚN SITIO** (ver sección MUERTO) — **[RETIRADO: `ui/component/Preference.kt` borrado]**

| Composable | archivo:línea | Soporta |
|---|---|---|
| **[RETIRADO: `ui/component/Preference.kt` borrado]** `PreferenceEntry` | Preference.kt:46 | `trailingContent` (52), `isEnabled` (54), atenuación al 50 % si deshabilitado (64) |
| **[RETIRADO: `ui/component/Preference.kt` borrado]** `ListPreference` | Preference.kt:105 | `isEnabled` (113) |
| **[RETIRADO: `ui/component/Preference.kt` borrado]** (entrada de lista con acción) | Preference.kt:166 | `isEnabled` |
| **[RETIRADO: `ui/component/Preference.kt` borrado]** `SwitchPreference` | Preference.kt:181 | `isEnabled` (188), Switch en `trailingContent` (195) |
| **[RETIRADO: `ui/component/Preference.kt` borrado]** `EditTextPreference` | Preference.kt:217 | `isEnabled` (225) |
| **[RETIRADO: `ui/component/Preference.kt` borrado]** `SliderPreference` | Preference.kt:257 | `isEnabled` (263) |
| **[RETIRADO: `ui/component/Preference.kt` borrado]** `PreferenceGroupTitle` | Preference.kt:335 | — |

---

## 18.31 `SearchableSettings.kt` — índice de búsqueda de Ajustes

Archivo: `app/src/main/kotlin/com/music/echo/ui/screens/settings/SearchableSettings.kt`
`getAllSearchableSettings()` devuelve **400 entradas** `Triple(título, sección, ruta)`. Cada una es una fila navegable cuando el usuario escribe en el buscador de Ajustes (`SettingsScreen.kt:322-331`).

Reparto por ruta de destino (todas existen en `NavigationBuilder.kt`, ninguna rota):

| Ruta | Entradas |
|---|---|
| `settings/appearance` | 100 |
| `settings/content` | 55 |
| `settings/player` | 49 |
| `settings/integrations/listen_together` | 31 |
| `settings/ai` | 30 |
| `settings/appearance/theme` | 26 |
| `settings/storage` | 21 |
| `settings/content/romanization` | 20 |
| `settings/update` | 12 |
| `settings/privacy` | 12 |
| `settings/lastfm` | 11 |
| `settings/accounts` | 9 |
| `settings/logs` | 6 |
| `settings/performance` | 5 |
| `settings/youtube_decryption` | 4 |
| `settings/sound` | 4 |
| `settings/backup_restore` | 2 |
| `settings/spotify_import` | 1 |
| `settings/sound/autoeq` | 1 |
| `settings/equalizer` | 1 |
| `settings/appearance/liquidglass` | 1 |
| `settings/about` | 1 |

Nota (actualizada 2026-11-23, fila 735): el resultado abre la pantalla **desplazada hasta la fila concreta**
y la ilumina ~1,5 s (`ui/utils/SettingsSearchJump.kt`; la clave es el título de la entrada, el mismo texto que
pinta la pantalla). Vale igual en la interfaz nueva (`AuraSettingsScreen`) y en la clásica (`SettingsScreen`). El
destello solo lo llevan las filas y cabeceras de `Material3SettingsGroup`; en pantallas hechas con otros
componentes (Tema, Ajustes de Escuchar juntos, Sincronizar dispositivos, Servicios Aura) solo se desplaza. Si el
texto no está en pantalla (cuerpo de un diálogo, fila oculta por un ajuste o fuera de una lista perezosa) la
pantalla se abre arriba, como antes. 31 entradas apuntan a `settings/integrations/listen_together`, pantalla que **no tiene acceso desde el menú de Ajustes** (ver MUERTO).

---


---

# 19. RECUENTO TOTAL

## 19.1 La cifra

| Métrica | Valor |
|---|---|
| **Filas inventariadas** (controles + indicadores) | **1.718** |
| De ellas, **interactivas** (se pulsan, se arrastran o se conmutan) | **≈ 1.376** |
| De ellas, **informativas** (no se pulsan, pero si desaparecen el usuario pierde información) | **342** |
| **Pantallas y superficies distintas** | **≈ 95** (70 rutas registradas + hojas, diálogos y menús sin ruta) |
| **Rutas de navegación registradas** | **70** (3 de ellas muertas) |
| **Menús contextuales distintos** | **17** |
| **Diálogos y hojas modales distintos** | **≈ 70** |
| **Gestos documentados** | **≈ 55** |

Desglose por tipo de las 1.718 filas:

| Tipo | Cuántos | Qué significa para el rediseño |
|---|---|---|
| Acción primaria | 382 | Son el motivo de existir de su pantalla. Ninguno puede quedar a más de un toque de distancia |
| Navegación | 373 | Llevan a otra pantalla, menú o diálogo. Definen el mapa de la app |
| Conmutador | 319 | Encienden/apagan o ciclan. Casi todos viven en Ajustes |
| Informativo | 342 | Estado, insignias, contadores, mensajes de error y de estado vacío |
| Acción secundaria | 212 | Útiles pero no centrales |
| **Destructiva** | **85** | Borran, quitan o interrumpen. **Merecen confirmación y no deberían quedar a un solo toque** |

Desglose por frecuencia de uso (estimación de producto, **no hay telemetría en el repositorio**):

| Frecuencia | Cuántos | Consecuencia |
|---|---|---|
| Constante (varias veces por sesión) | 232 | Tienen que estar en la superficie, sin menús de por medio |
| Diaria | 292 | Superficie o un solo toque |
| Ocasional | 594 | Aceptan vivir dentro de un menú |
| Rara | 573 | Ajustes, migraciones, licencia, onboarding: pueden estar enterrados |

## 19.2 Reparto por zona de la app

| Zona | Filas | Nota |
|---|---|---|
| **Ajustes** (31 pantallas) | ≈ 600 | Es más de un tercio del total. Casi todo son conmutadores |
| **Biblioteca, Artista, Álbum y Listas** | ≈ 647 | Ordenaciones, filtros, vistas, multiselección y menús ⋯ |
| **Reproductor + Cola + Letras + sus menús** | ≈ 260 | Es la zona más densa por metro cuadrado, y la que se rediseña |
| **Inicio, Búsqueda y Descubrimiento** | ≈ 240 | Muy fragmentada en secciones condicionales |
| **Esqueleto, onboarding, legal, licencia y migración** | ≈ 170 | Casi todo se ve una sola vez |

## 19.3 Sanidad de la cifra

Como comprobación independiente, en `app/src/main/kotlin/com/music/echo/ui/` hay:

- **1.050** apariciones de `onClick = {`
- **202** de `.clickable`
- **106** de `combinedClickable`
- **128** de `onLongClick`
- **≈ 246** filas de preferencia (`Material3SettingsItem`) solo en `ui/screens/settings/`

Las 1.718 filas de este inventario están en el orden de magnitud correcto: cubren esos puntos de
interacción más los que viven fuera de `ui/` (licencia, legal, actualizador, selector de audio, widgets)
y agrupan en una sola fila los controles que se repiten por composición (por ejemplo, un mismo botón ⋯
que aparece en 24 pantallas se cuenta una vez, en su menú).

---

# 20. CONTROLES CONDICIONALES — los más fáciles de perder

Un mockup se dibuja en **un** estado: sesión iniciada, con conexión, sin sala, en un móvil en vertical,
con una canción de audio normal sonando. Todo lo de esta lista **no se ve en ese estado**, o solo se ve
en él. Son los candidatos número uno a desaparecer sin que nadie lo note hasta que se queja un usuario.

## 20.1 Por ajuste del usuario (el rediseño debe soportar AMBOS estados)

| Condición | Qué cambia | Dónde |
|---|---|---|
| **[RETIRADO D-002]** **`useNewPlayerDesign`** (ON por defecto) | El reproductor tiene **dos maquetaciones completas** de transporte, y la barra de la Cola cambia de 7 botones a 4. En el diseño ANTIGUO aparecen: el deslizador de volumen del sistema, el nombre del dispositivo Bluetooth, el chip del temporizador y **el ÚNICO acceso al selector de salida de audio de toda la app** | `ui/player/Player.kt:2513` vs `:2650` · `ui/player/Queue.kt:366-464` vs `:513-638` |
| **`UseNewMiniPlayerDesign`** (ON por defecto) | El mini reproductor tiene dos maquetaciones (anillo de progreso vs barra inferior; con y sin botón «anterior») | `ui/player/MiniPlayer.kt:440` vs `:773` |
| **[RETIRADO D-002]** **Estilo de la barra de progreso** (4 valores) | DEFAULT / squiggly / wavy M3 / SLIM — cuatro implementaciones distintas del mismo control | `ui/player/Player.kt:2140`, `:2178`, `:2207`, `:2253` |
| **Modo Rendimiento** | Sustituye el carrusel héroe del Inicio y las tarjetas de mix diario por versiones compactas **sin pulsación larga (sin menú)**, y oculta secciones enteras | `ui/screens/HomeScreen.kt:1457`, `:1687`, `:1936` |
| **«Solo mi gusto» en el Inicio** (ON por defecto) | **Oculta** las secciones crudas de YouTube, «De la comunidad» y «Estado de ánimo y géneros» | `ui/screens/HomeScreen.kt:1611`, `:2265`, `:2400` |
| **Marcación rápida** (OFF por defecto) | Toda la sección de marcación rápida del Inicio, con su botón «aleatorio» y su paginación | `ui/screens/HomeScreen.kt:1247-1415` |
| **«Deslizar canción»** (OFF por defecto) | Los dos gestos de deslizar filas («Reproducir a continuación» / «Añadir a la cola») en TODAS las listas | `ui/component/Items.kt:1732-1742` |
| **`ShowCommentButton`** (OFF por defecto) | El botón de comentarios de la barra de la Cola y, con él, las 437 líneas de la hoja de comentarios | `ui/player/Queue.kt:413-426` |
| **[RETIRADO D-002]** **`ImmersiveCanvasOnRotate`** (OFF por defecto) | Los 3 controles del canvas inmersivo al girar el móvil | `ui/player/Player.kt:3121-3135` |
| **[RETIRADO D-002]** **`ShowCodecOnPlayer`** | El indicador de códec / bitrate / «Lossless» bajo la barra | `ui/player/Player.kt:2419-2445` |
| **`HidePlayerThumbnail`** | Sustituye la portada por un placeholder con el logo | `ui/player/Thumbnail.kt:786` |
| **`RotatingThumbnail`** | Portada giratoria con forma de trébol | `ui/player/Thumbnail.kt:774-780` |
| **`CanvasThumbnailAnimation`** | Portada animada (canvas de Apple/Tidal) | `ui/player/Thumbnail.kt:938` |
| **`SwipeThumbnail`** | El carrusel de portadas del reproductor y el deslizamiento del mini reproductor | `ui/player/Thumbnail.kt:525` · `ui/player/MiniPlayer.kt:328` |
| **[RETIRADO D-002]** **`EnableLyricsThumbnailPlayPause`** | La miniatura de 56 dp que reproduce/pausa en la cabecera de las letras | `ui/player/Player.kt:1633` |
| **[RETIRADO D-002]** **`hidePlayerSlider`** | La fila de volumen del diseño antiguo (⚠️ el nombre engaña, no es la barra de progreso) | `ui/player/Player.kt:2740` |
| **`EnableExportAsMp3`** (OFF por defecto) | Las 3 filas «Exportando / Exportado / Exportar» en 4 menús distintos | `SongMenu.kt:746-767` · `YouTubeSongMenu.kt:615-636` · `PlayerMenu.kt:637-657` · `OldPlayerMenu.kt:428-453` |
| **`ListenTogetherInTopBar`** (ON por defecto) | **La barra inferior tiene 3 o 4 pestañas.** Con ON, «Juntos» sale como icono del top bar | `MainActivity.kt:792-799`, `:1273-1284` |
| **`ForceSplitView`** | Fuerza el rail lateral y el panel «Sonando ahora» en cualquier tamaño de pantalla | `ui/utils/TvUi.kt:60-63` |
| **`ShowNowPlayingPanel`** (ON por defecto) / **`SidePanelOnLeft`** | Muestra/oculta y coloca el panel lateral de reproducción | `MainActivity.kt:879`, `:1540` |
| **Efecto Liquid Glass** (OFF por defecto) | Cambia el aspecto de 3 superficies. ⚠️ **El reproductor a pantalla completa NUNCA lo renderiza** aunque exista la opción (`ui/component/GlassEffect.kt:80-82`) | `ui/component/GlassEffect.kt:40-252` |
| **`AskTranslateLyricsOnOpen`** (OFF por defecto) | El diálogo «¿Traducir la letra?» | `ui/component/Lyrics.kt:643-666` |
| **[RETIRADO: el visualizador de espectro (`SpectrumVisualizer`) y su ajuste se borraron]** **`SpectrumVisualizerEnabled`** (sembrado ON) | ⚠️ Reserva espacio y **no dibuja nada** — ver la sección de placebos | `ui/player/Player.kt:2131` |

## 20.2 Por estado de sesión / cuenta

| Condición | Qué aparece o desaparece |
|---|---|
| **Sin sesión de YouTube** | Desaparecen: chip «Remoto» del Historial, «Sus listas de reproducción de YouTube» del Inicio, la pantalla Cuenta, «Sincronizar ahora» de las listas, «Sincronizar» de las auto-listas, los grupos «Preferences» de la hoja de cuenta. En Migración se **ocultan TODAS las fuentes** y solo queda «Iniciar sesión con Google» |
| **Con sesión** | Aparece el avatar en la barra superior en lugar del engranaje, y los dos interruptores de la hoja de cuenta |
| **Sin sesión de Spotify** | La pantalla de importación cambia de 7 filas a 2 |
| **Sin sesión de Tidal** | La pantalla de Tidal muestra el formulario de Client ID en vez de la lista de colecciones |
| **Sin sesión de Amazon Music** (fila 844) | La pantalla de Amazon Music muestra la tienda y «Iniciar sesión en Amazon Music» en vez de la lista; si Amazon rechaza la sesión guardada, se borra y vuelve a este estado con el aviso de sesión caducada |
| **Sin clave de API de IA** | Desaparece «Traducción de letras con IA» del menú de letras (`ui/menu/LyricsMenu.kt:447`) |

## 20.3 Por estado de Escuchar juntos — el caso más invasivo

Ser **invitado** de una sala degrada el reproductor entero. Un mockup nunca enseña este estado:

- Reproducir/pausar **se convierte en silenciar/activar sonido** (`ui/player/Player.kt:2536`). **[RETIRADO D-002]**
- Se deshabilitan anterior, siguiente y la barra de progreso (salvo las onduladas — ver errores).
- Se desactiva el deslizamiento de portadas y del mini reproductor.
- Desaparecen del menú: Iniciar radio, Aleatorio, Repetir.
- Desaparecen de los menús de elemento: Reproducir a continuación, Añadir a la cola, Reproducir, Aleatorio.
- La rejilla superior de `AlbumMenu` pasa **de 3 columnas a 1**; la de `PlayerMenu`, de 3 a 2.
- En la Cola se ocultan el asa de arrastre, el deslizar-para-eliminar y el menú ⋮ de cada fila.
- Aparece **«Re sincronizar»** en los dos menús del reproductor.
- Aparece **«Sugerir alojar»** en los menús de canción.
- La **velocidad de reproducción** se bloquea si estás en una sala (`ui/menu/PlayerMenu.kt:909-919`): se fija en 1,0× al entrar, el diálogo «Tempo y tono» lo explica en su lugar y al salir vuelve la que tenías (fila 744).
- Siendo **anfitrión** aparecen: solicitudes pendientes, sugerencias pendientes, el diálogo «Administrar usuario» (expulsar / bloquear / transferir) y los botones de copiar enlace y código.

## 20.4 Por contenido de la canción

| Condición | Qué aparece |
|---|---|
| **La canción tiene vídeo** | El conmutador vídeo/audio de la fila del título, y con él TRES maquetaciones más del reproductor (vídeo inmersivo en retrato, vídeo a pantalla completa en apaisado, y Picture-in-Picture) |
| **La canción tiene canvas** | Portada animada y, con el ajuste correspondiente, el canvas inmersivo al girar |
| **La canción tiene letra sincronizada** | El botón «Volver a sincronizar», el salto al tocar una línea, y el icono de sincronía en los resultados de búsqueda de letra |
| **La canción está descargada** | «Eliminar descarga» sustituye a «Descargar» en 8 menús distintos |
| **La canción se está descargando** | Aparece «Descargando» (que al pulsarlo cancela) |
| **La canción tiene más de un artista** | Aparece un diálogo de selección de artista en 5 menús |
| **Se resuelve el álbum** | Aparecen «Ver álbum» en los menús y el título del reproductor se vuelve pulsable |
| **Es un episodio de podcast** (id que empieza por `http`) | Aparece «Ir al podcast» en los dos menús del reproductor |
| **La canción es explícita** | Insignia «E» |
| **La canción es FLAC / AAC ≥320** | Insignias «LOSSLESS» / «320KBPS» |
| **Ya sonó en esta ronda del Aleatorio Mejorado** | Check «Ya reproducida en aleatorio» + fila atenuada al 50 % |
| **Hay error de reproducción** | Superposición «Reproducción fallida» + mensaje llano + «Reintentar» sobre la portada (con «Ver música sin conexión» o «Iniciar sesión» como botón principal cuando esa es la salida, P22A), y aviso en el mini reproductor |
| **Está sonando un fundido cruzado** | Chip parpadeante «Fundido cruzado» |

## 20.5 Por contexto de origen (el mismo menú cambia según de dónde se abra)

`SongMenu` es el ejemplo extremo: se abre desde 24 sitios y muestra **tres entradas distintas** que solo
existen en un origen concreto:

- **«Eliminar del historial»** — solo si se abrió desde el Historial (`ui/menu/SongMenu.kt:588`).
- **«Quitar de la lista de reproducción»** — solo desde una lista (`:607`).
- **«Eliminar de la caché»** — solo desde la lista de Caché (`:642`).
- **«Eliminar»** de la selección múltiple — solo desde una lista (`ui/menu/SelectionSongsMenu.kt:492`).

Lo mismo pasa con `PlayerMenu`, que oculta el deslizador de volumen, el Ecualizador y «Avanzado» según
desde dónde se abra (`isQueueTrigger`).

## 20.6 Por tipo de lista

| Condición | Qué cambia |
|---|---|
| **Lista propia y editable** | Aparecen «Editar», «Eliminar», el lápiz de la portada y el arrastre para reordenar. **Desaparece el corazón de guardar** (`ui/menu/PlaylistMenu.kt:421`) |
| **Lista ajena o suscrita** | Al revés: aparece el corazón, desaparecen Editar y Eliminar |
| **Lista sincronizada con YouTube** | Aparecen «Sincronizar ahora», «Iniciar radio» y las DOS opciones del diálogo de borrado («Eliminar también de YouTube» / «Solo eliminar de la app») |
| **Lista puramente local** | Es la única que ofrece **«Editar con IA»** (`ui/menu/PlaylistScreenMenus.kt:113-114`) |
| **La lista ya tiene portada personalizada** | El lápiz abre un menú (Elegir / Eliminar); si no la tiene, abre el selector de imágenes directamente |

## 20.7 Por dispositivo y compilación

| Condición | Qué cambia |
|---|---|
| **Compilación `gms`** | El botón Cast existe. En la compilación FOSS **es un stub vacío** (`app/src/gms/.../CastButton.kt` vs el stub) |
| **Compilación con `-Pnosub=true`** | La puerta de licencia entera se salta (`license/LicenseGate.kt:21-24`) |
| **Pantalla ancha / tablet / plegable abierto** | Aparecen el rail lateral, el panel «Sonando ahora» y el reproductor dividido con la cola en el panel izquierdo |
| **TV o coche** | Anillos de foco por todas partes, foco inicial en reproducir/pausar, los controles de vídeo **no se auto-ocultan**, y la pulsación larga en «Buscar» del rail abre Reconocer |
| **Modo TV** (Ajustes ▸ Apariencia ▸ «Tipo de aparato» = TV, o Android TV real en Automático; fila 895) | **Desde 2026-12-03:** barra de arriba al estilo de Spotify en Google TV (Inicio · Buscar · Novedades · Tu biblioteca · Juntos, chip de «lo que suena» —desde 2026-12-08 arriba a la derecha, justo antes de «Suscripción Pro»/el avatar, por orden del dueño; antes a la izquierda—, «Suscripción Pro» en demo y el avatar con el menú de Aura) y las pantallas de `ui/tv`, sin barra de abajo ni minirreproductor, reproductor a pantalla completa bajo la barra (nunca dividido; ver el anexo del modo TV). Antes: riel lateral con etiquetas y «Ajustes» en vez de la barra/cápsula, reproductor a pantalla completa (nunca dividido) y, además, todo lo de «TV o coche» de la fila anterior aunque el aparato tenga pantalla táctil |
| **Picture-in-Picture** | Vista limpia con solo título y artista, y 3 controles remotos |
| **Android 12+ y gama media/alta** | Es el único caso en que el efecto Liquid Glass es elegible |
| **Android 13+** | Petición de permiso de notificaciones al arrancar |
| **Fabricante «agresivo» sin exención de batería** | Nada automático desde 2026-11-23 (fila 677): la exención se pide solo desde Ajustes ▸ Contenido / Sincronizar dispositivos |
| **Dispositivo caliente (throttling térmico)** | Se apagan solos el canvas animado, el visualizador, el vídeo de fondo del artista y el modo vídeo en gama baja — **sin avisar al usuario** |
| **Sin conexión / modo sin conexión** | El Inicio se sustituye entero por la versión sin conexión; la búsqueda pierde la fuente online; aparece la superposición «Parece que no tienes conexión» |

## 20.8 Por primera ejecución

Aparecen una sola vez y son invisibles para siempre después: la puerta de Términos, la puerta de
licencia (6 pantallas), el diálogo de Bienvenida (que además **vuelve en cada actualización**), los
4 pasos de onboarding y la petición de notificaciones (el diálogo de fiabilidad en segundo plano se retiró el 2026-11-23, fila 677).

---

# 21. GESTOS — lo que ningún mockup puede enseñar

Esta es, con diferencia, la sección más peligrosa del rediseño. Un gesto no se ve en una captura de
pantalla, no aparece en una lista de botones y no se echa de menos hasta que un usuario que lo usaba a
diario descubre que ya no está. Todos los de abajo existen hoy y están verificados en el código.

## 21.1 Gestos del reproductor

| Gesto | Qué hace exactamente | archivo:línea | Condicional |
|---|---|---|---|
| **[RETIRADO D-002]** **Mantener pulsado el título** | Copia el título al portapapeles + Toast «Título copiado» | `ui/player/Player.kt:1932` | siempre |
| **[RETIRADO D-002]** **Mantener pulsado el artista** | Copia el nombre del artista + Toast «Artista copiado» | `ui/player/Player.kt:1964` | siempre |
| **Doble toque en el centro de la portada** (35–65 % del ancho) | Reproducir / pausar | `ui/player/Thumbnail.kt:735` | no como invitado de Escuchar juntos |
| **Doble toque en la mitad izquierda de la portada** | Retrocede 5 s. Con «segundos extra» activado y toques a menos de 1 s, se acumula: 5, 10, 15… + overlay «−N segundos hacia atrás» | `ui/player/Thumbnail.kt:757` | igual; se invierte en idiomas de derecha a izquierda |
| **Doble toque en la mitad derecha de la portada** | Avanza 5 s con el mismo multiplicador acumulativo | `ui/player/Thumbnail.kt:760` | igual |
| **Deslizar horizontal sobre el carrusel de portadas** | Cambia de canción con encaje (snap) | `ui/player/Thumbnail.kt:525-559` · salto `:363-371` · encaje `ui/player/ThumbnailSnapUtils.kt:16` | solo con «Deslizar miniatura» ON, reproductor expandido y sin ser invitado |
| **[RETIRADO D-002]** **Deslizar horizontal sobre la portada a pantalla completa** | Derecha = anterior, izquierda = siguiente (umbral 100 px) | `ui/player/Player.kt:3497` (retrato), `:3238`, `:3212` (apaisado) | **solo en modo pantalla completa** |
| **[RETIRADO D-002]** **Deslizar hacia ARRIBA en el cuerpo del reproductor** | Abre la hoja de la Cola arrastrando | `ui/player/Player.kt:3468-3488` | solo retrato sin vídeo, expandido, no pantalla completa y cola cerrada |
| **Deslizar hacia ABAJO en el reproductor** | Colapsa a mini reproductor. Si se pasa del umbral inferior, **descarta la hoja: para la reproducción, limpia la cola y el automix**. Desde la fila 733, «Cola cerrada · Deshacer» (6 s) devuelve la cola en pausa (no el automix; no con control remoto ni a un invitado de Escuchar juntos) | `ui/component/BottomSheet.kt:92-105` · efecto `ui/newui/AuraPlayer.kt` (`onDismiss`) · deshacer `playback/DismissedQueueUndo.kt` | siempre — **es una acción destructiva escondida en un gesto** |
| **[RETIRADO D-002]** **Atrás del sistema con el reproductor abierto** | Colapsa a mini reproductor (deliberadamente NO sale del modo vídeo) | `ui/component/BottomSheet.kt:114-116` · nota `ui/player/Player.kt:3311` | mientras no esté colapsado |
| **Deslizar horizontal sobre el MINI reproductor** | Cambia de canción, con animación de arrastre e icono direccional; umbral por velocidad (ajuste «Sensibilidad del deslizamiento», 0,73 por defecto) o por distancia | `ui/player/MiniPlayer.kt:328` (diseño nuevo), `:678` (legacy) | solo con «Deslizar miniatura» ON y sin ser invitado |
| **[RETIRADO D-002]** **Tocar el vídeo en retrato** | Alterna TODOS los controles y el título. **Sin auto-ocultado** | `ui/player/Player.kt:3316` | solo vídeo en retrato |
| **[RETIRADO D-002]** **Tocar el vídeo en apaisado** | Alterna la barra de controles; se auto-ocultan a los 3,5 s (**no en TV/coche**) | `ui/player/Player.kt:2968`, `:2985` | solo vídeo apaisado, sin PiP |
| **[RETIRADO D-002]** **Tocar el canvas en apaisado** | Alterna la barra de transporte; auto-ocultado a 3,5 s | `ui/player/Player.kt:3100` | solo con canvas inmersivo activado |
| **[RETIRADO D-002]** **Cualquier tecla del mando (TV/coche)** | Vuelve a mostrar los controles de vídeo o canvas | `ui/player/Player.kt:2964`, `:3096` | solo TV/coche |
| **Arrastrar o tocar las barras onduladas** | Tocar = salto directo; arrastrar = búsqueda continua (la onda se aplana al arrastrar) | `ui/component/SquigglySlider.kt:121`/`:129` · `ui/component/WavySlider.kt:86`/`:94` | según el estilo de barra elegido |
| **[RETIRADO D-002]** **Deslizar desde el borde con la barra de estado oculta** | Revela temporalmente las barras del sistema | `ui/player/Player.kt:967-969`, `:2930-2938` | pantalla completa con «ocultar barra de estado» ON |
| **[RETIRADO D-002]** **Foco inicial del mando al abrir el reproductor** | Enfoca reproducir/pausar (hasta 40 reintentos de 50 ms) | `ui/player/Player.kt:423-438` | solo TV/coche |

**No existen en el reproductor:** pinza/zoom, doble toque en el mini reproductor, ni arrastre vertical
para el volumen.

## 21.2 Gestos de la Cola

| Gesto | Qué hace exactamente | archivo:línea | Condicional |
|---|---|---|---|
| **Deslizar una fila (a cualquier lado)** | La quita de la cola + snackbar «Eliminado «X»…» con **Deshacer**, que la reinserta en su posición original | `ui/player/Queue.kt:1307-1344`, `:1470-1476`, snackbar `:1325-1329` | **bloqueado si la cola está bloqueada** o si eres invitado |
| **Arrastrar por el asa para reordenar** | Mueve la canción; si el aleatorio está encendido reescribe el orden barajado en lugar de la cola | `ui/player/Queue.kt:1399-1407`, estado `:734-754`, soltar `:756-778` | el asa se oculta con la cola bloqueada o siendo invitado |
| **Mantener pulsada una fila de la cola** | Entra en modo selección (con háptica) y marca esa fila | `ui/player/Queue.kt:1453-1461` | siempre |
| **Mantener pulsada una fila de «Relacionados»** | Abre el menú de la canción — ⚠️ **es la ÚNICA acción de esa fila: el toque simple no hace nada** | `ui/player/Queue.kt:1647-1663` (toque vacío en `:1646`) | siempre |
| **Atrás en modo selección** | Sale del modo selección | `ui/player/Queue.kt:280-282` | en selección |
| **Arrastrar la lista de la cola** | Colapsa o expande la hoja (scroll anidado) | `ui/player/Queue.kt:1200`, `:1223`, `:1247`, `:1284` | siempre |
| **Colapsar la hoja** | Vuelve automáticamente a la pestaña SIGUIENTE | `ui/player/Queue.kt:291-293` | siempre |

## 21.3 Gestos de las Letras

| Gesto | Qué hace exactamente | archivo:línea | Condicional |
|---|---|---|---|
| **Tocar una línea de letra** | Salta a ese momento de la canción y la centra con una animación de 1,5 s | `ui/component/Lyrics.kt:1274-1319` (estándar), `:1144-1174` (estilo echomusic), `:1225-1254` (estilo Metro) | solo con letra sincronizada, ajuste «tocar letra» ON, sin fundido en curso y sin ser invitado |
| **Mantener pulsada una línea** | Activa el modo selección de letras y la marca | `ui/component/Lyrics.kt:1321-1332` · `ui/component/EchoMusicLyrics.kt:183-187` · `ui/component/MetroLyrics.kt:193-197` | siempre |
| **Tocar más líneas en modo selección** | Añade o quita, **máximo 5**; al pasarse sale un toast | `ui/component/Lyrics.kt:742`, `:749` | en selección |
| **Desplazar la lista de letras con el dedo** | Desactiva el auto-scroll y aparece el botón **«Volver a sincronizar»** | `ui/component/Lyrics.kt:1022-1049`, botón `:2090` | con letra sincronizada |
| **Atrás en modo selección de letras** | Cancela la selección | `ui/component/Lyrics.kt:736-739` | en selección |
| *(efecto invisible)* **La pantalla no se apaga mientras las letras están visibles** | `FLAG_KEEP_SCREEN_ON` | `ui/component/Lyrics.kt:759-767` | siempre con letras |

## 21.4 Gestos de listas y pantallas de contenido

| Gesto | Qué hace exactamente | archivo:línea | Condicional |
|---|---|---|---|
| **Mantener pulsada una fila o tarjeta** | Abre el menú del elemento (canción, álbum, artista, lista). Es la vía alternativa al botón **⋯**, y en algunas pantallas la ÚNICA | ~40 sitios; p. ej. `ui/screens/HomeScreen.kt:1185`, `ui/component/Library.kt:79`, `ui/screens/search/OnlineSearchResult.kt:312` | casi todas las listas. Sin háptica en Explorar genérico y Búsqueda local |
| **Mantener pulsada una fila del historial local** | Entra en modo selección múltiple (no abre menú) | `ui/screens/HistoryScreen.kt:373-379` | fuera del modo selección |
| **Deslizar una fila de canción a la DERECHA** | «Reproducir a continuación» + toast | `ui/component/Items.kt:1732-1736` | **solo si el ajuste «Deslizar canción» está ON — por defecto está APAGADO** |
| **Deslizar una fila de canción a la IZQUIERDA** | «Añadir a la cola» + toast | `ui/component/Items.kt:1738-1742` | igual |
| **Deslizar una canción en una lista local** | La quita de la lista | `ui/screens/playlist/LocalPlaylistScreen.kt` (`SwipeToDismiss` + `ReorderableItem`) | según el ajuste y el bloqueo de la lista |
| **Arrastrar para reordenar una lista local** | Reordena las canciones de la lista | `ui/screens/playlist/LocalPlaylistScreen.kt` (`rememberReorderableLazyListState`) | solo listas editables |
| **Arrastrar para reordenar los proveedores de letras** | Cambia la prioridad de las fuentes de letra | `ui/component/DraggableLyricsProviderList.kt:90-99` | solo en Ajustes > Contenido |
| **Arrastrar la barra de desplazamiento rápido** | Salto rápido dentro de listas largas | `ui/component/DraggableScrollBarOverlay.kt` | listas largas |
| **Deslizar hacia abajo para actualizar** | Recarga la pantalla | Inicio `ui/screens/HomeScreen.kt:1049-1061` · Sugerencias `ui/screens/search/suggestions/TabNewsSuggestion.kt:99-113` · Registro de cambios `echomusic/changelog/changelogscreen.kt:278-282` | **solo en esas tres**; NO existe en Biblioteca, Explorar, Podcasts, Historial, Estadísticas, Cuenta ni Juntos |
| **Mantener pulsada la flecha «volver»** | Vuelve DIRECTAMENTE a la pantalla principal, saltándose toda la pila | `ui/component/IconButton.kt:64-96`; usado en ~12 pantallas | ⚠️ **gesto oculto, sin ninguna pista visual** |
| **Volver a tocar la pestaña ya seleccionada** | Hace *scroll* al principio de la pantalla en vez de navegar | `MainActivity.kt:1358-1362` (barra), `:1503-1507` (rail) | siempre |
| **Mantener pulsado «Buscar» en el rail lateral** | Abre Reconocer música | `ui/component/AppNavigation.kt:80-103` | ⚠️ **solo en el rail; la barra inferior del móvil NO tiene este gesto** |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** **Mantener pulsada una burbuja del chat** | Activa el modo responder (el toque simple no hace nada) | `ui/screens/CommentTogether.kt:249-252` | en el chat de la sala |
| **Atrás con un chip de mood activo en Inicio** | Desactiva el chip en vez de navegar | `ui/screens/HomeScreen.kt:700-704` | con chip activo |
| **Atrás con un filtro de Biblioteca activo** | Vuelve al filtro «Biblioteca» | `ui/screens/library/LibraryScreen.kt:70-72` | con filtro activo |
| **Atrás en cualquier modo selección** | Sale del modo selección | Cola, Álbum, Historial, listas, Letras — 10 pantallas | en selección |
| **Deslizar entre pestañas de la barra inferior** | ⚠️ **NO EXISTE.** El cambio de pestaña anima lateralmente pero solo responde al toque | `MainActivity.kt:1555-1618` | — |

## 21.5 Gestos de otras superficies

| Gesto | Qué hace exactamente | archivo:línea | Condicional |
|---|---|---|---|
| **Doble toque en la portada del Modo Ambiente** | Reproducir / pausar | `ui/screens/ambient/AmbientModeScreen.kt:136-151` | siempre |
| **Deslizar horizontal en el Modo Ambiente** | Más de 150 px: derecha = anterior, izquierda = siguiente | `ui/screens/ambient/AmbientModeScreen.kt:85-97` | siempre |
| **Deslizar vertical en el Modo Ambiente** | Sube o baja el volumen del sistema | `ui/screens/ambient/AmbientModeScreen.kt:103-113` | siempre |
| **Tocar y arrastrar la barra de volumen del selector de audio** | Fija el volumen del sistema | `echomusic/AudioDeviceBottomSheet.kt:698-718` | con la hoja abierta |
| **Arrastrar el asa de cualquier hoja / tocar fuera** | Cierra la hoja | `ui/component/BottomSheetMenu.kt:127-142`, `ui/component/BottomSheetPage.kt` | siempre |
| **Tocar cualquier dato en «Información de la canción»** | Lo copia al portapapeles | `ui/utils/ShowMediaInfo.kt:360-364` | siempre |
| **Flechas arriba/abajo del mando en los Términos** | Desplaza el documento 260 px sin mover el foco de los botones | `legal/TermsScreens.kt:133-146` | solo con mando |
| **Pellizco/zoom en el WebView de inicio de sesión** | Zoom de la página de Google | `ui/screens/LoginScreen.kt:229-231` | siempre |
| **Salir de la app con vídeo reproduciéndose** | Entra en Picture-in-Picture con 3 controles remotos | `MainActivity.kt:450-471`, `:492-513` | solo en modo vídeo reproduciendo |
| **Háptica global al pulsar y al arrastrar** | Vibración sutil al tocar en toda la app; el tic al arrastrar (cada 100 ms) solo con «Vibrar al desplazarte» ON, que desde la fila 806 viene APAGADO | `MainActivity.kt` (`pointerInput(globalHaptics, scrollHaptics)`) | ajuste «Háptica» ON (por defecto); el arrastre además necesita `ScrollHapticsKey` ON |
| **Anillo de foco del mando (TV/coche)** | Halo + anillo + escala 1,06 en el elemento enfocado | `ui/utils/TvUi.kt:142-256` | solo TV/coche o vista dividida forzada |
| **Anillo de foco en todas las pantallas Aura (fila 897)** | Las primitivas (`AuraIconButton`, `AuraRow`, `AuraMenuRow`, `AuraSwitch`, `AuraChip`, `AuraPlayButton`) y las tarjetas `AuraCoverCard`/`AuraPosterCard` dibujan el mismo anillo dentro de un `AuraTvFocusScope` (Novedades, Biblioteca, Buscar y resultados, Migrar, índice de Ajustes, menú del reproductor, toda hoja o diálogo flotante, Pedir música, Escuchar juntos); nunca dos anillos en el mismo control | `ui/utils/TvFocusExtras.kt` (`auraTvRing`, `AuraTvFocusScope`), `ui/newui/AuraPrimitives.kt`, `ui/newui/NewUiHosts.kt` | solo TV/coche o vista dividida forzada; en el móvil no cambia nada |
| **Hojas y diálogos flotantes con mando: toman el foco y no lo dejan salir** | Al abrirse, el foco pasa al primer control (en «Añadir música», a la lista de canciones: el campo de búsqueda sacaría el teclado); la cruceta no sale al contenido de debajo del velo; Atrás cierra; al cerrarse un diálogo abierto encima de otra hoja, el foco vuelve a la hoja que queda | `ui/utils/TvFocusExtras.kt` (`tvModalFocusGroup`), `ui/newui/AuraInWindowDialog.kt`, `ui/component/BottomSheetMenu.kt`, `ui/component/BottomSheetPage.kt` | solo TV/coche o vista dividida forzada |
| **→ del mando en una fila con ⋯ (o ✕) al final** | Pasa el foco al botón del final; con dos botones (✕ y ↖ en Buscar) → recorre los dos, ← pasa al anterior y solo desde el primero vuelve a la fila (en RTL, al revés) | `ui/utils/TvFocusExtras.kt` (`TvRowTrailingFocus`), `AuraRow` (`AuraPrimitives.kt`), `AuraGlassRow`/`AuraGlassVectorRow` (`AuraGlassSlab.kt`), filas de Pedir música | solo dentro de un ámbito de TV y en TV/coche |
| **Foco inicial del mando en Migrar** | Al entrar, el foco cae en la primera opción de la lista | `ui/newui/AuraMigrationScreen.kt` (`tvInitialFocus`) | solo TV/coche; 20 intentos de 50 ms como máximo, solo al entrar |

## 21.6 Gestos de Biblioteca, Artista, Álbum y Listas

| Gesto | Dónde | archivo:línea | Condicional |
|---|---|---|---|
| Pulsación larga → modo multiselección (con háptica) | Álbum, Lista local, Lista online, Auto-lista, En caché, Mi Top | AlbumScreen.kt:824-830 · LocalPlaylistScreen.kt:815-821 · OnlinePlaylistScreen.kt:358-364 · AutoPlaylistScreen.kt:464-470 · CachePlaylistScreen.kt:324-330 · TopPlaylistScreen.kt:380-386 | solo si `!inSelectMode` |
| Pulsación larga → menú contextual (canción) | Canciones (cuadrícula), Artista, Artista>canciones, Local, Biblioteca | LibrarySongsScreen.kt:456-465 · ArtistScreen.kt:831-840, :979-988 · ArtistSongsScreen.kt:171-180 · LocalSongScreen.kt:466-475 · LibraryMixScreen.kt:506-515 / :804-813 | siempre |
| Pulsación larga → menú contextual (artista / álbum / lista) | Biblioteca, Artistas, Álbumes, Listas, Álbumes favoritos, Artista, Álbum | Library.kt:77-85, :150-158, :248-286 · LibraryMixScreen.kt:448-453 / :594-603 / :762-767 / :859-868 · ArtistScreen.kt:881-890, :1033-1065 · ArtistItemsScreen.kt:279-307 · AlbumScreen.kt:860-869, :902-911 | siempre. SIN háptica en artistas/álbumes/listas de biblioteca (solo canciones vibran) |
| ~~Pulsación larga en la flecha atrás → volver al inicio (`backToMain`)~~ **ELIMINADO (0.6.145)** | Artista×5, Álbum, Lista local, Lista online, Auto-lista, En caché, Mi Top | ArtistScreen.kt:1227 · ArtistItemsScreen.kt:330 · ArtistSongsScreen.kt:200 · ArtistAlbumsScreen.kt:179 · ArtistAlbumsGridScreen.kt:70 · AlbumScreen.kt:993 · LocalPlaylistScreen.kt:941-945 · OnlinePlaylistScreen.kt:528-532 · AutoPlaylistScreen.kt:562-566 · CachePlaylistScreen.kt:410-414 · TopPlaylistScreen.kt:465-469 | **YA NO EXISTE.** Gesto oculto que reventaba la pila de navegación sin aviso; `backToMain()` borrado y `IconButton.onLongClick` pasa a opcional (`null`). Ver REGRESSION_REGISTRY fila 111 |
| Arrastrar para reordenar canciones (`ReorderableItem` + `draggableHandle`) | Lista local | LocalPlaylistScreen.kt:535-549 (estado), :681-684 (item), :777-787 (asa), :551-578 (persistencia DB + `YouTube.moveSongPlaylist`) | `sortType == CUSTOM && !locked && !inSelectMode && !isSearching && editable`; `headerItems = 2` (:530) |
| Deslizar para eliminar canción (`SwipeToDismissBox`, ambos sentidos) | Lista local | LocalPlaylistScreen.kt:712-730, :826-838 (borrado :687-709) | solo si `SwipeToRemoveSongKey` ON — **por defecto false** (:711) + `!locked` + `!inSelectMode` |
| Deslizar la fila: derecha = "Reproducir a continuación", izquierda = "Añadir a la cola" (umbral 300 px, con Toast) | Canciones, Local, Agregar música (biblioteca y sugeridas), las 4 listas | Items.kt:516-525 y :1709-1747; desde LibrarySongsScreen.kt:338, AddMusicSheet.kt:235, AddMusicComponents.kt:179 | solo si `SwipeToSongKey` ON — **por defecto false** (Items.kt:463). Desactivado explícitamente en resultados de búsqueda (AddMusicSheet.kt:158) y filas de carrusel (:339) |
| Tirar para refrescar (pull-to-refresh) — sincronización completa | Biblioteca (hub) | LibraryMixScreen.kt:286-296 | siempre en el hub |
| Tirar para refrescar | Auto-lista | AutoPlaylistScreen.kt:315-328 (gesto), :493-501 (indicador) | solo si `playlistType == LIKE \|\| UPLOADED` (:313). NO existe en Lista online, En caché, Mi Top, Novedades, Local ni Álbumes favoritos |
| Arrastre de la barra de desplazamiento rápida | Lista local, Auto-lista, En caché, Mi Top | LocalPlaylistScreen.kt:880-889 · AutoPlaylistScreen.kt:482-491 · CachePlaylistScreen.kt:342-351 · TopPlaylistScreen.kt:398-407 → DraggableScrollBarOverlay.kt:81-159 | > 15 ítems y lista desbordada; `headerItems = 2` |
| Ocultar/mostrar FAB al desplazar | Canciones, Artista>canciones | LibrarySongsScreen.kt:502/510 · ArtistSongsScreen.kt:210 → HideOnScrollFAB.kt:45/112/179 | siempre |
| Volver a tocar la pestaña Biblioteca → scroll al principio | Biblioteca y sus 4 sub-pantallas | LibraryMixScreen.kt:236-248 · LibrarySongsScreen.kt:133-145 · LibraryArtistsScreen.kt:165-177 · LibraryAlbumsScreen.kt:144-156 · LibraryPlaylistsScreen.kt:200-227 | siempre |
| Atrás del sistema → salir de búsqueda / de selección / volver al hub | LibraryScreen, Álbum, las 5 listas | LibraryScreen.kt:70-72 · AlbumScreen.kt:210-212 · LocalPlaylistScreen.kt:262-269 · OnlinePlaylistScreen.kt:246-253 · AutoPlaylistScreen.kt:197-204 · CachePlaylistScreen.kt:175-182 · TopPlaylistScreen.kt:173-180 | la búsqueda tiene prioridad sobre la selección |
| Cabecera con parallax / barra transparente→opaca | Artista, Álbum, Lista online, Lista local | ArtistScreen.kt:205-213, :367-376 · AlbumScreen.kt:266-288 · OnlinePlaylistScreen.kt:622-626, :240-244, :584-588 · LocalPlaylistScreen.kt:580-584 | umbral 100 px (Artista) / 150 px (Lista online); parallax desactivado en pantalla ancha |
| Barra grande colapsable (`exitUntilCollapsedScrollBehavior`) | Local | LocalSongScreen.kt:150, :276, :370 | siempre |
| Desplazamiento infinito (carga más al final) | Artista>lista de sección, Lista online | ArtistItemsScreen.kt:98-114, :225-233, :313-319 · OnlinePlaylistScreen.kt:387-396 | siempre |
| Carrusel horizontal con enganche por página (hasta 4 filas apiladas) | Agregar música > 3 carruseles | AddMusicSheet.kt:310-329 | siempre |
| Deslizar/arrastrar para cerrar la hoja | Agregar música, hoja de escaneo local | AddMusicSheet.kt:100-105 (`skipPartiallyExpanded = true`) · LocalSongScreen.kt:674-675, :147 | siempre |
| Recorte de imagen (UCrop: pellizcar/rotar) | Lista local > editar portada | LocalPlaylistScreen.kt:1088-1108 | tras elegir imagen |
| Toque en el texto de la descripción → expandir/contraer o abrir enlace | Artista, Álbum, las 4 listas | ExpandableText.kt:85-94 | solo si desborda 3 líneas |
| Foco D-pad (TV/coche) — interfaz Aura (fila 897) | todas: Inicio, Novedades, Biblioteca (centro, Canciones, Álbumes, Artistas, Listas, accesos, fijados), Buscar (explorar, tendencias, resultados, panel de detalle, búsqueda sin conexión), Ajustes (índice), Migrar ×4, álbum, artista, listas, auto-listas, estadísticas, letra, cola, reproductor, menú del reproductor, búsqueda rápida, hojas de descarga/compartir/dispositivos, Pedir música, Escuchar juntos | `tvFocusRestorer()` en cada lista/rejilla/carrusel y anillo (`tvFocusable` / `auraTvRing`) en cada control; guardián `TvRemoteFocusGuardTest` | solo en TV/coche o vista dividida forzada |
| Foco D-pad (TV/coche) | prácticamente todas | `tvFocusRestorer()` / `tvFocusable()` en LibraryMixScreen.kt:303/622, LibrarySongsScreen.kt:310/401, LibraryArtistsScreen.kt:226/283, LibraryAlbumsScreen.kt:204/262, LibraryPlaylistsScreen.kt:304/435, FavoriteAlbumsScreen.kt:85, LocalSongScreen.kt:382, ReleaseRadarScreen.kt:113, AddMusicSheet.kt:328, AlbumScreen.kt:528/586/667, LocalPlaylistScreen.kt:1414/1469/1576, SortHeader.kt:72/99/129 | solo en TV/coche |

NO existen en ningún fichero asignado: doble toque; pull-to-refresh en Novedades/Local/Álbumes favoritos/Lista online/En caché/Mi Top; arrastre de reordenación fuera de la Lista local; multiselección en Biblioteca (Canciones/Artistas/Álbumes/Listas), Local, Novedades, Álbumes favoritos ni Artista.

---


## 21.7 Gestos de Ajustes

| Gesto | Dónde | archivo:línea | Efecto |
|---|---|---|---|
| ~~**Pulsación larga en la flecha Atrás** = volver a la pantalla principal (`backToMain`)~~ **ELIMINADO (0.6.145)** | Casi todas las pantallas de ajustes | SettingsScreen.kt:371 · AppearanceSettings.kt:1996 · GlassEffectSettings.kt:515 · PlayerSettings.kt:1169 · ContentSettings.kt:1373 · PrivacySettings.kt:254 · PerformanceSettings.kt:259 · BackupAndRestore.kt:341 · AccountsScreen.kt:132 · AccountSettingsScreen.kt:79 · LastFMSettingsScreen.kt:737 · QobuzSettingsScreen.kt:57 · RomanizationSettings.kt:409 · LogsScreen.kt:89 · ListenTogetherSettings.kt:478 · IntegrationScreen.kt:47 · TermsScreens.kt:260 | **YA NO EXISTE.** Gesto oculto que reventaba la pila de navegación sin aviso; `backToMain()` borrado y `IconButton.onLongClick` pasa a opcional (`null`). Ver REGRESSION_REGISTRY fila 111 |
| **Arrastre para reordenar** proveedores de letras | Ajustes > Contenido > Prioridad de proveedores de letras (diálogo) | ContentSettings.kt:488 (`DraggableLyricsProviderList`), lista en 398-403 | cambia el orden de intento |
| **Arrastre de bandas sobre la curva del EQ paramétrico** | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1088 (`pointerInput` + `detectDragGestures`/`detectTapGestures`) | mueve la banda seleccionada |
| **Arrastre de los 10 sliders de banda del EQ gráfico** | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1366 (`EqBandSlider`) | ganancia por banda |
| **Arrastre del slider de preamplificación** | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:653 | −20…+9 dB (fila 790) |
| **Arrastre del slider Q** (paramétrico) | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:1224 | ancho de banda |
| **Scroll horizontal** de la fila de chips de preajuste | Ajustes > Sonido > Ecualizador | AxionEqScreen.kt:~728 (`horizontalScroll(presetScrollState)`) | navegación por preajustes |
| **Tap + arrastre** en el panel saturación/valor del selector de color | Diálogos de color (Liquid Glass) | ColorPicker.kt:335 y 343 | elige color |
| **Tap + arrastre** en la barra de tono | Diálogos de color | ColorPicker.kt:382 y 387 | elige tono |
| **Arrastre del slider de radio personalizado** | Ajustes > Apariencia > Radio de esquina | ThumbnailCornerRadiusSelector.kt:226 | radio en dp |
| **Arrastre de sliders en línea** (duración de transición, historial, límite de precarga) | Ajustes > Reproductor | PlayerSettings.kt:503, 565, 664 | valor continuo |
| **Arrastre de sliders en diálogo** (Liquid Glass: viveza, radio, altura y cantidad de lente, opacidad) | Ajustes > Apariencia > Liquid Glass | GlassEffectSettings.kt:394, 413, 432, 451, 471 | valor continuo |
| **Arrastre de sliders en diálogo** (tamaño y interlineado de letra, sensibilidad al deslizar) | Ajustes > Apariencia | AppearanceSettings.kt:1440-1500 (sensibilidad), 1622, 1628 | valor continuo |
| **Arrastre de sliders en diálogo** (scrobble: duración mínima, % de retraso, minutos) | Ajustes > Scrobbling | LastFMSettingsScreen.kt:~460, ~525, ~590 | valor continuo |
| **Retroceso del sistema (BackHandler)** | Ajustes (sub-pantalla Suscripción) / Copias de seguridad (sub-vista Import) | SettingsScreen.kt:75 · BackupAndRestore.kt:197 | vuelve a la vista anterior sin salir |
| **Scroll que revela el título** en la barra superior | Ajustes (raíz) | SettingsScreen.kt:357 | el título aparece al pasar de 100 px |

**No existe ninguna pulsación larga sobre una fila de preferencia** en todo el árbol de Ajustes: `Material3SettingsItem` no tiene parámetro `onLongClick`.

---


---

# 22. DIÁLOGOS Y HOJAS MODALES (apéndice)

Los diálogos del **reproductor** están en §3.8, §4.3, §5.1, §5.2, §7.1 y §8. Aquí se recogen los del resto de la app.

## 22.1 Diálogos y hojas de Biblioteca, Artista, Álbum y Listas

| Diálogo / hoja | Qué control lo abre | archivo:línea del control |
|---|---|---|
| Importar lista de reproducción desde un enlace de YouTube (`TextFieldDialog`) | Menú del FAB Importar → Importar desde un enlace de YouTube | LibraryScreen.kt:221-227 → diálogo :242-272 |
| Importar lista por link (Spotify) | Menú del FAB Importar → Importar desde Spotify | LibraryScreen.kt:214-220 → diálogo :275-312 |
| Toast «El enlace de la lista de reproducción no es válido» | Aceptar con URL inválida en cualquiera de los dos | LibraryScreen.kt:264-268 / :303-307 |
| `CreatePlaylistDialog` | FAB Crear lista de reproducción | LibraryScreen.kt:194 → :314-324 |
| `AiPlaylistDialog` ("Lista AI") | FAB pequeño Lista AI | LibraryScreen.kt:178 → :326-338 |
| `ArtistMenu` | ⋯ / pulsación larga en artista | Library.kt:38-45, :78-85 · LibraryMixScreen.kt:436-442, :448-453 |
| `AlbumMenu` | ⋯ / pulsación larga en álbum; Más opciones de la barra del Álbum | Library.kt:104-110, :151-157 · LibraryMixScreen.kt:570-585 · ArtistScreen.kt:881-890 · AlbumScreen.kt:1089-1109 |
| `PlaylistMenu` / `YouTubePlaylistMenu` | ⋯ / pulsación larga en lista de biblioteca | Library.kt:176-206, :251-281 · LibraryMixScreen.kt:482-497 |
| `SongMenu` | ⋯ / pulsación larga en canción local | LibrarySongsScreen.kt:349-364 · LocalSongScreen.kt:429-444 · ArtistScreen.kt:798-813 · ArtistSongsScreen.kt:145-160 · AlbumScreen.kt:784-799 · LocalPlaylistScreen.kt:758-775 · AutoPlaylistScreen.kt:426-441 · CachePlaylistScreen.kt:287-301 (`isFromCache=true`) · TopPlaylistScreen.kt:343-358 |
| `SelectionSongMenu` | ⋯ de la barra de selección | AlbumScreen.kt:1025-1043 · LocalPlaylistScreen.kt:967-988 · AutoPlaylistScreen.kt:589-605 · CachePlaylistScreen.kt:436-452 · TopPlaylistScreen.kt:492-508 |
| `YouTubeSongMenu` / `YouTubeAlbumMenu` / `YouTubeArtistMenu` / `YouTubePlaylistMenu` | ⋯ / pulsación larga en contenido online | ArtistScreen.kt:940-955, :1038-1062 · ArtistItemsScreen.kt:164-189, :283-304 · AlbumScreen.kt:862-868, :904-910 · OnlinePlaylistScreen.kt:374-380, :431-456, :1054-1064 |
| `YouTubeSelectionSongMenu` | ⋯ de la barra de selección (Lista online) | OnlinePlaylistScreen.kt:555-572 |
| `LocalPlaylistMenu` | ⋯ de la cabecera de la Lista local | LocalPlaylistScreen.kt:1492-1589 |
| `AutoPlaylistMenu` / `CachePlaylistMenu` / `TopPlaylistMenu` | ⋯ circular de la cabecera | AutoPlaylistScreen.kt:807-853 · CachePlaylistScreen.kt:639-667 · TopPlaylistScreen.kt:699-741 |
| `AddMusicSheet` ("Agregar música") | Botón Agregar música del pie de la Lista local — ÚNICO punto en todo el repo | LocalPlaylistScreen.kt:843-850 → render :873-878 |
| `AiModifyPlaylistDialog` ("Editar con IA") | Menú ⋯ de la Lista local → Editar con IA — ÚNICO punto en todo el repo | PlaylistScreenMenus.kt:110-127 → LocalPlaylistScreen.kt:612 → render :355-366 |
| `TextFieldDialog` renombrar lista | Menú ⋯ → Editar | LocalPlaylistScreen.kt:1501 → :315-345 |
| `DefaultDialog` confirmar quitar descarga | Menú ⋯ → Eliminar descarga | LocalPlaylistScreen.kt:1537 → :372-414 · AutoPlaylistScreen.kt:820-822 → :257-291 · TopPlaylistScreen.kt:707-709 → :218-252 |
| `DefaultDialog` confirmar eliminar lista (3 botones) | Menú ⋯ → Eliminar | LocalPlaylistScreen.kt:1534 → :419-528 |
| `ActionPromptDialog` aviso de portada | Lápiz sobre la portada SIN portada personalizada | LocalPlaylistScreen.kt:1285-1287 / :1349-1351 → :1182-1207 |
| `CustomThumbnailMenu` | Lápiz sobre la portada CON portada personalizada | LocalPlaylistScreen.kt:1251-1284 / :1315-1348 |
| Selector de imágenes (`PickVisualMedia`) → UCrop | "Aceptar" del aviso o "Elija de la biblioteca" | LocalPlaylistScreen.kt:1188-1190, :1256-1258 → :1075-1110 |
| `LocalSongScanSheet` (hoja de escaneo) | Icono Ajustes de la barra de Local | LocalSongScreen.kt:359-364 → :245-264 |
| Selector de carpetas del sistema (SAF `OpenDocumentTree`) | Añadir carpeta de la hoja | LocalSongScreen.kt:885-890 → lanzador :190-197 |
| Diálogo de permiso del sistema | Permitir de la hoja | LocalSongScreen.kt:926 → :256-262 |
| «Ya escuchaste parte de esta lista» / «Llevas %1$d de %2$d canciones reproducidas. ¿Continuar sin repetirlas, o empezar de cero?» / Continuar / Empezar de cero (destructiva: borra la memoria) | Botón/FAB Aleatorio | LibrarySongsScreen.kt:475-515 · ArtistScreen.kt:703-740 · ArtistSongsScreen.kt:213-239 · AlbumScreen.kt:624-680 · LocalPlaylistScreen.kt:1437-1489 · AutoPlaylistScreen.kt:710-736 · CachePlaylistScreen.kt:586-613 · TopPlaylistScreen.kt:606-633 → ShuffleMemoryPrompt.kt:62-100 (solo si `contextId != null && playedCount > 0`, :104) |
| Desplegable de orden / de periodo | Botón del `SortHeader` | SortHeader.kt:154-183 |
| Tooltip "Toggle sort order" (hardcoded) | Mantener/hover el botón de dirección | SortHeader.kt:86-89 |
| Selector del sistema Compartir | Compartir del Álbum / de la Lista online / del menú ⋯ | AlbumScreen.kt:1064-1087 · OnlinePlaylistScreen.kt:832-840 · PlaylistScreenMenus.kt:180-193 |
| Toast «Enlace copiado al portapapeles» | Icono de enlace del Artista | ArtistScreen.kt:1236-1243 |
| Toast «Actualizando…» / «Error desconocido» | Refrescar / Reproducir de Novedades | ReleaseRadarScreen.kt:90-94 / :190-195 |
| Toast «Vista previa no disponible por ahora» | Fallo de previsualización | SongPreviewController.kt:104-106 |
| Navegador externo | Enlace dentro de una descripción | ExpandableText.kt:86-89 |

---


## 22.2 Diálogos y hojas de Ajustes

| Diálogo / hoja | Se abre desde | archivo:línea |
|---|---|---|
| Selector enum de estilo de fondo del minirreproductor | Apariencia | AppearanceSettings.kt:1085 |
| Selector enum de estilo de fondo del reproductor | Apariencia | AppearanceSettings.kt:1172 |
| Selector de radio de esquina (`ThumbnailCornerRadiusModal`) | Apariencia | AppearanceSettings.kt:1231 → modal en 1507 |
| Selector enum de colores de botones del reproductor | Apariencia | AppearanceSettings.kt:1265 |
| Selector enum de estilo de la barra | Apariencia | AppearanceSettings.kt:1279 |
| Diálogo de sensibilidad al deslizar (slider) | Apariencia | AppearanceSettings.kt:1423 → 1440 |
| Selector enum de posición de la letra | Apariencia | AppearanceSettings.kt:1522 |
| Selector enum de estilo de animación de la letra | Apariencia | AppearanceSettings.kt:1536 |
| Diálogo de tamaño del texto de la letra (slider) | Apariencia | AppearanceSettings.kt:1622 |
| Diálogo de interlineado (slider) | Apariencia | AppearanceSettings.kt:1628 |
| Selector enum de pestaña predeterminada | Apariencia | AppearanceSettings.kt:1745 |
| Selector enum de chip de biblioteca | Apariencia | AppearanceSettings.kt:1759 |
| Selector enum de tamaño de celda | Apariencia | AppearanceSettings.kt:1837 |
| Selector de densidad + diálogo «Reinicio necesario» / «Reiniciar» | Apariencia | AppearanceSettings.kt:1850 |
| 5 diálogos de slider de Liquid Glass | Apariencia > Liquid Glass | GlassEffectSettings.kt:383, 402, 421, 440, 455 |
| `ColorPickerDialog` (tinte de superficie) | Apariencia > Liquid Glass | GlassEffectSettings.kt:476 |
| `ColorPickerDialog` (color del texto) | Apariencia > Liquid Glass | GlassEffectSettings.kt:493 |
| ~~`EnumDialog` de calidad de sonido~~ — ya no existe (selector quitado, §18.5) | Reproductor | — |
| ~~`EnumDialog` de calidad de descarga~~ — ya no existe (selector quitado, §18.5) | Reproductor | — |
| `EnumDialog` de curva de transición (9 curvas) | Reproductor | PlayerSettings.kt:359 |
| Diálogo «Función beta» del crossfade | Reproductor | PlayerSettings.kt:385 |
| ~~Diálogo «¿Activar Saavn (320 kbps)?» (hardcoded)~~ — ya no existe (sin selector de calidad) | Reproductor | — |
| ~~Diálogo «Activar audio sin pérdida» (advertencia)~~ — ya no existe (sin selector de calidad); sus dos entradas del buscador de Ajustes también se quitaron (fila 827) | Reproductor | — |
| Diálogo de configuración de proxy | Contenido | ContentSettings.kt:198 |
| Diálogo de idioma de contenido | Contenido | ContentSettings.kt:321 |
| Diálogo de país de contenido | Contenido | ContentSettings.kt:341 |
| Diálogo de idioma de la app (Android ≤ 12) | Contenido | ContentSettings.kt:361 |
| Diálogo de prioridad de proveedores (lista arrastrable) | Contenido | ContentSettings.kt:379 → lista en 488 |
| Diálogo de selecciones rápidas | Contenido | ContentSettings.kt:525 |
| Diálogo de longitud de Mi Top | Contenido | ContentSettings.kt:548 |
| Diálogo de versión IP | Contenido | ContentSettings.kt:586 |
| `PlaybackLogsDialog` | Contenido | ContentSettings.kt:606 |
| Hoja inferior de región de sugerencias | Contenido | ContentSettings.kt:614 |
| Diálogo «¿Está seguro?» de detección línea por línea | Contenido > Romanización | RomanizationSettings.kt:~370 |
| Diálogos de ayuda de proveedor y de modo de traducción | IA | AiSettings.kt:173 y 199 |
| `EnumDialog` ×4 (proveedor, formalidad, modo, idioma destino) | IA | AiSettings.kt:232, 258, 278, 318 |
| Diálogos de clave/URL/modelo (campo de texto) | IA | AiSettings.kt:494, 513, 546, 567 |
| Confirmaciones de borrado de historial (×2) | Privacidad | PrivacySettings.kt:177, 210 |
| Confirmaciones de borrado (descargas, caché de canciones, caché de imágenes) | Almacenamiento | StorageSettings.kt:367, 500, 561 |
| Diálogo «¡Espera!» de tamaño de caché | Almacenamiento | StorageSettings.kt:443 / 513 |
| Selector de carpeta SAF (exportación) | Almacenamiento | StorageSettings.kt:374 |
| Selectores SAF de copia/importación (×8) | Copias de seguridad | BackupAndRestore.kt:220, 233, 258-311 |
| Diálogos de cierre de sesión (YouTube / Spotify / Last.fm) | Cuentas | AccountsScreen.kt:~395, ~451, ~495 |
| Diálogo de acceso a Last.fm (usuario + contraseña) | Scrobbling | LastFMSettingsScreen.kt:~160 |
| 3 diálogos de slider de scrobbling | Scrobbling | LastFMSettingsScreen.kt:~460, ~525, ~590 |
| Diálogo de token de ListenBrainz | Scrobbling | LastFMSettingsScreen.kt:713 |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** Diálogo de aviso de Qobuz | Cuentas > Qobuz | QobuzSettingsScreen.kt:~300 |
| Diálogo de información de «Borrar actualizaciones descargadas» | Update | UpdateSettings.kt:200 |
| Diálogos de Escuchar juntos (nombre de usuario, crear sala, unirse, registros, ~~elegir servidor~~ **[RETIRADO B1, fila 818]**, usuarios bloqueados) | Escuchar juntos | ListenTogetherSettings.kt:172, 209, 260, 508, 583, 748 |
| Pantalla de suscripción en línea (no es diálogo, sustituye el contenido) | Ajustes raíz | SettingsScreen.kt:77 |

---


---

# 23. CONTROLES MUERTOS, PANTALLAS INALCANZABLES Y PLACEBOS

> El dueño ha prohibido expresamente los controles placebo. Esto es lo que se ha encontrado.
> **No se propone quitar nada** — solo se documenta, con el grado de certeza de cada hallazgo.

## 23.1 PLACEBOS — controles visibles que no hacen lo que dicen

| Qué | Dónde | Evidencia | Certeza |
|---|---|---|---|
| **[RETIRADO: el visualizador de espectro (`SpectrumVisualizer`) y su ajuste se borraron]** **Visualizador de espectro: no dibuja NADA.** El composable completo es `Box(modifier = modifier)`, un contenedor vacío. Reserva el espacio sobre la barra de progreso y no pinta un solo píxel. Además la preferencia se **siembra ENCENDIDA** en dispositivos que no son de gama baja | `ui/component/SpectrumVisualizer.kt:9-14` · uso `ui/player/Player.kt:2131` · siembra `App.kt:624-625` | El archivo entero son 14 líneas; el cuerpo es un `Box` sin hijos. Hoy **no hay ningún interruptor en Ajustes** para él (`ui/screens/settings/SoundSettings.kt:29` documenta que se quitaron los imports) | **Total** |
| **`applyAudioQuality` es una función vacía.** El selector de calidad de audio de la hoja de dispositivos llama a una función cuyo cuerpo no tiene nada | `echomusic/AudioDeviceBottomSheet.kt:912-914`, llamada en `:818` | Funciona igual porque el resolver lee la preferencia por su cuenta, pero la llamada es engañosa | **Total** |
| **Deslizador cableado que nunca se dibuja.** En la hoja de dispositivos se crea un `sliderState` completo, con callbacks y una animación viva, pero no existe ningún `Slider(` en el archivo | `echomusic/AudioDeviceBottomSheet.kt:632-668` | El volumen real lo mueven los gestos de `:698-718`. El estado y su animación se mantienen vivos para nada | **Total** |
| **Botones ▶ decorativos.** El play centrado sobre las tarjetas de canción y sobre las miniaturas locales **no tiene `onClick`**: parece un botón y no lo es (el toque lo captura la tarjeta entera) | `ui/component/Items.kt:1618-1643`, usos `:584`, `:1238`, `:1485-1508`, `:1510-1533` | Definiciones sin parámetro de clic | **Total** |
| **Contador de «me gusta» de los comentarios: no es un botón** | `ui/screens/CommentSheet.kt:286-301` | Es un `Row` informativo | **Total** |
| **Icono ▶ de los episodios de podcast: no es un botón** | `ui/screens/PodcastScreen.kt:257` | Icono decorativo dentro de la fila | **Total** |
| **«Solo descargas. Desactívalo en Ajustes…» no es pulsable** — el texto dirige a Ajustes pero no lleva a ninguna parte | `ui/screens/OfflineHome.kt:173` | Sin `clickable` | **Total** |
| **El código de sala de Escuchar juntos no se copia al tocarlo**, y los botones «Copiar» solo existen para el anfitrión: **un invitado no puede compartir el código** | `ui/screens/ListenTogetherScreen.kt:714-721`, botones tras `if (isHost)` en `:756` | Verificado | **Total** |
| **Filas de menú «Exportando» / «Exportado» con `onClick = {}`**: se dibujan como opciones pulsables y no responden | `ui/menu/SongMenu.kt:746`/`:756` · `ui/menu/YouTubeSongMenu.kt:615`/`:625` · `ui/menu/PlayerMenu.kt:637`/`:647` · `ui/menu/OldPlayerMenu.kt:428`/`:440` | Intencionalmente informativas, pero visualmente indistinguibles de una acción | **Total** |
| **Tocar una canción de «Relacionados» en la Cola no hace nada** (`onClick = {}`); solo funcionan los dos botones de acción y la pulsación larga | `ui/player/Queue.kt:1646` | Lambda vacía | **Total** |
| **Tocar el vídeo de fondo del artista no hace nada**, pero el `Box` es `clickable`: consume el toque y muestra ondas de pulsación | `ui/screens/artist/ArtistScreen.kt:387-391` · `artistvideo/.../ArtistVideo.kt:126` | Lambda vacía sobre un elemento clicable | **Total** |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** **Tocar una burbuja del chat no hace nada** (solo la pulsación larga responde) | `ui/screens/CommentTogether.kt:250` | Lambda vacía | **Total** |
| **Ramas vacías en Explorar genérico**: si el `browseId` devuelve canciones o vídeos, ni el toque ni la pulsación larga hacen nada | `ui/screens/BrowseScreen.kt:86-88`, `:116-118` | Bloques `{ }` literalmente vacíos | Alta en el código |
| **Auto-foco de la barra de búsqueda muerto**: se crea y se invoca un `focusRequester` que **nunca se aplica a ningún componente**; lanza excepción y se traga en un log | `ui/screens/search/SearchScreen.kt:137`, `:574-579` | Verificado | Alta |
| **La preferencia de «actualizaciones beta» no afecta a la comprobación**: se lee en Ajustes pero el comprobador siempre pide la última versión estable | lectura `ui/screens/settings/UpdateSettings.kt:71` · comprobador `echomusic/updater/echomusicupdater.kt:672-808` | La preferencia no aparece en el comprobador | Media-alta |

## 23.2 PANTALLAS INALCANZABLES — existen, compilan, se traducen, y no hay forma de llegar

| Pantalla | Dónde | Por qué es inalcanzable | Certeza |
|---|---|---|---|
| **Listas de éxitos** (`ChartsScreen`, 365 líneas, ~14 controles) | `ui/screens/ChartsScreen.kt:84` | Su ruta `charts_screen` está **des-registrada** con un comentario en `ui/screens/NavigationBuilder.kt:146`. Cero referencias en el repo | **Total** |
| **Álbumes recién lanzados** (`NewReleaseScreen`) | `ui/screens/NewReleaseScreen.kt` | La ruta `new_release` SÍ está registrada (`NavigationBuilder.kt:142`) pero **nadie la navega**. El Inicio pinta sus propias novedades en línea | **Total** |
| **Commits** (`CommitScreen`) | `echomusic/commitscreen/commitscreen.kt:86` | Ruta `settings/commits` registrada (`NavigationBuilder.kt:548`), cero llamadas. **Además apunta al repositorio upstream ajeno** (`EchoMusicApp/Echo-Music`, `:108`), no al del dueño | **Total** |
| **Escuchar juntos con barra superior** | ruta `listen_together_from_topbar`, `NavigationBuilder.kt:105` | Registrada, nadie navega; solo se compara como ruta actual en `MainActivity.kt:1046`. Su parámetro `showTopBar` **siempre llega apagado** | **Total** |
| **Ajustes de cuenta** (`AccountSettingsScreen`) | `ui/screens/settings/AccountSettingsScreen.kt` | Su ruta `settings/account` está des-registrada (`NavigationBuilder.kt:340`) | **Total** |
| **[RETIRADO: `integrations/IntegrationScreen.kt` borrado]** **Integraciones** (`IntegrationScreen`) | `ui/screens/settings/integrations/IntegrationScreen.kt` | Ruta des-registrada (`NavigationBuilder.kt:432`) y cuerpo vacío | **Total** |
| **Diálogo de canción compartida** | `MainActivity.kt:1694-1718` | El estado `sharedSong` **solo se asigna a `null`** (`:1053`, `:1697`, `:1712`); jamás recibe una canción | **Total** |
| **«Importar lista de reproducción»** (`ImportPlaylistDialog`) | `ui/menu/ImportPlaylistDialog.kt` | Su único punto de montaje (`ui/menu/YouTubePlaylistMenu.kt:265`) nunca pone su bandera a verdadero | **Total** |
| **Selector de dispositivo de audio desde el mini reproductor** | `ui/player/MiniPlayer.kt:252`, `:464-465` | La bandera solo se pone a `false`, nunca a `true`. **Solo se llega a la hoja desde la Cola en el diseño ANTIGUO** (`ui/player/Queue.kt:543`) | **Total** |
| **«Tempo y tono» desde el menú del reproductor** | `ui/menu/OldPlayerMenu.kt:212-214` | El diálogo está montado pero su bandera nunca se activa: **no hay entrada «Avanzado» en el menú del reproductor**. Solo se llega desde el menú de la Cola | **Total** |
| **«Seleccionar todo» del menú de lista online** | `ui/menu/YouTubePlaylistMenu.kt:631` | Depende de un parámetro `canSelect` que **ningún punto de llamada del repo pasa como verdadero** | **Total** |
| **Diálogo «Ya está en la lista de reproducción»** | `ui/menu/SongMenu.kt:248` · `AlbumMenu.kt:230` · `YouTubeAlbumMenu.kt:163` · `YouTubePlaylistMenu.kt:285` | Su bandera nunca se activa; la lógica de duplicados se movió al diálogo de añadir | **Total** |
| **Sub-diálogo «Duplicados» de la versión online** | `ui/menu/AddToPlaylistDialogOnline.kt:394-449` | La bandera solo se pone a `false`; además sus dos listas son constantes que nunca se rellenan | **Total** |
| **Rama de descarga de la lista de Caché** | `ui/menu/PlaylistScreenMenus.kt:407`, `:421` | La pantalla siempre pasa el estado «detenido», así que «Eliminar descarga» y «Descargando» no se muestran nunca ahí | **Total** |
| **Comentarios de YouTube** (`CommentSheet`, 437 líneas) | `ui/screens/CommentSheet.kt` | Su único acceso está tras una preferencia **apagada por defecto** (`ui/player/Queue.kt:299-302`). No es código muerto, pero de fábrica es invisible | **Total** |
| **Contador total de comentarios** | `ui/screens/CommentSheet.kt:74`, `:113-119` | El valor se inicializa a nulo y **nunca se asigna** | **Total** |

## 23.3 COMPOSABLES HUÉRFANOS — código de interfaz que nadie usa

Verificado con `grep` sobre todo `app/src`: la única aparición es su propia definición.

| Composable | Archivo:línea | Nota |
|---|---|---|
| **[RETIRADO: `ui/component/Preference.kt` borrado]** **`ui/component/Preference.kt` ENTERO** | `PreferenceEntry:46`, `ListPreference:105`, `EnumListPreference:159`, `SwitchPreference:181`, `EditTextPreference:217`, `SliderPreference:257`, `PreferenceGroupTitle:335` | El sistema de preferencias heredado de InnerTune. Lo sustituyó `Material3SettingsItem` / `Material3SettingsGroup`. **Ninguna pantalla de Ajustes lo usa** |
| **`ui/component/NewMenuComponents.kt` casi entero** | `NewMenuItem:127`, `NewMenuContainer:328`, `NewIconButton`, `NewActionButton`, `NewMenuSectionHeader`, `NewMenuContent` | De este archivo solo viven `NewActionGrid` y `NewAction` (la rejilla de botones grandes de los menús). Unas 200 de sus 340 líneas están muertas |
| **[RETIRADO: `ui/component/SearchBar.kt` borrado]** **`ui/component/SearchBar.kt` ENTERO** | `TopSearch:66` + su privada `SearchBarInputField:151` | La búsqueda real usa el `SearchBar` de Material 3. Incluye un manejador de «atrás» que nunca se ejecuta |
| **`AppNavigationBar`** | `ui/component/AppNavigation.kt:129-218` | La barra inferior real es `FloatingNavigationToolbar`. Arrastra consigo la preferencia `SlimNavBarKey`, que **no se lee en ningún sitio** |
| **`AutoResizeText`** | `ui/component/AutoResizeText.kt` | Sin referencias |
| **[RETIRADO D-002]** **`MoreActionsButton`** | `ui/player/Player.kt:3918` | Envoltorio de `PlayerMenu` sin puntos de llamada |
| **[RETIRADO D-002]** **`PlayerMoreMenuButton`** | `ui/player/Player.kt:3960` | Ídem |
| **`FavoriteButton`** | `ui/player/MiniPlayer.kt:949` | Sin referencias |
| **`DeviceSelector`** | `echomusic/AudioDeviceBottomSheet.kt:1226-1278` | ~53 líneas de selección por chips que nadie renderiza |
| **`ConnectionStatusCard`** | `ui/screens/ListenTogetherScreen.kt:565-684` | Tarjeta con 3 botones (Conectar / Desconectar / Reconectar); su parámetro `onReconnect` no tiene implementación en ninguna parte |

## 23.4 ESTADO Y VARIABLES MUERTAS (no se ven, pero indican funciones retiradas)

- `isPortrait` calculado y nunca usado en **12 archivos de menú** (`SongMenu.kt:362`, `YouTubeSongMenu.kt:275`, `AlbumMenu.kt:346`, `ArtistMenu.kt:123`, `YouTubeAlbumMenu.kt:272`, `YouTubeArtistMenu.kt:73`, `PlaylistMenu.kt:443`, `YouTubePlaylistMenu.kt:338`, `SelectionSongsMenu.kt:188`, `PlayerMenu.kt:320`, `QueueMenu.kt:250`, `LyricsMenu.kt:379`) — resto de un diseño responsive retirado.
- `showRomanizationDialog` / `showRomanization` declarados y nunca usados (`ui/menu/LyricsMenu.kt:360`, `:364`) — hubo un diálogo de romanización que desapareció.
- `isBluetoothConnected` calculado y nunca usado (`ui/player/MiniPlayer.kt:251`).
- `clipboardManager`, `currentFormat`, `selectedSongs`, `selectedItems` muertos o ensombrecidos en `ui/player/Queue.kt:193`, `:253`, `:255`, `:256`.
- `notAddedList` sin lector en `ui/menu/SelectionSongsMenu.kt:128` y `:555`.
- `onSelectionChange` de `SongListItem` que ningún llamante pasa (`ui/component/Items.kt:452`).
- En `MainActivity`: `onSearch` (`:825-839`), `query` (`:821`), `focusManager` (`:778`) y 7 imports de auto-actualización — restos de una barra de búsqueda global y de un comprobador automático de actualizaciones ya retirados.
- `LocalIsPlayerExpanded` **nunca se provee** (`MainActivity.kt:2076`), así que `SearchScreen.kt:139` siempre lee «falso».
- `snackbarHostState`, `bottomSheetPageState`, `allLocalItems`, `allYtItems`, `isMoodAndGenresLoading`, `foundInSettings`, `quickPicksSnapLayoutInfoProvider` sin usar en `ui/screens/HomeScreen.kt:579-1069`.
- `scrollBehavior` recibido y **nunca aplicado** en 4 pantallas (`BrowseScreen.kt:50`, `MoodAndGenresScreen.kt:49`, `NewReleaseScreen.kt:49`, `AccountScreen.kt:52`): sus cabeceras no colapsan al desplazar.
- FAB de **aleatorio** y FAB de **crear lista** de la barra flotante: el código está vivo pero `MainActivity.kt:1404-1406` deliberadamente no pasa sus manejadores, así que no se renderizan nunca.

## 23.5 ERRORES REALES ENCONTRADOS DE PASO

No son parte del inventario, pero salieron al leer el código y el dueño querría saberlos.

| Qué pasa | Dónde | Efecto visible |
|---|---|---|
| Se pasa el **ID numérico del recurso** convertido a texto como motivo de expulsión | `ui/menu/PlayerMenu.kt:1167` · `ui/screens/ListenTogetherScreen.kt:231` | El usuario bloqueado ve un número tipo `2131886712` en vez de «Usuario bloqueado por el anfitrión» |
| `connected_users` se llama con un argumento pero el texto no tiene marcador | `ui/menu/PlayerMenu.kt:1548` | Nunca se ve el número de usuarios conectados |
| `max_selection_limit` idem | `ui/component/Lyrics.kt:749` | El aviso no dice cuántas líneas son el máximo |
| El diálogo de borrar una entrada del historial de reconocimiento usa el texto de **borrar una lista de reproducción** | `ui/screens/recognition/RecognitionHistoryScreen.kt:179` | «¿Confirma que quiere eliminar la lista de reproducción «…»?» al borrar un reconocimiento |
| El nombre de cola en la selección múltiple está en inglés y a mano: `"Selection"` | `ui/menu/SelectionSongsMenu.kt:215`, `:236`, `:296`, `:690`, `:711` | El usuario ve «Selection» como título de la cola |
| El texto de confirmación de borrar descargas de una selección inserta el literal `"selection"` | `ui/menu/SelectionSongsMenu.kt:154`, `:606` · `YouTubeSelectionSongMenu.kt:174` | «…de la lista de reproducción «selection»…» |
| `allInLibrary` se calcula con `remember {}` sin claves | `ui/menu/SelectionSongsMenu.kt:85` | El texto «Añadir/Quitar de la biblioteca» no se actualiza tras pulsarlo |
| «Me gusta a todo» nunca cambia a «No me gusta a todo» en el menú de la Cola (el icono sí cambia) | `ui/menu/SelectionSongsMenu.kt:781`, `:787` | Incoherente con los otros dos menús de selección |
| **[RETIRADO D-002]** Las barras onduladas **no reciben** `enabled = !esInvitado`, a diferencia de las otras dos | `ui/player/Player.kt:2178`, `:2207` vs `:2162`, `:2275` | Un invitado de Escuchar juntos SÍ puede mover la posición con el estilo ondulado |
| **[RETIRADO D-002]** `hidePlayerSlider` («ocultar la barra del reproductor») en realidad oculta la **fila de volumen**, no la barra de progreso | `ui/player/Player.kt:303`, `:2740` | ⚠️ Si el rediseño interpreta el nombre literalmente, romperá el ajuste |
| Cifras de reproducciones **fabricadas** en la pestaña Sugerencias (`2.500.000 / (rank+2)` y `15.000.000 / (rank+8)`) | `ui/screens/search/suggestions/TabNewsSuggestion.kt:323-327`, `:403-407` | Se muestran «X.XM plays» que no vienen de ninguna fuente real |
| La marca **«echo-music»** aparece en el pie de Sugerencias | `ui/screens/search/suggestions/TabNewsSuggestion.kt:244` | Contradice la regla de marca «solo Aura» |
| Dos `println` de depuración en producción | `ui/player/Thumbnail.kt:830`, `:926` | Ruido en el log |
| Tres acciones destructivas de Escuchar juntos (expulsar, bloquear, transferir propiedad) **sin diálogo de confirmación** | `ui/screens/ListenTogetherScreen.kt:1425`, `:1460`, `:1494` | Un toque accidental cede la sala o expulsa a alguien |

## 23.6 TEXTO QUE HOY SE VE EN INGLÉS DENTRO DE LA APP EN ESPAÑOL

Los **1.598 strings de recursos están traducidos al 100 %**. El problema es el texto escrito a mano en
Kotlin, que no pasa por el sistema de traducción.

| Dónde | Texto |
|---|---|
| Pantalla de actualizaciones ENTERA | `app/src/main/res/values/updater_strings.xml` (77 cadenas) **no tiene versión en español**: «Check for update», «Later», «Update», «Install», «Current version», «Released on», «Size», «Can't check for updates», «Download Failed» |
| Reproductor | «Cast» / «Stop casting» (`gms/.../CastButton.kt:138`, `:206`), «Casting» (`MiniPlayer.kt:429`), «Hosting Listen Together» / «Listening Together» (`Thumbnail.kt:610`). ~~Mensajes de error de edad y de servidor (`PlaybackError.kt:61`, `:63`)~~ — resuelto en P22A (fila 732): la tarjeta de error lee sus textos de `playback_error_strings.xml` (es/en) |
| Letras | ~~«Lyrics from <proveedor>» (`Lyrics.kt:1061`)~~ — resuelto en P22C (fila 734): `lyrics_from_provider` |
| Información de la canción | ~~«<etiqueta> copied» (`ShowMediaInfo.kt:363`)~~ — resuelto en P22C (fila 734): `label_copied` |
| Desfase de la letra | ~~«Reset», «Decrease», «Increase» (`ShowOffsetDialog.kt:180`, `:200`, `:225`)~~ — resuelto en P22C (fila 734) |
| Tono de llamada | ~~«Trim Ringtone», «Select the part of…», «Selected duration…», «Play Preview», «Setting Ringtone…», «Success!», «Failed», «Open Settings», «Close» (`RingtoneTrimmerDialog.kt:94-178`, `RingtoneProgressDialog.kt:36-83`)~~ y los mensajes de progreso/error de `RingtoneHelper` — resuelto en P22C (fila 734) |
| Escuchar juntos | «How it Works» + 3 pasos (`ListenTogetherScreen.kt:444-464`), «Listen Together Link», «Room Code» (`PlayerMenu.kt:1498`, `:1517`), motivos «Removed by host» / «Rejected by host» que viajan al servidor (`:222`, `:326`, `:337`) |
| **[RETIRADO: chat de sala borrado (`CommentTogether.kt`, ruta `listen_together/chat`)]** Chat de la sala | «Room: {código}», «No messages yet», «Start the conversation!» (`CommentTogether.kt:81`, `:401`, `:407`) |
| Comentarios | «Replies», «Back», «N Replies» (`CommentSheet.kt:317`, `:374`, `:378`) |
| Historial de reconocimiento | ~~«No recognition history», «No results for …» (`RecognitionHistoryScreen.kt:281`, `:305`)~~ y los grupos «Today / Yesterday / This Week» — resuelto en P22C (fila 734) |
| Modo Ambiente | ~~«Album Art» (`AmbientModeScreen.kt:138`)~~ — resuelto en P22C (fila 734): `album_art` |
| Región de sugerencias | «Choose Suggestions Region», «System», «Countries & Regions», «Search», «Selected» (`SuggestionRegionSheet.kt:52`, `:90`, `:119`, `:69`, `:198`) |
| Sugerencias | «Apple Music Top 100», «Trending Artists», «Trending Music Videos», «More», «Previous», «Next», «No suggestions available at the moment.», «Data from Apple Music» (`TabNewsSuggestion.kt`) |
| Selector de dispositivo de audio | «Connected» / «Available», «Volume level», «Bluetooth Device», «USB Audio», «Wired Headphones», «External Speaker», «Phone Speaker», «Failed to load devices: …» (`AudioDeviceBottomSheet.kt:1180`, `:1210`, `:969`, `:989`, `:1075-1084`, `:1040`) |
| Importación CSV | «Preview» (`CsvColumnMappingDialog.kt:86`) |
| Selector de esquinas de portada | «Custom», «Value», «Or adjust Radius» (`ThumbnailCornerRadiusSelector.kt:159`, `:189`, `:209`) |
| Fila de canción | «LOSSLESS», «320KBPS» (`Items.kt:405`, `:419`) |
| Hoja de cuenta | «Close», grupo «Preferences» (`SettingDialoge.kt:98`, `:129`) |
| Acerca de | «DEBUG» (`AboutScreen.kt:410`) |

**Además hay ~90 etiquetas escritas a mano EN ESPAÑOL** (chips del reproductor «Agregar / Compartir /
Descargar / Mix / Audio / Más», todo el onboarding, todo `WelcomeDialog`, toda la puerta de licencia,
todo `PodcastScreen`, todo `SettingDialoge`, «Sonido» del menú del reproductor, «Exportar playlist» /
«Exportar CSV», «Menos de esto», «Reconectar», el diálogo «¿Traducir la letra?»…). Funcionan hoy, pero
**no son traducibles**: si algún día se añade otro idioma, se quedarán en español.

## 23.7 Hallazgos en Biblioteca, Artista, Álbum y Listas

### 8.1 Verificado directamente (grep/lectura propios)

| Hallazgo | archivo:línea | Por qué | Certeza |
|---|---|---|---|
| FAB de alternar local↔online del Artista: `visible = false` literal | ArtistScreen.kt:1084-1092 | `HideOnScrollFAB` hace `visible && isScrollingUp` (HideOnScrollFAB.kt:45) → nunca se dibuja. Comentario :1082 dice que se quitó a petición del usuario | Total |
| Todo el FAB "Play All" del Artista tras `if (false && canPlayAll)`; cD "Play All" hardcoded | ArtistScreen.kt:1103-1211 (guard :1103; cD :1195 y :1205) | Bloque inalcanzable; `canPlayAll` (:1095) y `showLocalFab` (:1079) solo se usan dentro | Total |
| La rama de vista LISTA de `LibraryPlaylistsScreen` es inalcanzable | LibraryPlaylistsScreen.kt:299-425 (lectura :110) | `PlaylistViewTypeKey` solo aparece 3 veces en `app/src` (definición, import, lectura) — nadie lo escribe; `viewType` nunca se asigna. Única pantalla de biblioteca sin `LibraryViewToggle` | Total |
| `LocalSongBadge` nunca se llama | LocalSongScreen.kt:487-515 | grep en `app/src`: solo la definición; es `private` | Total |
| `MetadataChip` nunca se llama | LocalPlaylistScreen.kt:1639-1668 | grep en `app/src`: solo la definición; es `private` | Total |
| La vista lista/cuadrícula del hub Biblioteca solo se cambia desde la pestaña Álbumes | LibraryMixScreen.kt:118 y LibraryAlbumsScreen.kt:90 comparten `AlbumViewTypeKey` | grep de `AlbumViewTypeKey`: 5 coincidencias; la única escritura es el toggle de LibraryAlbumsScreen.kt:189-192 | Total |
| `onLongClick = {}` vacío en las tarjetas de `ArtistAlbumsGridScreen` | ArtistAlbumsGridScreen.kt:116 | Consume la pulsación larga y no abre menú, a diferencia de las demás cuadrículas de artista | Total |
| `onClick = { }` del vídeo de fondo del Artista | ArtistScreen.kt:390 | `ArtistVideo` envuelve todo en `.clickable`; el hero entero es clicable y no hace nada | Total |
| `onClick = { }` del asa de arrastre — **NO es un bug** | LocalPlaylistScreen.kt:779 | El gesto lo maneja `Modifier.draggableHandle()` (:780). Un rediseño que sustituya el `IconButton` DEBE conservar `draggableHandle` | Total |
| `IconButton(onClick = {}, enabled = false)` en `AddOrAddedButton` — **NO es un bug** | AddMusicComponents.kt:101 | Estado "ya añadida" deliberadamente inerte con check y cD "Listo". Puede convertirse en un `Icon` sin botón | Total |
| `NavigationTitle.onPlayAllClick` ("Reproducir todo") sin llamantes en estos ficheros | NavigationTitle.kt:79-95 | Ninguna de las 7 invocaciones (ArtistScreen.kt:773/849/902, AlbumScreen.kt:752/838/880, OnlinePlaylistScreen.kt:401) pasa `onPlayAllClick` | Alta |
| `HideOnScrollFAB.onRecognitionClick` y `onAiPlaylistClick` sin llamantes en estos ficheros | HideOnScrollFAB.kt:61-87 (y :128-154, :195-220) | Las 3 invocaciones (LibrarySongsScreen.kt:502/510, ArtistSongsScreen.kt:210) pasan solo `icon` y `onClick` | Alta |

### 8.2 Reportado por los trabajadores (con evidencia)

| Hallazgo | archivo:línea | Certeza |
|---|---|---|
| Estados vacíos literalmente vacíos en `LibraryPlaylistsScreen` (`item { }` sin cuerpo): sin listas propias o sin resultados de búsqueda NO se muestra nada | LibraryPlaylistsScreen.kt:406-408, :541-543 | Total |
| Duplicado muerto de las 6 tarjetas de auto-listas dentro de la rama lista | LibraryPlaylistsScreen.kt:333-388 | Total |
| 5 objetos `Playlist` construidos con `UUID.randomUUID()` en cada recomposición y nunca usados | LibraryMixScreen.kt:129-177 · LibraryPlaylistsScreen.kt:140-188 | Total |
| Rama `is Artist ->` inalcanzable (la lista iterada es `nonArtistItems`) | LibraryMixScreen.kt:521-562, :819-843 (filtro :230) | Total |
| `AlbumScreen` calcula `downloadState` y no lo lee nunca; no tiene botón de descarga propio | AlbumScreen.kt:222-245 | Total |
| `transparentAppBar` calculado y nunca usado en `AlbumScreen` (la barra es siempre transparente) | AlbumScreen.kt:253-257 vs :1114 | Total |
| `scrollBehavior` recibido y nunca conectado a ningún `TopAppBar` | ArtistScreen.kt:158 · ArtistItemsScreen.kt:80 · ArtistSongsScreen.kt:65 · AlbumScreen.kt:147 · LocalPlaylistScreen.kt:180 · OnlinePlaylistScreen.kt:156 · AutoPlaylistScreen.kt:130 · CachePlaylistScreen.kt:116 · TopPlaylistScreen.kt:116 | Total |
| Modo multiselección de `ArtistAlbumsScreen` completo pero inalcanzable (`inSelectMode` nunca se pone a true) | ArtistAlbumsScreen.kt:90-103 | Total |
| `SnackbarHost` montado sin ningún emisor | ArtistScreen.kt:1214-1219 · ArtistAlbumsScreen.kt:190-195 · OnlinePlaylistScreen.kt:591-594 | Total |
| `onStartSearch` de `LocalPlaylistHeader` declarado y nunca invocado (la cabecera no tiene botón de búsqueda) | LocalPlaylistScreen.kt:1020, pasado :616 | Total |
| `playlistLength` y `downloadState` duplicados y muertos en el cuerpo de `LocalPlaylistScreen`; el `collect` de :294-308 corre sin lector | LocalPlaylistScreen.kt:196-199, :271-309 | Total |
| `hideExplicit` declarado y no usado (el filtrado lo hace el ViewModel) | AutoPlaylistScreen.kt:163 · CachePlaylistScreen.kt:138 | Total |
| `mutableSongs` escrito y nunca leído | AutoPlaylistScreen.kt:148-151, :230-234 · TopPlaylistScreen.kt:129, :193-197 | Total |
| `CachePlaylistScreen` pasa `downloadState = STATE_STOPPED` fijo: "Descargando" y "Eliminar descarga" son inalcanzables ahí y el ítem siempre dice "Descargar" | CachePlaylistScreen.kt:643 | Total |
| Enhanced Shuffle incompleto: Álbum, En caché y Mi Top tienen memoria pero NO pintan la marca "ya reproducida" ni el chip | AlbumScreen.kt:770-776 · CachePlaylistScreen.kt:274-279 · TopPlaylistScreen.kt:329-335 (vs AutoPlaylistScreen.kt:417, :888-896) | Total |
| `gridItemSize` leído pero ignorado (las columnas se calculan con `maxWidth / 152.dp`) | ArtistAlbumsScreen.kt:88, :112 · ArtistItemsScreen.kt:92, :238 | Total |
| `haptic` declarado y nunca usado → la pulsación larga en artistas/álbumes/listas de biblioteca no vibra; en canciones sí | LibraryArtistsScreen.kt:87 · LibraryAlbumsScreen.kt:84 · LibraryPlaylistsScreen.kt:106 | Total |
| Estado vacío de Álbumes usa `albums.isEmpty()` pero pinta `filteredAlbums…`: con `HideExplicitKey` ON y todo explícito la pantalla queda en blanco sin mensaje | LibraryAlbumsScreen.kt:221/281 vs :231-235/291-295 | Alta |
| Filas de Novedades con `playId` en blanco: parecen tocables y no hacen nada, y no tienen botón ▶ | ReleaseRadarScreen.kt:132 vs :137, :176 | Total |
| Novedades no tiene pull-to-refresh pese a lo prometido en el plan (`docs/superpowers/plans/2026-06-15-echo-7-features.md:616`) | ReleaseRadarScreen.kt (fichero completo) | Total |
| `ArtistAlbumsGridScreen` usa un `object` global mutable (`ArtistSectionBuffer`) como transporte: no sobrevive a la muerte del proceso → título y cuadrícula vacíos al restaurar | ArtistAlbumsGridScreen.kt:47-50, escrito en ArtistScreen.kt:914-915 | Alta (no probado en dispositivo) |
| Parámetros `initialTextFieldValue` / `allowSyncing` de `LibraryPlaylistsScreen` nunca usados; `isLoggedIn` calculado y nunca usado | LibraryPlaylistsScreen.kt:102-103, :204-207 | Alta |
| Cabecera "Listas de reproducción" del hub encabeza una sección que contiene listas Y álbumes | LibraryMixScreen.kt:464/779 (filtro :230) | Total |
| Entradas duplicadas del hub: "Local" es chip y botón; "Álbumes favoritos" duplica el filtro *Me gusta* de Álbumes | LibraryScreen.kt:83 vs LibraryMixScreen.kt:407/729; LibraryMixScreen.kt:386/708 | Alta — NO borrar sin decisión explícita: hoy son rutas reales |

### 8.3 Textos sin traducir / hardcoded que el usuario ve

| Texto | archivo:línea |
|---|---|
| "Toggle sort order", "Descending"/"Ascending", "Show sort options", "Expanded"/"Collapsed" (inglés) | SortHeader.kt:85, :101, :131-132 |
| "Lock playlist" / "Unlock playlist" (inglés) | LocalPlaylistScreen.kt:647 |
| "Playlists" como cabecera de sección (inglés) | LibraryPlaylistsScreen.kt:397, :532 |
| "Play All" (inglés, cD del FAB muerto) | ArtistScreen.kt:1195, :1205 |
| "Explicit" (inglés, cD) | OnlinePlaylistScreen.kt:874 |
| "Unknown" (inglés, nombre de artista sin datos) | ArtistScreen.kt:452-460 |
| "N Tracks", "Xh Ym" concatenados en inglés dentro de un texto en español | AlbumScreen.kt:358, :363, :365 |
| "Cache Songs" (inglés, título de la cola del reproductor) | CachePlaylistScreen.kt:316 |
| Descripciones de "Acerca de" generadas en inglés | AlbumScreen.kt:688-692 · LocalPlaylistScreen.kt:1608-1614 · AutoPlaylistScreen.kt:900-905 · CachePlaylistScreen.kt:688-694 · TopPlaylistScreen.kt:789 |
| "Aleatorio mejorado · X/Y reproducidas" (español hardcoded, no en `values-es`) | EnhancedShuffleIndicator.kt:79 |
| "Ya reproducida en aleatorio" (español hardcoded, cD) | Items.kt:498 |
| "Traer los últimos cambios de tu cuenta de Google" (español hardcoded) | PlaylistScreenMenus.kt:281 |
| "Sincronizando con tu cuenta de Google…" (español hardcoded, Toast) | AutoPlaylistScreen.kt:361-365 |
| `− Título — Artista` / `+ Título — Artistas` (formato hardcoded) | AiModifyPlaylistDialog.kt:219, :233 |
| "Artista · Año" (formato hardcoded) | ReleaseRadarScreen.kt:162 |

### 8.4 Accesibilidad: controles sin etiqueta

- `contentDescription = null` en prácticamente todos los ⋯; todas las flechas atrás (FavoriteAlbumsScreen.kt:68, LocalSongScreen.kt:348, ReleaseRadarScreen.kt:83 y las 11 pantallas con `backToMain`); los dos iconos de `LibraryViewToggle` (LibraryViewToggle.kt:56); el FAB principal de `HideOnScrollFAB` (:95/:162/:229); el ✕ de los chips de carpeta (LocalSongScreen.kt:1153).
- `contentDescription = ""` (cadena vacía) en los tres chips de cierre de sección: LibrarySongsScreen.kt:201, LibraryArtistsScreen.kt:113, LibraryAlbumsScreen.kt:112.

### 8.5 Fuera de alcance (riesgo de pérdida silenciosa)

Los ficheros `ui/menu/*.kt` no formaban parte del encargo. Aquí solo se inventarían `LocalPlaylistMenu`, `AutoPlaylistMenu`, `TopPlaylistMenu`, `CachePlaylistMenu` y `CustomThumbnailMenu` porque se cablean literalmente dentro de estas pantallas. **NO están inventariados**: `SongMenu`, `AlbumMenu`, `ArtistMenu`, `PlaylistMenu`, `SelectionSongMenu`, `YouTube*Menu`, `AddToPlaylistDialog`, `CreatePlaylistDialog`, `AiPlaylistDialog` — decenas de acciones. Tampoco `ui/component/Items.kt` (filas/tarjetas reales: icono "en biblioteca", ♥, insignias LOSSLESS/320KBPS, tamaño de fichero, ▶ superpuesto, `SwipeToSongBox`).

## 23.8 Hallazgos en Ajustes

## A. Código muerto confirmado (certeza ALTA)

| Qué | Dónde | Evidencia |
|---|---|---|
| **[RETIRADO: `ui/component/Preference.kt` borrado]** **`ui/component/Preference.kt` entero — 7 composables sin un solo invocador** | Preference.kt:46, 105, 166, 181, 217, 257, 335 | `grep -rn "PreferenceEntry\|SwitchPreference\|ListPreference\|EditTextPreference\|SliderPreference\|PreferenceGroupTitle" app/src/main/kotlin/` fuera del propio archivo devuelve **0 resultados**. Todas las pantallas usan `Material3SettingsGroup`/`Material3SettingsItem`. El rediseño NO debe partir de este archivo. |
| **[RETIRADO: `integrations/IntegrationScreen.kt` borrado]** **`IntegrationScreen.kt` — pantalla vacía y sin ruta** | integrations/IntegrationScreen.kt:34-40 (cuerpo `Column { }` vacío) | La ruta `settings/integrations` fue **de-registrada a propósito** en `NavigationBuilder.kt` (comentario en la línea ~468: «IA hygiene (F0): "settings/integrations" (IntegrationScreen) de-registered — empty screen body, no navigate() caller»). Solo dibuja una barra superior con Atrás. |
| **Ruta `settings/commits` registrada pero sin ningún invocador** | NavigationBuilder.kt:548 | `grep -rn "settings/commits"` solo aparece en `NavigationBuilder.kt`. Inalcanzable desde la UI. |
| **Conmutador «Reproductor de cristal» inoperable** | GlassEffectSettings.kt:309-327 | `enabled = false`, `onCheckedChange = null`, `checked = false` fijos. El propio comentario del código lo dice: nada llama a `GlassEffectConfig.isEnabledFor(GlassComponent.PLAYER)`. **No es placebo engañoso** — está etiquetado «Aún no disponible…» — pero es una fila que no hace nada. |
| **Import muerto `EnableDynamicIconKey`** | AppearanceSettings.kt:70 | Importado y jamás usado en el cuerpo; la clave (`enableDynamicIcon`, PreferenceKeys.kt:223) no aparece en ningún otro `.kt`. Rastro de un conmutador de icono dinámico eliminado. |
| **Import muerto `Slider`** | SoundSettings.kt:15 | Importado, ningún `Slider(` en el archivo. |

## B. Claves de preferencia escritas pero nunca leídas fuera de su pantalla (certeza ALTA sobre el grep, MEDIA sobre el impacto)

| Clave | Escrita en | Lectura fuera | Veredicto |
|---|---|---|---|
| `CustomAccentColorKey` (`customAccentColorArgb`, PreferenceKeys.kt:235) | ThemeScreen.kt:207 | **ninguna** en todo `app/` | **Redundante, no placebo.** El color personalizado SÍ se aplica, pero por otra vía: `CustomAccentSection.onApply` llama también a `handleColorSelection(color, ThemePreset.NONE)`, que escribe `SelectedThemeColorKey`, leída por `MainActivity.kt:661`. Esta clave es solo un registro paralelo que nadie consulta. |
| `DensityScaleKey` (`density_scale_factor`, PreferenceKeys.kt:248) | AppearanceSettings.kt:261 | **ninguna** como clave DataStore | **Vestigial, no placebo.** El control de «Densidad de pantalla» funciona porque escribe/lee SharedPreferences con el literal `"density_scale_factor"` (AppearanceSettings.kt:259 y 269), que sí consume `com/dpi/DensityScaler.kt:18`. La clave DataStore es un duplicado inerte. |
| `CipherManualRefreshAtKey` | YoutubeDecryptionSettings.kt:89 | ninguna | Marca de tiempo local para el enfriamiento del botón. Correcto. |
| `YtmAutoSyncFreqDaysKey` | YtmSyncScreen.kt (`applyFreq`) | `YtmAutoSyncWorker.scheduleFromPrefs` (desde `App.scheduleNonCriticalWork` en cada arranque; default 3 días si la clave no existe) | **NO es placebo**: la frecuencia se materializa en WorkManager. `0` guardado = el usuario apagó; clave ausente = cada 3 días. **2026-11-23 (fila 678):** una instalación NUEVA recibe `0` escrito (apagada) y la sincronización con Google desactivada; las existentes reciben escrito lo que ya tenían. |

**Conclusión sobre placebos: no encontré ningún conmutador de Ajustes que mienta al usuario.** El único control que no hace nada («Reproductor de cristal») está explícitamente rotulado como no disponible y deshabilitado. Certeza: **alta** para las pantallas cubiertas; ver INCIERTO para lo que no pude cerrar.

## C. Claves declaradas en `PreferenceKeys.kt` que no aparecen en NINGÚN `.kt` (sin UI, sin lector) — certeza ALTA

Sin interfaz asociada, así que no son controles placebo, pero son basura que confunde al leer el archivo de claves:

`AutoPlaylistSongSortDescendingKey` · `AutoPlaylistSongSortTypeKey` · `CanvasDefaultOffAppliedKey` · `CustomDensityScaleKey` (249) · `DeveloperModeKey` (282) · `DiscordAvatarKey` · `DiscordInfoDismissedKey` · `DiscordNameKey` · `DiscordUsernameKey` · `EnableDynamicIconKey` (223) · `EnableListenTogetherKey` (412) · `EnablePlayerSwipeKey` (509) · `EqAudiophileDefaultAppliedKey` · `IsFirstRunKey` · `LastAlbumSyncKey` · `LastArtistSyncKey` · `LastLibSongSyncKey` · `LastLikeSongSyncKey` · `LastPlaylistSyncKey` · `MiniPlayerOutlineKey` (247) · `SelectedYtmPlaylistsKey` · `SlimNavBarKey` (264) · `TranslateLyricsKey` (726)

(23 claves. Verificado con un barrido de las 343 claves declaradas contra todo `app/src/main/kotlin`.)

## D. Pantallas de ajustes SIN acceso desde el menú de Ajustes (certeza ALTA)

| Pantalla | Ruta | Cómo se llega realmente |
|---|---|---|
| `ListenTogetherSettings` | `settings/integrations/listen_together` | Solo desde `ui/screens/ListenTogetherScreen.kt:424`. La fila «Escuchar juntos» de Ajustes (`SettingsScreen.kt:235`) navega a `Screens.ListenTogether.route` = `"listen_together"`, que es la **pantalla principal**, no estos ajustes. Sin embargo, 31 entradas del buscador de Ajustes sí apuntan aquí. |
| `AccountSettingsScreen` | `account` | No está en el menú raíz (que va a `settings/accounts`). |
| `YtmSyncScreen` | `settings/ytm_sync` | Desde Cuentas, Copias de seguridad, onboarding y `MainActivity.kt:1115`. |
| **[RETIRADO: `QobuzSettingsScreen` y la ruta `settings/qobuz` se borraron]** `QobuzSettingsScreen` | `settings/qobuz` | Solo desde `AccountsScreen.kt:327/339`. |
| `YoutubeDecryptionSettings` | `settings/youtube_decryption` | Solo desde `PlayerSettings.kt:1043`. |
| `AxionEqScreen` | `settings/equalizer` | Desde `SoundSettings.kt:73`, `PlayerMenu.kt:838` y `Player.kt:2100`. |
| `AutoEqScreen` | `settings/sound/autoeq` | Solo desde `SoundSettings.kt:79`. |
| `UptimeScreen` | `uptime` | Solo desde `ContentSettings.kt:1361`. |
| `SettingDialoge` | (diálogo) | Solo desde `MainActivity.kt:1309`. |
| `BackgroundReliabilityDialog` | (diálogo) | Retirado 2026-11-23 (fila 677). |

## E. Otros detalles que el rediseño debe conocer

- **`SoundSettings` no tiene barra superior ni Atrás propios** (SoundSettings.kt:55-113 solo dibuja una `Column`). Depende del contenedor.
- **Cadenas sin traducir visibles al usuario**: `Aura Hi-Res Update`, `System update`, `Automatic update check` (+ subtítulo), `Show a notification when a new update is found`, `Up to date`, `Update`, `Version %s` (todas en `UpdateSettings.kt`); el `OK` de `android.R.string.ok` en todos los diálogos; el grupo «Import Data» y la descripción «.jrpl.json exported from the desktop app» en `BackupAndRestore.kt`; «Preferences» en `SettingDialoge.kt`; el texto de aviso de Saavn en `PlayerSettings.kt:425` está en inglés dentro de un diálogo en español.
- **Mucho texto está hardcoded en español** y no pasa por recursos: los grupos «Ahorro de datos», «Avanzado», «Inicio y descubrimiento», «Diagnóstico», «Rendimiento», «Pantalla grande», «Ecualizador», «Volumen», «Cuentas», y decenas de títulos/descripciones marcados arriba. Un rediseño que reorganice pantallas debe moverlos tal cual o perderá el idioma.

---


---

# 24. LO QUE NO SE HA PODIDO DETERMINAR

Este inventario prefiere decir «no lo sé» a inventarse una respuesta. Estas son las lagunas conocidas.

## 24.1 Lagunas del método

1. **La columna «Frecuencia» es un juicio de producto, no una medida.** En el repositorio **no hay
   telemetría de uso**. Se ha estimado por la posición del control (superficie vs. tercer nivel de menú)
   y por la naturaleza de la acción. Si el dueño tiene datos reales de uso, deberían sustituir a esta columna
   antes de decidir qué baja a un menú.
2. **Los conteos agrupan por composición.** Un mismo botón ⋯ que aparece en 24 pantallas se cuenta una
   vez (en su menú), no 24. Contarlo por instancias daría una cifra mucho mayor y menos útil.
3. **No se ha ejecutado la app.** Todo está leído del código. Algunas condiciones (`isTvOrCar`,
   estrangulamiento térmico, `RecognizerIntent` ausente) solo se pueden confirmar en dispositivo.
4. **Los textos de terceros no se han inventariado**: el WebView de inicio de sesión de Google, el
   contenido remoto de Gumroad, el documento de términos (`assets/legal/TERMINOS_Y_CONDICIONES.md`) y
   los textos de la guía de Apple Music (viven en el módulo `:migration`, fuera de `app/`).

## 24.2 Dudas concretas sin resolver

- **Selector de dispositivo de audio**: su único acceso vivo está en la barra de la Cola del **diseño
  antiguo** (`ui/player/Queue.kt:543`). No se ha podido confirmar si ese botón se oculta para un invitado
  de Escuchar juntos: el botón vecino del temporizador sí lo comprueba, este no.
- **`ShowCommentButton`** está apagado por defecto. No se ha verificado si alguna migración lo enciende.
- **`useNewPlayerDesign`**: no se ha confirmado si el interruptor sigue expuesto en Ajustes. Si no lo
  está, toda la rama del diseño antiguo (incluido el selector de audio) sería inalcanzable en la práctica.
- **`ChartsScreen`, `NewReleaseScreen` y `CommitScreen`** están inalcanzables hoy. No se sabe si es
  deliberado o si el dueño quiere recuperarlas. Se marcan como muertas, **no como eliminables**.
- **`AlbumMenu` no ofrece «No recomendar»** y `YouTubeAlbumMenu` sí. No se ha podido determinar si es
  intencional (los álbumes locales no alimentan recomendaciones) o una omisión.
- **Índices cruzados en Estadísticas**: `ui/screens/StatsScreen.kt:278` y `:287` indexan una lista con la
  posición de otra distinta. Podría mostrar la canción equivocada o reventar. No verificado en ejecución.
- **`album.songCountListened!!`** (`ui/screens/StatsScreen.kt:368`) es una aserción no nula sobre un campo
  que puede ser nulo. No verificado si algún álbum lo devuelve vacío.
- **Formas plurales en español** (`%d de canciones`) están definidas, pero no se ha comprobado que Android
  elija la forma correcta en todos los valores.
- **Reordenación TV/mando**: ~~`ListenTogetherScreen` y el chat **no contienen ninguna marca de foco de TV**~~ —
  **resuelto (fila 897)**: la pantalla lleva `tvFocusRestorer` en su lista y anillo en cada botón, campo de borrar,
  miembro y acción del diálogo de usuario. El chat ya no existe (el protocolo de salas no tiene mensajes de chat).

## 24.3 Dudas concretas en Ajustes

1. **Números de línea de los diálogos de slider de Last.fm** (`LastFMSettingsScreen.kt:~460, ~525, ~590`): confirmé que existen tres bloques de diálogo con botones Restablecer/Cancelar/OK en las líneas 467/477/485, 532/542/550 y 597/607/615, pero no verifiqué a cuál de los tres ajustes (duración mínima, % de retraso, minutos) corresponde cada bloque.
2. **`AppearanceSettings.kt` líneas 1-960**: son declaraciones de `rememberPreference` y helpers; asumí que no dibujan controles porque el primer `Material3SettingsGroup` está en la línea 970. No leí ese bloque línea a línea.
3. **Contenido exacto de los diálogos enum** (qué opciones lista cada uno) para: estilo de fondo del minirreproductor, estilo de fondo del reproductor, colores de botones, estilo de barra, calidad de sonido y calidad de descarga. Las etiquetas de las opciones existen en recursos (`default_style`, `gradient`, `blur`, `live_mesh`, `apple_music`, `player_background_liquid_glass`, `squiggly`, `wavy`, `slim`, `primary_color_style`, `tertiary_color_style`…), pero no mapeé una a una cada opción con su enum.
4. **`UptimeScreen`**: los proveedores concretos que lista (número de filas) se generan en tiempo de ejecución; solo documenté las dos secciones.
5. **`AboutScreen`**: cada `AboutSectionCard` contiene varias `FeatureRow` informativas (definidas alrededor de `AboutScreen.kt:339`). No enumeré cada viñeta individual porque ninguna es interactiva.
6. **`ListenTogetherSettings`**: las líneas exactas de los campos dentro de los diálogos «Crear sala» / «Unirse» son aproximadas a ±3 líneas.
7. **Frecuencia de uso**: la columna «Frecuencia» es un juicio mío sobre el patrón de uso típico, no un dato medido.
8. **Siete agentes de inventario en paralelo no devolvieron resultado a tiempo**; estas tablas están hechas con extracción directa (grep verificado + lectura de los bloques relevantes). Los números de línea de los controles principales están verificados uno a uno; los marcados con `~` son aproximados.

---

# 25. ANEXO — Superficies FUERA de la interfaz Compose

Estas superficies no se rediseñan con Compose, pero **exponen funciones de la app** y forman parte del
producto. Si el rediseño cambia iconografía, colores o nombres, hay que decidir qué pasa con ellas.

## 25.1 Widgets de pantalla de inicio (4)

| Widget | Controles | Layout |
|---|---|---|
| **Reproductor de música** | Carátula (abre la app), título, artista, anterior, reproducir/pausar, siguiente, me gusta, barra de progreso | `res/layout/widget_music_player.xml` · `widget/MusicWidgetReceiver.kt:16` |
| **Reproductor compacto (cuadrado)** | Carátula, reproducir/pausar | `res/layout/widget_compact_square.xml` |
| **Reproductor compacto (ancho)** | Carátula, título, artista, reproducir/pausar, me gusta | `res/layout/widget_compact_wide.xml` |
| **Tocadiscos** | Carátula, anterior, reproducir/pausar, siguiente | `res/layout/widget_turntable.xml` · `widget/TurntableWidgetReceiver.kt:15` |
| **Listas de reproducción** | Mini reproductor (5 controles) + rejilla de tarjetas que navegan a `auto_playlist/liked`, `auto_playlist/downloaded`, `top_playlist/{id}`, `local_playlist/{id}`, `online_playlist/{id}` | `res/layout/widget_playlist.xml` · `widget/PlaylistWidgetReceiver.kt:22` · rutas `MainActivity.kt:1818-1838` |
| **Reconocer música** (3 tamaños) | Botón de micrófono, carátula, título, artista | `res/layout/widget_recognizer_{tiny,compact,wide}.xml` · `widget/MusicRecognizerWidgetReceiver.kt:51` |

⚠️ El widget **Tocadiscos** menciona «me gusta» en su descripción pero **su layout no cablea ese botón**.

## 25.2 Mosaico de Ajustes rápidos

**«Reconocimiento»** — `widget/RecognitionTileService.kt:16` (manifiesto `:311-320`) →
`recognition/RecognitionLaunchActivity.kt:29`.

## 25.3 Accesos directos del icono de la app (pulsación larga en el lanzador)

| Etiqueta (ES) | Destino | Definición |
|---|---|---|
| **Seguir escuchando** | reanuda la cola guardada (espera hasta 15 s a que vuelva tras un arranque en frío; si no hay cola, no hace nada) | `utils/LauncherShortcuts.kt` `ACTION_RESUME` → `MainActivity.handleDeepLinkIntent` → `LauncherShortcuts.play` (fila 810) |
| **Aleatorio de Me gusta** | reproduce «Me gusta» en aleatorio, las no escuchadas primero (igual que el botón aleatorio de esa lista) | `ACTION_SHUFFLE_LIKED`, ídem (fila 810) |
| **Descargado** | `auto_playlist/downloaded` | `ACTION_DOWNLOADED`, ídem (fila 810) |
| **Buscar** | `search_input` | `utils/LauncherShortcuts.kt` (publicado en `MainActivity.onCreate`) → `MainActivity.kt:958`, `:2963` |
| **Biblioteca** | `library` | ídem (Buscar) |

Son accesos directos **dinámicos** (fila 785): aparecen tras abrir la app una vez. Se publican los cinco con rango
explícito en el orden de la tabla (`LauncherShortcuts.LAUNCHER_ORDER`, fila 862): un lanzador que solo enseña cuatro (One UI)
muestra los cuatro primeros y deja fuera **Biblioteca**, que sigue publicada y aparece en los lanzadores que enseñan cinco
(y en la pestaña Biblioteca de la barra). Si el lanzador admite menos de cinco publicados, se recorta por el final. El antiguo `res/xml/shortcuts.xml` apuntaba
al paquete de la app vieja (`iad1tya.echo.music`) y no abría esta.

## 25.4 Botones de la notificación de reproducción y de Android Auto

`playback/MusicService.kt:2632-2681`:

| Etiqueta (ES) | Comando |
|---|---|
| **Me gusta** / **Quitar me gusta** | `CommandToggleLike` (`:2646`) |
| **Repetición desactivada** / **Repetir canción actual** / **Repetir cola** | `CommandToggleRepeatMode` (`:2667`) |
| **Activar aleatorio** / **Desactivar aleatorio** | `CommandToggleShuffle` (`:2673`) |
| **Iniciar radio** | `CommandToggleStartRadio` (`:2678`) |

## 25.5 Android Auto / Automotive

`playback/MusicService.kt:245` (`MediaLibraryService`) + `res/xml/automotive_app_desc.xml`.
El árbol de exploración tiene 4 categorías (canciones, artistas, álbumes, listas). En «listas» se
anteponen **Canciones que me gustan**, **Canciones descargadas** y, desde la fila 883, **Local** (los
archivos de audio del móvil, lo mismo que Biblioteca ▸ Local; id `playlist/LP_LOCAL`, aleatorio con la
misma memoria que esa pestaña), y cada carpeta antepone un ítem **Aleatorio**
(`playback/MediaLibrarySessionCallback.kt:722-755`). La raíz sigue con 4 categorías: Android Auto
enseña como mucho cuatro pestañas [NO VERIFICADO en el coche]. La búsqueda por voz o texto del coche ya
incluía las canciones del móvil.

## 25.6 Otras entradas del manifiesto

- `ui/screens/CrashActivity` — proceso `:crash`, no exportada (`AndroidManifest.xml:65`).
- `MainActivityAlias` (habilitada, con `LEANBACK_LAUNCHER` para Android TV) y `MainActivityStatic`
  (deshabilitada — icono alternativo), `AndroidManifest.xml:208-231`.
- `recognition/RecognitionLaunchActivity` (`:295`).
- `MainActivity` es `singleTask` con **9 filtros de intención**: enlace verificado de Escuchar juntos,
  `echomusic://listen`, `echomusic://tidal-callback`, enlaces de YouTube y youtu.be, `vnd.youtube*`,
  y `ACTION_SEND text/plain`.
- ⚠️ `MEDIA_PLAY_FROM_SEARCH` está declarado en 3 filtros del manifiesto pero
  **`handleDeepLinkIntent` nunca lee la consulta de voz** (`MainActivity.kt:1795-1880`): una petición de
  voz con texto y sin `data` solo abre la app.

**No hay módulo de Wear OS.**

---

*Documento generado leyendo el código fuente de la rama `feature/migration`. Todas las referencias
`archivo:línea` están verificadas contra el código en ese momento; si el código se mueve, las líneas
cambian pero los nombres de composable siguen siendo válidos.*

---

## Anexo — beta14 (2026-10-18): lo que SE AÑADIÓ (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Sin conexión (Inicio, Biblioteca, Listas — `DownloadedOnlyView`) | Estantes «Álbumes descargados» y «Listas descargadas» antes de las canciones; una colección a medias dice «3 de 12 descargadas» | 425 |
| Búsqueda general (`AuraOnlineSearchSuggestions`) y búsqueda del reproductor (`AuraPlayerQuickSearch`) | «Borrar todo» junto a «Historial de búsquedas» (con confirmación); la ✕ de cada fila sigue | 433 |
| Lista local que NO es tuya (`AuraLocalPlaylistScreen`) | Pie «También te puede gustar» (`AuraRelatedShelf`); en lista propia siguen las canciones sugeridas | 427 |
| Lista local, panel ancho | Cabecera con portada a la izquierda (`AuraWideTop` con `coverContent`) | 428 |
| Inicio, panel ancho | Carrusel pegado al borde izquierdo, tarjetas de 200×264 dp | 429 |
| «Añadir a lista» (`AddToPlaylistDialog*`) | Fila amplia (`RoomyPlaylistListItem`): nombre completo y, en ≥ 560 dp, portada de 72 dp | 429 |
| Botón Cast (`CastButton`) | Zona táctil de 64 dp (`CAST_TOUCH_TARGET`) | 424 |
| Pedir música — diálogo de voz | Botón «OK» (envía lo dictado ya) además de «Cancelar» | 423 |
| Pedir música — tarjeta de resultado | Carrusel de dos páginas (esta lista / otra opción), puntos de página, portada en cada fila, apilado de portadas, «Escuchar esta opción», «Guardar como lista» de la 2.ª opción | 436-438 |

## Anexo 2026-10-19: botón de descarga unificado

| Elemento | Dónde | Archivo | Tipo | Frecuencia | Condición |
|---|---|---|---|---|---|
| **Descargar** (hoja con sin conexión · MP3 · vídeo; en colecciones «Todas (N)» o «Elegir canciones…») | Álbum/EP/single (fila de acciones bajo la portada), lista propia, lista online, reproductor y menús de canción (fila «Exportar») | `ui/newui/AuraDownloadSheet.kt` | acción primaria | diaria | MP3 y vídeo solo con «Exportar como MP3» activo; vídeo solo si hay canciones con vídeo musical |
| Descripción de la opción de vídeo (`export_as_video_desc`) — «MP4 para uso personal (hasta 1080p) — aparece en Vídeos exportados» (en: «MP4 for personal use…»). **Fila 774:** antes decía «MP4 para redes sociales», que contradecía la cláusula 7.3 de los términos (uso personal y privado) | Hoja Descargar / elegir formato de exportación | `ui/newui/AuraDownloadSheet.kt`, `ui/utils/ExportFormatChooser.kt` | informativo | ocasional | con la opción de vídeo disponible |
| Exportar como vídeo — cómo se arma el MP4 (**fila 865**, 2026-11-25): copia el vídeo tal cual y pasa el audio a AAC; si esa copia falla, avisa «No se pudo crear el archivo MP4» (`export_video_ffmpeg_failed`). La opción, su texto y el aviso siguen iguales; solo se quitó la recodificación de respaldo, que nunca funcionó (ni ffmpeg-kit-full 6.0-2 ni la versión de audio que lo sustituye traen el codificador x264) | Hoja Descargar / elegir formato de exportación | `playback/AudioExportService.kt` (`buildVideoFfmpegCommand`) | informativo | ocasional | con la opción de vídeo disponible |

## Anexo 2026-10-21: lo que CAMBIÓ de sitio o de tamaño (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Barra inferior / cápsula (`MainActivity`) | No se dibuja en las rutas `onboarding_*` ni en importar Spotify / sincronizar con tu cuenta de Google abiertas desde la bienvenida; vuelve en Inicio | 494 |
| Menús desplegables (ordenar, chips, Estadísticas, Biblioteca, estilo que sigue la cola…) y diálogos de ventana (`AuraFloatingSurface`) | Misma placa traslúcida y filete que los menús ⋯; la hoja Material (`AuraModalBottomSheet`) con la esquina y el filete de las hojas ⋯ | 495 |
| Biblioteca (Listas, Canciones, Álbumes, Artistas), tableta ≥ 900 dp | 3 / 4 / 5 columnas (Grande) o 4 / 5 / 6 (Pequeño) en vez de 7-8 portadas pequeñas; teléfono y plegable igual | 496 |
| Artista, panel ancho (≥ 560 dp) | Cabecera `AuraWideTop`: portada cuadrada a la izquierda; nombre, cifras, «acerca de», Suscribirse / Radio / Aleatorio y el vídeo de fondo (sobre la portada) a su derecha. Panel estrecho: héroe a sangre como siempre | 497 |
| Pedir música | Entiende país («colombiana», «de Argentina»…) y subgénero («villera»), que van en la consulta y que el título de la lista tiene que demostrar; cada canción de una lista «cristiana» se comprueba; géneros nuevos: carranga, tropipop, marimba, pasodoble, musicales | 493 |

## Anexo 2026-10-21 (2): Pedir música, Añadir a lista y el historial de Buscar con las losas de cristal del menú ⋯ (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Pedir música (hoja) | Cabecera del menú ⋯; campo, micro y «Empezar» en una losa; «Pequeña/Grande» y «Todo/Conocido/Descubrir» como selectores segmentados; tarjeta de resultado en la misma losa, con separadores; historial como losa de filas (tocar repite, ✕ quita una, «Borrar todo»); sugerencias en chips | 498 |
| Añadir a lista de reproducción | Título; «Crear lista de reproducción» en una losa; buscador; ordenar; playlists como una losa continua (con la marca «ya está en esta lista») | 498 |
| Buscar (móvil sin desplegar) | «Historial de búsqueda» y sugerencias como losa continua; ✕ borra, ↖ copia al campo, «Borrar todo» | 498 |
| Inicio — Pedir música, Canciones que me gustan, Descargado, Mi top, Aleatorio | Cada botón con su propio tono (degradado de las tres tintas de la portada, lavado en el cuerpo y filete teñido); misma altura, bloque a toda la altura, textos y acciones | 499 |
| Menú ⋯ del reproductor (pantalla completa) | Cabecera con portada; Ver artista, Ver álbum, Ecualizador, Sonido, Detalles y Ajustes en una losa; Reproducción, Biblioteca y Más opciones como losas desplegables con todas sus filas | 500 |
| Dispositivos de audio y volumen | Salida conectada (nombre, estado, volumen %), lista de salidas al desplegar, control de volumen, batería Bluetooth y «Listo», con las losas del menú ⋯ | 500 |
| Búsqueda rápida del reproductor (lupa) | Historial y sugerencias como losa continua; ✕ borra, ↖ copia al campo, «Borrar todo»; resultados sin cambios | 501 |
| Reconocer música (resultado) | Portada, título, artista y álbum; Reproducir en la app, Me gusta, Añadir a lista, Volver a escuchar y Cerrar como filas de una losa (Me gusta y Añadir a lista esperan a que la canción se resuelva) | 502 |
| Menú de la cuenta (avatar de Inicio) | Perfil; Usar la cuenta para explorar, Sincronización con tu cuenta de Google (+ sincronizar ahora, programar), Actualizaciones, Reporte de errores, Ajustes, Compartir y Acerca de, cada grupo en su losa | 502 |
| Botón de descargar del reproductor | Descargando / descargada / exportada: abre la hoja (antes quitaba la descarga en silencio); la hoja avisa «ya descargada» (sin conexión · MP3 · vídeo) y las listas que la tienen; «Quitar descarga» pide confirmación | 505 |
| Añadir a lista de reproducción | Cada lista que ya tiene la canción dice «Ya tiene esta canción» bajo el nombre, además del tick | 504 |
| Listas de YouTube y de la biblioteca (Me gusta, Descargadas, Mi top, En caché) | Deslizar a la derecha = me gusta, a la izquierda = añadir a lista | 506 |
| Búsqueda del reproductor (ventana ancha) | Tocar una pista de un álbum / artista / lista abre «reproducir · a continuación · cola · lista»; la búsqueda general sigue reproduciendo | 507 |
| Cabecera de Biblioteca | Título + UN chevrón (y el avatar); los cinco botones (reconocer, escuchar juntos, historial, sin conexión, cuenta) detrás del chevrón, como Inicio/Buscar/Novedades — no se quitó ninguno | 513 |
| Top diario | Estante de Inicio (cabecera → «Mi top»); ya no está en Novedades, que solo trae estrenos. **2026-12-02: quitado de Inicio, lo sustituye «Lo más escuchado este mes» (ver el anexo de esa fecha)** | 513 |
| Reproductor desplegado: botón pantalla completa/dividida y minimizar | Disparan al levantar el dedo (como reproducir/pausa) | 513 |
| Reproducción en modo audio | Si YouTube rechaza las dos identidades de `/player`, el extractor NewPipe resuelve el audio antes de dar la canción por no disponible (sin cambio visible; línea `NEWPIPE_AUDIO_RESCUE` en Registros) | 514 |
| Novedades | Solo estrenos de artistas seguidos (héroe, «Más estrenos», radar, «Próximamente»); ya no hay «Lo más nuevo», «Álbumes recién lanzados», «Canciones del momento» ni «Lo que escucha todo el mundo» (orden del dueño) | 517 |
| Canciones del momento | Estante de Inicio (lo más reproducido en 7 días, sin repetir «Top diario»). **2026-12-02: quitado de Inicio, lo sustituye «Lo más escuchado este mes» (ver el anexo de esa fecha)** | 517 |
| Pantallas de Explorar (estados de ánimo y géneros, listas de una categoría, nuevos lanzamientos, explorar) | El contenido empieza debajo del título; antes la primera fila quedaba tapada por la barra | 518 |
| «Me gusta» (corazón y menús) | Descarga la canción para usarla sin conexión: adopta la copia de la caché de escucha (también con datos), descarga con Wi-Fi o espera a Wi-Fi; sin cambio visible | 519 |
| «Compartir» de una canción (reproductor, menú ⋯, cola) | Ventana que pregunta Enlace · MP3 · Vídeo (si lo tiene); lo no guardado se guarda al elegir y luego se abre el menú de compartir del sistema | 520 |
| Portada del reproductor | Sombreado suave detrás de la portada para que parezca adelantada (sin quitar nada) | 521 |
| Tablet (≥ 1000 dp): estantes, canciones populares y portada del reproductor | Los estantes de dos filas pasan a una fila si dos no llenan el ancho; las páginas de canciones se ven varias a la vez; la portada del reproductor ocupa toda la altura de su hueco. Teléfono y plegable sin cambios | 522 |
| Portadas animadas de álbumes y canciones | Una sola búsqueda por álbum para todas sus canciones (guardada 7 días); en la página del álbum se mueven sin pulsar play | 523 |
| Ajustes ▸ «Sincronizar dispositivos» (`settings/device_sync`, también en Ajustes clásicos y en el buscador de ajustes) | Estado, servidor (tu Worker), código de emparejamiento (crear / escribir / copiar / desemparejar), nombre del dispositivo, interruptores de aleatorio y de continuar en otro dispositivo, lista de dispositivos | 528 |
| Ajustes ▸ «Servicios Aura» (`settings/aura_services`, también en Ajustes clásicos y en el buscador de ajustes) | Interruptor general, dirección del servidor, clave de verificación (solo si la app no la trae), estado, «Comprobar ahora», «Enviar registro» (solo al pulsar; devuelve un código), aviso vigente del servidor | 543 |
| Ajustes ▸ Copia de seguridad ▸ «Guardar copia en la nube de Aura» y «Restaurar la última copia de la nube» (con confirmación) | Copia cifrada de la biblioteca en el Worker propio; últimas 3; muestra la fecha de la última | 546 |
| Reproductor ▸ botón «Mis dispositivos» (barra de abajo, junto a salida de audio; solo con el dispositivo emparejado) | Ventana con tus otros dispositivos: reproducir aquí lo que suena en otro, play/pausa/siguiente remotos y enviar lo mío a otro | 528 |
| Activar suscripción ▸ campo «Correo de la compra (opcional)» | Con el correo de la compra la misma licencia funciona en hasta 3 equipos; sin él, un equipo como siempre | 530 |
| Pantalla «Suscripción en otro equipo» | Nuevo botón «Escribir el correo de la compra» (abre la pantalla de activar con la clave ya puesta); «Reintentar» pasa a secundario | 530 |
| Ajustes ▸ Sincronizar dispositivos: «Emparejamiento» y «Emparejar con mi licencia» | Dice si el equipo está emparejado por licencia, por código o sin emparejar; el servidor pasa a «avanzado» y vale el de Aura por defecto | 531 |
| Ajustes ▸ Sincronizar dispositivos: «Sincronizar me gusta, no me gusta y listas» | Interruptor (activo por defecto); mientras los dispositivos están conectados, YouTube no sincroniza me gusta ni listas | 536 |
| Reproductor ▸ «SONANDO EN <dispositivo> · CONTINUAR AQUÍ» (cabecera, arriba de la portada) y barra de tiempo / play / anterior / siguiente | Cuando otro de tus dispositivos suena y este no, el reproductor (y el mini) muestra y controla ESA reproducción con sus propios botones; tocar el aviso trae la reproducción aquí. Sustituye a la tarjeta flotante | 537 |
| Ajustes ▸ Sincronizar dispositivos: fila «Biblioteca» | Estado real de la sincronización (al día / esperando / servidor desactualizado / fallo); tocarla sincroniza ahora | 539 |

## Anexo 2026-11-23: auditoría de UX P22C — temporizador en un toque, nombres para TalkBack y textos en inglés (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Reproductor ▸ menú ⋯ (arriba, siempre visible, sin desplegar «Reproducción») | Losa «Temporizador de apagado» con 15 · 30 · 45 · 60 min · «Al finalizar la canción» y, si hay uno activo, «Apagar el temporizador»; un toque lo pone y cierra el menú (`ui/newui/AuraSleepTimer.kt`, `AuraSleepTimerPresets`). La fila «Temporizador de apagado» de «Reproducción» SIGUE ahí y abre el diálogo completo (5–120 min) | 734 |
| Reproductor ▸ cabecera (bajo «Reproduciendo desde» / «Sonando en …») | Chip «APAGADO · 23:41» (o «· FIN DE LA CANCIÓN») solo mientras hay un temporizador; tocarlo abre el diálogo (apagar, **«+15 min»**, otra duración). Cuenta una vez por segundo y solo con el reproductor desplegado | 734 |
| Diálogo del temporizador | Nueva pastilla «+15 min» mientras corre uno por minutos (alarga sin empezar de cero) | 734 |
| Temporizador al llegar a cero | La música baja de volumen durante los últimos 10 s y luego se pausa (antes cortaba de golpe); el volumen del usuario vuelve solo | 734 |
| Botones de solo icono de la interfaz nueva (reproductor, mini, cola, biblioteca, buscar, artista/álbum/lista, ajustes, estadísticas, barra de navegación sin texto) | TalkBack los nombra («Minimizar el reproductor», «Atrás», «Salida de audio»…) en vez de decir solo «Botón»; las descripciones escritas a mano en español pasan a recursos (EN + ES) | 734 |
| Textos que salían en inglés con la app en español | «Añadida a Me gusta», «Canción quitada de la lista», «Letra de …», «…: copiado», desfase de la letra, historial de reconocimiento, portada del modo Ambiente, recortador de tono y sus mensajes | 734 |

## Anexo 2026-11-23 (fila 775): avisos que la app muestra por su cuenta (no se quitó ni se ocultó nada)

Toasts y mensajes que no salen de ningún botón y que, por eso, ningún mockup enseña. Textos de `values-es`.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Toast «Sin internet: sigo con lo disponible sin conexión» (R.string.offline_session_started) | Toda la app | `playback/MusicService.kt:3947` y `:4185` | informativo | ocasional | al entrar en la sesión sin conexión con música sonando; una vez por sesión |
| Toast «Sin internet: la cola cambió a tu música sin conexión» (R.string.offline_queue_switched) | Toda la app | `playback/MusicService.kt:4185-4186` | informativo | ocasional | igual, cuando la cola se cambió a lo disponible sin conexión (fila 705) |
| Toast «Conexión recuperada» (R.string.offline_session_ended) | Toda la app | `playback/MusicService.kt:4331-4332` | informativo | ocasional | al salir de la sesión sin conexión, solo si se avisó al entrar y la red está comprobada |
| Toast «Conexión recuperada: volviste a tu cola» (R.string.offline_queue_restored) | Toda la app | `playback/MusicService.kt:4331-4332` | informativo | ocasional | igual, cuando se restauró la cola de antes |
| Toast «La cola inteligente no encontró canciones nuevas para seguir (nunca repite lo que ya escuchaste), así que la cola terminó.» (R.string.smart_queue_no_new_songs) | Toda la app | `playback/RadioContinuationEngine.kt:1310` | informativo | rara | con conexión, una vez por cola, cuando la radio no encontró nada nuevo (fila 655) |
| Toast «Solo el anfitrión puede cambiar la cola» (R.string.listen_together_guest_queue_locked) | Toda la app, como invitado de Escuchar juntos | `playback/PlayerConnection.kt:308` | informativo | ocasional | solo como invitado, al intentar cambiar la reproducción |
| Aviso «Aún no se puede cambiar la cola de %1$s desde aquí. Toca «Continuar aquí» para añadir canciones en este dispositivo.» (R.string.device_sync_queue_edit_not_sent) | Mientras se controla otro dispositivo | `playback/MusicService.kt:6252-6254` → `devicesync/DeviceSyncHub.kt:99` | informativo | rara | al añadir a la cola mientras se controla otro dispositivo. Desde la fila 809 se ve como aviso en la parte de abajo (`MainActivity.kt:1418-1424`, el mismo `snackbarHostState` del aviso de «Borrados retenidos»), igual que los demás `DeviceSyncHub.notice(…)` («Ese dispositivo no está conectado ahora.», «Sin conexión con la sincronización.», «… no responde…»); hasta entonces no tenían colector y no se veían |
| Tarjeta de error del escaneo local: «Aura no tiene permiso para leer tu música: no se ha escaneado ni quitado nada de tu biblioteca.» / «No se encontró ninguna canción en este dispositivo, así que se conservan tus %1$d canciones locales…» / «No se ha quitado nada de tu biblioteca.» (R.string.local_songs_scan_no_permission / local_songs_scan_empty_kept / local_songs_scan_nothing_removed) | Biblioteca > Local | `viewmodels/LocalSongsViewModel.kt:111-113` → `ui/screens/library/LocalSongScreen.kt:1197` | informativo | rara | solo cuando un escaneo se negó a borrar (fila 694): sin permiso, sin pistas con canciones guardadas, o cualquier otro fallo del escáner |
| Aviso «Android bloquea tu proxy de la red local hasta que des el permiso: sin él, no carga nada en línea.» + botón **«Ver proxy»** (abre Ajustes ▸ Contenido, donde está la línea del permiso del grupo «Proxy») (R.string.proxy_local_network_notice / notice_action_view_proxy) *(NUEVO 2026-11-25, fila 864)* | Barra de avisos de la app (snackbar del `Scaffold` de `MainActivity`, el de «Volver a entrar») | `App.kt:770` → `playback/ActionNotices.kt:28,38` → `MainActivity.kt` (colector de `ActionNotices.events`) | acción primaria | rara | **solo Android 17+**: una vez por arranque, si el proxy activo está en la red local sin `ACCESS_LOCAL_NETWORK`; espera a la primera pantalla tras las puertas, sin bloquear el arranque. Con el reproductor expandido u otro aviso ya en pantalla sale como toast, sin botón |

## Anexo 2026-11-24 (fila 795): aviso «Sin conexión» en el reproductor y en el mini (no se quitó ni se ocultó nada)

Textos de `values-es`. Los toasts de entrar y salir de la sesión sin conexión (anexo de la fila 775) SIGUEN igual.

| Nombre (ES) | Dónde | archivo:línea | Tipo | Frecuencia | Condicional |
|---|---|---|---|---|---|
| Chip «SIN CONEXIÓN · SONANDO TU MÚSICA SIN CONEXIÓN» (icono de nube tachada) → abre la explicación | Reproductor Aura > cabecera, bajo «Reproduciendo desde» / «Sonando en …», tras el chip del temporizador | `ui/newui/AuraPlayer.kt:1349` → `ui/newui/AuraOfflinePlaybackNotice.kt:51` | informativo / navegación | ocasional | mientras la sesión sin conexión del reproductor está activa, **o** su cola sin conexión sigue aparcada tras caducar (fila 717), **o** el modo sin conexión manual está encendido (`MusicService.offlinePlaybackNotice`); nunca mientras se envía a Cast o se controla otro dispositivo (fila 537) |
| Diálogo «Sonando sin conexión»: explicación + «Cerrar» | Al tocar el chip | `ui/newui/AuraOfflinePlaybackNotice.kt` (`AuraOfflinePlaybackDialog`) | informativo | rara | igual; se cierra solo si el aviso desaparece |
| «Volver online» (apaga el modo sin conexión manual) | Diálogo «Sonando sin conexión» | `ui/newui/AuraOfflinePlaybackNotice.kt` (`AuraOfflinePlaybackDialog`) | conmutador | rara | solo con el modo manual encendido; con la sesión automática no hay botón (vuelve sola) |
| «SIN CONEXIÓN» (icono de nube tachada) en la línea del artista | Mini reproductor Aura | `ui/newui/AuraShell.kt:1271` → `ui/newui/AuraOfflinePlaybackNotice.kt:107` | informativo | ocasional | igual que el chip; sin toque propio (tocar la píldora abre el reproductor, donde está el chip) |

## Anexo 2026-11-24 (filas 807-809): decisiones H10, H13 y H24 (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Ajustes ▸ Sincronizar dispositivos: fila «Borrados retenidos» (siempre visible, también en el buscador de ajustes) | «Ninguno: no hay nada esperándote» o «N retenidos · toca para revisarlos»; abre la pantalla de abajo | 807 |
| Pantalla «Borrados retenidos» (`settings/device_sync/held`) | Explicación, cuántos hay de cada tipo (canciones que te gustan, listas, canciones en listas, álbumes guardados, fijados, no me gusta; sin títulos) y dos botones: «Descartar» (se conservan y vuelven a los otros dispositivos) y «Aplicar» (se quitan también aquí). Sin nada retenido solo dice «Ninguno» | 807 |
| Aviso «Otro dispositivo quitó N elementos de golpe; no los quité aquí por seguridad.» con el botón «Revisar» (toda la app) | Sale una vez por cada tanda que el freno retiene; «Revisar» abre «Borrados retenidos». Antes este aviso se emitía pero ninguna pantalla lo mostraba | 807 |
| «Reproducir a continuación» y «Añadir a la cola» (todos los menús) mientras se controla otro dispositivo | Las canciones se ponen en la cola del OTRO dispositivo (el que suena). Cuando ese dispositivo confirma, sale el toast de siempre con el nombre de la opción («Reproducir a continuación» / «Añadir a la cola», como en la fila 733); si tiene una versión vieja de la app, no la acepta (controla a otro, o es invitado de Escuchar juntos) y no confirma en 5 s, o no hay conexión, sale el aviso «Aún no se puede cambiar la cola de %1$s desde aquí…» / «Sin conexión con la sincronización.» abajo en la pantalla. El automix y los rellenos automáticos siguen sin tocar la cola del otro | 809 |
| Sincronizar desde YouTube Music: filas «N artistas esperan tu confirmación para suscribirse en tu cuenta» y «N artistas solo en Aura — volver a preguntar» | Ahora son de la cuenta de Google conectada: al entrar con otra cuenta se ven las suyas (una cuenta nueva ve como «esperan confirmación» todo lo que la otra tenía retenido); al volver, las de la primera. Las filas, sus textos y sus botones no cambian | 808 |

## Anexo 2026-11-24 (filas 834-836): orden K2 del dueño, nada llega a la cuenta de YouTube sin su permiso (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Reproductor Aura > fila del artista: chip **Suscribirme / Suscrito** (un artista) y cada fila del selector de varios artistas | Mismo chip, mismo sitio, mismo texto. Ahora solo responde a un toque limpio (`ui/newui/AuraPlayer.kt:1837` y `:993`, `firstTap = false`): un deslizamiento que termina encima del chip ya no suscribe | 836 |
| Diálogo **«¿Emparejar este aparato con otra sala de sincronización?»** + **Unirme** / **Cancelar** — al abrir un enlace o QR de emparejamiento (`echomusic://pair?code=…`) ya no se empareja solo: pregunta antes. Atrás o tocar fuera = Cancelar. «Unirme» muestra el toast «Dispositivo emparejado» de siempre | Cualquier pantalla > diálogo (`MainActivity.kt:3003`, junto al de «¿Unirte a la sala X?») | 836 |
| Ajustes ▸ Sincronizar dispositivos ▸ escribir el código: ejemplo del campo | Pasa de `AAAA-BBBB-CCCC-DDDD-EEEE` (que era un código válido) a `ABCD-EFGH-…` | 836 |
| Ajustes ▸ Sincronizar dispositivos ▸ «Mostrar código QR»: texto de ayuda | «…Aura se abre y pregunta antes de emparejar» (antes: «…y se empareja sola») | 836 |
| Biblioteca ▸ Canciones | Sincronizar una lista de YouTube ya no mete sus canciones en Biblioteca ▸ Canciones (siguen en la lista). Las que ya estaban se quedan | 834 |
| Sincronizar desde YouTube Music: categoría «Me gusta (canciones)» del informe de subida (`YtmSyncScreen.kt:538`) | Mientras la biblioteca se sincroniza entre aparatos, esa categoría no se sube y sale sin pendientes | 834 |

## Anexo 2026-11-24 (filas 848-849): el invitado de una sala de Escuchar juntos no pone el aleatorio (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Reproductor Aura > transporte: **Aleatorio** (`ui/newui/AuraPlayer.kt:2065`) | Siendo invitado sigue atenuado, como antes, pero ahora responde al toque con el aviso «En una sala solo el anfitrión decide el orden» (antes, deshabilitado, no hacía nada). El anfitrión y fuera de una sala, igual que siempre | 848 |
| Cola Aura > cabecera: **Aleatorio** (`ui/newui/AuraQueue.kt:592`) | Igual: atenuado para el invitado y con el mismo aviso al tocarlo | 848 |
| Reproductor Aura > menú «Más» > Reproducción: **Aleatorio** (`ui/newui/AuraPlayerMenu.kt:512`) | Sin cambios: para el invitado ya estaba oculto (junto a Repetir) antes de esta fila | 848 |
| Notificación de reproducción y Android Auto: **Activar aleatorio** (§25.4, `CommandToggleShuffle`) | El botón sigue ahí; siendo invitado no cambia nada y sale el mismo aviso | 848 |
| Al entrar en una sala como invitado (sin botón: lo hace la app) | El aleatorio se apaga solo mientras dure la sala y su icono se ve apagado en el reproductor, la cola y la notificación; al salir, o al pasar a anfitrión, vuelve como lo tenías | 849 |
## Anexo 2026-11-24 (fila 851): orden O2 del dueño, la clave maestra no se empareja sola por correo (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Ajustes ▸ Sincronizar dispositivos ▸ «Emparejamiento» (descripción, solo con «Emparejar con mi licencia» encendido y sin código) | Con una clave maestra dice «Con una clave maestra los aparatos no se emparejan solos: usa un código de emparejamiento» en vez de pedir el correo de la compra. Con licencia de Gumroad, igual que antes. El interruptor, el código, el QR y todo lo demás siguen igual | 851 |

## Anexo 2026-11-25 (fila 853): el aviso «Sin conexión» sale en cuanto el aparato pierde la red (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Reproductor Aura > cabecera: chip «SIN CONEXIÓN · …» (anexo de la fila 795) y Mini reproductor Aura: «SIN CONEXIÓN» en la línea del artista | Los mismos dos avisos, ahora también en cuanto el aparato se queda sin ninguna red (modo avión, sin cobertura ni wifi; ~2,5 s de espera contra parpadeos, la misma que Inicio) y con «que se ponga solo» encendido, sin esperar a la sesión sin conexión del reproductor. Se quitan en cuanto vuelve la red. Siguen sin salir mientras se envía a Cast o se controla otro dispositivo. Con VPN, IPv6 puro o un portal ya firmado (hay red, sin validar) salen solo como antes, cuando el reproductor detecta fallos reales | 853 |

## Anexo 2026-11-25 (fila 854): el chip «Sin conexión» dice la verdad en sus dos fases (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Reproductor Aura > cabecera: chip «SIN CONEXIÓN · …» (mismo sitio, icono y toque que en el anexo de la fila 795) | Mientras sigue la canción que sonaba al cortarse la red: «SIN CONEXIÓN · ESTA CANCIÓN SIGUE DESDE LO CARGADO; DESPUÉS, TU MÚSICA SIN CONEXIÓN» (TalkBack: «Sin conexión: esta canción sigue desde lo cargado y después suena tu música sin conexión. Toca para ver más»). Solo si esa canción estaba sonando de verdad cuando salió el aviso (no si estaba en pausa o recién restaurada al abrir la app sin red), y deja de decirlo si esa canción falla o el reproductor se para por un error. En cuanto empieza otra canción, o en esos casos: «SIN CONEXIÓN · SONANDO TU MÚSICA SIN CONEXIÓN», como antes. Con el modo sin conexión manual, siempre el de antes. El mini sigue diciendo «SIN CONEXIÓN» y el diálogo «Sonando sin conexión» no cambia | 854 |

## Anexo 2026-11-25 (filas 857-859): prueba del dueño en el Galaxy Z Fold7 — Ajustes se encuentra mejor (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Ajustes ▸ MÁS ▸ sección **«Acerca de»** (`ui/newui/AuraSettingsScreen.kt:417-425`) | Al tocarla se despliega en su sitio (el chevrón gira) y enseña sus dos filas, **«Actualizaciones»** → `settings/update` y **«Acerca de»** → `settings/about`, como las secciones de arriba; solo una abierta a la vez. Antes el toque no hacía nada. Las demás secciones de MÁS (Apariencia, Estadísticas, Registros, Comentarios) tienen una sola fila y siguen navegando al tocarlas | 857 |
| Hoja de la cuenta ▸ desplegable de sincronización: **«Estado y programación de la sincronización»** (`ui/screens/SettingDialoge.kt:395`) | Misma fila, misma descripción y mismo destino (`settings/ytm_sync`); antes se llamaba «Programar sincronización» | 858 |
| Ajustes ▸ **Cuentas y sincronización** ▸ **«Estado y programación de la sincronización»** — desc. «Cada 3 días por defecto, o elige cuándo» (`ui/newui/AuraSettingsScreen.kt:213-220`) | **Fila nueva**, detrás de «Cuentas» → `settings/ytm_sync` (la pantalla con los números por categoría, la sincronización automática y la última sincronización). Sale también sin sesión: la pantalla explica el inicio de sesión y lo ofrece. Los títulos de las filas desplegadas de Ajustes pueden ocupar dos líneas (antes una, cortada con «…»), para que este nombre se lea entero en una pantalla estrecha | 858 |
| Ajustes ▸ buscar: «Sincronizar desde tu cuenta de Google» y «Sincronización automática», sección «Sincronización con la cuenta» (`ui/screens/settings/SearchableSettings.kt:585-586`) | Resultados nuevos → `settings/ytm_sync`. La fila nueva de Ajustes también sale al buscar «estado», «programación» o «sincronización» | 858 |
| Reproductor Aura > fila del artista: chip **Suscribirme / Suscrito** (`ui/newui/AuraPlayer.kt:1826-1871`) | Sin cambios; solo se aclara cuándo se ve: la fila de acciones del artista está cerrada y se abre **tocando la línea del artista** bajo el título (`:1748-1752`); ahí sale el chip en las dos formas del reproductor, con o sin sesión. El menú ⋮ tiene «Ver artista» pero no «Suscribirme» | 859 |

## Anexo 2026-11-25 (fila 860): «Suscribirme» también en el menú ⋮ del reproductor (no se quitó ni se ocultó nada)

| Dónde | Qué hay ahora | Fila del registro |
|---|---|---|
| Reproductor Aura > menú ⋮ (el de la barra de la cola y el de la cabecera de la cola abierta) > losa fija: **«Suscribirme» / «Suscrito» / «Suscrito a N de M»** (`ui/newui/AuraPlayerMenu.kt:431-469`) | **Fila nueva**, justo detrás de «Ver artista» y antes de «Ver álbum». Mismos textos que el chip (R.string.subscribe / subscribed / player_artists_some_subscribed); icono «+», o «✓» en verde azulado cuando se sigue a todos. Un artista: conmuta ahí mismo y la fila cambia a «Suscrito» (si el canal se halló por nombre, antes sale el mismo «¿Suscribirte a X?» del chip); varios: se cierra el menú y se abre el mismo selector del chip, con «Suscribirme / Suscrito» por artista. Solo si la canción tiene algún artista con nombre y sigue sonando la canción del menú. Responde solo a un toque (un desplazamiento del menú no suscribe) | 860 |
| Reproductor Aura > fila del artista: chip **Suscribirme / Suscrito** (`ui/newui/AuraPlayer.kt:1837-1885`) | Sin cambios: mismo sitio, mismo texto, mismo toque. La fila nueva del menú usa su misma función (`followArtistFromPlayer`, a través de `PlayerFollowDoor`) | 860 |

## Anexo 2026-11-25 (fila 867): textos sin «YouTube» donde el nombre no es funcional — Fase 3a (no se quitó ni se ocultó nada)

Solo cambia el **texto** (español de `values-es`, que también hereda es-419 por la fila 784; entre paréntesis el inglés de `values`). Mismas claves, mismos sitios, mismas condiciones. Las filas de este inventario que todavía citan el texto anterior (§ pantalla de error del reproductor, diálogo **Eliminar lista**, «Sus listas de reproducción de YouTube» de Inicio, Revisar suscripciones, resumen de la sincronización, estados «Sin sesión de YouTube» / «Lista sincronizada con YouTube») quedan corregidas por esta tabla. Se mantienen a propósito, porque el usuario tiene que encontrar, abrir o elegir algo llamado YouTube: `open_links_youtube_title`, `open_links_prompt_body`, `migrate_apple_intro`, `listen_on_youtube_music` (sin uso), `playback_error_age_restricted` (verificar la edad en youtube.com), `import_from_youtube` / `import_youtube_playlist_title` / `import_youtube_playlist_hint` (se pega un enlace de YouTube), `youtube_url_column` (columna del CSV con enlaces de YouTube) y `login_manual_cookie_body` (la cookie se copia de music.youtube.com).

| Clave | Dónde se ve | Antes → ahora |
|---|---|---|
| `not_logged_in_youtube` | Aviso al activar «Sincronizar lista» sin sesión (`ui/component/CreatePlaylistDialog.kt`) | «No has iniciado sesión en YouTube» → **«No has iniciado sesión con tu cuenta de Google»** (Not logged in to YouTube → You are not signed in with your Google account) |
| `send_playback_metrics_description` | Ajustes ▸ Scrobbling ▸ «Enviar métricas de reproducción a Google» y su resultado en la búsqueda de Ajustes | «…informa a los servidores de YouTube qué se reprodujo…» → **«…informa a los servidores de Google qué se reprodujo…»** (YouTube's servers → Google's servers) |
| `feedback_howto_body` | Ajustes ▸ Comentarios ▸ instrucciones | ejemplo «…en una playlist de YouTube desde Inicio» → **«…en una playlist en línea desde Inicio»** (a YouTube playlist → an online playlist) |
| `decryption_library_newpipe_desc` | Sin uso en la app hoy (ninguna referencia `R.string`) | «…con los cambios de YouTube…» → **«…con los cambios del proveedor de streaming…»** |
| `device_sync_library_desc` | Ajustes ▸ Sincronizar dispositivos ▸ biblioteca | «…Mientras estén conectados, YouTube no los sincroniza» → **«…tu cuenta de Google no los sincroniza»** |
| `ytm_upload_incomplete_summary` | Estado y programación de la sincronización ▸ resumen en rojo (fila 841) | «YouTube no devolvió entera alguna de tus listas…» → **«Tu cuenta de Google no devolvió entera alguna de tus listas…»** |
| `playback_error_not_available` | Reproductor ▸ mensaje de error | «YouTube no ofrece esta canción…» → **«El catálogo en línea no ofrece esta canción…»** |
| `playback_error_access_rejected` | Reproductor ▸ mensaje de error | «YouTube rechazó esta canción…» → **«El catálogo en línea rechazó esta canción…»** |
| `your_youtube_playlists` | Inicio ▸ encabezado de las listas de la cuenta (Inicio clásico y Aura) | «Sus listas de reproducción de YouTube» → **«Tus listas de la nube»** (Your YouTube playlists → Your cloud playlists) |
| `delete_playlist_from_youtube_too` | Diálogo **Eliminar lista** (menú de la lista y pantalla de lista local) | «Eliminar también de YouTube» → **«Eliminar también de tu cuenta de Google»** |
| `delete_playlist_only_local_note` | Diálogo **Eliminar lista** de una lista solo de Aura | «…con tu cuenta de YouTube…» → **«…con tu cuenta de Google…»** |
| `delete_playlist_youtube_failed` | Aviso tras eliminar | «…pero YouTube rechazó eliminarla de tu cuenta.» → **«…pero tu cuenta de Google rechazó eliminarla.»** |
| `login_manual_cookie_title` | Título del diálogo de cookie manual (inicio de sesión de Google **y** de Spotify, que usaba este mismo título) | «Pegar cookie de YouTube» → **«Pegar cookie»** (Paste YouTube cookie → Paste cookie) |
| `sub_cleanup_desc` | Ajustes ▸ Cuentas ▸ Revisar suscripciones (y la búsqueda de Ajustes) | «…las suscripciones de YouTube que…» → **«…las suscripciones de tu cuenta de Google que…»** |
| `sub_cleanup_intro`, `sub_cleanup_pending_badge`, `sub_cleanup_confirm_message`, `sub_cleanup_confirmed_badge`, `sub_cleanup_resend_badge`, `sub_cleanup_incomplete` | Revisar suscripciones: texto de arriba, marcas de cada fila, diálogo «¿Quitar N suscripciones?» y aviso de lista incompleta | «tu cuenta de YouTube» / «YouTube» → **«tu cuenta de Google»** en los seis |
## Anexo 2026-11-25 (fila 868): fase 3b, textos escritos en Kotlin sin «YouTube» donde no hace falta (no se quitó ni se ocultó nada)

Solo cambian palabras: mismo sitio, mismo toque, misma clave de ajustes y mismo código de `ActionId`. Los textos de `res/values*` son de otro paquete de esta beta.

| Dónde | Antes → ahora | Fila del registro |
|---|---|---|
| Ajustes ▸ Contenido: título del grupo (`ui/screens/settings/ContentSettings.kt:691`) | «Configuración de YouTube» → «Configuración del catálogo en línea» | 868 |
| Ajustes ▸ Contenido: fila que despliega los filtros (`ContentSettings.kt:695`, `UI.SETCONT.YOUTUBE_OPTIONS`) | «Opciones de YouTube» → «Opciones del catálogo en línea» (la descripción «Filtros, videos cortos y detalles de artista» no cambia) | 868 |
| Ajustes ▸ Acerca de ▸ «Radar de novedades» (`ui/screens/settings/AboutScreen.kt:82`) | «…sin ella, YouTube solo da el año…» → «…sin ella, el catálogo en línea solo da el año…» | 868 |
| Ajustes ▸ Acerca de ▸ «Sincronizar una playlist a mano» (`AboutScreen.kt:99`) | «…vinculada a tu cuenta de YouTube…» → «…vinculada a tu cuenta de Google…» | 868 |
| Ajustes ▸ Acerca de ▸ «Podcasts» (`AboutScreen.kt:102`) | «…sin depender de YouTube…» → «…sin depender del catálogo en línea…» | 868 |
| Ajustes ▸ Acerca de ▸ «Descifrado de reproducción que se repara solo» (`AboutScreen.kt:146`) | «Cuando YouTube cambia su reproductor…» → «Cuando el catálogo en línea cambia su reproductor…» | 868 |
| Estado y programación de la sincronización: motivo de parada de la subida (`utils/LibraryUploadSync.kt:442`, se pinta en `ui/screens/settings/YtmSyncScreen.kt:658`) | «YouTube no está aceptando más suscripciones ahora mismo; se reintentará más tarde» → «Tu cuenta de Google no está aceptando más suscripciones ahora mismo; se reintentará más tarde» | 868 |
| **Se quedan como están, a propósito:** Acerca de ▸ «Búsqueda por voz y filtros» (`AboutScreen.kt:132`, «Si pegas un enlace de YouTube…»: el buscador solo reconoce enlaces de YouTube); el aviso de edad (`utils/AgeGateChain.kt:66`: la edad se confirma en youtube.com); la guía de Apple Music (`migration/…/AppleMusicGuide.kt:25`, `:37`: la página de Apple pide elegir YouTube Music como destino); `settings/AccountSettingsScreen.kt:233`, `:340` (pantalla sin ruta, no se ve; ver «Visto, sin tocar» de la fila 868) | Sin cambios | 868 |

## Anexo 2026-11-25 (fila 870): Fase 1.3, nada sale cortado — textos de una línea, diálogos de alto fijo y letra grande (no se quitó ni se ocultó nada)

Solo cambia **cómo termina** un texto que no cabe o **cuánto mide** un hueco cuando no cabe lo que lleva: mismos textos, mismos sitios, mismos toques. Con la letra al 100 % y en un móvil normal todo se ve igual que antes.

| Dónde | Antes → ahora | Fila del registro |
|---|---|---|
| Insignias y chips de una línea: tipo sobre la carátula (`ui/newui/AuraContent.kt:1191`), «Hoy / Ayer / Esta semana / Este mes» y «E» de Novedades (`ui/newui/AuraNovedadesScreen.kt:808`, `:827`, `:1061`, `:1081`), chip de pestaña (`ui/newui/AuraPrimitives.kt:628`), tipo en Buscar ancho (`ui/newui/AuraSearchWide.kt:176`), «Buscar un ajuste» (`ui/newui/AuraSettingsScreen.kt:702`), «Eres el anfitrión» en Escuchar juntos (`ui/screens/ListenTogetherScreen.kt:757`), proveedor en el menú de letras (`ui/menu/LyricsMenu.kt:338`), «• meta» de la cabecera de los menús (`ui/component/NewMenuComponents.kt:266`), autor de las listas de la comunidad (`ui/screens/HomeScreen.kt:503`, la tarjeta la usa Inicio Aura), título de Actualizaciones (`echomusic/updater/echomusicupdater.kt:326`) | Cortados a media letra → terminan en «…» | 870 |
| Botones con texto corto: «Listo» del selector de salida de audio (`echomusic/AudioDeviceBottomSheet.kt:916`), «Mostrar más/menos» de descripciones (`ui/newui/AuraAlbumScreen.kt:1643`, `ui/newui/AuraCollectionScreens.kt:894`), «Editar / Listo» de los fijados de Biblioteca (`ui/newui/AuraLibraryPins.kt:336`), «Restablecer» del panel de letras (`ui/newui/AuraLyricsScreen.kt:663`), la acción «… ›» de la cabecera de cada estante de Novedades (`ui/newui/AuraNovedadesScreen.kt:720`), «Radio» de la cola (`ui/newui/AuraQueue.kt:1462`) | Una línea cortada → hasta **dos líneas** y después «…» (el botón crece en alto; ninguno tenía alto fijo) | 870 |
| Losas del panel de Buscar ancho (`ui/newui/AuraSearchDetailPane.kt:497`) | Ya admitían dos líneas; si no caben, terminan en «…» en vez de cortarse | 870 |
| Inicio de sesión de Google, Spotify y Amazon Music: botones de la barra de arriba («←», «Usar cuenta del teléfono», «Cookie manual», «Abrir en el navegador», «Ya inicié sesión») y título de Amazon (`ui/screens/YouTubeLoginActivity.kt:180`, `spotify/SpotifyLoginActivity.kt:157`, `migration/AmazonMusicLoginActivity.kt:130`, `:141`) | Una línea cortada → hasta dos líneas y «…»; el título de Amazon termina en «…» como los otros dos | 870 |
| Inicio de sesión de Spotify: segunda fila de la barra, **«Cookie manual»** y **«Abrir en el navegador»** (`spotify/SpotifyLoginActivity.kt:88`) | La barra medía 56 dp fijos y la primera fila ya los llenaba: la segunda fila **no se veía**. Ahora la barra mide lo que sus dos filas | 870 |
| Diálogo **Registros de reproducción** (Ajustes ▸ Contenido, `ui/component/PlaybackLogsDialog.kt:96`), **Región de los podcasts** (`ui/screens/PodcastScreen.kt:931`), **Usuarios bloqueados** de Escuchar juntos (`ui/screens/settings/integrations/ListenTogetherSettings.kt:303`) | La lista de alto fijo (400 / 360 / 280 dp) empujaba **Copiar/Borrar/Aceptar, Cerrar, Aceptar** fuera de una ventana baja (pantalla exterior del Fold en horizontal, letra grande). Ahora los botones se ven siempre; la lista conserva su alto si cabe y, si no, se acorta (ya se desplazaba) | 870 |
| Diálogo **Selector de color** (Ajustes ▸ Tema y Efecto cristal, `ui/component/ColorPicker.kt:215-220`) | Mismo contenido; si la ventana es baja, el cuerpo se desplaza y **Restablecer / Cancelar / Aceptar** siguen visibles (antes se salían) | 870 |
| Página de artista: «Canciones populares» y las páginas de 4 canciones (`ui/newui/AuraContent.kt:1315-1360`) | Cada fila tenía 66 dp fijos y con letra grande se cortaba la línea del artista; ahora la fila crece con la letra (al 100 % sigue midiendo 66 dp) | 870 |
| **No se tocan en este paquete** (con su motivo en la fila 870): `MainActivity.kt`, `ui/newui/AuraHomeScreen.kt`, `ui/newui/AuraTrackColumns.kt`, `ui/player/Thumbnail.kt` y `ui/component/Lyrics.kt` (medidas de ventana, paquete 1.1 / ola 2); `ui/screens/equalizer/axion/AxionEqScreen.kt` (ecualizador, regla 6); las losas rápidas de Inicio (`ui/newui/AuraHomeLayout.kt:267`, Inicio es de la ola 2); los botones de los pasos de bienvenida (paquete de la bienvenida) | Sin cambios | 870 |

## Anexo 2026-11-25 (fila 873): Fase 1.2, Ajustes en dos paneles en la pantalla ancha (no se quitó ni se ocultó nada)

Solo en una ventana ancha (panel de contenido ≥ 600 dp y alto ≥ 480 dp: la pantalla interior del Fold, una tableta). En el
móvil, en la pantalla exterior del Fold (también girada) y con el reproductor dividido dejando menos de 600 dp, Ajustes es
exactamente el de antes. Todas las filas, textos, toques y códigos de `ActionId` son los mismos.

| Dónde | Antes → ahora | Fila del registro |
|---|---|---|
| Ajustes (`settings`, `ui/newui/AuraSettingsScreen.kt:134`) en ventana ancha | Índice a todo el ancho → **índice a la izquierda** (40 % del ancho, entre 300 y 360 dp; mismos grupos, MÁS, búsqueda, «Interfaz nueva», flecha de volver) y **a la derecha el texto nuevo «Elige un ajuste de la lista»** (`settings_pane_pick`) hasta que se elige una página | 873 |
| Las 19 páginas que abre el índice (Reproductor, Sonido, Rendimiento, Contenido, Traducción con IA, Cuentas, Estado y programación de la sincronización, Scrobbling, Almacenamiento, Ajustes de Escuchar juntos, Sincronizar dispositivos, Servicios Aura, Copias, Privacidad, Apariencia, Registros, Comentarios, Actualizaciones, Acerca de) y 7 que se abren desde ellas (Tema, Efecto cristal, Romanización, Ocultos, Auto-EQ, Revisar suscripciones, Borrados retenidos) | Abrían encima a todo el ancho → se abren **en el panel derecho**, con el índice a la izquierda y su fila (o la de su página madre) **resaltada en turquesa** (TalkBack la lee como seleccionada). La página es la misma, con su barra de arriba, su flecha y sus diálogos; su barra se pliega con el scroll de la página, no con el del índice | 873 |
| Elegir otra fila del índice con una página abierta | Apilaba la página nueva encima → **sustituye** a la del panel derecho (Atrás ya no recorre todas las páginas vistas). Elegir la que ya se ve no hace nada | 873 |
| Búsqueda de Ajustes en ventana ancha | Igual: sus resultados abren la página en el panel derecho, desplazada hasta la fila y con el destello de siempre; el texto buscado, el grupo abierto y el punto hasta el que se bajó el índice se conservan al elegir | 873 |
| Atrás (gesto, botón o flecha) en ventana ancha | Igual que antes: desde una página vuelve a Ajustes (índice con el panel derecho vacío) y desde ahí sale de Ajustes | 873 |
| Cambio de página dentro de Ajustes en ventana ancha | Barrido de pantalla completa → **sin animación** (solo cambia el panel derecho). Entrar y salir de Ajustes conserva su barrido | 873 |
| Siguen a pantalla completa también en ventana ancha | Ecualizador, Importar de Spotify, Términos, Política de privacidad, Novedades, Descifrado de reproducción, Estadísticas, Migrar listas, Escuchar juntos (pantalla principal), Suscripción Pro, y cualquier página en su modo de bienvenida o abierta desde «Conecta tu música» (también «Restaurar copia») | 873 |

## Anexo 2026-11-25 (fila 874): Fase 1.2, diálogos y hojas centrados en la pantalla ancha (no se quitó ni se ocultó nada)

Solo en una ventana ancha (≥ 600 dp de ancho y ≥ 480 dp de alto). En el móvil y en la pantalla exterior del Fold, todo igual.

| Dónde | Antes → ahora | Fila del registro |
|---|---|---|
| Diálogos que salen como ventana propia (`DefaultDialog`: confirmaciones de Ajustes, «Crear lista» abierto desde «Añadir a lista», los `AuraAlertDialog` —inicio de sesión de Last.fm, tempo y tono…—, `ui/component/Dialog.kt:168`) | Ocupaban todo el ancho de la pantalla interior menos 24 dp → **tarjeta centrada de hasta 520 dp**, el mismo ancho que esos diálogos tienen cuando salen dentro de la ventana | 874 |
| Listas en diálogo como ventana propia (`ListDialog`, `Dialog.kt:368`) | Todo el ancho → **tarjeta centrada de hasta 460 dp**, como la lista dentro de la ventana | 874 |
| Hojas y menús (`BottomSheetMenu`, `BottomSheetPage`, hojas de Material, búsqueda rápida) y diálogos dentro de la ventana | Sin cambios visibles: ya eran tarjetas centradas con tope. Ahora deciden «ventana ancha» y su alto máximo en ancho con la misma medida de la ventana que el resto del cromo ancho, así que nunca sale una tarjeta sobre el cromo de móvil ni al revés. En el móvil, el alto máximo de las hojas (85 %) y de la búsqueda rápida (72 %) sigue midiéndose como siempre | 874 |
## Anexo 2026-11-25 (filas 875-876): Fase 1.4a, Biblioteca en columnas y detalle en dos columnas en ventana ancha (no se quitó ni se ocultó nada)

En una ventana compacta (móvil, pantalla exterior del Fold7, cualquier ventana de menos de 600 dp) **todo se ve exactamente como antes**. Solo cambia la COLOCACIÓN en ventanas anchas: mismos elementos, mismos textos, mismos toques y menús.

| Dónde | Antes → ahora | Fila del registro |
|---|---|---|
| Biblioteca ▸ Canciones, Álbumes, Artistas y Listas, **vista de lista** (`ui/newui/AuraLibraryTabs.kt`) | Una sola columna de filas a todo el ancho → desde 800 dp de panel, **2 columnas** de filas (3 desde 1200 dp); una ventana baja (< 480 dp de alto: un móvil tumbado) sigue en una columna. Siguen arriba, a todo el ancho: subfiltros, orden, buscador, recuento, interruptor lista/cuadrícula, aleatorio y las losas Me gusta/Exportados. La vista de cuadrícula no cambia | 875 |
| Biblioteca ▸ hub ▸ **Fijados en vista de lista** (`AuraLibraryTabs.kt`, `AuraLibraryHub`) | Igual que arriba: 2-3 columnas de las mismas filas (tipo, toque, ⋯). **«Editar»** (arrastrar para reordenar y ✕) sigue en una sola columna | 875 |
| «Añadir a lista» (los dos selectores), fila amplia con portada de 72 dp (`ui/component/ListItemSizing.kt`) | Se activaba desde 560 dp de ventana; ahora desde 600 dp, la misma línea que el resto de la app. Entre 560 y 599 dp sale la fila normal (portada de 48 dp), con el nombre entero como siempre | 875 |
| Página de **álbum / EP / sencillo**, **lista local**, **lista en línea**, **artista** y las colecciones automáticas (**Me gusta, Exportados, Descargado, Mi top, En caché**) (`ui/newui/AuraDetailColumns.kt`) | Desde 720 dp de panel (y sin ser una ventana baja): la cabecera de móvil (portada a sangre con su ✎, vídeo o lienzo, título, artista, línea de datos, Reproducir/Aleatorio/descargar/⋯/buscar, «Aleatorio mejorado», «Acerca de», estadísticas y botones del artista) queda en una **columna izquierda** (40 % del panel, entre 320 y 430 dp) que no se va al bajar; a la derecha, **las canciones y los estantes** (otras versiones, más del artista, también te puede gustar, aparece en, tarjetas de Descargado, «Añadir música», sugeridas, artistas destacados) con su propio desplazamiento. La barra flotante de arriba (atrás, título, compartir, ⋯, modo selección) y el desplazador rápido son los mismos. Entre 560 y 719 dp sigue la cabecera ancha de siempre (portada al lado del título); por debajo, la de móvil | 876 |
| Esas mismas páginas mientras **cargan, fallan, están vacías o se busca** dentro | Sin cambios: una sola columna como antes | 876 |
| Columna izquierda de álbum y artista con el **lienzo animado** o el **vídeo de fondo** sonando | El vídeo se ve entero, con su oscurecido y su disolvencia, pero **sin el cristal borroso** de la parte baja (como en la cabecera ancha de 560-719 dp, que tampoco lo tenía): esa columna no sale de pantalla y el cristal re-desenfocaba cada fotograma. Con portada fija el cristal sigue; en el móvil no cambia nada | 876 |
## Anexo 2026-11-25 (filas 877 y 878): Fase 1.4b, Inicio, Búsqueda, Estadísticas y Novedades en pantallas anchas, cámara en horizontal y posturas del plegable (no se quitó ni se ocultó nada)

Mismos textos, mismos botones, mismos toques y mismas rutas. En la pantalla exterior del Fold (y en cualquier móvil en vertical) con la letra al 100 % todo se ve igual que antes; lo único que cambia en compacto es que con letra grande las losas de Inicio crecen en vez de cortar el texto, y que cuatro textos de una línea terminan en «…» en vez de cortarse.

| Dónde | Antes → ahora | Fila del registro |
|---|---|---|
| Inicio ▸ las cuatro losas de acceso rápido («Me gusta», «Descargado», «Mi top», aleatorio) y «Pedir música» (`ui/newui/AuraHomeLayout.kt:169`, `:283-311`) | 72 dp fijos: con letra grande el subtítulo (nº de canciones, qué hace el aleatorio) se cortaba → la tarjeta crece con la letra, todas a la misma altura; al 100 % siguen en 72 dp y el bloque de color conserva su ancho | 877 |
| Inicio sin conexión ▸ sus losas (`OfflineTileCard`, `ui/screens/OfflineHome.kt:694-706`) | Lo mismo: con letra grande el nº de descargas se cortaba → crecen con la letra como las de Inicio; al 100 %, igual | 877 |
| Inicio ▸ insignias de tipo/calidad de las tarjetas (`ui/newui/AuraHomeScreen.kt:1130`, `:2096`, `:2248`) y la marca «AURA Hi-Res» de la barra (`MainActivity.kt:2207`) | Si no caben, terminan en «…» en vez de cortarse a media letra | 877 |
| Inicio y Novedades ▸ carrusel ancho (`AuraHomeScreen.kt:1838`, `ui/newui/AuraNovedadesScreen.kt:328`) | Misma regla (≥ 560 dp de ancho y alto ≥ 480 dp), ahora medida con la misma ventana que el resto del cromo ancho; en el Fold no cambia cuál se ve | 877 |
| Inicio ▸ «aún no hay nada» y «sin conexión» (`AuraHomeScreen.kt:907`, `:1590`); Novedades ▸ «Estás al día» / «no hay novedades» con «Reintentar» (`AuraNovedadesScreen.kt:386`) | En pantalla ancha la frase ya no cruza toda la ventana: centrada y como mucho 560 dp; en un móvil, igual | 877 |
| Todas las pantallas, en horizontal con la cámara a un lado (`MainActivity.kt:2705-2708`, `:2745-2752`) | El contenido y las cabeceras de detalle (álbum, artista, listas, colecciones) dibujaban bajo la cámara → se apartan juntos de ella, alineados con la barra superior, solo en el lado que toca el borde de la ventana (no junto al riel, a un panel lateral ni al reproductor dividido); en vertical, igual | 877 |
| Modo Ambiente, en horizontal con la cámara a un lado | Sin cambio: el resplandor llega a todos los bordes, también bajo la cámara, y la portada y las letras se apartan de ella como siempre (`AmbientModeScreen.kt:127`) | 877 |
| Buscar ▸ resultados, sugerencias y búsqueda de Biblioteca con el panel de detalle, en el plegable medio abierto como un libro (`ui/newui/AuraSearchWide.kt:529-577`) | El pliegue partía la lista de resultados (detalle al ~46 %) → la lista en una página y el detalle en la otra; mientras la pantalla entra o sale deslizándose conserva la división que tenía y se coloca en el pliegue al terminar; abierto del todo, plegado o sin pliegue, la división de siempre | 878 |
| Letras ▸ «Compartir como imagen» (`ui/component/Lyrics.kt:2714-2715`) | Sin cambio visible: la imagen sigue siendo de 2160 × 2160; solo se corrige el tamaño que se le pasaba (estaba multiplicado dos veces por la densidad) | 878 |
| **No cambia, con motivo (fila 878):** Inicio, Estadísticas y Novedades con el plegable en mesa o libro (listas que se desplazan: cada fila cruza el pliegue al desplazarse) y el reproductor en mesa (propuesta en la fila 878; `AuraPlayer.kt` fuera de este paquete) | Sin cambios | 878 |

## Anexo 2026-11-26 (fila 890): Fase 5.1, la nube privada — conectar OneDrive y Dropbox (no se quitó ni se ocultó nada)

| Qué | Cambio | Fila |
|---|---|---|
| Ajustes ▸ **Cuentas y sincronización** ▸ **«Nube (OneDrive y Dropbox)»** — desc. «Escucha la música de tu OneDrive o tu Dropbox» (`ui/newui/AuraSettingsScreen.kt`) | **Fila nueva** tras Scrobbling → `settings/cloud` (sección 18.16c); en pantalla ancha se abre en el panel derecho (`AURA_SETTINGS_PANE_ROUTES`). La búsqueda de Ajustes encuentra la fila del índice, «Conectar OneDrive», «Conectar Dropbox» y el texto de la página | 890 |

## Anexo 2026-11-26 (fila 891): Fase 5.2, carpetas de música de la nube y su índice (no se quitó ni se ocultó nada)

| Qué | Cambio | Fila |
|---|---|---|
| Nube ▸ **«Elegir carpetas de música»** (una fila por cuenta conectada) y su diálogo (Subir, «Toda la nube» / «Esta carpeta», carpetas con casilla, Guardar / Cancelar) | **Nuevo** (sección 18.16c). La búsqueda de Ajustes lo encuentra | 891 |
| Nube ▸ **«Actualizar música de la nube»** | **Nuevo** (sección 18.16c), con lo que encontró la última vez. La búsqueda de Ajustes lo encuentra | 891 |
| Biblioteca ▸ **Local** y la carpeta «Local» de Android Auto | **Sin cambio visible:** siguen listando solo los archivos del móvil; las canciones de la nube (que se guardan como música propia) se apartan a propósito para que el número del escaneo siga cuadrando (fila 855) | 891 |
| Reproductor ▸ botón **Descargar** con una canción de la nube | **Cambia lo que hace:** antes la daba por «Descargada» y no hacía nada (la tomaba por un archivo del móvil); ahora la descarga como cualquier canción en línea, con su progreso y su «Descargado». Nada se quita ni se oculta | 893 |
| «Descargar» del menú de canción, de un álbum o de una lista con canciones de la nube | **Sin cambio visible:** el mismo botón; ahora la descarga funciona (antes fallaba) y la canción aparece en «Descargado» y en la tarjeta de Inicio | 893 |
| **«Compartir»** (botón del reproductor, menú «Más» del reproductor, rejilla del menú de canción, menú de una canción de la cola, menús del reproductor clásico) y el grupo **«Compartir» / «Exportar»** del menú de canción y de los menús del reproductor clásico, con una canción de la NUBE | **No se ofrecen para una canción de la nube** (siguen igual para todas las demás): no tiene enlace del catálogo ni archivo en el móvil, y antes mandaban un enlace roto que dejaba ver el nombre de la cuenta, o no hacían nada. Nunca existieron para la nube, así que nada que funcionara se pierde. Pendiente: compartir el archivo de una canción de la nube | 893 |
| Artista ▸ **«En tu móvil» / «En tu nube»** | **Nuevo** (sección 17.2.1): con canciones de los dos orígenes, las del móvil y las de la nube en secciones separadas; con uno solo, «Canciones» como antes. Nada se oculta: cada copia sigue en la lista; al tocar una suena la mejor copia de esa canción (y «Aleatorio» usa una copia por canción) | 894 |
| Búsqueda de la Biblioteca | **Sin cambio visible:** encuentra también las canciones, álbumes y artistas de la nube | 894 |

## Anexo 2026-11-27 (filas 900 y 901): Fase 8, sincronización diferencial entre aparatos (no se quitó ni se ocultó nada)

| Qué | Cambio | Fila |
|---|---|---|
| Aviso **«Este dispositivo aún tenía N elementos que tus otros dispositivos ya habían quitado; no los quité aquí por seguridad.»** con el botón «Revisar» (toda la app, `MainActivity`, el mismo aviso de abajo de la fila 807) | **Nuevo texto** (`device_sync_held_notice_new_here`, inglés y español): sale una vez cuando un aparato recién emparejado (o que cambia de sala) trae cosas que los otros ya habían quitado; en vez de borrarlas, quedan en «Borrados retenidos» (Aplicar / Descartar, la misma pantalla). El aviso de un borrado masivo («Otro dispositivo quitó N elementos de golpe…») no cambia | 901 |
| Listas propias: **orden de las canciones** | **Cambia lo que hace:** al reordenar una lista en un aparato, el otro la muestra en el mismo orden (antes las canciones nuevas iban al final y el orden no viajaba). Sin botones nuevos | 900 |
| Ajustes ▸ Sincronizar dispositivos (estado «Sincronizado», pendientes, «Borrados retenidos») | **Sin cambio visible:** las posiciones de las canciones no cuentan como elementos ni como borrados | 900 |
| Aviso **«Tu biblioteca sincronizada está llena: los cambios nuevos de este dispositivo no llegan a tus otros dispositivos.»** (toda la app, `MainActivity`, por `DeviceSyncHub.notice`) | **Nuevo texto** (`device_sync_room_full`, inglés y español): sale una vez por conexión cuando la sala del Worker está llena (150 000 elementos) y rechaza altas nuevas de este aparato; esas altas siguen pendientes aquí (no se pierde nada) y se vuelven a ofrecer en la siguiente conexión o al cabo de una hora | 900 |

## Anexo 2026-11-27 (fila 905): Fase 9, limpiar los artistas que no siguió el usuario (no se quitó ni se ocultó nada)

| Qué | Cambio | Fila |
|---|---|---|
| Revisar suscripciones ▸ sección **«N artistas seguidos solo en Aura»** + texto «Los añadió una importación (Spotify, Tidal o Deezer) y nunca los confirmaste. Quitarlos solo cambia Aura: tu cuenta de Google no se toca y puedes deshacerlo.» (`ui/screens/settings/SubscriptionCleanupScreen.kt:123`, `localFollowSection`) | **Nuevo**, encima de la lista de la cuenta; el título y el texto solo salen si hay alguno (con solo un «Deshacer» pendiente o un fallo al quitar, sale solo esa línea). En cualquier estado de la lista de la cuenta (cargando, sin sesión, fallo, lista). Solo lista lo que siguió una importación hecha con esta versión o una posterior (`ImportFollowsWrittenByImportKey`): nunca lo elegido al empezar, lo seguido sin sesión ni lo que trae una copia restaurada | 905 |
| **Seleccionar todos (N)** / **Seleccionar los sugeridos (N)** / **Quitar la selección** (en fila que se parte en dos si no cabe) y **Quitar N de Aura** → vista previa | **Nuevos**; deshabilitados sin sugeridos / sin selección / mientras se escribe | 905 |
| Fila de artista seguido solo en Aura: casilla, avatar, nombre, «Probablemente no lo seguiste tú» (si no hay ninguna escucha, me gusta, lista ni biblioteca) + «Lo añadió una importación; sin confirmar» (+ «Sin me gusta, fuera de tus listas y de tu biblioteca, casi sin escuchas» en los sugeridos) | **Nueva**, una por canal, sugeridos primero | 905 |
| Diálogo **«¿Quitar N artistas de Aura?»** — «Solo cambia Aura: dejas de seguirlos aquí y salen de Biblioteca ▸ Artistas. Tu cuenta de Google no se toca. Puedes deshacerlo.» + «Estas son las que se quitarán:» con los nombres (lista que se desplaza, 240 dp como mucho) + **Quitar de Aura** / **Cancelar** | **Nuevo** (`SubscriptionCleanupScreen.kt:386`) | 905 |
| «N artistas quitados de Aura» + **Deshacer** | **Nuevo**, tras quitar; el número es el de la última limpieza aunque se salga y se vuelva a entrar a la pantalla (vive junto al deshacer, no en la pantalla); desaparece al deshacer (o si el sistema cierra la app) | 905 |
| «No se pudieron quitar. No ha cambiado nada; inténtalo de nuevo.» (en rojo) | **Nuevo**, solo si «Quitar de Aura» no pudo escribir nada; el «Deshacer» anterior, si lo había, se queda | 905 |
| «No se pudieron leer los artistas seguidos solo en Aura.» + **Reintentar** | **Nuevo**, solo si falla esa lectura | 905 |
| Diálogo **«¿Quitar N suscripciones?»** (cuenta) | **Añade** «Estas son las que se quitarán:» y los nombres de exactamente lo que se va a quitar, debajo del texto de siempre (`SubscriptionCleanupScreen.kt:371`); botones y comportamiento iguales | 905 |
| Ajustes ▸ Cuentas ▸ «Revisar suscripciones» | **Sin cambio**: sigue saliendo solo con sesión iniciada | 905 |

## Anexo 2026-11-27 (fila 906): Fase 9, «Tu gusto» y su IA apagada hasta aceptar (no se quitó ni se ocultó nada)

| Qué | Cambio | Fila |
|---|---|---|
| Ajustes ▸ Traducción de letras con IA ▸ grupo **«Tu gusto»** con la fila **«Tu gusto»** — desc. «Un resumen de lo que escuchas, hecho en tu móvil. IA opcional, apagada hasta que la aceptes» (`ui/screens/settings/AiSettings.kt:491-502`) | **Nueva**, entre «Recomendado para ti (IA)» y «Proveedor» → `settings/ai/taste`; en pantalla ancha se abre en el panel derecho con «Traducción de letras con IA» resaltada. La búsqueda de Ajustes la encuentra | 906 |
| Pantalla **«Tu gusto»** (`ui/screens/settings/TasteScreen.kt`): Atrás; «Leyendo tus escuchas…» mientras carga; «Aún no has escuchado lo suficiente en Aura para resumir tu gusto.» sin historial | **Nueva** | 906 |
| «Resumen»: párrafo «Lo que más suena en tu Aura: …. Tus artistas de cabecera: …. Tu década: Años 1990.» (solo las frases con datos), etiquetas (géneros, décadas, artistas; no se pueden tocar) y «Hecho en tu móvil con tus escuchas. No se envía nada.» | **Nuevo**, siempre que haya historial; no usa la red | 906 |
| «Con IA (opcional)»: sin permiso, «Apagada. La IA puede escribir un resumen más personal; antes verás exactamente qué se enviaría.» + **Ver qué se envía y activarla** | **Nuevo** (estado por defecto) | 906 |
| Diálogo **«Antes de usar la IA»** — lo que se envía (hasta 8 artistas y sus escuchas, hasta 5 géneros, hasta 4 décadas, el idioma), lo que no (fechas u horas, títulos, cuenta, correo, identificadores), que el servidor no guarda el contenido y la IP como mucho 48 h, «Lo que se enviaría ahora: …» con los nombres y números reales + **Aceptar** / **Ahora no** | **Nuevo** (`TasteScreen.kt:168`) | 906 |
| Con permiso: **Describir con IA** (deshabilitado mientras pregunta), «Preguntando a la IA…», el párrafo y las etiquetas que escribió la IA + «Escrito por IA a partir de los números que aceptaste enviar.», o «La IA no respondió. Tu resumen de arriba sigue valiendo.» (en rojo), y **Retirar el permiso** | **Nuevo** | 906 |


## Anexo 2026-12-02: karaoke (quitar la voz en el teléfono) — orden del dueño (no se quitó ni se ocultó nada)

| Elemento | Dónde | archivo | Interacción | Condicional |
|---|---|---|---|---|
| Grupo **Karaoke**: qué hace y lo que exige (procesador, memoria, batería, calor; hasta 15 min; hasta 1 GB guardado) | Ajustes ▸ Ajustes del reproductor, antes de «Avanzado» | `ui/screens/settings/KaraokeSettings.kt` | solo lectura | siempre |
| Modelos **Ligero / Equilibrado / Mejor** — tamaño, memoria y velocidad; estado «Descargando… %», «Descargado», «En uso» | mismo grupo | `KaraokeSettings.kt` | tocar: si está descargado lo pone en uso; si no, abre el aviso | siempre |
| Aviso **«¿Descargar …?»** con su tamaño, la memoria que necesita, lo que exige y, si el teléfono tiene poca memoria, «puede que este modelo no funcione en él» — **Descargar** / **Cancelar** | diálogo | `KaraokeSettings.kt` | acción primaria / secundaria | al tocar un modelo no descargado |
| **Borrar modelos y canciones preparadas** (con lo que ocupan) | mismo grupo | `KaraokeSettings.kt` | acción destructiva | deshabilitado si no hay nada o mientras descarga |
| Interruptor **«Karaoke (sin voz)»** y su estado para la canción que suena («Preparando… %», «Sonando sin voz», «Elige un modelo…», «Demasiado larga…», «No se pudo preparar…») | Letra a pantalla completa (Aura), encima de los controles | `ui/newui/AuraLyricsScreen.kt` (`AuraKaraokeSwitch`) | conmutador | siempre; el estado solo con el interruptor encendido |

- **2026-12-02 (dueño: «que aproveche todos los recursos»)**: fila nueva **«Potencia máxima»** (interruptor, encendido de serie) en Ajustes ▸ Reproductor ▸ Karaoke, entre los modelos y «Borrar modelos y canciones preparadas». Encendido: todos los núcleos rápidos menos uno, el acelerador XNNPACK y tramos de 60 s; apagado («Ahorro»): lo de antes. En los dos, la parte ya preparada suena sin voz mientras se prepara el resto (si se prepara más rápido de lo que suena), y bajo la letra dice «Sonando sin voz» en vez de «Preparando… %» mientras eso ocurre. No se quitó ni se ocultó nada.

## Anexo 2026-12-02: ajustes que no hacían nada en Aura, quitados por orden del dueño («los ajustes que no hacen nada, elimínalos»)

Auditoría de cada interruptor hasta lo que de verdad se ejecuta hoy. Quitados (control y fila del buscador):
- Ajustes ▸ Rendimiento: **«Panel del reproductor a la izquierda»** y **«Mostrar el panel del reproductor»** — movían/ocultaban el `NowPlayingSidePanel` de la interfaz clásica, que en Aura nunca se dibuja (`showSideNowPlaying` exige el carril clásico).
- Ajustes ▸ Apariencia ▸ Liquid Glass: **«Color del texto sobre cristal»** (solo lo leía la barra flotante clásica) y el grupo **«Por componente»** (su único control visible, «Reproductor de cristal», estaba desactivado y nada lo leía; los otros dos ya estaban ocultos en Aura).
- Ajustes ▸ Apariencia ▸ Minirreproductor: la opción **«Liquid Glass»** del estilo de fondo — Aura la dibuja como «Brillo animado»; un valor guardado se muestra como «Brillo animado».
- Ajustes ▸ Apariencia ▸ Tema: las tarjetas **«Tema del sistema»** y **«Light»** (siempre desactivadas: Aura se dibuja en oscuro) y el texto que lo explicaba. Quedan «Dark» y «AMOLED».

Arreglado en lugar de quitado: **«Idioma de la aplicación»** en Android 13+ abría la pantalla de idioma del sistema, que la app ignoraba; ahora usa el selector propio en todas las versiones y aplica el idioma al momento.
| Fila **«Karaoke (sin voz)»** con interruptor (mismo ajuste que el de bajo la letra) | Menú ⋮ de la letra (`LyricsMenu`) | `ui/menu/LyricsMenu.kt` | conmutador | siempre |

## Anexo 2026-12-02: Inicio sin contenido repetido y con lo que ya trae la portada personalizada — orden del dueño

Orden del dueño: *«Inicio: recomiéndame qué contenido debe haber; no quiero contenido repetitivo»* y, sobre la propuesta,
*«aplica todo»* + *«todo lo que puedas tomar directamente de YouTube Music para el inicio — sin que la pantalla diga que viene
de YouTube Music — úsalo»*. Orden nuevo de Inicio (interfaz Aura): Pedir música y chips (igual) · Acceso rápido **con las
listas fijadas** · «Para ti» · «Seguir escuchando» · «Novedades de tus artistas» · «Tus mixes» · «Descubre» · «Favoritos
olvidados» · «Lo más escuchado este mes» · Recomendado (IA) · Tus podcasts · Listas de la cuenta · (solo sin «solo mi gusto»)
De la comunidad, secciones crudas sobrantes de la portada y Estado de ánimo y géneros. Un solo conjunto «ya mostrado» para
toda la pantalla, de arriba abajo: cada canción, álbum, lista o artista sale una vez y un estante que se queda con menos de
3 elementos se oculta (antes se rellenaba con los repetidos). Código: `ui/newui/AuraHomeScreen.kt` (`buildAuraHomeFeed`),
`ui/screens/HomeScreen.kt` (`computeHomeSections`), `viewmodels/HomeFeedRules.kt`, `viewmodels/HomeViewModel.kt`.

| Qué | Antes | Ahora |
|---|---|---|
| **Fijadas en inicio** (marcación rápida) | Estante propio de tarjetas, con pulsación larga → menú | **Fusionado** en el Acceso rápido: una baldosa más por lista fijada (portada en el bloque, «Fijadas en inicio» debajo del nombre); tocar abre la lista y la **pulsación larga abre el mismo menú** (quitar de inicio, etc.). Mismo ajuste `ShowSpeedDialKey` |
| **Para ti** (héroe) | Selecciones rápidas locales → lista IA → recientes | Primero la cuadrícula de canciones de la portada personalizada (con sesión); si no hay: selecciones locales → mix de la mañana/tarde/noche (con su título) → lista IA → recientes (fila 405). Mismo carrusel, puntos, ⋯ y «Reproducir todo» |
| **Reproducido recientemente** | Estante propio + Reproducir todo + pulsación larga | **Ya no es un estante**: solo es el último respaldo del héroe (fila 405). Lo reciente lo cubre «Seguir escuchando». Las canciones siguen en Historial |
| **Seguir escuchando** | Canciones, álbumes y artistas + Reproducir todo | Primero el estante «volver a escuchar» de la portada personalizada; si no, solo álbumes y artistas escuchados últimamente (sin canciones sueltas). Sin «Reproducir todo» (no hay canciones que reproducir); las tarjetas abren álbum/artista/lista y la pulsación larga abre su menú |
| **Novedades de tus artistas** | Se calculaba pero Aura no la dibujaba | **Se dibuja**: los estrenos del radar aún no escuchados (mismas reglas que Novedades); la tarjeta abre el lanzamiento y la pulsación larga su menú |
| **Mix diario 1-3** + **Tu mix de %s** | Estantes propios | Dentro de **«Tus mixes»**: primero el estante de mixes de la portada personalizada (listas `RDTMAK`/`RDAMPL`/`RDCLAK`); si no, hasta 3 mixes locales (los diarios y el de género, cada uno con su título, «Porque escuchas…» y «Reproducir todo»), sin canciones escuchadas en las últimas 48 h. Con el Modo Rendimiento, uno |
| **Mix de la mañana / de la tarde / de la noche** | Estante propio | Respaldo del héroe «Para ti» (se omite si el héroe viene de la portada) |
| **Similares a** | Hasta 3 filas | Dentro de **«Descubre»**: primero hasta 2 estantes más de la portada personalizada (sin título propio de la portada); si no, hasta 2 filas «Similares a…» con su cabecera navegable y «Reproducir todo». En ambos casos sin canciones de la biblioteca ni escuchadas en 48 h |
| **Top diario** (fila 513) y **Canciones del momento** (fila 517) | Dos estantes | **Quitados** y sustituidos por **«Lo más escuchado este mes»** (últimos 30 días, 12 tarjetas, «Reproducir todo»; tocar una reproduce la lista desde ella). «Mi top» sigue en el Acceso rápido |
| **Tus podcasts** | Bajo el héroe | Igual, más abajo (tras «Lo más escuchado este mes» y la lista IA) |
| Secciones crudas de la portada | Todas (solo sin «solo mi gusto») | Igual, menos las que ya usan las secciones de arriba |
| Recarga | Al volver, el Inicio del mismo día no se recargaba | Igual, y además la portada y los mixes se recargan al volver a Inicio pasadas 4 h (sin temporizador). Deslizar para actualizar sigue |

## Anexo 2026-12-02: reproductor estilo Tidal y restos clásicos — orden del dueño (no se quitó ni se ocultó nada)

Orden del dueño (2026-12-02): «Reproductor estilo Tidal (5)» y «Quitar restos clásicos (9)». Lo que cambia de sitio se
**mueve**, no se quita.

| Dónde | Qué hay ahora | Dónde estaba antes |
|---|---|---|
| Reproductor Aura ▸ cabecera (arriba de la portada) | **Insignia de calidad** tocable para TODA canción: `MAX` (más de 16 bit o más de 48 kHz, lo que antes era «◆ HI-RES»), `CD` (sin pérdida a 16 bit y 44,1–48 kHz conocidos) o el códec (`OPUS`, `AAC`, `MP3`, o `FLAC` mientras no se conoce la profundidad). Solo con «Mostrar códec en el reproductor» activo, como antes | «◆ HI-RES», solo por encima de CD |
| Reproductor Aura ▸ cabecera, al tocar la insignia | Se despliega debajo: formato · bits · frecuencia (`FLAC · 24 BIT · 96 kHz`, mismos colores) y `EQ ON/OFF · V.SEGURO ON/OFF`; otro toque lo pliega (código de registro `UI.PLR.QUALITY_BADGE`) | Formato: fila bajo el título. EQ/V.SEGURO: entre los dos tiempos de la barra |
| Reproductor Aura ▸ fila bajo el título | Sigue la fila única con «Pantalla» (TV), el chip Vídeo/Canción y el de crossfade; ya sin el formato (pasó a la insignia) | — |
| Reproductor Aura ▸ entre los tiempos de la barra | `EQ · V.SEGURO` siguen aquí **solo cuando no hay insignia** («Mostrar códec» apagado), para que nunca se pierdan | Siempre aquí (pantallas no compactas) |
| Reproductor Aura, ventana ancha | Sin cambios: la barra `EQ · V.SEGURO · −1.0 dBFS` bajo los controles sigue; la insignia también la repite al desplegarla | — |
| Fondo del reproductor a pantalla completa | Ya no late con la música (se quitó el pulso de ritmo y su captura de audio); los colores de la portada se mueven más despacio y respiran menos (35 % del movimiento; los lóbulos de «Brillo animado» y el giro de «Malla viva» tardan 1/0,35 por vuelta); mismos colores y mismos estilos | Latía con el ritmo y se movía como el resto de la app |
| Letra a pantalla completa ▸ «Apariencia de la letra» ▸ Tamaño del texto e Interlineado | Mismos deslizadores (mismos rangos y pasos; se guardan al soltar) con el tinte Aura de la barra de tiempo del reproductor: sin los puntos de paso de Material sobre la pista | Mismo sitio, con los puntos de paso de Material |
| Cola ▸ casillas de selección, aviso «Deshacer» y deslizar para quitar; reproductor ▸ «¿Suscribirte a …?» (Cancelar / Suscribirse) | Sin cambios: no hay pieza Aura equivalente (casilla, aviso, deslizar-para-quitar); los botones de texto son el estándar de los diálogos Aura (`DefaultDialog`/`ActionPromptDialog` los tiñen con el acento) | — |

## Anexo 2026-12-02: cristal y formas de la barra y el minirreproductor — orden del dueño («Cristal y formas (1-3, 7)» y «Cristal como Apple (4, 6, 8)») (no se quitó ni se ocultó nada)

| Dónde | Antes | Ahora |
|---|---|---|
| Ajustes ▸ Apariencia ▸ Liquid Glass ▸ **«Por componente»**: **«Mini reproductor de cristal»** y **«Barra de navegación de cristal»** | Quitados esta misma mañana (anexo anterior) porque en Aura no hacían nada | **Vuelven**, en las dos interfaces y en el buscador de ajustes, porque ahora funcionan en Aura: apagado, el minirreproductor o la barra (también la cápsula de ventana ancha) se dibujan sin cristal, con su fondo normal. «Reproductor de cristal» sigue fuera (nada lo dibuja) |
| Minirreproductor (píldora) | Rectángulo de esquinas de 16 dp; portada con la esquina de las listas | **Cápsula** como la barra flotante; portada con esquina de 6 dp (sigue «Radio de esquina», nunca círculo); la línea de progreso va entre los extremos redondos para que no la tapen. Mismos botones, tamaños y gestos |
| Minirreproductor con «Cristal interactivo» | Borde de luz del cristal + filete gris (doble borde) | Solo el borde de luz del cristal |
| Cápsula de navegación de ventana ancha | Esquinas de 16 dp, pestaña elegida con esquinas de 14 dp | Cápsula, pestaña elegida en cápsula |
| Barra de navegación flotante («Cristal interactivo») | Marcador de la pestaña con esquinas de 14 dp | Marcador en cápsula, concéntrico con la barra |
| Barra de navegación y cápsula ancha sin cristal (Liquid Glass apagado, o su interruptor por componente apagado) | Fondo de pantalla (barra) / fondo elevado (cápsula) | El mismo tono de cristal de la portada que llevan con cristal (sin desenfoque) |
| Cristal interactivo de barra, cápsula y minirreproductor | Desenfoque y oscurecido fijos (luminancia neutra 0,5) | Se adaptan a la luminancia del fondo de la canción (una vez por canción; sobre fondos oscuros, más claro y menos desenfocado) |
| Ajustes ▸ Liquid Glass ▸ «Aberración cromática» | Encendida por defecto | **Apagada por defecto**; quien la encendió o apagó a mano conserva su elección |
| Fondo animado de colores con música sonando y cristal encendido | 15 pasos por segundo | 7,5 pasos por segundo mientras la barra y la píldora de cristal están en pantalla (con el reproductor abierto, como antes) |

- **2026-12-02 (dueño: «no quiero que dejes nada pendiente»)**: Ajustes ▸ Rendimiento ▸ **«Lienzo inmersivo al girar»** vuelve a mostrarse. Estaba oculto desde la fila 349 (solo el reproductor clásico tenía esa vista), pero el reproductor Aura lo usa (`AuraImmersiveCanvas`, guardián F-012 de `HotZoneAuditGuardTest`): era un ajuste que funcionaba y no se podía alcanzar.

## Anexo 2026-12-02: interfaz clásica eliminada

Orden del dueño (2026-12-01): *«borra la interfaz clásica completa, tanto del código como visual»*. Desde la fila 350
(`SINGLE_UI = true`) ningún anfitrión dibuja la versión clásica: cada ruta abre su pantalla Aura (`ui/newui/NewUiHosts.kt`).
El código clásico que ya nada llamaba se ha borrado. **Ninguna de estas pantallas se podía abrir hoy**, así que el usuario no
pierde nada: lo que veía y sigue viendo es la columna «Aura (lo que se abre hoy)». Las filas de este inventario que citan los
archivos de la izquierda describen la interfaz clásica y quedan como historia.

| Clásico borrado | Aura (lo que se abre hoy) |
|---|---|
| `ui/screens/AlbumScreen.kt` | `AuraAlbumScreen` (`AlbumScreenHost`) |
| `ui/screens/artist/ArtistScreen.kt` | `AuraArtistScreen` (`ArtistScreenHost`) |
| `ui/screens/library/LibraryScreen.kt` y sus pestañas `LibrarySongsScreen`, `LibraryArtistsScreen`, `LibraryAlbumsScreen`, `LibraryPlaylistsScreen`, `LibraryMixScreen` | `AuraLibraryScreen` + `AuraLibraryTabs` (`LibraryScreenHost`) |
| `ui/screens/library/FavoriteAlbumsScreen.kt` | `AuraFavoriteAlbumsScreen` (`FavoriteAlbumsScreenHost`) |
| `ui/screens/search/SearchScreen.kt`, `OnlineSearchScreen.kt`, `LocalSearchScreen.kt`, `suggestions/TabNewsSuggestion.kt` | `AuraSearchScreen` + `AuraSearchSuggestions` (`SearchScreenHost`) |
| `ui/screens/search/OnlineSearchResult.kt` | `AuraSearchResultScreen` (`SearchResultHost`) |
| `ui/screens/settings/SettingsScreen.kt` | `AuraSettingsScreen` (`SettingsScreenHost`) |
| `ui/player/Queue.kt` (cola clásica, secciones 4.x) | `AuraQueue` (`QueueHost`) |
| `ui/menu/OldPlayerMenu.kt` (sección 3) y el menú `PlayerMenu` de `ui/menu/PlayerMenu.kt` («Cola > menú ⋮») | `AuraPlayerMenu` (`PlayerMenuHost`). En `PlayerMenu.kt` siguen `TempoPitchDialog` y `ListenTogetherDialog`, que Aura usa |
| `ExportFormatChooserDialog` (elegir formato al exportar) | `AuraDownloadSheet` / `AuraShareSheet` |
| `ui/screens/LoginScreen.kt` › la pantalla `LoginScreen` | `YouTubeLoginActivity` (la ruta de inicio de sesión ya abría la actividad) |
| Piezas que solo usaban esas pantallas: filas y cuadrículas clásicas de `Items.kt` y `Library.kt`, `LibraryViewToggle`, `AutoPlaylistButton`, `RandomizeGridItem`, `SpeedDialGridItem`, `ChoiceChipsRow`, `ExpandableText`, `AlbumGradient`, `ButtonPlaceholder` | Las filas, tarjetas y cabeceras Aura de cada pantalla |

Lo único visible que cambia:
- **Bienvenida**: se quita la última página, **«¿Prefieres la anterior?»**, que mandaba a desactivar «Interfaz nueva» para
  volver a la apariencia clásica. Ese interruptor ya no existe (fila 350), así que la página prometía algo imposible. Las
  demás páginas no cambian.
- **Ajustes ▸ Apariencia ▸ «Inspirado en Apple Music»**: el texto ya no dice que «elige qué reproductor clásico vuelve
  cuando apagues la beta»; queda «Solo cambia la portada (más a pantalla). Los botones y controles no cambian». La fila
  hace lo mismo que antes en Aura y ahora también la encuentra el buscador de ajustes por ese texto.
- **Ajustes ▸ Apariencia ▸ Tema ▸ colores por función**: el texto ya no dice «Vale en la interfaz clásica y en la nueva».
- **Ajustes ▸ Apariencia ▸ «Estilo de fondo del reproductor»** y **«Estilo de fondo del minirreproductor»**: su segunda línea ya no
  empieza por «Con la interfaz nueva activada»; el resto del texto y lo que hacen no cambian.
- **Buscador de Ajustes**: buscar «interfaz nueva» o «clásica» ya no deja la lista vacía sin mensaje (contaba el aviso
  «Interfaz nueva», que no se dibujaba); ahora dice que no hay resultados, como cualquier otra búsqueda sin coincidencias.
- Se quita del código el aviso violeta **«Interfaz nueva — Apágala y vuelve a la clásica»** de Ajustes, que no se dibujaba
  desde la fila 350 (`NEW_UI_SWITCH_SHOWN` es `false`).

### Segunda pasada (2026-12-02)

Orden del dueño: *«no quiero que dejes nada pendiente»*. Lo que quedaba de la clásica dentro de archivos compartidos:

| Clásico borrado | Aura (lo que se abre hoy) |
|---|---|
| `ui/component/FloatingNavigationToolbar.kt` (barra flotante clásica, sección 1: Inicio, FAB de reconocimiento, píldora) y la rama `else` de `MainActivity` que la dibujaba | `AuraNavigationBar` / `AuraWideNavCapsule` (`ui/newui/AuraShell.kt`); el reconocimiento sigue en las acciones de la cabecera (`AuraGlobalActions`) |
| `ui/player/NowPlayingSidePanel.kt` (panel lateral «Sonando» de pantallas anchas, secciones 1.7 y 4.x) | Ventana ancha: reproductor dividido (`AuraSplitCardsFrame`); TV: riel con «Reproduciendo» |
| Riel lateral clásico en ventanas anchas (`showRail` de la clásica) | Cápsula flotante de Aura; el riel queda solo en el modo TV (`tvRail`) |
| Franja opaca sobre la barra de gestos y el logotipo «Aura Hi-Res» de la barra superior global en Inicio | Nada: Inicio dibuja su propia cabecera Aura y la franja ya no se pintaba con Aura |
| Cabecera «Reproduciendo / desde …» encima de la portada (`ThumbnailHeader` en `ui/player/Thumbnail.kt`) y `ThumbnailHost.CLASSIC` | La cabecera del reproductor Aura (`AuraPlayer.kt`) |
| Ajustes ▸ Apariencia ▸ Liquid Glass: «Altura de refracción de la lente», «Cantidad de refracción de la lente», «Efecto de profundidad» (solo se dibujaban con la clásica) | Nada: Aura nunca las mostró (su lista es «El cristal de Aura se ajusta solo», viveza, desenfoque y aberración cromática) |
| Pieles clásicas de filas, grupos de ajustes y paneles (`ClassicSettingsSkin`, `ClassicPanelSkin`) | La piel Aura, que ya era la única que se resolvía |

Lo único visible que cambia en esta pasada:
- **Acerca de ▸ Novedades**: se quita «Interfaz nueva (reversible)», que mandaba a desactivarla en Ajustes (ese interruptor ya
  no existe). En la **leyenda de iconos** se quita «Sin conexión / descargada — En la interfaz clásica…» y «Descargada
  (interfaz nueva)» pasa a llamarse «Descargada».
- **Bienvenida, primera página**: ya no dice «puedes desactivarla cuando quieras».
- **Ajustes ▸ Apariencia ▸ Liquid Glass** (la fila): su descripción ya no habla de la clásica; queda «Enciende el cristal
  líquido: esmerila la barra de navegación, el mini reproductor y la barra superior».
- **Liquid Glass ▸ «Cristal interactivo»**: la descripción ya no termina en «Funciona en las dos apariencias».
- **Buscador de Ajustes**: «Altura de refracción de la lente», «Cantidad de refracción de la lente» y «Efecto de
  profundidad» ya no aparecen (llevaban a la pantalla de Liquid Glass, donde esas filas no estaban).

### Tercera pasada (2026-12-02)

Orden del dueño: *«no quiero que dejes nada pendiente»*. Lo que quedaba eran interruptores internos que ya siempre valían
«Aura» y código sin llamadores; **nada de lo que el usuario ve cambia** (no se quitó ni se ocultó nada):

| Clásico borrado | Aura (lo que se abre hoy) |
|---|---|
| La rama clásica de las pieles de filas, grupos de ajustes y paneles (`if (skin.enabled) … else …` en ~45 archivos; el campo `enabled` de `AuraSettingsSkin` y `AuraPanelSkin`; los parámetros `classicShape` / `classicColors` / `classicElevation` de `AuraPanel`) | La rama Aura, que ya era la única que se dibujaba. Las portadas sueltas de las cabeceras de los menús ⋯ siguen con su forma de siempre (`OutsideRowItemSkin`) |
| `Modifier.liquidGlass` (el cristal de la barra y el mini clásicos) y sus ajustes sin lector: altura y cantidad de lente, efecto de profundidad, color del texto sobre cristal y «reproductor de cristal» (las claves dejan de leerse; el valor guardado no se toca) | `liquidGlassInteractive` («Cristal interactivo») con viveza, desenfoque, aberración cromática, tinte y opacidad, como hasta ahora |
| El interruptor «Interfaz nueva»: `NewUiEnabledKey`, `SINGLE_UI` / `NewUiAvailability.kt`, `NewUiGate.kt` y las migraciones de arranque que solo escribían esa clave | Cada anfitrión de `NewUiHosts.kt` dibuja su pantalla Aura directamente |
| Los títulos de Inicio, Novedades, Buscar y Biblioteca de la barra superior global | Nada: esa barra solo se ve en Escuchar juntos (las otras cuatro pantallas dibujan su propia cabecera Aura) |

- **2026-12-02 (dueño: «ese estilo de las tarjetas no tiene nada que ver con el diseño del app… siempre el mismo estilo»)**: las tarjetas de **Estado de ánimo y géneros** (al final de Inicio y la pantalla «Estado de ánimo y géneros») usan ahora la tarjeta Aura de Buscar ▸ Explorar (`AuraGenreTile`: superficie Aura con filo, texto Aura), con las cabeceras de sección Aura y el mismo margen. Mismas entradas, mismo destino al tocar; desaparece el botón Material clásico `MoodAndGenresButton`.

- **2026-12-02 (dueño: «la portada exacto como las de Tidal… en la más alta calidad posible»)**: la portada del reproductor pierde el filo de luz, el brillo y el resplandor de color; lleva una sola sombra oscura suave como Tidal. Fuera de Ahorro de datos y del modo rendimiento se pide a 2048 px (antes 1200) y, en vídeos, a 1280×720 (antes 480×360), con vuelta a la de siempre si no existe. Debajo de la portada ya no se corta el sombreado en línea recta. El radio de las esquinas sigue siendo el ajuste del usuario.

## Anexo 2026-12-02: mismo diseño Aura en toda la app

Orden del dueño: *«Todo en esta app tiene que seguir con el mismo diseño en todos lados; no tiene que tener otro estilo,
siempre mantener el mismo estilo y diseño en la app para que se vea lo más premium posible»*, más *«el cristal de los menús
desplegables no muestra los colores de lo que tienen atrás de fondo»* y *«los botones flotantes… también los quiero así. Y así
mismo el botón flotante que está en la biblioteca»*. **Solo cambia el aspecto: no se quitó ni se ocultó ninguna acción, texto,
opción ni destino**; los toques siguen registrando el mismo `ActionLog`.

| Pantalla / ventana | Qué cambia de aspecto (antes → ahora) |
|---|---|
| Todos los avisos `AuraAlertDialog` | Su texto cede sitio a los botones en una ventana baja (como el `AlertDialog` de Material); nada más. |
| Ajustes ▸ Tu gusto | Diálogo de consentimiento, botón «Revisar con IA» y píldoras de géneros/décadas: Material → diálogo Aura, botón Aura, píldora Aura (superficie + filo). |
| Ajustes ▸ Nube (OneDrive y Dropbox) | Confirmación de desconexión y selector de carpetas: diálogo Aura. Reintentar / Desconectar / Cancelar: botón Aura. |
| Ajustes ▸ Vincular TV | «Nuevo código», «Omitir», «Cancelar»: botón Aura. |
| Ajustes ▸ Sincronización ▸ Borrados retenidos | «Descartar»: botón Aura. |
| Ajustes ▸ Revisar suscripciones | Las dos confirmaciones (con su lista): diálogo Aura. Los seis botones secundarios: botón Aura. |
| Ajustes ▸ Reproductor ▸ Karaoke | Confirmación de descarga del modelo: diálogo Aura. |
| Ajustes ▸ Registros | Pestañas App / Último fallo / Salidas del sistema: chip Aura. «Borrar todo»: diálogo Aura. |
| Ajustes ▸ Reportar y sugerir | Barra superior con los colores Aura (como Registros); «Error / Sugerencia»: chip Aura. |
| Ajustes ▸ Contenido ▸ Proxy | El desplegable «Tipo de proxy»: menú de cristal Aura dentro de la ventana. |
| Ajustes ▸ Apariencia ▸ Tema | Separador: línea Aura. |
| Ajustes ▸ Apariencia ▸ Radio de esquina | Valores y «Custom»: chip Aura; separador: línea Aura. |
| Acerca de ▸ Novedades de versión (changelog) | Barra superior Aura; versiones: chips Aura en vez del grupo de botones Material. |
| Historial | Chips de origen: chip Aura (cristal). Botón flotante «Aleatorio»: botón flotante de cristal Aura (muestra lo que hay detrás). |
| Canciones del artista | Botón flotante «Aleatorio»: botón flotante de cristal Aura. |
| Cuenta (listas/álbumes/artistas) | Chips: chip Aura. Mientras carga: la línea «CARGANDO…» de Aura en vez de baldosas grises. |
| Cola ▸ chips de reproducción automática | Chip Aura (cristal). |
| Cola ▸ «Seguir el estilo» | Su menú desplegable: menú de cristal Aura dentro de la ventana. |
| Explorar categoría / Nuevos lanzamientos / Navegar | Mientras carga: la línea «CARGANDO…» de Aura en vez de baldosas grises. |
| Añadir canciones a una lista ▸ sugerencias | Mientras carga: filas esqueleto Aura en vez de las clásicas. |
| Añadir a lista ▸ orden | Su menú desplegable: menú de cristal Aura. |
| Biblioteca | Menú de orden: menú de cristal Aura. Botón flotante «+»: ahora su cristal sí muestra lo que hay detrás (lista con fuente de cristal propia). |
| Colecciones (Me gusta, Descargas…) | Menú de orden: menú de cristal Aura. |
| Estadísticas | Menú del periodo: menú de cristal Aura. |
| Historial de reconocimiento | Cabeceras de fecha: cabecera de sección Aura (como Historial). |
| Música local (página propia) | Barra superior, tarjetas del estado vacío y de la hoja de escaneo, iconos y separadores: Aura. «Quitar las que faltan»: diálogo Aura. |
| Reproductor ▸ menú ▸ Escuchar juntos | Separadores: línea Aura. |
| Comentarios | Separadores: línea Aura. |
| Temporizador de apagado | «+N min», minutos y «Al terminar la canción»: chip Aura. |
| Letra | Avisos «Traduciendo… / Traducida / error»: píldora flotante Aura. Compartir como imagen ▸ estilo de fondo: chip Aura. |
| Letra ▸ ⋮ ▸ Buscar letra ▸ resultados | Etiqueta del proveedor: etiqueta Aura (píldora con filo). |
| Podcasts ▸ Región | Región elegida en turquesa Aura y el resto en tinta Aura. |
| Ajustes ▸ Contenido ▸ Tus artistas / Tus géneros | Chips de géneros y sugerencias: chip Aura; anillo, insignia y contador de seleccionados: turquesa Aura. |
| Ecualizador | Botón flotante «Guardar» (mismo texto, icono ✓, toque, registro y anillo de TV): botón Material → botón flotante de cristal Aura (placa + cristal + filo + icono turquesa), como el «+» de Biblioteca: la página es su propia fuente de cristal. Solo con Liquid Glass encendido y fuera del modo rendimiento; si no, la placa Aura sola. **Gasto aceptado por el dueño (2026-12-02, «Cristal real, acepto el gasto»):** el medidor FFT redibuja la página en cada fotograma, así que el cristal se recalcula en cada fotograma mientras el medidor se mueve (en pausa el medidor se detiene, fila 770). Ninguna línea del ecualizador ni del motor cambió. |
| Lista con IA | Chips de cantidad (10 / 20 / 30 / 50): chip Material → chip Aura. Mientras genera siguen desactivados como antes (sin toques, atenuados y anunciados como desactivados): el chip Aura ganó ese estado (`enabled`, por defecto activado, así que los demás chips no cambian). |
| Música local ▸ hoja de escaneo | Con el diseño Aura (fondo oscuro): el icono de estado, el aviso «Escaneando…», la etiqueta «Permitido / No permitido» y el aviso de error pasan de los contenedores de Material a etiquetas Aura (relleno al 10 % y filo al 25 % del color, como la fila «SONANDO»): turquesa para lo correcto, violeta para «falta el permiso» y el **rojo de estado Aura nuevo** (`AuraPalette.StatusRed`, ≥ 4,5:1 sobre el fondo, comprobado en `AuraAppearanceTest`) para el fallo y «No permitido». El botón principal («Escanear» / «Permitir» / «Escaneando…») es la píldora Aura con el degradado de reproducir (la placa mientras escanea). Mismos textos, iconos, toques y registros; con tema claro, Material como antes. |
| Pantalla de Actualización (`UpdateScreen`) | Con el diseño Aura: barra con los colores Aura y la versión nueva en turquesa; «Cancelar» (volver) en placa Aura con filo; «Buscar actualización» / «Actualizar» / «Instalar» / «NN %» en la píldora de acento Aura y «Más tarde» en la placa Aura, **con la misma deformación al pulsar** de antes; comprobando: rueda turquesa; «Estás en la última versión» y el error con tipos Aura (el error en el rojo de estado Aura); «Descarga directa»: píldora Aura; fecha, tamaño, imagen, descripción con enlaces (turquesa), changelog (tarjetas Aura con punto turquesa) y barra de descarga (turquesa sobre la pista Aura). Mismos estados, textos, enlaces, toques, registros y comprobaciones de instalación. El interruptor del canal beta no está en esta pantalla (vive en los ajustes de actualización, sin tocar). Con tema claro, Material como antes. |

**Pendiente (no se tocó):** la barra
superior global de Escuchar juntos (`MainActivity`) y la pantalla de fallo (`CrashActivity`).

- **2026-12-02 (dueño: «la animación cuando cambio la canción deslizando el mini reproductor se traba»)**: al deslizar el mini reproductor y soltar con fuerza suficiente, la píldora sale hacia ese lado y la canción nueva entra desde el otro (carrusel) en vez de volver al centro mientras cambia; mientras se mueve, su cristal pasa a su mismo tinte para no recalcular el desenfoque en cada fotograma, y vuelve al soltarse. Mismos umbrales («Sensibilidad del deslizamiento»), mismas acciones y registros.
- **2026-12-03 (dueño: «solo quiero que apenas uno se pueda deslizar… cambie a la derecha… así como la animación que tenía antes; solo la quería más fluida, no quería que hicieras ese cambio»)**: se retira el carrusel de la entrada anterior. El mini reproductor vuelve a lo de antes: se arrastra un poco, cambia de canción hacia ese lado y vuelve al centro, **sin perder el cristal** mientras se arrastra. Se conserva solo lo que lo hacía más fluido por dentro (el gesto lee los valores actuales sin reinstalarse y mueve la píldora en el mismo fotograma).
- **2026-12-02 (dueño: «verifica que todas las animaciones sean fluidas en Aura»)**: mientras el reproductor se abre o se cierra, la barra de navegación (barra, cápsula flotante o cápsula ancha) y el mini reproductor, que se deslizan con él, muestran el mismo tinte de su cristal en vez de recalcular el desenfoque en cada fotograma; en reposo (reproductor minimizado) vuelven al cristal. Mismas opciones, mismos toques.

## Anexo 2026-12-03: karaoke eliminado — orden del dueño

Dueño (2026-12-03): «todo lo que implementamos con lo del karaoke elimínalo, no es funcional, aparte consume demasiados recursos, es muy lento». Se quitan: el grupo **Karaoke** de Ajustes ▸ Reproductor (modelos Ligero/Equilibrado/Mejor, «Potencia máxima», «Borrar modelos y canciones preparadas»), el chip **«Karaoke (sin voz)»** bajo la letra y su fila en el menú ⋮ de la letra, y sus entradas del buscador de Ajustes. Al abrir la app se borran una vez los modelos descargados y las canciones preparadas que hubiera en el teléfono. **No se toca** «Pedir música» ▸ pistas de karaoke de YouTube (filas 359, 470), que es otra función.

## Anexo 2026-12-03: botones flotantes de cristal líquido

Dueño (2026-12-03): «los botones flotantes no son de cristal líquido como lo pedí, el botón flotante de biblioteca más el botón de guardar del ecualizador». Con «Cristal interactivo» encendido, el «+» de Biblioteca ▸ Listas y el «Guardar» del ecualizador usan el mismo cristal líquido que el mini reproductor y la cápsula de navegación. Cada pantalla graba su propia capa y el botón, que es su hermano, la muestrea (fila 289), nunca la del NavHost (fila 281, la que cerraba la app). Con el cristal interactivo apagado, el cristal apagado o el modo ligero, todo sigue como antes (placa + haze). Mismo toque, mismo foco de TV, mismas acciones.

## Anexo 2026-12-03: el QR de la TV también la añade a tus dispositivos conectados

Dueño (2026-12-03): «en QR del TV debe conectar el dispositivo a los servicios de Aura para poder agregarlo a los dispositivos conectados entre sí, aparte de lo que ya hace». Al pulsar «Enviar sesión», además de la sesión de Google y la licencia, el teléfono manda (cifrado, igual que lo demás) su **código de emparejamiento** de Ajustes ▸ Dispositivos y su servidor si puso uno propio. La TV lo guarda y entra en la misma sala: aparece en la lista de dispositivos del teléfono. Si el teléfono se empareja por la licencia, no manda código: la licencia que recibe la TV ya la mete en esa sala. Si el teléfono no estaba emparejado de ninguna forma (clave maestra, demo o emparejar por licencia apagado), se crea un código nuevo para los dos; el teléfono lo guarda solo cuando la TV ya lo tiene. Nada cambia en pantalla.

## Anexo 2026-12-03: página del artista con fuentes de la web, Apple Music y Spotify — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «La biografía no siempre aparece; que la jale de la web cuando no la encuentre. En "Aparece en" quiero los resultados de YouTube Music más los de Apple Music. En "A los fans podría gustarle", que se unan los de YouTube Music más Apple Music. Separa los álbumes en vivo como lo hace Apple Music, sin ponerlos repetidos. Y donde el artista "hizo estas playlists", agrega la "This Is" de Spotify».

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ «Acerca de» | Si YouTube Music no manda biografía, se muestra la de Wikipedia (idioma de la app, luego inglés) o, si no hay, la de Last.fm (idioma de la app, luego inglés), en el mismo bloque y con el mismo interruptor de Ajustes (apagado, no se consulta nada). Debajo del texto de la web, una línea pequeña con su fuente y licencia: «Fuente: Wikipedia (CC BY-SA)» o «Fuente: Last.fm (CC BY-SA)». Si YouTube Music manda la suya, se ve la suya como antes, sin esa línea. |
| Artista ▸ **Álbumes en vivo** (sección nueva) | Los álbumes que Apple Music marca como en vivo y que existen en YouTube Music. Salen de Álbumes / Sencillos para no verse dos veces (si una sección se queda vacía, desaparece), también de sus «Ver todos» (la lista de YouTube Music y lo que añade la discografía de iTunes). «Ver todos» abre la cuadrícula simple, sin completar con la discografía de iTunes. Va después de Sencillos, como en Apple Music. |
| Artista ▸ «Aparece en» | A lo de YouTube Music (y lo que ya se buscaba en iTunes y «feat.») se suman, al final y sin repetir, los lanzamientos de la sección «Aparece en» de Apple Music que existen en YouTube Music. Si YouTube Music no tenía esa sección, se crea. «Ver todos» de esta sección, cuando solo tiene álbumes, abre la cuadrícula simple (antes completaba con la discografía propia del artista). |
| Artista ▸ «A los fans podría gustarles» | Primero los artistas de YouTube Music, luego los «Artistas similares» de Apple Music que tienen canal en YouTube Music con el mismo nombre, sin repetir. Si YouTube Music no tenía esa sección, se crea. |
| Artista ▸ listas de reproducción del artista | **Solo con Spotify conectado**: primera baldosa «This Is <artista>» (la lista que hace Spotify, con su portada y «Spotify» debajo). Al tocarla: aviso «Buscándolo en el catálogo de Aura…», se buscan sus canciones en YouTube Music igual que al importar de Spotify (hasta 50), empieza a sonar y se abre como lista (la pantalla «Ver todos» de canciones del artista); si ninguna se encuentra, «No se encontró en el catálogo de Aura». Pulsación larga: nada (no es una lista de YouTube Music). Si el artista no tenía sección de listas, se crea «Listas de reproducción» con ella sola. Sin Spotify conectado no se muestra nada y no se consulta nada. «Ver todos» de esa sección no la incluye. |

Solo se muestra lo que se puede reproducir: un álbum o artista de Apple Music sin su igual en YouTube Music no aparece. Todo se carga una vez por artista y sesión, en segundo plano y sin retrasar la página; si Apple Music no responde, la página queda exactamente como antes.

## Anexo 2026-12-03: modo TV al estilo de Spotify en Google TV — dónde quedó cada cosa

Dueño (2026-12-03): «Este estilo que tiene Spotify házmelo para cuando esté en modo TV, esta es la apariencia que quiero,
porque la que está ahorita en modo TV elimínala y reconstrúyela al estilo de Spotify de Google TV». Decisiones del dueño:
cinco pestañas con icono y texto (Inicio · Buscar · Novedades · Tu biblioteca · Juntos), Ajustes y la cuenta detrás del
avatar; sin marca de Spotify (gris oscuro, la portada enfocada difuminada detrás, turquesa Aura en el gran «play»); todo
en una beta. Solo en el modo TV (`rememberIsTvShell()`, fila 895): móvil, plegable, tableta y coche no cambian.

Código nuevo: `ui/tv/` (`TvShell.kt`, `TvDesign.kt`, `TvComponents.kt`, `TvTiles.kt`, `TvFocusMemory.kt`, `TvNowPlaying.kt`,
`TvHomeScreen.kt`, `TvSearchScreens.kt`, `TvLibraryScreen.kt`, `TvArtistScreen.kt`, `TvCollectionScreens.kt`,
`TvNovedadesScreen.kt`). Rutas: las mismas; `NavigationBuilder.kt` elige la pantalla de la TV en el modo TV. Ruta nueva
`tv_library_manage` (la biblioteca Aura completa). Retirado: `ui/component/AppNavigation.kt` (el riel), el botón
«Pantalla» del reproductor Aura (`AuraScreenMode.kt`) y el reproductor dividido en la TV.

### Lo que el modo TV ofrecía → dónde está ahora

| Antes (modo TV) | Ahora (modo TV) |
|---|---|
| Riel ▸ Inicio / Novedades / Biblioteca / Buscar (y Juntos si no estaba arriba) | Barra de arriba ▸ Inicio · Buscar · Novedades · Tu biblioteca · Juntos (Juntos siempre, sin depender de «Escuchar juntos en la barra superior»); pulsar la pestaña ya elegida sube al principio y deja el mando en la primera fila de la pantalla (Inicio, Buscar, Novedades, Tu biblioteca; Juntos sube como en el móvil); Inicio siempre vuelve a Inicio; el deslizamiento entre pestañas sigue el orden de esta barra. Las tres zonas (chip, pestañas, «Suscripción Pro» + avatar) no se pisan en una TV de 960 dp: las pestañas conservan su ancho, el chip se queda con lo que sobra (en modo demo, a 960 dp, casi solo la portada) y el título se corta con «…» |
| Riel ▸ «Ajustes» | Avatar ▸ menú de Aura ▸ «Ajustes» (misma regla: vuelve al `settings` de la pila, no apila otro) |
| Riel ▸ «Reproduciendo» (abría el reproductor) | Chip de «lo que suena» arriba a la izquierda (portada, título, artista); con el reproductor abierto dice «Reproduciendo desde …» y lo cierra (y abre esa lista si la cola salió de una, fila 995) |
| Riel ▸ pulsación larga en «Buscar» → Reconocimiento | Avatar ▸ menú de Aura ▸ «Reconocimiento» |
| Cabecera de las pantallas ▸ Historial | Avatar ▸ menú de Aura ▸ «Historial» (si hay historial); también Tu biblioteca ▸ acceso «Historial» |
| Cabecera de las pantallas ▸ Modo sin conexión | Avatar ▸ menú de Aura ▸ «Modo sin conexión» (Activado / Desactivado, mismo aviso) |
| Cabecera de las pantallas ▸ Cuenta (avatar / engranaje → hoja de cuenta `SettingDialoge`) | Avatar ▸ menú de Aura ▸ «Cuenta» (la misma hoja: iniciar sesión, sincronización, Ajustes, Acerca de) |
| Cabecera ▸ Escuchar juntos | Pestaña «Juntos» de la barra |
| Ajustes ▸ «Suscripción Pro» | Sigue en Ajustes; además, píldora «Suscripción Pro» en la barra **solo en modo demo** (abre la misma pantalla) |
| Minirreproductor (abajo, a la derecha del riel) | No hay minirreproductor en la TV: chip de «lo que suena» de la barra |
| Reproductor ancho / dividido (panel derecho, 2026-12-01) | Reproductor a pantalla completa bajo la barra: portada, título, artista, «Guardado/Guardar» (me gusta), barra de progreso con tiempo y «-restante» (← / → adelanta o atrasa 10 s; se actualiza cada medio segundo, cada segundo con «Modo alto rendimiento», como el reproductor Aura), anterior, siguiente, aleatorio (con la pregunta de la memoria), repetir; píldoras «Letra», «Cola», «Vídeo»/«Música» (en los mismos términos que el chip), «Información» y «Más opciones» |
| Reproductor ▸ «Pantalla · Portada / Letra / Vídeo» | Píldoras «Letra» y «Vídeo» del reproductor de la TV |
| Reproductor de la TV ▸ vídeo sonando *(NUEVO 2026-12-08)* | A los 5 s sin pulsar el mando, con el vídeo sonando y nada encima (letra, cola, «Información», menús), se desvanecen los controles, el degradado de abajo y las pestañas, «Suscripción Pro» y el avatar de la barra; queda el chip de «lo que suena» con título, artista y las barras animadas. Cualquier tecla lo devuelve todo y esa primera pulsación no hace nada más (Atrás tampoco cierra el reproductor). Nada se quita: solo se dibuja transparente (`ui/tv/TvVideoChrome.kt`) |
| Reproductor ▸ menú ⋮ (temporizador, ecualizador, velocidad, añadir a lista, descargar, compartir, Ir a artista/álbum, Modo ambiente, salida de audio, Escuchar juntos…) | Reproductor de la TV ▸ «Más opciones» (el MISMO `PlayerMenuHost`) |
| Reproductor ▸ cola (barra de la cola, reordenar, quitar, radio, letra) | Reproductor de la TV ▸ «Cola» (la MISMA hoja `QueueHost`) |
| Reproductor ▸ Cast / otro de mis aparatos sonando | El reproductor de la TV controla el aparato remoto como el Aura (reproducir/pausar/buscar posición) |
| Reproductor ▸ «Suscribirme» al artista (fila 775) | Reproductor ▸ «Más opciones» ▸ «Ir a» ▸ artista ▸ «Suscribirme» en la página del artista **(cambio: un paso más en la TV)** |
| Reproductor ▸ «No me gusta» | Reproductor de la TV ▸ botón «No me gusta» junto a «Guardado» (el mismo `toggleDislikeCurrentSong`) |
| Reproductor ▸ etiqueta de calidad y barra del motor (EQ / V.SEGURO / dBFS) | No se dibujan en el reproductor de la TV; el ecualizador y el sonido siguen en «Más opciones», y el formato en «Información» **(cambio visible: la etiqueta de calidad y la barra del motor no aparecen en la TV)** |
| Reproductor ▸ descargar, añadir a una lista, compartir | Reproductor de la TV ▸ «Más opciones» (Exportar / descargar, Añadir a una lista, Compartir) |
| Inicio (Aura) | Inicio de la TV: la tarjeta enfocada llena el fondo; los MISMOS estantes (`buildAuraHomeFeed`): Para ti / Recientes, Seguir escuchando, Novedades de tus artistas, Tus mixes, Descubre / Similares a…, Favoritos olvidados, Lo más escuchado este mes, Recomendado (IA, con «Ver todo»), Tus podcasts, Tus listas de la nube (con «Ver todo» → `account`), De la comunidad, estantes de YouTube, Estado de ánimo y géneros (chips + «Ver todo»); chips de estado de ánimo; «Acceso rápido» (Me gusta, Descargado, Mi Top, Aleatorio = mezcla de tu gusto, listas fijadas en Inicio); «Pedir música» y «Tu año en Aura» al final; sin conexión, el Inicio de descargas de siempre; **«Reproducir todo»** junto al título de los mismos nueve estantes que lo tienen en el Aura (Para ti / Recientes, mezclas diarias, mezcla de género, Similares a…, Favoritos olvidados, Lo más escuchado este mes, Recomendado, estantes de YouTube y de un estado de ánimo con canciones) |
| Buscar (Aura) | Buscar de la TV: campo ancho, micrófono (búsqueda por voz), fuente En línea / Biblioteca, «Búsquedas recientes» (OK repite, pulsación larga borra); al escribir, los paneles Aura de siempre (sugerencias, biblioteca o índice sin conexión); con el campo vacío, Explorar / Sugerencias / Álbum (las pestañas Aura). El foco inicial va a la primera búsqueda reciente (o a la primera pestaña; con texto ya escrito, al micrófono), nunca al campo: el teclado de la TV solo sale al pulsar OK sobre el campo (o al tocarlo) |
| Resultados de búsqueda (Aura) | Resultados de la TV: chips Todo · Canciones · Artistas · Álbumes · Listas de la comunidad · Listas destacadas · Vídeos · Podcasts; «Todo» en estantes (más los podcasts), un filtro en rejilla que carga más al final; «Reintentar» |
| Novedades (Aura) | Novedades de la TV: «Reproducir» del lanzamiento destacado (el primero del radar, como el héroe del Aura; la misma llamada, y el fondo lo muestra mientras el botón tiene el mando), «Lanzamientos recientes» (radar; visto al estar en pantalla, fila 675) y «Próximamente» (OK no hace nada —aún no hay nada que abrir—; pulsación larga = «Guardar al estrenarse», anexo NOVA del 2026-12-06); «Actualizar». **Pendiente en la TV:** los filtros por tipo y las etiquetas de edad («Hoy», «Esta semana») no se dibujan |
| Biblioteca (Aura) | Tu biblioteca de la TV: chips Todo · Listas · Podcasts · Álbumes · Artistas y rejilla; accesos Me gusta, Exportado, Vídeos exportados, Mi Top, Descargado, En caché, Álbumes favoritos, Podcasts, Local, Historial, Estadísticas (mismos interruptores); pulsación larga = menú del elemento; chip «Gestionar» → la biblioteca Aura completa (orden, fijados, editar, importar, crear lista, escaneo local, canciones) |
| Página de artista (Aura) | Artista de la TV: retrato, nombre, oyentes, reproducir (el primero, y el foco inicial), Suscribirme/Suscrito, aleatorio, radio, más opciones (en dos filas si no caben), «Tu biblioteca» (fila 673; desde la 2.0.70-beta4, solo si hay canciones del artista con «Me gusta», fila 965), «Reintentar»; chips Todo + cada sección; los MISMOS estantes que el Aura (`auraArtistOnlineSections`: álbumes en vivo, «Aparece en» y «A los fans podría gustarles» de Apple Music, «This Is» de Spotify, orden de Apple Music y «Último lanzamiento» fijado arriba), con «Ver todo» (la misma función: lista de YouTube o la discografía conciliada); al final, «Acerca de» con la biografía (la de la web con su línea de fuente cuando YouTube Music no trae; OK la despliega o la pliega), con el mismo ajuste «Mostrar descripción» |
| Álbum (Aura) | Álbum de la TV: portada (se encoge si la pantalla es baja), título, artista con su foto (abre su página), «Álbum • año • N canciones», reproducir (el primero, a tamaño completo), añadir a la cola, aleatorio (mismo `rememberAuraAlbumShuffle`), guardar (mismo `auraToggleAlbumSaved`), más opciones (`AlbumMenu`: descargar, compartir, etc.) —los redondos pasan a una segunda fila si no caben—; lista de canciones (OK reproduce desde ahí, pulsación larga = menú, ✓ si está guardada); otras versiones, más para escuchar, más del artista, te podría gustar, aparece en; al final, «Acerca de este álbum» (el texto de YouTube Music o la frase que escribe el Aura para el tipo; OK la despliega o la pliega) |
| Lista online (Aura) | Lista de la TV: lo mismo que el álbum con los equivalentes de lista (`rememberAuraOnlinePlaylistShuffle`, `auraToggleOnlinePlaylistSaved`, `YouTubePlaylistMenu`), carga más canciones al final, relacionadas |
| Listas propias, automáticas (Me gusta, Descargado…), Top, En caché, Ajustes, Historial, Estadísticas, Juntos y el resto | Las pantallas Aura de siempre, debajo de la barra de la TV y con el anillo del mando (fila 897) |
| Anillo de foco del mando, foco inicial | Contorno blanco y un poco más grande en tarjetas, chips y botones; relleno blanco en chips, pastillas y pestañas enfocadas; foco inicial en el primer estante / en «play»; Atrás vuelve a la tarjeta de la que se salió; arriba desde cualquier pantalla llega a la barra |

## Anexo 2026-12-03: «Tu año en Aura» con página y historias — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «no hay portadas de artista, no se puede interactuar con las canciones, no es nada interactivo, es
aburrido. Me gustaría algo así como lo que ofrece Spotify». Decisiones del dueño: página + historias; las cuatro formas de
interactuar (lista reproducible y guardable, artistas y canciones que se tocan, sonido en las historias, compartir cada
tarjeta); sin marca de Spotify (colores y tipos Aura). Ruta y entradas sin cambios: `wrapped/{AAAA|AAAA-MM}` desde la
tarjeta de Inicio (también la de la TV) y desde los chips de Estadísticas. Código: `ui/newui/AuraWrappedScreen.kt` (página),
`AuraWrappedStories.kt` (historias), `AuraWrappedTopSongs.kt` (lista), `stats/WrappedHub.kt` (lógica pura).

### Lo que había → dónde está ahora

| Antes (§13.2, «Tu año en Aura» / «Tu mes») | Ahora |
|---|---|
| **✕ Cerrar** (arriba a la derecha) | Igual, en la página. Las historias tienen su propio ✕ (vuelve a la página); Atrás cierra primero las historias o la lista |
| Barra de progreso (un segmento por tarjeta; TalkBack «Tarjeta N de M») | Igual, arriba de las historias |
| Tarjetas, en el mismo orden y con los mismos textos (intro, minutos, tops 5, día top, racha, artistas descubiertos, personalidad, resumen) | Las mismas, como historias, ahora con portadas y fotos reales y entrada animada. **Cambio visible: la ruta abre primero la página**; las tarjetas se abren con «¡Vamos allá!» (desde la primera) o con un acceso (en la suya) |
| Pasar tarjeta: deslizar, tocar el tercio izquierdo / el resto; mando ← / → y OK | Igual en las historias; con «menos movimiento», sin animación |
| **«Compartir como imagen»** + «Hecho en tu móvil…» (tarjeta final) | Igual en la tarjeta final (la imagen lleva ahora la foto del artista nº 1); además, icono **Compartir esta tarjeta** arriba en TODAS las historias |
| **«Aún no hay suficiente música»** | Igual (sin página) |

### Nuevo

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| Tarjeta grande **«Tu año en Aura AAAA»** / «Tu mes en Aura …» con las caras de tus artistas, «Descubre la banda sonora de tu año/mes.» y **«¡Vamos allá!»** | Página > arriba | `AuraWrappedScreen.kt` (`AuraWrappedHero`) | acción primaria | con datos suficientes |
| Accesos con portada: **Tus canciones más escuchadas** (abre la lista), **Tus artistas**, **Tus géneros**, **Tus minutos**, **Tus álbumes**, **Tu personalidad musical** (abren las historias en su tarjeta) | Página > junto a / bajo la tarjeta grande | `AuraWrappedTile` | navegación | cada uno solo si su tarjeta existe |
| Estante **«Tus canciones más escuchadas en AAAA»**: cabecera (abre la lista; ▶ reproduce), portada de la lista, las 10 primeras canciones (toque = suena la lista desde ella; pulsación larga = menú de la canción) | Página | `AuraWrappedHub` | navegación / reproducción | con canciones |
| Estante **«Tus artistas más escuchados»** con su foto redonda (toque = página del artista) | Página | `AuraWrappedHub` | navegación | con artistas; la foto que falte se pide a la página del artista (máx. 10 por apertura) |
| Estante **«Tus álbumes más escuchados»** (toque = álbum) | Página | `AuraWrappedHub` | navegación | un álbum agrupado solo por título no se abre |
| **«Tus géneros más escuchados»** (baldosas de género; toque = historias en «Tus géneros») | Página | `AuraWrappedHub` | navegación | solo si el móvil conoce géneros |
| Lista **«Tus canciones más escuchadas en AAAA»** (hasta 50): ← volver, portada, «N canciones», **Reproducir**, **Aleatorio**, **Guardar en tu biblioteca** → «Guardada en tu biblioteca» (vuelve a tocarse = abre la lista guardada); filas con nº, portada, ♥, toque = suena desde ella, **⋮** / pulsación larga = menú de la canción | Página > lista | `AuraWrappedTopSongs.kt` | reproducción / acción | con canciones |
| **Silenciar / Activar el sonido de la vista previa** | Historias > arriba | `AuraWrappedStories.kt` | ajuste de la sesión | solo si hay alguna canción en línea que previsualizar |
| Vista previa del sonido bajo cada historia (tus propias canciones: la nº 1, la mejor del artista nº 1, la del artista descubierto, y las siguientes de tu lista) | Historias | `AuraWrappedStories.kt` · `WrappedHub.previewSongs` | sonido | pausa lo que sonaba al abrir y lo reanuda al cerrar; se calla fuera de la app; las canciones del móvil y de la nube no se previsualizan |

Tableta y plegable: la página pone la tarjeta grande y los accesos lado a lado (géneros en 4 columnas); la lista pone la
portada y los botones a la izquierda; las historias se quedan en una columna central de 520 dp con la portada a los lados.

## Anexo 2026-12-03: pantalla de Actualización en tableta y plegable — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «Esto es en la tablet: cuando voy a actualizar se ve muy vacía la interfaz». La pantalla de
Actualización (§1.16, `echomusic/updater/echomusicupdater.kt`) ocupaba una columna de 700 dp pegada a la izquierda.
Mismos estados, textos, botones, toques, registros y comprobaciones de instalación; solo cambia dónde se colocan.

| Ventana | Ahora |
|---|---|
| Móvil (y móvil girado) | Igual que antes |
| Ancha (plegable abierto, tableta; la misma regla que la barra ancha) | La columna de 700 dp va **centrada**, sobre el fondo de la pantalla |
| Muy ancha (≥ 840 dp) con una actualización disponible | **Dos paneles**: a la izquierda fecha, tamaño, imagen, descripción y barra de descarga, con «Más tarde» / «Actualización» (o «Instalar» / «NN %») debajo, del mismo ancho; a la derecha el registro de cambios por grupos. Cada panel se desplaza por su cuenta; los botones siguen siempre visibles abajo |
| Muy ancha sin actualización («Estás en la última versión», error, comprobando) | Centrada, como la ancha |

## Anexo 2026-12-03: «Compartir Aura Hi-Res» comparte la descarga directa

Dueño (2026-12-03): «el enlace de compartir Aura me gustaría que siempre comparta la última versión de descarga directa, pero la versión universal». Los dos botones (hoja de cuenta ▸ «Compartir Aura Hi-Res» y Acerca de ▸ «Compartir Aura Hi-Res») comparten el enlace de descarga directa del **APK universal de la última versión estable** (nunca una beta), leído de la release al pulsar. Sin conexión o si falla, se comparte la página de la release como antes. Mismo texto, mismo menú de compartir.

## Anexo 2026-12-03: inicio de sesión con QR en TV y tablet, con diseño nuevo (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «Y que a la hora de que se ponga en TV o tablet pida el QR, pero que salga de una manera más pro y
más bonita. Así como Spotify». Afecta a §18.16b2 (Ajustes ▸ Cuentas ▸ **Iniciar sesión con el móvil**,
`TvLinkReceiveScreen`) y a la pantalla del primer arranque (`TvFirstRunSetupGate`), que comparten el mismo contenido
(`TvLinkReceiveContent`, dibujado ahora por `TvLinkSignInLayout.kt`). El envío, las claves, el sellado, la licencia, el
código de emparejamiento y `completeLogin` no cambian.

| Elemento | Antes | Ahora |
|---|---|---|
| QR | Imagen de 240 dp con margen fino | Tarjeta blanca redondeada, QR dibujado en vectores (nítido a cualquier tamaño), margen de 4 módulos, corrección de errores H y la marca de Aura en el centro (22 % del ancho) |
| Código en texto | Una línea `ABCDE-FGHJK-…` | «¿Sin cámara? Escribe este código» y los cinco grupos grandes y separados en dos líneas |
| Texto «En tu móvil, con la sesión iniciada en Aura, escanea este QR…» | Un párrafo | Título **«Inicia sesión con tu teléfono»** y tres pasos numerados: 1 abre la cámara (o Aura ▸ Ajustes ▸ Cuentas ▸ Iniciar sesión en la TV), 2 escanea o escribe el código, 3 confirma con «Configurar la TV». Misma información |
| Marca | — | Logo y «Aura Hi-Res» encima del título |
| Estado | Texto | Punto de color + texto; el punto late suave solo mientras espera, con la pantalla delante y sin «Modo alto rendimiento». Al terminar dice «Listo» |
| Caducidad | Solo en el texto de privacidad | Además «Caduca a las HH:MM» junto al estado mientras espera (hora calculada una vez por código; sin cuenta atrás) |
| **Código nuevo** | Solo con el código caducado, usado, inválido, fallido o sin conexión | También mientras espera; se oculta solo mientras se aplica una sesión recibida |
| **Reconectar** | Igual | Igual (sin conexión) |
| Texto de privacidad | Igual | Igual, al pie |
| Disposición | Una columna | Ventana ancha y apaisada (TV, tablet girada): QR y código a la izquierda, pasos, estado y botones a la derecha. Resto (tablet vertical, móvil): apilado, QR arriba |
| Mando de la TV | — | El foco empieza en el botón principal visible («Reconectar» o «Código nuevo»); todos los botones tienen anillo de foco y se alcanzan con las flechas |

**Primer arranque** (antes de la licencia, igual que en la TV):

| Aparato | Cuándo sale | Salida |
|---|---|---|
| TV | Como antes: si todavía no puede sonar nada (sin demo ni licencia) | **Configurar sin el móvil** → pantallas de licencia (igual que antes) |
| Tablet (la forma «Tablet» de la fila 895; nunca móvil ni plegable) | NUEVO: solo en el primer arranque (mientras la bienvenida sigue pendiente) y si todavía no puede sonar nada | **Iniciar sesión en este dispositivo** → las mismas pantallas de licencia y después «Conecta tu música» (cuenta de Google) |

Encima del título se lee «Configura Aura con tu móvil». No hay ninguna salida nueva que salte la licencia: las dos llevan a
la puerta de licencia de siempre.

## Anexo 2026-12-03 (b): datos de Apple Music en el álbum, la información de la canción y Novedades — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03), ideas aprobadas «para aprovechar los datos de Apple Music y Spotify». Todo es **añadido**: si Apple no
contesta o no tiene ese álbum o canción, cada pantalla queda exactamente como antes.

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| **«Fuente: Apple Music»** bajo «Acerca de este álbum» (las notas del editor de Apple cuando YouTube no trae descripción; el orden YouTube ▸ Wikipedia ▸ Apple no cambia) | Álbum > Acerca de (móvil); tarjeta «Acerca de» (TV, como nota al pie) | `AuraAlbumScreen.kt` · `TvCollectionScreens.kt` · `AlbumViewModel.kt` · `utils/AppleMusicAlbumPage.kt` | texto informativo | solo si el texto mostrado es el de Apple |
| **Fecha exacta de lanzamiento** de Apple Music en su propia línea, en formato corto y en el idioma de la app («21 sept 2022»), bajo la línea técnica, que conserva el año («ÁLBUM · 2022 · 14 CANCIONES · 44:31»: con la fecha dentro se cortaban las canciones y la duración a 360 dp), y debajo la **línea ℗ de Apple** («℗ 2022 Taylor Swift»: el sello / titular de los derechos) | Álbum > cabecera (móvil); columna izquierda bajo «Álbum • año • N canciones», fecha y ℗ en una línea («21 sept 2022 · ℗ 2022 Taylor Swift») (TV) | `AuraAlbumScreen.kt` (`appleReleaseDateText`) · `TvCollectionScreens.kt` | texto informativo | solo si Apple tiene ese álbum (mismo artista, título normalizado y año ±1); si no, el año de siempre y sin línea ℗ |
| Etiqueta **«En Apple Music: Hi-Res Lossless · Dolby Atmos»** (solo informativa: describe el catálogo de Apple, no lo que suena en Aura; «Lossless» a secas no se nombra porque lo es casi todo Apple) | Álbum > cabecera, bajo la línea ℗ (móvil, en turquesa); segunda línea bajo la línea ℗ (TV) | `AuraAlbumScreen.kt` (`appleAudioLabel`) · `TvCollectionScreens.kt` · `AppleMusicAlbumPage.AudioBadges.highlights` | texto informativo | solo si la página pública del álbum en Apple marca Hi-Res Lossless o Dolby Atmos. **No** en la información de la canción: la página de canción de Apple no trae esas marcas (comprobado 2026-12-03) |
| Bloque **«Créditos»** de Apple Music: **Intérpretes**, **Composición y letra**, **Producción e ingeniería** («Nombre · papel, papel», los papeles en el idioma de la tienda de Apple del país del móvil) y «Fuente: Apple Music» | Información de la canción (la hoja de ⋮ ▸ Información; la misma hoja en el reproductor, la cola y la TV), bajo «Descripción» | `ui/utils/ShowMediaInfo.kt` · `utils/AppleMusicSongCredits.kt` | texto informativo | solo si Apple tiene esa canción (mismo artista y título) y lista créditos; se pide al abrir la hoja (2–3 peticiones, una vez por canción y sesión) |
| Estante **«Próximamente»** también con los estrenos que **Apple Music** anuncia de tus artistas suscritos en Aura; cada tarjeta lleva arriba la píldora **«Próximamente · 4 dic»** (también las de Spotify) o, si ya salió: en una tarjeta de Apple que YouTube Music aún no tiene, **«No disponible aún»**; en la de otra fuente (Spotify), solo la fecha («4 dic»), como antes (no se reproduce: tocarla no abre nada, como antes una tarjeta sin álbum; «Guardar al estrenarse» —antes «Presave»— sigue, anexo NOVA del 2026-12-06) | Novedades > «Próximamente» (móvil: píldora sobre la portada; TV: en el subtítulo de la tarjeta) | `AuraNovedadesScreen.kt` (`upcomingStatusLabel`) · `TvNovedadesScreen.kt` · `NovedadesViewModel.kt` · `releaseradar/AppleReleases.kt` · `ReleaseRadarWorker.kt` (`gatherApple`) | texto informativo | solo artistas suscritos en Aura con ficha en Apple; cuando YouTube Music ya tiene el álbum, la tarjeta se va y el estreno sale como tarjeta normal reproducible en «Estrenos» con la fecha exacta de Apple. Una tarjeta de Apple repetida con la de otra fuente no se dibuja |

## Anexo 2026-12-03 (2.ª ronda): página del artista con Apple Music y Spotify — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «Quiero que el artista en "Aparece en" sea una combinación de los resultados de Apple Music más la de YouTube y el
apartado de Spotify donde dice "Se incluye en"… También quiero el apartado de Recopilaciones que se alimente de Apple Music. Y que toda
su discografía sea la de YouTube más la de Apple Music… También quiero que el último lanzamiento sea el que diga Apple… agrega la
información de Spotify del artista cuando no encuentres resultados… la playlist "This Is"… precargarla en segundo plano… y que cuando el
usuario entre no empiece a reproducir». Más tres ideas que aprobó: «Oyentes mensuales», «Populares en orden real», «Esenciales de Apple».
Cambia el anexo anterior en dos puntos: «This Is» ya **no** necesita Spotify conectado, y al tocarla **ya no suena** (solo se abre).

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ cabecera (móvil) | Nueva pastilla **«N oyentes mensuales en Spotify»** (número completo con los separadores del idioma) junto a la de YouTube Music, con el mismo interruptor «Ver oyentes mensuales». Sin dato de Spotify, no aparece. |
| Artista ▸ cabecera (TV) | Una línea más bajo el nombre: «N oyentes mensuales en Spotify», si Spotify la tiene. |
| Artista ▸ «Acerca de» | Si YouTube Music, Wikipedia y Last.fm no tienen biografía, la de Spotify, con la línea **«Fuente: Spotify»**. |
| Artista ▸ canciones populares | Ordenadas como las más escuchadas en Spotify (si Spotify no tiene, las de Apple Music); una de esas que no esté en la lista de YouTube Music se añade solo si se encuentra en YouTube Music. El resto sigue en el orden de YouTube Music; la sección tiene el mismo largo. |
| Artista ▸ **Último lanzamiento** | El que Apple Music marca como último lanzamiento, salvo que el de YouTube Music sea más nuevo. Si YouTube Music no tiene ese álbum, es una baldosa armada con sus canciones (ver abajo). |
| Artista ▸ Álbumes / Sencillos y EP | Se suman, en su año, los álbumes y sencillos más recientes de Apple Music que la página no tenía (hasta 6 por sección): el álbum de YouTube Music, o una **baldosa armada con sus canciones** (y el vídeo si YouTube Music solo la tiene en vídeo). Si la página no tenía la sección, se crea («Álbumes», «Sencillos y EP»). Sus «Ver todos» también las incluyen (y no incluyen las recopilaciones). |
| Artista ▸ **Recopilaciones** (sección nueva) | Las recopilaciones de Apple Music (hasta 6): el álbum de YouTube Music o una baldosa armada. Salen de las demás secciones propias para no repetirse. «Ver todos» abre la cuadrícula simple. |
| Artista ▸ «Aparece en» | Al final, las listas de Spotify donde está el artista («Se incluye en»: las de Spotify y las de «Descubierto en», hasta 10), sin repetir. |
| Artista ▸ listas de reproducción del artista | «This Is <artista>» **con o sin Spotify conectado**; detrás, las listas editoriales de Apple Music del artista («Esenciales», «Set list»…, hasta 6) con su portada y su curador. |
| Baldosas de lista (This Is, Se incluye en, Esenciales, lanzamiento armado) | Al tocarlas **se abre la lista de canciones y no suena nada**; si aún se están buscando, la lista dice «Por favor, espera» y se va llenando; si no se encuentra ninguna, «Reintentar». Pulsación larga: nada (no son listas de YouTube Music). En las cuadrículas «Ver todos» se abren igual. |

Lo que se busca: una lectura de la página de Spotify del artista (con token anónimo si no hay sesión) y la página de Apple Music que ya se
leía; luego, como mucho, una búsqueda por cada lanzamiento de Apple que falte, 3 lanzamientos armados (4 canciones cada uno antes de
mostrarlos), las 20 primeras canciones de «This Is» y 10 canciones populares que falten. Todo una vez por artista y sesión, en segundo
plano; si algo no responde, la página queda como antes.

## Anexo 2026-12-03: «Tu año en Aura» en Inicio como Spotify

Dueño (2026-12-03): «el apartado de wrapped no lo veo; que lo muestre así como lo muestra Spotify y todo el tiempo que Spotify lo muestra». La tarjeta pequeña de Inicio pasa a ser el mismo cartel grande de la página del resumen («Tu año en Aura <año>», «Descubre la banda sonora de tu año.», botón «¡Vamos allá!»), con el botón de ocultar en su esquina. Sale del 1 de diciembre al **16 de enero** (antes hasta el 7), como Spotify, que mantuvo su resumen 2025 hasta el 16 de enero de 2026. Mismas condiciones (escuchas suficientes del año; oculta hasta el año siguiente si se cierra), misma acción, mismo código de registro. Estadísticas sigue con sus dos accesos.

- **2026-12-03 (revisión del QR):** con el mando, el foco inicial ya no cae en «Código nuevo» mientras se espera (un OK reflejo cambiaba el código que se estaba escaneando): cae en la tarjeta del QR, que no hace nada; «Código nuevo» es el foco solo si el código caducó. En la tablet los textos son neutros («este dispositivo») y el paso 3 dice «confirma con «Configurar la TV» (sirve también para este dispositivo)». Nunca en plegables (sensor de bisagra). El punto de espera late unos 15 s y luego queda fijo.

## Anexo 2026-12-03 (2.ª ronda): modo TV — portadas, fondos sin cortes, géneros que bajan, reproductor e «Información» como Spotify (no se quitó ni se ocultó nada)

Dueño (2026-12-03, fotos de su TV y de Spotify en Android TV): «las portadas tienen que aparecer», «los cortes en el fondo del
diseño no pueden ser posibles», «cuando elijo un género y quiero bajar, no puedo», «quiero la portada del artista» de fondo al
reproducir, «la información del artista tal cual la muestra Spotify», «en la barra de arriba quiero todo menos Escuchar
juntos», «que los fondos oscuros sean igual que los de Spotify», «los mismos tamaños que ofrece Spotify en Android TV», «sus
animaciones también», «el mini reproductor de arriba se anima mientras reproduce». Solo en el modo TV
(`rememberIsTvShell()`); móvil, plegable, tableta y coche no cambian.

| Antes (modo TV) | Ahora (modo TV) |
|---|---|
| Barra ▸ pestaña «Juntos» | Avatar ▸ menú de Aura ▸ «Juntos» (abre la misma pantalla con el mismo manejo de pestaña; registro `UI.TV.MENU_TOGETHER`). La barra queda Inicio · Buscar · Novedades · Tu biblioteca |
| Chip de «lo que suena» con tres barras quietas | Cuatro barras que suben y bajan mientras suena y la app está en pantalla (quietas en pausa); el chip toma el color de la portada |
| Tu biblioteca / Inicio ▸ listas propias y accesos con degradado pastel | Cada lista muestra su portada (la suya o la de su primera canción, como la biblioteca Aura); los accesos sin portada (Me gusta, Exportado, Vídeos exportados, Mi Top, Descargado, En caché, Álbumes favoritos, Podcasts, Local, Historial, Estadísticas, Aleatorio, «Ver todo», búsquedas recientes) muestran el MISMO icono que el móvil sobre gris oscuro |
| Inicio ▸ «Acceso rápido» como estante de tarjetas, debajo de «Para ti» | Inicio ▸ cuadrícula de accesos rápidos al estilo Spotify (cuatro por fila, imagen a la izquierda y título), justo bajo los chips y antes de «Para ti»: Me gusta, Descargado, Mi Top, Aleatorio y las listas fijadas en Inicio (mismas rutas, menús y registros). El título «Acceso rápido» ya no se dibuja, como en Spotify |
| Franja oscura bajo la barra con un corte vertical (fondo de la ventana) | El fondo gris de cada pantalla de la TV sube por debajo de la barra; la barra es un velo de arriba abajo de todo el ancho |
| Fondo gris #262626 / gris claro #3A3A3A | Los de Spotify, muestreados de sus fotos: #121212 y #333333 (`TvColors`, con la foto de cada uno) |
| Buscar ▸ «Explorar» (la pestaña Aura metida en una caja de 720 dp) | Buscar ▸ «Explorar»: los estados de ánimo y géneros como filas de la propia lista de Buscar (cuatro por fila, el color de YouTube Music como franja); mismo `MoodAndGenresViewModel`, misma ruta por tarjeta. «Sugerencias» y «Álbum» siguen siendo las pestañas Aura |
| Un género / estado de ánimo (rejilla clásica `YouTubeBrowseScreen`) | Página de la TV: su título y un estante por sección de YouTube (tarjetas de la TV; OK y pulsación larga como en el resto de la TV); mismo `YouTubeBrowseViewModel` (y los mismos filtros de explícito, vídeos y Shorts). Registro `UI.YTBROWSE.ITEM` / `ITEM_MENU` como antes |
| Inicio ▸ «Estado de ánimo y géneros» ▸ «Ver todo» (pantalla Aura) | Pantalla de la TV con las mismas filas de géneros de Buscar |
| Reproductor ▸ fondo de un color sacado de la portada | La foto del artista a pantalla completa (la de la biblioteca o la cabecera de su página de YouTube Music, pedida una vez por artista), o la portada si no hay; sin desenfoque, con dos degradados para leer el texto; cambia con un fundido |
| Reproductor ▸ «Información» (abría la hoja de formato de la canción) | «Información» abre el panel del artista como Spotify: la pantalla toma el color de la portada; portada grande con la canción y el artista; tarjeta «Acerca del artista» con su foto, nombre, suscriptores / oyentes mensuales de YouTube Music, la biografía (la de YouTube Music o la de la web con su fuente; OK la despliega), «Suscribirme/Suscrito», «Ir al artista» y **«Detalles de la canción» = la hoja de formato de antes** (nada se pierde). Atrás lo cierra |
| Página del artista: retrato redondo a la izquierda, «Acerca de» al final de los estantes, un chip mostraba solo su sección | La foto del artista llena la parte de arriba a la izquierda y se funde con el fondo; debajo nombre, oyentes, el extracto de la biografía (enfocable; OK la despliega) y los botones; los chips SALTAN a su estante (Todo vuelve arriba) sin ocultar los demás. Mismos estantes, «Ver todo», botones y registros |
| Álbum / EP / lista online | Mismas partes con las proporciones de Spotify: columna izquierda 0,36 del ancho, portada hasta 146 dp, filas de 82 dp con portada de 62 dp, barra de desplazamiento fina a la derecha de la lista |
| Tamaños y márgenes | Los de Spotify medidos en sus fotos y pasados a una pantalla de 960×540 dp (`TvDesign.kt`); `TvScaled` dibuja cada pantalla de la TV y la barra sobre esa pantalla de diseño, así que mantienen la proporción de Spotify en cualquier TV |
| Animaciones | Páginas: fundido de 220 ms con un ligero crecimiento (salida 150 ms) en vez del deslizamiento del móvil; la tarjeta enfocada crece ×1,05 en 300 ms (vuelve en 500 ms, curva estándar de Android TV) y su contorno blanco aparece con ella; el reproductor sube 48 dp mientras aparece; fondos con fundido de 400 ms. Con «Modo ligero», sin transiciones de página |
| Atrás en una pestaña (Inicio, Buscar, Novedades, Tu biblioteca) | 1.º lleva el mando a la pestaña elegida de la barra; 2.º hace lo de siempre (el Atrás propio de la pantalla —p. ej. quitar el chip de ánimo de Inicio—, luego Inicio, luego salir). En páginas (álbum, artista…) Atrás vuelve como antes, a la tarjeta de la que se salió |
| Barra de arriba | Sin franja propia (flota sobre el fondo; el velo de arriba lo pone la imagen de fondo), 10 dp más abajo; al subir a la barra el mando cae en la pestaña de la pantalla abierta |
| Inicio ▸ cabecera | Visible mientras el mando está en «Tu año en Aura» o en la primera fila; se pliega al bajar a cualquier otra fila (sigue al foco, no al scroll; al salir de la lista se queda como estaba); «Tu año en Aura» (1 de diciembre – 16 de enero) es la primera fila, centrada, como el Wrapped de Spotify |
| Desplazamiento con el mando | La fila enfocada se coloca a 48 dp del borde (el título del estante queda visible; la primera tarjeta, en el margen) |

Solo adaptadas (pantallas Aura de siempre bajo la barra de la TV, con el anillo del mando): listas propias (`local_playlist`),
listas automáticas (Me gusta, Descargado, Exportado…), Mi Top, En caché, Álbumes favoritos, Podcasts, Local, Historial,
Estadísticas, Juntos, Ajustes, cuenta y «Gestionar» de la biblioteca.

**Posición y chip (mismo día):** el cartel abre Inicio, justo debajo del saludo y antes de «Pedir música» y del Acceso rápido (antes iba tras el Acceso rápido). Además, como el chip resaltado de Spotify, la fila de chips de Inicio empieza con el chip **«Tu año en Aura»** (resaltado) mientras dura la ventana del cartel y hay escuchas suficientes, aunque el cartel se haya ocultado; abre el resumen del año (`UI.HOME.WRAPPED_CHIP`). Sin chips de estado de ánimo, la fila sale solo con ese chip. No se quitó ni se ocultó nada.

## Anexo 2026-12-03: descubrimiento con Apple Music, Spotify y YouTube Music — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): usar lo que Aura ya puede leer de Spotify, Apple Music y YouTube Music para mejorar Inicio, Buscar y
Estadísticas (móvil, plegable y tableta; la TV no cambia). Todo es **nuevo y se añade**: ningún estante, pestaña ni control
existente cambia de sitio ni desaparece. Cada estante nuevo sale solo cuando tiene datos (los de siempre nunca lo esperan) y se
oculta si la red falla; ninguno sale en el Modo rendimiento ni sin conexión. Código: `utils/discovery/` (lectores, reglas y
caché), `viewmodels/DiscoveryViewModel.kt`, `ui/newui/AuraDiscoveryShelves.kt` y `AuraDiscoveryExplore.kt`.

| Pantalla | Elemento nuevo | Dónde | Qué hace |
|---|---|---|---|
| Inicio | **Lanzamientos de la semana** | Tras «Novedades de tus artistas» (si no está, tras «Seguir escuchando»; si tampoco, antes de «Estado de ánimo y géneros») | Álbumes y canciones de la página «Nuevo» de Apple Music del país de contenido, publicados en los últimos 7 días (sin mezclas de DJ ni preestrenos), primero los de tus géneros. Álbum: abre su álbum de YouTube Music (o, si no hay, la lista de canciones del lanzamiento, sin reproducir). Canción: suena (radio). Subtítulo: artista · género |
| Inicio | **Listas editoriales de tus géneros** | Tras «Tus mixes» (o el estante más cercano) | Hasta 10 listas editoriales de Spotify de las categorías de tus 2 géneros principales. Tocar abre la lista de canciones (encontradas en YouTube Music) **sin reproducir** |
| Inicio | **Descubre por artistas parecidos** | Tras «Descubre» (o el más cercano) | Hasta 10 artistas que Spotify relaciona (o Apple Music, si Spotify no responde) con tus 4 artistas más escuchados, **sin** ninguno que ya esté en el móvil (biblioteca, historial, seguidos). Tocar reproduce su canción más popular (radio); pulsación larga, el menú de la canción. Etiqueta «Porque escuchas a …» |
| Inicio | **Lo más escuchado en tu país** | Tras «Lo más escuchado este mes» (o el más cercano) | Top de hoy del país de contenido: lista de Apple Music unida al «Top 50» de Spotify del país (si Spotify lo da). Canción: suena (radio); «Reproducir todo»: la lista entera; fila «ÁLBUMES»: abre el álbum |
| Inicio | Regla «sin contenido repetido» (fila 928) | Los cuatro | No repiten nada de lo que ya enseña Inicio ni entre ellos; con menos de 3 elementos el estante no sale |
| Buscar ▸ Explorar | **Explorar categorías** | Arriba de los estados de ánimo y géneros de siempre | Categorías de música de Spotify (géneros, estados de ánimo, décadas, actividades; sin pódcasts ni audiolibros), en el idioma de la app, como baldosas Aura con su imagen. Tocar abre una hoja con sus listas; una lista se abre como lista de canciones **sin reproducir** |
| Buscar (campo vacío) | ~~**Tendencias de búsqueda**~~ | — | **Quitado 2026-12-03 por orden del dueño** («Las tendencias de búsquedas que me salen a la hora de buscar no las quiero»). El campo vacío vuelve a mostrar solo el historial. La pestaña «Tendencias» de Buscar no cambia |
| Estadísticas | **Popularidad** | Tras el estante de artistas | «Descubridor: N/100» según los oyentes mensuales en Spotify de tus 8 artistas más escuchados del periodo elegido (100 = casi nadie los conoce), y «Tus artistas menos conocidos» con sus oyentes; tocar abre el artista |

Peticiones y caché: listas del país y lanzamientos, una vez al día por país (guardadas en el móvil); categorías de Spotify, una
vez al día por idioma; las listas de una categoría, las canciones de una lista y los datos de un artista, una vez por sesión.
Del móvil solo salen el país de contenido y los nombres de tus artistas más escuchados (para buscarlos en Spotify y Apple Music).

## Anexo 2026-12-03 (3.ª ronda): «Último lanzamiento» compara YouTube Music, Apple Music y Spotify — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «El último lanzamiento de cada artista, lo compare de YouTube Music, Apple Music y Spotify Music y que ponga el que
tiene la fecha más reciente». Cambia la fila «Artista ▸ Último lanzamiento» del anexo de la 2.ª ronda; el resto de la página no cambia.

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ **Último lanzamiento** (móvil, plegable, tableta y TV) | Compiten tres candidatos: el de YouTube Music (fechado con iTunes, como antes), el que Apple Music marca como último lanzamiento y el más reciente de Spotify (su «Último lanzamiento», o el primer álbum o sencillo si Spotify no lo marca). Gana la **fecha más reciente**. Si dos salen el mismo día gana YouTube Music, luego Apple Music, luego Spotify. Un candidato sin fecha conocida nunca gana a uno con fecha. |
| Candidato de Apple Music o de Spotify | Solo cuenta si es del propio artista: un álbum de sus propias secciones, o uno encontrado en YouTube Music acreditado a él y que sea la misma versión (en vivo, remix…); nunca un disco de «Aparece en» (fila 319). Si YouTube Music no tiene el álbum, es una **baldosa armada con sus canciones**, como la de Apple: al tocarla se abre la lista y no suena nada. |

Lo que se busca: la página de Spotify del artista ya se leía (no se pide otra vez); solo si el lanzamiento de Spotify es más nuevo que el
de Apple, una búsqueda en YouTube Music y, si no hay álbum, la lista de canciones de ese lanzamiento en Spotify y su primera canción en
YouTube Music. Una vez por artista y sesión, en segundo plano; si algo no responde, la tarjeta queda como antes.

## Anexo 2026-12-03 (4.ª ronda): «Qué muestra el inicio» con modo Híbrido — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «Que haya otra opción híbrida aparte de solo mi gusto para que se combine mi gusto con esto». El conmutador
«Solo recomendaciones por mis gustos» (Ajustes ▸ Contenido ▸ Inicio y descubrimiento, fila de la línea 2983) pasa a ser una
**elección de tres** en el mismo sitio; sus dos valores de antes siguen ahí («Solo mi gusto» = encendido, «Todo» = apagado) y la
clave guardada no cambia (`homeTasteOnly`), así que nadie pierde su ajuste. La búsqueda de Ajustes encuentra la fila por su nombre
nuevo, por «Híbrido» y por el nombre viejo.

| Pantalla | Elemento | Dónde | Qué hace |
|---|---|---|---|
| Ajustes ▸ Contenido | **Qué muestra el inicio** (antes «Solo recomendaciones por mis gustos») | Inicio y descubrimiento, primera fila | Abre la elección con su explicación: **Solo mi gusto** · **Híbrido: tu gusto + lo que suena** (nuevo, por defecto) · **Todo**. La descripción de la fila dice el modo elegido |
| Inicio | Modo **Solo mi gusto** | — | Como antes, y además sin «Lo más escuchado en tu país» ni «Lanzamientos de la semana» (ni se piden a la red) |
| Inicio | Modo **Híbrido** | — | Los estantes de tu gusto **más** «Lo más escuchado en tu país» y «Lanzamientos de la semana»; lo demás genérico de YouTube («De la comunidad» y sus secciones crudas) sigue fuera |
| Inicio | Modo **Todo** | — | Como el antiguo apagado: todo, con los cuatro estantes de descubrimiento |
| Inicio | «Listas editoriales de tus géneros» y «Descubre por artistas parecidos» | — | Salen en los tres modos: se construyen con tu gusto |

Nota 2026-12-03 (4.ª ronda): los cuatro estantes de descubrimiento de Inicio tampoco salen en un coche ni en una caja sin pantalla
táctil (la misma regla `rememberIsTvOrCar()` que ya seguían Buscar y Estadísticas); antes solo los quitaban el Modo rendimiento y sin
conexión.

Chip **«Gusto + tendencias»** (4.ª ronda, dueño 2026-12-03: «que salga la opción para cambiar a donde sale todo más mi gusto. Y si la
vuelvo a tocar se desactive, así como los demás»): Inicio ▸ fila de chips de estados de ánimo (debajo de «Pedir música» y el Acceso
rápido), justo tras «Tu año en Aura» cuando sale, si no el primero; móvil, plegable y tableta, nunca en Modo rendimiento ni sin
conexión. Marcado = modo Híbrido. Tocarlo activa Híbrido; volver a tocarlo vuelve al modo de antes (Todo si venía de Todo; si no,
Solo mi gusto). Escribe las mismas claves que Ajustes, así que los dos siempre dicen lo mismo. No toca el chip de estado de ánimo
elegido: los dos pueden estar marcados; mientras hay un estado de ánimo abierto se ve su página, y el modo se nota al cerrarlo.

Nota 2026-12-03 (4.ª ronda): al tocar una canción o un álbum de «Lo más escuchado en tu país» o de «Lanzamientos de la semana», la
tarjeta tocada muestra un círculo de carga mientras se busca en YouTube Music (con «Reproducir todo», junto al título del estante); si no
se encuentra, sale el aviso «No se encontró en el catálogo de Aura» como antes. Mientras busca, los demás toques se ignoran.

## Anexo 2026-12-03 (c): «Más de <artista>» al final del álbum — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): «Más de este artista» al final de cada álbum, como Spotify. El estante que ya existía («Más del mismo artista»,
`moreFromArtist`) **se mueve** al final de la página y cambia lo que muestra; ningún otro estante cambia.

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| Estante **«Más de <artista>»** (antes «Más del mismo artista», en medio): los álbumes, EP y sencillos del artista del álbum, **del más nuevo al más viejo**, sin el álbum abierto, sin estantes de invitado, cada lanzamiento una vez; tocar → `album/{id}`, pulsación larga → su menú (como antes) | Álbum > último estante (móvil, plegable, tableta); TV: último estante antes de «Acerca de» | `ui/newui/AuraAlbumScreen.kt` · `ui/tv/TvCollectionScreens.kt` · `viewmodels/AlbumViewModel.kt` · `viewmodels/AlbumMoreFromArtist.kt` | navegación | si el artista tiene otros lanzamientos; sin nombre de artista, el título de siempre («Más del mismo artista») |
| **Cabecera con chevrón** del estante (móvil) / **tarjeta «Ver todo»** al final (TV) → la discografía del artista: el mismo «Ver todos» de su estante de álbumes en la página del artista (lista de YouTube Music o la reconciliada con iTunes); la página del artista si no tiene ese estante | Álbum > «Más de <artista>» | `AuraAlbumScreen.kt` (`openArtistDiscography`) · `TvCollectionScreens.kt` | navegación | ídem |

## Anexo 2026-12-03 (d): «Lanzamientos por género» en Novedades — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-03): lanzamientos por género en Novedades, con tus géneros primero. Es **añadido** y va **después** de los estantes de
los artistas que sigues (fila 517: ellos siguen primero y no cambian); si Apple no contesta, Novedades queda como antes.

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| Sección **«Lanzamientos por género»** (con el país de contenido al lado) y su fila de **chips de género** de Apple Music, con el nombre en el idioma de la app cuando Apple lo tiene (los que encajan con tus géneros primero, luego el orden de Apple); tocar un chip carga ese género | Novedades > al final (móvil, plegable, tableta) | `ui/newui/AuraNovedadesScreen.kt` · `ui/newui/AuraDiscoveryShelves.kt` (`auraGenreReleasesItems`) · `viewmodels/DiscoveryViewModel.kt` · `utils/discovery/DiscoveryRepository.kt` | navegación | solo con el filtro «Todo»; nunca sin conexión, en Modo rendimiento, en un coche, en la TV ni en una caja sin pantalla táctil; sin género tuyo conocido no se abre ninguno hasta tocar un chip. **Dueño 2026-12-04 («Dejarla solo con seguidos»):** solo salen álbumes y canciones de artistas que sigues en Aura (cuenta cada artista acreditado: «A, B & C», «A feat. B»); si no sigues a ninguno, la sección no aparece; seguir o dejar de seguir a alguien se nota al momento, sin volver a pedir nada a Apple; un género sin nada de tus artistas deja el chip marcado y el texto «Ninguno de tus artistas tiene lanzamientos en este género» (los chips no se quitan: saber si un género tiene algo costaría pedir todas sus páginas) |
| Tarjetas de **álbumes nuevos** del género → su álbum de YouTube Music (o la lista de canciones del lanzamiento de Apple si no está); círculo de carga mientras busca | Novedades > «Lanzamientos por género» | ídem | navegación | si el género trae álbumes nuevos de artistas que sigues |
| Fila **CANCIONES** (las «mejores canciones nuevas» del género) → la reproduce (radio de esa canción); círculo de carga mientras busca | Novedades > «Lanzamientos por género» | ídem | reproducción | si el género trae canciones de artistas que sigues |

## Anexo 2026-12-04: Last.fm fuera del código — orden del dueño

Dueño (2026-12-04): «La de Last.fm, busca una alternativa y cuando la encuentres elimina a Last.fm del código». La clave de Aura
contesta a todas las lecturas públicas de Last.fm con el error 33 («Pro Required», medido el 2026-12-04), así que estas piezas ya no
traían nada.

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ «Acerca de» (móvil y TV) | Ya no se pide la biografía a Last.fm. El orden queda: YouTube Music, Wikipedia (idioma de la app), Apple Music (idioma de la app), Wikipedia en inglés y Spotify. Desaparece la línea «Fuente: Last.fm (CC BY-SA)», que ya no podía salir (Last.fm no contestaba). |
| Ajustes ▸ Scrobbling ▸ «Mejorar recomendaciones con Last.fm» (y su resultado en la búsqueda de Ajustes) | **Se quita.** Pedía a Last.fm tus artistas más escuchados y tus «me gusta» (`user.getTopArtists` / `user.getLovedTracks`) y la clave de Aura recibe el error 33 en las dos, para cualquier usuario: el interruptor ya no podía sincronizar nada. Lo que se guardó la última vez que funcionó (tu lista de artistas de Last.fm y su fecha) ya no se usa y se borra del aparato al abrir la app. Lo demás de la pantalla (cuenta de Last.fm, scrobbling, «Reproduciendo ahora», los tres ajustes de scrobbling, ListenBrainz y métricas a Google) no cambia. |

## Anexo 2026-12-04: importación de gustos desde ListenBrainz — orden del dueño

Dueño (2026-12-04): «Quiero importar desde ListenBrainz». Ocupa el sitio de la importación de Last.fm quitada el mismo día. Es
**añadido**: nada de la pantalla desaparece ni se oculta.

| Pantalla | Qué cambia |
|---|---|
| Ajustes ▸ Scrobbling ▸ grupo «ListenBrainz» ▸ **«Mejorar recomendaciones con ListenBrainz»** (y su resultado en la búsqueda de Ajustes) | **Nuevo interruptor**, apagado por defecto y activo solo con un token de ListenBrainz. Encendido, pide una vez al activarlo y luego como mucho una vez al día (con conexión y sin batería baja) tus artistas más escuchados y tus canciones favoritas de ListenBrainz, y los usa como señal secundaria para las recomendaciones. Debajo dice cuándo se sincronizó y cuántos artistas usa. Al apagarlo se cancela la tarea y se borra lo guardado. |

## Anexo 2026-12-04: listas de otras apps sin las canciones que no se encontraron — orden del dueño

Dueño (2026-12-04): «Dentro de las listas que vienen de otras apps, una vez que no se encontraron todos los resultados por todos los
medios posibles, eliminas las que no están disponibles y solo dejas las que se puedan escuchar». **Quita filas a propósito**; lo
quitado queda contado al final de la lista. Pantalla: la lista de canciones de las baldosas de Apple Music y Spotify (This Is, Se
incluye en, Esenciales, lanzamientos armados, listas de Inicio y Explorar) — `ui/newui/AuraArtistItemsScreen.kt`, la misma en la TV.

| Pantalla | Antes | Ahora |
|---|---|---|
| Lista de otra app ▸ canción que no está en YouTube Music | Fila atenuada en su sitio («… · No se encontró en el catálogo de Aura»), sin acciones | **Mientras la lista se busca, o si la búsqueda se paró sin red: igual que antes.** Cuando la búsqueda de esa canción terminó del todo (todos los pasos), la fila **desaparece** y las demás quedan en su orden; sigue oculta mientras la lista se vuelve a comprobar (al abrirla o en la revisión diaria), así que nada se mueve. La copia guardada en el móvil la conserva, para que la revisión diaria o «Reintentar» la vuelvan a buscar; con «Reintentar» vuelve atenuada mientras se busca |
| Lista de otra app ▸ final de la lista | «Reintentar» (si faltaban canciones o la búsqueda se paró) | **Nueva línea «N canciones no disponibles»** encima del mismo «Reintentar», solo si se quitaron filas. Si «Reintentar» encuentra alguna, aparece en su sitio |
| Lista de otra app ▸ número bajo el título | Todas las filas, también las atenuadas | Solo las canciones que se pueden escuchar |

## Anexo 2026-12-04: portadas reales en las tarjetas de géneros y estados de ánimo, como Apple Music — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-04, captura de Buscar ▸ Explorar en su plegable): «Esto no me gusta que los géneros tengan esas portadas» (un cuadro
de color con una letra); eligió «Como Apple Music». Es **añadido**: mismas tarjetas, mismo nombre, mismo color, mismo destino al
tocarlas; solo cambia la portada.

| Pantalla | Qué cambia |
|---|---|
| Buscar ▸ Explorar (géneros y estados de ánimo de YouTube Music), Inicio ▸ «Estado de ánimo y géneros» y la pantalla «Estado de ánimo y géneros» | La portada de cada tarjeta es la imagen de Apple Music de ese género, estado de ánimo o década (sus salas «Browse by Genre», «Decades» y «Moods and Activities» del país de contenido, leídas una vez al día); si Apple no tiene ese género, la portada de la primera lista de la página de YouTube Music que abre la tarjeta (una vez al día por tarjeta, solo las que se ven). Mientras carga, o si no hay imagen, la portada es solo el color del género, **sin letra** (dueño: «sin letras»); «Tu año en Aura» conserva la inicial. |
| TV ▸ Buscar ▸ Explorar y TV ▸ «Estado de ánimo y géneros» | La tarjeta de la TV (placa gris con la franja de color y el nombre) lleva además esa imagen en su extremo derecho cuando existe; sin imagen queda como antes. |
| Buscar ▸ Explorar ▸ categorías de Spotify, «Tu año en Aura» ▸ géneros | Sin cambios: las de Spotify siguen con su propia imagen y «Tu año en Aura» con tus propias portadas. |

## Anexo 2026-12-05: Inicio del teléfono sin «Tus listas de la nube» — orden del dueño

| Pantalla | Qué cambia |
|---|---|
| Inicio (teléfono, tableta y plegable) ▸ estante «Tus listas de la nube» (filas de las listas de la cuenta: cabecera con avatar y nombre → `account`, tarjetas → `online_playlist/{id}`) | **Quitado de Inicio** (dueño: «en el apartado de Inicio no quiero el que dice Tus listas en nube»). Las listas de la cuenta siguen en Biblioteca ▸ Listas (sincronización de la cuenta) y la TV conserva su estante con «Ver todo» → `account`. La pantalla `account` (chips Listas / Álbumes / Artistas) queda sin puerta en el teléfono: su única entrada era la cabecera de ese estante. |

## Anexo 2026-12-05 (b): «Canciones sugeridas» con la apariencia de Aura — orden del dueño (no se quitó ni se ocultó nada)

| Pantalla | Qué cambia |
|---|---|
| Lista propia ▸ pie ▸ «Canciones sugeridas» | Mismo contenido y mismos gestos, dibujados con las piezas de Aura (dueño: «nada que ver con la apariencia de Aura»): título como el de las demás secciones, botón de actualizar, y cada canción en el renglón de las listas de Aura (portada, título, artista, línea fina entre renglones). Tocar la **portada** sigue siendo la vista previa, tocar el **renglón** la reproduce, y el «+» de la derecha la añade y pasa a ✓. El esqueleto de carga y el plegado cuando no hay sugerencias no cambian. |

## Anexo 2026-12-05 (c): menú ⋮ del reproductor sin lo que el reproductor ya muestra — orden del dueño

| Pantalla | Qué cambia |
|---|---|
| Reproductor a pantalla completa (teléfono, tableta, plegable) ▸ barra inferior ▸ ⋮ | El menú deja fuera las filas de los controles que ese mismo reproductor ya tiene a la vista (dueño: «no quiero nada que esté repetido en ese menú si son cosas que ya están visibles en el reproductor en pantalla completa»): «Ir al artista» y «Suscribirme» (chips bajo el título y la línea del artista), «Ver álbum» (chip, cuando la canción trae su álbum), «Aleatorio» y «Repetir» (botones del transporte), «Añadir a lista de reproducción», «Exportar MP3 o vídeo» y «Compartir» (fila de accesos rápidos: lista, descarga y compartir), «Vídeo» (chip Vídeo/Canción) y «Dispositivos de audio» (botón de salida de la misma barra). **Siguen en el menú:** volumen, temporizador, Ecualizador, Sonido, Detalles, Ajustes, Iniciar radio, Avanzado, Cargar de nuevo, biblioteca, tono de llamada, podcast, Escuchar juntos, Re sincronizar y Modo Ambiente. «Aleatorio» se conserva mientras se controla otro dispositivo (es su único mando remoto), «Ver álbum» cuando el álbum solo lo conoce la biblioteca, y «Vídeo» para un vídeo exportado que el chip no ofrece. |
| Cola desplegada ▸ ⋮ y TV ▸ «Más opciones» | Sin cambios: ahí esos controles no están a la vista, así que el menú conserva todas sus filas. |

## Anexo 2026-12-05 (d): portada en las sugerencias de búsqueda — orden del dueño (no se quitó ni se ocultó nada)

| Pantalla | Qué cambia |
|---|---|
| Buscar ▸ panel de sugerencias mientras se escribe ▸ «Sugerencias», y la búsqueda rápida del reproductor ▸ «Sugerencias» | Cada sugerencia lleva delante la **portada** de lo que nombra (dueño: «cuando busco algo y sale la sugerencia quiero que también salga la portada, sea de canción, cantante, disco o playlist»): redonda si es un artista, cuadrada si es canción, disco o lista. Aparece al dejar de escribir un instante; mientras no se conoce (o si ese texto no nombra nada con portada) queda la lupa de siempre en el mismo hueco, así que el texto no se mueve. Tocar la fila sigue buscando ese texto y ↖ lo sigue copiando al campo. |
| Buscar ▸ «Historial» y «Mejor resultado» | Sin cambios: el historial conserva su reloj, su ✕ y su ↖; «Mejor resultado» ya mostraba su portada. |

## Anexo 2026-12-05 (e): página de artista sin repetidos y discografía sin álbumes ajenos — orden del dueño

Orden: «no quiero nada repetido cuando entro a la página de un artista» y «en las discografías de los cantantes, no en todos pero
en algunos, mete álbumes que nada que ver con el artista».

| Pantalla | Qué cambia |
|---|---|
| Página de artista (móvil y TV), estantes | Un estante ya no dibuja lo que un estante anterior ya muestra: el «Último lanzamiento» fijado no se repite en su estante («Álbumes» / «Sencillos y EP») y un mismo elemento no sale en dos estantes. **No se pierde nada:** el «Ver todos» de cada estante conserva la lista completa, y un estante que se quedaría vacío conserva sus elementos para que su «Ver todos» siga a mano. |
| Página de artista, «Álbumes» y «Sencillos y EP» | Un lanzamiento que Apple Music lista como álbum y como sencillo entra en un solo estante. El mismo lanzamiento que llega con dos ids (el de la página, sin artista en sus datos, y el encontrado por búsqueda) se muestra una vez. |
| «Ver todos» de la discografía, fechas de «Último lanzamiento» y radar de Novedades por iTunes | Un lanzamiento de iTunes, o un álbum de YouTube Music que la discografía completa acepta, solo se atribuye al artista si el nombre es el mismo (número final aparte: «Juan Luis Guerra 4.40») o si encabeza un crédito conjunto («Bob Marley & The Wailers»). Un nombre más largo que solo empieza igual es otro artista («Selena Gomez» no es «Selena»). |
| «Tu biblioteca» frente a «Canciones populares» | Sin cambios: una canción tuya que además es popular puede salir en los dos (son estantes de naturaleza distinta). |

## Anexo 2026-12-05 (f): las listas de otras plataformas se abren con la página de playlist — orden del dueño

Orden: «en las playlist que trae de otras plataformas, cuando entre a ellas tiene que ser la misma interfaz de las otras playlist,
porque se ven muy básico».

| Pantalla | Qué cambia |
|---|---|
| Lista traída de otra plataforma (Spotify / Apple Music / un lanzamiento que solo tiene Deezer): se abre desde la página del artista, desde las tarjetas de listas de Spotify y desde los lanzamientos de Inicio y Novedades | Deja de ser la lista plana de «ver todos» y pasa a la página de playlist (`AuraExternalListScreen.kt`): portada (la de la tarjeta desde la que se abrió; si no hay, mosaico 2×2 de las primeras carátulas encontradas), título, «Fuente: Spotify» / «Fuente: Apple Music» / «Fuente: Deezer», línea «N canciones • duración • Explícito» (solo las encontradas), botones «Aleatorio» y «Reproducir», y fila «Descargar o exportar» · «Buscar» · «Más opciones». Filas con el estilo de las playlists: carátula, corazón, marca de descarga, duración y ⋯ (columna de género en pantalla ancha). |
| Ídem — lo nuevo | «Aleatorio» y «Reproducir» sobre las canciones encontradas; «Descargar o exportar» (hoja de descarga); «Buscar» dentro de la lista (campo en línea, «No se han encontrado resultados» si no hay coincidencias); «Más opciones» (menú de selección sobre las canciones encontradas, donde está «añadir a una lista»). |
| Ídem — lo que se conserva | Abrir no reproduce. Orden de la plataforma de origen; las filas se van rellenando; fila atenuada e inerte «No se encontró…» mientras se busca; al terminar, «N canciones no disponibles» + «Reintentar»; carga «Por favor, espera»; fallo → «Reintentar». Tocar = reproducir desde esa canción (o pausar si es la que suena); pulsación larga y ⋯ = menú de la canción; deslizar = me gusta / añadir a una lista; foco de mando en TV. Las no encontradas no se reproducen, mezclan, descargan ni cuentan. |
| Ídem — lo que NO tiene (decisión) | Sin «Compartir» (una lista externa no tiene enlace propio). Sin modo selección: la pulsación larga sigue abriendo el menú de la canción. «Guardar» llegó con la fila 1006 (2026-12-07, ver abajo). |
| Listas «ver todos» genéricas del artista (álbumes, sencillos, vídeos, canciones) | Sin cambios. |

## Anexo 2026-12-05 (g): errores encontrados al revisar botones, puertas y algoritmos sin IA — orden del dueño

Orden: «revisa cada función, botón y característica y todos sus algoritmos sin IA y cómo ordena y obtiene su contenido… y cualquier
error repáralo».

| Pantalla | Qué cambia |
|---|---|
| Enlaces `vnd.youtube:<id>` y `spotify:track:<id>` abiertos con Aura | Se abren (reproducen / buscan la canción) en vez de cerrar la app. |
| Ajustes ▸ búsqueda | Dejan de ofrecerse «Calidad de sonido» y «Calidad de descarga»: esos controles ya no existían en Reproductor (los sustituyen «Calidad con Wi-Fi» y «Calidad con datos móviles», que siguen en la búsqueda). |
| Biblioteca ▸ Canciones, «Me gusta», subidas y canciones exportadas — orden «Artista» | Ordena de verdad por artista y, dentro de cada artista, por álbum (antes reagrupaba por título de álbum). |
| Biblioteca ▸ Artistas — orden «Nombre» | Usa el alfabeto del idioma: los nombres en minúscula o con acento ya no quedan después de la «Z». |
| Biblioteca ▸ búsqueda | También encuentra los álbumes guardados con el corazón y los artistas seguidos sin canciones guardadas. |
| Inicio ▸ «Favoritos olvidados» (y la bolsa de «Para ti») | Incluye también las canciones que llevan más de 30 días sin sonar, las más escuchadas primero. |
| Inicio ▸ estantes que cargan al bajar y páginas de un chip de ánimo | Dejan fuera lo marcado «No me gusta», como la primera carga. |
| Novedades ▸ «Todo» | Con exactamente 9 o 10 estrenos, el 9.º y el 10.º se muestran junto a los primeros (antes no se dibujaban). |

## Anexo 2026-12-05 (h): gama baja — orden del dueño («lo más optimizada posible para… gama baja sin dar problemas»)

No se añade, quita ni mueve ningún botón.

| Pantalla | Qué cambia |
|---|---|
| Reproductor ▸ portada | Fuera de «Ahorro de datos» y del «Modo rendimiento», la portada se pide a 1200 px (misma calidad JPEG 95) cuando el lado menor de la ventana no pasa de 1200 px, y a 2048 px por encima; un plegable conserva siempre 2048 px. Nunca tiene menos píxeles de los que la ventana puede dibujar. La portada de la canción siguiente se descarga ya en ese mismo archivo, así está lista al empezar. «Ahorro de datos» (544 px) y «Modo rendimiento» (800 px) piden lo mismo que antes. |
| Álbum, artista y lista en línea | Cuando Android avisa de que falta memoria, se sueltan las copias de la sesión que solo aceleran la siguiente visita (la página del álbum y sus estantes, la página del artista y sus populares ampliados, la lista ya reparada). Lo que está en pantalla no cambia; la siguiente visita vuelve a cargarlo (la página del artista guardada en el teléfono se sigue pintando al instante). |

## Anexo 2026-12-05 (i): listas de otras plataformas — nunca vacías y más maneras de completarlas — orden del dueño

No se añade ni se quita ningún botón: cambia lo que el motor de estas listas hace por dentro.

| Pantalla | Qué cambia |
|---|---|
| Lista de otra plataforma (página de artista ▸ «This Is…», listas y lanzamientos de Spotify / Apple) | Una lista ya no queda vacía para siempre: si la plataforma responde sin canciones se vuelve a leer (reintentos y «Reintentar»), y una lista de Spotify que no se puede leer se toma de su página pública. |
| Lista de otra plataforma | Mientras no se haya encontrado ninguna canción, no se oculta ninguna: se ven todas atenuadas como «No encontrada» con «Reintentar» al final; al volver a entrar o al tocar «Reintentar» se buscan todas otra vez. Con al menos una encontrada, la regla del 2026-12-04 (ocultar las no disponibles y mostrar «N canciones no disponibles») sigue igual. |
| Lista de otra plataforma | Las canciones que faltan se buscan además por: las canciones propias del artista en YouTube Music, el álbum de origen, una lista de la comunidad que sea esa misma lista, la segunda página de resultados y la búsqueda «título álbum». Solo al abrir la lista, nunca en la precarga, y con la misma regla estricta de «es la misma grabación». |

## Anexo 2026-12-05 (j): modo sin conexión con red conectada pero sin internet — orden del dueño («el modo offline no se activa cuando no hay internet»)

| Pantalla | Qué cambia |
|---|---|
| Inicio | La tarjeta «Parece que no tienes conexión a internet. / Continuar sin conexión» sale también con Wi-Fi o datos conectados cuando el feed de Inicio no pudo cargar por falta de internet y Android marca esa red como sin internet (no validada). Nunca con VPN, y deja de valer al cambiar de red. Antes solo salía sin ninguna red. Mismos textos, mismo botón, misma acción. Mientras se ve, tapa el encabezado y los estantes locales de Inicio (igual que ya hacía sin ninguna red). |
| Inicio / Biblioteca / Buscar | El cuerpo sin conexión automático entra también con red conectada sin internet cuando hay una cola con canciones de red: tras un primer fallo por falta de internet (una canción o el feed de Inicio) se comprueba en segundo plano otra canción de la cola y, si también falla, empieza la sesión sin conexión del reproductor. |
| Reproductor / cola | Con red conectada sin internet la cola pasa a la música disponible sin conexión tras el fallo confirmado, en vez de reintentar la misma canción y pararse. Sin ninguna red, «Conexión recuperada» ya no aparece cuando la canción ya cargada vuelve a estar lista. |

## Anexo 2026-12-05 (k): modo TV — fondos con el color de la portada y tus listas con página de TV — orden del dueño

| Pantalla | Qué cambia |
|---|---|
| TV ▸ álbum, lista en línea y artista | Sobre el fondo #121212 se pinta un lavado estático con el color principal de su propia portada, más fuerte bajo la barra superior y desvanecido hacia abajo. Sin capas, sin desenfoque y sin animación continua; el color cambia con un fundido. |
| TV ▸ Tu biblioteca, Buscar, resultados, géneros, Inicio y Novedades | El mismo lavado con el color de la portada de lo que está sonando; sin nada sonando, el fondo liso de antes. |
| TV ▸ una lista tuya (`local_playlist/{id}`) | Se abre con la página de lista de la TV (la de álbum y lista en línea): portada, título, «Playlist • N canciones», reproducir, aleatorio (con la misma pregunta de vuelta), «Más» (el menú de la lista) y las canciones; una pulsación larga en una canción abre su menú (incluye quitarla de la lista). Bajo una lista seguida sale «Relacionado». **«Gestionar»** abre la página completa de Aura de esa lista (`tv_playlist_manage/{id}`): reordenar, quitar, buscar, ordenar, portada, «Mejorar», Mezcla inteligente, descargar, «Añadir música», sugerencias y artistas destacados siguen ahí, sin cambios. |
| TV ▸ Tu biblioteca | «Listas» muestra primero las puertas que son listas de canciones (Me gusta, Exportado, Mi top, Descargado, En caché), como la pestaña de Aura; la tarjeta de cada lista dice «Playlist • N canciones»; al abrir la pantalla se piden a la cuenta las listas aún no traídas (mismo interruptor y cadencia que en el teléfono). Me gusta, Descargado, Mi top, En caché y Exportado conservan su página de Aura. |

## Anexo 2026-12-05 (l): «Tu año en Aura» — cada historia suena con las canciones de su número uno — orden del dueño

| Pantalla | Qué cambia |
|---|---|
| Inicio ▸ tarjeta «Tu año en Aura» ▸ «¡Vamos allá!» (también la de la TV) | Abre directamente las historias (antes abría el centro de «Tu año en Aura»); al cerrarlas quedas en el centro. Los chips de Estadísticas, el chip de Inicio y el «¡Vamos allá!» del propio centro no cambian. |
| Tu año en Aura ▸ historias ▸ sonido | Bajo cada historia suenan, una tras otra (hasta 5), las canciones del número uno de esa historia: artistas, álbumes, géneros y descubrimientos → las de su nº 1; día top y racha → las de esos días; minutos y personalidad → las más repetidas; apertura, «Tus canciones» y resumen → tu top. Antes sonaba una sola canción por historia. Una canción que termina o no puede sonar da paso a la siguiente; las canciones del teléfono ahora también suenan (las de la nube no). Silenciar, cerrar y salir de la app se comportan igual. |

## Anexo 2026-12-05 (m): «Tu año en Aura» — colores de la portada, cifras grandes, historias que avanzan solas y cuatro historias nuevas — orden del dueño

| Pantalla | Qué cambia |
|---|---|
| Tu año en Aura ▸ historias ▸ aspecto | Cada historia toma sus colores de su propia portada (los tres acentos de Aura mientras no los tenga). Las historias que no son una lista van centradas y su cifra se escribe en grande (minutos, días seguidos, descubrimientos, porcentaje, hora, repeticiones); las listas siguen leyéndose desde el borde. |
| Tu año en Aura ▸ historias ▸ avance | En el teléfono, el segmento de la historia se llena en 10 segundos y pasa sola a la siguiente (la última, el resumen, se queda). Un dedo apoyado la detiene y salir de la app también. Con «menos movimiento», ahorro de batería o mando (TV) no hay reloj: segmentos fijos y avance a mano, como antes. Tocar los tercios, deslizar y el mando no cambian. |
| Tu año en Aura ▸ historias ▸ canción que suena | Bajo la historia se nombra la canción que está sonando (título · artista); nada mientras está silenciado. |
| Tu año en Aura ▸ historias nuevas | Cuatro más, con datos que ya se calculaban: «Tu día de la semana», «Tu hora», «Tu número uno» (qué porcentaje de tu tiempo se llevó tu artista nº 1) y «Tu canción más repetida» (solo si alguna sonó 2 veces o más). Ninguna sale sin datos. 8 textos y 1 plural nuevos en `values` y `values-es`. |
| Tu año en Aura ▸ centro ▸ cabecera | Toma los colores de la portada de la primera historia y su título es más grande. La tarjeta de Inicio y la de la TV conservan su degradado fijo. |

## Anexo 2026-12-05 (n): «Estado de ánimo y géneros» con la apariencia de Aura — orden del dueño

| Pantalla | Qué cambia |
|---|---|
| Inicio ▸ estante «Estado de ánimo y géneros» | Cada estado de ánimo o género es una tarjeta de portada con su imagen, del ancho de las tarjetas de álbum y con el nombre debajo (antes, la ficha ancha de Buscar ▸ Explorar). Sin imagen: color liso, nunca una letra. El toque y la cabecera con su acceso a la pantalla completa no cambian. |
| «Estado de ánimo y géneros» (`mood_and_genres`) | Fondo Aura que sigue a la canción que suena. Cabecera Aura con «Atrás» como primer elemento de la lista; ya no hay barra encima (fila 518: nada tapa las filas). Columnas según el ancho del panel (2 en teléfono, 3 en horizontal, 3 a 5 en pantallas anchas). Esqueleto mientras carga. Si falla: «No se pudieron cargar las recomendaciones. Revisa tu conexión.» con «Reintentar» (`UI.MOODS.RETRY`); antes se quedaba en la línea de carga. Se conservan los títulos de sección, todas las fichas y su destino. |
| Página de un estado de ánimo o género (`youtube_browse`) | Fondo Aura con los colores de la imagen de la página. Solo «Atrás» flotante, sin barra (fila 518). Cabecera con la imagen y el título (en panel ancho, imagen a la izquierda y título al lado). Cada sección de YouTube conserva su título sobre un estante de tarjetas de portada, agrupadas por tipo si se mezclan; antes era una única cuadrícula vertical. Esqueleto al cargar. Si falla: «No se pudo cargar. Revisa tu conexión e inténtalo de nuevo.» con «Reintentar» (`UI.YTBROWSE.RETRY`); antes cargaba para siempre. Se conservan: tocar, pulsación larga a los cuatro menús, marca de «sonando», «E», ▶ en portadas de álbum (ahora con la cola de álbum de Novedades), filtros de contenido y «Tamaño de la cuadrícula». **Deja de verse:** la insignia ♥/descargado y la línea «n canciones / duración» de la celda clásica (la tarjeta de portada de Aura no las tiene). |

## Anexo 2026-12-05 (o): «Pedir música» y la cola inteligente sin IA — orden del dueño («quiero que actúe como si tuviera IA activada»; ningún elemento nuevo, movido ni oculto)

| Pantalla | Qué cambia |
|---|---|
| Pedir música (sin IA) ▸ pedidos sobre ti | Entiende «lo que más escucho / mis favoritas» (tus canciones más reproducidas, sacadas del historial del teléfono, la más escuchada primero) y «algo diferente / que no haya escuchado / sorpréndeme» (música cercana a uno de tus artistas más escuchados, solo lo que nunca sonó y de artistas que tu perfil no conoce: el filtro «Descubrir», esté como esté el chip). Solo cuando no se pide nada más; se responden en el teléfono antes de consultar a la IA, haya clave o no. |
| Pedir música ▸ chip «Lo más nuevo» | Trae las listas de éxitos de YouTube Music, lo más reciente primero, en vez de buscar canciones con ese título. |
| Pedir música (sin IA) ▸ cómo lee el pedido | «Lo nuevo de X» fija al artista y ordena por lo más reciente; «30 minutos de…» o «2 horas de…» se convierten en número de canciones (una por cada tres minutos); «salsa para bailar» prioriza las listas que prueban el estilo y el momento; «sin reguetón» descarta las listas cuyo título nombra ese estilo; una palabra de relleno («que», «más») ya no fija una canción. |
| Cola inteligente tras un pedido | Recuerda «sin X»: no entra una canción cuyo estilo conocido sea el excluido (nunca por familia, nunca una desconocida). Un pedido que solo excluye no cambia el carril que la cola detecta. |
| Cola inteligente sin IA ▸ relleno | Cuando casi nada del lote está comprobado, la segunda opinión local ya no es todo o nada: solo se quedan las canciones sin comprobar que hacen falta para que queden dos, y entre ellas van primero las del artista del contexto y las del género de la misma familia antes que una desconocida. Sin cambios visibles; con el juez de IA encendido no cambia nada. |

## Anexo 2026-12-05 (p): arreglos de la revisión con ojos frescos antes de la beta 2.0.70-beta1

| Pantalla | Qué cambia |
|---|---|
| Lista traída de otra plataforma ▸ cabecera mientras la lista aún se completa | «Reproducir», «Aleatorio», «Descargar» y «Más» esperan apagados, con el indicador de carga en «Aleatorio», mientras a la lista le queden canciones de su origen sin fila (todavía sin leer o buscándose). Se encienden solos cuando todas tienen su fila o cuando la búsqueda se detiene («Reintentar»), y entonces actúan sobre todas las encontradas; también mientras solo espera para volver a preguntar porque las búsquedas no responden (hasta la siguiente respuesta), y entonces actúan sobre las encontradas hasta ese momento. Las búsquedas extra de las que faltan (canciones del artista, su álbum, listas parecidas) siguen unos segundos después de encenderse y aún pueden añadir alguna canción. Una canción encontrada después de pulsar un botón (tras esa espera o en esas búsquedas extra) sale en la lista, pero no llega a la cola ni a la descarga ya empezadas. Tocar una fila mientras la lista se completa reproduce esa canción con las encontradas hasta ese momento, como en la 2.0.69 (las que aparezcan después no llegan a esa cola); para la lista entera, «Reproducir» o «Aleatorio» cuando se encienden. «Buscar» sigue activo. Ningún elemento nuevo, movido ni oculto. |
| Ajustes ▸ Cuentas ▸ Cuenta de Google (teléfono, tableta y plegable, con sesión iniciada) | Fila nueva «Tus listas de la nube» → pantalla `account` (chips Listas / Álbumes / Artistas de la cuenta). Es la puerta que esa pantalla perdió en el teléfono al quitar el estante de Inicio (anexo de 2026-12-05, «Tus listas de la nube»): Inicio sigue sin el estante, y la pantalla vuelve a tener entrada. La TV conserva la suya en su Inicio. Con Ajustes en dos paneles (tableta y plegable abierto), abierta desde Ajustes se queda en la pantalla dividida: panel derecho, con «Cuentas» resaltada a la izquierda y sin transición de pantalla; abierta desde cualquier otro sitio (el Inicio de la TV) conserva su pantalla completa. En la pantalla `account`, los chips y el comienzo de la cuadrícula ya no quedan debajo de su barra superior (también abierta desde la TV). |
| Inicio / Biblioteca / Buscar / Novedades (teléfono y TV), con «que se ponga solo» encendido y Wi-Fi o datos conectados sin internet | El cuerpo sin conexión automático entra también aunque la cola esté vacía o sea toda descargada, en una red que Android no ha validado (nunca con VPN ni con el interruptor manual puesto). La app pregunta ella misma si internet responde —una petición mínima, y otra 2,5 s después (la misma espera de «sin red»)— cuando Inicio no puede cargar su feed por falta de internet, al volver a Inicio, al volver a la app en cualquier pestaña, cuando llega una red sin validar con la app a la vista (el Wi-Fi que se reconecta sin salida a internet) y cuando la red pierde su validación: también con el modo Rendimiento (que no carga el feed), con Inicio ya cargado, sin historial o con otra pestaña como inicial. Es una pregunta por evento, nunca un temporizador, y nunca con la app fuera de pantalla al llegar la red. Si las dos fallan por falta de internet en esa misma red, las cuatro pantallas pasan solas a lo descargado, con el mismo cartel «Sin conexión · Vuelve solo en cuanto haya red». Vuelve solo cuando Android valida la red (Inicio se recarga), al cambiar de red, cuando el feed o una canción de la red cargan, o cuando la pregunta recibe respuesta. El botón «Reintentar en línea» del cartel (el de la sesión sin conexión del reproductor) sale ahora también en este estado: vuelve en línea al instante y pregunta de nuevo. No escribe el interruptor manual ni toca al reproductor. Mientras Inicio espera su segunda mirada se ve la tarjeta «Continuar sin conexión» de siempre; con «que se ponga solo» apagado la tarjeta se queda, como antes. Ningún elemento movido ni oculto. |
| TV ▸ Tu biblioteca ▸ «Me gusta», «Exportado», «Vídeos exportados», «Mi top», «Descargado» y «En caché» | Abren la página de lista de la TV (portada, título, «Playlist • N canciones», botón grande, «Aleatorio» y la lista de canciones a la derecha), como mis otras listas, en vez de la página de Aura del teléfono; sustituye a «conservan su página de Aura» del anexo (k). Misma cola, mismo título de cola y misma memoria de «Aleatorio mejorado» que la página de Aura (`AP:liked`, `AP:downloaded`, `AP:exported`, `AP:exported_videos`, `AP:cached`, `AP:top:<periodo>`); mantener pulsado una canción abre su mismo menú (con «Quitar de la caché» en «En caché» y solo las acciones de vídeo en «Vídeos exportados», que siguen abriéndose en modo vídeo); «Me gusta» sigue sincronizándose al abrirla con el mismo interruptor. Botón nuevo «Gestionar» → la página de Aura completa, donde sigue todo lo demás: ordenar, buscar, selección múltiple, el menú de la lista (descargar todo, quitar descargas, añadir a la cola, sincronizar), «Descargas en curso» y la tarjeta de almacenamiento de «Descargado», el periodo de «Mi top» y el diseño de póster de «Vídeos exportados». El periodo de «Mi top» elegido ahí es el de la página de TV al volver: lista y reproduce las canciones de ese periodo, con su memoria de «Aleatorio mejorado» (`AP:top:<periodo>`). Teléfono, tableta, plegable y coche: sin cambios. |
| Tu año en Aura ▸ historias ▸ avance (teléfono, con reloj) | La pantalla ya no se apaga mientras las historias avanzan solas: queda encendida mientras a la historia le queda tiempo y se suelta al llenarse la última, al salir de la app y cuando no hay reloj («menos movimiento», ahorro de batería, mando). La historia espera también mientras la hoja de compartir del sistema está abierta (antes seguía avanzando por detrás). Un deslizamiento hecho desde un dedo apoyado vuelve a pasar la historia, y un dedo que sigue apoyado detiene la historia hasta que se levanta, aunque entretanto la tarjeta se deslice. La pantalla se mantiene encendida con una vista propia de las historias: no toca el «mantener la pantalla encendida» del reproductor, de la letra ni de Modo Ambiente. Cada historia dura 10 s con cualquier «Escala de duración de animador» del teléfono. Ningún elemento nuevo, movido ni oculto. |
| Pedir música (sin IA) ▸ cómo lee el pedido | Precisa el anexo (o). Una frase sobre ti con un momento («algo diferente para estudiar», «mis favoritas para bailar») se responde como el momento, no como pedido personal. Un número de minutos u horas es duración solo tras un verbo de pedir («pon 30 minutos…»), cuando le sigue «de» / «of», o cuando el pedido no nombra nada más que estilos, momentos y lugares («rock 30 minutos», «rock argentino 1 hora», «cumbia colombiana 45 minutos»); junto a un nombre se busca como está escrito («20 min lil uzi vert»). «Algo diferente» se queda junto a un solo artista en toda la lista (primeras canciones, relleno y segunda opción). Ningún elemento nuevo, movido ni oculto. |
| Cola inteligente tras un pedido | Un pedido que solo excluye («… sin reguetón») ya no toma del título de la cola el estilo excluido como carril: la cola sigue el carril de las canciones que sonaron, y mientras la app no se reinicia la cola del propio pedido además rechaza las canciones que se sabe que son de ese estilo; tras reiniciar la app su título se vuelve a leer con el lector de pedidos y sigue sin dar ese carril. Un pedido que excluye un estilo cristiano o la música cristiana («música tranquila sin gospel», «pop sin música cristiana») ya no vuelve cristiana la cola; «música cristiana sin rap» lo sigue siendo. El nombre de cualquier otra lista —también un pedido guardado con «Guardar como lista»— se lee tal cual, como en la versión publicada: «Mix sin pausa de cumbias» no excluye nada, y un «Pop sin reggaetón» guardado como lista vuelve a dar a la cola el estilo que nombra. |
| Reproductor ▸ sesión sin conexión automática (Wi-Fi o datos conectados sin internet) | Adelantar o retroceder dentro de la canción que ya sonaba no cuenta como prueba de internet: por eso solo, la sesión no termina ni sale «Conexión recuperada». Sigue terminando cuando Android valida la red, cuando una canción de la red carga de nuevo, con la canción siguiente o a los 2 minutos. |
| Página de artista ▸ lista de Spotify leída de su página pública («This Is…» cuando la lectura normal falla) | Su comprobación diaria vuelve a leer esa página pública (antes preguntaba solo a la vía que fallaba y la lista no se actualizaba); una comprobación sin respuesta no se repite en cada apertura: se vuelve a intentar al abrir la lista pasados unos 4 minutos (o tras reiniciar la app), y no se apunta en el teléfono como hecha. Ningún elemento nuevo ni oculto. |
| Inicio ▸ «Favoritos olvidados» | Cuando «No me gusta» (o «Ocultar canciones de vídeo») deja el estante sin ninguna canción, el estante desaparece en la siguiente carga de Inicio, en vez de conservar la lista anterior con las canciones marcadas. Una lectura vacía de la base de datos sigue sin borrar un estante ya pintado. Ningún elemento nuevo ni oculto. |

## Anexo 2026-12-05: en una TV, la pantalla no se apaga mientras suena algo — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «usando Aura en la TV, al pasar un tiempo la TV se apagó porque piensa que no se está haciendo nada. No debe
pasar». Es un **efecto invisible añadido**: ningún botón, texto ni ajuste cambia.

| Pantalla | Qué cambia |
|---|---|
| Modo TV en un televisor, o en una caja sin pantalla táctil con «Tipo de aparato» = TV (cualquier pantalla: Inicio, Buscar, Tu biblioteca, álbum, artista, Ajustes, el reproductor abierto o cerrado) | *(efecto invisible)* Mientras suena música o vídeo y Aura está en pantalla, el salvapantallas y el apagado normal por inactividad no saltan (`ui/tv/TvNowPlaying.kt` `TvPlayerHost`). En pausa, al terminar la cola o con Aura en segundo plano, vuelve el apagado normal del televisor. **Límite:** si en el televisor está activado Ahorro de energía ▸ «Permitir apagar la pantalla» durante la reproducción multimedia (Android TV), el sistema apaga la pantalla al cumplirse «Apagar la pantalla» sin tocar el mando aunque suene música, y ninguna app puede impedirlo: el remedio es desactivar ese ajuste o poner «Apagar la pantalla» en «Nunca». |
| Tableta o móvil con «Tipo de aparato» = TV | Sin cambios: la pantalla solo se mantiene encendida con un vídeo sonando, como antes. |
| Ajustes ▸ Reproductor ▸ «Mantener la pantalla encendida cuando el reproductor está expandido» y la letra | Sin cambios: siguen haciendo lo mismo en todos los aparatos. |

## Anexo 2026-12-05: en la TV, los artistas salen primero en los resultados de búsqueda — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: cuando busco algo, los artistas los quiero de primero en los resultados». Es un **cambio de
orden**: los mismos estantes, las mismas tarjetas y los mismos destinos; solo cambia cuál va arriba (fila 934).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ Buscar ▸ resultados ▸ chip «Todo» | Los estantes que empiezan por un artista (el de Artistas y, si YouTube lo trae así, el «Resultado principal» de un artista) van primero; el resto conserva el orden de YouTube y los podcasts siguen al final. |
| TV ▸ Buscar ▸ resultados ▸ cualquier otro chip (Canciones, Artistas, Álbumes, listas, Vídeos, Podcasts) | Sin cambios: cada chip es una rejilla de un solo tipo. |
| TV ▸ Buscar mientras se escribe (sugerencias, «Mejor resultado») y los chips de filtro | Sin cambios. |
| Móvil, tableta y plegable | Sin cambios: ya ponían los artistas primero. |

## Anexo 2026-12-05: en la TV, la letra del reproductor se lee bien — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: cuando activo la letra casi no se distingue; necesito que se lea bien». Es un **cambio de
aspecto**: la misma letra, el mismo botón «Letra», los mismos estilos y ajustes; solo cambia cómo se ve en la TV (fila 935).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ reproductor ▸ «Letra» | Con la letra abierta, la foto del artista se oscurece detrás; la letra sale en blanco (no con el color de la portada), 1,3 veces más grande que el tamaño elegido en Ajustes, y las líneas que no se están cantando se ven más claras que en el móvil. Al cerrar la letra, el fondo vuelve a ser el de siempre. |
| TV ▸ reproductor ▸ «Cola» ▸ Letra | Sin cambios. |
| Ajustes ▸ Apariencia ▸ «Tamaño del texto de la letra», interlineado, alineación y estilo de animación de la letra | Sin cambios: siguen mandando; en la TV el tamaño elegido se multiplica por 1,3. |
| Móvil, tableta, plegable, pantalla de Letra, Modo ambiente | Sin cambios. |

## Anexo 2026-12-05: en la TV, el modo vídeo avisa mientras carga y la siguiente llega antes — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: cuando elijo el modo vídeo le cuesta cargar; quiero que esté bien optimizado para TV en todos los
aspectos». Es un **cambio de aspecto mientras carga** más una precarga invisible: el mismo botón «Vídeo», la misma imagen y los
mismos controles (fila 937).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ reproductor ▸ «Vídeo» | Mientras el vídeo se prepara, se queda la foto del artista con una ruleta blanca en el centro (como la ruleta del móvil sobre la portada), y la foto sigue hasta que el vídeo pinta su primer fotograma: ya no hay pantalla negra ni un fotograma congelado. Con la letra abierta no sale la ruleta. Con Cast no sale. |
| TV ▸ reproductor en modo vídeo, al pasar al siguiente vídeo de una lista | *(efecto invisible)* El enlace del siguiente vídeo se prepara mientras suena el actual, así que entra antes. Mientras entra, la foto en vez del último fotograma congelado; la ruleta solo sale si el sonido también está cargando (como en el móvil), para que no gire sola toda la canción si ese vídeo no llegara. |
| TV ▸ reproductor abierto, antes del primer «Vídeo» de cada arranque | *(efecto invisible)* En un televisor con Wi-Fi o cable, el vídeo de la canción se prepara aunque el aparato sea de gama baja o tenga el Modo alto rendimiento, así que el primer toque de «Vídeo» es más rápido. |
| Móvil, tableta y plegable | Sin cambios: el reproductor del móvil no se tocó. Una tableta con «Tipo de aparato» = TV ve la foto con la ruleta del reproductor de la TV, pero las dos precargas solo corren en un televisor de verdad. |

## Anexo 2026-12-05: el mini reproductor conserva el cristal líquido mientras se arrastra — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Mientras hago los gestos en el mini reproductor no tiene que perder el efecto de cristal líquido, porque se
ve como un fallo, sin importar si lo deslizo de arriba hacia abajo o a los lados». Es un **cambio de aspecto durante el gesto**:
los mismos botones, gestos, ajustes y acciones (fila 939). Sustituye, solo para el mini reproductor, la entrada del 2026-12-02
(«verifica que todas las animaciones sean fluidas») del «Anexo 2026-12-02: mismo diseño Aura en toda la app».

| Pantalla | Qué cambia |
|---|---|
| Mini reproductor ▸ subirlo para abrir el reproductor, soltarlo a medio camino o cerrar el reproductor | Con cristal (interactivo o no), la píldora conserva su cristal mientras se ve; solo cuando ya se ha desvanecido con el reproductor abriéndose pasa a su tinte (antes lo perdía en cuanto se movía 1 dp y volvía de golpe al reposo). Con «Cristal interactivo», sigue «pulsada» bajo el dedo mientras sube y vuelve suave al soltarla. |
| Mini reproductor ▸ deslizar a los lados (cambiar de canción) | Conserva el cristal como desde el 2026-12-03, también si el dedo empieza algo hacia arriba y mueve la hoja. |
| Mini reproductor ▸ deslizar hacia abajo (quitarlo: para la música) | Sin cambios: ya conservaba el cristal. |
| Barra de navegación, cápsula flotante y cápsula ancha | Sin cambios: mientras el reproductor se abre o se cierra siguen mostrando el tinte de su cristal. |
| Ajustes ▸ «Cristal interactivo», «Mini reproductor de cristal», «Liquid Glass», Modo alto rendimiento | Sin cambios: mandan igual que antes (sin cristal, la píldora conserva su fondo de siempre). |

## Anexo 2026-12-05: en la TV, Inicio tiene fondo de color desde el principio y el reproductor muestra el Canvas — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: el Inicio está muy apagado; si pones fondos hazlo más pro con degradados, que no se vea solo el
recorte de la imagen tosco. Los fondos del Inicio de la nada desaparecen; mira cómo actúa Spotify con los fondos y sus
animaciones Canvas, lo quiero en el modo TV: el Inicio está sin fondo hasta que paso por la sección de Para ti». Es un **cambio de
aspecto**: los mismos estantes, tarjetas, botones, ajustes y acciones (fila 940).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ Inicio, al abrir la app o al volver desde otra pestaña | Desde el primer momento, el fondo y el título grande de arriba muestran la primera tarjeta de «Para ti» (o del estante que ocupe su lugar: «Escuchado recientemente», la mezcla del momento o la de la IA). Al mover el mando a otra tarjeta, el fondo la sigue como antes. Al volver a Inicio, si el mando ya había elegido una tarjeta, se ve esa desde el primer momento (sin pasar antes por la de «Para ti»). |
| TV ▸ Inicio ▸ una tarjeta sin carátula (pódcast o canción local sin portada) | El fondo se queda con la última carátula en vez de desaparecer. El título de arriba sigue mostrando la tarjeta elegida. |
| TV ▸ Inicio ▸ fondo | Toda la pantalla toma los colores de la carátula (los mismos tonos que el Inicio del móvil, quietos) y la carátula se funde en ellos por la izquierda y por abajo, sin bordes. Cambia con un fundido. |
| TV ▸ reproductor | Con «Canvas (lienzo)» encendido (Ajustes ▸ Apariencia) y una canción que lo tenga, su vídeo corto en bucle se ve a pantalla completa detrás de los controles, como en Spotify, con el mismo oscurecido que la foto. Sin Canvas, con el ajuste apagado, en modo vídeo, con la letra, «Información» o la cola abiertas, o transmitiendo: la foto del artista como antes. |
| TV ▸ Inicio ▸ el lavado con el color de lo que suena (anexo (k) de la 2.0.70-beta1) | En Inicio lo sustituye este fondo: el color es el de la tarjeta que se muestra (haya música o no), no el de lo que suena, para no pintar dos colores uno encima del otro. **(cambio respecto a la 2.0.70-beta1)** |
| TV ▸ álbum, lista, artista, Novedades, Tu biblioteca, Buscar y géneros | Sin cambios por este anexo: su fondo es el de la 2.0.70-beta1 (el lavado con el color de su portada o de lo que suena, anexo (k)). |
| Móvil, tableta y plegable | Sin cambios. |

## Anexo 2026-12-05: en la TV, Me gusta, Descargado, Mi Top y las demás listas automáticas se abren con la página de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: las opciones que salen en el Inicio (Canciones que me gustan, Descargado, Mi top) cuando entro a
ellas salen horribles, no con la apariencia de Spotify». Decisión delegada del mismo día: toda pantalla de lista de la TV con el
estilo Spotify (Ajustes se queda como está) (fila 941). **Lo cumple la página de lista de la TV que ya trae la 2.0.70-beta1**
(anexo (p), fila «TV ▸ Tu biblioteca ▸ «Me gusta», «Exportado»…»): el Acceso rápido de Inicio abre esas mismas rutas. Al unir
esta rama con la de la 2.0.70-beta1 (2026-12-06) se quedó esa página, la que el dueño ya usa; la que había hecho esta rama (con
el mosaico, «Añadir a la cola», «Más opciones», el orden o el periodo, la tarjeta de almacenamiento de Descargado y «Acerca de»
en la propia página de la TV) no se publica: todo eso sigue en «Gestionar», como en la 2.0.70-beta1.

| Pantalla | Qué cambia |
|---|---|
| TV ▸ Inicio ▸ Acceso rápido ▸ Me gusta, Descargado, Mi Top | La página de lista de la TV del anexo (p) (portada, título, «Playlist • N canciones», reproducir, «Aleatorio» y «Gestionar»; las canciones a la derecha, pulsación larga = su menú), la misma que desde Tu biblioteca. |
| TV ▸ esas listas ▸ «Gestionar» | La página de Aura completa del anexo (p); Atrás vuelve a la página de la TV. |
| Móvil, tableta y plegable | Sin cambios. |

## Anexo 2026-12-05 (2): en la TV, «Ver todo» de las secciones del artista se abre con las páginas de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: cuando entro a las canciones populares me salen las canciones pero con otra interfaz que no es la
de TV». Decisión delegada del mismo día: toda pantalla de lista de la TV con el estilo Spotify (Ajustes se queda como está). Es
un **cambio de aspecto** en la TV: los mismos datos, órdenes, menús y acciones (fila 942). Sustituye, solo para estas dos
pantallas (`artist/{id}/items` y `artist_section_buffer`), la línea «Solo adaptadas» del anexo del 2026-12-03; «Tu biblioteca»
del artista (`artist/{id}/songs`) sigue como allí.

| Pantalla | Qué cambia |
|---|---|
| TV ▸ artista ▸ «Ver todo» de una sección de canciones (Canciones populares…) | La página del álbum de la TV: a la izquierda, la portada (las cuatro primeras portadas distintas), el título, «N canciones», reproducir (el foco al entrar; empieza por la primera) y añadir a la cola; a la derecha, las canciones (portada, título, artista). OK en una canción la reproduce desde ahí con el resto de la página detrás (o la pausa / reanuda si ya suena), pulsación larga = su menú (me gusta, añadir a lista, cola…, lo que en el móvil está en el deslizamiento y en ⋯). Mientras carga, «Cargando…»; si falla, «No se pudo cargar el artista…» y «Reintentar». |
| TV ▸ esa página ▸ una canción que no está en el catálogo | Conserva su sitio, atenuada y sin poder elegirse, con «No se encontró en el catálogo de Aura»; al final, «N canciones no disponibles» y «Reintentar», como en el móvil. |
| TV ▸ artista ▸ una lista «This Is», «Se incluye en» o de Apple Music, o un lanzamiento armado con sus canciones (listas traídas de otras plataformas) | La página de playlist de la 2.0.70-beta1 (anexo (f) y (p)), como en el teléfono: portada, «Aleatorio», «Reproducir», «Descargar o exportar», «Buscar» y «Más opciones», que esperan mientras la lista se completa. Al unir esta rama con la de la 2.0.70-beta1 (2026-12-06) se quedó esa página para estas listas, porque la página de la TV no tiene esos botones. **(cambio respecto a lo que hizo esta rama; igual que en la 2.0.70-beta1)** |
| TV ▸ artista ▸ «Ver todo» de álbumes, sencillos y EP, vídeos, listas, artistas parecidos…; TV ▸ álbum ▸ «Ver todo» de «Más de <artista>» | Una cuadrícula de tarjetas como la de «Tu biblioteca», con el título de la sección y el número de elementos arriba; OK abre el álbum, artista o lista, o reproduce la canción / el vídeo (los «Videos musicales», en modo vídeo, como en el móvil); las listas y lanzamientos armados abren su lista sin reproducir; pulsación larga = su menú. Se cargan más al bajar. Vacía, «Los álbumes de la biblioteca aparecerán aquí» (el texto del móvil). |
| TV ▸ esas páginas ▸ cada canción o tarjeta | Sin la duración, el explícito ni la portada 16:9 de los vídeos de las filas y pósteres del móvil (la fila y la tarjeta de la TV, como en el álbum y en Buscar de la TV). **(cambio de aspecto)** |
| Móvil, tableta y plegable | Sin cambios. |

## Anexo 2026-12-05 (3): «Tipo de aparato» dice que su opción «TV» es el Modo TV y se encuentra buscando «modo tv» — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «En los ajustes quiero poder activar ese modo a voluntad en caso de que así lo desee» (la interfaz de TV
estilo Spotify). Decisión delegada del mismo día: el interruptor es el ajuste que ya existe, Ajustes ▸ Apariencia ▸ Varios ▸
«Tipo de aparato» ▸ «TV»; no hay un segundo modo. Solo se añade una línea de texto y una entrada de búsqueda (fila 943).

| Pantalla | Qué cambia |
|---|---|
| Ajustes ▸ Apariencia ▸ Varios ▸ «Tipo de aparato» | Debajo de la elección de siempre («Automático (ahora: Móvil)», «TV»…) sale una segunda línea: «Modo TV: elige «TV» para usarlo en cualquier aparato». El título, el diálogo (Automático / Móvil / Tablet / Plegable / TV) y lo que hace cada opción, igual. |
| Ajustes ▸ buscar «modo tv» (o «tv») | Aparece esa línea, en Apariencia; al tocarla se abre Apariencia en la fila «Tipo de aparato» y la resalta. La búsqueda por «Tipo de aparato» sigue funcionando. |
| Modo TV ▸ Ajustes | Igual que en el móvil (Ajustes no cambia en la TV). |

## Anexo 2026-12-06: el modo sin conexión automático entra y sale solo — orden del dueño (no se quitó ni se ocultó nada)

| Pantalla | Qué cambia |
|---|---|
| Inicio ▸ tarjeta «Parece que no tienes conexión a internet.» ▸ «Continuar sin conexión» (teléfono, tableta y plegable) | Con «Modo sin conexión automático» encendido (el valor por defecto) el botón ya no enciende el interruptor manual «Modo sin conexión» de Ajustes: deja la app sin conexión solo durante este corte, y vuelve sola a en línea cuando internet responde, al cambiar de red, cuando Android da la red por buena o al tocar «Reintentar en línea». Con el automático apagado hace lo de siempre (enciende el manual). Mismo texto, mismo botón, mismo sitio; sustituye a «misma acción» del anexo 2026-12-05 (j) y de la fila de la superposición sin conexión de Inicio. |
| Inicio / Biblioteca / Buscar / Novedades (teléfono y TV), reproductor, mini reproductor y Android Auto, con el automático encendido | Con Wi-Fi o datos conectados sin internet, en cuanto las pantallas lo detectan el reproductor pasa también a su sesión sin conexión (la cola a lo disponible sin conexión, el aviso «Sin conexión», Auto sin YouTube), aunque no esté sonando nada de la red; y en cuanto la app comprueba que internet responde vuelve solo (la cola anterior y «Conexión recuperada»), sin esperar a Android. Un Wi-Fi con portal sin iniciar sesión (hotel, aeropuerto) cuenta como sin internet; ahí «Reintentar en línea» no saca al reproductor mientras Android marque el portal, así que pantallas y reproductor siguen juntos sin conexión. |
| (sin pantalla) ▸ Ajustes ▸ Registros | Con datos sin cobertura o un Wi-Fi sin línea que Android sigue dando por buenos, la app le pide a Android que vuelva a comprobar esa red (como mucho una vez cada 45 s por red, nunca con VPN). En el registro salen las líneas nuevas `NET_STATE` y `NET_CHECK` (solo estados, nada del usuario). |

## Anexo 2026-12-06 (L1): en la TV, las búsquedas recientes llevan la portada de lo que se buscó — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: las búsquedas recientes tienen que tener las portadas de lo que he buscado». Decisión delegada:
cada búsqueda escrita sigue siendo su tarjeta con su texto y lleva la portada del resultado principal de esa búsqueda (fila
954). Cambia la línea «búsquedas recientes» de los accesos con icono del anexo 2026-12-03 (2.ª ronda): ahora solo llevan el
icono las que no tienen portada guardada.

| Pantalla | Qué cambia |
|---|---|
| TV ▸ Buscar ▸ «Búsquedas recientes» | Cada tarjeta muestra la portada del primer resultado que dio esa búsqueda (canción, artista, álbum o lista, en el orden de YouTube), con el mismo texto debajo. Se guarda al abrirse sus resultados en la TV. Sin portada (búsquedas de antes de esta versión, hechas en el móvil, sin conexión o cuya búsqueda falló), el icono de historial de siempre. OK repite la búsqueda y la pulsación larga la borra (con su portada), como antes. |
| TV ▸ Buscar ▸ una búsqueda reciente repetida | Vuelve al principio del estante y recupera su portada cuando llegan sus resultados. |
| Ajustes ▸ Privacidad ▸ «Pausar historial de búsquedas» / «Borrar historial de búsquedas»; Buscar ▸ «Borrar todo» | Igual: con el historial en pausa no se guarda nada (tampoco la portada); borrar el historial se lleva las portadas. |
| Móvil, tableta y plegable | Sin cambios (el historial del móvil sigue siendo de filas de texto con su icono). |

## Anexo 2026-12-06 (L1): «Descubrimiento semanal» y «Recomendado para ti (IA)» se fijan solas en Biblioteca — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Las listas de Descubrimiento semanal y Recomendaciones por IA las quiero fijadas de forma automática en el
apartado de Biblioteca». Decisión delegada: se fijan una sola vez (si se quitan de Fijados, no vuelven); la de la IA solo con su
opción encendida; la Biblioteca de la TV también muestra lo fijado (fila 955). Las dos listas siguen además en Biblioteca ▸
Listas como antes.

| Pantalla | Qué cambia |
|---|---|
| Biblioteca ▸ Fijados (teléfono, tableta, plegable y «Más» de la TV) | «Descubrimiento semanal» aparece fijada sola, al principio, la primera vez que la app arranca con la lista ya creada o cuando se crea. Si se quita (✕ en «Editar» o «Anclar en Biblioteca» en su menú), no vuelve sola. Con Ajustes ▸ Contenido ▸ «Descubrimiento semanal» apagado deja de verse en Fijados (igual que en Listas) y vuelve al encenderlo. |
| Biblioteca ▸ Fijados, con Ajustes ▸ IA ▸ «Recomendado para ti (IA)» encendido | La lista de la IA aparece fijada sola, al principio, una vez. Con la opción apagada no se fija nunca. |
| Biblioteca ▸ Fijados sin nada fijado antes | Ya no sale la tarjeta de «cómo fijar», porque ya hay algo fijado; los atajos y «Ver todo» siguen igual. |
| TV ▸ Tu biblioteca (chips Todo, Listas, Álbumes, Artistas) | Lo fijado en Biblioteca que esté en la cuadrícula del chip sale primero (después de las puertas Me gusta, Descargado…), en el orden de Fijados; el resto, en su orden de siempre. Lo fijado que no está en la Biblioteca se sigue viendo solo en «Más». |

## Anexo 2026-12-06 (T7a): en la TV, todas las listas se abren con la página de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «Modo TV: las listas en las que entro, de cualquier tipo, deben salir todas con la interfaz de Spotify (todas
las pantallas del modo TV con ese estilo, salvo Ajustes)» (fila 956). Es un **cambio de aspecto** en la TV: los mismos datos,
órdenes, menús y acciones. Sustituye la fila «TV ▸ artista ▸ una lista «This Is»…» del anexo 2026-12-05 (2) y, en la línea
«Solo adaptadas» del anexo del 2026-12-03, «Álbumes favoritos» y «Tu biblioteca» del artista (`local_playlist`, las listas
automáticas, Mi Top y En caché ya eran de la TV desde la 2.0.70-beta1). Ajustes, como siempre.

| Pantalla | Qué cambia |
|---|---|
| TV ▸ artista ▸ una lista «This Is», «Se incluye en» o de Apple Music, o un lanzamiento armado con sus canciones (listas traídas de otras plataformas, también desde Inicio y Novedades) | La página de lista de la TV: a la izquierda la portada con la que se abrió (si no hay, las primeras carátulas encontradas), el título, «N canciones», «Fuente: Spotify» / «Fuente: Apple Music», y los botones **reproducir** (el foco al entrar), **añadir a la cola**, **«Aleatorio»**, **«Descargar o exportar»** (la hoja de descarga de la 2.0.70-beta1), **«Buscar»** y **«Más opciones»** (el menú de selección sobre las canciones encontradas, donde está «añadir a una lista»); a la derecha, las canciones. Mientras la lista se completa los botones esperan atenuados (reproducir conserva el foco pero no hace nada hasta entonces), como en el teléfono. |
| TV ▸ esa página ▸ «Buscar» | Debajo de los botones sale un campo de texto; la lista de la derecha muestra solo las canciones cuyo título o artista lo contienen, o «No se han encontrado resultados». Atrás cierra la búsqueda y deja el mando en «Buscar». |
| TV ▸ esa página ▸ las canciones | OK reproduce desde ahí (o pausa / reanuda si ya suena); pulsación larga = su menú (me gusta, añadir a lista, cola, descargar…, lo que en el teléfono está en el deslizamiento y en ⋯). Una canción no encontrada conserva su sitio atenuada y sin poder elegirse («No se encontró…»); al final, «N canciones no disponibles» y «Reintentar». Sin la duración total ni «Explícito» en la cabecera, ni el corazón, la marca de descarga, la duración y la columna de género en las filas (la fila de la TV, como en el álbum de la TV). **(cambio de aspecto)** |
| TV ▸ artista ▸ «Tu biblioteca» (`artist/{id}/songs`) | La página de lista de la TV: la foto del artista, su nombre, «N canciones», **reproducir** (todas, en el orden elegido), **«Aleatorio»** (con la misma memoria de lo ya escuchado y la misma pregunta de vuelta que el botón flotante) y **«Gestionar»**; a la derecha, las canciones (OK reproduce o pausa, pulsación larga = su menú). |
| TV ▸ «Tu biblioteca» del artista ▸ «Gestionar» | La página clásica de siempre (el orden de las canciones, cada canción con su menú y el botón flotante de aleatorio); Atrás vuelve a la página de la TV. |
| TV ▸ Tu biblioteca ▸ «Álbumes favoritos» | Una cuadrícula de tarjetas como la de «Tu biblioteca», con «Álbumes favoritos» y el número de álbumes arriba; OK abre el álbum, pulsación larga = su menú; vacía, «Los álbumes de la biblioteca aparecerán aquí». |
| TV ▸ artista ▸ «Ver todo» en cuadrícula (álbumes, sencillos, vídeos, listas…) y «Ver todo» de «Más de <artista>» | El fondo toma el color de lo que está sonando, como «Tu biblioteca» de la 2.0.70-beta1 (anexo (k)); sin nada sonando, el fondo liso de antes. |
| Móvil, tableta y plegable | Sin cambios (las listas de otras plataformas siguen en la página de playlist de la 2.0.70-beta1). |

## Anexo 2026-12-06 (G4): los vídeos de una lista, en filas como Apple Music — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-05): «En algunas listas en las que Aura solo tiene vídeos se ve horrible cómo se ven los vídeos; quiero que los
muestre como los muestra Apple Music. Si hay música y vídeo en una sola lista también al estilo de Apple Music» (fila 957).
Es un **cambio de aspecto**: los mismos datos, órdenes y menús; los vídeos ganan lo que tenían las canciones. Sustituye, en la
TV, «Sin … la portada 16:9 de los vídeos de las filas» del anexo 2026-12-05 (2) para las listas de abajo.

| Pantalla | Qué cambia |
|---|---|
| Lista de YouTube con la mitad o más de vídeos (teléfono, tableta, plegable) | Cada vídeo ya no es un póster a todo el ancho: es una fila como la de una canción, con su miniatura 16:9 pequeña (tan alta como la portada de una canción), título, artista, duración, tick de descarga, corazón y ⋯. Gana el deslizar me gusta / añadir a lista y el de la cola, la casilla en modo selección (la pulsación larga entra en selección, como en las canciones; el menú está en ⋯), el atenuado de «ya reproducida» y del explícito oculto, y la columna de género en ancho. Tocar un vídeo sigue abriéndolo en modo vídeo. El contador «N vídeos» de la cabecera, igual. |
| Listas mixtas (canciones y vídeos): lista de YouTube, tus listas (y la sugerencia de «Mejorar»), Me gusta, Descargado, Mi top, En caché, listas de Spotify, Apple Music y «This Is» | El vídeo ya no sale recortado en el cuadrado de una canción (con franjas negras arriba y abajo): sale con su miniatura 16:9 y la línea fina empieza en su texto. En la tableta y el plegable abierto (columnas), si la lista tiene algún vídeo cada fila reserva el ancho del vídeo y las columnas quedan alineadas. |
| Tu biblioteca ▸ «Vídeos exportados» | Filas con miniatura 16:9, título, artista, duración, sus marcas (me gusta, descargada) y ⋯ en lugar de pósteres a todo el ancho. Tocar reproduce en modo vídeo como antes; la pulsación larga y ⋯ abren su menú de siempre (el de los vídeos exportados: compartir, exportar…); sin deslizar, como antes. |
| TV ▸ lista de YouTube, tu lista, Me gusta / Descargado / Mi top / En caché / «Vídeos exportados», lista de otras plataformas | La fila de un vídeo muestra su miniatura 16:9 del mismo alto que la portada de una canción (en «Vídeos exportados», todas). Lo demás, igual. |
| Álbum, «Tu biblioteca» del artista, «Ver todo» en cuadrícula, Buscar, historial | Sin cambios. |

## Anexo 2026-12-06 (2): en la TV, Historial, Local, Podcasts, Estadísticas, Cuenta e Historial de reconocimiento con las páginas de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Modo TV: todas las pantallas que ofrece el modo TV deben estar con el estilo Spotify y esa modalidad de
exploración, sin importar nada (excepto Ajustes, que se queda normal)» (fila 958). Es un **cambio de aspecto** en la TV: los
mismos datos, órdenes, colas, menús y acciones. Sustituye, para estas seis pantallas, la línea «Solo adaptadas» del anexo del
2026-12-03. Siguen como allí: Ajustes, «Escuchar juntos» (adaptada, con el anillo del mando) y las pantallas de lista que
cambian aparte (Álbumes favoritos y «Tu biblioteca» del artista). Lo que la página de la TV no pone a la vista está en la página
completa de siempre, a un botón: **«Gestionar»** (o **«Buscar»** en Podcasts); Atrás vuelve a la página de la TV.

| Pantalla | Qué cambia |
|---|---|
| TV ▸ Tu biblioteca ▸ Historial | Página de lista de la TV: a la izquierda el icono del historial, «Historial», «N canciones», el aleatorio (el botón flotante del móvil; el foco al entrar) y «Gestionar»; a la derecha los chips **Local** / **Remoto** (Remoto solo con la cuenta iniciada), los títulos de fecha (Hoy, Ayer, Esta semana…) o de sección de YouTube y las canciones. OK reproduce como en el móvil (el día desde esa canción; en Remoto, su radio) o pausa / reanuda la que suena; pulsación larga = su menú (en Local con «Quitar del historial»; en Remoto, el de YouTube, y la lista se recarga al quitar). |
| TV ▸ Historial ▸ «Gestionar» | La página del móvil completa: búsqueda, selección múltiple y su menú. |
| TV ▸ Tu biblioteca ▸ Local | Página de lista de la TV: icono del aparato, «Local», «N canciones», reproducir (pausa / reanuda si ya suena esta lista) y «Gestionar»; a la derecha los chips **Descargado** y **En caché** (si están activados en el móvil) y las canciones en el orden elegido en el móvil. OK reproduce desde esa canción (misma cola que el móvil y Android Auto), pulsación larga = su menú. Vacía, «No se encontraron canciones locales» y **«Escanear dispositivo»**, que abre la página completa con la hoja de escaneo ya abierta. Abierta desde la bienvenida («Conecta tu música ▸ Carpeta del móvil»), la página del móvil de siempre, con su escaneo. |
| TV ▸ Local ▸ «Gestionar» | La página del móvil completa: búsqueda, orden, escaneo del aparato y sus carpetas. |
| TV ▸ Tu biblioteca ▸ Podcasts | Estantes de la TV: «Continuar escuchando» (OK sigue donde se quedó), «Tus podcasts» y uno por categoría; OK en un programa lo abre. Arriba, «Buscar» y **«Lo más escuchado en: <país>»** (la fila de región del móvil): abre la lista de regiones (Estados Unidos y los demás países); OK cambia la región y las listas se recargan, Atrás vuelve sin cambiarla. Mientras carga, «Cargando…». Atrás desde un programa vuelve a la tarjeta que se dejó; desde las regiones (o tras elegir una), a «Lo más escuchado en», y desde la página completa de «Buscar», a «Buscar». |
| TV ▸ Podcasts ▸ un programa | Página de lista de la TV: portada, título, autor, reproducir (el primer episodio) y **Guardar** (corazón; lo añade o quita de «Tus podcasts»); a la derecha los episodios con «Ep. N · M min» y ✓ o «▶ min N». OK reproduce desde ese episodio en su punto de reanudación. Atrás vuelve a los estantes si se abrió desde ellos. |
| TV ▸ Podcasts ▸ «Buscar» | La página del móvil completa: búsqueda y región de las listas. |
| TV ▸ Tu biblioteca ▸ Estadísticas | Página de la TV: «Estadísticas», chips del periodo (Continuo / Semanas / Meses / Años y sus rangos), «Tu año en Aura <año>», «Tu mes», aleatorio de las más escuchadas y «Gestionar»; luego estantes de canciones, artistas (redondos) y álbumes con su número, veces y tiempo. OK como en el móvil (la canción suena o pausa; artista y álbum se abren), pulsación larga = su menú. Abierta desde Ajustes sigue como antes: la página de siempre en el panel derecho de Ajustes. **(cambio de aspecto)** |
| TV ▸ Estadísticas ▸ «Gestionar» | La página Aura completa, con el periodo elegido en la TV: el resumen, «Tus hábitos» y todo lo demás de siempre. |
| TV ▸ Inicio ▸ «Tus listas de la nube» ▸ «Ver todo» (Cuenta) | «Cuenta», chips **Listas** / **Álbumes** / **Artistas** y una cuadrícula de tarjetas como la de «Tu biblioteca»; OK abre, pulsación larga = el menú de YouTube de cada tipo. |
| TV ▸ ventana de reconocimiento ▸ historial | Página de lista de la TV: icono del micrófono, «Historial de reconocimiento», «N canciones» y «Gestionar»; a la derecha las canciones por fecha. OK busca la canción (como tocarla en el móvil), pulsación larga pide borrarla (el diálogo del móvil). Vacío, el texto del móvil. |
| TV ▸ historial de reconocimiento ▸ «Gestionar» | La página del móvil completa: búsqueda y «Borrar todo». |
| Móvil, tableta y plegable | Sin cambios. |

## Anexo 2026-12-06 (T10): en la TV, los menús ⋯, sus submenús y las ventanas que abren salen con el estilo de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Modo TV: cuando estoy reproduciendo algo y toco los tres puntos al lado de Información, el menú no sale
adaptado a la interfaz de Spotify; necesito que en modo TV los menús, submenús, opciones y todo eso salgan adaptados a esa
interfaz». Solo en la forma TV (una TV en «Automático» o «Tipo de aparato» = TV). Móvil, tableta, plegable y Ajustes en la TV:
igual que antes. Mismas opciones, en el mismo orden, con los mismos textos (fila 959).

| Pantalla | Qué cambia |
|---|---|
| Modo TV ▸ reproductor ▸ ⋯ (junto a Información) y el ⋯ de «Fila de reproducción» | El menú completo del reproductor (temporizador, ecualizador, velocidad, añadir a una lista, descargar, compartir, «Ir a», salida de audio…) ya no es la hoja inferior del móvil: es una tarjeta gris oscura a la derecha de la pantalla, como el menú del avatar, sin asa, filetes ni separadores. El primer control tiene el foco al abrirse; la fila con el foco se ve con fondo blanco y letra oscura, también lo que muestra al final (la flecha de las secciones, «NO»/«UNA»/«TODO» de Repetir); Atrás (o tocar fuera) lo cierra con un fundido corto y el foco vuelve al ⋯. |
| Modo TV ▸ ⋯ (o pulsación larga) de una canción, un álbum, una lista, un artista o una selección, en cualquier pantalla de la TV | La misma tarjeta, con las mismas opciones de siempre; un submenú que se abre dentro del menú sustituye su contenido en la misma tarjeta y el foco vuelve al primer control. |
| Modo TV ▸ un menú ▸ «Detalles» (y las demás páginas que abre un menú) | La misma tarjeta a la derecha, con el mismo contenido. Las páginas a pantalla completa y Spotlight siguen como estaban. |
| Modo TV ▸ un menú ▸ un diálogo (temporizador, añadir a una lista, crear lista, confirmaciones…) | El diálogo es una ventana encima del menú con el gris plano de la tarjeta, letra blanca y sin filetes; sus opciones y botones, los mismos. Los tiempos del temporizador se iluminan en blanco con el foco. |
| Móvil, tableta, plegable; Ajustes en la TV | Sin cambios. |

## Anexo 2026-12-06 (T9): en la TV, «Pedir música» con el estilo de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Modo TV: la de Pedir música en modo TV tiene que estar adecuada a la interfaz de TV». Solo en la forma TV
(una TV en «Automático» o «Tipo de aparato» = TV). Móvil, tableta y plegable: igual que antes. Mismas funciones y mismos textos
(fila 960).

| Pantalla | Qué cambia |
|---|---|
| Modo TV ▸ Inicio ▸ «Pedir música» | Ya no es la tarjeta del móvil en la última fila, debajo de todos los estantes: es una baldosa gris de la TV a lo ancho de la fila, justo encima del Acceso rápido (Me gusta, Descargado, Mi Top, Aleatorio, fijadas), con la chispa, «Pedir música», «Describe un momento y empieza a sonar» y el giro mientras busca. Con el foco, borde blanco. Como antes, no sale con un chip de estado de ánimo abierto ni sin conexión. Sustituye a «"Pedir música" … al final» de la fila «Inicio (Aura)» de la tabla de la TV. |
| Modo TV ▸ «Pedir música» (OK) | En vez de la hoja del móvil (cristal o la que sube desde abajo, con asa), la tarjeta gris de los menús de la TV, a la derecha. El mando empieza en el micrófono y el teclado NO sale solo: sale al pulsar OK sobre el campo (o al tocarlo) y se va al salir del campo o al enviar; después de enviar desde el campo o «Empezar», el mando vuelve al micrófono, y también cuando el control marcado desaparece (una sugerencia ya pedida, «Cancelar» al terminar, «Guardar como lista» al guardarse, «Borrar todo», una ✕). Mismo contenido y en el mismo orden: campo, micrófono, «Empezar», resultado (Pequeña/Grande, canciones con portada, «Ver las N», ✕, «Guardar como lista»), «Todo / Conocido / Descubrir», «Pedir de nuevo» (repetir, ✕, «Borrar todo»), sugerencias, «Buscando… · Cancelar». Las filas, chips y canciones con el foco se ven con fondo blanco y letra oscura. Atrás (o tocar fuera) la cierra. |
| Modo TV ▸ «Pedir música» ▸ resultado ▸ otra opción | El mando no puede deslizar: debajo de los puntos de página, en lugar de «Desliza para ver otra opción», una chip «Otra opción: …» que la muestra con OK; en la otra opción, «Sonando: …» vuelve a la primera. |
| Móvil, tableta, plegable | Sin cambios. |

## Anexo 2026-12-06 (2): las listas que hacen YouTube Music y Aura llevan una portada nueva, la misma para las dos — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Las portadas de las listas de Spotify y Apple me gustan mucho, pero las de YouTube Music son muy básicas:
haz un rediseño más premium para las portadas de todas las playlists que genera YouTube Music y las que genera Aura, ambas con el
mismo estilo nuevo». Decisión delegada del 2026-12-05: solo esas listas; las del usuario y las automáticas conservan su portada
(fila 961). La portada nueva es un fondo con los colores de la portada original, la portada original encima como una tarjeta
con sombra, el nombre de la lista en grande abajo y, en las de Aura, «AURA» arriba. Solo cambia el dibujo: la imagen guardada, el
color de la pantalla, el menú y el ✎ «Cambiar portada» siguen igual.

| Pantalla | Qué cambia |
|---|---|
| Inicio, Explorar, Novedades, Ánimo y género, artista, «Ver todo» (teléfono, tableta y plegable) ▸ tarjeta de una lista de YouTube Music (mixes, «Mi mix», radios, listas editoriales con id `RD…`) | La portada nueva con el nombre encima; el título y el subtítulo de debajo de la tarjeta siguen ahí. La píldora del tipo (icono de lista) pasa de abajo a arriba a la izquierda para no tapar el nombre. |
| Buscar ▸ resultados y sugerencias (fila de una lista de YouTube Music o de una lista de la biblioteca de las de abajo), Buscar a lo ancho y su panel | La portada nueva sin texto (por debajo de 100 dp solo la portada sobre sus colores). |
| Lista de YouTube Music ▸ cabecera | En la cabecera ancha, la portada nueva con el nombre; en la cabecera a sangre del teléfono, la portada nueva sin texto (el título ya va debajo). |
| Biblioteca ▸ Listas (cuadrícula, y la vista de lista del diseño anterior; en la vista de lista del diseño nuevo, la portada propia de la lista: fila 1079), sus fijados y los accesos fijados de Inicio ▸ una lista de Aura (recomendaciones con IA, «Descubrimiento semanal», «Tu año en Aura», las que guarda el generador de listas o «Pedir música») o la copia guardada de una lista de YouTube Music | La portada nueva (también en la vista en lista de Fijados y en una lista de YouTube Music fijada sin guardarla); la de una lista de Aura lleva «AURA» arriba, y si la tarjeta lleva el pin de «Fijado», justo debajo del pin. |
| Esa lista ▸ cabecera | Igual que la cabecera de arriba; en la cabecera ancha de una lista editable el nombre termina antes del ✎. |
| Modo TV ▸ tarjetas y accesos de Inicio, Buscar, Biblioteca y artista, y la página de esas listas | La portada nueva con el nombre en las tarjetas grandes. |
| Listas del usuario, copias de Spotify y Apple, Me gusta, Descargado, Mi top, En caché, Exportados; una lista con portada elegida con el ✎ | Sin cambios (mosaico 2×2 de la fila 458 o la portada elegida). |
| Interfaz clásica ▸ «Añadir a lista» y cabecera del menú de lista; pósteres de «Ver todo» del artista | Sin cambios. |
| Modo ligero | La portada nueva sin colores extraídos ni sombra (sobre el color de reserva de la tarjeta, como hasta ahora). |

## Anexo 2026-12-06 (3): dentro de un estado de ánimo o género, las listas de Spotify y Apple Music — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Dentro de Géneros y Estados de ánimo, en el género o estado de ánimo que entre, también mostrar los resultados
de las listas que genera Spotify y Apple Music para esos apartados en caso de estar disponible». Decisión delegada del 2026-12-05:
debajo de lo de YouTube Music (fila 962). Lo de YouTube Music, la cabecera, el fondo y «Atrás» de la página no cambian.

| Pantalla | Qué cambia |
|---|---|
| Página de un estado de ánimo o género (`youtube_browse`; teléfono, tableta y plegable) | Debajo de las secciones de YouTube Music, dos estantes nuevos con el mismo aspecto que ellas: «Listas de Spotify» (las listas de la categoría de Spotify del mismo nombre) y «Listas de Apple Music» (las de la página de Apple Music de ese género o estado de ánimo), hasta 30 cada uno. Tocar una abre su lista (las canciones se buscan en YouTube Music; las que no se encuentran salen como no disponibles); nunca empieza a sonar y la pulsación larga no abre menú. Si un servicio no tiene listas para esa página o no responde, su estante no sale. **Hoy solo sale el de Apple Music:** desde el 2026-12-05 la página pública de Spotify llega sin sus datos (comprobado desde la red de pruebas), así que «Listas de Spotify» no aparece hasta que haya otra fuente de Spotify (fila 962). 2 textos nuevos en `values` y `values-es`. |
| Modo TV ▸ página de un estado de ánimo o género | Los mismos dos estantes, con las tarjetas de la TV, después de los de YouTube Music y dentro de la misma lista; OK abre la lista (la página que abre cualquier lista de otra plataforma en la TV). |

## Anexo 2026-12-06: «Tu año en Aura» y «Tu mes» en la TV, con la interfaz de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Modo TV: la parte de Tu año en Aura se ve horrible en modo TV, no va de acuerdo a la interfaz de TV».
Decisión del dueño: en la TV, todo lo que no sea Ajustes con la interfaz de TV estilo Spotify (fila 963). Es un **cambio de
aspecto** en la TV: los mismos datos, historias, listas, menús y acciones de la 2.0.70-beta1 (anexo y fila 910).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ «Tu año en Aura» / «Tu mes» (desde Inicio o Estadísticas) | Una página de la TV como la del artista: a la izquierda la foto de tu artista nº 1 difuminada, sus caras, «Tu año en Aura AAAA» (o el mes), su línea y «¡Vamos allá!» (el foco al entrar); a la derecha los mismos atajos (Canciones, Artistas, Géneros, Minutos, Álbumes, Personalidad: OK abre su historia o la lista) y las mismas estanterías (canciones con «Reproducir todo» y «Ver todo», artistas, álbumes, géneros). La ✕ de la esquina ya no está: Atrás sale, como en toda la TV. **(cambio de aspecto)** |
| TV ▸ esa página ▸ una canción / un artista / un álbum / un género | OK reproduce la lista desde esa canción, abre el artista, abre el álbum (solo si tiene página propia, como en el móvil) o abre la historia de los géneros; pulsación larga en una canción = su menú (el ⋮ del móvil). |
| TV ▸ «Ver todo» o el atajo Canciones ▸ «Tus canciones más escuchadas» | La página de lista de la TV: el mosaico de portadas a la izquierda con reproducir, aleatorio y «Guardar en tu biblioteca» (luego «Guardada», que abre la lista guardada); las canciones a la derecha, numeradas (OK la reproduce, pulsación larga = su menú; una canción que ya no está en tu biblioteca conserva su sitio, atenuada). Atrás vuelve a la página. |
| TV ▸ las historias | Las mismas tarjetas, con ← → y OK y el silenciar / compartir / cerrar de arriba; una tarjeta más alta que la pantalla se ve entera, un poco más pequeña, en vez de cortada. |
| TV ▸ Inicio ▸ banner «Tu año en Aura» | Las mismas fechas y el mismo umbral; un banner ancho de la TV con «Tu año en Aura AAAA», su línea, «¡Vamos allá!» (abre las historias) y el botón redondo de ocultar, con el foco de la TV. **(cambio de aspecto)** |
| Móvil, tableta y plegable | Sin cambios. |

## Anexo 2026-12-06 (2): «Tu año en Aura» y «Tu mes» rediseñados, un dibujo propio por tarjeta — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Siento que en el apartado en tu año en aura es muy repetitivo y aburrido y simple en general para todos
los dispositivos». El dueño delegó el diseño (fila 964). Es un **cambio de aspecto** de las historias: los mismos datos,
la misma página, la misma lista, los mismos botones de arriba (silenciar / compartir / cerrar), la misma música bajo cada
historia, el mismo avance y el mismo «Compartir como imagen» (anexos del 2026-12-03 y 2026-12-05 (p), fila 910). Código:
`ui/newui/AuraWrappedStories.kt` (`AuraWrappedStoryCard`), `ui/newui/AuraWrappedCharts.kt` (gráficos), `stats/WrappedBuilder.kt`.
La portada o foto de cada historia sigue de fondo, con su color; delante, el dibujo propio de la tarjeta en lugar de la
misma portada grande repetida.

| Historia | Qué cambia |
|---|---|
| Inicio («Tu año en Aura AAAA») | Un collage 3×3 (o 2×2) de las portadas de tus canciones más escuchadas con el año encima; con menos de 4 portadas, las caras de tus artistas como antes. En una ventana baja (móvil girado) el collage y el año se ven enteros, más pequeños. |
| **Nueva:** «Así empezó tu año» / «Así empezó tu mes» | La primera canción que escuchaste en el periodo: su portada, la hora en grande, la fecha y «canción · artista»; suena esa canción. Solo si hay una primera escucha. |
| Tus minutos | La cifra que sube; «Desde el …» cuando tu historial empieza dentro del periodo; una píldora «Un N % más / menos que en …» o «Lo mismo que en …» (el año o mes anterior; mientras el periodo sigue en curso, solo hasta el mismo día y con «… que a estas alturas de …»; al mismo ritmo, un mes de 28 días contra uno de 31 no cuenta como cambio; solo si tuvo música suficiente y tu historial lo cubre desde su primer día); cuatro cifras (reproducciones, días con música, canciones, artistas) en lugar de la frase de detalle (la imagen compartida conserva la frase); barras por mes («Tu mes con más música: …») o por día. |
| Tu día de la semana | Barras de los 7 días, en el orden de la semana de tu idioma, con tu día resaltado. |
| Tu hora | Un reloj de 24 horas con tu hora resaltada (luna de noche, nota de día). |
| Tus artistas | Podio 2-1-3 con sus fotos y escalones según su tiempo; el 4 y el 5 en filas debajo. |
| Cuota del nº 1 | Un anillo con el porcentaje alrededor de su foto. |
| Tus canciones | Cuenta atrás del 5 al 1: portada, barra según su tiempo, «N veces» y el tiempo. En pantalla ancha, la portada del nº 1 grande al lado. |
| La más repetida | Igual (portada grande y textos). |
| Tus álbumes | Collage: el nº 1 grande y del 2 al 5 con su número; nombre del nº 1 y la lista del 2 al 5, cada uno con su tiempo. |
| Tus géneros | Una barra repartida por géneros y las filas con su mosaico de portadas (en pantalla ancha, también el del nº 1 en grande). |
| Artistas que descubriste | Una rejilla de hasta 6 caras con sus nombres (el más escuchado con aro); con uno solo, su foto como antes. El detalle ya no repite la cifra: «El que más pusiste: …». |
| Tu día top | Una hoja de calendario con el día y hasta 3 portadas de lo que sonó ese día. |
| Tu racha más larga | Un calendario del año (o del mes) con la racha marcada y tu día top con estrella; el del mes se ve entero también en una ventana baja. |
| **Nueva:** «De dónde salió tu música» | Un anillo y su leyenda: tu móvil / tu nube / en línea, en porcentaje. Solo si escuchaste de al menos dos orígenes (cada uno con un 1 % o más); un origen por debajo del 1 % no sale, y los que salen suman 100 %. Va antes de la personalidad. |
| Tu personalidad musical | Un emblema con su icono y hasta 3 números que la decidieron («El N % de tu música, de noche…»), en lugar de la fila de caras. |
| Resumen final | Un póster: portadas, tus artistas y tus canciones, los minutos, el género y la personalidad; «Compartir como imagen» y su nota siguen igual. |
| Pantalla ancha (TV, tableta, plegable abierto en horizontal, móvil girado) | Las historias llegan a 960 dp: el dibujo a la izquierda y las palabras a la derecha. En vertical, una columna de hasta 560 dp como antes. La TV lo recibe con su ajuste a la sala (anexo anterior). |

## Anexo 2026-12-06 (966): Novedades — «No recomendar» quita el estreno al momento y no vuelve — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «En el apartado de novedades de Aura si yo le toco la opción no seguir recomendando siempre queda allí y lo
tendría que quitar y no volver a recomendar». Mismo menú, mismo texto, ningún elemento nuevo; cambia lo que pasa al tocarlo.

| Pantalla | Qué cambia |
|---|---|
| Novedades (teléfono, tableta, plegable y TV) ▸ ⋯ o pulsación larga de un estreno ▸ «No recomendar» | El estreno desaparece en el acto, también si es el destacado de arriba (en la TV, el de «Reproducir»; y en la TV el título grande y el fondo de arriba, que seguían a esa tarjeta, se vacían hasta que el mando se posa en otra), y no vuelve aunque el radar lo traiga otra vez al actualizar. «No recomendar» sobre un artista al que estás suscrito en Aura oculta también sus estrenos; uno que solo sigues en Spotify no (sus estrenos se ocultan uno a uno). Si no queda ninguno, «Estás al día». Los filtros por tipo solo ofrecen lo que queda. |
| Pantalla clásica del radar (a la que lleva la notificación) e Inicio ▸ «Novedades de tus artistas» | Tampoco lo muestran (Inicio, la próxima vez que se carga). |
| Notificación del radar | No avisa de un estreno oculto. |
| Ajustes ▸ Contenido ▸ Ocultos | Deshacer el álbum (o el artista) lo devuelve a Novedades al momento. |

## Anexo 2026-12-08: Novedades — «No recomendar» también quita los me gusta del artista y la suscripción — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-08): «Cuando le dé en Novedades "No recomendar", que quite todos los me gusta de ese artista y que me desuscriba
[…] de todo lado de Aura y de mi cuenta de YouTube», con aviso antes, también las canciones donde colabora y sus álbumes guardados.

| Pantalla | Qué cambia |
|---|---|
| Novedades (teléfono, tableta, plegable y TV) ▸ ⋯ o pulsación larga de un estreno ▸ «No recomendar» | Antes de nada sale un aviso nuevo: «También se quitarán tus N me gusta de canciones de <artista> y sus álbumes guardados, y dejarás de seguirlo en Aura y en YouTube Music. ¿Continuar?» con «Cancelar» y «Aceptar». Con «Aceptar» se oculta el estreno (como antes), se quitan los me gusta de sus canciones (también donde colabora), se quitan sus álbumes guardados y se deja de seguir al artista, en Aura y en la cuenta. «Cancelar» no hace nada. |
| El resto de «No recomendar» (Inicio, búsqueda, artista, listas) | Sin cambios: solo oculta. |

## Anexo 2026-12-06 (967): «Tu año en Aura» — una lista por cada género más escuchado — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «En tu año en Aura quiero una lista por cada género más escuchado y que esa lista tenga las canciones que
más haya escuchado de ese género también». Todo lo que había sigue igual: las baldosas de «Tus géneros más escuchados» abren la
historia de los géneros y «Tus canciones más escuchadas» no cambia.

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| Sección **«Tus listas por género»**: una portada por género (las portadas de tus canciones de ese género, con el año o el mes encima), «Lo más escuchado de <género> en <año/mes>» y «N canciones» | Tu año en Aura / Tu mes ▸ página, justo después de «Tus canciones más escuchadas» | `AuraWrappedScreen.kt` (`AuraWrappedHub`) | navegación | solo los géneros que muestra la página (hasta 5), y solo si el móvil conoce géneros |
| Lista **«Lo más escuchado de <género> en <año/mes>»** (hasta 50, la más escuchada primero): ← volver, portada del género, «N canciones», **Reproducir**, **Aleatorio**, **Guardar en tu biblioteca** → «Guardada en tu biblioteca» (tocarlo otra vez abre la lista guardada); filas con nº, portada y ♥: toque = suena desde ella, ⋮ / pulsación larga = menú de la canción | la sección ▸ toque en una portada | `AuraWrappedTopSongs.kt` | reproducción / acción | Atrás vuelve a la página |
| TV: estante **«Tus listas por género»** (tarjetas con la portada del género, su nombre y «N canciones») → la página de lista de la TV con Reproducir, Aleatorio y «Guardar en tu biblioteca»; pulsación larga en una fila = menú de la canción | Tu año en Aura (TV) ▸ columna derecha, tras «Tus canciones más escuchadas» | `TvWrappedScreen.kt` | navegación / reproducción | igual que en el móvil; Atrás vuelve a la página |
## Anexo 2026-12-06 (NOVA): Novedades se actualiza al entrar, «Reintentar» y «Guardar al estrenarse» hacen lo que dicen — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Verifica toda la pantalla de Novedades: todo debe funcionar correctamente (parte de datos, actualización,
TV, pantalla de la notificación)». Decisiones delegadas (filas 968 y 969). Código: `viewmodels/NovedadesViewModel.kt`,
`ui/newui/AuraNovedadesScreen.kt`, `ui/tv/TvNovedadesScreen.kt`, `viewmodels/ReleaseRadarViewModel.kt`,
`ui/screens/library/ReleaseRadarScreen.kt`, `releaseradar/ReleaseRadarWorker.kt`, `ui/newui/NovedadesShelves.kt`,
`ui/newui/AuraDiscoveryShelves.kt`, `ui/screens/settings/AboutScreen.kt`.

| Dónde | Qué cambia |
|---|---|
| Novedades (teléfono, tableta y TV) ▸ al entrar | Cada vez que se entra (también al volver desde otra pestaña), si el radar tiene más de 6 horas se actualiza; antes solo la primera vez que se abría la pestaña. Salir con Atrás ya no corta la actualización a medias. Sin conexión no se intenta; al volver la conexión con la pestaña abierta, sí. |
| Novedades ▸ «Aún no hay novedades» ▸ **«Reintentar»** | Ahora actualiza el radar de verdad (lo mismo que deslizar hacia abajo); antes solo volvía a mirar «Próximamente». |
| Novedades de la TV ▸ sin nada que enseñar | «Estás al día» solo cuando el radar tuvo estrenos y ya están todos vistos y escuchados; si nunca tuvo ninguno, «Aún no hay novedades» y debajo «Aquí aparecerán los estrenos de tus artistas», como en el teléfono. |
| Novedades ▸ «Próximamente» ▸ tocar la tarjeta | **Ya no es un botón** (no hace el efecto de pulsar): no había nada que abrir. En la TV, OK no hace nada visible. Su acción sigue debajo (teléfono) o en la pulsación larga (TV). |
| Novedades ▸ «Próximamente» ▸ **«Ir al artista»** (dueño 2026-12-08) | Botón nuevo bajo «Guardar al estrenarse» (teléfono): una tarjeta de Apple abre la página del artista suscrito; una de Spotify busca al artista por su nombre. La tarjeta sigue sin ser un botón. |
| Novedades ▸ «Próximamente» ▸ **«Guardar al estrenarse»** (antes «Presave»; en inglés sigue «Presave») | Ahora hace algo: el día que sale, cuando el radar encuentra el álbum, lo guarda **una vez** en tu biblioteca (lo mismo que «Guardar» en la página del álbum, con la descarga si la tienes al dar «me gusta») y la tarjeta se va (el estreno queda como tarjeta normal en «Estrenos»). Sin notificación. Marcada dice «Guardado para el estreno», como antes. Si a los 7 días no aparece, la tarjeta se va sin guardar. |
| Novedades ▸ «Próximamente» ▸ tarjeta de Spotify con la fecha ya pasada | Se quita también sin sesión de Spotify (antes podía quedarse para siempre); una marcada con «Guardar al estrenarse» espera a que se guarde. |
| Novedades ▸ «Lanzamientos por género» | Ya no repite un estreno que el radar enseña arriba. Si eran todos, debajo de los géneros dice «Los lanzamientos de tus artistas en este género ya están arriba» (antes habría dicho «Ninguno de tus artistas tiene lanzamientos en este género»). |
| Radar clásico «Novedades» (el que abre la notificación) ▸ entrar y ↻ | Se actualiza en primer plano como Novedades (antes se encargaba a un trabajo en segundo plano que el sistema cortaba); abrir un álbum desde una fila y volver ya no hace desaparecer el estreno escuchado bajo el dedo (se va en la siguiente visita, como en la pestaña). El aviso «Actualizando…» sigue. |
| Notificación del radar («Novedades de tus artistas seguidos») | No sale por una actualización que estás mirando (entrar, deslizar, ↻); sigue saliendo por la semanal en segundo plano. Un artista oculto con «No recomendar» tampoco cuenta en ella ni en Inicio ▸ «Novedades de tus artistas», aunque el estreno no traiga su id (se compara el nombre). |
| Ajustes ▸ Acerca de ▸ «Radar de novedades» | El texto cuenta cómo funciona hoy: 60 días acumulados hasta verlos y escucharlos, «Estás al día», cuándo se actualiza, de dónde salen las fechas y «Guardar al estrenarse». Ya no habla de la tanda de cada viernes. |

## Anexo 2026-12-06 (NOVB): los controles de Novedades en el móvil — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Verifica toda la pantalla de Novedades: todo debe funcionar correctamente (controles de la pantalla del
móvil)». Decisiones delegadas (fila 970). Código: `ui/newui/AuraNovedadesScreen.kt`, `viewmodels/NovedadesViewModel.kt`,
`ui/menu/YouTubeAlbumMenu.kt`, `ui/newui/AuraDiscoveryShelves.kt`, `viewmodels/DiscoveryViewModel.kt`, `ui/tv/TvNovedadesScreen.kt`.

| Dónde | Qué cambia |
|---|---|
| Novedades ▸ estreno grande, cuadrículas y carrusel ancho | Un estreno que ocupa un hueco ya en pantalla (tras actualizar) cuenta como visto, como en los estantes. |
| Menú ⋯ / pulsación larga de un estreno (y de cualquier álbum aún no guardado) | Reproducir, Aleatorio, Reproducir a continuación, Añadir a la cola, Me gusta, Añadir a lista y Exportar ya no se quedan sin hacer nada si el álbum no había cargado: lo cargan al tocar; si no se puede, avisa «No se pudo cargar el álbum» y el menú sigue abierto. |
| Novedades ▸ al entrar | El esqueleto de carga se ve hasta que se leen los estrenos guardados; «Aún no hay novedades» ya no parpadea antes (también en la TV). |
| Novedades ▸ deslizar hacia abajo mientras se actualiza al entrar | Ya no se pierde: espera a la actualización en curso o la sustituye por la completa; el círculo de carga sigue hasta que acaba. |
| Novedades ▸ píldora «Hoy» / «Esta semana» / «Este mes» | No sale en los estrenos de los que solo se sabe el año (antes salía todo enero); el año sigue. |
| Novedades ▸ «Ver todo» y filtros | Enseñan todas las tarjetas, no solo las 60 primeras. |
| Novedades ▸ «Lanzamientos por género» | Mientras carga un género, un círculo de carga; si no se pudo cargar, «No se pudieron cargar los lanzamientos de este género. Toca para reintentar.» (tocarlo lo pide otra vez, igual que su chip). |
## Anexo 2026-12-06 (S4): «Ver todo» de los vídeos de un artista, en cuadrícula como la captura — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «El estilo de cuando entro a un artista en el apartado de videos y quiero ver todos los vídeos no me gusta
como se muestra me gustaría que se vea como la imagen que te estoy dejando». Fila 971. Es un **cambio de aspecto** de las
cuadrículas de vídeos: los mismos elementos, el mismo toque, la misma pulsación larga y la misma carga al bajar.

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ «Vídeos» ▸ «Ver todo», y cualquier «Ver todo» del artista con vídeos (también «Videos musicales» y las secciones sin lista propia; teléfono, tableta y plegable) | Dos columnas en el móvil (más en pantallas anchas) en lugar de una columna de pósteres a todo el ancho. Cada vídeo es su miniatura 16:9 grande con las esquinas redondeadas y, DEBAJO, el título (hasta 2 líneas) y «artista • N visualizaciones» (el número tal como lo escribe YouTube; la lista de «Vídeos» no lo manda, así que sus vídeos que estaban en el estante de la página del artista llevan el número de ese estante, sin pedir nada a la red, y el resto solo el artista). Siguen el indicador de «sonando» y la «E» de explícito; el iconito de tipo «vídeo» de la esquina ya no sale (la miniatura 16:9 ya lo dice). Tocar reproduce como antes; la pulsación larga abre el mismo menú. **(cambio de aspecto)** |
| Artista ▸ «Ver todo» de álbumes, sencillos y EP, listas, artistas | Sin cambios (pósteres). |
| TV | Sin cambios (su propia cuadrícula, fila 942). |

## Anexo 2026-12-06 (S5): listas con vídeos y canciones mezclados, los vídeos arriba — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «…que siempre los vídeos en la lista los ordene arriba y las canciones abajo para que no se vea en
desorden». Fila 972. Es un **cambio de orden**, no de elementos: las filas son las de la fila 957 (vídeo con miniatura 16:9,
canción con portada cuadrada) y conservan todo lo que tenían (toque, ⋯, pulsación larga, deslizar, selección, descarga).

| Pantalla | Qué cambia |
|---|---|
| Lista de YouTube (teléfono, tableta y TV) | Si mezcla vídeos y canciones: primero los vídeos y después las canciones, cada grupo en su orden (los «me gusta» siguen arriba dentro de su grupo). Tocar, «Reproducir» y «Aleatorio» siguen ese orden. **(cambio de orden)** |
| Lista propia (teléfono, tableta y TV) | Igual, en todos los órdenes («Personalizado» incluido). Con el candado abierto, arrastrar sigue funcionando: un vídeo se mueve entre los vídeos y una canción entre las canciones; el orden guardado y el de YouTube Music cambian solo por ese movimiento. **(cambio de orden)** |
| Lista de Spotify / Apple Music / «This Is» abierta desde un artista (teléfono, tableta y TV) | Igual. Un álbum de otra plataforma conserva el orden de sus pistas. **(cambio de orden)** |
| Listas solo de canciones o solo de vídeos; Me gusta, Descargado, Mi top, En caché, Historial; álbumes | Sin cambios. |
## Anexo 2026-12-06 (S4b): «Ver todo» de álbumes, sencillos, EP y listas de un artista, en cuadrícula como la captura — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Cuando entre a ver todo solo álbumes, ep, sensillos listas del artistas salgan en este mismo estilo». Fila
973. Amplía el anexo anterior (S4, los vídeos) y sustituye su línea «álbumes, sencillos y EP, listas: sin cambios». Es un
**cambio de aspecto**: los mismos elementos, el mismo toque, la misma pulsación larga y la misma carga al bajar.

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ «Ver todo» de Álbumes, Sencillos y EP, Listas de reproducción, «Aparece en», «Álbumes en vivo», «Recopilaciones» y cualquier otro «Ver todo» del artista con álbumes o listas (teléfono, tableta y plegable) | Dos columnas en el móvil (más en pantallas anchas). Cada álbum, sencillo, EP o lista es su portada cuadrada grande con las esquinas redondeadas y, DEBAJO, el título (hasta 2 líneas) y una línea gris: «Álbum • 2026», «Sencillo • 2025», «EP • 2024» (traducido al idioma de la app) en los lanzamientos; en las listas, la línea que ya traían (p. ej. «Lista de reproducción», «Apple Music»), y el año en los lanzamientos que Aura arma con las canciones de Apple Music o Spotify. Siguen la misma portada, el indicador de «sonando» y la «E» de explícito; el iconito de tipo de la esquina ya no sale (el tipo va escrito debajo). Tocar abre como antes; la pulsación larga abre el mismo menú. **(cambio de aspecto)** |
| Artista ▸ «Ver todo» de artistas | Sin cambios (pósteres). |
| TV | Sin cambios (su propia cuadrícula, fila 942). |

## Anexo 2026-12-06 (S4c): «A los fans también podría gustarles» como carrusel de fotos grandes, y su «Ver todo» en cuadrícula — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «En el apartado de Aura donde dice "A los fans también podría gustarles" la quiero de este estilo, como carrusel
desplazable, y cuando entramos en ellos se ve así». Fila 974. Sustituye la línea «Artista ▸ «Ver todo» de artistas: sin cambios»
del anexo anterior. Es un **cambio de aspecto**: los mismos artistas, el mismo título y «Ver todo», el mismo toque y la misma pulsación larga.

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ «A los fans también podría gustarles» (o el título que mande YouTube; teléfono, tableta y plegable) | Una sola fila que se desliza de lado, en lugar de dos filas de círculos. Cada artista es su foto grande y cuadrada con las esquinas redondeadas y, DEBAJO, su nombre y una línea gris con su audiencia tal como la escribe YouTube (p. ej. «1,2 M de suscriptores»); si YouTube no la manda (o el artista viene de Apple Music / Spotify), solo el nombre. La siguiente tarjeta asoma por el borde. Tocar abre el artista; la pulsación larga, su menú. **(cambio de aspecto)** |
| Artista ▸ «A los fans también podría gustarles» ▸ «Ver todo» | Dos columnas en el móvil (más en pantallas anchas) con las mismas tarjetas (foto cuadrada redondeada, nombre y audiencia debajo) en lugar de pósteres circulares con «Artista» encima. **(cambio de aspecto)** |
| Inicio, Búsqueda, Biblioteca y demás pantallas con artistas | Sin cambios (siguen en círculo). |
| TV | Sin cambios (su propia página de artista y su cuadrícula, fila 942). |
## Anexo 2026-12-06 (X1): al final de las listas de Spotify y Apple Music, «Quizá te interese» y «Artistas destacados» — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Al final de la playlist de Spotify en Aura y de las de Apple Music en Aura, dentro del artista, al final no hay
nada abajo de ellas que haga que se comporten como las otras playlist en base a su contenido de Apple Music y de Spotify de esa misma
parte». Fila 975. Lo de arriba de la lista (portada, botones, canciones, filas atenuadas, «Reintentar», «Buscar») no cambia.

| Pantalla | Qué cambia |
|---|---|
| Lista de Spotify o Apple Music abierta en Aura (su página de playlist; teléfono, tableta y plegable) | Al final, cuando la lista ya está completa y no se está buscando dentro, dos estantes como los de las otras listas: «Quizá te interese» (las otras listas de la misma plataforma que enseña la página del artista desde la que se abrió —«This Is» y «Se incluye en» para Spotify, las playlists de Apple Music para Apple— y, detrás, la «This Is» o la playlist de Apple Music de hasta 4 artistas parecidos de esa plataforma; tocar una abre su lista sin que empiece a sonar) y «Artistas destacados» (hasta 10 artistas de sus canciones, el que más sale primero, con su foto; tocar uno abre su página). Abierta desde fuera de un artista (Inicio, géneros, Novedades, búsqueda), solo «Artistas destacados». Un estante sin nada no sale. Se carga al llegar al final. |
| Modo TV ▸ esa misma lista (página de lista de la TV) | Los mismos dos estantes con las tarjetas de la TV, debajo de las canciones (ocultos mientras se busca); OK abre, la pulsación larga en un artista abre su menú. |

## Anexo 2026-12-10 (fila 1066, beta9 D): al final de las listas de YouTube Music, el mismo pie que las de Spotify y Apple Music — no se quitó ni se ocultó nada

Dueño (2026-12-10): «Al final de cada lista de YouTube Music quiero también los contenidos que ofrecen las que están importadas, así como
el final de las de Spotify y las de Apple Music». Diseño nuevo en el **teléfono** (`AuraOnlinePlaylistScreen.kt`); la TV, la ventana ancha
de dos columnas y el coche, igual que antes.

| Elemento (antes) | Ahora | ¿Sigue al alcance? |
|---|---|---|
| «Lista relacionada» (las listas, álbumes, artistas y canciones que YouTube Music relaciona con la lista; tocar abre o suena, pulsación larga abre su menú) | El mismo estante se titula **«Quizá te interese»**, como en las de Spotify/Apple, y lleva delante las otras listas del autor de la lista (de su página de YouTube Music, sin la abierta ni repetidas) | sí: mismas tarjetas, mismo orden de lo de YouTube, mismos toques y menús |
| — | **«Artistas destacados»** debajo, cuando la lista ya está entera (hasta 10 artistas de sus canciones, el que más sale primero, con su foto; tocar uno abre su página) | nuevo |
| Mientras se busca dentro de la lista | Los dos estantes ocultos (como antes el relacionado) | sí, al cerrar la búsqueda |
## Anexo 2026-12-06 (S1): Buscar enseña sus pestañas con el teclado abierto — orden del dueño (lo que deja de verse con el campo vacío, abajo)

Dueño (2026-12-06): «Cuando abro la búsqueda se abre el teclado automático y está bien pero se oculta el contenido que tiene
la búsqueda como sus géneros y todo lo que tiene eso no me gusta» (fila 976). Teléfono y tableta (`ui/newui/AuraSearchScreen.kt`);
la búsqueda de la TV no cambia. Ningún control se quitó: cambia CUÁNDO se ve el panel.

| Qué | Antes | Ahora |
|---|---|---|
| Entrar en Buscar | Teclado abierto y el panel encima (historial, nada o la pista sin conexión); Explorar / Sugerencias / Álbum ocultos | Teclado abierto (fila 204) y debajo la fila Explorar / Sugerencias / Álbum con su contenido (géneros, estados de ánimo, tendencias, álbumes) |
| Escribir | El panel ya estaba | El panel (sugerencias e historial en línea, resultados de la biblioteca o sin conexión) sale con la primera letra y tapa las pestañas, como antes |
| ✕ o borrar el texto | Seguía el panel (historial) | Vuelven las pestañas y su contenido; el teclado sigue como estaba |
| Atrás | Cerraba el panel | Con texto, lo borra (vuelve el contenido); con el campo vacío, cierra el campo como antes; luego sale |
| Tocar o desplazar el contenido con el teclado abierto | — (no se veía) | El campo vacío se cierra (se va el teclado; el siguiente Atrás sale de Buscar) y el mismo toque abre el género, la categoría o el elemento |
| Flecha ‹ del campo, micrófono, fuente biblioteca/en línea, tecla «Buscar» | Igual | Igual |
| Búsquedas recientes con el campo vacío (ampliación de la fila 976, respuesta del dueño: «haz que el historial se adapte mejor para que… el usuario sepa que allí hay más cosas») | Lista completa en el panel (secciones 11.1 y anexo de la fila 498): tocar busca, ✕, ↖ y «Borrar todo» | Vuelven como UNA fila de chips desplazable entre la barra y Explorar / Sugerencias / Álbum (icono de historial + texto en una línea, la más reciente primero; el último chip se corta en el borde: hay más). Solo con el historial sin pausar y con algo dentro; también sin conexión. Tocar = buscar; pulsación larga = «Quitar del historial» o «Borrar todo» (con la confirmación de Privacidad). El ↖ de cada fila no está en el chip: al escribir sigue en las 3 del historial que empiezan igual |

**Deja de verse con el campo vacío** (decisión S1: el panel solo con texto, en las tres fuentes):
- ~~la lista **completa** del «Historial de búsquedas»~~ — vuelve como fila de chips (fila de la tabla de arriba). Al escribir siguen
  saliendo las 3 búsquedas más recientes que empiezan igual, con su ✕, su ↖ y «Borrar todo»; el historial entero se sigue borrando
  en Ajustes ▸ Privacidad;
- la pista sin conexión «Busca entre lo que suena sin conexión» con sus cifras (canciones · álbumes · listas). Al escribir se
  busca igual, solo entre lo que suena sin conexión.

## Anexo 2026-12-06 (S7): Buscar enseña resultados mientras se escribe — orden del dueño (lo que cambia de sitio, abajo)

Dueño (2026-12-06): «Búsqueda: mientras escribo debe comportarse como la búsqueda de la app Levyra-deepsound» (fila 977).
Teléfono y tableta, fuente «En línea» (`ui/newui/AuraLiveSearch.kt`, `AuraLiveSearchResults`); la TV, la fuente «Biblioteca», el
modo sin conexión y un enlace pegado (panel de la sección 11.1, `AuraOnlineSearchSuggestions`) no cambian. La pantalla de
resultados (sección 11.2, Enter) tampoco.

| Qué | Antes (panel de la sección 11.1) | Ahora |
|---|---|---|
| Historial (3 que empiezan igual) | Arriba, con ✕, ↖ y «Borrar todo» | Igual, arriba de los resultados en «Todo» |
| Sugerencias de YouTube | Una fila por sugerencia bajo «Sugerencias», con su portada y ↖ | Fila de chips ENCIMA de todo (máx. 6): las palabras que faltan en negrita, la portada cuando se conoce, ↖ en el chip (y pulsación larga) = copiar al campo; tocar = buscar |
| Resultados | Solo «Mejor resultado» (lo que trae la llamada de sugerencias); el resto tras Enter | Desde 2 letras, sin Enter: primero los de las sugerencias (provisionales) y enseguida la búsqueda completa |
| Chips de tipo | Solo en la pantalla de resultados | También aquí: «Todo» siempre y solo los tipos que tienen resultados (Canciones, Artistas, Álbumes, Comunidad, Destacadas, Vídeos); el chip elegido carga su lista paginada aquí mismo |
| «Todo» | — | Tarjeta RESULTADO PRINCIPAL (artista: foto, nombre, «Aleatorio», «Mix» y 3 canciones; canción, vídeo, álbum o lista: portada grande y «Reproducir»), «De tu biblioteca» (hasta 6), Artistas, Álbumes, Listas, Canciones, Vídeos |
| Mientras carga | Se veía el estado anterior sin aviso | Lo anterior se queda con un indicador pequeño junto a los chips; el esqueleto solo si no hay nada; si falla, lo de la búsqueda anterior se quita y sale «Reintentar» (también en un chip de tipo) |
| Tocar un resultado | Canción: radio de esa canción y se cerraba el panel; resto: se abría y se cerraba el panel | Igual que en la pantalla de resultados (la canción suena con su cola de YouTube; álbum, artista y lista se abren); el teclado se oculta y el panel sigue al volver |
| Pulsación larga / ⋯ | Menú del elemento | Igual (los menús de la pantalla de resultados; en la biblioteca, el de la canción) |
| Pantalla ancha | Lista + detalle | Igual: chips arriba, lista y detalle al lado |
| Enter, un chip o una fila del historial | Buscar (historial + pantalla de resultados) | Igual |
| Micrófono, ✕ del campo, Atrás, fuente biblioteca/en línea | Igual | Igual (Atrás y ✕ como en el anexo S1) |

**Cambia de sitio o deja de verse en este panel** (sigue en la pantalla de resultados, con Enter o tocando un chip):
- el chip **Podcasts** (no hay episodios en el resumen) y las **cuadrículas** de Álbumes, Artistas, Listas y Vídeos (aquí van en
  filas);
- las sugerencias **más allá de 6** y las que repiten un nombre que ya está en los resultados o en el historial;
- la cabecera «Sugerencias» y la cabecera «Mejor resultado» (la tarjeta del resultado principal ocupa su lugar);
- tocar una canción ya no empieza la «radio automática» de esa canción ni cierra el panel: suena como desde la pantalla de
  resultados.
## Anexo 2026-12-06 (S2): la «E» de explícito, en recuadro y al inicio del título — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Las canciones explícita tiene que salirme como ese estilo que te mandé el indicador. Tiene que salir al
inicio» (captura de Apple Music). Fila 978. La «E» es siempre el mismo recuadro gris redondeado, delante del título y centrado
en su primera línea; un título largo sigue terminando en «…» y un título no explícito no se sangra. TalkBack sigue diciendo
«Explícito».

| Pantalla | Qué cambia |
|---|---|
| Toda fila de canción o vídeo de la interfaz Aura (Biblioteca, Inicio, artista, Buscar y sus sugerencias, Historial, Tu año en Aura, listas, álbumes, colecciones) | La «E» pasa del final de la fila (texto tenue) o de detrás del título (listas al estilo Apple) al recuadro delante del título. |
| Panel ancho (columnas título · artista · género · duración) | El recuadro, delante del título dentro de su columna. |
| Tarjetas y pósteres de álbum o canción; Buscar a lo ancho y su panel de detalle | El recuadro pasa de detrás a delante del título. |
| Novedades ▸ el estreno destacado | La «E» sale de la fila de fecha y año y va delante del título. La «E» de la esquina de las portadas sigue igual. |
| Minirreproductor | La «E» de texto delante del artista pasa a ser el recuadro delante del título. |
| Cola (Sonando, siguientes, Automix y la cola ancha) | **Nuevo:** el recuadro delante del título de las explícitas; el chip de la mezcla inteligente sigue detrás del título. |
| Modo TV ▸ filas de canciones (álbum, listas en línea y locales, biblioteca, locales, artista y su «Ver todo», historial, Tu año en Aura) | **Nuevo:** el recuadro, algo más grande, delante del título. |
| Reproductor completo, interfaz clásica, cabecera del álbum | Sin cambios. |
## Anexo 2026-12-06 (S6): portadas — «Aparece en» vuelve a su estilo; tus listas y las listas del artista con el «marco» — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «El estilo que le diste a las playlist de aparece en no me gusta esas no las toques devuelve su estilo. El
estilo que quiero que cambies es de las listas que crearé yo o que tengo creadas y el estilo donde dice listas creadas por el
artista pero solo quiero [que cambies] las que vienen de YouTube o YouTube Music … las quiero como este estilo que las genera
TIDAL» (fila 979). El «marco» es un estilo propio de Aura: el cuadrado de un color vivo (el mismo para la misma lista), la
portada de la lista dentro abajo a la izquierda, el nombre en letra muy gruesa subiendo por el borde derecho y la marca de Aura
pequeña arriba a la derecha, en negro o en blanco según el color. Solo cambia el dibujo: la imagen guardada, el color de la
pantalla, el menú y el ✎ «Cambiar portada» siguen igual. Corrige las filas «Listas del usuario … Sin cambios» y «… artista …
tarjeta de una lista de YouTube Music» del anexo anterior de la fila 961.
**Fila 1049 (2026-12-09, beta8), con el diseño nuevo:** el color del marco ya no es uno de los vivos sino uno de los tonos del
reproductor a pantalla completa (estilo TIDAL: doce tonos apagados, siempre de color, el mismo para la misma lista) y el nombre y
la marca van siempre en blanco. La TV, el coche y el interruptor apagado conservan los colores vivos.

| Pantalla | Qué cambia |
|---|---|
| Artista ▸ «Aparece en» / «Featured on» (teléfono, tableta, plegable, el panel del artista de Buscar a lo ancho y la TV, también su «Ver todo» en la TV) | Las listas vuelven a la portada de YouTube, sin la portada nueva de la fila 961; la píldora de tipo vuelve abajo a la izquierda. |
| Artista ▸ «Listas de reproducción» / «Playlists» (mismos sitios) | Las listas que vienen de YouTube o YouTube Music llevan el marco. «This Is» de Spotify y las listas de Spotify y Apple Music conservan su portada. |
| Biblioteca ▸ Listas (cuadrícula, y la vista de lista del diseño anterior; en la vista de lista del diseño nuevo, la portada propia de la lista: fila 1079), sus fijados, los accesos fijados de Inicio, Buscar (sugerencias, resultados, a lo ancho) ▸ una lista tuya (creada en Aura o en tu cuenta de YouTube) cuya portada viene de YouTube o de sus primeras canciones | El marco (por debajo de 100 dp solo el color y la portada, sin nombre ni marca). |
| Esa lista ▸ cabecera | Cabecera ancha: el marco con el nombre, que termina encima del ✎. Cabecera a sangre del teléfono: el marco sin nombre ni marca (el título va debajo), en lugar del mosaico 2×2. |
| Tu lista abierta en línea (página de YouTube de una lista de tu cuenta) | El marco, como arriba. |
| Modo TV ▸ tarjetas y accesos de Inicio, Buscar, Biblioteca y artista, y la página de esas listas | El marco, con el nombre en las tarjetas grandes y en la cabecera. |
| Una lista tuya con portada elegida con el ✎; las copias de Spotify y Apple; Me gusta, Descargado, Mi top, En caché, Exportados; listas de otras personas guardadas | Sin cambios. |
| Listas de YouTube Music (`RD…`) y listas de Aura fuera de «Aparece en» | Sin cambios: siguen con la portada nueva de la fila 961. |
## Anexo 2026-12-06 (L7): en la TV, las búsquedas recientes sin portada la buscan solas — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06, probando la 2.0.70-beta2 en su TCL): «En el historial de búsqueda en modo TV no se ven las miniaturas de lo
que busqué». La fila 954 solo guardaba la portada al llegar los resultados de esa búsqueda en la TV; las búsquedas guardadas
antes (o en el móvil, sin conexión o cuyos resultados no llegaron) se quedaban con el icono de historial (fila 981).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ Buscar ▸ «Búsquedas recientes» | Al abrir Buscar con conexión, las primeras 8 tarjetas que siguen sin portada la buscan solas, una tras otra (la del primer resultado que recomiendan las sugerencias de esa búsqueda) y la muestran en cuanto llega. Cada tarjeta se intenta una sola vez mientras la app sigue abierta; la que no encuentra ninguna se queda con el icono de historial, como antes. Al salir de Buscar se deja de buscar. OK repite la búsqueda y la pulsación larga la borra, igual. |
| TV ▸ Buscar, con «Pausar historial de búsquedas» o sin conexión | Igual que antes: no se busca ni se guarda ninguna portada. |
| Móvil, tableta y plegable ▸ resultados de búsqueda y búsqueda rápida del reproductor | Sin cambios en pantalla (el historial sigue siendo de filas de texto con su icono). Por debajo, la búsqueda guardada conserva la portada de su resultado principal, con la misma regla que la TV. |
## Anexo 2026-12-06 (T17): en la TV, «Pedir música» es una página a pantalla completa con el estilo de la TV — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «cuando uso el apartado de pedir música no me gusta como sale allá una esquina, no se adapta lo mejor al
diseño de Spotify; los menús flotantes y ventanas flotantes en el TV siempre tienen que tener el mismo estilo de Spotify».
Solo en la forma TV. Móvil, tableta y plegable: igual que antes. Mismas funciones y mismos textos (fila 984; sustituye a la
fila «Modo TV ▸ «Pedir música» (OK)» y a la de la otra opción del anexo T9).

| Pantalla | Qué cambia |
|---|---|
| Modo TV ▸ Inicio ▸ «Pedir música» (OK) | En vez de la tarjeta gris de los menús anclada a la derecha, una página de la TV a pantalla completa, con el fondo de la TV y el baño de color de lo que suena. **Izquierda:** «Pedir música» en grande y «Describe un momento y empieza a sonar»; debajo, el campo grande (aro blanco con el foco), «Empezar» y el micrófono, «Todo / Conocido / Descubrir» como chips de la TV y las sugerencias como chips que bajan de línea (ninguna cortada; la que ya está en «Pedir de nuevo» no se repite). **Derecha:** «Buscando… · Cancelar» mientras busca, «No encontré nada…», el resultado (chips «Sonando / Otra opción», ✕ para descartarlo, las tres portadas, «N canciones», la nota de «Descubrir», «Pequeña / Grande», las canciones como filas de la TV con portada —OK pone la lista desde esa—, su ✕ al editar, «Ver las N / Ver menos», el aviso de editar, «Guardar como lista» / «Completando la lista…» / «Guardada en tu biblioteca»), y «Pedir de nuevo» (repetir, ✕, «Borrar todo»). El mando empieza en el campo y el teclado NO sale solo: sale con OK sobre el campo (o al tocarlo) y se va al salir de él o al enviar; al enviar, el mando pasa al micrófono, y también cuando el control marcado desaparece. Atrás cierra la página y el mando vuelve a la baldosa del Inicio. |
| Modo TV ▸ «Pedir música» ▸ otra opción | Con la chip «Otra opción» (OK): hasta 8 canciones como filas de la TV, «+N más», «Escuchar esta opción» y «Guardar como lista» / «Guardada»; «Sonando» vuelve a la primera. Se sigue pidiendo solo al mostrarla. |
| Modo TV ▸ «Pedir música» ▸ micrófono | El dictado y el permiso del micrófono salen como ventanas aparte encima de la página, con la tarjeta gris plana de los menús de la TV (sin cristal). |
| Móvil, tableta, plegable | Sin cambios. |

## Anexo 2026-12-06 (T18): en la TV, las ventanas que se abren desde una página de la TV tienen el estilo de sus menús — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «los menús flotantes y ventanas flotantes en el TV siempre tienen que tener el mismo estilo de Spotify, porque
puse algo aleatorio y la ventana que me salió no me salió en ese estilo». Solo en la forma TV y fuera de Ajustes. Móvil, tableta y
plegable: igual que antes. Mismas opciones y mismos textos (fila 985).

| Dónde | Qué cambia |
|---|---|
| Modo TV ▸ una lista, un álbum, una lista en línea, las listas automáticas o el reproductor ▸ «Aleatorio» (con canciones ya oídas en la vuelta) | La pregunta «Continuar / Empezar de nuevo» sale en la tarjeta gris plana de los menús de la TV (sin cristal), con el anillo del mando en sus botones y el foco ya en «Continuar», que en la TV va primero. |
| Modo TV ▸ cualquier ventana, lista o hoja que se abra desde una página de la TV o desde el reproductor (no desde un menú) | La misma tarjeta gris de las que se abren desde un menú de la TV (fila 959); el mando cae en su primer control. Ejemplos: Artista ▸ canciones ▸ descargar, historial de reconocimiento ▸ borrar (con el anillo en «Cancelar» / «Eliminar»). |
| Modo TV ▸ «Gestionar» de una lista tuya ▸ pulsación larga de «Aleatorio» | El menú con «Mezcla inteligente» y su descripción es el panel gris de la derecha de los menús de la TV, en lugar del desplegable de cristal. Después, la pregunta «Continuar / Empezar de nuevo» (también con «Aleatorio» y con el círculo de «Mezcla inteligente») sale en la tarjeta gris de la TV con el foco en «Continuar». |
| Móvil, tableta, plegable, Ajustes en la TV | Sin cambios. |

## Anexo 2026-12-06 (SM): «Mezcla inteligente» con icono propio y un aviso al empezar — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «a la hora de activarse que avise de qué hace, para que el usuario sepa que no es lo mismo, y dale un icono
diferente en vez de todo el nombre para que quede mejor en el diseño». Móvil, tableta, plegable y TV (fila 986).

| Dónde | Qué cambia |
|---|---|
| Lista propia (Aura) ▸ cabecera | La fila a todo lo ancho «Mezcla inteligente» deja su sitio a un círculo con un icono nuevo (flechas de aleatorio con una chispa) en la fila de círculos, entre «Descargar» y «Más». Pulsación larga: muestra su nombre. Mientras se prepara, el giro va en el círculo. La pulsación larga de «Aleatorio» sigue abriendo el menú (en la TV, el panel de la derecha, fila 985). |
| Al empezar una mezcla | Aviso: «Mezcla inteligente: tu lista en aleatorio con canciones nuevas que encajan con ella. Las sugerencias van marcadas en la cola.» Sin sugerencias o con muy pocas canciones por escuchar, siguen saliendo los avisos de siempre en su lugar. |

## Anexo 2026-12-06 (T20): en la TV, la portada animada de fondo del reproductor respeta «Ahorro de datos» — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «las canciones en modo TV, si tienen portada animada, ponlas de fondo así como cuando pones un vídeo, o
adáptalas tú». El fondo animado ya existía desde la 2.0.70-beta2 (fila 940, anexo 2026-12-05); solo en la forma TV (fila 987).

| Pantalla | Qué cambia |
|---|---|
| TV ▸ reproductor, con «Ahorro de datos» encendido | No se busca ni se reproduce la portada animada de fondo: la foto del artista como sin Canvas (la regla de la portada animada de la página del álbum). Con «Ahorro de datos» apagado, igual que en la 2.0.70-beta2. |
| Móvil, tableta, plegable, Ajustes en la TV | Sin cambios. |

## Anexo 2026-12-06 (NPA): «Anterior» vuelve a la canción que sonaba antes de una cola nueva — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «en cualquier lado de donde yo esté reproduciendo me permita volver a la canción anterior» («Las dos cosas»).
Ningún botón, texto ni ajuste nuevo (fila 988).

| Dónde | Qué cambia |
|---|---|
| Reproductor, letra, TV, notificación, widget, auriculares, Android Auto, ventana PiP, otro aparato que controla este | En la primera canción de una cola nueva (puesta desde Buscar, Inicio, una radio, un mix…), «Anterior» en los primeros 3 s vuelve a la canción que sonaba antes; pasados 3 s el primer toque sigue reiniciando la canción. «Siguiente» vuelve a la que dejó. |
| Mini reproductor (botón y deslizar), deslizar la portada, modo ambiente | Lo mismo, sin la regla de 3 s (como antes, siempre van a la canción anterior). |
| Modo remoto, sala de Escuchar juntos, Cast | Sin cambios. |

## Anexo 2026-12-06 (E2): «Tu biblioteca» de la página del artista, solo con «Me gusta» — orden del dueño (se quita una balda de YouTube)

Dueño (2026-12-06), tras probar la 2.0.70-beta3: «El apartado que dice "Tu biblioteca" (página del artista) solo se tiene que
rellenar si le he dado me gusta a las canciones de ese artista; de lo contrario no tiene que haber nada allí» (fila 965).

| Dónde | Qué cambia |
|---|---|
| Artista (móvil, tableta, plegable) ▸ «Tu biblioteca» y su «Ver todo» | Solo las canciones del artista con «Me gusta». Los MP3 exportados ya no entran (siguen en Biblioteca ▸ Exportado). Sin ningún «Me gusta», no sale la sección. |
| Artista (móvil, tableta, plegable y TV) ▸ balda «De tu biblioteca» de YouTube Music | **Se quita siempre** (antes solo se quitaba mientras salía «Tu biblioteca» de Aura, y en la TV no se quitaba nunca): mostraba la biblioteca de la cuenta, no los «Me gusta». Lo que listaba sigue en Biblioteca. |
| TV ▸ artista ▸ botón «Tu biblioteca» y su página | El botón solo sale si hay canciones del artista con «Me gusta»; la página lista solo esas. |
| Vista local / sin conexión del artista («Canciones»), menú del artista, reproducir de la TV sin página | Sin cambios. |

## Anexo 2026-12-06 (E3): «Reproduciendo desde» abre la lista de la que salió la cola — orden del dueño

Dueño (2026-12-06): «En la exploración, si estoy en una lista mía o no, desde el reproductor me permita volver a esa lista».
Amplía la fila 671: el chip «Ir a la lista» queda igual (fila 995).

| Dónde | Qué cambia |
|---|---|
| Reproductor Aura ▸ cabecera | Con una cola que salió de una lista (tuya o no), la línea bajo la insignia de calidad muestra el **nombre de esa lista** y al tocarla la abre. Antes mostraba primero el **álbum** de la canción: con la cola de una lista, el nombre del álbum ya no sale en esa línea (sigue en «Ver álbum»). Sin lista de origen (radio, búsqueda, mezcla, «Pedir música», una lista borrada, una cola tomada de otro aparato), la línea es la de antes y no se toca. La línea conserva su tamaño de la 2.0.70-beta3 con o sin puerta (sin margen nuevo). Tras cerrar la cola deslizando el reproductor, o con un chip de reproducción automática elegido, la línea vuelve a ser la de antes. |
| TV ▸ chip de arriba con el reproductor abierto | Sigue cerrando el reproductor y, si la cola salió de una lista, la abre (mismas reglas que el teléfono). «Atrás» del mando cierra el reproductor sin navegar, como antes (`TvNowPlaying.kt`, `BackHandler { state.collapseSoft() }`). |
| Mini reproductor, Escuchar juntos, control de otro aparato | Sin cambios. |

## Anexo 2026-12-06 (E1): «N oyentes mensuales» bajo el nombre de cada artista — orden del dueño (se quita un texto, por su orden)

Dueño (2026-12-06): «Siempre abajo de los nombres de los artistas quiero saber sus oyentes mensuales»; sin dato en YouTube, «busca
los de Spotify o los de Apple, y si en ninguno de esos se encuentra, pues allí no pongas nada» (fila 997).

| Dónde | Qué cambia |
|---|---|
| Tarjetas de artista: Inicio (estantes y «Volver a escuchar»), página del artista («A los fans también…» y su «Ver todo»), «Relacionado», Buscar (resultados, mejor resultado, sugerencias, panel ancho), búsqueda del reproductor, pantallas clásicas, tarjetas de artista de la TV | Una línea gris bajo el nombre: «489 M oyentes mensuales» (de YouTube Music; si no tiene, de Spotify). Sin dato: sin línea. Con «Ver oyentes mensuales» apagado: sin línea. |
| Página del artista ▸ «A los fans también podría gustarles» (fila 974) | **Se quita** el texto de YouTube tal cual («1,2 M de suscriptores»): por orden del dueño, bajo el nombre solo van oyentes mensuales, nunca suscriptores. |
| Artista ▸ cabecera (móvil), panel «Acerca del artista» del reproductor | La pastilla «N Mensuales» pasa a decir «N oyentes mensuales» (y el número ya no pierde la «M» en español). La pastilla «N oyentes mensuales en Spotify» sigue igual. |
| Buscar ▸ panel ancho de un artista (tableta, plegable) | Bajo el nombre, la misma línea que su tarjeta («N oyentes mensuales», de YouTube o de Spotify; respeta «Ver oyentes mensuales»). **Se quita** «N Suscriptores», que salía cuando no había oyentes: bajo el nombre solo van oyentes. |
| TV ▸ panel «Información» | Los oyentes respetan «Ver oyentes mensuales». |
| TV ▸ cabecera del artista y panel «Información» | El número bajo el nombre dice qué es: «N oyentes mensuales» (con «Ver oyentes mensuales» encendido) o «N Suscriptores». |
| Biblioteca (filas de artistas con su número de canciones) | Sin cambios. |

## Anexo 2026-12-06 (NE5): lista «Radar de novedades» en Novedades — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «En Novedades quiero que allí mismo me haga una playlist que sea el Radar de novedades estilo Spotify… que se
reemplace cada semana con nuevo contenido no repetido de los estrenos». Solo en Novedades: no sale en Biblioteca, Inicio ni la búsqueda
local (fila 998).

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| Tarjeta **«Radar de novedades · Nueva cada viernes»** (portada generada de Aura) → abre la lista (`UI.NOV.RADAR_LIST_OPEN`); ▶ «Reproducir todo» (`UI.NOV.RADAR_LIST_PLAY`) | Novedades (móvil), encima del estreno grande | `ui/newui/AuraNovedadesScreen.kt` | navegación + acción primaria | solo cuando la lista existe y tiene canciones, y sin filtro de tipo |
| Estante **«Radar de novedades»** con su tarjeta → abre la lista (`UI.TV.NOV_RADAR_LIST_OPEN`); ▶ del título (`UI.TV.NOV_RADAR_LIST_PLAY`) | Novedades (TV), tras «Reproducir / Actualizar» | `ui/tv/TvNovedadesScreen.kt` | navegación + acción primaria | solo cuando la lista existe y tiene canciones |

## Anexo 2026-12-06 (E4): «Descubrimiento semanal» y «Recomendado para ti (IA)» fijadas en Inicio, nada en Biblioteca — orden del dueño (se quitan dos estantes y su lugar en Biblioteca, a propósito)

Dueño (2026-12-06): «El Descubrimiento semanal y Recomendados por IA lo quiero pineado en el Inicio, solo allí; no quiero que se
repita en otro lado». Preguntado, eligió: «Fijadas en Inicio, nada en Biblioteca» (fila 1001, que sustituye a la 955 para estas dos
listas). Nada se pierde: las dos listas se abren y se reproducen desde su acceso fijado de Inicio, como cualquier lista fijada.

| Pantalla | Qué cambia |
|---|---|
| Inicio (teléfono, tableta, plegable) ▸ Acceso rápido | «Descubrimiento semanal» y luego «Recomendado para ti (IA)» salen como las PRIMERAS listas fijadas (baldosa con su portada, toque = abre la lista, pulsación larga = su menú con «Quitar del inicio»). Se fijan solas una vez, cuando la lista existe; si se quitan, no vuelven mientras su interruptor siga encendido; apagarlo y volver a encenderlo las fija otra vez. Cada una solo con su interruptor encendido (Ajustes ▸ Contenido ▸ «Descubrimiento semanal», Ajustes ▸ IA ▸ «Recomendado para ti (IA)») y con canciones. Con «Mostrar accesos fijados» apagado, las demás fijadas se ocultan pero estas dos siguen (ocupan el lugar de sus estantes, que ese interruptor nunca ocultaba). |
| Inicio ▸ estante «Recomendado para ti (IA)» (filas con «Actualizado: …» y «Reproducir todo») y estante «Descubrimiento semanal» (cabecera «Nueva cada lunes» + tarjetas) | **Quitados** (también del «Orden aleatorio»). Sustituidos por los accesos fijados de arriba. El carrusel «Para ti» sigue usando las canciones de la lista de la IA como último recurso antes de lo reciente, como antes. |
| TV ▸ Inicio | Igual: las dos listas son las primeras fijadas tras Me gusta, Descargado, Mi top y Aleatorio; sus estantes «Recomendado para ti (IA)» y «Descubrimiento semanal» con «Ver todo» se quitan. |
| Biblioteca ▸ Listas (teléfono) y TV ▸ Tu biblioteca (Todo, Listas) | Ya no salen estas dos listas. |
| Widget de listas (pantalla de inicio de Android) y listas de Android Auto | Ya no salen estas dos listas (antes salían entre las listas locales). |
| Biblioteca ▸ Fijados | Cualquier fijado de estas dos listas (el que puso la fila 955 o uno hecho a mano) se quita al arrancar la app, con el interruptor encendido o apagado. |
| Menú de estas dos listas | Sin «Anclar en Biblioteca». «Fijar playlist al inicio» / «Quitar del inicio» sigue. |
| Ajustes ▸ Contenido ▸ «Descubrimiento semanal» | Descripción: «Una lista fijada en Inicio con unas 30 canciones…» (antes «en Inicio y en tu Biblioteca»). |

## Anexo 2026-12-06 (E8): todas las listas de YouTube Music, de Aura, las tuyas, las guardadas y «Aparece en» con el «marco», también dentro de la lista — orden del dueño (no se quitó ni se ocultó nada)

Dueño (2026-12-06): «Todos los estilos de las listas que yo cree más las que crea YouTube Music las quiero con los marcos que te
pedí; ¿por qué no todas salen así?» y «Cuando entre dentro de las playlist quiero que siempre mantenga el mismo diseño con
marcos»; preguntado: «Aparece en» → «Con marco también»; también «Las que crea Aura» y «Guardadas de otras personas» (fila
1002). El marco es el del anexo S6 (fila 979). Corrige del anexo S6 las filas «Aparece en … vuelven a la portada de YouTube»,
«Cabecera a sangre del teléfono: el marco sin nombre ni marca», «listas de otras personas guardadas … Sin cambios» y «Listas de
YouTube Music (`RD…`) y listas de Aura … siguen con la portada nueva de la fila 961»; la portada en degradado de la fila 961 ya
no se dibuja en ninguna pantalla (la sustituye el marco, que lleva la marca de Aura en todas). Solo cambia el dibujo.

| Pantalla | Qué cambia |
|---|---|
| Inicio, Buscar, Biblioteca (cuadrícula, lista y fijados), accesos fijados, artista, TV ▸ listas de YouTube Music (mixes, radios y editoriales `RD…`, y las `PL…` que publica su propio canal) | El marco, en lugar de la portada en degradado (o de la miniatura de YouTube, en las `PL…`). |
| Mismos sitios ▸ listas de Aura («Pedir música», «Tu año en Aura», el generador de IA y sus dos listas automáticas de recomendaciones) | El marco, con la marca de Aura arriba a la derecha (ya no la palabra «AURA» arriba a la izquierda). |
| Mismos sitios ▸ tus listas y las listas de otras personas que guardaste | El marco, también en Inicio y Buscar (antes solo en Biblioteca y en su página): se reconocen por su entrada guardada en Biblioteca. |
| Artista ▸ «Aparece en» / «Featured on» (teléfono, tableta, plegable, panel de Buscar a lo ancho, TV y su «Ver todo» en la TV y en el teléfono) | El marco (antes la portada de YouTube). «This Is» de Spotify y las listas de Spotify y Apple Music conservan su portada. Los «Ver todo» del artista en el teléfono siguen la misma regla que la página y la TV; álbumes, EP y sencillos conservan su portada (fila 973). |
| Portadas pequeñas (filas de Biblioteca y Buscar, tarjetas por debajo de 100 dp) | El color, la portada y la marca de Aura; el nombre solo desde 100 dp (va escrito al lado). Antes, sin la marca. |
| Dentro de la lista, teléfono (lista en línea y lista de Biblioteca) | El marco entero, con el nombre y la marca (y el ✎ si la lista es tuya), como una tarjeta cuadrada centrada bajo la barra superior, del tamaño de la cabecera ancha (o del ancho del panel si es más estrecho); el título y los botones siguen debajo. Las listas sin marco conservan la portada de lado a lado. **Desde la fila 1044 (2026-12-09), con el diseño nuevo:** el marco entero de lado a lado, como la portada grande de la página de las listas de Spotify, sin desvanecer: su color sube bajo la barra de arriba y se funde con la página por debajo del marco (con el ✎ si es tuya, siempre visible); la tarjeta centrada queda para el diseño anterior. **Desde la fila 1049 (beta8), con el diseño nuevo:** sin marco — la portada grande de lado a lado (desenfoque abajo, fundida con la página) con la portada propia de la lista (o el mosaico de sus canciones), sin nombre vertical ni marca, con el ✎ si es tuya; el marco se sigue viendo en las tarjetas y miniaturas (Biblioteca, Inicio, Buscar…). |
| Cabecera ancha, TV | Sin cambios (ya mostraban el marco entero). **Desde la fila 1049 (beta8), con el diseño nuevo, la cabecera ancha (teléfono en horizontal, plegable abierto, tableta) tampoco lleva el marco:** la portada de la lista o el mosaico de sus canciones, con el ✎ si es tuya. Diseño anterior y TV, igual. |
| Copias de listas de otro servicio creadas por el asistente de Migración desde esta versión | Sin marco: conservan su portada (las creadas antes, y en otro aparato o tras restaurar una copia de seguridad, siguen con el marco). Las listas tuyas que traes de vuelta (migración selectiva, archivo `.jrpl`) llevan el marco como las demás tuyas. |
| Inicio ▸ «De la comunidad» ▸ una lista que guardaste | El marco con la portada de la lista, en lugar del mosaico de sus 4 primeras canciones (las no guardadas, igual que antes). |
| Una lista con portada elegida con el ✎; las copias de Spotify; Me gusta, Descargado, Mi top, En caché, Exportados; listas de otras personas sin guardar | Sin cambios. |

### Anexo 2026-12-07 — «Guardar» las listas de Spotify y Apple Music (fila 1006)

| Elemento | Dónde | Archivo | Tipo | Notas |
|---|---|---|---|---|
| **«Guardar» / «Guardada»** (corazón) en la página de una lista de Spotify o Apple Music, antes de Descargar · Buscar · Más | Lista de otra plataforma (móvil y TV) | `AuraExternalListScreen.kt` · `TvArtistItemsScreen.kt` · `utils/SavedExternalLists.kt` | botón | solo listas (no un álbum de Spotify/Apple) y cuando la lista ya tiene nombre. Guarda un acceso (nombre, portada propia y de dónde sale), no copia canciones; se quita con el mismo botón |
| **Artista del disco** (nombre que se toca, bajo el título) y **canciones ya escuchadas** atenuadas con su marca | Disco de Apple Music o Spotify (Novedades ▸ «Lanzamientos por género», Inicio): el artista en móvil y TV; la marca de escuchado solo en el móvil (las filas de la TV no la tienen en ninguna lista) | `AuraExternalListScreen.kt` · `TvArtistItemsScreen.kt` | navegación | frecuente | nuevo (dueño 2026-12-08) |
| **Listas de Spotify y Apple Music guardadas** en Biblioteca ▸ Listas, después de las listas propias, con «Spotify» / «Apple Music» debajo | Biblioteca ▸ Listas (móvil) · Biblioteca de la TV («Todo» y «Listas») | `AuraLibraryTabs.kt` · `TvLibraryScreen.kt` | tarjeta | mantenerla: su menú (ver el anexo 2026-12-08 de abajo; antes, «Quitar de la biblioteca» / «Cancelar»). Al tocarla se abre su página y la lista se vuelve a leer de su plataforma (siempre al día); el buscador de la pestaña también las filtra; sin conexión no salen (necesitan internet). Portada original, sin marco |

### Anexo 2026-12-08 — fijar las listas de Spotify y Apple Music (orden del dueño: «Las listas importadas de otras plataformas también quiero que se puedan pinear», dónde: «Las dos»)

| Elemento | Dónde | Archivo | Tipo | Notas |
|---|---|---|---|---|
| **Menú de una lista de Spotify o Apple Music guardada** (cabecera con portada, nombre y «Spotify» / «Apple Music»): **«Fijar playlist al inicio» / «Quitar del inicio»**, **«Anclar en Biblioteca» / «Quitar de Biblioteca»** y, mientras está guardada, **«Quitar de la biblioteca»** | Biblioteca ▸ Listas (mantener la tarjeta), Biblioteca ▸ Fijados (mantener o ⋯), Inicio ▸ accesos fijados (mantener); en la TV, «Tu biblioteca» y los fijados de Inicio | `ui/menu/SavedExternalListMenu.kt` · `AuraLibraryTabs.kt` · `TvLibraryScreen.kt` · `AuraHomeScreen.kt` · `ui/tv/TvTiles.kt` | menú | sustituye al diálogo «Quitar de la biblioteca» / «Cancelar» (nada se pierde: la acción sigue en el menú). Quitarla de la biblioteca no quita sus fijados (como las demás listas) |
| **La lista fijada en Biblioteca ▸ Fijados** («Playlist · Fuente: Spotify» / «Playlist · Fuente: Apple Music», nombre entero, filtro «Listas») y **en los accesos fijados de Inicio** (móvil y TV) | Biblioteca ▸ Fijados · Inicio | `AuraLibraryPins.kt` · `HomeViewModel.kt` | tarjeta | al tocarla abre la misma página que desde Biblioteca ▸ Listas (se vuelve a leer de su plataforma); portada original, sin marco. En Biblioteca ▸ Listas, la tarjeta de una lista anclada lleva el pin. No sale en el widget de listas (solo muestra las listas de YouTube y las tuyas) |

### Anexo 2026-12-08 — diseño nuevo del reproductor e Inicio (fila 1018; orden del dueño: «quiero este diseño sí o sí … y que en apariencia me permita volver al diseño anterior»; «para el modo tv no lo cambies, todo lo que no tiene la nueva interfaz ponlo en el menú de los tres puntos») — no se quitó nada: lo que sale de la pantalla está en el menú ⋯

Interruptor: Ajustes ▸ Apariencia ▸ Reproductor ▸ **«Diseño nuevo (estilo Tidal)»** (hasta el 2026-12-09, «Nuevo diseño del reproductor y de Inicio») (`AuraNewDesignKey`, encendido por defecto; oculto en TV y coche). **Apagado = exactamente el reproductor y el Inicio de antes.** La TV y el coche no cambian. El reproductor nuevo solo se dibuja en el teléfono en vertical (`newDesignPortrait`, `AuraPlayer.kt:889`): la tableta (también en vertical) y el plegable abierto, el reproductor en pantalla dividida (conserva su flecha para minimizar), el vídeo a pantalla completa y el canvas a pantalla completa siguen como antes. **Con la letra abierta se mantiene el diseño nuevo**: la cabecera cambia la foto del artista por «Cerrar letra» (flecha hacia abajo) y añade, a la derecha, «Letra a pantalla completa» y el menú de la letra; Menú ⋯ ▸ «Letra» también la cierra. Solo la letra a pantalla completa vuelve a la disposición anterior (`newDesignPlayer`, `:891`).

**Reproductor (teléfono en vertical): dónde quedó cada elemento**

| Elemento (diseño anterior) | Dónde está en el diseño nuevo | Archivo |
|---|---|---|
| — (nuevo) **Foto redonda del artista** | Cabecera, a la izquierda; al tocarla abre el artista (desde la fila 1019, con varios artistas: fotos apiladas que se despliegan, ver abajo) | `AuraPlayer.kt:2605` `newDesignHeader` |
| **Salida de audio** (desde la fila 1047 siempre el altavoz, también con auriculares Bluetooth; la salida en uso se ve marcada en su hoja; abría «Dispositivos de audio») | Cabecera, en la esquina derecha, en su círculo (antes en la barra de la cola); desde la fila 1019 su hoja lleva también «Ecualizador», «Sonido» y «Mis dispositivos» | `AuraPlayer.kt` `newDesignHeader` · `AudioDeviceBottomSheet.kt` (`isActive`) |
| **Cast** | Desde la fila 1035 (2026-12-09, «quítalo del reproductor, que quede en el menú de los tres puntos»): Menú ⋯ ▸ bloque de reproducción ▸ «Transmitir con Google Cast» (justo después de «Vídeo / Música»; icono turquesa mientras transmite), que abre el mismo selector de dispositivos que el botón, con su permiso de red local; solo en la compilación `gms` y con «Google Cast» encendido. La línea «Transmitiendo a …» del menú sigue. Antes (fila 1019): en su círculo a la izquierda de la salida de audio. Diseño anterior, TV, ventana ancha y vídeo a pantalla completa conservan el botón de siempre | `AuraPlayer.kt` (`openCastPicker`, `newDesignMenuExtras`) · `gms/.../CastButton.kt` (`rememberCastPickerOpener`) |
| Flecha de minimizar | Menú ⋯ ▸ «Minimizar» (y el gesto de bajar, sin cambios) | `AuraPlayer.kt:2666` `newDesignMenuExtras` |
| Pantalla dividida / completa (solo en ventanas anchas) | Menú ⋯ (en el panel dividido sigue el diseño anterior, con su botón) | ídem |
| Línea «De: …» / lista de origen / Escucha compartida | Fila de abajo: «Reproduciendo desde» + la lista (al tocar abre la lista, las mismas reglas); Escucha compartida en violeta | `AuraPlayer.kt:2819` `newDesignBar` |
| Chip «Sonando en <dispositivo>» (Continuar aquí) | Fila de abajo, en lugar de «Reproduciendo desde» | ídem |
| Insignia de calidad y su detalle | Etiqueta central entre los tiempos de la barra, al estilo de Tidal (desde 2026-12-09, fila 1020): texto pequeño en mayúsculas, del color de los tiempos, en una línea, con **todo** lo que Aura ya decía del audio que suena — la insignia (MAX / CD), el códec, los bits, los kHz y los kbps de «Información de la canción» —, solo lo que se sabe (p. ej. «MAX · FLAC · 24 BIT · 96 KHZ»); al tocar (toda la franja entre la barra y los botones), el mismo detalle debajo y la portada encoge para dejarle sitio. Siempre visible en el diseño nuevo; «Mostrar códec en el reproductor» solo afecta al diseño anterior (su descripción lo dice) | `AuraPlayer.kt` `controlsContent` · `auraStreamQualityLabel` |
| «Fundido» (crossfade) y EQ / V. SEGURO | Etiqueta central (crossfade primero; EQ / V. SEGURO cuando no hay etiqueta de calidad, y siempre en el detalle) | ídem |
| Temporizador de apagado y chip «Sin conexión» | Menú ⋯, debajo del volumen | `AuraPlayerMenu.kt` |
| Corazón (Me gusta) | **♥** (Me gusta, lleno cuando ya gusta) y, después, **«+»**, que desde 2026-12-09 (fila 1020) abre **«Añadir a playlist»** (la misma acción que su fila del menú ⋯, que sigue allí). Desde 2026-12-09 (fila 1035) van **al final de la línea del artista**, centrados en ella, y el título usa todo el ancho; los artistas se cortan antes del ♥. Mismos tamaños y colores; su zona de toque mide 48 dp de ancho y de alto solo la franja de la línea (hasta el título y hasta la barra de progreso, sin pisarlos). Sin artistas, siguen a la derecha del título | `controlsContent` |
| — (nuevo 2026-12-09) **«E» de explícita** | Justo después del título, cuadrado blanco con la «E» oscura, solo en canciones explícitas (el título se recorta antes que ella) | `controlsContent` · `AuraTrackColumns.kt` `AuraExplicitBadge` |
| Chips de artista / álbum / suscribirse | Menú ⋯ (sus filas de siempre, que en el reproductor anterior se ocultaban por estar en la pantalla) | `AuraPlayerMenu.kt` (`artistChipsOnPlayer`) |
| Vídeo / Canción (también con el vídeo sonando: la fila dice «Canción») | Menú ⋯ ▸ bloque de reproducción (mismas reglas que el chip; la fila «Vídeo» propia del menú no se repite) | `newDesignMenuExtras` |
| Letra · Buscar · Comentarios (si están activados) | Menú ⋯ ▸ bloque de reproducción («Letra» abre y cierra; con la letra abierta, sus controles —cerrar, pantalla completa, menú de la letra— están en la cabecera) | ídem · `AuraPlayer.kt:2611` |
| «Mis dispositivos» | Menú ⋯ ▸ bloque de reproducción (si hay un aparato emparejado) | `AuraPlayerMenu.kt` |
| Mezcla inteligente (añadir / quitar) · No me gusta · Añadir a playlist · Descargar / Descargada · Ir a la lista | Menú ⋯ ▸ bloque de la canción, antes de «Fijas» (Descargar con las reglas y el mismo estado de la fila rápida: «Descargando» con porcentaje y anillo de progreso, icono turquesa si está en cola, «Descargada» al terminar; no sale en canciones del teléfono) | `newDesignMenuExtras` |
| Compartir | Fila de abajo (no en canciones de la nube, fila 893) | `newDesignBar` |
| Cola | Fila de abajo, a la izquierda (abre la cola como antes) | `newDesignBar` · `AuraQueue.kt` (`newDesignBar`) |
| Más (⋯) | Fila de abajo, a la derecha: el menú del reproductor con los dos bloques nuevos arriba | `AuraPlayer.kt:2793` `openPlayerMenuFromPlayer` |
| Portada | Cuadrada, con los márgenes de 24 dp de Tidal, su sombra medida (desde 2026-12-09) y la misma versión que el diseño anterior (1200 px en móvil, 2048 en plegable o pantallas mayores; Ahorro de datos y Modo ligero conservan las suyas; no cambia al girar); encoge si una letra grande o el detalle de calidad necesitan sitio, esquinas apenas redondeadas, también con «Inspirado en Apple Music» activado (en el diseño nuevo esa opción no cambia la portada; con el interruptor apagado, sí, como antes) | `ui/player/Thumbnail.kt` (`tidalCover`) ← `AuraPlayer.kt` |
| Vídeo en lugar de la portada (con su chip de calidad y pantalla completa) | Desde 2026-12-09 (fila 1020): recuadro 16:9 del 85,3 % del ancho, centrado donde va la portada, con sus esquinas y su sombra; en una ventana ancha (plegable abierto), del 74,7 % y justo debajo de la cabecera. Calidad y pantalla completa siguen dentro del recuadro | `AuraPlayer.kt` (`NEW_DESIGN_VIDEO_WIDTH`) |
| Barra de progreso | Desde 2026-12-09 (fila 1020), con el estilo «Predeterminado»: la de Tidal — raíl de 4 dp, lo escuchado en blanco, el resto blanco al 15 %, una píldora vertical de 8 × 16 dp con un hueco a cada lado; no dibuja la parte ya cargada (el «búfer»). Los estilos Ondulado, Squiggly y Fino se siguen respetando. Tiempos «00:08» / «05:06» | `ui/component/PlayerSlider.kt` (`tidalColors`) |
| Transporte | Desde 2026-12-09 (fila 1020): el de Tidal — play como triángulo blanco sin círculo, pausa de dos barras, anterior / siguiente macizos, aleatorio y repetir finos y atenuados, cinco huecos iguales; repetir una, el color de activado y el «siguiente» apagado siguen igual | `AuraPlayer.kt` · `AuraIcons.kt` (`Tidal*`) |
| Posición de todo | Desde 2026-12-09 (fila 1020): portada, título, barra, tiempos y transporte a la altura que tienen en Tidal, como fracción de la pantalla (en una pantalla corta el bloque sube y la portada se encoge) | `AuraPlayer.kt` `auraTidalPlayerLayout` |
| Control de volumen | Menú ⋯, arriba del todo, como siempre (no se dibuja en ninguno de los dos diseños; «Ocultar control de volumen» lo sigue quitando) | `AuraPlayerMenu.kt` (`VolumeSlider`) |
| Velocidad y tono («Avanzado») | Menú ⋯ ▸ «Reproducción» (sección desplegable), como antes | `AuraPlayerMenu.kt` (`TempoPitchDialog`) |
| Ecualizador (acceso) | Desde la fila 1019: hoja de la salida de audio (botón del altavoz) ▸ «Ecualizador» y «Sonido» (ya no en el ⋯ del diseño nuevo; el ⋯ del diseño anterior los conserva); el estado EQ / V.SEGURO, en la etiqueta central | `AuraPlayerMenu.kt` (`AuraPlayerOutputExtras`) |
| Línea de la letra bajo el título · «Best Part» | No existen en el reproductor (ni en el diseño anterior): la letra completa está en Menú ⋯ ▸ «Letra» | — |
| Título y artista | A la izquierda, título en negrita 19 sp y artista atenuado 16 sp, medidos en Tidal (2026-12-09, fila 1020; antes ~22 / ~17 sp) — estilos propios del diseño nuevo; el anterior no cambia | `AuraType.kt` `NewDesignPlayerTitle` / `NewDesignPlayerArtist` |
| Fondo | Liso, del color de la portada (solo con el estilo de fondo por defecto; los demás estilos se respetan), también en la cola abierta desde el reproductor. Desde la fila 1022 (2026-12-09) ese color es el de estilo TIDAL (`AuraFlatGround`) y es el mismo en toda la app: ver «Colores de toda la app» abajo | `AuraPlayer.kt:3801` `auraNewDesignGroundRecipe` · `AuraQueue.kt:232` `newDesignGround` · `AuraPalette.kt` `AuraPaletteSync` |

**2026-12-09 (fila 1019, orden del dueño: «idéntico a TIDAL hasta esos mínimos detalles»), solo con el diseño nuevo — no se quitó ni se ocultó nada; «Ecualizador» y «Sonido» cambian de sitio**

| Elemento | Dónde | Archivo | Notas |
|---|---|---|---|
| **«Canción \| Vídeo»** | Cabecera, arriba en el centro | `AuraNewDesignPlayerParts.kt` `AuraSongVideoSwitch` ← `AuraPlayer.kt` `newDesignHeader` | solo cuando la canción ofrece su vídeo (la misma regla que la fila «Vídeo / Música» del ⋯, que se queda); la mitad marcada es lo que suena; llama al mismo cambio de modo. Desde la fila 1035 (2026-12-09, «que solo sea íconos, no letras»), solo iconos (nota musical / cámara), con sus nombres «Canción» / «Vídeo» para TalkBack |
| **Varios artistas** | Cabecera, a la izquierda | `AuraNewDesignPlayerParts.kt` `AuraArtistBubbles` | dos fotos solapadas y un círculo «+N» con los demás; al tocar se despliegan a la derecha, una foto y su nombre por artista, y cada una abre su artista (sin id, la búsqueda); tocar fuera o Atrás las recoge. Sin foto: sus iniciales. Un solo artista: como antes. Desde la fila 1035 (2026-12-09): «Canción \| Vídeo» deja siempre 10 dp a la pila (y al altavoz) y se corre a la derecha cuando la pila es larga; con las fotos desplegadas, la píldora y el altavoz se desvanecen y solo se ven los artistas; vuelven al recogerlas |
| — (nuevo, fila 1035) **«Letra» y ⭐ sobre la portada** | Portada de la canción (no la tarjeta del vídeo), abajo a la izquierda y abajo a la derecha, en círculos oscuros translúcidos dentro de sus esquinas (con «Portada giratoria», más hacia el centro, dentro del trébol que gira); no salen con la letra abierta | `AuraNewDesignPlayerParts.kt` `AuraCoverCornerButtons` ← `AuraPlayer.kt` `artworkContent` | «Letra» abre la letra (como «Letra» del ⋯). ⭐ como el chip de los artistas: llena si los sigues a todos («Suscrito»), media si a algunos («Suscrito a N de M»), vacía si a ninguno («Suscribirme»). Un artista: sin seguir, le sigue (la misma puerta que «Suscribirme» del ⋯: Aura y la cuenta; si se encontró por nombre, pregunta «¿Suscribirte a …?»); seguido, pregunta «¿Dejar de seguir a …?» y, con sí, deja de seguirle. Varios artistas: abre el diálogo de artistas con su «Suscribirme / Suscrito» cada uno; abierto desde la ⭐, tocar un «Suscrito» también pregunta «¿Dejar de seguir a …?» (seguir sigue siendo un toque) |
| **Hoja de la salida de audio** | Botón del altavoz | `AudioDeviceBottomSheet.kt` (`extras`) · `AuraPlayerMenu.kt` `AuraPlayerOutputExtras` | las salidas de siempre, y debajo del volumen «Ecualizador», «Sonido» y, si este aparato está emparejado, los controles de «Mis dispositivos» (que también sigue en el ⋯) |
| **Círculos translúcidos** | Cola, compartir, ⋯ y altavoz (Cast, en el ⋯ desde la fila 1035) | `TidalPlayerMetrics` | 48 dp, blanco al 8 %, sin sombra; las fotos de artista llevan sombra suave |
| **Fila de abajo** | Solo el botón de la cola abre la cola (y el gesto de arrastrar); un toque junto a ⋯, compartir o el texto ya no la abre | `BottomSheet.kt` (`expandOnCollapsedTap`) · `AuraQueue.kt` | el diseño anterior sigue abriendo la cola al tocar su barra |
| **Menú ⋯: lo de más uso primero** | Menú ⋯, primer bloque | `AuraPlayerMenu.kt` | Añadir a playlist, Descargar, Ir al artista / Suscribirme / Ver álbum, Letra, Vídeo / Música y Temporizador; luego sus tiempos de un toque, el resto de reproducción y el resto de la canción. «Compartir» sigue en la fila de abajo (el menú no lo repite) |

**Inicio (teléfono y tableta)**

| Elemento | Dónde | Archivo | Notas |
|---|---|---|---|
| **«Videos musicales»** (estante de vídeos) | Inicio, después de la portada destacada | `AuraHomeScreen.kt:415` · `HomeViewModel.kt:1314` `loadMusicVideos` | solo vídeos; una búsqueda de vídeos por artista (hasta 4) al cargar Inicio, nunca al redibujar, y solo si esta pantalla dibuja el estante (`setMusicVideosShelfShown`; la TV no busca nada); no sale con «Ocultar vídeos» activado ni en TV / coche, y si se activa después desaparece al momento; sin «Reproducir todo» (cada vídeo se toca suelto; mantener abre su menú) |
| Bloques de canciones (secciones de solo canciones de YouTube Music, «Favoritos olvidados», mix diario, mix por género, top del mes y los estantes de canciones agrupados) | Páginas de **4 canciones** que se deslizan a la derecha, como «Top canciones» del artista | `AuraHomeScreen.kt:874`, `:1195`, `:1416`, `:1607`, `:2033` y `AuraHomeLocalSongPages` (`:2455`, mix por género `:1253` y top del mes `:1450`) | antes, renglones en columnas; las mismas canciones, nada se quitó |
| «Top canciones del país» (descubrimiento) | Páginas de **4 canciones** que se deslizan, como los demás bloques | `AuraDiscoveryShelves.kt:345` (`songPages`) | antes, una fila de carátulas; mismas canciones y misma acción al tocar |
| Carátulas de vídeos, canciones / álbumes y artistas | 248 dp los vídeos, 150 dp el resto | `AuraHomeScreen.kt:2153` `auraNewHomeCardWidth` | estantes de una sola fila en el diseño nuevo; en tableta, el mismo tamaño (sin el aumento de `shelfBoost`, `:2033`) |

**2026-12-09 (fila 1021, orden del dueño), también solo con el diseño nuevo — no se quitó ni se ocultó nada; solo cambian tamaños y distribución**

| Elemento | Dónde | Archivo | Notas |
|---|---|---|---|
| **Vista previa del minirreproductor con un vídeo** | Minirreproductor (cápsula), a la izquierda | `AuraShell.kt:1295` `wideVideoThumb` · `:193` `AURA_MINI_VIDEO_THUMB_WIDTH` | mientras el vídeo se dibuja ahí, **16:9** (la misma altura de 40 dp, ~71 dp de ancho) y el vídeo la llena; con música, el cuadrado de siempre. El título y el artista siguen en una línea, cortados con «…» si no caben; los botones no cambian. TV / coche y diseño anterior: igual que antes |
| **Carrusel de arriba de Inicio** («Para ti» / «Reproducido recientemente» / mix del momento) | Inicio, primera balda | `AuraHomeScreen.kt:914` (`cardHeight`) · `:2255` `AuraQuickPicksCarousel` | **misma altura que las carátulas de álbum de Inicio** (150 dp con los ajustes por defecto; sigue «Inicio enriquecido» y el tamaño de cuadrícula); cada tarjeta conserva su ancho, como un banner, y su título y su artista van en una línea cada uno (cortados con «…», como en el mini reproductor). También en tableta / plegable abierto. Diseño anterior: 260 dp en el teléfono y la altura de `auraWideHeroCardSize` en ancho, como antes |
| **Página del artista: álbumes, sencillos, EP, listas y «Tus álbumes»** | Artista, cada balda de lanzamientos | `AuraArtistScreen.kt:793` (locales) · `:1165` `releaseKey` (en línea) | **una fila** de carátulas de 150 dp (como Inicio) en vez de dos filas de ~181 dp; las mismas tarjetas, el mismo toque, el mismo menú y «Ver todo» |
| **Página del artista: vídeos** | Artista, balda de vídeos / «Videos musicales» | `AuraArtistScreen.kt:1055` | 248 dp (antes ~322 dp; como los vídeos de Inicio); el toque sigue poniendo el vídeo en modo vídeo |
| **Página del artista: «A los fans también podría gustarles»** | Artista, balda de artistas | `AuraArtistScreen.kt:1024` | fotos de 150 dp (antes ~181 dp; como los artistas de Inicio), con su forma redondeada y sus oyentes mensuales |
| **Página del artista: secciones de solo canciones** | Artista | `AuraArtistScreen.kt:961` | todas en **páginas de 4** que se deslizan (antes solo «Populares»; el resto era una lista hacia abajo). Mismas canciones y misma cola |
| **Página de un género o estado de ánimo** (las secciones de YouTube Music y las baldas de Spotify / Apple Music) | Buscar ▸ Explorar / Estado de ánimo y géneros ▸ un género | `ui/screens/YouTubeBrowseScreen.kt:115`, `:293`, `:319` → `AuraHomeScreen.kt:1990` `AuraGroupedYtItemShelves` | el mismo código de baldas de Inicio: 150 dp carátulas y artistas, 248 dp vídeos, una fila por balda, canciones en páginas de 4, sin el aumento de tableta |

Sin cambios: la lista de géneros (`MoodAndGenresScreen.kt`, baldosas como Buscar ▸ Explorar), la cuadrícula genérica `browse/{id}` (`BrowseScreen.kt`, enlaces compartidos y «más» sin parámetros) y las cuadrículas de «Ver todo» del artista (`AuraArtistItemsScreen.kt`, diseño propio del dueño, filas 971 / 973 / 974). Una sola regla de escala para todas (`rememberAuraNewHomeScale`, `AuraHomeScreen.kt:2184`): el mismo interruptor, los mismos dos ajustes y la misma regla de TV / coche que Inicio.

**Colores de toda la app (fila 1022; dueño 2026-12-09: «los mismos colores que maneja el reproductor en pantalla completa ahora sean esos mismos colores para todo Aura», al estilo de TIDAL) — no se quitó ni se ocultó ningún control**

| Elemento | Diseño nuevo (teléfono y tableta) | Archivo | Notas |
|---|---|---|---|
| Fondo de todas las pantallas (Inicio, Biblioteca, Buscar, artista, géneros, álbum, listas, Ajustes y las páginas clásicas del shell) y del reproductor | Un solo color liso, el de estilo TIDAL sacado de la portada de la canción que **suena** (no de la portada de la pantalla abierta), igual que el del reproductor; cambia con cada canción con la transición de 1 s | `AuraFlatGround.kt` · `AuraPalette.kt` `AuraPaletteSync` (`flatInForce`) · `AuraBloom.kt` `auraScreenBackground` · `AuraPlayer.kt` (ventana ancha incluida) | Mientras rige, los lóbulos de color animados de las pantallas se desvanecen con la misma transición de 1 s y dejan de dibujarse (decoración, no un control). Sin nada sonando, con AMOLED, con un «Fondo» propio o si la portada no se pudo leer: el suelo, los lóbulos y los colores de la portada de cada álbum / lista / artista de siempre (fila 360) |
| Hojas, menús y diálogos de Aura; acentos y tinta | Derivan de ese mismo color (como antes derivaban del suelo de dos tonos) | `AuraPalette.kt` (`GroundRaised`, `WindowGlassTint`, `FloatingFill`) · `AuraCoverTheme.kt` | La tinta principal cae en blanco cuando el suelo es claro (≥ 4,5:1) |
| Barra de navegación, cápsula del minirreproductor y cristales | El mismo color liso, mismo tono, sin el tono saturado de antes, oscurecido hasta el mismo límite que antes (etiquetas de la barra ≥ 4,5:1); la cápsula con «Brillo animado» (su valor por defecto) o «Predeterminado» se desvanece hacia ese suelo liso (un paso más oscuro) con la transición de 1 s y luego pinta solo ese suelo; el cristal cambia con la misma transición | `AuraPalette.kt` `CoverGlassTint` (`flatGlassTintOf`) · `AuraShell.kt` `pillFade` | Los demás estilos del minirreproductor («Desenfoque», etc.) se respetan. Textos secundarios fuera del reproductor ≥ 4,5:1 (fila 341; sobre los suelos claros se ven casi tan blancos como el principal); solo el reproductor usa los niveles de TIDAL; etiquetas de la barra y texto principal de la cápsula ≥ 4,5:1 (filas 341/417) |
| Interruptor apagado · TV y coche | Exactamente los colores de antes (incluida la fila 360: cada álbum / lista / artista con su propia portada) | `AuraPalette.kt` | — |

**Diseño de BitChord en la página del artista y en Inicio (fila 1025; dueño 2026-12-09: «cuando me meta a un artista el diseño de cómo muestra el contenido sea tal cual este (diseño y distribución) menos los diseños de las portadas de los artistas de allí» y «reemplaza mi carrusel grande del inicio por el de BitChord, clónalo») — solo con el diseño nuevo; la TV, el coche y el interruptor apagado, igual que antes**

> **Fila 1044 (2026-12-09):** la parte de la **página del artista** queda sustituida (ver el anexo de la fila 1044 al final); la de Inicio sigue vigente, y la página del artista conserva los tamaños de baldas del Inicio nuevo (fila 1021).

| Elemento | Diseño nuevo | Archivo | ¿Sigue al alcance? |
|---|---|---|---|
| Portada / héroe del artista, nombre, vídeo pequeño, vídeo de fondo, cabecera ancha y en dos columnas | Igual que antes (orden del dueño: «menos los diseños de las portadas») | `AuraArtistScreen.kt` `AuraArtistHero` · `AuraWideTop` | sí, sin cambios |
| Botones del artista «Suscribirme / Radio / Aleatorio» | Tres círculos de BitChord: **Aleatorio** (52 dp) · **Reproducir** (70 dp, el triángulo recortado) · **Suscribirme** (52 dp, «+» / «✓»), 24 dp entre ellos. Reproducir = la **Radio** del artista de siempre (en la página local, sus canciones en orden: `UI.ART.PLAY`); Aleatorio = el mismo de antes (el de YouTube o el «Aleatorio mejorado» local con su memoria) | `AuraArtistScreen.kt:682` · `AuraBitChordArtist.kt:93` | sí: las tres acciones siguen ahí; un invitado de «Escuchar juntos» ve Aleatorio y Reproducir atenuados (antes ocultos) |
| «Último lanzamiento» | Tarjeta de BitChord bajo los botones (portada de 96 dp, esquinas de 24 dp); ya no se repite como balda | `AuraArtistScreen.kt:1051` · `AuraBitChordArtist.kt:239` | sí: tocar abre el lanzamiento; pulsación larga = su menú (de ahí «Añadir a la biblioteca»; el botón «+» de 32 dp de BitChord no se dibuja) |
| Canciones (Populares, «Tu biblioteca», canciones locales) | Columnas de 4 que se deslizan (cada una 88 % del ancho, máx. 400 dp), **20 a la vista** | `AuraArtistScreen.kt` `AuraArtistSongBlock` · `AuraBitChordArtist.kt:295` | sí: «Ver todo» de cada sección tiene la lista entera; tocar una canción pone toda la sección en la cola, como antes |
| Baldas (álbumes, sencillos, vídeos, listas, «Aparece en», artistas parecidos, «Tus álbumes») | Título grande con «Ver todo» al final en el color de acento, 22 dp encima; márgenes de 16 dp y 14 dp entre tarjetas; las mismas tarjetas de 150 / 248 dp | `AuraBitChordArtist.kt:196` · `AuraHomeScreen.kt` `AuraShelf` (`LocalAuraShelfMetrics`) | sí: «Ver todo» en **todas** las baldas (BitChord solo con más de 5) |
| «Acerca de», suscriptores y oyentes mensuales | Al **final** de la página, 28 dp bajo la última balda: «Acerca de» (2 líneas y «Mostrar más»), fuente y traducción, y debajo los contadores, cada uno con su ajuste | `AuraArtistScreen.kt:414` `bitChordAbout` | sí, se movieron de la cabecera al final |
| Compartir, atrás, menús ⋯ y pulsación larga de cada tarjeta y canción | Igual | `AuraArtistScreen.kt` | sí, sin cambios |
| Carrusel grande de Inicio («Para ti» / mix del momento / recientes) | Fila «Top Picks» de BitChord: tarjetas 3:4 (60 % del ancho, máx. 280 dp), título encima con «Reproducir todo». Tarjetas: el **primer lanzamiento de «Novedades de tus artistas»** (sale de esa balda para no repetirse), una tarjeta **«Hecho para ti»** con la lista del carrusel (reproduce la lista entera) y **cada canción** del carrusel. Una sola tarjeta a la vez (lanzamiento o canción) reproduce su portada animada si la tiene — la del álbum, o el fondo animado del artista — con el ajuste de su página (fila 1038): como en BitChord, la más visible de las que tienen una, con la fila quieta (fila 1054). Fila 1054 (aprobado por el dueño): detrás del lanzamiento, barajadas como en BitChord, también **estado de ánimo** (dibujo animado), **«Artista y artistas similares»** (collage; su radio), **artista destacado** (foto y su vídeo de artista; su aleatorio), **«New Release Mix»** (sale de la balda de mixes) y **estación de descubrimiento** (dibujo animado); solo en teléfono (no en tableta, plegable abierto ni horizontal), se piden una vez por sesión y nunca con ahorro de datos, modo rendimiento ni sin conexión: entonces la fila queda como antes | `AuraHomeScreen.kt:917` · `AuraTopPicks.kt:109` | sí: cada canción conserva su toque (radio), su ⋯ y su pulsación larga (menú) y las barras de reproducción; los puntos del carrusel no existen en BitChord y no se dibujan |
| Carrusel de Inicio a la altura de las carátulas (fila 1021, punto 2) | Sustituido por la fila de arriba | `AuraHomeScreen.kt` | — (el diseño anterior conserva su carrusel de siempre) |

**Estilo de BitChord: letra, paso entre páginas y controles (fila 1024; dueño 2026-12-09: «la misma tipografía de exploración; no en el reproductor estilo Tidal … la búsqueda de Aura déjamela como está») — no se quitó ni se ocultó nada: solo cambia cómo se ve**

| Elemento | Diseño nuevo (teléfono y tableta) | Archivo | Notas |
|---|---|---|---|
| Letra de toda la app (Inicio, Biblioteca, Novedades, artistas, álbumes, listas, Ajustes, las páginas clásicas, menús, hojas, diálogos, minirreproductor) | **Inter** con la escala de BitChord (títulos de pantalla de 34 sp, pesos y espaciado de cada paso) | `ui/theme/Type.kt` (`AuraInterTypography`) · `ui/newui/AuraType.kt` (`AuraInterType`) | mismos altos de línea que antes en filas, baldosas y tarjetas (no se corta nada nuevo); los datos técnicos (FLAC / 24 BIT…) siguen en monoespaciada |
| Reproductor a pantalla completa, su menú ⋯, su cola, y lo que se abre con él expandido · Buscar y sus resultados, y lo que se abre desde ellos (menús, páginas, diálogos y hojas: salida de audio, temporizador, descargas, permiso del micrófono) | **Sin cambios** (Google Sans Flex y los chips de hoy) | `ui/newui/NewUiHosts.kt` · `MainActivity.kt` (`AuraKeepTodayFace`) | orden del dueño |
| Interruptor apagado · TV y coche | Exactamente la letra de antes | `ui/theme/Theme.kt` (`interFace`) | — |
| Paso entre pestañas de la barra (Inicio, Novedades, Biblioteca…) · abrir y cerrar páginas | Las pestañas cambian **sin animación**; las páginas aparecen y se van con un **fundido de 180 ms** (como BitChord) en vez del barrido lateral | `ui/newui/AuraPageMotion.kt` · `ui/component/AuraNavMotion.kt` · `MainActivity.kt` | modo ligero, Ajustes a dos paneles, todo paso que entre o salga de Buscar o de sus resultados, TV y coche: como antes. Los títulos grandes (34 sp) encogen un poco en vez de cortarse con letra grande. El efecto al pulsar tarjetas y botones no cambia (BitChord usa el mismo de Aura) |
| Controles de arriba de álbum, artista y listas (atrás · compartir) · botones redondos y con texto de la cabecera (Guardar, Aleatorio, Descargar, ⋯…) · chips de filtro (Biblioteca, Novedades…) | **Cristal de BitChord**: atrás en un círculo de 44 dp y las acciones juntas en una píldora de 44 dp (tinte fijo oscuro al 40 % y filo de 0,5 dp); los botones de la cabecera con velo claro al 7 %, brillo de cristal en el borde y filo de 1 dp; los chips sin elegir con el mismo cristal de los controles. Reproducir sigue con su color | `ui/newui/AuraBitChordChrome.kt` · `AuraDetailChrome.kt` · `AuraAlbumScreen.kt` · `AuraCollectionScreens.kt` · `AuraPrimitives.kt` | mismos botones, mismas acciones y mismo tamaño táctil; el brillo del borde solo en Android 12+ y nunca en Modo ligero. Reproductor, su cola, Buscar, TV y coche: como antes |

**Cristal de BitChord, barra de navegación y minirreproductor (fila 1023; dueño 2026-12-09: «todo donde Aura tenga efecto cristal va a ser reemplazado por el estilo del cristal de BitChord» y «las dos barras, la del mini reproductor y la de abajo, como las de BitChord con las opciones de Aura») — no se quitó ni se ocultó nada**

Desde esta fila, la fila «Barra de navegación, cápsula del minirreproductor y cristales» de la tabla de arriba vale solo para el reproductor a pantalla completa y sus ventanas: en el resto del diseño nuevo el cristal ya no sigue la portada. El suelo de las pantallas sí la sigue (fila 1022).

| Elemento | Diseño nuevo (teléfono y tableta) | Archivo | Notas |
|---|---|---|---|
| Todo cristal fuera del reproductor a pantalla completa y de Buscar (barra, cápsula ancha, mini, hojas, menús, diálogos, botones y tarjetas de cristal) | Tinte FIJO de BitChord (gris casi negro), frost de su material o su Liquid Glass, filete blanco fino | `AuraFixedGlass.kt` · `AuraGlass.kt` · `AuraPalette.kt` · `GlassEffect.kt` | Con un color propio de «Superficie / paneles» en Ajustes, ese color sustituye el tinte fijo (la barra y el mini siguen siendo los de BitChord). Las hojas, menús y diálogos que se abren desde Buscar (o desde el reproductor abierto) conservan el aspecto de antes. Los interruptores de Liquid Glass («Mini reproductor de cristal», «Barra de navegación de cristal», desenfoque, vibración del color, aberración cromática) siguen mandando |
| Barra de navegación (teléfono) | Cápsula flotante de BitChord: las MISMAS pestañas y la celda Ajustes, icono de 28 dp sobre su texto (antes, con Liquid Glass, solo iconos), marcador blanco que se desliza con muelle y se estira, icono seleccionado algo más grande; **nuevo:** arrastrar el dedo por las pestañas lleva el marcador, vibra en cada una y al soltar elige; con Liquid Glass el marcador es la pastilla de cristal que se levanta | `AuraNewDesignBars.kt` · `AuraGlassSelectionPill.kt` | Toque fuera de una celda → la más cercana (fila 825); TalkBack: «Pestaña», seleccionada; misma altura; mientras sube el reproductor, su tinte (fila 939) |
| Cápsula de navegación de ventana ancha | Las mismas pestañas en la cápsula de cristal de BitChord, marcador blanco | `AuraNewDesignBars.kt` (`AuraNewDesignWideCapsule`) | Mismo sitio y tamaño que antes |
| Minirreproductor | Barra de 56 dp a 16 dp de los lados, frost fino de BitChord (o su Liquid Glass, que se hincha al pulsarlo como antes; el frost no), sin cristal el mismo gris fijo que la barra; portada con esquina 8, play más grande (32 dp), anterior / siguiente 25 dp | `AuraShell.kt` (`AuraMiniPlayer`) | Todo lo demás igual: miniatura 16:9 con vídeo (fila 1021), deslizar para cambiar, anterior / play / siguiente, me gusta y salida de audio en ventana ancha, Cast, error, «SIN CONEXIÓN», barra de progreso. **Ojo:** «Mini reproductor ▸ Estilo de fondo» sigue en Ajustes y manda en el diseño anterior, pero en el diseño nuevo el cristal fijo (o, sin cristal, el gris fijo) lo tapa: ya no se ve. Pendiente de que el dueño confirme que lo quiere así |
| Interruptor apagado · TV y coche · reproductor a pantalla completa · Buscar | Sin cambios | — | — |

**Colores de toda la app: tono de la página, de la canción o negro (fila 1028; dueño 2026-12-09: «ya no quiero nada de los anteriores colores; solo los nuevos colores estilo TIDAL… para todo Aura» y «que el fondo de Aura sea negro como el de BitChord solo cuando no está reproduciendo nada, o cuando no está dentro de algún artista/playlist/EP/single») — no se quitó ni se ocultó ningún control: solo cambia el color**

Corrige la fila «Fondo de todas las pantallas…» y la de «Hojas, menús y diálogos de Aura; acentos y tinta» de «Colores de toda la app (fila 1022)» de arriba.

| Elemento | Diseño nuevo (teléfono y tableta) | Archivo | Notas |
|---|---|---|---|
| Fondo dentro de un artista, álbum, EP, single o lista (propia, de YouTube Music, de Spotify / Apple Music, Me gusta, Descargado, caché, Top) | **Fila 1065 (dueño 2026-12-10, «en pausa sigue la canción»):** con una canción cargada (sonando o en pausa), el tono de **esa canción**, como en el resto de la app; solo sin nada cargado (o si la canción no da color: sin portada, o su color no salió), el tono liso de estilo TIDAL de la portada (o foto del artista) de **esa página** | `AuraPalette.kt` `AuraPaletteSync` (`pageCover`) · `AuraCoverFocus.kt` (`AuraCoverFocusEffect`, `AuraPageGround`) | transición de 1 s al entrar y salir; la página **conserva su tono** también con el reproductor abierto encima o en el panel lateral (ventana ancha): solo el reproductor lleva el de la canción |
| Fondo en el resto (Inicio, Novedades, Biblioteca, géneros, Buscar, Ajustes, páginas clásicas) | El tono liso de la canción que suena; **negro puro** (el de BitChord) si no suena nada | `AuraPalette.kt` (`BitChordPageBlack`) | también negro si la portada no se pudo leer |
| Acentos (botón de reproducir, marcas activas, «Ver todo», casillas…), tinta y línea de tiempo del minirreproductor | Del mismo tono liso (el acento es ese tono aclarado hasta leerse ≥ 4,5:1; sin degradados de varios colores), fundidos con el fondo en 1 s al cambiar de canción o de página | `AuraPalette.kt` (`AuraAccent.fromFlatTone`) | sin nada sonando y fuera de una página: los del tema elegido, como antes; mientras el reproductor está a la vista (hoja no plegada o panel lateral) son los de la canción, con cambio inmediato al abrir/cerrar (sin fundido) |
| Lavado del héroe de Novedades | Tono liso de su portada | `AuraNovedadesScreen.kt` `NovedadesHero` | — |
| Reproductor a pantalla completa, su cola, su menú, su letra y el panel lateral de ventana ancha | Siempre el tono de la canción que suena —fondo, tinta, acentos y línea de tiempo— desde el primer fotograma al abrirlo, también junto a una página con otro tono; fundidos en 1 s al cambiar de canción | `AuraPalette.kt` (`PlayerGround`, `playerShown`) · `AuraPlayer.kt` · `AuraQueue.kt` · `AuraLyricsScreen.kt` · `AuraBloom.kt` (`auraPlayerGroundFill`) | — |
| Cristal de barras, minirreproductor y ventanas | Sin cambios (tinte fijo de BitChord, fila 1023) | `AuraFixedGlass.kt` | — |
| Interruptor apagado · TV y coche · AMOLED · «Fondo» propio | Como antes | `AuraPalette.kt` | — |

**Reproductor a pantalla completa, fondo (fila 1033; dueño 2026-12-09: «solo deja el nuevo sombreado de TIDAL»).** Con el diseño nuevo el fondo del reproductor y de su cola es siempre el liso de TIDAL, elija el usuario el «Fondo del reproductor» que elija; la portada lleva solo la sombra de TIDAL. El ajuste «Fondo del reproductor» sigue en Ajustes ▸ Apariencia y manda en el diseño anterior (no se pierde).
**Página del artista = la de BitChord, también la cabecera (fila 1029; dueño 2026-12-09, beta6: «la interfaz exacta de BitChord» en los artistas, la cabecera incluida, conservando el Canvas / portadas animadas / vídeo de fondo de Aura) — no se quitó ni se ocultó nada; solo diseño nuevo en panel estrecho (teléfono, plegable cerrado, columna izquierda en dos columnas); la cabecera ancha de la fila 497, la TV, el coche y el interruptor apagado, igual que antes**

> **Sustituida por la fila 1044 (2026-12-09)** con el diseño nuevo: estas páginas vuelven a su propia distribución (la de las capturas del dueño: la misma que con el interruptor apagado) con los botones y los chips de cristal de BitChord. El código de esta fila sigue en el repositorio, sin usarse. Ver el anexo de la fila 1044 al final.

Desde esta fila, la primera línea de la tabla de la fila 1025 («Portada / héroe del artista… igual que antes») vale solo para el diseño anterior y la cabecera ancha.

| Elemento | Diseño nuevo | Archivo | ¿Sigue al alcance? |
|---|---|---|---|
| Foto del artista | La de BitChord: a todo el ancho, proporción 0,95 (máx. 60 % de la pantalla), bajo la barra de estado, el pie suavizado hacia el fondo de la página | `AuraBitChordArtist.kt:393` `AuraBitChordArtistHeader` · `AuraArtistScreen.kt:845` | sí |
| Nombre del artista | Centrado sobre el pie de la foto (34 sp, 2 líneas) | `AuraBitChordArtist.kt` `AuraBitChordArtistHeader` | sí (antes, debajo de la foto) |
| Vídeo de fondo del artista | Suena sobre la foto, como antes (mismo ajuste) | `AuraArtistScreen.kt` `canvas = …` | sí, sin cambios de comportamiento |
| Vídeo pequeño del artista (tocar = reproducirlo) | Junto al nombre, sobre la foto; las mismas condiciones (nunca a la vez que el de fondo) | `AuraArtistScreen.kt` `smallArtistVideo` | sí |
| Atrás · Compartir | Barra flotante de BitChord: círculo de atrás y píldora con Compartir; sin título centrado (como las páginas con portada de BitChord); el borde de arriba se desenfoca al pasar el 55 % de la cabecera (con vídeo de fondo, el degradado de BitChord) | `AuraArtistScreen.kt:1497` `AuraFrostedTopBar` · `AuraTopFadeBlur` | sí |
| Aleatorio · Reproducir (radio) · Suscribirme | Los tres círculos de la fila 1025 con el icono de aleatorio de BitChord, el triángulo al 56 % y una **estrella** (llena = suscrito) | `AuraBitChordArtist.kt` `AuraBitChordArtistActions` | sí, mismas acciones |
| Último lanzamiento | Tarjeta de BitChord: el año arriba, el título (20 sp) y «Álbum / Sencillo / EP reciente» abajo (antes: año · artistas y el título de la balda) | `AuraArtistScreen.kt:1095` | sí: tocar y pulsación larga como antes |
| Canciones (Populares, «Tu biblioteca», locales) | Fila compacta de BitChord: carátula de 48 dp con esquinas de 7 dp; «Populares» sigue a la tarjeta sin hueco extra | `AuraArtistScreen.kt` `AuraArtistLibrarySongRow` · `AuraArtistYtSongRow` | sí: tocar, ⋯, pulsación larga, me gusta e indicador de «sonando», igual |
| Baldas y «Ver todo» | Igual que la fila 1025; «Ver todo» con la letra de BitChord (14 sp medio) | `AuraBitChordArtist.kt` `AuraBitChordSectionHeading` | sí, en todas las baldas |
| «Acerca de», suscriptores y oyentes (YouTube y Spotify) | Al final; texto de 16 sp en 2 líneas con «Mostrar más»; los contadores en píldoras de cristal de BitChord (persona / ondas) | `AuraArtistScreen.kt:414` `bitChordAbout` · `AuraBitChordArtist.kt:505` | sí |
### Anexo 2026-12-09 — Biblioteca y Novedades con el diseño de BitChord (fila 1032; orden del dueño: «adapta el diseño de Aura a este de BitChord: todo el inicio y sus otras pantallas», «los mismos tamaños que tiene BitChord … también los estilos») — no se quitó ni se ocultó nada; solo cambian de sitio y de estilo

Solo con el diseño nuevo en un teléfono o tableta (`rememberAuraNewHomeScale()`). **Apagado, TV y coche = exactamente como antes.**

**Biblioteca**

| Elemento (diseño anterior) | Dónde está con el diseño de BitChord | Archivo |
|---|---|---|
| Título «Biblioteca» de la cabecera | Título grande que se desplaza con la lista; la barra esmerilada no muestra título al bajar (fila 1037) | `AuraLibraryTabs.kt` `AuraLibraryHub` · `AuraBitChordLibrary.kt` `AuraBitChordPageTitle` |
| Botones de arriba (Reconocer, Escuchar juntos, Historial, Sin conexión, cuenta) y su conmutador | Píldora de la barra, a la derecha: la cuenta y el conmutador siempre; los demás al abrirlo (el mismo estado compartido que la cabecera plegada) | `AuraBitChordLibrary.kt` `AuraBitChordTopActions` |
| Chips Listas / Canciones / Álbumes / Artistas | En el hub, bajo el título grande (se desplazan con él); en cada pestaña, bajo la barra | `AuraLibraryScreen.kt` (`chipRow`) |
| Accesos (Me gusta, Exportadas, Vídeos exportados, Más escuchadas, Descargadas, En caché, Álbumes favoritos, Podcasts, Local) | Filas de carpeta de BitChord (icono, nombre en hasta dos líneas, chevrón), los mismos y con la misma acción; se apartan al reordenar los fijados, como antes | `AuraBitChordLibrary.kt` `AuraBitChordLinkList` |
| «Fijados», su número y «Editar» / «Listo» | Encabezado de estante de BitChord: título, número debajo y «Editar» / «Listo» como texto de acción a la derecha | `AuraLibraryTabs.kt` |
| Rejilla de fijados, menú de cada uno, reproducir, arrastrar para reordenar, «Ver todo» / saltos a las listas, tarjeta vacía | Igual; la rejilla con las medidas de BitChord (tarjetas de 140 dp como mínimo, 12 dp entre ellas, 20 dp entre filas, márgenes de 16 dp) | `AuraLibraryTabs.kt` |
| Actualizar tirando | Igual, el indicador bajo la barra | `AuraLibraryTabs.kt` |
| Pestaña abierta (Listas, Canciones, Álbumes, Artistas, Local) | Página «Ver todo» de BitChord: barra con «Atrás» (vuelve al hub, igual que el atrás del sistema o volver a tocar el chip) y el nombre de la pestaña; orden, búsqueda, subfiltros, vista lista / rejilla, deslizar, menús y FAB sin cambios; orden, filtros y portadas a 16 dp del borde (la vista de lista, como antes) | `AuraLibraryScreen.kt` · `AuraLibraryTabs.kt` (`auraLibraryGutter`) |

**Novedades**

| Elemento (diseño anterior) | Dónde está con el diseño de BitChord | Archivo |
|---|---|---|
| Título «Novedades» y botones de arriba | Título grande con el espaciado de Explorar; barra esmerilada con desenfoque encima y la píldora de acciones (como en Biblioteca); también sin conexión | `AuraNovedadesScreen.kt` |
| Filtros (Todo, Álbumes, Sencillos y EP, Canciones, Próximamente) | Igual, a 16 dp del borde | ídem |
| «Radar de novedades», portada destacada, carrusel ancho, «No recomendar» con su aviso, menú de cada tarjeta, vacío y esqueleto | Igual (**desde la fila 1052**, solo en el teléfono: la portada destacada es la de Apple Music y «Más estrenos» / «Lanzamientos recientes» pasan a filas por tipo; ver su anexo. En ventana ancha, todo igual, carrusel ancho incluido) | ídem |
| Encabezado de cada estante con «Ver todo» / «Ver menos» | Encabezado de BitChord: título a la izquierda, «Ver todo» / «Ver menos» como texto de acento a la derecha; 26 dp bajo cada estante | `AuraNovedadesScreen.kt` `novedadesShelf` |
| «Lanzamientos recientes» en dos filas | Una fila, como todo estante de BitChord («Ver todo» sigue abriendo todas) | ídem |
| Tamaño de las tarjetas (Más estrenos, Lanzamientos recientes, Próximamente, Lanzamientos por género) | El del Inicio nuevo: 150 dp, 248 dp los vídeos, con los mismos ajustes de tamaño del usuario (**desde la fila 1052**, las filas por tipo del teléfono: 170 dp) | ídem |
| Rejilla de «Ver todo» y de un filtro | Rejilla de BitChord: de 2 a 5 columnas, 12 dp entre tarjetas, 20 dp entre filas | ídem |

**Buscar** (fila 1037; dueño 2026-12-09: «el menú desplegable de donde aparece mi avatar también lo quiero en la búsqueda» — el resto de Buscar no cambia)

| Elemento (diseño anterior) | Dónde está con el diseño nuevo | Archivo |
|---|---|---|
| Avatar, chevrón y la fila de botones que aparecía debajo (Reconocer, Escuchar juntos, Historial, Sin conexión) | La misma píldora de cristal de Inicio, Novedades y Biblioteca, en la fila del título «Buscar»: la cuenta y el conmutador siempre; los demás dentro de la píldora al abrirla (mismo estado compartido); abierta, ocupa la fila y el título se aparta hasta cerrarla | `AuraSearchScreen.kt` `AuraBitChordSearchHeader` · `AuraBitChordLibrary.kt` `AuraBitChordTopActions` |
**Barra de abajo y minirreproductor clonados de BitChord, con plegado al desplazar (fila 1027; dueño 2026-12-09: «el mini reproductor y la barra de abajo exactamente igual al de BitChord, clonarlo hasta con sus mismos iconos y comportamiento») — no se quitó ni se ocultó nada**

Completa la tabla de la fila 1023 de arriba. Las cinco pestañas, sus textos, sus códigos de registro y la celda Ajustes siguen donde estaban.

| Elemento | Diseño nuevo (teléfono) | Archivo | Notas |
|---|---|---|---|
| Iconos de las pestañas (barra y cápsula ancha) | Los de BitChord, de un solo trazo relleno y teñidos (blanco la elegida, 65 % las demás): Inicio → su casa, Novedades → su «Explorar» (cuatro cuadrados), Biblioteca → su pila de cuadrados, Buscar → su lupa; Escuchar juntos (BitChord no la tiene) → `Groups` de Material Rounded | `AuraBitChordBarIcons.kt` | El diseño anterior conserva sus iconos. BitChord no usa pares contorno / relleno: la selección es solo el tinte |
| Barra con «Barra de navegación de cristal» activada (desde la fila 1051, siempre en Android 12 o superior, sin mirar los interruptores de Liquid Glass; con el Modo alto rendimiento encendido, barra opaca y sin plegado, como antes) | **Nuevo:** al bajar 50 dp por la página se pliega en una fila: la pestaña elegida en un círculo de cristal de 48 dp a la izquierda, el mini compacto en medio (sin anterior / siguiente) y Buscar en otro círculo a la derecha; al subir 50 dp vuelve a desplegarse; sin nada sonando, los dos círculos juntos en el centro | `AuraNavFold.kt` · `AuraNewDesignBars.kt` (`AuraNewDesignFoldedBar`) · `MainActivity.kt` | Tocar el círculo de la pestaña despliega la barra y hace lo de la pestaña (en la elegida, volver arriba); tocar Buscar abre Buscar. Un toque en el margen de un lado va a su círculo (fila 825); el centro es del mini. Desde la fila 1051 también se pliega en Buscar y sus resultados (como BitChord en todas sus páginas). No se pliega con el reproductor abierto, ni en ventana ancha, TV o coche, ni en pantallas de menos de 344 dp de ancho (ahí el botón de play no cabría). Plegada y sin nada sonando, un toque en cualquier punto de la franja va al círculo más cercano. Mientras se pliega o despliega, solo responde la barra que aparece |
| Minirreproductor con la barra de cristal (desde la fila 1051, siempre en Android 12 o superior, con su cristal líquido aunque «Mini reproductor de cristal» o Liquid Glass estén apagados; con el Modo alto rendimiento, opaco como antes) | El accesorio de BitChord: 48 dp de alto a la anchura de la píldora de pestañas, portada de 30,4 dp (16:9 con vídeo), título y artista más pequeños en blanco, play 29 dp; plegado, más estrecho, play 24 dp y sin anterior / siguiente (vuelven al desplegar cuando la píldora recupera su ancho) | `AuraShell.kt` (`AuraMiniPlayer`) | Plegado, deslizar a los lados sigue cambiando de canción. Todo lo demás igual: tocar para abrir, tirar hacia arriba, pulsación larga / menú, me gusta, Cast, error, «SIN CONEXIÓN», barra de progreso |
| Minirreproductor sin la barra de cristal (desde la fila 1051, solo antes de Android 12 o con el Modo alto rendimiento) | El MiniPlayer de BitChord: 56 dp, portada de 40 dp (esquina 8), separado 8 dp de la barra; play / pausa de Material Rounded y los botones de saltar redondeados de BitChord | `AuraShell.kt` · `MainActivity.kt` (reposo de la hoja) | Igual que en la fila 1023 en todo lo demás |
| Interruptor apagado · TV y coche · ventana ancha (salvo los iconos) · reproductor a pantalla completa · Buscar · Ajustes | Sin cambios | — | — |
**Inicio = el Home / Explorar de BitChord (fila 1031; dueño 2026-12-09, beta6: «todo exacto», «lo más premium posible»; respuestas: «Pedir música» como barra de cristal y los cuatro botones como píldoras de cristal bajo el título, después Top Picks y las baldas; el orden y los nombres de BitChord en las secciones que tienen las dos apps, las de Aura donde mejor encajen) — solo con el diseño nuevo, teléfono y tableta; la TV, el coche y el interruptor apagado, igual que antes. No se quitó ni se ocultó nada**

| Elemento | Diseño nuevo | Archivo | ¿Sigue al alcance? |
|---|---|---|---|
| Cabecera de Inicio (logo «Aura Hi-Res», saludo con el nombre de la cuenta) | Título grande **«Inicio»** de Explorar (34 sp, 16 dp a los lados, 8 encima, 14 debajo) con el logo encima (como el `HomeTitle` de BitChord) y el saludo debajo | `AuraBitChordHome.kt:124` `AuraBitChordHomeTitle` · `AuraHomeScreen.kt:682` | sí: logo y saludo se quedan |
| Barra superior | Barra esmerilada de BitChord (fila 1026) con el desenfoque de arriba al desplazar; sin título al bajar (fila 1037); con «Tu sonido de hoy» (fila 1042) solo aparece cuando la fila de arriba de la foto ya pasó | `AuraHomeScreen.kt:1846` | — |
| Cabecera de Inicio en un **teléfono en vertical** (fila 1042, dueño 2026-12-09: «como la de Levyra») | **«Tu sonido de hoy»**: foto grande (≈ 48 % del alto, bajo la barra de estado) de un artista que el usuario escuchó mucho en las últimas cuatro semanas (uno fijo para todo el día, guardado para que salga al abrir la app; otro al día siguiente; sin historial o sin foto, la portada de la primera canción de «Selección rápida»; con Ahorro de datos o el modo ligero, a menor tamaño), fundida hacia el fondo; encima, arriba, la píldora de la cuenta y la fila de chips (con la píldora desplegada y sin sitio, los chips pasan a una línea debajo); abajo el logo «Aura Hi-Res», el saludo con el nombre en el acento, el título «Tu sonido de hoy», tres caras + «Empieza con …» y un ▶ grande festoneado en el acento que pone las canciones de ese artista (las de «Selección rápida» o, si no hay, las que más ha escuchado de él) y después «Selección rápida». Sustituye al título grande «Inicio» (la pestaña ya lo dice); sin canciones que mostrar, el título de siempre | `AuraHomeHero.kt` · `AuraHomeScreen.kt` (`rememberAuraHomeHeroPlan`, `aura_home_header`) | sí: logo y saludo se quedan; la cuenta y mostrar / ocultar son la misma píldora compartida; la barra esmerilada (con su píldora) aparece en cuanto esa fila sale de la pantalla. Tableta, plegable abierto, horizontal, TV y diseño anterior: sin cambios |
| Acciones de la cabecera (reconocer música, Escuchar juntos, Historial, sin conexión, cuenta) y el botón de mostrar / ocultar | En la píldora de cristal de la barra: la cuenta y el botón de mostrar / ocultar siempre; las otras cuatro al desplegar (la misma píldora y la misma elección que en las demás pestañas; si no caben, se deslizan de lado dentro de la barra). La barra ya no lleva título (fila 1037), así que desplegadas no tapan nada | `AuraBitChordHome.kt:462` `AuraBitChordHomeTopBar` → `AuraBitChordLibrary.kt` `AuraBitChordTopActions` (fila 1032) | sí, las cinco |
| **Pedir música** | Barra de cristal de 48 dp: chispa, «Pedir música», «Describe un momento y empieza a sonar» y el indicador mientras busca. Abre la misma hoja | `AuraMusicRequest.kt:193` · `AuraBitChordHome.kt:163` | sí, la misma hoja, el mismo micrófono y las mismas sugerencias |
| **Acceso rápido** (Canciones que me gustan · Descargado · Mi top · Aleatorio) y las listas fijadas en Inicio | Fila de píldoras de cristal que se desliza: **Me gusta** (nº) · **Descargas** (nº, el mismo de la lista) · **Top** (50 o el tamaño elegido) · **Sorpréndeme** (con «Mezcla de tu gusto» / cuántas canciones / «algo al azar»; indicador mientras elige y tocarla otra vez cancela) · cada lista fijada con su portada y un pin | `AuraBitChordHome.kt:220` `AuraBitChordQuickPills` · `AuraHomeScreen.kt:774` | sí: mismos destinos, mismos contadores, mismo menú de pulsación larga en las fijadas; TalkBack nombra cada una como antes («Canciones que me gustan», «Descargado», «Mi top», «Aleatorio») |
| Chips (Tu año en Aura, Gusto + tendencias, estados de ánimo de YouTube) | Igual, alineados al margen de 16 dp; con «Tu sonido de hoy» (fila 1042), los mismos chips en la fila de arriba de la foto, junto a la píldora de la cuenta (debajo de ella mientras está desplegada y no caben) | `AuraHomeScreen.kt` `aura_home_chips` / `moodChips` | sí: mismos chips, mismas acciones |
| Top Picks (fila 1025) | Mismas tarjetas; borde de BitChord (tinta al 15 %); título **«Destacados para ti»** (traducción de Aura: BitChord no tiene «Top Picks for You» en español; los recientes y el mix del momento conservan su nombre) | `AuraTopPicks.kt:124` · `AuraHomeScreen.kt:989` | sí; «Reproducir todo» sigue |
| Orden de las baldas | El de BitChord: **Escuchar de nuevo** abre (el sitio de «Recientes» en BitChord; si no está, abre la primera que haya), **«Encuentra tu estado de ánimo»** justo después (antes al final), **Mixes para ti**, la época del año, Descubre / **Similar a …**, **Favoritos olvidados**, lo más escuchado del mes, tus podcasts, **Vídeos musicales recomendados**, De la comunidad, las demás baldas de YouTube Music, **Novedades de tus artistas**, **Lanzamientos de la semana** y, cerrando Inicio, **Lo más escuchado en tu país** (fila 1055, solo en el teléfono en vertical: donde BitChord pone sus novedades y sus listas de éxitos, tras todo su feed; antes tras «Lo más escuchado este mes», como sigue en tableta, plegable abierto y horizontal); las listas editoriales y los artistas parecidos tras la sección de su tipo, y las que no tienen sección, al final. Con «Orden aleatorio de Inicio» activado, el orden aleatorio de siempre | `AuraBitChordHome.kt:490` `auraBitChordHomeOrder` · `:518` `auraBitChordVideosAnchor` · `auraBitChordDiscoveryAnchors` | sí: ninguna sección desaparece |
| Nombres de las baldas que tienen las dos apps | «Seguir escuchando» → **Escuchar de nuevo** · «Tus mixes» → **Mixes para ti** · «Similares a» + nombre → **Similar a {nombre}** · «Videos musicales» → **Vídeos musicales recomendados** · «Estado de ánimo y géneros» → **Encuentra tu estado de ánimo** («Ver todo» abre la misma página de estados de ánimo y géneros). Las propias de Aura (Descubre, época del año, mix diario, mix de género, lo más escuchado del mes, podcasts, Novedades de tus artistas, De la comunidad, las de Apple Music / Spotify) conservan el suyo | `values*/echo_strings.xml` `home_bc_*` | — |
| Títulos de balda | Los de BitChord: 16 sp seminegrita (2 líneas), subtítulo gris de 14 sp, 16 dp a los lados, 10 dp encima y debajo; **«Ver todo»** al final cuando el título abre algo (antes una flecha); «Reproducir todo» (▶) se queda | `AuraBitChordHome.kt:386` `AuraBitChordShelfHeader` | sí: el mismo toque abre lo mismo (en «Favoritos olvidados», mostrar las 8 o todas; abierta, el texto dice **«Ver menos»**) |
| Tarjetas de las baldas (álbumes, listas, mixes, vídeos, artistas, podcasts, géneros) | 150 dp (vídeos 248 dp), 14 dp entre ellas, 16 dp de margen, 26 dp debajo de cada balda; carátula con esquinas de 12 dp (× «Radio de esquina»); título de 16 sp y subtítulo de 14 sp en **una** línea cada uno (con «…»). Fila 1055, en el teléfono en vertical: también las tarjetas de estado de ánimo (como las de BitChord) y las de «Lanzamientos de la semana», listas editoriales y artistas parecidos (antes 149 / 131 dp, como siguen en tableta, plegable abierto y horizontal) | `AuraContent.kt:821` · `AuraHomeScreen.kt:2287` `AuraShelf` | sí: mismos toques, menús, ▶ de álbum e indicador de «sonando»; las fotos de artista conservan su forma |
| Canciones en Inicio (secciones de canciones, mixes diarios, mix de género, favoritos olvidados, lo más escuchado del mes, baldas de descubrimiento) | Columnas de 4 de BitChord (88 % del ancho, máx. 400 dp, 12 dp entre columnas) en vez de páginas de 4 con vistazo; carátula de 48 dp con esquinas de 7 dp | `AuraContent.kt:1365` · `:1184` | sí: misma cola, ⋯, pulsación larga, deslizar para añadir a la cola, «me gusta», descarga y calidad |
| **Escuchar de nuevo** (la balda guía; fila 1055, teléfono en vertical; en tableta, plegable abierto y horizontal, las tarjetas de antes) | Como la «Recientes» / «Listen again» de BitChord: filas en columnas de 4 (las mismas de arriba) en vez de tarjetas; cada fila con su carátula de 48 dp (artistas en círculo, vídeos 16:9 a 48 dp de alto), título y subtítulo (oyentes mensuales bajo un artista); la etiqueta de tipo (Vídeo / EP / Sencillo) va sobre la carátula, como en las tarjetas; sin las etiquetas de grupo | `AuraHomeScreen.kt` `aura_keep_listening` · `AuraBitChordHome.kt` `auraBitChordLeadArtSize` | sí: el mismo toque abre lo mismo (álbum, artista, lista, canción) y la pulsación larga y el ⋯ abren el mismo menú en las de YouTube Music; las locales, como antes, sin menú |
| Tarjeta «Tu año en Aura», aviso «Sincronizando…», error de un chip, Inicio vacío, etiquetas de grupo de «Escuchar de nuevo» y «Álbumes» del top del país, esqueleto de carga | Al mismo margen de 16 dp que las baldas (revisión de la fila 1031; antes 21 dp) | `AuraHomeScreen.kt` · `AuraDiscoveryShelves.kt` | sí, sin cambios de función |
| Novedades: encabezados de «Radar de novedades» y «Lanzamientos por género» | Con el diseño nuevo, el encabezado de balda de BitChord (el de Inicio: portada, «Ver todo» y «Reproducir todo» en el radar) y el margen de 16 dp en los chips de género, avisos y baldas (revisión de la fila 1031) | `AuraNovedadesScreen.kt` · `AuraDiscoveryShelves.kt` `auraGenreReleasesItems(bitChord)` | sí: mismos toques (`NOV_RADAR_LIST_OPEN`, `NOV_RADAR_LIST_PLAY`, `NOV_GENRE`, `NOV_GENRE_RELEASE`) |
| Letras de Inicio (fila 1055, teléfono en vertical; en tableta, plegable abierto y horizontal, las de antes; dueño: «los tamaños de letras y tipos de letras los quiero igual en todo el Inicio… para que coincida») | La escala de BitChord en Inter (fila 1024): títulos de balda, tarjetas y filas 16 sp seminegrita / 14 sp; **píldoras** de acceso rápido 16 sp + número 14 sp (antes 15 / 13, el texto de los botones de acción de BitChord); **chips** 12 sp seminegrita (antes 14, el de los chips de BitChord); **saludo** bajo el título y sobre «Tu sonido de hoy», y etiquetas de grupo y «Álbumes» del top del país, en el gris de 14 sp de los subtítulos de BitChord (antes monoespaciada espaciada); nombre de los estados de ánimo 16 sp en hasta dos líneas (revisión: en una sola se cortaban); «Inicio» vacío con el mensaje de BitChord (16 sp). Sin cambios: el logo «Aura Hi-Res» (BitChord usa un dibujo, no texto), el texto en mayúsculas del saludo, la tarjeta «Tu año en Aura» y Top Picks | `AuraPrimitives.kt` `AuraSectionLabel` / `AuraChip` (solo dentro de Inicio, `auraBitChordHomePhone()`) · `AuraBitChordHome.kt` `AuraBitChordPill` · `AuraHomeHero.kt` · `AuraGenreArt.kt` | sí: solo cambia la letra |
| Interruptor apagado · TV y coche | Exactamente el Inicio de antes | — | — |
**Páginas de álbum, EP, single y lista como las de BitChord (fila 1030; dueño 2026-12-09, beta6 «Aura = BitChord») — no se quitó ni se ocultó ninguna función: se reordenan en la distribución de BitChord**

> **Sustituida por la fila 1044 (2026-12-09)** con el diseño nuevo: álbum, EP, single, listas de YouTube Music, tus listas y las de Spotify / Apple Music vuelven a su propia distribución (la de las capturas del dueño: la misma que con el interruptor apagado) con los botones y los chips de cristal de BitChord. El código de esta fila sigue en el repositorio, sin usarse. Ver el anexo de la fila 1044 al final. Desde la revisión de la fila 1044, también Me gusta, Descargadas, Más escuchadas, Caché y las listas automáticas (`AuraCollectionScreens.kt`).
>
> **Fila 1049 (2026-12-09, beta8):** el **álbum, EP y single** vuelven a ser esta página de BitChord con el diseño nuevo (las filas «Álbum…» de esta tabla vuelven a valer); las listas y las colecciones siguen con la fila 1044.
>
> **Fila 1080 (2026-12-12):** las **listas** (YouTube Music, tuyas, Spotify / Apple) y las **colecciones** (Me gusta, Descargadas, Más escuchadas, Caché, automáticas) vuelven también a esta página con el diseño nuevo, con la portada en su funda como la del álbum y nunca el marco entero. No se quita ni se oculta ninguna función.

Con el diseño nuevo en teléfono, tableta y plegable (siempre que el diseño nuevo esté activo, fuera del reproductor y de Buscar). Arriba de todas: la barra flotante de la fila 1026 (atrás en su círculo, las acciones juntas en una píldora; sin título al desplazarse, fila 1037, salvo «N seleccionadas» en selección y el nombre mientras una lista carga) sobre el desenfoque de arriba. Debajo: portada grande centrada, título, autor (pulsable), una línea «tipo · año · N canciones · duración», la fila de botones, «Acerca de», las canciones con las filas de BitChord y las baldas.

| Elemento | Diseño nuevo (teléfono, tableta y plegable) | Archivo | Notas |
|---|---|---|---|
| Álbum / EP / single: Reproducir / Pausar, Aleatorio, Guardar en la biblioteca | Fila de BitChord: círculo Aleatorio · píldora blanca Reproducir/Pausar · círculo «+»/«✓» | `AuraAlbumScreen.kt` (`AuraAlbumReleaseHeader`) | Mismas acciones y registros (`ALBUM_SHUFFLE`, `ALBUM_PLAY`, `ALBUM_SAVE`) |
| Álbum: Descargar (con su estado y progreso) | Icono de descarga en la píldora de arriba, antes de Compartir y ⋯; la hoja «todas o elegir» de siempre. El estado «DESCARGADO» / «DESCARGANDO» sigue bajo la línea de datos | `AuraAlbumScreen.kt` | `ALBUM_DOWNLOAD` |
| Álbum: artista(s), fecha de Apple, ℗, sello, «E», portada animada, «Acerca del álbum» (con traducción y fuente de Apple), «Aleatorio mejorado» | Autor bajo el título (uno: toda la línea abre al artista; varios: cada nombre abre el suyo); fecha, ℗, sello, «E» y estado de descarga bajo la línea de datos; la portada animada dentro de la portada grande; «Aleatorio mejorado» bajo los botones; «Acerca de» con el texto de BitChord (2 líneas, «Mostrar más») | `AuraAlbumScreen.kt` | — |
| Álbum: etiqueta «Canciones» sobre la lista | No se dibuja en el diseño nuevo (BitChord no la tiene); las canciones siguen, numeradas | `AuraAlbumScreen.kt` | Solo es un título; ninguna función |
| Álbum: «Otras versiones», «Más de …», «Aparece en» / relacionados | Baldas con el título de sección de BitChord y sus tarjetas (150 dp; 248 dp las de vídeo) | `AuraAlbumScreen.kt`, `AuraRelatedShelf.kt` | Mismo contenido, menús y «Ver todo» |
| Lista online (YouTube Music): Reproducir, Aleatorio, Guardar, «Aleatorio mejorado», «E» | Fila de BitChord: Aleatorio · Reproducir · Guardar; «Aleatorio mejorado» debajo | `AuraOnlinePlaylistScreen.kt` | `OPL_SHUFFLE`, `OPL_PLAY`, `OPL_SAVE` |
| Lista online: Buscar dentro, Descargar, Compartir, ⋯ | Píldora de arriba: Buscar/Cerrar · Descargar · Compartir · ⋯. Buscar abre el campo de BitChord justo bajo la cabecera | `AuraOnlinePlaylistScreen.kt` | `OPL_SEARCH`, `OPL_DOWNLOAD`, `OPL_SHARE`, `OPL_MENU`. Descargar carga la lista completa antes de abrir la hoja, como antes |
| Listas de Spotify / Apple Music: Reproducir, Aleatorio, Guardar, origen, «E» | Aleatorio · Reproducir · Guardar (atenuado, no quitado, si la lista no se puede guardar); el origen en verde azulado y la «E» bajo los datos | `AuraExternalListScreen.kt` | `ARTITEMS_LIST_*` |
| Listas de Spotify / Apple Music: Buscar, Descargar, ⋯ | Píldora de arriba: Buscar/Cerrar · Descargar · ⋯ | `AuraExternalListScreen.kt` | — |
| Tus listas: Reproducir, Aleatorio (pulsación larga: «Mezcla inteligente»), Descargar, «Mezcla inteligente», «Mejorar», ✎ de la portada, «Aleatorio mejorado», «Acerca de» | Píldoras Reproducir · Aleatorio y círculo Descargar; debajo «Aleatorio mejorado», el círculo de «Mezcla inteligente» y «Mejorar»; el ✎ sigue en la portada grande | `AuraBitChordReleaseLocalList.kt` | Mientras se prepara la mezcla, «Aleatorio» y «Mezcla inteligente» ignoran toques, nunca se desactivan (fila 897) |
| Tus listas: Buscar, ⋯ (editar, borrar, IA, quitar descargas…) | Píldora de arriba: Buscar/Cerrar · ⋯ (el mismo menú) | `AuraLocalPlaylistScreen.kt` | `LPL_SEARCH`, `LPL_MENU` |
| Tus listas: ordenar, candado, contador, reordenar, deslizar para quitar, selección múltiple, sugerencias, «Añadir música» | Igual que antes, bajo la cabecera | `AuraLocalPlaylistScreen.kt` | La fila de ordenar de Aura se queda (BitChord no tiene candado ni contador) |
| Me gusta, Descargadas, Más escuchadas, Caché, listas automáticas | Píldoras Reproducir · Aleatorio, «Aleatorio mejorado», «Acerca de»; Buscar y ⋯ en la píldora de arriba | `AuraCollectionScreens.kt` | `COLL_PLAY`, `COLL_SEARCH`, `COLL_MORE` |
| Filas de canciones (todas estas páginas) | Fila de BitChord: número (álbum) o portada de 52 dp (listas), título y artista, a la derecha «E» delante del título, ✓ reproducida, biblioteca, me gusta, descargada, calidad, duración y ⋯ | `AuraBitChordRelease.kt` (`AuraBitChordTrackRow`) llamado desde `AuraContent.kt` | Pulsación larga, deslizar, selección y barras de «sonando» como antes |
| Ventana ancha de dos columnas (tableta, plegable abierto; fila 876) | También con el diseño de BitChord: la cabecera (portada, título, botones, «Acerca de») en la columna izquierda, que no se desplaza, y las canciones y baldas en la derecha. Con portada animada, la franja de arriba no desenfoca mientras se ve la cabecera (batería) | `AuraDetailColumns.kt` y las páginas de arriba | Mientras se busca, la lista pasa a una columna como antes |
| Vista ancha con columnas de canción (Título · Álbum · Duración) | Las filas de canción siguen siendo las de Aura (con sus columnas); la cabecera, la barra y las baldas sí son las de BitChord | `AuraContent.kt` (`rememberAuraTrackColumns`) | — |
| Interruptor apagado · TV y coche · reproductor · Buscar | Sin cambios | — | — |
| Página del artista | Sin cambios en esta fila (la lleva otra fila) | — | — |

## Anexo 2026-12-09 (fila 1040): «Acerca de» del álbum con su fuente de Wikipedia y «Lo que dijo la crítica» — solo se añade, no se quitó ni se ocultó nada

| Nombre (ES) | Dónde | archivo | Tipo | Condicional |
|---|---|---|---|---|
| **«Fuente: Wikipedia (CC BY-SA)»** bajo «Acerca de este álbum»; **tocarla abre el artículo** | Álbum / EP / sencillo > Acerca de (móvil, tableta y plegable; diseño nuevo y anterior). TV sin cambios | `AuraAlbumScreen.kt` (`AlbumWikipediaSourceLine`) · `AlbumViewModel.kt` | texto informativo / enlace | solo si el texto mostrado es el de Wikipedia |
| Tarjeta **«Lo que dijo la crítica»**: puntuación (la que el propio medio citado le dio, p. ej. «Jesus Freak Hideout · 4/5»; si no está, la agregada «Metacritic · 90/100»; si tampoco, sin línea de puntuación), la cita entre comillas (hasta ~280 caracteres; traducida como «Acerca de», con «Traducido del … · Ver original»), «— crítico, medio» y **«Crítica citada en Wikipedia · CC BY-SA 4.0 · Ver artículo»** (tocar abre el artículo) | Álbum / EP / sencillo, bajo «Acerca de» (móvil, tableta y plegable; diseño nuevo y anterior). TV sin cambios | `AuraAlbumScreen.kt` (`AlbumCriticsCard`) · `utils/WikipediaCriticReception.kt` · `Wikipedia.kt` | informativo / enlace | solo si el artículo de Wikipedia del álbum (idioma de la app, si no inglés) tiene una sección de recepción legible |
| «Acerca de» del álbum: ya no se pide la descripción a la API de Apple con el token de su reproductor web (último paso) | — | `AlbumViewModel.kt` | — | el orden YouTube ▸ Wikipedia ▸ notas públicas de Apple no cambia |

## Anexo 2026-12-09 (fila 1044): artista, álbum y listas con su propia distribución y botones de cristal; listas de YouTube Music y tuyas con la portada grande de las de Spotify — orden del dueño (no se quitó ni se ocultó nada)

> **Fila 1080 (2026-12-12):** con el diseño nuevo, las listas y colecciones ya no usan la portada grande de este anexo: usan la página del álbum (portada en funda). El artista sigue como aquí.

Dueño (2026-12-09), con capturas: «Estos estilos me gustan más… adapta esos diseños al nuevo estilo con el cristal líquido que ya tienes. Y así como muestra los marcos de Spotify en pantalla completa de sus playlists, así mismo las quiero para las de YouTube Music»; preguntado: «Mismo diseño, botones de cristal» y «Portada grande arriba» (también en sus listas de Aura). Solo con el diseño nuevo; el interruptor apagado, la TV, el coche, el reproductor y Buscar, sin cambios. Sustituye, con el diseño nuevo, la página del artista de las filas 1025 / 1029 y todas las páginas de la fila 1030 (las colecciones, desde la revisión).

| Elemento | Diseño nuevo | Archivo | ¿Sigue al alcance? |
|---|---|---|---|
| Artista: portada grande que se funde, nombre, «Suscriptores», «oyentes mensuales», «oyentes mensuales en Spotify», «Acerca de» + «Mostrar más», Suscrito · Radio · Aleatorio, baldas | En el mismo sitio y orden que con el interruptor apagado; los tres contadores con el cristal de los controles de arriba; Suscrito y Aleatorio con el cristal de los botones (fila 1024); **Radio**, el principal, con el **cristal de acento** (el degradado de acento con el borde de luz del cristal). Artista local (sin página de YouTube): **Suscrito · Reproducir · Aleatorio**, con Reproducir (`ART_PLAY`, sus canciones en orden) como principal; con el interruptor apagado, Suscrito · Aleatorio como antes. Baldas con los tamaños del Inicio nuevo (fila 1021). Barra superior: atrás y Compartir, sin título al desplazar. **Fila 1050:** la portada se desenfoca **arriba** (bajo la barra de estado y la de arriba) y abajo solo se funde con la página (sin desenfoque abajo); bajo la portada (teléfono y dos columnas) el nombre va **centrado** con la letra de la cabecera de BitChord y los contadores pasan de píldoras a **líneas centradas** (suscriptores; debajo, oyentes mensuales de YouTube y de Spotify), con sus mismos ajustes; la cabecera ancha de tableta sigue con píldoras | `AuraArtistScreen.kt` (`val bitChord = false`, `localPlay` / `ownRowPlay`, `AuraArtistStatChip`, `topBlur`, `centred`) | sí, todo; mismas acciones y registros |
| Álbum / EP / single: portada que se funde, título, artista, línea técnica, «Aleatorio mejorado», ♥, descarga, Reproducir, aleatorio, «Acerca de», canciones, baldas | **Sustituida por la fila 1049 (beta8):** con el diseño nuevo vuelve la página de BitChord de la fila 1030 (ver su tabla; mismas funciones). Antes: mismo sitio y orden que con el interruptor apagado; «Aleatorio mejorado» de cristal; ♥, descarga y aleatorio con el cristal de los botones; **Reproducir** con el cristal de acento | `AuraAlbumScreen.kt` (`AuraDetailActionButton`) · `EnhancedShuffleIndicator.kt` (`glass`) | sí, todo |
| Listas de Spotify / Apple Music | Mismo sitio y orden que con el interruptor apagado (la de las capturas); Aleatorio y círculos ♥ / descarga / buscar / ⋯ de cristal; **Reproducir** con el cristal de acento | `AuraExternalListScreen.kt` · `AuraCollectionScreens.kt` (`AuraHeaderButton`, `AuraHeaderCircleButton`) | sí, todo |
| Lista de YouTube Music: cabecera (teléfono y dos columnas) | **La portada grande de la página de Spotify**: a lo ancho, entera, con su paralaje, fundida con la página y bajo la barra de estado. **Fila 1049 (beta8): nunca con el marco** — siempre la portada de la lista, aunque la lista lleve marco en las tarjetas (lo que sigue sobre el marco entero ya no se dibuja). Antes: si la lista lleva el marco: el marco entero a lo ancho, sin desvanecer ni desenfocar, con su color bajo la barra de arriba y fundido con la página por debajo; al desplazar se desvanece antes de llegar al título, por encima de su propio fundido; sobre un marco claro, los iconos de la barra de estado pasan a oscuros mientras se ve (solo con Liquid Glass activado; claros en modo selección, con el reproductor desplegado y al desplazar); debajo, centrados, el nombre, el autor, «N canciones • h:mm:ss» y los mismos botones de siempre (Aleatorio, Reproducir, «Aleatorio mejorado», ♥ / Guardar, descarga, buscar, Compartir, ⋯) de cristal. La cabecera ancha de tableta no cambia de dibujo (fila 1049, revisión: con el diseño nuevo tampoco lleva el marco; su portada o el mosaico) | `AuraOnlinePlaylistScreen.kt` (`newDesignHero`) | sí, todo (Compartir se queda) |
| Tus listas de Aura: cabecera | La misma portada grande (**fila 1049, beta8: nunca el marco**; su portada, o el mosaico de sus canciones, como las listas sin marco), con el ✎ «Cambiar portada» abajo a la derecha **siempre visible** (antes quedaba dentro del fundido, casi transparente, también con el diseño anterior; al desplazar, cuando la portada baja del 25 % de opacidad, el ✎ se va con ella y deja de responder); nombre, número de canciones y duración; Reproducir, Aleatorio (pulsación larga: «Mezcla inteligente»), buscar, descarga, «Mezcla inteligente», ⋯ (editar, borrar, IA, quitar descargas…), «Mejorar», ✎, ordenar, candado, sincronizar, reordenar, deslizar, selección, sugerencias y «Añadir música», en el mismo sitio que con el interruptor apagado | `AuraLocalPlaylistScreen.kt` (`newDesignHero`) | sí, todo |
| Título en la barra de arriba al desplazar (estas páginas) | No entra con el diseño nuevo (fila 1037); sí «N seleccionadas» en selección y el nombre de una lista que aún no tiene cabecera | `AuraAlbumScreen.kt` (`AuraDetailTopBar`) | el nombre sigue en la cabecera |
| Tableta / plegable abierto | Con el diseño nuevo, la cabecera ancha de dos columnas de la fila 497 / 876 (como con el interruptor apagado) con los botones de cristal, en lugar de la de BitChord | las mismas | sí |
| Me gusta, Descargadas, Más escuchadas, Caché, listas automáticas (revisión) | Su propia cabecera, como tus listas: portada grande (o mosaico) que se funde, nombre, «N canciones • duración», «Aleatorio mejorado» de cristal, Aleatorio · **Reproducir** (cristal de acento), buscar y ⋯ de cristal, «Acerca de»; ordenar, tarjetas extra (p. ej. Descargado), deslizar para actualizar, selección y buscar dentro, donde estaban con el interruptor apagado. Ya no la página de BitChord de la fila 1030 | `AuraCollectionScreens.kt` (`AuraCollectionHeader`) | sí, todo (`COLL_PLAY`, `COLL_SEARCH`, `COLL_MORE`) |

## Anexo 2026-12-09 (fila 1045): botones del minirreproductor como los de BitChord, y la barra de abajo en todas las páginas — no se perdió nada: lo que sale del mini está en la barra, en el gesto o en el reproductor

Diseño nuevo en el **teléfono** (y tableta sin ventana ancha). La ventana ancha, la TV, el coche y el interruptor apagado, igual que antes. Corrige las filas «Minirreproductor» de las tablas de las filas 1023 y 1027 de arriba.

| Elemento | Antes | Ahora | Archivo | ¿Sigue al alcance? |
|---|---|---|---|---|
| Botones del minirreproductor (con y sin la barra de cristal) | anterior · play / pausa · siguiente (· inicio donde no hay barra) | **play / pausa · siguiente**, como BitChord; plegado, solo play / pausa (como antes) | `AuraShell.kt` (`AuraMiniPlayer`, `bitChordTransport`) | **Anterior**: deslizar el mini a la derecha (si «Deslizar para cambiar» está activado) y el reproductor a pantalla completa. **Inicio**: la pestaña Inicio de la barra, que ahora está en todas las páginas (abajo) |
| Play / pausa | cambio de icono instantáneo | el triángulo se parte y se transforma en las dos barras (y al revés) con el pequeño «latido» de BitChord; solo mientras se ve el mini | `AuraBitChordMiniMotion.kt` (`auraPlayPauseMorph`) | mismas acciones (invitado de «Escuchar juntos» = silenciar, sin animación; Cast; reiniciar al acabar) |
| Siguiente | — | al tocarlo, la flecha de delante se encoge, la de detrás avanza y aparece una nueva (600 ms), como BitChord | `AuraBitChordMiniMotion.kt` (`auraSkipConveyor`) | igual; deshabilitado como antes si no hay siguiente o como invitado |
| Mientras carga (búfer) | icono de play | una rueda en su lugar (22 dp), como BitChord; tocarla pausa / reanuda como el botón y TalkBack dice «Cargando» | `AuraShell.kt` | sí; con Cast o como invitado, el botón de siempre |
| «Anterior» con TalkBack | botón «Anterior» del mini | acción «Anterior» (y «Siguiente») de la píldora en el menú de acciones de TalkBack | `AuraShell.kt` | sí |
| Tamaño de todo el minirreproductor («esa barra la siento muy delgada» = «todo el mini reproductor») | barra de 56 dp con portada de 40 dp; con la barra de cristal, 48 dp con portada de 30 dp, texto 13 / 12 sp y play 29 dp (24 plegado) | **64 dp en todas sus variantes** (con o sin cristal, plegado incluido), más alto que el de BitChord (56 dp): portada de 48 dp con esquina de 8 dp (16:9 con vídeo), título / artista 16 / 14 sp, play 32 dp, siguiente 26 dp. Descansa 8 dp por encima de la barra y las páginas reservan esos 7 dp más abajo, así la última fila, los botones flotantes y los avisos no quedan tapados | `AuraShell.kt`, `AuraNavFold.kt`, `MainActivity.kt` | sí; en teléfonos de menos de 368 dp de ancho la barra ya no se pliega al desplazar (se queda desplegada, como en la beta5) |
| Barra de abajo (Inicio, Novedades, Biblioteca, Buscar, Juntos) | solo en las pestañas; oculta en artistas, álbumes, listas, Ajustes, historial… | **en todas las páginas**, como BitChord; el mini queda encima de ella. Ninguna pestaña marcada fuera de su pestaña; tocar una lleva a su raíz (Inicio, a Inicio siempre). En esas páginas también se pliega al desplazar (Ajustes incluido) | `MainActivity.kt` (`navBarShown`) | se oculta solo en las pantallas que ocupan toda la ventana (primer arranque, actualización, modo ambiente, inicio de sesión de YouTube y Spotify, y en el teléfono «Tu año en Aura», cuyas historias conservan toda la altura), y ahí el mini conserva su botón de Inicio. Auto-EQ y Tema dejan sitio a la barra y al mini al final de su lista |
| Línea de progreso del mini, Cast, «SIN CONEXIÓN», error, miniatura 16:9 del vídeo, deslizar para cambiar, tocar para abrir, tirar hacia arriba | — | sin cambios (BitChord no tiene la línea de progreso; se conserva) | `AuraShell.kt` | sí |

## Anexo 2026-12-09 (fila 1052): Novedades al estilo de la pestaña «Novedades» de Apple Music — no se quitó ni se ocultó nada; solo cambia cómo se ordena

Dueño (2026-12-09): «En Radar de novedades siento que sería bueno un rediseño allí, siempre manteniendo la estética de Apple Music»; eligió arriba un estreno destacado grande y debajo filas que se desplazan de lado por tipo, con portadas grandes y la fecha de salida, y «Ver todo» en cada fila. Solo con el diseño nuevo (`rememberAuraNewHomeScale()`) en el **teléfono** (no ventana ancha); **apagado, TV, coche y ventana ancha (plegable abierto, tableta: placa destacada, «Más estrenos» en carrusel y «Lanzamientos recientes») = exactamente como antes**.

| Elemento (antes) | Ahora (diseño nuevo) | Archivo | ¿Sigue al alcance? |
|---|---|---|---|
| Portada destacada (placa de cristal con la portada, tipo, título, artista, «Hoy»/año, Reproducir / Abrir / ⋯) | En el teléfono: «NUEVO · ÁLBUM/EP/SENCILLO», título y artista encima de una portada grande a todo el ancho (esquinas de 12 dp; con el teléfono en horizontal, de 320 dp y centrada), debajo la edad y la fecha de salida («Esta semana · 4 dic 2026»; el año en las filas de YouTube) y los mismos Reproducir / Pausa, Abrir y ⋯. En ventana ancha, sin cambios | `AuraNovedadesScreen.kt` `NovedadesFeatured` | sí: tocar la portada abre, el artista lleva a su página (o a buscarlo por nombre), ⋯ abre el menú con «No recomendar» y su aviso; se marca vista al estar en pantalla |
| «Más estrenos» y «Lanzamientos recientes» (teléfono) | Una fila por tipo, en este orden: **Álbumes**, **EP**, **Sencillos** (el radar no trae vídeos), con todos los estrenos menos el destacado, en el orden del radar. Tarjetas de 170 dp (con el tamaño del usuario), título, artista y la fecha de salida debajo; la edad («Hoy», «Esta semana»…) sobre la portada; una fila con uno o dos estrenos se dibuja igual (como rejilla) | `AuraNovedadesScreen.kt` (`kindRows`, `NovedadesReleaseCard`) · `NovedadesShelves.kt` (`byKind`) | sí: tocar abre el lanzamiento, pulsación larga abre su menú («No recomendar» con su aviso incluido); cada tarjeta se marca vista al estar en pantalla, como antes |
| «Ver todo» / «Ver menos» de cada estante | El de cada fila: abre esa fila como rejilla de BitChord (2 a 5 columnas) en su sitio y «Ver menos» la cierra | `AuraNovedadesScreen.kt` `novedadesShelf` | sí |
| Píldora de tipo sobre cada tarjeta (Álbum / EP / Sencillo) | El tipo es el título de la fila; la portada lleva solo la edad | ídem | sí: el tipo sigue escrito (título de la fila) |
| Título y barra, filtros por tipo, «Radar de novedades» (abrir y reproducir la lista), «Próximamente» (con «Guardar al estrenarse» e «Ir al artista»), «Lanzamientos por género», actualizar tirando, «Reintentar», «Estás al día» / «Aún no hay novedades», sin conexión, esqueleto | Sin cambios | `AuraNovedadesScreen.kt` | sí |

## Anexo 2026-12-10 (fila 1069): la página del artista con el orden y los tamaños de Apple Music — no se quitó ni se ocultó nada; se añade «Álbumes imprescindibles»

Dueño (beta9): «Cuando entre a un artista quiero ese orden y esos tamaños de todos los elementos. Eso lo estoy sacando de Apple Music»; después, «nunca más pequeño que hoy», los artistas similares redondos como en Apple y «Álbumes imprescindibles» / «Más para escuchar» desde la página de Apple que Aura ya descarga. Solo con el diseño nuevo en el **teléfono** (panel estrecho); **tableta, panel ancho, TV, coche y el diseño anterior = exactamente como antes**. La cabecera (foto, Canvas, título, botones) no cambia.

| Elemento | Antes | Ahora (teléfono, diseño nuevo) | Archivo | ¿Sigue al alcance? |
|---|---|---|---|---|
| Orden de las secciones | Top canciones, Último lanzamiento, Álbumes, Vídeos, Listas, Sencillos y EP, En vivo, Recopilaciones, Aparece en, Similares | Top canciones, Último lanzamiento, **Álbumes imprescindibles** (nuevo), Álbumes, **Sencillos y EP**, Videos musicales, Listas, En vivo, Recopilaciones, Aparece en, Similares; «Tu biblioteca» sigue tras álbumes y vídeos; las secciones sin equivalente en Apple siguen al final, como antes | `AuraArtistAppleLayout.kt`, `AuraArtistScreen.kt` | sí, todas, con su «Ver todo» |
| Portadas de álbumes, sencillos, listas, recopilaciones y «Aparece en» | 150 dp | 165 dp (14 dp entre tarjetas, como antes) | `AuraArtistAppleLayout.kt` | sí |
| Videos musicales | 248 dp de ancho | 342 dp | ídem | sí |
| Top canciones | páginas de 4 filas de 66 dp, portada de 50 dp | sin cambios | `AuraArtistScreen.kt` | sí |
| Títulos de sección | «›» al borde derecho | «›» justo tras el título, de su color (sigue abriendo «Ver todo» al tocar toda la fila) | `AuraContent.kt` `AuraSectionHeader(chevronAfterTitle)` | sí |
| Artistas similares | cuadrado redondeado de 150 dp, nombre y oyentes a la izquierda | **círculo** de 150 dp con el nombre y los oyentes centrados; su «Ver todo» sigue en cuadrado | `AuraArtistItemsScreen.kt` `AuraSimilarArtistCard(round)` | sí: tocar abre el artista, pulsación larga su menú |
| **Álbumes imprescindibles** (nuevo) | — | filas con portada de 102 dp, título, la nota de Apple en una línea y «›», tras Top canciones; solo los álbumes que la página ya muestra (sin búsquedas ni filas que no abran nada); sin datos de Apple, no sale | `AppleMusicArtistPage.kt`, `ArtistExtraSources.kt` `essentialItems`, `AuraArtistAppleLayout.kt` | tocar abre el álbum, pulsación larga su menú |
| «Más para escuchar» de Apple | — | no se añade: Apple solo pone ahí emisoras de radio de Apple Music, que Aura no puede abrir | — | — |
| Canvas, «Acerca de», oyentes / suscriptores, radio, aleatorio, seguir, «Tu biblioteca», «Último lanzamiento», lo añadido de Deezer / Spotify / Apple | — | sin cambios, en su sitio | `AuraArtistScreen.kt` | sí |

## Anexo 2026-12-12 (fila 1082): contenido sugerido siempre al final de álbumes, EP, sencillos, listas y colecciones — se añade, no se quitó ni se ocultó nada

Dueño (2026-12-12): «Al final de las listas, álbumes, EP, sencillos siempre tiene que haber abajo de ellos contenido sugerido, ya sea de
listas propias o externas»; elegido «Mezcla de todo». Solo con el diseño nuevo en el teléfono; diseño anterior, TV y coche sin cambios.
Los estantes que cada página ya tenía siguen en su sitio y en su orden.

| Pantalla | Qué se añade al final |
|---|---|
| Álbum, EP, sencillo; lista de YouTube Music; lista tuya o seguida; lista de Spotify / Apple Music | Si la página no trae ya sugerencias propias: «También te puede gustar» de YouTube Music (listas, álbumes y artistas parecidos a su primera canción; no sin conexión ni con Ahorro de datos). Siempre: «Seguir escuchando», tus listas con canciones, las últimas cambiadas primero; tocar una abre tu lista |
| Me gusta, Descargadas, Más escuchadas, Caché, listas automáticas | Los dos estantes de arriba («También te puede gustar» y «Seguir escuchando») |

> **Filas 1083 y 1084 (2026-12-12):** «Elige un país» de la Radio se abre en la misma hoja de cristal que los menús ⋯ (mismo
> contenido). En «Próximamente», «Guardar al estrenarse» e «Ir al artista» siguen los dos, ahora en una fila de botones bajo la
> tarjeta: «＋ Guardar» / «✓ Guardado» y el artista como botón redondo (el lector de pantalla dice la acción completa).

> **Fila 1090 (2026-12-12), Biblioteca ▸ Listas con el diseño nuevo:** en cuadrícula, tres columnas en el teléfono (cuatro con
> «Pequeño») y, arriba, la tarjeta **«La que más escuchas»** (la lista cuyas canciones más sonaron en 30 días; tocarla abre la
> lista, la pulsación larga da su menú y **«Reproducir»** la pone en orden; no sale sin escuchas, ni al filtrar por nombre, ni a
> un invitado de Escuchar juntos el «Reproducir»). Esa lista sigue también en la cuadrícula. En lista (una columna), los accesos
> («Nueva lista», «Me gusta», «MP3 exportados», «Vídeos exportados») y las listas van en dos grupos de cristal con separadores y
> «›»; mismos toques y pulsación larga. Nada se quita: los accesos siguen en ambas vistas, y en la tableta (dos o tres columnas de
> filas) la lista queda como antes.

> **Fila 1091 (2026-12-12), marcos de las listas de YouTube Music y de Aura («A · Pila»):** el color de la lista en degradado, su
> portada centrada arriba sobre dos copias giradas, el nombre abajo a la izquierda y la marca de Aura arriba a la derecha. Las
> mismas listas llevan el marco que antes; nada se quita (nombre, marca y ✎ siguen).

> **Fila 1105 (2026-12-12), Radio con el diseño nuevo — el dueño eligió «C · Dial»:** de arriba abajo, «Radio» y la píldora de
> cuenta, «Buscar estaciones», las seis categorías (Popular, Música, Rock, Jazz, Noticias, Mundial) en UN selector de cristal
> (icono sobre el nombre, la elegida en verde) en lugar de los mosaicos de color; con «Mundial», la fila «País: …» («Mundial por
> país · toca para cambiarlo», «›») abre la misma hoja «Elige un país» (con «Buscar países») que el chip de antes;
> «ESTACIONES FAVORITAS» y «ESTACIONES · <país o categoría>» como grupos de cristal con separadores (logo, nombre,
> «país · códec / kbps», la que suena en acento con las barras, corazón); «ESCUCHADAS RECIENTEMENTE» como tira de logos con el
> nombre debajo, **ahora también cuando hay favoritas** (elección del dueño), con el corazón y las barras como insignias en el
> logo. No se quita nada: buscar oculta lo de arriba como antes, cargando, error con «Reintentar», «No se encontraron
> resultados», más emisoras al final, el invitado sin reproducir. Diseño anterior, TV y coche sin cambios.
> **Fila 1103 (2026-12-12), «Tu año en Aura» / «Tu mes», página en el teléfono («B · Panel de cifras»):** arriba, el título
> grande «Tu año en Aura AAAA» (o «Tu mes en Aura …») con el **✕** a su lado; la tarjeta grande es ahora una tarjeta cálida con
> «Descubre la banda sonora de tu año/mes.», las caras de tus artistas, **«▶ ¡Vamos allá!»** (abre las historias desde la primera)
> y un collage de tus portadas. Los seis accesos siguen, como baldosas que enseñan su dato y abren lo mismo que antes: **Tus
> minutos** (cifra y barras por mes, o por día en «Tu mes»), **Tus artistas** (foto, nombre y tiempo del nº 1), **Tu
> personalidad** (nombre e icono), **Tus géneros** (nº 1, su porcentaje y la barra), **Canciones** (abre la lista) y **Álbumes**.
> Cada una solo si antes salía. Debajo, los mismos estantes con los mismos toques y menús; las cabeceras de artistas, álbumes y
> géneros llevan «›» (abren las historias en su tarjeta). Sin cambios: «Aún no hay suficiente música», las historias, la lista,
> la tarjeta de Inicio y la página de la TV. Nada se quita ni se oculta.
> **Fila 1104 (2026-12-12), «Tu año en Aura» ▸ historias en el estilo «B · Tipografía gigante» (orden del dueño; no se quitó
> ni se ocultó nada):** cada historia es un color plano y fuerte (una paleta fija que se repite) con letras negras o blancas,
> la cifra, el nombre del nº 1 y los títulos en letras gigantes, la etiqueta arriba en mayúsculas espaciadas y la palabra de la
> historia repetida en contorno al fondo; tablas con reglas gruesas y números grandes; en «Tus artistas más escuchados» el
> podio pasa a ser el nº 1 en grande con el bloque **«Nº 1»**, su tiempo y su foto inclinada, y del 2 al 5 en la tabla (siguen
> los cinco). Siguen las 19 historias con los mismos datos, la barra de segmentos, **Silenciar / Activar el sonido**,
> **Compartir esta tarjeta**, **✕**, la canción que suena, tocar / deslizar / mantener, el mando de la TV y, en el resumen,
> **«Compartir como imagen»** con su nota (la imagen compartida no cambia). Ya no se pinta la portada de fondo de cada
> historia ni sus colores (cambio de aspecto pedido); las portadas y fotos siguen dentro de cada historia.
> **Fila 1106 (2026-12-12), el contenido pasa bajo la barra y el mini de cristal:** en Ajustes (Apariencia, Reproductor,
> Sonido, Contenido, Privacidad, Almacenamiento, IA, Last.fm, Rendimiento, Actualizaciones, Romanización, Ocultos, Cuentas,
> Nube, Copia de seguridad, Opiniones, Acerca de, Estado de servicios, Tu gusto, Limpiar suscripciones, Sincronizar con YouTube
> Music, Vincular TV, Servicios de Aura, Sincronizar dispositivos, Eliminaciones retenidas, Escuchar juntos, Descifrado de
> YouTube), Novedades de la versión, Importar de Spotify y Radar de novedades, la página ya no se corta encima de la barra y el mini:
> se desplaza por debajo de su cristal y, al final, la última fila queda entera encima, como antes. No se quita, oculta ni mueve
> ningún elemento. Sin cambio: el índice de Ajustes (pendiente de decisión), Registros, Términos y privacidad, Wrapped y el
> ecualizador.
> **Fila 1109 (2026-12-12), «Sin conexión» con el diseño nuevo en el teléfono — el dueño eligió «C · Dial»:** de arriba abajo,
> «Sin conexión» y «N CANCIONES DISPONIBLES», el buscador de siempre; «ESTADO» como grupo de cristal con «Modo sin conexión» /
> «Solo descargas…» (o el aviso del modo automático) y debajo la fila **«Volver online ›»** (o **«Reintentar en línea»** en
> automático con red); «ESCUCHAR» con **Reproducir todo** (N canciones), **Aleatorio** (De todo lo disponible), **Mis descargas**
> (N canciones ›) y **Almacenamiento** (tamaño ›); «ÁLBUMES DESCARGADOS N» y «LISTAS DESCARGADAS N» como filas (portada, nombre,
> «N canciones» o «X de Y descargadas» con barra, ▶ que reproduce lo descargado; tocar abre el álbum o la lista); «ESCUCHADO
> RECIENTEMENTE ▶» con tarjetas pequeñas; «CANCIONES DESCARGADAS», «EN CACHÉ», «MP3 EXPORTADOS» y «VÍDEOS EXPORTADOS», cada uno con
> su cuenta y ▶, sus canciones en un grupo (mismos toques, menú ⋯ y pulsación larga, corazón, «E», calidad, duración, deslizar a
> la cola). Nada se quita: buscar sigue igual, el estado vacío con «Volver online para descargar música» también. Diseño anterior,
> TV, coche y ventana ancha (dos columnas) sin cambios.

> **Fila 1108 (2026-12-12), Historial con el diseño nuevo en el teléfono — el dueño eligió «C · Ajustes / Dial»:** arriba, Atrás
> y Buscar flotantes y el título grande **«Historial»**; **Local / Remoto** (Remoto solo con sesión) con **«N canciones»** en la
> misma línea; **Día · Semana · Mes · Año** en un selector de cristal (la elegida en blanco); **‹ Hoy / «Sábado, 12 dic.» ›** en
> una caja de cristal (› apagado en el periodo actual); **RESUMEN** con las cinco cifras (Escuchado, Reproducciones, Canciones,
> Artistas, Álbumes) en filas con su icono de color; **LO MÁS ESCUCHADO** (canción ▶ la reproduce, artista › abre su página,
> álbum; con su tiempo); el gráfico (por hora / día de la semana / día del mes / mes) en una caja de cristal con el pico en
> acento; cada día con su cabecera fija («HOY · N canciones») y sus canciones en un grupo de cristal: portada, «E», título,
> artista, ♥, la insignia de calidad (en gris), duración y **⋯** (menú con «Eliminar del historial»); tocar = reproducir,
> pulsación larga = selección, deslizar a la cola, botón **Aleatorio**. Al bajar, la barra no enseña título (fila 1037). En selección o búsqueda vuelve la barra de siempre: **✕**, **«N seleccionadas»**, **Seleccionar todo**,
> **⋯** (Reproducir, Aleatorio, A continuación, Cola, Lista, Me gusta, Descargar) y el campo **Buscar** (mira todo el
> historial y oculta el panel). Remoto conserva sus filas, su ⋯ y su pulsación larga. Textos de vacío y cargando, como antes.
> Tableta / ventana ancha, TV, coche y diseño anterior sin cambios. Nada se quita ni se oculta.

> **Fila 1107 (2026-12-12), Inicio con el diseño nuevo en el teléfono — el dueño eligió «C · Revista»:** arriba sigue la foto
> «Tu sonido de hoy», ahora algo más baja (45 % del alto), con la píldora de cuenta y sus cuatro acciones, los chips de cristal,
> la marca y el saludo donde estaban. Debajo, por orden: **«Pedir música»** (la misma barra), los cuatro accesos **Me gusta ·
> Descargas · Top · Sorpréndeme** con su cuenta en UN selector de cristal como el de la Radio (mismos destinos; Sorpréndeme sigue
> cancelando mientras elige), las **fijadas en inicio** como píldoras con chincheta debajo (toque y pulsación larga iguales) y
> **«Tu año en Aura»** como panel de cifras (minutos, artistas, género, personalidad; una cifra que no hay no sale) con
> **«▶ ¡Vamos allá!»** y **✕** (mismo periodo, mismo umbral, mismo «ocultar este año»). Al bajar, «Destacados para ti» con
> «Reproducir todo» sigue siendo la primera balda; los títulos de las baldas van en versalitas grises pequeñas (con «Ver todo» /
> «Ver menos» como antes) y las canciones de Inicio van en grupos de cristal de cuatro filas; el resto de baldas, igual y en el
> mismo orden. Sin cambios: la página de cada chip de ánimo (toma el mismo estilo de títulos y filas), «Sincronizando», Inicio
> vacío, esqueleto, sin internet, sin conexión, deslizar para actualizar. Tableta, ventana ancha, TV, coche y diseño anterior
> no cambian. Nada se quita ni se oculta.
