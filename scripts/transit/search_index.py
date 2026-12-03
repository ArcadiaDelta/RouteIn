"""Indeks pencarian lokal: stasiun, halte, dan jalur (Blueprint F3.1, PRD F3).

Skrip data menulis `search_index.json` ke aset aplikasi. Fungsi `search()` di
sini adalah **acuan** perilaku pencarian untuk versi Kotlin:
- tidak peduli huruf besar/kecil dan tanda baca;
- kata umum seperti "stasiun", "halte", "koridor" boleh ada atau tidak;
- toleran salah ketik: "Stasun Mangarai" tetap menemukan Manggarai.

Salah ketik diukur dengan **jarak Levenshtein** (ditulis sendiri): jumlah minimum
huruf yang harus disisipkan, dihapus, atau diganti untuk mengubah satu kata
menjadi kata lain. "mangarai" → "manggarai" = 1 (sisipkan satu "g").
"""

import json
import re
from collections import defaultdict
from dataclasses import dataclass, field
from pathlib import Path
from typing import Any

from backend.routing.geo import haversine_km
from backend.routing.models import RAIL_MODES
from scripts.transit.gtfs import GtfsFeed
from scripts.transit.network import RouteVariant, route_group

TYPE_STATION = "TRAIN_STATION"
TYPE_STOP = "BUS_STOP"
TYPE_LINE = "LINE"
# Saat skor sama: stasiun dulu, lalu jalur, lalu halte.
TYPE_PRIORITY = {TYPE_STATION: 0, TYPE_LINE: 1, TYPE_STOP: 2}

# Kata umum yang tidak membedakan hasil; dibuang dari kueri dan dari nama.
STOPWORDS = frozenset({"stasiun", "st", "halte", "hlt", "koridor", "lin", "jalur"})
# Peron halte bernama sama dalam radius ini dijadikan satu hasil pencarian.
SAME_NAME_MERGE_KM = 0.5
COORD_DECIMALS = 6

# Skor kecocokan (makin besar makin cocok).
SCORE_EXACT = 100
SCORE_PREFIX = 90
SCORE_SUBSTRING = 80
SCORE_FUZZY_BASE = 70
SCORE_FUZZY_PENALTY_PER_EDIT = 10
DEFAULT_LIMIT = 10


@dataclass
class SearchEntry:
    """Satu hasil yang bisa dicari: stasiun, halte, atau jalur."""

    entry_id: str
    type: str
    name: str
    aliases: list[str]
    group: str
    mode: str | None = None  # untuk stasiun: krl / mrt / lrt / lrt_jakarta
    lat: float | None = None
    lon: float | None = None
    stop_ids: list[str] = field(default_factory=list)
    route_ids: list[str] = field(default_factory=list)
    color: str | None = None


# --- Normalisasi dan jarak Levenshtein ---


def normalize(text: str) -> str:
    """'Stasiun  Tanah-Abang!' → 'stasiun tanah abang'."""
    return " ".join(re.sub(r"[^0-9a-z]+", " ", text.lower()).split())


def levenshtein(a: str, b: str) -> int:
    """Jarak Levenshtein antara dua kata, dengan pemrograman dinamis 2 baris.

    `previous[j]` = jarak antara a[:i-1] dan b[:j]; `current[j]` = a[:i] dan b[:j].
    """
    if len(a) < len(b):
        a, b = b, a
    previous = list(range(len(b) + 1))
    for i, char_a in enumerate(a, start=1):
        current = [i]
        for j, char_b in enumerate(b, start=1):
            insert = current[j - 1] + 1
            delete = previous[j] + 1
            replace = previous[j - 1] + (char_a != char_b)
            current.append(min(insert, delete, replace))
        previous = current
    return previous[-1]


def max_typos(word: str) -> int:
    """Salah ketik yang masih ditoleransi: kata ≤ 3 huruf 0, ≤ 8 huruf 1, lebih 2."""
    if len(word) <= 3:
        return 0
    return 1 if len(word) <= 8 else 2


def edits_within(a: str, b: str, limit: int) -> int | None:
    """Jarak Levenshtein bila ≤ `limit`, selain itu None.

    Jalan pintas: kalau panjang kedua kata sudah berbeda lebih dari `limit`,
    jaraknya pasti lebih dari `limit`, jadi tidak perlu dihitung. Ini yang
    membuat pencarian di ribuan entri tetap cepat.
    """
    if abs(len(a) - len(b)) > limit:
        return None
    distance = levenshtein(a, b)
    return distance if distance <= limit else None


