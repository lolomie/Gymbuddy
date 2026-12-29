"""Check the GYM.OS text colors against each intended background."""
from pathlib import Path


def luminance(rgb):
    def linear(channel):
        c = channel / 255
        return c / 12.92 if c <= .04045 else ((c + .055) / 1.055) ** 2.4

    return sum(linear(v) * weight for v, weight in zip(
        bytes.fromhex(rgb), [.2126, .7152, .0722]))


def ratio(a, b):
    lo, hi = sorted((luminance(a), luminance(b)))
    return (hi + .05) / (lo + .05)


folder = Path("app/src/main/java/de/gymos")
source = (folder / "Shell.kt").read_text() + (folder / "Scenarios.kt").read_text() + (folder / "AccentPalettes.kt").read_text()
groups = [
    ("Coach", ["17210F", "263317"], ["D8F872"], 7),
    ("Dark", ["F2F5EF", "B5BFB4", "D8F872", "A8B8FF"], ["101310", "1C221C", "263025"], 4.5),
    ("Light", ["162012", "4F5D4D", "3B5C09", "334594"], ["F5F7F1", "FFFFFF", "E6EDDD"], 4.5),
]
for name, text, backgrounds, threshold in groups:
    for color in text + backgrounds:
        assert color in source or (color == "FFFFFF" and "Color.White" in source)
    for color in text:
        minimum = min(ratio(color, surface) for surface in backgrounds)
        print(f"{name} #{color} minimum {minimum:.2f} to 1")
        assert minimum >= threshold
