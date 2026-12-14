"""The EJS update robot (owner 2026-12-14, «AUTORIZO TODO ESTO», point 5).

Once a day: is there a yt-dlp-ejs newer than the one bundled in the app (app/src/main/assets/solver/EJS_VERSION)? If so it
downloads it (PyPI wheel, checked against PyPI's sha256), re-applies the «AURA PATCH» to the core, runs the check of
scripts/player_check.py with it against YouTube's live player, and leaves the files in the working tree for the workflow to
commit on a `claude/ejs-bump-<version>` branch. It never touches main and opens no pull request; the owner gets a Telegram
message that a branch is ready for a private beta.

It stops (and says why) when the bundled version cannot be read, when the bundled core carries changes the robot cannot
reproduce from upstream, when the patch does not apply cleanly to the new core, or when the new solver does not PASS the check
(FAIL, and also INCONCLUSIVE: a branch is only "ready" when the new solver was really compared and agreed).

  check            decide and, when ready, write the new files       (outputs: status, version, why, warnings)
  notify ...       the Spanish Telegram message
"""
import argparse
import hashlib
import io
import json
import os
import re
import subprocess
import sys
import tempfile
import urllib.request
import zipfile

import player_autoheal as ah
import player_check as pc
import player_extract as px
import player_watch as pw

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
SOLVER = os.path.join(ROOT, "app", "src", "main", "assets", "solver")
VERSION_FILE = os.path.join(SOLVER, "EJS_VERSION")
REFERENCE = os.path.join(ROOT, "scripts", "verify", "ejs-reference.txt")
# The sha256 of the UPSTREAM core.min.js the bundled yt.solver.core.js was made from (before the AURA PATCH), so a test can tell
# that the bundled file is «that upstream + the known patch» without trusting the bundled file itself (row 1202, review 1).
BUNDLED_PIN = os.path.join(ROOT, "scripts", "verify", "ejs-bundled.json")
PYPI = "https://pypi.org/pypi/yt-dlp-ejs/json"
BRANCH = "claude/ejs-bump-{version}"

# The patch exactly as it is in the bundled core (row 476): one header line, one assignment turned into a local declaration.
PATCH_HEADER = (" * AURA PATCH: the prelude declares `location` as a local var instead of assigning the global one "
                "(a WebView would navigate away).")
PATCH_FROM = "globalThis.location = new URL("
PATCH_TO = "var location = new URL("
HEADER_START = "/*!\n"


class PatchError(Exception):
    pass


def parse_version(text):
    m = re.fullmatch(r"\s*v?(\d+)\.(\d+)\.(\d+)\s*", text or "")
    return tuple(int(x) for x in m.groups()) if m else None


def bundled_version(solver=SOLVER):
    """The version file; without it, a version written in the core's own header comment; else None (never guessed)."""
    path = os.path.join(solver, "EJS_VERSION")
    if os.path.exists(path):
        with open(path, encoding="utf-8") as f:
            text = f.read().strip()
        return text if parse_version(text) else None
    with open(os.path.join(solver, "yt.solver.core.js"), encoding="utf-8") as f:
        core = f.read(4096)
    header = core[: core.find("*/")] if core.startswith("/*") and "*/" in core else ""
    m = re.search(r"\b(?:ejs|EJS)\D{0,12}(\d+\.\d+\.\d+)\b", header)
    return m.group(1) if m else None


def apply_aura_patch(upstream_core):
    if not upstream_core.startswith(HEADER_START):
        raise PatchError("the new core does not start with its /*! licence header")
    count = upstream_core.count(PATCH_FROM)
    if count != 1:
        raise PatchError(f"`{PATCH_FROM}` appears {count} times in the new core (expected exactly 1)")
    if "AURA PATCH" in upstream_core:
        raise PatchError("the new core already mentions AURA PATCH")
    body = upstream_core[len(HEADER_START):].replace(PATCH_FROM, PATCH_TO)
    return HEADER_START + PATCH_HEADER + "\n" + body


def wheel_files(wheel_bytes):
    with zipfile.ZipFile(io.BytesIO(wheel_bytes)) as z:
        lib = z.read("yt_dlp_ejs/yt/solver/lib.min.js").decode("utf-8")
        core = z.read("yt_dlp_ejs/yt/solver/core.min.js").decode("utf-8")
    return lib, core


def http_get(url, timeout=60):
    with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "aura-ejs-watch"}), timeout=timeout) as r:
        return r.read()


def release(version=None, get=http_get):
    """(version, wheel_url, sha256) of the latest release, or of [version]."""
    url = PYPI if version is None else f"https://pypi.org/pypi/yt-dlp-ejs/{version}/json"
    data = json.loads(get(url))
    v = data["info"]["version"]
    wheel = next(u for u in data["urls"] if u["filename"].endswith(".whl"))
    return v, wheel["url"], wheel["digests"]["sha256"]


