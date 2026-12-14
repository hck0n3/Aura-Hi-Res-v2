"""The real check before the autoheal robot publishes a player config (owner 2026-12-14, «AUTORIZO TODO ESTO», point 2).

Three outcomes: PASS, FAIL, INCONCLUSIVE.

 (b) Deterministic, always. The entry's answers (the real player_ias base.js run the way the app runs it, through
     scripts/verify/player_verify.mjs) must equal yt-dlp's EJS solver run on the SAME file, for many inputs. This is the ONLY
     basis for FAIL. When EJS cannot solve the file, or the file does not load, nothing was compared: INCONCLUSIVE.
 (a) Real stream. Real public videos; the entry's answers applied to a real stream URL must get `Range: bytes=0-1023`
     answered 206 with audio bytes. When that fails, a control request with EJS's answers is made; if the control fails too,
     YouTube refused this machine (bot check, PO token, IP), not the entry. The stream check never FAILs on its own: it is
     PASS or INCONCLUSIVE, and the real challenges it fetched are also fed to (b), which is where a wrong answer shows up.

Values are never guessed (AGENTS.md): the client persona is read from the app's own innertube table, the videos are ids this
repository's tests already use, and nothing here writes player_configs.json.
"""
import glob
import hashlib
import json
import os
import random
import re
import string
import subprocess
import tempfile
import urllib.error
import urllib.parse
import urllib.request
import zipfile

import player_extract as px

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
VERIFY = os.path.join(ROOT, "scripts", "verify", "player_verify.mjs")
REFERENCE_PIN = os.path.join(ROOT, "scripts", "verify", "ejs-reference.txt")
CLIENTS_KT = os.path.join(ROOT, "innertube", "src", "main", "kotlin", "com", "music", "innertube", "models", "YouTubeClient.kt")

PASS, FAIL, INCONCLUSIVE = "PASS", "FAIL", "INCONCLUSIVE"

# Long-lived public music videos this repository's tests already use (never invented): dQw4w9WgXcQ in the stats/playback tests,
# yKNxeF4KMsY in ArtistMusicVideosTest, RB-RcX5DS5A in test resources/youtube_music/artist_videos_es.json. Two must play; the
# third is a spare for when one is not served to the runner.
STREAM_VIDEOS = ("dQw4w9WgXcQ", "yKNxeF4KMsY", "RB-RcX5DS5A")
STREAM_PASSES_NEEDED = 2
# The app's own persona that YouTube serves with `signatureCipher` and no PO token (YouTubeClient.TVHTML5_SAMSUNG).
STREAM_CLIENT = "TVHTML5_SAMSUNG"
PLAYER_API = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"

N_ALPHABET = string.ascii_letters + string.digits + "-_"


# ── inputs ───────────────────────────────────────────────────────────────────────────────────────────────────────────────────

def challenge_inputs(player_hash, n_count=24, sig_count=12, extra_n=(), extra_sig=()):
    """Deterministic per player: the same hash always gets the same inputs, so a re-check repeats exactly what was checked."""
    rnd = random.Random("aura-autoheal:" + str(player_hash))
    n = ["".join(rnd.choice(N_ALPHABET) for _ in range(rnd.randint(12, 20))) for _ in range(n_count)]
    sig = ["".join(rnd.choice(N_ALPHABET + "=") for _ in range(rnd.randint(100, 112))) for _ in range(sig_count)]
    return {
        "n": list(dict.fromkeys([*n, *[x for x in extra_n if x]])),
        "sig": list(dict.fromkeys([*sig, *[x for x in extra_sig if x]])),
    }


# ── yt-dlp's EJS (the reference) ─────────────────────────────────────────────────────────────────────────────────────────────

class NoReference(RuntimeError):
    """The pinned yt-dlp reference is not there. Nothing may be judged without it."""


def pinned_wheel_sha256(pin=REFERENCE_PIN):
    with open(pin, encoding="utf-8") as f:
        m = re.search(r"(?m)^yt-dlp-ejs==\S+ --hash=sha256:([0-9a-f]{64})$", f.read())
    if not m:
        raise NoReference("scripts/verify/ejs-reference.txt has no pin line")
    return m.group(1)


