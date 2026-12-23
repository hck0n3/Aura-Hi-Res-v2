#!/usr/bin/env python3
"""Rebuilds app/src/main/assets/ai_artists.txt: YouTube channel ids of artists that publish AI-generated music.

Only ids, never names: many AI projects take the name of a real artist. An id goes in when
  - Soul Over AI lists it (each entry reviewed by hand), or it is the ONLY YouTube Music artist with exactly that distinctive
    name (the channel Soul Over AI writes down is often not the one YouTube Music credits), with a small audience, or
  - mankidev's crawler lists the channel AND Spotify AI Blocker lists the same, distinctive name, or
  - mankidev's crawler read in the channel's own description that its music is made with AI.
What only the crawler's score says stays out: real artists who release many singles score high.

Sources and licences: THIRD-PARTY-NOTICES.md. Usage: python3 scripts/update_ai_artists.py
"""
import csv
import io
import json
import re
import sys
import unicodedata
import urllib.request
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

RAW = "https://raw.githubusercontent.com/"
SOUL = RAW + "xoundbyte/soul-over-ai/main/dist/artists.json"
CRAWLER = RAW + "mankidev/aimusic-blocklist/HEAD/data/blocklist.json"
SPOTIFY = RAW + "CennoxX/spotify-ai-blocker/main/SpotifyAiArtists.csv"
OUT = Path(__file__).resolve().parent.parent / "app/src/main/assets/ai_artists.txt"

CHANNEL = re.compile(r"UC[A-Za-z0-9_-]{22}")
# A one-word short name («Luna», «Nova») is shared by too many artists to prove anything.
MIN_NAME = 8
# Above this many subscribers, whoever has the name is more likely a known human artist.
MAX_AUDIENCE = 1_000_000
# Human singers the public lists carry by mistake (CennoxX/spotify-ai-blocker#1120).
NOT_AI = {"huntrx"}


def key(name):
    folded = unicodedata.normalize("NFKD", name.casefold())
    return re.sub(r"\W+", "", "".join(c for c in folded if not unicodedata.combining(c)))


def select(soul, crawler, spotify_names):
    names = {key(n) for n in spotify_names}
    ids = {a["youtube"] for a in soul if a.get("youtube") and not a.get("removed") and key(a["name"]) not in NOT_AI}
    for a in crawler:
        k = key(a["name"])
        if k in NOT_AI:
            continue
        if "disclosed" in a["signals"] or (len(k) >= MIN_NAME and k in names):
            ids.add(a["channelId"])
    return sorted(i for i in ids if CHANNEL.fullmatch(i))


def artist_rows(node):
    """(id, name, subtitle) of every artist row of a YouTube Music search answer."""
    if isinstance(node, list):
        for v in node:
            yield from artist_rows(v)
    elif isinstance(node, dict):
        item = node.get("musicResponsiveListItemRenderer")
        if item:
            browse = item.get("navigationEndpoint", {}).get("browseEndpoint", {}).get("browseId", "")
            texts = [
                "".join(r.get("text", "") for r in c["musicResponsiveListItemFlexColumnRenderer"].get("text", {}).get("runs", []))
                for c in item.get("flexColumns", [])
            ]
            if CHANNEL.fullmatch(browse) and texts:
                yield browse, texts[0], " ".join(texts[1:])
            return
        for v in node.values():
            yield from artist_rows(v)


def audience(subtitle):
    m = re.search(r"([\d.,]+)\s*([KMB]?)\s+(?:subscribers?|monthly audience)", subtitle, re.I)
    return float(m[1].replace(",", "")) * {"": 1, "K": 1e3, "M": 1e6, "B": 1e9}[m[2].upper()] if m else 0


def pick(name, rows):
    """The one artist called exactly [name]; None when two share it, or when it is popular enough to be someone else."""
    same = {i: audience(sub) for i, n, sub in rows if key(n) == key(name)}
    if len(same) != 1:
        return None
    (channel, size), = same.items()
    return channel if size <= MAX_AUDIENCE else None


def music_artist(name):
    body = {
        "context": {"client": {"clientName": "WEB_REMIX", "clientVersion": "1.20260213.01.00", "hl": "en", "gl": "US"}},
        "query": name,
        "params": "EgWKAQIgAWoQEAMQBBAJEAoQBRAREBAQFQ==",
    }
    req = urllib.request.Request(
        "https://music.youtube.com/youtubei/v1/search?prettyPrint=false", json.dumps(body).encode(),
        {"Content-Type": "application/json", "User-Agent": "Mozilla/5.0", "Origin": "https://music.youtube.com"},
    )
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return pick(name, list(artist_rows(json.load(r))))
    except OSError as e:
        print(f"search failed: {e}", file=sys.stderr)
        return None


def fetch(url):
    with urllib.request.urlopen(url, timeout=60) as r:
        return r.read().decode("utf-8")


def main():
    soul = json.loads(fetch(SOUL))
    ids = set(select(
        soul,
        json.loads(fetch(CRAWLER))["artists"],
        [row["artist"] for row in csv.DictReader(io.StringIO(fetch(SPOTIFY)))],
    ))
    names = [a["name"] for a in soul if not a.get("removed") and len(key(a["name"])) >= MIN_NAME and key(a["name"]) not in NOT_AI]
    with ThreadPoolExecutor(8) as pool:
        ids |= {i for i in pool.map(music_artist, names) if i}
    ids = sorted(ids)
    if len(ids) < 3000:
        raise SystemExit(f"only {len(ids)} ids: a source changed, nothing written")
    OUT.write_text("\n".join(ids) + "\n", encoding="utf-8")
    print(f"{len(ids)} ids written to {OUT}")


if __name__ == "__main__":
    main()