def download_wheel(url, sha256, get=http_get):
    data = get(url, timeout=120)
    if hashlib.sha256(data).hexdigest() != sha256:
        raise RuntimeError("the wheel does not match PyPI's sha256")
    return data


def reference_line(version, sha256):
    return f"yt-dlp-ejs=={version} --hash=sha256:{sha256}"


def bump_reference(text, version, sha256):
    out, n = re.subn(r"(?m)^yt-dlp-ejs==\S+ --hash=sha256:[0-9a-f]{64}$", reference_line(version, sha256), text)
    if n != 1:
        raise RuntimeError("scripts/verify/ejs-reference.txt has no single pin line")
    return out


def page_warnings(new_core, solver=SOLVER):
    """What the robot cannot adapt by copying files, said in the alert so the beta is not built blind."""
    with open(os.path.join(solver, "yt.solver.page.html"), encoding="utf-8") as f:
        page = f.read()
    warnings = []
    if "Dynamic require of" in new_core and "function require" not in page:
        warnings.append("the new core loads its libraries with require(): yt.solver.page.html must define require")
    if "jsc.default" not in page and "{default:()=>" in new_core:
        warnings.append("the new core exports jsc.default: yt.solver.page.html calls jsc(...)")
    warnings.append("EjsNTransformSolver PRE_PREFIX names the solver version of the preprocessed-player cache")
    return warnings


def verify_new(lib_path, core_path, ref_lib, ref_core, configs=pw.CONFIGS, find=pw.find_current_player, fetch=pw.fetch,
               run=subprocess.run, challenges_fn=pc.stream_challenges, get=pc.ranged_get):
    """(verdict, why) for the NEW upstream solver (unpatched: the patch only matters inside a WebView) on the live player.
    FAIL when it cannot solve it, or when it disagrees with the live entry or with the pinned reference."""
    h, url = find()
    js = fetch(url)
    try:
        client = pc.client_from_kotlin()
        challenges, notes = challenges_fn(px.extract_sts(js), client)
    except Exception as e:  # noqa: BLE001
        client, challenges, notes = {}, [], [f"no stream client ({e})"]
    inputs = pc.challenge_inputs(h, extra_n=[c.get("n") for c in challenges], extra_sig=[c["s"] for c in challenges])
    new, new_err = pc.ejs_answers(js, inputs, lib_path, core_path, run=run)
    if new_err or not new.get("n") or not new.get("sig"):
        return pc.FAIL, f"the new solver does not solve the live player {h}: {new_err}"
    with open(configs, encoding="utf-8") as f:
        live = next((e for e in json.load(f) if e.get("hash") == h), None)
    checks, verdicts = [], []
    if live is not None:
        aura, load_error, _ = pc.aura_answers(js, live, inputs, run=run)
        verdict, why = pc.compare(aura, load_error, new)
        if verdict == pc.FAIL:
            return pc.FAIL, f"the new solver disagrees with the live entry {h}: {why}"
        checks.append(f"live entry {h}: {verdict}")
        verdicts.append(verdict)
    ref, _ = pc.ejs_answers(js, inputs, ref_lib, ref_core, run=run)
    verdict, why = pc.compare(new, None, ref)
    if verdict == pc.FAIL:
        return pc.FAIL, f"the new solver disagrees with the pinned one on {h}: {why}"
    checks.append(f"pinned solver: {verdict}")
    verdicts.append(verdict)
    stream, stream_why = pc.stream_check(challenges, new, ref, client.get("userAgent", ""), get=get) if challenges else (
        pc.INCONCLUSIVE, "no real stream to try")
    checks.append(f"stream: {stream} ({stream_why}{'; ' + '; '.join(notes) if notes else ''})")
    # Solving alone proves nothing: at least one real comparison must have agreed.
    final = pc.PASS if pc.PASS in verdicts else pc.INCONCLUSIVE
    return final, f"solves {h}; " + "; ".join(checks)


def bundled_pin(version, upstream_core):
    return json.dumps({"version": version, "upstream_core_sha256": hashlib.sha256(upstream_core.encode("utf-8")).hexdigest()},
                      indent=2) + "\n"


def remote_branch_exists(branch, git_fn=ah.git):
    return bool(git_fn(["ls-remote", "--heads", "origin", branch]).strip())


