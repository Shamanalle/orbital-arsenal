"""Generate shader-safe opaque fx_atlas.png, binary-cutout fx_atlas_fx.png, and 45 3D in-world FX models (v6.1)."""

import json
import math
from pathlib import Path
import random
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets/orbitalarsenal"
CATALOG = ROOT / "catalog/rockets.json"

VALID_ANGLES = (-45, -22.5, 0, 22.5, 45)
FX_DISPLAY = {
    "none": {"scale": [1, 1, 1]},
    "fixed": {"scale": [1, 1, 1]},
}

# 20 energy/hologram/vapor/beam/cloud FX models routed to strict binary-cutout fx_atlas_fx.png (alpha in {0, 255}).
# All remaining 25 solid vehicles/structures use strictly opaque fx_atlas.png (alpha == 255 in every pixel).
ENERGY_FX_MODELS = frozenset({
    "fx_exhaust_plume",
    "fx_mach_cone",
    "fx_reentry_plasma",
    "fx_nuke_stem",
    "fx_nuke_cap",
    "fx_nuke_shockring",
    "fx_nuke_fireball",
    "fx_nuke_base_surge",
    "fx_emp_torus",
    "fx_emp_arc",
    "fx_thermo_cloud",
    "fx_kinetic_beam",
    "fx_cryo_spire",
    "fx_singularity_disk",
    "fx_supernova_saturn",
    "fx_laser_ring",
    "fx_drill_beam",
    "fx_anomaly_core",
    "fx_hologlobe",
    "fx_console_holo",
})

# 4x4 grid of 16x16 tiles inside 64x64 fx_atlas.png (each tile = 4.0 x 4.0 in [0..16] UV space)
TILES = {
    "titanium": (0, 0),
    "ceramic": (1, 0),
    "olive_armor": (2, 0),
    "dark_nozzle": (3, 0),
    "gold_leaf": (0, 1),
    "hazard": (1, 1),
    "copper_coil": (2, 1),
    "coral_warhead": (3, 1),
    "fireball": (0, 2),
    "ash_smoke": (1, 2),
    "plasma_cyan": (2, 2),
    "glacier_ice": (3, 2),
    "void_swirl": (0, 3),
    "chute_orange": (1, 3),
    "chute_white": (2, 3),
    "laser_glow": (3, 3),
}


def write_json(path: Path, obj: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, separators=(",", ":")) + "\n", encoding="utf-8")


def lerp_rgba(a: tuple, b: tuple, t: float) -> tuple:
    t = max(0.0, min(1.0, t))
    return tuple(int(round(a[i] + (b[i] - a[i]) * t)) for i in range(4))


