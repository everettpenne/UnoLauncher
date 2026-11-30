#!/usr/bin/env python3
"""Builds Uno Pixel (app/src/main/res/font/uno_pixel.ttf), Uno's own chunky pixel display face.

Every glyph is drawn here, as a 5 x 7 bitmap. Each bitmap pixel becomes a 2 x 2 block of cells and the whole glyph is then thickened by one
cell to the right and down, so strokes are three cells thick and the counters stay one cell open: a heavy, blocky letter with a pixel's
steps. Capitals, figures and the punctuation a clock, a date and a short headline need; small letters draw as capitals.

    python3 scripts/make-uno-pixel-font.py        (needs fontTools: pip install fonttools)
"""
import os
from fontTools.fontBuilder import FontBuilder
from fontTools.pens.ttGlyphPen import TTGlyphPen

G = {
    '0': '01110 10001 10011 10101 11001 10001 01110', '1': '010 110 010 010 010 010 111',
    '2': '01110 10001 00001 00010 00100 01000 11111', '3': '11110 00001 00001 01110 00001 00001 11110',
    '4': '00010 00110 01010 10010 11111 00010 00010', '5': '11111 10000 11110 00001 00001 10001 01110',
    '6': '00110 01000 10000 11110 10001 10001 01110', '7': '11111 00001 00010 00100 01000 01000 01000',
    '8': '01110 10001 10001 01110 10001 10001 01110', '9': '01110 10001 10001 01111 00001 00010 01100',
    'A': '01110 10001 10001 11111 10001 10001 10001', 'B': '11110 10001 10001 11110 10001 10001 11110',
    'C': '01110 10001 10000 10000 10000 10001 01110', 'D': '11100 10010 10001 10001 10001 10010 11100',
    'E': '11111 10000 10000 11110 10000 10000 11111', 'F': '11111 10000 10000 11110 10000 10000 10000',
    'G': '01110 10001 10000 10111 10001 10001 01111', 'H': '10001 10001 10001 11111 10001 10001 10001',
    'I': '111 010 010 010 010 010 111', 'J': '00111 00010 00010 00010 00010 10010 01100',
    'K': '10001 10010 10100 11000 10100 10010 10001', 'L': '10000 10000 10000 10000 10000 10000 11111',
    'M': '10001 11011 10101 10101 10001 10001 10001', 'N': '10001 11001 10101 10011 10001 10001 10001',
    'O': '01110 10001 10001 10001 10001 10001 01110', 'P': '11110 10001 10001 11110 10000 10000 10000',
    'Q': '01110 10001 10001 10001 10101 10010 01101', 'R': '11110 10001 10001 11110 10100 10010 10001',
    'S': '01111 10000 10000 01110 00001 00001 11110', 'T': '11111 00100 00100 00100 00100 00100 00100',
    'U': '10001 10001 10001 10001 10001 10001 01110', 'V': '10001 10001 10001 10001 10001 01010 00100',
    'W': '10001 10001 10001 10101 10101 11011 10001', 'X': '10001 10001 01010 00100 01010 10001 10001',
    'Y': '10001 10001 01010 00100 00100 00100 00100', 'Z': '11111 00001 00010 00100 01000 10000 11111',
    ':': '0 1 1 0 1 1 0', '.': '0 0 0 0 0 1 1', ',': '00 00 00 00 00 01 10', '-': '000 000 000 111 000 000 000',
    '!': '1 1 1 1 1 0 1', '?': '01110 10001 00001 00010 00100 00000 00100', "'": '1 1 0 0 0 0 0',
    '/': '00001 00001 00010 00100 01000 10000 10000', '%': '11001 11010 00010 00100 01000 01011 10011',
    '+': '00000 00100 00100 11111 00100 00100 00000', '°': '0110 1001 1001 0110 0000 0000 0000',
    '(': '01 10 10 10 10 10 01', ')': '10 01 01 01 01 01 10', '&': '01100 10010 10100 01000 10101 10010 01101',
    '#': '01010 01010 11111 01010 11111 01010 01010', '@': '01110 10001 10111 10101 10111 10000 01110',
    '=': '0000 0000 1111 0000 1111 0000 0000', '*': '00000 10101 01110 11111 01110 10101 00000',
    '"': '101 101 000 000 000 000 000', '<': '0001 0010 0100 1000 0100 0010 0001', '>': '1000 0100 0010 0001 0010 0100 1000',
    '_': '11111 00000 00000 00000 00000 00000 00000'[::-1],
}
G['_'] = '00000 00000 00000 00000 00000 00000 11111'
NAMES = {':': 'colon', '.': 'period', ',': 'comma', '-': 'hyphen', '!': 'exclam', '?': 'question', "'": 'quotesingle', '/': 'slash',
         '%': 'percent', '+': 'plus', '°': 'degree', '(': 'parenleft', ')': 'parenright', '&': 'ampersand', '#': 'numbersign', '@': 'at',
         '=': 'equal', '*': 'asterisk', '"': 'quotedbl', '<': 'less', '>': 'greater', '_': 'underscore',
         '0': 'zero', '1': 'one', '2': 'two', '3': 'three', '4': 'four', '5': 'five', '6': 'six', '7': 'seven', '8': 'eight', '9': 'nine'}
