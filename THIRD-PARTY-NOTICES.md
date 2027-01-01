# Third-Party Notices

This file records third-party components distributed in this repository that are **not** covered by
the repository's GPL-3.0 `LICENSE` file, together with the attribution their licences require.

> **Read this before assuming the GPL-3.0 badge covers everything in this tree.**
> The `LICENSE` file at the repository root applies to Aura's own source code. It does **not** apply to
> the third-party binaries listed below, and those binaries are **not** redistributable under GPL-3.0
> terms. Anyone forking, vendoring or redistributing this repository is responsible for obtaining their
> own licence for them.

---

## Superpowered Audio SDK — proprietary, NOT GPL-3.0

**Files used by the build** (not stored in this repository: the `fetchSuperpoweredSdk` task in
`app/build.gradle.kts` downloads them from Superpowered's official public repository, release 2.8.1,
pinned to one commit and verified by checksum):

| Path | Contents |
| --- | --- |
| `app/src/main/cpp/superpowered/lib/<abi>/libSuperpoweredAndroid.a` | Proprietary static libraries (arm64-v8a, armeabi-v7a, x86, x86_64) |
| `app/src/main/cpp/superpowered/include/*.h` | Proprietary SDK headers |

Aura's own JNI glue (`app/src/main/cpp/superpowered/SuperpoweredBridge.cpp`) is Aura code and **is**
covered by the repository `LICENSE`. Everything else in `app/src/main/cpp/superpowered/` is
Superpowered Inc.'s property, licensed — not assigned — to this project.

**Governing agreement:** SUPERPOWERED SDKS MASTER LICENSE AGREEMENT, effective 16 October 2019.
A verbatim copy is included in this repository as required by Section 2.1(a)(ii):

- [`docs/licenses/SUPERPOWERED_SDKS_MASTER_LICENSE_AGREEMENT_2019-10-16.pdf`](docs/licenses/SUPERPOWERED_SDKS_MASTER_LICENSE_AGREEMENT_2019-10-16.pdf) — the authoritative document
- [`docs/licenses/SUPERPOWERED_SDKS_MASTER_LICENSE_AGREEMENT_2019-10-16.txt`](docs/licenses/SUPERPOWERED_SDKS_MASTER_LICENSE_AGREEMENT_2019-10-16.txt) — plain-text extraction, for diffing and searching only

The current version of the agreement always lives at <https://superpowered.com/licensing> and, per the
agreement's own Preamble, a newer effective date there supersedes the copy included here.

**Required attribution** (Section 5.2(b)) — also shown in the app under Ajustes ▸ Acerca de ▸
Información legal:

```
Aura Hi-Res Player uses Superpowered SDKs. Superpowered.com
Copyright 2013 – 2026, Superpowered, Inc. All rights reserved.
```

**Why the static libraries are in a public repository at all:** Section 2.1 of the agreement expressly
permits it — *"The Superpowered SDKs may be embedded into open-source, source-code and/or source-code
repo, provided such use in compliance with the terms of this Agreement"* — subject to the two
conditions in 2.1(a): Superpowered must be mentioned in the README, and a copy of the agreement must be
included. Both are satisfied by this file, the README section, and `docs/licenses/`.

**What that permission does *not* grant.** Section 1.1(b) still forbids furnishing the SDK to third
parties, and Section 1.1(e) forbids combining or distributing the SDK with code under a licence that
would place the SDK itself under terms other than the agreement's. A licence for the Superpowered SDK
is per-Application (Section "What if I have more than one application?") and is not transferable
(Section 1.1(a)), so cloning this repository does **not** convey any right to use these binaries.
Obtain your own licence from <mailto:licensing@superpowered.com>.

---

## yt-dlp EJS player solver — Unlicense, bundles meriyah (ISC) and astring (MIT)

| Path | Contents |
| --- | --- |
| `app/src/main/assets/solver/yt.solver.lib.js` | `yt-dlp-ejs` 0.9.0 library bundle (meriyah 7.4.2 ISC, astring 1.9.0 MIT), unmodified |
| `app/src/main/assets/solver/yt.solver.core.js` | `yt-dlp-ejs` 0.9.0 core, one line patched (marked `AURA PATCH` in its header) |
| `app/src/main/assets/solver/EJS_VERSION` | the bundled `yt-dlp-ejs` version (`0.9.0`) |

Source: <https://github.com/yt-dlp/ejs> (Unlicense). All three licences are GPL-3.0 compatible, so this
component **is** redistributable with the rest of the repository. It solves YouTube's signature and `n`
challenges by running the real player in a WebView; see `EjsNTransformSolver.kt`.

---

## BitChord player colour mesh / artwork palette — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraLoopPhase.kt` (`rememberAuraSettlePhase`) | Settle-then-rest phase for LIVE_MESH cover spin, adapted from BitChord `MeshGradientBackground` (`continuous = false`) |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraPlayer.kt` (`auraGroundRecipe` LIVE_MESH / APPLE_MUSIC) | Mesh saturation ×1.35 and Apple-Music wash strength aligned to BitChord `Color.tuned` / `FullArtworkBlurBackdrop` scrim |
| `app/src/main/kotlin/com/music/echo/ui/component/Items.kt` (`PlaylistThumbnail`) | Single first sleeve instead of a 2×2 mosaic |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraLocalPlaylistScreen.kt` (`AuraLocalPlaylistHeader`) | Same single-sleeve framing for local playlist heroes (wide `cover` lambda and phone `AuraAlbumHero`, `mosaic = null`) |

Source: <https://github.com/kushagrasinghx/BitChord> (GPL-3.0) at commit
`06b658585891248bb7dafa117000b22540a96673`
(`sharedUi/.../MeshGradient.kt`, `ArtworkMeshBackdrop.kt`, `ArtworkPalette.kt`, and single-cover framing via
`thumbnailBorder`). Behaviours adapted into Aura's existing `LIVE_MESH` / `APPLE_MUSIC` ground recipes and
playlist cover UI — not a third backdrop system. Same licence as Aura, so this adaptation **is**
redistributable with the rest of the repository.

---

## Limusic lyrics providers — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/lyrics/LimusicLyricsProvider.kt` | Limusic Lyrics provider, adapted from `limusic_get` / `limusic_fetch` |
| `app/src/main/kotlin/com/music/echo/lyrics/NeteaseLyricsProvider.kt` | Netease Cloud Music provider, adapted from `netease_get` |
| `app/src/main/kotlin/com/music/echo/lyrics/QQMusicLyricsProvider.kt` | QQ Music provider, adapted from `qqmusic_get` |
| `app/src/main/kotlin/com/music/echo/lyrics/LyricsSourceSupport.kt` | Duration matching, adapted from `best_by_duration` |

