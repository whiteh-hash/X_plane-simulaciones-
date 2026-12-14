# Asset Audit — Vertil Flight (X_plane)

## 1. 3D GLB Models (`app/src/main/assets/aircraft/`)

All 8 GLB assets are embedded glTF 2.0 binaries validated by `tools/verify_glb_assets.py` (structure, accessors, triangle index bounds, embedded images, and SHA-256 checksums):

| File | Role | Meshes | Triangles | Embedded Textures | Nose Axis (`glTF`) | Engine Yaw Offset | SHA-256 |
|---|---|---:|---:|---:|---|---|---|
| `high-wing-bush-plane.glb` | Cessna 172 Skyhawk | 1 | 19,406 | 3 (`2048x2048` JPEG) | `-Z` | `0°` | `1fb22747327b36b17fd3f891c87ecdd8a4098d861b142341de61f8799765c026` |
| `vintage-propeller-airliner.glb` | Beechcraft King Air 350 | 1 | 19,366 | 3 (`2048x2048` JPEG) | `+Z` | `180°` | `1508b27562255ab9821abb7b7670b2ec50d78c381b92dd508bc5048c3e2fb6f9` |
| `regional-jet-airliner.glb` | Embraer E175 | 1 | 19,764 | 3 (`2048x2048` JPEG) | `+Z` | `180°` | `0eb925596acb24c3bc69f737fe3b03a5ca1b365b13414122165ad4ef9c2dc80e` |
| `commercial-passenger-airliner.glb` | Airbus A320neo | 1 | 19,904 | 3 (`2048x2048` JPEG) | `+Z` | `180°` | `7879df691d2288595d30cabe6e56449d31c0859ee3831d5d326d4faf8de82011` |
| `airport-terminal.glb` | Airport Terminal Building | 1 | 18,626 | 3 (`2048x2048` JPEG) | N/A | Grounded via `-minY * scale` | `038209ebd464b709d665e76569f89035743979eea4936866eb9be7b54a24effe` |
| `airport-control-tower.glb` | ATC Control Tower | 1 | 19,166 | 3 (`2048x2048` JPEG) | N/A | Grounded via `-minY * scale` | `8264c7de19ba511a50103a883a0e47341d4d5134a4ffe5cc061cbd4ca65c8c01` |
| `palm-tree.glb` | Caribbean Palm Scenery | 1 | 19,100 | 3 (`2048x2048` JPEG) | N/A | Grounded via `-minY * scale` | `02ff8775fc742e86dc514d2331525404cd541b4cd3ce8aed443f2046da91c203` |
| `airliner-cockpit.glb` | Interior Cockpit (`CABINA`) | 1 | 18,896 | 3 (`2048x2048` JPEG) | `+Z` (windshield) | `180°` | `0bea44b8cb52ac2f43a23b5f241d94eca19ed3ed104c4d00511292f1600745f9` |

### Memory & Performance Budgeting (2–3 GB RAM Targets)
- `GlbMesh` uploads interleaved `POSITION` + `NORMAL` + `TEXCOORD_0` (8 floats/vertex) to GPU `GL_ARRAY_BUFFER` and uses 16-bit `GL_UNSIGNED_SHORT` `GL_ELEMENT_ARRAY_BUFFER` (`max vertices <= 30,400 < 65,535`).
- Texture decoding via `BitmapFactory.Options.inSampleSize` scales embedded `2048x2048` textures down per `GraphicsQuality`:
  - `LOW`: max `512px` (`inSampleSize = 4`)
  - `MEDIUM`: max `1024px` (`inSampleSize = 2`)
  - `HIGH`: max `2048px` (`inSampleSize = 1`)
- Aircraft meshes load on demand (`loadAircraftOnDemand`) rather than caching all 4 heavy aircraft models simultaneously in VRAM/RAM.
- Airport scenery uses distance culling (`26 km` draw radius) and limits palm instance counts by graphics profile.

## 2. Geography & Airport Data (`HaitiGeography.kt`)
- **Coastline & Islands**: Haiti mainland polygon, Île de la Gonâve, and Île de la Tortue derived from Natural Earth 1:50m public domain boundaries, projected onto local metric coordinates centered near `19.00°N, 72.35°W`.
- **Airports (8 Locations)**:
  - `MTPP` — Port-au-Prince (Toussaint Louverture Intl)
  - `MTCH` — Cap-Haïtien (Hugo Chávez Intl)
  - `MTJA` — Jacmel
  - `MTCA` — Les Cayes (Antoine-Simon)
  - `MTJE` — Jérémie
  - `MTPX` — Port-de-Paix
  - `GONA` — Gonaïves
  - `HIN` — Hinche

## 3. UI & Typography Assets
- **Fonts (`res/font/`)**: Bundled `Rajdhani`, `Inter`, and `JetBrains Mono` `.ttf` files.
- **Launcher Icon**: Custom adaptive foreground (`res/drawable/img_launcher_emblem.png`) and background (`#091D36`) across `mdpi`–`xxxhdpi`.
- **Hangar Hero Backdrop**: `res/drawable/img_vertil_hero.png`.

## 4. Known Runtime Verification Boundaries
- In the cloud build environment, no physical Android device, GPU emulator, or `adb` daemon is present, so visual OpenGL ES frame rendering and real-device FPS benchmarks must be run on an Android device/emulator with the generated APK.
