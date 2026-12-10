"""Test impor snapshot jadwal KRL (tanpa jaringan)."""

from scripts.transit.krl_schedules import (
    Departure,
    last_train_keys,
    map_stations,
    schedule_rows,
    service_minute,
    station_slug,
)


def dep(code: str, train: str, time: str, dest: str = "Bogor") -> Departure:
    return Departure(code, train, "B", "Commuter Line Bogor", dest, time)


def test_station_mapping_uses_slug_and_aliases() -> None:
    assert station_slug("BOJONG INDAH") == "KRL-BOJONG-INDAH"
    names = {"MRI": "MANGGARAI", "UI": "UNIV. INDONESIA", "CKY": "CIKOYA"}
    ids = {"KRL-MANGGARAI", "KRL-UNIVERSITAS-INDONESIA"}
    assert map_stations(names, ids) == {
        "MRI": "KRL-MANGGARAI",
        "UI": "KRL-UNIVERSITAS-INDONESIA",
    }


def test_after_midnight_counts_as_same_night() -> None:
    assert service_minute("00:15") > service_minute("23:50")
    assert service_minute("04:30") < service_minute("05:00")


def test_last_train_per_station_line_destination() -> None:
    deps = [
        dep("MRI", "1", "23:00"),
        dep("MRI", "2", "00:15"),
        dep("MRI", "3", "05:00"),
        dep("MRI", "4", "21:00", dest="Depok"),
    ]
    assert last_train_keys(deps) == {
        ("MRI", "B", "Bogor", "2"),
        ("MRI", "B", "Depok", "4"),
    }


def test_rows_sorted_by_service_time_with_line_color() -> None:
    deps = [dep("MRI", "2", "00:15"), dep("MRI", "1", "05:00"), dep("XX", "9", "06:00")]
    rows = schedule_rows(
        deps,
        {"MRI": "KRL-MANGGARAI"},
        {"KRL-MANGGARAI": "Manggarai"},
        {"KRL-B": "#EC2329"},
    )
    assert [r[0] for r in rows] == ["1", "2"]  # 05.00 lalu 00.15; stasiun XX dilewati
    assert rows[0][2:5] == ("KRL-B", "Commuter Line Bogor", "#EC2329")
    assert rows[1][-1] == 1  # 00.15 = kereta terakhir
