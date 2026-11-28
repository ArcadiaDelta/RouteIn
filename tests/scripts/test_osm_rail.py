"""Test pengolahan data kereta OSM dengan respons Overpass tiruan (tanpa internet)."""

import json
import sqlite3
from pathlib import Path
from typing import Any

import pytest

from backend.routing.dijkstra import find_path
from backend.routing.fares import FareConfig
from backend.routing.graph import build_graph, load_network
from backend.routing.weights import TripContext, fastest_step
from scripts.build_transit_assets import build
from scripts.transit.osm_rail import (
    build_overpass_query,
    build_rail_data,
    normalize_color,
    parse_routes,
    stitch_ways,
)


def _node(node_id: int, lat: float, lon: float, name: str | None = None) -> dict:
    node: dict[str, Any] = {"type": "node", "id": node_id, "lat": lat, "lon": lon}
    if name is not None:
        node["tags"] = {"name": name, "railway": "stop"}
    return node


def _relation(
    rel_id: int, network: str, ref: str, stops: list[int], ways: list[int]
) -> dict:
    members = [{"type": "node", "ref": n, "role": "stop"} for n in stops]
    members += [{"type": "way", "ref": w, "role": ""} for w in ways]
    return {
        "type": "relation",
        "id": rel_id,
        "members": members,
        "tags": {
            "network": network,
            "ref": ref,
            "name": f"Lin {ref}",
            "colour": "blue",
        },
    }


def fake_overpass() -> dict[str, Any]:
    """KRL A–B–C dua arah, MRT East–West (harus diabaikan), dan jaringan lain.

    - Arah balik memakai titik berhenti sendiri ±20 m dari arah pergi.
    - Stasiun "Besar" di arah balik ±330 m dari arah pergi (peron panjang),
      tetapi namanya sama → tetap digabung.
    - Way 902 digambar terbalik dan harus dibalik saat disambung.
    """
    elements = [
        _node(1, -6.2000, 106.8000, "Alfa"),
        _node(2, -6.2200, 106.8000, "Besar"),
        _node(3, -6.2400, 106.8000, "Cempaka"),
        _node(11, -6.2400, 106.8002, "Cempaka"),
        _node(12, -6.2230, 106.8000, "Besar"),
        _node(13, -6.2000, 106.8002, "Alfa"),
        _node(4, -6.2100, 106.8010),  # titik rel di antara stasiun
        _node(5, -6.2300, 106.8010),
        {"type": "way", "id": 901, "nodes": [1, 4, 2]},
        {"type": "way", "id": 902, "nodes": [3, 5, 2]},  # terbalik
        _relation(100, "KAI Commuter", "X", [1, 2, 3], [901, 902]),
        _relation(101, "KAI Commuter", "X", [11, 12, 13], [902, 901]),
        _relation(102, "KAI Commuter", "X", [1, 2, 3], [901, 902]),  # pola ganda
        _relation(200, "MRT Jakarta", "TB", [1, 3], []),
        _relation(300, "Kereta Lain", "Z", [1, 3], []),
    ]
    return {"elements": elements}


def test_query_mentions_all_networks() -> None:
    query = build_overpass_query()
    for network in ("KAI Commuter", "MRT Jakarta", "Jabodebek LRT", "LRT Jakarta"):
        assert network in query


@pytest.mark.parametrize(
    ("value", "expected"),
    [("#ec2329", "#EC2329"), ("blue", "#0072BC"), ("Pink", "#F06EAA"), ("", "#94A3B8")],
)
def test_normalize_color(value: str, expected: str) -> None:
    assert normalize_color(value) == expected


def test_stitch_ways_reverses_when_needed() -> None:
    a, b, c, d = (0.0, 0.0), (0.0, 1.0), (0.0, 2.0), (0.0, 3.0)
    assert stitch_ways([[a, b], [c, b], [c, d]]) == [a, b, c, d]
    # Potongan pertama yang terbalik: seluruh garis dibalik.
    assert stitch_ways([[b, a], [b, c]]) == [a, b, c]


def test_parse_routes_filters_networks_and_excluded_lines() -> None:
    routes = parse_routes(fake_overpass())
    assert [r.relation_id for r in routes] == [100, 101, 102]
    first = routes[0]
    assert first.mode == "krl"
    assert first.color == "#0072BC"
    assert [s.name for s in first.stops] == ["Alfa", "Besar", "Cempaka"]
    assert len(first.track) == 5  # 1-4-2 lalu 2-5-3 (way 902 dibalik)


def test_build_rail_data_merges_stations_and_skips_duplicates() -> None:
    data = build_rail_data(fake_overpass())
    assert sorted(data.stops) == ["KRL-ALFA", "KRL-BESAR", "KRL-CEMPAKA"]
    variant_ids = [v.variant_id for v in data.variants]
    assert variant_ids == ["KRL-X:100", "KRL-X:101"]  # relasi 102 = pola sama
    assert data.variants[1].stop_ids == ("KRL-CEMPAKA", "KRL-BESAR", "KRL-ALFA")
    segment = data.segments[0]
    assert (segment.from_stop, segment.to_stop, segment.mode) == (
        "KRL-ALFA",
        "KRL-BESAR",
        "krl",
    )
    assert segment.travel_min == pytest.approx(segment.distance_km / 40.0 * 60)


def test_build_with_rail_outputs(mini_gtfs: Path, tmp_path: Path) -> None:
    osm_path = tmp_path / "osm_rail.json"
    osm_path.write_text(json.dumps(fake_overpass()), encoding="utf-8")
    assets, network = tmp_path / "assets", tmp_path / "network.json"
    build(mini_gtfs, assets, network, osm_path)

    connection = sqlite3.connect(assets / "routein_transit.db")
    try:
        groups = dict(
            connection.execute('SELECT id, "group" FROM transit_routes').fetchall()
        )
        station_type = connection.execute(
            "SELECT type FROM stations_haltes WHERE id = 'KRL-BESAR'"
        ).fetchone()[0]
    finally:
        connection.close()
    assert groups["KRL-X:100"] == "TRAIN"
    assert groups["1:0"] == "BUS"
    assert station_type == "TRAIN_STATION"

    graph = build_graph(*load_network(network))
    assert "krl" in graph.rail_between
    trip = TripContext(10, FareConfig(), graph.rail_between)
    result = find_path(graph, "KRL-ALFA", "KRL-CEMPAKA", fastest_step(trip))
    assert result is not None
    assert {edge.route_id for edge in result.edges} == {"KRL-X:100"}
