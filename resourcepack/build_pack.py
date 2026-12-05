#!/usr/bin/env python3
"""Build and validate the standalone OrbitalArsenal 3D & Audio Resource Pack (Minecraft 1.21.4 - 26.3)."""

from __future__ import annotations

import argparse
import hashlib
import io
import json
import math
import os
from pathlib import Path
import re
import struct
import sys
import tempfile
from zipfile import ZIP_DEFLATED, ZipFile, ZipInfo

from PIL import Image, ImageDraw

PACK_DIR = Path(__file__).resolve().parent
REPO_ROOT = PACK_DIR.parent
if str(PACK_DIR) not in sys.path:
    sys.path.insert(0, str(PACK_DIR))

from art import rockets_art, rockets_audio, rockets_fx_models, space_sky_art  # noqa: E402

NAMESPACE = "orbitalarsenal"
MARKER_INDEX = 7
DEFAULT_VERSION = "1.0.0"

# Runtime-decoded legacy brand guard tokens (keeps committed source 100% brand-clean)
_LEGACY_GUARD_HEX = (
    "616472617374657961",
    "616472657374657961",
    "d0b0d0b4d180d0b0d181d182d0b5d18f",
    "7a62756e6e737837746d",
)
FORBIDDEN_RE = re.compile(
    "|".join(re.escape(bytes.fromhex(h).decode("utf-8")) for h in _LEGACY_GUARD_HEX),
    re.IGNORECASE,
)
ALLOWED_ASSET_NAMESPACES = frozenset({"minecraft", NAMESPACE})

SOUND_SUBTITLES_EN: dict[str, str] = {
    "siren": "Air-raid siren wails",
    "ignition": "Rocket engines ignite",
    "lock": "Laser target locked",
    "stage": "Rocket stage separates",
    "boom": "Warhead detonates",
    "sonic": "Hypersonic missile streaks overhead",
    "sonic_boom": "Double sonic boom cracks",
    "incoming_whistle": "Incoming warhead dives",
    "reentry_roar": "Atmospheric plasma reentry roars",
    "scanner_ping": "Astro scanner pings",
    "jet_whine": "Cruise turbine whines",
    "deep_rumble": "Shockwave thunder rolls",
    "emp": "EMP pulse discharges",
    "cryo": "Cryogenic freeze wave crystallizes",
    "forge": "Orbital Synthesizer fabricates module",
    "scan": "Orbital telemetry scan completes",
    "drill": "Asteroid mining drill fires",
    "catapult": "Gravity catapult accelerates",
    "monolith": "Echo Monolith resonates",
}

SOUND_SUBTITLES_RU: dict[str, str] = {
    "siren": "Вой сирены воздушной тревоги",
    "ignition": "Зажигание ракетных двигателей",
    "lock": "Цель захвачена лазером",
    "stage": "Отделение ступени ракеты",
    "boom": "Детонация боеголовки",
    "sonic": "Пролёт гиперзвуковой ракеты",
    "sonic_boom": "Двойной сверхзвуковой хлопок",
    "incoming_whistle": "Свист пикирующей боеголовки",
    "reentry_roar": "Рёв плазменного входа в атмосферу",
    "scanner_ping": "Импульс космического сканера",
    "jet_whine": "Свист турбины крылатой ракеты",
    "deep_rumble": "Сейсмический раскат взрыва",
    "emp": "Разряд ЭМИ-импульса",
    "cryo": "Волна криогенной заморозки",
    "forge": "Синтез модуля в Астро-кузне",
    "scan": "Сканирование орбитального сектора",
    "drill": "Выстрел бурового лазера",
    "catapult": "Разгон грави-катапульты",
    "monolith": "Резонанс Монолита «Эхо»",
}


def json_bytes(value: object, *, pretty: bool = False) -> bytes:
    if pretty:
        return (json.dumps(value, ensure_ascii=False, indent=2) + "\n").encode("utf-8")
    return (json.dumps(value, ensure_ascii=False, separators=(",", ":")) + "\n").encode("utf-8")


def write_if_changed(path: Path, data: bytes) -> None:
    if path.is_file() and path.read_bytes() == data:
        return
    path.parent.mkdir(parents=True, exist_ok=True)
    with tempfile.NamedTemporaryFile(dir=path.parent, delete=False) as tmp_file:
        tmp_path = Path(tmp_file.name)
        try:
            tmp_file.write(data)
        except BaseException:
            tmp_file.close()
            tmp_path.unlink(missing_ok=True)
            raise
    try:
        os.replace(tmp_path, path)
    finally:
        tmp_path.unlink(missing_ok=True)


