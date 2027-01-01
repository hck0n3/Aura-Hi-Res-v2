

package iad1tya.echo.music.constants

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import java.time.LocalDateTime
import java.time.ZoneOffset

import com.music.innertube.models.IpVersion

// Data Saver mode (default OFF): one switch that forces Opus audio quality and gates every
// background data consumer (preload, auto lyrics, video items, speculative video prefetch,
// canvas animations, scrobbling). It NEVER overrides the user's chosen quality upward — the
// persisted AudioQualityKey stays untouched and comes back the moment the switch goes OFF.
val DataSaverEnabledKey = booleanPreferencesKey("dataSaverEnabled")
// First-run artist onboarding (pick >=3 favourite artists) completed.
val OnboardingArtistsDoneKey = booleanPreferencesKey("onboardingArtistsDone")
// Registry rows 871/872 (plan phase 2): the new welcome. Its permissions step was finished (Continuar), and the
// whole welcome reached «Listo». Fresh keys: an install that predates the welcome never has them and is told
// apart by ui/screens/welcome/WelcomeFlow.isExistingUser, never by seeding these.
val WelcomePermissionsDoneKey = booleanPreferencesKey("welcome_v2_permissions_done")
val WelcomeDoneKey = booleanPreferencesKey("welcome_v2_done")
// The notifications card of that step was left without the permission (Ahora no, a system denial, or just Continuar):
// MainActivity.onStart then never shows its bare request on top of that answer.
val WelcomeNotificationsDeclinedKey = booleanPreferencesKey("welcome_v2_notifications_declined")
// Last release tag the weekly update-check worker already notified about (notify once per version).
val LastUpdateNotifiedTagKey = stringPreferencesKey("lastUpdateNotifiedTag")
// Owner 2026-12-14: «Posponer» on the floating update card — the release postponed and when (epoch ms). New keys: never rename.
val UpdatePostponedTagKey = stringPreferencesKey("update_postponed_tag")
val UpdatePostponedAtKey = longPreferencesKey("update_postponed_at")
// Row 1244 (review): library size of the last full pre-update copy (row 1176: a copy of a library under half of it never becomes the reference).
val UpdateBackupLastSizeKey = intPreferencesKey("update_backup_last_size")
// Row 1244 (tenth review): the name of that last full, verified pre-update copy — never rotated out (twelfth review: with the five newest and the largest).
val UpdateBackupAnchorKey = stringPreferencesKey("update_backup_anchor")
// Row 1244 (fourteenth review): the library size (songs) and name of the copy of the LARGEST library copied before an update —
// never rotated out, so a provider that reports no file sizes still keeps it.
val UpdateBackupLargestSizeKey = intPreferencesKey("update_backup_largest_size")
val UpdateBackupLargestNameKey = stringPreferencesKey("update_backup_largest_name")
// Row 1244 (review): the build whose «Novedades» sheet is still owed (offline first start); 0 = none. Cleared when it is shown.
val WhatsNewPendingCodeKey = intPreferencesKey("whats_new_pending_code")
// Owner 2026-12-18: Inicio is always taste-based (the old «homeTasteOnly» key and its «Todo» mode are gone).
// Owner 2026-12-03 («que haya otra opción híbrida aparte de solo mi gusto»). True =
// «Híbrido»: the taste shelves plus «Lo más escuchado en tu país» and «Lanzamientos de la semana» (YouTube's generic shelves
// stay out); false = «Solo mi gusto». See AuraHomeMode.
val HomeHybridKey = booleanPreferencesKey("homeHybrid")
// Row 1141 (owner 2026-12-13: «En el apartado de Inicio solo tiene que estar el gusto del usuario, a menos que tenga activado gusto
// más tendencias»): unset = «Solo mi gusto». Only the user turns «Gusto + tendencias» on (Inicio's chip or Ajustes ▸ Contenido).
const val HomeHybridDefault = false
// Richer/editorial home layout (bigger artwork cards in the taste rows). On by default; the user
// can turn it off from Appearance settings to return to the compact card look.
val HomeRichLayoutKey = booleanPreferencesKey("homeRichLayout")
// Manual "Modo sin conexión": persistent user preference. When ON:
//  · UI shows ONLY fully downloaded / local playable content (home + library = downloads),
//  · search stays local and must not surface stream-only library rows as "playable",
//  · MusicService refuses network stream resolve (downloadCache full hits only — no playerCache URL refresh,
//    no YouTube playerResponse, no radio/automix seed).
// Toggle lives on the offline banner itself AND Settings → Contenido / top cloud icon. Default OFF.
val OfflineModeKey = booleanPreferencesKey("offline_mode")
// "Modo sin conexión automático": si NO hay red, la interfaz se pone en local sola (Inicio,
// Novedades, Biblioteca, Buscar) y vuelve sola en cuanto la red vuelve. ON por defecto.
// NO escribe [OfflineModeKey] — es una capa calculada encima, que no se guarda y no toca el
// reproductor; el porqué de las dos cosas está en [iad1tya.echo.music.utils.AutoOfflinePolicy].
val AutoOfflineModeKey = booleanPreferencesKey("auto_offline_mode")
// Optional genres the user picked during onboarding (CSV), a soft taste signal.
val OnboardingGenresKey = stringPreferencesKey("onboardingGenres")
// "No me gusta": disliked song/artist/album/playlist ids (JSON {songs:[],artists:[],albums:[],playlists:[]}).
// Filtered out of recommendations and skipped during playback so the algorithm stops surfacing them.
val DislikedItemsKey = stringPreferencesKey("dislikedItems")

/** Row 2010: what «No recomendar» took from each hidden artist, for its undo (dislike/ArtistDropRecord.kt). */
val ArtistDropRecordsKey = stringPreferencesKey("artistDropRecords")
// Row 1219: «Conocidas · Equilibrado · Descubrir» of the smart queue (SmartQueueFocus name). Missing = Equilibrado = before.
val SmartQueueFocusKey = stringPreferencesKey("smartQueueFocus")
// Scheduled Spotify playlist sync: how often to re-import (days; 0 = off) and which source ids (CSV).
val SpotifyAutoSyncFreqDaysKey = intPreferencesKey("spotifyAutoSyncFreqDays")
val SpotifyAutoSyncSourceIdsKey = stringPreferencesKey("spotifyAutoSyncSourceIds")
// Ronda 7 (dueño): una playlist agregada por "Agregar por enlace" (p. ej. su Radar de Novedades) solo
// vivía en memoria del ViewModel — loadSources() nunca la devolvía de nuevo, así que ni el sync manual
// ni el automático la volvían a traer (parecía "sincronizado" pero nunca tocaba esa playlist). CSV de
// ids de Spotify (no el id compuesto "playlist:xxx") de playlists agregadas por enlace, para que
// SpotifyImportRepository.loadSources() las vuelva a resolver en cada carga, igual que las de la
// biblioteca propia.
val SpotifyLinkedPlaylistIdsKey = stringPreferencesKey("spotifyLinkedPlaylistIds")
// Scheduled YouTube Music sync: how often to re-sync everything (days; 0 = off).
// Row 678: written explicitly once per install by [GoogleSyncDefaultsV1AppliedKey] (fresh install 0).
// A missing key still reads [iad1tya.echo.music.utils.YtmAutoSyncWorker.DEFAULT_FREQ_DAYS] (3), the
// value every install ran on before that write.
val YtmAutoSyncFreqDaysKey = intPreferencesKey("ytmAutoSyncFreqDays")
// Last time a YouTube Music full sync actually completed (epoch millis; 0 = never). Surfaced in the sync
// screen so a scheduled sync that silently no-ops (e.g. an expired session) is visible, not a placebo.
val YtmLastSyncKey = longPreferencesKey("ytmLastSyncEpochMs")
// ---- Library UPLOAD sync (Aura -> YouTube Music), so the account works as a real backup ----------
// Master switch for pushing the library UP: new playlists are created on the account without asking,
// existing local-only playlists get linked, deliberate follows become channel subscriptions, and
// liked songs/albums are mirrored up. Turning it off restores the "ask me per playlist" behaviour and
// stops every upload.
//
// THE VALUE IS ALWAYS EXPLICIT — there is no implicit default. Every read falls back to FALSE, and
// [YtmUploadOptInV1AppliedKey] below writes the real value once, per install. Reason: this switch
// writes to a real Google account, and "the update turned it on for you" is not something a paying
// stranger can consent to after the fact.
val YtmUploadSyncKey = booleanPreferencesKey("ytmUploadSync")
// One-time (V1, FRESH key — a set flag or a versionCode bump alone will not re-run a migration) that
// decides the value of [YtmUploadSyncKey] exactly once, on the first launch that sees it:
//   - FRESH install (firstInstallTime == lastUpdateTime): OFF since row 678 (owner 2026-11-23: Google
//     account sync off by default for new installs). It used to be ON, by the owner's earlier request
//     "que ahora las playlist que haga no pregunte si las quiero sincronizar con youtube music, que
//     eso ya lo haga por default"; installs that already got that ON keep it.
//   - RESTORED install (a device-to-device transfer, a cloud backup, `adb restore`): OFF, same as an
//     update. `firstInstallTime == lastUpdateTime` is TRUE here too — the APK really is the first one
//     on the new phone — so this used to be misread as FRESH and switched account writes ON for
//     somebody who was NOT setting Aura up from scratch. See [iad1tya.echo.music.utils.InstallOrigin].
//   - EXISTING install being UPDATED: OFF. These users installed an Aura that never wrote to their
//     YouTube account. Merely tapping "update" is not consent to start doing so, and the damage
//     (playlists appearing, channels subscribed) is invisible to them until they open YouTube. They
//     get the same switch, defaulted off, one tap away in Ajustes -> Sincronización.
// Both cases end with an explicit stored value, so the owner keeps his default and no existing
// customer is enrolled into remote writes by the act of updating.
val YtmUploadOptInV1AppliedKey = booleanPreferencesKey("ytm_upload_opt_in_v1_applied")
// Row 678 (owner 2026-11-23): one-time, FRESH key. Writes an EXPLICIT [YtmSyncKey] and
// [YtmAutoSyncFreqDaysKey] once per install: a fresh install gets download sync OFF and no automatic
// sync (0); every other install gets the value it was already running on (true / 3 days) where it had
// never been written, so nobody's behaviour changes silently. A value the user chose is never touched.
val GoogleSyncDefaultsV1AppliedKey = booleanPreferencesKey("google_sync_defaults_v1_applied")
// Set once [iad1tya.echo.music.utils.InstallOrigin] has been established for this install and any
// restore clean-up has run. It lives in the DataStore ON PURPOSE: the backup rules exclude
// `datastore/settings.preferences_pb`, so a database restored onto another phone arrives WITHOUT this
// flag and the classification re-runs there — which is exactly the launch that has to notice it is
// looking at somebody else's account markers.
val InstallOriginResolvedV1Key = booleanPreferencesKey("install_origin_resolved_v1")
// Last time a FULL library upload finished with nothing left pending (epoch millis; 0 = never).
val YtmUploadLastCompletedKey = longPreferencesKey("ytmUploadLastCompletedEpochMs")
// Persisted snapshot of the upload progress report (compact JSON), so the sync screen shows accurate
// "ya sincronizadas / sincronizando" counts across app restarts instead of only per session.
val YtmUploadProgressKey = stringPreferencesKey("ytmUploadProgress")
// Artist ids an import (Spotify, Tidal/Deezer migration) followed only in Aura. The upload never
// subscribes them: the first set waits for the user to confirm on the sync screen, the second holds
// the ones the user chose to keep in Aura only.
val ImportFollowsAwaitingConfirmKey = stringSetPreferencesKey("import_follows_awaiting_confirm")
val ImportFollowsLocalOnlyKey = stringSetPreferencesKey("import_follows_local_only")
// One-time: the follows already pending before the sets existed were moved into the awaiting set.
val ImportFollowsPendingHeldV1Key = booleanPreferencesKey("import_follows_pending_held_v1")
// Registry row 905: the artist ids an import (Spotify, Tidal/Deezer migration) itself followed in Aura. The awaiting set
// above also holds what the one-time move put there (onboarding picks, follows made signed out, a restore's follows), so
// only this record says «an import wrote it». A follow tap takes the id out; a full restore clears it (the rows it
// described are gone).
val ImportFollowsWrittenByImportKey = stringSetPreferencesKey("import_follows_written_by_import")
// Row 1002: the library ids (and YouTube ids) of the lists Migration created as copies of another service's lists (Spotify,
// Apple, Amazon…), not the user's own, so they keep their cover instead of the list frame. Only on the device that imported.
val ImportedPlaylistIdsKey = stringSetPreferencesKey("imported_playlist_ids")
// Saved/pinned podcast shows (JSON array of {id,title,author,artworkUrl,feedUrl}).
val PinnedPodcastsKey = stringPreferencesKey("pinnedPodcasts")
// Region (2-letter) the user picked for the podcast charts (persisted across sessions).
val PodcastRegionKey = stringPreferencesKey("podcastRegion")
// Per-episode playback progress (JSON map: audioUrl -> {pos,dur,fin,at}) so podcasts resume.
val PodcastProgressKey = stringPreferencesKey("podcastProgress")
// Owner 2026-12-21: the speed each podcast show was last listened at (JSON map: show name -> speed). PodcastSpeedMemory.
val PodcastSpeedsKey = stringPreferencesKey("podcastSpeeds")
// Owner 2026-12-21: open the synced-lyrics page over the lock screen when the screen goes off while music plays.
val LockScreenLyricsKey = booleanPreferencesKey("lock_screen_lyrics")
// Owner 2026-12-21: the synced lyrics line playing shown as the artist in the notification and the lock screen controls.
val NotificationLyricsKey = booleanPreferencesKey("notification_lyrics_line")
// Seed-version gate (replaces the per-feature boolean guards). Seeds re-run whenever the stored
// value is below App.CURRENT_SEED_VERSION; a restored backup carries an older value, so this
// version's feature defaults re-apply after a restore ("new features appear"). See BackupGate.
val SeedVersionKey = intPreferencesKey("seed_version")
// Legacy boolean guard, kept only to detect pre-SeedVersion installs (treated as seed v1).
val JrDefaultsAppliedKey = booleanPreferencesKey("jr_defaults_applied_v2")
// One-time guard: defaults the in-app language to Spanish unless the user picked a language.
val SpanishDefaultAppliedKey = booleanPreferencesKey("spanish_default_applied")
// One-time migration to force the canvas toggles ON (user request: all canvas/lienzo toggles enabled).
val CanvasDefaultOnAppliedKey = booleanPreferencesKey("canvas_default_on_applied")
// One-time (fresh key): auto-enable High-Performance Mode for existing users on LOW-tier / TV / car devices.
val HighPerfModeSeedAppliedKey = booleanPreferencesKey("high_perf_mode_seed_applied_v1")
// Re-migration (fresh key): corrects the over-aggressive perf-mode auto-enable. Turns High-Performance Mode
// OFF on televisions (premium: 1080p video, home carousels, high-res covers) and on capable phones wrongly
// forced into it by the old ~4 GB LOW threshold. Never enables it. See App.migratePerfModeReseedV2.
val PerfModeReseedV2AppliedKey = booleanPreferencesKey("perf_mode_reseed_v2_applied")
// Re-migration (fresh key, runs AFTER PerfModeReseedV2): the V2 reseed forced perf-mode OFF on ALL
// televisions, which also stripped it from genuinely WEAK Android-TV boxes / car head-units. This
// re-enables High-Performance Mode ONLY on genuinely LOW-tier devices whose flag isn't already ON.
// Never touches capable (tier != LOW) phones/TVs. See App.migratePerfModeCapabilityV3.
val PerfModeCapabilityV3AppliedKey = booleanPreferencesKey("perf_mode_capability_v3_applied")

