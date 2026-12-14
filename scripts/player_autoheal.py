"""The autoheal robot (owner 2026-12-14, «AUTORIZO TODO ESTO», point 1): publish only on a real PASS, re-check what is live,
take back ONLY its own entries when they fail, sign the file when the key exists, and tell the owner on Telegram.

Called by .github/workflows/player-autoheal.yml (the kill switch AUTOHEAL_ENABLED is checked there, before anything runs).

  run                         look at YouTube's live player; re-check its live entry, or try to publish one
  postcheck --sha S --hash H  re-check the entry as served at commit S (by SHA, never the cached raw/main URL)
  sign                        sign player_configs.json into player_configs.json.sig (or drop a stale .sig)
  notify --outcome O ...      the Spanish Telegram message for O

Only (b) of scripts/player_check.py can remove an entry, and only an entry the robot itself published: found by the commit that
introduced its exact line, which must be the bot's and carry the `Autoheal-Published: <hash>` trailer. Hand-made entries are
never touched. INCONCLUSIVE never removes anything. Removal is a commit that drops that one entry (not `git revert`).
"""
import argparse
import base64
import datetime
import hashlib
import json
import os
import re
import subprocess
import sys
import tempfile
import time
import urllib.request

import player_check as pc
import player_publish as pp
import player_watch as pw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
CONFIGS = os.path.join(ROOT, "player_configs.json")
SIGNATURE = CONFIGS + ".sig"
BOT_EMAIL = "41898282+github-actions[bot]@users.noreply.github.com"
PUBLISH_TRAILER = "Autoheal-Published"
REMOVE_TRAILER = "Autoheal-Removed"

# Outcomes the owner hears about every time (one-off events); the others once per player hash (or per day), not every run.
ALWAYS = {"published", "removed", "reverted", "takeback_failed", "postcheck_inconclusive",
          "manual_published", "manual_refused", "manual_held", "manual_already"}
SILENT = {"ok", "covered"}


# ── which entries are the robot's ────────────────────────────────────────────────────────────────────────────────────────────

def entry_line(entry):
    """The entry exactly as player_publish.render writes it on its own line."""
    return json.dumps(entry, ensure_ascii=False, separators=(",", ":"))


def git(args, cwd=ROOT):
    return subprocess.run(["git", *args], cwd=cwd, capture_output=True, text=True, check=True).stdout


def introducing_commit(entry, git_fn=git):
    """(sha, author_email, message) of the newest commit that changed how often this exact line occurs: since the line is in
    the file now, that commit added it. None when history does not have it."""
    out = git_fn(["log", "-S" + entry_line(entry), "--format=%H%x1f%ae%x1f%B%x1e", "--", "player_configs.json"])
    for rec in out.split("\x1e"):
        parts = rec.strip("\n").split("\x1f")
        if len(parts) == 3 and parts[0]:
            return parts[0], parts[1], parts[2]
    return None


def is_robot_entry(entry, git_fn=git):
    c = introducing_commit(entry, git_fn)
    if not c:
        return False
    _, email, message = c
    return email == BOT_EMAIL and f"{PUBLISH_TRAILER}: {entry.get('hash')}" in [l.strip() for l in message.splitlines()]


def without_entry(entries, entry):
    """The list minus exactly ONE element: [entry] itself (by identity), else the first element equal to it. Never every
    entry that shares its hash: a hand-made entry for the same player must survive."""
    idx = next((i for i, e in enumerate(entries) if e is entry), None)
    if idx is None:
        idx = next((i for i, e in enumerate(entries) if e == entry), None)
    if idx is None:
        raise ValueError("entry not in the file")
    return entries[:idx] + entries[idx + 1:]


def cache_busted(url):
    """The same player file, past any cache between the runner and YouTube (for the confirming download)."""
    return url + ("&" if "?" in url else "?") + f"aura_cb={int(time.time())}"


