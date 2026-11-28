"""GTFS mini buatan sendiri untuk test skrip data (tanpa internet).

Isinya:
- Rute "1" (BRT, merah): A → B → C (arah 0) dan C → B → A (arah 1), headway
  5 dan 10 menit (median 7,5), tarif Rp3.500, dengan shape.
- Rute "JAK.01" (Mikrotrans): C → D, tanpa frequencies (headway default),
  tarif Rp0, tanpa shape.
- Halte B1 berjarak ~110 m dari B (beda peron, induk "ST-B") → transfer jalan kaki.
- Perjalanan "1-L02" lebih pendek (A → B) dan tidak boleh terpilih sebagai wakil.
"""

import zipfile
from pathlib import Path

import pytest

FILES = {
    "routes.txt": [
        "route_id,route_short_name,route_long_name,route_desc,route_type,route_color,route_text_color",
        "1,1,Blok A - Blok C,BRT,3,d22630,FFFFFF",
        "JAK.01,JAK.01,Blok C - Blok D,Mikrotrans,3,,",
    ],
    "stops.txt": [
        "stop_id,stop_name,stop_lat,stop_lon,location_type,parent_station",
        "A,Halte A,-6.2000,106.8000,0,",
        "B,Halte B,-6.2100,106.8000,0,ST-B",
        "B1,Halte B Peron 2,-6.2100,106.8010,0,ST-B",
        "ST-B,Stasiun B,-6.2100,106.8005,1,",
        "C,Halte C,-6.2200,106.8000,0,",
        "D,Halte D,-6.2300,106.8100,0,",
    ],
    "trips.txt": [
        "route_id,service_id,trip_id,direction_id,shape_id",
        "1,HK,1-L01,0,SH1",
        "1,HK,1-L02,0,SH1",
        "1,HK,1-R01,1,",
        "JAK.01,HK,JAK.01-L01,0,",
    ],
    "stop_times.txt": [
        "trip_id,arrival_time,departure_time,stop_id,stop_sequence",
        "1-L01,05:00:00,05:00:10,A,0",
        "1-L01,05:04:00,05:04:10,B,1",
        "1-L01,05:09:00,05:09:10,C,2",
        "1-L02,06:00:00,06:00:10,A,0",
        "1-L02,06:04:00,06:04:10,B,1",
        "1-R01,05:00:00,05:00:10,C,0",
        "1-R01,05:05:00,05:05:10,B,1",
        "1-R01,05:09:00,05:09:10,A,2",
        "JAK.01-L01,24:30:00,24:30:00,C,0",
        "JAK.01-L01,24:30:00,24:30:00,D,1",
    ],
    "frequencies.txt": [
        "trip_id,start_time,end_time,headway_secs,exact_times",
        "1-L01,05:00:00,22:00:00,300,0",
        "1-R01,05:00:00,22:00:00,600,0",
    ],
    "shapes.txt": [
        "shape_id,shape_pt_lat,shape_pt_lon,shape_pt_sequence",
        "SH1,-6.2000,106.8000,1",
        "SH1,-6.2050,106.8000000001,2",
        "SH1,-6.2100,106.8000,3",
        "SH1,-6.2150,106.8020,4",
        "SH1,-6.2200,106.8000,5",
    ],
    "fare_attributes.txt": [
        "fare_id,price,currency_type,payment_method,transfers,agency_id",
        "FP,3500,IDR,0,,Tije",
        "GR,0,IDR,0,,Tije",
    ],
    "fare_rules.txt": [
        "fare_id,route_id,origin_id,destination_id,contains_id",
        "FP,1,,,",
        "GR,JAK.01,,,",
    ],
}


@pytest.fixture
def mini_gtfs(tmp_path: Path) -> Path:
    """File zip GTFS mini di folder sementara."""
    path = tmp_path / "mini_gtfs.zip"
    with zipfile.ZipFile(path, "w") as archive:
        for name, lines in FILES.items():
            # BOM di awal seperti yang sering ada di file GTFS asli.
            archive.writestr(name, "﻿" + "\n".join(lines) + "\n")
    return path
