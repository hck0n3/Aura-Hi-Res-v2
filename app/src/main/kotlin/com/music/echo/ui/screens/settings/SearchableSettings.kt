package iad1tya.echo.music.ui.screens.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import iad1tya.echo.music.R
import iad1tya.echo.music.utils.OpenLinkServices

// Central, de-branded settings-search index (adapted from upstream commit e244ac9).
//
// Each Triple is (settingLabel, sectionLabel, destinationRoute). SettingsScreen filters this list by
// the search query and appends the matches as navigable results. Labels come from the SAME string
// resources the fork's settings screens actually reference, so every entry compiles and routes to a
// real, registered screen.
//
// JUMP KEY (P22D): a result opens its screen scrolled to the row and flashes it. The key that finds the
// row is the entry's TITLE -- the same string the destination renders -- so the GHOST-ENTRY RULE below is
// also what makes the jump land. See ui/utils/SettingsSearchJump.kt; a title not on screen degrades to
// opening the screen at the top.
// GHOST-ENTRY RULE (0.6.14x anti-placebo pass): a row here is a PROMISE that the text is visible on
// the destination screen. If a control is deleted, its row MUST go too, or the user searches it, finds
// it, navigates -- and it is not there. Removed on that basis: last_fm_send_likes (the switch is
// deliberately not shipped, see LastFMSettingsScreen), and the Listen Together create/join-room rows
// (those dialogs were unreachable dead code; the live flows live in ListenTogetherScreen / PlayerMenu
// and are indexed under their own screens).
//
// DUPLICATE RULE: a result renders as title + section only, so two rows with the SAME title AND the
// SAME section are indistinguishable. Removed four such pairs (Ecualizador, Predeterminado, Ondulado,
// Aura Hi-Res Update). Same title under DIFFERENT sections is fine and kept -- the section tells them
// apart ("Otros" x4, "Copiar" x2, ...).
//
// DESCRIPTION ROWS ARE KEPT ON PURPOSE: rows whose text is a setting's subtitle ("Salta patrocinios,
// autopromocion ...") are how a user finds a setting by what it DOES rather than by its name. They
// route to a real screen where that exact text is on display, so they are not ghosts. Dialog bodies and
// conditional subtitles are kept for the same reason -- they are one tap from the row they describe.
//
// ---------------------------------------------------------------------------------------------------
// 0.6.14x "Interfaz nueva" pass -- three more rules, 21 rows removed (388 -> 367):
//
// INDEX-ECHO RULE (new): SettingsScreen renders its own 17 index rows FIRST and then appends the
// matches from this list. A row here whose title AND route are identical to one of those 17 therefore
// draws the same destination twice, one above the other, and the second one looks like a bug. Removed
// 11: Cuentas, Scrobbling, Rendimiento, Apariencia, Contenido, Traduccion de letras con IA,
// Almacenamiento, Privacidad, Copias de seguridad y restauracion, Acerca de, Registros. Their
// destinations stay reachable -- they are the top-level rows.
// NOT removed: listen_together -> "settings/integrations/listen_together". Same title, DIFFERENT route
// (the index row goes to the Listen Together MAIN screen), and it is the only entry that reaches the
// Listen Together settings screen at all.
//
// NON-TEXT RULE (new): a row must be a control or a caption the user can READ on the destination, not
// an accessibility label, an unformatted format string, a toast, an error or an empty state. Removed
// 9: cd_back ("Atras", a contentDescription), cd_palette_item ("Paleta %1$s", rendered raw),
// sensitivity_percentage ("%1$d%%", rendered raw), copied_to_clipboard + export_directory_picker_-
// unavailable (toasts), no_logs_yet + listen_together_no_logs (empty states), app_name (the app's own
// name is not a setting), and R.string.settings under Listen Together (a bare "Ajustes" row).
// Also removed "Ecualizador grafico": that string exists nowhere but here -- the row on
// settings/sound is titled echo_equalizer ("Ecualizador"), which is already indexed.
// CORRECTION (anti-placebo follow-up): that removal took the LAST row pointing at settings/equalizer
// with it, so searching the equalizer could no longer reach the equalizer screen -- with either UI. A
// row titled with the screen's own title (echo_equalizer) under the section "Ecualizador" is back
// below. A destination that exists and is registered must stay reachable from this index.
//
// SECTION-NAME RULE (new): the section is the only thing that tells two same-titled results apart, so
// it must be Spanish and unambiguous. "Listen Together" -> "Ajustes de Escuchar juntos" (21 rows), so a
// result reads "<ajuste> / Ajustes de Escuchar juntos" and is clearly not the main Escuchar juntos
// screen. That screen had NO index row anywhere; the new Ajustes index (ui/newui/AuraSettingsScreen.kt)
// adds one inside its "Escuchar juntos" group.
//
// ---------------------------------------------------------------------------------------------------
// ORPHAN RULE: this index is a SECOND DOOR into every settings destination. The GHOST-ENTRY RULE above
// says a row is a promise that the text is usable on the destination, so the filter at the end of this
// function drops the one row the destination cannot keep: "Tema del sistema" on settings/appearance/theme,
// whose card ThemeScreen greys out because Aura is drawn dark-only (it explains why in a line of prose; a
// SEARCH hit would promise a control that cannot be operated). Liquid Glass and the mini-player background
// rows are live and stay indexed.
@Composable
fun getAllSearchableSettings(): List<Triple<String, String, String>> {
    val liquidGlassTitle = stringResource(R.string.liquid_glass)
    val followSystemThemeTitle = stringResource(R.string.dark_theme_follow_system)

    val all = listOf(
            // --- Cuentas / fork-only screens (hardcoded labels; these screens use literal titles) ---
            Triple("Cuenta de Google", "Cuentas", "settings/accounts"),
            Triple("Spotify", "Cuentas", "settings/accounts"),
            Triple("Iniciar sesión", "Cuentas", "settings/accounts"),
            Triple("Cerrar sesión", "Cuentas", "settings/accounts"),
            Triple("Conectar", "Cuentas", "settings/accounts"),
            Triple("Last.fm", "Cuentas", "settings/accounts"),
            Triple("ListenBrainz", "Cuentas", "settings/accounts"),
            Triple("Scrobbling", "Cuentas", "settings/accounts"),
            Triple(stringResource(R.string.your_youtube_playlists), "Cuentas", "settings/accounts"),
            Triple("Importar de Spotify", "Cuentas", "settings/spotify_import"),
            // --- Scrobbling (settings/lastfm) ---
            Triple(stringResource(R.string.lastfm_integration), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.enable_scrobbling), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.lastfm_now_playing), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.scrobbling_configuration), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.scrobble_min_track_duration), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.scrobble_delay_percent), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.scrobble_delay_minutes), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.listenbrainz_scrobbling), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.set_listenbrainz_token), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.listenbrainz_taste), "Scrobbling", "settings/lastfm"),
            // --- Sonido / Rendimiento extras (these screens use hardcoded Spanish titles) ---
            Triple("Auto-EQ (por auricular)", "Ecualizador", "settings/sound/autoeq"),
            Triple(stringResource(R.string.sound_safe_volume_title), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.sound_safe_volume_desc), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.sound_glue_compressor_title), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.sound_glue_compressor_desc), "Sonido y ecualización", "settings/sound"),
            // Row 902: «Modo Fidelidad».
            Triple(stringResource(R.string.fidelity_mode_title), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.fidelity_mode_desc), "Sonido y ecualización", "settings/sound"),
            // Row 920: «Graves para altavoces pequeños».
            Triple(stringResource(R.string.sound_virtual_bass_title), "Sonido y ecualización", "settings/sound"),
            // Fila 358: the Tidal switch now lives only inside the equalizer.
            Triple(stringResource(R.string.eq_tidal_signature_title), "Ecualizador", "settings/equalizer"),
            // Row 793: the de-esser's own switch, next to the Tidal one.
            Triple(stringResource(R.string.eq_de_esser_title), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_de_esser_desc), "Ecualizador", "settings/equalizer"),
            // Row 918: «Graves y agudos a volumen bajo».
            Triple(stringResource(R.string.loudness_comp_title), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.loudness_comp_desc), "Sonido y ecualización", "settings/sound"),
            // Row 1200: «Recuperar agudos».
            Triple(stringResource(R.string.high_frequency_restoration_title), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.high_frequency_restoration_desc), "Sonido y ecualización", "settings/sound"),
            Triple("Modo alto rendimiento", "Rendimiento", "settings/performance"),
            Triple("Vista dividida estilo Spotify", "Rendimiento", "settings/performance"),
            // --- Apariencia (settings/appearance) : 99 ---
            Triple(stringResource(R.string.global_haptics), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.scroll_haptics), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_text_position), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.left), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.center), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.right), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_animation_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.fade), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.glow), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.slide), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.karaoke), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.aura_new_design_title), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.aura_new_design_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music_style_letter), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.echomusic_1), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_v2_fluid), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_animation_metro), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_animation_simpmusic), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_under_cover), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_under_cover_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_text_size), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_line_spacing), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.player_buttons_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.default_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.primary_color_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.tertiary_color_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.player_background_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.follow_theme), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.gradient), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.player_background_blur), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.glow_animated), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.live_mesh), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.liquid_glass), "Apariencia", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.miniplayer_background_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.default_open_tab), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.device_form_title), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.device_form_tv_mode_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.home), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.search), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.filter_library), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.default_lib_chips), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.songs), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.artists), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.albums), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.playlists), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.filter_local), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.grid_cell_size), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.big), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.small), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.wavy), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.slim), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.slider_style_waveform), "Apariencia", "settings/appearance"), // row 1201
            Triple(stringResource(R.string.theme), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.theme_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.enable_high_refresh_rate), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.enable_high_refresh_rate_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.enable_dynamic_theme), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.mini_player), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.player), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.hide_player_thumbnail), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.hide_player_thumbnail_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.thumbnail_corner_radius), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.thumbnail_corner_radius_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.crop_album_art), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.crop_album_art_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.player_slider_style), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.enable_swipe_thumbnail), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.echomusic_canvas), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.echomusic_canvas_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.rotating_thumbnail), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.rotating_thumbnail_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_album_canvas), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_album_canvas_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_comment_button), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_comment_button_description), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.swipe_sensitivity), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_glow_effect), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_glow_effect_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music_lyrics_blur), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music_lyrics_blur_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.standard_lyrics_blur), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_click_change), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_auto_scroll), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_swipe_to_change_song), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_swipe_to_change_song_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_thumbnail_play_pause), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_thumbnail_play_pause_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.hide_status_bar_on_fullscreen), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.hide_status_bar_on_fullscreen_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.misc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.swipe_song_to_add), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.swipe_song_to_remove), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.listen_together_in_top_bar), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.listen_together_in_top_bar_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.auto_playlists), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_liked_playlist), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_downloaded_playlist), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.action_exported), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_top_playlist), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_cached_playlist), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.show_exported_videos_playlist), "Apariencia", "settings/appearance"),
            // --- Tema (settings/appearance/theme) : 28 ---
            Triple(stringResource(R.string.palette_dynamic), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_crimson), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_rose), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_purple), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_deep_purple), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_indigo), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_blue), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_sky_blue), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_cyan), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_teal), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_green), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_light_green), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_lime), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_yellow), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_amber), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_orange), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_deep_orange), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_brown), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_grey), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_blue_grey), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_colors), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_mode), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.dark_theme_follow_system), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.color_palette), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_reset), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_reset_desc), "Tema", "settings/appearance/theme"),
            // --- Contenido (settings/content) : 53 ---
            Triple(stringResource(R.string.config_proxy), "Contenido", "settings/content"),
            Triple(stringResource(R.string.proxy_type), "Contenido", "settings/content"),
            Triple(stringResource(R.string.proxy_url), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_authentication), "Contenido", "settings/content"),
            Triple(stringResource(R.string.proxy_username), "Contenido", "settings/content"),
            Triple(stringResource(R.string.proxy_password), "Contenido", "settings/content"),
            Triple(stringResource(R.string.content_language), "Contenido", "settings/content"),
            Triple(stringResource(R.string.system_default), "Contenido", "settings/content"),
            Triple(stringResource(R.string.content_country), "Contenido", "settings/content"),
            Triple(stringResource(R.string.app_language), "Contenido", "settings/content"),
            Triple(stringResource(R.string.lyrics_provider_priority), "Contenido", "settings/content"),
            Triple(stringResource(R.string.lyrics_provider_priority_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.set_quick_picks), "Contenido", "settings/content"),
            Triple(stringResource(R.string.quick_picks), "Contenido", "settings/content"),
            Triple(stringResource(R.string.last_song_listened), "Contenido", "settings/content"),
            Triple(stringResource(R.string.top_length), "Contenido", "settings/content"),
            Triple(stringResource(R.string.network_ip_version), "Contenido", "settings/content"),
            Triple(stringResource(R.string.ip_version_auto), "Contenido", "settings/content"),
            Triple(stringResource(R.string.ip_version_ipv4), "Contenido", "settings/content"),
            Triple(stringResource(R.string.ip_version_ipv6), "Contenido", "settings/content"),
            Triple(stringResource(R.string.general), "Contenido", "settings/content"),
            Triple(stringResource(R.string.hide_video_songs), "Contenido", "settings/content"),
            Triple(stringResource(R.string.hide_youtube_shorts), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_description), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_subscriber_count), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_monthly_listeners), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_video), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_video_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_background_video), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_artist_background_video_desc), "Contenido", "settings/content"),
            // Registry row 880: Ajustes ▸ Contenido ▸ Música local.
            Triple(stringResource(R.string.local_artist_separators), "Contenido", "settings/content"),
            Triple(stringResource(R.string.local_artist_separators_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.local_artist_exceptions), "Contenido", "settings/content"),
            Triple(stringResource(R.string.local_artist_exceptions_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.proxy), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_proxy), "Contenido", "settings/content"),
            Triple(stringResource(R.string.lyrics), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_lrclib), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_kugou), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_better_lyrics), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_better_lyrics_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_simpmusic), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_simpmusic_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.lyrics_romanization), "Contenido", "settings/content"),
            Triple(stringResource(R.string.randomize_home_order), "Contenido", "settings/content"),
            Triple(stringResource(R.string.randomize_home_order_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.weekly_discovery_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.weekly_discovery_setting_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.weekly_discovery_refresh), "Contenido", "settings/content"),
            Triple(stringResource(R.string.weekly_discovery_refresh_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.save_followed_releases_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.save_followed_releases_desc), "Contenido", "settings/content"),
            // Registry 811 (owner H6a): the «Ocultos» row of Inicio y descubrimiento.
            Triple(stringResource(R.string.hidden_items_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.hidden_items_desc), "Contenido", "settings/content"),
            // Registry row 871: favourite artists and genres (they left the welcome).
            Triple(stringResource(R.string.content_favorite_artists), "Contenido", "settings/content"),
            Triple(stringResource(R.string.content_favorite_artists_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.content_favorite_genres), "Contenido", "settings/content"),
            Triple(stringResource(R.string.content_favorite_genres_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.misc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.open_links_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.open_links_summary), "Contenido", "settings/content"),
            Triple(stringResource(R.string.open_links_youtube_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.open_links_songlink_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.logs_heading), "Contenido", "settings/content"),
            Triple(stringResource(R.string.playback_logs), "Contenido", "settings/content"),
            Triple(stringResource(R.string.playback_logs_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.service_uptime), "Contenido", "settings/content"),
            Triple(stringResource(R.string.service_uptime_desc), "Contenido", "settings/content"),
            // --- Romanizacion (settings/content/romanization) : 20 ---
            Triple(stringResource(R.string.general), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_as_main), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_japanese), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_korean), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_chinese), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_hindi), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_punjabi), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanization_cyrillic), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_russian), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_ukrainian), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_serbian), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_bulgarian), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_belarusian), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_kyrgyz), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_macedonian), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.line_by_line_option_title), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.line_by_line_option_desc), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.line_by_line_dialog_title), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.line_by_line_dialog_desc), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_romanize_title), "Romanización", "settings/content/romanization"),
            // --- Traduccion de letras IA (settings/ai) : 28 ---
            Triple(stringResource(R.string.ai_provider_openrouter_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_groq_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_openai_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_perplexity_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_gemini_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_xai_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_mistral_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_nvidia_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_deepl_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider_help), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_translation_mode), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_translation_literal), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_translation_literal_desc), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_translation_transcribed), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_translation_transcribed_desc), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_provider), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_target_language), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_api_key), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_deepl_formality), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_deepl_formality_default), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_deepl_formality_more), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_deepl_formality_less), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_base_url), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_model), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_playlist_settings_title), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_playlist_enabled_title), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_playlist_enabled_desc), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.ai_setup_guide), "Traducción de letras IA", "settings/ai"),
            Triple("Recomendado para ti (IA)", "Traducción de letras IA", "settings/ai"),
            Triple("Refrescar ahora", "Traducción de letras IA", "settings/ai"),
            // --- Reproductor (settings/player) : 49 ---
            Triple("Ahorro de datos", "Reproductor", "settings/player"),
            Triple("Modo ahorro de datos", "Reproductor", "settings/player"),
            // Registry 811 (owner H6b): streaming quality per network, in the same «Ahorro de datos» group.
            Triple(stringResource(R.string.stream_quality_wifi), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.stream_quality_mobile), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_beta_title), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_beta_message), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.player), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_duration), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_gapless), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_gapless_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.crossfade_dj_transition), "Reproductor", "settings/player"), // row 1180
            Triple(stringResource(R.string.crossfade_dj_transition_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.history_duration), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.audio_offload), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.audio_offload_disabled_by_crossfade), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.audio_offload_description), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.sponsorblock_title), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.sponsorblock_description), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.google_cast), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.google_cast_description), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.queue), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.persistent_queue), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.persistent_queue_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.disable_load_more_when_repeat_all), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.disable_load_more_when_repeat_all_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.enable_similar_content), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.similar_content_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.persistent_shuffle_title), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.persistent_shuffle_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.remember_shuffle_and_repeat), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.remember_shuffle_and_repeat_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.shuffle_playlist_first), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.shuffle_playlist_first_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.prevent_duplicate_tracks_in_queue), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.prevent_duplicate_tracks_in_queue_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.previous_queue_offer_setting), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.previous_queue_offer_setting_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.auto_skip_next_on_error), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.auto_skip_next_on_error_desc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.misc), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.stop_music_on_task_clear), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.pause_music_when_media_is_muted), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.resume_on_bluetooth_connect), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.keep_screen_on_when_player_is_expanded), "Reproductor", "settings/player"),
            Triple(stringResource(R.string.player_and_audio), "Reproductor", "settings/player"),
            // --- Descifrado de YouTube (settings/youtube_decryption) : 4 ---
            Triple(stringResource(R.string.youtube_decryption_settings), "Descifrado de reproducción", "settings/youtube_decryption"),
            Triple(stringResource(R.string.youtube_decryption_desc), "Descifrado de reproducción", "settings/youtube_decryption"),
            Triple(stringResource(R.string.force_update_cipher), "Descifrado de reproducción", "settings/youtube_decryption"),
            Triple(stringResource(R.string.cipher_last_updated), "Descifrado de reproducción", "settings/youtube_decryption"),
            // --- Sonido y ecualizacion (settings/sound) : 2 ---
            Triple(stringResource(R.string.echo_equalizer), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.echo_equalizer_desc), "Sonido y ecualización", "settings/sound"),
            // --- Ecualizador (settings/equalizer) : 1 ---
            // The EQ screen itself. Removing the old "Ecualizador grafico" row left NOTHING in this index
            // routing to settings/equalizer, so the search shortcut to the equalizer was gone even with the
            // classic UI on -- reachable only via settings/sound or a player menu. The label is the screen's
            // OWN title (AxionEqScreen renders R.string.echo_equalizer), so the row is not a ghost, and the
            // section differs from the row above it, so the two results stay distinguishable per the
            // DUPLICATE RULE: "Ecualizador / Sonido y ecualizacion" (the settings row) vs
            // "Ecualizador / Ecualizador" (the screen).
            Triple(stringResource(R.string.echo_equalizer), "Ecualizador", "settings/equalizer"),
            // --- Rendimiento (settings/performance) : 0 ---
            // --- Almacenamiento (settings/storage) : 21 ---
            Triple(stringResource(R.string.song_cache), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.image_cache), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.clear_all_downloads), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.clear_downloads_dialog), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.clear_song_cache), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.clear_song_cache_dialog), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.clear_image_cache), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.clear_image_cache_dialog), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.cache_size_warning_title), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.cache_size_warning_message), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.cache_size_warning_confirm), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.downloaded_songs), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.export_directory), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.auto_download_on_like), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.auto_download_on_like_desc), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.export_desc), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.max_song_cache_size), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.unlimited), "Almacenamiento", "settings/storage"),
            Triple(stringResource(R.string.max_image_cache_size), "Almacenamiento", "settings/storage"),
            // --- Privacidad (settings/privacy) : 12 ---
            Triple(stringResource(R.string.clear_listen_history_confirm), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.clear_search_history_confirm), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.listen_history), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.pause_listen_history), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.clear_listen_history), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.search_history), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.pause_search_history), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.clear_search_history), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.misc), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.disable_screenshot), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.disable_screenshot_desc), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.privacy_policy_title), "Privacidad", "settings/privacy"),
            Triple(stringResource(R.string.privacy_policy_entry_desc), "Privacidad", "settings/privacy"),
            // --- Copia y restauracion (settings/backup_restore) : 2 ---
            // Registry row 908: «Copia automática» and its two rows, on the main view of the screen.
            Triple(stringResource(R.string.auto_backup_title), stringResource(R.string.backup_restore), "settings/backup_restore"),
            Triple(stringResource(R.string.auto_backup_desc), stringResource(R.string.backup_restore), "settings/backup_restore"),
            Triple(stringResource(R.string.auto_backup_frequency), stringResource(R.string.backup_restore), "settings/backup_restore"),
            Triple(stringResource(R.string.auto_backup_folder), stringResource(R.string.backup_restore), "settings/backup_restore"),
            // --- Acerca de (settings/about) : 1 ---
            Triple(stringResource(R.string.feedback_title), "Reportar y sugerir", "settings/feedback"),
            Triple(stringResource(R.string.feedback_kind_bug), "Reportar y sugerir", "settings/feedback"),
            Triple(stringResource(R.string.feedback_kind_suggestion), "Reportar y sugerir", "settings/feedback"),
            // --- Registros (settings/logs) : 6 ---
            Triple(stringResource(R.string.copy), "Registros", "settings/logs"),
            Triple(stringResource(R.string.share), "Registros", "settings/logs"),
            Triple(stringResource(R.string.app_log), "Registros", "settings/logs"),
            Triple(stringResource(R.string.last_crash), "Registros", "settings/logs"),
            // --- Actualizacion (settings/update) : 12 ---
            Triple(stringResource(R.string.system_update), "Actualización", "settings/update"),
            Triple(stringResource(R.string.update_available), "Actualización", "settings/update"),
            Triple(stringResource(R.string.app_update_uptodate), "Actualización", "settings/update"),
            Triple(stringResource(R.string.version), "Actualización", "settings/update"),
            Triple(stringResource(R.string.auto_update_check), "Actualización", "settings/update"),
            Triple(stringResource(R.string.auto_update_check_subtitle), "Actualización", "settings/update"),
            Triple(stringResource(R.string.update_notifications), "Actualización", "settings/update"),
            Triple(stringResource(R.string.update_notifications_subtitle), "Actualización", "settings/update"),
            Triple(stringResource(R.string.clear_downloaded_updates), "Actualización", "settings/update"),
            Triple(stringResource(R.string.clear_downloaded_updates_desc), "Actualización", "settings/update"),
            // --- Sincronizar dispositivos (settings/device_sync) ---
            Triple(stringResource(R.string.device_sync_title), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_shuffle), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_handoff), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_code), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.qr_pair_show), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_server), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.aura_services_title), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_diag_send), "Servicios Aura", "settings/aura_services"),
            // --- Listen Together (settings/integrations/listen_together) : 31 ---
            Triple(stringResource(R.string.listen_together_username), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together_blocked_users), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together_blocked_users_count), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together_no_blocked_users), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together_cannot_edit_username_in_room), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together_auto_approval), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together_auto_approval_desc), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.listen_together), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.logs_delete_all), "Registros", "settings/logs"),
            // --- Beta 9 completeness pass: every visible row of these screens is searchable ---
            Triple(stringResource(R.string.global_haptics_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.scroll_haptics_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music_inspired), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.apple_music_inspired_desc_new_ui), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.hide_player_volume), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.hide_player_volume_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.enable_spotify_canvas), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.enable_spotify_canvas_desc), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.liquid_glass_settings), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_global_enabled), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_interactive), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_interactive_desc), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_mini_player), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_nav_bar), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_new_design_bars_desc), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_vibrancy), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_vibrancy_desc), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_blur_radius), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_blur_radius_desc), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_chromatic_aberration), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_surface_tint), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_surface_tint_desc), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_surface_opacity), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_surface_opacity_desc), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.enable_spotify_lyrics), "Contenido", "settings/content"),
            Triple(stringResource(R.string.enable_spotify_lyrics_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.queue_external_sources), "Contenido", "settings/content"),
            Triple(stringResource(R.string.queue_external_sources_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.genre_enrich_on_mobile), "Contenido", "settings/content"),
            Triple(stringResource(R.string.genre_enrich_on_mobile_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.offline_auto_setting_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.offline_auto_setting_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_speed_dial), "Contenido", "settings/content"),
            Triple(stringResource(R.string.show_speed_dial_desc), "Contenido", "settings/content"),
            Triple(stringResource(R.string.share_song_link_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.share_song_link_summary), "Contenido", "settings/content"),
            Triple(stringResource(R.string.immersive_canvas_on_rotate), "Rendimiento", "settings/performance"),
            Triple(stringResource(R.string.immersive_canvas_on_rotate_desc), "Rendimiento", "settings/performance"),
            Triple(stringResource(R.string.perf_class_choice_title), "Rendimiento", "settings/performance"),
            Triple(stringResource(R.string.send_playback_metrics_title), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.send_playback_metrics_description), "Scrobbling", "settings/lastfm"),
            Triple(stringResource(R.string.cipher_applied_configs), "Descifrado de reproducción", "settings/youtube_decryption"),
            // Row 858: the screen's own title and heading (YtmSyncScreen.kt). Its Ajustes row «Estado y programación de la
            // sincronización» is NOT repeated here: Ajustes already lists its own rows as results (INDEX-ECHO RULE).
            Triple("Sincronizar desde tu cuenta de Google", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Sincronización automática", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple(stringResource(R.string.ytm_upload_toggle_title), "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple(stringResource(R.string.ytm_upload_run_now), "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple(stringResource(R.string.ytm_upload_run_now_desc), "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple(stringResource(R.string.aura_services_enable), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_enable_desc), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.queue_ai_judge), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.queue_ai_judge_desc), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_address), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_key), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_status), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_check_now), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.aura_services_diag_desc), "Servicios Aura", "settings/aura_services"),
            Triple(stringResource(R.string.device_sync_status), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_battery_title), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_battery_desc), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_paired_title), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_lib_title), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_held_title), "Sincronizar dispositivos", "settings/device_sync/held"),
            Triple(stringResource(R.string.device_sync_code_create), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_code_enter), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_code_remove), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_name), "Sincronizar dispositivos", "settings/device_sync"),
            // --- Letras (P22D): the four places lyrics settings live. LyricsSettingsLinks shows all four
            // labels on each of the four screens, so each label is on screen at the route it is indexed
            // under, and searching "letras" returns the four places; each jumps to that block. ---
            Triple(stringResource(R.string.lyrics_link_appearance), "Más ajustes de letras", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_link_sources), "Más ajustes de letras", "settings/content"),
            Triple(stringResource(R.string.lyrics_link_romanization), "Más ajustes de letras", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_link_ai), "Más ajustes de letras", "settings/ai"),
            Triple(stringResource(R.string.lyrics_more_settings), "Apariencia", "settings/appearance"),
            Triple(stringResource(R.string.lyrics_more_settings), "Contenido", "settings/content"),
            Triple(stringResource(R.string.lyrics_more_settings), "Romanización", "settings/content/romanization"),
            Triple(stringResource(R.string.lyrics_more_settings), "Traducción de letras IA", "settings/ai"),
            // Registry row 813: «Revisar suscripciones», a row of Ajustes ▸ Cuentas (shown only while signed in).
            Triple(stringResource(R.string.sub_cleanup_title), "Cuentas", "settings/accounts"),
            Triple(stringResource(R.string.sub_cleanup_desc), "Cuentas", "settings/accounts"),
            // Registry row 906: «Tu gusto», a row of Ajustes ▸ Traducción de letras con IA.
            Triple(stringResource(R.string.taste_title), "Traducción de letras IA", "settings/ai"),
            Triple(stringResource(R.string.taste_entry_desc), "Traducción de letras IA", "settings/ai"),
            // Registry row 907: «Iniciar sesión con el móvil» (TV or no session) and «Iniciar sesión en la TV» (signed in), rows of Cuentas.
            Triple(stringResource(R.string.tvlink_receive_title), "Cuentas", "settings/accounts"),
            Triple(stringResource(R.string.tvlink_receive_desc), "Cuentas", "settings/accounts"),
            Triple(stringResource(R.string.tvlink_send_title), "Cuentas", "settings/accounts"),
            Triple(stringResource(R.string.tvlink_send_desc), "Cuentas", "settings/accounts"),
            // Registry row 890: the rows of «Nube (OneDrive y Dropbox)». Its title is the Ajustes index row itself
            // (Cuentas y sincronización), so it is not echoed here (INDEX-ECHO RULE).
            Triple(stringResource(R.string.cloud_connect_onedrive), stringResource(R.string.cloud_title), "settings/cloud"),
            Triple(stringResource(R.string.cloud_connect_dropbox), stringResource(R.string.cloud_title), "settings/cloud"),
            Triple(stringResource(R.string.cloud_intro), stringResource(R.string.cloud_title), "settings/cloud"),
            // Registry row 891: the music rows of the same page (shown once an account is connected).
            Triple(stringResource(R.string.cloud_choose_folders), stringResource(R.string.cloud_title), "settings/cloud"),
            Triple(stringResource(R.string.cloud_index_now), stringResource(R.string.cloud_title), "settings/cloud"),
            // Owner 2026-12-02 («en los ajustes quiero todo indexado, que al buscar aparezca todo, hasta lo que está en un submenú»):
            // the rows written as literal text (and the Ecualizador's own controls), which the coverage test could not see.
            Triple("Volumen y protección", "Sonido y ecualización", "settings/sound"),
            Triple("Headroom automático", "Sonido y ecualización", "settings/sound"),
            Triple("Proteger el altavoz del teléfono", "Sonido y ecualización", "settings/sound"),
            Triple("Espacio y dinámica", "Sonido y ecualización", "settings/sound"),
            Triple("Ancho estéreo", "Sonido y ecualización", "settings/sound"),
            Triple("Calidad de salida", "Sonido y ecualización", "settings/sound"),
            Triple("Procesado en 32 bits (experimental)", "Sonido y ecualización", "settings/sound"),
            Triple("Dither de salida", "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.sound_virtual_bass_desc), "Sonido y ecualización", "settings/sound"),
            Triple(stringResource(R.string.eq_enable_title), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_enable_summary), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_effects_title), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_tidal_signature_desc), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.spatial_audio_title), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.spatial_audio_summary), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_ab_compare_button), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_ab_compare_desc), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_manage_presets), "Ecualizador", "settings/equalizer"),
            Triple(stringResource(R.string.eq_reset), "Ecualizador", "settings/equalizer"),
            Triple("Preamplificador", "Ecualizador", "settings/equalizer"),
            Triple("EQ por dispositivo", "Ecualizador", "settings/equalizer"),
            Triple("Exportar perfiles", "Ecualizador", "settings/equalizer"),
            Triple("Importar", "Ecualizador", "settings/equalizer"),
            Triple("Gráfico", "Ecualizador", "settings/equalizer"),
            Triple("Paramétrico", "Ecualizador", "settings/equalizer"),
            Triple("Ajuste manual por banda", "Ecualizador", "settings/equalizer"),
            Triple("Ancho de banda (Q)", "Ecualizador", "settings/equalizer"),
            Triple("Tipo de filtro", "Ecualizador", "settings/equalizer"),
            Triple("Añadir banda", "Ecualizador", "settings/equalizer"),
            Triple("Herramientas", "Ecualizador", "settings/equalizer"),
            Triple("Medidor FFT en vivo", "Ecualizador", "settings/equalizer"),
            Triple("Verificar ecualizador", "Ecualizador", "settings/equalizer"),
            Triple("Cambiar Auto-EQ (por auricular)", "Ecualizador", "settings/equalizer"),
            Triple("Quitar Auto-EQ", "Ecualizador", "settings/equalizer"),
            Triple("Auto-EQ por auricular", "Ecualizador", "settings/sound/autoeq"),
            Triple("Estilo de transición", "Reproductor", "settings/player"),
            Triple("Entrada suave al cambiar de canción", "Reproductor", "settings/player"),
            Triple("Precargar la siguiente canción", "Reproductor", "settings/player"),
            Triple("Límite de precarga", "Reproductor", "settings/player"),
            Triple("Precargar letras", "Reproductor", "settings/player"),
            Triple("Aleatorio mejorado", "Reproductor", "settings/player"),
            Triple("Avanzado", "Reproductor", "settings/player"),
            Triple("Configuración del catálogo en línea", "Contenido", "settings/content"),
            Triple("Región de sugerencias", "Contenido", "settings/content"),
            Triple("Opciones del catálogo en línea", "Contenido", "settings/content"),
            Triple("YouLyPlus", "Contenido", "settings/content"),
            Triple("PaxSenix", "Contenido", "settings/content"),
            Triple("Unison", "Contenido", "settings/content"),
            Triple("Limusic", "Contenido", "settings/content"),
            Triple("Netease Cloud Music", "Contenido", "settings/content"),
            Triple("QQ Music", "Contenido", "settings/content"),
            Triple("lrc.red", "Contenido", "settings/content"),
            Triple("Aura Hi-Res (subtítulos)", "Contenido", "settings/content"),
            Triple("Inicio y descubrimiento", "Contenido", "settings/content"),
            Triple(stringResource(R.string.home_mode_title), "Contenido", "settings/content"),
            Triple(stringResource(R.string.home_mode_hybrid), "Contenido", "settings/content"),
            Triple("Inicio enriquecido", "Contenido", "settings/content"),
            Triple("Mantener el estilo en autoplay", "Contenido", "settings/content"),
            Triple("Modo sin conexión", "Contenido", "settings/content"),
            Triple("Diagnóstico", "Contenido", "settings/content"),
            Triple("Evitar que el sistema cierre la app", "Contenido", "settings/content"),
            Triple("Ajustes del sistema de la app", "Contenido", "settings/content"),
            Triple(stringResource(R.string.local_music_settings), "Contenido", "settings/content"),
            Triple("Mostrar códec en el reproductor", "Apariencia", "settings/appearance"),
            Triple("Descargas", "Almacenamiento", "settings/storage"),
            Triple("Mostrar 'Exportar como MP3' en los menús", "Almacenamiento", "settings/storage"),
            Triple("Pantalla grande", "Rendimiento", "settings/performance"),
            Triple("Playlist \"Recomendado para ti (IA)\"", "Traducción de letras IA", "settings/ai"),
            Triple("Traducir letra automáticamente", "Traducción de letras IA", "settings/ai"),
            Triple("Traducir la información de artistas y álbumes", "Traducción de letras IA", "settings/ai"),
            Triple("Preguntar traducir la letra al abrir", "Traducción de letras IA", "settings/ai"),
            Triple("Recibir versiones beta", "Actualización", "settings/update"),
            Triple(stringResource(R.string.accent_intensity), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.accent_intensity_desc), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.accent_custom_color), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.accent_custom_color_desc), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_custom_roles), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_custom_roles_desc), "Tema", "settings/appearance/theme"),
            Triple("El cristal de Aura se ajusta solo", "Liquid Glass", "settings/appearance/liquidglass"),
            Triple("Copia de seguridad local", "Copias de seguridad", "settings/backup_restore"),
            Triple("Guardar copia en la nube de Aura", "Copias de seguridad", "settings/backup_restore"),
            Triple("Restaurar desde la nube", "Copias de seguridad", "settings/backup_restore"),
            Triple("Restaurar la última copia de la nube", "Copias de seguridad", "settings/backup_restore"),
            Triple("Importar desde Spotify", "Copias de seguridad", "settings/backup_restore"),
            Triple("Migrar playlists (Tidal, Deezer, archivo)", "Copias de seguridad", "settings/backup_restore"),
            Triple("Importar desde archivo local", "Copias de seguridad", "settings/backup_restore"),
            Triple("Importar lista 'm3u'", "Copias de seguridad", "settings/backup_restore"),
            Triple("Importar lista 'csv'", "Copias de seguridad", "settings/backup_restore"),
            Triple("Importar lista de Aura Hi-Res Player", "Copias de seguridad", "settings/backup_restore"),
            Triple("Migración selectiva (Aura)", "Copias de seguridad", "settings/backup_restore"),
            Triple("Importar migración selectiva (Aura)", "Copias de seguridad", "settings/backup_restore"),
            Triple("Sincronizar todo", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Me gusta (canciones)", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Álbumes favoritos", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Artistas y suscripciones", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Playlists guardadas", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Biblioteca (canciones)", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Subidas (canciones y álbumes)", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Desactivada", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Cada 3 días", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Cada día", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Cada semana", "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple("Migración selectiva", "Copias de seguridad", "settings/backup_restore"),
            Triple(stringResource(R.string.ytm_upload_section_title), "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple(stringResource(R.string.ytm_upload_toggle_desc), "Sincronización con la cuenta", "settings/ytm_sync"),
            Triple(stringResource(R.string.system_exits), "Registros", "settings/logs"),
            Triple(stringResource(R.string.feedback_attach_logs), "Reportar y sugerir", "settings/feedback"),
            Triple(stringResource(R.string.feedback_attach_screenshot), "Reportar y sugerir", "settings/feedback"),
            Triple(stringResource(R.string.feedback_send), "Reportar y sugerir", "settings/feedback"),
            Triple(stringResource(R.string.listen_together_unblock), "Ajustes de Escuchar juntos", "settings/integrations/listen_together"),
            Triple(stringResource(R.string.force_update_cipher_desc), "Descifrado de reproducción", "settings/youtube_decryption"),
            // ---------------------------------------------------------------------------------------------
            // Registry row 1161 (owner 2026-12-13, «que todos los ajustes, submenú, todo lo que esté en Ajustes, todo esté
            // indexado»). Rows the coverage test could not see (their title is not written as `title = { Text(…) }`), the
            // sub-pages that had no entry of their own, and the choices of each picker. A choice's section is the row that
            // opens its picker (see getSearchableSettingSubmenus): the result lands on that row.
            // Sincronizar dispositivos: two switches drawn by switchItem(title = …).
            Triple(stringResource(R.string.device_sync_auto), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_auto_desc), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_library), "Sincronizar dispositivos", "settings/device_sync"),
            Triple(stringResource(R.string.device_sync_library_desc), "Sincronizar dispositivos", "settings/device_sync"),
            // Liquid Glass: two of its group headings.
            Triple(stringResource(R.string.liquid_glass_per_component), "Liquid Glass", "settings/appearance/liquidglass"),
            Triple(stringResource(R.string.liquid_glass_effects), "Liquid Glass", "settings/appearance/liquidglass"),
            // Tema: the two mode cards, the six colour roles and the three intensity cards.
            Triple("Dark", "Tema", "settings/appearance/theme"),
            Triple("AMOLED", "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_role_background), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_role_surface), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_role_on_background), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_role_on_surface_variant), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_role_outline), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.theme_role_on_primary), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.accent_intensity_soft), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.accent_intensity_vivid), "Tema", "settings/appearance/theme"),
            Triple(stringResource(R.string.accent_intensity_exact), "Tema", "settings/appearance/theme"),
            // Contenido ▸ Abrir enlaces: one switch per service, with the exact words the row shows.
            *OpenLinkServices.Service.entries.map { service ->
                Triple(stringResource(R.string.open_links_service_title, service.displayName), "Contenido", "settings/content")
            }.toTypedArray(),
            // Acerca de: its rows and the headings of its blocks.
            Triple(stringResource(R.string.terms_about_entry), stringResource(R.string.about), "settings/about"),
            Triple("Motor de audio Superpowered", stringResource(R.string.about), "settings/about"),
            Triple("Compartir Aura Hi-Res", stringResource(R.string.about), "settings/about"),
            Triple("Iconos del reproductor", stringResource(R.string.about), "settings/about"),
            Triple("Iconos de navegación y biblioteca", stringResource(R.string.about), "settings/about"),
            Triple("Indicadores de estado", stringResource(R.string.about), "settings/about"),
            Triple("Reproducción y calidad de audio", stringResource(R.string.about), "settings/about"),
            Triple("Ecualizador y sonido", stringResource(R.string.about), "settings/about"),
            Triple("Descubrimiento y cola inteligente", stringResource(R.string.about), "settings/about"),
            Triple("Letras", stringResource(R.string.about), "settings/about"),
            Triple("Biblioteca y listas", stringResource(R.string.about), "settings/about"),
            Triple("Importar y migrar", stringResource(R.string.about), "settings/about"),
            Triple("Escuchar juntos", stringResource(R.string.about), "settings/about"),
            Triple("En el coche, en la tele y en tu pantalla de inicio", stringResource(R.string.about), "settings/about"),
            Triple("Reconocer y buscar", stringResource(R.string.about), "settings/about"),
            Triple("Apariencia y personalización", stringResource(R.string.about), "settings/about"),
            Triple("Privacidad, control y estabilidad", stringResource(R.string.about), "settings/about"),
            Triple("Información legal", stringResource(R.string.about), "settings/about"),
            // Sub-pages: each one by the title of its own top bar, so the result opens the page itself.
            Triple(stringResource(R.string.hidden_items_title), stringResource(R.string.hidden_items_title), "settings/content/hidden"),
            Triple(stringResource(R.string.taste_title), stringResource(R.string.taste_title), "settings/ai/taste"),
            Triple(stringResource(R.string.taste_ai_title), stringResource(R.string.taste_title), "settings/ai/taste"),
            Triple(stringResource(R.string.sub_cleanup_title), stringResource(R.string.sub_cleanup_title), "settings/accounts/subscription_cleanup"),
            Triple(stringResource(R.string.tvlink_receive_title), stringResource(R.string.tvlink_receive_title), "settings/accounts/tv_link_receive"),
            Triple(stringResource(R.string.tvlink_send_title), stringResource(R.string.tvlink_send_title), "settings/accounts/tv_link_send"),
            Triple(stringResource(R.string.service_uptime), stringResource(R.string.service_uptime), "uptime"),
            Triple(stringResource(R.string.music_providers), stringResource(R.string.service_uptime), "uptime"),
            Triple(stringResource(R.string.canvas_providers), stringResource(R.string.service_uptime), "uptime"),
            Triple(stringResource(R.string.terms_title), stringResource(R.string.terms_title), "settings/terms"),
            Triple(stringResource(R.string.privacy_policy_title), stringResource(R.string.privacy_policy_title), "settings/privacy_policy"),
            Triple(stringResource(R.string.changelog_title), stringResource(R.string.changelog_title), "settings/changelog"),
            Triple("Elige tus artistas favoritos", "Elige tus artistas favoritos", "onboarding_artists"),
            Triple("¿Qué géneros te gustan?", "¿Qué géneros te gustan?", "onboarding_genres"),
            // Copias de seguridad: the row that opens its «Importar» sub-screen (its import rows are indexed above).
            Triple("Importar", "Copias de seguridad", "settings/backup_restore"),
            // Migrar lista: its sources (shown once a Google account is signed in).
            Triple(stringResource(R.string.migrate_source_file), stringResource(R.string.migrate_playlist), "migration"),
            Triple(stringResource(R.string.migrate_source_deezer), stringResource(R.string.migrate_playlist), "migration"),
            Triple(stringResource(R.string.migrate_source_tidal), stringResource(R.string.migrate_playlist), "migration"),
            Triple(stringResource(R.string.migrate_source_apple), stringResource(R.string.migrate_playlist), "migration"),
            Triple(stringResource(R.string.migrate_source_amazon), stringResource(R.string.migrate_playlist), "migration"),
            // Importar desde Spotify: its rows (most show once Spotify is connected).
            Triple(stringResource(R.string.spotify_connect), stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            Triple(stringResource(R.string.spotify_add_by_link), stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            Triple(stringResource(R.string.spotify_select_sources), stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            Triple(stringResource(R.string.spotify_import_selected), stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            Triple(stringResource(R.string.spotify_refresh), stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            Triple("Sincronización programada", stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            Triple("Listas a sincronizar", stringResource(R.string.spotify_import_title), "settings/spotify_import"),
            // Choices of a picker (section = the row that opens it).
            Triple("Lineal", "Estilo de transición", "settings/player"),
            Triple("Suave (igual potencia)", "Estilo de transición", "settings/player"),
            Triple("Suave larga (curva S)", "Estilo de transición", "settings/player"),
            Triple("Exponencial (rápida)", "Estilo de transición", "settings/player"),
            Triple("Cruce natural (una baja mientras la otra sube)", "Estilo de transición", "settings/player"),
            Triple("V (sale, luego entra)", "Estilo de transición", "settings/player"),
            Triple("Logarítmica (muere de verdad)", "Estilo de transición", "settings/player"),
            Triple("Respiro profundo (pausa marcada)", "Estilo de transición", "settings/player"),
            Triple("Ultra suave (ganancia constante)", "Estilo de transición", "settings/player"),
            Triple(stringResource(R.string.stream_quality_high), stringResource(R.string.stream_quality_wifi), "settings/player"),
            Triple(stringResource(R.string.stream_quality_saver), stringResource(R.string.stream_quality_wifi), "settings/player"),
            Triple(stringResource(R.string.none), stringResource(R.string.lyrics_animation_style), "settings/appearance"),
            Triple(stringResource(R.string.player_background_liquid_glass), stringResource(R.string.player_background_style), "settings/appearance"),
            Triple(stringResource(R.string.default_), stringResource(R.string.player_slider_style), "settings/appearance"),
            Triple(stringResource(R.string.device_form_auto), stringResource(R.string.device_form_title), "settings/appearance"),
            Triple(stringResource(R.string.device_form_phone), stringResource(R.string.device_form_title), "settings/appearance"),
            Triple(stringResource(R.string.device_form_tablet), stringResource(R.string.device_form_title), "settings/appearance"),
            Triple(stringResource(R.string.device_form_foldable), stringResource(R.string.device_form_title), "settings/appearance"),
            Triple(stringResource(R.string.device_form_tv), stringResource(R.string.device_form_title), "settings/appearance"),
            Triple(stringResource(R.string.home_mode_taste), stringResource(R.string.home_mode_title), "settings/content"),
            Triple(stringResource(R.string.home_mode_all), stringResource(R.string.home_mode_title), "settings/content"),
            Triple("OpenRouter", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("Groq", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("OpenAI", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("Perplexity", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("Gemini", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("XAi", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("Mistral", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("Nvidia", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("DeepL", stringResource(R.string.ai_provider), "settings/ai"),
            Triple("Custom", stringResource(R.string.ai_provider), "settings/ai"),
            Triple(stringResource(R.string.perf_class_entry), stringResource(R.string.perf_class_choice_title), "settings/performance"),
            Triple(stringResource(R.string.perf_class_balanced), stringResource(R.string.perf_class_choice_title), "settings/performance"),
            Triple(stringResource(R.string.perf_class_premium), stringResource(R.string.perf_class_choice_title), "settings/performance"),
            Triple(stringResource(R.string.palette_muestreo), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_red), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_orange), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_amber), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_yellow), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_lime), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_green), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_mint), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_cyan), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_azure), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_violet), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_magenta), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_vivid_pink), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_red), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_amber), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_green), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_teal), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_navy), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_violet), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_dark_plum), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_charcoal), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple(stringResource(R.string.palette_ivory), stringResource(R.string.color_palette), "settings/appearance/theme"),
            Triple("Aplicar automáticamente", "EQ por dispositivo", "settings/equalizer"),
    )

    // Drop the one orphaned row. `filterNot` preserves the order of everything it keeps.
    //
    // The theme match is ALSO pinned to its route: it is only on THAT screen that the string is dead,
    // so a row carrying the same text under any other destination is not a ghost and must survive.
    // Matching on title alone would have been a filter wider than the leak.
    //
    // The Liquid Glass route is NOT filtered (owner directive 2026-08-29): its master switch governs
    // the shell haze source, so the real settings/appearance/liquidglass route stays indexed.
    return all.filterNot { (title, _, route) ->
        route == THEME_ROUTE && title == followSystemThemeTitle
    }
}

