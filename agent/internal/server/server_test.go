package server

import (
	"bytes"
	"context"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"log/slog"
	"net"
	"net/http"
	"net/http/httptest"
	"os"
	"path/filepath"
	"reflect"
	"strings"
	"sync"
	"testing"
	"time"

	"github.com/coder/websocket"
	"github.com/tonyslabs/drsconnect/agent/internal/store"
)

// ---- dobles ----

type call struct {
	Name  string
	Args  []string
	Stdin string
}

type fakeRunner struct {
	mu    sync.Mutex
	calls []call
	ch    chan struct{}
}

func newFakeRunner() *fakeRunner { return &fakeRunner{ch: make(chan struct{}, 1024)} }

func (f *fakeRunner) Run(_ context.Context, name string, args []string, stdin string) error {
	f.mu.Lock()
	f.calls = append(f.calls, call{name, append([]string(nil), args...), stdin})
	f.mu.Unlock()
	f.ch <- struct{}{}
	return nil
}

func (f *fakeRunner) snapshot() []call {
	f.mu.Lock()
	defer f.mu.Unlock()
	return append([]call(nil), f.calls...)
}

// wait espera a que haya al menos n llamadas.
func (f *fakeRunner) wait(t *testing.T, n int) []call {
	t.Helper()
	deadline := time.After(3 * time.Second)
	for len(f.snapshot()) < n {
		select {
		case <-f.ch:
		case <-deadline:
			t.Fatalf("esperaba %d llamadas, hay %d: %v", n, len(f.snapshot()), f.snapshot())
		}
	}
	return f.snapshot()
}

type fakeWhoIs struct {
	mu   sync.Mutex
	node string
	err  error
}

func (f *fakeWhoIs) set(node string, err error) {
	f.mu.Lock()
	f.node, f.err = node, err
	f.mu.Unlock()
}
func (f *fakeWhoIs) Node(_ context.Context, addr string) (string, error) {
	f.mu.Lock()
	defer f.mu.Unlock()
	if _, _, err := net.SplitHostPort(addr); err != nil {
		return "", err
	}
	return f.node, f.err
}

type env struct {
	srv   *Server
	ts    *httptest.Server
	run   *fakeRunner
	who   *fakeWhoIs
	st    *store.Store
	pair  *store.Pairing
	dir   string
	token string
}

func newEnv(t *testing.T, mutate func(*Options)) *env {
	t.Helper()
	tmp := t.TempDir()
	st, err := store.Open(filepath.Join(tmp, "devices.json"))
	if err != nil {
		t.Fatal(err)
	}
	e := &env{run: newFakeRunner(), who: &fakeWhoIs{node: "my-phone"}, st: st, pair: store.NewPairing(),
		dir: filepath.Join(tmp, "dl")}
	opts := Options{Host: "my-laptop", Addr: "127.0.0.1:0", AllowedNodes: []string{"my-phone"}, DownloadDir: e.dir}
	if mutate != nil {
		mutate(&opts)
	}
	e.srv = New(opts, st, e.pair, e.who, e.run, slog.New(slog.NewTextHandler(io.Discard, nil)))
	e.ts = httptest.NewServer(e.srv.Handler())
	t.Cleanup(e.ts.Close)
	e.token, err = st.Add("S21")
	if err != nil {
		t.Fatal(err)
	}
	return e
}

func (e *env) do(t *testing.T, method, path, token string, body io.Reader) *http.Response {
	t.Helper()
	req, _ := http.NewRequest(method, e.ts.URL+path, body)
	if token != "" {
		req.Header.Set("Authorization", "Bearer "+token)
	}
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		t.Fatal(err)
	}
	t.Cleanup(func() { resp.Body.Close() })
	return resp
}

// ---- autenticación ----

