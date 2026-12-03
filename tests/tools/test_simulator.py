"""Test server simulasi: berkas statis yang disajikan dan jawaban /route (offline)."""

import json
from pathlib import Path

from backend.routing.api import RouteRequest
from tools.simulator.server import STATIC_FILES, RouteSimulator

FIXTURE = Path(__file__).parents[1] / "routing/fixtures/jabodetabek_small.json"


def test_static_files_exist() -> None:
    """Semua berkas yang boleh diminta browser memang ada di repo."""
    for path, _ in STATIC_FILES.values():
        assert path.exists(), path


def test_find_routes_offline() -> None:
    simulator = RouteSimulator(FIXTURE, live=False)
    request = RouteRequest.model_validate(
        {
            "origin": {"lat": -6.3920, "lon": 106.8230},  # Depok
            "destination": {"lat": -6.1754, "lon": 106.8272},  # Monas
            "depart_at": "2026-12-01T10:00:00",
        }
    )
    response = simulator.find_routes(request)
    assert response.itineraries
    body = response.model_dump(by_alias=True)
    first_leg = body["itineraries"][0]["legs"][0]
    assert first_leg["from"] == "origin"
    assert first_leg["geometry"]["type"] == "LineString"


def test_search_uses_index(tmp_path: Path) -> None:
    """`/search` memakai indeks pencarian aset dan toleran salah ketik."""
    index = {
        "stopwords": [],
        "entries": [
            {
                "id": "KRL-MANGGARAI",
                "type": "TRAIN_STATION",
                "name": "Manggarai",
                "aliases": ["Stasiun Manggarai"],
                "group": "TRAIN",
                "mode": "krl",
                "lat": -6.21,
                "lon": 106.85,
                "stop_ids": ["KRL-MANGGARAI"],
                "route_ids": [],
                "color": None,
            }
        ],
    }
    path = tmp_path / "search_index.json"
    path.write_text(json.dumps(index), encoding="utf-8")
    simulator = RouteSimulator(FIXTURE, live=False, search_path=path)

    results = simulator.search("Stasun Mangarai")
    assert [r["id"] for r in results] == ["KRL-MANGGARAI"]
    assert results[0]["mode"] == "krl"
    assert simulator.search("xyzzy") == []