/**
 * The Liquid Glass destination, named once so the index filter above and the route guard in
 * `NavigationBuilder.kt` cannot drift apart on a typo.
 */
const val LIQUID_GLASS_ROUTE = "settings/appearance/liquidglass"

/**
 * The Tema destination. Named for the same reason as [LIQUID_GLASS_ROUTE]: the filter above matches it
 * by value, and a typo there would silently stop filtering instead of failing.
 *
 * Unlike Liquid Glass this route is NOT guarded — the screen is more than half live (the
 * accent swatches, the intensity cards, the custom hex, the reset button, Oscuro and AMOLED all work),
 * so only the one dead row is dropped from the index.
 */
const val THEME_ROUTE = "settings/appearance/theme"

/**
 * Registry row 1161 (owner 2026-12-13, «que todos los ajustes, submenú, todo lo que esté en Ajustes, todo esté indexado»): a
 * submenu inside a page — a picker's dialog, a palette, the «Importar» sub-screen of Copias de seguridad, the «EQ por
 * dispositivo» window. Its [items] are index entries (same title, same [route]) that only show once the submenu is open, so a
 * search result for one of them opens [route] on the row that opens the submenu: [opener], the exact text that row shows.
 */
class SettingsSearchSubmenu(val opener: String, val route: String, val items: List<String>)

