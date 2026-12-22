"""Unified Create brass/bronze pixel-art generator for all vessel-mounted gauges & wall-embedded shell parts.

Redraws:
  - 8 surface-mounted gauge panel faces (thermometer, pressure, conductivity, pH, baume, turbidity, liquid_level, orp)
  - 4 directional wall-embedded shell parts (gas_distributor, metering_inlet, catalyst_tray, stirring_head)
  - 5 instrument faces (decant_port, process_state_transmitter, flow_meter, solid_bed_gauge, test_paper_detector)
"""
import math
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
TEX = ROOT / "src/main/resources/assets/chemicaladdon/textures/block"


def clamp(v):
    return max(0, min(255, int(round(v))))


def hex_rgba(h, a=255):
    h = h.lstrip("#")
    return (int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16), a)


def mix(c1, c2, t):
    return tuple(clamp(c1[i] + (c2[i] - c1[i]) * t) for i in range(4))


def hash2(x, y, seed=0):
    n = (x * 374761393 + y * 668265263 + seed * 1442695041) & 0xFFFFFFFF
    n = ((n ^ (n >> 13)) * 1274126177) & 0xFFFFFFFF
    return ((n ^ (n >> 16)) & 0xFFFF) / 65535.0


# Shared Create palette matching filter_press & vessel_hardware
BR_DEEP = hex_rgba("#5c3f14")
BR_DARK = hex_rgba("#8e6422")
BR_MID = hex_rgba("#c4933b")
BR_HI = hex_rgba("#e6be68")
BR_SPEC = hex_rgba("#fae4a5")

BZ_DEEP = hex_rgba("#241e19")
BZ_DARK = hex_rgba("#3a3027")
BZ_MID = hex_rgba("#524538")
BZ_HI = hex_rgba("#705e4a")

OAK_DARK = hex_rgba("#462f1d")
OAK_MID = hex_rgba("#6a492d")
OAK_HI = hex_rgba("#8a613e")

CREAM = hex_rgba("#f3ead4")
CREAM_EDGE = hex_rgba("#d2c2a2")
INK = hex_rgba("#2d231a")


def save(name, img):
    TEX.mkdir(parents=True, exist_ok=True)
    img.save(TEX / name)


def draw_brass_panel(px, n=16):
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                px[x, y] = BR_DEEP if (x == n - 1 or y == n - 1) else BR_DARK
            elif b == 1:
                px[x, y] = BR_SPEC if (x == 1 or y == 1) else BR_MID
            else:
                v = (hash2(x, y, 7) - 0.5) * 0.12
                px[x, y] = mix(BZ_DARK, BZ_MID, max(0, min(1, 0.5 + v)))
    for rx, ry in ((2, 2), (n - 3, 2), (2, n - 3), (n - 3, n - 3)):
        px[rx, ry] = BR_SPEC


def draw_gauge(name, arc_fn, center_dot=None):
    """Crisp 16x16 Create brass-bezel cream-dial wall gauge."""
    n = 16
    img = Image.new("RGBA", (n, n))
    px = img.load()
    cx = cy = 7.5
    for y in range(n):
        for x in range(n):
            b = min(x, y, n - 1 - x, n - 1 - y)
            if b == 0:
                px[x, y] = BR_DEEP if (x == n - 1 or y == n - 1) else BR_DARK
                continue
            if b == 1:
                px[x, y] = BR_SPEC if (x == 1 or y == 1) else BR_MID
                continue
            dx, dy = x - cx, y - cy
            d = math.hypot(dx, dy)
            if d > 5.9:
                px[x, y] = BR_DARK
            elif d > 5.1:
                px[x, y] = BR_DEEP
            else:
                c = mix(CREAM, CREAM_EDGE, (d / 5.1) ** 2 * 0.68)
                ang = (math.degrees(math.atan2(dy, dx)) - 135.0) % 360.0
                if ang <= 270.0 and 3.4 <= d <= 4.9:
                    ac = arc_fn(ang / 270.0, d)
                    if ac is not None:
                        c = ac
                if d <= 1.25:
                    c = center_dot if center_dot else BR_HI
                px[x, y] = c
    for rx, ry in ((1, 1), (14, 1), (1, 14), (14, 14)):
        px[rx, ry] = BR_SPEC
    save(name, img)