func TestAuthLayers(t *testing.T) {
	e := newEnv(t, nil)
	if c := e.do(t, "GET", "/v1/status", e.token, nil).StatusCode; c != 200 {
		t.Fatalf("token bueno: %d", c)
	}
	if c := e.do(t, "GET", "/v1/status", "", nil).StatusCode; c != 401 {
		t.Fatalf("sin token: %d", c)
	}
	if c := e.do(t, "GET", "/v1/status", "malo", nil).StatusCode; c != 401 {
		t.Fatalf("token malo: %d", c)
	}
	e.who.set("otro-nodo", nil)
	if c := e.do(t, "GET", "/v1/status", e.token, nil).StatusCode; c != 403 {
		t.Fatalf("nodo no permitido: %d", c)
	}
	e.who.set("", errors.New("whois caído"))
	if c := e.do(t, "GET", "/v1/status", e.token, nil).StatusCode; c != 403 {
		t.Fatalf("whois con error debe fallar cerrado: %d", c)
	}
	// /v1/pair también exige la capa 1
	if c := e.do(t, "POST", "/v1/pair", "", strings.NewReader(`{"code":"1","name":"x"}`)).StatusCode; c != 403 {
		t.Fatalf("pair sin whois: %d", c)
	}
}

func TestStatusBody(t *testing.T) {
	e := newEnv(t, nil)
	var out map[string]any
	_ = json.NewDecoder(e.do(t, "GET", "/v1/status", e.token, nil).Body).Decode(&out)
	if out["v"] != float64(1) || out["host"] != "my-laptop" || out["version"] != Version {
		t.Fatalf("%v", out)
	}
}

// ---- emparejamiento por HTTP ----

func TestPairHTTP(t *testing.T) {
	e := newEnv(t, nil)
	post := func(code, name string) *http.Response {
		b, _ := json.Marshal(map[string]string{"code": code, "name": name})
		return e.do(t, "POST", "/v1/pair", "", bytes.NewReader(b))
	}
	if c := post("123456", "Tab").StatusCode; c != 401 {
		t.Fatalf("sin código activo: %d", c)
	}
	adm := httptest.NewRecorder()
	e.srv.AdminHandler().ServeHTTP(adm, httptest.NewRequest("POST", "/pair", nil))
	var pr struct {
		Code string `json:"code"`
		Addr string `json:"addr"`
	}
	_ = json.Unmarshal(adm.Body.Bytes(), &pr)
	if len(pr.Code) != 6 || pr.Addr == "" {
		t.Fatalf("admin pair: %s", adm.Body.String())
	}
	wrong := "000000"
	if pr.Code == wrong {
		wrong = "000001"
	}
	if c := post(wrong, "Tab").StatusCode; c != 401 {
		t.Fatalf("código malo: %d", c)
	}
	resp := post(pr.Code, "Tab")
	if resp.StatusCode != 200 {
		t.Fatalf("código bueno: %d", resp.StatusCode)
	}
	var tk struct{ Token string }
	_ = json.NewDecoder(resp.Body).Decode(&tk)
	if len(tk.Token) != 43 {
		t.Fatalf("token %q", tk.Token)
	}
	if c := e.do(t, "GET", "/v1/status", tk.Token, nil).StatusCode; c != 200 {
		t.Fatalf("token paired no sirve: %d", c)
	}
	if c := post(pr.Code, "Tab2").StatusCode; c != 401 { // reuso
		t.Fatalf("reusage: %d", c)
	}
}

func TestPairLockHTTPAndExpiry(t *testing.T) {
	e := newEnv(t, nil)
	now := time.Now()
	e.pair.Now = func() time.Time { return now }
	code, _, _ := e.pair.New()
	post := func(c string) int {
		b, _ := json.Marshal(map[string]string{"code": c, "name": "Tab"})
		return e.do(t, "POST", "/v1/pair", "", bytes.NewReader(b)).StatusCode
	}
	for i := 0; i < store.MaxFails; i++ {
		post("999999x")
	}
	if c := post(code); c != 429 {
		t.Fatalf("tras 5 fallos esperaba 429, fue %d", c)
	}
	code, _, _ = e.pair.New()
	now = now.Add(store.CodeTTL + time.Second)
	if c := post(code); c != 401 {
		t.Fatalf("expirado: %d", c)
	}
}

// ---- archivos ----