/** Row 987: «Canvas (lienzo)» turned on once on a TV (App.applyTvCanvasOnV1). */
val TvCanvasOnV1AppliedKey = booleanPreferencesKey("tv_canvas_on_v1_applied")
// One-time migration: mini-player background back to DEFAULT so its text stays readable (gray onSurface)
// in light mode. The seeded APPLE_MUSIC mini background forced white text, illegible on a light bar.
val MiniPlayerDefaultBgAppliedKey = booleanPreferencesKey("miniplayer_default_bg_applied")
// One-time migration: appearance follows the SYSTEM theme (user request: start in system theme).
val ThemeSystemDefaultAppliedKey = booleanPreferencesKey("theme_system_default_applied")
// One-time migration v2: force the clean "system theme only" state on update (AUTO + pureBlack OFF +
// dynamic ON), so existing users land on the new system theme and never see two theme cards selected.
val ThemeSystemOnlyV2AppliedKey = booleanPreferencesKey("theme_system_only_v2_applied")
// One-time migration: turn on the requested playback defaults (crossfade ON @ 9s, skip silence ON,
// skip silence instantly ON) for existing users once; afterwards their own choices are respected.
val PlaybackDefaultsV1AppliedKey = booleanPreferencesKey("playback_defaults_v1_applied")
// v2: crossfade duration 11s + linear curve (user request). Re-applied once on update.
val PlaybackDefaultsV2AppliedKey = booleanPreferencesKey("playback_defaults_v2_applied")
val PlaybackDefaultsV3AppliedKey = booleanPreferencesKey("playback_defaults_v3_applied")
// v4: crossfade duration 10s, keep equal-power curve (user chose constant-volume over strict linear).
val PlaybackDefaultsV4AppliedKey = booleanPreferencesKey("playback_defaults_v4_applied")
// v5: crossfade duration 13s, equal-power ("transición suave") curve. Re-applied once on this update.
val PlaybackDefaultsV5AppliedKey = booleanPreferencesKey("playback_defaults_v5_applied")
// v6 (FRESH key): best crossfade default is 9s (equal-power). Re-applies once even for users whose
// V5/AudioDefaultsV2 flags already landed the old 13s default; only moves users still on that 13s default.
val CrossfadeDefault9AppliedKey = booleanPreferencesKey("crossfade_default_9_applied")

/** Owner directive 2026-09-05: crossfade duration default 8 s ("la quiero en 8 segundos por defecto"). */
val CrossfadeDefault8AppliedKey = booleanPreferencesKey("crossfade_default_8_applied")

// Owner order (0.6.127): FORCED once on update (fresh key — a set flag or versionCode bump alone never
// re-runs a one-time migration): transition 5s + curve 7 "Respiro profundo", SponsorBlock ON, and
// prevent-duplicate-tracks-in-queue ON. The user's later choices win forever after.
val Defaults0127AppliedKey = booleanPreferencesKey("defaults_0_6_127_applied")

// Owner order (0.6.127): on HIGH-tier (gama alta) glass-eligible devices, auto-enable Liquid Glass —
// the global switch + the mini-player background — once. Evaluated per install on current hardware;
// the user's later choices win forever after.
val LiquidGlassHighTierV1AppliedKey = booleanPreferencesKey("liquid_glass_high_tier_v1_applied")

// 🔴 ORDEN DEL DUEÑO (2026-09-17): *"en los dispositivos que la app detecte que son de gama alta y
// puedan mover bien el liquid glass y la función de cristal interactivo, que lo active por defecto para
// que tenga la mejor experiencia visual"*.
//
// CLAVE FRESCA, y hace falta que lo sea: [LiquidGlassHighTierV1AppliedKey] ya está marcada en todo el
// mundo que actualizó desde 0.6.127, así que colgar el cristal interactivo de aquella nunca se
// ejecutaría — un flag ya puesto (o subir el versionCode) jamás vuelve a correr una migración. Es la
// misma lección escrita tres veces más arriba en este archivo.
//
// Enciende DOS cosas, y las dos hacen falta para que se vea algo: el maestro de Liquid Glass y el
// cristal interactivo. La fila del interactivo está deshabilitada mientras el maestro esté apagado, así
// que escribir solo una sería un ajuste que promete y no dibuja.
//
// Se evalúa sobre el hardware REAL de este teléfono con el mismo test que la migración de 0.6.127
// (`isGlassEligible` + tier HIGH), reutilizado a propósito: dos criterios distintos para "gama alta"
// acabarían dejando encendido el maestro y apagado el interactivo, o al revés. Una sola vez, y a partir
// de ahí manda siempre lo que el usuario elija.
val LiquidGlassInteractiveHighTierV1AppliedKey =
    booleanPreferencesKey("liquid_glass_interactive_high_tier_v1_applied")

// 0.6.148 — UNDO the mini-player half of the order above, once, with a FRESH key (a set flag or a
// versionCode bump alone never re-runs a one-time migration).
//
// [LiquidGlassHighTierV1AppliedKey] wrote LIQUID_GLASS into [MiniPlayerBackgroundStyleKey] on every
// HIGH-tier eligible device without being asked, and the owner objected to the result TWICE ("por qué
// me sigue saliendo el reproductor flotante y sus botones flotantes en liquid glass"). The redesign's
// mini pill now HONOURS that key (ui/newui/AuraShell.kt), so leaving the written value in place would
// hand him back, on the first launch after the update, the exact look he complained about — this time
// through a control he never touched.
//
// Scope is deliberately the narrowest that fixes it: it rewrites the value ONLY when it still reads
// LIQUID_GLASS, it touches no other key (the global glass switch is the glass door's own business),
// and it runs after every other seed so it also catches the launch where the 0.6.127 order writes that
// value for the first time. The cost of being wrong is one tap: the control that sets it is restored
// to Ajustes ▸ Apariencia in the same release, so anyone who genuinely wants the frosted pill picks it
// again and that choice wins forever after.
val MiniPlayerGlassUndoV1AppliedKey = booleanPreferencesKey("miniplayer_glass_undo_v1_applied")

// Owner order: mini-player default style = Desenfoque (BLUR) on API 31+, once. Runs after the DEFAULT
// seed / glass-undo migrations so upgrades that still sit on DEFAULT or the forced LIQUID_GLASS land
// on BLUR without clobbering a deliberate user pick of GRADIENT / GLOW / APPLE_MUSIC / LIVE_MESH.
val MiniPlayerBlurDefaultV1AppliedKey = booleanPreferencesKey("miniplayer_blur_default_v1_applied")

// Owner order (0.6.130): default curve → 4 "Ascenso" — he heard Respiro profundo's BY-DESIGN center
// valley as an unwanted gap; what he describes (both songs together, one down while the other rises,
// no space) IS the Ascenso shape. FORCED once; duration stays 5s; user choices win afterwards.
val Defaults0130CurveAppliedKey = booleanPreferencesKey("defaults_0_6_130_curve_applied")
/** Owner 2026-12-17: curve 1 «Suave» was removed (same gains as curve 4); one-shot that moves a stored 1 to 4. */
val CrossfadeCurve1To4AppliedKey = booleanPreferencesKey("crossfade_curve_1_to_4_20261217_applied")

// Owner order (0.6.132): same-album pairs were skipping the crossfade ON PURPOSE (gapless bypass,
// default ON) — he hears every skipped blend as "me corta la transición". Forced OFF once; the
// gapless purist can re-enable it in Ajustes.
val Defaults0132GaplessOffAppliedKey = booleanPreferencesKey("defaults_0_6_132_gapless_off_applied")

/** 0.6.136 one-time repair of the legacy seeded accent (0xFF36C5E0) that made the app look like the user
 *  had picked a custom colour, hiding the dynamic-theme switch and every palette selection. */
