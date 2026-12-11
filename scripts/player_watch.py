"""Watches YouTube's player and says whether the app already knows how to decipher it.

Stage 2 of the semi-automatic repair (owner 2026-10-30): when YouTube rotates its player, the owner is told at once —with the new
player already downloaded— instead of finding out from a user complaint. Writing player_configs.json is NOT done here: the
autoheal / publish workflows call the verifier first (AGENTS.md: never publish guessed values).

Output (GitHub Actions): `hash`, `covered` (true/false), `url` in $GITHUB_OUTPUT; the player file is saved as player-<hash>.js when
the hash is new to the app.
"""
import json
import os
import re
import sys
import urllib.request

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
KT = os.path.join(ROOT, "app", "src", "main", "kotlin", "com", "music", "echo", "utils", "cipher", "FunctionNameExtractor.kt")
CONFIGS = os.path.join(ROOT, "player_configs.json")
HASH_IN_URL = re.compile(r"/player/([a-f0-9]{8})/")
# Same template as PlayerJsFetcher.PLAYER_JS_URL_TEMPLATE — player_es6 ≠ player_ias for the same hash.
APP_PLAYER_JS_URL = "https://www.youtube.com/s/player/{hash}/player_ias.vflset/en_GB/base.js"
# GitHub runners get a shell page from music.youtube.com with a bare "Mozilla/5.0"; a full Chrome UA returns jsUrl.
USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) "
    "Chrome/131.0.0.0 Safari/537.36"
)


def player_url_from_html(html):
    m = re.search(r'jsUrl["\']\s*:\s*["\']([^"\']+/player/[a-f0-9]{8}/[^"\']+)["\']', html)
    if not m:
        return None
    url = m.group(1)
    return "https://music.youtube.com" + url if url.startswith("/") else url


def player_url_from_iframe_api(text):
    """iframe_api embeds /s/player/HASH/… even when music.youtube.com is a consent shell."""
    normalized = text.replace("\\/", "/")
    m = HASH_IN_URL.search(normalized) or re.search(r"/s/player/([a-f0-9]{8})/", normalized)
    if not m:
        return None
    h = m.group(1)
    return f"https://www.youtube.com/s/player/{h}/player_ias.vflset/en_US/base.js"


def hash_of(url):
    m = HASH_IN_URL.search(url or "")
    return m.group(1) if m else None


def hashes_in_json(text):
    data = json.loads(text)
    entries = data.get("configs", []) if isinstance(data, dict) else data
    return {e["hash"] for e in entries if isinstance(e, dict) and re.fullmatch(r"[a-f0-9]{8}", str(e.get("hash", "")))}


def hashes_in_kotlin(text):
    # The hardcoded map: "3891b194" to HardcodedPlayerConfig(
    return set(re.findall(r'"([a-f0-9]{8})"\s+to\s+HardcodedPlayerConfig', text))


def known_hashes(configs_text, kotlin_text):
    return hashes_in_json(configs_text) | hashes_in_kotlin(kotlin_text)


def fetch(url):
    req = urllib.request.Request(
        url,
        headers={
            "User-Agent": USER_AGENT,
            "Accept-Language": "en-US,en;q=0.9",
            "Accept": "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8",
        },
    )
    return urllib.request.urlopen(req, timeout=30).read().decode("utf-8", "replace")


def find_current_player():
    """Return (hash, player_js_url). Hash from music/iframe/home; URL is always the app's player_ias file."""
    pages = (
        ("https://music.youtube.com/", player_url_from_html),
        ("https://www.youtube.com/iframe_api", player_url_from_iframe_api),
        ("https://www.youtube.com/", player_url_from_html),
    )
    errors = []
    for page, extract in pages:
        try:
            body = fetch(page)
        except Exception as e:  # noqa: BLE001 — any network/HTTP failure: try the next source
            errors.append(f"{page}: {type(e).__name__}")
            continue
        url = extract(body)
        h = hash_of(url)
        if h:
            return h, APP_PLAYER_JS_URL.format(hash=h)
        errors.append(f"{page}: no player url")
    raise RuntimeError("; ".join(errors) if errors else "no player source")

def write_output(**values):
    path = os.environ.get("GITHUB_OUTPUT")
    lines = "".join(f"{k}={v}\n" for k, v in values.items())
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(lines)
    print(lines, end="")


def main():
    try:
        h, url = find_current_player()
    except Exception as e:  # noqa: BLE001
        print(f"Could not find the player ({e})", file=sys.stderr)
        write_output(hash="", covered="unknown", url="")
        return 1
    with open(CONFIGS, encoding="utf-8") as f:
        configs_text = f.read()
    with open(KT, encoding="utf-8") as f:
        kotlin_text = f.read()
    covered = h in known_hashes(configs_text, kotlin_text)
    write_output(hash=h, covered="true" if covered else "false", url=url)
    if not covered:
        js = fetch(url)
        out = os.path.join(ROOT, f"player-{h}.js")
        with open(out, "w", encoding="utf-8") as f:
            f.write(js)
        sts = re.search(r'signatureTimestamp["\']?\s*:\s*(\d+)', js)
        print(f"Saved {out} ({len(js)} chars), signatureTimestamp={sts.group(1) if sts else 'not found'}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