func TestSanitizeName(t *testing.T) {
	cases := []struct {
		in   string
		want string
		ok   bool
	}{
		{"../x", "x", true},
		{"a/b", "b", true},
		{"../../etc/passwd", "passwd", true},
		{`..\x`, "x", true},
		{"foto.jpg", "foto.jpg", true},
		{"a\x00b", "", false},
		{"", "", false},
		{"..", "", false},
		{".", "", false},
		{"a/..", "", false},
		{"x\ny", "", false},
		{strings.Repeat("a", 300), "", false},
	}
	for _, c := range cases {
		got, ok := SanitizeName(c.in)
		if got != c.want || ok != c.ok {
			t.Errorf("%q => %q,%v (esperaba %q,%v)", c.in, got, ok, c.want, c.ok)
		}
	}
}

func shaHex(b []byte) string { h := sha256.Sum256(b); return hex.EncodeToString(h[:]) }

func TestPutFile(t *testing.T) {
	e := newEnv(t, nil)
	data := []byte("hola mundo")
	resp := e.do(t, "PUT", "/v1/files/nota.txt?sha256="+shaHex(data), e.token, bytes.NewReader(data))
	if resp.StatusCode != 201 {
		t.Fatalf("%d", resp.StatusCode)
	}
	got, err := os.ReadFile(filepath.Join(e.dir, "nota.txt"))
	if err != nil || string(got) != "hola mundo" {
		t.Fatalf("archivo: %v %q", err, got)
	}
	calls := e.run.wait(t, 1)
	want := call{"notify-send", []string{"-a", "drsconnect", "--", "File received", "nota.txt · 10 B"}, ""}
	if !reflect.DeepEqual(calls[0], want) {
		t.Fatalf("notify: %+v", calls[0])
	}
	// colisión => " (1)"
	e.do(t, "PUT", "/v1/files/nota.txt", e.token, bytes.NewReader([]byte("otro")))
	if _, err := os.Stat(filepath.Join(e.dir, "nota (1).txt")); err != nil {
		t.Fatal("no aplicó sufijo")
	}
	if b, _ := os.ReadFile(filepath.Join(e.dir, "nota.txt")); string(b) != "hola mundo" {
		t.Fatal("pisó el original")
	}
	// lista
	var lst struct{ Files []fileInfo }
	_ = json.NewDecoder(e.do(t, "GET", "/v1/files", e.token, nil).Body).Decode(&lst)
	if len(lst.Files) != 2 {
		t.Fatalf("lista: %+v", lst)
	}
}

func TestPutFileTraversalNames(t *testing.T) {
	e := newEnv(t, nil)
	if c := e.do(t, "PUT", "/v1/files/a%2Fb", e.token, strings.NewReader("z")).StatusCode; c != 201 {
		t.Fatalf("a/b: %d", c)
	}
	if _, err := os.Stat(filepath.Join(e.dir, "b")); err != nil {
		t.Fatal("a/b no quedó como b")
	}
	if c := e.do(t, "PUT", "/v1/files/..%2Fx", e.token, strings.NewReader("z")).StatusCode; c != 201 {
		t.Fatalf("../x: %d", c)
	}
	if _, err := os.Stat(filepath.Join(filepath.Dir(e.dir), "x")); err == nil {
		t.Fatal("escapó del directorio")
	}
	if c := e.do(t, "PUT", "/v1/files/a%00b", e.token, strings.NewReader("z")).StatusCode; c != 400 {
		t.Fatalf("nulo: %d", c)
	}
}

func partsLeft(dir string) []string {
	ents, _ := os.ReadDir(dir)
	var out []string
	for _, en := range ents {
		out = append(out, en.Name())
	}
	return out
}

func TestPutFileBadSHA(t *testing.T) {
	e := newEnv(t, nil)
	resp := e.do(t, "PUT", "/v1/files/x.bin?sha256="+strings.Repeat("0", 64), e.token, strings.NewReader("datos"))
	if resp.StatusCode != 422 {
		t.Fatalf("%d", resp.StatusCode)
	}
	if left := partsLeft(e.dir); len(left) != 0 {
		t.Fatalf("quedaron archivos: %v", left)
	}
	if c := e.do(t, "PUT", "/v1/files/x.bin?sha256=zz", e.token, strings.NewReader("d")).StatusCode; c != 400 {
		t.Fatalf("sha mal formado: %d", c)
	}
	if len(e.run.snapshot()) != 0 {
		t.Fatal("notificó un archivo fallido")
	}
}

