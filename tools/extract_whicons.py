#!/usr/bin/env python3
"""
Extract white icons and appfilter mappings from Whicons v26.0.1.apk
into app/src/main/assets/ for minimal-overhead runtime loading.
"""

import os
import re
import shutil
import subprocess
import sys
import xml.etree.ElementTree as ET
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
APK_PATH = ROOT / "Whicons v26.0.1.apk"
ASSETS_DIR = ROOT / "app" / "src" / "main" / "assets"
ICONS_DIR = ASSETS_DIR / "icons"

AAPT2_CANDIDATES = [
    "/usr/bin/aapt2",
    str(Path.home() / ".android-sdk/build-tools/34.0.0/aapt2"),
    str(Path.home() / ".android-sdk/build-tools/33.0.1/aapt2"),
    "/opt/android-sdk/build-tools/36.0.0/aapt2",
    "/opt/android-sdk/build-tools/35.0.0/aapt2",
    "/opt/android-sdk/build-tools/34.0.0/aapt2",
]


def find_aapt2() -> str:
    which = shutil.which("aapt2")
    if which:
        return which
    for candidate in AAPT2_CANDIDATES:
        if os.path.isfile(candidate) and os.access(candidate, os.X_OK):
            return candidate
    raise FileNotFoundError("Could not locate aapt2 binary")


def parse_drawable_resources(aapt2_bin: str, apk_path: Path) -> dict[str, str]:
    proc = subprocess.run(
        [aapt2_bin, "dump", "resources", str(apk_path)],
        check=True,
        capture_output=True,
        text=True,
    )
    drawables: dict[str, list[str]] = {}
    in_drawable = False
    cur_name: str | None = None

    for line in proc.stdout.splitlines():
        type_match = re.match(r"^\s+type\s+(\S+)", line)
        if type_match:
            in_drawable = type_match.group(1) == "drawable"
            cur_name = None
            continue
        if not in_drawable:
            continue
        res_match = re.match(r"^\s+resource\s+0x[0-9a-f]+\s+drawable/([^\s]+)", line)
        if res_match:
            cur_name = res_match.group(1)
            drawables.setdefault(cur_name, [])
            continue
        if cur_name and "(file)" in line:
            file_match = re.search(r"\(file\)\s+(res/[^\s]+)", line)
            if file_match:
                drawables[cur_name].append(file_match.group(1))

    # Pick highest-priority PNG path for each drawable
    resolved: dict[str, str] = {}
    for name, paths in drawables.items():
        pngs = [p for p in paths if p.lower().endswith(".png")]
        if pngs:
            resolved[name] = pngs[-1]
    return resolved


def main() -> int:
    if not APK_PATH.is_file():
        print(f"ERROR: APK not found at {APK_PATH}", file=sys.stderr)
        return 1

    aapt2_bin = find_aapt2()
    print(f"Using aapt2: {aapt2_bin}")
    drawable_map = parse_drawable_resources(aapt2_bin, APK_PATH)
    print(f"Parsed {len(drawable_map)} PNG drawables from resources.arsc")

    if ICONS_DIR.exists():
        shutil.rmtree(ICONS_DIR)
    ICONS_DIR.mkdir(parents=True, exist_ok=True)

    with zipfile.ZipFile(APK_PATH, "r") as zf:
        drawable_root = ET.fromstring(zf.read("assets/drawable.xml"))
        appfilter_root = ET.fromstring(zf.read("assets/appfilter.xml"))

        # Collect Latest icons & full icon set
        cur_cat = "Other"
        latest_icons: list[str] = []
        seen_latest: set[str] = set()
        all_icon_names: set[str] = set()

        for child in drawable_root:
            if child.tag == "category":
                cur_cat = child.attrib.get("title", "Other")
            elif child.tag == "item":
                d = child.attrib.get("drawable", "").strip()
                if not d or d not in drawable_map:
                    continue
                all_icon_names.add(d)
                if cur_cat == "Latest" and d not in seen_latest:
                    seen_latest.add(d)
                    latest_icons.append(d)

        # Also include any valid PNGs referenced in appfilter.xml
        appfilter_rows: list[tuple[str, str, str]] = []
        seen_af: set[tuple[str, str]] = set()
        comp_re = re.compile(r"^ComponentInfo\{([^/]+)/([^}]+)\}$")

        for item in appfilter_root.findall("item"):
            comp = item.attrib.get("component", "").strip()
            drawable = item.attrib.get("drawable", "").strip()
            if not drawable or drawable not in drawable_map:
                continue
            m = comp_re.match(comp)
            if not m:
                continue
            pkg, cls = m.group(1).strip(), m.group(2).strip()
            if not pkg or not cls:
                continue
            all_icon_names.add(drawable)
            key = (pkg, cls)
            if key not in seen_af:
                seen_af.add(key)
                appfilter_rows.append((pkg, cls, drawable))

        sorted_icons = sorted(all_icon_names)

        # Extract PNG files into assets/icons/<name>.png
        for name in sorted_icons:
            src_path = drawable_map[name]
            out_path = ICONS_DIR / f"{name}.png"
            with zf.open(src_path) as src, open(out_path, "wb") as dst:
                shutil.copyfileobj(src, dst)

    (ASSETS_DIR / "icons.txt").write_text("\n".join(sorted_icons) + "\n", encoding="utf-8")
    (ASSETS_DIR / "latest.txt").write_text("\n".join(latest_icons) + "\n", encoding="utf-8")

    # Sort appfilter rows by package for clean organization
    appfilter_rows.sort(key=lambda r: (r[0], r[1]))
    with open(ASSETS_DIR / "appfilter.tsv", "w", encoding="utf-8") as f:
        for pkg, cls, d in appfilter_rows:
            f.write(f"{pkg}\t{cls}\t{d}\n")

    print(f"Extracted {len(sorted_icons)} icons -> {ICONS_DIR}")
    print(f"Wrote {len(latest_icons)} latest icon names -> {ASSETS_DIR / 'latest.txt'}")
    print(f"Wrote {len(appfilter_rows)} appfilter mappings -> {ASSETS_DIR / 'appfilter.tsv'}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
