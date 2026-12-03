"""Render the Play Store asset set in the Phoenix design system.

The artwork comes from `brand/play-store/art/`. Everything else is drawn here with
the bundled brand fonts and the exact Phoenix colour tokens, so the output is
reproducible and free of external services.

Output, all in `brand/play-store/`:

- `app-icon-512.png` (Play Console high-res icon, 512x512, no alpha)
- `feature-graphic-1024x500.png` (Play Console feature graphic)
- `phone-1-*.png` ... `phone-8-*.png` (1080x1920 phone screenshots, one per feature)
- `tablet-7-*.png` (1200x1920, seven-inch tablet screenshots)
- `tablet-10-*.png` (1600x2560, ten-inch tablet screenshots)

The phone and tablet panels are promotional panels built from brand art and
copy. They are not screenshots of the running app and must not be presented as
such; pair them with real device captures in the listing. `PLAY_LISTING.md`
holds the listing copy that matches these panels.
"""

from __future__ import annotations

import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
ART = os.path.join(ROOT, "brand", "play-store", "art")
OUT = os.path.join(ROOT, "brand", "play-store")
FONTS = os.path.join(
    ROOT, "android", "core", "designsystem", "src", "main", "res", "font"
)

# Phoenix tokens, kept in sync with core/designsystem/theme/Color.kt.
CANVAS = (8, 8, 8)
SURFACE = (20, 20, 20)
TEXT_PRIMARY = (245, 242, 237)
TEXT_SECONDARY = (140, 137, 140)
EMBER = (255, 106, 43)
HEAT = (240, 68, 56)
FLARE = (255, 194, 71)

# One family only, matching the app: Hanken Grotesk.
DISPLAY = "hanken_grotesk_extrabold.ttf"
TITLE = "hanken_grotesk_bold.ttf"
BODY = "hanken_grotesk_regular.ttf"
LABEL = "hanken_grotesk_semibold.ttf"

SIZE_PHONE = (1080, 1920)
SIZE_TABLET_7 = (1200, 1920)
SIZE_TABLET_10 = (1600, 2560)

BASE_WIDTH = 1080


def font(name: str, size: int) -> ImageFont.FreeTypeFont:
    return ImageFont.truetype(os.path.join(FONTS, name), max(12, size))


def load(name: str) -> Image.Image:
    return Image.open(os.path.join(ART, name)).convert("RGB")


def cover(
    image: Image.Image,
    size: tuple[int, int],
    focus_x: float = 0.5,
    focus_y: float = 0.5,
) -> Image.Image:
    """Crop to fill `size` without distorting, biased by a 0..1 focal point."""
    target_w, target_h = size
    width, height = image.size
    scale = max(target_w / width, target_h / height)
    resized = image.resize(
        (max(1, int(width * scale + 0.5)), max(1, int(height * scale + 0.5))),
        Image.LANCZOS,
    )
    left = int((resized.width - target_w) * max(0.0, min(1.0, focus_x)))
    top = int((resized.height - target_h) * max(0.0, min(1.0, focus_y)))
    return resized.crop((left, top, left + target_w, top + target_h))


def vertical_scrim(
    image: Image.Image,
    start_fraction: float,
    strength: float,
    color: tuple[int, int, int] = CANVAS,
    from_bottom: bool = True,
) -> Image.Image:
    """Blend a linear scrim toward `color` over part of the image."""
    width, height = image.size
    layer = Image.new("RGB", (width, height), color)
    mask = Image.new("L", (width, height), 0)
    draw = ImageDraw.Draw(mask)
    start = height * start_fraction
    span = max(1.0, height - start)
    for y in range(height):
        distance = (y - start) if from_bottom else ((height - 1 - y) - start)
        progress = max(0.0, min(1.0, distance / span))
        alpha = int(255 * strength * progress**1.5)
        draw.line([(0, y), (width, y)], fill=alpha)
    return Image.composite(layer, image, mask)