func TestPutFileSizeLimit(t *testing.T) {
	e := newEnv(t, func(o *Options) { o.MaxUpload = 10 })
	if c := e.do(t, "PUT", "/v1/files/a", e.token, strings.NewReader("0123456789")).StatusCode; c != 201 {
		t.Fatalf("en el límite: %d", c)
	}
	if c := e.do(t, "PUT", "/v1/files/b", e.token, strings.NewReader("0123456789A")).StatusCode; c != 413 {
		t.Fatalf("Content-Length excedido: %d", c)
	}
	// sin Content-Length (chunked)
	r := io.MultiReader(strings.NewReader("0123456"), strings.NewReader("789ABCDEF"))
	if c := e.do(t, "PUT", "/v1/files/c", e.token, r).StatusCode; c != 413 {
		t.Fatalf("chunked excedido: %d", c)
	}
	if left := partsLeft(e.dir); len(left) != 1 || left[0] != "a" {
		t.Fatalf("restos: %v", left)
	}
}

// ---- acciones (lista blanca y límites de valores) ----

func TestKeyWhitelist(t *testing.T) {
	f := newFakeRunner()
	a := Actions{R: f}
	for k := range KeyWhitelist {
		if err := a.Key(k); err != nil {
			t.Errorf("%s: %v", k, err)
		}
	}
	n := len(f.snapshot())
	for _, k := range []string{"ctrl+alt+Delete", "ctrl+alt+F1", "ctrl+ctrl+c", "meta+c", "c", "ctrl+", "+c", "ctrl+C!", "", "Return ", "F13", "--help", "Return;rm", "ctrl+Return;rm"} {
		if err := a.Key(k); !errors.Is(err, ErrInvalid) {
			t.Errorf("%q aceptada", k)
		}
	}
	if len(f.snapshot()) != n {
		t.Fatal("una tecla rechazada llegó al Runner")
	}
}

func TestKeyCombos(t *testing.T) {
	f := newFakeRunner()
	a := Actions{R: f}
	for _, k := range []string{"ctrl+c", "alt+Tab", "ctrl+shift+t", "super+d", "F5", "Super_L", "Print", "ctrl+9"} {
		if err := a.Key(k); err != nil {
			t.Errorf("%s: %v", k, err)
		}
	}
}

func TestActionLimits(t *testing.T) {
	f := newFakeRunner()
	a := Actions{R: f}
	bad := []error{
		a.Move(201, 0), a.Move(0, -201),
		a.Click("izq", 1), a.Click("left", 3), a.Click("left", 0),
		a.Down("x"), a.Scroll(21, 0),
		a.Type(""), a.Type(strings.Repeat("a", 257)), a.Type("a\nb"),
		a.Clipboard(strings.Repeat("a", 32<<10+1)), a.Clipboard("a\x00b"),
		a.Notify("", "a", "b", "c"),
	}
	for i, err := range bad {
		if !errors.Is(err, ErrInvalid) {
			t.Errorf("caso %d aceptado: %v", i, err)
		}
	}
	if len(f.snapshot()) != 0 {
		t.Fatal("valores inválidos llegaron al Runner")
	}
	if err := a.Clipboard(strings.Repeat("a", 32<<10)); err != nil {
		t.Fatal("32 KiB debe pasar")
	}
	if err := a.Type(strings.Repeat("ñ", 256)); err != nil {
		t.Fatal("256 caracteres deben pasar")
	}
}

func TestSessionRateAndInvalidWindows(t *testing.T) {
	se := &session{}
	t0 := time.Unix(5000, 0)
	ok := 0
	for i := 0; i < 200; i++ {
		if se.allowMove(t0.Add(time.Duration(i) * time.Millisecond)) {
			ok++
		}
	}
	if ok != maxMovePerSec {
		t.Fatalf("pasaron %d", ok)
	}
	if !se.allowMove(t0.Add(1100 * time.Millisecond)) {
		t.Fatal("la ventana debe reiniciarse")
	}
	for i := 0; i < 20; i++ {
		if se.recordInvalid(t0) {
			t.Fatal("cerró antes de superar 20")
		}
	}
	if !se.recordInvalid(t0) {
		t.Fatal("el inválido 21 debe cerrar")
	}
	se2 := &session{}
	for i := 0; i < 20; i++ {
		se2.recordInvalid(t0)
	}
	if se2.recordInvalid(t0.Add(61 * time.Second)) {
		t.Fatal("los inválidos viejos no cuentan")
	}
}