val ThemeAccentRepairV1AppliedKey = booleanPreferencesKey("theme_accent_repair_v1_applied")
// Row 353: one-time move of the full-screen player's background to «Predeterminado» = the Inicio look.
val PlayerBgHomeLookV1AppliedKey = booleanPreferencesKey("player_bg_home_look_v1_applied")
// One-time (V2, FRESH key): re-apply ALL audio defaults — EQ house curve + preamp, crossfade 5s
// equal-power, Safe Volume ON — for EVERYONE, including
// users whose per-feature flags were already set by the brief 0.6.75/0.6.76 builds (so the settings
// actually land on this update). The seeded curve follows the owner's latest directive: 2026-09-05
// seeds "Aura Hi-Res v2" + preamp +2.3 dB; until 2026-09-04 it was "Aura Hi-Res" (+2 dB, owner pick
// of 2026-08-26; the seed used to be Audiophile at +3, and the V4 migration lowered installs still
// on +3 — the V5 migration below now raises installs still on +2 to +2.3).
val AudioDefaultsV2AppliedKey = booleanPreferencesKey("audio_defaults_v2_applied")
// One-time (FRESH key, HALLAZGO-046, owner request): raise the EQ preamp default from 0.0 to +3.0 dB
// for everyone still on the seeded default. Runs AFTER migrateAudioDefaultsV2 so the seed it bumps
// already exists on fresh installs; users who chose their own preamp (anything != 0.0) keep it.
val EqPreampDefault3DbAppliedKey = booleanPreferencesKey("eq_preamp_default_3db_applied")
// One-time (FRESH key, owner request 2026-08-26): lower the EQ preamp default from +3.0 to +2.0 dB —
// the owner tested +3 and wants the stock experience at +2. Runs AFTER migrateEqPreampDefaultV3;
// users who chose their own preamp (anything != +3.0) keep it.
val EqPreampDefault2DbAppliedKey = booleanPreferencesKey("eq_preamp_default_2db_applied")
// One-time (FRESH key, owner request 2026-09-05 — Aura Hi-Res v2 directive): raise the EQ preamp
// default from +2.0 to +2.3 dB. Runs AFTER migrateEqPreampDefaultV4; users who chose their own
// preamp (anything != +2.0) keep it. The migrateAudioDefaultsV2 seed writes +2.3 directly on fresh
// installs, so on those devices this migration only ever stamps its flag (the stored value already
// matches).
val EqPreampDefault23DbAppliedKey = booleanPreferencesKey("eq_preamp_default_23db_applied")
// One-time (V6, owner order 2026-09-16: "el preamp quiero que esté +2.2 dB, y a veces cuando reviso está
// en 0.0 dB"). Settles every install on the single house value, EqConstants.DEFAULT_PREAMP_DB. Two values
// count as "not chosen by the user" and are migrated: +2.3 (the V5 default this replaces) and 0.0 — the
// number MusicService.resetEqPreamp used to write behind the user's back on every Safe Volume ON -> OFF,
// which is the "a veces" in the report. Any other preamp is a deliberate choice and is left alone.
val EqPreampDefault22DbAppliedKey = booleanPreferencesKey("eq_preamp_default_22db_applied")
// One-time: force infinite playback (auto-radio at end of album/playlist/queue) ON for EVERYONE — the owner
// wants endless playback always active. Fresh key so it re-applies even for users who had it toggled off.
val InfinitePlaybackForcedOnKey = booleanPreferencesKey("infinite_playback_forced_on_v1")
// One-time (FRESH key): force "Safe Volume" ON for EVERYONE on this update — new installs and existing
// users, including anyone who previously turned it off (owner wants it on unconditionally). Re-applies once
// even though SafeVolumeEnabledKey may already be set, then remembers it so the user can toggle it off after.
val SafeVolumeDefaultOnAppliedKey = booleanPreferencesKey("safe_volume_default_on_applied")
// One-time (FRESH key): seed the standard-layout lyrics blur (LyricsStandardBlurKey) ON for everyone —
// the default lyric style is APPLE_V2, whose Apple-style blur is gated on that key (default false), so the
// advertised blur was invisible by default. Re-applies once; the user can toggle it off afterwards.
val LyricsBlurDefaultOnV1AppliedKey = booleanPreferencesKey("lyrics_blur_default_on_v1_applied")
// One-time (FRESH key): default the Add-to-playlist dialog sort to LAST_UPDATED descending for EVERYONE —
// recently-added-to playlists first. Re-applies once even if AddToPlaylistSortTypeKey was already set;
// the in-dialog sort header stays functional so the user can change it afterwards.
val AddToPlaylistLastUpdatedDefaultV1AppliedKey =
    booleanPreferencesKey("add_to_playlist_last_updated_default_v1_applied")
// Manual override: force the wide "Spotify split" layout ON even on a device the app wouldn't auto-detect as
// big (e.g. a phone/tablet the user WANTS the split on). ORed into rememberIsWideLayout() — and it is ALSO
// the manual escape hatch for rememberIsTvOrCar(), since TV boxes / car head units running plain Android
// don't report as TV.
val ForceSplitViewKey = booleanPreferencesKey("force_split_view")

/**
 * Wide windows with the "Interfaz nueva" (foldable open, tablet): the expanded player opens as a RIGHT PANE next to
 * the screen you were browsing (true, the default — Spotify's split view) or as the full-screen player (false).
 * Toggled from the button at the top-left of the player.
 */
val AuraWidePlayerSplitKey = booleanPreferencesKey("aura_wide_player_split")

/** Row 1998: the share of the window the user left the split player at by dragging the bar beside it; 0 = the default share. */
val AuraWidePlayerPaneFractionKey = floatPreferencesKey("aura_wide_player_pane_fraction")
// Rotating to landscape with the Apple-Music animated canvas active used to REPLACE the whole player with a
// bare fullscreen canvas + an auto-hiding transport — no cover, title, progress, queue or lyrics (registry
// #48: "en horizontal se pierde toda la interfaz, solo queda la imagen animada"). That immersive view is now
// an explicit CHOICE, default OFF, instead of an automatic consequence of rotating. The VIDEO fullscreen
// path is separate and unaffected.
val ImmersiveCanvasOnRotateKey = booleanPreferencesKey("immersive_canvas_on_rotate")
// Set before the YouTube Music login (which cold-restarts the app) so that, after the restart, we
// return the user to the YouTube Music sync selection screen — like Spotify's import flow.
val OpenYtmSyncAfterLoginKey = booleanPreferencesKey("open_ytm_sync_after_login")
val SpotifySpDcKey = stringPreferencesKey("spotify_sp_dc")
val SpotifySpKeyKey = stringPreferencesKey("spotify_sp_key")
val SpotifyAccountNameKey = stringPreferencesKey("spotify_account_name")
val SpotifyAccountAvatarUrlKey = stringPreferencesKey("spotify_account_avatar_url")
val SpotifyAccessTokenKey = stringPreferencesKey("spotify_access_token")
val SpotifyAccessTokenExpiresAtKey = longPreferencesKey("spotify_access_token_expires_at")
// SPOTIFY LYRICS + CANVAS (SimpMusic parity). Both opt-in, default OFF — same default SimpMusic
// ships — and both REQUIRE a logged-in sp_dc session (the providers/toggle gate on SpotifySpDcKey,
// matching SimpMusic's isEnable = spotifyLoggedIn rows). Enabling either is an explicit choice that
// tells Spotify's servers which tracks are being looked up.
val EnableSpotifyLyricsKey = booleanPreferencesKey("enable_spotify_lyrics")
val EnableSpotifyCanvasKey = booleanPreferencesKey("enable_spotify_canvas")
val EnableLegacyIconKey = booleanPreferencesKey("enableLegacyIcon")
val EnableHighRefreshRateKey = booleanPreferencesKey("enableHighRefreshRate")
val DynamicThemeKey = booleanPreferencesKey("dynamicTheme")
// Aura Hi-Res theme: opt-in audiophile palette derived from the brand purple. Default off (current
// look stays the default). Wired into echomusicTheme in MainActivity.
val SelectedThemeColorKey = intPreferencesKey("selectedThemeColor")
// The accent the user picked BY HAND (hex field / HSV wheel in ThemeScreen), kept so the "custom"
// swatch keeps showing their colour and the picker reopens on it even after they try a preset.
// FRESH key on purpose: [SelectedThemeColorKey] stays the one live accent seed the whole theme
// pipeline reads, so nobody's existing colour moves or resets on update (project rule: never
// repurpose a key). 0 == never set a custom colour, which is exactly today's behaviour.
val CustomAccentColorKey = intPreferencesKey("customAccentColorArgb")
// Optional per-role colour overrides for classic ColorScheme + AuraPalette (ThemeScreen
// "Personalizar roles"). FRESH keys; 0 == automatic (today's derived look). Never repurpose.
val CustomBackgroundColorKey = intPreferencesKey("customBackgroundArgb")
val CustomSurfaceColorKey = intPreferencesKey("customSurfaceArgb")
val CustomOnBackgroundColorKey = intPreferencesKey("customOnBackgroundArgb")
val CustomOnSurfaceVariantColorKey = intPreferencesKey("customOnSurfaceVariantArgb")
val CustomOutlineColorKey = intPreferencesKey("customOutlineArgb")
val CustomOnPrimaryColorKey = intPreferencesKey("customOnPrimaryArgb")
// How literally the accent seed is applied — see [iad1tya.echo.music.ui.theme.AccentVividness].
// FRESH key, default SOFT == byte-for-byte today's Material 3 tonal look.
val AccentVividnessKey = stringPreferencesKey("accentVividness")
// Named, hand-authored app theme — see [iad1tya.echo.music.ui.theme.ThemePreset]. FRESH key, default
// NONE == byte-for-byte today's seed-driven look, so an update repaints nobody. Set to MUESTREO the
// whole colour scheme (surfaces included) comes from the app icon's palette instead of the seed
// engine; selecting any swatch, Dynamic or a typed hex puts it back to NONE.
val AppThemePresetKey = stringPreferencesKey("appThemePreset")
val DarkModeKey = stringPreferencesKey("darkMode")
val PureBlackKey = booleanPreferencesKey("pureBlack")
val DefaultOpenTabKey = stringPreferencesKey("defaultOpenTab")
val GridItemsSizeKey = stringPreferencesKey("gridItemSize")
val SliderStyleKey = stringPreferencesKey("sliderStyle")
val SquigglySliderKey = booleanPreferencesKey("squigglySlider")
val GlobalHapticsKey = booleanPreferencesKey("globalHaptics")
// Registry row 806 (owner decision H2): the ~100 ms tick while dragging. A NEW key, default OFF: GlobalHapticsKey keeps
// the tap haptics and its stored value; nobody had a saved scroll choice to override.
val ScrollHapticsKey = booleanPreferencesKey("scrollHaptics")
val SwipeToSongKey = booleanPreferencesKey("SwipeToSong")
val SwipeToRemoveSongKey = booleanPreferencesKey("SwipeToRemoveSong")
val UseNewPlayerDesignKey= booleanPreferencesKey("useNewPlayerDesign")
val ShowCodecOnPlayerKey = booleanPreferencesKey("showCodecOnPlayer")
val HidePlayerSliderKey = booleanPreferencesKey("hidePlayerSlider")
val HidePlayerThumbnailKey = booleanPreferencesKey("hidePlayerThumbnail")
val ThumbnailCornerRadiusKey = floatPreferencesKey("thumbnailCornerRadius")
val CropAlbumArtKey = booleanPreferencesKey("cropAlbumArt")
val PauseOnMute = booleanPreferencesKey("pauseOnMute")
val ResumeOnBluetoothConnectKey = booleanPreferencesKey("resumeOnBluetoothConnect")
val KeepScreenOn = booleanPreferencesKey("keepScreenOn")

enum class SliderStyle {
    DEFAULT,
    WAVY,
    SLIM,
    // Registry row 1201: the song's waveform, played part tinted (Levyra). Stored by name, so it is appended.
    WAVEFORM,
}

const val SYSTEM_DEFAULT = "SYSTEM_DEFAULT"
val AppLanguageKey = stringPreferencesKey("appLanguage")
val ContentLanguageKey = stringPreferencesKey("contentLanguage")
val ContentCountryKey = stringPreferencesKey("contentCountry")
val SuggestionRegionKey = stringPreferencesKey("suggestionRegion")
val EnableKugouKey = booleanPreferencesKey("enableKugou")
val EnableLrcLibKey = booleanPreferencesKey("enableLrclib")
val EnableBetterLyricsKey = booleanPreferencesKey("enableBetterLyrics")
val EnableSimpMusicKey = booleanPreferencesKey("enableSimpMusic")
val EnableYouLyPlusKey = booleanPreferencesKey("enableYouLyPlus")
val EnablePaxsenixKey = booleanPreferencesKey("enablePaxsenix")
val UnisonLyricsEnabledKey = booleanPreferencesKey("unison_lyrics_enabled")
val EnableLimusicKey = booleanPreferencesKey("enableLimusic")
val EnableNeteaseKey = booleanPreferencesKey("enableNetease")
val EnableQQMusicKey = booleanPreferencesKey("enableQQMusic")
val EnableLrcRedKey = booleanPreferencesKey("enableLrcRed")
// Row 1062: OFF by default (owner 2026-12-10, «Quitarla del orden por defecto»); the switch in Ajustes > Contenido turns it on.
val EnableYouTubeSubtitleLyricsKey = booleanPreferencesKey("enableYouTubeSubtitleLyrics")
// RETIRED (owner 2026-10-20: "que la app pueda mostrar todo el contenido que es para mayores de edad, que no
// haya nada que me oculte"; before: "nunca quiero que restrinjas a los usuarios el contenido explícito").
// "Ocultar contenido explícito" no longer exists: no screen writes this key and the old stored value lives
// under the former name "hideExplicit", which nobody reads any more — so a user (or a restored backup) that
// had hiding ON is silently back to "show everything". The symbol stays only because ~25 call sites still
// read it with `false` as default and an always-false read is exactly what the owner wants; do NOT point it
// back at "hideExplicit" or add a toggle (guard: ExplicitContentNeverHiddenGuardTest).
val HideExplicitKey = booleanPreferencesKey("hideExplicit_retired")
val HideVideoSongsKey = booleanPreferencesKey("hideVideoSongs")