def side_scrim(image: Image.Image, strength: float = 0.95) -> Image.Image:
    """Blend a left-to-right scrim so headline copy stays legible."""
    width, height = image.size
    layer = Image.new("RGB", (width, height), CANVAS)
    mask = Image.new("L", (width, height), 0)
    draw = ImageDraw.Draw(mask)
    span = width * 0.62
    for x in range(width):
        progress = 1.0 - (x / span)
        alpha = int(255 * strength * max(0.0, min(1.0, progress)) ** 1.2)
        draw.line([(x, 0), (x, height)], fill=alpha)
    return Image.composite(layer, image, mask)


def flatten(
    image: Image.Image,
    color: tuple[int, int, int] = CANVAS,
    amount: float = 0.35,
) -> Image.Image:
    """Dim an image so type drawn on top always wins."""
    layer = Image.new("RGB", image.size, color)
    return Image.blend(image, layer, max(0.0, min(1.0, amount)))


def wrap(
    draw: ImageDraw.ImageDraw,
    text: str,
    typeface: ImageFont.FreeTypeFont,
    max_width: int,
) -> list[str]:
    lines: list[str] = []
    current = ""
    for word in text.split():
        trial = f"{current} {word}".strip()
        if draw.textlength(trial, font=typeface) <= max_width:
            current = trial
        else:
            if current:
                lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines


def accent_bar(width: int, height: int) -> Image.Image:
    """Ember-to-heat bar used under every headline."""
    bar = Image.new("RGB", (width, height))
    draw = ImageDraw.Draw(bar)
    for x in range(width):
        mix = x / max(1, width - 1)
        draw.line(
            [(x, 0), (x, height)],
            fill=(
                int(EMBER[0] + (HEAT[0] - EMBER[0]) * mix),
                int(EMBER[1] + (HEAT[1] - EMBER[1]) * mix),
                int(EMBER[2] + (HEAT[2] - EMBER[2]) * mix),
            ),
        )
    return bar


def tracked(text: str) -> str:
    """Pseudo-tracking for the mono eyebrow labels."""
    return " ".join(text)