def build_fx_atlas(out_path: Path) -> Image.Image:
    """Paint a crisp, high-contrast 64x64 shared RGBA texture atlas (16 rich 16x16 material tiles)."""
    atlas = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    rng = random.Random(3030)

    def setp(tx: int, ty: int, x: int, y: int, rgba: tuple) -> None:
        atlas.putpixel((tx * 16 + x, ty * 16 + y), rgba)

    def paint_plate(tx: int, ty: int, ramp: list[tuple], rivets: bool = True, seam_y=(0, 8, 15)):
        for y in range(16):
            for x in range(16):
                # Cylindrical brushed highlight from left->right
                t = x / 15.0
                if t < 0.28:
                    col = lerp_rgba(ramp[0], ramp[1], t / 0.28)
                elif t < 0.68:
                    col = lerp_rgba(ramp[1], ramp[2], (t - 0.28) / 0.40)
                else:
                    col = lerp_rgba(ramp[2], ramp[3], (t - 0.68) / 0.32)
                if y in seam_y:
                    col = lerp_rgba(col, ramp[3], 0.48)
                elif y - 1 in seam_y:
                    col = lerp_rgba(col, ramp[0], 0.25)
                if rivets and y in (2, 13) and x in (2, 7, 13):
                    col = ramp[0] if x < 8 else ramp[3]
                setp(tx, ty, x, y, col)

    # (0,0) titanium: riveted brushed graphite-titanium aerospace plating
    paint_plate(0, 0, [(168, 182, 200, 255), (104, 118, 136, 255), (60, 70, 84, 255), (34, 40, 48, 255)])
    # (1,0) ceramic: clean orbital white-sand thermal tiles
    paint_plate(1, 0, [(255, 255, 255, 255), (244, 239, 231, 255), (220, 213, 203, 255), (156, 148, 136, 255)],
                rivets=False, seam_y=(0, 7, 15))
    # (2,0) olive_armor: heavy strategic ICBM olive-graphite plating
    paint_plate(2, 0, [(146, 160, 148, 255), (96, 112, 98, 255), (64, 76, 66, 255), (36, 44, 38, 255)])
    # (3,0) dark_nozzle: ribbed carbon-graphite engine bell
    for y in range(16):
        for x in range(16):
            rib = 1.0 if (x % 3 == 0) else (0.35 if (x % 3 == 1) else 0.0)
            base = lerp_rgba((24, 28, 34, 255), (72, 82, 96, 255), rib * (0.45 + 0.55 * (1.0 - y / 15.0)))
            if y in (0, 15):
                base = (18, 21, 26, 255)
            setp(3, 0, x, y, base)

    # (0,1) gold_leaf: brushed OrbitalArsenal gold thermal foil
    paint_plate(0, 1, [(255, 249, 222, 255), (255, 224, 130, 255), (224, 138, 30, 255), (148, 86, 16, 255)],
                rivets=False, seam_y=(0, 15))
    for y in range(2, 14):
        for x in range(2, 14):
            if (x * 3 + y * 5) % 7 == 0:
                setp(0, 1, x, y, (255, 246, 205, 255))

    # (1,1) hazard: crisp diagonal gold & black nuclear warning stripes
    for y in range(16):
        for x in range(16):
            band = ((x + y) // 3) % 2 == 0
            if band:
                col = (255, 232, 148, 255) if (x + y) % 3 == 0 else ((255, 216, 108, 255) if (x + y) % 3 == 1 else (224, 138, 30, 255))
            else:
                col = (34, 40, 48, 255) if (x + y) % 3 == 0 else (20, 24, 26, 255)
            setp(1, 1, x, y, col)

    # (2,1) copper_coil: stacked copper-gold windings + glowing electric-cyan induction turns
    for y in range(16):
        for x in range(16):
            r = y % 4
            shade = 0.25 + 0.75 * math.sin(x / 15.0 * math.pi)
            if r == 0:
                col = lerp_rgba((24, 34, 58, 255), (52, 74, 118, 255), shade)
            elif r == 1:
                col = lerp_rgba((60, 180, 224, 255), (235, 252, 255, 255), shade)
            elif r == 2:
                col = lerp_rgba((168, 98, 22, 255), (255, 228, 138, 255), shade)
            else:
                col = lerp_rgba((120, 62, 16, 255), (224, 138, 30, 255), shade)
            setp(2, 1, x, y, col)

    # (3,1) coral_warhead: sleek aerospace coral-red finish
    paint_plate(3, 1, [(255, 212, 198, 255), (255, 128, 128, 255), (214, 68, 68, 255), (132, 32, 36, 255)],
                rivets=False, seam_y=(0, 8, 15))

    # (0,2) fireball: rich turbulent incandescent plasma-fireball texture (white-gold core -> amber -> fierce red)
    for y in range(16):
        for x in range(16):
            wave = (
                math.sin(x * 0.65 + y * 0.45) * 0.35
                + math.cos(x * 0.35 - y * 0.85) * 0.35
                + rng.uniform(-0.18, 0.18)
            )
            v = max(0.0, min(1.0, 0.52 + wave))
            if v > 0.74:
                col = lerp_rgba((255, 232, 146, 255), (255, 255, 244, 255), (v - 0.74) / 0.26)
            elif v > 0.44:
                col = lerp_rgba((228, 132, 28, 255), (255, 224, 130, 255), (v - 0.44) / 0.30)
            else:
                col = lerp_rgba((172, 46, 26, 255), (228, 132, 28, 255), v / 0.44)
            setp(0, 2, x, y, col)

    # (1,2) ash_smoke: billowing dark volcanic ash threaded with incandescent amber/gold magma fissures
    for y in range(16):
        for x in range(16):
            billow = math.sin(x * 0.55) * math.cos(y * 0.55) + 0.45 * math.sin((x + y) * 0.75) + rng.uniform(-0.22, 0.22)
            if billow > 0.78:
                col = lerp_rgba((224, 138, 30, 255), (255, 224, 130, 255), min(1.0, (billow - 0.78) / 0.55))
            elif billow > 0.48:
                col = lerp_rgba((86, 62, 54, 255), (206, 98, 32, 255), (billow - 0.48) / 0.30)
            else:
                t = max(0.0, min(1.0, (billow + 1.1) / 1.58))
                col = lerp_rgba((34, 36, 44, 255), (104, 102, 108, 255), t)
            setp(1, 2, x, y, col)

    # (2,2) plasma_cyan: strictly opaque (alpha=255) luminous cyan-white plasma / viewport / shock collar
    for y in range(16):
        for x in range(16):
            streak = 0.5 + 0.5 * math.sin(y * 0.72 + math.sin(x * 0.55) * 1.4)
            v = max(0.0, min(1.0, 0.45 + 0.55 * streak + rng.uniform(-0.1, 0.1)))
            if v > 0.72:
                col = lerp_rgba((169, 223, 255, 255), (255, 255, 255, 255), (v - 0.72) / 0.28)
            else:
                col = lerp_rgba((58, 168, 212, 255), (169, 223, 255, 255), v / 0.72)
            setp(2, 2, x, y, col)

    # (3,2) glacier_ice: strictly opaque (alpha=255) crisp faceted glacier crystal with razor white ridges
    for y in range(16):
        for x in range(16):
            facet = abs((x - y) % 7 - 3) / 3.0
            edge = (x in (0, 15)) or (y in (0, 15)) or ((x + y) % 9 == 0)
            if edge:
                col = (242, 252, 255, 255)
            elif facet > 0.65:
                col = (182, 232, 255, 255)
            elif facet > 0.30:
                col = (104, 196, 234, 255)
            else:
                col = (44, 128, 168, 255)
            setp(3, 2, x, y, col)

    # (0,3) void_swirl: deep obsidian event-horizon void threaded with glowing violet & cyan cosmic fractures
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            ang = math.atan2(dy, dx)
            rad = math.hypot(dx, dy)
            swirl = math.sin(rad * 1.15 - ang * 2.0)
            if swirl > 0.68:
                col = lerp_rgba((188, 142, 255, 255), (232, 250, 255, 255), (swirl - 0.68) / 0.32)
            elif swirl > 0.25:
                col = lerp_rgba((62, 32, 118, 255), (156, 102, 238, 255), (swirl - 0.25) / 0.43)
            else:
                col = (14, 11, 24, 255) if rad < 4.5 else (26, 18, 44, 255)
            setp(0, 3, x, y, col)

    # (1,3) chute_orange: stitched OrbitalArsenal amber-coral-gold nylon parachute gore fabric
    for y in range(16):
        for x in range(16):
            seam = (y in (0, 5, 10, 15)) or (x in (0, 15))
            t = y / 15.0
            col = lerp_rgba((255, 146, 102, 255), (224, 138, 30, 255), t)
            if x in (1, 14):
                col = (255, 224, 130, 255)
            elif seam:
                col = lerp_rgba(col, (124, 52, 20, 255), 0.45)
            elif (x + y) % 4 == 0:
                col = lerp_rgba(col, (255, 224, 130, 255), 0.18)
            setp(1, 3, x, y, col)

    # (2,3) chute_white: stitched warm ceramic-sand ripstop parachute fabric with gold trim
    for y in range(16):
        for x in range(16):
            seam = (y in (0, 5, 10, 15)) or (x in (0, 15))
            col = (248, 244, 236, 255) if y < 8 else (232, 225, 214, 255)
            if x in (1, 14):
                col = (255, 224, 130, 255)
            elif seam:
                col = (176, 168, 156, 255)
            elif (x % 4 == 0) and (y % 4 == 0):
                col = (255, 255, 255, 255)
            setp(2, 3, x, y, col)

    # (3,3) laser_glow: strictly opaque (alpha=255) split utility tile (top=coral-amber laser, bottom=OrbitalArsenal mint)
    for y in range(8):
        for x in range(16):
            core = abs(y - 3.5) / 3.5
            col = lerp_rgba((255, 248, 220, 255), (255, 96, 96, 255), core)
            if x in (0, 15):
                col = (255, 224, 130, 255)
            setp(3, 3, x, y, col)
    for y in range(8, 16):
        for x in range(16):
            core = abs(y - 11.5) / 3.5
            col = lerp_rgba((218, 255, 242, 255), (48, 192, 138, 255), core)
            if y in (8, 15):
                col = (24, 114, 82, 255)
            setp(3, 3, x, y, col)

    alphas = set(atlas.getchannel("A").tobytes())
    assert alphas == {255}, f"fx_atlas.png must be strictly opaque (alpha==255), got {alphas}"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(out_path, optimize=True)
    return atlas


def build_fx_atlas_cutout(out_path: Path, solid_atlas: Image.Image) -> Image.Image:
    """Paint shader-safe 64x64 binary-cutout energy/hologram FX atlas (strict alpha in {0, 255}, 0 semi-transparency)."""
    atlas = solid_atlas.copy()

    def setp(tx: int, ty: int, x: int, y: int, rgba: tuple) -> None:
        atlas.putpixel((tx * 16 + x, ty * 16 + y), rgba)

    # (2,2) plasma_cyan CUTOUT: crisp glowing cyan/white holographic scanline grid & plasma ribbons (alpha in {0, 255})
    for y in range(16):
        for x in range(16):
            on_border = (x in (0, 15)) or (y in (0, 15))
            on_scanline = (y % 2 == 0)
            on_rib = (x % 4 == 0) or ((x + y) % 5 == 0)
            if on_border:
                col = (210, 244, 255, 255)
            elif on_scanline:
                bright = 0.5 + 0.5 * math.sin(x * 0.55 + y * 0.4)
                col = lerp_rgba((116, 206, 248, 255), (255, 255, 255, 255), bright)
            elif on_rib:
                col = (169, 223, 255, 255)
            else:
                col = (0, 0, 0, 0)
            setp(2, 2, x, y, col)

    # (3,2) glacier_ice CUTOUT: faceted icy crystal ribs & luminous diamond lattice (alpha in {0, 255})
    for y in range(16):
        for x in range(16):
            edge = (x in (0, 1, 14, 15)) or (y in (0, 1, 14, 15))
            diag_a = ((x + y) % 5) in (0, 1)
            diag_b = ((x - y) % 6) == 0
            if edge:
                col = (238, 251, 255, 255)
            elif diag_a and diag_b:
                col = (255, 255, 255, 255)
            elif diag_a or diag_b:
                col = (158, 224, 255, 255) if (x + y) % 2 == 0 else (84, 178, 224, 255)
            else:
                col = (0, 0, 0, 0)
            setp(3, 2, x, y, col)

    # (0,3) void_swirl CUTOUT: swirling violet/cyan accretion ribbons with crisp empty void gaps (alpha in {0, 255})
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            ang = math.atan2(dy, dx)
            rad = math.hypot(dx, dy)
            swirl = math.sin(rad * 1.25 - ang * 2.0)
            if rad < 3.2:
                col = (18, 12, 34, 255)
            elif swirl > 0.52:
                col = lerp_rgba((188, 142, 255, 255), (232, 250, 255, 255), (swirl - 0.52) / 0.48)
            elif swirl > -0.15:
                col = lerp_rgba((58, 28, 114, 255), (154, 98, 236, 255), (swirl + 0.15) / 0.67)
            else:
                col = (0, 0, 0, 0)
            setp(0, 3, x, y, col)

    # (3,3) laser_glow CUTOUT: holographic laser scanlines (top=coral-gold reticle, bottom=OrbitalArsenal mint HUD)
    for y in range(8):
        for x in range(16):
            if y in (0, 7) or (y in (2, 3, 4, 5)) or (x % 3 == 0):
                core = abs(y - 3.5) / 3.5
                col = lerp_rgba((255, 250, 224, 255), (255, 96, 96, 255), core)
                if x in (0, 15):
                    col = (255, 224, 130, 255)
            else:
                col = (0, 0, 0, 0)
            setp(3, 3, x, y, col)
    for y in range(8, 16):
        for x in range(16):
            if y in (8, 15) or (y % 2 == 0) or (x % 4 == 0):
                core = abs(y - 11.5) / 3.5
                col = lerp_rgba((220, 255, 242, 255), (56, 204, 148, 255), core)
            else:
                col = (0, 0, 0, 0)
            setp(3, 3, x, y, col)

    alphas = set(atlas.getchannel("A").tobytes())
    assert alphas == {0, 255}, f"fx_atlas_fx.png must be strict binary cutout {{0, 255}}, got {alphas}"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(out_path, optimize=True)
    return atlas


def uv_for(tile: str) -> list[float]:
    if tile == "laser_red":
        tx, ty = TILES["laser_glow"]
        return [round(tx * 4.0 + 0.15, 2), round(ty * 4.0 + 0.15, 2),
                round((tx + 1) * 4.0 - 0.15, 2), round(ty * 4.0 + 1.85, 2)]
    if tile == "tactical_mint":
        tx, ty = TILES["laser_glow"]
        return [round(tx * 4.0 + 0.15, 2), round(ty * 4.0 + 2.15, 2),
                round((tx + 1) * 4.0 - 0.15, 2), round((ty + 1) * 4.0 - 0.15, 2)]
    tx, ty = TILES[tile]
    return [round(tx * 4.0 + 0.15, 2), round(ty * 4.0 + 0.15, 2),
            round((tx + 1) * 4.0 - 0.15, 2), round((ty + 1) * 4.0 - 0.15, 2)]


def el_box(name: str, lo: list[float], hi: list[float], tile: str,
           overrides: dict | None = None, rot: dict | None = None, glow: int = 0) -> dict:
    # NOTE: Intentionally omit JSON 'light_emission' so Iris + Photon/BSL/Solas deferred lmcoord & normals stay 100% clean
    # (in-world brightness is controlled on the ItemDisplay entity via Display.Brightness!).
    _ = glow
    ov = overrides or {}
    faces = {
        side: {"uv": uv_for(ov.get(side, tile)), "texture": "#fx"}
        for side in ("north", "south", "east", "west", "up", "down")
    }
    el = {
        "name": name,
        "from": [round(v, 2) for v in lo],
        "to": [round(v, 2) for v in hi],
        "faces": faces,
    }
    if rot is not None:
        el["rotation"] = rot
    return el


def oct_cyl(els: list[dict], name: str, y0: float, y1: float, radius: float,
            tile: str, tile_alt: str | None = None, glow: int = 0,
            cap_up: str | None = None, cap_down: str | None = None,
            cx: float = 8.0, cz: float = 8.0) -> None:
    """True 8-sided regular octagonal cylinder (0 deg + 45 deg Y-rotated box, zero cap z-fighting)."""
    # For a regular octagon of circumradius R, inscribed square half-width is R * cos(pi/8) ≈ 0.924 * R
    h = round(radius * 0.924, 2)
    ov = {}
    if cap_up:
        ov["up"] = cap_up
    if cap_down:
        ov["down"] = cap_down
    els.append(el_box(name + "_0", [cx - h, y0, cz - h], [cx + h, y1, cz + h], tile, ov, glow=glow))
    # Inset Y by 0.03 on the 45-degree twin so top/bottom caps never z-fight!
    eps = 0.03 if (y1 - y0) > 0.15 else 0.01
    els.append(el_box(
        name + "_45",
        [cx - h, y0 + eps, cz - h],
        [cx + h, y1 - eps, cz + h],
        tile_alt or tile,
        ov,
        rot={"angle": 45, "axis": "y", "origin": [cx, round((y0 + y1) / 2.0, 2), cz]},
        glow=glow,
    ))


def add_delta_fins(els: list[dict], y0: float, y1: float, outer_r: float, thick: float,
                   tile: str, tip_tile: str | None = None) -> None:
    """4 sleek stepped delta stabilizer fins (2-tier trapezoidal silhouette along X and Z, 0.03 Y-inset = zero Z-fighting)."""
    ht = thick / 2.0
    ymid = round(y0 + (y1 - y0) * 0.55, 2)
    r_mid = outer_r * 0.72
    # Lower wide delta base (fin_z inset +-0.03 on Y so crossed fin caps never Z-fight!)
    els.append(el_box("fin_x_lo", [8 - outer_r, y0, 8 - ht], [8 + outer_r, ymid, 8 + ht], tile))
    els.append(el_box("fin_z_lo", [8 - ht, y0 + 0.03, 8 - outer_r], [8 + ht, ymid - 0.03, 8 + outer_r], tile))
    # Upper swept delta taper
    els.append(el_box("fin_x_hi", [8 - r_mid, ymid, 8 - ht], [8 + r_mid, y1, 8 + ht], tip_tile or tile))
    els.append(el_box("fin_z_hi", [8 - ht, ymid + 0.03, 8 - r_mid], [8 + ht, y1 - 0.03, 8 + r_mid], tip_tile or tile))


def add_oct_ring(els: list[dict], name: str, y0: float, y1: float, r_in: float, r_out: float,
                 tile: str, glow: int = 0, rot_tilt: dict | None = None) -> None:
    """Gap-free 8-segment circular/octagonal hollow ring with 0.03+ Y-staggering (zero coplanar Z-fighting!)."""
    if rot_tilt is None:
        # True regular 8-sided octagonal ring via 0-deg + 45-deg Y-rotated bar sets (8 elements, staggered Y planes!)
        chord = round(r_out * 0.54, 2)
        els.append(el_box(name + "_n", [8 - chord, y0, 8 - r_out], [8 + chord, y1, 8 - r_in], tile, glow=glow))
        els.append(el_box(name + "_s", [8 - chord, y0, 8 + r_in], [8 + chord, y1, 8 + r_out], tile, glow=glow))
        els.append(el_box(name + "_w", [8 - r_out, y0 + 0.03, 8 - chord], [8 - r_in, y1 - 0.03, 8 + chord], tile, glow=glow))
        els.append(el_box(name + "_e", [8 + r_in, y0 + 0.03, 8 - chord], [8 + r_out, y1 - 0.03, 8 + chord], tile, glow=glow))
        ym = round((y0 + y1) / 2.0, 2)
        r45 = {"angle": 45, "axis": "y", "origin": [8, ym, 8]}
        els.append(el_box(name + "_dn", [8 - chord, y0 + 0.06, 8 - r_out], [8 + chord, y1 - 0.06, 8 - r_in], tile, rot=r45, glow=glow))
        els.append(el_box(name + "_ds", [8 - chord, y0 + 0.06, 8 + r_in], [8 + chord, y1 - 0.06, 8 + r_out], tile, rot=r45, glow=glow))
        els.append(el_box(name + "_dw", [8 - r_out, y0 + 0.09, 8 - chord], [8 - r_in, y1 - 0.09, 8 + chord], tile, rot=r45, glow=glow))
        els.append(el_box(name + "_de", [8 + r_in, y0 + 0.09, 8 - chord], [8 + r_out, y1 - 0.09, 8 + chord], tile, rot=r45, glow=glow))
    else:
        # Gap-free circular-beveled 8-piece ring sharing one single-axis tilt rotation (8 elements, 1.21.4-safe)
        r_mid = 0.5 * (r_in + r_out)
        w = r_out - r_in
        d = r_mid * 0.7071
        half_c = max(w * 0.62, r_mid * 0.22)
        chord = round(d - half_c + 0.75, 2)
        els.append(el_box(name + "_n", [8 - chord, y0, 8 - r_out], [8 + chord, y1, 8 - r_in], tile, rot=rot_tilt, glow=glow))
        els.append(el_box(name + "_s", [8 - chord, y0, 8 + r_in], [8 + chord, y1, 8 + r_out], tile, rot=rot_tilt, glow=glow))
        els.append(el_box(name + "_w", [8 - r_out, y0 + 0.03, 8 - chord], [8 - r_in, y1 - 0.03, 8 + chord], tile, rot=rot_tilt, glow=glow))
        els.append(el_box(name + "_e", [8 + r_in, y0 + 0.03, 8 - chord], [8 + r_out, y1 - 0.03, 8 + chord], tile, rot=rot_tilt, glow=glow))
        eps = 0.06
        for sx in (-1, 1):
            for sz in (-1, 1):
                cx = 8 + sx * d
                cz = 8 + sz * d
                els.append(el_box(
                    f"{name}_c",
                    [cx - half_c, y0 + eps, cz - half_c],
                    [cx + half_c, y1 - eps, cz + half_c],
                    tile,
                    rot=rot_tilt,
                    glow=glow,
                ))


def add_closed_frame_ring(els: list[dict], name: str, y0: float, y1: float, r_in: float, r_out: float,
                          tile: str, glow: int = 0, rot_tilt: dict | None = None) -> None:
    """Ultra-lean 4-element zero-gap tilted ring frame (used when element budget is tight)."""
    els.append(el_box(name + "_n", [8 - r_out, y0, 8 - r_out], [8 + r_out, y1, 8 - r_in], tile, rot=rot_tilt, glow=glow))
    els.append(el_box(name + "_s", [8 - r_out, y0, 8 + r_in], [8 + r_out, y1, 8 + r_out], tile, rot=rot_tilt, glow=glow))
    els.append(el_box(name + "_w", [8 - r_out, y0, 8 - r_in], [8 - r_in, y1, 8 + r_in], tile, rot=rot_tilt, glow=glow))
    els.append(el_box(name + "_e", [8 + r_in, y0, 8 - r_in], [8 + r_out, y1, 8 + r_in], tile, rot=rot_tilt, glow=glow))


def wrap_fx_model(elements: list[dict], gui_light: str = "side", atlas_name: str = "fx_atlas") -> dict:
    return {
        "gui_light": gui_light,
        "textures": {"fx": f"orbitalarsenal:item/rockets/{atlas_name}", "particle": "#fx"},
        "display": FX_DISPLAY,
        "elements": elements,
    }


# ============================================================================
# 10 SLEEK SCULPTED 3D AEROSPACE ROCKETS (y = 0..32, centered at (8, *, 8))
# ============================================================================

def fx_rocket_nuke() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.8, 2.5, "dark_nozzle", cap_down="fireball", glow=4)
    add_delta_fins(els, 1.0, 9.8, 7.6, 0.85, "titanium", tip_tile="gold_leaf")
    oct_cyl(els, "stage1", 2.8, 12.2, 3.4, "olive_armor")
    oct_cyl(els, "interstage", 12.2, 14.0, 3.55, "ceramic")
    oct_cyl(els, "stage2", 14.0, 19.8, 3.3, "olive_armor")
    oct_cyl(els, "collar", 19.8, 21.6, 3.45, "gold_leaf", glow=6)
    oct_cyl(els, "warhead1", 21.6, 25.4, 2.85, "hazard")
    oct_cyl(els, "warhead2", 25.4, 28.8, 1.95, "hazard")
    oct_cyl(els, "warhead3", 28.8, 31.2, 1.15, "gold_leaf", glow=8)
    els.append(el_box("radar_tip", [7.4, 31.0, 7.4], [8.6, 32.0, 8.6], "gold_leaf", glow=12))
    return wrap_fx_model(els)


def fx_rocket_mirv() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.1, "dark_nozzle", cap_down="fireball")
    oct_cyl(els, "core", 2.6, 17.8, 2.6, "ceramic")
    oct_cyl(els, "core_stripe", 9.0, 11.2, 2.72, "coral_warhead")
    # Twin tall strap-on boosters (left & right along X)
    for bx in (3.1, 12.9):
        els.append(el_box("b_nozzle", [bx - 1.3, 0.2, 6.7], [bx + 1.3, 2.4, 9.3], "dark_nozzle", {"down": "fireball"}))
        els.append(el_box("b_body", [bx - 1.6, 2.4, 6.4], [bx + 1.6, 15.2, 9.6], "titanium"))
        els.append(el_box("b_band", [bx - 1.68, 7.6, 6.32], [bx + 1.68, 9.4, 9.68], "coral_warhead"))
        els.append(el_box("b_cap", [bx - 1.2, 15.2, 6.8], [bx + 1.2, 17.4, 9.2], "gold_leaf"))
    # Widened MIRV payload bus + 3 distinct coral-tipped sub-warhead cones!
    oct_cyl(els, "bus", 17.8, 21.2, 3.9, "titanium")
    oct_cyl(els, "bus_gold", 19.0, 20.4, 4.02, "gold_leaf", glow=8)
    for wx, wz, h_mid, h_tip in ((8.0, 8.0, 26.8, 32.0), (5.0, 8.0, 25.4, 29.8), (11.0, 8.0, 25.4, 29.8)):
        els.append(el_box("sub_lo", [wx - 1.25, 21.2, wz - 1.25], [wx + 1.25, h_mid, wz + 1.25], "titanium"))
        els.append(el_box("sub_hi", [wx - 0.85, h_mid, wz - 0.85], [wx + 0.85, h_tip, wz + 0.85], "coral_warhead", glow=10))
    return wrap_fx_model(els)