/** Owner 2026-12-08: the phone's «Calidad de vídeo» — 0 = Auto, else the chosen height (2160…144), kept for every video. */
val VideoQualityHeightKey = intPreferencesKey("videoQualityHeight")
val HideYoutubeShortsKey = booleanPreferencesKey("hideYoutubeShorts")
val ShowArtistDescriptionKey = booleanPreferencesKey("showArtistDescription")
val ShowArtistSubscriberCountKey = booleanPreferencesKey("showArtistSubscriberCount")
val ShowMonthlyListenersKey = booleanPreferencesKey("showMonthlyListeners")
val ShowArtistVideoKey = booleanPreferencesKey("showArtistVideo")
val ShowArtistBackgroundVideoKey = booleanPreferencesKey("showArtistBackgroundVideo")
val ProxyEnabledKey = booleanPreferencesKey("proxyEnabled")
val ProxyUrlKey = stringPreferencesKey("proxyUrl")
val ProxyTypeKey = stringPreferencesKey("proxyType")
val ProxyUsernameKey = stringPreferencesKey("proxyUsername")
val ProxyPasswordKey = stringPreferencesKey("proxyPassword")
val YtmSyncKey = booleanPreferencesKey("ytmSync")

/** Row 2102: likes and subscriptions follow the YouTube account while the app is open. On unless the user turns it off. */
val AccountLiveSyncKey = booleanPreferencesKey("accountLiveSync")

val AudioQualityKey = stringPreferencesKey("audioQuality")
val IpVersionKey = stringPreferencesKey("ipVersion")

enum class AudioQuality {
    OPUS,
    SAAVN,
    LOSSLESS,
}

val DownloadQualityKey = stringPreferencesKey("downloadQuality")

enum class DownloadQuality {
    YOUTUBE,
    SAAVN,
    LOSSLESS,
}

val AudioOffload = booleanPreferencesKey("enableOffload")

val PersistentQueueKey = booleanPreferencesKey("persistentQueue")
val PersistentShuffleAcrossQueuesKey = booleanPreferencesKey("persistentShuffleAcrossQueues")
val RememberShuffleAndRepeatKey = booleanPreferencesKey("rememberShuffleAndRepeat")
val ShuffleModeKey = booleanPreferencesKey("shuffleMode")
/** One-shot flag: the bulk-imported "heard before" rows were removed from the no-repeat memory (row 322). */
val EnhancedShuffleSeedImportCleanupKey = booleanPreferencesKey("enhanced_shuffle_seed_import_cleanup_v1")
// "¿Volver a la cola anterior?", default ON. When on, leaving a listening list (playlist / auto-playlist /
// library) to play an album or an artist snapshots the outgoing queue IN MEMORY and, once the user leaves
// the screen he jumped to, a snackbar offers to resume it at the same song and second. Off = nothing is
// captured at all (MusicService.captureQueueForResumeOffer returns first thing), not merely a hidden
// prompt. The snapshot expires after PreviousQueueRule.OFFER_TTL_MS and never touches disk.
val PreviousQueueOfferKey = booleanPreferencesKey("previousQueueOffer")

// "Enviar métricas de reproducción a Google" (SimpMusic v2.0.0 sendBackToGoogle model). Default OFF —
// same default SimpMusic ships. When ON, once a listen crosses the history threshold MusicService sends
// the full tracking ping (videostats playback + atr + first watchtime heartbeat, one shared cpn), which
// is what a real YT Music client sends and what makes YouTube's server-side history/radio quality see
// the play. OFF = the ping is skipped entirely (previous behavior: always-on playback URL only).
val SendPlaybackMetricsKey = booleanPreferencesKey("sendPlaybackMetrics")

// AIMP-style smooth entry on MANUAL track changes (skip/next/tap): the new song fades in over ~400ms
// instead of slamming in at full level. Default ON (owner request). Auto-advance crossfade unaffected.
val FadeOnManualChangeKey = booleanPreferencesKey("fade_on_manual_change")
val SkipSilenceKey = booleanPreferencesKey("skipSilence")
val SkipSilenceInstantKey = booleanPreferencesKey("skipSilenceInstant")
val AudioNormalizationKey = booleanPreferencesKey("audioNormalization")
// "Safe Volume" (default ON as of this update — one-time forced ON for everyone via
// SafeVolumeDefaultOnAppliedKey; still user-toggleable afterwards): brings loud masters DOWN toward a
// reference (attenuate-only) + a gentle limiter, applied in the live float Superpowered EQ processor, so
// loud tracks don't blast at full native level. Does not break Hi-Res output.
val SafeVolumeEnabledKey = booleanPreferencesKey("safeVolume")
val TidalSimulationEnabledKey = booleanPreferencesKey("tidalSimulation")

/**
 * Row 793: the dynamic de-esser's own switch (equalizer ▸ Efectos). Default ON, so an update changes
 * nothing. MusicService (hint + collector) and AxionEqScreen (the switch) MUST read [DeEsserDefault].
 * Guarded by `DeEsserSwitchGuardTest`.
 */
val DeEsserEnabledKey = booleanPreferencesKey("eq_de_esser_enabled")

/** The ONE default of [DeEsserEnabledKey]. */
const val DeEsserDefault = true
val AutoLoadMoreKey = booleanPreferencesKey("autoLoadMore")
val DisableLoadMoreWhenRepeatAllKey = booleanPreferencesKey("disableLoadMoreWhenRepeatAll")
val AutoDownloadOnLikeKey = booleanPreferencesKey("autoDownloadOnLike")
val SimilarContent = booleanPreferencesKey("similarContent")
val AutoSkipNextOnErrorKey = booleanPreferencesKey("autoSkipNextOnError")
val StopMusicOnTaskClearKey = booleanPreferencesKey("stopMusicOnTaskClear")
val ShufflePlaylistFirstKey = booleanPreferencesKey("shufflePlaylistFirst")
val PreventDuplicateTracksInQueueKey = booleanPreferencesKey("preventDuplicateTracksInQueue")
val CrossfadeEnabledKey = booleanPreferencesKey("crossfadeEnabled")
val CrossfadeDurationKey = floatPreferencesKey("crossfadeDuration")

/**
 * Every read default and the fresh-install seed. Fila 362 set 6 s (2026-10-09); the owner moved new installs to
 * 8 s on 2026-12-17 («8 s con Transición DJ», which already defaults ON). Existing users keep what they have:
 * migrateCrossfade6s20261009 is a one-shot that has already run for them.
 */
const val CrossfadeDefaultSeconds = 8f

/** Fila 362 — one-shot: puts everyone's crossfade on [CrossfadeDefaultSeconds] once. */
val CrossfadeDefault6AppliedKey = booleanPreferencesKey("crossfade_default_6s_20261009_applied")
/** Owner 2026-12-17 («por default la transición suave sí o sí para todos … en 8 segundos»): one-shot, see App. */
val CrossfadeSmooth8sStableAppliedKey = booleanPreferencesKey("crossfade_smooth_8s_20261217_applied")
val CrossfadeGaplessKey = booleanPreferencesKey("crossfadeGapless")
// Transition curve: 0 = Linear, 1 = Smooth/equal-power (default, no volume dip), 2 = Long S-curve,
// 3 = Exponential (quick). (Matches CrossfadeMath.getGains + the PlayerSettings labels.)
val CrossfadeCurveKey = intPreferencesKey("crossfadeCurve")

/** Fila 1180 («Transición DJ»): filter sweep during the crossfade. Every read default: OFF (owner 2026-12-18). */
val CrossfadeDjTransitionKey = booleanPreferencesKey("crossfadeDjTransition")
/** Row 2370 («DJ Pro»): the automatic mixes of «Transición DJ» made as a live DJ does. Every read default: OFF. */
val CrossfadeDjProKey = booleanPreferencesKey("crossfadeDjPro")
/**
 * Row 2399 (owner 2027-01-01: «lanza la estable pero sin el DJ pro todavía»): «DJ Pro» is only in the betas. In a stable version it
 * is nowhere to be seen; who left it on in a beta keeps the value and has «Transición DJ» on meanwhile, which they can switch off.
 */
val DJ_PRO_OFFERED = djProOfferedIn(iad1tya.echo.music.BuildConfig.VERSION_NAME)
fun djProOfferedIn(version: String): Boolean = '-' in version
/** Owner 2026-12-18 («desactivada por default … para todos los usuarios en la futura actualización»): one-shot, see App. */
val CrossfadeDjOff20261218AppliedKey = booleanPreferencesKey("crossfade_dj_off_20261218_applied")
/** Owner 2026-12-18: the one-time bubble under the player's speaker («Transición DJ» is there) was shown. */
val DjSpeakerHintShownKey = booleanPreferencesKey("dj_speaker_hint_shown")

// 0.6.92 Descifrado de YouTube — wall-clock ms of the last user-initiated cipher refresh, for a light
// UI cooldown on the "Descifrado de YouTube" settings screen. Does not affect cipher behaviour.
val CipherManualRefreshAtKey = longPreferencesKey("cipherManualRefreshAtMs")


val MaxImageCacheSizeKey = intPreferencesKey("maxImageCacheSize")
val MaxSongCacheSizeKey = intPreferencesKey("maxSongCacheSize")
val ExportDirectoryUriKey = stringPreferencesKey("exportDirectoryUri")
val ExportingSongIdsKey = stringPreferencesKey("exportingSongIds")
val ExportedSongIdsKey = stringPreferencesKey("exportedSongIds")
/** Song ids exported as social MP4 (Biblioteca ▸ Vídeos exportados). */
val ExportedVideoIdsKey = stringPreferencesKey("exportedVideoIds")
/**
 * SAF content URIs for exported files: `songId\u001Furi\u001EsongId\u001Furi…`
 * Used to share / reopen the file the user exported (not the YouTube stream).
 */
val ExportedFileUrisKey = stringPreferencesKey("exportedFileUris")
/**
 * Row 694: how many entries [ExportedSongIdsKey], [ExportedVideoIdsKey] and [ExportedFileUrisKey] keep. AudioExportService
 * stores them newest first; LocalSongScanner puts the device videos it finds for the first time BEHIND the listed
 * entries, so a scan never pushes an export out (row 777). Past the cap the
 * OLDEST export silently leaves «Exportadas» and stops playing offline (its uri is gone), so it was raised from 1000.
 * Cost, all in the settings DataStore that every edit rewrites: ~12 B per id and ~175 B per SAF uri entry, i.e. about
 * 1 MB only for someone who really has 5000 exported files (tens of GB of MP3s); nothing for everybody else.
 */
const val ExportedEntriesCap = 5_000
/** Set of deleted playlist browseIds so remote sync does not re-import them */
val SuppressedPlaylistIdsKey = stringPreferencesKey("suppressedPlaylistIds")
val EnableExportAsMp3Key = booleanPreferencesKey("enableExportAsMp3")
/** One-shot: seed Export as MP3 ON for installs that never wrote the key. */
val EnableExportAsMp3DefaultOnV1AppliedKey = booleanPreferencesKey("enable_export_as_mp3_default_on_v1_applied")
/**
 * One-shot (0.6.160): clear Coil memory+disk cache after LocalAudioArtFetcher started preferring
 * ID3 APIC over MediaStore loadThumbnail (which had cached blank/generic thumbs for the same URIs).
 */
val LocalAudioArtApicV1AppliedKey = booleanPreferencesKey("local_audio_art_apic_v1_applied")

/**
 * One-shot (0.6.164): clear Coil caches after localaudioart models switched to encoded
 * `localaudioart://a/…#apic2` (nested content:// strings were failing Coil/ContentResolver).
 */