def publish_commit_message(h, why):
    return f"autoheal: publish player config {h}\n\nVerified by the autoheal robot: {why}\n\n{PUBLISH_TRAILER}: {h}\n"


def remove_commit_message(h, why):
    return f"autoheal: remove player config {h}\n\nThe robot's own entry failed the deterministic check: {why}\n\n{REMOVE_TRAILER}: {h}\n"


# ── signing (the app checks player_configs.json.sig: ECDSA P-256, SHA-256, base64 DER over the exact file bytes) ───────────

def sign_file(json_path, key_pem, sig_path, run=subprocess.run):
    """Writes `<sha256 hex of the json bytes> <base64 DER signature>` on one line, no trailing newline: the hash lets the app
    tell a stale pair (CDN skew, a hand edit) from a forgery. The key only ever lives in a 0600 temp file."""
    with tempfile.TemporaryDirectory() as tmp:
        kp, dp = os.path.join(tmp, "key.pem"), os.path.join(tmp, "sig.der")
        fd = os.open(kp, os.O_WRONLY | os.O_CREAT | os.O_TRUNC, 0o600)
        with os.fdopen(fd, "w") as f:
            f.write(key_pem if key_pem.endswith("\n") else key_pem + "\n")
        run(["openssl", "dgst", "-sha256", "-sign", kp, "-out", dp, json_path], check=True, capture_output=True)
        with open(dp, "rb") as f:
            der = f.read()
    with open(json_path, "rb") as f:
        digest = hashlib.sha256(f.read()).hexdigest()
    with open(sig_path, "w", encoding="ascii", newline="") as f:
        f.write(digest + " " + base64.b64encode(der).decode("ascii"))


def sign_or_drop(json_path=CONFIGS, sig_path=SIGNATURE, key_pem=None, run=subprocess.run):
    """signed | dropped | unsigned. Without the key a stale .sig would no longer match the new file, so it is removed (the
    app is in transition mode and accepts an unsigned file; it must not get a signature that does not match)."""
    key_pem = key_pem if key_pem is not None else os.environ.get("PLAYER_CONFIG_SIGNING_KEY", "")
    if key_pem.strip():
        sign_file(json_path, key_pem, sig_path, run=run)
        return "signed"
    if os.path.exists(sig_path):
        os.remove(sig_path)
        return "dropped"
    return "unsigned"


# ── Telegram ─────────────────────────────────────────────────────────────────────────────────────────────────────────────────