CELL = 56            # font units a cell
ROWS = 15            # 7 pixels x 2, plus the cell the thickening adds
GAP = 2              # cells between glyphs
SPACE = 6            # cells a space is wide


def cells(bitmap):
    rows = bitmap.split()
    w = len(rows[0])
    grid = [[False] * (2 * w + 1) for _ in range(ROWS)]
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == '1':
                for dy in range(3):
                    for dx in range(3):
                        grid[2 * y + dy][2 * x + dx] = True
    return grid


def draw(grid):
    """One rectangle for each run of cells in a row, each a hair taller than its row so stacked rows overlap and never show a seam."""
    pen = TTGlyphPen(None)
    for y, row in enumerate(grid):
        x = 0
        while x < len(row):
            if not row[x]:
                x += 1
                continue
            start = x
            while x < len(row) and row[x]:
                x += 1
            top = (ROWS - y) * CELL
            bottom = (ROWS - y - 1) * CELL - (4 if y < ROWS - 1 and any(grid[y + 1][start:x]) else 0)
            pen.moveTo((start * CELL, bottom)); pen.lineTo((start * CELL, top)); pen.lineTo((x * CELL, top)); pen.lineTo((x * CELL, bottom)); pen.closePath()
    glyph = pen.glyph()
    return glyph


def main():
    out = os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'app', 'src', 'main', 'res', 'font', 'uno_pixel.ttf')
    order, cmap, glyphs, metrics = ['.notdef', 'space'], {32: 'space', 0xA0: 'space'}, {}, {}
    empty = TTGlyphPen(None).glyph()
    glyphs['.notdef'] = draw(cells('11111 10001 10001 10001 10001 10001 11111')); metrics['.notdef'] = (13 * CELL, 0)
    glyphs['space'] = empty; metrics['space'] = (SPACE * CELL, 0)
    for ch, bitmap in G.items():
        name = NAMES.get(ch, ch)
        grid = cells(bitmap)
        glyphs[name] = draw(grid)
        metrics[name] = ((len(grid[0]) + GAP) * CELL, 0)
        order.append(name)
        cmap[ord(ch)] = name
        if ch.isalpha():
            cmap[ord(ch.lower())] = name
    cmap[0x2019] = 'quotesingle'; cmap[0x2013] = 'hyphen'; cmap[0x2014] = 'hyphen'; cmap[0x2212] = 'hyphen'
    fb = FontBuilder(1000, isTTF=True)
    fb.setupGlyphOrder(order)
    fb.setupCharacterMap(cmap)
    fb.setupGlyf(glyphs)
    for g in glyphs.values():
        if g.numberOfContours > 0:
            g.flags[0] |= 0x40            # contours overlap on purpose
    fb.setupHorizontalMetrics(metrics)
    fb.setupHorizontalHeader(ascent=ROWS * CELL + 60, descent=-140)
    fb.setupNameTable({'familyName': 'Uno Pixel', 'styleName': 'Regular'})
    fb.setupOS2(sTypoAscender=ROWS * CELL + 60, sTypoDescender=-140, sTypoLineGap=0, usWinAscent=ROWS * CELL + 60, usWinDescent=140,
                sCapHeight=ROWS * CELL, sxHeight=ROWS * CELL, usWeightClass=800)
    fb.setupPost()
    fb.save(out)
    print(out, os.path.getsize(out), 'bytes,', len(order), 'glyphs')


if __name__ == '__main__':
    main()