def fx_rocket_thermobaric() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 3.0, 2.8, "dark_nozzle", cap_down="fireball")
    # Iconic square box-ring tail shroud
    els.append(el_box("shroud_n", [2.0, 1.5, 2.0], [14.0, 7.4, 2.9], "titanium"))
    els.append(el_box("shroud_s", [2.0, 1.5, 13.1], [14.0, 7.4, 14.0], "titanium"))
    els.append(el_box("shroud_w", [2.0, 1.5, 2.9], [2.9, 7.4, 13.1], "titanium"))
    els.append(el_box("shroud_e", [13.1, 1.5, 2.9], [14.0, 7.4, 13.1], "titanium"))
    add_delta_fins(els, 2.0, 6.8, 5.8, 0.75, "coral_warhead")
    # Bulging glowing pressurized fuel canister caged by 3 heavy titanium ribs
    oct_cyl(els, "fuel_drum", 7.4, 22.8, 4.1, "fireball", glow=14)
    for ry in (7.46, 14.2, 21.2):
        oct_cyl(els, f"rib_{int(ry)}", ry, round(ry + 1.5, 2), 4.35, "titanium")
    oct_cyl(els, "dome_collar", 22.8, 24.4, 4.15, "gold_leaf", glow=8)
    oct_cyl(els, "dome_lo", 24.4, 27.6, 3.55, "titanium")
    oct_cyl(els, "dome_hi", 27.6, 29.6, 2.35, "titanium")
    els.append(el_box("fuse_probe", [7.35, 29.6, 7.35], [8.65, 32.0, 8.65], "gold_leaf", glow=12))
    return wrap_fx_model(els)


def fx_rocket_kinetic() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.8, 1.8, "dark_nozzle", cap_down="plasma_cyan", glow=8)
    add_delta_fins(els, 0.8, 10.6, 6.2, 0.6, "titanium", tip_tile="plasma_cyan")
    oct_cyl(els, "dart_lo", 2.8, 15.0, 2.0, "titanium")
    oct_cyl(els, "mach_band1", 14.6, 16.4, 3.2, "plasma_cyan", glow=15)
    oct_cyl(els, "dart_mid", 16.4, 24.4, 1.65, "ceramic")
    oct_cyl(els, "mach_band2", 22.8, 24.34, 2.6, "plasma_cyan", glow=15)
    oct_cyl(els, "dart_tip", 24.4, 29.2, 1.15, "plasma_cyan", glow=15)
    els.append(el_box("tungsten_needle", [7.45, 29.2, 7.45], [8.55, 32.0, 8.55], "ceramic", glow=15))
    return wrap_fx_model(els)


def fx_rocket_singularity() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.2, "dark_nozzle", cap_down="void_swirl", glow=8)
    add_delta_fins(els, 1.4, 9.8, 6.8, 0.75, "dark_nozzle", tip_tile="void_swirl")
    oct_cyl(els, "obs_hull", 2.6, 19.0, 2.85, "dark_nozzle")
    oct_cyl(els, "void_band", 10.2, 12.2, 3.0, "void_swirl", glow=13)
    oct_cyl(els, "claw_base", 19.0, 21.0, 3.4, "titanium")
    # 4 open containment claw prongs cradling the singularity core!
    for px, pz in ((4.0, 8.0), (12.0, 8.0), (8.0, 4.0), (8.0, 12.0)):
        els.append(el_box("claw", [px - 0.7, 21.0, pz - 0.7], [px + 0.7, 28.8, pz + 0.7], "titanium"))
    # Pitch-black faceted event horizon + glowing tilted accretion halo!
    els.append(el_box("event_horizon", [5.6, 24.2, 5.6], [10.4, 29.0, 10.4], "void_swirl",
                      rot={"angle": 45, "axis": "y", "origin": [8, 26.6, 8]}))
    els.append(el_box("accretion_halo", [2.0, 26.0, 2.0], [14.0, 27.2, 14.0], "void_swirl",
                      overrides={"up": "plasma_cyan", "down": "void_swirl"},
                      rot={"angle": 22.5, "axis": "z", "origin": [8, 26.6, 8]}, glow=15))
    return wrap_fx_model(els)


def fx_rocket_emp() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.2, "dark_nozzle", cap_down="plasma_cyan")
    add_delta_fins(els, 1.2, 9.4, 6.6, 0.75, "titanium", tip_tile="plasma_cyan")
    oct_cyl(els, "lower_stage", 2.6, 15.0, 2.95, "dark_nozzle")
    oct_cyl(els, "gold_collar", 11.4, 13.0, 3.1, "gold_leaf", glow=8)
    oct_cyl(els, "dielectric_core", 15.0, 27.6, 2.05, "copper_coil", glow=11)
    # 3 stacked glowing Tesla induction coil toroids!
    for cy, cr in ((16.2, 3.9), (20.2, 3.6), (24.2, 3.2)):
        oct_cyl(els, f"coil_{int(cy)}", cy, cy + 1.8, cr, "plasma_cyan",
                cap_up="gold_leaf", cap_down="gold_leaf", glow=15)
    els.append(el_box("tesla_spire", [7.3, 27.6, 7.3], [8.7, 32.0, 8.7], "plasma_cyan", glow=15))
    return wrap_fx_model(els)


def fx_rocket_cryo() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.2, "titanium", cap_down="plasma_cyan")
    add_delta_fins(els, 1.2, 9.6, 6.8, 0.75, "glacier_ice", tip_tile="plasma_cyan")
    oct_cyl(els, "dewar_lo", 2.6, 11.0, 3.1, "ceramic")
    oct_cyl(els, "cryo_gauge", 11.0, 14.2, 3.18, "plasma_cyan", glow=14)
    oct_cyl(els, "dewar_hi", 14.2, 19.6, 3.1, "ceramic")
    oct_cyl(els, "collar", 19.6, 21.2, 3.3, "titanium")
    oct_cyl(els, "ice_cone1", 21.2, 25.4, 2.95, "glacier_ice", glow=12)
    add_delta_fins(els, 21.6, 26.2, 4.4, 0.7, "glacier_ice", tip_tile="plasma_cyan")
    oct_cyl(els, "ice_cone2", 25.4, 29.2, 1.9, "plasma_cyan", glow=14)
    els.append(el_box("ice_spire", [7.2, 29.2, 7.2], [8.8, 32.0, 8.8], "glacier_ice", glow=15))
    return wrap_fx_model(els)


def fx_rocket_supernova() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.3, "gold_leaf", cap_down="fireball")
    add_delta_fins(els, 1.2, 9.0, 6.6, 0.75, "gold_leaf")
    oct_cyl(els, "body_lo", 2.6, 13.6, 3.15, "ceramic")
    oct_cyl(els, "mint_gem", 13.6, 16.4, 3.28, "tactical_mint", glow=12)
    oct_cyl(els, "body_hi", 16.4, 21.4, 3.15, "ceramic")
    # Tilted gleaming golden Saturn halo ring (closed zero-gap circular-beveled ring)!
    add_oct_ring(els, "saturn_halo", 14.4, 15.6, 4.6, 7.4, "gold_leaf", glow=15,
                 rot_tilt={"angle": 22.5, "axis": "z", "origin": [8, 15.0, 8]})
    oct_cyl(els, "cap_gold", 21.4, 25.4, 3.45, "gold_leaf", glow=10)
    oct_cyl(els, "cap_mint", 25.4, 28.8, 2.1, "tactical_mint", glow=13)
    els.append(el_box("star_finial", [7.1, 28.8, 7.1], [8.9, 32.0, 8.9], "gold_leaf", glow=15))
    return wrap_fx_model(els)


def fx_rocket_interceptor() -> dict:
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 1.9, "dark_nozzle", cap_down="tactical_mint", glow=8)
    add_delta_fins(els, 1.0, 8.4, 6.0, 0.65, "titanium", tip_tile="gold_leaf")
    oct_cyl(els, "sam_hull", 2.6, 21.6, 2.35, "ceramic")
    oct_cyl(els, "mint_band", 10.0, 12.6, 2.45, "tactical_mint", glow=11)
    # Forward mid-body agile delta canards!
    add_delta_fins(els, 17.0, 21.0, 4.8, 0.55, "tactical_mint")
    oct_cyl(els, "seeker_ring", 21.6, 23.4, 2.42, "tactical_mint", glow=12)
    oct_cyl(els, "seeker_cone", 23.4, 28.4, 1.75, "ceramic")
    oct_cyl(els, "radar_dome", 28.4, 31.4, 1.05, "gold_leaf", glow=14)
    els.append(el_box("tip", [7.5, 31.2, 7.5], [8.5, 32.0, 8.5], "gold_leaf", glow=15))
    return wrap_fx_model(els)


def fx_rocket_spacecraft() -> dict:
    els: list[dict] = []
    oct_cyl(els, "core_nozzle", 0.0, 2.6, 2.3, "dark_nozzle", cap_down="plasma_cyan", glow=6)
    oct_cyl(els, "core_stage", 2.6, 17.8, 3.1, "ceramic")
    oct_cyl(els, "interstage_dark", 17.6, 19.2, 3.22, "dark_nozzle")
    oct_cyl(els, "interstage_gold", 19.2, 20.6, 3.25, "gold_leaf", glow=8)
    # Twin tall orbital side boosters with gold nosecones
    for bx in (2.8, 13.2):
        els.append(el_box("orb_b_noz", [bx - 1.2, 0.2, 6.8], [bx + 1.2, 2.2, 9.2], "dark_nozzle", {"down": "fireball"}))
        els.append(el_box("orb_b_body", [bx - 1.6, 2.2, 6.4], [bx + 1.6, 15.6, 9.6], "ceramic"))
        els.append(el_box("orb_b_ring", [bx - 1.68, 8.2, 6.32], [bx + 1.68, 9.4, 9.68], "dark_nozzle"))
        els.append(el_box("orb_b_cone", [bx - 1.15, 15.6, 6.85], [bx + 1.15, 18.2, 9.15], "gold_leaf"))
    # Conical crew command capsule with glowing cyan viewport + Launch Escape System spire!
    oct_cyl(els, "capsule_lo", 20.6, 24.4, 2.8, "ceramic")
    oct_cyl(els, "viewport_ring", 21.8, 23.4, 2.92, "plasma_cyan", glow=14)
    oct_cyl(els, "capsule_hi", 24.4, 27.6, 1.85, "ceramic")
    els.append(el_box("les_tower", [7.35, 27.6, 7.35], [8.65, 30.8, 8.65], "titanium"))
    els.append(el_box("les_cap", [7.1, 30.8, 7.1], [8.9, 32.0, 8.9], "gold_leaf", glow=12))
    return wrap_fx_model(els)


def fx_rocket_cruise() -> dict:
    """Winged low-altitude cruise missile Kalibr: ceramic/slate fuselage, swept stub wings, underslung jet intake, red-gold nose."""
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 1.85, "dark_nozzle", cap_down="fireball", glow=6)
    add_delta_fins(els, 1.0, 6.4, 5.2, 0.6, "titanium", tip_tile="gold_leaf")
    oct_cyl(els, "fuselage", 2.6, 21.8, 2.35, "ceramic")
    oct_cyl(els, "coral_band", 8.2, 10.0, 2.46, "coral_warhead")
    # Swept stub cruise wings along X (22.5 deg backward sweep toward -Y, cleanly embedded in fuselage!)
    rot_l = {"angle": 22.5, "axis": "z", "origin": [6.6, 14.2, 8.0]}
    rot_r = {"angle": -22.5, "axis": "z", "origin": [9.4, 14.2, 8.0]}
    els.append(el_box("wing_l", [-6.4, 12.2, 7.4], [7.2, 16.0, 8.6], "titanium", rot=rot_l))
    els.append(el_box("wing_r", [8.8, 12.2, 7.4], [22.4, 16.0, 8.6], "titanium", rot=rot_r))
    els.append(el_box("wingtip_l", [-8.2, 12.4, 7.45], [-6.3, 15.8, 8.55], "gold_leaf", rot=rot_l, glow=6))
    els.append(el_box("wingtip_r", [22.3, 12.4, 7.45], [24.2, 15.8, 8.55], "gold_leaf", rot=rot_r, glow=6))
    # Underslung turbojet air-intake nacelle along +Z
    els.append(el_box("intake_pylon", [7.1, 5.4, 9.0], [8.9, 11.8, 10.4], "titanium"))
    els.append(el_box("intake_duct", [6.2, 4.4, 10.0], [9.8, 12.6, 13.0], "dark_nozzle",
                      overrides={"down": "fireball", "up": "titanium"}))
    els.append(el_box("intake_lip", [6.0, 12.2, 10.1], [10.0, 13.3, 13.2], "gold_leaf", glow=6))
    # Red-gold terrain-following radome nosecone + cyan optical eye
    oct_cyl(els, "nose_gold", 21.8, 23.4, 2.46, "gold_leaf", glow=6)
    oct_cyl(els, "nose_lo", 23.4, 27.4, 2.0, "coral_warhead")
    oct_cyl(els, "nose_hi", 27.4, 30.6, 1.25, "coral_warhead")
    els.append(el_box("seeker_eye", [7.1, 24.4, 5.85], [8.9, 26.2, 10.15], "plasma_cyan", glow=13))
    els.append(el_box("pitot", [7.45, 30.6, 7.45], [8.55, 32.0, 8.55], "gold_leaf", glow=12))
    return wrap_fx_model(els)