val LocalAudioArtApicV2AppliedKey = booleanPreferencesKey("local_audio_art_apic_v2_applied")

/**
 * One-shot purge of the LEGACY listen-cache keys (`yt-stream-o-XXXX-<itag>`, the rotating
 * stream-id format of every beta before 2026-09-04's stable-videoId key). Those orphans are
 * invisible to the "En caché" list, un-evictable under the default unlimited setting, and were
 * re-created on every listen. A real videoId is EXACTLY 11 chars; the o-XXXX ids are ~26.
 */
val StreamCacheOrphanPurgeAppliedKey = booleanPreferencesKey("stream_cache_orphan_purge_applied")

val PauseListenHistoryKey = booleanPreferencesKey("pauseListenHistory")
val PauseSearchHistoryKey = booleanPreferencesKey("pauseSearchHistory")
val DisableScreenshotKey = booleanPreferencesKey("disableScreenshot")

val DiscordTokenKey = stringPreferencesKey("discordToken")
val EnableDiscordRPCKey = booleanPreferencesKey("discordRPCEnable")
val DiscordUseDetailsKey = booleanPreferencesKey("discordUseDetails")
val DiscordStatusKey = stringPreferencesKey("discordStatus")
val DiscordButton1TextKey = stringPreferencesKey("discordButton1Text")
val DiscordButton1VisibleKey = booleanPreferencesKey("discordButton1Visible")
val DiscordButton2TextKey = stringPreferencesKey("discordButton2Text")
val DiscordButton2VisibleKey = booleanPreferencesKey("discordButton2Visible")
val DiscordActivityTypeKey = stringPreferencesKey("discordActivityType")
val DiscordActivityNameKey = stringPreferencesKey("discordActivityName")
val DiscordAdvancedModeKey = booleanPreferencesKey("discordAdvancedMode")


val EnableGoogleCastKey = booleanPreferencesKey("enableGoogleCast")


val ListenTogetherUsernameKey = stringPreferencesKey("listenTogetherUsername")
/**
 * Use Aura's own rooms (aura-rooms Worker, only between Aura users). Row 818 (owner decision B1): always true now — the client no
 * longer reads it, a stored `false` is rewritten once ([ListenTogetherAuraOnlyAppliedKey]) and the screens read it for the code length.
 */
val ListenTogetherAuraRoomsKey = booleanPreferencesKey("listenTogetherAuraRooms")
/** Row 818: the one-time rewrite of [ListenTogetherAuraRoomsKey] to true has run. */
val ListenTogetherAuraOnlyAppliedKey = booleanPreferencesKey("listen_together_aura_only_applied")
val ListenTogetherAutoApprovalKey = booleanPreferencesKey("listenTogetherAutoApproval")
val ListenTogetherBlockedUsersKey = stringPreferencesKey("listenTogetherBlockedUsers")
val ListenTogetherInTopBarKey = booleanPreferencesKey("listenTogetherInTopBar")

val ListenTogetherSessionTokenKey = stringPreferencesKey("listenTogetherSessionToken")
val ListenTogetherRoomCodeKey = stringPreferencesKey("listenTogetherRoomCode")
val LastFMSessionKey = stringPreferencesKey("lastfmSession")
val LastFMUsernameKey = stringPreferencesKey("lastfmUsername")
val EnableLastFMScrobblingKey = booleanPreferencesKey("lastfmScrobblingEnable")
val LastFMUseNowPlaying = booleanPreferencesKey("lastfmUseNowPlaying")


// Last.fm taste import (opt-in, SECONDARY signal). When ON for a logged-in Last.fm user, a daily worker caches
// the user's Last.fm top artists + loved tracks and the on-device AffinityEngine folds them into per-NAME
// affinity ONLY as a capped, cross-app seed — real local plays always stay primary. Default OFF => zero change.
val LastFmTasteCacheKey = stringPreferencesKey("lastfmTasteCache")
val LastFmTasteFetchedAtKey = longPreferencesKey("lastfmTasteFetchedAt")

val ScrobbleDelayPercentKey = floatPreferencesKey("scrobbleDelayPercent")
val ScrobbleMinSongDurationKey = intPreferencesKey("scrobbleMinSongDuration")
val ScrobbleDelaySecondsKey = intPreferencesKey("scrobbleDelaySeconds")

// ListenBrainz scrobbling (opt-in, network-only). Default OFF; nothing is submitted unless enabled AND a
// user token is set. Routed through ScrobbleManager alongside Last.fm so playback wiring stays untouched.
val ListenBrainzEnabledKey = booleanPreferencesKey("listenBrainzEnabled")
val ListenBrainzTokenKey = stringPreferencesKey("listenBrainzToken")

// ListenBrainz taste import (opt-in, SECONDARY signal; takes the place of the removed Last.fm import). When ON with a
// token, a daily worker caches the user's ListenBrainz top artists + loved recordings as a name -> weight map that
// AffinityEngine folds into per-NAME affinity only, capped. Default OFF => zero change.
val UseListenBrainzTasteKey = booleanPreferencesKey("listenBrainzTasteEnabled")
val ListenBrainzTasteCacheKey = stringPreferencesKey("listenBrainzTasteCache")
val ListenBrainzTasteFetchedAtKey = longPreferencesKey("listenBrainzTasteFetchedAt")

val ChipSortTypeKey = stringPreferencesKey("chipSortType")
val SongSortTypeKey = stringPreferencesKey("songSortType")
val SongSortDescendingKey = booleanPreferencesKey("songSortDescending")
val PlaylistSongSortTypeKey = stringPreferencesKey("playlistSongSortType")
val PlaylistSongSortDescendingKey = booleanPreferencesKey("playlistSongSortDescending")
val ArtistSortTypeKey = stringPreferencesKey("artistSortType")
val ArtistSortDescendingKey = booleanPreferencesKey("artistSortDescending")
val AlbumSortTypeKey = stringPreferencesKey("albumSortType")
val AlbumSortDescendingKey = booleanPreferencesKey("albumSortDescending")
val PlaylistSortTypeKey = stringPreferencesKey("playlistSortType")
val PlaylistSortDescendingKey = booleanPreferencesKey("playlistSortDescending")
val AddToPlaylistSortTypeKey = stringPreferencesKey("addToPlaylistSortType")
val AddToPlaylistSortDescendingKey = booleanPreferencesKey("addToPlaylistSortDescending")
val ArtistSongSortTypeKey = stringPreferencesKey("artistSongSortType")
val ArtistSongSortDescendingKey = booleanPreferencesKey("artistSongSortDescending")
val LocalSongsMinDurationSecondsKey = intPreferencesKey("local_songs_min_duration_seconds")
/** When non-empty, the local scanner imports ONLY tracks under these folders (MediaStore relative paths). */
val LocalSongsIncludedFoldersKey = stringSetPreferencesKey("local_songs_included_folders")
/** Row 881: the SAF tree uris of those folders (read permission persisted), walked for the audio MediaStore does not index. */
val LocalSongsIncludedTreeUrisKey = stringSetPreferencesKey("local_songs_included_tree_uris")
// Row 880: the artist separators switched on (LocalArtistSeparator.key; absent = the defaults) and the user's names that
// are one act and never split. Read by every local scan.
val LocalArtistSeparatorsKey = stringSetPreferencesKey("local_artist_separators")
val LocalArtistNameExceptionsKey = stringSetPreferencesKey("local_artist_name_exceptions")
val LocalSongsSortTypeKey = stringPreferencesKey("local_songs_sort_type")

/** Row 2324: the lists that fill themselves ([iad1tya.echo.music.localmedia.AutoLists]): names and rules, never songs. */
val OwnAutoListsKey = stringPreferencesKey("own_auto_lists")
val LocalSongsSortDescendingKey = booleanPreferencesKey("local_songs_sort_descending")

val SongFilterKey = stringPreferencesKey("songFilter")
val AlbumFilterKey = stringPreferencesKey("albumFilter")

val LastFullSyncKey = longPreferencesKey("last_full_sync")


const val SYNC_COOLDOWN = 30 * 60L

val ArtistViewTypeKey = stringPreferencesKey("artistViewType")
val AlbumViewTypeKey = stringPreferencesKey("albumViewType")
val CloudAlbumViewTypeKey = stringPreferencesKey("cloudAlbumViewType")
val CloudArtistViewTypeKey = stringPreferencesKey("cloudArtistViewType")
val CloudAlbumSortKey = stringPreferencesKey("cloudAlbumSort")
val CloudAlbumSortDescendingKey = booleanPreferencesKey("cloudAlbumSortDescending")
val CloudArtistSortKey = stringPreferencesKey("cloudArtistSort")
val CloudArtistSortDescendingKey = booleanPreferencesKey("cloudArtistSortDescending")
val CloudSongSortKey = stringPreferencesKey("cloudSongSort")
val CloudSongSortDescendingKey = booleanPreferencesKey("cloudSongSortDescending")
val PlaylistViewTypeKey = stringPreferencesKey("playlistViewType")
val SongViewTypeKey = stringPreferencesKey("songViewType")

val PlaylistEditLockKey = booleanPreferencesKey("playlistEditLock")
val QuickPicksKey = stringPreferencesKey("discover")
val PreferredLyricsProviderKey = stringPreferencesKey("lyricsProvider")
val LyricsProviderOrderKey = stringPreferencesKey("lyricsProviderOrder")
// Row 1210: the saved order got the owner's priority (lrc.red, then the word-synced providers) once.
val LyricsProviderOrderWordFirstV1AppliedKey = booleanPreferencesKey("lyrics_provider_order_word_first_v1_applied")
// Owner 2026-12-21: the saved order got SimpMusic first (then the word-synced providers) once.
val LyricsProviderOrderSimpMusicFirstV1AppliedKey = booleanPreferencesKey("lyrics_provider_order_simpmusic_first_v1_applied")
val QueueEditLockKey = booleanPreferencesKey("queueEditLockV2")
val AlbumCanvasEnabledKey = booleanPreferencesKey("albumCanvasEnabled")

val ShowLikedPlaylistKey = booleanPreferencesKey("show_liked_playlist")
val ShowDownloadedPlaylistKey = booleanPreferencesKey("show_downloaded_playlist")
val ShowExportedPlaylistKey = booleanPreferencesKey("show_exported_playlist")
val ShowExportedVideosPlaylistKey = booleanPreferencesKey("show_exported_videos_playlist")
val ShowTopPlaylistKey = booleanPreferencesKey("show_top_playlist")
// Pinned playlists on Home (was "showSpeedDial" / marcación rápida). New key so old OFF default
// does not hide playlists the user just pinned.
val ShowSpeedDialKey = booleanPreferencesKey("showPinnedPlaylistsOnHome")
val ShowCommentButtonKey = booleanPreferencesKey("show_comment_button")

enum class LibraryViewType {
    LIST,
    GRID,
    ;

    fun toggle() =
        when (this) {
            LIST -> GRID
            GRID -> LIST
        }
}

enum class SongFilter {
    LIBRARY,
    LIKED,
    DOWNLOADED,
    UPLOADED,
    EXPORTED
}

enum class AlbumFilter {
    LIBRARY,
    LIKED,
    UPLOADED
}

enum class SongSortType {
    CREATE_DATE,
    NAME,
    ARTIST,
    PLAY_TIME,
}

enum class PlaylistSongSortType {
    CUSTOM,
    CREATE_DATE,
    NAME,
    ARTIST,
    PLAY_TIME,
}

enum class ArtistSortType {
    CREATE_DATE,
    NAME,
    SONG_COUNT,
    PLAY_TIME,
}

enum class ArtistSongSortType {
    CREATE_DATE,
    NAME,
    PLAY_TIME,
}

enum class AlbumSortType {
    CREATE_DATE,
    NAME,
    ARTIST,
    YEAR,
    SONG_COUNT,
    LENGTH,
    PLAY_TIME,
}

enum class PlaylistSortType {
    CREATE_DATE,
    NAME,
    SONG_COUNT,
    LAST_UPDATED,
}

enum class GridItemSize {
    BIG,
    SMALL,
}

enum class MyTopFilter {
    ALL_TIME,
    DAY,
    WEEK,
    MONTH,
    YEAR,
    ;

