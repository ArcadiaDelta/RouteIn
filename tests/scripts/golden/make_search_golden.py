"""Kasus uji emas pencarian untuk versi Kotlin (`PlaceSearch`).

Fungsi `search()` Python adalah acuan. Skrip ini menjalankan kueri contoh pada
`search_index.json` asli dan menyimpan id hasilnya (berurutan) ke
`search_golden.json`. Test Kotlin membaca file itu dan harus menghasilkan urutan
yang sama persis.

Jalankan dari root proyek setiap kali aturan pencarian atau indeksnya berubah:
    python -m tests.scripts.golden.make_search_golden
"""

import json
from pathlib import Path
from typing import Any

from scripts.transit.search_index import load_search_index, prepare, search

ROOT = Path(__file__).resolve().parents[3]
INDEX_PATH = ROOT / "app/src/main/assets/transit/search_index.json"
GOLDEN_PATH = Path(__file__).with_name("search_golden.json")
LIMIT = 10

# Kueri yang mewakili: salah ketik, kata umum, nama jalur, kode, angka, kosong.
QUERIES = [
    "Stasun Mangarai",
    "manggarai",
    "tanah abng",
    "bundaran hi",
    "dukuh atas",
    "blok m",
    "monas",
    "sudirman",
    "koridor 1",
    "K13",
    "JAK.01",
    "mrt",
    "lebak bulus",
    "harmoni",
    "kampung rambutan",
    "bogor",
    "senayan",
    "halte",
    "xyzzy",
]


def build_search_golden() -> dict[str, Any]:
    entries = prepare(load_search_index(INDEX_PATH))
    return {
        "limit": LIMIT,
        "cases": [
            {
                "query": q,
                "expected_ids": [e.entry_id for e in search(entries, q, LIMIT)],
            }
            for q in QUERIES
        ],
    }


def to_json_text(content: dict[str, Any]) -> str:
    return json.dumps(content, ensure_ascii=False, indent=1) + "\n"


if __name__ == "__main__":
    GOLDEN_PATH.write_text(to_json_text(build_search_golden()), encoding="utf-8")
    print(f"Ditulis: {GOLDEN_PATH}")
