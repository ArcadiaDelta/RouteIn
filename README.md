<p align="center">
  <img src="docs/images/routein-logo.svg" alt="Logo RouteIn" width="120" height="120">
</p>

<h1 align="center">RouteIn</h1>

<p align="center"><b>Rute angkutan umum Jabodetabek yang dihitung langsung di HP.</b></p>

RouteIn adalah aplikasi Android untuk mencari rute gabungan jalan kaki, bus (Transjakarta, Mikrotrans, Transjabodetabek), dan kereta (KRL, MRT, LRT). Hasilnya selalu empat pilihan: tercepat, termurah, paling sedikit transit, dan paling lengang. Selain itu ada **Sleep Alarm** yang membangunkanmu sebelum halte tujuan.

Semua perhitungan rute berjalan di HP dari data yang dibundel di aplikasi, jadi tidak perlu server.

---

## Fitur

| Fitur | Status | Keterangan |
|---|---|---|
| **Pathfinder** | ✅ | Dijkstra multi-moda dengan 4 kategori rute, tarif per moda, dan batas tarif JakLingko. Bisa memilih jam berangkat lewat roda jam/menit format 24 jam. |
| **Rute Aktif** | ✅ | Garis rute di peta dipotong tepat dari halte naik sampai halte turun, ditambah label START / TRANSIT / END dan rute alternatif yang bisa diketuk. |
| **Rute favorit** | ✅ | Tombol bintang, pintasan di Pathfinder, favorit di pemilih asal–tujuan, dan halaman kelola (ganti nama/hapus). Maksimal 50 favorit. |
| **Sleep Alarm** | ✅ | GPS dibaca tiap 5 detik di latar. Alarm bunyi dan/atau getar saat masuk radius 250–2.000 m dari halte tujuan, plus layar "Bangun!" di atas layar kunci. Bisa dipasang langsung dari Rute Aktif. |
| **Perkiraan jam sibuk** | ✅ | Kalau data lalu lintas tidak ada, kecepatan kendaraan dianggap 12 km/jam pada 07:00–09:29 dan 17:00–19:59, dan 25 km/jam di luar jam itu. |
| **Peta Explore** | ✅ | MapLibre dengan peta online (OpenFreeMap) atau offline (PMTiles) dan garis paralel untuk rute yang berimpitan. |
| **Tema** | ✅ | Terang, gelap, atau ikut sistem. Splash beranimasi saat aplikasi dibuka. |
| Filter moda di peta | 🚧 | Tombol Kereta/Bus/Van baru mengubah warna. |
| **Pencarian Explore** | ✅ | Cari stasiun, halte, dan jalur langsung di HP, tahan salah ketik ("stasun mangarai" tetap ketemu Manggarai). Hasil bisa disaring per jenis. Memilih tempat menandainya di peta dan membuka tombol *Rute dari/ke sini*. Memilih jalur menyorot garisnya di peta dan menampilkan tarif serta selang kedatangan. |
| **Mode Hujan / Malam** | ✅ | **Hujan**: jalan kaki terbuka lebih dari 150 m diberi penalti 3,5× waktunya, jadi rute dengan transfer beratap (skybridge) lebih dipilih. Menyala sendiri bila curah hujan di Jabodetabek > 0,5 mm (Open-Meteo, dicek tiap 15 menit, lokasi yang dikirim hanya titik tengah Jabodetabek). **Malam**: rute yang sudah tutup pada jam berangkat tidak dipakai, sehingga hanya layanan yang masih jalan (termasuk AMARI 24 jam) yang muncul. Menyala sendiri pukul 22.30–04.30 WIB. Saklar manual selalu menang; tanda *auto* muncul saat deteksi otomatis aktif. |
| Lalu lintas langsung (OSRM, TomTom) | 🚧 | Sudah ada di mesin Python, belum dipanggil dari aplikasi. |
| **NFC cek saldo** | ✅ | Tempel kartu di layar *Cek Saldo Kartu* (tombol NFC di peta). Membaca e-Money, TapCash, Brizzi, Flazz, JakCard, dan KMT, hanya baca, tanpa top-up. Menampilkan apakah saldo cukup untuk gerbang (minimal Rp5.000) dan tarif rute yang dipilih. Perintah kartu dari dokumentasi komunitas, belum resmi dari bank; Flazz generasi lama dan sebagian Brizzi saldonya terkunci. **Belum dicoba dengan kartu fisik.** |
| **Jadwal kereta (KRL)** | ✅ | Tombol *Train Schedule* di peta: pilih stasiun, saring per jalur, keberangkatan berikutnya + KERETA TERAKHIR. Data = **snapshot** jadwal KRL per 6 Okt 2026 dari [ShioriLabs/commute](https://github.com/ShioriLabs/commute) lewat [sobat-krl-master-data](https://github.com/kangfarih/sobat-krl-master-data), lisensi **ODbL 1.0** (atribusi + share-alike; tabel `train_schedules` juga ODbL). Bukan info layanan KAI Commuter terkini. MRT/LRT belum ada jadwalnya. Isi ulang: `python -m scripts.transit.krl_schedules --download`. |
| Wilayah Yogyakarta | 🚧 | Masih tombol placeholder. |

## Data

Data jaringan ada di [`app/src/main/assets/transit/`](app/src/main/assets/transit) dan dibangun oleh [`scripts/build_transit_assets.py`](scripts/build_transit_assets.py) dari GTFS Transjakarta dan OpenStreetMap.

| Berkas | Isi |
|---|---|
| `routein_transit.db` | SQLite berisi 448 trayek, 7.997 halte/stasiun (144 di antaranya stasiun kereta), dan 92.470 sisi graf |
| `transit_routes.geojson` | Moda dan bentuk garis tiap trayek, dipakai untuk menggambar rute di peta |
| `transit_stops.geojson` | Titik halte dan stasiun |
| `search_index.json` | Indeks nama stasiun, halte, dan jalur untuk pencarian Explore |

Rincian trayek: 30 lintas KRL, MRT Jakarta, LRT Jakarta, LRT Jabodebek, 58 koridor BRT Transjakarta, 167 Mikrotrans, 102 angkutan integrasi, 36 Transjabodetabek, 25 Royaltrans, dan lain-lain.

## Arsitektur

```
Tampilan      Jetpack Compose + Material 3                  ui/
   │
Status        ViewModel + StateFlow                         ui/*/…ViewModel.kt
   │
Mesin rute    Kotlin murni, tanpa Android (bisa dites JVM)  routing/
   │
Data & peta   SQLite + GeoJSON (aset), DataStore, MapLibre  data/, map/, alarm/
```

Mesin rute Kotlin adalah port dari mesin referensi Python di [`backend/routing/`](backend/routing). Kebenarannya dicek terhadap [`tests/routing/golden/golden_cases.json`](tests/routing/golden/golden_cases.json) (62 kasus) dan terhadap keluaran Python pada data asli.

### Struktur folder

```
app/src/main/java/com/routein/app/
├── routing/          Dijkstra 4 kategori, tarif, kepadatan, akses jalan kaki/kendaraan, PolylineSlicer
├── data/transit/     Memuat routein_transit.db + GeoJSON menjadi graf (sekali untuk seluruh aplikasi)
├── data/favorites/   Aturan & penyimpanan rute favorit (DataStore)
├── data/local/       Preferensi (tema, dll.)
├── alarm/            Sleep Alarm: aturan, layanan GPS latar, layar "Bangun!"
├── map/              Gaya peta, lapisan rute, palet warna terang/gelap
└── ui/
    ├── pathfinder/   Layar Pathfinder, pemilih jam, favorit
    ├── route/        Rute Aktif
    ├── alarm/        Layar Sleep Alarm
    ├── explore/      Peta Explore
    ├── settings/     Pengaturan
    ├── splash/       Splash beranimasi
    └── theme/        Warna, tipografi, mode terang/gelap

backend/routing/      Mesin rute referensi (Python) + endpoint FastAPI POST /route
scripts/              Pipeline data: GTFS + OSM → aset transit
tools/simulator/      Peta + rute di browser memakai mesin Python
tests/                Tes Python (routing, pipeline data, simulator) + golden case
docs/Blueprint.md     Spesifikasi lengkap aplikasi
```

## Menjalankan aplikasi Android

Kebutuhan: Android Studio (JDK bawaan Android Studio), Android SDK 36. HP atau emulator minimal Android 8.0 (API 26).

1. Buka folder repo ini di Android Studio, tunggu Gradle sync selesai.
2. Pilih perangkat, lalu tekan **Run**.

Atau lewat terminal:

```powershell
.\gradlew.bat assembleDebug
```

APK-nya ada di `app/build/outputs/apk/debug/app-debug.apk`.

### Tes Kotlin

```powershell
.\gradlew.bat :app:testDebugUnitTest
```

Isi tes ini:
- **`GoldenCasesTest`**: 62 kasus golden, mencakup kandidat halte, perkiraan jam sibuk, 4 kategori rute, tarif, mode hujan, dan mode malam.
- **`RealNetworkTest`**: rute di data asli valid dan cepat, mode malam hanya memakai rute yang masih beroperasi, dan (opsional) dibandingkan dengan keluaran Python lewat variabel lingkungan `ROUTEIN_PY_EXPECTED`.
- **`PlaceSearchTest`**: urutan hasil pencarian harus sama persis dengan acuan Python di [`tests/scripts/golden/search_golden.json`](tests/scripts/golden/search_golden.json).
- **`PolylineSlicerTest`**, **`PeakHourEstimateTest`**, **`FavoriteRoutesTest`**, **`SleepAlarmRulesTest`**, **`LineBoundsTest`**, **`SmartModeDetectorTest`**, **`CardProtocolsTest`** (pembacaan saldo tiap jenis kartu dengan kartu tiruan), **`TrainSchedulesTest`**.

### Mencoba Sleep Alarm di emulator

Posisi GPS emulator bisa dipalsukan untuk melihat alarm berbunyi:

```powershell
adb emu geo fix 106.8502 -6.2370
```

Perintah di atas menaruh posisi ±3 km dari Manggarai, jadi alarm belum berbunyi. Perintah berikut menaruh posisi ±500 m dari Manggarai, dan alarm berbunyi kalau radiusnya 750 m:

```powershell
adb emu geo fix 106.8502 -6.2145
```

## Mesin rute Python & skrip data

Kebutuhan: Python 3.11+.

```powershell
python -m venv .venv
```
```powershell
.venv\Scripts\pip install -r requirements-dev.txt
```

| Perintah | Fungsi |
|---|---|
| `.venv\Scripts\python -m pytest` | Semua tes Python (282 tes) |
| `.venv\Scripts\python -m scripts.build_transit_assets --download` | Unduh GTFS + data OSM lalu bangun ulang aset transit |
| `.venv\Scripts\python -m tools.simulator.server` | Simulator peta dan rute di browser, buka http://127.0.0.1:8765 |
| `.venv\Scripts\python -m tools.simulator.server --live` | Simulator dengan akses lewat OSRM dan lalu lintas langsung |

Golden case dibuat ulang dengan [`tests/routing/golden/make_golden_cases.py`](tests/routing/golden/make_golden_cases.py). Setelah golden case berubah, jalankan tes Python **dan** tes Kotlin supaya kedua mesin tetap sama.

Hal yang sama berlaku untuk pencarian. Kalau aturan pencarian atau `search_index.json` berubah, buat ulang golden-nya dengan `.venv\Scripts\python -m tests.scripts.golden.make_search_golden`.

## Teknologi

- **Android:** Kotlin 2.1, Jetpack Compose (BOM 2024.12), Material 3, MapLibre Android 13.7, DataStore, AGP 9.5.
- **Python:** FastAPI, httpx, pytest, ruff. networkx hanya dipakai di tes untuk memvalidasi Dijkstra.
- **Sumber data:** GTFS Transjakarta (Mobility Database), OpenStreetMap, OpenFreeMap / Protomaps.

## Alur kerja Git

- Fitur baru dibuat di branch sendiri (`feat/…`, `fix/…`, `ui/…`), lalu masuk ke `main` lewat pull request.
- Jangan commit `local.properties`, `.venv/`, `data/raw/`, atau berkas pengaturan pribadi IDE.