def _is_query_stopword(word: str) -> bool:
    """Kata umum di kueri, termasuk yang salah ketik sedikit ("stasun" ≈ "stasiun")."""
    if word in STOPWORDS:
        return True
    return any(
        len(stop) > 4 and edits_within(word, stop, 1) is not None for stop in STOPWORDS
    )


def key_words(text: str) -> tuple[str, ...]:
    """Kata penting sebuah nama/alias (kata umum dibuang; nama tidak salah ketik)."""
    return tuple(w for w in normalize(text).split() if w not in STOPWORDS)


def query_words(query: str) -> tuple[str, ...]:
    """Kata penting kueri (kata umum dibuang, termasuk yang salah ketik)."""
    return tuple(w for w in normalize(query).split() if not _is_query_stopword(w))


@dataclass(frozen=True)
class PreparedEntry:
    """Entri yang kata-kata kuncinya sudah diolah sekali di awal."""

    entry: SearchEntry
    keys: tuple[tuple[str, ...], ...]  # kata penting dari nama dan tiap alias


def prepare(entries: list[SearchEntry]) -> list[PreparedEntry]:
    """Olah semua nama/alias sekali, supaya setiap pencarian tidak mengulanginya."""
    return [
        PreparedEntry(e, tuple(key_words(k) for k in [e.name, *e.aliases]))
        for e in entries
    ]


# --- Skor ---


def _word_edits(query_word: str, words: tuple[str, ...]) -> int | None:
    """Jumlah salah ketik terkecil agar `query_word` cocok dengan salah satu kata kunci.

    Kata kunci boleh lebih panjang (kueri dianggap awalan): "mangg" cocok
    dengan "manggarai". None bila tidak ada yang cukup mirip.

    Huruf pertama dianggap benar: kata kunci dengan huruf pertama berbeda
    langsung dilewati. Salah ketik di huruf pertama jarang, dan jalan pintas ini
    membuat pencarian di ribuan entri jauh lebih cepat.
    """
    limit = max_typos(query_word)
    best = None
    for word in words:
        if not word or word[0] != query_word[0]:
            continue
        for candidate in (word, word[: len(query_word)]):
            edits = edits_within(query_word, candidate, limit)
            if edits is not None and (best is None or edits < best):
                best = edits
    return best


def score(query: tuple[str, ...], key: tuple[str, ...]) -> int:
    """Seberapa cocok kata-kata kueri dengan satu nama/alias (0 = tidak cocok)."""
    if not query or not key:
        return 0
    query_text, key_text = " ".join(query), " ".join(key)
    if query_text == key_text:
        return SCORE_EXACT
    if key_text.startswith(query_text):
        return SCORE_PREFIX
    if query_text in key_text:
        return SCORE_SUBSTRING

    total_edits = 0
    for word in query:
        edits = _word_edits(word, key)
        if edits is None:
            return 0
        total_edits += edits
    return SCORE_FUZZY_BASE - SCORE_FUZZY_PENALTY_PER_EDIT * total_edits


def search(
    entries: list[PreparedEntry], query: str, limit: int = DEFAULT_LIMIT
) -> list[SearchEntry]:
    """Hasil pencarian terurut: skor tertinggi, lalu stasiun > jalur > halte, lalu nama."""
    words = query_words(query)
    matches = []
    for prepared in entries:
        best = max(score(words, key) for key in prepared.keys)
        if best > 0:
            matches.append((best, prepared.entry))
    matches.sort(key=lambda pair: (-pair[0], TYPE_PRIORITY[pair[1].type], pair[1].name))
    return [entry for _, entry in matches[:limit]]


# --- Membangun indeks dari data ---


def load_search_index(path: Path) -> list[SearchEntry]:
    """Baca kembali `search_index.json` (untuk test dan simulasi)."""
    content = json.loads(path.read_text(encoding="utf-8"))
    return [
        SearchEntry(
            entry_id=item["id"],
            type=item["type"],
            name=item["name"],
            aliases=item["aliases"],
            group=item["group"],
            mode=item.get("mode"),
            lat=item.get("lat"),
            lon=item.get("lon"),
            stop_ids=item.get("stop_ids", []),
            route_ids=item["route_ids"],
            color=item.get("color"),
        )
        for item in content["entries"]
    ]


def _station_aliases(name: str, mode: str) -> list[str]:
    if mode == "krl":
        return [f"Stasiun {name}", f"St {name}"]
    label = {"mrt": "MRT", "lrt": "LRT", "lrt_jakarta": "LRT Jakarta"}[mode]
    return [f"Stasiun {name}", f"{label} {name}"]