def reference_solver(wheel_dir=None, pin=REFERENCE_PIN):
    """(lib, core) paths of the PINNED yt-dlp-ejs wheel in [wheel_dir] (or $EJS_WHEEL_DIR), whose sha256 must be the one in
    scripts/verify/ejs-reference.txt. Raises NoReference otherwise. Never the app's bundled copy: comparing Aura with Aura's own
    solver proves nothing (row 1202, review 2)."""
    wheel_dir = wheel_dir or os.environ.get("EJS_WHEEL_DIR", "").strip()
    if not wheel_dir:
        raise NoReference("EJS_WHEEL_DIR is not set: the pinned yt-dlp reference was not downloaded")
    want = pinned_wheel_sha256(pin)
    for wheel in sorted(glob.glob(os.path.join(wheel_dir, "yt_dlp_ejs-*.whl"))):
        with open(wheel, "rb") as f:
            if hashlib.sha256(f.read()).hexdigest() != want:
                continue
        out = os.path.join(wheel_dir, "x")
        with zipfile.ZipFile(wheel) as z:
            z.extractall(out)
        base = os.path.join(out, "yt_dlp_ejs", "yt", "solver")
        return os.path.join(base, "lib.min.js"), os.path.join(base, "core.min.js")
    raise NoReference("no yt-dlp-ejs wheel with the pinned sha256 in " + wheel_dir)


def ejs_stdin(lib, core, data):
    """The script yt-dlp pipes to node (yt_dlp/extractor/youtube/jsc/_builtin/ejs.py _construct_stdin). Works for EJS 0.8
    (`jsc` is the function, the lib's names are globals) and 0.9+ (`jsc.default`, the lib is reached through `require`)."""
    return (
        lib
        + "\nfunction require(name) { const result = (lib?.lib ?? lib)[name]; if (!result) { throw `Missing library: ${name}`; } return result; }"
        + "\nif (typeof structuredClone !== \"function\") { function structuredClone(x) { return JSON.parse(JSON.stringify(x)); } }"
        + "\nObject.assign(globalThis, lib?.lib ?? lib);\n"
        + core
        + "\nconsole.log(JSON.stringify((typeof jsc === \"function\" ? jsc : jsc.default)("
        + json.dumps(data)
        + ")));\n"
    )


def parse_ejs_output(stdout):
    """{"n": {in: out} | None, "sig": {...} | None}, error | None."""
    try:
        res = json.loads(stdout.strip().splitlines()[-1])
        responses = res["responses"]
    except Exception:  # noqa: BLE001
        return {"n": None, "sig": None}, "EJS gave no readable answer"
    out, errors = {}, []
    for kind, r in zip(("n", "sig"), responses):
        if isinstance(r, dict) and r.get("type") == "result" and isinstance(r.get("data"), dict):
            out[kind] = r["data"]
        else:
            out[kind] = None
            errors.append(f"EJS could not solve {kind}")
    for kind in ("n", "sig"):
        out.setdefault(kind, None)
    return out, ("; ".join(errors) or None)


def node_permission_flags(run=subprocess.run):
    """yt-dlp's node provider: the permission model is `--experimental-permission` before node 23.5 and `--permission` after."""
    try:
        v = tuple(int(x) for x in run(["node", "--version"], capture_output=True, text=True, timeout=30).stdout.strip().lstrip("v").split(".")[:3])
    except Exception:  # noqa: BLE001
        v = (0, 0, 0)
    return ["--permission"] if v >= (23, 5, 0) else ["--experimental-permission", "--no-warnings=ExperimentalWarning"]