def fx_rocket_bunker_buster() -> dict:
    """Deep Penetrator Proboinik: heavy dark tungsten cylinder, molten-gold collars, faceted chisel tip & gold fins."""
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.8, 2.35, "dark_nozzle", cap_down="fireball", glow=4)
    add_delta_fins(els, 1.2, 8.6, 6.4, 0.95, "gold_leaf", tip_tile="titanium")
    oct_cyl(els, "tungsten_lo", 2.8, 12.6, 3.25, "dark_nozzle")
    oct_cyl(els, "gold_band1", 8.2, 9.8, 3.42, "gold_leaf", glow=6)
    oct_cyl(els, "armor_sleeve", 12.6, 19.8, 3.35, "titanium")
    oct_cyl(els, "gold_band2", 19.8, 21.5, 3.5, "gold_leaf", glow=8)
    # 4 heavy vertical tungsten armor-rib plates flanking midsection
    els.append(el_box("rib_n", [7.1, 12.8, 4.4], [8.9, 19.6, 5.2], "dark_nozzle"))
    els.append(el_box("rib_s", [7.1, 12.8, 10.8], [8.9, 19.6, 11.6], "dark_nozzle"))
    els.append(el_box("rib_w", [4.4, 12.8, 7.1], [5.2, 19.6, 8.9], "dark_nozzle"))
    els.append(el_box("rib_e", [10.8, 12.8, 7.1], [11.6, 19.6, 8.9], "dark_nozzle"))
    # Superheated thermal collar + heavy faceted tungsten CHISEL penetrator nose!
    oct_cyl(els, "heat_collar", 21.5, 23.2, 3.45, "fireball", glow=13)
    els.append(el_box("chisel_base", [5.0, 23.2, 5.2], [11.0, 26.2, 10.8], "dark_nozzle"))
    els.append(el_box("chisel_mid", [5.5, 26.2, 6.4], [10.5, 29.0, 9.6], "titanium"))
    els.append(el_box("chisel_blade", [6.0, 29.0, 7.25], [10.0, 31.3, 8.75], "titanium",
                      overrides={"up": "gold_leaf"}, glow=8))
    els.append(el_box("chisel_tip", [6.6, 31.1, 7.5], [9.4, 32.0, 8.5], "gold_leaf", glow=12))
    return wrap_fx_model(els)


def fx_rocket_cluster() -> dict:
    """Tactical MLRS Canister Rocket Uragan: olive canister body, hazard rings, bomblet ports & grid tail fins."""
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.15, "dark_nozzle", cap_down="fireball")
    # Iconic MLRS grid/lattice box-shroud tail stabilizer fins
    add_closed_frame_ring(els, "grid_box", 1.4, 6.0, 4.65, 5.4, "titanium")
    add_delta_fins(els, 1.2, 6.8, 5.2, 0.65, "olive_armor", tip_tile="titanium")
    # Military olive canister + twin amber-black hazard rings + glowing submunition ports!
    oct_cyl(els, "mlrs_motor", 2.6, 11.2, 3.05, "olive_armor")
    oct_cyl(els, "haz_lo", 11.2, 13.2, 3.22, "hazard")
    oct_cyl(els, "dispenser_bay", 13.2, 21.2, 3.0, "olive_armor")
    els.append(el_box("bomblets_x", [4.6, 14.0, 6.6], [11.4, 20.4, 9.4], "fireball", glow=12))
    els.append(el_box("bomblets_z", [6.6, 14.03, 4.6], [9.4, 20.37, 11.4], "fireball", glow=12))
    oct_cyl(els, "haz_hi", 21.2, 23.2, 3.18, "hazard")
    oct_cyl(els, "cap_lo", 23.2, 27.6, 2.7, "titanium")
    oct_cyl(els, "cap_hi", 27.6, 30.6, 1.8, "titanium")
    els.append(el_box("fuze_tip", [7.1, 30.6, 7.1], [8.9, 32.0, 8.9], "gold_leaf", glow=12))
    return wrap_fx_model(els)


def fx_rocket_incendiary() -> dict:
    """White-Phosphorus / Napalm Rocket Napalm: crimson-charcoal hull, bright white-orange bands & glowing thermal nose."""
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.8, 2.25, "dark_nozzle", cap_down="fireball", glow=6)
    add_delta_fins(els, 1.2, 9.4, 6.6, 0.75, "dark_nozzle", tip_tile="coral_warhead")
    oct_cyl(els, "char_booster", 2.8, 11.0, 3.1, "dark_nozzle")
    oct_cyl(els, "wp_ring1", 11.0, 12.8, 3.35, "ceramic", glow=10)
    oct_cyl(els, "napalm_hull", 12.8, 21.2, 3.35, "coral_warhead")
    oct_cyl(els, "thermal_vent", 15.6, 18.4, 3.5, "fireball", glow=15)
    # 4 vertical charcoal thermal-cage ribs framing the incendiary warhead
    els.append(el_box("cage_n", [7.2, 12.6, 4.45], [8.8, 21.4, 5.15], "dark_nozzle"))
    els.append(el_box("cage_s", [7.2, 12.6, 10.85], [8.8, 21.4, 11.55], "dark_nozzle"))
    els.append(el_box("cage_w", [4.45, 12.6, 7.2], [5.15, 21.4, 8.8], "dark_nozzle"))
    els.append(el_box("cage_e", [10.85, 12.6, 7.2], [11.55, 21.4, 8.8], "dark_nozzle"))
    oct_cyl(els, "wp_ring2", 21.2, 23.0, 3.35, "ceramic", glow=10)
    oct_cyl(els, "nose_lo", 23.0, 27.0, 2.75, "coral_warhead", glow=10)
    oct_cyl(els, "nose_hi", 27.0, 30.2, 1.85, "fireball", glow=15)
    els.append(el_box("wp_tip", [7.15, 30.2, 7.15], [8.85, 32.0, 8.85], "ceramic", glow=15))
    return wrap_fx_model(els)


def fx_rocket_tsar() -> dict:
    """AN602 Tsar Bomba Megaton Carrier: massive bulky charcoal/white-ringed ovoid hull, gold radiation bands & broad tail shroud."""
    els: list[dict] = []
    oct_cyl(els, "nozzle", 0.0, 2.6, 2.75, "dark_nozzle", cap_down="fireball", glow=6)
    # Iconic broad AN602 cylindrical/ring tail shroud + crossed stabilizer vanes!
    for sname, lo, hi in (
        ("shroud_n", [1.4, 1.6, 1.4], [14.6, 7.0, 2.4]),
        ("shroud_s", [1.4, 1.6, 13.6], [14.6, 7.0, 14.6]),
        ("shroud_w", [1.4, 1.6, 2.4], [2.4, 7.0, 13.6]),
        ("shroud_e", [13.6, 1.6, 2.4], [14.6, 7.0, 13.6]),
    ):
        els.append(el_box(sname, lo, hi, "titanium", overrides={"up": "gold_leaf", "down": "gold_leaf"}))
    els.append(el_box("vane_x", [2.2, 2.2, 7.55], [13.8, 7.2, 8.45], "gold_leaf"))
    els.append(el_box("vane_z", [7.55, 2.23, 2.2], [8.45, 7.17, 13.8], "gold_leaf"))
    # Massive bulky charcoal & white-ringed ovoid megaton casing (radius up to 5.5!)
    oct_cyl(els, "tail_cone", 2.6, 8.4, 3.65, "dark_nozzle")
    oct_cyl(els, "white_ring1", 8.4, 10.2, 4.85, "ceramic")
    oct_cyl(els, "mega_core", 10.2, 21.8, 5.25, "dark_nozzle")
    oct_cyl(els, "rad_hazard", 14.4, 17.0, 5.48, "hazard", glow=10)
    oct_cyl(els, "rad_gold", 17.0, 18.4, 5.52, "gold_leaf", glow=12)
    oct_cyl(els, "white_ring2", 21.8, 23.6, 4.65, "ceramic")
    # Rounded blunt megaton nose dome + triple barometric sensor probes!
    oct_cyl(els, "nose_dome", 23.6, 27.6, 3.65, "dark_nozzle")
    oct_cyl(els, "nose_cap", 27.6, 29.6, 2.25, "gold_leaf", glow=12)
    els.append(el_box("probe_c", [7.3, 29.6, 7.3], [8.7, 32.0, 8.7], "gold_leaf", glow=15))
    els.append(el_box("probe_l", [4.9, 28.0, 7.45], [6.0, 30.8, 8.55], "gold_leaf", glow=12))
    els.append(el_box("probe_r", [10.0, 28.0, 7.45], [11.1, 30.8, 8.55], "gold_leaf", glow=12))
    return wrap_fx_model(els)


# ============================================================================
# 4 FLIGHT & PARACHUTE 3D MESHES
# ============================================================================

def fx_exhaust_plume() -> dict:
    """Nozzle throat at y=8, blazing multi-layer jet shooting downward to y=-16 with Mach shock diamonds."""
    els: list[dict] = []
    # Blazing white-gold inner core lance
    oct_cyl(els, "core_top", 1.0, 8.0, 2.4, "fireball", glow=15)
    oct_cyl(els, "core_mid", -7.0, 1.5, 1.7, "fireball", glow=15)
    oct_cyl(els, "core_tip", -14.5, -6.5, 0.9, "fireball", glow=15)
    # Outer billowing fiery plasma veil
    oct_cyl(els, "veil_top", -2.0, 7.8, 3.8, "fireball", glow=15)
    oct_cyl(els, "veil_mid", -10.5, -1.5, 2.8, "coral_warhead", glow=14)
    oct_cyl(els, "veil_tail", -16.0, -10.0, 1.6, "coral_warhead", glow=12)
    # 3 crisp glowing Mach shock diamonds suspended inside the supersonic plume!
    for dy, r in ((3.2, 2.9), (-2.75, 2.3), (-8.4, 1.6)):
        els.append(el_box(f"mach_{int(round(dy))}", [8 - r, dy - 1.1, 8 - r], [8 + r, dy + 1.1, 8 + r],
                          "plasma_cyan", rot={"angle": 45, "axis": "y", "origin": [8, dy, 8]}, glow=15))
    return wrap_fx_model(els)


def fx_mach_cone() -> dict:
    """Crisp translucent white-cyan Prandtl-Glauert supersonic vapor cone (apex y=15.6 flaring to skirt y=1.5)."""
    els: list[dict] = []
    # Razor-bright white-cyan supersonic nose shock collar (tight around rocket body)
    add_oct_ring(els, "apex_ring", 12.6, 15.6, 2.8, 6.2, "plasma_cyan", glow=15)
    # Mid flared condensation vapor cone wall
    add_oct_ring(els, "mid_cone", 7.2, 12.8, 6.4, 12.4, "plasma_cyan", glow=14)
    # Wide billowing translucent Prandtl-Glauert vapor skirt trailing aft
    add_oct_ring(els, "skirt_cone", 1.5, 7.6, 12.0, 19.2, "plasma_cyan", glow=12)
    return wrap_fx_model(els)


def fx_reentry_plasma() -> dict:
    """Sculpted glowing orange-gold-white plasma bow-shock heatshield cup (bow apex +Y y=17.6, wake trails to -Y)."""
    els: list[dict] = []
    # Blazing white-gold stagnation bow-shock cap at front apex (+Y)
    oct_cyl(els, "bow_apex", 14.4, 17.6, 5.8, "gold_leaf", tile_alt="fireball", glow=15)
    # Curved incandescent orange-gold plasma heatshield bowl
    oct_cyl(els, "shock_bowl", 10.2, 14.8, 10.6, "fireball", tile_alt="gold_leaf", glow=15)
    # Hollow glowing fiery ionization wake collar sweeping back around warhead/capsule sides
    add_oct_ring(els, "plasma_skirt", 4.6, 10.6, 9.4, 14.4, "fireball", glow=15)
    # 4 trailing +-22.5 deg supersonic ionized plasma slipstream tongues licking backward (-Y)!
    els.append(el_box("wake_n", [4.8, -1.6, -5.8], [11.2, 7.6, -3.2], "coral_warhead",
                      rot={"angle": -22.5, "axis": "x", "origin": [8, 4.5, -4.5]}, glow=14))
    els.append(el_box("wake_s", [4.8, -1.6, 19.2], [11.2, 7.6, 21.8], "coral_warhead",
                      rot={"angle": 22.5, "axis": "x", "origin": [8, 4.5, 20.5]}, glow=14))
    els.append(el_box("wake_w", [-5.8, -1.6, 4.8], [-3.2, 7.6, 11.2], "coral_warhead",
                      rot={"angle": 22.5, "axis": "z", "origin": [-4.5, 4.5, 8]}, glow=14))
    els.append(el_box("wake_e", [19.2, -1.6, 4.8], [21.8, 7.6, 11.2], "coral_warhead",
                      rot={"angle": -22.5, "axis": "z", "origin": [20.5, 4.5, 8]}, glow=14))
    return wrap_fx_model(els)


def fx_evac_beacon() -> dict:
    """Deployable 3D lunar surface tripod evacuation beacon (feet flush at y=0.0, antenna crest y=31.8)."""
    els: list[dict] = []
    # 4 splayed armored titanium tripod struts angled +-22.5 deg down to golden lunar landing pads at y=0.0!
    els.append(el_box("leg_w", [1.6, 0.2, 7.1], [3.2, 10.6, 8.9], "titanium",
                      rot={"angle": -22.5, "axis": "z", "origin": [2.4, 5.4, 8.0]}))
    els.append(el_box("leg_e", [12.8, 0.2, 7.1], [14.4, 10.6, 8.9], "titanium",
                      rot={"angle": 22.5, "axis": "z", "origin": [13.6, 5.4, 8.0]}))
    els.append(el_box("leg_n", [7.1, 0.2, 1.6], [8.9, 10.6, 3.2], "titanium",
                      rot={"angle": 22.5, "axis": "x", "origin": [8.0, 5.4, 2.4]}))
    els.append(el_box("leg_s", [7.1, 0.2, 12.8], [8.9, 10.6, 14.4], "titanium",
                      rot={"angle": -22.5, "axis": "x", "origin": [8.0, 5.4, 13.6]}))
    # Golden landing foot pads flush at y=0.0
    for fx, fz in ((0.4, 8.0), (15.6, 8.0), (8.0, 0.4), (8.0, 15.6)):
        els.append(el_box("foot", [fx - 1.5, 0.0, fz - 1.5], [fx + 1.5, 1.1, fz + 1.5], "gold_leaf", glow=4))
    # Armored octagonal transponder body + glowing cyan core band (y=6.8..16.2)
    oct_cyl(els, "body_lo", 6.8, 9.6, 4.8, "titanium")
    oct_cyl(els, "core_cyan", 9.6, 13.4, 4.4, "plasma_cyan", glow=15)
    oct_cyl(els, "body_hi", 13.4, 16.0, 4.9, "gold_leaf", glow=8)
    # Flared upward-facing parabolic orbital extraction dish bowl (y=16.0..20.2)
    oct_cyl(els, "dish_rim", 16.0, 18.2, 7.6, "titanium", cap_up="plasma_cyan", glow=6)
    oct_cyl(els, "dish_glow", 18.0, 19.6, 5.8, "plasma_cyan", glow=15)
    # Central telescoping gold mast + pulsing extraction transponder beacon + uplink pulse collar (y=19.6..31.8)
    els.append(el_box("mast", [7.2, 19.6, 7.2], [8.8, 28.4, 8.8], "gold_leaf", glow=10))
    els.append(el_box("pulse_ring", [4.8, 24.4, 4.8], [11.2, 25.6, 11.2], "plasma_cyan",
                      rot={"angle": 45, "axis": "y", "origin": [8, 25.0, 8]}, glow=15))
    els.append(el_box("beacon_orb", [6.4, 28.4, 6.4], [9.6, 31.8, 9.6], "plasma_cyan",
                      rot={"angle": 45, "axis": "y", "origin": [8, 30.1, 8]}, glow=15))
    return wrap_fx_model(els)


