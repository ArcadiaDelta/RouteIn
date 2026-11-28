"""Test klien lalu lintas (proxy RouteIn) dengan httpx.MockTransport, tanpa jaringan."""

import asyncio

import httpx

from backend.routing.tomtom import (
    TRAFFIC_PROXY_FLOW_URL,
    fetch_current_speed,
    parse_current_speed,
)


def _fetch(transport: httpx.MockTransport) -> float | None:
    async def run() -> float | None:
        async with httpx.AsyncClient(transport=transport) as client:
            return await fetch_current_speed(client, -6.2, 106.8)

    return asyncio.run(run())


def test_parse_current_speed() -> None:
    assert parse_current_speed({"flowSegmentData": {"currentSpeed": 23}}) == 23.0
    assert parse_current_speed({}) is None


def test_fetch_success_without_api_key() -> None:
    seen: list[httpx.Request] = []

    def handler(request: httpx.Request) -> httpx.Response:
        seen.append(request)
        return httpx.Response(200, json={"flowSegmentData": {"currentSpeed": 7}})

    assert _fetch(httpx.MockTransport(handler)) == 7.0
    request = seen[0]
    assert str(request.url).startswith(TRAFFIC_PROXY_FLOW_URL)
    assert request.url.params["point"] == "-6.2,106.8"
    assert "key" not in request.url.params  # key disimpan di proxy, bukan di sini


def test_quota_exhausted_returns_none() -> None:
    body = {"error": "QUOTA_EXCEEDED"}
    transport = httpx.MockTransport(lambda request: httpx.Response(429, json=body))
    assert _fetch(transport) is None


def test_fetch_timeout_returns_none() -> None:
    def handler(request: httpx.Request) -> httpx.Response:
        raise httpx.ReadTimeout("timeout", request=request)

    assert _fetch(httpx.MockTransport(handler)) is None
