"""Penjaga kasus uji emas untuk Kotlin.

Kalau aturan mesin Python berubah tetapi `golden_cases.json` lupa dibuat ulang,
test ini gagal. Perbaikannya: jalankan
    python -m tests.routing.golden.make_golden_cases
lalu kabari pemegang Kotlin bahwa file-nya berubah.
"""

import json

from backend.routing.dedupe import BADGE_ORDER
from tests.routing.golden.make_golden_cases import (
    GOLDEN_PATH,
    build_golden_cases,
    to_json_text,
)

REGENERATE_HINT = "Jalankan: python -m tests.routing.golden.make_golden_cases"


def test_golden_file_matches_engine() -> None:
    saved = GOLDEN_PATH.read_text(encoding="utf-8")
    assert saved == to_json_text(build_golden_cases()), REGENERATE_HINT


def test_every_case_covers_all_categories_once() -> None:
    content = json.loads(GOLDEN_PATH.read_text(encoding="utf-8"))
    assert content["cases"]
    for case in content["cases"]:
        badges = [b for it in case["expected_itineraries"] for b in it["badges"]]
        if case["night"] and not badges:
            continue  # mode malam: semua rute di sekitar sudah tutup → memang kosong
        assert sorted(badges) == sorted(BADGE_ORDER), case["id"]
        assert case["origin_access"] and case["destination_access"], case["id"]
