#!/usr/bin/env python3
"""drsconnect desktop: ventana principal + widgets de escritorio (QtQuick, vidrio con blur de picom).

  main.py              ventana principal
  main.py --widgets    solo los widgets de escritorio (se quedan al fondo)
  main.py --all        ventana + widgets
  --fake               datos de muestra (sin agente)
"""
import os
import sys
from pathlib import Path

# render por software: da alfa real (vidrio translúcido) también en NVIDIA/X11; con QT_QUICK_BACKEND= vacío usa la GPU
os.environ.setdefault("QT_QUICK_BACKEND", "software")

try:
    from PySide6.QtCore import QCoreApplication, QTimer, QUrl
except ImportError:
    sys.exit("Falta PySide6: python3 -m venv .venv && .venv/bin/pip install -r requirements.txt")
from PySide6.QtGui import QGuiApplication, QSurfaceFormat
from PySide6.QtQml import QQmlApplicationEngine
from PySide6.QtQuick import QQuickWindow

from backend import Backend

HERE = Path(__file__).resolve().parent
WIDGET_POS = {"phone": (-40 - 300, 372), "activity": (-40 - 300, 372 + 188 + 18)}  # desde la esquina sup. derecha


def set_x11_type(win, kind, below=True):
    """Tipo de ventana + estados X11 (sticky, sin barra de tareas; DESKTOP = al fondo)."""
    try:
        from Xlib import Xatom, display
        d = display.Display()
        w = d.create_resource_object("window", int(win.winId()))
        a = d.intern_atom
        w.change_property(a("_NET_WM_WINDOW_TYPE"), Xatom.ATOM, 32, [a("_NET_WM_WINDOW_TYPE_" + kind)])
        st = [a("_NET_WM_STATE_STICKY"), a("_NET_WM_STATE_SKIP_TASKBAR"), a("_NET_WM_STATE_SKIP_PAGER"),
              a("_NET_WM_STATE_BELOW" if below and not os.environ.get("DRSCONNECT_RAISE") else "_NET_WM_STATE_ABOVE")]
        w.change_property(a("_NET_WM_STATE"), Xatom.ATOM, 32, st)
        w.change_property(a("_NET_WM_DESKTOP"), Xatom.CARDINAL, 32, [0xFFFFFFFF])
        d.flush()
        d.close()
    except Exception as e:  # noqa: BLE001
        print("x11:", e, file=sys.stderr)


def main():
    args = set(sys.argv[1:])
    widgets_only = "--widgets" in args
    want_widgets = widgets_only or "--all" in args
    QCoreApplication.setApplicationName("drsconnect")
    fmt = QSurfaceFormat()
    fmt.setAlphaBufferSize(8)
    QSurfaceFormat.setDefaultFormat(fmt)
    QQuickWindow.setDefaultAlphaBuffer(True)
    app = QGuiApplication(sys.argv[:1] + (["--page", sys.argv[sys.argv.index("--page") + 1]] if "--page" in sys.argv[:-1] else []))
    app.setQuitOnLastWindowClosed(not widgets_only)

    backend = Backend(fake="--fake" in args, fakecam="--fakecam" in args)
    engine = QQmlApplicationEngine()
    engine.addImportPath(str(HERE / "qml"))
    engine.rootContext().setContextProperty("backend", backend)

    main_win = None
    if not widgets_only:
        engine.load(QUrl.fromLocalFile(str(HERE / "qml/Main.qml")))
        main_win = engine.rootObjects()[0] if engine.rootObjects() else None
        if main_win is None:
            return 1

    if want_widgets:
        screen = app.primaryScreen().geometry()
        for name, (dx, y) in WIDGET_POS.items():
            n = len(engine.rootObjects())
            engine.load(QUrl.fromLocalFile(str(HERE / f"qml/widgets/{name.capitalize()}Widget.qml")))
            objs = engine.rootObjects()
            if len(objs) <= n:
                continue
            w = objs[-1]
            w.setX(screen.x() + screen.width() + dx)
            w.setY(screen.y() + y)
            set_x11_type(w, "NORMAL" if os.environ.get("DRSCONNECT_RAISE") else "DESKTOP")
            if main_win is not None:
                w.activated.connect(lambda mw=main_win: (mw.show(), mw.raise_(), mw.requestActivate()))
    # recuadro de la webcam (ffplay sin marco, lo gestiona el backend): arriba a la derecha
    sc = app.primaryScreen().geometry()
    backend.preview_anchor = (sc.x() + sc.width() - 24, sc.y() + 44)
    app.aboutToQuit.connect(backend._stop_preview)
    if not engine.rootObjects():
        return 1
    if "--snap" in args:  # vuelca cada ventana a PNG (verificación sin depender del escritorio)
        out = Path(sys.argv[sys.argv.index("--snap") + 1])
        out.mkdir(parents=True, exist_ok=True)

        def snap():
            from PySide6.QtGui import QColor
            for i, o in enumerate(engine.rootObjects()):
                o.setColor(QColor("#1c3a6e"))  # fondo opaco de muestra: el vidrio se ve sobre algo
                o.grabWindow().save(str(out / f"win{i}.png"))
            app.quit()
        def prep():
            for o in engine.rootObjects():
                o.update()
            QTimer.singleShot(800, snap)
        QTimer.singleShot(2500, prep)
    return app.exec()


if __name__ == "__main__":
    sys.exit(main())
