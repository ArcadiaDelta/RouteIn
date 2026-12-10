"""Jadwal keberangkatan KRL dari snapshot terbuka ke tabel `train_schedules`.

Sumber: snapshot jadwal KRL di kangfarih/sobat-krl-master-data, yang berasal dari
ShioriLabs/commute. Lisensinya Open Database License 1.0 (ODbL): wajib atribusi,
dan database turunan (tabel ini) juga berlisensi ODbL 1.0. Snapshot ini adalah
jadwal historis (Agustus–Oktober 2026), BUKAN info layanan KCI terkini, dan harus
ditampilkan sebagai snapshot di aplikasi.

Pakai:
    python -m scripts.transit.krl_schedules --download   # unduh snapshot lalu isi DB
    python -m scripts.transit.krl_schedules              # pakai data/raw/krl_schedules/
"""

from __future__ import annotations

import argparse
import json
import re
import sqlite3
import time
import urllib.error
import urllib.request
from dataclasses import dataclass
from pathlib import Path

SNAPSHOT_BASE_URL = (
    "https://raw.githubusercontent.com/kangfarih/sobat-krl-master-data/main/data/krl"
)
DEFAULT_SNAPSHOT_DIR = Path("data/raw/krl_schedules")
DEFAULT_DB_PATH = Path("app/src/main/assets/transit/routein_transit.db")

OPERATOR = "KAI Commuter"
SOURCE_NAME = "KRL timetable snapshot"
SOURCE_ATTRIBUTION = (
    "Jadwal KRL: snapshot ShioriLabs/commute (via sobat-krl-master-data), "
    "lisensi ODbL 1.0. Bukan info layanan KCI terkini."
)
SOURCE_LICENSE = "ODbL-1.0"

# Kode stasiun KAI yang namanya berbeda dari nama stasiun di data aplikasi (OSM).
STATION_ALIASES = {
    "JMU": "KRL-JURANGMANGU",
    "PRP": "KRL-PARUNGPANJANG",
    "SUDB": "KRL-BNI-CITY",  # Sudirman Baru = BNI City
    "TPK": "KRL-TANJUNG-PRIUK",
    "UI": "KRL-UNIVERSITAS-INDONESIA",
    "UP": "KRL-UNIVERSITAS-PANCASILA",
}

# Kereta setelah tengah malam (sebelum 03.00) masih bagian malam sebelumnya,
# untuk menentukan kereta terakhir.
SERVICE_DAY_START_MIN = 3 * 60


@dataclass(frozen=True)
class Departure:
    """Satu keberangkatan dari satu stasiun."""

    station_code: str
    train_no: str
    line_code: str
    line_name: str
    destination: str
    time: str  # "HH:MM"


def download_snapshot(target: Path) -> None:
    """Unduh `_index.json` dan berkas jadwal tiap stasiun ke `target`."""
    target.mkdir(parents=True, exist_ok=True)
    index = _fetch_json(f"{SNAPSHOT_BASE_URL}/schedules/_index.json")
    (target / "_index.json").write_text(json.dumps(index), encoding="utf-8")
    for station in index["stations"]:
        code = station["sta_id"]
        data = _fetch_json(f"{SNAPSHOT_BASE_URL}/schedules/{code}.json")
        (target / f"{code}.json").write_text(json.dumps(data), encoding="utf-8")
    readme = _fetch_text(f"{SNAPSHOT_BASE_URL}/README.md")
    (target / "README.md").write_text(readme, encoding="utf-8")


def _fetch_text(url: str, attempts: int = 5) -> str:
    """Unduh teks; ulangi dengan jeda bila server sibuk (GitHub raw kadang 503/429)."""
    for attempt in range(attempts):
        try:
            with urllib.request.urlopen(url, timeout=30) as response:
                return response.read().decode("utf-8")
        except urllib.error.HTTPError as error:
            if error.code not in (429, 503) or attempt == attempts - 1:
                raise
            time.sleep(2**attempt)
    raise AssertionError("tidak tercapai")


def _fetch_json(url: str) -> object:
    return json.loads(_fetch_text(url))


def load_snapshot(directory: Path) -> tuple[dict[str, str], list[Departure]]:
    """(kode stasiun → nama, daftar keberangkatan). Stasiun tanpa data dilewati."""
    index = json.loads((directory / "_index.json").read_text(encoding="utf-8"))
    names = {item["sta_id"]: item["sta_name"] for item in index["stations"]}
    departures = []
    for code in names:
        path = directory / f"{code}.json"
        if not path.exists():
            continue
        content = json.loads(path.read_text(encoding="utf-8"))
        if not content:  # stasiun ditandai tidak tersedia
            continue
        for item in content["schedules"]:
            departures.append(
                Departure(
                    station_code=code,
                    train_no=item["train_id"],
                    line_code=item["lineCode"],
                    line_name=item["ka_name"].title(),
                    destination=item["dest"],
                    time=item["time_est"][:5],
                )
            )
    return names, departures


def station_slug(name: str) -> str:
    """Nama stasiun → id stasiun aplikasi ('BOJONG INDAH' → 'KRL-BOJONG-INDAH')."""
    return "KRL-" + re.sub(r"[^A-Z0-9]+", "-", name.upper()).strip("-")


