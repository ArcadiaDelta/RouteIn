"""Kecepatan lalu lintas saat ini di satu titik, lewat proxy RouteIn.

Sesuai Blueprint RouteIn (§1.2, §7.3), aplikasi tidak memanggil TomTom langsung,
tetapi lewat proxy Cloudflare Worker milik tim (`/flow?point=lat,lon`). Proxy
itu menyimpan API key TomTom dan punya cache 3 menit sendiri, jadi di sini
**tidak perlu API key** sama sekali. Respons proxy sama dengan respons TomTom
Flow Segment Data (`flowSegmentData.currentSpeed`).

Kuota `/flow` sekitar 2.500 permintaan per hari untuk seluruh tim, jadi klien ini
hanya dipanggil untuk akses berkendara dan hasilnya di-cache 2 menit.
"""

from typing import Any

import httpx

TRAFFIC_PROXY_FLOW_URL = "https://routein-traffic-proxy.arcadiadelta.workers.dev/flow"


def parse_current_speed(data: dict[str, Any]) -> float | None:
    """Ambil `currentSpeed` (km/jam) dari respons, atau None bila tidak valid."""
    try:
        return float(data["flowSegmentData"]["currentSpeed"])
    except (KeyError, TypeError, ValueError):
        return None


async def fetch_current_speed(
    client: httpx.AsyncClient, lat: float, lon: float
) -> float | None:
    """Kecepatan saat ini di ruas jalan terdekat dari (lat, lon), dalam km/jam.

    Mengembalikan None bila permintaan gagal, termasuk bila kuota proxy habis
    (HTTP 429); pemanggil lalu menandai akses sebagai `traffic_unknown`.
    """
    params = {"point": f"{lat},{lon}"}
    try:
        response = await client.get(TRAFFIC_PROXY_FLOW_URL, params=params)
        response.raise_for_status()
        data = response.json()
    except (httpx.HTTPError, ValueError):
        return None
    return parse_current_speed(data)