# ============================================================================
# 7 PHASE 5.1 (v5.1.0) ORBITAL & WARHEAD WORLD PROPS
# ============================================================================

def fx_satellite() -> dict:
    """Orbital relay satellite: golden MLI bus at (8,8,8), +Z parabolic dish, +-X solar wings (-14..30), -Z ion thruster."""
    els: list[dict] = []
    # Golden MLI foil octagonal satellite bus core centered at (8, 8, 8)
    oct_cyl(els, "bus_foil", 4.6, 11.4, 3.8, "gold_leaf", glow=4)
    oct_cyl(els, "bus_cap_lo", 4.0, 4.7, 3.4, "titanium")
    oct_cyl(els, "bus_cap_hi", 11.3, 12.0, 3.4, "titanium")

    # Wide dual blue-gold photovoltaic solar wings extending along +-X (x = -14.0 .. 30.0)
    wing_tilt = {"angle": 22.5, "axis": "x", "origin": [8.0, 8.0, 8.0]}
    els.append(el_box("boom_l", [-13.6, 7.45, 7.45], [4.4, 8.55, 8.55], "titanium", rot=wing_tilt))
    els.append(el_box("boom_r", [11.6, 7.45, 7.45], [29.6, 8.55, 8.55], "titanium", rot=wing_tilt))
    # Left & right solar wing panels (vivid blue glacier photovoltaic grid + gleaming gold frame trim)
    els.append(el_box("wing_l_frame", [-14.0, 7.6, 3.4], [2.4, 8.4, 12.6], "gold_leaf", rot=wing_tilt, glow=5))
    els.append(el_box("wing_l_cells", [-13.4, 7.52, 4.0], [1.8, 8.48, 12.0], "glacier_ice", rot=wing_tilt, glow=10))
    els.append(el_box("wing_r_frame", [13.6, 7.6, 3.4], [30.0, 8.4, 12.6], "gold_leaf", rot=wing_tilt, glow=5))
    els.append(el_box("wing_r_cells", [14.2, 7.52, 4.0], [29.4, 8.48, 12.0], "glacier_ice", rot=wing_tilt, glow=10))

    # Crisp parabolic white-cyan comms dish facing +Z (z = 11.6 .. 15.8)
    els.append(el_box("dish_mount", [7.1, 7.1, 11.2], [8.9, 8.9, 13.0], "titanium"))
    els.append(el_box("dish_rim_a", [4.4, 4.4, 12.6], [11.6, 11.6, 13.6], "ceramic",
                      overrides={"south": "plasma_cyan"}, glow=8))
    els.append(el_box("dish_rim_b", [4.4, 4.4, 12.63], [11.6, 11.6, 13.57], "ceramic",
                      overrides={"south": "plasma_cyan"},
                      rot={"angle": 45, "axis": "z", "origin": [8.0, 8.0, 13.1]}, glow=8))
    els.append(el_box("dish_feed", [7.5, 7.5, 13.5], [8.5, 8.5, 15.5], "gold_leaf", glow=10))
    els.append(el_box("dish_tip", [7.2, 7.2, 15.2], [8.8, 8.8, 16.2], "plasma_cyan", glow=15))

    # Rear cyan ion thruster nozzle facing -Z (z = 1.6 .. 4.6)
    els.append(el_box("thruster_bell", [6.3, 6.3, 2.5], [9.7, 9.7, 4.7], "dark_nozzle",
                      overrides={"north": "plasma_cyan"}))
    els.append(el_box("ion_glow", [6.7, 6.7, 1.4], [9.3, 9.3, 2.7], "plasma_cyan", glow=15))

    # Top red/amber navigation strobe beacon (+Y)
    els.append(el_box("beacon_mast", [7.5, 12.0, 7.5], [8.5, 14.0, 8.5], "titanium"))
    els.append(el_box("beacon_nub", [7.0, 13.8, 7.0], [9.0, 15.6, 9.0], "laser_red", glow=15))
    return wrap_fx_model(els)


def fx_cargo_pod() -> dict:
    """Armored OrbitalArsenal orbital supply capsule (base flush y=0.0 -> top recovery ring y=24.0)."""
    els: list[dict] = []
    # 4 golden landing legs + angled shock struts resting flush at y = 0.0
    els.append(el_box("leg_w", [1.8, 0.4, 7.2], [3.2, 7.0, 8.8], "titanium",
                      rot={"angle": -22.5, "axis": "z", "origin": [2.5, 3.7, 8.0]}))
    els.append(el_box("leg_e", [12.8, 0.4, 7.2], [14.2, 7.0, 8.8], "titanium",
                      rot={"angle": 22.5, "axis": "z", "origin": [13.5, 3.7, 8.0]}))
    els.append(el_box("leg_n", [7.2, 0.4, 1.8], [8.8, 7.0, 3.2], "titanium",
                      rot={"angle": 22.5, "axis": "x", "origin": [8.0, 3.7, 2.5]}))
    els.append(el_box("leg_s", [7.2, 0.4, 12.8], [8.8, 7.0, 14.2], "titanium",
                      rot={"angle": -22.5, "axis": "x", "origin": [8.0, 3.7, 13.5]}))
    for fx, fz in ((0.8, 8.0), (15.2, 8.0), (8.0, 0.8), (8.0, 15.2)):
        els.append(el_box("pad", [fx - 1.4, 0.0, fz - 1.4], [fx + 1.4, 1.1, fz + 1.4], "gold_leaf", glow=4))

    # Armored octagonal graphite/amber cargo canister body (y = 3.2 .. 19.2)
    oct_cyl(els, "base_skirt", 3.2, 5.4, 6.2, "dark_nozzle")
    oct_cyl(els, "hazard_band", 5.4, 7.2, 6.9, "hazard", glow=4)
    oct_cyl(els, "cargo_hull", 7.2, 15.8, 6.7, "titanium", tile_alt="gold_leaf")
    oct_cyl(els, "cyan_telemetry", 11.0, 12.6, 6.95, "plasma_cyan", glow=15)
    oct_cyl(els, "upper_shoulder", 15.8, 19.2, 5.2, "titanium")

    # Top golden recovery ring & locator beacon (y = 19.2 .. 24.0)
    oct_cyl(els, "recovery_collar", 19.2, 21.0, 3.4, "gold_leaf", glow=8)
    els.append(el_box("yoke_arch", [5.2, 21.0, 7.3], [10.8, 22.8, 8.7], "gold_leaf", glow=8))
    els.append(el_box("top_beacon", [6.9, 22.4, 6.9], [9.1, 24.0, 9.1], "plasma_cyan", glow=15))
    return wrap_fx_model(els)


def fx_reactor_core() -> dict:
    """Glowing multi-faceted thermonuclear plasma core for Fusion Reactor Helios (centered at (8,8,8))."""
    els: list[dict] = []
    # Radiant white-gold-cyan faceted thermonuclear diamond plasma heart
    oct_cyl(els, "plasma_eq", 3.4, 12.6, 6.4, "fireball", tile_alt="plasma_cyan", glow=15)
    oct_cyl(els, "plasma_poles", 0.8, 15.2, 4.0, "plasma_cyan", tile_alt="gold_leaf", glow=15)
    els.append(el_box("diamond_x", [3.6, 3.6, 3.6], [12.4, 12.4, 12.4], "gold_leaf",
                      rot={"angle": 45, "axis": "x", "origin": [8.0, 8.0, 8.0]}, glow=15))
    els.append(el_box("diamond_z", [3.8, 3.8, 3.8], [12.2, 12.2, 12.2], "plasma_cyan",
                      rot={"angle": 45, "axis": "z", "origin": [8.0, 8.0, 8.0]}, glow=15))
    # Metallic containment equator collar & polar magnetic pinch caps
    add_oct_ring(els, "eq_collar", 7.0, 9.0, 6.6, 8.4, "titanium", glow=6)
    oct_cyl(els, "pole_top", 15.0, 16.4, 2.8, "gold_leaf", glow=12)
    oct_cyl(els, "pole_bot", -0.4, 1.0, 2.8, "gold_leaf", glow=12)
    return wrap_fx_model(els)


def fx_reactor_ring() -> dict:
    """Sleek octagonal magnetic containment torus ring centered at (8,8,8) (outer radius ~14 units)."""
    els: list[dict] = []
    # Inner glowing cyan plasma flux coil (r = 10.6 .. 12.4)
    add_oct_ring(els, "flux_cyan", 6.8, 9.2, 10.6, 12.4, "plasma_cyan", glow=15)
    # Outer slim golden-copper magnetic induction torus casing (r = 12.3 .. 14.3)
    add_oct_ring(els, "coil_outer", 6.5, 9.5, 12.3, 14.3, "copper_coil", glow=12)
    return wrap_fx_model(els)


def fx_hologlobe() -> dict:
    """Translucent cyan holographic globe with tilted golden-cyan Saturn rings centered at (8,8,8)."""
    els: list[dict] = []
    # Translucent glowing cyan holographic sphere
    oct_cyl(els, "holo_eq", 3.8, 12.2, 6.2, "plasma_cyan", tile_alt="glacier_ice", glow=15)
    oct_cyl(els, "holo_mid", 2.0, 14.0, 4.7, "glacier_ice", tile_alt="plasma_cyan", glow=15)
    oct_cyl(els, "holo_poles", 0.6, 15.4, 2.7, "plasma_cyan", glow=15)
    # Glowing mint holographic polar spindle
    els.append(el_box("axis_spindle", [7.45, -1.8, 7.45], [8.55, 17.8, 8.55], "tactical_mint", glow=15))
    # Tilted (22.5 deg Z) concentric octagonal golden-cyan holographic Saturn rings!
    tilt = {"angle": 22.5, "axis": "z", "origin": [8.0, 8.0, 8.0]}
    add_oct_ring(els, "saturn_gold", 7.3, 8.7, 8.8, 11.6, "gold_leaf", glow=15, rot_tilt=tilt)
    add_oct_ring(els, "saturn_cyan", 7.5, 8.5, 12.8, 14.8, "plasma_cyan", glow=15, rot_tilt=tilt)
    return wrap_fx_model(els)


def fx_mirv_warhead() -> dict:
    """Sharp conical hypersonic MIRV reentry warhead (+Y nosecone tip y=28, base y=2, cyan plasma trail y=-8..2)."""
    els: list[dict] = []
    # Glowing cyan-white base plasma trail (y = -8.0 .. 2.4)
    oct_cyl(els, "trail_tail", -8.0, -2.2, 1.15, "plasma_cyan", glow=15)
    oct_cyl(els, "trail_base", -2.4, 2.4, 2.45, "plasma_cyan", glow=15)
    # Armored dark graphite warhead body + compact reentry fins + coral hazard collar (y = 2.0 .. 12.4)
    add_delta_fins(els, 2.2, 7.8, 5.8, 0.65, "titanium", tip_tile="gold_leaf")
    oct_cyl(els, "body", 2.0, 10.4, 3.9, "dark_nozzle")
    oct_cyl(els, "hazard_collar", 10.4, 12.4, 4.05, "coral_warhead", glow=11)
    # Sharp glowing amber-gold ablative reentry heat-shield cone tapering to +Y tip (y = 12.4 .. 28.0)
    oct_cyl(els, "cone_1", 12.4, 17.4, 3.7, "gold_leaf", tile_alt="fireball", glow=14)
    oct_cyl(els, "cone_2", 17.4, 21.8, 2.6, "fireball", tile_alt="gold_leaf", glow=15)
    oct_cyl(els, "cone_3", 21.8, 25.6, 1.55, "gold_leaf", glow=15)
    els.append(el_box("nose_tip", [7.3, 25.4, 7.3], [8.7, 28.0, 8.7], "fireball", glow=15))
    return wrap_fx_model(els)


def fx_console_holo() -> dict:
    """Crisp tilted floating holographic OrbitalArsenal console screen + thin pedestal emitter (y=0..20, facing +Z)."""
    els: list[dict] = []
    # Thin beveled metallic pedestal plinth flush at y = 0.0
    els.append(el_box("base_plinth", [2.6, 0.0, 3.8], [13.4, 1.3, 12.2], "titanium"))
    els.append(el_box("base_gold_trim", [3.4, 1.2, 4.4], [12.6, 1.9, 11.6], "gold_leaf", glow=6))
    els.append(el_box("pedestal_stem", [6.3, 1.8, 6.4], [9.7, 8.6, 9.6], "dark_nozzle"))
    # Glowing cyan hologram projector emitter head (y = 8.4 .. 9.8)
    els.append(el_box("emitter_housing", [4.4, 8.3, 5.6], [11.6, 9.4, 10.4], "titanium"))
    els.append(el_box("emitter_lens", [5.0, 9.2, 6.2], [11.0, 9.9, 9.8], "plasma_cyan", glow=15))
    # Subtle glowing projection beam rising from emitter into floating screen
    els.append(el_box("proj_beam", [5.8, 9.8, 7.4], [10.2, 11.6, 8.6], "plasma_cyan", glow=14))

    # Tilted (-22.5 deg X) floating holographic OrbitalArsenal console screen facing +Z (y = 10.8 .. 20.2)!
    tilt = {"angle": -22.5, "axis": "x", "origin": [8.0, 15.4, 8.0]}
    els.append(el_box("holo_screen", [-1.6, 11.24, 7.65], [17.6, 19.56, 8.35], "plasma_cyan", rot=tilt, glow=15))
    # Gold top & bottom holographic HUD frame rails + side brackets (strictly non-coplanar!)
    els.append(el_box("rail_top", [-2.0, 19.4, 7.45], [18.0, 20.2, 8.55], "gold_leaf", rot=tilt, glow=15))
    els.append(el_box("rail_bot", [-2.0, 10.6, 7.45], [18.0, 11.4, 8.55], "gold_leaf", rot=tilt, glow=15))
    els.append(el_box("rail_l", [-2.0, 11.42, 7.55], [-1.2, 19.38, 8.45], "gold_leaf", rot=tilt, glow=14))
    els.append(el_box("rail_r", [17.2, 11.42, 7.55], [18.0, 19.38, 8.45], "gold_leaf", rot=tilt, glow=14))
    # Floating orbital telemetry graphics cleanly in front of +Z display face (zero z-fighting!)
    els.append(el_box("ui_header", [-0.4, 17.9, 8.44], [7.4, 18.8, 8.78], "gold_leaf", rot=tilt, glow=15))
    els.append(el_box("ui_status", [12.0, 17.9, 8.44], [16.4, 18.8, 8.78], "tactical_mint", rot=tilt, glow=15))
    els.append(el_box("ui_bar1", [-0.4, 15.6, 8.44], [9.0, 16.5, 8.74], "tactical_mint", rot=tilt, glow=15))
    els.append(el_box("ui_bar2", [-0.4, 13.7, 8.44], [6.8, 14.6, 8.74], "gold_leaf", rot=tilt, glow=15))
    els.append(el_box("ui_radar", [10.4, 12.4, 8.42], [16.2, 16.8, 8.70], "glacier_ice", rot=tilt, glow=15))
    els.append(el_box("ui_target", [12.5, 13.9, 8.68], [14.1, 15.5, 9.02], "laser_red", rot=tilt, glow=15))
    return wrap_fx_model(els)


