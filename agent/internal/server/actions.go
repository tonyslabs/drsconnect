package server

import (
	"context"
	"errors"
	"fmt"
	"strconv"
	"strings"
	"time"
	"unicode/utf8"
)

// ErrInvalid marca un valor del teléfono que no pasa la validación.
var ErrInvalid = errors.New("invalid value")

const (
	maxClipboard = 32 << 10
	maxTypeChars = 256
	maxMove      = 200
	maxScroll    = 20
	cmdTimeout   = 5 * time.Second
)

// KeyWhitelist es la lista blanca de teclas de key.press.
var KeyWhitelist = map[string]bool{
	"Return": true, "BackSpace": true, "Escape": true, "Tab": true, "space": true,
	"Up": true, "Down": true, "Left": true, "Right": true, "Home": true, "End": true,
	"Prior": true, "Next": true, "Delete": true,
	"XF86AudioPlay": true, "XF86AudioNext": true, "XF86AudioPrev": true,
	"XF86AudioRaiseVolume": true, "XF86AudioLowerVolume": true, "XF86AudioMute": true,
	"XF86MonBrightnessUp": true, "XF86MonBrightnessDown": true,
	"F1": true, "F2": true, "F3": true, "F4": true, "F5": true, "F6": true,
	"F7": true, "F8": true, "F9": true, "F10": true, "F11": true, "F12": true,
	"Print": true, "Super_L": true,
}

var keyModifiers = map[string]bool{"ctrl": true, "alt": true, "super": true, "shift": true}

// validKey acepta una tecla de la lista blanca, sola o con modificadores
// (ctrl+c, alt+Tab, ctrl+shift+t). Una letra o dígito suelto exige modificador
// (para escribir está text.type). ctrl+alt se rechaza: evita Ctrl+Alt+F1..F7 y Ctrl+Alt+Supr.
func validKey(key string) bool {
	parts := strings.Split(key, "+")
	base := parts[len(parts)-1]
	mods := parts[:len(parts)-1]
	seen := map[string]bool{}
	for _, m := range mods {
		if !keyModifiers[m] || seen[m] {
			return false
		}
		seen[m] = true
	}
	if seen["ctrl"] && seen["alt"] {
		return false
	}
	if KeyWhitelist[base] {
		return true
	}
	return len(mods) > 0 && len(base) == 1 && (base[0] >= 'a' && base[0] <= 'z' || base[0] >= '0' && base[0] <= '9')
}

var buttons = map[string]string{"left": "1", "middle": "2", "right": "3"}

// Actions traduce órdenes validadas a invocaciones del Runner.
type Actions struct{ R Runner }

func (a Actions) run(name string, args []string, stdin string) error {
	ctx, cancel := context.WithTimeout(context.Background(), cmdTimeout)
	defer cancel()
	return a.R.Run(ctx, name, args, stdin)
}

func invalid(format string, v ...any) error {
	return fmt.Errorf("%w: %s", ErrInvalid, fmt.Sprintf(format, v...))
}

func hasControl(s string) bool {
	for _, r := range s {
		if r < 0x20 || r == 0x7f {
			return true
		}
	}
	return false
}

// Move: xdotool mousemove_relative -- dx dy.
func (a Actions) Move(dx, dy int) error {
	if dx < -maxMove || dx > maxMove || dy < -maxMove || dy > maxMove {
		return invalid("dx/dy out of range")
	}
	return a.run("xdotool", []string{"mousemove_relative", "--", strconv.Itoa(dx), strconv.Itoa(dy)}, "")
}

// Click: xdotool click [--repeat N --delay 50] <botón>.
func (a Actions) Click(button string, count int) error {
	b, ok := buttons[button]
	if !ok {
		return invalid("button")
	}
	switch count {
	case 1:
		// --delay 0: xdotool espera 100 ms tras cada clic por defecto y bloquea la sesión.
		return a.run("xdotool", []string{"click", "--delay", "0", b}, "")
	case 2:
		return a.run("xdotool", []string{"click", "--repeat", "2", "--delay", "50", b}, "")
	}
	return invalid("count")
}