// ---- WebSocket ----

func (e *env) dial(t *testing.T, token string) (*websocket.Conn, *http.Response, error) {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	h := http.Header{}
	if token != "" {
		h.Set("Authorization", "Bearer "+token)
	}
	c, resp, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(e.ts.URL, "http")+"/v1/ws", &websocket.DialOptions{HTTPHeader: h})
	if c != nil {
		t.Cleanup(func() { c.CloseNow() })
	}
	return c, resp, err
}

func sendMsg(t *testing.T, c *websocket.Conn, typ string, body any) {
	t.Helper()
	b, _ := json.Marshal(map[string]any{"v": 1, "id": "t1", "type": typ, "body": body})
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	if err := c.Write(ctx, websocket.MessageText, b); err != nil {
		t.Fatal(err)
	}
}

func readMsg(t *testing.T, c *websocket.Conn) map[string]any {
	t.Helper()
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	_, data, err := c.Read(ctx)
	if err != nil {
		t.Fatal(err)
	}
	var m map[string]any
	_ = json.Unmarshal(data, &m)
	return m
}

func TestWSAuth(t *testing.T) {
	e := newEnv(t, nil)
	if _, resp, err := e.dial(t, ""); err == nil || resp.StatusCode != 401 {
		t.Fatalf("sin token debe dar 401: %v", err)
	}
	if _, resp, err := e.dial(t, "malo"); err == nil || resp.StatusCode != 401 {
		t.Fatalf("token malo debe dar 401: %v", err)
	}
	e.who.set("intruso", nil)
	if _, resp, err := e.dial(t, e.token); err == nil || resp.StatusCode != 403 {
		t.Fatalf("whois rechazado debe dar 403: %v", err)
	}
}