    fun toTimeMillis(): Long =
        when (this) {
            DAY ->
                LocalDateTime
                    .now()
                    .minusDays(1)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            WEEK ->
                LocalDateTime
                    .now()
                    .minusWeeks(1)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            MONTH ->
                LocalDateTime
                    .now()
                    .minusMonths(1)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            YEAR ->
                LocalDateTime
                    .now()
                    .minusMonths(12)
                    .toInstant(ZoneOffset.UTC)
                    .toEpochMilli()

            ALL_TIME -> 0
        }
}

enum class QuickPicks {
    QUICK_PICKS,
    LAST_LISTEN,
}

enum class PreferredLyricsProvider {
    LRCLIB,
    KUGOU,
    BETTER_LYRICS,
    SIMPMUSIC,
    YOULYPLUS,
    PAXSENIX,
}

enum class PlayerButtonsStyle {
    DEFAULT,
    PRIMARY,
    TERTIARY
}

enum class PlayerBackgroundStyle {
    DEFAULT,
    GRADIENT,
    BLUR,
    GLOW_ANIMATED,
    APPLE_MUSIC,
    LIVE_MESH,
    // Liquid Glass (Beta): backdrop-sampling glass surfaces (ui/component/backdrop engine).
    // Runtime-gated: API 31+, raw tier MID/HIGH, not TV/car, Performance Mode off (isGlassEligible).
    LIQUID_GLASS,
}

// ── Liquid Glass (Beta) ──
// Master switch is DEFAULT OFF; the effect additionally requires the runtime eligibility gate
// (GlassEffect.isGlassEligible) so it can never light up on TV/car, LOW-tier or Performance Mode devices.
val LiquidGlassGlobalEnabledKey = booleanPreferencesKey("liquidGlassGlobalEnabled")
// 0 = theme-adaptive surface tint.
val LiquidGlassSurfaceTintColorKey = intPreferencesKey("liquidGlassSurfaceTintColor")
val LiquidGlassSurfaceOpacityKey = floatPreferencesKey("liquidGlassSurfaceOpacity")
val LiquidGlassVibrancyKey = floatPreferencesKey("liquidGlassVibrancy")
val LiquidGlassBlurRadiusKey = floatPreferencesKey("liquidGlassBlurRadius")
val LiquidGlassChromaticAberrationKey = booleanPreferencesKey("liquidGlassChromaticAberration")
val LiquidGlassMiniPlayerEnabledKey = booleanPreferencesKey("liquidGlassMiniPlayerEnabled")
val LiquidGlassNavBarEnabledKey = booleanPreferencesKey("liquidGlassNavBarEnabled")

// "Cristal interactivo" (orden del dueño 2026-09-16: el liquid glass de SimpMusic, aplicable a LAS DOS
// apariencias). Por defecto APAGADO: es otra versión del efecto, no un cambio del que ya tiene, y
// encenderlo hace que la apariencia nueva grabe una capa de fondo que hoy no paga. Ver
// [iad1tya.echo.music.ui.component.liquidGlassInteractive].
val LiquidGlassInteractiveKey = booleanPreferencesKey("liquidGlassInteractive")

val TopSize = stringPreferencesKey("topSize")
val HistoryDuration = floatPreferencesKey("historyDuration")

val PlayerButtonsStyleKey = stringPreferencesKey("player_buttons_style")
val PlayerBackgroundStyleKey = stringPreferencesKey("playerBackgroundStyle")
val MiniPlayerBackgroundStyleKey = stringPreferencesKey("miniPlayerBackgroundStyle")
val ShowLyricsKey = booleanPreferencesKey("showLyrics")
val SwipeLyricsKey = booleanPreferencesKey("swipeLyrics")
val EnableLyricsThumbnailPlayPauseKey = booleanPreferencesKey("enableLyricsThumbnailPlayPause")
val LyricsTextPositionKey = stringPreferencesKey("lyricsTextPosition")
val LyricsClickKey = booleanPreferencesKey("lyricsClick")
val LyricsScrollKey = booleanPreferencesKey("lyricsScrollKey")
val LyricsRomanizeJapaneseKey = booleanPreferencesKey("lyricsRomanizeJapanese")
val LyricsRomanizeKoreanKey = booleanPreferencesKey("lyricsRomanizeKorean")
val LyricsRomanizeChineseKey = booleanPreferencesKey("lyricsRomanizeChinese")
val LyricsRomanizeRussianKey = booleanPreferencesKey("lyricsRomanizeRussian")
val LyricsRomanizeUkrainianKey = booleanPreferencesKey("lyricsRomanizeUkrainian")
val LyricsRomanizeSerbianKey = booleanPreferencesKey("lyricsRomanizeSerbian")
val LyricsRomanizeBulgarianKey = booleanPreferencesKey("lyricsRomanizeBulgarian")
val LyricsRomanizeBelarusianKey = booleanPreferencesKey("lyricsRomanizeBelarusian")
val LyricsRomanizeKyrgyzKey = booleanPreferencesKey("lyricsRomanizeKyrgyz")
val LyricsRomanizeMacedonianKey = booleanPreferencesKey("lyricsRomanizeMacedonian")
val LyricsRomanizeHindiKey = booleanPreferencesKey("lyricsRomanizeHindi")
val LyricsRomanizePunjabiKey = booleanPreferencesKey("lyricsRomanizePunjabi")
val LyricsRomanizeAsMainKey = booleanPreferencesKey("lyricsRomanizeAsMain")
val LyricsRomanizeCyrillicByLineKey = booleanPreferencesKey("lyricsRomanizeCyrillicByLine")
// Opt-in (default false): when the lyrics of an English-looking song open, prompt "¿Traducir?"
// and translate via the FREE keyless AI on confirm. Off = no prompt (previous behavior).
/** When true, opening lyrics auto-translates to [TranslateLanguageKey] (default: Español Latinoamérica). */
val AutoTranslateLyricsKey = booleanPreferencesKey("autoTranslateLyrics")
/** Owner 2026-12-03 (default ON): the artist's bio and the album's notes not in the app's language are shown translated (Google). */
val TranslateArtistAlbumInfoKey = booleanPreferencesKey("translateArtistAlbumInfo")
/** One-shot: seed auto-translate ON + target es-419 for everyone who still has English translate defaults. */
val LyricsEsLatamAutoTranslateV1AppliedKey = booleanPreferencesKey("lyrics_es_latam_auto_translate_v1_applied")
// Owner 2026-12-18: «Recomendado para ti (IA)» (AutoRecoPlaylistWorker) is always on, no switch. Nothing writes this key any more;
// its only reader is WeeklyDiscoveryWorker's AI gate, where a `true` stored before still counts as it did (unset never did).
val AiRecommendedPlaylistKey = booleanPreferencesKey("aiRecommendedPlaylist")
// «Descubrimiento semanal» (WeeklyDiscoveryWorker), always on since 2026-12-18 (owner: no switch). The ids of its last weeks
// (WeeklyDiscoveryPlan.pushHistory) and when a non-forced run last tried, so a failing week does not retry on every start.
val WeeklyDiscoveryHistoryKey = stringPreferencesKey("weeklyDiscoveryHistory")
val WeeklyDiscoveryAttemptKey = longPreferencesKey("weeklyDiscoveryAttemptMs")
// Row 1268 (owner 2026-12-14): «Guardar en mi Biblioteca los estrenos de los artistas que sigo», OFF by default. When it was turned
// on (epoch ms); 0 or unset = off. Only releases the radar stores from then on are saved (ReleaseRadarWorker.Pass.saveFollowedReleases).
val SaveFollowedReleasesSinceKey = longPreferencesKey("saveFollowedReleasesSince")
// Row 1687 (owner 2026-12-18): the epoch day the «Resumen semanal» notice last went out (at most one a week).
val WeeklySummaryLastDayKey = longPreferencesKey("weeklySummaryLastDay")
val OpenRouterApiKey = stringPreferencesKey("openRouterApiKey")
val AiProviderKey = stringPreferencesKey("aiProvider")
val OpenRouterBaseUrlKey = stringPreferencesKey("openRouterBaseUrl")
val OpenRouterModelKey = stringPreferencesKey("openRouterModel")
/** Model used while [OpenRouterModelKey] is unset; one value for the screens and the background worker (registry 765). */
const val DefaultOpenRouterModel = "google/gemini-2.5-flash-lite"
val TranslateModeKey = stringPreferencesKey("translateMode")
val TranslateLanguageKey = stringPreferencesKey("translateLanguage")
val DeeplApiKey = stringPreferencesKey("deeplApiKey")
val DeeplFormalityKey = stringPreferencesKey("deeplFormality")
val LyricsGlowEffectKey = booleanPreferencesKey("lyricsGlowEffect")
val AppleMusicLyricsBlurKey = booleanPreferencesKey("appleMusicLyricsBlur")
val LyricsStandardBlurKey = booleanPreferencesKey("lyricsStandardBlur")
val HideStatusBarOnFullscreenKey = booleanPreferencesKey("hideStatusBarOnFullscreen")

val LyricsAnimationStyleKey = stringPreferencesKey("lyricsAnimationStyle")
enum class LyricsAnimationStyle {
    NONE,
    FADE,
    GLOW,
    SLIDE,
    KARAOKE,
    APPLE,
    APPLE_V2,
    echomusic_1,
    LYRICS_V2,
    METRO_LYRICS,
    // Owner 2026-12-13 (registry row 1195): SimpMusic's letter-by-letter fill (ui/component/SimpMusicLyrics.kt).
    SIMPMUSIC,
}

/**
 * Owner 2026-12-13 (registry row 1196): «Letra bajo la portada» — in the new design's phone player the page scrolls on below
 * the controls into a lyrics card, as SimpMusic's does. On by default: the owner asked for it.
 */
val LyricsUnderCoverKey = booleanPreferencesKey("lyricsUnderCover")
const val LyricsUnderCoverDefault = true

val LyricsTextSizeKey = floatPreferencesKey("lyricsTextSize")
val LyricsLineSpacingKey = floatPreferencesKey("lyricsLineSpacing")

val PlayerVolumeKey = floatPreferencesKey("playerVolume")
val RepeatModeKey = intPreferencesKey("repeatMode")

val SearchSourceKey = stringPreferencesKey("searchSource")
val SwipeThumbnailKey = booleanPreferencesKey("swipeThumbnail")
val RotatingThumbnailKey = booleanPreferencesKey("rotatingThumbnail")
val CanvasThumbnailAnimationKey = booleanPreferencesKey("canvasThumbnailAnimation")
val SwipeSensitivityKey = floatPreferencesKey("swipeSensitivity")

enum class SearchSource {
    LOCAL,
    ONLINE,
    ;

    fun toggle() =
        when (this) {
            LOCAL -> ONLINE
            ONLINE -> LOCAL
        }
}

val VisitorDataKey = stringPreferencesKey("visitorData")
val DataSyncIdKey = stringPreferencesKey("dataSyncId")
val InnerTubeCookieKey = stringPreferencesKey("innerTubeCookie")

// 0.6.104 FIX D (#28.3): one-time flag — clear the (possibly stale) visitorData/dataSyncId session tokens
// ONCE on this update so a fresh session token is fetched, fixing "won't play for some users" caused by a
// poisoned persisted session. A fresh flag key is required (a set flag / versionCode bump alone won't re-run
// a one-time migration). Never touches InnerTubeCookieKey (the login).
val SessionRefreshedFor104Key = booleanPreferencesKey("session_refreshed_for_104")
// One-time (FRESH key): force the lyric style to Apple Music (APPLE_V2) once on 0.6.104 so it becomes the
// default for everyone (still toggleable afterwards). Mirrors the SafeVolume default-on migration pattern.
val LyricsAppleDefaultFor104Key = booleanPreferencesKey("lyrics_apple_default_for_104")

// 0.6.104 FIX B1 (#28.1): persisted mirror of MusicService.songUrlCache (mediaId -> {url, expireEpochMillis})
// as a compact JSON blob, LRU-bounded, so a resolved stream URL survives a process restart (app update) and
// the first play/resume after an update doesn't re-run the full slow resolver. Only NON-expired entries are
// ever loaded/served.
val SongUrlCacheBlobKey = stringPreferencesKey("song_url_cache_blob")
val AccountNameKey = stringPreferencesKey("accountName")
val AccountEmailKey = stringPreferencesKey("accountEmail")
val AccountChannelHandleKey = stringPreferencesKey("accountChannelHandle")
val UseLoginForBrowse = booleanPreferencesKey("useLoginForBrowse")
val LastOpenedVersionCodeKey = intPreferencesKey("lastOpenedVersionCode")