def message(outcome, h, why, run_url, stream=""):
    h = h or "?"
    heard = stream in ("", "PASS")
    texts = {
        "published": (f"Aura autoheal: publicado el reproductor {h}. Coincide con yt-dlp y sonaron canciones reales. Los usuarios se auto-reparan sin actualizar."
                      if heard else
                      f"Aura autoheal: publicado el reproductor {h} SIN oír una canción real: coincide con yt-dlp, pero YouTube no dejó probar el sonido "
                      f"(comprobación {stream}). Se publicó porque la variable AUTOHEAL_ALLOW_INCONCLUSIVE_STREAM está activada."),
        "manual_published": (f"Aura Publicar: publicado {h} a mano. Coincide con yt-dlp y sonaron canciones reales."
                             if heard else
                             f"Aura Publicar: publicado {h} a mano. ATENCIÓN: coincide con yt-dlp, pero NO se pudo oír una canción real (comprobación {stream})."),
        "manual_refused": f"Aura Publicar: NO publicado {h}. La configuración no coincide con yt-dlp (o no se pudo construir): sería incorrecta.",
        "manual_held": f"Aura Publicar: NO publicado {h}. No se pudo comparar con yt-dlp, así que no se puede demostrar que funciona.",
        "manual_already": f"Aura Publicar: {h} ya estaba en player_configs.json. Nada que hacer.",
        "takeback_failed": f"⚠️ Aura autoheal: la entrada {h} que publicó el robot FALLA y NO se pudo retirar. Retírala a mano de player_configs.json en main.",
        "postcheck_inconclusive": f"Aura autoheal: publicado {h}, pero la comprobación posterior (archivo en vivo) no fue concluyente. No se ha deshecho nada.",
        "held": f"Aura autoheal: NO publicado {h}. No se pudo demostrar que funciona (no es un fallo probado).",
        "refused": f"Aura autoheal: NO publicado {h}. La configuración no coincide con yt-dlp: sería incorrecta.",
        "removed": f"Aura autoheal: retirada la entrada {h} que había publicado el robot: ya no coincide con yt-dlp.",
        "reverted": f"Aura autoheal: deshecha la publicación de {h}: el archivo en vivo no pasó la comprobación.",
        "manual_fail": f"Aura autoheal: la entrada {h} (hecha a mano) ya no coincide con yt-dlp. El robot no toca entradas manuales: revísala.",
        "recheck_inconclusive": f"Aura autoheal: no se pudo comprobar la entrada en vivo de {h}. No se toca nada.",
        "error": "Aura autoheal: no se pudo completar la ejecución (YouTube o GitHub no respondieron). Se reintenta en la próxima.",
        "disabled": "Aura autoheal está APAGADO (variable AUTOHEAL_ENABLED). No se publica ni se retira nada.",
    }
    text = texts.get(outcome, f"Aura autoheal: {outcome} {h}.")
    if why:
        text += f"\nMotivo: {why[:600]}"
    if run_url:
        text += f"\n{run_url}"
    return text


def dedupe_key(outcome, h, today=None):
    """'' = always notify; otherwise the cache key that makes it once per hash (or per day without one)."""
    if outcome in ALWAYS or outcome in SILENT:
        return ""
    today = today or datetime.datetime.now(datetime.timezone.utc).strftime("%Y-%m-%d")
    return f"autoheal-note-{outcome}-{h or today}"


def telegram(text, token, chat, opener=urllib.request.urlopen):
    token, chat = (token or "").strip(), (chat or "").strip()
    if not token or not chat:
        print("No Telegram secrets; skip notify")
        return False
    body = json.dumps({"chat_id": chat, "text": text}).encode()
    req = urllib.request.Request(f"https://api.telegram.org/bot{token}/sendMessage", data=body,
                                 headers={"Content-Type": "application/json"})
    try:
        with opener(req, timeout=30) as r:
            print(f"Telegram answered {r.status}")
            return r.status == 200
    except Exception as e:  # noqa: BLE001
        print(f"Telegram failed ({type(e).__name__})")
        return False


# ── the run ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────

def write_outputs(**values):
    path = os.environ.get("GITHUB_OUTPUT")
    lines = "".join(f"{k}={str(v).replace(chr(10), ' ')}\n" for k, v in values.items())
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(lines)
    print(lines, end="")


def confirmed_fail(h, entry, refetch, lib_path, core_path, check):
    """(True, why) only when a SECOND check, on a freshly downloaded (cache-busted) player file, also FAILs."""
    try:
        js2 = refetch()
    except Exception as e:  # noqa: BLE001
        return False, f"the confirming download failed ({type(e).__name__})"
    verdict, why, _, _ = check(js2, entry, pc.challenge_inputs(h), lib_path, core_path)
    return verdict == pc.FAIL, why


def recheck(h, js, entry, lib_path, core_path, is_robot=is_robot_entry, check=pc.deterministic_check, refetch=None):
    """(outcome, why) for the live entry of the live player: ok | removed (caller rewrites the file) | manual_fail |
    recheck_inconclusive. Only (b), and a removal needs two FAILs on two downloads: a flaky network never takes an entry back."""
    verdict, why, _, _ = check(js, entry, pc.challenge_inputs(h), lib_path, core_path)
    if verdict == pc.PASS:
        return "ok", why
    if verdict == pc.INCONCLUSIVE:
        return "recheck_inconclusive", why
    if not is_robot(entry):
        return "manual_fail", why
    if refetch is None:
        return "recheck_inconclusive", "failed once; no confirming download: " + why
    confirmed, why2 = confirmed_fail(h, entry, refetch, lib_path, core_path, check)
    if not confirmed:
        return "recheck_inconclusive", f"failed once ({why}) but the confirming check did not: {why2}"
    return "removed", why


