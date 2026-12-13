"""Render Cat's bundled optical backdrops. Requires NumPy and Pillow."""

from pathlib import Path

import numpy as np
from PIL import Image


WIDTH, HEIGHT = 660, 1440
X, Y = np.meshgrid(np.linspace(0, 1, WIDTH), np.linspace(0, 1, HEIGHT))
OUTPUT = Path(__file__).resolve().parents[1] / "app/src/main/res/drawable-nodpi"


def gaussian(distance, width):
    return np.exp(-0.5 * (distance / width) ** 2)


def light(rgb, color, weight):
    return rgb + (np.array(color) - rgb) * np.clip(weight[..., None], 0, 1)


def render(dark):
    base = (16, 20, 33) if dark else (208, 219, 244)
    blue = (67, 93, 150) if dark else (82, 145, 225)
    highlight = (186, 212, 255) if dark else (255, 255, 255)
    shade = (8, 11, 19) if dark else (98, 120, 171)
    rgb = np.broadcast_to(base, (*X.shape, 3)).astype(np.float32).copy()
    rgb = light(rgb, (33, 40, 61) if dark else (239, 241, 252), gaussian(Y - 0.46, 0.29) * 0.88)
    rgb = light(rgb, blue, gaussian(X - 0.88, 0.28) * gaussian(Y - 0.26, 0.27) * 0.25)
    rgb = light(rgb, shade, gaussian(X + 0.15, 0.43) * gaussian(Y - 0.16, 0.23) * 0.46)

    def ribbon(curve, width, intensity, focus, facing):
        nonlocal rgb
        distance = (Y - curve) * facing
        side = 0.5 + 0.5 * np.tanh(distance / 0.0035)
        shine = 0.28 + 0.72 * gaussian(X - focus, 0.34)
        rgb = light(rgb, shade, gaussian(distance + width * 0.30, width * 0.40) * intensity * 0.42)
        rgb = light(rgb, blue, side * gaussian(distance - width * 0.29, width * 0.54) * intensity * 0.76)
        rgb = light(rgb, highlight, side * gaussian(distance - width * 0.12, width * 0.14)
                    * shine * intensity * (0.32 if dark else 0.60))
        rgb = light(rgb, highlight, gaussian(distance, 0.0016) * shine * intensity * (0.52 if dark else 0.86))
        rgb = light(rgb, highlight, gaussian(distance, 0.0062) * shine * intensity * 0.16)

    ribbon(0.31 - 0.28 * X + 0.105 * np.sin(2.6 * X - 0.13), 0.12, 0.82, 0.12, -1)
    ribbon(0.25 - 0.38 * X + 0.145 * X ** 2, 0.085, 0.92, 0.28, -1)
    ribbon(0.89 - 0.24 * X - 0.12 * np.sin(1.7 * X), 0.15, 0.88, 0.78, 1)
    ribbon(1.11 - 0.26 * X - 0.17 * np.sin(2.30 * X), 0.17, 0.94, 0.61, 1)
    ribbon(1.07 - 0.175 * X - 0.083 * np.sin(2.55 * X), 0.16, 0.92, 0.75, 1)
    return Image.fromarray(np.uint8(np.clip(rgb, 0, 255)))


if __name__ == "__main__":
    OUTPUT.mkdir(parents=True, exist_ok=True)
    for theme in ("light", "dark"):
        render(theme == "dark").save(OUTPUT / f"glass_{theme}.webp", quality=89, method=6)