def _line_aliases(variant: RouteVariant) -> list[str]:
    route = variant.route
    aliases = [
        route.short_name,
        route.long_name,
        f"{route.category} {route.short_name}",
    ]
    if variant.mode == "brt":
        aliases += [f"Koridor {route.short_name}", f"K{route.short_name}"]
    return [a for a in aliases if a.strip()]


def _stop_entries(feed: GtfsFeed, variants: list[RouteVariant]) -> list[SearchEntry]:
    """Stasiun (satu per ID) dan halte (peron bernama sama digabung)."""
    serving: dict[str, set[str]] = defaultdict(set)
    rail_mode: dict[str, str] = {}
    for variant in variants:
        for stop_id in variant.stop_ids:
            serving[stop_id].add(variant.route.route_id)
            if variant.mode in RAIL_MODES:
                rail_mode[stop_id] = variant.mode

    entries: list[SearchEntry] = []
    bus_by_name: dict[str, list[SearchEntry]] = defaultdict(list)
    for stop_id in sorted(serving):
        stop = feed.stops[stop_id]
        if stop_id in rail_mode:
            mode = rail_mode[stop_id]
            entries.append(
                SearchEntry(
                    entry_id=stop_id,
                    type=TYPE_STATION,
                    name=stop.name,
                    aliases=_station_aliases(stop.name, mode),
                    group="TRAIN",
                    mode=mode,
                    lat=stop.lat,
                    lon=stop.lon,
                    stop_ids=[stop_id],
                    route_ids=sorted(serving[stop_id]),
                )
            )
            continue
        same_name = bus_by_name[normalize(stop.name)]
        nearby = next(
            (
                e
                for e in same_name
                if haversine_km(e.lat, e.lon, stop.lat, stop.lon) <= SAME_NAME_MERGE_KM
            ),
            None,
        )
        if nearby is None:
            nearby = SearchEntry(
                entry_id=stop_id,
                type=TYPE_STOP,
                name=stop.name,
                aliases=[f"Halte {stop.name}"],
                group="BUS",
                lat=stop.lat,
                lon=stop.lon,
            )
            same_name.append(nearby)
            entries.append(nearby)
        nearby.stop_ids.append(stop_id)
        nearby.route_ids = sorted(set(nearby.route_ids) | serving[stop_id])
    return entries


def _line_entries(variants: list[RouteVariant]) -> list[SearchEntry]:
    """Satu entri per rute (dua arah digabung)."""
    by_route: dict[str, SearchEntry] = {}
    for variant in variants:
        route = variant.route
        entry = by_route.get(route.route_id)
        if entry is None:
            entry = SearchEntry(
                entry_id=route.route_id,
                type=TYPE_LINE,
                name=route.long_name or route.short_name,
                aliases=_line_aliases(variant),
                group=route_group(variant.mode),
                mode=variant.mode,
                color=route.color,
            )
            by_route[route.route_id] = entry
        entry.route_ids.append(variant.variant_id)
    return list(by_route.values())


def build_search_index(
    feed: GtfsFeed, variants: list[RouteVariant]
) -> list[SearchEntry]:
    """Semua entri pencarian: stasiun, halte, dan jalur."""
    return _stop_entries(feed, variants) + _line_entries(variants)


def _entry_json(entry: SearchEntry) -> dict[str, Any]:
    data: dict[str, Any] = {
        "id": entry.entry_id,
        "type": entry.type,
        "name": entry.name,
        "aliases": entry.aliases,
        "group": entry.group,
        "mode": entry.mode,
        "route_ids": entry.route_ids,
    }
    if entry.type == TYPE_LINE:
        data["color"] = entry.color
    else:
        data["lat"] = round(entry.lat, COORD_DECIMALS)
        data["lon"] = round(entry.lon, COORD_DECIMALS)
        data["stop_ids"] = entry.stop_ids
    return data


def write_search_index(path: Path, entries: list[SearchEntry]) -> None:
    """Tulis `search_index.json` (dibaca aplikasi untuk pencarian lokal)."""
    path.parent.mkdir(parents=True, exist_ok=True)
    content = {
        "stopwords": sorted(STOPWORDS),
        "entries": [_entry_json(e) for e in entries],
    }
    text = json.dumps(content, ensure_ascii=False, separators=(",", ":"))
    path.write_text(text, encoding="utf-8")