def fx_parachute_canopy() -> dict:
    """SEAMLESS curved hemispherical dome parachute (zero gaps, smooth dome profile!) + 4 shroud cords to y=-8."""
    els: list[dict] = []
    # Smooth hemispherical 4-tier octagonal dome (true circular arc profile, alternating orange/white gores!)
    oct_cyl(els, "apex_vent", 18.4, 19.3, 3.4, "gold_leaf", glow=8)
    oct_cyl(els, "dome_crown", 16.4, 18.5, 7.8, "chute_orange", tile_alt="chute_white")
    oct_cyl(els, "dome_upper", 13.6, 16.5, 11.6, "chute_white", tile_alt="chute_orange")
    oct_cyl(els, "dome_mid", 10.4, 13.7, 13.9, "chute_orange", tile_alt="chute_white")

    # Hollow 8-segment outer skirt rim (y = 7.0..10.6, r = 12.2..14.6) -> true hollow canopy underside, ZERO Z-fighting!
    chord = round(14.6 * 0.54, 2)
    els.append(el_box("rim_n", [8 - chord, 7.0, 8 - 14.6], [8 + chord, 10.6, 8 - 12.0], "chute_orange"))
    els.append(el_box("rim_s", [8 - chord, 7.0, 8 + 12.0], [8 + chord, 10.6, 8 + 14.6], "chute_orange"))
    els.append(el_box("rim_w", [8 - 14.6, 7.03, 8 - chord], [8 - 12.0, 10.57, 8 + chord], "chute_orange"))
    els.append(el_box("rim_e", [8 + 12.0, 7.03, 8 - chord], [8 + 14.6, 10.57, 8 + chord], "chute_orange"))
    r45 = {"angle": 45, "axis": "y", "origin": [8, 8.8, 8]}
    els.append(el_box("rim_dn", [8 - chord, 7.06, 8 - 14.6], [8 + chord, 10.54, 8 - 12.0], "chute_white", rot=r45))
    els.append(el_box("rim_ds", [8 - chord, 7.06, 8 + 12.0], [8 + chord, 10.54, 8 + 14.6], "chute_white", rot=r45))
    els.append(el_box("rim_dw", [8 - 14.6, 7.09, 8 - chord], [8 - 12.0, 10.51, 8 + chord], "chute_white", rot=r45))
    els.append(el_box("rim_de", [8 + 12.0, 7.09, 8 - chord], [8 + 14.6, 10.51, 8 + chord], "chute_white", rot=r45))

    # 4 crisp converging suspension shroud cords angled +-45 deg from wide rim down to shoulder harness (8, -2.5, 8)
    els.append(el_box("shroud_w", [1.75, -4.0, 7.65], [2.45, 9.6, 8.35], "dark_nozzle",
                      rot={"angle": 45, "axis": "z", "origin": [2.1, 2.8, 8.0]}))
    els.append(el_box("shroud_e", [13.55, -4.0, 7.65], [14.25, 9.6, 8.35], "dark_nozzle",
                      rot={"angle": -45, "axis": "z", "origin": [13.9, 2.8, 8.0]}))
    els.append(el_box("shroud_n", [7.65, -4.0, 1.75], [8.35, 9.6, 2.45], "dark_nozzle",
                      rot={"angle": -45, "axis": "x", "origin": [8.0, 2.8, 2.1]}))
    els.append(el_box("shroud_s", [7.65, -4.0, 13.55], [8.35, 9.6, 14.25], "dark_nozzle",
                      rot={"angle": 45, "axis": "x", "origin": [8.0, 2.8, 13.9]}))

    # Gold shoulder harness riser coupler ring raised to y=-2.5 (aligns cleanly at player shoulders!)
    els.append(el_box("harness_ring", [6.4, -3.3, 6.4], [9.6, -1.7, 9.6], "gold_leaf", glow=6))
    return wrap_fx_model(els)


def fx_drop_pod() -> dict:
    """Sleek beveled metallic reentry capsule with glowing incandescent heat-shield base & cyan viewport."""
    els: list[dict] = []
    # Glowing ablative orange-gold heat shield dish at base (y = -2..2.2)
    oct_cyl(els, "heat_shield_bot", -2.0, 0.4, 6.8, "fireball", glow=15)
    oct_cyl(els, "heat_shield_rim", 0.4, 2.4, 8.4, "gold_leaf", cap_down="fireball", glow=14)
    # Main conical beveled metallic capsule hull (y = 2.4..14.8)
    oct_cyl(els, "hull_lo", 2.4, 6.8, 7.8, "titanium")
    oct_cyl(els, "hull_mid", 6.8, 11.2, 6.4, "ceramic")
    # Glowing cyan panoramic crew viewport band
    oct_cyl(els, "viewport", 7.8, 10.2, 6.58, "plasma_cyan", glow=14)
    oct_cyl(els, "hull_hi", 11.2, 14.8, 4.6, "titanium")
    # Top parachute docking ring & gold recovery beacon
    oct_cyl(els, "dock_collar", 14.8, 16.4, 3.2, "gold_leaf", glow=8)
    els.append(el_box("recovery_beacon", [6.8, 16.4, 6.8], [9.2, 17.8, 9.2], "plasma_cyan", glow=15))
    return wrap_fx_model(els)


# ============================================================================
# 7 BESPOKE 3D EXPLOSION & WARHEAD MESHES
# ============================================================================

def fx_nuke_stem() -> dict:
    """Sculpted billowing plasma-veined rising mushroom column (y=0..32) + white condensation collar ring."""
    els: list[dict] = []
    # Flaring incandescent base blast root (y = 0..5.6)
    oct_cyl(els, "root_fire", 0.0, 4.8, 10.8, "fireball", tile_alt="ash_smoke", glow=15)
    # Rising organic undulating smoke-and-plasma column tiers (y = 4.4..32.0)
    oct_cyl(els, "stem_1", 4.4, 10.8, 6.2, "ash_smoke", tile_alt="fireball", glow=13)
    oct_cyl(els, "stem_2", 10.4, 16.8, 5.2, "fireball", tile_alt="ash_smoke", glow=14)
    oct_cyl(els, "stem_3", 16.4, 23.0, 5.9, "ash_smoke", tile_alt="fireball", glow=13)
    oct_cyl(els, "stem_4", 22.6, 28.4, 5.4, "fireball", tile_alt="ash_smoke", glow=14)
    oct_cyl(els, "stem_neck", 28.0, 32.0, 7.6, "fireball", tile_alt="ash_smoke", glow=15)
    # Translucent white-cyan Wilson condensation shock collar ring mid-way up the stem!
    add_oct_ring(els, "wilson_ring", 14.6, 17.0, 7.6, 14.2, "plasma_cyan", glow=13)
    return wrap_fx_model(els)


def fx_nuke_cap() -> dict:
    """Lush multi-tiered toroidal volumetric nuclear fireball & billowing ash mushroom crown dome."""
    els: list[dict] = []
    # 1. Blazing white-gold incandescent underside plasma core (y = -2..7)
    oct_cyl(els, "belly_core", -2.0, 7.2, 13.8, "fireball", glow=15)

    # 2. 8 billowing toroidal perimeter lobes (alternating fiery magma underside & turbulent ash outer rolls!)
    # 4 cardinal lobes (x/z reaching -14..30 = 44 model units wide!)
    els.append(el_box("lobe_n", [0.0, 1.5, -13.5], [16.0, 13.5, -3.0], "ash_smoke", {"down": "fireball"}, glow=13))
    els.append(el_box("lobe_s", [0.0, 1.5, 19.0], [16.0, 13.5, 29.5], "ash_smoke", {"down": "fireball"}, glow=13))
    els.append(el_box("lobe_w", [-13.5, 1.5, 0.0], [-3.0, 13.5, 16.0], "ash_smoke", {"down": "fireball"}, glow=13))
    els.append(el_box("lobe_e", [19.0, 1.5, 0.0], [29.5, 13.5, 16.0], "ash_smoke", {"down": "fireball"}, glow=13))
    # 4 diagonal billowing fireball lobes (rotated 45 deg around Y!) filling the torus organically!
    r45 = {"angle": 45, "axis": "y", "origin": [8, 8.0, 8]}
    els.append(el_box("lobe_dn", [0.5, 2.4, -12.8], [15.5, 14.2, -2.5], "fireball", {"up": "ash_smoke"}, rot=r45, glow=15))
    els.append(el_box("lobe_ds", [0.5, 2.4, 18.5], [15.5, 14.2, 28.8], "fireball", {"up": "ash_smoke"}, rot=r45, glow=15))
    els.append(el_box("lobe_dw", [-12.8, 2.4, 0.5], [-2.5, 14.2, 15.5], "fireball", {"up": "ash_smoke"}, rot=r45, glow=15))
    els.append(el_box("lobe_de", [18.5, 2.4, 0.5], [28.8, 14.2, 15.5], "fireball", {"up": "ash_smoke"}, rot=r45, glow=15))

    # 3. Towering vaulted ash-and-ember upper mushroom cap dome (y = 10..24)
    oct_cyl(els, "cap_tier1", 10.0, 16.5, 18.2, "ash_smoke", tile_alt="fireball", glow=12)
    oct_cyl(els, "cap_tier2", 16.0, 20.8, 14.2, "ash_smoke", tile_alt="ash_smoke", glow=10)
    oct_cyl(els, "cap_crown", 20.4, 24.4, 9.2, "ash_smoke", tile_alt="fireball", glow=11)
    return wrap_fx_model(els)


def fx_nuke_shockring() -> dict:
    """Crisp glowing golden-white horizontal blast-wave shock ring (radius 22 model units)."""
    els: list[dict] = []
    # Bright white-gold inner pressure wave lip
    add_oct_ring(els, "blast_inner", 6.8, 9.2, 15.8, 19.6, "fireball", glow=15)
    # Outer translucent vapor wave halo
    add_oct_ring(els, "blast_outer", 7.3, 8.7, 19.4, 23.2, "plasma_cyan", glow=14)
    return wrap_fx_model(els)


def fx_nuke_fireball() -> dict:
    """Blazing multi-layered hemispherical nuclear plasma flash dome (base y=0 -> apex y=22.5, r=20)."""
    els: list[dict] = []
    # Blazing molten sun-white/gold core hemisphere
    oct_cyl(els, "fb_base", 0.0, 8.2, 19.8, "fireball", tile_alt="gold_leaf", glow=15)
    oct_cyl(els, "fb_mid", 7.2, 14.8, 16.6, "gold_leaf", tile_alt="fireball", glow=15)
    oct_cyl(els, "fb_up", 13.8, 19.6, 12.0, "fireball", tile_alt="gold_leaf", glow=15)
    oct_cyl(els, "fb_crown", 18.8, 22.6, 6.8, "gold_leaf", glow=15)
    # 4 erupting angled plasma tongues hugging the fiery horizon rim
    els.append(el_box("flare_n", [3.0, 0.2, -13.2], [13.0, 8.4, -7.2], "fireball",
                      rot={"angle": 22.5, "axis": "x", "origin": [8, 4.0, -10.2]}, glow=15))
    els.append(el_box("flare_s", [3.0, 0.2, 23.2], [13.0, 8.4, 29.2], "fireball",
                      rot={"angle": -22.5, "axis": "x", "origin": [8, 4.0, 26.2]}, glow=15))
    els.append(el_box("flare_w", [-13.2, 0.2, 3.0], [-7.2, 8.4, 13.0], "fireball",
                      rot={"angle": -22.5, "axis": "z", "origin": [-10.2, 4.0, 8]}, glow=15))
    els.append(el_box("flare_e", [23.2, 0.2, 3.0], [29.2, 8.4, 13.0], "fireball",
                      rot={"angle": 22.5, "axis": "z", "origin": [26.2, 4.0, 8]}, glow=15))
    return wrap_fx_model(els)


def fx_nuke_base_surge() -> dict:
    """Wide billowing ash-and-ember horizontal ground surge collar hugging the foot of the nuke stem (y=0..10.5, r=23.5)."""
    els: list[dict] = []
    # Glowing inner fiery blast-collar throat around the stem base
    add_oct_ring(els, "surge_inner", 0.0, 7.6, 7.8, 14.2, "fireball", glow=15)
    # Wide rolling dark volcanic-ash ground surge torus (radius up to 23.5 -> 47 units diameter!)
    add_oct_ring(els, "surge_outer", 0.15, 10.4, 13.8, 23.4, "ash_smoke", glow=11)
    return wrap_fx_model(els)


