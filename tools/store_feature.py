"""The Play feature graphic (1024x500) per locale, in the brand blue of the framed screenshots.

python3 tools/store_feature.py  ->  fastlane/metadata/android/<locale>/images/featureGraphic.png
"""
import os
import sys

from PIL import Image, ImageDraw

sys.path.insert(0, os.path.dirname(__file__))
import store_frames as sf  # noqa: E402

TEXT = {
    "de-DE": ("Der schnellste Weg.", "Richtig einsteigen · Sprint-Umstiege · Abkürzungs-Alarm"),
    "en-US": ("The fastest way.", "Board in the right spot · Sprint transfers · Shortcut alerts"),
}


def feature(locale):
    sf.W, sf.H = 1024, 500
    c = sf.brand_blue()
    sf.glow(c, 820, 260, 300, (120, 170, 255), 120)
    raw = os.path.join("fastlane", "metadata", "android", locale, "images", "phoneScreenshots-raw")
    back = Image.open(os.path.join(raw, "light-02-chart.png")).convert("RGB")
    front = Image.open(os.path.join(raw, "dark-08-live-trip.png")).convert("RGB")
    sf.place(c, sf.device(back, 200, r=26, bezel=7), 640, 70, angle=8, shadow=0.35)
    sf.place(c, sf.device(front, 220, r=28, bezel=8), 790, 110, angle=-6, shadow=0.45)
    d = ImageDraw.Draw(c)
    headline, line = TEXT[locale]
    d.text((60, 70), "Next Stop", font=sf.font(600, 30), fill=sf.LIME)
    text = headline.replace(" ", "\n", 1) if len(headline) > 16 else headline
    hf = sf.fit(text, 800, 84, 540)
    d.multiline_text((60, 120), text, font=hf, fill="white", spacing=4)
    bottom = d.multiline_textbbox((60, 120), text, font=hf, spacing=4)[3]
    lf = sf.font(600, 24)
    d.multiline_text((60, bottom + 40), sf.wrap(line.replace(" · ", "  ·  "), lf, 520), font=lf, fill=(220, 230, 255), spacing=8)
    return c


def main():
    for locale in TEXT:
        out = os.path.join("fastlane", "metadata", "android", locale, "images", "featureGraphic.png")
        feature(locale).save(out)
        print(out)


if __name__ == "__main__":
    main()
