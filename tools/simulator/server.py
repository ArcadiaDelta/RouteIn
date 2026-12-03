"""Server simulasi RouteIn: peta di browser + mesin rute Python.

Menampilkan gaya peta dan aset transit yang **sama** dengan aplikasi Android
(`app/src/main/assets/`), lalu menjawab `POST /route` memakai mesin rute Python
pada `data/processed/network.json`. Hanya modul standar Python (tanpa uvicorn).

Jalankan dari root proyek:
    python -m tools.simulator.server            # akses ke halte: perkiraan haversine
    python -m tools.simulator.server --live     # akses: OSRM + proxy lalu lintas
Lalu buka http://127.0.0.1:8765
"""

import argparse
import asyncio
import json
from http import HTTPStatus
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any
from urllib.parse import parse_qs, urlsplit

from pydantic import ValidationError

from backend.routing.access import (
    AccessProvider,
    HaversineAccessProvider,
    LiveAccessProvider,
    create_http_client,
)
from backend.routing.api import (
    RouteRequest,
    RouteResponse,
    departure_hour,
    to_itinerary_out,
)
from backend.routing.fares import FareConfig
from backend.routing.graph import TransitGraph, build_graph, load_network
from backend.routing.planner import Point, plan_trip
from backend.routing.weights import TripContext
from scripts.transit.search_index import load_search_index, prepare, search

HOST = "127.0.0.1"  # hanya bisa dibuka dari laptop ini
DEFAULT_PORT = 8765
ROOT = Path(__file__).resolve().parents[2]
NETWORK_PATH = ROOT / "data/processed/network.json"
ASSETS_DIR = ROOT / "app/src/main/assets"
PAGE_PATH = Path(__file__).with_name("index.html")
SEARCH_INDEX_PATH = ASSETS_DIR / "transit/search_index.json"
MAX_BODY_BYTES = 10_000
MAX_QUERY_LENGTH = 100
SEARCH_LIMIT = 8

# Hanya file-file ini yang boleh diminta browser (tidak bisa membaca file lain).
STATIC_FILES = {
    "/": (PAGE_PATH, "text/html; charset=utf-8"),
    "/style.json": (
        ASSETS_DIR / "styles/style_online_openfreemap.json",
        "application/json",
    ),
    "/transit_routes.geojson": (
        ASSETS_DIR / "transit/transit_routes.geojson",
        "application/json",
    ),
    "/transit_stops.geojson": (
        ASSETS_DIR / "transit/transit_stops.geojson",
        "application/json",
    ),
}


class RouteSimulator:
    """Graf dan indeks pencarian dimuat sekali, lalu dipakai semua permintaan."""

    def __init__(
        self, network_path: Path, live: bool, search_path: Path | None = None
    ) -> None:
        self.graph: TransitGraph = build_graph(*load_network(network_path))
        self.live = live
        entries = load_search_index(search_path) if search_path else []
        self.search_entries = prepare(entries)

    def search(self, query: str) -> list[dict[str, Any]]:
        """Pencarian lokal (acuan perilaku untuk aplikasi), hasil siap jadi JSON."""
        return [
            {
                "id": e.entry_id,
                "type": e.type,
                "name": e.name,
                "mode": e.mode,
                "group": e.group,
                "lat": e.lat,
                "lon": e.lon,
                "color": e.color,
            }
            for e in search(self.search_entries, query, SEARCH_LIMIT)
        ]

    def find_routes(self, request: RouteRequest) -> RouteResponse:
        """Jalankan planner untuk satu permintaan (seperti endpoint /route)."""
        return asyncio.run(self._find_routes(request))

    async def _find_routes(self, request: RouteRequest) -> RouteResponse:
        origin = Point(request.origin.lat, request.origin.lon)
        destination = Point(request.destination.lat, request.destination.lon)
        trip = TripContext(
            departure_hour(request.depart_at), FareConfig(), self.graph.rail_between
        )
        if self.live:
            # Klien HTTP dibuat per permintaan karena tiap permintaan punya event
            # loop sendiri (asyncio.run). Cukup untuk alat demo.
            async with create_http_client() as client:
                return await self._plan(
                    origin, destination, trip, LiveAccessProvider(client)
                )
        return await self._plan(origin, destination, trip, HaversineAccessProvider())

    async def _plan(
        self,
        origin: Point,
        destination: Point,
        trip: TripContext,
        access: AccessProvider,
    ) -> RouteResponse:
        itineraries = await plan_trip(self.graph, origin, destination, trip, access)
        return RouteResponse(
            itineraries=[
                to_itinerary_out(it, self.graph, origin, destination)
                for it in itineraries
            ]
        )


