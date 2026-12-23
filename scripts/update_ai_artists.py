#!/usr/bin/env python3
"""Rebuilds app/src/main/assets/ai_artists.txt: YouTube channel ids of artists that publish AI-generated music.

Only ids, never names: many AI projects take the name of a real artist. An id goes in when
  - Soul Over AI lists it (each entry reviewed by hand), or it is the ONLY YouTube Music artist with exactly that distinctive
    name (the channel Soul Over AI writes down is often not the one YouTube Music credits), with a small audience, or
  - mankidev's crawler lists the channel AND Spotify AI Blocker lists the same, distinctive name, or
  - mankidev's crawler read in the channel's own description that its music is made with AI, or
  - YouTube's own «How this was made» note is on most of the songs of its page, or on nearly all its videos when YouTube also shows it
    among AI artists (--measure: the artists of what people ask Aura for, and those shown beside the AI ones), and it released nothing before 2024. What was measured stays in scripts/ai_artists_measured.txt, since every search answers something else.
What only the crawler's score says stays out: real artists who release many singles score high.

Sources and licences: THIRD-PARTY-NOTICES.md. Usage: python3 scripts/update_ai_artists.py [--measure]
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
MEASURED = Path(__file__).resolve().parent / "ai_artists_measured.txt"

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


SONGS, FEATURED, COMMUNITY = "EgWKAQIIAWoQEAMQBBAJEAoQBRAREBAQFQ==", "EgeKAQQoADgBagwQDhAKEAMQBBAJEAU=", "EgeKAQQoAEABagwQDhAKEAMQBBAJEAU="
NOTE_FIELDS = (
    "engagementPanels.engagementPanelSectionListRenderer.content.structuredDescriptionContentRenderer.items"
    ".howThisWasMadeSectionViewModel"
)
STYLES = (
    "bachata, balada, banda, blues, bolero, bossa nova, cumbia, corridos, corridos tumbados, country, dembow, drill, electronica, folk, "
    "funk, gospel, hip hop, house, jazz, lofi, mariachi, merengue, metal, norteño, pop, punk, r&b, ranchera, rap, reggae, reggaeton, "
    "rock, salsa, soul, tango, trap, vallenato, afrobeat, amapiano, synthwave, k-pop, regional mexicano"
).split(", ")
MORE = (
    "alabanzas, adoracion, alabanza y adoracion, himnos cristianos, musica cristiana para orar, worship, christian music, gospel soul, "
    "afro gospel, afro soul, blues rock, dark country, outlaw country, delta blues, soul blues, neo soul, christian country, "
    "christian rock, christian metal, worship afro, musica para dormir, musica para estudiar, musica para entrenar, musica relajante, "
    "musica instrumental, piano, musica para bailar, musica romantica, baladas en español, musica de los 80, motivational songs, "
    "sad songs, chill, jazz cafe, celtic, epic music, phonk, salmos cantados, musica catolica, musica para trabajar, country en español, country cristiano en español, sierreño cristiano, rancheras de fe"
).split(", ")
MAX_ARTISTS = 15_000
# The first services that sing a whole song (Suno v3, Udio) opened to everyone in 2024.
FIRST_AI_YEAR = 2024


def innertube(host, endpoint, body, client=("WEB_REMIX", "1.20260213.01.00"), fields=None):
    context = {"client": {"clientName": client[0], "clientVersion": client[1], "hl": "es", "gl": "US"}}
    headers = {"Content-Type": "application/json", "User-Agent": "Mozilla/5.0", "Origin": f"https://{host}"}
    if fields:
        headers["X-Goog-FieldMask"] = fields
    req = urllib.request.Request(f"https://{host}/youtubei/v1/{endpoint}?prettyPrint=false", json.dumps({"context": context, **body}).encode(), headers)
    try:
        with urllib.request.urlopen(req, timeout=30) as r:
            return r.read().decode("utf-8")
    except OSError:
        return "{}"


def marked(video):
    """YouTube's AI note of a song, as readMadeWithAi (innertube) reads it; None when it did not answer."""
    text = innertube("www.youtube.com", "next", {"videoId": video}, ("WEB", "2.20260213.00.00"), NOTE_FIELDS)
    if "structuredDescriptionContentRenderer" not in text:
        return None
    return "howThisWasMadeSectionViewModel" in text and "answer/15447836" in text