/**
 * Row 1161: every submenu whose items [getAllSearchableSettings] indexes. Words that are a choice of two submenus of one page
 * («Predeterminado») go to the one their index entry's section names, else to the first.
 */
@Composable
fun getSearchableSettingSubmenus(): List<SettingsSearchSubmenu> = listOf(
    SettingsSearchSubmenu(
        "Estilo de transición",
        "settings/player",
        listOf(
            "Lineal", "Suave (igual potencia)", "Suave larga (curva S)", "Exponencial (rápida)",
            "Cruce natural (una baja mientras la otra sube)", "V (sale, luego entra)", "Logarítmica (muere de verdad)",
            "Respiro profundo (pausa marcada)", "Ultra suave (ganancia constante)",
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.stream_quality_wifi),
        "settings/player",
        listOf(stringResource(R.string.stream_quality_high), stringResource(R.string.stream_quality_saver)),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.lyrics_text_position),
        "settings/appearance",
        listOf(stringResource(R.string.left), stringResource(R.string.center), stringResource(R.string.right)),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.lyrics_animation_style),
        "settings/appearance",
        listOf(
            stringResource(R.string.none), stringResource(R.string.fade), stringResource(R.string.glow),
            stringResource(R.string.slide), stringResource(R.string.karaoke), stringResource(R.string.apple_music_style),
            stringResource(R.string.apple_music_style_letter), stringResource(R.string.echomusic_1),
            stringResource(R.string.lyrics_v2_fluid), stringResource(R.string.lyrics_animation_metro),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.player_buttons_style),
        "settings/appearance",
        listOf(
            stringResource(R.string.default_style), stringResource(R.string.primary_color_style),
            stringResource(R.string.tertiary_color_style),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.player_background_style),
        "settings/appearance",
        listOf(
            stringResource(R.string.follow_theme), stringResource(R.string.gradient),
            stringResource(R.string.player_background_blur), stringResource(R.string.glow_animated),
            stringResource(R.string.apple_music), stringResource(R.string.live_mesh),
            stringResource(R.string.player_background_liquid_glass),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.player_slider_style),
        "settings/appearance",
        listOf(
            stringResource(R.string.default_), stringResource(R.string.wavy), stringResource(R.string.slim),
            stringResource(R.string.slider_style_waveform), // row 1201
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.default_open_tab),
        "settings/appearance",
        listOf(stringResource(R.string.home), stringResource(R.string.search), stringResource(R.string.filter_library)),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.default_lib_chips),
        "settings/appearance",
        listOf(
            stringResource(R.string.songs), stringResource(R.string.artists), stringResource(R.string.albums),
            stringResource(R.string.playlists), stringResource(R.string.filter_local),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.grid_cell_size),
        "settings/appearance",
        listOf(stringResource(R.string.big), stringResource(R.string.small)),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.device_form_title),
        "settings/appearance",
        listOf(
            stringResource(R.string.device_form_auto), stringResource(R.string.device_form_phone),
            stringResource(R.string.device_form_tablet), stringResource(R.string.device_form_foldable),
            stringResource(R.string.device_form_tv),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.color_palette),
        "settings/appearance/theme",
        PaletteColors.map { stringResource(it.nameRes) },
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.set_quick_picks),
        "settings/content",
        listOf(stringResource(R.string.quick_picks), stringResource(R.string.last_song_listened)),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.network_ip_version),
        "settings/content",
        listOf(
            stringResource(R.string.ip_version_auto), stringResource(R.string.ip_version_ipv4),
            stringResource(R.string.ip_version_ipv6),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.home_mode_title),
        "settings/content",
        listOf(
            stringResource(R.string.home_mode_taste), stringResource(R.string.home_mode_hybrid),
            stringResource(R.string.home_mode_all),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.ai_provider),
        "settings/ai",
        listOf("OpenRouter", "Groq", "OpenAI", "Perplexity", "Gemini", "XAi", "Mistral", "Nvidia", "DeepL", "Custom"),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.ai_translation_mode),
        "settings/ai",
        listOf(stringResource(R.string.ai_translation_literal), stringResource(R.string.ai_translation_transcribed)),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.ai_deepl_formality),
        "settings/ai",
        listOf(
            stringResource(R.string.ai_deepl_formality_default), stringResource(R.string.ai_deepl_formality_more),
            stringResource(R.string.ai_deepl_formality_less),
        ),
    ),
    SettingsSearchSubmenu(
        stringResource(R.string.perf_class_choice_title),
        "settings/performance",
        listOf(
            stringResource(R.string.perf_class_entry), stringResource(R.string.perf_class_balanced),
            stringResource(R.string.perf_class_premium),
        ),
    ),
    SettingsSearchSubmenu(
        "Importar",
        "settings/backup_restore",
        listOf(
            "Importar desde Spotify", "Migrar playlists (Tidal, Deezer, archivo)", "Importar desde archivo local",
            "Importar lista 'm3u'", "Importar lista 'csv'", "Importar lista de Aura Hi-Res Player",
            "Importar migración selectiva (Aura)",
        ),
    ),
    SettingsSearchSubmenu("EQ por dispositivo", "settings/equalizer", listOf("Aplicar automáticamente")),
)
