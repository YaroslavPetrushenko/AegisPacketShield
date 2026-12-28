"""Generate AegisPacketShield brand and gallery assets with Pillow.

Run from the repository root:
    python scripts/generate_assets.py

All coordinates below are expressed in final-output pixels. Each canvas is
rendered at 2x and downsampled with Lanczos for clean edges and crisp text.
"""

from __future__ import annotations

from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / "assets"
ASSETS.mkdir(exist_ok=True)

FONT_DIR = Path("C:/Windows/Fonts")
SANS = "segoeui.ttf"
SANS_BOLD = "segoeuib.ttf"
SANS_SEMI = "seguisb.ttf"
MONO = "consola.ttf"
MONO_BOLD = "consolab.ttf"

NAVY = (6, 15, 28)
NAVY_2 = (10, 32, 56)
TEXT = (240, 247, 255)
MUTED = (148, 170, 196)
DIM = (94, 120, 148)
TEAL = (62, 224, 180)
BLUE = (59, 148, 255)
CYAN = (108, 224, 255)
RED = (255, 107, 122)
AMBER = (255, 200, 87)
LINE = (36, 62, 92)
CARD = (11, 25, 43)


def rgb(value: str) -> tuple[int, int, int]:
    value = value.lstrip("#")
    return tuple(int(value[index:index + 2], 16) for index in (0, 2, 4))


def lerp(a: tuple[int, int, int], b: tuple[int, int, int], t: float) -> tuple[int, int, int]:
    return tuple(int(round(a[index] + (b[index] - a[index]) * t)) for index in range(3))