val LanguageCodeToName =
    mapOf(
        "af" to "Afrikaans",
        "az" to "Azərbaycan",
        "id" to "Bahasa Indonesia",
        "ms" to "Bahasa Malaysia",
        "ca" to "Català",
        "cs" to "Čeština",
        "da" to "Dansk",
        "de" to "Deutsch",
        "et" to "Eesti",
        "en-GB" to "English (UK)",
        "en" to "English (US)",
        "es" to "Español (España)",
        "es-419" to "Español (Latinoamérica)",
        "eu" to "Euskara",
        "fil" to "Filipino",
        "fr" to "Français",
        "fr-CA" to "Français (Canada)",
        "gl" to "Galego",
        "hr" to "Hrvatski",
        "zu" to "IsiZulu",
        "is" to "Íslenska",
        "it" to "Italiano",
        "sw" to "Kiswahili",
        "lt" to "Lietuvių",
        "hu" to "Magyar",
        "nl" to "Nederlands",
        "no" to "Norsk",
        "or" to "Odia",
        "uz" to "O‘zbe",
        "pl" to "Polski",
        "pt-PT" to "Português",
        "pt" to "Português (Brasil)",
        "ro" to "Română",
        "sq" to "Shqip",
        "sk" to "Slovenčina",
        "sl" to "Slovenščina",
        "fi" to "Suomi",
        "sv" to "Svenska",
        "bo" to "Tibetan བོད་སྐད།",
        "vi" to "Tiếng Việt",
        "tr" to "Türkçe",
        "bg" to "Български",
        "ky" to "Кыргызча",
        "kk" to "Қазақ Тілі",
        "mk" to "Македонски",
        "mn" to "Монгол",
        "ru" to "Русский",
        "sr" to "Српски",
        "uk" to "Українська",
        "el" to "Ελληνικά",
        "hy" to "Հայերեն",
        "iw" to "עברית",
        "ur" to "اردو",
        "ar" to "العربية",
        "fa" to "فارسی",
        "ne" to "नेपाली",
        "mr" to "मराठी",
        "hi" to "हिन्दी",
        "bn" to "বাংলা",
        "pa" to "ਪੰਜਾਬੀ",
        "gu" to "ગુજરાતી",
        "ta" to "தமிழ்",
        "te" to "తెలుగు",
        "kn" to "ಕನ್ನಡ",
        "ml" to "മലയാളം",
        "si" to "සිංහල",
        "th" to "ภาษาไทย",
        "lo" to "ລາວ",
        "my" to "ဗမာ",
        "ka" to "ქართული",
        "am" to "አማርኛ",
        "km" to "ខ្មែរ",
        "zh-CN" to "中文 (简体)",
        "zh-TW" to "中文 (繁體)",
        "zh-HK" to "中文 (香港)",
        "ja" to "日本語",
        "ko" to "한국어",
    )

val CountryCodeToName =
    mapOf(
        "DZ" to "Algeria",
        "AR" to "Argentina",
        "AU" to "Australia",
        "AT" to "Austria",
        "AZ" to "Azerbaijan",
        "BH" to "Bahrain",
        "BD" to "Bangladesh",
        "BY" to "Belarus",
        "BE" to "Belgium",
        "BO" to "Bolivia",
        "BA" to "Bosnia and Herzegovina",
        "BR" to "Brazil",
        "BG" to "Bulgaria",
        "KH" to "Cambodia",
        "CA" to "Canada",
        "CL" to "Chile",
        "HK" to "Hong Kong",
        "CO" to "Colombia",
        "CR" to "Costa Rica",
        "HR" to "Croatia",
        "CY" to "Cyprus",
        "CZ" to "Czech Republic",
        "DK" to "Denmark",
        "DO" to "Dominican Republic",
        "EC" to "Ecuador",
        "EG" to "Egypt",
        "SV" to "El Salvador",
        "EE" to "Estonia",
        "FI" to "Finland",
        "FR" to "France",
        "GE" to "Georgia",
        "DE" to "Germany",
        "GH" to "Ghana",
        "GR" to "Greece",
        "GT" to "Guatemala",
        "HN" to "Honduras",
        "HU" to "Hungary",
        "IS" to "Iceland",
        "IN" to "India",
        "ID" to "Indonesia",
        "IQ" to "Iraq",
        "IE" to "Ireland",
        "IL" to "Israel",
        "IT" to "Italy",
        "JM" to "Jamaica",
        "JP" to "Japan",
        "JO" to "Jordan",
        "KZ" to "Kazakhstan",
        "KE" to "Kenya",
        "KR" to "South Korea",
        "KW" to "Kuwait",
        "LA" to "Lao",
        "LV" to "Latvia",
        "LB" to "Lebanon",
        "LY" to "Libya",
        "LI" to "Liechtenstein",
        "LT" to "Lithuania",
        "LU" to "Luxembourg",
        "MK" to "Macedonia",
        "MY" to "Malaysia",
        "MT" to "Malta",
        "MX" to "Mexico",
        "ME" to "Montenegro",
        "MA" to "Morocco",
        "NP" to "Nepal",
        "NL" to "Netherlands",
        "NZ" to "New Zealand",
        "NI" to "Nicaragua",
        "NG" to "Nigeria",
        "NO" to "Norway",
        "OM" to "Oman",
        "PK" to "Pakistan",
        "PA" to "Panama",
        "PG" to "Papua New Guinea",
        "PY" to "Paraguay",
        "PE" to "Peru",
        "PH" to "Philippines",
        "PL" to "Poland",
        "PT" to "Portugal",
        "PR" to "Puerto Rico",
        "QA" to "Qatar",
        "RO" to "Romania",
        "RU" to "Russian Federation",
        "SA" to "Saudi Arabia",
        "SN" to "Senegal",
        "RS" to "Serbia",
        "SG" to "Singapore",
        "SK" to "Slovakia",
        "SI" to "Slovenia",
        "ZA" to "South Africa",
        "ES" to "Spain",
        "LK" to "Sri Lanka",
        "SE" to "Sweden",
        "CH" to "Switzerland",
        "TW" to "Taiwan",
        "TZ" to "Tanzania",
        "TH" to "Thailand",
        "TN" to "Tunisia",
        "TR" to "Turkey",
        "UG" to "Uganda",
        "UA" to "Ukraine",
        "AE" to "United Arab Emirates",
        "GB" to "United Kingdom",
        "US" to "United States",
        "UY" to "Uruguay",
        "VE" to "Venezuela (Bolivarian Republic)",
        "VN" to "Vietnam",
        "YE" to "Yemen",
        "ZW" to "Zimbabwe",
    )

val SuggestionRegionSlugToName =
    mapOf(
        "system" to "System Default",
        "us" to "Global (USA)",
        "in" to "India",
        "gb" to "United Kingdom",
        "ca" to "Canada",
        "au" to "Australia",
        "jp" to "Japan",
        "kr" to "South Korea",
        "de" to "Germany",
        "fr" to "France",
        "br" to "Brazil",
        "mx" to "Mexico",
        "ru" to "Russia",
        "it" to "Italy",
        "es" to "Spain",
        "nl" to "Netherlands",
        "se" to "Sweden",
        "no" to "Norway",
        "dk" to "Denmark",
        "fi" to "Finland",
        "pl" to "Poland",
        "tr" to "Turkey",
        "za" to "South Africa",
        "ng" to "Nigeria",
        "id" to "Indonesia",
        "my" to "Malaysia",
        "ph" to "Philippines",
        "th" to "Thailand",
        "vn" to "Vietnam",
        "tw" to "Taiwan",
        "hk" to "Hong Kong",
        "sg" to "Singapore",
        "ar" to "Argentina",
        "co" to "Colombia",
        "cl" to "Chile",
        "pe" to "Peru",
        "eg" to "Egypt",
        "sa" to "Saudi Arabia",
        "ae" to "United Arab Emirates",
        "il" to "Israel"
    )

// EQ screen real-time FFT level meter (Android Visualizer — observation-only, no DSP). Default ON on capable
// devices; default OFF under High-Performance Mode or on LOW-tier hardware. User can override either way.
val EqFftMeterEnabledKey = booleanPreferencesKey("eq_fft_meter_enabled")

/** Owner 2026-12-15: the equalizer's presets row — false = one sliding row (compact), true = every preset in view. Kept as left. */
val EqPresetsExpandedKey = booleanPreferencesKey("eq_presets_expanded")

// High-Performance Mode: master toggle for low-end devices (Android car head units, cheap tablets, <=4GB RAM,
// Android TV). When ON, all heavy VISUALS + video decode + memory are cut (canvas/visualizer/artist-video off,
// video decode capped to 1280p, next-song preload off, video mode disabled, smaller buffers/image cache) while
// AUDIO fidelity (EQ/Safe Volume/normalization) is untouched. Auto-enabled on first launch on LOW-tier / TV / car.
val HighPerformanceModeKey = booleanPreferencesKey("high_performance_mode")
// Registry row 898 (plan phase 7): the performance class picked in Ajustes ▸ Rendimiento (PerformanceClassChoice name;
// absent = AUTO), and the class the one-time seed used (absent = the seed has not run on this install yet).
val PerformanceClassChoiceKey = stringPreferencesKey("performance_class_choice")
val PerformanceClassSeededKey = stringPreferencesKey("performance_class_seeded_v1")
// One-tap "Improve low quality": declipper + HF regeneration for low-bitrate/distorted tracks. Off by default.
val AudioEnhanceEnabledKey = booleanPreferencesKey("audio_enhance_low_quality")
val PreloadNextSongEnabledKey = booleanPreferencesKey("preload_next_song_enabled")
val PreloadNextSongLimitKey = intPreferencesKey("preload_next_song_limit")
val PreloadLyricsEnabledKey = booleanPreferencesKey("preload_lyrics_enabled")

// ── JR DSP effects (desktop parity) ──
// Loudness makeup + true-peak limiting moved to TruePeakLimiterAudioProcessor (always on, no key).
// Aura signature: subtle body+air house curve, ON by default (toggle in Sound settings).
val AuraSignatureToneEnabledKey = booleanPreferencesKey("aura_signature_tone_enabled")
val JrLoudnessEnabledKey = booleanPreferencesKey("jr_dsp_loudness_enabled")
val JrHrtfEnabledKey = booleanPreferencesKey("jr_dsp_hrtf_enabled")
val JrBassEnhanceEnabledKey = booleanPreferencesKey("jr_dsp_bass_enhance_enabled")
val JrBassEnhanceAmountKey = floatPreferencesKey("jr_dsp_bass_enhance_amount")
val JrExciterEnabledKey = booleanPreferencesKey("jr_dsp_exciter_enabled")
val JrExciterAmountKey = floatPreferencesKey("jr_dsp_exciter_amount")
val JrMbCompEnabledKey = booleanPreferencesKey("jr_dsp_mb_comp_enabled")
val JrStereoWidthEnabledKey = booleanPreferencesKey("jr_dsp_stereo_width_enabled")
val JrStereoWidthKey = floatPreferencesKey("jr_dsp_stereo_width")
val JrDialogueEnabledKey = booleanPreferencesKey("jr_dsp_dialogue_enabled")
val JrDialogueAmountKey = floatPreferencesKey("jr_dsp_dialogue_amount")

// Superpowered binaural / stereo-width stage (opt-in, default OFF). Independent of the EQ profile.
val SpatialAudioEnabledKey = booleanPreferencesKey("spatial_audio_enabled")
val SpatialAudioProfileKey = stringPreferencesKey("spatial_audio_profile")

// ── SponsorBlock ──
// Opt-in (default OFF). When ON, non-music segments (sponsor / self-promo / interaction reminders and the
// "non-music" parts of music videos) are auto-skipped during playback via the community SponsorBlock API.
// Deliberately does NOT skip intro/outro/preview so real song intros/outros are never cut.
val SponsorBlockEnabledKey = booleanPreferencesKey("sponsorblock_enabled")