def ejs_answers(player_js, inputs, lib_path, core_path, run=subprocess.run):
    with open(lib_path, encoding="utf-8") as f:
        lib = f.read()
    with open(core_path, encoding="utf-8") as f:
        core = f.read()
    data = {"type": "player", "player": player_js, "requests": [
        {"type": "n", "challenges": inputs["n"]},
        {"type": "sig", "challenges": inputs["sig"]},
    ]}
    try:
        # Like yt-dlp: the solver runs under the permission model (no file system, no child processes).
        r = run(["node", *node_permission_flags(run), "-"],
                input=ejs_stdin(lib, core, data), capture_output=True, text=True, timeout=300)
    except Exception as e:  # noqa: BLE001
        return {"n": None, "sig": None}, f"EJS did not run ({type(e).__name__})"
    if r.returncode != 0:
        lines = r.stderr.strip().splitlines() or ["?"]
        why = next((l for l in reversed(lines) if "Error" in l), lines[-1])
        return {"n": None, "sig": None}, "EJS failed on this player: " + why.strip()[:160]
    return parse_ejs_output(r.stdout)


# ── the entry, run as the app runs it ────────────────────────────────────────────────────────────────────────────────────────

def aura_answers(player_js, entry, inputs, run=subprocess.run):
    """(answers, load_error, verdict_line). answers is None when the verifier gave nothing readable."""
    with tempfile.TemporaryDirectory() as tmp:
        jp, cp, ip = (os.path.join(tmp, n) for n in ("player.js", "cand.json", "inputs.json"))
        with open(jp, "w", encoding="utf-8") as f:
            f.write(player_js)
        with open(cp, "w", encoding="utf-8") as f:
            json.dump(entry, f)
        with open(ip, "w", encoding="utf-8") as f:
            json.dump(inputs, f)
        try:
            r = run(["node", VERIFY, jp, cp, ip], capture_output=True, text=True, timeout=300, cwd=os.path.dirname(VERIFY))
        except Exception as e:  # noqa: BLE001
            return None, f"verifier did not run ({type(e).__name__})", ""
    line = (r.stdout.strip().splitlines() or [""])[-1]
    try:
        v = json.loads(line)
    except Exception:  # noqa: BLE001
        return None, "verifier gave no readable answer", line
    return v.get("answers"), v.get("loadError"), line


# ── (b) ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

def compare(aura, load_error, ejs):
    """FAIL only on a real difference: both sides answered and the answers differ (or the entry gave nothing where EJS did)."""
    mismatched, unchecked, compared = [], [], 0
    for kind in ("n", "sig"):
        ref = (ejs or {}).get(kind)
        if ref is None:
            unchecked.append(f"EJS gave no {kind}")
            continue
        if load_error or not aura or aura.get(kind) is None:
            unchecked.append("the player did not load in the verifier" if load_error else f"the verifier gave no {kind}")
            continue
        got = aura[kind]
        bad = [k for k, want in ref.items() if got.get(k) != want]
        compared += len(ref)
        if bad:
            mismatched.append(f"{kind} ({len(bad)} of {len(ref)})")
    if mismatched:
        return FAIL, "differs from yt-dlp EJS on " + ", ".join(mismatched)
    if unchecked:
        return INCONCLUSIVE, "; ".join(dict.fromkeys(unchecked))
    return PASS, f"n and sig equal to yt-dlp EJS on {compared} inputs"


def sts_check(player_js, entry):
    """(verdict, why): the entry's signatureTimestamp must be the one in the same player_ias file (a wrong one makes YouTube
    answer for another player). Not found in the file: nothing to compare."""
    found = px.extract_sts(player_js)
    if found is None:
        return INCONCLUSIVE, "signatureTimestamp not found in the player"
    if entry.get("signatureTimestamp") != found:
        return FAIL, f"signatureTimestamp {entry.get('signatureTimestamp')} is not the player's {found}"
    return PASS, ""


def deterministic_check(player_js, entry, inputs, lib_path, core_path, run=subprocess.run):
    """(verdict, why, aura_answers, ejs_answers)."""
    sts, sts_why = sts_check(player_js, entry)
    if sts == FAIL:
        return FAIL, sts_why, None, None
    ejs, ejs_err = ejs_answers(player_js, inputs, lib_path, core_path, run=run)
    aura, load_error, _ = aura_answers(player_js, entry, inputs, run=run)
    if aura is None and load_error is None:
        load_error = "no answers"
    verdict, why = compare(aura, load_error, ejs)
    if verdict == INCONCLUSIVE and ejs_err:
        why = ejs_err + "; " + why
    if verdict == PASS and sts == INCONCLUSIVE:
        verdict, why = INCONCLUSIVE, sts_why
    return verdict, why, aura, ejs