def font(name: str, size: float, scale: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(str(FONT_DIR / name), int(round(size * scale)))


def gradient_rgba(size: tuple[int, int], c1: tuple[int, int, int], c2: tuple[int, int, int],
                  direction: str = "diag") -> Image.Image:
    width, height = size
    yy, xx = np.mgrid[0:height, 0:width].astype(np.float32)
    nx = xx / max(1, width - 1)
    ny = yy / max(1, height - 1)
    if direction == "vert":
        t = ny
    elif direction == "horiz":
        t = nx
    elif direction == "diag_rev":
        t = np.clip(0.75 * nx + 0.25 * (1.0 - ny), 0.0, 1.0)
    else:
        t = np.clip(0.30 * nx + 0.70 * ny, 0.0, 1.0)
    a = np.array(c1, dtype=np.float32)
    b = np.array(c2, dtype=np.float32)
    pixels = a + (b - a) * t[..., None]
    alpha = np.full((height, width, 1), 255.0, dtype=np.float32)
    return Image.fromarray(np.concatenate([pixels, alpha], axis=2).astype(np.uint8), "RGBA")


def add_glow(layer: Image.Image, scale: int, cx: float, cy: float, rx: float, ry: float,
             color: tuple[int, int, int], alpha: float, blur: float) -> None:
    overlay = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    draw = ImageDraw.Draw(overlay)
    draw.ellipse(
        ((cx - rx) * scale, (cy - ry) * scale, (cx + rx) * scale, (cy + ry) * scale),
        fill=color + (int(alpha),),
    )
    overlay = overlay.filter(ImageFilter.GaussianBlur(blur * scale))
    layer.alpha_composite(overlay)


def gradient_text(layer: Image.Image, scale: int, position: tuple[float, float], text: str,
                  text_font: ImageFont.FreeTypeFont, c1: tuple[int, int, int], c2: tuple[int, int, int]) -> float:
    x, y = position
    probe = Image.new("L", (8, 8), 0)
    draw = ImageDraw.Draw(probe)
    bbox = draw.textbbox((0, 0), text, font=text_font)
    width, height = bbox[2] - bbox[0], bbox[3] - bbox[1]
    mask = Image.new("L", (width, height), 0)
    ImageDraw.Draw(mask).text((-bbox[0], -bbox[1]), text, font=text_font, fill=255)
    gradient = gradient_rgba((width, height), c1, c2, "diag_rev")
    layer.paste(gradient, (int(x * scale + bbox[0]), int(y * scale + bbox[1])), mask)
    return width / scale


def text_width(draw: ImageDraw.ImageDraw, text: str, text_font: ImageFont.FreeTypeFont) -> float:
    bbox = draw.textbbox((0, 0), text, font=text_font)
    return bbox[2] - bbox[0]


def center_text(draw: ImageDraw.ImageDraw, center_x: float, y: float, text: str,
                text_font: ImageFont.FreeTypeFont, fill: tuple[int, ...], scale: int) -> None:
    width = text_width(draw, text, text_font)
    draw.text((center_x * scale - width / 2, y * scale), text, font=text_font, fill=fill)


def rounded(draw: ImageDraw.ImageDraw, box: tuple[float, float, float, float], radius: float,
            scale: int, fill: tuple[int, ...] | None = None, outline: tuple[int, ...] | None = None,
            width: float = 1.0) -> None:
    x1, y1, x2, y2 = box
    draw.rounded_rectangle(
        (x1 * scale, y1 * scale, x2 * scale, y2 * scale),
        radius=radius * scale,
        fill=fill,
        outline=outline,
        width=max(1, int(round(width * scale))),
    )


def draw_spaced_text(draw: ImageDraw.ImageDraw, scale: int, x: float, y: float, text: str,
                     text_font: ImageFont.FreeTypeFont, fill: tuple[int, ...], spacing: float) -> float:
    cursor = x * scale
    for character in text:
        draw.text((cursor, y * scale), character, font=text_font, fill=fill)
        cursor += draw.textlength(character, font=text_font) + spacing * scale
    return (cursor - x * scale) / scale


def cubic(p0: tuple[float, float], p1: tuple[float, float], p2: tuple[float, float],
          p3: tuple[float, float], steps: int = 18) -> list[tuple[float, float]]:
    points = []
    for index in range(steps):
        t = index / steps
        u = 1.0 - t
        x = u ** 3 * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t ** 3 * p3[0]
        y = u ** 3 * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t ** 3 * p3[1]
        points.append((x, y))
    return points


def shield_outline(cx: float, cy: float, width: float, height: float,
                   shrink: float = 1.0) -> list[tuple[float, float]]:
    def p(nx: float, ny: float) -> tuple[float, float]:
        return (cx + nx * width * shrink, cy + ny * height * shrink)

    points: list[tuple[float, float]] = []
    points += cubic(p(0, -0.50), p(0.16, -0.50), p(0.37, -0.45), p(0.44, -0.36))
    points += cubic(p(0.44, -0.36), p(0.46, -0.10), p(0.45, 0.08), p(0.39, 0.22))
    points += cubic(p(0.39, 0.22), p(0.32, 0.34), p(0.18, 0.43), p(0, 0.50))
    points += cubic(p(0, 0.50), p(-0.18, 0.43), p(-0.32, 0.34), p(-0.39, 0.22))
    points += cubic(p(-0.39, 0.22), p(-0.45, 0.08), p(-0.46, -0.10), p(-0.44, -0.36))
    points += cubic(p(-0.44, -0.36), p(-0.37, -0.45), p(-0.16, -0.50), p(0, -0.50))
    return points


def draw_shield(layer: Image.Image, scale: int, cx: float, cy: float, width: float, height: float,
                glow: bool = True) -> None:
    if glow:
        add_glow(layer, scale, cx, cy, width * 0.78, height * 0.76, TEAL, 55, 55)
        add_glow(layer, scale, cx + width * 0.25, cy + height * 0.25, width * 0.55, height * 0.55, BLUE, 65, 60)

    points = [(x * scale, y * scale) for x, y in shield_outline(cx, cy, width, height)]
    mask = Image.new("L", layer.size, 0)
    ImageDraw.Draw(mask).polygon(points, fill=255)
    fill = gradient_rgba(layer.size, (75, 231, 188), (47, 139, 255), "diag")
    layer.paste(fill, (0, 0), mask)

    draw = ImageDraw.Draw(layer, "RGBA")
    # Soft top-left gloss.
    gloss = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    ImageDraw.Draw(gloss).polygon(
        [(x * scale, y * scale) for x, y in shield_outline(cx - width * 0.07, cy - height * 0.07, width, height, 0.78)],
        fill=(255, 255, 255, 26),
    )
    gloss = gloss.filter(ImageFilter.GaussianBlur(10 * scale))
    gloss.putalpha(Image.composite(gloss.getchannel("A"), Image.new("L", layer.size, 0), mask))
    layer.alpha_composite(gloss)

    inner = [(x * scale, y * scale) for x, y in shield_outline(cx, cy, width, height, 0.86)]
    draw.line(inner + [inner[0]], fill=(255, 255, 255, 95), width=max(1, int(round(2.2 * scale))), joint="curve")

    bars = ((0.34, -0.088, 250), (0.26, 0.0, 230), (0.17, 0.088, 205))
    for fraction, offset, alpha in bars:
        bar_width = width * fraction
        bar_height = height * 0.045
        x1 = cx - width * 0.17
        y1 = cy + height * offset - bar_height / 2
        rounded(draw, (x1, y1, x1 + bar_width, y1 + bar_height), bar_height / 2, scale,
                fill=(247, 252, 255, alpha))


def finish(canvas: Image.Image, size: tuple[int, int]) -> Image.Image:
    return canvas.resize(size, Image.Resampling.LANCZOS)


def save(canvas: Image.Image, size: tuple[int, int], name: str) -> None:
    image = finish(canvas, size)
    path = ASSETS / name
    image.save(path, "PNG", optimize=True)
    print(f"wrote {path.relative_to(ROOT)} ({image.size[0]}x{image.size[1]})")


def base_background(width: int, height: int, scale: int) -> Image.Image:
    canvas = gradient_rgba((width * scale, height * scale), NAVY, rgb("#0B2140"), "diag")
    canvas = canvas.convert("RGBA")
    return canvas


def dot_grid(layer: Image.Image, scale: int, width: int, height: int, step: int,
             color: tuple[int, int, int], alpha: int, radius: float = 1.4,
             x0: int = 0, y0: int = 0) -> None:
    draw = ImageDraw.Draw(layer, "RGBA")
    for x in range(x0, width + step, step):
        for y in range(y0, height + step, step):
            draw.ellipse(((x - radius) * scale, (y - radius) * scale,
                          (x + radius) * scale, (y + radius) * scale), fill=color + (alpha,))


def arrow(draw: ImageDraw.ImageDraw, scale: int, x1: float, y1: float, x2: float, y2: float,
          color: tuple[int, ...], width: float = 2.0, head: float = 9.0) -> None:
    draw.line((x1 * scale, y1 * scale, x2 * scale, y2 * scale), fill=color, width=max(1, int(round(width * scale))))
    angle = np.arctan2(y2 - y1, x2 - x1)
    left = angle + np.radians(150)
    right = angle - np.radians(150)
    points = [
        (x2 * scale, y2 * scale),
        ((x2 + head * np.cos(left)) * scale, (y2 + head * np.sin(left)) * scale),
        ((x2 + head * np.cos(right)) * scale, (y2 + head * np.sin(right)) * scale),
    ]
    draw.polygon(points, fill=color)


def generate_icon() -> None:
    size = 512
    scale = 2
    width = height = size
    layer = Image.new("RGBA", (width * scale, height * scale), (0, 0, 0, 0))
    layer.alpha_composite(gradient_rgba(layer.size, rgb("#06101E"), rgb("#0D2A4B"), "diag"))
    dot_grid(layer, scale, width, height, 40, (124, 176, 230), 22, 1.2, 20, 20)
    add_glow(layer, scale, 256, 250, 210, 220, BLUE, 50, 70)
    add_glow(layer, scale, 180, 130, 150, 160, TEAL, 38, 70)

    draw = ImageDraw.Draw(layer, "RGBA")
    # Subtle network ticks behind the shield.
    nodes = [(76, 372), (420, 128), (440, 388), (104, 112)]
    for index, (nx, ny) in enumerate(nodes):
        tx, ty = (256, 250)
        draw.line((nx * scale, ny * scale, tx * scale, ty * scale), fill=(120, 168, 220, 26),
                  width=max(1, int(2 * scale)))
        draw.ellipse(((nx - 5) * scale, (ny - 5) * scale, (nx + 5) * scale, (ny + 5) * scale),
                     fill=(117, 225, 209, 150))

    draw_shield(layer, scale, 256, 252, 304, 348)

    # Rounded-square clip for the icon.
    mask = Image.new("L", layer.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, width * scale - 1, height * scale - 1),
                                          radius=108 * scale, fill=255)
    layer.putalpha(mask)
    outline = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    ImageDraw.Draw(outline).rounded_rectangle((7 * scale, 7 * scale, (width - 7) * scale, (height - 7) * scale),
                                              radius=102 * scale, outline=(161, 205, 245, 44),
                                              width=max(1, int(1.6 * scale)))
    layer.alpha_composite(outline)
    save(layer, (size, size), "icon.png")