// ── Terms & Conditions ──
// Explicit user acceptance of the in-app legal terms (legal/TermsInfo.TERMS_VERSION).
// NEVER seed these keys from App.kt migrations: acceptance must be a real user action
// (an auto-seeded acceptance is legally worthless and contradicts clause 1 of the terms).
// Int compared against the TERMS_VERSION constant, so bumping the constant re-shows the
// blocking acceptance screen automatically (no fresh key needed — that rule is for forced
// boolean seed migrations).
val TermsAcceptedVersionKey = intPreferencesKey("termsAcceptedVersion")
// Epoch millis of the moment the user tapped "Aceptar y continuar" (audit trail).
val TermsAcceptedAtKey = longPreferencesKey("termsAcceptedAtMillis")
// App versionCode the user was running when they FIRST accepted (audit trail; kept on a re-acceptance of a newer
// version: WelcomeFlow tells an install that predates the welcome by it — legal/LegalNotices.firstAcceptanceBuild).
val TermsAcceptedAppVersionKey = intPreferencesKey("termsAcceptedAppVersionCode")
// The privacy policy version (legal/PrivacyPolicyInfo.POLICY_VERSION) the user last read or was told about: below the
// current one, the one-time «Política de privacidad actualizada» notice shows (owner 2026-12-04). 0 = never.
val PrivacyPolicySeenVersionKey = intPreferencesKey("privacyPolicySeenVersion")

// ── Playlist migration (Tidal / Deezer / archivo → YouTube Music) ──
// Tidal Open API client id for the PKCE OAuth flow (no client secret — the project is GPL, an embedded
// secret would be a public secret). User-supplied from developer.tidal.com; blank = Tidal import not
// configured. Only the ID lives here — access/refresh TOKENS are credentials and live in
// EncryptedSharedPreferences (migration/TidalTokenStore, file "tidal_tokens"), never in DataStore.
val TidalClientIdKey = stringPreferencesKey("tidal_client_id")

val MiniPlayerGlowDefaultV1AppliedKey = booleanPreferencesKey("miniplayer_glow_default_v1_applied")
// Classic mini-player: Liquid Glass on glass-eligible devices, "Seguir el tema" (DEFAULT) otherwise.
// FRESH key; runs after glow/blur/undo so upgrades land on the owner order without clobbering
// LIVE_MESH / other deliberate picks. New UI pill remaps LIQUID_GLASS → GLOW_ANIMATED (AuraShell).
val MiniPlayerClassicGlassDefaultV1AppliedKey =
    booleanPreferencesKey("miniplayer_classic_glass_default_v1_applied")

/** One-shot: moves an EQ still on the 2026-09-05 "Aura Hi-Res v2" curve to the 2026-09-13 curve. */
val AuraHiResV2Curve20260913AppliedKey = booleanPreferencesKey("aura_hires_v2_curve_20260913_applied")

/** Fila 357 — one-shot: an EQ still on a preset the owner retired (2026-10-08) moves to "Aura Hi-Res v3". */
val RetiredPresetsToV3AppliedKey = booleanPreferencesKey("retired_presets_to_v3_20261008_applied")

/**
 * Row 912 — one-shot: a FRESH install (never an update or a restore) starts on «Aura Referencia» instead of the
 * seeded "Aura Hi-Res v3". Stamped on every install the first time it runs, so it never acts later.
 */
val AuraReferenciaSeedV1AppliedKey = booleanPreferencesKey("aura_referencia_seed_v1_applied")

/** One-shot (owner directive 2026-09-13): crossfade 8 s + EQ preamp +2.2 dB for everyone on this update. */
val AudioDefaults20260913AppliedKey = booleanPreferencesKey("audio_defaults_20260913_applied")

/** One-shot (owner directive 2026-09-25): EQ preamp +2.5 dB, enabled, for everyone on this update. */
val PreampDefault25DbAppliedKey = booleanPreferencesKey("preamp_default_25db_applied")

/**
 * Mastering: gentle 2:1 glue compressor before the limiter. Default OFF (user opt-in). MusicService (the
 * hint, the mastering collector and the offload gate) and SoundSettings (the switch) MUST all read
 * [GlueCompressorDefault]: two literals that drift apart make the switch lie (the row 325 lesson).
 * Guarded by `GlueCompressorDefaultParityTest`.
 */
val GlueCompressorEnabledKey = booleanPreferencesKey("mastering_glue_compressor_enabled")

/** The ONE default of [GlueCompressorEnabledKey]. */
const val GlueCompressorDefault = false

/** Row 799 (owner decision H16, 2026-11-24) — one-shot: [GlueCompressorEnabledKey] written OFF once, even if saved ON. */
val GlueCompressorOff20261124AppliedKey = booleanPreferencesKey("glue_compressor_off_20261124_applied")

/** Owner 2026-12-01 — one-shot: «Aura Universal Pro» + his Sound settings for everyone (App.migrateUniversalProDefaults20261201). */
val UniversalProDefaults20261201AppliedKey = booleanPreferencesKey("universal_pro_defaults_20261201_applied")

/** Row 1228 (owner 2026-12-14) — one-shot: «Aura Universal Pro v2» + his Sound settings for everyone (App.migrateUniversalProV2Defaults20261214). */
val UniversalProV2Defaults20261214AppliedKey = booleanPreferencesKey("universal_pro_v2_defaults_20261214_applied")

/** Row 1253 (owner 2026-12-14, «sí o sí») — the same defaults once more on this update, also where the 20261214 stamp is set. */
val UniversalProV2Defaults20261215AppliedKey = booleanPreferencesKey("universal_pro_v2_defaults_20261215_applied")

/** Row 1253: set by a restore that brought back EQ files from before «Aura Universal Pro v2»; the next start applies it again. */
val UniversalProV2ReapplyAfterRestoreKey = booleanPreferencesKey("universal_pro_v2_reapply_after_restore")

/** Row 1253: with [UniversalProV2ReapplyAfterRestoreKey], the restore also brought `eq_device_profiles` (its assignments move to v2). */
val UniversalProV2RestoredDeviceProfilesKey = booleanPreferencesKey("universal_pro_v2_restored_device_profiles")

/** Mastering: TPDF dither + noise shaping on the 16-bit output. Default ON (inaudible, cleaner quiet passages). */
val OutputDitherEnabledKey = booleanPreferencesKey("mastering_output_dither_enabled")

/**
 * Mastering: -5 dB sub-bass shelf (below ~55 Hz) while the PHONE SPEAKER is the output route. Default OFF —
 * owner order 2026-10-06 ("proteger el altavoz del teléfono desactivado por default"); see
 * [SoundProtectionsOff20261006AppliedKey] for the one-time reset that applies it to existing installs.
 */
val SpeakerBassProtectEnabledKey = booleanPreferencesKey("mastering_speaker_bass_protect_enabled")

/**
 * Row 920: «Graves para altavoces pequeños» — psychoacoustic bass (cpp/superpowered/AuraVirtualBass.h), only while the
 * PHONE SPEAKER is the output. Default ON since row 1228 (owner 2026-12-14): MusicService and the switch both read [VirtualBassDefault].
 */
val VirtualBassEnabledKey = booleanPreferencesKey("mastering_virtual_bass_enabled")

/** The ONE default of [VirtualBassEnabledKey]. */
const val VirtualBassDefault = true

/**
 * Plan A3: run the EQ chain and the AudioTrack in 32-bit float ALSO for 16-bit decoder output (the
 * platform Opus/AAC decoders that ignore media3's float request). Default OFF — opt-in for a dedicated
 * beta. MusicService (the sink's route gate) and SoundSettings (the switch) MUST both read
 * [Float32ProcessingDefault]: two literals that drift apart make the switch lie (the row 325 lesson).
 * Guarded by `Float32ProcessingDefaultParityTest`.
 */
val Float32ProcessingEnabledKey = booleanPreferencesKey("mastering_float32_processing")

/** The ONE default of [Float32ProcessingEnabledKey]. */
const val Float32ProcessingDefault = false

// Stereo width (Mid/Side) of the Superpowered chain: 1.0 = untouched. Default untouched.
val StereoWidthKey = floatPreferencesKey("mastering_stereo_width")

// Auto headroom: lower the preamp by the curve's highest boost so the EQ never clips. Default off.
val AutoHeadroomEnabledKey = booleanPreferencesKey("mastering_auto_headroom")

/**
 * One-time reset (owner order 2026-10-06: "en la parte del sonido quiero desactivado por default proteger
 * el altavoz del teléfono y headroom automático"). Changing the read default alone does nothing for an
 * install that already SAVED true — the owner's own log shows `autoHeadroom=true` — so both are written
 * OFF once; after that the user's own switch stands. Fresh key: never reuse an older migration flag.
 */
val SoundProtectionsOff20261006AppliedKey = booleanPreferencesKey("sound_protections_off_20261006_applied")

// Song shares send a song.link universal link (opens in Spotify, Apple Music, Deezer…). Default on.
val ShareUseSongLinkKey = booleanPreferencesKey("share_use_song_link")

// One-shot first-run prompt asking to make Aura the default app for YouTube Music / music links.
val OpenLinksPromptShownKey = booleanPreferencesKey("open_links_default_prompt_shown")

// Registry 1391 (owner 2026-12-16, design B): the first tap on a list's «Aleatorio» showed the sheet comparing it with «Mezcla inteligente».
val SmartMixIntroShownKey = booleanPreferencesKey("smart_mix_intro_shown")

// One-shot (registry 765): Listen Together durations stored in milliseconds were repaired (RoomDurationRepair).
val RoomDurationRepairDoneKey = booleanPreferencesKey("room_duration_repair_done")

/** Row 2005: «songId=answers» of the songs YouTube answered without a real artist ([iad1tya.echo.music.utils.ArtistCreditRepair]). */
val ArtistCreditTriedKey = stringSetPreferencesKey("artist_credit_tried")

// Registry row 841: account lists (AccountReadLists) whose last read did not reach the end; the sync screen says «lista incompleta».
val YtmAccountReadsIncompleteKey = stringSetPreferencesKey("ytm_account_reads_incomplete")

// Registry row 895 (plan, phase 6.1): «Tipo de aparato» (DeviceFormChoice by name). Absent = AUTO, today's detection.
val DeviceFormChoiceKey = stringPreferencesKey("device_form_choice")

// Registry row 902 (owner decision H17): «Modo Fidelidad» — bypasses the DSP chain from the playback side so
// the samples reach the sink untouched, and asks for bit-perfect USB output on Android 14+. Default OFF.
val FidelityModeKey = booleanPreferencesKey("fidelity_mode")

// Registry row 910: the year whose «Tu año en Aura» card the user hid on Inicio (0 = none). Next December's year shows again.
val WrappedHomeDismissedYearKey = intPreferencesKey("wrapped_home_dismissed_year")

// Registry row 918: «Graves y agudos a volumen bajo» (Ajustes ▸ Sonido) — ISO 226 loudness compensation that follows the
// system music volume. Default OFF. MusicService (collector, offload gate) and SoundSettings (switch) read the same constants.
val LoudnessCompensationEnabledKey = booleanPreferencesKey("loudness_compensation_enabled")

/** The ONE default of [LoudnessCompensationEnabledKey]. */
const val LoudnessCompensationDefault = false

// Its intensity, 0..1: 1 = the full ISO 226 difference (capped at +8 dB bass / +3 dB treble).
val LoudnessCompensationIntensityKey = floatPreferencesKey("loudness_compensation_intensity")

/** The ONE default of [LoudnessCompensationIntensityKey]. */
const val LoudnessCompensationIntensityDefault = 1f

// Registry row 1200: «Recuperar agudos» (Ajustes ▸ Sonido) — estimated treble above a lossy codec's cutoff, like Sony's
// DSEE. ON by default (row 1226), the user can switch it off. MusicService (hint, offload gate) and the screens (switch, offload reason) read the same constants.
val HighFrequencyRestorationKey = booleanPreferencesKey("high_frequency_restoration_enabled")

/** The ONE default of [HighFrequencyRestorationKey]: on (row 1226, owner: «LA QUIERO ACTIVADO POR DEFAULT»). */
const val HighFrequencyRestorationDefault = true

// Owner 2026-12-08: the new player (square cover, controls in one row, «Reproduciendo desde» at the foot) and the new Inicio
// (one-size covers in one row, «Videos musicales», song lists in pages of four). Ajustes ▸ Apariencia; off = the previous design.
val AuraNewDesignKey = booleanPreferencesKey("aura_new_design_2026_12")

/** The ONE default of [AuraNewDesignKey]: on («quiero este diseño sí o sí»). */
const val AuraNewDesignDefault = true
