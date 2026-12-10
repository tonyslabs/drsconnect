# drsconnect desktop

Interfaz de escritorio (QtQuick/PySide6) para la TUF: ventana principal con vidrio (blur de picom) y dos widgets de escritorio.

- `./run.sh start [--all|--widgets|--fake]` · `stop` · `restart` — por defecto ventana + widgets.
- Datos: socket admin del agente (`~/.config/drsconnect/admin.sock`), `tailscale status --json`, pid files de `drsconnect-cam`. Acciones: `drsconnect-cam`, `drsconnect-files`, `/ring`, `/send`, `/pair`. Nunca shell.
- Widgets: **Teléfono** (anillo de batería, estado, ruta) y **Actividad** (cámara/pantalla en vivo, últimos recibidos). Tipo X11 DESKTOP, al fondo, esquina superior derecha del monitor primario.
- Blur/esquinas: regla de picom por nombre de ventana (`drsconnect`, `drsconnect-widget-*`); ver `picom-rule.conf`.
- Pruebas: `python -m unittest discover -s tests`. Captura offscreen: `main.py --fake --all --snap DIR`.
- Requiere PySide6 ≥ 6.6 y python-xlib; usa el venv de qisland por defecto (`DRSCONNECT_PY` para otro).