def generate_banner() -> None:
    width, height = 1280, 640
    scale = 2
    layer = base_background(width, height, scale)

    # Atmosphere.
    add_glow(layer, scale, 1030, 270, 430, 360, BLUE, 55, 120)
    add_glow(layer, scale, 1090, 430, 280, 260, TEAL, 40, 110)
    add_glow(layer, scale, 90, 610, 330, 180, TEAL, 28, 120)

    # Subtle dot grid on the right and centre.
    overlay = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    dot_grid(overlay, scale, width, height, 44, (134, 178, 230), 18, 1.2, 30, 24)
    # Fade the grid out towards the left so the copy stays clean.
    fade = Image.new("L", layer.size, 255)
    fade_draw = ImageDraw.Draw(fade)
    for x in range(0, 640, 4):
        alpha = int(255 * max(0.0, min(1.0, (x - 80) / 480)))
        fade_draw.line((x * scale, 0, x * scale, height * scale), fill=alpha, width=4 * scale)
    overlay.putalpha(Image.composite(overlay.getchannel("A"), Image.new("L", layer.size, 0), fade))
    layer.alpha_composite(overlay)

    # Orbit rings behind the emblem.
    draw = ImageDraw.Draw(layer, "RGBA")
    for radius, alpha in ((305, 26), (360, 18), (430, 11)):
        draw.ellipse(((1010 - radius) * scale, (315 - radius) * scale, (1010 + radius) * scale,
                      (315 + radius) * scale), outline=(130, 185, 246, alpha), width=int(1.5 * scale))
    for angle_deg in (15, 115, 205, 300):
        angle = np.radians(angle_deg)
        px = 1010 + 305 * np.cos(angle)
        py = 315 + 260 * np.sin(angle)
        draw.ellipse(((px - 4) * scale, (py - 4) * scale, (px + 4) * scale, (py + 4) * scale),
                     fill=TEAL + (205,))

    # Network lines on the right.
    nodes = [(1204, 120), (1180, 560), (770, 140), (820, 560), (1238, 330)]
    for index, (nx, ny) in enumerate(nodes):
        draw.line((nx * scale, ny * scale, 1010 * scale, 315 * scale), fill=(121, 170, 226, 30),
                  width=int(1.4 * scale))
        draw.ellipse(((nx - 4) * scale, (ny - 4) * scale, (nx + 4) * scale, (ny + 4) * scale),
                     outline=(137, 224, 219, 170), width=int(1.4 * scale))

    draw_shield(layer, scale, 1010, 315, 300, 366)
    # Shield badge.
    rounded(draw, (898, 532, 1122, 582), 25, scale, fill=(7, 19, 34, 226), outline=(74, 124, 168, 120), width=1.2)
    center_text(draw, 1010, 543, "APPLICATION-LAYER SHIELD", font(SANS_SEMI, 15.5, scale), (176, 224, 238, 255), scale)

    # Left copy.
    eyebrow = font(SANS_SEMI, 18, scale)
    draw_spaced_text(draw, scale, 76, 76, "PAPER 1.21.1   /   CONNECTION + PACKET DEFENSE", eyebrow, (91, 220, 203, 255), 2.0)

    title_font_size = 82.0
    title_font = font(SANS_BOLD, title_font_size, scale)
    while text_width(draw, "AegisPacketShield", title_font) / scale > 660:
        title_font_size -= 2
        title_font = font(SANS_BOLD, title_font_size, scale)
    first_width = gradient_text(layer, scale, (72, 118), "Aegis", title_font, TEXT, TEXT)
    gradient_text(layer, scale, (72 + first_width, 118), "PacketShield", title_font, (91, 236, 196), (91, 160, 255))

    draw = ImageDraw.Draw(layer, "RGBA")
    rounded(draw, (76, 226, 194, 232), 3, scale, fill=TEAL + (255,))

    tagline = font(SANS_SEMI, 30, scale)
    draw.text((76 * scale, 256 * scale), "Stop packet exploits and connection floods", font=tagline, fill=TEXT + (255,))
    draw.text((76 * scale, 296 * scale), "before Minecraft ever sees them.", font=tagline, fill=(208, 224, 242, 255))

    body = font(SANS, 20, scale)
    draw.text((76 * scale, 358 * scale), "Proxy-aware client IPs  ·  adaptive anti-bot  ·  34 packet limits",
              font=body, fill=(158, 182, 209, 255))

    chips = ["Zero dependencies", "Velocity / BungeeCord", "Adaptive rate limits", "Public operator API"]
    chip_font = font(SANS_SEMI, 16.5, scale)
    chip_x = 76.0
    chip_y = 420.0
    for index, label in enumerate(chips):
        chip_width = text_width(draw, label, chip_font) / scale + 48
        rounded(draw, (chip_x, chip_y, chip_x + chip_width, chip_y + 38), 19, scale,
                fill=(11, 27, 47, 224), outline=(47, 79, 112, 170), width=1.2)
        dot_color = TEAL if index % 2 == 0 else BLUE
        draw.ellipse(((chip_x + 16) * scale, (chip_y + 15) * scale, (chip_x + 24) * scale, (chip_y + 23) * scale),
                     fill=dot_color + (255,))
        draw.text(((chip_x + 32) * scale, (chip_y + 8) * scale), label, font=chip_font, fill=(219, 232, 247, 255))
        chip_x += chip_width + 12

    draw.text((76 * scale, 548 * scale), "AegisPacketShield 2.24.0", font=font(SANS_SEMI, 18, scale),
              fill=(160, 183, 209, 255))
    draw.text((76 * scale, 578 * scale), "github.com/YaroslavPetrushenko/AegisPacketShield", font=font(MONO, 15.5, scale),
              fill=(103, 199, 208, 255))
    save(layer, (width, height), "banner.png")