def rows(node, kind="musicResponsiveListItemRenderer"):
    if isinstance(node, list):
        for v in node:
            yield from rows(v, kind)
    elif isinstance(node, dict):
        if kind in node:
            yield node[kind]
        for v in node.values():
            yield from rows(v, kind)


def songs(answer):
    """(video id, channel of the main artist) of the songs of an answer."""
    for item in rows(json.loads(answer)):
        video = item.get("playlistItemData", {}).get("videoId")
        for column in item.get("flexColumns", [])[1:]:
            runs = column["musicResponsiveListItemFlexColumnRenderer"].get("text", {}).get("runs", [])
            artists = [r.get("navigationEndpoint", {}).get("browseEndpoint", {}).get("browseId", "") for r in runs]
            artists = [a for a in artists if CHANNEL.fullmatch(a)]
            if video and artists:
                yield video, artists[0]
                break


def music(endpoint, **body):
    return innertube("music.youtube.com", endpoint, body)


def asked(query):
    found = list(songs(music("search", query=query, params=SONGS)))
    for kind in (FEATURED, COMMUNITY):
        lists = [r.get("navigationEndpoint", {}).get("browseEndpoint", {}).get("browseId", "") for r in rows(json.loads(music("search", query=query, params=kind)))]
        for playlist in [i for i in lists if i.startswith("VL")][:2]:
            found += list(songs(music("browse", browseId=playlist)))
    return found


def release_years(node):
    years = []
    for card in rows(node, "musicTwoRowItemRenderer"):
        if card.get("navigationEndpoint", {}).get("browseEndpoint", {}).get("browseId", "").startswith("MPRE"):
            subtitle = "".join(r.get("text", "") for r in card.get("subtitle", {}).get("runs", []))
            years += [int(y) for y in re.findall(r"\b(?:19|20)\d\d\b", subtitle)]
    return years


def browsed(**body):
    """None when YouTube does not answer: that says nothing about the artist."""
    for _ in range(3):
        answer = json.loads(music("browse", **body))
        if answer:
            return answer
    return None


def sang_before_ai(artist):
    """Its page shows only the newest releases: the older ones are behind the «More» of each shelf. True too when they cannot be read:
    nobody is called AI without looking."""
    answer = browsed(browseId=artist)
    if answer is None:
        return True
    years = release_years(answer)
    for shelf in rows(answer, "musicCarouselShelfRenderer"):
        for button in rows(shelf.get("header", {}), "buttonRenderer"):
            more = button.get("navigationEndpoint", {}).get("browseEndpoint", {})
            if more.get("browseId", "").startswith("MPAD"):
                older = browsed(browseId=more["browseId"], params=more.get("params", ""))
                if older is None:
                    return True
                years += release_years(older)
    return min(years, default=FIRST_AI_YEAR) < FIRST_AI_YEAR


def page(artist):
    """The songs and the videos of an artist's own page, the artists YouTube shows beside it, and the years of its releases."""
    answer = music("browse", browseId=artist)
    videos, similar = [], []
    for card in rows(json.loads(answer), "musicTwoRowItemRenderer"):
        target = card.get("navigationEndpoint", {})
        browse = target.get("browseEndpoint", {}).get("browseId", "")
        if target.get("watchEndpoint", {}).get("videoId"):
            videos.append(target["watchEndpoint"]["videoId"])
        elif CHANNEL.fullmatch(browse):
            similar.append(browse)
    # A guest singer's page opens with songs of someone else.
    return [v for v, main_artist in songs(answer) if main_artist == artist], videos, similar, release_years(json.loads(answer))


