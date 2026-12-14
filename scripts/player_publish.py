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
    """(outcome, why, candidate, stream): outcome is publish | already | refused | held; stream is the stream check's verdict
    (a publish with stream INCONCLUSIVE happened only because it was allowed). Writes nothing."""
    if any(e.get("hash") == h for e in entries):
        return "already", "", None, None
    cand, why = px.build_candidate(h, js)
    if cand is None:
        return "refused", f"extractor says {why}", None, None
    line, ok = verifier(js, cand)
    print(f"verifier: {line}")
    if not ok:
        return "refused", "the real player did not accept the candidate", None, None
    decision, b, b_why, st, st_why = check(h, js, cand, lib_path, core_path, allow_inconclusive)
    print(f"check (b) EJS: {b} ({b_why})")
    print(f"check (a) stream: {st} ({st_why})")
    if decision == "publish":
        return "publish", f"(b) {b}; stream {st}" + ("" if st == pc.PASS else f": {st_why}"), cand, st
    if decision == "refused":
        return "refused", f"(b) {b}: {b_why}", None, st
    return "held", f"(b) {b}: {b_why}; stream {st}: {st_why}", None, st


def write_outputs(**values):
    path = os.environ.get("GITHUB_OUTPUT")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write("".join(f"{k}={str(v).replace(chr(10), ' ')}\n" for k, v in values.items()))


def actor_refusal(env=None):
    """None, or why this run may not publish. On GitHub Actions only the repository owner himself may have started it.
    This lives in the script, not only in the workflow, because a dispatch can name ANY ref: old branches and tags carry
    player-publish.yml / player-autoheal.yml without the owner guard, and all of them run main's copy of this script
    (row 1202, review 2). The new autoheal robot does not come through here (player_autoheal.py calls attempt())."""
    env = os.environ if env is None else env
    if not env.get("GITHUB_ACTIONS"):
        return None
    actor = env.get("GITHUB_TRIGGERING_ACTOR", "").strip().lower()
    owner = env.get("GITHUB_REPOSITORY_OWNER", "").strip().lower()
    if not actor or not owner or actor != owner:
        return f"only the repository owner may publish by hand (triggered by: {actor or 'unknown'})"
    return None


def main():
    """The manual «Publicar» button: the owner's own decision. The EJS check (b) must PASS and a FAIL always blocks; a stream
    check that could not be run (INCONCLUSIVE) does not block here, but is said loudly (output and Telegram)."""
    refusal = actor_refusal()
    if refusal:
        print(f"REFUSED {refusal}")
        write_outputs(outcome="manual_refused", hash="", why=refusal, stream="")
        return 1
    try:
        lib_path, core_path = pc.reference_solver()
    except Exception as e:  # noqa: BLE001
        why = f"the pinned yt-dlp reference is not available ({e})"
        print(f"REFUSED {why}")
        write_outputs(outcome="manual_refused", hash="", why=why, stream="")
        return 1
    try:
        h, url = pw.find_current_player()
    except Exception as e:  # noqa: BLE001
        print(f"REFUSED could not read the player hash ({e})")
        write_outputs(outcome="manual_refused", hash="", why="could not read the player hash", stream="")
        return 1
    if not h or not re.fullmatch(r"[0-9a-f]{8}", h):
        print("REFUSED could not read the player hash")
        write_outputs(outcome="manual_refused", hash="", why="could not read the player hash", stream="")
        return 1
    with open(CONFIGS, encoding="utf-8") as f:
        entries = json.load(f)
    if any(e.get("hash") == h for e in entries):
        print(f"ALREADY {h}")
        write_outputs(outcome="manual_already", hash=h, why="", stream="")
        return 0
    js = pw.fetch(url)
    outcome, why, cand, stream = attempt(h, js, entries, lib_path, core_path, allow_inconclusive=True)
    if outcome in ("refused", "held"):
        print(f"{outcome.upper()} {h}: {why}")
        write_outputs(outcome="manual_" + outcome, hash=h, why=why, stream=stream or "")
        return 1
    if stream != pc.PASS:
        print(f"WARNING {h}: published WITHOUT hearing a real song (stream {stream}); the EJS check passed")
    with open(CONFIGS, "w", encoding="utf-8") as f:
        f.write(render([cand] + entries))
    print(f"PUBLISHED {h}")
    write_outputs(outcome="manual_published", hash=h, why=why, stream=stream or "")
    return 0


if __name__ == "__main__":
    sys.exit(main())
