"""Draws the logic-card icons of the wiring editor: 10 icons of 16x16 in CardType order from COMPARE on."""
import os
from PIL import Image, ImageDraw

OUT = os.path.join(os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
                   "src/main/resources/assets/chemicaladdon/textures/gui/controller_icons.png")
LIGHT, GOLD, DARK, RED, GREEN = "#f3e6cf", "#e4b45c", "#150d0a", "#ff5a3c", "#8fe06a"


def compare(d):
    d.line([(4, 3), (11, 7), (4, 11)], LIGHT, 2)
    d.line([(4, 14), (11, 14)], GOLD, 2)


def gate_and(d):
    d.line([(3, 3), (3, 12)], LIGHT, 2)
    d.line([(3, 3), (8, 3)], LIGHT, 2)
    d.line([(3, 12), (8, 12)], LIGHT, 2)
    d.arc([4, 3, 12, 13], -90, 90, LIGHT, 2)
    d.line([(13, 8), (15, 8)], RED, 2)


def gate_or(d):
    d.arc([-4, 2, 5, 13], -65, 65, LIGHT, 2)
    d.line([(3, 3), (8, 4), (12, 8), (8, 12), (3, 13)], LIGHT, 2)
    d.line([(13, 8), (15, 8)], RED, 2)


def gate_not(d):
    d.line([(3, 3), (3, 13), (10, 8), (3, 3)], LIGHT, 2)
    d.ellipse([10, 6, 14, 10], outline=RED, width=1)


def latch(d):
    d.arc([5, 2, 11, 10], 180, 360, LIGHT, 2)
    d.rectangle([3, 7, 13, 14], GOLD)
    d.rectangle([7, 9, 9, 12], DARK)


def timer(d):
    d.ellipse([2, 2, 14, 14], outline=LIGHT, width=2)
    d.line([(8, 5), (8, 8)], RED, 2)
    d.line([(8, 8), (11, 9)], RED, 2)


def sequence(d):
    for i, c in enumerate((GREEN, GOLD, LIGHT)):
        d.rectangle([2 + i * 4, 2 + i * 4, 6 + i * 4, 5 + i * 4], c)
    d.line([(4, 7), (4, 9)], LIGHT)
    d.line([(8, 11), (8, 13)], LIGHT)


def switch(d):
    d.rectangle([3, 10, 13, 13], GOLD)
    d.line([(8, 10), (12, 3)], LIGHT, 2)
    d.ellipse([11, 1, 14, 4], RED)


def torch(d):
    d.rectangle([7, 7, 8, 14], GOLD)
    d.rectangle([6, 3, 9, 6], RED)


def redstone_in(d):
    torch(d)
    d.line([(0, 10), (4, 10)], LIGHT)
    d.line([(2, 8), (4, 10), (2, 12)], LIGHT)


def redstone_out(d):
    torch(d)
    d.line([(11, 10), (15, 10)], LIGHT)
    d.line([(13, 8), (15, 10), (13, 12)], LIGHT)


icons = [compare, gate_and, gate_or, gate_not, latch, timer, sequence, switch, redstone_in, redstone_out]
sheet = Image.new("RGBA", (16 * len(icons), 16))
for i, draw in enumerate(icons):
    icon = Image.new("RGBA", (16, 16))
    d = ImageDraw.Draw(icon)
    d.fontmode = "1"
    draw(d)
    solid = icon.split()[3].point(lambda a: 255 if a else 0)
    shadow = Image.new("RGBA", (16, 16), DARK)
    for dx, dy in ((-1, 0), (1, 0), (0, -1), (0, 1)):
        moved = Image.new("L", (16, 16))
        moved.paste(solid, (dx, dy))
        layer = Image.new("RGBA", sheet.size)
        layer.paste(shadow, (i * 16, 0), moved)
        sheet = Image.alpha_composite(sheet, layer)
    layer = Image.new("RGBA", sheet.size)
    layer.paste(icon, (i * 16, 0), solid)
    sheet = Image.alpha_composite(sheet, layer)
os.makedirs(os.path.dirname(OUT), exist_ok=True)
sheet.save(OUT)
