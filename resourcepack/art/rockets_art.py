"""Generate 27 crisp 32x32 pixel-art icons and 20 bespoke 3D handheld voxel models for OrbitalArsenal."""

import json
import math
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets/orbitalarsenal"
CATALOG = ROOT / "catalog/rockets.json"

# Canonical OrbitalArsenal pixel-art palette
OUTLINE = (20, 25, 24, 255)      # #141918 crisp dark ink outline
STEEL_D = (35, 41, 49, 255)      # #232931 graphite shadow
STEEL_M = (58, 67, 80, 255)      # #3A4350 graphite midtone
STEEL_L = (96, 110, 128, 255)    # #606E80 graphite light
STEEL_H = (158, 172, 190, 255)   # #9EACBE steel specular

SAND_D = (158, 149, 137, 255)    # #9E9589 muted sand shadow
SAND_M = (220, 213, 203, 255)    # #DCD5CB OrbitalArsenal sand
SAND_L = (244, 239, 231, 255)    # #F4EFE7 bright ceramic
WHITE = (255, 255, 255, 255)     # #FFFFFF pure specular

GOLD_D = (156, 93, 18, 255)      # #9C5D12 deep bronze-gold
AMBER = (224, 138, 30, 255)      # #E08A1E OrbitalArsenal amber
GOLD = (255, 224, 130, 255)      # #FFE082 OrbitalArsenal gold
GOLD_H = (255, 247, 214, 255)    # #FFF7D6 gold gleam

CYAN_D = (27, 94, 120, 255)      # #1B5E78 deep cyan
CYAN_M = (60, 168, 208, 255)     # #3CA8D0 mid cyan
CYAN = (169, 223, 255, 255)      # #A9DFFF OrbitalArsenal cyan
CYAN_H = (232, 250, 255, 255)    # #E8FAFF plasma white-cyan

MINT_D = (22, 104, 76, 255)      # #16684C deep mint
MINT_M = (45, 184, 132, 255)     # #2DB884 mid mint
MINT = (110, 231, 183, 255)      # #6EE7B7 OrbitalArsenal mint
MINT_H = (212, 255, 240, 255)    # #D4FFF0 bright mint

CORAL_D = (140, 35, 40, 255)     # #8C2328 deep crimson
CORAL_M = (217, 70, 70, 255)     # #D94646 mid coral-red
CORAL = (255, 128, 128, 255)     # #FF8080 OrbitalArsenal coral
CORAL_H = (255, 206, 192, 255)   # #FFCEC0 hot coral

VOID_0 = (12, 10, 20, 255)       # #0C0A14 event horizon core
VIOLET_D = (58, 30, 108, 255)    # #3A1E6C deep void violet
VIOLET_M = (124, 72, 208, 255)   # #7C48D0 cosmic violet
VIOLET_L = (188, 142, 255, 255)  # #BC8EFF bright violet
VIOLET_H = (236, 220, 255, 255)  # #ECDCFF starlight violet

OLIVE_D = (42, 52, 46, 255)      # #2A342E tactical dark olive-slate
OLIVE_M = (70, 84, 74, 255)      # #46544A tactical olive-slate
OLIVE_L = (112, 128, 114, 255)   # #708072 tactical light olive-slate

COBALT_D = (28, 38, 66, 255)     # #1C2642 deep cobalt-gunmetal
COBALT_M = (48, 66, 110, 255)    # #30426E mid cobalt
COBALT_L = (84, 112, 174, 255)   # #5470AE light cobalt

PINK_D = (186, 74, 126, 255)     # #BA4A7E deep sakura rose
PINK_M = (255, 138, 186, 255)    # #FF8ABA vibrant blossom pink
PINK = (255, 176, 208, 255)      # #FFB0D0 OrbitalArsenal blossom pink
PINK_H = (255, 228, 240, 255)    # #FFE4F0 luminous petal highlight


def write_json(path: Path, obj: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def shade_ramp(v: float, half_w: float, ramp: tuple) -> tuple:
    """Map lateral cylinder coordinate v in [-half_w, +half_w] to a 4-stop color ramp (light->dark)."""
    if half_w <= 0.1:
        return ramp[1]
    t = max(-1.0, min(1.0, v / half_w))
    if t < -0.52:
        return ramp[0]
    if t < 0.08:
        return ramp[1]
    if t < 0.58:
        return ramp[2]
    return ramp[3]


def add_outline(img: Image.Image, color=OUTLINE, diag: bool = False) -> Image.Image:
    """Add crisp 1px dark outline around all opaque pixels without overwriting existing pixels."""
    w, h = img.size
    src = img.load()
    out = img.copy()
    dst = out.load()
    neighbors = [(-1, 0), (1, 0), (0, -1), (0, 1)]
    if diag:
        neighbors += [(-1, -1), (1, -1), (-1, 1), (1, 1)]
    for y in range(h):
        for x in range(w):
            if src[x, y][3] == 0:
                for dx, dy in neighbors:
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < w and 0 <= ny < h and src[nx, ny][3] > 0:
                        dst[x, y] = color
                        break
    return out


def put(img: Image.Image, x: int, y: int, col: tuple) -> None:
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), col)


def put_spark(img: Image.Image, cx: int, cy: int, core: tuple, arms: tuple) -> None:
    """Draw a crisp 3x3 pixel-art star glint."""
    put(img, cx, cy, core)
    for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        put(img, cx + dx, cy + dy, arms)


def diag_uv(x: int, y: int, cx: float = 15.5, cy: float = 15.5):
    """Rotated coordinates: u along bottom-left->top-right axis, v perpendicular (v<0 is top-left sunlit)."""
    dx = x - cx
    dy = y - cy
    inv = 0.7071067811865475
    return (dx - dy) * inv, (dx + dy) * inv


# ============================================================================
# 18 BESPOKE 32x32 PIXEL-ART PAINTERS
# ============================================================================

def paint_launch_pad() -> Image.Image:
    """1. Heavy 3x3 reinforced launch platform with glowing blast pit, hazard chevrons & gantry tower."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    deck = [(3, 20), (13, 14), (27, 20), (17, 26)]
    d.polygon(deck, fill=STEEL_M)
    d.line([(4, 20), (13, 15), (25, 20)], fill=STEEL_L)
    d.line([(5, 20), (13, 16)], fill=STEEL_H)
    d.line([(8, 18), (21, 23)], fill=STEEL_D)
    d.line([(10, 23), (20, 17)], fill=STEEL_D)

    skirt_l = [(3, 20), (17, 26), (17, 29), (3, 23)]
    skirt_r = [(17, 26), (27, 20), (27, 23), (17, 29)]
    d.polygon(skirt_l, fill=STEEL_D)
    d.polygon(skirt_r, fill=(28, 34, 42, 255))

    for x in range(5, 16):
        y = 21 + int((x - 3) * 6 / 14)
        col = GOLD if ((x // 2) % 2 == 0) else OUTLINE
        put(img, x, y, col)
        put(img, x, y + 1, AMBER if col == GOLD else OUTLINE)
    for x in (19, 22, 25):
        y = 26 - int((x - 17) * 6 / 10)
        put(img, x, y + 1, STEEL_M)
        put(img, x, y + 2, STEEL_M)

    pit_outer = [(9, 20), (14, 17), (19, 20), (14, 23)]
    d.polygon(pit_outer, fill=OUTLINE)
    pit_mid = [(11, 20), (14, 18), (17, 20), (14, 22)]
    d.polygon(pit_mid, fill=AMBER)
    d.polygon([(12, 20), (14, 19), (16, 20), (14, 21)], fill=GOLD)
    put(img, 14, 20, GOLD_H)
    put(img, 12, 19, STEEL_D)
    put(img, 16, 21, STEEL_D)

    for bx, by, col in ((4, 19, CORAL), (13, 13, GOLD), (17, 24, GOLD), (26, 19, CORAL)):
        put(img, bx, by + 1, STEEL_L)
        put(img, bx, by, col)
        put(img, bx, by - 1, WHITE if col == GOLD else CORAL_H)

    for y in range(4, 20):
        put(img, 21, y, STEEL_L)
        put(img, 22, y, STEEL_M)
        put(img, 25, y, STEEL_M)
        put(img, 26, y, STEEL_D)
    for y in (5, 9, 13, 17, 19):
        for x in range(21, 27):
            put(img, x, y, STEEL_H if y in (5, 9) else STEEL_L)
    for base_y in (6, 10, 14):
        put(img, 23, base_y, STEEL_D)
        put(img, 24, base_y + 1, STEEL_D)
        put(img, 24, base_y, STEEL_M)
        put(img, 23, base_y + 1, STEEL_M)

    for x in range(13, 21):
        put(img, x, 8, STEEL_H)
        put(img, x, 9, STEEL_M)
        put(img, x, 10, STEEL_D)
    for y in (7, 8, 9, 10, 11):
        put(img, 13, y, GOLD if y in (8, 9) else AMBER)
    put(img, 12, 8, GOLD_H)
    put(img, 12, 10, GOLD)

    put(img, 23, 3, STEEL_H)
    put(img, 23, 2, CORAL)
    put(img, 24, 3, STEEL_M)
    put(img, 25, 3, CYAN)

    img = add_outline(img, OUTLINE)
    put(img, 23, 1, CORAL_H)
    return img


def paint_designator() -> Image.Image:
    """2. Diagonal tactical laser target designator with brass rings, cyan lens & coral laser beam."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    olive_ramp = (OLIVE_L, OLIVE_M, OLIVE_D, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    cyan_ramp = (CYAN_H, CYAN, CYAN_M, CYAN_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 14.5, 16.5)

            if -13.5 <= u < -10.8 and abs(v) <= 2.3:
                col = STEEL_M if v < 0 else STEEL_D
                if -13.5 <= u < -12.4 and abs(v) <= 2.6:
                    col = STEEL_L if v < -0.5 else STEEL_D
                put(img, x, y, col)
                continue

            if -10.8 <= u < -4.2 and abs(v) <= 2.9:
                if -5.4 <= u < -4.2:
                    put(img, x, y, shade_ramp(v, 2.9, gold_ramp))
                else:
                    rib = (int(round(u)) % 2 == 0)
                    col = shade_ramp(v, 2.9, olive_ramp)
                    if rib and -9.5 < u < -6.0 and abs(v) < 2.2:
                        col = STEEL_D if v > 0 else OLIVE_D
                    put(img, x, y, col)
                continue

            if -8.5 <= u <= -3.5 and 2.5 <= v <= 5.2:
                col = STEEL_M if v < 3.8 else STEEL_D
                if -7.0 <= u <= -5.0 and 3.3 <= v <= 4.3:
                    col = GOLD
                put(img, x, y, col)
                continue

            if -4.2 <= u < 4.2 and abs(v) <= 3.6:
                if 2.7 <= u < 4.2:
                    put(img, x, y, shade_ramp(v, 3.6, gold_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 3.6, steel_ramp))
                    if -2.5 <= u <= 1.2 and -2.2 <= v <= -0.9:
                        put(img, x, y, MINT if u > -1.0 else MINT_D)
                continue

            if -1.5 <= u <= 6.2 and -5.6 <= v <= -3.2:
                if u > 4.8:
                    put(img, x, y, CORAL if v < -4.3 else CORAL_M)
                else:
                    put(img, x, y, STEEL_L if v < -4.4 else STEEL_D)
                continue

            if 4.2 <= u <= 8.2:
                hw = 3.6 + (u - 4.2) * 0.25
                if abs(v) <= hw:
                    if u >= 6.4 and abs(v) <= hw - 0.9:
                        put(img, x, y, shade_ramp(v, hw - 0.9, cyan_ramp))
                    elif u >= 7.2:
                        put(img, x, y, shade_ramp(v, hw, gold_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, hw, steel_ramp))

    img = add_outline(img, OUTLINE)

    for y in range(1, 13):
        for x in range(15, 30):
            u, v = diag_uv(x, y, 14.5, 16.5)
            if 5.8 <= u <= 15.8 and abs(v + 4.35) <= 0.65:
                put(img, x, y, WHITE if u < 7.2 else (CORAL_H if u < 11.2 else CORAL))
            elif 6.2 <= u <= 14.5 and abs(v + 4.35) <= 1.25 and img.getpixel((x, y))[3] == 0:
                if (x + y) % 2 == 0:
                    put(img, x, y, CORAL_M)
    put_spark(img, 25, 3, WHITE, CORAL)
    put(img, 27, 3, CORAL_M)
    put(img, 23, 3, CORAL_H)
    put(img, 25, 1, CORAL_M)
    put(img, 25, 5, CORAL_M)
    return img


def paint_tablet() -> Image.Image:
    """3. Ruggedized tactical launch console with radar arc screen and guarded red LAUNCH switch."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    d.rectangle((23, 2, 24, 6), fill=STEEL_L)
    put(img, 24, 2, STEEL_M)
    put(img, 23, 2, CYAN)
    put(img, 24, 5, GOLD)

    d.rectangle((4, 6, 27, 28), fill=STEEL_M)
    d.line([(5, 6), (26, 6)], fill=STEEL_H)
    d.line([(4, 7), (4, 27)], fill=STEEL_L)
    d.line([(5, 28), (27, 28)], fill=STEEL_D)
    d.line([(27, 7), (27, 28)], fill=STEEL_D)

    for cx, cy in ((4, 6), (25, 6), (4, 26), (25, 26)):
        d.rectangle((cx, cy, cx + 2, cy + 2), fill=AMBER)
        put(img, cx, cy, GOLD_H if cy == 6 else GOLD)
        put(img, cx + 1, cy, GOLD)
        put(img, cx, cy + 1, GOLD)

    d.rectangle((6, 8, 25, 20), fill=OUTLINE)
    d.rectangle((7, 9, 24, 19), fill=(15, 34, 36, 255))
    for gx in (11, 15, 19, 23):
        for gy in range(9, 20):
            put(img, gx, gy, (24, 54, 56, 255))
    for gy in (12, 16):
        for gx in range(7, 25):
            put(img, gx, gy, (24, 54, 56, 255))

    for i, x in enumerate((8, 9, 10, 12, 13)):
        put(img, x, 10, MINT if i < 3 else CYAN)

    arc_pts = [(9, 18), (10, 16), (11, 14), (12, 13), (14, 12), (16, 12), (18, 13), (19, 14), (20, 15)]
    for i, (ax, ay) in enumerate(arc_pts):
        put(img, ax, ay, GOLD_H if i in (4, 5) else GOLD)
    put(img, 9, 18, MINT_H)

    for dx, dy in ((-2, 0), (2, 0), (0, -2), (0, 2)):
        put(img, 21 + dx, 16 + dy, CORAL)
    for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        put(img, 21 + dx, 16 + dy, CORAL_M)
    put(img, 21, 16, WHITE)

    d.rectangle((7, 22, 15, 26), fill=STEEL_D)
    put(img, 8, 23, MINT)
    put(img, 10, 23, CYAN)
    put(img, 12, 23, GOLD)
    put(img, 14, 23, STEEL_L)
    for kx in (8, 10, 12, 14):
        put(img, kx, 25, STEEL_L)

    d.rectangle((17, 22, 24, 26), fill=GOLD)
    d.rectangle((18, 22, 23, 25), fill=CORAL_M)
    d.line([(18, 22), (22, 22)], fill=CORAL_H)
    d.line([(18, 23), (22, 23)], fill=CORAL)
    put(img, 19, 23, WHITE)

    img = add_outline(img, OUTLINE)
    put(img, 23, 1, CYAN_H)
    return img


def paint_meteor_shard() -> Image.Image:
    """4. Jagged cosmic orbital meteorite shard with scorched crust & faceted amethyst-cyan crystal."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)

    d.polygon([(7, 17), (10, 7), (14, 15), (11, 20)], fill=VIOLET_M)
    d.polygon([(8, 16), (10, 8), (11, 16)], fill=CYAN)
    put(img, 10, 8, CYAN_H)

    d.polygon([(17, 20), (26, 13), (23, 21), (18, 24)], fill=VIOLET_D)
    d.polygon([(18, 20), (25, 14), (21, 20)], fill=VIOLET_L)
    put(img, 25, 14, CYAN)

    d.polygon([(10, 21), (15, 11), (24, 4), (21, 16), (14, 24)], fill=VIOLET_M)
    d.polygon([(11, 20), (15, 11), (24, 4), (17, 15)], fill=VIOLET_L)
    d.line([(13, 19), (18, 12), (23, 5)], fill=CYAN, width=2)
    d.line([(15, 16), (22, 6)], fill=CYAN_H)
    put(img, 23, 5, WHITE)
    d.polygon([(18, 15), (24, 5), (21, 16), (16, 22)], fill=VIOLET_D)

    d.polygon([(4, 24), (7, 18), (14, 18), (19, 21), (18, 26), (13, 28), (7, 27)], fill=STEEL_D)
    d.polygon([(5, 23), (8, 19), (13, 19), (12, 23), (7, 25)], fill=STEEL_M)
    d.line([(6, 22), (9, 19), (12, 19)], fill=STEEL_L)
    d.line([(7, 26), (13, 27), (17, 25)], fill=(26, 30, 38, 255))
    put(img, 8, 21, STEEL_H)
    put(img, 14, 21, STEEL_M)
    for gx, gy, col in ((9, 24, AMBER), (10, 23, GOLD), (11, 24, GOLD_H), (14, 24, AMBER), (15, 23, GOLD)):
        put(img, gx, gy, col)

    img = add_outline(img, OUTLINE)

    put_spark(img, 26, 6, WHITE, GOLD)
    put_spark(img, 14, 5, CYAN_H, CYAN)
    put(img, 27, 10, VIOLET_H)
    put(img, 6, 12, GOLD)
    return img


