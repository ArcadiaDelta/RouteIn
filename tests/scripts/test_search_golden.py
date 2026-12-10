"""Penjaga kasus uji emas pencarian untuk Kotlin.

Kalau aturan pencarian atau `search_index.json` berubah tetapi
`search_golden.json` lupa dibuat ulang, test ini gagal. Perbaikannya:
    python -m tests.scripts.golden.make_search_golden
"""

from tests.scripts.golden.make_search_golden import (
    GOLDEN_PATH,
    build_search_golden,
    to_json_text,
)


def test_search_golden_matches_reference() -> None:
    saved = GOLDEN_PATH.read_text(encoding="utf-8")
    assert saved == to_json_text(build_search_golden()), (
        "Jalankan: python -m tests.scripts.golden.make_search_golden"
    )
