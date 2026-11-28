"""Bangun aset data transit RouteIn dari GTFS Transjakarta (tahap 1).

Contoh (dari root proyek):
    python -m scripts.build_transit_assets --download
    python -m scripts.build_transit_assets --gtfs data/raw/transjakarta_gtfs.zip

Keluaran:
    app/src/main/assets/transit/transit_routes.geojson
    app/src/main/assets/transit/transit_stops.geojson
    app/src/main/assets/transit/routein_transit.db
    data/processed/network.json
"""

import argparse
from pathlib import Path

import httpx

from scripts.transit.gtfs import read_feed
from scripts.transit.network import build_segments, build_variants, used_stop_ids
from scripts.transit.writers import (
    walk_transfers,
    write_network_json,
    write_routes_geojson,
    write_sqlite,
    write_stops_geojson,
)

GTFS_URL = "https://files.mobilitydatabase.org/mdb-1909/latest.zip"
DEFAULT_GTFS_PATH = Path("data/raw/transjakarta_gtfs.zip")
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


def build(gtfs_path: Path, assets_dir: Path, network_path: Path) -> None:
    """Jalankan seluruh pengolahan dan tulis semua keluaran."""
    feed = read_feed(gtfs_path)
    variants = build_variants(feed)
    segments = build_segments(feed, variants)
    walks = walk_transfers(feed, used_stop_ids(variants))

    write_routes_geojson(assets_dir / "transit_routes.geojson", feed, variants)
    write_stops_geojson(assets_dir / "transit_stops.geojson", feed, variants)
    write_sqlite(assets_dir / "routein_transit.db", feed, variants, segments, walks)
    write_network_json(network_path, feed, variants, segments)

    print(
        f"{len(feed.routes)} rute GTFS → {len(variants)} varian (rute × arah), "
        f"{len(used_stop_ids(variants))} halte, {len(segments)} segmen, "
        f"{len(walks)} pasangan transfer jalan kaki"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--gtfs", type=Path, default=DEFAULT_GTFS_PATH)
    parser.add_argument("--download", action="store_true", help="unduh GTFS dulu")
    parser.add_argument("--assets-dir", type=Path, default=DEFAULT_ASSETS_DIR)
    parser.add_argument("--network", type=Path, default=DEFAULT_NETWORK_PATH)
    args = parser.parse_args()

    if args.download:
        download_gtfs(args.gtfs)
    build(args.gtfs, args.assets_dir, args.network)


if __name__ == "__main__":
    main()
