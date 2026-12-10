#!/bin/bash
# run.sh [start|stop|restart] [--all|--widgets|--fake]   (por defecto: ventana + widgets)
# Usa el venv de qisland si existe (PySide6 6.12); DRSCONNECT_PY lo sobreescribe.
DIR="$(cd "$(dirname "$0")" && pwd)"
PY="${DRSCONNECT_PY:-$HOME/projects/qisland/.venv/bin/python}"
[ -x "$PY" ] || PY=python3
PID="${XDG_RUNTIME_DIR:-/tmp}/drsconnect-desktop.pid"
stop() { [ -f "$PID" ] && kill "$(cat "$PID")" 2>/dev/null; rm -f "$PID"; sleep 0.3; }
cmd="${1:-start}"; shift
case "$cmd" in
  stop) stop ;;
  start|restart) stop; [ $# -eq 0 ] && set -- --all
     cd "$DIR"; setsid "$PY" "$DIR/main.py" "$@" >"${DRSCONNECT_LOG:-/tmp/drsconnect-desktop.log}" 2>&1 </dev/null &
     echo $! > "$PID" ;;
  *) echo "uso: run.sh start|stop|restart [--all|--widgets|--fake]"; exit 1 ;;
esac