def generate_status_demo() -> None:
    width, height = 1280, 720
    scale = 2
    layer = base_background(width, height, scale)
    add_glow(layer, scale, 120, 80, 360, 220, BLUE, 46, 110)
    add_glow(layer, scale, 1100, 650, 360, 220, TEAL, 30, 120)
    dot_grid(layer, scale, width, height, 46, (122, 166, 218), 14, 1.1, 26, 22)

    draw = ImageDraw.Draw(layer, "RGBA")
    draw_spaced_text(draw, scale, 70, 54, "LIVE PROTECTION REPORT", font(SANS_SEMI, 17, scale), (88, 222, 204, 255), 2.4)
    draw.text((68 * scale, 86 * scale), "Know what your shield stopped.", font=font(SANS_BOLD, 48, scale), fill=TEXT + (255,))
    draw.text((70 * scale, 146 * scale), "One command. The counters that matter while an attack is in progress.",
              font=font(SANS, 21, scale), fill=(161, 184, 210, 255))

    # Terminal window.
    card = (70, 198, 1210, 626)
    shadow = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    ImageDraw.Draw(shadow).rounded_rectangle((card[0] * scale, (card[1] + 12) * scale, card[2] * scale, (card[3] + 12) * scale),
                                             radius=22 * scale, fill=(0, 0, 0, 150))
    layer.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(28 * scale)))
    draw = ImageDraw.Draw(layer, "RGBA")
    rounded(draw, card, 22, scale, fill=(7, 18, 33, 250), outline=(40, 72, 106, 200), width=1.4)
    # Title bar.
    draw.line((card[0] * scale, 244 * scale, card[2] * scale, 244 * scale), fill=(33, 59, 88, 210),
              width=int(1.2 * scale))
    for index, dot_color in enumerate(((255, 106, 112), (255, 193, 84), (55, 205, 150))):
        cx = card[0] + 30 + index * 22
        draw.ellipse(((cx - 6) * scale, 215 * scale, (cx + 6) * scale, 227 * scale), fill=dot_color + (255,))
    draw.text(((card[0] + 108) * scale, 208 * scale), "Console  /  /aps status", font=font(SANS_SEMI, 15.5, scale),
              fill=(151, 175, 202, 255))
    draw.text(((card[2] - 132) * scale, 209 * scale), "PAPER 1.21.1", font=font(MONO, 13.5, scale),
              fill=(93, 134, 168, 255))

    mono = font(MONO, 20, scale)
    mono_bold = font(MONO_BOLD, 20, scale)
    lines: list[tuple[str, tuple[int, ...], bool]] = [
        ("> aps status", (105, 231, 205), True),
        ("[AegisPacketShield] Protection status", (235, 243, 253), True),
        ("  TPS: 20.00 | Online: 42 | Active sessions: 42", (164, 187, 213), False),
        ("  Protection: enabled | Attack mode: no | Panic: no", (164, 187, 213), False),
        ("  Connections: 1284 accepted, 379 rejected (IP: 84, rate: 121, attack: 174, capacity: 0)", (164, 187, 213), False),
        ("  Frames: 84210 processed, 37 limit violations, 22 dropped by the global limit", (164, 187, 213), False),
        ("  Packets: 31984 inspected, 9 rate violations, 4 payload violations", (164, 187, 213), False),
        ("  IP blocks: 3 listed, 12 tracked, 2 auto-blocks", (164, 187, 213), False),
        ("  Config generation: 3.", (112, 139, 168), False),
    ]
    y = 264.0
    for text, color_value, bold in lines:
        selected_font = mono_bold if bold else mono
        color_to_use = color_value if not text.startswith("  Connections:") else (203, 220, 240)
        draw.text(((card[0] + 32) * scale, y * scale), text, font=selected_font, fill=color_to_use + (255,))
        y += 30.0 if text != "> aps status" else 36.0
    # Status chips inside the footer of the card.
    draw.line((card[0] * scale, 584 * scale, card[2] * scale, 584 * scale), fill=(30, 55, 83, 200),
              width=int(1.0 * scale))
    draw.text(((card[0] + 32) * scale, 597 * scale),
              "Attack mode rejected 174 new connections before a decoder was allocated.",
              font=font(SANS, 16.5, scale), fill=(129, 195, 198, 255))

    # Footer pills.
    pills = ["PRE-DECODER FRAME GUARD", "34 PACKET LIMITS", "PERSISTENT IP BLOCKS", "ZERO DEPENDENCIES"]
    pill_font = font(SANS_SEMI, 14.5, scale)
    pill_x = 70.0
    for index, label in enumerate(pills):
        pill_width = text_width(draw, label, pill_font) / scale + 44
        dot_color = TEAL if index % 2 == 0 else BLUE
        rounded(draw, (pill_x, 662, pill_x + pill_width, 696), 17, scale,
                fill=(9, 23, 42, 220), outline=(42, 72, 104, 175), width=1.0)
        draw.ellipse(((pill_x + 16) * scale, 676 * scale, (pill_x + 24) * scale, 684 * scale),
                     fill=dot_color + (255,))
        draw.text(((pill_x + 32) * scale, 670 * scale), label, font=pill_font, fill=(188, 208, 230, 255))
        pill_x += pill_width + 12
    save(layer, (width, height), "status-demo.png")


