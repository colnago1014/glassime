"""生成磨砂键盘的按键音和启动图标，不依赖任何外部素材。"""
import math
import struct
import wave
import os
import random

from PIL import Image, ImageDraw

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")


def make_click_wav(path):
    sr = 44100
    n = int(sr * 0.055)
    rng = random.Random(7)
    samples = []
    for i in range(n):
        t = i / sr
        attack = min(1.0, t / 0.0012)          # 1.2ms 起音，避免爆音
        body = math.exp(-t / 0.008)            # 8ms 衰减
        tone = 0.55 * math.sin(2 * math.pi * 1750 * t) + 0.2 * math.sin(2 * math.pi * 3400 * t)
        noise = (rng.random() * 2 - 1) * 0.35 * math.exp(-t / 0.003)
        value = (tone + noise) * body * attack
        samples.append(max(-1.0, min(1.0, value * 0.5)))

    # 结尾淡出 3ms，防止咔哒
    fade = int(sr * 0.003)
    for i in range(fade):
        idx = n - fade + i
        samples[idx] *= (fade - i) / fade

    with wave.open(path, "wb") as wav:
        wav.setnchannels(1)
        wav.setsampwidth(2)
        wav.setframerate(sr)
        wav.writeframes(b"".join(struct.pack("<h", int(s * 32767)) for s in samples))
    print("wav:", path, os.path.getsize(path), "bytes")


def make_icon(size, path):
    scale = 8
    s = size * scale
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))

    # 竖直渐变底 + 圆角遮罩
    grad = Image.new("RGBA", (s, s))
    top = (91, 168, 232)
    bottom = (43, 108, 176)
    for y in range(s):
        k = y / (s - 1)
        r = int(top[0] + (bottom[0] - top[0]) * k)
        g = int(top[1] + (bottom[1] - top[1]) * k)
        b = int(top[2] + (bottom[2] - top[2]) * k)
        ImageDraw.Draw(grad).line([(0, y), (s, y)], fill=(r, g, b, 255))

    mask = Image.new("L", (s, s), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, s - 1, s - 1], radius=int(s * 0.24), fill=255)
    img.paste(grad, (0, 0), mask)

    draw = ImageDraw.Draw(img)

    # 顶部一道高光，玻璃感
    gloss = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).rounded_rectangle(
        [int(s * 0.06), int(s * 0.055), int(s * 0.94), int(s * 0.42)],
        radius=int(s * 0.16), fill=(255, 255, 255, 34))
    img.alpha_composite(gloss)

    # 三排小键帽
    rows = [
        (0.28, [(0.20, 0.30), (0.36, 0.46), (0.52, 0.62), (0.68, 0.80)]),
        (0.44, [(0.20, 0.36), (0.42, 0.58), (0.64, 0.80)]),
        (0.60, [(0.20, 0.62), (0.68, 0.80)]),
    ]
    key_r = int(s * 0.035)
    for y, row in rows:
        for x0, x1 in row:
            draw.rounded_rectangle(
                [int(s * x0), int(s * y), int(s * x1), int(s * (y + 0.088))],
                radius=key_r, fill=(255, 255, 255, 235))

    # 键帽底部阴影，压出立体感
    shade = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    ImageDraw.Draw(shade).rounded_rectangle(
        [int(s * 0.02), int(s * 0.68), int(s * 0.98), int(s * 0.99)],
        radius=int(s * 0.20), fill=(0, 0, 0, 26))
    img.alpha_composite(shade)

    img.resize((size, size), Image.LANCZOS).save(path)
    print("icon:", path)


if __name__ == "__main__":
    raw = os.path.join(RES, "raw")
    os.makedirs(raw, exist_ok=True)
    make_click_wav(os.path.join(raw, "key_click.wav"))

    for folder, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                         ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144),
                         ("mipmap-xxxhdpi", 192)]:
        d = os.path.join(RES, folder)
        os.makedirs(d, exist_ok=True)
        make_icon(size, os.path.join(d, "ic_launcher.png"))
