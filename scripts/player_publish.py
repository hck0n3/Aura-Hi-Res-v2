"""Stage 5 of the semi-automatic YouTube repair: build + verify + write player_configs.json.

Downloads YouTube's CURRENT player, builds the entry with the extractor, RUNS the real player with it through the verifier
and the real check of scripts/player_check.py (owner 2026-12-14, point 2: equal to yt-dlp's EJS AND 2 real songs play), and
only if both pass writes the entry (newest first) into player_configs.json. Anything less -> exit 1 and the file is
untouched: values are never guessed (AGENTS.md). Nothing here pushes; the workflow decides (manual «Publicar» or autoheal).

Prints `PUBLISHED <hash>` / `ALREADY <hash>` / `REFUSED <why>` (the check found it wrong) / `HELD <why>` (could not prove it).
"""
import json
import os
import re
import sys

import player_check as pc
import player_extract as px
import player_validate as pv
import player_watch as pw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
CONFIGS = os.path.join(ROOT, "player_configs.json")


def render(entries):
    """One entry per line, like the hand-maintained file."""
    return "[\n" + ",\n".join("  " + json.dumps(e, ensure_ascii=False, separators=(",", ":")) for e in entries) + "\n]\n"


def allow_inconclusive_stream():
    """Repository variable AUTOHEAL_ALLOW_INCONCLUSIVE_STREAM (default false): accept (b) alone when runners never get a 206."""
    return os.environ.get("AUTOHEAL_ALLOW_INCONCLUSIVE_STREAM", "").strip().lower() == "true"


def attempt(h, js, entries, lib_path, core_path, allow_inconclusive=False, check=pc.full_check, verifier=pv.run_verifier):
    """(outcome, why, candidate): outcome is publish | already | refused | held. Writes nothing."""
    if any(e.get("hash") == h for e in entries):
        return "already", "", None
    cand, why = px.build_candidate(h, js)
    if cand is None:
        return "refused", f"extractor says {why}", None
    line, ok = verifier(js, cand)
    print(f"verifier: {line}")
    if not ok:
        return "refused", "the real player did not accept the candidate", None
    decision, b, b_why, st, st_why = check(h, js, cand, lib_path, core_path, allow_inconclusive)
    print(f"check (b) EJS: {b} ({b_why})")
    print(f"check (a) stream: {st} ({st_why})")
    if decision == "publish":
        return "publish", f"(b) {b}; stream {st}", cand
    if decision == "refused":
        return "refused", f"(b) {b}: {b_why}", None
    return "held", f"(b) {b}: {b_why}; stream {st}: {st_why}", None


def main():
    try:
        h, url = pw.find_current_player()
    except Exception as e:  # noqa: BLE001
        print(f"REFUSED could not read the player hash ({e})")
        return 1
    if not h or not re.fullmatch(r"[0-9a-f]{8}", h):
        print("REFUSED could not read the player hash")
        return 1
    with open(CONFIGS, encoding="utf-8") as f:
        entries = json.load(f)
    if any(e.get("hash") == h for e in entries):
        print(f"ALREADY {h}")
        return 0
    js = pw.fetch(url)
    lib_path, core_path = pc.reference_solver()
    outcome, why, cand = attempt(h, js, entries, lib_path, core_path, allow_inconclusive_stream())
    if outcome == "refused":
        print(f"REFUSED {h}: {why}")
        return 1
    if outcome == "held":
        print(f"HELD {h}: {why}")
        return 1
    with open(CONFIGS, "w", encoding="utf-8") as f:
        f.write(render([cand] + entries))
    print(f"PUBLISHED {h}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
