#!/usr/bin/env python3
"""Turn Bravura's metronome note glyphs into Android vector drawables.

All six glyphs share one coordinate system (font units, y flipped) so their
stems and heads keep the same musical scale on screen.
"""
import os
import sys
from fontTools.ttLib import TTFont
from fontTools.pens.svgPathPen import SVGPathPen
from fontTools.pens.transformPen import TransformPen
from fontTools.pens.boundsPen import BoundsPen

MUSESCORE_SRC = os.environ.get("MUSESCORE_SRC", os.path.expanduser("~/code/MuseScore"))
FONT = sys.argv[1] if len(sys.argv) > 1 else os.path.join(MUSESCORE_SRC, "fonts/bravura/Bravura.otf")
OUT = sys.argv[2] if len(sys.argv) > 2 else os.path.join(os.path.dirname(__file__), "..", "patches/android/res/drawable")

GLYPHS = [
    (0xE1D2, "ic_note_whole"),
    (0xE1D3, "ic_note_half"),
    (0xE1D5, "ic_note_quarter"),
    (0xE1D7, "ic_note_eighth"),
    (0xE1D9, "ic_note_16th"),
    (0xE1DB, "ic_note_32nd"),
]

# Rests sit mid-staff, not on the note baseline, so they get their own
# ink-tight viewport centred on both axes instead of the shared baseline.
RESTS = [
    (0xE4E5, "ic_rest_quarter"),
]
REST_PAD = 40

font = TTFont(FONT)
cmap = font.getBestCmap()
gs = font.getGlyphSet()

# Vertical extent of all glyphs: -138 (lowest ink) .. 1023 (top of the 32nd flag).
TOP = 1040
BOTTOM = -152
HEIGHT = TOP - BOTTOM
WIDTH = 600
# Baseline in the flipped (y down) coordinate system: glyph y=0 maps here.
BASELINE = TOP

def path_for(codepoint):
    name = cmap[codepoint]
    glyph = gs[name]
    bp = BoundsPen(gs)
    glyph.draw(bp)
    x0, y0, x1, y1 = bp.bounds
    # Centre the ink horizontally in the shared viewport.
    dx = (WIDTH - (x1 - x0)) / 2.0 - x0
    pen = SVGPathPen(gs)
    tpen = TransformPen(pen, (1, 0, 0, -1, dx, BASELINE))
    glyph.draw(tpen)
    return pen.getCommands()

def centered_path_for(codepoint):
    name = cmap[codepoint]
    glyph = gs[name]
    bp = BoundsPen(gs)
    glyph.draw(bp)
    x0, y0, x1, y1 = bp.bounds
    vw = int(x1 - x0) + 2 * REST_PAD
    vh = int(y1 - y0) + 2 * REST_PAD
    pen = SVGPathPen(gs)
    # output_y = (REST_PAD + y1) - glyph_y puts the ink top at REST_PAD.
    tpen = TransformPen(pen, (1, 0, 0, -1, REST_PAD - x0, REST_PAD + y1))
    glyph.draw(tpen)
    return pen.getCommands(), vw, vh


for cp, res in GLYPHS:
    d = path_for(cp)
    xml = f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from Bravura (SIL Open Font License 1.1), glyph U+{cp:04X}. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="20dp"
    android:height="41dp"
    android:viewportWidth="{WIDTH}"
    android:viewportHeight="{HEIGHT}">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{d}" />
</vector>
'''
    with open(f"{OUT}/{res}.xml", "w") as f:
        f.write(xml)
    print("wrote", res, len(d))

for cp, res in RESTS:
    d, vw, vh = centered_path_for(cp)
    # Keep the on-screen scale of the note glyphs: same 41dp height, width
    # follows the ink aspect ratio.
    w_dp = max(1, round(41 * vw / vh))
    xml = f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Generated from Bravura (SIL Open Font License 1.1), glyph U+{cp:04X}. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{w_dp}dp"
    android:height="41dp"
    android:viewportWidth="{vw}"
    android:viewportHeight="{vh}">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{d}" />
</vector>
'''
    with open(f"{OUT}/{res}.xml", "w") as f:
        f.write(xml)
    print("wrote", res, len(d), f"{w_dp}x41dp")