def generate_architecture() -> None:
    width, height = 1280, 720
    scale = 2
    layer = base_background(width, height, scale)
    add_glow(layer, scale, 130, 120, 350, 230, BLUE, 40, 110)
    add_glow(layer, scale, 1120, 610, 380, 220, TEAL, 28, 120)
    dot_grid(layer, scale, width, height, 48, (122, 166, 218), 12, 1.1, 24, 22)

    draw = ImageDraw.Draw(layer, "RGBA")
    draw_spaced_text(draw, scale, 60, 46, "HOW IT WORKS", font(SANS_SEMI, 17, scale), (88, 222, 204, 255), 2.4)
    draw.text((58 * scale, 78 * scale), "Three layers. One protected pipeline.", font=font(SANS_BOLD, 46, scale),
              fill=TEXT + (255,))
    draw.text((60 * scale, 140 * scale), "Connection admission, frame filtering and packet inspection happen in that order.",
              font=font(SANS, 20.5, scale), fill=(161, 184, 210, 255))

    mono_label = font(SANS_SEMI, 12.5, scale)
    box_fill = (11, 27, 47, 246)
    accent_fill = (12, 35, 57, 252)

    # TCP accept.
    rounded(draw, (50, 254, 178, 342), 18, scale, fill=box_fill, outline=(52, 88, 124, 220), width=1.4)
    center_text(draw, 114, 276, "TCP", font(SANS_BOLD, 23, scale), TEXT + (255,), scale)
    center_text(draw, 114, 305, "accept", font(SANS, 16.5, scale), (143, 173, 203, 255), scale)
    arrow(draw, scale, 184, 298, 210, 298, (108, 160, 210, 255), 2.2, 9)

    # Connection guard.
    rounded(draw, (216, 228, 452, 368), 20, scale, fill=accent_fill, outline=TEAL + (170,), width=1.8)
    draw.ellipse((234 * scale, 247 * scale, 244 * scale, 257 * scale), fill=TEAL + (255,))
    draw.text((252 * scale, 239 * scale), "CONNECTION GUARD", font=font(SANS_SEMI, 19, scale), fill=TEXT + (255,))
    guard_items = ["IP blocklist + whitelist", "Per-IP rate & burst buckets", "IPv6 /64 grouping", "Global budget → attack mode"]
    item_font = font(SANS, 14.5, scale)
    for index, item in enumerate(guard_items):
        iy = 276 + index * 21
        draw.ellipse((236 * scale, (iy + 6) * scale, (242 * scale), (iy + 12) * scale), fill=(110, 220, 205, 230))
        draw.text((252 * scale, iy * scale), item, font=item_font, fill=(178, 199, 222, 255))
    draw.text((216 * scale, 386 * scale), "runs before Minecraft's pipeline exists", font=font(SANS, 14, scale),
              fill=(115, 144, 174, 255))

    # Rejected branch.
    arrow(draw, scale, 314, 372, 314, 500, (255, 122, 137, 210), 2.2, 9)
    rounded(draw, (196, 506, 486, 590), 18, scale, fill=(43, 19, 31, 238), outline=RED + (150,), width=1.5)
    draw.text((218 * scale, 519 * scale), "REJECTED BEFORE DECODER", font=font(SANS_SEMI, 17, scale), fill=(255, 179, 188, 255))
    draw.text((218 * scale, 547 * scale), "No decoder, player object or Minecraft handler allocated.", font=font(SANS, 13.5, scale),
              fill=(226, 172, 181, 255))

    # Paper pipeline container.
    rounded(draw, (496, 212, 1236, 446), 24, scale, fill=(8, 20, 36, 225), outline=(51, 88, 124, 190), width=1.4)
    draw_spaced_text(draw, scale, 520, 227, "PAPER PIPELINE", mono_label, (126, 160, 194, 255), 1.8)
    draw.text((1162 * scale, 226 * scale), "Netty channel", font=font(SANS, 13, scale), fill=(100, 130, 160, 255))
    arrow(draw, scale, 454, 298, 504, 298, (108, 160, 210, 255), 2.2, 9)

    def pipeline_box(x1: int, label: str, sub: str, accent: bool, top: int, bottom: int, box_width: int) -> None:
        outline = (TEAL + (165,)) if accent else (56, 93, 130, 230)
        fill = (12, 34, 56, 252) if accent else box_fill
        rounded(draw, (x1, top, x1 + box_width, bottom), 16, scale, fill=fill, outline=outline, width=1.5 if accent else 1.2)
        center_text(draw, x1 + box_width / 2, top + (21 if accent else 17), label,
                    font(SANS_SEMI, 16.5 if accent else 15.5, scale), TEXT + (255,), scale)
        center_text(draw, x1 + box_width / 2, top + (50 if accent else 44), sub, font(SANS, 11.5, scale),
                    (139, 173, 204, 255) if not accent else (139, 222, 212, 255), scale)

    pipeline_box(512, "Splitter", "frame length", False, 278, 376, 76)
    arrow(draw, scale, 588, 326, 602, 326, (108, 160, 210, 255), 1.8, 7)
    pipeline_box(602, "Pre-zlib", "compressed caps", True, 260, 394, 122)
    arrow(draw, scale, 724, 326, 738, 326, (108, 160, 210, 255), 1.8, 7)
    pipeline_box(738, "Decompress", "network zlib", False, 278, 376, 92)
    arrow(draw, scale, 830, 326, 844, 326, (108, 160, 210, 255), 1.8, 7)
    pipeline_box(844, "Frame guard", "size · rates", True, 260, 394, 128)
    arrow(draw, scale, 972, 326, 986, 326, (108, 160, 210, 255), 1.8, 7)
    pipeline_box(986, "Decode", "codec", False, 278, 376, 76)
    arrow(draw, scale, 1062, 326, 1076, 326, (108, 160, 210, 255), 1.8, 7)
    pipeline_box(1076, "Packet guard", "34 limits · payload", True, 260, 394, 144)

    # Vanilla handler below.
    arrow(draw, scale, 1133, 396, 1120, 504, (108, 160, 210, 255), 2.2, 9)
    rounded(draw, (1026, 508, 1214, 576), 17, scale, fill=box_fill, outline=(52, 88, 124, 220), width=1.4)
    center_text(draw, 1120, 525, "Vanilla handler", font(SANS_SEMI, 17.5, scale), TEXT + (255,), scale)
    center_text(draw, 1120, 551, "after all shield checks", font(SANS, 12.0, scale), (137, 164, 192, 255), scale)

    # Callouts below the pipeline.
    notes = [
        (498, 610, "1", "Pre-zlib caps run before decompression; frame guard runs before packet decoding."),
        (498, 644, "2", "Packet guard sees decoded packets before the vanilla handler."),
        (498, 678, "3", "Every rejection is counted and available in /aps status."),
    ]
    number_font = font(MONO_BOLD, 13, scale)
    for x, y, number, note in notes:
        draw.ellipse(((x - 10) * scale, (y + 2) * scale, (x + 14) * scale, (y + 26) * scale), fill=(17, 44, 68, 255))
        center_text(draw, x + 2, y + 5, number, number_font, (112, 226, 211, 255), scale)
        draw.text(((x + 28) * scale, y * scale), note, font=font(SANS, 16, scale), fill=(155, 178, 204, 255))

    save(layer, (width, height), "architecture.png")


if __name__ == "__main__":
    generate_icon()
    generate_banner()
    generate_status_demo()
    generate_architecture()