// Down / Up: mousedown / mouseup.
func (a Actions) Down(button string) error { return a.btn("mousedown", button) }
func (a Actions) Up(button string) error   { return a.btn("mouseup", button) }

func (a Actions) btn(cmd, button string) error {
	b, ok := buttons[button]
	if !ok {
		return invalid("button")
	}
	return a.run("xdotool", []string{cmd, b}, "")
}

// Scroll: botones 4/5 (vertical, dy<0 arriba) y 6/7 (horizontal, dx<0 izquierda).
func (a Actions) Scroll(dx, dy int) error {
	if dx < -maxScroll || dx > maxScroll || dy < -maxScroll || dy > maxScroll {
		return invalid("scroll out of range")
	}
	do := func(n int, neg, pos string) error {
		b, c := pos, n
		if n < 0 {
			b, c = neg, -n
		}
		if c == 0 {
			return nil
		}
		return a.run("xdotool", []string{"click", "--repeat", strconv.Itoa(c), "--delay", "0", b}, "")
	}
	if err := do(dy, "4", "5"); err != nil {
		return err
	}
	return do(dx, "6", "7")
}

// Key: xdotool key -- <tecla de la lista blanca>.
func (a Actions) Key(key string) error {
	if !validKey(key) {
		return invalid("key not allowed")
	}
	return a.run("xdotool", []string{"key", "--", key}, "")
}

// Type: xdotool type --delay 0 -- texto.
func (a Actions) Type(text string) error {
	if text == "" || utf8.RuneCountInString(text) > maxTypeChars || !utf8.ValidString(text) || hasControl(text) {
		return invalid("text")
	}
	return a.run("xdotool", []string{"type", "--delay", "0", "--", text}, "")
}

// Clipboard: xclip en clipboard y primary (el contenido nunca se registra).
func (a Actions) Clipboard(text string) error {
	if len(text) > maxClipboard || !utf8.ValidString(text) || strings.ContainsRune(text, 0) {
		return invalid("clipboard")
	}
	for _, sel := range []string{"clipboard", "primary"} {
		if err := a.run("xclip", []string{"-selection", sel}, text); err != nil {
			return err
		}
	}
	return nil
}

func clean(s string, max int) string {
	s = strings.Map(func(r rune) rune {
		if r < 0x20 || r == 0x7f {
			return ' '
		}
		return r
	}, s)
	if utf8.RuneCountInString(s) > max {
		s = string([]rune(s)[:max])
	}
	return s
}

// syncTag deriva un tag estable y seguro a partir de la key de la notificación.
func syncTag(key string) string {
	return "drsconnect-" + sha256hex(key)[:16]
}

// Notify: notify-send de 2 líneas, reemplazando por key.
func (a Actions) Notify(key, app, title, text string) error {
	if key == "" {
		return invalid("key")
	}
	head := clean(app, 80)
	if t := clean(title, 120); t != "" {
		head += " · " + t
	}
	return a.run("notify-send", []string{
		"-a", "drsconnect", "-h", "string:x-canonical-private-synchronous:" + syncTag(key),
		"--", head, clean(text, 500)}, "")
}

// CloseNotify sustituye la notificación por una de 1 ms (no hay API de cierre en notify-send).
func (a Actions) CloseNotify(key string) error {
	return a.run("notify-send", []string{
		"-a", "drsconnect", "-t", "1", "-h", "string:x-canonical-private-synchronous:" + syncTag(key),
		"--", " ", " "}, "")
}

// FileReceived: notificación de escritorio al recibir un archivo.
func (a Actions) FileReceived(name string, size int64) error {
	return a.run("notify-send", []string{"-a", "drsconnect", "--", "File received",
		clean(name, 120) + " · " + humanSize(size)}, "")
}

func humanSize(n int64) string {
	const u = "KMGT"
	if n < 1024 {
		return fmt.Sprintf("%d B", n)
	}
	f, i := float64(n)/1024, 0
	for f >= 1024 && i < len(u)-1 {
		f /= 1024
		i++
	}
	return fmt.Sprintf("%.1f %ciB", f, u[i])
}

func isInvalid(err error) bool { return errors.Is(err, ErrInvalid) }