def run(configs=CONFIGS, player_dir=None, find=pw.find_current_player, fetch=pw.fetch, solver=pc.reference_solver,
        attempt=pp.attempt, recheck_fn=recheck, kotlin_known=None):
    """(outcome, hash, why, stream). May rewrite [configs]; never commits."""
    try:
        h, url = find()
    except Exception as e:  # noqa: BLE001
        return "error", "", f"could not read the player hash ({type(e).__name__})", ""
    if not h or not re.fullmatch(r"[0-9a-f]{8}", h):
        return "error", "", "could not read the player hash", ""
    with open(configs, encoding="utf-8") as f:
        entries = json.load(f)
    live = next((e for e in entries if e.get("hash") == h), None)
    if kotlin_known is None:
        with open(pw.KT, encoding="utf-8") as f:
            kotlin_known = pw.hashes_in_kotlin(f.read())
    if live is None and h in kotlin_known:
        return "covered", h, "known to the app's built-in table", ""
    try:
        js = fetch(url)
    except Exception as e:  # noqa: BLE001
        return "error", h, f"could not download the player ({type(e).__name__})", ""
    if player_dir:
        with open(os.path.join(player_dir, f"player-{h}.js"), "w", encoding="utf-8") as f:
            f.write(js)
    try:
        lib_path, core_path = solver()
    except Exception as e:  # noqa: BLE001
        return "error", h, f"the pinned yt-dlp reference is not available ({type(e).__name__})", ""
    if live is not None:
        outcome, why = recheck_fn(h, js, live, lib_path, core_path, refetch=lambda: fetch(cache_busted(url)))
        if outcome == "removed":
            with open(configs, "w", encoding="utf-8") as f:
                f.write(pp.render(without_entry(entries, live)))
        return outcome, h, why, ""
    outcome, why, cand, stream = attempt(h, js, entries, lib_path, core_path, pp.allow_inconclusive_stream())
    if outcome == "publish":
        with open(configs, "w", encoding="utf-8") as f:
            f.write(pp.render([cand] + entries))
        return "published", h, why, stream or ""
    return outcome, h, why, stream or ""


def raw_at_sha(repo, sha, opener=urllib.request.urlopen, tries=6, wait=10):
    """The file as served for that exact commit. By SHA, so no CDN copy of an older main can answer (incident bf1dd835)."""
    url = f"https://raw.githubusercontent.com/{repo}/{sha}/player_configs.json"
    for i in range(tries):
        try:
            with opener(urllib.request.Request(url, headers={"User-Agent": "aura-autoheal"}), timeout=30) as r:
                return r.read().decode("utf-8")
        except Exception:  # noqa: BLE001
            if i + 1 < tries:
                time.sleep(wait)
    return None


