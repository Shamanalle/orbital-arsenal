"""Generate seamless 512x512 cosmic starfield skybox (assets/minecraft/textures/environment/end_sky.png)."""

import math
from pathlib import Path
import random
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
OUT_PATH = ROOT / "assets/minecraft/textures/environment/end_sky.png"
SIZE = 512


def clamp_byte(v: float) -> int:
    return 0 if v <= 0.0 else (255 if v >= 255.0 else int(round(v)))


def generate_end_sky(out_path: Path, preview_path: Path | None = None) -> Image.Image:
    """Create a deep, clean, 100% seamless toroidal 512x512 RGBA space starfield."""
    rng = random.Random(26207)
    n = SIZE
    inv_n = 2.0 * math.pi / n

    # Precompute periodic trigonometric basis tables for fast O(N^2) toroidal nebula dust
    cos1 = [math.cos(i * inv_n) for i in range(n)]
    sin1 = [math.sin(i * inv_n) for i in range(n)]
    cos2 = [math.cos(2.0 * i * inv_n) for i in range(n)]
    sin2 = [math.sin(2.0 * i * inv_n) for i in range(n)]
    cos3 = [math.cos(3.0 * i * inv_n) for i in range(n)]
    sin3 = [math.sin(3.0 * i * inv_n) for i in range(n)]

    # Float RGB buffer initialized to deep OrbitalArsenal cosmic void (#020308) + whisper-subtle nebula dust
    buf_r = [0.0] * (n * n)
    buf_g = [0.0] * (n * n)
    buf_b = [0.0] * (n * n)

    for y in range(n):
        c1y, s1y = cos1[y], sin1[y]
        c2y, s2y = cos2[y], sin2[y]
        c3y, s3y = cos3[y], sin3[y]
        row = y * n
        for x in range(n):
            c1x, s1x = cos1[x], sin1[x]
            c2x, s2x = cos2[x], sin2[x]
            c3x, s3x = cos3[x], sin3[x]

            # Ultra-subtle isotropic toroidal cosmic dust (zero diagonal stripe repetition at 16x16 tiling)
            w_cool = (
                0.35 * c1x * c1y
                + 0.25 * s2x * c1y
                + 0.22 * c1x * s2y
                + 0.18 * (c3x * c2y + s2x * s3y) * 0.5
            )
            w_warm = (
                0.35 * s1x * s1y
                + 0.28 * c2x * s2y
                + 0.22 * s3x * c1y
                + 0.15 * c1x * c3y
            )
            cool = max(0.0, w_cool * 0.5 + 0.30) ** 2.2
            warm = max(0.0, w_warm * 0.5 + 0.26) ** 2.5

            idx = row + x
            buf_r[idx] = 2.0 + 3.5 * cool + 5.5 * warm
            buf_g[idx] = 3.0 + 5.0 * cool + 3.8 * warm
            buf_b[idx] = 8.0 + 10.5 * cool + 3.0 * warm

    def toroidal_dist2(x0: float, y0: float, x1: float, y1: float) -> float:
        dx = abs(x0 - x1)
        if dx > n * 0.5:
            dx = n - dx
        dy = abs(y0 - y1)
        if dy > n * 0.5:
            dy = n - dy
        return dx * dx + dy * dy

    def place_poisson_stars(count: int, min_dist: float, existing: list[tuple[float, float]]) -> list[tuple[float, float]]:
        placed: list[tuple[float, float]] = []
        min_d2 = min_dist * min_dist
        attempts = 0
        while len(placed) < count and attempts < count * 90:
            attempts += 1
            sx = rng.uniform(0.0, float(n))
            sy = rng.uniform(0.0, float(n))
            ok = True
            for ex, ey in placed:
                if toroidal_dist2(sx, sy, ex, ey) < min_d2:
                    ok = False
                    break
            if ok:
                for ex, ey in existing:
                    if toroidal_dist2(sx, sy, ex, ey) < min_d2 * 0.45:
                        ok = False
                        break
            if ok:
                placed.append((sx, sy))
        return placed

    def add_star(
        sx: float,
        sy: float,
        core_r: float,
        halo_r: float,
        core_rgb: tuple[float, float, float],
        halo_rgb: tuple[float, float, float],
        spike_len: float = 0.0,
    ) -> None:
        rad = int(math.ceil(max(halo_r, spike_len))) + 1
        cx = int(math.floor(sx))
        cy = int(math.floor(sy))
        for dy in range(-rad, rad + 1):
            py = (cy + dy) % n
            wy = (cy + dy + 0.5) - sy
            row = py * n
            for dx in range(-rad, rad + 1):
                px = (cx + dx) % n
                wx = (cx + dx + 0.5) - sx
                d = math.hypot(wx, wy)
                # Crisp core falloff + smooth colored optical halo
                if d <= halo_r:
                    core_w = math.exp(-((d / max(0.25, core_r)) ** 2.3))
                    halo_w = 0.55 * math.exp(-((d / max(0.5, halo_r * 0.45)) ** 1.6))
                    idx = row + px
                    buf_r[idx] += core_rgb[0] * core_w + halo_rgb[0] * halo_w
                    buf_g[idx] += core_rgb[1] * core_w + halo_rgb[1] * halo_w
                    buf_b[idx] += core_rgb[2] * core_w + halo_rgb[2] * halo_w
                # Delicate 4-point astronomical diffraction spike for hero stars
                if spike_len > 0.0:
                    ax, ay = abs(wx), abs(wy)
                    if ax < 0.78 and ay <= spike_len:
                        sw = (1.0 - ax / 0.78) * math.exp(-ay / (spike_len * 0.36)) * 0.65
                        idx = row + px
                        buf_r[idx] += halo_rgb[0] * sw
                        buf_g[idx] += halo_rgb[1] * sw
                        buf_b[idx] += halo_rgb[2] * sw
                    elif ay < 0.78 and ax <= spike_len:
                        sw = (1.0 - ay / 0.78) * math.exp(-ax / (spike_len * 0.36)) * 0.65
                        idx = row + px
                        buf_r[idx] += halo_rgb[0] * sw
                        buf_g[idx] += halo_rgb[1] * sw
                        buf_b[idx] += halo_rgb[2] * sw

    # Star palettes in OrbitalArsenal astronomical harmony (warm gold, ice cyan, starlight white, soft amber)
    HERO_PALETTES = [
        ((255, 255, 255), (255, 224, 130)),  # Warm golden giant (#FFE082)
        ((255, 255, 255), (169, 223, 255)),  # Ice-cyan Sirius star (#A9DFFF)
        ((255, 255, 255), (236, 242, 255)),  # Crisp pure white star
        ((255, 250, 236), (242, 188, 108)),  # Amber-gold K-type star
    ]
    MID_PALETTES = [
        ((255, 248, 228), (255, 224, 130)),
        ((244, 251, 255), (169, 223, 255)),
        ((255, 255, 255), (218, 226, 242)),
        ((255, 242, 214), (224, 158, 72)),
        ((232, 246, 255), (140, 198, 248)),
    ]

    # Tier 1: 14 bright hero stars evenly Poisson-distributed across the 512x512 torus
    heroes = place_poisson_stars(14, min_dist=88.0, existing=[])
    for idx, (sx, sy) in enumerate(heroes):
        core_c, halo_c = HERO_PALETTES[idx % len(HERO_PALETTES)]
        add_star(
            sx,
            sy,
            core_r=rng.uniform(1.75, 2.40),
            halo_r=rng.uniform(4.4, 6.0),
            core_rgb=core_c,
            halo_rgb=halo_c,
            spike_len=rng.uniform(4.8, 7.0),
        )

    # Tier 2: 76 crisp medium stars (225..255 brightness)
    mids = place_poisson_stars(76, min_dist=32.0, existing=heroes)
    for idx, (sx, sy) in enumerate(mids):
        core_c, halo_c = MID_PALETTES[idx % len(MID_PALETTES)]
        scale = rng.uniform(0.88, 1.0)
        add_star(
            sx,
            sy,
            core_r=rng.uniform(1.05, 1.55),
            halo_r=rng.uniform(2.5, 3.6),
            core_rgb=(core_c[0] * scale, core_c[1] * scale, core_c[2] * scale),
            halo_rgb=(halo_c[0] * scale * 0.90, halo_c[1] * scale * 0.90, halo_c[2] * scale * 0.90),
        )

    # Tier 3: 240 fine pinpoint background stars for authentic deep-space starfield depth
    pinpoints = place_poisson_stars(240, min_dist=14.0, existing=heroes + mids)
    for sx, sy in pinpoints:
        core_c, halo_c = rng.choice(MID_PALETTES)
        b = rng.uniform(0.62, 0.96)
        add_star(
            sx,
            sy,
            core_r=rng.uniform(0.62, 0.92),
            halo_r=1.6,
            core_rgb=(core_c[0] * b, core_c[1] * b, core_c[2] * b),
            halo_rgb=(halo_c[0] * b * 0.50, halo_c[1] * b * 0.50, halo_c[2] * b * 0.50),
        )

    # Assemble strictly 8-bit opaque RGBA image (alpha == 255 in every single pixel)
    raw = bytearray(n * n * 4)
    for i in range(n * n):
        o = i * 4
        raw[o] = clamp_byte(buf_r[i])
        raw[o + 1] = clamp_byte(buf_g[i])
        raw[o + 2] = clamp_byte(buf_b[i])
        raw[o + 3] = 255
    img = Image.frombytes("RGBA", (n, n), bytes(raw))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    img.save(out_path, optimize=True)

    if preview_path is not None:
        tile_sm = img.resize((170, 170), Image.Resampling.LANCZOS)
        tiled = Image.new("RGBA", (510, 510), (0, 0, 0, 255))
        for ty in range(3):
            for tx in range(3):
                tiled.paste(tile_sm, (tx * 170, ty * 170))
        van_raw = bytearray(n * n * 4)
        for i in range(n * n):
            o = i * 4
            van_raw[o] = clamp_byte(raw[o] * (40.0 / 255.0) * 2.5)
            van_raw[o + 1] = clamp_byte(raw[o + 1] * (40.0 / 255.0) * 2.5)
            van_raw[o + 2] = clamp_byte(raw[o + 2] * (40.0 / 255.0) * 2.5)
            van_raw[o + 3] = 255
        van_im = Image.frombytes("RGBA", (n, n), bytes(van_raw))

        sheet = Image.new("RGBA", (512 * 3 + 40, 512 + 20), (14, 16, 22, 255))
        sheet.paste(img, (10, 10))
        sheet.paste(tiled, (512 + 20, 11))
        sheet.paste(van_im, (512 * 2 + 30, 10))
        preview_path.parent.mkdir(parents=True, exist_ok=True)
        sheet.save(preview_path, optimize=True)

    return img


def main(out_path: Path | None = None, preview_path: Path | None = None) -> None:
    target = out_path or OUT_PATH
    im = generate_end_sky(target, preview_path)
    assert im.size == (SIZE, SIZE) and im.mode == "RGBA"
    alphas = set(im.getchannel("A").tobytes())
    assert alphas == {255}, f"end_sky.png must be strictly opaque RGBA, got alphas={alphas}"
    print(f"Generated seamless {SIZE}x{SIZE} RGBA cosmic skybox: {target} ({target.stat().st_size} B, alpha=255)")


if __name__ == "__main__":
    import sys
    prev = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    main(preview_path=prev)
