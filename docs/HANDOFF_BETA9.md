# Handoff — 2.0.71-beta9 (2026-12-10)

Working branch: `ccr-4afddbe3-eirdoa`. Everything below is already committed and pushed there.
Read `AGENTS.md` and `.claude/skills/cirujano/SKILL.md` first; their rules still apply (private betas only,
`unit-tests.yml` green + reviews clean before `gradle.yml`, release notes short and numbered, nothing to `main`,
no tags without `-beta`, no PRs).

## Already done for beta9 (merged on the branch)

| Area | Registry row | State |
|---|---|---|
| A. Sheets/menus without the grain texture (`auraFixedHaze` noise off) | 1063 | done, reviewed |
| B. Top blur stays while scrolling on artist/list/album pages; centred BitChord titles | 1064 | done, reviewed |
| C. Colours: loaded song (playing or paused) rules the whole app; page colour when nothing is loaded; black outside pages; per-frame fade; TIDAL-faithful palette, never olive | 1065 | done; review round 4 left 3 minors, 2 fixed in `6c08c0c0` (see «Pending» 1) |
| D. End of YouTube Music lists = same footer as imported Spotify/Apple lists | 1066 | done, reviewed |
| F. Player no longer opens by itself when scrolling up | 1068 | done, reviewed |
| G. Phone artist page with Apple Music order and sizes («never smaller than today»), round similar artists, «Álbumes imprescindibles» | 1069 | done; last round of review interrupted (see «Pending» 2) |
| H. Album/list/artist pages open faster (IO off main thread, album header preview) | 1070 | done, reviewed |
| Version | — | `versionCode 1157`, `versionName "2.0.71-beta9"` |
| Release notes | — | `RELEASE_INFO.md` beta9 sections written; `python3 scripts/release_changelog.py --check RELEASE_INFO.md` passes |

«Más para escuchar» from Apple is deliberately left out: on real pages it only holds Apple radio stations, which Aura
cannot open.

## Pending

1. **Colour, review round 4 (row 1065).** Commit `6c08c0c0` (margin for 8-bit rounding so `#474C1B` is not olive;
   lime neighbour ΔE bound restored) was written but **not verified or reviewed** — the agent stopped on a rate limit.
   Still to do: refresh row 1065's reference `AuraFlatGround.kt:77` → the current line of `groundArgb` (~`:106`).
   Then a fresh-eyes review of `6c08c0c0`.
2. **Essentials matching, last review (row 1069).** Commits `3da22277` + `9fc6f656` replaced title matching with an
   allow list of edition words applied to both titles (`editionKey`, `isEditionOnly`, `essentialByTitle` in
   `app/src/main/kotlin/com/music/echo/ui/screens/artist/ArtistExtraSources.kt`). Owner's rule: **when in doubt, drop
   the row; never open a different record.** The fresh review of these two commits was interrupted — run it again
   (look for any title that would open a different record: «Taylor's Version», «Live», «Remixed», «X Album»,
   dash suffixes, nested brackets, empty key). Fix only confirmed defects.
3. **CI.** Dispatch `unit-tests.yml` on the branch head and wait for green. The last run (on `73c9adc0`) failed only
   in `LibrarySyncSimulationTest` (real-clock timing test; no sync code changed in beta9; it passed on the runs just
   before). If it fails again on the same test with nothing else, re-run once; if it keeps failing, investigate.
4. **Launch the beta** (standing order from the owner: «Cuando termines lanza la beta»):
   `gh api -X POST repos/hck0n3/Aura-Hi-Res-v2/actions/workflows/gradle.yml/dispatches -f ref=ccr-4afddbe3-eirdoa -f "inputs[beta_tag]=v2.0.71-beta9"`.
   Then verify the arm64 APK (download through the REST assets endpoint, `apksigner verify --print-certs` →
   `CN=Aura Hi-Res v2`; `aapt2 dump badging` → versionCode 1157, `2.0.71-beta9`), that the release is a
   **prerelease**, and that `releases/latest` is still `v2.0.70`. Send the owner the link.

## Not done, waiting on the owner

- **E. «Tarda demasiado en empezar a reproducir»**: no code change without proof. Needs the owner's log
  (Ajustes ▸ Registros, `RESOLVE_TIMING` lines of 3–4 slow songs, Wi-Fi or data). Candidates from reading the code:
  the extractor hedge gate (`innertube/.../ExtractorHedge.kt`) blocking the next song, the adaptive delay creeping up
  (it records late successes of lost PipePipe runs), or the backup extractor being slow.

## To tell the owner in the final report

- Nothing has been checked on a real phone; everything was verified by reading code and by the unit tests.
- Old pending items: the «Suscrito» option in the ⋯ menu unfollows without asking; discography completion writes
  artist names to the shareable log at INFO (against AGENTS.md rule 4) — offer to fix both in the next beta.
- Carousel cards do nothing on tap while the phone is controlling another device (by design).
- Accepted cost of the strict essentials rule: Apple «… Mix» essentials and reissues dated by their reissue year
  (e.g. «Abbey Road (50th Anniversary)» 2019 vs 1969) get no row.