def fx_emp_arc() -> dict:
    """Jagged forked glowing cyan 3D lightning bolt (full vertical y=-16..32 = 3 blocks at scale=1)."""
    els: list[dict] = []
    # Main zig-zagging high-voltage cyan lightning spine descending from y=32 to y=-16
    els.append(el_box("seg_1", [7.1, 22.0, 7.1], [8.9, 32.0, 8.9], "plasma_cyan",
                      rot={"angle": 22.5, "axis": "z", "origin": [8.0, 27.0, 8.0]}, glow=15))
    els.append(el_box("seg_2", [5.2, 12.2, 7.1], [7.0, 23.6, 8.9], "plasma_cyan",
                      rot={"angle": -22.5, "axis": "z", "origin": [6.1, 17.9, 8.0]}, glow=15))
    els.append(el_box("seg_3", [7.8, 2.2, 6.2], [9.6, 13.8, 8.0], "plasma_cyan",
                      rot={"angle": 22.5, "axis": "x", "origin": [8.7, 8.0, 7.1]}, glow=15))
    els.append(el_box("seg_4", [6.8, -7.8, 8.4], [8.6, 3.8, 10.2], "plasma_cyan",
                      rot={"angle": -22.5, "axis": "z", "origin": [7.7, -2.0, 9.3]}, glow=15))
    els.append(el_box("seg_5", [7.4, -16.0, 7.4], [9.2, -6.2, 9.2], "plasma_cyan",
                      rot={"angle": 22.5, "axis": "z", "origin": [8.3, -11.1, 8.3]}, glow=15))
    # Bright white-gold ionized arc nodes at zig-zag elbows
    for nx, ny, nz in ((6.2, 22.5, 8.0), (8.6, 13.0, 7.4), (7.6, 2.8, 9.1), (8.2, -7.2, 8.4)):
        els.append(el_box("node", [nx - 1.3, ny - 1.3, nz - 1.3], [nx + 1.3, ny + 1.3, nz + 1.3],
                          "gold_leaf", glow=15))
    # 3 dramatic forked side lightning branches snapping outward at +-45 deg!
    els.append(el_box("fork_hi", [4.8, 13.0, 7.3], [6.1, 22.2, 8.6], "plasma_cyan",
                      rot={"angle": 45, "axis": "z", "origin": [5.5, 21.5, 8.0]}, glow=15))
    els.append(el_box("fork_mid", [8.4, 3.5, 7.2], [9.7, 13.0, 8.5], "plasma_cyan",
                      rot={"angle": -45, "axis": "z", "origin": [9.0, 12.2, 7.8]}, glow=15))
    els.append(el_box("fork_lo", [7.2, -9.0, 8.6], [8.5, 0.8, 9.9], "plasma_cyan",
                      rot={"angle": 45, "axis": "x", "origin": [7.8, 0.0, 9.2]}, glow=15))
    # Ground-impact plasma burst flare at y=-16
    els.append(el_box("impact_flare", [4.2, -16.0, 4.2], [11.8, -14.2, 11.8], "plasma_cyan",
                      rot={"angle": 45, "axis": "y", "origin": [8, -15.1, 8]}, glow=15))
    return wrap_fx_model(els)


def fx_thermo_cloud() -> dict:
    """Layered translucent amber/crimson fuel-air aerosol sphere for Thermobaric Vacuum (centered at (8,8,8), r=15.5)."""
    els: list[dict] = []
    # Blazing incandescent inner ignition core
    oct_cyl(els, "core_mid", 2.0, 14.0, 8.6, "fireball", glow=15)
    # Stepped multi-latitude amber/coral aerosol mist sphere (y = -6.5..22.5)
    oct_cyl(els, "mist_eq", 1.8, 14.2, 15.6, "coral_warhead", tile_alt="fireball", glow=13)
    oct_cyl(els, "mist_n1", 13.2, 18.8, 12.2, "fireball", tile_alt="coral_warhead", glow=13)
    oct_cyl(els, "mist_s1", -2.8, 2.8, 12.2, "fireball", tile_alt="coral_warhead", glow=13)
    oct_cyl(els, "mist_n2", 18.0, 22.4, 7.4, "gold_leaf", tile_alt="fireball", glow=14)
    oct_cyl(els, "mist_s2", -6.4, -2.0, 7.4, "gold_leaf", tile_alt="fireball", glow=14)
    # 2 swirling tilted aerosol vortex rings wrapping around the sphere!
    add_closed_frame_ring(els, "vortex_a", 6.8, 9.2, 14.2, 17.4, "gold_leaf", glow=14,
                          rot_tilt={"angle": 22.5, "axis": "z", "origin": [8, 8, 8]})
    add_closed_frame_ring(els, "vortex_b", 6.8, 9.2, 14.2, 17.4, "coral_warhead", glow=13,
                          rot_tilt={"angle": -22.5, "axis": "x", "origin": [8, 8, 8]})
    return wrap_fx_model(els)


def fx_kinetic_beam() -> dict:
    """Blinding white-cyan vertical orbital-strike tungsten plasma column (y=-16..32) with Mach shock rings."""
    els: list[dict] = []
    # Razor-bright white-hot solid tungsten plasma core (full 48-unit span = 3.0 blocks at scale=1)
    oct_cyl(els, "k_core", -16.0, 32.0, 2.3, "ceramic", glow=15)
    # Blazing cyan outer plasma envelope (inset +-0.06 on Y from k_core caps -> zero Z-fighting!)
    oct_cyl(els, "k_envelope", -15.94, 31.94, 4.6, "plasma_cyan", glow=15)
    # 3 horizontal supersonic shockwave blast rings spaced along the vertical strike pillar!
    add_oct_ring(els, "shock_bot", -10.2, -7.2, 6.2, 11.4, "plasma_cyan", glow=15)
    add_oct_ring(els, "shock_mid", 6.4, 9.2, 5.4, 9.6, "plasma_cyan", glow=15)
    add_closed_frame_ring(els, "shock_top", 21.0, 23.4, 5.2, 8.2, "gold_leaf", glow=15)
    return wrap_fx_model(els)


def fx_emp_torus() -> dict:
    """Detailed glowing copper-coil & cyan plasma electromagnetic shock torus with crackling spark nodes."""
    els: list[dict] = []
    # Main thick glowing cyan electromagnetic plasma torus
    add_oct_ring(els, "emp_plasma", 5.2, 10.8, 14.2, 19.6, "plasma_cyan", glow=15)
    # Gleaming copper-gold induction cuffs & crackling outer spark nodes on 4 cardinal + 4 diagonal axes
    for cx, cz in ((8, -11.5), (8, 27.5), (-11.5, 8), (27.5, 8)):
        els.append(el_box("cuff", [cx - 2.4, 4.4, cz - 2.4], [cx + 2.4, 11.6, cz + 2.4], "copper_coil", glow=14))
    r45 = {"angle": 45, "axis": "y", "origin": [8, 8, 8]}
    for cx, cz in ((8, -12.6), (8, 28.6), (-12.6, 8), (28.6, 8)):
        els.append(el_box("spark", [cx - 1.4, 6.2, cz - 1.4], [cx + 1.4, 9.8, cz + 1.4], "gold_leaf", rot=r45, glow=15))
    return wrap_fx_model(els)


def fx_cryo_spire() -> dict:
    """Razor-sharp faceted translucent glacial ice crystal cluster (base y=0 rising to y=32)."""
    els: list[dict] = []
    # Frosted crystalline pedestal collar
    oct_cyl(els, "frost_base", 0.0, 5.2, 7.6, "glacier_ice", tile_alt="plasma_cyan", glow=10)
    # Tall central translucent obelisk spire (y = 0..32)
    oct_cyl(els, "spire_lo", 2.0, 16.0, 4.6, "glacier_ice", glow=12)
    oct_cyl(els, "spire_mid", 16.0, 25.6, 3.1, "glacier_ice", tile_alt="plasma_cyan", glow=13)
    oct_cyl(els, "spire_tip", 25.6, 32.0, 1.5, "plasma_cyan", glow=15)
    # 4 dramatic angled (+-22.5 deg) side ice crystal shards erupting outward!
    els.append(el_box("shard_n", [6.1, 1.0, 2.0], [9.9, 19.5, 5.8], "glacier_ice",
                      rot={"angle": -22.5, "axis": "x", "origin": [8, 2.0, 4.0]}, glow=13))
    els.append(el_box("shard_s", [6.1, 1.0, 10.2], [9.9, 19.5, 14.0], "glacier_ice",
                      rot={"angle": 22.5, "axis": "x", "origin": [8, 2.0, 12.0]}, glow=13))
    els.append(el_box("shard_w", [2.0, 1.0, 6.1], [5.8, 17.5, 9.9], "plasma_cyan",
                      rot={"angle": 22.5, "axis": "z", "origin": [4.0, 2.0, 8]}, glow=14))
    els.append(el_box("shard_e", [10.2, 1.0, 6.1], [14.0, 17.5, 9.9], "plasma_cyan",
                      rot={"angle": -22.5, "axis": "z", "origin": [12.0, 2.0, 8]}, glow=14))
    return wrap_fx_model(els)


def fx_singularity_disk() -> dict:
    """Obsidian event-horizon sphere encircled by a glowing multi-band violet/cyan accretion disk."""
    els: list[dict] = []
    # Pitch-black faceted event-horizon sphere (centered at (8, 8, 8), r = 5.4)
    oct_cyl(els, "bh_mid", 3.2, 12.8, 5.4, "dark_nozzle")
    oct_cyl(els, "bh_poles", 2.0, 14.0, 3.8, "dark_nozzle")
    # Blazing cyan-white inner photon ring hugging the event horizon
    add_oct_ring(els, "photon_ring", 6.8, 9.2, 6.4, 8.8, "plasma_cyan", glow=15)
    # Wide multi-band swirling violet/cyan accretion disk (r = 8.8..21.5)
    add_oct_ring(els, "accretion_outer", 7.3, 8.7, 9.0, 21.5, "void_swirl", glow=15)
    # Subtle relativistic polar energy jets above and below the black hole
    els.append(el_box("jet_up", [6.8, 13.8, 6.8], [9.2, 23.5, 9.2], "plasma_cyan", glow=15))
    els.append(el_box("jet_dn", [6.8, -7.5, 6.8], [9.2, 2.2, 9.2], "plasma_cyan", glow=15))
    return wrap_fx_model(els)


def fx_supernova_saturn() -> dict:
    """Luminous golden-faceted Saturn emblem with double concentric sparkling rings."""
    els: list[dict] = []
    # Radiant faceted golden Saturn sphere core (centered at (8, 8, 8))
    oct_cyl(els, "saturn_eq", 3.4, 12.6, 6.4, "gold_leaf", tile_alt="fireball", glow=15)
    oct_cyl(els, "saturn_poles", 2.0, 14.0, 4.6, "gold_leaf", glow=14)
    # Double concentric tilted (22.5 deg) golden & cyan sparkling rings with Cassini gap!
    tilt = {"angle": 22.5, "axis": "z", "origin": [8, 8, 8]}
    add_oct_ring(els, "ring_inner", 7.1, 8.9, 9.2, 13.8, "gold_leaf", glow=15, rot_tilt=tilt)
    add_oct_ring(els, "ring_outer", 7.3, 8.7, 16.0, 21.6, "fireball", glow=15, rot_tilt=tilt)
    # 4 bright cyan-gold star sparkle diamond facets orbiting the outer ring
    for sx, sz in ((8, -14.5), (8, 30.5), (-14.5, 8), (30.5, 8)):
        els.append(el_box("star_glint", [sx - 1.3, 6.7, sz - 1.3], [sx + 1.3, 9.3, sz + 1.3],
                          "plasma_cyan", rot=tilt, glow=15))
    return wrap_fx_model(els)


# ============================================================================
# 3 TACTICAL & ORBITAL 3D MESHES
# ============================================================================

def fx_laser_ring() -> dict:
    """Crisp glowing coral/amber holographic target-lock reticle with 4 corner brackets & center crosshair."""
    els: list[dict] = []
    # 4 crisp L-shaped glowing coral-amber corner brackets (r = 11..14)
    y0, y1 = 7.4, 8.6
    # NW, NE, SW, SE corner arms
    for sx in (-1, 1):
        for sz in (-1, 1):
            bx = 8 + sx * 13.5
            bz = 8 + sz * 13.5
            els.append(el_box("brk_x", [min(bx, bx - sx * 6.0), y0, bz - 0.85],
                              [max(bx, bx - sx * 6.0), y1, bz + 0.85], "laser_red", glow=15))
            els.append(el_box("brk_z", [bx - 0.85, y0 + 0.03, min(bz, bz - sz * 6.0)],
                              [bx + 0.85, y1 - 0.03, max(bz, bz - sz * 6.0)], "laser_red", glow=15))
    # 4 converging crosshair ticks toward center
    els.append(el_box("tick_w", [-4.5, y0, 7.3], [3.5, y1, 8.7], "gold_leaf", glow=15))
    els.append(el_box("tick_e", [12.5, y0, 7.3], [20.5, y1, 8.7], "gold_leaf", glow=15))
    els.append(el_box("tick_n", [7.3, y0, -4.5], [8.7, y1, 3.5], "gold_leaf", glow=15))
    els.append(el_box("tick_s", [7.3, y0, 12.5], [8.7, y1, 20.5], "gold_leaf", glow=15))
    # Blazing pinpoint central laser lock node + vertical emitter spike
    els.append(el_box("center_dot", [6.6, 7.1, 6.6], [9.4, 8.9, 9.4], "laser_red", glow=15))
    els.append(el_box("center_beam", [7.4, 8.0, 7.4], [8.6, 18.0, 8.6], "laser_red", glow=15))
    return wrap_fx_model(els)


def fx_drill_beam() -> dict:
    """Intense layered cyan/gold vertical mining plasma laser column (y=-16..32) with helical energy rings."""
    els: list[dict] = []
    # Blazing white-cyan solid inner plasma core (full 48-unit vertical span = 3 blocks at scale 1)
    oct_cyl(els, "beam_core", -16.0, 32.0, 2.2, "plasma_cyan", glow=15)
    # Translucent outer energy sheath (inset +-0.06 on Y from beam_core caps -> zero Z-fighting!)
    oct_cyl(els, "beam_sheath", -15.94, 31.94, 4.1, "plasma_cyan", tile_alt="glacier_ice", glow=14)
    # 4 glowing golden helical containment rings spaced evenly down the plasma shaft (zero-gap closed frames!)
    for idx, ry in enumerate((-10.5, 1.5, 13.5, 25.5)):
        tilt = {"angle": 22.5 if idx % 2 == 0 else -22.5, "axis": "z" if idx % 2 == 0 else "x", "origin": [8, ry, 8]}
        add_closed_frame_ring(els, f"helix_{idx}", ry - 0.85, ry + 0.85, 5.4, 7.6, "gold_leaf", glow=15, rot_tilt=tilt)
    return wrap_fx_model(els)