def make_handler(simulator: RouteSimulator) -> type[BaseHTTPRequestHandler]:
    """Buat kelas handler HTTP yang memakai `simulator` yang sudah dimuat."""

    class Handler(BaseHTTPRequestHandler):
        def do_GET(self) -> None:
            url = urlsplit(self.path)
            if url.path == "/search":
                query = parse_qs(url.query).get("q", [""])[0][:MAX_QUERY_LENGTH]
                body = json.dumps(simulator.search(query), ensure_ascii=False)
                self._send(HTTPStatus.OK, body.encode(), "application/json")
                return
            entry = STATIC_FILES.get(url.path)
            if entry is None:
                self._send(HTTPStatus.NOT_FOUND, b"tidak ditemukan", "text/plain")
                return
            path, content_type = entry
            self._send(HTTPStatus.OK, path.read_bytes(), content_type)

        def do_HEAD(self) -> None:
            known = self.path.split("?")[0] in STATIC_FILES
            self.send_response(HTTPStatus.OK if known else HTTPStatus.NOT_FOUND)
            self.end_headers()

        def do_POST(self) -> None:
            if self.path != "/route":
                self._send(HTTPStatus.NOT_FOUND, b"tidak ditemukan", "text/plain")
                return
            length = int(self.headers.get("Content-Length", "0"))
            if length > MAX_BODY_BYTES:
                self._send(
                    HTTPStatus.REQUEST_ENTITY_TOO_LARGE, b"terlalu besar", "text/plain"
                )
                return
            try:
                request = RouteRequest.model_validate_json(self.rfile.read(length))
            except ValidationError as error:
                body = json.dumps(
                    {"detail": error.errors(include_url=False)}, default=str
                )
                self._send(
                    HTTPStatus.UNPROCESSABLE_ENTITY, body.encode(), "application/json"
                )
                return
            response = simulator.find_routes(request)
            body = response.model_dump_json(by_alias=True).encode()
            self._send(HTTPStatus.OK, body, "application/json")

        def _send(self, status: HTTPStatus, body: bytes, content_type: str) -> None:
            self.send_response(status)
            self.send_header("Content-Type", content_type)
            self.send_header("Content-Length", str(len(body)))
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            self.wfile.write(body)

        def log_message(self, format: str, *args: object) -> None:
            # Hanya karakter ASCII: konsol Windows (cp1252) gagal mencetak "→".
            print(f"{self.command} {self.path} -> {format % args}", flush=True)

    return Handler


def main() -> None:
    parser = argparse.ArgumentParser(description="Simulasi peta dan rute RouteIn")
    parser.add_argument("--port", type=int, default=DEFAULT_PORT)
    parser.add_argument(
        "--live",
        action="store_true",
        help="akses ke halte lewat OSRM + proxy lalu lintas",
    )
    args = parser.parse_args()

    simulator = RouteSimulator(
        NETWORK_PATH, live=args.live, search_path=SEARCH_INDEX_PATH
    )
    server = ThreadingHTTPServer((HOST, args.port), make_handler(simulator))
    mode = "OSRM + proxy lalu lintas" if args.live else "perkiraan haversine (offline)"
    print(f"Simulasi siap: http://{HOST}:{args.port}  (akses: {mode})", flush=True)
    server.serve_forever()


if __name__ == "__main__":
    main()
