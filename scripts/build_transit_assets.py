"""Bangun aset data transit RouteIn: Transjakarta (GTFS) + kereta (OpenStreetMap).

Contoh (dari root proyek):
    python -m scripts.build_transit_assets --download
    python -m scripts.build_transit_assets              # pakai file di data/raw/
    python -m scripts.build_transit_assets --no-rail    # Transjakarta saja

Keluaran:
    app/src/main/assets/transit/transit_routes.geojson
    app/src/main/assets/transit/transit_stops.geojson
    app/src/main/assets/transit/routein_transit.db
    app/src/main/assets/transit/search_index.json
    data/processed/network.json
"""

import argparse
from pathlib import Path

import httpx

from backend.routing.models import RAIL_MODES
from scripts.transit.gtfs import GtfsFeed, read_feed
from scripts.transit.network import build_segments, build_variants, used_stop_ids
from scripts.transit.osm_rail import build_rail_data, download_osm_rail, load_osm_rail
from scripts.transit.search_index import build_search_index, write_search_index
from scripts.transit.writers import (
    walk_transfers,
    write_network_json,
    write_routes_geojson,
    write_sqlite,
    write_stops_geojson,
)

GTFS_URL = "https://files.mobilitydatabase.org/mdb-1909/latest.zip"
DEFAULT_GTFS_PATH = Path("data/raw/transjakarta_gtfs.zip")
DEFAULT_OSM_RAIL_PATH = Path("data/raw/osm_rail.json")
DEFAULT_ASSETS_DIR = Path("app/src/main/assets/transit")
DEFAULT_NETWORK_PATH = Path("data/processed/network.json")
DOWNLOAD_TIMEOUT_SECONDS = 60.0


def download_gtfs(path: Path) -> None:
    """Unduh GTFS Transjakarta terbaru dari Mobility Database."""
    path.parent.mkdir(parents=True, exist_ok=True)
    response = httpx.get(
        GTFS_URL, follow_redirects=True, timeout=DOWNLOAD_TIMEOUT_SECONDS
    )
    response.raise_for_status()
    path.write_bytes(response.content)
    print(f"GTFS diunduh: {path} ({len(response.content) / 1_000_000:.1f} MB)")


def _merge_rail(feed: GtfsFeed, osm_rail_path: Path) -> tuple[list, list]:
    """Tambahkan stasiun, rute, dan bentuk jalur kereta ke `feed`.

    Mengembalikan (varian kereta, segmen kereta).
    """
    rail = build_rail_data(load_osm_rail(osm_rail_path))
    feed.stops.update(rail.stops)
    feed.routes.update(rail.routes)
    feed.shapes.update(rail.shapes)
    return rail.variants, rail.segments


def build(
    gtfs_path: Path,
    assets_dir: Path,
    network_path: Path,
    osm_rail_path: Path | None = None,
) -> None:
    """Jalankan seluruh pengolahan dan tulis semua keluaran.

    `osm_rail_path=None` → hanya Transjakarta (dipakai test).
    """
    feed = read_feed(gtfs_path)
    variants = build_variants(feed)
    segments = build_segments(feed, variants)
    if osm_rail_path is not None:
        rail_variants, rail_segments = _merge_rail(feed, osm_rail_path)
        variants += rail_variants
        segments += rail_segments
    walks = walk_transfers(feed, used_stop_ids(variants))

    write_routes_geojson(assets_dir / "transit_routes.geojson", feed, variants)
    write_stops_geojson(assets_dir / "transit_stops.geojson", feed, variants)
    write_sqlite(assets_dir / "routein_transit.db", feed, variants, segments, walks)
    write_network_json(network_path, feed, variants, segments)
    search_entries = build_search_index(feed, variants)
    write_search_index(assets_dir / "search_index.json", search_entries)

    rail_count = sum(1 for v in variants if v.mode in RAIL_MODES)
    print(
        f"{len(variants)} varian rute ({rail_count} kereta), "
        f"{len(used_stop_ids(variants))} halte/stasiun, {len(segments)} segmen, "
        f"{len(walks)} pasangan transfer jalan kaki"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--gtfs", type=Path, default=DEFAULT_GTFS_PATH)
    parser.add_argument("--osm-rail", type=Path, default=DEFAULT_OSM_RAIL_PATH)
    parser.add_argument("--no-rail", action="store_true", help="tanpa data kereta")
    parser.add_argument(
        "--download", action="store_true", help="unduh GTFS dan data OSM dulu"
    )
    parser.add_argument("--assets-dir", type=Path, default=DEFAULT_ASSETS_DIR)
    parser.add_argument("--network", type=Path, default=DEFAULT_NETWORK_PATH)
    args = parser.parse_args()

    if args.download:
        download_gtfs(args.gtfs)
        if not args.no_rail:
            download_osm_rail(args.osm_rail)
    if not args.no_rail and not args.osm_rail.exists():
        parser.error(f"{args.osm_rail} belum ada; jalankan dengan --download")

    osm_rail_path = None if args.no_rail else args.osm_rail
    build(args.gtfs, args.assets_dir, args.network, osm_rail_path)


if __name__ == "__main__":
    main()
