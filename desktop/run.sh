#!/bin/bash
# run.sh [start|stop|restart] [--all|--widgets|--fake]   (por defecto: ventana + widgets)
# Usa desktop/.venv si existe (ver requirements.txt); DRSCONNECT_PY fija otro intérprete.
DIR="$(cd "$(dirname "$0")" && pwd)"
PY="${DRSCONNECT_PY:-$DIR/.venv/bin/python}"
[ -x "$PY" ] || PY=python3
PID="${XDG_RUNTIME_DIR:-/tmp}/drsconnect-desktop.pid"
LOG="${DRSCONNECT_LOG:-${XDG_STATE_HOME:-$HOME/.local/state}/drsconnect/desktop.log}"
stop() {
  if [ -f "$PID" ]; then
    p="$(cat "$PID")"
    # solo si ese pid sigue siendo nuestro proceso (evita matar uno ajeno si el pid se reutilizó)
    grep -qa "main.py" "/proc/$p/cmdline" 2>/dev/null && kill "$p" 2>/dev/null
  fi
  rm -f "$PID"; sleep 0.3
}
cmd="${1:-start}"; shift 2>/dev/null
case "$cmd" in
  stop) stop ;;
  start|restart) stop; [ $# -eq 0 ] && set -- --all
     "$PY" -c 'import PySide6.QtQuick' 2>/dev/null || {
       echo "Falta PySide6. Instálalo con: python3 -m venv $DIR/.venv && $DIR/.venv/bin/pip install -r $DIR/requirements.txt" >&2; exit 1; }
     mkdir -p "$(dirname "$LOG")"
     cd "$DIR"; setsid "$PY" "$DIR/main.py" "$@" >"$LOG" 2>&1 </dev/null &
     echo $! > "$PID" ;;
  *) echo "uso: run.sh start|stop|restart [--all|--widgets|--fake]"; exit 1 ;;
esac