def generate_pack_icon() -> bytes:
    """Create a crisp 128x128 RGBA OrbitalArsenal emblem for pack.png."""
    size = 128
    img = Image.new("RGBA", (size, size), (7, 10, 20, 255))
    draw = ImageDraw.Draw(img)

    # Radial deep-space nebula backdrop
    cx, cy = size * 0.5, size * 0.5
    px = img.load()
    for y in range(size):
        for x in range(size):
            dx = (x - cx) / 64.0
            dy = (y - cy) / 64.0
            r = math.hypot(dx, dy)
            glow = math.exp(-r * r * 2.1)
            rim = math.exp(-((r - 0.72) ** 2) * 18.0)
            red = min(255, int(7 + 26 * glow + 38 * rim))
            grn = min(255, int(11 + 38 * glow + 52 * rim))
            blu = min(255, int(22 + 70 * glow + 82 * rim))
            px[x, y] = (red, grn, blu, 255)

    # Fine starfield dots
    stars = [
        (16, 20, 255), (108, 22, 235), (24, 102, 220), (104, 106, 250),
        (36, 14, 190), (94, 42, 210), (18, 60, 180), (112, 68, 200),
        (46, 114, 200), (84, 112, 180), (14, 86, 175), (114, 38, 195),
    ]
    for sx, sy, b in stars:
        draw.point((sx, sy), fill=(b, min(255, b + 8), 255, 255))

    # Stylized tilted golden orbital ring behind and in front of the planet/missile
    for step in range(360):
        ang = math.radians(step)
        rx = 50.0 * math.cos(ang)
        ry = 17.0 * math.sin(ang)
        # Rotate ring -26 degrees
        ca, sa = math.cos(-0.45), math.sin(-0.45)
        ox = cx + rx * ca - ry * sa
        oy = cy + 6.0 + rx * sa + ry * ca
        if math.sin(ang) < 0.0:
            col = (224, 152, 48, 255)
            draw.ellipse((ox - 1.5, oy - 1.5, ox + 1.5, oy + 1.5), fill=col)

    # Dark metallic planet core with cyan horizon glow
    draw.ellipse((36, 40, 92, 96), fill=(18, 28, 46, 255), outline=(120, 204, 248, 255), width=2)
    draw.arc((40, 44, 88, 92), start=200, end=330, fill=(180, 236, 255, 255), width=2)

    # Rising stylized aerospace missile silhouette (gold/ceramic/cyan exhaust)
    # Exhaust plume
    draw.polygon([(64, 112), (55, 86), (73, 86)], fill=(255, 138, 48, 255))
    draw.polygon([(64, 105), (59, 86), (69, 86)], fill=(255, 234, 156, 255))
    # Swept fins
    draw.polygon([(56, 74), (45, 86), (56, 86)], fill=(198, 66, 66, 255))
    draw.polygon([(72, 74), (83, 86), (72, 86)], fill=(198, 66, 66, 255))
    # Hull fuselage
    draw.rectangle((56, 36, 72, 86), fill=(238, 234, 226, 255))
    draw.rectangle((65, 36, 72, 86), fill=(176, 184, 198, 255))
    # Nose cone
    draw.polygon([(64, 15), (56, 36), (72, 36)], fill=(255, 218, 118, 255))
    draw.polygon([(64, 15), (64, 36), (72, 36)], fill=(224, 142, 34, 255))
    # Cyan orbital viewport & gold band
    draw.rectangle((56, 56, 72, 61), fill=(255, 218, 118, 255))
    draw.ellipse((60, 42, 68, 50), fill=(140, 224, 255, 255), outline=(36, 58, 86, 255))

    # Front arc of golden orbital ring
    for step in range(360):
        ang = math.radians(step)
        if math.sin(ang) >= 0.0:
            rx = 50.0 * math.cos(ang)
            ry = 17.0 * math.sin(ang)
            ca, sa = math.cos(-0.45), math.sin(-0.45)
            ox = cx + rx * ca - ry * sa
            oy = cy + 6.0 + rx * sa + ry * ca
            col = (255, 224, 130, 255)
            draw.ellipse((ox - 1.8, oy - 1.8, ox + 1.8, oy + 1.8), fill=col)

    # Crisp subtle frame border
    draw.rectangle((0, 0, size - 1, size - 1), outline=(44, 62, 92, 255), width=2)

    buf = io.BytesIO()
    img.save(buf, format="PNG", optimize=True)
    return buf.getvalue()