Source: <https://github.com/SimoHypers/limusic> (GPL-3.0), `src-tauri/src/lyrics.rs` at commit `27e1360`,
rewritten from Rust to Kotlin. Same licence as Aura, so this component **is** redistributable with the rest
of the repository.

---

## lrc.red lyrics provider — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/lyrics/LrcRedLyricsProvider.kt` | lrc.red provider: the search endpoint, the `results[]` fields, the filter to `word`/`line` hits with lrc.red's own `lyricsUrl`, and the title/artist/length matching |

Sources: <https://github.com/mostafaalagamy/Metrolist> (GPL-3.0),
`shared/src/commonMain/kotlin/com/metrolist/shared/api/lyrics/LrcredLyricsProvider.kt` at commit
`ef13c169a7abfe4dc96f364260c33301ac6fa9b8`, and <https://github.com/maxrave-dev/core> (SimpMusic core, GPL-3.0),
`service/lyricsService/src/commonMain/kotlin/org/simpmusic/lyrics/LyricsSourceSearch.kt` (`lrcRed`) at commit
`a2fcc46f4ef67830e5c7cd39fc25571b5178288c`. Rewritten on Aura's own `LyricsSourceSupport` client and `TTMLParser`.
Same licence as Aura, so this component **is** redistributable with the rest of the repository.

---

## N-Zik smart-shuffle spacing — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/playback/SmartMixWeave.kt` (`weave`) | «Mezcla inteligente»: inserting suggestions between a list's songs without reordering either group, adapted from `recommendationGaps` / `spreadSmartShuffleRecommendations` |
| `app/src/test/kotlin/com/music/echo/playback/SmartMixWeaveTest.kt` (`ported spacing - balanced gaps and sequential order`) | Ported from `display positions balance gaps and retain sequential insertion order` |