def gen_gauges():
    # 1. Thermometer: cool blue -> warm amber -> hot crimson
    draw_gauge("thermometer.png", lambda t, d: (
        hex_rgba("#3c84bd") if t < 0.30 else hex_rgba("#e09832") if t < 0.68 else hex_rgba("#c83728")
    ) if d >= 4.0 else (INK if abs((t * 6) % 1 - 0.5) < 0.14 else None), hex_rgba("#c83728"))

    # 2. Pressure gauge: clean ticks + red overpressure zone
    draw_gauge("pressure_gauge.png", lambda t, d: (
        hex_rgba("#bf3426") if t >= 0.70 and d >= 3.9 else (INK if abs((t * 6) % 1 - 0.5) < 0.15 else None)
    ))

    # 3. Conductivity gauge: emerald -> teal -> cyan
    draw_gauge("conductivity_gauge.png", lambda t, d: (
        hex_rgba("#2f9e6b") if t < 0.35 else hex_rgba("#32a8a4") if t < 0.70 else hex_rgba("#4ec9e6")
    ) if d >= 4.0 else (INK if abs((t * 5) % 1 - 0.5) < 0.15 else None))

    # 4. pH gauge: acid red -> neutral green -> alkali blue (center-zero)
    draw_gauge("ph_gauge.png", lambda t, d: (
        hex_rgba("#cf3c2e") if t < 0.34 else hex_rgba("#4ea843") if t < 0.66 else hex_rgba("#3a6fd1")
    ) if d >= 3.8 else (INK if abs(t - 0.5) < 0.08 else None))

    # 5. Baume density gauge: warm honey -> deep amber -> bronze
    draw_gauge("baume_gauge.png", lambda t, d: (
        hex_rgba("#d8b648") if t < 0.45 else hex_rgba("#c47c2a") if t < 0.78 else hex_rgba("#82441c")
    ) if d >= 4.0 else (INK if abs((t * 6) % 1 - 0.5) < 0.14 else None))

    # 6. Turbidity gauge: 4 clear-to-muddy bins
    draw_gauge("turbidity_gauge.png", lambda t, d: (
        hex_rgba("#a8dced") if t < 0.25 else hex_rgba("#b5bfa8") if t < 0.50 else hex_rgba("#9a8b68") if t < 0.75 else hex_rgba("#5c4b36")
    ) if d >= 3.8 else None)

    # 7. Liquid level gauge: azure blue sweep
    draw_gauge("liquid_level_gauge.png", lambda t, d: (
        hex_rgba("#2b7ec4") if t < 0.75 else hex_rgba("#6fc2eb")
    ) if d >= 3.9 else (INK if abs((t * 4) % 1 - 0.5) < 0.15 else None))

    # 8. ORP / pe gauge: reducing violet -> neutral cream -> oxidizing gold
    draw_gauge("orp_gauge.png", lambda t, d: (
        hex_rgba("#7946ad") if t < 0.38 else hex_rgba("#8fa088") if t < 0.62 else hex_rgba("#d49b2c")
    ) if d >= 3.9 else (INK if abs(t - 0.5) < 0.08 else None))


