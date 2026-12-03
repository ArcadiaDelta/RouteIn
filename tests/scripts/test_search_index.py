"""Test indeks pencarian dan fungsi pencarian toleran salah ketik."""

from pathlib import Path

import pytest

from scripts.build_transit_assets import build
from scripts.transit.search_index import (
    TYPE_LINE,
    TYPE_STATION,
    TYPE_STOP,
    SearchEntry,
    edits_within,
    levenshtein,
    load_search_index,
    normalize,
    prepare,
    query_words,
    search,
)


@pytest.mark.parametrize(
    ("a", "b", "distance"),
    [
        ("manggarai", "manggarai", 0),
        ("mangarai", "manggarai", 1),  # sisip 1 huruf
        ("abng", "abang", 1),
        ("kota", "kita", 1),  # ganti 1 huruf
        ("", "abc", 3),
        ("abc", "xyz", 3),  # ganti semua huruf
    ],
)
def test_levenshtein(a: str, b: str, distance: int) -> None:
    assert levenshtein(a, b) == distance
    assert levenshtein(b, a) == distance


def test_edits_within_skips_very_different_lengths() -> None:
    assert edits_within("ab", "abcdef", 1) is None
    assert edits_within("mangarai", "manggarai", 1) == 1


def test_normalize_and_query_words() -> None:
    assert normalize("  Stasiun Tanah-Abang! ") == "stasiun tanah abang"
    assert query_words("Stasun Mangarai") == ("mangarai",)  # "stasun" ≈ "stasiun"
    assert query_words("Koridor 13") == ("13",)


ENTRIES = [
    SearchEntry(
        "KRL-MRI", TYPE_STATION, "Manggarai", ["Stasiun Manggarai"], "TRAIN", "krl"
    ),
    SearchEntry("B1", TYPE_STOP, "Manggarai Utara", ["Halte Manggarai Utara"], "BUS"),
    SearchEntry(
        "13", TYPE_LINE, "Ciledug - Tegal Mampang", ["13", "Koridor 13"], "BUS", "brt"
    ),
    SearchEntry(
        "13B", TYPE_LINE, "Puri Beta - Pancoran", ["13B", "Koridor 13B"], "BUS", "brt"
    ),
    SearchEntry(
        "KRL-THB", TYPE_STATION, "Tanah Abang", ["Stasiun Tanah Abang"], "TRAIN", "krl"
    ),
]


@pytest.mark.parametrize(
    ("query", "first_id"),
    [
        ("Stasun Mangarai", "KRL-MRI"),  # salah ketik + kata umum salah ketik
        ("manggarai", "KRL-MRI"),  # stasiun didahulukan dari halte
        ("koridor 13", "13"),  # cocok persis mengalahkan awalan 13B
        ("Tanah Abng", "KRL-THB"),
        ("ciledug", "13"),  # cari jalur lewat nama
    ],
)
def test_search_first_result(query: str, first_id: str) -> None:
    results = search(prepare(ENTRIES), query)
    assert results[0].entry_id == first_id


def test_search_no_match() -> None:
    assert search(prepare(ENTRIES), "xyzzy") == []


def test_index_built_from_data(mini_gtfs: Path, tmp_path: Path) -> None:
    assets = tmp_path / "assets"
    build(mini_gtfs, assets, tmp_path / "network.json")
    entries = load_search_index(assets / "search_index.json")

    lines = {e.entry_id: e for e in entries if e.type == TYPE_LINE}
    assert set(lines) == {"1", "JAK.01"}
    assert "Koridor 1" in lines["1"].aliases  # BRT mendapat alias "Koridor"
    assert sorted(lines["1"].route_ids) == ["1:0", "1:1"]  # dua arah, satu entri

    stops = [e for e in entries if e.type == TYPE_STOP]
    assert {e.name for e in stops} == {"Halte A", "Halte B", "Halte C", "Halte D"}
    assert search(prepare(entries), "halte b")[0].name == "Halte B"