def fx_anomaly_core() -> dict:
    """Swirling dark-void crystalline core inside 3 nested tilted fractured obsidian/amethyst energy rings."""
    els: list[dict] = []
    # Swirling obsidian-amethyst faceted diamond core centered at (8, 8, 8)
    oct_cyl(els, "core_mid", 2.8, 13.2, 5.6, "void_swirl", glow=15)
    oct_cyl(els, "core_tip", 0.4, 15.6, 3.0, "void_swirl", tile_alt="plasma_cyan", glow=15)
    # 3 nested tilted circular-beveled gyroscope gimbal rings (zero gaps, <= 28 elements total!)
    add_oct_ring(els, "ring_inner", 7.0, 9.0, 9.0, 11.4, "plasma_cyan", glow=15,
                 rot_tilt={"angle": 22.5, "axis": "z", "origin": [8, 8, 8]})
    add_oct_ring(els, "ring_mid", 6.8, 9.2, 13.0, 15.8, "void_swirl", glow=15,
                 rot_tilt={"angle": -22.5, "axis": "x", "origin": [8, 8, 8]})
    add_oct_ring(els, "ring_outer", 6.7, 9.3, 17.0, 20.0, "dark_nozzle", glow=11,
                 rot_tilt={"angle": 45, "axis": "z", "origin": [8, 8, 8]})
    return wrap_fx_model(els)


def fx_monolith() -> dict:
    """Enigmatic floating alien obsidian/gold monolith slab (y=-8..24) encircled by tilted cyan/violet runic rings."""
    els: list[dict] = []
    # Tall beveled pitch-black alien monolith obelisk slab (centered at (8, 8, 8))
    els.append(el_box("slab_core", [4.4, -6.5, 5.6], [11.6, 22.5, 10.4], "dark_nozzle"))
    # Glowing inlaid vertical golden & cosmic-void rune veins on front/back & sides
    els.append(el_box("rune_center", [7.2, -5.0, 5.35], [8.8, 21.0, 10.65], "gold_leaf", glow=15))
    els.append(el_box("rune_void_l", [4.2, -3.5, 7.1], [4.65, 19.5, 8.9], "void_swirl", glow=14))
    els.append(el_box("rune_void_r", [11.35, -3.5, 7.1], [11.8, 19.5, 8.9], "void_swirl", glow=14))
    # Tapered obsidian-gold crown & base spires
    els.append(el_box("crown_cap", [5.6, 22.5, 6.4], [10.4, 24.4, 9.6], "gold_leaf", glow=14))
    els.append(el_box("base_cap", [5.6, -8.4, 6.4], [10.4, -6.5, 9.6], "gold_leaf", glow=14))
    # 2 counter-tilted glowing runic halo rings orbiting the monolith!
    add_oct_ring(els, "rune_ring_cyan", 7.0, 9.0, 10.4, 12.8, "plasma_cyan", glow=15,
                 rot_tilt={"angle": 22.5, "axis": "z", "origin": [8, 8, 8]})
    add_oct_ring(els, "rune_ring_void", 6.8, 9.2, 14.2, 16.8, "void_swirl", glow=15,
                 rot_tilt={"angle": -22.5, "axis": "x", "origin": [8, 8, 8]})
    # 2 floating golden diamond glyph nodes at top & bottom zeniths
    els.append(el_box("glyph_hi", [6.8, 25.6, 6.8], [9.2, 28.0, 9.2], "plasma_cyan",
                      rot={"angle": 45, "axis": "y", "origin": [8, 26.8, 8]}, glow=15))
    els.append(el_box("glyph_lo", [6.8, -12.0, 6.8], [9.2, -9.6, 9.2], "plasma_cyan",
                      rot={"angle": 45, "axis": "y", "origin": [8, -10.8, 8]}, glow=15))
    return wrap_fx_model(els)


def fx_catapult_ring() -> dict:
    """Sleek glowing cyan-gold octagonal Gravity Catapult gate (XZ plane, hollow aperture along Y, chevrons -> +Y)."""
    els: list[dict] = []
    # Outer armored titanium octagonal structural frame (r = 14.8..18.2, y = 5.4..10.6)
    add_oct_ring(els, "frame_outer", 5.4, 10.6, 14.8, 18.2, "titanium", glow=4)
    # Inner blazing cyan magnetic acceleration track (r = 12.6..15.0, y = 6.2..9.8)
    add_oct_ring(els, "track_cyan", 6.2, 9.8, 12.6, 15.0, "plasma_cyan", glow=15)
    # 4 bold golden directional thrust chevrons / accelerator pylons sweeping forward toward +Y (y = 6.5..15.2)!
    els.append(el_box("chev_n", [6.5, 6.8, -10.6], [9.5, 15.2, -7.2], "gold_leaf",
                      rot={"angle": 22.5, "axis": "x", "origin": [8, 8.0, -8.9]}, glow=15))
    els.append(el_box("chev_s", [6.5, 6.8, 23.2], [9.5, 15.2, 26.6], "gold_leaf",
                      rot={"angle": -22.5, "axis": "x", "origin": [8, 8.0, 24.9]}, glow=15))
    els.append(el_box("chev_w", [-10.6, 6.8, 6.5], [-7.2, 15.2, 9.5], "gold_leaf",
                      rot={"angle": -22.5, "axis": "z", "origin": [-8.9, 8.0, 8]}, glow=15))
    els.append(el_box("chev_e", [23.2, 6.8, 6.5], [26.6, 15.2, 9.5], "gold_leaf",
                      rot={"angle": 22.5, "axis": "z", "origin": [24.9, 8.0, 8]}, glow=15))
    # 4 glowing cyan emitter fins behind the outer frame (-Y side) for directional clarity
    els.append(el_box("tail_n", [7.1, 2.2, -9.8], [8.9, 6.0, -7.8], "plasma_cyan", glow=14))
    els.append(el_box("tail_s", [7.1, 2.2, 23.8], [8.9, 6.0, 25.8], "plasma_cyan", glow=14))
    els.append(el_box("tail_w", [-9.8, 2.2, 7.1], [-7.8, 6.0, 8.9], "plasma_cyan", glow=14))
    els.append(el_box("tail_e", [23.8, 2.2, 7.1], [25.8, 6.0, 8.9], "plasma_cyan", glow=14))
    return wrap_fx_model(els)


FX_BUILDERS = {
    "fx_rocket_nuke": fx_rocket_nuke,
    "fx_rocket_mirv": fx_rocket_mirv,
    "fx_rocket_thermobaric": fx_rocket_thermobaric,
    "fx_rocket_kinetic": fx_rocket_kinetic,
    "fx_rocket_singularity": fx_rocket_singularity,
    "fx_rocket_emp": fx_rocket_emp,
    "fx_rocket_cryo": fx_rocket_cryo,
    "fx_rocket_supernova": fx_rocket_supernova,
    "fx_rocket_interceptor": fx_rocket_interceptor,
    "fx_rocket_spacecraft": fx_rocket_spacecraft,
    "fx_rocket_cruise": fx_rocket_cruise,
    "fx_rocket_bunker_buster": fx_rocket_bunker_buster,
    "fx_rocket_cluster": fx_rocket_cluster,
    "fx_rocket_incendiary": fx_rocket_incendiary,
    "fx_rocket_tsar": fx_rocket_tsar,
    "fx_exhaust_plume": fx_exhaust_plume,
    "fx_mach_cone": fx_mach_cone,
    "fx_parachute_canopy": fx_parachute_canopy,
    "fx_drop_pod": fx_drop_pod,
    "fx_nuke_stem": fx_nuke_stem,
    "fx_nuke_cap": fx_nuke_cap,
    "fx_nuke_shockring": fx_nuke_shockring,
    "fx_nuke_fireball": fx_nuke_fireball,
    "fx_nuke_base_surge": fx_nuke_base_surge,
    "fx_emp_torus": fx_emp_torus,
    "fx_emp_arc": fx_emp_arc,
    "fx_thermo_cloud": fx_thermo_cloud,
    "fx_kinetic_beam": fx_kinetic_beam,
    "fx_cryo_spire": fx_cryo_spire,
    "fx_singularity_disk": fx_singularity_disk,
    "fx_supernova_saturn": fx_supernova_saturn,
    "fx_laser_ring": fx_laser_ring,
    "fx_drill_beam": fx_drill_beam,
    "fx_anomaly_core": fx_anomaly_core,
    "fx_monolith": fx_monolith,
    "fx_catapult_ring": fx_catapult_ring,
    "fx_reentry_plasma": fx_reentry_plasma,
    "fx_evac_beacon": fx_evac_beacon,
    "fx_satellite": fx_satellite,
    "fx_cargo_pod": fx_cargo_pod,
    "fx_reactor_core": fx_reactor_core,
    "fx_reactor_ring": fx_reactor_ring,
    "fx_hologlobe": fx_hologlobe,
    "fx_mirv_warhead": fx_mirv_warhead,
    "fx_console_holo": fx_console_holo,
}


def validate_fx_model(name: str, model: dict) -> int:
    els = model["elements"]
    if not (1 <= len(els) <= 28):
        raise ValueError(f"{name}: element count {len(els)} outside optimal budget [1..28]")
    for el in els:
        if "light_emission" in el:
            raise ValueError(f"{name}: {el['name']} must not set light_emission (breaks Iris/Photon deferred lmcoord)")
        for k in ("from", "to"):
            c = el[k]
            if len(c) != 3 or any(v < -16.0 or v > 32.0 for v in c):
                raise ValueError(f"{name}: {el['name']} {k}={c} out of [-16, 32]")
        for i in range(3):
            if el["from"][i] >= el["to"][i]:
                raise ValueError(f"{name}: inverted or zero-thickness bounds on {el['name']} axis {i}: {el['from']}..{el['to']}")
        if "rotation" in el:
            rot = el["rotation"]
            if rot["axis"] not in ("x", "y", "z") or rot["angle"] not in VALID_ANGLES:
                raise ValueError(f"{name}: invalid 1.21.4 rotation {rot}")
        for side, face in el["faces"].items():
            uv = face["uv"]
            if len(uv) != 4 or any(v < 0.0 or v > 16.0 for v in uv):
                raise ValueError(f"{name}: {el['name']}.{side} UV {uv} out of [0, 16]")

    # Coplanar Z-fighting guard across all elements sharing identical rotation (and 0-deg vs Y-rotated cap pairs)
    for i in range(len(els)):
        e1 = els[i]
        r1 = json.dumps(e1.get("rotation"), sort_keys=True)
        f1, t1 = e1["from"], e1["to"]
        for j in range(i + 1, len(els)):
            e2 = els[j]
            r2 = json.dumps(e2.get("rotation"), sort_keys=True)
            f2, t2 = e2["from"], e2["to"]
            if r1 != r2:
                rot1, rot2 = e1.get("rotation"), e2.get("rotation")
                if (rot1 is None and rot2 and rot2.get("axis") == "y") or (rot2 is None and rot1 and rot1.get("axis") == "y"):
                    if (min(t1[0], t2[0]) - max(f1[0], f2[0]) > 0.1) and (min(t1[2], t2[2]) - max(f1[2], f2[2]) > 0.1):
                        if abs(f1[1] - f2[1]) < 0.02 or abs(t1[1] - t2[1]) < 0.02:
                            raise ValueError(f"{name}: Y-rot cap Z-fight {e1['name']} vs {e2['name']}")
                continue
            for ax in range(3):
                o1, o2 = [a for a in range(3) if a != ax]
                if (min(t1[o1], t2[o1]) - max(f1[o1], f2[o1]) > 0.08) and (min(t1[o2], t2[o2]) - max(f1[o2], f2[o2]) > 0.08):
                    if abs(f1[ax] - f2[ax]) < 0.02 or abs(t1[ax] - t2[ax]) < 0.02:
                        raise ValueError(f"{name}: coplanar Z-fight {e1['name']} vs {e2['name']} on axis {ax}")
    return len(els)


def main(atlas_preview: Path | None = None, assets_dir: Path | None = None) -> None:
    base_assets = assets_dir or ASSETS
    tex_path = base_assets / "textures/item/rockets/fx_atlas.png"
    tex_fx_path = base_assets / "textures/item/rockets/fx_atlas_fx.png"
    mod_dir = base_assets / "models/item/rockets"
    itm_dir = base_assets / "items/rockets"
    mod_dir.mkdir(parents=True, exist_ok=True)
    itm_dir.mkdir(parents=True, exist_ok=True)

    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    expected = [
        m.removeprefix("rockets/")
        for m in catalog["markers"]
        if m.startswith("rockets/fx_")
    ]
    if set(expected) != set(FX_BUILDERS):
        raise ValueError(f"FX builder/catalog mismatch: {set(expected) ^ set(FX_BUILDERS)}")

    atlas = build_fx_atlas(tex_path)
    atlas_fx = build_fx_atlas_cutout(tex_fx_path, atlas)
    assert atlas.size == (64, 64) and atlas.mode == "RGBA"
    assert atlas_fx.size == (64, 64) and atlas_fx.mode == "RGBA"
    if atlas_preview is not None:
        atlas_preview.parent.mkdir(parents=True, exist_ok=True)
        pair = Image.new("RGBA", (384 * 2 + 24, 384 + 16), (18, 20, 26, 255))
        pair.paste(atlas.resize((384, 384), Image.Resampling.NEAREST), (8, 8))
        pair.alpha_composite(atlas_fx.resize((384, 384), Image.Resampling.NEAREST), (384 + 16, 8))
        pair.save(atlas_preview, optimize=True)

    counts = {}
    solid_n = 0
    cutout_n = 0
    for name in expected:
        model = FX_BUILDERS[name]()
        if name in ENERGY_FX_MODELS:
            model["textures"]["fx"] = "orbitalarsenal:item/rockets/fx_atlas_fx"
            cutout_n += 1
        else:
            solid_n += 1
        counts[name] = validate_fx_model(name, model)
        write_json(mod_dir / f"{name}.json", model)
        write_json(itm_dir / f"{name}.json", {
            "model": {"type": "minecraft:model", "model": f"orbitalarsenal:item/rockets/{name}"},
        })

    total_els = sum(counts.values())
    max_name = max(counts, key=counts.get)
    min_name = min(counts, key=counts.get)
    print(
        f"Generated fx_atlas.png ({tex_path.stat().st_size} B, opaque alpha=255 -> {solid_n} solid models) + "
        f"fx_atlas_fx.png ({tex_fx_path.stat().st_size} B, binary cutout {{0,255}} -> {cutout_n} energy FX models); "
        f"{len(counts)} validated 3D FX models (0 light_emission, 0 Z-fighting, "
        f"min={counts[min_name]}, max={counts[max_name]}, total={total_els} elements)."
    )
    for k, v in counts.items():
        print(f"  {k}: {v} elements")


if __name__ == "__main__":
    import sys
    prev = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    main(prev)