func TestWSHelloAndActions(t *testing.T) {
	e := newEnv(t, nil)
	c, _, err := e.dial(t, e.token)
	if err != nil {
		t.Fatal(err)
	}
	sendMsg(t, c, "hello", map[string]any{"name": "S21", "battery": 84, "charging": false, "app": "0.1.0"})
	ack := readMsg(t, c)
	body, _ := ack["body"].(map[string]any)
	if ack["type"] != "hello.ack" || body["host"] != "my-laptop" || body["version"] != Version {
		t.Fatalf("ack: %v", ack)
	}
	sendMsg(t, c, "battery", map[string]any{"battery": 83, "charging": true})

	sync := "string:x-canonical-private-synchronous:drsconnect-" + sha256hex("0|com.wa|12")[:16]
	steps := []struct {
		typ  string
		body any
		want []call
	}{
		{"pointer.move", map[string]any{"dx": 4, "dy": -2}, []call{{"xdotool", []string{"mousemove_relative", "--", "4", "-2"}, ""}}},
		{"pointer.click", map[string]any{"button": "right", "count": 1}, []call{{"xdotool", []string{"click", "--delay", "0", "3"}, ""}}},
		{"pointer.click", map[string]any{"button": "left", "count": 2}, []call{{"xdotool", []string{"click", "--repeat", "2", "--delay", "50", "1"}, ""}}},
		{"pointer.down", map[string]any{"button": "left"}, []call{{"xdotool", []string{"mousedown", "1"}, ""}}},
		{"pointer.up", map[string]any{"button": "left"}, []call{{"xdotool", []string{"mouseup", "1"}, ""}}},
		{"pointer.scroll", map[string]any{"dx": 0, "dy": -3}, []call{{"xdotool", []string{"click", "--repeat", "3", "--delay", "0", "4"}, ""}}},
		{"pointer.scroll", map[string]any{"dx": 2, "dy": 0}, []call{{"xdotool", []string{"click", "--repeat", "2", "--delay", "0", "7"}, ""}}},
		{"key.press", map[string]any{"key": "Return"}, []call{{"xdotool", []string{"key", "--", "Return"}, ""}}},
		{"text.type", map[string]any{"text": "-hola"}, []call{{"xdotool", []string{"type", "--delay", "0", "--", "-hola"}, ""}}},
		{"clipboard.push", map[string]any{"text": "secreto"}, []call{
			{"xclip", []string{"-selection", "clipboard"}, "secreto"},
			{"xclip", []string{"-selection", "primary"}, "secreto"}}},
		{"notification.posted", map[string]any{"key": "0|com.wa|12", "app": "WhatsApp", "pkg": "com.whatsapp", "title": "Ana", "text": "Llego en 15", "when": 1764542000000},
			[]call{{"notify-send", []string{"-a", "drsconnect", "-h", sync, "--", "WhatsApp · Ana", "Llego en 15"}, ""}}},
		{"notification.removed", map[string]any{"key": "0|com.wa|12"},
			[]call{{"notify-send", []string{"-a", "drsconnect", "-t", "1", "-h", sync, "--", " ", " "}, ""}}},
	}
	total := 0
	for _, s := range steps {
		sendMsg(t, c, s.typ, s.body)
		total += len(s.want)
		got := e.run.wait(t, total)[total-len(s.want):]
		if !reflect.DeepEqual(got, s.want) {
			t.Fatalf("%s:\n got  %+v\n want %+v", s.typ, got, s.want)
		}
	}
	// removed de una key desconocida no hace nada, y una tecla fuera de la lista da error sin ejecutar
	sendMsg(t, c, "notification.removed", map[string]any{"key": "desconocida"})
	sendMsg(t, c, "key.press", map[string]any{"key": "ctrl+alt+Delete"})
	if m := readMsg(t, c); m["type"] != "error" {
		t.Fatalf("esperaba error: %v", m)
	}
	if n := len(e.run.snapshot()); n != total {
		t.Fatalf("llamadas extra: %d vs %d", n, total)
	}
}

func TestWSOversizedFrameCloses(t *testing.T) {
	e := newEnv(t, nil)
	c, _, err := e.dial(t, e.token)
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	c.SetReadLimit(1 << 20)
	_ = c.Write(ctx, websocket.MessageText, bytes.Repeat([]byte("a"), 64<<10+10))
	if _, _, err := c.Read(ctx); err == nil {
		t.Fatal("debía cerrar el socket")
	}
	if len(e.run.snapshot()) != 0 {
		t.Fatal("ejecutó algo")
	}
}