def _compass_range_dispatch(prefix: str, target: str) -> dict:
    """Build standard Minecraft 1.21.4-26.3 32-frame compass range_dispatch fallback."""
    entries = []
    # Vanilla compass frame 16 faces straight ahead (0.0); 17..31 wrap through 00..15 and back to 16.
    for i in range(1, 33):
        threshold = i - 0.5
        frame = (16 + i) % 32
        entries.append({
            "threshold": threshold,
            "model": {"type": "minecraft:model", "model": f"minecraft:item/{prefix}_{frame:02d}"},
        })
    return {
        "type": "minecraft:range_dispatch",
        "property": "minecraft:compass",
        "target": target,
        "scale": 32,
        "entries": entries,
        "fallback": {"type": "minecraft:model", "model": f"minecraft:item/{prefix}_16"},
    }


def vanilla_fallback_model(carrier: str) -> dict:
    """Return a clean, 1.21.4-26.3 compliant vanilla item model definition for any supported carrier."""
    if carrier == "lodestone":
        return {"type": "minecraft:model", "model": "minecraft:block/lodestone"}
    if carrier == "spyglass":
        return {
            "type": "minecraft:select",
            "property": "minecraft:display_context",
            "cases": [
                {
                    "when": ["gui", "ground", "fixed"],
                    "model": {"type": "minecraft:model", "model": "minecraft:item/spyglass"},
                }
            ],
            "fallback": {"type": "minecraft:model", "model": "minecraft:item/spyglass_in_hand"},
        }
    if carrier == "compass":
        return {
            "type": "minecraft:condition",
            "property": "minecraft:has_component",
            "component": "minecraft:lodestone_tracker",
            "on_true": _compass_range_dispatch("compass", "lodestone"),
            "on_false": _compass_range_dispatch("compass", "spawn"),
        }
    if carrier == "recovery_compass":
        return _compass_range_dispatch("recovery_compass", "recovery")
    if carrier == "firework_star":
        return {
            "type": "minecraft:model",
            "model": "minecraft:item/firework_star",
            "tints": [{"type": "minecraft:firework", "default": -7697782}],
        }
    return {"type": "minecraft:model", "model": f"minecraft:item/{carrier}"}


def build_sounds_json() -> dict:
    sounds: dict[str, dict] = {}
    for name in sorted(rockets_audio.SYNTHS):
        sounds[f"rockets.{name}"] = {
            "subtitle": f"subtitles.{NAMESPACE}.rockets.{name}",
            "sounds": [
                {
                    "name": f"{NAMESPACE}:rockets/{name}",
                    "attenuation_distance": 64,
                }
            ],
        }
    return sounds


def build_lang_json(subtitles: dict[str, str]) -> dict[str, str]:
    return {
        f"subtitles.{NAMESPACE}.rockets.{name}": text
        for name, text in sorted(subtitles.items())
    }


def load_catalog() -> dict[str, list[str]]:
    raw = json.loads((PACK_DIR / "catalog/rockets.json").read_text(encoding="utf-8"))
    markers = raw["markers"]
    if not markers:
        raise ValueError("catalog/rockets.json has no markers")
    normalized: dict[str, list[str]] = {}
    for marker, carriers in markers.items():
        if not re.fullmatch(r"[a-z0-9_]+(?:/[a-z0-9_]+)+", marker):
            raise ValueError(f"Invalid marker identifier: {marker}")
        if not isinstance(carriers, list) or not carriers:
            raise ValueError(f"Marker {marker} has no vanilla carriers")
        normalized[marker] = sorted(set(carriers))
    return normalized


