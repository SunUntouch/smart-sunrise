"""Draws the store graphics: framed screenshots for Google Play (1080x1920), the icon, the feature graphic and the
picture that GitHub shows when the repository is linked somewhere.

Usage: python tools/store_frames.py <font.ttf>

Google Play takes no picture that is more than twice as high as wide, which the plain screenshots are. Reads the
pictures that store_screenshots.py took and writes to docs/store/play/<locale>. The icon (512x512) and the feature
graphic (1024x500) go to app/fastlane/metadata/android/<locale>/images and repeat the shapes of docs/icon.svg. The link
picture (1280x640) goes to docs/store/social-preview.png. The font is Roboto, for example from an emulator: adb pull /system/fonts/Roboto-Regular.ttf
"""
import pathlib
import sys

from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
SIZE = WIDTH, HEIGHT = 1080, 1920
PHONE_WIDTH = 690
PHONE_TOP = 330
BEZEL = 16
RADIUS = 64
SMOOTH = 3  # corners are drawn this much larger, then scaled down
SKY = [(0.0, (22, 20, 52)), (0.5, (106, 32, 58)), (1.0, (226, 110, 52))]
HEADLINES = {
    "en-US": {
        "1_alarm": "Wake up with\nyour own sunrise",
        "2_list": "All your alarms\nat a glance",
        "3_editor": "Light and sound,\njust as you like them",
        "4_world": "Day and night\naround the world",
        "5_timer": "Timer and stopwatch\nincluded",
        "6_widgets": "The next alarm\non your home screen",
    },
    "de-DE": {
        "1_alarm": "Wach werden mit\ndeinem Sonnenaufgang",
        "2_list": "Alle Wecker\nauf einen Blick",
        "3_editor": "Licht und Klang,\nwie du sie magst",
        "4_world": "Tag und Nacht\nrund um die Welt",
        "5_timer": "Timer und Stoppuhr\nsind dabei",
        "6_widgets": "Der nächste Wecker\nauf dem Startbildschirm",
    },
}


def gradient(size, stops):
    """Runs from top to bottom through [stops], pairs of a place from 0 to 1 and a color."""
    column = Image.new("RGB", (1, size[1]))
    for y in range(size[1]):
        place = y / (size[1] - 1)
        for (low, start), (high, end) in zip(stops, stops[1:]):
            if low <= place <= high:
                share = (place - low) / (high - low)
                column.putpixel((0, y), tuple(round(a + (b - a) * share) for a, b in zip(start, end)))
                break
    return column.resize(size)


def rounded(size, radius):
    mask = Image.new("L", (size[0] * SMOOTH, size[1] * SMOOTH))
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, mask.width - 1, mask.height - 1), radius * SMOOTH, fill=255)
    return mask.resize(size, Image.LANCZOS)


def framed(picture, headline, font):
    """The phone runs out of the picture at the bottom, so that its content stays large enough to read."""
    canvas = gradient(SIZE, SKY)
    ImageDraw.Draw(canvas).multiline_text((WIDTH / 2, PHONE_TOP / 2 + 10), headline, font=font, fill="white",
                                          anchor="mm", align="center", spacing=14)
    screen = picture.resize((PHONE_WIDTH, round(picture.height * PHONE_WIDTH / picture.width)), Image.LANCZOS)
    left = (WIDTH - PHONE_WIDTH) // 2
    case = (screen.width + 2 * BEZEL, screen.height + 2 * BEZEL)
    canvas.paste((8, 8, 12), (left - BEZEL, PHONE_TOP), rounded(case, RADIUS + BEZEL))
    canvas.paste(screen, (left, PHONE_TOP + BEZEL), rounded(screen.size, RADIUS))
    return canvas


def sunrise(size, unit, center, horizon):
    """The sun of the app icon; [unit] is one unit of its 108 wide drawing, [horizon] the height of the ground."""
    big = (size[0] * SMOOTH, size[1] * SMOOTH)
    unit, center, horizon = unit * SMOOTH, center * SMOOTH, round(horizon * SMOOTH)
    canvas = gradient(big, [(0.0, (29, 27, 75)), (0.55 * horizon / big[1], (122, 46, 110)),
                            (horizon / big[1], (244, 118, 74)), (1.0, (244, 118, 74))])
    draw = ImageDraw.Draw(canvas)
    radius = round(18 * unit)
    disc = Image.new("L", big)
    ImageDraw.Draw(disc).pieslice((center - radius, horizon - radius, center + radius, horizon + radius), 180, 360, fill=255)
    glow = Image.new("RGB", big)
    glow.paste(gradient((big[0], radius), [(0.0, (255, 226, 154)), (1.0, (255, 165, 61))]), (0, horizon - radius))
    canvas.paste(glow, (0, 0), disc)
    for x1, y1, x2, y2 in ((0, -24, 0, -32), (-17, -17, -22.5, -22.5), (17, -17, 22.5, -22.5)):
        ends = [(center + x * unit, horizon + y * unit) for x, y in ((x1, y1), (x2, y2))]
        draw.line(ends, fill=(255, 210, 122), width=round(4 * unit))
        for x, y in ends:
            draw.ellipse((x - 2 * unit, y - 2 * unit, x + 2 * unit, y + 2 * unit), fill=(255, 210, 122))
    draw.rectangle((0, horizon, big[0], big[1]), fill=(42, 20, 50))
    return canvas.resize(size, Image.LANCZOS)


def social(font_path):
    """The link picture. GitHub wants 1280x640 and may cut the edges, so nothing important lies within 40 pixels of them."""
    canvas = sunrise((1280, 640), 7, 1010, 500)
    draw = ImageDraw.Draw(canvas)
    draw.text((80, 190), "Smart Sunrise", font=ImageFont.truetype(font_path, 108), fill="white", anchor="lm")
    draw.multiline_text((84, 330), "An Android alarm clock that wakes you\nwith light and gentle sound",
                        font=ImageFont.truetype(font_path, 38), fill=(255, 226, 154), anchor="lm", spacing=14)
    draw.text((84, 570), "Open source  ·  No ads  ·  No internet permission", font=ImageFont.truetype(font_path, 32),
              fill=(236, 214, 226), anchor="lm")
    return canvas


def main():
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    font = ImageFont.truetype(sys.argv[1], 76)
    icon = sunrise((512, 512), 512 / 72, 256, 50 * 512 / 72)
    feature = sunrise((1024, 500), 7, 780, 400)
    ImageDraw.Draw(feature).multiline_text((70, 215), "Smart\nSunrise", font=ImageFont.truetype(sys.argv[1], 110),
                                           fill="white", anchor="lm", spacing=10)
    social(sys.argv[1]).save(ROOT / "docs/store/social-preview.png", optimize=True)
    for locale, headlines in HEADLINES.items():
        images = ROOT / "app/fastlane/metadata/android" / locale / "images"
        icon.save(images / "icon.png", optimize=True)
        feature.save(images / "featureGraphic.png", optimize=True)
        target = ROOT / "docs/store/play" / locale
        target.mkdir(parents=True, exist_ok=True)
        for name, headline in headlines.items():
            source = ROOT / "app/fastlane/metadata/android" / locale / "images/phoneScreenshots" / f"{name}.png"
            framed(Image.open(source).convert("RGB"), headline, font).save(target / f"{name}.png", optimize=True)
            print(f"{locale} {name}")


if __name__ == "__main__":
    main()