def postcheck(h, js, repo, sha, configs=CONFIGS, solver=pc.reference_solver, fetch_raw=raw_at_sha,
              check=pc.deterministic_check, is_robot=is_robot_entry, refetch=None):
    """(outcome, why): published (kept) | reverted (file rewritten) | postcheck_inconclusive."""
    text = fetch_raw(repo, sha)
    if text is None:
        return "postcheck_inconclusive", "the published file could not be read back by SHA"
    try:
        served = next((e for e in json.loads(text) if e.get("hash") == h), None)
    except Exception:  # noqa: BLE001
        return "postcheck_inconclusive", "the published file is not readable JSON"
    if served is None:
        return "postcheck_inconclusive", "the published file has no entry for this player"
    try:
        lib_path, core_path = solver()
    except Exception as e:  # noqa: BLE001
        return "postcheck_inconclusive", f"the pinned yt-dlp reference is not available ({type(e).__name__})"
    verdict, why, _, _ = check(js, served, pc.challenge_inputs(h), lib_path, core_path)
    if verdict == pc.PASS:
        return "published", why
    if verdict == pc.INCONCLUSIVE:
        return "postcheck_inconclusive", why
    if not is_robot(served):
        return "postcheck_inconclusive", "failed, but the live entry is not the robot's: " + why
    if refetch is None:
        return "postcheck_inconclusive", "failed once; no confirming download: " + why
    confirmed, why2 = confirmed_fail(h, served, refetch, lib_path, core_path, check)
    if not confirmed:
        return "postcheck_inconclusive", f"failed once ({why}) but the confirming check did not: {why2}"
    with open(configs, encoding="utf-8") as f:
        entries = json.load(f)
    with open(configs, "w", encoding="utf-8") as f:
        f.write(pp.render(without_entry(entries, served)))
    return "reverted", why


def main(argv=None):
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    r = sub.add_parser("run")
    r.add_argument("--player-dir", default=os.environ.get("RUNNER_TEMP") or tempfile.gettempdir())
    p = sub.add_parser("postcheck")
    p.add_argument("--sha", required=True)
    p.add_argument("--hash", required=True)
    p.add_argument("--player", required=True)
    sub.add_parser("sign")
    n = sub.add_parser("notify")
    n.add_argument("--outcome", required=True)
    n.add_argument("--hash", default="")
    n.add_argument("--why", default="")
    n.add_argument("--stream", default="")
    k = sub.add_parser("dedupe-key")
    k.add_argument("--outcome", required=True)
    k.add_argument("--hash", default="")
    a = ap.parse_args(argv)

    if a.cmd == "run":
        outcome, h, why, stream = run(player_dir=a.player_dir)
        print(f"{outcome.upper()} {h}: {why}")
        player = os.path.join(a.player_dir, f"player-{h}.js") if h else ""
        write_outputs(outcome=outcome, hash=h, why=why, stream=stream, player=player,
                      commit_message_file=_commit_message(outcome, h, why))
        return 0
    if a.cmd == "postcheck":
        with open(a.player, encoding="utf-8") as f:
            js = f.read()
        url = pw.APP_PLAYER_JS_URL.format(hash=a.hash)
        outcome, why = postcheck(a.hash, js, os.environ["GITHUB_REPOSITORY"], a.sha,
                                 refetch=lambda: pw.fetch(cache_busted(url)))
        print(f"{outcome.upper()} {a.hash}: {why}")
        write_outputs(outcome=outcome, why=why, commit_message_file=_commit_message(outcome, a.hash, why))
        return 0
    if a.cmd == "sign":
        print(sign_or_drop())
        return 0
    if a.cmd == "notify":
        text = message(a.outcome, a.hash, a.why, os.environ.get("RUN_URL", ""), a.stream)
        telegram(text, os.environ.get("TELEGRAM_TOKEN"), os.environ.get("TELEGRAM_CHAT"))
        return 0
    if a.cmd == "dedupe-key":
        write_outputs(key=dedupe_key(a.outcome, a.hash), silent="true" if a.outcome in SILENT else "false")
        return 0
    return 2


def _commit_message(outcome, h, why):
    """Path of the commit message for outcomes that change the file, '' otherwise."""
    if outcome == "published":
        msg = publish_commit_message(h, why)
    elif outcome in ("removed", "reverted"):
        msg = remove_commit_message(h, why)
    else:
        return ""
    fd, path = tempfile.mkstemp(prefix="autoheal-msg-", suffix=".txt", dir=os.environ.get("RUNNER_TEMP"))
    with os.fdopen(fd, "w", encoding="utf-8") as f:
        f.write(msg)
    return path


if __name__ == "__main__":
    sys.exit(main())
