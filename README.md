# Whicons Changer (Android)

Minimal-resource Android app for changing individual app icons using icons extracted from `Whicons v26.0.1.apk`.

## Features
- **8,031 white icons** + **36,517 app-filter auto-matches** packaged as uncompressed `assets/` for zero-decompression `mmap` access.
- **Minimal resource footprint**: Pure Android SDK (no AndroidX/Compose/third-party runtime bloat), 0 permissions, 0 background services, bounded `LruCache` cleared on backgrounding, and direct target-app `PendingIntent` launches.
- **Two placement modes**:
  - **1×1 Home Screen Widget (No Badge)**: Supports dark plates (`Squircle`, `Circle`, `Frosted`) or transparent (`None`), optional widget label, and live pin-dialog preview.
  - **Pinned Shortcut**: Renders onto an opaque dark adaptive plate so white icons remain crisp on any launcher theme.
- **Always-dark OLED UI**: Uses `android:Theme.Material.NoActionBar` with `forceDarkAllowed=false` so system light mode never washes out white icons.

## Build
```bash
./gradlew assembleRelease
```
To re-extract icons from `Whicons v26.0.1.apk` placed in the project root:
```bash
python3 tools/extract_whicons.py
```
