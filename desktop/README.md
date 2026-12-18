# drsconnect desktop (opcional)

Panel de escritorio (QtQuick / PySide6) para Linux con X11: ventana principal con el estado del teléfono y acciones (cámara web, espejo de pantalla, sonar, enviar archivo, archivos del móvil) y dos widgets de escritorio, **Teléfono** (anillo de batería, estado, ruta) y **Actividad** (cámara/pantalla en vivo, últimos archivos recibidos).

![Panel de escritorio](../docs/images/desktop-app.png)

## Requisitos

- `drsconnectd` instalado y en marcha (`make install` en la raíz del repo) y un teléfono emparejado.
- Python 3.10+, PySide6 ≥ 6.6 y python-xlib:

```sh
python3 -m venv .venv && .venv/bin/pip install -r requirements.txt
```

Para la cámara, el espejo y los archivos hacen falta los scripts opcionales de [`../scripts/`](../scripts/README.md) (`drsconnect-cam`, `drsconnect-files`).

**Fuentes:** el diseño usa Inter, Doto y *JetBrainsMono Nerd Font*; los iconos son glifos Nerd Font y salen como recuadros si no está instalada.

**Herramientas opcionales** (si faltan, solo se pierde la función indicada): `ffplay`/`ffmpeg` (vista previa y corrección de la cámara), `xdotool` y `wmctrl` (colocar la vista previa siempre encima), `bspc` (solo bspwm: ventana flotante), `notify-send` (avisos) y `xdg-open` (abrir carpetas y archivos).

## Uso

- `./run.sh start [--all|--widgets|--fake]` · `stop` · `restart`. Por defecto abre la ventana y los widgets; `--fake` usa datos de ejemplo sin necesitar el agente.
- `DRSCONNECT_PY` fija otro intérprete de Python (por defecto `.venv/bin/python` de esta carpeta, o `python3`). `DRSCONNECT_LOG` cambia el log (por defecto `~/.local/state/drsconnect/desktop.log`).
- Opciones de `main.py`: `--fake` (datos de ejemplo), `--fakecam` (cámara simulada), `--page` (página inicial), `--snap DIR` (captura sin pantalla).
- Se renderiza por software para tener vidrio translúcido también en NVIDIA/X11; con `QT_QUICK_BACKEND=` vacío usa la GPU.
- Los datos salen del socket admin del agente (`~/.config/drsconnect/admin.sock`), de `tailscale status --json` y de los pid files de `drsconnect-cam`. Las acciones llaman a `drsconnect-cam`, `drsconnect-files`, `/ring`, `/send` y `/pair`; nunca ejecutan una shell.
- Los widgets son ventanas X11 de tipo DESKTOP, al fondo, en la esquina superior derecha del monitor primario.

## Transparencia y blur (opcional)

La ventana usa vidrio translúcido. Con [picom](https://github.com/yshui/picom) puedes añadir el desenfoque y las esquinas redondeadas con la regla de [`picom-rule.conf`](picom-rule.conf) (por nombre de ventana: `drsconnect`, `drsconnect-widget-*`). Sin compositor la interfaz funciona igual, solo que sin blur.

## Pruebas

```sh
python -m unittest discover -s tests
```

Se omiten solas si PySide6 no está instalado. Captura sin pantalla: `main.py --fake --all --snap DIR`.