def gen_shell_parts():
    # --- Gas Distributor (气体分布器 — 鼓风部件) ---
    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    # Recessed perforated brass sparger grille for bubbling air/gas into liquid
    for y in range(4, 12):
        for x in range(4, 12):
            if (x % 2 == 0) and (y % 2 == 0):
                px[x, y] = hex_rgba("#1b1714")
            elif (x + y) % 2 == 1:
                px[x, y] = BR_MID
            else:
                px[x, y] = BR_HI
    save("gas_distributor_front.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    # Rear bolted air/gas pipe inlet collar (teal-cyan gas indicator ring)
    for y in range(4, 12):
        for x in range(4, 12):
            b = min(x - 4, y - 4, 11 - x, 11 - y)
            px[x, y] = BR_HI if b == 0 else hex_rgba("#4cb8c4") if b == 1 else BZ_DEEP
    save("gas_distributor_back.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for x in range(3, 13):
        px[x, 7] = BR_MID; px[x, 8] = BR_DEEP
    save("gas_distributor_side.png", img)

    # --- Metering Inlet (定量进液口) ---
    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for y in range(5, 11):
        for x in range(5, 11):
            b = min(x - 5, y - 5, 10 - x, 10 - y)
            px[x, y] = BR_HI if b == 0 else hex_rgba("#479bd1") if b == 1 else BZ_DEEP
    save("metering_inlet_front.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for y in range(4, 12):
        for x in range(4, 12):
            b = min(x - 4, y - 4, 11 - x, 11 - y)
            px[x, y] = BR_HI if b == 0 else hex_rgba("#d47c2f") if b == 1 else BZ_DEEP
    save("metering_inlet_back.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    # Recessed vertical sight glass strip showing dosing flow
    for y in range(4, 12):
        px[7, y] = hex_rgba("#76c8e8")
        px[8, y] = hex_rgba("#479bd1")
        px[6, y] = BR_DARK; px[9, y] = BR_DARK
    save("metering_inlet_side.png", img)

    # --- Catalyst Tray (催化托盘) ---
    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for y in range(4, 12):
        for x in range(3, 13):
            px[x, y] = BR_MID if y in (5, 8, 11) else BZ_DEEP
    save("catalyst_tray_front.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    # Oak drawer face + brass pull handle
    for y in range(3, 13):
        for x in range(3, 13):
            px[x, y] = mix(OAK_DARK, OAK_HI, 0.35 + (hash2(x, y, 31) - 0.5) * 0.28)
    for x in range(5, 11):
        px[x, 7] = BR_SPEC; px[x, 8] = BR_DARK
    save("catalyst_tray_back.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for x in range(3, 13):
        px[x, 6] = BR_HI; px[x, 9] = BR_HI
    save("catalyst_tray_side.png", img)

    # --- Stirring Head (搅拌头) ---
    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for y in range(4, 12):
        for x in range(4, 12):
            d = math.hypot(x - 7.5, y - 7.5)
            px[x, y] = BZ_DEEP if d < 2.2 else BR_SPEC if d < 3.1 else BR_MID if d < 4.2 else BZ_DARK
    save("stirring_head_top.png", img)
    save("stirring_head_bottom.png", img)

    img = Image.new("RGBA", (16, 16)); px = img.load()
    draw_brass_panel(px)
    for x in range(3, 13):
        px[x, 5] = BR_MID; px[x, 10] = BR_MID
    save("stirring_head_side.png", img)

    # --- Instruments (decant_port, process_state_transmitter, flow_meter, solid_bed_gauge, test_paper_detector) ---
    def inst(name, accent_fn):
        im = Image.new("RGBA", (16, 16)); p = im.load()
        draw_brass_panel(p)
        accent_fn(p)
        save(name, im)

    inst("decant_port.png", lambda p: [p.__setitem__((x, y), hex_rgba("#4fa3c7") if 5 <= x <= 10 and 6 <= y <= 9 else BZ_DEEP) for y in range(4, 12) for x in range(4, 12)])
    inst("process_state_transmitter.png", lambda p: [p.__setitem__((x, y), hex_rgba("#59bf68") if y == 6 and 5 <= x <= 6 else hex_rgba("#e6a235") if y == 6 and 9 <= x <= 10 else hex_rgba("#c93d2e") if y == 9 and 5 <= x <= 6 else BZ_DEEP) for y in range(4, 12) for x in range(4, 12)])
    inst("flow_meter.png", lambda p: [p.__setitem__((x, y), hex_rgba("#60c4e8") if y in (7, 8) and 4 <= x <= 11 else BR_MID if x == 7 and 5 <= y <= 10 else BZ_DEEP) for y in range(4, 12) for x in range(4, 12)])
    inst("solid_bed_gauge.png", lambda p: [p.__setitem__((x, y), hex_rgba("#c7a26b") if y >= 8 and 4 <= x <= 11 else hex_rgba("#4a8ab0") if y in (5, 6, 7) and 4 <= x <= 11 else BZ_DEEP) for y in range(4, 12) for x in range(4, 12)])
    inst("test_paper_detector.png", lambda p: [p.__setitem__((x, y), hex_rgba("#e8d46b") if 6 <= x <= 9 and 4 <= y <= 11 else BZ_DEEP) for y in range(4, 12) for x in range(4, 12)])


if __name__ == "__main__":
    gen_gauges()
    gen_shell_parts()
    print("Generated all vessel-mounted gauges & wall-embedded shell part textures.")