def paint_missile_nuke() -> Image.Image:
    """5. Heavy strategic ICBM Saturn: thick olive-graphite hull, gold/black hazard nosecone, wide delta fins."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    hull_ramp = (STEEL_H, OLIVE_L, OLIVE_M, OLIVE_D)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            if -11.5 <= u < -9.0:
                hw = 2.4 + (-9.0 - u) * 0.45
                if abs(v) <= hw:
                    put(img, x, y, shade_ramp(v, hw, steel_ramp))
                continue

            if -10.5 <= u <= -3.2:
                fin_hw = 4.0 + (-3.2 - u) * 0.65
                if 3.6 < abs(v) <= min(8.3, fin_hw):
                    if -10.5 <= u <= -8.4 and abs(v) > 5.4:
                        col = GOLD if v < 0 else AMBER
                    elif abs(abs(v) - fin_hw) <= 1.2:
                        col = STEEL_H if v < 0 else STEEL_L
                    else:
                        col = STEEL_L if v < 0 else STEEL_M
                    put(img, x, y, col)
                    continue

            if -9.0 <= u <= 5.5 and abs(v) <= 4.1:
                if -2.5 <= u <= -0.8:
                    put(img, x, y, shade_ramp(v, 4.1, (WHITE, SAND_L, SAND_M, SAND_D)))
                elif 3.4 <= u <= 5.5:
                    put(img, x, y, shade_ramp(v, 4.1, gold_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 4.1, hull_ramp))
                continue

            if 5.5 < u <= 14.2:
                t = (u - 5.5) / 8.7
                hw = 4.1 * (1.0 - t * 0.90)
                if abs(v) <= max(0.65, hw):
                    if u >= 12.0:
                        put(img, x, y, GOLD_H if v < 0 else GOLD)
                    else:
                        stripe = int(math.floor((u - 5.5) / 2.1)) % 2 == 1
                        if stripe:
                            put(img, x, y, shade_ramp(v, max(0.8, hw), gold_ramp))
                        else:
                            put(img, x, y, STEEL_L if v < -1.0 else (STEEL_M if v < 0.8 else STEEL_D))

    img = add_outline(img, OUTLINE)

    for y in range(21, 30):
        for x in range(2, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.8 <= u <= -11.4:
                t = (-11.4 - u) / 5.4
                hw = 3.0 * (1.0 - t * 0.72)
                if abs(v) <= hw:
                    if t < 0.35 and abs(v) < 1.2:
                        put(img, x, y, WHITE)
                    elif t < 0.65 and abs(v) < 2.0:
                        put(img, x, y, GOLD)
                    else:
                        put(img, x, y, AMBER if (x + y) % 2 == 0 else CORAL_M)
    return img


def paint_missile_mirv() -> Image.Image:
    """6. Cluster MIRV missile Shkval: 3 split mini-warhead cones + twin side strap-on boosters."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    coral_ramp = (CORAL_H, CORAL, CORAL_M, CORAL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            if 4.5 <= u <= 14.2:
                t = (u - 4.5) / 9.7
                hw = 2.05 * (1.0 - t * 0.85)
                if abs(v) <= max(0.55, hw):
                    put(img, x, y, shade_ramp(v, max(0.7, hw), coral_ramp if u > 8.5 else steel_ramp))
                    continue

            hit_sub = False
            for sign in (-1.0, 1.0):
                if 3.5 <= u <= 11.4:
                    vc = sign * (3.2 + (u - 3.5) * 0.16)
                    t = (u - 3.5) / 7.9
                    hw = 1.85 * (1.0 - t * 0.82)
                    dv = v - vc
                    if abs(dv) <= max(0.55, hw):
                        put(img, x, y, shade_ramp(dv, max(0.7, hw), coral_ramp if u > 7.0 else steel_ramp))
                        hit_sub = True
                        break
            if hit_sub:
                continue

            if 1.0 <= u <= 4.8 and abs(v) <= 4.8:
                if 2.2 <= u <= 3.6:
                    put(img, x, y, shade_ramp(v, 4.8, gold_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 4.8, steel_ramp))
                continue

            hit_booster = False
            for sign in (-1.0, 1.0):
                if -10.2 <= u <= 0.8:
                    vc = sign * 4.5
                    dv = v - vc
                    hw = 1.9 if u <= -1.2 else 1.9 * (1.0 - (u + 1.2) / 2.2)
                    if abs(dv) <= max(0.5, hw):
                        if -6.5 <= u <= -5.0:
                            put(img, x, y, shade_ramp(dv, 1.9, coral_ramp))
                        else:
                            put(img, x, y, shade_ramp(dv, 1.9, steel_ramp))
                        hit_booster = True
                        break
            if hit_booster:
                continue

            if -9.5 <= u <= 1.0 and abs(v) <= 2.6:
                if -3.8 <= u <= -2.2:
                    put(img, x, y, shade_ramp(v, 2.6, coral_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 2.6, (WHITE, SAND_L, SAND_M, SAND_D)))
                continue

            if -11.5 <= u < -9.5 and abs(v) <= 2.2:
                put(img, x, y, shade_ramp(v, 2.2, steel_ramp))

    img = add_outline(img, OUTLINE)

    for y in range(18, 31):
        for x in range(1, 14):
            u, v = diag_uv(x, y, 15.5, 15.5)
            for vc, u0, u1 in ((0.0, -15.8, -11.5), (-4.5, -14.2, -10.2), (4.5, -14.2, -10.2)):
                if u0 <= u <= u1:
                    t = (u1 - u) / (u1 - u0)
                    hw = 1.6 * (1.0 - t * 0.75)
                    if abs(v - vc) <= hw:
                        put(img, x, y, GOLD_H if t < 0.35 else (AMBER if t < 0.7 else CORAL))
    return img