def sings_ai(song_notes, years):
    """YouTube's note is on most of the songs of its own page, and it released nothing before AI could sing: whoever did is a person
    who uses it now, and only the songs that carry the note are left out."""
    marks = sum(map(bool, song_notes))
    return marks >= 3 and marks >= 0.6 * len(song_notes) and min(years, default=FIRST_AI_YEAR) >= FIRST_AI_YEAR


def shows_ai(video_notes, years):
    """The note is on nearly all its videos and it released nothing before AI could sing. A human artist with AI clips can look like
    this (Lumipa Mc does, but for its songs of 2020), so it is only a suspicion: see [beside_ai]."""
    marks = sum(map(bool, video_notes))
    return marks >= 7 and marks >= 0.75 * len(video_notes) and bool(years) and min(years) >= FIRST_AI_YEAR


def beside_ai(similar, ai):
    """YouTube shows it among AI artists: half or more of those beside it are."""
    return len(similar) >= 4 and 2 * sum(a in ai for a in similar) >= len(similar)


def measure(known=frozenset()):
    """The AI artists of what people ask for; [known]: those the public lists already name."""
    queries = STYLES + [f"{s} cristiano" for s in STYLES] + MORE
    notes, pages, ai, suspected = {}, {}, set(), set()
    with ThreadPoolExecutor(8) as pool:
        found = list(dict.fromkeys(a for answer in pool.map(asked, queries) for _, a in answer))
    print(f"{len(queries)} searches: {len(found)} artists", flush=True)
    with ThreadPoolExecutor(50) as pool:
        def ask(videos):
            videos = [v for v in dict.fromkeys(videos) if notes.get(v) is None]
            notes.update(zip(videos, pool.map(marked, videos)))

        def noted(videos):
            return [notes.get(v) for v in videos]
        # The artists YouTube shows beside an AI artist are mostly AI too: they are looked at in the next round.
        while found and len(pages) < MAX_ARTISTS:
            pages.update(zip(found, pool.map(page, found)))
            ask(v for a in found for v in pages[a][0][:2] + pages[a][1][:3])
            marks = [a for a in found if any(noted(pages[a][0] + pages[a][1]))]
            ask(v for a in marks for v in pages[a][0] + pages[a][1])
            new = {a for a in marks if sings_ai(noted(pages[a][0]), pages[a][3])}
            unsure = {a for a in marks if a not in new and shows_ai(noted(pages[a][1]), pages[a][3])}
            ai |= new
            suspected |= unsure
            print(f"{len(found)} looked at, {len(marks)} with a mark, {len(new)} AI artists, {len(unsure)} suspected", flush=True)
            found = [a for a in dict.fromkeys(r for a in new | unsure for r in pages[a][2]) if a not in pages]
    proven = {a for a in suspected if beside_ai(pages[a][2], ai | known)}
    print(f"{len(proven)} of {len(suspected)} suspected are shown among AI artists", flush=True)
    return ai | proven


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
    measured = set(MEASURED.read_text(encoding="utf-8").split()) if MEASURED.exists() else set()
    if "--measure" in sys.argv:
        measured |= measure(frozenset(ids))
        with ThreadPoolExecutor(30) as pool:
            measured = {a for a, early in zip(measured, pool.map(sang_before_ai, measured)) if not early}
        MEASURED.write_text("\n".join(sorted(measured)) + "\n", encoding="utf-8")
    ids |= measured
    ids = sorted(ids)
    if len(ids) < 3000:
        raise SystemExit(f"only {len(ids)} ids: a source changed, nothing written")
    OUT.write_text("\n".join(ids) + "\n", encoding="utf-8")
    print(f"{len(ids)} ids written to {OUT}")


if __name__ == "__main__":
    main()
