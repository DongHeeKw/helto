"""Render a synthetic, silent two-player tracking fixture to standard output.

python3 tools/player-drill.py | ffmpeg -f rawvideo -pixel_format bgra -video_size 960x540 \
    -framerate 20 -i - -pix_fmt yuv420p -c:v libx264 player-drill.mp4
Requires pycairo on a little-endian host. No input footage.
"""

import math
import sys

import cairo


def color(hex_rgb):
    ctx.set_source_rgb(*(int(hex_rgb[i:i+2], 16) / 255 for i in (0, 2, 4)))


def line(a, b, width, shade):
    color(shade)
    ctx.set_line_width(width)
    ctx.move_to(*a)
    ctx.line_to(*b)
    ctx.stroke()


def rect(x, y, width, height, shade):
    color(shade)
    ctx.rectangle(x, y, width, height)
    ctx.fill()


def dot(x, y, radius, shade):
    color(shade)
    ctx.arc(x, y, radius, 0, math.tau)
    ctx.fill()


def text(x, y, value, size, shade):
    color(shade)
    ctx.set_font_size(size)
    ctx.move_to(x, y)
    ctx.show_text(value)


def player(x, feet, jersey, number, phase):
    ctx.save()
    ctx.translate(x, feet - 284)
    skin = "ae714f"
    dark = "192134"
    stride = math.sin(phase)
    ctx.save()
    ctx.translate(0, 284)
    ctx.scale(1, .13)
    dot(0, 0, 64, "98744e")
    ctx.restore()
    line((0, 17), (0, 61), 23, skin)
    dot(0, 21, 20, skin)
    dot(0, 14, 20, "27202a")
    for sign in (-1, 1):
        ankle = sign * (24 + 8 * stride)
        line((sign * 29, 63), (sign * 50, 108), 17, skin)
        line((sign * 50, 108), (sign * (43 - 5 * stride), 147), 15, skin)
        line((sign * 17, 167), (ankle, 266), 21, skin)
        line((ankle, 242), (ankle, 270), 20, "f8f0df")
        line((sign * 14, 142), (sign * 18, 185), 34, dark)
        line((ankle, 275), (ankle + sign * 14, 276), 16, dark)
    line((0, 82), (0, 119), 74, jersey)
    rect(-34, 90, 68, 57, jersey)
    rect(-34, 135, 68, 4, "fff6de")
    text(-12, 115, number, 38, "ffffff")
    ctx.restore()


def render(t):
    rect(0, 0, 960, 540, "22354a")
    for x in range(0, 960, 80):
        rect(x, 0, 2, 210, "33475b")
    rect(0, 0, 960, 67, "121d2a")
    text(24, 44, "helto.", 31, "d0f65c")
    text(163, 41, "SYNTHETIC     /     SPACING DRILL", 19, "dce8ee")
    text(788, 41, "6 m  ×  6 m", 21, "d0f65c")
    rect(0, 190, 960, 350, "c59a68")
    for x in range(-20, 21):
        line((480 + x * 25, 190), (480 + x * 50, 540), 1, "ad8355")
    # Four white dots delimit the projected practice square.
    corners = [(210, 230), (750, 230), (895, 503), (65, 503)]
    for i, p in enumerate(corners):
        line(p, corners[i-1], 5, "fff9de")
        dot(*p, 11, "fff9de")
    player(336 + 72 * math.sin(t * 1.2), 410, "2a62b8", "7", 5 * t)
    player(622 + 64 * math.cos(t * 1.2), 433, "b83632", "3", 5 * t + 1)


if __name__ == "__main__":
    surface = cairo.ImageSurface(cairo.FORMAT_ARGB32, 960, 540)
    ctx = cairo.Context(surface)
    ctx.set_line_cap(cairo.LINE_CAP_ROUND)
    ctx.select_font_face("DejaVu Sans", cairo.FONT_SLANT_NORMAL, cairo.FONT_WEIGHT_BOLD)
    for index in range(120):
        render(index / 20)
        sys.stdout.buffer.write(surface.get_data())