def paint_missile_thermobaric() -> Image.Image:
    """7. Squat heavy fuel-air canister missile Vacuum: blunt dome nose, glowing amber fuel cage, box shroud."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    fuel_ramp = (GOLD_H, GOLD, AMBER, CORAL_M)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            if 10.8 <= u <= 14.0 and abs(v) <= 0.9:
                put(img, x, y, GOLD_H if u > 12.8 else STEEL_L)
                continue

            if 6.0 <= u <= 11.2:
                du = (u - 6.0) / 5.2
                hw = 4.9 * math.sqrt(max(0.0, 1.0 - du * du))
                if abs(v) <= hw:
                    if 6.0 <= u <= 7.2:
                        put(img, x, y, shade_ramp(v, 4.9, (GOLD_H, GOLD, AMBER, GOLD_D)))
                    else:
                        put(img, x, y, shade_ramp(v, max(1.0, hw), steel_ramp))
                continue

            if -4.8 <= u < 6.0 and abs(v) <= 5.0:
                is_rib = (-4.8 <= u <= -3.6) or (-0.9 <= u <= 0.3) or (3.0 <= u <= 4.2)
                is_rail = abs(v) >= 3.9
                if is_rib or is_rail:
                    put(img, x, y, shade_ramp(v, 5.0, steel_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 3.8, fuel_ramp))
                continue

            if -11.2 <= u < -4.8:
                if abs(v) <= 3.3:
                    put(img, x, y, shade_ramp(v, 3.3, steel_ramp))
                elif -10.8 <= u <= -6.4 and abs(v) <= 7.0:
                    if abs(v) >= 5.2 or (-10.8 <= u <= -9.2):
                        if -10.8 <= u <= -9.2 and abs(v) > 4.8:
                            col = CORAL if v < 0 else CORAL_M
                        else:
                            col = STEEL_H if v < 0 else STEEL_L
                        put(img, x, y, col)
                continue

    img = add_outline(img, OUTLINE)

    for y in range(20, 31):
        for x in range(1, 12):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.2 <= u <= -11.2:
                t = (-11.2 - u) / 5.0
                hw = 3.2 * (1.0 - t * 0.72)
                if abs(v) <= hw:
                    put(img, x, y, WHITE if t < 0.25 else (GOLD if t < 0.55 else (CORAL if t < 0.82 else CORAL_M)))
    return img


def paint_missile_kinetic() -> Image.Image:
    """8. Razor-thin hypersonic tungsten spear with blazing cyan-white Mach plasma shockwave chevrons."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    tungsten_ramp = (WHITE, STEEL_H, STEEL_L, STEEL_D)
    cyan_ramp = (CYAN_H, CYAN, CYAN_M, CYAN_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            if -11.5 <= u <= 14.8:
                if u > 5.0:
                    hw = 2.1 * (1.0 - (u - 5.0) / 10.6)
                else:
                    hw = 2.1
                if abs(v) <= max(0.55, hw):
                    if u > 11.0:
                        put(img, x, y, WHITE if u > 12.6 else CYAN_H)
                    elif -1.5 <= u <= 0.5:
                        put(img, x, y, shade_ramp(v, hw, cyan_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, max(0.8, hw), tungsten_ramp))
                    continue

            if -11.2 <= u <= -4.5:
                fin_hw = 2.1 + (-4.5 - u) * 0.78
                if 2.0 < abs(v) <= min(6.6, fin_hw):
                    col = CYAN if (-11.2 <= u <= -9.8 and abs(v) > 4.2) else (STEEL_H if v < 0 else STEEL_D)
                    put(img, x, y, col)

    img = add_outline(img, OUTLINE)

    for y in range(1, 31):
        for x in range(1, 31):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if 1.0 <= u <= 14.4:
                cone_v = 1.4 + (14.4 - u) * 0.52
                dist = abs(abs(v) - cone_v)
                if dist <= 0.85:
                    col = WHITE if u > 10.5 else (CYAN_H if u > 7.0 else (CYAN if u > 3.5 else CYAN_M))
                    put(img, x, y, col)
            if -1.0 <= u <= 5.2:
                cone_v2 = 2.6 + (5.2 - u) * 0.48
                if abs(abs(v) - cone_v2) <= 0.78:
                    put(img, x, y, CYAN_H if u > 2.8 else (CYAN if u > 0.8 else CYAN_M))
            if -16.8 <= u <= -11.5 and abs(v) <= 1.25 * (1.0 - (-11.5 - u) / 5.8):
                put(img, x, y, WHITE if u > -13.0 else CYAN)

    put_spark(img, 26, 5, WHITE, CYAN_H)
    return img


def paint_missile_singularity() -> Image.Image:
    """9. Sci-fi gravity-vortex missile: open containment claw cradling a black hole + violet-cyan accretion ring."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    obs_ramp = (STEEL_L, (62, 66, 94, 255), (36, 38, 58, 255), VOID_0)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            if 4.0 <= u <= 11.5:
                prong_v = 3.2 + math.sin((u - 4.0) / 7.5 * math.pi) * 2.1
                if abs(abs(v) - prong_v) <= 1.15:
                    col = CYAN if (u > 9.6) else (STEEL_H if v < 0 else (44, 46, 70, 255))
                    put(img, x, y, col)
                    continue

            if -9.5 <= u <= 5.0:
                hw = 3.2 if u > -4.0 else 3.2 - (-4.0 - u) * 0.16
                if abs(v) <= hw:
                    if abs(v) <= 0.85 and -6.5 <= u <= 4.0:
                        put(img, x, y, CYAN_H if (int(round(u)) % 3 == 0) else VIOLET_L)
                    else:
                        put(img, x, y, shade_ramp(v, hw, obs_ramp))
                    continue

            if -10.0 <= u <= -2.5:
                fin_hw = 3.0 + math.sin((u + 10.0) / 7.5 * math.pi) * 4.5
                if 2.8 < abs(v) <= fin_hw:
                    if abs(abs(v) - fin_hw) < 1.15:
                        col = CYAN if v < 0 else VIOLET_L
                    else:
                        col = (56, 60, 88, 255) if v < 0 else (38, 40, 62, 255)
                    put(img, x, y, col)

    img = add_outline(img, OUTLINE)

    for y in range(1, 22):
        for x in range(10, 31):
            u, v = diag_uv(x, y, 15.5, 15.5)
            du = u - 9.4
            dv = v
            ring_r = math.hypot(du * 2.45, dv * 0.80)
            if 4.5 <= ring_r <= 6.5 and du > 0:
                put(img, x, y, VIOLET_M if ring_r > 5.5 else VIOLET_L)

    for y in range(2, 18):
        for x in range(14, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)
            r = math.hypot(u - 9.4, v)
            if r <= 2.35:
                put(img, x, y, VOID_0)
            elif r <= 3.15:
                put(img, x, y, CYAN_H if v < 0 else VIOLET_L)

    for y in range(1, 22):
        for x in range(10, 31):
            u, v = diag_uv(x, y, 15.5, 15.5)
            du = u - 9.4
            dv = v
            ring_r = math.hypot(du * 2.45, dv * 0.80)
            if 4.4 <= ring_r <= 6.4 and du <= 0.35:
                put(img, x, y, WHITE if abs(ring_r - 5.2) < 0.55 else (CYAN if dv < 0 else VIOLET_H))

    for y in range(21, 30):
        for x in range(2, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -15.5 <= u <= -9.8:
                t = (-9.8 - u) / 5.7
                if abs(v) <= 2.3 * (1.0 - t * 0.75):
                    put(img, x, y, CYAN_H if t < 0.3 else (VIOLET_L if t < 0.65 else VIOLET_M))

    put(img, 14, 5, CYAN)
    put(img, 27, 15, VIOLET_H)
    return img


def paint_missile_supernova() -> Image.Image:
    """10. Festive OrbitalArsenal show rocket: sand/gold ceremonial hull, tilted golden Saturn ring & colorful sparks."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    sand_ramp = (WHITE, SAND_L, SAND_M, SAND_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    mint_ramp = (MINT_H, MINT, MINT_M, MINT_D)

    for y in range(3, 29):
        for x in range(3, 29):
            u, v = diag_uv(x, y, 15.5, 15.5)
            ring_r = math.hypot((u - 0.8) * 2.65, v * 0.72)
            if 5.8 <= ring_r <= 7.6 and u > 0.8:
                put(img, x, y, GOLD_D if ring_r > 6.8 else AMBER)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            if -8.5 <= u <= 5.5 and abs(v) <= 3.5:
                if -5.8 <= u <= -4.4 or 3.6 <= u <= 5.5:
                    put(img, x, y, shade_ramp(v, 3.5, gold_ramp))
                elif -1.4 <= u <= 0.4 and abs(v) <= 1.7:
                    put(img, x, y, shade_ramp(v, 1.7, mint_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 3.5, sand_ramp))
                continue

            if 5.5 < u <= 14.0:
                t = (u - 5.5) / 8.5
                hw = 4.2 * (1.0 - t * 0.90)
                if abs(v) <= max(0.6, hw):
                    if u > 11.5:
                        put(img, x, y, GOLD_H if v < 0 else GOLD)
                    elif 7.8 <= u <= 9.6:
                        put(img, x, y, shade_ramp(v, max(0.8, hw), mint_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, max(0.8, hw), gold_ramp))
                continue

            if -9.5 <= u <= -4.0:
                fin_hw = 3.4 + (-4.0 - u) * 0.65
                if 3.3 < abs(v) <= min(7.0, fin_hw):
                    put(img, x, y, GOLD if v < 0 else AMBER)

    img = add_outline(img, OUTLINE)

    for y in range(3, 29):
        for x in range(3, 29):
            u, v = diag_uv(x, y, 15.5, 15.5)
            ring_r = math.hypot((u - 0.8) * 2.65, v * 0.72)
            if 5.8 <= ring_r <= 7.6 and u <= 1.0:
                put(img, x, y, WHITE if abs(ring_r - 6.6) < 0.45 else (GOLD_H if ring_r < 6.8 else GOLD))
            elif (4.9 <= ring_r < 5.8 or 7.6 < ring_r <= 8.3) and u <= 0.6 and abs(v) < 8.5:
                if abs(v) <= 4.5:
                    put(img, x, y, OUTLINE)

    put_spark(img, 6, 25, WHITE, GOLD)
    put_spark(img, 10, 27, CYAN_H, CYAN)
    put_spark(img, 4, 20, MINT_H, MINT)
    put_spark(img, 26, 4, WHITE, GOLD_H)
    for sx, sy, col in ((8, 22, GOLD_H), (7, 23, GOLD), (9, 24, MINT), (5, 27, CYAN),
                        (12, 24, CORAL), (19, 4, MINT), (27, 11, CYAN)):
        put(img, sx, sy, col)
    return img


def paint_missile_emp() -> Image.Image:
    """11. EMP missile Eclipse: 3 stacked copper-gold & glowing cyan Tesla induction coils + lightning arcs."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    cobalt_ramp = (STEEL_H, COBALT_L, COBALT_M, COBALT_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    cyan_ramp = (WHITE, CYAN_H, CYAN, CYAN_M)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            # Lightning-rod discharge spike at tip (u: +11.2..+14.8)
            if 11.0 <= u <= 14.8 and abs(v) <= (1.3 if u < 12.6 else 0.75):
                put(img, x, y, WHITE if u > 13.4 else (CYAN_H if v < 0 else GOLD))
                continue

            # Three prominent protruding toroidal Tesla coils along upper warhead (u around 2.8, 6.2, 9.5)
            in_coil = False
            for cu, chw in ((2.6, 4.9), (6.1, 4.5), (9.4, 3.8)):
                if abs(u - cu) <= 1.05 and abs(v) <= chw:
                    if abs(u - cu) <= 0.42:
                        put(img, x, y, shade_ramp(v, chw, cyan_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, chw, gold_ramp))
                    in_coil = True
                    break
            if in_coil:
                continue

            # Inner dielectric cobalt-graphite core between coils & lower fuselage (u: -9.8..+11.0)
            if -9.8 <= u <= 11.0:
                hw = 2.7 if u > 1.0 else 3.4
                if abs(v) <= hw:
                    if -2.0 <= u <= -0.5:
                        put(img, x, y, shade_ramp(v, hw, gold_ramp))
                    elif abs(v) <= 0.75 and -8.0 <= u <= 10.5:
                        put(img, x, y, CYAN if int(round(u)) % 2 == 0 else CYAN_M)
                    else:
                        put(img, x, y, shade_ramp(v, hw, cobalt_ramp))
                elif -9.8 <= u <= -3.5:
                    # Angular dielectric capacitor fins with gold tips
                    fin_hw = 3.4 + (-3.5 - u) * 0.62
                    if 3.3 < abs(v) <= min(7.4, fin_hw):
                        col = CYAN if abs(abs(v) - fin_hw) < 1.0 else (COBALT_L if v < 0 else COBALT_M)
                        put(img, x, y, col)
                continue

            # Nozzle
            if -11.5 <= u < -9.8 and abs(v) <= 2.4:
                put(img, x, y, shade_ramp(v, 2.4, (STEEL_H, STEEL_L, STEEL_M, STEEL_D)))

    img = add_outline(img, OUTLINE)

    # Connected jagged electric EMP lightning bolts crackling outside the coils!
    bolts = [
        [(15, 8), (15, 7), (15, 6), (16, 6), (16, 5), (17, 5), (18, 5), (18, 4), (19, 4), (20, 3)],
        [(23, 14), (24, 14), (25, 14), (25, 15), (25, 16), (26, 16), (26, 17), (27, 17), (27, 18)],
        [(10, 13), (10, 12), (11, 12), (11, 11), (12, 11)],
    ]
    for bolt in bolts:
        for i, (ax, ay) in enumerate(bolt):
            put(img, ax, ay, WHITE if i < 3 or i == len(bolt) - 1 else (CYAN_H if i % 2 == 0 else CYAN))

    # Ionized blue-gold EMP thruster exhaust
    for y in range(21, 30):
        for x in range(2, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -15.8 <= u <= -11.4:
                t = (-11.4 - u) / 4.4
                if abs(v) <= 2.5 * (1.0 - t * 0.72):
                    put(img, x, y, WHITE if t < 0.3 else (CYAN_H if t < 0.65 else GOLD))
    put_spark(img, 26, 5, WHITE, CYAN)
    return img


def paint_missile_cryo() -> Image.Image:
    """12. Cryogenic missile Absolute Zero: faceted jagged glacier-crystal warhead, frosted Dewar tank & ice shards."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    ice_ramp = (WHITE, CYAN_H, CYAN, CYAN_M)
    deep_ice = (CYAN_H, CYAN, CYAN_M, CYAN_D)
    dewar_ramp = (WHITE, SAND_L, STEEL_H, STEEL_L)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            # Jagged multi-pronged glacier crystal warhead spearhead (u: +3.8..+14.8)
            if 3.8 <= u <= 14.8:
                t = (u - 3.8) / 11.0
                barb = 1.45 if (4.8 <= u <= 8.2) else 0.0
                hw = 3.8 * (1.0 - t * 0.88) + barb * (1.0 - abs(u - 6.5) / 1.8)
                if abs(v) <= max(0.6, hw):
                    if abs(v) <= 0.85:
                        put(img, x, y, WHITE if u > 7.5 else CYAN_H)
                    elif 7.8 <= u <= 8.6:
                        put(img, x, y, CYAN_D if v > 0 else CYAN)
                    else:
                        put(img, x, y, shade_ramp(v, max(0.9, hw), ice_ramp if u > 8.0 else deep_ice))
                    continue

            # Frosted white-silver pressurized Dewar cryo-tank body (u: -9.2..+3.8)
            if -9.2 <= u < 3.8 and abs(v) <= 3.7:
                if (2.2 <= u < 3.8) or (-4.5 <= u <= -3.0):
                    put(img, x, y, shade_ramp(v, 3.7, steel_ramp))
                elif -1.2 <= u <= 1.2 and abs(v) <= 2.1:
                    # Glowing liquid-nitrogen sight-glass window!
                    put(img, x, y, WHITE if v < -0.4 else CYAN)
                else:
                    put(img, x, y, shade_ramp(v, 3.7, dewar_ramp))
                continue

            # Crystalline swept ice-blade tail fins (u: -10.8..-3.5)
            if -10.8 <= u <= -3.5:
                fin_hw = 3.6 + (-3.5 - u) * 0.68
                if 3.5 < abs(v) <= min(7.6, fin_hw):
                    col = WHITE if abs(abs(v) - fin_hw) < 1.0 else (CYAN_H if v < 0 else CYAN_M)
                    put(img, x, y, col)
                    continue

            if -11.4 <= u < -9.2 and abs(v) <= 2.3:
                put(img, x, y, shade_ramp(v, 2.3, steel_ramp))

    img = add_outline(img, OUTLINE)

    # Sub-zero cryo-mist & frost crystal sparkles
    for y in range(21, 30):
        for x in range(2, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -15.8 <= u <= -11.3:
                t = (-11.3 - u) / 4.5
                if abs(v) <= 2.6 * (1.0 - t * 0.7):
                    put(img, x, y, WHITE if t < 0.35 else (CYAN_H if t < 0.7 else CYAN))
    put_spark(img, 12, 6, WHITE, CYAN)
    put_spark(img, 25, 15, CYAN_H, CYAN_M)
    put(img, 27, 4, WHITE)
    put(img, 7, 15, CYAN_H)
    return img


def paint_missile_interceptor() -> Image.Image:
    """13. ABM SAM Interceptor Dome: sleek agile white/mint missile with forward canards + radar lock waves."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    hull_ramp = (WHITE, SAND_L, SAND_M, STEEL_L)
    mint_ramp = (MINT_H, MINT, MINT_M, MINT_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 14.8, 16.2)

            # Agile radar-seeker ogive nosecone (u: +5.2..+12.8)
            if 5.2 < u <= 12.8:
                t = (u - 5.2) / 7.6
                hw = 2.7 * (1.0 - t * 0.86)
                if abs(v) <= max(0.55, hw):
                    if u > 9.8:
                        put(img, x, y, shade_ramp(v, max(0.7, hw), gold_ramp))
                    elif 5.2 < u <= 6.8:
                        put(img, x, y, shade_ramp(v, hw, mint_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, hw, hull_ramp))
                continue

            # Distinctive forward mid-body delta canard control fins! (u: +1.2..+4.6)
            if 1.2 <= u <= 4.6 and 2.6 < abs(v) <= 2.6 + (4.6 - u) * 0.85:
                put(img, x, y, MINT_H if v < 0 else MINT)
                continue

            # Slender high-G interceptor body (u: -10.2..+5.2)
            if -10.2 <= u <= 5.2 and abs(v) <= 2.7:
                if -3.2 <= u <= -1.2:
                    put(img, x, y, shade_ramp(v, 2.7, mint_ramp))
                elif -10.2 <= u <= -8.6:
                    put(img, x, y, shade_ramp(v, 2.7, steel_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 2.7, hull_ramp))
                continue

            # Clipped rear stabilizer fins (u: -10.2..-5.2)
            if -10.2 <= u <= -5.2:
                fin_hw = 2.7 + (-5.2 - u) * 0.78
                if 2.6 < abs(v) <= min(6.4, fin_hw):
                    col = GOLD if (-10.2 <= u <= -8.8 and abs(v) > 4.4) else (STEEL_H if v < 0 else STEEL_L)
                    put(img, x, y, col)

    img = add_outline(img, OUTLINE)

    # Crisp mint/cyan ABM radar-seeker wave arcs radiating ahead of the nosecone!
    for y in range(1, 14):
        for x in range(18, 31):
            u, v = diag_uv(x, y, 14.8, 16.2)
            du = u - 11.8
            if du > 0.8:
                r = math.hypot(du, v * 0.92)
                if (2.8 <= r <= 3.55 or 5.1 <= r <= 5.85) and abs(v) <= du * 1.05:
                    put(img, x, y, MINT_H if r < 4.0 else MINT)

    # High-velocity solid-propellant white-mint thrust jet
    for y in range(21, 31):
        for x in range(1, 11):
            u, v = diag_uv(x, y, 14.8, 16.2)
            if -15.6 <= u <= -10.2:
                t = (-10.2 - u) / 5.4
                if abs(v) <= 2.1 * (1.0 - t * 0.75):
                    put(img, x, y, WHITE if t < 0.4 else (MINT_H if t < 0.72 else GOLD))
    return img


def paint_spacecraft() -> Image.Image:
    """14. Crewed orbital spacecraft Vanguard-1: upright vertical multi-stage rocket with escape tower, cyan porthole & twin boosters."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    sand_ramp = (WHITE, SAND_L, SAND_M, SAND_D)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    cx = 15.5
    put(img, 15, 2, GOLD_H)
    put(img, 16, 2, GOLD)
    for y in (3, 4, 5):
        put(img, 15, y, STEEL_H)
        put(img, 16, y, STEEL_M)

    for y in range(5, 11):
        hw = 1.2 + (y - 5) * 0.62
        for x in range(11, 21):
            dx = x - cx
            if abs(dx) <= hw:
                put(img, x, y, shade_ramp(dx, hw, sand_ramp))
    for y in (7, 8, 9):
        for x in (14, 15, 16, 17):
            if (x in (14, 17)) and (y in (7, 9)):
                put(img, x, y, STEEL_D)
            elif x == 15 and y == 7:
                put(img, x, y, WHITE)
            elif x <= 15:
                put(img, x, y, CYAN_H)
            else:
                put(img, x, y, CYAN if y == 8 else CYAN_M)

    for y in (11, 12, 13):
        for x in range(12, 20):
            dx = x - cx
            ramp = gold_ramp if y == 12 else steel_ramp
            put(img, x, y, shade_ramp(dx, 3.8, ramp))

    for y in range(14, 25):
        for x in range(12, 20):
            dx = x - cx
            if y in (19, 23):
                put(img, x, y, shade_ramp(dx, 3.8, steel_ramp))
            else:
                put(img, x, y, shade_ramp(dx, 3.8, sand_ramp))

    for side, bx0, bx1, bcx in ((-1, 7, 10, 8.5), (1, 21, 24, 22.5)):
        for y in (13, 14, 15):
            hw = 0.8 + (y - 13) * 0.55
            for x in range(bx0, bx1 + 1):
                if abs(x - bcx) <= hw:
                    put(img, x, y, shade_ramp(x - bcx, max(0.8, hw), gold_ramp))
        for y in range(16, 25):
            for x in range(bx0, bx1 + 1):
                col = shade_ramp(x - bcx, 1.8, steel_ramp if y in (20, 24) else sand_ramp)
                put(img, x, y, col)
        sx = 11 if side < 0 else 20
        for y in (17, 22):
            put(img, sx, y, STEEL_D if side > 0 else STEEL_L)
        fx = 6 if side < 0 else 25
        for y in (21, 22, 23, 24):
            put(img, fx, y, STEEL_L if side < 0 else STEEL_D)
            if y >= 23:
                put(img, fx + side, y, AMBER if side < 0 else GOLD_D)

    for x in range(13, 19):
        put(img, x, 25, STEEL_M if x < 16 else STEEL_D)

    img = add_outline(img, OUTLINE)

    for y in range(26, 31):
        hw = 2.6 - (y - 26) * 0.45
        for x in range(12, 20):
            dx = abs(x - cx)
            if dx <= hw:
                if y <= 27 and dx <= 1.2:
                    put(img, x, y, WHITE)
                elif y <= 28 and dx <= 1.7:
                    put(img, x, y, CYAN_H)
                elif y <= 29:
                    put(img, x, y, GOLD if dx > 0.8 else CYAN)
                else:
                    put(img, x, y, AMBER)
    for bcx in (8.5, 22.5):
        for y in (26, 27, 28, 29):
            hw = 1.6 - (y - 26) * 0.35
            for x in range(int(bcx - 2), int(bcx + 3)):
                if abs(x - bcx) <= hw:
                    put(img, x, y, WHITE if y == 26 else (GOLD if y == 27 else AMBER))

    put(img, 5, 5, CYAN)
    put(img, 26, 6, GOLD)
    put(img, 27, 10, WHITE)
    return img


def paint_jet_module() -> Image.Image:
    """15. Astro-Forge Ion Gravity Module: twin-thruster orbital jetpack with glowing cyan gyro core."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    sand_ramp = (WHITE, SAND_L, SAND_M, SAND_D)

    # Shoulder harness arches (y=4..7, left x=9..13, right x=18..22)
    for x0, x1 in ((9, 12), (19, 22)):
        d.rectangle((x0, 4, x1, 7), fill=GOLD)
        d.line([(x0, 4), (x1, 4)], fill=GOLD_H)
        d.line([(x0, 6), (x1, 6)], fill=AMBER)

    # Central armored titanium-sand spine housing (x=11..20, y=6..21)
    for y in range(6, 22):
        for x in range(11, 21):
            col = shade_ramp(x - 15.5, 4.8, steel_ramp if y in (6, 7, 19, 20, 21) else sand_ramp)
            put(img, x, y, col)

    # Twin angled side ion-thruster pods (left x=5..10, right x=21..26, y=8..22)
    for side, bx0, bx1, bcx in ((-1, 5, 10, 7.5), (1, 21, 26, 23.5)):
        for y in range(8, 23):
            if y == 8 and (bx0 == 5):
                xs = range(6, 11)
            elif y == 8 and (bx0 == 21):
                xs = range(21, 26)
            else:
                xs = range(bx0, bx1 + 1)
            for x in xs:
                if y in (10, 11):
                    col = GOLD if (x - bcx) < 0 else AMBER
                elif y in (15, 16):
                    col = CYAN_H if abs(x - bcx) < 1.2 else CYAN_M
                else:
                    col = shade_ramp(x - bcx, 2.8, steel_ramp)
                put(img, x, y, col)
        # Flared ion nozzle bell at y=23..24
        for x in range(bx0, bx1 + 1):
            put(img, x, 23, STEEL_L if (x - bcx) < 0 else STEEL_D)
            put(img, x, 24, CYAN if abs(x - bcx) <= 1.6 else STEEL_D)

    # Central glowing anti-gravity gyroscope core (centered at 15.5, 13.5)
    for y in range(10, 18):
        for x in range(12, 20):
            r = math.hypot(x - 15.5, y - 13.5)
            if r <= 1.6:
                put(img, x, y, WHITE)
            elif r <= 2.6:
                put(img, x, y, CYAN_H if (x + y) < 29 else CYAN)
            elif r <= 3.5:
                put(img, x, y, VIOLET_L if y < 14 else STEEL_D)

    img = add_outline(img, OUTLINE)

    # Brilliant twin cyan-white ion thruster plumes (y=25..30)
    for bcx in (7.5, 23.5):
        for y in range(25, 31):
            hw = 2.2 - (y - 25) * 0.36
            for x in range(int(bcx - 3), int(bcx + 4)):
                dx = abs(x - bcx)
                if dx <= hw:
                    put(img, x, y, WHITE if (y <= 26 and dx <= 1.0) else (CYAN_H if y <= 28 else CYAN_M))
    put(img, 15, 24, MINT)
    put(img, 16, 24, MINT)
    return img


def paint_chute_pack() -> Image.Image:
    """16. Cosmonaut Parachute Pack: billowing rounded dome canopy + taut shroud cords + harnessed rig pack."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = 15.5

    # 1. Billowing rounded hemispherical parachute canopy (crown at y=3, wide scalloped skirt at y=12..13)
    for y in range(3, 14):
        # True dome profile: narrow rounded top at y=3, full billowing width at y=11..13
        ny = max(0.0, (12.2 - y) / 9.4)
        max_hw = 11.6 * math.sqrt(max(0.0, 1.0 - ny * ny))
        for x in range(4, 28):
            dx = x - cx
            if abs(dx) <= max_hw:
                gore = min(4, max(0, int((dx + 11.6) // 4.65)))
                # Scalloped bottom arch cutouts along skirt y=13
                gore_center = -9.3 + gore * 4.65
                if y == 13 and abs(dx - gore_center) < 1.55:
                    continue
                if gore in (0, 4):
                    col = CORAL_H if (y <= 7 and dx < 0) else (CORAL if y <= 9 else CORAL_M)
                elif gore in (1, 3):
                    col = WHITE if y <= 7 else (SAND_L if dx < 0 else SAND_M)
                else:
                    col = GOLD_H if y <= 6 else (GOLD if y <= 10 else AMBER)
                # Subtle gore rib seams curving toward apex
                if gore < 4:
                    seam_x = (gore - 1.5) * 4.65 * (0.45 + 0.55 * (y - 3) / 10.0)
                    if abs(dx - seam_x) < 0.48 and y > 4:
                        col = AMBER if gore in (1, 2) else STEEL_L
                put(img, x, y, col)

    # 2. Rugged cosmonaut backpack container at bottom (x=10..21, y=19..28)
    for y in range(19, 29):
        for x in range(10, 22):
            if (x in (10, 21)) and (y in (19, 28)):
                continue
            col = shade_ramp(x - cx, 5.8, (STEEL_H, STEEL_L, STEEL_M, STEEL_D))
            put(img, x, y, col)

    # Golden X-harness straps + central mint quick-release buckle on the pack
    for i in range(7):
        put(img, 12 + i, 20 + i, GOLD if i < 4 else AMBER)
        put(img, 19 - i, 20 + i, GOLD if i < 4 else AMBER)
    d.rectangle((14, 22, 17, 25), fill=STEEL_D)
    d.rectangle((15, 23, 16, 24), fill=MINT_H)
    # Coral ripcord D-ring handle on right side of pack
    put(img, 22, 22, GOLD)
    put(img, 23, 22, CORAL)
    put(img, 23, 23, CORAL)
    put(img, 22, 23, CORAL_M)

    img = add_outline(img, OUTLINE)
    d = ImageDraw.Draw(img)

    # 3. Crisp high-contrast parachute shroud lines drawn cleanly from scalloped tips to pack shoulders
    for x0, y0, x1, y1, col in (
        (5, 13, 11, 19, SAND_M),
        (10, 13, 13, 19, STEEL_H),
        (21, 13, 18, 19, STEEL_H),
        (26, 13, 20, 19, SAND_D),
    ):
        d.line([(x0, y0), (x1, y1)], fill=col)
    return img


def paint_star_flare() -> Image.Image:
    """17. Star Signal Flare: handheld diagonal signal launcher firing a radiant 8-point OrbitalArsenal star."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    coral_ramp = (CORAL_H, CORAL, CORAL_M, CORAL_D)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    # Handheld signal flare tube (bottom-left u=-13.5 .. mid u=+2.8)
    for y in range(6, 31):
        for x in range(1, 25):
            u, v = diag_uv(x, y, 14.5, 17.5)
            if -13.0 <= u <= 3.2:
                hw = 3.1 if -2.0 <= u <= 3.2 else 2.6
                if abs(v) <= hw:
                    if 1.4 <= u <= 3.2:
                        # Flared brass muzzle collar
                        put(img, x, y, shade_ramp(v, hw, gold_ramp))
                    elif -8.2 <= u <= -6.8:
                        put(img, x, y, shade_ramp(v, hw, gold_ramp))
                    elif u < -8.2:
                        # Knurled graphite grip + lanyard pommel
                        rib = int(round(u)) % 2 == 0
                        put(img, x, y, STEEL_D if (rib and abs(v) < 1.8) else shade_ramp(v, hw, steel_ramp))
                    else:
                        # High-visibility coral-red flare casing with hazard stripe
                        put(img, x, y, shade_ramp(v, hw, coral_ramp))

    img = add_outline(img, OUTLINE)

    # Dazzling sculpted 8-point OrbitalArsenal star burst erupting at (22, 9)!
    d = ImageDraw.Draw(img)
    sx, sy = 22, 9
    # Sculpted diamond star polygon with dark rim so it pops cleanly
    star_poly = [
        (sx, sy - 7), (sx + 2, sy - 2),
        (sx + 7, sy), (sx + 2, sy + 2),
        (sx, sy + 7), (sx - 2, sy + 2),
        (sx - 7, sy), (sx - 2, sy - 2),
    ]
    d.polygon(star_poly, fill=GOLD, outline=AMBER)
    # Diagonal cyan secondary star rays
    for dxy in (3, 4):
        for dx, dy in ((-dxy, -dxy), (dxy, -dxy), (-dxy, dxy), (dxy, dxy)):
            put(img, sx + dx, sy + dy, CYAN_H if dxy == 3 else CYAN)
    # Radiant white-hot inner diamond core
    inner_poly = [
        (sx, sy - 4), (sx + 1, sy - 1),
        (sx + 4, sy), (sx + 1, sy + 1),
        (sx, sy + 4), (sx - 1, sy + 1),
        (sx - 4, sy), (sx - 1, sy - 1),
    ]
    d.polygon(inner_poly, fill=GOLD_H)
    for dx, dy in ((0, 0), (-1, 0), (1, 0), (0, -1), (0, 1), (0, -2), (2, 0)):
        put(img, sx + dx, sy + dy, WHITE)

    # Signal trail sparks linking muzzle to star
    for px, py, col in ((17, 14, WHITE), (18, 13, GOLD_H), (19, 12, GOLD),
                        (14, 6, MINT_H), (27, 16, MINT), (28, 3, GOLD_H)):
        put(img, px, py, col)
    return img


def paint_cargo_beacon() -> Image.Image:
    """18. Orbital Cargo Drop Beacon: tripod transponder pod projecting a vertical cyan uplink beam & rings."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = 15.5
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    # Splayed left, right, and front tripod landing struts (y=21..29)
    d.line([(11, 22), (5, 28)], fill=STEEL_L, width=2)
    d.line([(20, 22), (26, 28)], fill=STEEL_M, width=2)
    d.rectangle((4, 28, 7, 29), fill=GOLD)
    d.rectangle((24, 28, 27, 29), fill=AMBER)
    # Center front foot
    d.rectangle((14, 24, 17, 29), fill=STEEL_M)
    d.rectangle((14, 28, 17, 29), fill=GOLD)

    # Octagonal armored transponder body (x=9..22, y=16..24)
    for y in range(16, 25):
        hw = 6.6 if 17 <= y <= 23 else 5.4
        for x in range(9, 23):
            dx = x - cx
            if abs(dx) <= hw:
                if y in (17, 23):
                    put(img, x, y, shade_ramp(dx, hw, gold_ramp))
                else:
                    put(img, x, y, shade_ramp(dx, hw, steel_ramp))
    # Front status LEDs on transponder chest
    put(img, 12, 20, MINT_H)
    put(img, 13, 20, MINT)
    put(img, 15, 20, CYAN_H)
    put(img, 16, 20, CYAN)
    put(img, 19, 20, GOLD)

    # Upward-facing parabolic emitter dish bowl (x=8..23, y=12..16)
    for y in range(12, 16):
        hw = 7.6 - (y - 12) * 0.75
        for x in range(8, 24):
            dx = x - cx
            if abs(dx) <= hw:
                if y <= 13 and abs(dx) <= hw - 1.4:
                    put(img, x, y, WHITE if abs(dx) <= 1.8 else (CYAN_H if abs(dx) <= 3.8 else CYAN))
                else:
                    put(img, x, y, shade_ramp(dx, hw, steel_ramp))

    img = add_outline(img, OUTLINE)

    # Skyward orbital uplink plasma beam + sleek curved transponder wave arcs (y=1..12)
    # Back halves of orbital signal wave rings
    for rx0, rx1, ry_back, col in ((11, 20, 4, CYAN_M), (9, 22, 8, CYAN_M)):
        for x in range(rx0, rx1 + 1):
            put(img, x, ry_back, col)
    # Core vertical plasma beam
    for y in range(2, 13):
        put(img, 15, y, WHITE)
        put(img, 16, y, CYAN_H if y > 4 else WHITE)
        if y >= 9:
            put(img, 14, y, CYAN)
            put(img, 17, y, CYAN)
    # Front halves of curved orbital wave rings wrapping in front of beam + gold transponder glints
    for pts, col in (
        ([(10, 5), (11, 6), (12, 6), (13, 6), (18, 6), (19, 6), (20, 6), (21, 5)], CYAN_H),
        ([(8, 9), (9, 10), (10, 10), (11, 10), (12, 10), (19, 10), (20, 10), (21, 10), (22, 10), (23, 9)], CYAN),
    ):
        for px, py in pts:
            put(img, px, py, col)
    put(img, 15, 6, WHITE)
    put(img, 16, 6, WHITE)
    put(img, 7, 5, GOLD)
    put(img, 24, 5, GOLD)
    put(img, 15, 1, GOLD_H)
    put(img, 16, 1, WHITE)
    return img


def paint_astro_scanner() -> Image.Image:
    """19. Deep-space Orbital Astro-Scanner: twin cyan sensor prongs, sonar wave arcs & glowing radar compass dial."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = 15.5
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    sand_ramp = (WHITE, SAND_L, SAND_M, SAND_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    # Twin forked orbital sensor prongs rising from top shoulders (x=8..11 and x=20..23, y=5..11)
    for side, px0, px1 in ((-1, 8, 10), (1, 21, 23)):
        for y in range(6, 12):
            for x in range(px0, px1 + 1):
                col = STEEL_H if (x == px0 and side < 0) else (STEEL_L if x < px1 else STEEL_D)
                put(img, x, y, col)
        # Glowing cyan subspace dish tips at top of prongs (y=5..7)
        tip_x = 9 if side < 0 else 22
        put(img, tip_x, 5, WHITE)
        put(img, tip_x, 6, CYAN_H)
        put(img, tip_x - side, 6, CYAN)
        put(img, tip_x, 10, GOLD)

    # Main scanner head casing (x=6..25, y=10..23)
    for y in range(10, 24):
        hw = 8.4 if y in (10, 23) else 9.4
        for x in range(6, 26):
            dx = x - cx
            if abs(dx) <= hw:
                if y == 11 or y == 22:
                    put(img, x, y, shade_ramp(dx, hw, gold_ramp))
                elif abs(dx) >= hw - 1.5:
                    put(img, x, y, shade_ramp(dx, hw, steel_ramp))
                else:
                    put(img, x, y, shade_ramp(dx, hw, sand_ramp))

    # Ergonomic tapered bottom grip handle (x=11..20, y=24..29)
    for y in range(24, 30):
        hw = 4.6 - (y - 24) * 0.22
        for x in range(11, 21):
            dx = x - cx
            if abs(dx) <= hw:
                col = shade_ramp(dx, hw, gold_ramp if y == 29 else steel_ramp)
                put(img, x, y, col)
    # Grip telemetry LEDs
    put(img, 13, 25, MINT)
    put(img, 15, 25, CYAN)
    put(img, 16, 25, CYAN)
    put(img, 18, 25, GOLD)

    # Circular recessed glowing orbital radar-compass dial centered at (15.5, 16.5), radius 5.3
    for y in range(11, 22):
        for x in range(10, 22):
            r = math.hypot(x - 15.5, y - 16.5)
            if r <= 5.4:
                if r >= 4.4:
                    put(img, x, y, STEEL_D if y > 16 else OUTLINE)
                elif r >= 3.7:
                    put(img, x, y, (22, 66, 72, 255))
                else:
                    put(img, x, y, (14, 38, 44, 255))
    # Subtle radar range ring + crosshair ticks
    for px, py in ((15, 13), (16, 13), (15, 20), (16, 20), (12, 16), (12, 17), (19, 16), (19, 17)):
        put(img, px, py, MINT_D)
    # Glowing golden compass bearing needle pointing toward upper-right star blip!
    for px, py, col in ((14, 18, AMBER), (15, 17, GOLD), (16, 16, GOLD_H), (17, 15, WHITE), (18, 14, GOLD_H)):
        put(img, px, py, col)
    # Target star anomaly blip in upper-right quadrant + mint ping in lower-left
    put(img, 18, 13, CYAN_H)
    put(img, 13, 15, MINT)

    img = add_outline(img, OUTLINE)

    # Emissive cyan/mint sonar scan wave arcs pulsing between the twin top prongs!
    for px, py, col in (
        (13, 6, CYAN), (14, 5, CYAN_H), (15, 5, WHITE), (16, 5, WHITE), (17, 5, CYAN_H), (18, 6, CYAN),
        (11, 3, MINT), (12, 2, MINT_H), (13, 2, CYAN_H), (14, 2, WHITE), (15, 2, WHITE),
        (16, 2, WHITE), (17, 2, WHITE), (18, 2, CYAN_H), (19, 2, MINT_H), (20, 3, MINT),
    ):
        put(img, px, py, col)
    return img


def paint_space_nectar() -> Image.Image:
    """20. Cosmic Nectar of Eden-9: luminous golden-pink celestial flask with filigree collar & cherry blossom glow."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    cx = 15.5
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    # Golden ornamental stopper & wax seal (y=3..7)
    for y in range(3, 8):
        hw = 1.6 if y == 3 else (2.4 if y <= 5 else 1.8)
        for x in range(12, 20):
            dx = x - cx
            if abs(dx) <= hw:
                put(img, x, y, shade_ramp(dx, hw, gold_ramp))

    # Tapered glass ampoule neck + gold filigree collar (y=8..12)
    for y in range(8, 13):
        hw = 2.8 if y == 8 else (2.4 if y <= 10 else 3.4)
        for x in range(11, 21):
            dx = x - cx
            if abs(dx) <= hw:
                if y in (8, 11):
                    put(img, x, y, shade_ramp(dx, hw, gold_ramp))
                else:
                    put(img, x, y, WHITE if dx < -0.6 else (CYAN_H if dx < 0.8 else STEEL_H))

    # Rounded luminous celestial elixir flask body (y=12..28, center at 15.5, 20.5)
    for y in range(12, 29):
        dy = (y - 20.5) / 8.2
        if abs(dy) > 1.0:
            continue
        hw = 8.4 * math.sqrt(max(0.0, 1.0 - dy * dy))
        if y >= 27:
            hw = min(hw, 5.4)
        for x in range(6, 26):
            dx = x - cx
            if abs(dx) <= hw:
                # Outer translucent glass rim
                if abs(dx) >= hw - 1.15 or y == 28:
                    if y in (27, 28):
                        put(img, x, y, shade_ramp(dx, hw, gold_ramp))
                    else:
                        put(img, x, y, WHITE if dx < -2.0 else (SAND_L if dx < 2.0 else STEEL_H))
                elif y <= 14:
                    # Air gap at top of flask with subtle shimmer
                    put(img, x, y, PINK_H if dx < 0 else (218, 228, 240, 255))
                else:
                    # Luminous swirling golden-pink celestial honey-nectar!
                    swirl = math.sin((dx + 1.5) * 0.45 + (y - 16) * 0.55)
                    if y >= 23 or swirl < -0.25:
                        col = GOLD_H if dx < -2.5 else (GOLD if dx < 1.8 else AMBER)
                    elif swirl > 0.35:
                        col = PINK_H if dx < -1.0 else (PINK if dx < 2.5 else PINK_M)
                    else:
                        col = WHITE if (dx < -3.0 and y < 21) else (PINK_H if dx < 0.5 else GOLD)
                    put(img, x, y, col)

    # Golden ornamental shoulder wings flanking the neck (y=11..14)
    for sx in (-1, 1):
        for dx, dy, col in ((4, 12, GOLD), (5, 11, GOLD_H if sx < 0 else GOLD), (5, 12, AMBER), (6, 12, GOLD)):
            put(img, int(round(cx + sx * dx)), dy, col)

    # Delicate embossed sakura cherry-blossom emblem at center of flask (15..16, 19..21)
    for px, py, col in (
        (15, 18, PINK_H), (16, 18, PINK),
        (13, 20, PINK_H), (14, 19, PINK), (17, 19, PINK_M), (18, 20, PINK_M),
        (14, 21, PINK), (17, 21, PINK_D),
        (15, 20, GOLD_H), (16, 20, WHITE),
    ):
        put(img, px, py, col)
    # Crisp vertical glass highlight glint on sunlit left curve
    for py in (16, 17, 18, 21):
        put(img, 10, py, WHITE)

    img = add_outline(img, OUTLINE)

    # Floating cosmic Eden cherry-pollen & starlight sparkles
    put_spark(img, 7, 9, WHITE, PINK)
    put_spark(img, 24, 10, GOLD_H, GOLD)
    put(img, 25, 16, MINT_H)
    put(img, 6, 15, PINK_H)
    put(img, 15, 2, WHITE)
    return img


def paint_gravity_grapple() -> Image.Image:
    """21. Magnetic Gravity Grapple Launcher: armored cyan-reel pistol launching a 3-prong claw on a cyan tether."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    sand_ramp = (WHITE, SAND_L, SAND_M, SAND_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    cyan_ramp = (WHITE, CYAN_H, CYAN, CYAN_M)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.0, 16.0)

            # Ergonomic pistol grip extending down-right from rear chassis (u: -11..-6, v: +1.8..+7.6)
            if -11.5 <= u <= -6.2 and 1.8 <= v <= 7.8:
                col = shade_ramp(u + 8.8, 2.8, gold_ramp if v > 6.4 else steel_ramp)
                put(img, x, y, col)
                continue

            # Main armored launcher barrel & receiver (u: -11.5..+2.8, |v| <= 3.1)
            if -11.5 <= u <= 2.8 and abs(v) <= 3.1:
                if 1.0 <= u <= 2.8:
                    put(img, x, y, shade_ramp(v, 3.1, gold_ramp))
                elif -5.6 <= u <= -1.2 and abs(v) <= 2.2:
                    # Glowing cyan magnetic cable reel drum recessed in mid-chassis!
                    col = shade_ramp(v, 2.2, cyan_ramp)
                    if int(round(u)) % 2 == 0 and abs(v) < 1.5:
                        col = WHITE if v < 0 else CYAN_H
                    put(img, x, y, col)
                elif -10.0 <= u <= -7.2 and -2.6 <= v <= -1.4:
                    # Mint charge telemetry LED strip along upper spine
                    put(img, x, y, MINT_H if u > -8.6 else MINT)
                else:
                    put(img, x, y, shade_ramp(v, 3.1, sand_ramp if v < -0.4 else steel_ramp))
                continue

            # Flared magnetic emitter shroud (u: +2.8..+5.0)
            if 2.8 < u <= 5.0 and abs(v) <= 3.8:
                if abs(v) <= 1.6:
                    put(img, x, y, WHITE if u > 4.0 else CYAN_H)
                else:
                    put(img, x, y, shade_ramp(v, 3.8, steel_ramp))
                continue

            # Launched 3-pronged gold-and-steel magnetic grappling claw ahead of muzzle! (u: +8.2..+14.8)
            # Center spear head
            if 8.2 <= u <= 14.8:
                hw = 1.9 * (1.0 - (u - 8.2) / 7.2)
                if abs(v) <= max(0.55, hw):
                    put(img, x, y, shade_ramp(v, max(0.7, hw), gold_ramp if u > 11.2 else steel_ramp))
                    continue
            # Two sweeping outward magnetic anchor hooks (v = +- (2.2..6.2))
            if 6.8 <= u <= 12.2:
                hook_v = 2.0 + math.sin((u - 6.8) / 5.4 * math.pi) * 3.8
                if abs(abs(v) - hook_v) <= 1.15 and abs(v) >= 2.0:
                    col = GOLD_H if (u < 8.4 and v < 0) else (GOLD if u < 9.0 else (STEEL_H if v < 0 else STEEL_M))
                    put(img, x, y, col)
                    continue

    img = add_outline(img, OUTLINE)

    # Blazing cyan-white tractor tether beam linking launcher muzzle (u=+4.5) to launched claw (u=+8.5)!
    for y in range(4, 22):
        for x in range(10, 28):
            u, v = diag_uv(x, y, 15.0, 16.0)
            if 4.4 <= u <= 8.8 and abs(v) <= 1.15:
                put(img, x, y, WHITE if abs(v) <= 0.45 else CYAN_H)
            elif 4.6 <= u <= 8.4 and abs(v) <= 1.9 and img.getpixel((x, y))[3] == 0:
                if (x + y) % 2 == 0:
                    put(img, x, y, CYAN)
    put_spark(img, 26, 5, WHITE, CYAN_H)
    return img


def paint_evac_beacon() -> Image.Image:
    """22. Lunar Evacuation Transponder Beacon: armored gold-and-graphite lantern pod with cyan core & SOS waves."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    cx = 15.5
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    cyan_ramp = (WHITE, CYAN_H, CYAN, CYAN_M)

    # Compact folded lunar landing legs + golden foot pads at bottom (y=25..29)
    d.rectangle((7, 26, 10, 29), fill=STEEL_M)
    d.rectangle((21, 26, 24, 29), fill=STEEL_D)
    d.rectangle((6, 28, 10, 29), fill=GOLD)
    d.rectangle((21, 28, 25, 29), fill=AMBER)
    d.rectangle((14, 26, 17, 29), fill=STEEL_L)
    d.rectangle((14, 28, 17, 29), fill=GOLD_H)

    # Armored octagonal beacon base collar & top crown cap (y=10..13 and y=23..26)
    for y in (10, 11, 12, 23, 24, 25, 26):
        hw = 5.4 if y in (10, 26) else (6.6 if y in (11, 25) else 7.2)
        for x in range(8, 24):
            dx = x - cx
            if abs(dx) <= hw:
                ramp = gold_ramp if y in (11, 24) else steel_ramp
                put(img, x, y, shade_ramp(dx, hw, ramp))

    # Glowing cyan-white orbital extraction core crystal behind protective gold cage pillars (y=13..22)
    for y in range(13, 23):
        for x in range(9, 23):
            dx = x - cx
            if abs(dx) <= 6.2:
                # Outer left/right armored gold cage ribs
                if abs(dx) >= 4.7:
                    put(img, x, y, shade_ramp(dx, 6.2, gold_ramp))
                # Central vertical translucent dark glass frame divider at y=17..18
                elif y in (17, 18) and abs(dx) > 2.8:
                    put(img, x, y, STEEL_D if dx > 0 else STEEL_L)
                else:
                    # Radiant pulsing cyan-white extraction crystal core
                    r = math.hypot(dx * 0.9, (y - 17.5) * 0.85)
                    if r <= 1.8:
                        put(img, x, y, WHITE)
                    elif r <= 3.1:
                        put(img, x, y, CYAN_H if dx < 0.8 else CYAN)
                    else:
                        put(img, x, y, CYAN if dx < 1.2 else CYAN_M)

    # Coral-red emergency SOS status strip across upper collar (y=12) + mint READY dot at base
    for x in (13, 14, 17, 18):
        put(img, x, 12, CORAL if x < 16 else CORAL_M)
    put(img, 15, 12, WHITE)
    put(img, 16, 12, CORAL_H)
    put(img, 15, 24, MINT_H)
    put(img, 16, 24, MINT)

    # Compact top orbital uplink dish + gold carrying arch + antenna mast (y=5..9)
    for x in range(12, 20):
        put(img, x, 9, shade_ramp(x - cx, 4.0, steel_ramp))
    for y in (5, 6, 7, 8):
        put(img, 15, y, GOLD_H if y < 7 else STEEL_H)
        put(img, 16, y, GOLD if y < 7 else STEEL_M)
    put(img, 15, 4, WHITE)
    put(img, 16, 4, CYAN_H)

    img = add_outline(img, OUTLINE)

    # Ascending glowing gold-and-cyan evacuation chevron signal waves above the mast!
    for px, py, col in (
        (12, 6, CYAN), (13, 5, CYAN_H), (18, 5, CYAN_H), (19, 6, CYAN),
        (10, 4, GOLD), (11, 3, GOLD_H), (12, 2, WHITE), (19, 2, WHITE), (20, 3, GOLD_H), (21, 4, GOLD),
        (14, 2, CYAN_H), (15, 1, WHITE), (16, 1, WHITE), (17, 2, CYAN_H),
    ):
        put(img, px, py, col)
    return img


def paint_missile_cruise() -> Image.Image:
    """23. Winged low-altitude cruise missile Kalibr: sleek ceramic/slate hull, swept wings, underslung jet intake, red-gold nose."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    ceramic_ramp = (WHITE, SAND_L, SAND_M, STEEL_L)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    coral_ramp = (CORAL_H, CORAL, CORAL_M, CORAL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)

            # Iconic wide swept-back mid-body cruise wings (|v| = 2.6..11.2)
            av = abs(v)
            if 2.6 < av <= 11.2:
                u_lead = 3.8 - (av - 2.6) * 0.60
                u_trail = 0.0 - (av - 2.6) * 0.44
                if u_trail <= u <= u_lead:
                    if av >= 9.6:
                        col = GOLD_H if v < 0 else AMBER
                    elif (u_lead - u) <= 1.05:
                        col = WHITE if v < 0 else STEEL_H
                    else:
                        col = STEEL_L if v < 0 else STEEL_M
                    put(img, x, y, col)
                    continue

            # Compact swept rear tail stabilizers (u = -11.2..-7.4, |v| = 2.4..6.2)
            if 2.4 < av <= 6.2:
                tu_lead = -7.2 - (av - 2.4) * 0.48
                tu_trail = -10.8 - (av - 2.4) * 0.18
                if tu_trail <= u <= tu_lead:
                    col = GOLD if av > 4.9 else (STEEL_L if v < 0 else STEEL_D)
                    put(img, x, y, col)
                    continue

            # Underslung turbojet air-intake scoop protruding beneath belly (v = +2.4..+5.7, u = -7.6..-1.6)
            if -7.6 <= u <= -1.6 and 2.4 <= v <= 5.6:
                if -2.6 <= u <= -1.6:
                    # Bright metallic air-intake lip + dark jet throat
                    put(img, x, y, STEEL_H if v < 3.4 or v > 4.9 else VOID_0)
                elif -7.6 <= u <= -6.4:
                    put(img, x, y, GOLD if v < 4.2 else AMBER)
                else:
                    put(img, x, y, shade_ramp(v - 4.0, 1.8, steel_ramp))
                continue

            # Rear turbojet exhaust nozzle (u = -12.0..-10.2)
            if -12.0 <= u < -10.2 and av <= 2.2:
                put(img, x, y, shade_ramp(v, 2.2, steel_ramp))
                continue

            # Sleek cylindrical ceramic-and-slate fuselage (u = -10.2..+7.6, |v| <= 2.75)
            if -10.2 <= u <= 7.6 and av <= 2.75:
                if 6.2 <= u <= 7.6:
                    put(img, x, y, shade_ramp(v, 2.75, gold_ramp))
                elif -4.8 <= u <= -3.5:
                    put(img, x, y, shade_ramp(v, 2.75, coral_ramp))
                elif v > 0.7:
                    # Darker tactical slate underside
                    put(img, x, y, shade_ramp(v, 2.75, steel_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 2.75, ceramic_ramp))
                continue

            # Pointed red-gold terrain-following radome nosecone (u = +7.6..+14.6)
            if 7.6 < u <= 14.6:
                t = (u - 7.6) / 7.0
                hw = 2.75 * (1.0 - t * 0.88)
                if av <= max(0.55, hw):
                    if u >= 12.6:
                        put(img, x, y, GOLD_H if v < 0 else GOLD)
                    elif 9.2 <= u <= 10.8 and -1.2 <= v <= 0.4:
                        # Optical terrain-matching sensor lens
                        put(img, x, y, CYAN_H if v < -0.3 else CYAN)
                    else:
                        put(img, x, y, shade_ramp(v, max(0.75, hw), coral_ramp))

    img = add_outline(img, OUTLINE)

    # Crisp hot turbojet exhaust plume behind tail
    for y in range(21, 31):
        for x in range(1, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.2 <= u <= -12.0:
                t = (-12.0 - u) / 4.2
                hw = 1.9 * (1.0 - t * 0.75)
                if abs(v) <= hw:
                    if t < 0.35 and abs(v) < 0.85:
                        put(img, x, y, WHITE)
                    elif t < 0.65:
                        put(img, x, y, CYAN_H if abs(v) < 0.9 else GOLD)
                    else:
                        put(img, x, y, AMBER)
    return img


def paint_missile_bunker_buster() -> Image.Image:
    """24. Deep Penetrator Proboinik: heavy dark tungsten-obsidian shaft, reinforced chisel tip & gold stabilizer fins."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    tungsten_ramp = (STEEL_L, STEEL_M, STEEL_D, VOID_0)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)
            av = abs(v)

            # Heavy recessed tungsten nozzle bell (u = -11.8..-9.8)
            if -11.8 <= u < -9.8:
                hw = 2.6 + (-9.8 - u) * 0.35
                if av <= hw:
                    put(img, x, y, shade_ramp(v, hw, tungsten_ramp))
                continue

            # Compact heavy gold-armored stabilizer tail fins (u = -11.0..-5.0, |v| = 3.5..7.5)
            if -11.0 <= u <= -5.0:
                fin_hw = 3.5 + (-5.0 - u) * 0.68
                if 3.5 < av <= min(7.5, fin_hw):
                    if av >= 5.2 or (-11.0 <= u <= -9.2):
                        col = GOLD_H if (v < 0 and av < 6.5) else (GOLD if v < 0 else AMBER)
                    else:
                        col = STEEL_L if v < 0 else STEEL_D
                    put(img, x, y, col)
                    continue

            # Thick armored tungsten-obsidian penetrator barrel (u = -9.8..+5.4, |v| <= 3.75)
            if -9.8 <= u <= 5.4 and av <= 3.75:
                if (-5.4 <= u <= -3.8) or (3.4 <= u <= 5.4):
                    # Twin thick reinforced golden structural collars
                    put(img, x, y, shade_ramp(v, 3.75, gold_ramp))
                elif -1.4 <= u <= 1.2 and av <= 1.8 and (int(round(u)) % 2 == 0):
                    # Bolted industrial tungsten spine plates
                    put(img, x, y, STEEL_H if v < 0 else STEEL_M)
                else:
                    col = shade_ramp(v, 3.75, tungsten_ramp)
                    # Crisp brushed metallic specular ridge along sunlit upper edge
                    if -2.4 <= v <= -1.5:
                        col = STEEL_H
                    put(img, x, y, col)
                continue

            # Heavy faceted tungsten CHISEL / WEDGE armor-piercing penetrator nosecone (u = +5.4..+14.8)
            if 5.4 < u <= 14.8:
                t = (u - 5.4) / 9.4
                # Thick stepped armor shoulder tapering to razor chisel wedge
                hw = 4.05 * (1.0 - (t ** 1.15) * 0.86)
                if av <= max(0.65, hw):
                    if 5.4 < u <= 6.8:
                        # Superheated molten-amber armor-piercing collar
                        put(img, x, y, GOLD_H if v < -0.8 else (AMBER if v < 1.2 else CORAL_M))
                    elif av <= 0.72:
                        # Razor central chisel bevel edge
                        put(img, x, y, WHITE if u > 11.2 else STEEL_H)
                    elif v < 0:
                        put(img, x, y, STEEL_L if u > 9.5 else STEEL_M)
                    else:
                        put(img, x, y, STEEL_D if u > 9.5 else VOID_0)

    img = add_outline(img, OUTLINE)

    # Compact high-pressure penetrator booster flame
    for y in range(21, 31):
        for x in range(1, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.0 <= u <= -11.8:
                t = (-11.8 - u) / 4.2
                hw = 2.6 * (1.0 - t * 0.72)
                if abs(v) <= hw:
                    put(img, x, y, WHITE if (t < 0.32 and abs(v) < 1.0) else (GOLD if t < 0.65 else AMBER))
    put(img, 26, 5, GOLD_H)
    return img


def paint_missile_cluster() -> Image.Image:
    """25. Tactical MLRS Canister Rocket Uragan: olive/graphite tube, amber hazard rings, bomblet bay & grid tail fins."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    olive_ramp = (STEEL_H, OLIVE_L, OLIVE_M, OLIVE_D)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)
            av = abs(v)

            # Rear MLRS rocket motor nozzle (u = -12.0..-10.0)
            if -12.0 <= u < -10.0 and av <= 2.4:
                put(img, x, y, shade_ramp(v, 2.4, steel_ramp))
                continue

            # Iconic wrap-around lattice / GRID tail fins (u = -11.4..-5.6, |v| = 3.4..7.9)
            if -11.4 <= u <= -5.6 and 3.4 < av <= 7.9:
                is_frame = (av >= 6.6) or (u <= -10.0) or (u >= -6.8)
                is_rib = (abs(u + 8.5) <= 0.65) or (abs(av - 5.1) <= 0.65)
                if is_frame or is_rib:
                    if v < 0:
                        col = STEEL_H if is_frame else OLIVE_L
                    else:
                        col = STEEL_L if is_frame else STEEL_M
                    put(img, x, y, col)
                continue

            # Main military olive-drab & graphite MLRS canister body (u = -10.0..+8.4, |v| <= 3.65)
            if -10.0 <= u <= 8.4 and av <= 3.65:
                # Twin bold black/amber hazard warning bands around the submunition dispenser bay
                if (-1.6 <= u <= 0.2) or (6.4 <= u <= 8.2):
                    stripe = int(math.floor((u + v) / 1.8)) % 2 == 0
                    put(img, x, y, (GOLD_H if v < 0 else AMBER) if stripe else STEEL_D)
                elif 0.4 <= u <= 6.2 and av <= 2.45:
                    # Slotted MLRS canister bay revealing 3 packed amber-gold/coral submunition bomblets!
                    slot_u = (u - 0.6) % 2.0
                    if slot_u <= 1.35 and abs(v) >= 0.45:
                        put(img, x, y, GOLD_H if v < 0 else (CORAL if slot_u > 0.7 else AMBER))
                    else:
                        put(img, x, y, OUTLINE if av < 2.0 else STEEL_D)
                elif -6.6 <= u <= -5.2:
                    put(img, x, y, shade_ramp(v, 3.65, steel_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 3.65, olive_ramp))
                continue

            # Heavy blunt conical MLRS dispenser nosecap + brass fuze tip (u = +8.4..+14.2)
            if 8.4 < u <= 14.2:
                t = (u - 8.4) / 5.8
                hw = 3.65 * (1.0 - (t ** 1.35) * 0.76)
                if av <= max(0.85, hw):
                    if u >= 12.2:
                        put(img, x, y, shade_ramp(v, max(0.9, hw), gold_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, max(0.9, hw), steel_ramp))

    img = add_outline(img, OUTLINE)

    # Fiery rapid-burn MLRS salvo exhaust plume
    for y in range(21, 31):
        for x in range(1, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.4 <= u <= -12.0:
                t = (-12.0 - u) / 4.4
                hw = 2.6 * (1.0 - t * 0.74)
                if abs(v) <= hw:
                    put(img, x, y, WHITE if (t < 0.30 and abs(v) < 1.0) else (GOLD if t < 0.62 else CORAL))
    return img


def paint_missile_incendiary() -> Image.Image:
    """26. White-Phosphorus / Napalm Rocket Napalm: crimson-charcoal warhead, white-orange thermal bands & fiery nose."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    charcoal_ramp = (STEEL_M, STEEL_D, (28, 30, 36, 255), VOID_0)
    coral_ramp = (CORAL_H, CORAL, CORAL_M, CORAL_D)
    white_ramp = (WHITE, SAND_L, SAND_M, STEEL_L)
    fire_ramp = (WHITE, GOLD_H, AMBER, CORAL_M)

    for y in range(2, 30):
        for x in range(2, 30):
            u, v = diag_uv(x, y, 15.5, 15.5)
            av = abs(v)

            # Rear blackened thruster nozzle (u = -11.8..-9.8)
            if -11.8 <= u < -9.8 and av <= 2.4:
                put(img, x, y, shade_ramp(v, 2.4, charcoal_ramp))
                continue

            # Swept charcoal & crimson-tipped delta tail fins (u = -10.8..-4.0)
            if -10.8 <= u <= -4.0:
                fin_hw = 3.5 + (-4.0 - u) * 0.65
                if 3.4 < av <= min(7.8, fin_hw):
                    if (-10.8 <= u <= -8.6) and av > 4.8:
                        col = CORAL if v < 0 else CORAL_M
                    elif abs(av - fin_hw) <= 1.1:
                        col = STEEL_L if v < 0 else STEEL_M
                    else:
                        col = STEEL_M if v < 0 else STEEL_D
                    put(img, x, y, col)
                    continue

            # Lower charred charcoal booster (u = -9.8..-1.6, |v| <= 3.55)
            if -9.8 <= u < -1.6 and av <= 3.55:
                if -5.2 <= u <= -3.8:
                    put(img, x, y, shade_ramp(v, 3.55, coral_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 3.55, charcoal_ramp))
                continue

            # Swollen crimson-coral napalm / white-phosphorus warhead canister (u = -1.6..+7.6, |v| <= 3.95)
            if -1.6 <= u <= 7.6 and av <= 3.95:
                if (-1.4 <= u <= 0.2) or (5.8 <= u <= 7.3):
                    # Crisp bright white-phosphorus chemical warning bands!
                    put(img, x, y, shade_ramp(v, 3.95, white_ramp))
                elif 2.0 <= u <= 4.0:
                    # Incandescent fiery orange-white thermal vent band
                    if av <= 2.6:
                        put(img, x, y, shade_ramp(v, 2.6, fire_ramp))
                    else:
                        put(img, x, y, shade_ramp(v, 3.95, charcoal_ramp))
                else:
                    put(img, x, y, shade_ramp(v, 3.95, coral_ramp))
                continue

            # Blazing vented thermal nosecone (u = +7.6..+14.4)
            if 7.6 < u <= 14.4:
                t = (u - 7.6) / 6.8
                hw = 3.95 * (1.0 - t * 0.86)
                if av <= max(0.65, hw):
                    if u >= 11.4:
                        put(img, x, y, WHITE if u >= 12.8 else GOLD_H)
                    elif abs(v) <= 1.25:
                        put(img, x, y, GOLD_H if v < 0 else AMBER)
                    else:
                        put(img, x, y, shade_ramp(v, max(0.85, hw), coral_ramp))

    img = add_outline(img, OUTLINE)

    # Intense white-hot incendiary exhaust + drifting white-phosphorus embers!
    for y in range(20, 31):
        for x in range(1, 12):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.6 <= u <= -11.8:
                t = (-11.8 - u) / 4.8
                hw = 3.0 * (1.0 - t * 0.70)
                if abs(v) <= hw:
                    put(img, x, y, WHITE if (t < 0.35 and abs(v) < 1.2) else (GOLD_H if t < 0.62 else CORAL))
    put_spark(img, 25, 6, WHITE, GOLD_H)
    put(img, 18, 4, WHITE)
    put(img, 27, 13, CORAL)
    put(img, 13, 8, GOLD_H)
    return img


def paint_missile_tsar() -> Image.Image:
    """27. AN602 Tsar Bomba Megaton Carrier: massive bulky charcoal/white-ringed ovoid hull, gold radiation bands & broad tail shroud."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    charcoal_ramp = (STEEL_L, STEEL_M, STEEL_D, VOID_0)
    white_ramp = (WHITE, SAND_L, SAND_M, STEEL_L)
    gold_ramp = (GOLD_H, GOLD, AMBER, GOLD_D)
    steel_ramp = (STEEL_H, STEEL_L, STEEL_M, STEEL_D)

    for y in range(1, 31):
        for x in range(1, 31):
            u, v = diag_uv(x, y, 15.5, 15.5)
            av = abs(v)

            # Triple golden barometric/radar sensor probes protruding from blunt megaton nose!
            if 12.0 <= u <= 14.8 and av <= 0.85:
                put(img, x, y, GOLD_H if u > 13.4 else GOLD)
                continue
            if 11.0 <= u <= 13.4 and 1.8 <= av <= 2.9:
                put(img, x, y, GOLD if v < 0 else AMBER)
                continue

            # Iconic massive bulky ovoid / teardrop AN602 Tsar casing (u = -5.4..+12.4, swelling to hw = 6.2!)
            if -5.4 <= u <= 12.4:
                if u < 0.0:
                    # Heavy rear taper into tail cone
                    t = (-u) / 5.4
                    hw = 6.15 - t * 2.15
                elif u <= 6.2:
                    # Massive full-girth megaton thermonuclear core
                    hw = 6.2
                else:
                    # Broad rounded blunt strategic nose dome
                    du = (u - 6.2) / 6.2
                    hw = 6.2 * math.sqrt(max(0.0, 1.0 - du * du))
                if av <= hw:
                    if (-3.2 <= u <= -1.4) or (5.2 <= u <= 6.8):
                        # Iconic crisp white-ceramic strategic identification rings!
                        put(img, x, y, shade_ramp(v, max(1.0, hw), white_ramp))
                    elif 0.8 <= u <= 3.6:
                        # Golden radiation warning belt + black/gold megaton hazard band!
                        if 1.4 <= u <= 3.0 and abs(v) <= 4.4:
                            stripe = int(math.floor((u + v) / 1.7)) % 2 == 0
                            put(img, x, y, (GOLD_H if v < 0 else GOLD) if stripe else VOID_0)
                        else:
                            put(img, x, y, shade_ramp(v, max(1.0, hw), gold_ramp))
                    elif u >= 10.6 and av <= 2.4:
                        # Golden nose impact cap
                        put(img, x, y, shade_ramp(v, 2.4, gold_ramp))
                    else:
                        col = shade_ramp(v, max(1.0, hw), charcoal_ramp)
                        # Clean riveted metallic gleam along sunlit curve
                        if -4.2 <= v <= -3.2 and (-0.8 <= u <= 4.8):
                            col = STEEL_H
                        put(img, x, y, col)
                continue

            # Iconic BROAD cylindrical drum TAIL SHROUD + internal stabilizer fins (u = -12.0..-5.4)
            if -12.0 <= u < -5.4:
                # Inner tapered tail boom
                boom_hw = 4.0 - (-5.4 - u) * 0.25
                if av <= boom_hw:
                    put(img, x, y, shade_ramp(v, boom_hw, charcoal_ramp))
                elif -11.8 <= u <= -7.2 and av <= 7.6:
                    # Broad outer ring shroud walls (|v| = 5.6..7.6) + rear gold rim (u = -11.8..-10.4)
                    if av >= 5.5:
                        if -11.8 <= u <= -10.3:
                            put(img, x, y, GOLD_H if v < 0 else AMBER)
                        else:
                            put(img, x, y, STEEL_H if v < 0 else (STEEL_M if av < 6.8 else STEEL_D))
                    elif -10.8 <= u <= -8.6:
                        # Internal radial stabilizer vane connecting boom to broad shroud
                        put(img, x, y, STEEL_L if v < 0 else STEEL_D)

    img = add_outline(img, OUTLINE)

    # Radiant megaton thruster glow behind the broad drum tail
    for y in range(21, 31):
        for x in range(1, 11):
            u, v = diag_uv(x, y, 15.5, 15.5)
            if -16.4 <= u <= -12.0:
                t = (-12.0 - u) / 4.4
                hw = 3.2 * (1.0 - t * 0.72)
                if abs(v) <= hw:
                    put(img, x, y, WHITE if (t < 0.30 and abs(v) < 1.2) else (GOLD_H if t < 0.62 else AMBER))
    return img


# ============================================================================
# SHARED 32x32 3D ATLAS & 20 BESPOKE VOLUMETRIC HANDHELD MODELS
# ============================================================================

ATLAS_TILES = {
    "steel": (0, 0),
    "dark": (1, 0),
    "ceramic": (2, 0),
    "olive": (3, 0),
    "gold": (0, 1),
    "hazard": (1, 1),
    "amber_glow": (2, 1),
    "coral": (3, 1),
    "cyan": (0, 2),
    "ice": (1, 2),
    "mint": (2, 2),
    "violet": (3, 2),
    "void": (0, 3),
    "radar_screen": (1, 3),
    "emp_coil": (2, 3),
    "thruster": (3, 3),
}


def build_atlas_3d(out_path: Path) -> None:
    """Build crisp 32x32 shared material atlas (16 8x8 tiles) for volumetric 3D rocket/equipment models."""
    atlas = Image.new("RGBA", (32, 32), (0, 0, 0, 255))

    def fill_ramp_tile(tx: int, ty: int, ramp: tuple, seam: bool = True):
        ox, oy = tx * 8, ty * 8
        cols = [ramp[0], ramp[0], ramp[1], ramp[1], ramp[2], ramp[2], ramp[3], ramp[3]]
        for y in range(8):
            for x in range(8):
                c = cols[x]
                if seam and y in (0, 7):
                    c = ramp[3] if y == 7 else ramp[1]
                atlas.putpixel((ox + x, oy + y), c)

    fill_ramp_tile(0, 0, (STEEL_H, STEEL_L, STEEL_M, STEEL_D))
    fill_ramp_tile(1, 0, (STEEL_M, STEEL_D, (24, 28, 34, 255), OUTLINE))
    fill_ramp_tile(2, 0, (WHITE, SAND_L, SAND_M, SAND_D))
    fill_ramp_tile(3, 0, (STEEL_H, OLIVE_L, OLIVE_M, OLIVE_D))
    fill_ramp_tile(0, 1, (GOLD_H, GOLD, AMBER, GOLD_D))

    # (1,1) Hazard diagonal black/gold stripes
    ox, oy = 8, 8
    for y in range(8):
        for x in range(8):
            s = ((x + y) // 2) % 2 == 0
            atlas.putpixel((ox + x, oy + y), GOLD if s else OUTLINE)

    # (2,1) Glowing thermobaric amber-coral fuel core
    fill_ramp_tile(2, 1, (GOLD_H, GOLD, AMBER, CORAL_M), seam=False)
    # (3,1) Coral warhead / ruby lens / launch button
    fill_ramp_tile(3, 1, (CORAL_H, CORAL, CORAL_M, CORAL_D), seam=False)
    atlas.putpixel((26, 10), WHITE)
    atlas.putpixel((27, 10), WHITE)

    # (0,2) Cyan plasma / optical lens
    fill_ramp_tile(0, 2, (WHITE, CYAN_H, CYAN, CYAN_M), seam=False)
    # (1,2) Faceted cryo ice
    fill_ramp_tile(1, 2, (WHITE, CYAN_H, CYAN, CYAN_D), seam=False)
    # (2,2) Tactical mint
    fill_ramp_tile(2, 2, (MINT_H, MINT, MINT_M, MINT_D), seam=False)
    # (3,2) Singularity violet
    fill_ramp_tile(3, 2, (VIOLET_H, VIOLET_L, VIOLET_M, VIOLET_D), seam=False)
    # (0,3) Event-horizon void
    fill_ramp_tile(0, 3, (VIOLET_D, VOID_0, VOID_0, OUTLINE), seam=False)

    # (1,3) Miniaturized 8x8 tactical radar trajectory screen!
    ox, oy = 8, 24
    for y in range(8):
        for x in range(8):
            col = (14, 34, 36, 255)
            if x in (0, 7) or y in (0, 7):
                col = OUTLINE
            elif (x, y) in ((1, 5), (2, 3), (3, 2), (4, 2), (5, 3)):
                col = GOLD_H if x in (3, 4) else GOLD
            elif (x, y) in ((5, 4), (6, 4), (5, 5)):
                col = CORAL if (x, y) != (5, 4) else WHITE
            elif (x, y) in ((1, 1), (2, 1)):
                col = MINT
            atlas.putpixel((ox + x, oy + y), col)

    # (2,3) EMP copper-cyan coil windings
    ox, oy = 16, 24
    for y in range(8):
        for x in range(8):
            if y in (1, 5):
                col = CYAN_H if x < 4 else CYAN
            elif y in (2, 6):
                col = GOLD_H if x < 3 else GOLD
            elif y in (3, 7):
                col = AMBER
            else:
                col = COBALT_D
            atlas.putpixel((ox + x, oy + y), col)

    # (3,3) Inner rocket combustion throat
    ox, oy = 24, 24
    for y in range(8):
        for x in range(8):
            r = math.hypot(x - 3.5, y - 3.5)
            col = WHITE if r < 1.6 else (GOLD if r < 2.8 else (AMBER if r < 3.8 else OUTLINE))
            atlas.putpixel((ox + x, oy + y), col)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    atlas.save(out_path, optimize=True)


def tile_uv(tile_name: str) -> list[float]:
    tx, ty = ATLAS_TILES[tile_name]
    # Inset by 0.20 UV units to prevent any bilinear/mipmap seam bleeding
    return [tx * 4.0 + 0.2, ty * 4.0 + 0.2, (tx + 1) * 4.0 - 0.2, (ty + 1) * 4.0 - 0.2]


def box_el(name: str, lo: list[float], hi: list[float], tile: str,
           face_overrides: dict | None = None, rot: dict | None = None, glow: int = 0) -> dict:
    # Omit JSON 'light_emission' so Iris + Photon/BSL/Solas deferred lmcoord & normals stay 100% clean.
    _ = glow
    overrides = face_overrides or {}
    faces = {}
    for side in ("north", "south", "east", "west", "up", "down"):
        t = overrides.get(side, tile)
        faces[side] = {"uv": tile_uv(t), "texture": "#atlas"}
    el = {"name": name, "from": lo, "to": hi, "faces": faces}
    if rot is not None:
        el["rotation"] = rot
    return el


def cyl_section(elements: list[dict], label: str, y0: float, y1: float, radius: float,
                tile: str, glow: int = 0, cap_up: str | None = None, cap_down: str | None = None) -> None:
    """Add an 8-sided octagonal cylindrical rocket segment centered at (8, y, 8) with 0.03 Y-inset (zero cap Z-fighting)."""
    r1 = round(radius, 2)
    r2 = round(radius * 0.74, 2)
    ov = {}
    if cap_up:
        ov["up"] = cap_up
    if cap_down:
        ov["down"] = cap_down
    eps = 0.03 if (y1 - y0) > 0.12 else 0.01
    elements.append(box_el(label + "_a", [round(8 - r1, 2), y0, round(8 - r2, 2)],
                           [round(8 + r1, 2), y1, round(8 + r2, 2)], tile, ov, glow=glow))
    elements.append(box_el(label + "_b", [round(8 - r2, 2), round(y0 + eps, 2), round(8 - r1, 2)],
                           [round(8 + r2, 2), round(y1 - eps, 2), round(8 + r1, 2)], tile, ov, glow=glow))


def add_cruciform_fins(elements: list[dict], y0: float, y1: float, inner_r: float, outer_r: float,
                       thickness: float, tile: str, tip_tile: str | None = None) -> None:
    """Add 4 symmetric radial stabilizer fins around (8, y, 8) with 0.03 Y-inset (zero crossed-fin Z-fighting)."""
    ht = round(thickness / 2.0, 2)
    elements.append(box_el("fin_x", [round(8 - outer_r, 2), y0, round(8 - ht, 2)],
                           [round(8 + outer_r, 2), y1, round(8 + ht, 2)], tile))
    elements.append(box_el("fin_z", [round(8 - ht, 2), round(y0 + 0.03, 2), round(8 - outer_r, 2)],
                           [round(8 + ht, 2), round(y1 - 0.03, 2), round(8 + outer_r, 2)], tile))
    if tip_tile:
        tw = 0.55
        for x0, x1 in ((8 - outer_r - tw, 8 - outer_r), (8 + outer_r, 8 + outer_r + tw)):
            elements.append(box_el("fintip_x", [round(x0, 2), y0, round(8 - ht, 2)],
                                   [round(x1, 2), round(y0 + (y1 - y0) * 0.55, 2), round(8 + ht, 2)], tip_tile))
        for z0, z1 in ((8 - outer_r - tw, 8 - outer_r), (8 + outer_r, 8 + outer_r + tw)):
            elements.append(box_el("fintip_z", [round(8 - ht, 2), y0, round(z0, 2)],
                                   [round(8 + ht, 2), round(y0 + (y1 - y0) * 0.55, 2), round(z1, 2)], tip_tile))


ROCKET_HAND_DISPLAY = {
    "firstperson_righthand": {"rotation": [14, 24, -8], "translation": [1.4, 1.6, 0.0], "scale": [0.66, 0.66, 0.66]},
    "firstperson_lefthand": {"rotation": [14, -24, 8], "translation": [1.4, 1.6, 0.0], "scale": [0.66, 0.66, 0.66]},
    "thirdperson_righthand": {"rotation": [48, 24, 0], "translation": [0.0, 2.2, 1.0], "scale": [0.60, 0.60, 0.60]},
    "thirdperson_lefthand": {"rotation": [48, -24, 0], "translation": [0.0, 2.2, 1.0], "scale": [0.60, 0.60, 0.60]},
    "head": {"rotation": [0, 0, 0], "translation": [0.0, 6.0, 0.0], "scale": [0.85, 0.85, 0.85]},
    "gui": {"rotation": [25, 45, -35], "translation": [0.0, -0.5, 0.0], "scale": [0.72, 0.72, 0.72]},
}


def build_designator_3d() -> dict:
    els = [
        # Rubberized eyepiece cup at base (-Y) matching vanilla spyglass_in_hand axis
        box_el("eyepiece", [6.6, 1.6, 6.6], [9.4, 3.4, 9.4], "dark"),
        # Tactical olive-slate grip body
        box_el("grip_barrel", [6.3, 3.4, 6.3], [9.7, 8.6, 9.7], "olive"),
        # Gold focusing collar #1
        box_el("gold_ring_rear", [6.1, 8.2, 6.1], [9.9, 9.1, 9.9], "gold"),
        # Underslung battery & trigger rail
        box_el("battery_pack", [7.0, 4.2, 9.6], [9.0, 8.0, 11.1], "dark"),
        box_el("battery_cap", [7.1, 5.2, 10.9], [8.9, 7.0, 11.35], "gold"),
        # Side mint telemetry status LED strip
        box_el("mint_led", [5.95, 5.6, 7.3], [6.35, 7.8, 8.7], "mint", glow=12),
        # Forward objective housing
        box_el("front_bell", [5.9, 9.1, 5.9], [10.1, 13.6, 10.1], "steel"),
        box_el("front_gold_bezel", [5.75, 13.1, 5.75], [10.25, 14.2, 10.25], "gold",
               face_overrides={"up": "cyan"}),
        box_el("cyan_lens", [6.3, 14.0, 6.3], [9.7, 14.35, 9.7], "cyan", glow=12),
        # Dorsal laser emitter pod with glowing ruby/coral laser lens!
        box_el("laser_pod", [7.0, 8.8, 4.3], [9.0, 14.3, 5.95], "steel"),
        box_el("ruby_emitter", [7.25, 14.1, 4.55], [8.75, 14.7, 5.75], "coral", glow=15),
    ]
    return {
        "gui_light": "front",
        "textures": {"atlas": "orbitalarsenal:item/rockets/atlas_3d", "particle": "#atlas"},
        "display": {
            "firstperson_righthand": {"rotation": [26, 12, 0], "translation": [1.0, 1.5, 0.2], "scale": [0.82, 0.82, 0.82]},
            "firstperson_lefthand": {"rotation": [26, -12, 0], "translation": [1.0, 1.5, 0.2], "scale": [0.82, 0.82, 0.82]},
            "thirdperson_righthand": {"rotation": [48, 0, 0], "translation": [0.0, 0.5, 0.6], "scale": [0.78, 0.78, 0.78]},
            "thirdperson_lefthand": {"rotation": [48, 0, 0], "translation": [0.0, 0.5, 0.6], "scale": [0.78, 0.78, 0.78]},
            "head": {"rotation": [90, 0, 0], "translation": [0.0, 0.0, -14.0], "scale": [1.35, 1.35, 1.35]},
        },
        "elements": els,
    }


def build_tablet_3d() -> dict:
    els = [
        # Main armored graphite command slate
        box_el("chassis", [3.2, 2.0, 6.9], [12.8, 13.0, 9.1], "steel"),
        box_el("bezel_frame", [3.8, 5.0, 6.75], [12.2, 12.2, 9.25], "dark"),
        # Recessed glowing ballistic trajectory radar screen (both faces so 1st & 3rd person shine)
        box_el("screen", [4.2, 5.4, 6.68], [11.8, 11.8, 9.32], "dark",
               face_overrides={"south": "radar_screen", "north": "radar_screen"}, glow=13),
        # 4 Reinforced gold corner bumpers (proud of bezel/screen by 0.03 -> zero coplanar Z-fighting!)
        box_el("bumper_bl", [2.95, 1.75, 6.64], [4.6, 3.4, 9.36], "gold"),
        box_el("bumper_br", [11.4, 1.75, 6.64], [13.05, 3.4, 9.36], "gold"),
        box_el("bumper_tl", [2.95, 11.6, 6.64], [4.6, 13.25, 9.36], "gold"),
        box_el("bumper_tr", [11.4, 11.6, 6.64], [13.05, 13.25, 9.36], "gold"),
        # Guarded red LAUNCH switch + mint telemetry LEDs on bottom deck
        box_el("launch_guard", [8.3, 2.55, 9.0], [11.5, 4.55, 9.45], "gold"),
        box_el("launch_btn", [8.6, 2.8, 9.15], [11.2, 4.3, 9.7], "coral", glow=12),
        box_el("mint_leds", [4.6, 3.0, 9.05], [7.5, 4.1, 9.4], "mint", glow=11),
        # Telemetry whip antenna + glowing cyan tip
        box_el("antenna_base", [10.4, 13.0, 7.4], [11.8, 14.0, 8.6], "gold"),
        box_el("antenna_whip", [10.75, 14.0, 7.65], [11.45, 17.0, 8.35], "steel"),
        box_el("antenna_tip", [10.65, 17.0, 7.55], [11.55, 17.9, 8.45], "cyan", glow=14),
    ]
    return {
        "gui_light": "front",
        "textures": {"atlas": "orbitalarsenal:item/rockets/atlas_3d", "particle": "#atlas"},
        "display": {
            "firstperson_righthand": {"rotation": [-18, -18, 5], "translation": [1.2, 2.2, 0.4], "scale": [0.76, 0.76, 0.76]},
            "firstperson_lefthand": {"rotation": [-18, 18, -5], "translation": [1.2, 2.2, 0.4], "scale": [0.76, 0.76, 0.76]},
            "thirdperson_righthand": {"rotation": [58, 0, 0], "translation": [0.0, 2.4, 1.4], "scale": [0.64, 0.64, 0.64]},
            "thirdperson_lefthand": {"rotation": [58, 0, 0], "translation": [0.0, 2.4, 1.4], "scale": [0.64, 0.64, 0.64]},
            "head": {"rotation": [0, 180, 0], "translation": [0.0, 2.0, -6.0], "scale": [0.9, 0.9, 0.9]},
        },
        "elements": els,
    }


def build_astro_scanner_3d() -> dict:
    """Bespoke 3D handheld deep-space orbital tricorder / radar scanner."""
    els = [
        # Tapered armored handle grip
        box_el("grip_pommel", [6.4, 1.4, 6.8], [9.6, 2.4, 9.2], "gold"),
        box_el("grip", [6.6, 2.4, 7.0], [9.4, 6.2, 9.0], "steel"),
        box_el("grip_led", [7.2, 4.6, 8.95], [8.8, 5.5, 9.25], "mint", glow=11),
        # Main ceramic-white & gold scanner chassis
        box_el("body_lower_collar", [4.8, 6.0, 6.7], [11.2, 6.8, 9.3], "gold"),
        box_el("body_core", [4.6, 6.8, 6.8], [11.4, 12.2, 9.2], "ceramic"),
        box_el("body_side_l", [4.3, 6.9, 6.9], [5.1, 12.1, 9.1], "steel"),
        box_el("body_side_r", [10.9, 6.9, 6.9], [11.7, 12.1, 9.1], "steel"),
        box_el("body_top_collar", [4.8, 12.2, 6.7], [11.2, 13.0, 9.3], "gold"),
        # Glowing recessed circular/square cosmic radar screen facing player (+Z & -Z)
        box_el("radar_bezel", [5.5, 7.3, 6.65], [10.5, 11.7, 9.35], "dark"),
        box_el("radar_dial", [5.9, 7.7, 6.58], [10.1, 11.3, 9.42], "dark",
               face_overrides={"south": "radar_screen", "north": "radar_screen"}, glow=14),
        # Twin forked orbital subspace sensor prongs + glowing cyan tips
        box_el("prong_l", [5.2, 13.0, 7.4], [6.4, 16.0, 8.6], "steel"),
        box_el("prong_l_tip", [5.1, 16.0, 7.3], [6.5, 17.2, 8.7], "cyan", glow=15),
        box_el("prong_r", [9.6, 13.0, 7.4], [10.8, 16.0, 8.6], "steel"),
        box_el("prong_r_tip", [9.5, 16.0, 7.3], [10.9, 17.2, 8.7], "cyan", glow=15),
        # Subtle glowing cyan energy wave bar bridged between prongs
        box_el("wave_bridge", [6.6, 15.8, 7.75], [9.4, 16.3, 8.25], "mint", glow=13),
    ]
    return {
        "gui_light": "front",
        "textures": {"atlas": "orbitalarsenal:item/rockets/atlas_3d", "particle": "#atlas"},
        "display": {
            "firstperson_righthand": {"rotation": [-16, -20, 4], "translation": [1.3, 2.0, 0.3], "scale": [0.76, 0.76, 0.76]},
            "firstperson_lefthand": {"rotation": [-16, 20, -4], "translation": [1.3, 2.0, 0.3], "scale": [0.76, 0.76, 0.76]},
            "thirdperson_righthand": {"rotation": [54, 0, 0], "translation": [0.0, 2.2, 1.2], "scale": [0.64, 0.64, 0.64]},
            "thirdperson_lefthand": {"rotation": [54, 0, 0], "translation": [0.0, 2.2, 1.2], "scale": [0.64, 0.64, 0.64]},
            "head": {"rotation": [0, 180, 0], "translation": [0.0, 2.0, -6.0], "scale": [0.9, 0.9, 0.9]},
        },
        "elements": els,
    }


def build_gravity_grapple_3d() -> dict:
    """Bespoke 3D handheld magnetic grappling-hook launcher pointing forward (-Z) with cyan reel & 3 claw prongs."""
    els = [
        # Angled ergonomic pistol grip
        box_el("grip_pommel", [6.8, 1.4, 9.0], [9.2, 2.3, 11.4], "gold"),
        box_el("grip", [7.0, 2.2, 8.8], [9.0, 6.6, 10.9], "dark",
               rot={"angle": 22.5, "axis": "x", "origin": [8.0, 4.4, 9.8]}),
        # Armored receiver & horizontal launcher barrel pointing forward (-Z)
        box_el("receiver", [6.2, 6.2, 5.4], [9.8, 9.4, 11.4], "ceramic"),
        box_el("receiver_side_l", [5.9, 6.5, 6.0], [6.4, 9.0, 11.0], "steel"),
        box_el("receiver_side_r", [9.6, 6.5, 6.0], [10.1, 9.0, 11.0], "steel"),
        # Top mint charge indicator LED bar
        box_el("charge_bar", [7.2, 9.35, 6.8], [8.8, 9.8, 10.4], "mint", glow=13),
        # Glowing cyan magnetic tether reel drum slung beneath mid-barrel
        box_el("reel_frame", [6.3, 4.4, 4.6], [9.7, 6.4, 7.8], "steel"),
        box_el("reel_cyan", [6.05, 4.7, 4.9], [9.95, 6.1, 7.5], "cyan", glow=14),
        # Forward gold muzzle collar & glowing cyan tractor aperture
        box_el("muzzle_gold", [6.0, 6.0, 3.2], [10.0, 9.6, 5.4], "gold"),
        box_el("tractor_core", [6.8, 6.8, 1.8], [9.2, 8.8, 3.4], "cyan", glow=15),
        # 3 open magnetic grappling claw prongs flaring around the front muzzle (-Z)!
        box_el("claw_top", [7.4, 9.1, 0.4], [8.6, 10.6, 3.4], "gold",
               rot={"angle": 22.5, "axis": "x", "origin": [8.0, 9.4, 3.2]}),
        box_el("claw_left", [4.9, 6.5, 0.4], [6.4, 7.7, 3.4], "steel",
               rot={"angle": -22.5, "axis": "y", "origin": [6.2, 7.1, 3.2]}),
        box_el("claw_right", [9.6, 6.5, 0.4], [11.1, 7.7, 3.4], "steel",
               rot={"angle": 22.5, "axis": "y", "origin": [9.8, 7.1, 3.2]}),
        # Glowing cyan claw tips
        box_el("claw_tip_top", [7.55, 9.9, -0.2], [8.45, 10.8, 0.8], "cyan", glow=15),
    ]
    return {
        "gui_light": "front",
        "textures": {"atlas": "orbitalarsenal:item/rockets/atlas_3d", "particle": "#atlas"},
        "display": {
            "firstperson_righthand": {"rotation": [4, 6, 0], "translation": [1.5, 2.5, -0.5], "scale": [0.80, 0.80, 0.80]},
            "firstperson_lefthand": {"rotation": [4, -6, 0], "translation": [1.5, 2.5, -0.5], "scale": [0.80, 0.80, 0.80]},
            "thirdperson_righthand": {"rotation": [0, 0, 0], "translation": [0.0, 2.2, 1.2], "scale": [0.76, 0.76, 0.76]},
            "thirdperson_lefthand": {"rotation": [0, 0, 0], "translation": [0.0, 2.2, 1.2], "scale": [0.76, 0.76, 0.76]},
            "head": {"rotation": [0, 0, 0], "translation": [0.0, 4.0, 0.0], "scale": [0.95, 0.95, 0.95]},
        },
        "elements": els,
    }


def build_evac_beacon_3d() -> dict:
    """Bespoke 3D handheld compact glowing gold/cyan lunar evacuation transponder beacon."""
    els = [
        # Folded tripod stabilizer foot pads at base
        box_el("base_plate", [5.2, 2.0, 5.2], [10.8, 3.4, 10.8], "steel"),
        box_el("base_gold_ring", [4.9, 3.3, 4.9], [11.1, 4.3, 11.1], "gold"),
        # Glowing cyan orbital extraction crystal core inside protective cage
        box_el("core_cyan", [6.1, 4.3, 6.1], [9.9, 10.7, 9.9], "cyan", glow=15),
        box_el("core_diamond", [6.4, 5.2, 6.4], [9.6, 9.8, 9.6], "cyan",
               rot={"angle": 45, "axis": "y", "origin": [8.0, 7.5, 8.0]}, glow=15),
        # 4 armored brushed-gold vertical corner cage struts
        box_el("strut_nw", [5.1, 4.3, 5.1], [6.1, 10.9, 6.1], "gold"),
        box_el("strut_ne", [9.9, 4.3, 5.1], [10.9, 10.9, 6.1], "gold"),
        box_el("strut_sw", [5.1, 4.3, 9.9], [6.1, 10.9, 10.9], "gold"),
        box_el("strut_se", [9.9, 4.3, 9.9], [10.9, 10.9, 10.9], "gold"),
        # Upper crown housing + coral SOS emergency strobe ring
        box_el("top_collar", [4.9, 10.8, 4.9], [11.1, 12.0, 11.1], "steel"),
        box_el("sos_band", [5.3, 11.9, 5.3], [10.7, 12.6, 10.7], "coral", glow=14),
        # Compact orbital dish + telescoping gold antenna + glowing cyan transponder tip
        box_el("dish_cup", [5.6, 12.6, 5.6], [10.4, 13.6, 10.4], "gold",
               face_overrides={"up": "cyan"}),
        box_el("antenna_mast", [7.45, 13.6, 7.45], [8.55, 16.4, 8.55], "steel"),
        box_el("antenna_tip", [7.15, 16.4, 7.15], [8.85, 17.8, 8.85], "cyan", glow=15),
    ]
    return {
        "gui_light": "front",
        "textures": {"atlas": "orbitalarsenal:item/rockets/atlas_3d", "particle": "#atlas"},
        "display": {
            "firstperson_righthand": {"rotation": [8, 22, -4], "translation": [1.4, 2.0, 0.2], "scale": [0.74, 0.74, 0.74]},
            "firstperson_lefthand": {"rotation": [8, -22, 4], "translation": [1.4, 2.0, 0.2], "scale": [0.74, 0.74, 0.74]},
            "thirdperson_righthand": {"rotation": [28, 18, 0], "translation": [0.0, 2.4, 1.0], "scale": [0.64, 0.64, 0.64]},
            "thirdperson_lefthand": {"rotation": [28, -18, 0], "translation": [0.0, 2.4, 1.0], "scale": [0.64, 0.64, 0.64]},
            "head": {"rotation": [0, 0, 0], "translation": [0.0, 6.0, 0.0], "scale": [0.9, 0.9, 0.9]},
        },
        "elements": els,
    }


def build_rocket_3d(kind: str) -> dict:
    els: list[dict] = []

    if kind == "missile_nuke":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.5, "dark", cap_down="thruster")
        add_cruciform_fins(els, 1.6, 5.4, 2.1, 4.1, 0.55, "steel", tip_tile="gold")
        cyl_section(els, "stage1", 2.0, 6.8, 2.2, "olive")
        cyl_section(els, "interstage", 6.8, 7.8, 2.25, "ceramic")
        cyl_section(els, "stage2", 7.8, 10.6, 2.2, "olive")
        cyl_section(els, "collar", 10.6, 11.7, 2.28, "gold")
        cyl_section(els, "cone1", 11.7, 13.8, 1.85, "hazard")
        cyl_section(els, "cone2", 13.8, 15.6, 1.25, "hazard")
        cyl_section(els, "tip", 15.6, 17.0, 0.65, "gold", glow=8)

    elif kind == "missile_mirv":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.3, "dark", cap_down="thruster")
        cyl_section(els, "core", 2.0, 9.6, 1.55, "ceramic")
        cyl_section(els, "core_band", 5.2, 6.2, 1.62, "coral")
        # Twin strap-on side boosters
        for bx in (4.8, 11.2):
            els.append(box_el("booster", [round(bx - 1.1, 2), 1.4, 6.9], [round(bx + 1.1, 2), 8.6, 9.1], "steel",
                              face_overrides={"down": "thruster"}))
            els.append(box_el("booster_band", [round(bx - 1.15, 2), 4.0, 6.85], [round(bx + 1.15, 2), 5.0, 9.15], "coral"))
            els.append(box_el("booster_cap", [round(bx - 0.8, 2), 8.6, 7.2], [round(bx + 0.8, 2), 9.6, 8.8], "gold"))
        # Widened MIRV bus + 3 distinct coral-tipped sub-warhead cones!
        cyl_section(els, "bus", 9.6, 11.4, 2.45, "steel")
        cyl_section(els, "bus_gold", 10.2, 10.9, 2.52, "gold")
        for wx, wz, h_top in ((8.0, 8.0, 17.0), (6.1, 8.0, 15.8), (9.9, 8.0, 15.8)):
            els.append(box_el("sub_base", [round(wx - 0.75, 2), 11.4, round(wz - 0.75, 2)],
                              [round(wx + 0.75, 2), 13.8, round(wz + 0.75, 2)], "steel"))
            els.append(box_el("sub_tip", [round(wx - 0.5, 2), 13.8, round(wz - 0.5, 2)],
                              [round(wx + 0.5, 2), h_top, round(wz + 0.5, 2)], "coral", glow=10))

    elif kind == "missile_thermobaric":
        cyl_section(els, "nozzle", 0.6, 2.2, 1.7, "dark", cap_down="thruster")
        # Distinctive square box-fin tail shroud
        els.append(box_el("box_n", [4.4, 1.5, 4.4], [11.6, 4.2, 4.9], "steel"))
        els.append(box_el("box_s", [4.4, 1.5, 11.1], [11.6, 4.2, 11.6], "steel"))
        els.append(box_el("box_w", [4.4, 1.5, 4.9], [4.9, 4.2, 11.1], "steel"))
        els.append(box_el("box_e", [11.1, 1.5, 4.9], [11.6, 4.2, 11.1], "steel"))
        add_cruciform_fins(els, 1.8, 4.0, 1.7, 3.4, 0.5, "coral")
        # Bulging glowing pressurized fuel canister + steel cage ribs
        cyl_section(els, "fuel_core", 4.2, 12.0, 2.45, "amber_glow", glow=12)
        for ry in (4.26, 7.6, 11.0):
            cyl_section(els, "cage_rib", ry, round(ry + 0.9, 2), 2.6, "steel")
        cyl_section(els, "dome_collar", 12.0, 12.8, 2.5, "gold")
        cyl_section(els, "dome1", 12.8, 14.6, 2.15, "steel")
        cyl_section(els, "dome2", 14.6, 15.6, 1.4, "steel")
        els.append(box_el("probe", [7.6, 15.6, 7.6], [8.4, 17.2, 8.4], "gold", glow=10))

    elif kind == "missile_kinetic":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.0, "dark", cap_down="cyan")
        add_cruciform_fins(els, 1.2, 5.2, 1.1, 3.2, 0.4, "steel", tip_tile="cyan")
        cyl_section(els, "shaft_low", 2.0, 8.2, 1.15, "steel")
        cyl_section(els, "mach_ring1", 7.8, 8.8, 1.9, "cyan", glow=13)
        cyl_section(els, "shaft_mid", 8.8, 13.0, 0.95, "ceramic")
        cyl_section(els, "mach_ring2", 12.0, 12.8, 1.55, "cyan", glow=14)
        cyl_section(els, "dart_tip", 13.0, 16.0, 0.65, "cyan", glow=14)
        els.append(box_el("needle", [7.65, 16.0, 7.65], [8.35, 18.0, 8.35], "ceramic", glow=15))

    elif kind == "missile_singularity":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.35, "dark", cap_down="violet")
        add_cruciform_fins(els, 1.8, 5.6, 1.6, 3.7, 0.5, "dark", tip_tile="violet")
        cyl_section(els, "obs_body", 2.0, 10.4, 1.75, "dark")
        cyl_section(els, "conduit_band", 5.8, 6.8, 1.85, "violet", glow=12)
        cyl_section(els, "claw_collar", 10.4, 11.4, 2.1, "steel")
        # 4 open containment prongs cradling the black-hole sphere!
        for px, pz in ((5.4, 8.0), (10.6, 8.0), (8.0, 5.4), (8.0, 10.6)):
            els.append(box_el("prong", [round(px - 0.45, 2), 11.4, round(pz - 0.45, 2)],
                              [round(px + 0.45, 2), 15.6, round(pz + 0.45, 2)], "steel"))
        # Event-horizon black core + tilted glowing accretion halo!
        els.append(box_el("void_core", [6.6, 12.6, 6.6], [9.4, 15.4, 9.4], "void",
                          rot={"angle": 45, "axis": "y", "origin": [8, 14, 8]}))
        els.append(box_el("accretion_disk", [4.6, 13.65, 4.6], [11.4, 14.35, 11.4], "violet",
                          face_overrides={"up": "cyan", "down": "violet"},
                          rot={"angle": 22.5, "axis": "z", "origin": [8, 14, 8]}, glow=15))

    elif kind == "missile_supernova":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.4, "gold", cap_down="thruster")
        add_cruciform_fins(els, 1.6, 5.0, 1.8, 3.6, 0.5, "gold")
        cyl_section(els, "body_low", 2.0, 7.6, 1.9, "ceramic")
        cyl_section(els, "mint_waist", 7.6, 9.0, 1.98, "mint", glow=11)
        cyl_section(els, "body_up", 9.0, 11.6, 1.9, "ceramic")
        # Tilted golden Saturn halo ring!
        els.append(box_el("saturn_ring", [4.1, 8.05, 4.1], [11.9, 8.65, 11.9], "gold",
                          rot={"angle": 22.5, "axis": "z", "origin": [8, 8.35, 8]}, glow=13))
        cyl_section(els, "cap_gold", 11.6, 13.6, 2.05, "gold")
        cyl_section(els, "cap_mint", 13.6, 15.2, 1.35, "mint", glow=11)
        els.append(box_el("star_tip", [7.4, 15.2, 7.4], [8.6, 17.2, 8.6], "gold", glow=14))

    elif kind == "missile_emp":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.35, "dark", cap_down="cyan")
        add_cruciform_fins(els, 1.6, 5.2, 1.7, 3.6, 0.5, "steel", tip_tile="cyan")
        cyl_section(els, "emp_body", 2.0, 8.8, 1.8, "dark")
        cyl_section(els, "gold_band", 6.2, 7.0, 1.9, "gold")
        # Core dielectric column + 3 stacked copper/cyan Tesla coils!
        cyl_section(els, "dielectric", 8.8, 15.2, 1.25, "emp_coil", glow=11)
        for cy, cr in ((9.2, 2.35), (11.4, 2.15), (13.6, 1.9)):
            cyl_section(els, "tesla_coil", cy, round(cy + 1.0, 2), cr, "cyan",
                        cap_up="gold", cap_down="gold", glow=14)
        els.append(box_el("discharge_rod", [7.55, 15.2, 7.55], [8.45, 17.6, 8.45], "cyan", glow=15))

    elif kind == "missile_cryo":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.35, "steel", cap_down="cyan")
        add_cruciform_fins(els, 1.6, 5.4, 1.8, 3.8, 0.5, "ice", tip_tile="cyan")
        cyl_section(els, "dewar_low", 2.0, 6.2, 1.9, "ceramic")
        cyl_section(els, "cryo_window", 6.2, 7.8, 1.95, "cyan", glow=13)
        cyl_section(els, "dewar_up", 7.8, 10.6, 1.9, "ceramic")
        cyl_section(els, "frost_collar", 10.6, 11.4, 2.05, "steel")
        # Jagged multi-faceted glacier crystal spearhead
        cyl_section(els, "crystal_base", 11.4, 13.8, 1.85, "ice", glow=11)
        add_cruciform_fins(els, 11.8, 14.2, 1.5, 2.65, 0.45, "cyan")
        cyl_section(els, "crystal_mid", 13.8, 15.8, 1.2, "cyan", glow=13)
        els.append(box_el("crystal_spire", [7.45, 15.8, 7.45], [8.55, 17.8, 8.55], "ice", glow=15))

    elif kind == "missile_interceptor":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.2, "dark", cap_down="mint")
        add_cruciform_fins(els, 1.4, 4.6, 1.4, 3.3, 0.45, "steel", tip_tile="gold")
        cyl_section(els, "sam_body", 2.0, 11.6, 1.45, "ceramic")
        cyl_section(els, "mint_stripe", 5.6, 7.0, 1.52, "mint", glow=10)
        # Forward mid-body delta canards!
        add_cruciform_fins(els, 9.4, 11.4, 1.4, 2.75, 0.4, "mint")
        cyl_section(els, "seeker_collar", 11.6, 12.6, 1.5, "mint", glow=11)
        cyl_section(els, "seeker_cone", 12.6, 15.2, 1.1, "ceramic")
        els.append(box_el("radar_dome", [7.35, 15.2, 7.35], [8.65, 16.9, 8.65], "gold", glow=12))

    elif kind == "spacecraft":
        cyl_section(els, "main_nozzle", 0.6, 2.0, 1.45, "dark", cap_down="cyan")
        cyl_section(els, "core_stage", 2.0, 10.0, 1.95, "ceramic")
        cyl_section(els, "interstage_dark", 9.8, 10.6, 2.02, "dark")
        cyl_section(els, "interstage_gold", 10.6, 11.3, 2.04, "gold")
        # Twin strap-on white orbital boosters with gold nosecones
        for bx in (4.5, 11.5):
            els.append(box_el("orb_booster", [round(bx - 1.1, 2), 1.4, 6.9], [round(bx + 1.1, 2), 8.6, 9.1],
                              "ceramic", face_overrides={"down": "thruster"}))
            els.append(box_el("orb_ring", [round(bx - 1.15, 2), 4.6, 6.85], [round(bx + 1.15, 2), 5.3, 9.15], "dark"))
            els.append(box_el("orb_cone", [round(bx - 0.8, 2), 8.6, 7.2], [round(bx + 0.8, 2), 10.0, 8.8], "gold"))
            els.append(box_el("strut", [5.5 if bx < 8 else 9.7, 6.4, 7.6],
                              [6.3 if bx < 8 else 10.5, 7.1, 8.4], "steel"))
        # Conical crew command capsule with glowing cyan viewport + Launch Escape System spire!
        cyl_section(els, "capsule_low", 11.3, 13.4, 1.75, "ceramic")
        els.append(box_el("crew_porthole", [7.2, 12.0, 6.05], [8.8, 13.1, 9.95], "cyan", glow=13))
        cyl_section(els, "capsule_top", 13.4, 15.0, 1.15, "ceramic")
        els.append(box_el("les_tower", [7.6, 15.0, 7.6], [8.4, 17.2, 8.4], "steel"))
        els.append(box_el("les_tip", [7.5, 17.2, 7.5], [8.5, 18.0, 8.5], "gold", glow=10))

    elif kind == "missile_cruise":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.15, "dark", cap_down="thruster")
        add_cruciform_fins(els, 1.4, 3.8, 1.3, 3.1, 0.42, "steel", tip_tile="gold")
        cyl_section(els, "fuselage_lo", 2.0, 11.8, 1.5, "ceramic")
        cyl_section(els, "fuselage_band", 4.8, 5.8, 1.58, "coral")
        # Wide swept stub cruise wings along X!
        els.append(box_el("wing_inner", [2.6, 6.8, 7.65], [13.4, 9.4, 8.35], "steel"))
        els.append(box_el("wing_outer_l", [0.4, 5.6, 7.7], [3.0, 8.2, 8.3], "steel",
                          face_overrides={"west": "gold"}))
        els.append(box_el("wing_outer_r", [13.0, 5.6, 7.7], [15.6, 8.2, 8.3], "steel",
                          face_overrides={"east": "gold"}))
        # Underslung turbojet intake nacelle along +Z!
        els.append(box_el("jet_intake", [6.8, 3.2, 9.2], [9.2, 7.4, 11.2], "dark",
                          face_overrides={"up": "steel", "down": "thruster"}))
        els.append(box_el("intake_lip", [6.7, 7.2, 9.3], [9.3, 7.8, 11.3], "gold"))
        # Coral-red & gold optical seeker nosecone
        cyl_section(els, "nose_gold", 11.8, 12.7, 1.56, "gold")
        cyl_section(els, "nose_coral1", 12.7, 14.8, 1.28, "coral")
        cyl_section(els, "nose_coral2", 14.8, 16.4, 0.82, "coral")
        els.append(box_el("seeker_eye", [7.4, 13.5, 6.55], [8.6, 14.4, 9.45], "cyan", glow=12))
        els.append(box_el("pitot_tip", [7.55, 16.4, 7.55], [8.45, 17.4, 8.45], "gold", glow=9))

    elif kind == "missile_bunker_buster":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.45, "dark", cap_down="thruster")
        add_cruciform_fins(els, 1.4, 4.8, 1.8, 3.6, 0.55, "gold")
        cyl_section(els, "tungsten_lo", 2.0, 11.2, 2.0, "dark")
        cyl_section(els, "gold_ring1", 4.6, 5.6, 2.12, "gold")
        cyl_section(els, "steel_sleeve", 7.4, 9.4, 2.06, "steel")
        cyl_section(els, "gold_ring2", 10.6, 11.6, 2.15, "gold")
        # Reinforced tungsten chisel / wedge armor-piercing penetrator nose!
        cyl_section(els, "chisel_collar", 11.6, 12.6, 2.12, "amber_glow", glow=11)
        els.append(box_el("chisel_base", [6.2, 12.6, 6.2], [9.8, 14.6, 9.8], "dark"))
        els.append(box_el("chisel_mid", [6.6, 14.6, 7.0], [9.4, 16.3, 9.0], "steel"))
        els.append(box_el("chisel_edge", [7.0, 16.3, 7.55], [9.0, 17.8, 8.45], "steel",
                          face_overrides={"up": "gold"}, glow=8))

    elif kind == "missile_cluster":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.35, "dark", cap_down="thruster")
        # Grid/box-style MLRS stabilizer fins
        add_cruciform_fins(els, 1.2, 4.6, 1.6, 3.6, 0.45, "steel")
        els.append(box_el("grid_n", [4.6, 1.4, 4.6], [11.4, 3.6, 5.1], "steel"))
        els.append(box_el("grid_s", [4.6, 1.4, 10.9], [11.4, 3.6, 11.4], "steel"))
        els.append(box_el("grid_w", [4.6, 1.4, 5.1], [5.1, 3.6, 10.9], "steel"))
        els.append(box_el("grid_e", [10.9, 1.4, 5.1], [11.4, 3.6, 10.9], "steel"))
        # Military olive MLRS canister + hazard bands + glowing submunition bays
        cyl_section(els, "mlrs_lo", 2.0, 6.6, 1.9, "olive")
        cyl_section(els, "haz_lo", 6.6, 7.7, 1.98, "hazard")
        cyl_section(els, "bay_core", 7.7, 11.6, 1.85, "olive")
        els.append(box_el("bomblet_x", [5.95, 8.2, 7.25], [10.05, 11.1, 8.75], "amber_glow", glow=10))
        els.append(box_el("bomblet_z", [7.25, 8.23, 5.95], [8.75, 11.07, 10.05], "amber_glow", glow=10))
        cyl_section(els, "haz_hi", 11.6, 12.7, 1.98, "hazard")
        cyl_section(els, "cap_steel", 12.7, 15.0, 1.65, "steel")
        cyl_section(els, "cap_fuze", 15.0, 16.5, 0.95, "gold", glow=9)

    elif kind == "missile_incendiary":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.4, "dark", cap_down="thruster")
        add_cruciform_fins(els, 1.4, 5.0, 1.7, 3.7, 0.5, "dark", tip_tile="coral")
        cyl_section(els, "char_lo", 2.0, 6.2, 1.9, "dark")
        cyl_section(els, "wp_band1", 6.2, 7.2, 2.05, "ceramic", glow=8)
        cyl_section(els, "crimson_mid", 7.2, 11.4, 2.05, "coral")
        cyl_section(els, "thermal_vent", 8.6, 10.0, 2.15, "amber_glow", glow=14)
        cyl_section(els, "wp_band2", 11.4, 12.4, 2.05, "ceramic", glow=8)
        cyl_section(els, "nose_hot1", 12.4, 14.6, 1.65, "coral", glow=10)
        cyl_section(els, "nose_hot2", 14.6, 16.4, 1.05, "amber_glow", glow=14)
        els.append(box_el("wp_tip", [7.45, 16.4, 7.45], [8.55, 17.5, 8.55], "ceramic", glow=15))

    elif kind == "missile_tsar":
        cyl_section(els, "nozzle", 0.6, 2.0, 1.65, "dark", cap_down="thruster")
        # Iconic broad AN602 cylindrical/ring tail shroud!
        els.append(box_el("shroud_n", [3.6, 1.2, 3.6], [12.4, 4.4, 4.3], "steel",
                          face_overrides={"down": "gold"}))
        els.append(box_el("shroud_s", [3.6, 1.2, 11.7], [12.4, 4.4, 12.4], "steel",
                          face_overrides={"down": "gold"}))
        els.append(box_el("shroud_w", [3.6, 1.2, 4.3], [4.3, 4.4, 11.7], "steel",
                          face_overrides={"down": "gold"}))
        els.append(box_el("shroud_e", [11.7, 1.2, 4.3], [12.4, 4.4, 11.7], "steel",
                          face_overrides={"down": "gold"}))
        add_cruciform_fins(els, 1.6, 4.2, 1.8, 3.9, 0.55, "dark")
        # Massive bulky charcoal & white-ringed ovoid megaton body!
        cyl_section(els, "tail_cone", 2.0, 5.2, 2.2, "dark")
        cyl_section(els, "white_ring1", 5.2, 6.2, 2.85, "ceramic")
        cyl_section(els, "mega_core_lo", 6.2, 8.6, 3.15, "dark")
        cyl_section(els, "rad_hazard", 8.6, 10.2, 3.22, "hazard", glow=8)
        cyl_section(els, "rad_gold", 10.2, 10.9, 3.24, "gold", glow=10)
        cyl_section(els, "mega_core_hi", 10.9, 12.6, 3.05, "dark")
        cyl_section(els, "white_ring2", 12.6, 13.6, 2.75, "ceramic")
        cyl_section(els, "blunt_dome", 13.6, 15.6, 2.15, "dark")
        cyl_section(els, "nose_cap", 15.6, 16.4, 1.25, "gold", glow=10)
        # Triple barometric/radar sensor probes!
        els.append(box_el("probe_c", [7.6, 16.4, 7.6], [8.4, 18.0, 8.4], "gold", glow=12))
        els.append(box_el("probe_l", [6.1, 15.6, 7.65], [6.8, 17.1, 8.35], "gold", glow=10))
        els.append(box_el("probe_r", [9.2, 15.6, 7.65], [9.9, 17.1, 8.35], "gold", glow=10))
    else:
        raise ValueError(f"Unknown 3D rocket kind: {kind}")

    return {
        "gui_light": "side",
        "textures": {"atlas": "orbitalarsenal:item/rockets/atlas_3d", "particle": "#atlas"},
        "display": ROCKET_HAND_DISPLAY,
        "elements": els,
    }


PAINTERS = {
    "launch_pad": paint_launch_pad,
    "designator": paint_designator,
    "tablet": paint_tablet,
    "meteor_shard": paint_meteor_shard,
    "missile_nuke": paint_missile_nuke,
    "missile_mirv": paint_missile_mirv,
    "missile_thermobaric": paint_missile_thermobaric,
    "missile_kinetic": paint_missile_kinetic,
    "missile_singularity": paint_missile_singularity,
    "missile_supernova": paint_missile_supernova,
    "missile_emp": paint_missile_emp,
    "missile_cryo": paint_missile_cryo,
    "missile_interceptor": paint_missile_interceptor,
    "spacecraft": paint_spacecraft,
    "jet_module": paint_jet_module,
    "chute_pack": paint_chute_pack,
    "star_flare": paint_star_flare,
    "cargo_beacon": paint_cargo_beacon,
    "astro_scanner": paint_astro_scanner,
    "space_nectar": paint_space_nectar,
    "gravity_grapple": paint_gravity_grapple,
    "evac_beacon": paint_evac_beacon,
    "missile_cruise": paint_missile_cruise,
    "missile_bunker_buster": paint_missile_bunker_buster,
    "missile_cluster": paint_missile_cluster,
    "missile_incendiary": paint_missile_incendiary,
    "missile_tsar": paint_missile_tsar,
}

HANDHELD_3D_ITEMS = {
    "designator",
    "tablet",
    "astro_scanner",
    "gravity_grapple",
    "evac_beacon",
    "missile_nuke",
    "missile_mirv",
    "missile_thermobaric",
    "missile_kinetic",
    "missile_singularity",
    "missile_supernova",
    "missile_emp",
    "missile_cryo",
    "missile_interceptor",
    "spacecraft",
    "missile_cruise",
    "missile_bunker_buster",
    "missile_cluster",
    "missile_incendiary",
    "missile_tsar",
}


def validate_3d_model(name: str, model: dict) -> None:
    """Assert universal Minecraft 1.21.4–26.3 JSON + Iris/Photon shader-safety constraints."""
    els = model["elements"]
    for el in els:
        if "light_emission" in el:
            raise ValueError(f"{name}: element {el['name']} must not set light_emission")
        for key in ("from", "to"):
            coords = el[key]
            if len(coords) != 3 or any(c < -16.0 or c > 32.0 for c in coords):
                raise ValueError(f"{name}: element {el['name']} {key}={coords} out of [-16, 32]")
        for ax in range(3):
            if el["from"][ax] >= el["to"][ax]:
                raise ValueError(f"{name}: inverted or zero-thickness {el['name']} axis {ax}")
        if "rotation" in el:
            rot = el["rotation"]
            if rot["axis"] not in ("x", "y", "z") or rot["angle"] not in (-45, -22.5, 0, 22.5, 45):
                raise ValueError(f"{name}: invalid 1.21.4 element rotation {rot}")
    # Zero coplanar Z-fighting check
    for i in range(len(els)):
        e1 = els[i]
        r1 = json.dumps(e1.get("rotation"), sort_keys=True)
        f1, t1 = e1["from"], e1["to"]
        for j in range(i + 1, len(els)):
            e2 = els[j]
            if json.dumps(e2.get("rotation"), sort_keys=True) != r1:
                continue
            f2, t2 = e2["from"], e2["to"]
            for ax in range(3):
                o1, o2 = [a for a in range(3) if a != ax]
                if (min(t1[o1], t2[o1]) - max(f1[o1], f2[o1]) > 0.08) and (min(t1[o2], t2[o2]) - max(f1[o2], f2[o2]) > 0.08):
                    if abs(f1[ax] - f2[ax]) < 0.02 or abs(t1[ax] - t2[ax]) < 0.02:
                        raise ValueError(f"{name}: coplanar Z-fight {e1['name']} vs {e2['name']} on axis {ax}")


def build_contact_sheet(images: dict, out_path: Path) -> None:
    """Create a 6x zoomed contact sheet preview of all 18 icons on dark OrbitalArsenal graphite tiles."""
    cols = 6
    rows = math.ceil(len(images) / cols)
    scale = 6
    cell_w = 32 * scale + 28
    cell_h = 32 * scale + 38
    sheet = Image.new("RGBA", (cols * cell_w + 20, rows * cell_h + 20), (13, 14, 17, 255))
    draw = ImageDraw.Draw(sheet)

    for idx, (name, im) in enumerate(images.items()):
        r, c = divmod(idx, cols)
        x0 = 10 + c * cell_w
        y0 = 10 + r * cell_h
        draw.rectangle((x0 + 4, y0 + 4, x0 + cell_w - 6, y0 + cell_h - 6),
                       fill=(22, 25, 32, 255), outline=(44, 50, 62, 255))
        slot_x = x0 + 14
        slot_y = y0 + 10
        draw.rectangle((slot_x - 2, slot_y - 2, slot_x + 32 * scale + 1, slot_y + 32 * scale + 1),
                       fill=(30, 34, 42, 255), outline=(66, 74, 88, 255))
        zoomed = im.resize((32 * scale, 32 * scale), Image.Resampling.NEAREST)
        sheet.alpha_composite(zoomed, (slot_x, slot_y))
        draw.text((slot_x, slot_y + 32 * scale + 8), name, fill=(255, 224, 130, 255))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    sheet.save(out_path, optimize=True)


def main(contact_sheet: Path | None = None, assets_dir: Path | None = None) -> None:
    base_assets = assets_dir or ASSETS
    tex_dir = base_assets / "textures/item/rockets"
    mod_dir = base_assets / "models/item/rockets"
    itm_dir = base_assets / "items/rockets"
    tex_dir.mkdir(parents=True, exist_ok=True)
    mod_dir.mkdir(parents=True, exist_ok=True)
    itm_dir.mkdir(parents=True, exist_ok=True)

    catalog = json.loads(CATALOG.read_text(encoding="utf-8"))
    expected = [
        m.removeprefix("rockets/")
        for m in catalog["markers"]
        if not m.startswith("rockets/fx_")
    ]
    if set(expected) != set(PAINTERS):
        raise ValueError(f"Painter/catalog mismatch: {set(expected) ^ set(PAINTERS)}")

    build_atlas_3d(tex_dir / "atlas_3d.png")

    rendered = {}
    for name in expected:
        im = PAINTERS[name]()
        assert im.size == (32, 32) and im.mode == "RGBA", f"Invalid texture for {name}"
        im.save(tex_dir / f"{name}.png", optimize=True)

        # 2D crisp 32x32 icon model
        write_json(mod_dir / f"{name}.json", {
            "parent": "minecraft:item/generated",
            "textures": {"layer0": f"orbitalarsenal:item/rockets/{name}"},
        })

        if name in HANDHELD_3D_ITEMS:
            if name == "designator":
                m3d = build_designator_3d()
            elif name == "tablet":
                m3d = build_tablet_3d()
            elif name == "astro_scanner":
                m3d = build_astro_scanner_3d()
            elif name == "gravity_grapple":
                m3d = build_gravity_grapple_3d()
            elif name == "evac_beacon":
                m3d = build_evac_beacon_3d()
            else:
                m3d = build_rocket_3d(name)
            validate_3d_model(name, m3d)
            write_json(mod_dir / f"{name}_3d.json", m3d)
            write_json(itm_dir / f"{name}.json", {
                "model": {
                    "type": "minecraft:select",
                    "property": "minecraft:display_context",
                    "cases": [
                        {
                            "when": ["gui", "ground", "fixed"],
                            "model": {
                                "type": "minecraft:model",
                                "model": f"orbitalarsenal:item/rockets/{name}",
                            },
                        }
                    ],
                    "fallback": {
                        "type": "minecraft:model",
                        "model": f"orbitalarsenal:item/rockets/{name}_3d",
                    },
                }
            })
        else:
            write_json(itm_dir / f"{name}.json", {
                "model": {"type": "minecraft:model", "model": f"orbitalarsenal:item/rockets/{name}"},
            })

        rendered[name] = im

    if contact_sheet is not None:
        build_contact_sheet(rendered, contact_sheet)

    print(
        f"Generated {len(rendered)} rockets 32x32 textures, "
        f"{len(HANDHELD_3D_ITEMS)} bespoke 3D handheld models + atlas_3d.png."
    )


if __name__ == "__main__":
    import sys
    preview = Path(sys.argv[1]) if len(sys.argv) > 1 else None
    main(preview)