# ── (a) ──────────────────────────────────────────────────────────────────────────────────────────────────────────────────────

def client_from_kotlin(name=STREAM_CLIENT, path=CLIENTS_KT):
    """The persona exactly as the app declares it (only string literals; a field set from a constant is left out)."""
    with open(path, encoding="utf-8") as f:
        text = f.read()
    m = re.search(r"val " + re.escape(name) + r" = YouTubeClient\((.*?)\n\s*\)\n", text, re.S)
    if not m:
        raise RuntimeError(f"{name} not found in YouTubeClient.kt")
    fields = dict(re.findall(r"(\w+) = \"([^\"]*)\"", m.group(1)))
    for need in ("clientName", "clientVersion", "clientId", "userAgent"):
        if need not in fields:
            raise RuntimeError(f"{name}.{need} is not a literal")
    return fields


def player_request(video_id, sts, client, opener=urllib.request.urlopen):
    ctx = {k: client[k] for k in ("clientName", "clientVersion", "osName", "osVersion", "deviceMake", "deviceModel") if k in client}
    body = {
        "context": {"client": {**ctx, "hl": "en", "gl": "US"}},
        "videoId": video_id,
        "playbackContext": {"contentPlaybackContext": {"signatureTimestamp": sts}},
        "contentCheckOk": True,
        "racyCheckOk": True,
    }
    req = urllib.request.Request(PLAYER_API, data=json.dumps(body).encode(), headers={
        "Content-Type": "application/json",
        "User-Agent": client["userAgent"],
        "X-YouTube-Client-Name": client["clientId"],
        "X-YouTube-Client-Version": client["clientVersion"],
        "Origin": "https://www.youtube.com",
    })
    with opener(req, timeout=30) as r:
        return json.loads(r.read().decode("utf-8", "replace"))


def cipher_audio_format(resp):
    """{url, s, sp, n} of the first audio format that carries a signatureCipher, or None."""
    for f in ((resp or {}).get("streamingData") or {}).get("adaptiveFormats") or []:
        if not str(f.get("mimeType", "")).startswith("audio/") or "signatureCipher" not in f:
            continue
        sc = dict(urllib.parse.parse_qsl(f["signatureCipher"]))
        if not sc.get("url") or not sc.get("s"):
            continue
        q = dict(urllib.parse.parse_qsl(urllib.parse.urlsplit(sc["url"]).query))
        return {"url": sc["url"], "s": sc["s"], "sp": sc.get("sp") or "signature", "n": q.get("n")}
    return None


def stream_challenges(sts, client, videos=STREAM_VIDEOS, request=player_request):
    """([{video, url, s, sp, n}], notes). Only video ids and statuses go to the notes: they end up in a public run log."""
    found, notes = [], []
    for vid in videos:
        try:
            resp = request(vid, sts, client)
        except Exception as e:  # noqa: BLE001
            notes.append(f"{vid}: player request failed ({type(e).__name__})")
            continue
        status = ((resp or {}).get("playabilityStatus") or {}).get("status")
        fmt = cipher_audio_format(resp) if status == "OK" else None
        if fmt is None:
            notes.append(f"{vid}: no ciphered audio (status {status})")
            continue
        found.append({"video": vid, **fmt})
    return found, notes


def build_url(ch, sig_out, n_out):
    parts = urllib.parse.urlsplit(ch["url"])
    qs = urllib.parse.parse_qsl(parts.query, keep_blank_values=True)
    if ch.get("n") is not None:
        qs = [(k, n_out if k == "n" else v) for k, v in qs]
    qs.append((ch["sp"], sig_out))
    return urllib.parse.urlunsplit(parts._replace(query=urllib.parse.urlencode(qs)))