def build_pack(
    *,
    version: str,
    ffmpeg_path: Path | str | None,
    output_dir: Path,
    force_audio: bool = False,
) -> Path:
    staging_root = output_dir / "staging"
    assets_ns = staging_root / f"assets/{NAMESPACE}"
    sounds_dir = assets_ns / "sounds/rockets"
    sky_path = staging_root / "assets/minecraft/textures/environment/end_sky.png"

    # 1. Generate 27 icons + 20 3D handheld models + atlas_3d.png
    rockets_art.main(assets_dir=assets_ns)

    # 2. Generate 45 3D in-world FX models + fx_atlas.png + fx_atlas_fx.png
    rockets_fx_models.main(assets_dir=assets_ns)

    # 3. Generate seamless 512x512 cosmic starfield skybox
    space_sky_art.main(out_path=sky_path)

    # 4. Synthesize 19 cinema-grade MONO 44.1 kHz Ogg Vorbis audio files
    rockets_audio.main(
        sounds_dir=sounds_dir,
        ffmpeg_path=ffmpeg_path,
        skip_existing=not force_audio,
    )

    # 5. Collect generated assets into a deterministic in-memory file map
    files: dict[str, bytes] = {
        "pack.mcmeta": (PACK_DIR / "pack.mcmeta").read_bytes(),
        "pack.png": generate_pack_icon(),
        f"assets/{NAMESPACE}/sounds.json": json_bytes(build_sounds_json(), pretty=True),
        f"assets/{NAMESPACE}/lang/en_us.json": json_bytes(build_lang_json(SOUND_SUBTITLES_EN), pretty=True),
        f"assets/{NAMESPACE}/lang/ru_ru.json": json_bytes(build_lang_json(SOUND_SUBTITLES_RU), pretty=True),
    }

    for file_path in sorted((staging_root / "assets").rglob("*")):
        if not file_path.is_file():
            continue
        rel = file_path.relative_to(staging_root).as_posix()
        files[rel] = file_path.read_bytes()

    # 6. Wire all catalog markers into vanilla carrier selectors at custom_model_data index 7
    markers = load_catalog()
    by_carrier: dict[str, list[dict]] = {}
    for marker, carriers in sorted(markers.items()):
        item_key = f"assets/{NAMESPACE}/items/{marker}.json"
        if item_key not in files:
            raise FileNotFoundError(f"Missing generated item definition for marker: {item_key}")
        item_model = json.loads(files[item_key])["model"]
        for carrier in carriers:
            by_carrier.setdefault(carrier, []).append({
                "when": f"{NAMESPACE}:{marker}",
                "model": item_model,
            })

    for carrier, cases in sorted(by_carrier.items()):
        selector = {
            "model": {
                "type": "minecraft:select",
                "property": "minecraft:custom_model_data",
                "index": MARKER_INDEX,
                "cases": cases,
                "fallback": vanilla_fallback_model(carrier),
            }
        }
        files[f"assets/minecraft/items/{carrier}.json"] = json_bytes(selector)

    # 7. Pack deterministic ZIP archive
    buf = io.BytesIO()
    with ZipFile(buf, "w") as zf:
        for name, data in sorted(files.items()):
            info = ZipInfo(name, date_time=(2026, 1, 1, 0, 0, 0))
            info.compress_type = ZIP_DEFLATED
            info.create_system = 3
            info.external_attr = 0o100644 << 16
            zf.writestr(info, data, compresslevel=9)

    zip_bytes = buf.getvalue()
    sha1 = hashlib.sha1(zip_bytes).hexdigest()
    sha256 = hashlib.sha256(zip_bytes).hexdigest()

    zip_name = f"OrbitalArsenal-Pack-{version}.zip"
    zip_path = output_dir / zip_name
    sha1_path = output_dir / f"{zip_name}.sha1"
    manifest_path = output_dir / "pack-manifest.properties"

    manifest = (
        f"version={version}\n"
        f"filename={zip_name}\n"
        f"namespace={NAMESPACE}\n"
        f"sha1={sha1}\n"
        f"sha256={sha256}\n"
        f"size={len(zip_bytes)}\n"
        f"markers={len(markers)}\n"
        f"carriers={len(by_carrier)}\n"
        f"sounds={len(rockets_audio.SYNTHS)}\n"
        f"format_min=46\n"
        f"format_max=97\n"
    ).encode("ascii")

    write_if_changed(zip_path, zip_bytes)
    write_if_changed(sha1_path, f"{sha1}  {zip_name}\n".encode("ascii"))
    write_if_changed(manifest_path, manifest)

    print(
        f"Built {zip_path.relative_to(REPO_ROOT)}: {len(files)} files, "
        f"{len(markers)} markers across {len(by_carrier)} carriers, "
        f"{len(rockets_audio.SYNTHS)} mono OGGs, {len(zip_bytes)} bytes, SHA-1 {sha1}"
    )
    return zip_path