def mark_canvas(art: Image.Image, size: tuple[int, int], scale: float) -> Image.Image:
    """Brand-mark panel: the icon art centered on canvas above an ember glow."""
    canvas = Image.new("RGB", size, CANVAS)
    glow = Image.new("RGB", size, CANVAS)
    glow_draw = ImageDraw.Draw(glow)
    center_x, center_y = size[0] // 2, int(size[1] * 0.38)
    radius = int(size[0] * 0.44)
    glow_draw.ellipse(
        [center_x - radius, center_y - radius, center_x + radius, center_y + radius],
        fill=(96, 28, 16),
    )
    canvas = Image.blend(
        canvas, glow.filter(ImageFilter.GaussianBlur(int(130 * scale))), 0.8
    )
    mark_width = int(size[0] * 0.56)
    mark = art.convert("RGB").resize((mark_width, mark_width), Image.LANCZOS)
    # The generated icon has a near-black backdrop; drop it so only the wing
    # composites over the glow and no square edge shows.
    alpha = mark.convert("L").point(
        lambda value: 0 if value < 24 else min(255, (value - 24) * 6)
    )
    canvas.paste(
        mark, ((size[0] - mark_width) // 2, center_y - mark_width // 2), alpha
    )
    return canvas


def render_icon() -> Image.Image:
    size = (512, 512)
    canvas = cover(load("icon-mark.jpg"), size)
    return flatten(canvas, CANVAS).convert("RGB")


def render_feature_graphic() -> Image.Image:
    size = (1024, 500)
    canvas = side_scrim(cover(load("feature-hero.jpg"), size))
    draw = ImageDraw.Draw(canvas)

    draw.text((64, 104), tracked("STRENGTH OS"), font=font(LABEL, 22), fill=FLARE)
    draw.text((64, 142), "HYPERTROPHY", font=font(DISPLAY, 96), fill=TEXT_PRIMARY)
    canvas.paste(accent_bar(190, 8), (66, 266))
    draw.text(
        (64, 302),
        "Train. Track. Triumph.",
        font=font(TITLE, 34),
        fill=TEXT_SECONDARY,
    )
    draw.text(
        (64, 352),
        "On-device AI form coaching. Offline-first planning. Private by design.",
        font=font(BODY, 26),
        fill=TEXT_SECONDARY,
    )
    return canvas


PANELS: list[dict] = [
    {
        "file": "phone-1-coach.png",
        "eyebrow": "AI COACH",
        "headline": "Count every rep. Correct every rep.",
        "body": "33-landmark pose detection runs on the phone. Rep counts, range of motion, and tempo, with no camera frame leaving the device.",
        "art": "coach-figure.jpg",
        "focus_x": 0.5,
        "focus_y": 0.32,
    },
    {
        "file": "phone-2-form.png",
        "eyebrow": "FORM CHECK",
        "headline": "Cues while you lift, not after.",
        "body": "Exercise-aware fault rules flag depth, knee tracking, torso lean, and lockout, then prioritise the one fix that matters.",
        "art": "coach-figure.jpg",
        "flip": True,
        "focus_x": 0.4,
        "focus_y": 0.5,
    },
    {
        "file": "phone-3-sets.png",
        "eyebrow": "SETS AND REST",
        "headline": "Every set logged. Every rest timed.",
        "body": "Automatic set and rest detection, tempo targets such as 3-1-1, and a rest timer that follows you across the app.",
        "art": "ember-ring.jpg",
        "focus_x": 0.5,
        "focus_y": 0.45,
    },
    {
        "file": "phone-4-planner.png",
        "eyebrow": "PLANNER",
        "headline": "Build it once. Train it every week.",
        "body": "Templates, a weekly planner, ranked substitutions, and smart rescheduling that fits missed sessions around recovery.",
        "art": "feature-hero.jpg",
        "focus_x": 0.55,
        "focus_y": 0.5,
    },
    {
        "file": "phone-5-calendar.png",
        "eyebrow": "CALENDAR",
        "headline": "Every week, planned.",
        "body": "Week, month, and agenda views over the same schedule, with explicit rest days and completed days that stay locked.",
        "art": "heatmap-grid.jpg",
        "focus_x": 0.5,
        "focus_y": 0.42,
        "dim": 0.58,
    },
    {
        "file": "phone-6-squad.png",
        "eyebrow": "SQUAD",
        "headline": "Train together, wherever you are.",
        "body": "Private groups with invite codes, live workout status, group chat, workout invitations, and a host-led shared session.",
        "art": "icon-mark.jpg",
        "mark": True,
    },
    {
        "file": "phone-7-challenges.png",
        "eyebrow": "CHALLENGES",
        "headline": "Streaks, badges, battles.",
        "body": "Group challenges and goals, head-to-head battles, weekly rankings, and one timeline of every milestone you hit.",
        "art": "feature-hero.jpg",
        "flip": True,
        "focus_x": 0.3,
        "focus_y": 0.38,
    },
    {
        "file": "phone-8-progress.png",
        "eyebrow": "PROGRESS",
        "headline": "Proof, not vibes.",
        "body": "Personal records, estimated 1RM trends, a 90-day consistency heatmap, and a front and back muscle recovery map.",
        "art": "coach-figure.jpg",
        "flip": True,
        "focus_x": 0.62,
        "focus_y": 0.4,
    },
]

PANELS_BY_FILE = {panel["file"]: panel for panel in PANELS}

TABLET_7 = ["phone-4-planner.png", "phone-6-squad.png", "phone-8-progress.png"]
TABLET_10 = ["phone-1-coach.png", "phone-5-calendar.png", "phone-8-progress.png"]


def slug_of(filename: str) -> str:
    name = os.path.splitext(filename)[0]
    for prefix in ("phone-", "tablet-7-", "tablet-10-"):
        if name.startswith(prefix):
            name = name[len(prefix):]
    return name.split("-", 1)[1] if name[:1].isdigit() else name


def render_panel(panel: dict, size: tuple[int, int]) -> Image.Image:
    scale = size[0] / BASE_WIDTH
    art = load(panel["art"])
    if panel.get("flip"):
        art = art.transpose(Image.FLIP_LEFT_RIGHT)
    if panel.get("mark"):
        canvas = mark_canvas(art, size, scale)
    else:
        canvas = cover(art, size, panel.get("focus_x", 0.5), panel.get("focus_y", 0.5))
        canvas = flatten(canvas, CANVAS, panel.get("dim", 0.35))
        canvas = vertical_scrim(canvas, 0.28, 0.995, CANVAS, from_bottom=True)
        canvas = vertical_scrim(canvas, 0.86, 0.85, CANVAS, from_bottom=False)
    draw = ImageDraw.Draw(canvas)

    margin = int(96 * scale)
    max_text_width = size[0] - margin * 2

    eyebrow_font = font(LABEL, int(34 * scale))
    headline_font = font(DISPLAY, int(94 * scale))
    body_font = font(BODY, int(40 * scale))

    headline_lines = wrap(draw, panel["headline"], headline_font, max_text_width)
    body_lines = wrap(draw, panel["body"], body_font, max_text_width)

    eyebrow_gap = int(52 * scale)
    headline_line_height = int(headline_font.size * 1.12)
    body_line_height = int(body_font.size * 1.45)
    headline_gap = int(44 * scale)
    bar_height = max(6, int(10 * scale))
    bar_gap = int(42 * scale)

    block_height = (
        eyebrow_gap
        + len(headline_lines) * headline_line_height
        + headline_gap
        + bar_height
        + bar_gap
        + len(body_lines) * body_line_height
    )
    y = size[1] - margin - block_height

    draw.text((margin, y), tracked(panel["eyebrow"]), font=eyebrow_font, fill=FLARE)
    y += eyebrow_gap
    for line in headline_lines:
        draw.text((margin, y), line, font=headline_font, fill=TEXT_PRIMARY)
        y += headline_line_height
    y += headline_gap
    canvas.paste(accent_bar(int(148 * scale), bar_height), (margin, y))
    y += bar_height + bar_gap
    for line in body_lines:
        draw.text((margin, y), line, font=body_font, fill=TEXT_SECONDARY)
        y += body_line_height

    # Wordmark stays top-left so every panel is attributable in a carousel.
    draw.text(
        (margin, margin),
        tracked("HYPERTROPHY"),
        font=font(LABEL, int(26 * scale)),
        fill=TEXT_SECONDARY,
    )
    return canvas


def main() -> None:
    os.makedirs(OUT, exist_ok=True)
    render_icon().save(os.path.join(OUT, "app-icon-512.png"), "PNG")
    render_feature_graphic().save(
        os.path.join(OUT, "feature-graphic-1024x500.png"), "PNG"
    )

    for panel in PANELS:
        render_panel(panel, SIZE_PHONE).save(
            os.path.join(OUT, panel["file"]), "PNG"
        )

    for index, filename in enumerate(TABLET_7, start=1):
        panel = PANELS_BY_FILE[filename]
        target = os.path.join(OUT, f"tablet-7-{index}-{slug_of(filename)}.png")
        render_panel(panel, SIZE_TABLET_7).save(target, "PNG")

    for index, filename in enumerate(TABLET_10, start=1):
        panel = PANELS_BY_FILE[filename]
        target = os.path.join(OUT, f"tablet-10-{index}-{slug_of(filename)}.png")
        render_panel(panel, SIZE_TABLET_10).save(target, "PNG")

    print("wrote Play Store assets to", OUT)


if __name__ == "__main__":
    main()