def check(solver=SOLVER, reference=REFERENCE, pin=BUNDLED_PIN, get=http_get, verify=verify_new, branch_exists=remote_branch_exists,
          ref_solver=pc.reference_solver):
    """(status, version, why, warnings). status: up_to_date | branch_exists | ready (files written) | unknown_version |
    patch_failed | verify_failed | verify_inconclusive. Files are written only for «ready», which needs a check PASS."""
    current = bundled_version(solver)
    if current is None:
        return "unknown_version", "", "the app's EJS version is not recorded (app/src/main/assets/solver/EJS_VERSION)", []
    latest, url, sha = release(get=get)
    if parse_version(latest) is None or parse_version(latest) <= parse_version(current):
        return "up_to_date", current, f"bundled {current}, latest {latest}", []
    if branch_exists(BRANCH.format(version=latest)):
        return "branch_exists", latest, "the branch is already there", []
    # The bundled core must be exactly «upstream of its version + the known patch»; anything else would be lost by a copy.
    _, cur_url, cur_sha = release(current, get=get)
    _, cur_core = wheel_files(download_wheel(cur_url, cur_sha, get=get))
    with open(os.path.join(solver, "yt.solver.core.js"), encoding="utf-8") as f:
        bundled_core = f.read()
    try:
        if apply_aura_patch(cur_core) != bundled_core:
            return "patch_failed", latest, f"the bundled core {current} has changes besides the known AURA PATCH", []
        lib, core = wheel_files(download_wheel(url, sha, get=get))
        patched = apply_aura_patch(core)
    except PatchError as e:
        return "patch_failed", latest, str(e), []
    with tempfile.TemporaryDirectory() as tmp:
        lp, cp = os.path.join(tmp, "lib.js"), os.path.join(tmp, "core.js")
        with open(lp, "w", encoding="utf-8") as f:
            f.write(lib)
        with open(cp, "w", encoding="utf-8") as f:
            f.write(core)
        ref_lib, ref_core = ref_solver()
        try:
            verdict, why = verify(lp, cp, ref_lib, ref_core)
        except Exception as e:  # noqa: BLE001
            verdict, why = pc.INCONCLUSIVE, f"could not run the check ({type(e).__name__})"
    if verdict == pc.FAIL:
        return "verify_failed", latest, why, []
    if verdict != pc.PASS:
        return "verify_inconclusive", latest, why, []
    warnings = page_warnings(core, solver)
    with open(os.path.join(solver, "yt.solver.lib.js"), "w", encoding="utf-8", newline="") as f:
        f.write(lib)
    with open(os.path.join(solver, "yt.solver.core.js"), "w", encoding="utf-8", newline="") as f:
        f.write(patched)
    with open(os.path.join(solver, "EJS_VERSION"), "w", encoding="utf-8", newline="") as f:
        f.write(latest)
    with open(reference, encoding="utf-8") as f:
        ref_text = f.read()
    with open(reference, "w", encoding="utf-8", newline="") as f:
        f.write(bump_reference(ref_text, latest, sha))
    with open(pin, "w", encoding="utf-8", newline="") as f:
        f.write(bundled_pin(latest, core))
    return "ready", latest, f"bundled {current} → {latest}; check {verdict}: {why}", warnings


def message(status, version, why, branch, run_url, warnings=""):
    texts = {
        "ready": f"Aura EJS: hay versión nueva {version} de yt-dlp EJS. Rama lista para una beta privada: {branch}. Nada llega a los usuarios hasta que se publique la beta.",
        "patch_failed": f"Aura EJS: hay versión nueva {version}, pero el parche de Aura no se puede volver a aplicar limpio. Hace falta revisarlo a mano; no se ha preparado nada.",
        "verify_failed": f"Aura EJS: hay versión nueva {version}, pero NO pasa la comprobación con el reproductor actual. No se ha preparado nada.",
        "verify_inconclusive": f"Aura EJS: hay versión nueva {version}, pero no se pudo comprobar de verdad con el reproductor actual. No se ha preparado nada; se reintenta mañana.",
        "unknown_version": "Aura EJS: no se sabe qué versión de EJS lleva la app (falta app/src/main/assets/solver/EJS_VERSION). No se ha hecho nada.",
        "error": "Aura EJS: la comprobación diaria no pudo completarse. Se reintenta mañana.",
    }
    text = texts.get(status, f"Aura EJS: {status} {version}.")
    if why:
        text += f"\nMotivo: {why[:600]}"
    if warnings:
        text += f"\nRevisar antes de la beta: {warnings[:600]}"
    return text + (f"\n{run_url}" if run_url else "")


def main(argv=None):
    ap = argparse.ArgumentParser()
    sub = ap.add_subparsers(dest="cmd", required=True)
    sub.add_parser("check")
    n = sub.add_parser("notify")
    n.add_argument("--status", required=True)
    n.add_argument("--version", default="")
    n.add_argument("--why", default="")
    n.add_argument("--warnings", default="")
    a = ap.parse_args(argv)
    if a.cmd == "check":
        try:
            status, version, why, warnings = check()
        except Exception as e:  # noqa: BLE001
            status, version, why, warnings = "error", "", f"{type(e).__name__}", []
        print(f"{status.upper()} {version}: {why}")
        ah.write_outputs(status=status, version=version, why=why, warnings="; ".join(warnings),
                         branch=BRANCH.format(version=version) if version else "")
        return 0
    if a.cmd == "notify":
        text = message(a.status, a.version, a.why, BRANCH.format(version=a.version), os.environ.get("RUN_URL", ""), a.warnings)
        ah.telegram(text, os.environ.get("TELEGRAM_TOKEN"), os.environ.get("TELEGRAM_CHAT"))
        return 0
    return 2


if __name__ == "__main__":
    sys.exit(main())