Source: <https://github.com/N-Zik-Group/N-Zik> (GPL-3.0), `ComposeN-Zik/src/androidMain/kotlin/app/n_zik/android/playback/utils/SmartShuffleRecommendations.kt`
and its test at commit `e769d0a`. Aura uses fixed gaps (a suggestion after every two of the list's songs) instead of N-Zik's random
offset. Same licence as Aura, so this component **is** redistributable with the rest of the repository.

---

## PipePipeExtractor video chapters — GPL-3.0

| Path | Contents |
| --- | --- |
| `innertube/src/main/kotlin/com/music/innertube/models/VideoChapters.kt` (`parse`) | Capítulos de vídeos largos: reading the «engagement-panel-macro-markers-description-chapters» panel of YouTube's `next` answer, adapted from `YoutubeStreamExtractor.getStreamSegments` |

Source: <https://github.com/maxrave-dev/PipePipeExtractor> (GPL-3.0), `extractor/src/main/java/dev/maxrave/pipepipe/extractor/services/youtube/extractors/YoutubeStreamExtractor.java`
at commit `78e6f0d`. Aura skips a broken item instead of failing the whole list, and needs two chapters or more. Same licence as
Aura, so this component **is** redistributable with the rest of the repository.

---

## Levyra-deepsound live search rules — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/viewmodels/LiveSearchRules.kt` (`key`, `related`, `chips`) | Buscar while typing: the query identity (accents folded, punctuation as one separator) and the suggestion chips, adapted from `searchQueryKey`, `areRelatedSearchKeys` and `mergeSearchQuerySuggestions` |
| `app/src/main/kotlin/com/music/echo/viewmodels/LiveSearchRules.kt` (`MemoCache`) | The 5-minute in-memory answer cache, adapted from `SearchMemoCache` |
| `app/src/main/kotlin/com/music/echo/viewmodels/LiveSearchRules.kt` (`segments`) | The words not typed yet drawn in bold on a chip, adapted from `searchSuggestionSegments` |
| `app/src/main/kotlin/com/music/echo/viewmodels/LiveSearchRules.kt` (`shownKeys`) | A chip that repeats a name the results already show is dropped, adapted from `searchEntityTextKeys` |

Source: <https://github.com/LUC4N3X/Levyra-deepsound> (GPL-3.0), `app/src/main/java/com/luc4n3x/levyra/feature/search/SearchQueryKey.kt`,
`app/src/main/java/com/luc4n3x/levyra/feature/search/SearchMemoCache.kt`, `app/src/main/java/com/luc4n3x/levyra/feature/search/SearchProgressiveMerge.kt`
and `app/src/main/java/com/luc4n3x/levyra/ui/SearchQuerySuggestions.kt` at commit `257240b`.
Copyright 2026 LUC4N3X and Levyra contributors (the holder its `REUSE.toml` names for all of its files).
The timing (75 ms before the suggestion call, the full search when they arrive or at 525 ms) follows that app's search; the
network calls, the layout and the rows are Aura's own. Same licence as Aura, so this component **is** redistributable with the
rest of the repository.
## Levyra-deepsound queue warm-up — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/playback/HeadPrefetchPlanning.kt` (`headBytes`) | Head sizes of the next songs (384 / 192 / 64 KB), adapted from `queuePrefetchPrimeBytes` with `PlaybackWarmup`'s default prime |

Source: <https://github.com/LUC4N3X/Levyra-deepsound> (GPL-3.0), `app/src/main/java/com/luc4n3x/levyra/player/QueuePrefetchPolicy.kt`
and `app/src/main/java/com/luc4n3x/levyra/player/PlaybackWarmup.kt` (`DEFAULT_PRIME_BYTES`) at commit `257240b`
(Copyright 2026 LUC4N3X and Levyra contributors, per its `REUSE.toml`). The idea (the first bytes of the next songs in the player cache)
is Levyra's; Aura's writer (`MusicService.writeStreamHead`) is its own: its key factory and network chain, after its own URL preload,
a short locked commit, and never whole tracks. Same licence as Aura, so this component **is** redistributable with the rest of the repository.

## Levyra-deepsound «Tu sonido de hoy» — GPL-3.0-only

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraHomeHero.kt` | Kotlin/Compose adaptation of Levyra's Home hero (`skins/default/src/main/java/com/luc4n3x/levyra/ui/DefaultSoundtrackCard.kt`: `DefaultSoundtrackCard`, `SoundtrackPlayButton`; `app/src/main/java/com/luc4n3x/levyra/ui/LevyraApp.kt`: `HomeSoundtrackCompanionStack`; `app/src/main/java/com/luc4n3x/levyra/ui/HomeSoundtrackHero.kt`: `homeSoundtrackQueue`), registry row 1042 — the photo's ground fades and alignment, the overline / title / lead stack, the overlapping faces, the 72 dp play button and its shadow, the lead artist first in the queue |
| `app/src/main/res/values*/echo_strings.xml`, `app/src/main/res/values-fi/strings.xml` (`home_hero_title`, `home_hero_lead`) | Levyra's translations of `core_home_soundtrack_today_title` / `core_home_soundtrack_lead_artists` (`l10n/app/values*/strings.xml`), in the languages both apps have, `{artists}` written as `%1$s` |

Source: <https://github.com/LUC4N3X/Levyra-deepsound> at commit `704cef8` (GPL-3.0-only, compatible with Aura's GPL-3.0).
Copyright 2026 LUC4N3X and Levyra contributors (the holder its `REUSE.toml` names for all of its files).
Adapted, not copied verbatim: rewritten against Aura's own data (its play history and «Selección rápida»), actions, palette
and top bar; Levyra's fixed per-language artist list, its artwork lookups, its animated morphing shapes and its colour
extraction are not used (the scalloped button is a plain path, not `MaterialShapes`).

## Levyra-deepsound live internet radio — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioBrowserApi.kt` | RadioBrowser.info server discovery + JSON station search (OkHttp) |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioRepository.kt` | Discover / search / favorites wiring with short in-memory cache |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioStore.kt` | SharedPreferences favorites and recent stations |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioModels.kt` | Station model, URL safety policy, ranking and search matching |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioCategory.kt` | Browse category tags |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioSearchPage.kt` | Multi-field search request fan-out |
| `app/src/main/kotlin/com/music/echo/feature/radio/LiveRadioViewModel.kt` | Browse / search / favorite UI state |

Source: <https://github.com/LUC4N3X/Levyra-deepsound> (GPL-3.0), `app/src/main/java/com/luc4n3x/levyra/feature/radio/*`
at commit `e9896d6eb642ea86963924f9c63b0218c065d8ab`. Custom stations, playlist import, artwork scrapers and Levyra skins
were not copied. Playback uses Aura's existing direct-URL path (same as podcasts). Same licence as Aura, so this
component **is** redistributable with the rest of the repository.


## AirwaveDB live radio directory — CC0-1.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/feature/radio/AirwaveDbApi.kt` | Automatic second catalog: country JSON from AirwaveDB/api (CC0), mapped into Aura `RadioStation` |
| `app/src/main/kotlin/com/music/echo/feature/radio/RadioRepository.kt` | Merges RadioBrowser (primary) with AirwaveDB country slices on discover |

Source: <https://github.com/AirwaveDB/api> (generated from AirwaveDB/database + AirwaveDB/streams).
Station directory data is released under **CC0 1.0**. Third-party station names, logos, websites,
stream endpoints and broadcasts remain subject to their owners' rights. Aura does not vendor the
full dump; it downloads bounded per-country JSON at runtime and fails soft if a pack is too large.


---

## Engine availability is verifiable, not assumed

Superpowered validates a licence key at runtime, and the agreement states service may be interrupted
"with or without notice" if a licence is out of compliance (Introduction; Sections 3.1(a)(iii),
8.2). Because `Superpowered::Initialize()` returns `void` and the SDK exposes no licence-status API, a
disabled key would otherwise be **silent**: the app would keep running with an inert equalizer.

Aura therefore runs a one-shot empirical DSP probe immediately after initialization
(`probeSuperpoweredDsp` in `SuperpoweredBridge.cpp`) and records the verdict in the persisted
application log as `SUPERPOWERED engine=HEALTHY|DEGRADED|UNAVAILABLE`. The licence key is never logged.

---

## SongMirror recording-matching rules — MIT

| Path | Contents |
| --- | --- |
| `migration/src/main/kotlin/com/aura/migration/resolver/RecordingMatcher.kt` | Kotlin adaptation of SongMirror's `songmirror/engine/matching.py` (`score_candidate`, recording-version gates, catalog-name rules, featured-credit and performer-credit comparison) and of the RapidFuzz `token_sort_ratio` / `token_set_ratio` semantics it relies on |

Source: <https://github.com/ahnafnafee/songmirror> at commit `e5bad7a` (MIT). Adapted, not copied verbatim:
rewritten in Kotlin with no new dependency; the differences are listed in the file's header. MIT is
GPL-3.0 compatible, so this code **is** redistributable with the rest of the repository under the notice below.

```
MIT License

Copyright (c) 2026 Ahnaf An Nafee

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

- **SongMirror — Amazon Music read path** (MIT, Copyright (c) 2026 Ahnaf An Nafee, <https://github.com/ahnafnafee/songmirror> @ `e5bad7a`): `migration/src/main/kotlin/com/aura/migration/source/amazon/` (`AmazonMusicWeb.kt`, `AmazonMusicClient.kt`, `AmazonMusicSource.kt`) adapts the read side of `songmirror/amazon_music_web.py` and `songmirror/engine/targets/amazon_music.py`; the full MIT permission notice is in the header of `AmazonMusicWeb.kt`.

---

## FFmpegKit, audio build — LGPL-3.0 (Maven dependency, not vendored)

| Coordinate | Contents |
| --- | --- |
| `com.antonkarpenko:ffmpeg-kit-audio:2.3.0` (Maven Central) | FFmpegKit Android wrapper (`com.antonkarpenko.ffmpegkit`) and FFmpeg n8.1.3 shared libraries (`libav*`, `libsw*`, `libffmpegkit*.so`) for arm64-v8a, armeabi-v7a, x86, x86_64 |

Source: <https://github.com/sk3llo/ffmpeg_kit_flutter_android> (branch `audio`), licence declared in its POM:
LGPL 3.0. FFmpeg is configured with `--enable-version3` and without `--enable-gpl`, so the libraries are
LGPL-3.0; the external codecs it links (LAME, libshine, TwoLAME, libsoxr: LGPL; libvorbis, Opus, Speex, iLBC:
BSD-style; opencore-amr, VisualOn AMR-WB: Apache-2.0) are all GPL-3.0 compatible. It is linked dynamically
(separate `.so` files in the APK), as the LGPL expects. Used for MP3/MP4 export (`AudioExportService.kt`) and
for reading ReplayGain tags of local files (`LocalSongScanner.kt`). Replaces `com.arthenica:ffmpeg-kit-full:6.0-2`
(abandoned upstream; registry row 865).

---

## pinyin4j — BSD (Maven dependency, not vendored)

| Coordinate | Contents |
| --- | --- |
| `com.belerweb:pinyin4j:2.5.1` (Maven Central) | Chinese character → Hanyu Pinyin tables (`pinyindb/`) and the `net.sourceforge.pinyin4j` / `com.hp.hpl.sparta` classes |

Source: <https://github.com/belerweb/pinyin4j>, licence declared in its POM: BSD
(<http://opensource.org/licenses/bsd-license.html>), GPL-3.0 compatible. Used only to romanize Chinese lyrics
(`LyricsUtils.romanizeChinese`). Replaces `com.github.promeG:tinypinyin:2.0.3` (registry row 866).

---

## rclone — MIT (built from source in CI, not vendored)

| Path in the APK | Contents |
| --- | --- |
| `lib/<abi>/librclone.so` (arm64-v8a, armeabi-v7a, x86, x86_64) | rclone v1.76.0 (commit `e982ff36668f5130d94b4f70409babb3d964df42`), trimmed to the OneDrive, Dropbox and local backends and the `rcd` and `serve http` commands (`tools/rclone-android/main.go`) |
| `assets/licenses/rclone-android-NOTICES.txt` | The full licence text (and Apache `NOTICE`) of rclone, of the Go standard library and of every Go module linked into it |

Source: <https://github.com/rclone/rclone> (MIT), built by `scripts/build-rclone-android.sh` at the pinned tag and
commit with Go go1.27.4 and the app's NDK; the binaries are never committed. It is a separate executable that Aura
starts on demand for the private cloud (plan phase 5.1, registry rows 886-887). Every licence in it is GPL-3.0
compatible: MIT, BSD-2-Clause, BSD-3-Clause, Apache-2.0, CC0-1.0. Notable components: the Dropbox SDK for Go
(`dropbox-sdk-go-unofficial`, MIT, Copyright (c) 2009-2016 Dropbox Inc.), `golang.org/x/oauth2`, `x/net` and
`x/crypto` (BSD-3-Clause, The Go Authors), `spf13/cobra` and the Prometheus client libraries (Apache-2.0),
`go-chi/chi` (MIT). The build fails if a linked module is missing from the notices file, so the list cannot fall
behind a version bump.

```
Copyright (C) 2012 by Nick Craig-Wood http://www.craig-wood.com/nick/

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in
all copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN
THE SOFTWARE.
```

---

## AutoEq headphone profiles — MIT code, third-party measurements (data, not vendored code)

| Path | Contents |
| --- | --- |
| `app/src/main/assets/autoeq_profiles.tsv.gz` | The parametric EQ results (`results/**/<Model> ParametricEQ.txt`: preamp and `ON PK/LSC/HSC` filters) of 8,666 measurements, with each one's source, rig kind and whether it is AutoEq's recommended pick; 539,785 bytes gzip (1.7 MB raw) |
| `app/src/main/assets/autoeq_index.tsv` | The catalogue list of the Auto-EQ screen (model, source, path), unchanged |
| `scripts/build_autoeq_profiles.py` | Aura's own generator for the first file (reads a checkout of the AutoEq repository) |

Source: <https://github.com/jaakkopasanen/AutoEq> at commit `7ae0f56d53074872b028649617a22bbb4232feb7` (MIT,
Copyright (c) 2018-2022 Jaakko Pasanen). Only the published results are bundled, reformatted to one line per
measurement; no AutoEq code is copied. The measurements those results are computed from belong to their authors —
oratory1990, crinacle, Rtings, Super Review, HypetheSonics, Innerfidelity, Headphone.com Legacy, Kuulokenurkka,
Auriculares Argentina, Filk, Harpo, DHRME, Fahryst, Bakkwatan, Hi End Portable, Jaytiss, Kazi, Regan Cipher,
RikudouGoku, Ted's Squig Hoard, ToneDeafMonk, freeryder05 and kr0mka — and AutoEq publishes them without a separate
data licence, so Aura credits them in the app (Ajustes ▸ Sonido ▸ Auto-EQ, «Créditos de los perfiles de auriculares»,
registry row 916), as other players do. Whether that is enough for a paid app is the owner's decision 3 in
`docs/plan/AUDIO_INVESTIGACION_2026-11-27.md`.

```
MIT License

Copyright (c) 2018-2022 Jaakko Pasanen

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## BitChord — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordArtist.kt` | Kotlin/Compose adaptation of BitChord's artist page layout (`app/src/main/java/com/music/bitchord/ui/screens/DetailScreen.kt`: `ActionRow`, `PlayCircle`, `CircleIconButton`, `SectionHeading`, `TopReleaseCard`, the four-per-column top songs row) — sizes, spacing and the punched-out Play circle |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraTopPicks.kt` | Kotlin/Compose adaptation of BitChord's «Top Picks» home carousel (`sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/TopPicksShelf.kt`: `TopPicksShelf`, `TopPickCard`, `CardCaption`, `ReleaseArt`, `ArtistCollageArt`) — card size and ratio, caption, scrims and collage layout |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraFrostedTopBar.kt` | Kotlin/Compose adaptation of BitChord's top chrome (`app/src/main/java/com/music/bitchord/ui/components/FrostedTopBar.kt`: `FrostedTopBar` on its floating-glass path, `topBarHeight`, `topBarContentPadding`; `TopFadeBlur.kt`: `TopFadeBlur`; `BottomFadeScrim.kt`: `BottomFadeScrim`; `MainActivity.kt`: the `scrolled` / `topFadeAlpha` logic and its constants) — bar geometry, title fade, blur and scrim ramps |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraPalette.kt` (`BitChordPageBlack`, registry row 1028) | BitChord's dark page colour (`app/src/main/java/com/music/bitchord/ui/theme/Theme.kt`: `DarkColors.background`, used as `chromePageColor` outside a detail page in `MainActivity.kt`) — the new design's ground with nothing playing |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordArtist.kt` (registry row 1029 additions) | Kotlin/Compose adaptation of BitChord's artist header and stats (`DetailScreen.kt`: `ArtistHeader`, `PageBackground` with its soft foot and scrim stops, `StatChip`, `CompactSongRow` artwork; `sharedUi/.../ui/icons/BitChordIcons.kt`: the `Shuffle` path) — photo ratio and cap, scrim stops, name placement, chip and icon sizes |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordLibrary.kt` | Kotlin/Compose adaptation of BitChord's Library and Explore page parts (`sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/LibraryScreen.kt`: the big heading, `LibraryLinkList`, `LINK_ICON_SIZE` / `LINK_ICON_GAP`; `HomeScreen.kt`: `SectionHeader`, the foot of `Shelf`; `ExploreScreen.kt`: the heading's spacing; `components/Common.kt`: `LIBRARY_GRID_SPACING`, `libraryGrid`) — heading, folder rows, shelf heading and grid metrics |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordBarIcons.kt` | BitChord's tab bar and mini player glyphs (`sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/icons/BitChordIcons.kt`: `Home`, `TabExplore`, `TabLibrary`, `TabSearch`; `sharedUi/.../composeResources/drawable/ic_player_next.xml` / `ic_player_previous.xml`), registry row 1027. `TabExplore`, `TabLibrary` and `TabSearch` are, as BitChord notes, outlines of Flutter's **cupertino_icons** font (MIT); BitChord's Radio and Listen Together glyphs are Apple SF Symbols and are **not** used |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraNavFold.kt` | The glass bar's fold on scroll (registry row 1027): BitChord's `nestedScroll(navBarScroll)` on its pages (`MainActivity.kt`) and the `FloatingTabBarScrollConnection` (`OnScrollDown`, 50 dp) of the `FloatingTabBar` BitChord vendors — FloatingTabBar v1.0.1 by Elyes Mansour, <https://github.com/elyesmansour/compose-floating-tab-bar>, **Apache License 2.0** (<http://www.apache.org/licenses/LICENSE-2.0>). The folded row in `AuraNewDesignBars.kt` (`AuraNewDesignFoldedBar`) follows the same component's `InlineBar` / `InlineTab` / `InlineStandaloneTab` with `GlassNavBar.kt`'s `INLINE_GUTTER` / `INLINE_SPACING` |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordHome.kt` | Kotlin/Compose adaptation of BitChord's Home and Explore (`sharedUi/src/jvmSharedMain/kotlin/com/music/bitchord/ui/screens/HomeScreen.kt`: `HomeTitle`, `SectionHeader`, `CompactTrackRow`, the shelf order of `itemsIndexedShelves`; `ExploreScreen.kt`: the large heading; `ui/components/ShelfRow.kt`: `Shelf`, `ShelfCard`; `TopPicksShelf.kt`: `FindYourMoodShelf`; `app/.../MainActivity.kt`: the tab bar actions in one pill; the shelf titles of its strings) — heading, shelf, card and song-row measurements, shelf order and names |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordRelease.kt` | Kotlin/Compose adaptation of BitChord's album / playlist detail page (`app/src/main/java/com/music/bitchord/ui/screens/DetailScreen.kt`, non-artist path: the release header with its sleeve, title, credit, meta and action row, `TrackRow`, the in-list search field, the «About» block; `MainActivity.kt`: the top bar and top blur over a detail page) — sizes, spacing, type styles and order |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraBitChordReleaseLocalList.kt` | The same release header (`DetailScreen.kt`, its play / shuffle pair for a local playlist) applied to Aura's own lists — sizes and order |

Source: <https://github.com/kushagrasinghx/bitchord> at commit `06b6585` (GPL-3.0, the same licence as Aura). Adapted,
not copied verbatim: rewritten against Aura's own data, components and palette; BitChord's font (SF Pro, proprietary)
and its animated canvases are not used.

---

## Inter typeface — SIL Open Font License 1.1

| Path | Contents |
| --- | --- |
| `app/src/main/res/font/inter_variable.ttf` | Inter Variable 4.001 (`git-9221beed3`), axes `opsz` 14–32 and `wght` 100–900, unmodified |

Source: <https://github.com/rsms/inter> (SIL OFL 1.1). The OFL lets the font be bundled with any software as long as it
is not sold by itself and travels with its copyright notice and licence, reproduced below. Used by the new design
(Ajustes ▸ Apariencia, registry row 1024) in place of SF Pro Display, the face BitChord uses, which is Apple-proprietary
and is not copied.

```
Copyright (c) 2016-2018 The Inter Project Authors (me@rsms.me)

This Font Software is licensed under the SIL Open Font License, Version 1.1.
This license is copied below, and is also available with a FAQ at:
http://scripts.sil.org/OFL

-----------------------------------------------------------
SIL OPEN FONT LICENSE Version 1.1 - 26 February 2007
-----------------------------------------------------------

PREAMBLE
The goals of the Open Font License (OFL) are to stimulate worldwide
development of collaborative font projects, to support the font creation
efforts of academic and linguistic communities, and to provide a free and
open framework in which fonts may be shared and improved in partnership
with others.

The OFL allows the licensed fonts to be used, studied, modified and
redistributed freely as long as they are not sold by themselves. The
fonts, including any derivative works, can be bundled, embedded,
redistributed and/or sold with any software provided that any reserved
names are not used by derivative works. The fonts and derivatives,
however, cannot be released under any other type of license. The
requirement for fonts to remain under this license does not apply
to any document created using the fonts or their derivatives.

DEFINITIONS
"Font Software" refers to the set of files released by the Copyright
Holder(s) under this license and clearly marked as such. This may
include source files, build scripts and documentation.

"Reserved Font Name" refers to any names specified as such after the
copyright statement(s).

"Original Version" refers to the collection of Font Software components as
distributed by the Copyright Holder(s).

"Modified Version" refers to any derivative made by adding to, deleting,
or substituting -- in part or in whole -- any of the components of the
Original Version, by changing formats or by porting the Font Software to a
new environment.

"Author" refers to any designer, engineer, programmer, technical
writer or other person who contributed to the Font Software.

PERMISSION AND CONDITIONS
Permission is hereby granted, free of charge, to any person obtaining
a copy of the Font Software, to use, study, copy, merge, embed, modify,
redistribute, and sell modified and unmodified copies of the Font
Software, subject to the following conditions:

1) Neither the Font Software nor any of its individual components,
in Original or Modified Versions, may be sold by itself.

2) Original or Modified Versions of the Font Software may be bundled,
redistributed and/or sold with any software, provided that each copy
contains the above copyright notice and this license. These can be
included either as stand-alone text files, human-readable headers or
in the appropriate machine-readable metadata fields within text or
binary files as long as those fields can be easily viewed by the user.

3) No Modified Version of the Font Software may use the Reserved Font
Name(s) unless explicit written permission is granted by the corresponding
Copyright Holder. This restriction only applies to the primary font name as
presented to the users.

4) The name(s) of the Copyright Holder(s) or the Author(s) of the Font
Software shall not be used to promote, endorse or advertise any
Modified Version, except to acknowledge the contribution(s) of the
Copyright Holder(s) and the Author(s) or with their explicit written
permission.

5) The Font Software, modified or unmodified, in part or in whole,
must be distributed entirely under this license, and must not be
distributed under any other license. The requirement for fonts to
remain under this license does not apply to any document created
using the Font Software.

TERMINATION
This license becomes null and void if any of the above conditions are
not met.

DISCLAIMER
THE FONT SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO ANY WARRANTIES OF
MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT
OF COPYRIGHT, PATENT, TRADEMARK, OR OTHER RIGHT. IN NO EVENT SHALL THE
COPYRIGHT HOLDER BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
INCLUDING ANY GENERAL, SPECIAL, INDIRECT, INCIDENTAL, OR CONSEQUENTIAL
DAMAGES, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
FROM, OUT OF THE USE OR INABILITY TO USE THE FONT SOFTWARE OR FROM
OTHER DEALINGS IN THE FONT SOFTWARE.
```

---

## BitChord glass, bottom bar and mini bar — GPL-3.0, with a MIT motion model (registry row 1023)

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraFixedGlass.kt` | The new design's fixed glass: tint, container and window colours, the hairline, the liquid-glass recipe (`Modifier.liquidGlass`) and the haze sampled at reduced scale (`optimizedHazeEffect`) |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraNewDesignBars.kt` | The bottom bar's metrics, its indicator spring, stretch and squash and the drag across the tabs (`FloatingBottomBar.kt`, `GlassNavBar.kt`) |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraGlassSelectionPill.kt` | The liquid-glass tab bar's selection pill (`floatingtabbar/GlassSelectionPill.kt`) |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraShell.kt` (`AuraMiniPlayer`, row 1023 branches) | The mini bar's metrics, frost and hairline (`MiniPlayer.kt`) |
| `app/src/main/kotlin/com/music/echo/ui/component/backdrop/DrawBackdropModifier.kt` (`drawRecordedBackdrop`) | The export of an already-recorded backdrop, so the selection pill can refract the bar's glass |

Source: <https://github.com/kushagrasinghx/bitchord> (GPL-3.0), commit `06b6585`, files under
`app/src/main/java/com/music/bitchord/ui/components/`. Same licence as Aura, so this component **is** redistributable with
the rest of the repository. The material values (`HazeMaterials.regular` / `thin`: 24 dp blur, 0.8 / 0.65 tint) come from
haze-materials (Chris Banes, Apache-2.0), already a dependency of Aura.

The selection pill's motion (the travel spring, the held lift, the acceleration squash and the glass-to-flat hand-off, with
their constants) was ported by BitChord from **liquid_glass_easy** 4.3.4 (`LiquidGlassAnimatedNavBar`,
`LiquidGlassLensMotion`, <https://pub.dev/packages/liquid_glass_easy>) under the MIT License:

```
MIT License

Copyright (c) 2025 Ahmed Gamil

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

BitChord's `FloatingTabBar` (Apache-2.0, Elyes Mansour) was **not** copied: Aura's pill is drawn on its own vendored
Kyant0/backdrop.

---

## SimpMusic letter-by-letter lyrics and the lyrics card — GPL-3.0 (registry rows 1195, 1196)

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/ui/newui/AuraPlayerLyricsCard.kt` | The lyrics card under the new design's phone player (registry row 1196): the now-playing page scrolls on below the controls into a card with «Letra» and a full-screen button in its header and the lyrics in a 300 dp box (`NowPlayingContentSpotify.kt`, `composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/screen/player/content/`) |
| `app/src/main/kotlin/com/music/echo/ui/component/SimpMusicLyrics.kt` | The «SimpMusic» lyrics style: the words of a line laid out in a row that wraps, each letter going from the pending colour to the ink as the playback position crosses it, a line without word timings lit whole (`RichSyncLyricsLineItem`, `AnimatedWord`, `LyricsLineItem`) |

Source: <https://github.com/maxrave-dev/SimpMusic> (GPL-3.0), commit `0659635`,
`composeApp/src/commonMain/kotlin/com/maxrave/simpmusic/ui/component/LyricsView.kt`. Same licence as Aura, so this component
**is** redistributable with the rest of the repository. Rewritten for Aura's lyrics model and clock: a word is drawn as one text
layout with one brush instead of one composable per letter, and the position is read while drawing.

---

## SimpMusic crossfade DJ filter and animated-artwork rendition choice — GPL-3.0

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/playback/audio/CrossfadeDjFilterAudioProcessor.kt` | «Transición DJ» filter (registry row 1180): cascaded RBJ Butterworth biquads, adapted from `media/media3/src/main/java/com/maxrave/media3/audio/CrossfadeFilterAudioProcessor.kt` and `BiquadFilter.kt` |
| `app/src/main/kotlin/com/music/echo/playback/audio/CrossfadeDjSweep.kt` | The sweep (S-curve in time, exponential in frequency, 20 kHz→200 Hz / 200 Hz→20 Hz; row 1206 — SimpMusic starts the high-pass at 2 kHz), adapted from `media/media3/src/main/java/com/maxrave/media3/exoplayer/CrossfadeExoPlayerAdapter.kt` (`sigmoid`, `exponentialInterpolate`, `LPF_*`/`HPF_*`) |
| `app/src/main/kotlin/com/music/echo/ui/player/CanvasRendition.kt` | Animated-cover rendition choice (registry row 1181), adapted from `service/lyricsService/src/commonMain/kotlin/org/simpmusic/lyrics/am/AMHlsVariant.kt` (`parseAMHlsVariants`, `pickAMRendition`); Aura adds the HALLAZGO-037 resolution cap |

Source: <https://github.com/maxrave-dev/core> (GPL-3.0, the `core` submodule of <https://github.com/maxrave-dev/SimpMusic>), commit
`a2fcc46f`, by maxrave-dev and contributors. Aura's version also filters 32-bit float PCM, takes any channel count, hands the input on
without copying outside a fade and starts the filter from the signal's own level. Same licence as Aura, so this component **is**
redistributable with the rest of the repository.

---

## Levyra-deepsound waveform seek bar — GPL-3.0-only (registry row 1201)

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/playback/waveseek/WaveSeekEnvelope.kt` | The envelope (peak per bucket, sqrt shaping above a 0.12 resting floor, one byte per bucket in Base64 with a version header), the bars-for-a-width reduction and the gap filling, adapted from `app/src/main/java/com/luc4n3x/levyra/player/waveseek/WaveSeekEnvelope.kt` and `WaveSeekCapture.kt` (`filledPeaks`) |
| `app/src/main/kotlin/com/music/echo/playback/waveseek/WaveSeekStore.kt` | The small store of recent envelopes and its index, adapted from `app/src/main/java/com/luc4n3x/levyra/player/waveseek/WaveSeekStore.kt` |
| `app/src/main/kotlin/com/music/echo/playback/waveseek/WaveSeekRules.kt` (`storageKey`, `MIN_COVERAGE`) | The cache key's shape and the "keep it once ~98 % was heard" rule, from `WaveSeekStore.kt` (`waveSeekStorageKey`) and `WaveSeekCapture.kt` (`MINIMUM_COVERAGE`) |
| `app/src/main/kotlin/com/music/echo/ui/component/WaveformSeekTrack.kt` (`WaveformSliderTrack`, `waveformHandleOffset`, `waveformBarHalfHeight`) | The bars drawn played / unplayed, adapted from `app/src/main/java/com/luc4n3x/levyra/ui/components/PremiumSeekbar.kt` (`drawMeasuredWaveform`); registry row 1224 adds, from the same file as its default Flow player draws it, the rail with its end stop and buffered part, the notched thumb (`drawNotchedThumb`), the rail and thumb growing while dragged and the bars lying down while paused or dragged (`TrackHeight`, `ThumbRadius` and their active sizes from `ui/theme/PlayerDesign.kt`, the spring from `ui/theme/LevyraMotion.kt`), and `seekbarHandleCenterX` from `ui/components/SeekbarGeometry.kt`; the 96 bars from `ui/player/PlayerProgress.kt` |
| `app/src/main/kotlin/com/music/echo/ui/component/PlayerSlider.kt` (the `SliderStyle.WAVEFORM` branch) | The drag and play/pause animations of that bar (registry row 1224), adapted from `PremiumSeekbar.kt` (`scrubAmount`, `waveIntensity`) |

Source: <https://github.com/LUC4N3X/Levyra-deepsound> at commit `6749643` (GPL-3.0-only, compatible with Aura's GPL-3.0).
Copyright 2026 LUC4N3X and Levyra contributors (the holder its `REUSE.toml` names for all of its files).
Not taken: Levyra's feed (`WaveSeekRuntime.kt` polls its visualizer every 120 ms while playing), and, from its bar, the position
tweened between ticks, the animated decorative wave and the scrub tooltip (row 1224). Aura's feed is its own: the
PCM already flowing through the audio sink (`WaveSeekTap.kt`, `WaveSeekBins.kt`), mapped to media time, plus a one-time
background decode of songs already complete in the local cache (`WaveSeekDecoder.kt`). Same licence as Aura, so this component
**is** redistributable with the rest of the repository.

## Levyra-deepsound in-app update card — GPL-3.0-only (registry row 1244)

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/echomusic/updater/UpdateBanner.kt` (`UpdateBannerHost`, `UpdateCard`) | The floating update card at the bottom of every screen — download, progress and install from the card itself, its phases (available, downloading, ready, permission needed, installing, failed) and the expandable release notes — adapted from `app/src/main/java/com/luc4n3x/levyra/ui/update/LevyraUpdateBanner.kt` |
| `app/src/main/kotlin/com/music/echo/echomusic/updater/UpdateBannerRules.kt` (`noteLines`) | The release-note lines shown on the card (markdown, bullets and links stripped, blanks and repeats dropped, capped), adapted from `levyraUpdateNoteLines` in the same file |

Source: <https://github.com/LUC4N3X/Levyra-deepsound> at commit `5428924` (GPL-3.0-only, compatible with Aura's GPL-3.0).
Copyright 2026 LUC4N3X and Levyra contributors (the holder its `REUSE.toml` names for all of its files).
Adapted, not copied verbatim: drawn with Aura's glass, palette and buttons, and driven by Aura's own update download
(`UpdateDownloadWorker`), its APK version and signature check (`ApkVersionInspector`), its library backup
(`LibraryBackupZip`) and its own `PackageInstaller` session (`UpdateSessionInstaller.kt`); Levyra's installer
(`app/src/main/java/com/luc4n3x/levyra/update/AppUpdateInstaller.kt`, the system installer screen) is not used. The 1-day
postpone, the backup before installing and the «Novedades» sheet after the update are Aura's own. Same licence as Aura, so
this component **is** redistributable with the rest of the repository.

---

## InnerTubeX audio last resorts — GPL-3.0 (registry row 1543)

| Path | Contents |
| --- | --- |
| `app/src/main/kotlin/com/music/echo/utils/LastResortAudio.kt` | The client playback nonce (`cpn`, 16 characters of the same alphabet) and the `pot=`/`cpn=` appending that never adds a parameter twice, adapted from `extraction/PlaybackNonce.kt` and `InnerTubeExtractor.withPoToken`; the `sabr=1` rule from youtubei.js 18.3.0 `core/Player.js` (MIT) |
| `innertube/src/main/kotlin/com/music/innertube/models/YouTubeClient.kt` (`VISIONOS_0_1`) | The visionOS 0.1 client profile, copied from `models/YouTubeClient.kt` (`VISIONOS_0_1`) |

Source: <https://github.com/MetrolistGroup/innertubex> at commit `e4fb0003ce092beb71f3de464c661bf9f3f54c7f` (v0.11.7, GPL-3.0,
compatible with Aura's GPL-3.0). Rewritten as plain string code with no Ktor dependency. Same licence as Aura, so this component
**is** redistributable with the rest of the repository.

---

## On-device audio models for «Similitud por sonido» — ISC (musicnn) and MIT (EfficientAT) (registry row 1691)

| Path | Contents |
| --- | --- |
| `app/src/main/assets/models/musicnn.tflite` | musicnn `MSD_musicnn` (style and mood: 50 Last.fm tags and a 200-value embedding), converted to TensorFlow Lite from the original checkpoint, float32 |
| `app/src/main/assets/models/efficientat.tflite` | EfficientAT `mn05_as` (how it sounds: a 480-value embedding and 527 AudioSet classes), converted to TensorFlow Lite, float16 weights |
| `app/src/main/assets/licenses/sound-models-NOTICES.txt` | Both notices below, shipped inside the APK with the models |

musicnn: <https://github.com/jordipons/musicnn> at commit `516acb2a0ff5ef73f64547898e018e793152c506`, licence ISC
(`LICENSE.md`). The repository states no separate licence for the checkpoint it ships; the ISC licence is the only one present.

```
Copyright (c) Music Technology Group, Universitat Pompeu Fabra 2019. Code developed by Jordi Pons (www.jordipons.me).

Permission to use, copy, modify, and/or distribute this software for any purpose with or without fee is hereby granted, provided that the above copyright notice and this permission notice appear in all copies.

THE SOFTWARE IS PROVIDED "AS IS" AND THE AUTHOR DISCLAIMS ALL WARRANTIES WITH REGARD TO THIS SOFTWARE INCLUDING ALL IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS. IN NO EVENT SHALL THE AUTHOR BE LIABLE FOR ANY SPECIAL, DIRECT, INDIRECT, OR CONSEQUENTIAL DAMAGES OR ANY DAMAGES WHATSOEVER RESULTING FROM LOSS OF USE, DATA OR PROFITS, WHETHER IN AN ACTION OF CONTRACT, NEGLIGENCE OR OTHER TORTIOUS ACTION, ARISING OUT OF OR IN CONNECTION WITH THE USE OR PERFORMANCE OF THIS SOFTWARE.

```

EfficientAT: <https://github.com/fschmid56/EfficientAT> at commit `a425fdce92572e602a1d5634799bd9f1f2efa806`, weights from its
release `v0.0.1` (`mn05_as_mAP_443.pt`), licence MIT. The model was trained on AudioSet (Google); its class labels are not shipped. Two of
its classes, «Salsa music» and «Music of Latin America», also tell «DJ Pro» which songs are tropical music (registry row 2416).

```
MIT License

Copyright (c) 2022 Florian Schmid

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

The audio front ends in `app/src/main/kotlin/com/music/echo/sound/SoundFrontend.kt` are Aura's own Kotlin code, written from the
two projects' documented preprocessing (musicnn: librosa's Slaney mel; EfficientAT: `AugmentMelSTFT` with Kaldi mel banks) and
checked against reference vectors; no source file of either project is copied. Both licences are GPL-3.0 compatible, so these
files **are** redistributable with the rest of the repository as long as the notices above stay with them.

---

## Beat This! — MIT (the beat of a song for «Transición DJ» and «DJ Pro») (registry row 2401)

| Path | Contents |
| --- | --- |
| `app/src/main/assets/models/beat_this.tflite` | The small model (`small0`) of Beat This! by Francesco Foscarin, Jan Schlüter and Gerhard Widmer, converted to TensorFlow Lite for 15 seconds of music at a time, 8-bit weights |
| `app/src/main/assets/licenses/sound-models-NOTICES.txt` | The notice below, shipped inside the APK with the model |

<https://github.com/CPJKU/beat_this>. Its README: «The code and the published model weights are released under the MIT license». The
front end and what is done with what the model says (`DjTrainedEar.kt`) are Aura's own code.

```
MIT License

Copyright (c) 2024 Institute of Computational Perception, JKU Linz, Austria

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

---

## LiteRT — Apache-2.0 (Maven dependency, not vendored) (registry row 1691)

| Coordinate | Contents |
| --- | --- |
| `com.google.ai.edge.litert:litert:2.5.0` and `litert-api:2.5.0` (Google Maven) | The TensorFlow Lite / LiteRT interpreter (`org.tensorflow.lite`, `com.google.ai.edge.litert`) and its native libraries (`libLiteRt.so`, `liblitert_jni.so`) for arm64-v8a, armeabi-v7a, x86_64 |

Licence declared in its POM: The Apache Software License, Version 2.0; the AAR carries its own `LICENSE` and
`THIRD_PARTY_NOTICE.txt`. Plain Maven, not Google Play services: the FOSS flavour keeps working. Runs the two models above
(`sound/SoundModels.kt`). It ships no 32-bit x86 library, so the x86 build never analyses (the rest of the app is unaffected).

---

## AI artist list — `app/src/main/assets/ai_artists.txt` (registry row 2140)

YouTube channel ids of artists that publish AI-generated music, compiled by `scripts/update_ai_artists.py` from three public
lists (modified: ids only, filtered and merged; no names are shipped) and from what YouTube itself marks as AI on each artist's page
(`scripts/ai_artists_measured.txt`, measured by the same script):

| Source | Licence |
| --- | --- |
| [Soul Over AI](https://souloverai.com) ([xoundbyte/soul-over-ai](https://github.com/xoundbyte/soul-over-ai)) — data provided by Soul Over AI | [CC BY 4.0](https://creativecommons.org/licenses/by/4.0/) |
| [mankidev/aimusic-blocklist](https://github.com/mankidev/aimusic-blocklist), Copyright (c) 2026 mankidev | MIT |
| [CennoxX/spotify-ai-blocker](https://github.com/CennoxX/spotify-ai-blocker), Copyright (c) 2026 CennoxX (includes entries of [loved.music](https://loved.music), CC BY 4.0, and of eye-wave/spotify-ai-blocklist, GPL-3.0) | MIT |

MIT License text: as reproduced for the sound models above.

The idea of reading YouTube's own note through the WEB client comes from the documentation of
[CappyT/ammit](https://github.com/CappyT/ammit); no code or list of it is copied.

---

## Icons of «Compartir Aura» — `app/src/main/res/drawable/os_*.xml`

`os_android`, `os_tv`, `os_windows` and `os_mac` are from the [Hugeicons](https://hugeicons.com) free set (`@hugeicons/core-free-icons`, MIT);
`os_linux` is from [Simple Icons](https://simpleicons.org) (CC0 1.0). Converted to Android vector drawables.