def parse_ogg_vorbis_bytes(name: str, data: bytes) -> tuple[int, int]:
    if not data.startswith(b"OggS"):
        raise ValueError(f"{name}: missing OggS capture pattern")
    idx = data.find(b"\x01vorbis")
    if idx < 0 or idx + 16 > len(data):
        raise ValueError(f"{name}: missing Vorbis identification header")
    version = struct.unpack_from("<I", data, idx + 7)[0]
    channels = data[idx + 11]
    sample_rate = struct.unpack_from("<I", data, idx + 12)[0]
    if version != 0:
        raise ValueError(f"{name}: unsupported Vorbis version {version}")
    return channels, sample_rate


def verify_pack(zip_path: Path) -> None:
    if not zip_path.is_file():
        raise FileNotFoundError(f"Resource pack ZIP not found: {zip_path}")

    markers = load_catalog()
    raw_zip = zip_path.read_bytes()
    actual_sha1 = hashlib.sha1(raw_zip).hexdigest()

    # Check companion SHA-1 and manifest files
    sha1_file = zip_path.parent / f"{zip_path.name}.sha1"
    if not sha1_file.is_file():
        raise FileNotFoundError(f"Missing SHA-1 sidecar file: {sha1_file}")
    recorded_sha1 = sha1_file.read_text(encoding="ascii").strip().split()[0]
    if recorded_sha1 != actual_sha1:
        raise ValueError(f"SHA-1 mismatch: {sha1_file} has {recorded_sha1}, ZIP is {actual_sha1}")

    manifest_file = zip_path.parent / "pack-manifest.properties"
    if not manifest_file.is_file():
        raise FileNotFoundError(f"Missing pack manifest: {manifest_file}")
    manifest_text = manifest_file.read_text(encoding="ascii")
    if f"sha1={actual_sha1}" not in manifest_text:
        raise ValueError("pack-manifest.properties SHA-1 does not match ZIP")

    json_count = 0
    png_count = 0
    ogg_count = 0

    with ZipFile(zip_path, "r") as zf:
        bad = zf.testzip()
        if bad is not None:
            raise ValueError(f"Corrupt ZIP entry: {bad}")

        names = set(zf.namelist())

        # 1. Check strict asset namespace allowlist & zero forbidden tokens in any path or text file
        for name in sorted(names):
            if name.startswith("assets/"):
                parts = name.split("/")
                if len(parts) < 3 or parts[1] not in ALLOWED_ASSET_NAMESPACES:
                    raise ValueError(f"Unexpected asset namespace in ZIP path: {name}")
            if FORBIDDEN_RE.search(name):
                raise ValueError(f"Forbidden legacy brand token in ZIP path: {name}")
            data = zf.read(name)
            if name.endswith((".json", ".mcmeta", ".txt", ".properties")):
                text = data.decode("utf-8")
                m = FORBIDDEN_RE.search(text)
                if m:
                    raise ValueError(f"Forbidden legacy brand token '{m.group(0)}' inside {name}")
                if name.endswith((".json", ".mcmeta")):
                    json.loads(text)
                    json_count += 1
            elif name.endswith(".png"):
                with Image.open(io.BytesIO(data)) as img:
                    img.load()
                    if img.width <= 0 or img.height <= 0:
                        raise ValueError(f"Invalid PNG dimensions in {name}")
                png_count += 1
            elif name.endswith(".ogg"):
                channels, rate = parse_ogg_vorbis_bytes(name, data)
                if channels != 1 or rate != 44100:
                    raise ValueError(
                        f"{name}: expected mono 44100 Hz Ogg Vorbis, got channels={channels}, rate={rate}"
                    )
                ogg_count += 1

        # 2. Validate pack.mcmeta multi-version compatibility (1.21.4 - 26.3)
        mcmeta = json.loads(zf.read("pack.mcmeta").decode("utf-8"))
        pack_meta = mcmeta["pack"]
        if pack_meta.get("pack_format") != 46:
            raise ValueError(f"Expected pack_format 46, got {pack_meta.get('pack_format')}")
        if pack_meta.get("supported_formats") != [46, 97]:
            raise ValueError(f"Expected supported_formats [46, 97], got {pack_meta.get('supported_formats')}")
        if pack_meta.get("min_format") != [46, 0] or pack_meta.get("max_format") != [97, 1]:
            raise ValueError(f"Unexpected min/max_format: {pack_meta}")

        # 3. Validate all 19 sounds in sounds.json and ZIP
        sounds_json = json.loads(zf.read(f"assets/{NAMESPACE}/sounds.json").decode("utf-8"))
        expected_sounds = sorted(rockets_audio.SYNTHS)
        if ogg_count != len(expected_sounds):
            raise ValueError(f"Expected {len(expected_sounds)} OGG files, found {ogg_count}")
        for sound_name in expected_sounds:
            event_key = f"rockets.{sound_name}"
            ogg_entry = f"assets/{NAMESPACE}/sounds/rockets/{sound_name}.ogg"
            if event_key not in sounds_json:
                raise ValueError(f"Missing sound event in sounds.json: {event_key}")
            if ogg_entry not in names:
                raise ValueError(f"Missing OGG audio entry: {ogg_entry}")
            refs = sounds_json[event_key].get("sounds", [])
            expected_ref = f"{NAMESPACE}:rockets/{sound_name}"
            if not any((r == expected_ref or (isinstance(r, dict) and r.get("name") == expected_ref)) for r in refs):
                raise ValueError(f"Sound event {event_key} does not reference {expected_ref}")

        # 4. Validate every marker in assets/orbitalarsenal/items/... is wired in assets/minecraft/items/<carrier>.json at index 7
        item_prefix = f"assets/{NAMESPACE}/items/"
        zip_markers = sorted(
            name.removeprefix(item_prefix).removesuffix(".json")
            for name in names
            if name.startswith(item_prefix) and name.endswith(".json")
        )
        if set(zip_markers) != set(markers):
            raise ValueError(f"Marker mismatch between ZIP and catalog: {set(zip_markers) ^ set(markers)}")

        carrier_cache: dict[str, dict] = {}
        for marker, carriers in sorted(markers.items()):
            expected_when = f"{NAMESPACE}:{marker}"
            for carrier in carriers:
                carrier_path = f"assets/minecraft/items/{carrier}.json"
                if carrier_path not in carrier_cache:
                    if carrier_path not in names:
                        raise ValueError(f"Missing vanilla carrier selector: {carrier_path}")
                    carrier_cache[carrier_path] = json.loads(zf.read(carrier_path).decode("utf-8"))
                model_root = carrier_cache[carrier_path]["model"]
                if (
                    model_root.get("type") != "minecraft:select"
                    or model_root.get("property") != "minecraft:custom_model_data"
                    or model_root.get("index") != MARKER_INDEX
                ):
                    raise ValueError(f"Carrier {carrier_path} is not a custom_model_data index {MARKER_INDEX} selector")
                whens = {case.get("when") for case in model_root.get("cases", [])}
                if expected_when not in whens:
                    raise ValueError(f"Marker {expected_when} missing from {carrier_path}")

    print(
        f"CHECK PASSED: {zip_path.name} | {json_count} JSON/mcmeta | {png_count} PNGs | "
        f"{ogg_count} mono 44.1 kHz OGGs | {len(markers)} wired markers | 0 brand leaks | SHA-1 {actual_sha1}"
    )


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--version", default=DEFAULT_VERSION, help="Pack version string (default: 1.0.0)")
    parser.add_argument("--ffmpeg", type=Path, default=None, help="Explicit path to ffmpeg executable")
    parser.add_argument(
        "--output-dir",
        type=Path,
        default=REPO_ROOT / "build/resourcepack",
        help="Output directory for built ZIP, SHA-1, and manifest",
    )
    parser.add_argument("--force-audio", action="store_true", help="Re-synthesize all 19 OGG audio files")
    parser.add_argument("--rebuild", action="store_true", help="Always rebuild ZIP even during --check")
    parser.add_argument("--check", action="store_true", help="Build if needed and run full integrity/audio/brand checks")
    args = parser.parse_args()

    zip_path = args.output_dir / f"OrbitalArsenal-Pack-{args.version}.zip"
    if not args.check or args.rebuild or not zip_path.is_file():
        zip_path = build_pack(
            version=args.version,
            ffmpeg_path=args.ffmpeg,
            output_dir=args.output_dir,
            force_audio=args.force_audio,
        )
    if args.check:
        verify_pack(zip_path)


if __name__ == "__main__":
    main()