def map_stations(names: dict[str, str], app_station_ids: set[str]) -> dict[str, str]:
    """Kode stasiun KAI → id stasiun aplikasi; yang tidak ada di aplikasi dilewati."""
    mapping = {}
    for code, name in names.items():
        station_id = STATION_ALIASES.get(code) or station_slug(name)
        if station_id in app_station_ids:
            mapping[code] = station_id
    return mapping


def service_minute(time: str) -> int:
    """Menit dalam hari layanan (00.15 dihitung sesudah 23.59)."""
    hours, minutes = (int(part) for part in time.split(":"))
    minute = hours * 60 + minutes
    return minute + 24 * 60 if minute < SERVICE_DAY_START_MIN else minute


def last_train_keys(departures: list[Departure]) -> set[tuple[str, str, str, str]]:
    """Kereta terakhir per (stasiun, jalur, tujuan): kunci (stasiun, jalur, tujuan, KA)."""
    latest: dict[tuple[str, str, str], Departure] = {}
    for dep in departures:
        key = (dep.station_code, dep.line_code, dep.destination)
        current = latest.get(key)
        if current is None or service_minute(dep.time) > service_minute(current.time):
            latest[key] = dep
    return {(*key, dep.train_no) for key, dep in latest.items()}


def schedule_rows(
    departures: list[Departure],
    mapping: dict[str, str],
    station_names: dict[str, str],
    line_colors: dict[str, str],
) -> list[tuple]:
    """Baris tabel `train_schedules` (urut stasiun lalu jam layanan)."""
    last = last_train_keys(departures)
    rows = []
    ordered = sorted(
        (d for d in departures if d.station_code in mapping),
        key=lambda d: (mapping[d.station_code], service_minute(d.time), d.train_no),
    )
    for dep in ordered:
        line_id = f"KRL-{dep.line_code}"
        is_last = (
            dep.station_code,
            dep.line_code,
            dep.destination,
            dep.train_no,
        ) in last
        rows.append(
            (
                dep.train_no,
                OPERATOR,
                line_id,
                dep.line_name,
                line_colors.get(line_id, "#808080"),
                mapping[dep.station_code],
                station_names[mapping[dep.station_code]],
                dep.destination,
                dep.time,
                None,
                int(is_last),
            )
        )
    return rows


def write_schedules(db_path: Path, snapshot_dir: Path) -> dict[str, int]:
    """Ganti isi `train_schedules` di DB aset dengan snapshot. Kembalikan ringkasan."""
    names, departures = load_snapshot(snapshot_dir)
    with sqlite3.connect(db_path) as db:
        stations = dict(
            db.execute(
                "SELECT id, name FROM stations_haltes WHERE type = 'TRAIN_STATION'"
            )
        )
        colors = _line_colors(db)
        mapping = map_stations(names, set(stations))
        rows = schedule_rows(departures, mapping, stations, colors)
        db.execute("DELETE FROM train_schedules")
        db.executemany(
            "INSERT INTO train_schedules (trainNo, operator, lineId, lineName, colorHex, "
            "stationId, stationName, destination, departureTime, platform, isLastTrain) "
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
            rows,
        )
        _write_source(db, snapshot_dir)
    skipped = sorted({d.station_code for d in departures} - set(mapping))
    return {
        "rows": len(rows),
        "stations": len(mapping),
        "skipped_stations": len(skipped),
    }


def _line_colors(db: sqlite3.Connection) -> dict[str, str]:
    """Warna jalur dari `transit_routes` (id 'KRL-B:123' → 'KRL-B'), sama dengan peta."""
    colors: dict[str, str] = {}
    for route_id, color in db.execute(
        "SELECT id, colorHex FROM transit_routes WHERE id LIKE 'KRL-%'"
    ):
        colors.setdefault(route_id.split(":")[0], color)
    return colors


def _write_source(db: sqlite3.Connection, snapshot_dir: Path) -> None:
    """Catat sumber, lisensi, dan tanggal snapshot (ditampilkan di aplikasi)."""
    db.execute(
        "CREATE TABLE IF NOT EXISTS data_sources (name TEXT NOT NULL PRIMARY KEY, "
        "attribution TEXT NOT NULL, license TEXT NOT NULL, snapshotDate TEXT NOT NULL)"
    )
    db.execute(
        "INSERT OR REPLACE INTO data_sources VALUES (?, ?, ?, ?)",
        (SOURCE_NAME, SOURCE_ATTRIBUTION, SOURCE_LICENSE, snapshot_date(snapshot_dir)),
    )


def snapshot_date(snapshot_dir: Path) -> str:
    """Tanggal rekaman terbaru snapshot (YYYY-MM-DD) dari README; kosong bila tidak ada."""
    readme = snapshot_dir / "README.md"
    if not readme.exists():
        return ""
    match = re.search(
        r"latest source-record timestamp is \*\*(\d{4}-\d{2}-\d{2})",
        readme.read_text("utf-8"),
    )
    return match.group(1) if match else ""


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--download", action="store_true", help="unduh snapshot dulu")
    parser.add_argument("--snapshot", type=Path, default=DEFAULT_SNAPSHOT_DIR)
    parser.add_argument("--db", type=Path, default=DEFAULT_DB_PATH)
    args = parser.parse_args()
    if args.download:
        download_snapshot(args.snapshot)
    summary = write_schedules(args.db, args.snapshot)
    print(
        f"{summary['rows']} keberangkatan di {summary['stations']} stasiun "
        f"({summary['skipped_stations']} stasiun snapshot tidak ada di jaringan aplikasi)."
    )


if __name__ == "__main__":
    main()