def ranged_get(url, user_agent, opener=urllib.request.urlopen):
    """(status, content_type, first bytes). An HTTP error is a status, not an exception."""
    req = urllib.request.Request(url, headers={"Range": "bytes=0-1023", "User-Agent": user_agent})
    try:
        with opener(req, timeout=30) as r:
            return r.status, r.headers.get("Content-Type", ""), r.read(1024)
    except urllib.error.HTTPError as e:
        return e.code, "", b""
    except Exception:  # noqa: BLE001
        return None, "", b""


def is_audio(status, content_type, head):
    if status != 206 or not head:
        return False
    return str(content_type).startswith("audio/") or head[4:8] == b"ftyp" or head[:4] == b"\x1aE\xdf\xa3"


def _answers_for(answers, ch):
    if not answers:
        return None, None
    sig = (answers.get("sig") or {}).get(ch["s"])
    n = (answers.get("n") or {}).get(ch["n"]) if ch.get("n") is not None else None
    return sig, n


def stream_check(challenges, aura, ejs, user_agent, get=ranged_get, needed=STREAM_PASSES_NEEDED):
    """(PASS | INCONCLUSIVE, why). Never FAIL: a wrong answer is (b)'s to prove, since these challenges are in (b) too."""
    passes, notes = [], []
    for ch in challenges:
        if len(passes) >= needed:
            break
        sig, n = _answers_for(aura, ch)
        if sig is not None and (ch.get("n") is None or n is not None) and is_audio(*get(build_url(ch, sig, n), user_agent)):
            passes.append(ch["video"])
            continue
        esig, en = _answers_for(ejs, ch)
        if esig is not None and (ch.get("n") is None or en is not None) and is_audio(*get(build_url(ch, esig, en), user_agent)):
            notes.append(f"{ch['video']}: entry refused, EJS control played")
        else:
            notes.append(f"{ch['video']}: the control failed too (YouTube refused this machine)")
    if len(passes) >= needed:
        return PASS, f"{len(passes)} real songs answered 206 with audio ({', '.join(passes)})"
    return INCONCLUSIVE, f"{len(passes)} of {needed} songs played" + (": " + "; ".join(notes) if notes else "")


# ── the decision ─────────────────────────────────────────────────────────────────────────────────────────────────────────────

def decide(b_verdict, stream_verdict, allow_inconclusive_stream=False):
    """publish | held | refused. Both checks must pass (owner's point 2); AUTOHEAL_ALLOW_INCONCLUSIVE_STREAM lets the owner
    accept (b) alone if runners can never get a 206. Nothing but (b) refuses."""
    if b_verdict == FAIL:
        return "refused"
    if b_verdict != PASS:
        return "held"
    if stream_verdict == PASS or allow_inconclusive_stream:
        return "publish"
    return "held"


def full_check(h, player_js, entry, lib_path, core_path, allow_inconclusive_stream=False, client=None,
               challenges_fn=stream_challenges, run=subprocess.run, get=ranged_get):
    """(decision, b_verdict, b_why, stream_verdict, stream_why)."""
    sts = entry.get("signatureTimestamp")
    try:
        client = client or client_from_kotlin()
        challenges, notes = challenges_fn(sts, client)
    except Exception as e:  # noqa: BLE001
        client, challenges, notes = client or {}, [], [f"no stream client ({e})"]
    inputs = challenge_inputs(h, extra_n=[c.get("n") for c in challenges], extra_sig=[c["s"] for c in challenges])
    b, b_why, aura, ejs = deterministic_check(player_js, entry, inputs, lib_path, core_path, run=run)
    if b != PASS:
        return decide(b, None, allow_inconclusive_stream), b, b_why, INCONCLUSIVE, "not run: (b) did not pass"
    if challenges:
        s, s_why = stream_check(challenges, aura, ejs, client.get("userAgent", ""), get=get)
    else:
        s, s_why = INCONCLUSIVE, "no real stream to try"
    if notes:
        s_why += " [" + "; ".join(notes) + "]"
    return decide(b, s, allow_inconclusive_stream), b, b_why, s, s_why
