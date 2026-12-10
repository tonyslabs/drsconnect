#!/usr/bin/env python3
"""Check the rendered ink centroid of Nerd Font icons in a 28 px box."""
import os
import sys
from pathlib import Path

os.environ['QT_QPA_PLATFORM'] = 'offscreen'
os.environ['QT_QUICK_BACKEND'] = 'software'

from PySide6.QtCore import QUrl
from PySide6.QtGui import QGuiApplication
from PySide6.QtQml import QQmlApplicationEngine
from PySide6.QtQuick import QQuickWindow
from shiboken6 import wrapInstance, getCppPointer

ROOT = Path(__file__).resolve().parents[1]
GLYPHS = '         '.split()
app = QGuiApplication(sys.argv)
engine = QQmlApplicationEngine()
engine.addImportPath(str(ROOT / 'qml'))
qml = '''import QtQuick
import QtQuick.Window
import "./qml"
Window {
    width: 28; height: 28; visible: true; color: "black"
    property alias glyph: icon.glyph
    Icon { id: icon; anchors.centerIn: parent; width: 28; height: 28; font.pixelSize: 18; color: "white" }
}'''
engine.loadData(qml.encode(), QUrl.fromLocalFile(str(ROOT / 'check.qml')))
if not engine.rootObjects():
    raise SystemExit('Could not load Icon.qml')
window = wrapInstance(getCppPointer(engine.rootObjects()[0])[0], QQuickWindow)
failed = False
for glyph in GLYPHS:
    window.setProperty('glyph', glyph)
    app.processEvents()
    window.update()
    app.processEvents()
    image = window.grabWindow()
    total = sx = sy = 0.0
    for y in range(image.height()):
        for x in range(image.width()):
            weight = image.pixelColor(x, y).redF()
            total += weight
            sx += (x + 0.5) * weight
            sy += (y + 0.5) * weight
    if not total:
        print(f'{glyph}: no ink rendered')
        failed = True
        continue
    dx, dy = sx / total - 14, sy / total - 14
    ok = abs(dx) <= 0.75 and abs(dy) <= 0.75
    print(f'{glyph}: dx={dx:+.2f} dy={dy:+.2f} {"PASS" if ok else "FAIL"}')
    failed |= not ok
sys.exit(1 if failed else 0)