func TestWSInvalidFloodCloses(t *testing.T) {
	e := newEnv(t, nil)
	c, _, err := e.dial(t, e.token)
	if err != nil {
		t.Fatal(err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	closed := false
	for i := 0; i < 30 && !closed; i++ {
		if err := c.Write(ctx, websocket.MessageText, []byte(`{"v":1,"type":"nope"}`)); err != nil {
			closed = true
			break
		}
		if _, _, err := c.Read(ctx); err != nil {
			closed = true
		}
	}
	if !closed {
		t.Fatal("30 inválidos no cerraron el socket")
	}
}

func TestWSReleasesButtonsOnClose(t *testing.T) {
	e := newEnv(t, nil)
	c, _, err := e.dial(t, e.token)
	if err != nil {
		t.Fatal(err)
	}
	sendMsg(t, c, "pointer.down", map[string]any{"button": "left"})
	e.run.wait(t, 1)
	c.Close(websocket.StatusNormalClosure, "")
	calls := e.run.wait(t, 2)
	if !reflect.DeepEqual(calls[1], call{"xdotool", []string{"mouseup", "1"}, ""}) {
		t.Fatalf("%+v", calls[1])
	}
}

func TestRevokeClosesSessions(t *testing.T) {
	e := newEnv(t, nil)
	c, _, err := e.dial(t, e.token)
	if err != nil {
		t.Fatal(err)
	}
	sendMsg(t, c, "hello", map[string]any{"name": "S21", "battery": 50})
	readMsg(t, c)
	if ok, err := e.srv.RevokeDevice("S21"); err != nil || !ok {
		t.Fatalf("%v %v", ok, err)
	}
	ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
	defer cancel()
	if _, _, err := c.Read(ctx); err == nil {
		t.Fatal("la sesión sigue abierta")
	}
	if c := e.do(t, "GET", "/v1/status", e.token, nil).StatusCode; c != 401 {
		t.Fatalf("token revocado: %d", c)
	}
}

// ---- WhoIs real contra un LocalAPI falso en socket unix ----

func TestTailscaleWhoIs(t *testing.T) {
	sock := filepath.Join(t.TempDir(), "ts.sock")
	ln, err := net.Listen("unix", sock)
	if err != nil {
		t.Fatal(err)
	}
	var gotAddr string
	hs := &http.Server{Handler: http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		// El tailscaled real rechaza (403 "invalid localapi request") cualquier otro Host.
		if r.Host != "local-tailscaled.sock" {
			http.Error(w, "invalid localapi request", http.StatusForbidden)
			return
		}
		if r.URL.Path != "/localapi/v0/whois" {
			http.NotFound(w, r)
			return
		}
		gotAddr = r.URL.Query().Get("addr")
		fmt.Fprint(w, `{"Node":{"Name":"my-phone.tail1234.ts.net.","ComputedName":"my-phone"}}`)
	})}
	go hs.Serve(ln)
	t.Cleanup(func() { hs.Close() })
	w := NewTailscaleWhoIs(sock)
	n, err := w.Node(context.Background(), "192.0.2.11:5555")
	if err != nil || n != "my-phone" || gotAddr != "192.0.2.11:5555" {
		t.Fatalf("%q %q %v", n, gotAddr, err)
	}
	if _, err := NewTailscaleWhoIs(filepath.Join(t.TempDir(), "nada.sock")).Node(context.Background(), "1.2.3.4:1"); err == nil {
		t.Fatal("sin socket debe fallar")
	}
}

func TestWSPingPong(t *testing.T) {
	for _, respond := range []bool{true, false} {
		name := "sin pong"
		if respond {
			name = "con pong"
		}
		t.Run(name, func(t *testing.T) {
			e := newEnv(t, func(o *Options) { o.PingEvery = 30 * time.Millisecond; o.PongTimeout = 150 * time.Millisecond })
			pings := make(chan struct{}, 32)
			h := http.Header{"Authorization": {"Bearer " + e.token}}
			ctx, cancel := context.WithTimeout(context.Background(), 3*time.Second)
			defer cancel()
			c, _, err := websocket.Dial(ctx, "ws"+strings.TrimPrefix(e.ts.URL, "http")+"/v1/ws", &websocket.DialOptions{
				HTTPHeader: h,
				OnPingReceived: func(context.Context, []byte) bool {
					select {
					case pings <- struct{}{}:
					default:
					}
					return respond
				},
			})
			if err != nil {
				t.Fatal(err)
			}
			defer c.CloseNow()
			reads := make(chan error, 1)
			go func() { _, _, err := c.Read(ctx); reads <- err }()
			select {
			case <-pings:
			case err := <-reads:
				t.Fatalf("cerró antes del ping: %v", err)
			case <-ctx.Done():
				t.Fatal("no llegó ping")
			}
			if !respond {
				select {
				case err := <-reads:
					if websocket.CloseStatus(err) != websocket.StatusGoingAway {
						t.Fatalf("cierre inesperado: %v", err)
					}
				case <-ctx.Done():
					t.Fatal("no cerró sin pong")
				}
				return
			}
			// Más que PongTimeout después del primer ping, y al menos otro ping.
			timer := time.NewTimer(300 * time.Millisecond)
			defer timer.Stop()
			count := 1
			for {
				select {
				case <-pings:
					count++
				case err := <-reads:
					t.Fatalf("cerró pese a responder pong: %v", err)
				case <-timer.C:
					if count < 2 {
						t.Fatalf("solo llegaron %d pings", count)
					}
					return
				case <-ctx.Done():
					t.Fatal("timeout esperando pings")
				}
			}
		})
	}
}
