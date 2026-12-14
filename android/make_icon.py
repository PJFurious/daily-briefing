from PIL import Image, ImageDraw

SIZES = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
S = 768  # draw large, then downscale


def lerp(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def make():
    top, bottom = (124, 58, 237), (13, 148, 136)  # purple -> teal (app accents)
    grad = Image.new("RGB", (S, S))
    gd = ImageDraw.Draw(grad)
    for y in range(S):
        gd.line([(0, y), (S, y)], fill=lerp(top, bottom, y / (S - 1)))
    mask = Image.new("L", (S, S), 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, S - 1, S - 1], radius=int(S * 0.23), fill=255)
    icon = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    icon.paste(grad, (0, 0), mask)

    d = ImageDraw.Draw(icon)
    # newspaper page
    x0, y0, x1, y1 = int(S * .22), int(S * .22), int(S * .78), int(S * .78)
    d.rounded_rectangle([x0, y0, x1, y1], radius=int(S * .06), fill=(255, 255, 255, 245))
    ink = (17, 24, 39, 255)
    m = int(S * .07)
    # headline bar
    d.rounded_rectangle([x0 + m, y0 + m, x1 - m, y0 + m + int(S * .07)], radius=int(S * .02), fill=ink)
    # picture block
    py = y0 + m + int(S * .12)
    d.rounded_rectangle([x0 + m, py, x0 + int(S * .27), py + int(S * .17)], radius=int(S * .02), fill=(13, 148, 136, 255))
    # text lines
    lx = x0 + int(S * .31)
    for i in range(3):
        yy = py + i * int(S * .065)
        d.rounded_rectangle([lx, yy, x1 - m, yy + int(S * .03)], radius=int(S * .015), fill=(156, 163, 175, 255))
    for i in range(2):
        yy = py + int(S * .22) + i * int(S * .065)
        d.rounded_rectangle([x0 + m, yy, x1 - m - (int(S * .1) if i else 0), yy + int(S * .03)], radius=int(S * .015), fill=(156, 163, 175, 255))
    return icon


if __name__ == "__main__":
    base = make()
    for name, px in SIZES.items():
        base.resize((px, px), Image.LANCZOS).save(f"res/mipmap-{name}/ic_launcher.png")
    base.resize((512, 512), Image.LANCZOS).save("icon_preview.png")
