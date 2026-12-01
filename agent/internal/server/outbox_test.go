package server

import (
	"bytes"
	"encoding/json"
	"github.com/tonyslabs/drsconnect/agent/internal/store"
	"io"
	"log/slog"
	"net/http/httptest"
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestOutboxExpiry(t *testing.T) {
	now := time.Unix(100, 0)
	o := newOutbox(func() time.Time { return now })
	id, err := o.add("/tmp/file")
	if err != nil || len(id) != 12 {
		t.Fatalf("id %q: %v", id, err)
	}
	if p, ok := o.get(id); !ok || p != "/tmp/file" {
		t.Fatal(p, ok)
	}
	now = now.Add(time.Hour)
	if _, ok := o.get(id); ok {
		t.Fatal("id vencido")
	}
}

func TestOutboxHTTPAndAdmin(t *testing.T) {
	e := newEnv(t, nil)
	path := filepath.Join(t.TempDir(), "foto.txt")
	if err := os.WriteFile(path, []byte("hola"), 0600); err != nil {
		t.Fatal(err)
	}
	post := func(endpoint string, body any) *httptest.ResponseRecorder {
		b, _ := json.Marshal(body)
		w := httptest.NewRecorder()
		e.srv.AdminHandler().ServeHTTP(w, httptest.NewRequest("POST", endpoint, bytes.NewReader(b)))
		return w
	}
	if w := post("/ring", map[string]any{"on": true}); w.Code != 409 || !strings.Contains(w.Body.String(), "offline") {
		t.Fatalf("ring offline: %d %s", w.Code, w.Body)
	}
	for _, p := range []string{"relativo", filepath.Join(t.TempDir(), "ausente")} {
		if w := post("/send", map[string]string{"path": p}); w.Code != 400 {
			t.Fatalf("path: %d", w.Code)
		}
	}
	if w := post("/send", map[string]string{"path": path}); w.Code != 409 {
		t.Fatalf("send offline: %d", w.Code)
	}
	c, _, err := e.dial(t, e.token)
	if err != nil {
		t.Fatal(err)
	}
	sendMsg(t, c, "hello", map[string]any{"battery": 50})
	readMsg(t, c)
	if w := post("/ring", map[string]any{"on": true}); w.Code != 200 {
		t.Fatal(w.Code, w.Body)
	}
	m := readMsg(t, c)
	if m["type"] != "ring" || m["id"] == "" || m["body"].(map[string]any)["on"] != true {
		t.Fatal(m)
	}
	w := post("/send", map[string]string{"path": path})
	if w.Code != 200 {
		t.Fatal(w.Code, w.Body)
	}
	m = readMsg(t, c)
	b := m["body"].(map[string]any)
	if m["type"] != "file.offer" || b["name"] != "foto.txt" || b["size"] != float64(4) || b["sha256"] != shaHex([]byte("hola")) {
		t.Fatal(m)
	}
	id := b["id"].(string)
	resp := e.do(t, "GET", "/v1/outbox/"+id, e.token, nil)
	if resp.StatusCode != 200 || resp.ContentLength != 4 || !strings.Contains(resp.Header.Get("Content-Disposition"), "foto.txt") {
		t.Fatal(resp.Status, resp.Header)
	}
	if c := e.do(t, "GET", "/v1/outbox/"+id, "", nil).StatusCode; c != 401 {
		t.Fatal(c)
	}
	if c := e.do(t, "GET", "/v1/outbox/inexistente", e.token, nil).StatusCode; c != 404 {
		t.Fatal(c)
	}
	os.Remove(path)
	if c := e.do(t, "GET", "/v1/outbox/"+id, e.token, nil).StatusCode; c != 404 {
		t.Fatal(c)
	}
}

func TestOutboxHandlerWithoutSockets(t *testing.T) {
	st, err := store.Open(filepath.Join(t.TempDir(), "devices.json"))
	if err != nil {
		t.Fatal(err)
	}
	token, err := st.Add("S21")
	if err != nil {
		t.Fatal(err)
	}
	who := &fakeWhoIs{node: "my-phone"}
	s := New(Options{AllowedNodes: []string{"my-phone"}}, st, store.NewPairing(), who, newFakeRunner(), slog.New(slog.NewTextHandler(io.Discard, nil)))
	path := filepath.Join(t.TempDir(), "x.txt")
	if err := os.WriteFile(path, []byte("abc"), 0600); err != nil {
		t.Fatal(err)
	}
	id, err := s.outbox.add(path)
	if err != nil {
		t.Fatal(err)
	}
	request := func(token string) *httptest.ResponseRecorder {
		r := httptest.NewRequest("GET", "/v1/outbox/"+id, nil)
		r.RemoteAddr = "127.0.0.1:1234"
		if token != "" {
			r.Header.Set("Authorization", "Bearer "+token)
		}
		w := httptest.NewRecorder()
		s.Handler().ServeHTTP(w, r)
		return w
	}
	if w := request(token); w.Code != 200 || w.Body.String() != "abc" || w.Header().Get("Content-Length") != "3" {
		t.Fatal(w.Code, w.Body, w.Header())
	}
	if w := request(""); w.Code != 401 {
		t.Fatal(w.Code)
	}
	who.set("otro", nil)
	if w := request(token); w.Code != 403 {
		t.Fatal(w.Code)
	}
	who.set("my-phone", nil)
	if err := os.Remove(path); err != nil {
		t.Fatal(err)
	}
	if w := request(token); w.Code != 404 {
		t.Fatal(w.Code)
	}
	for _, tc := range []struct {
		endpoint, body string
		code           int
	}{{"/ring", `{"on":true}`, 409}, {"/send", `{"path":"relative"}`, 400}, {"/send", `{"path":"/inexistente"}`, 400}} {
		w := httptest.NewRecorder()
		s.AdminHandler().ServeHTTP(w, httptest.NewRequest("POST", tc.endpoint, strings.NewReader(tc.body)))
		if w.Code != tc.code {
			t.Fatal(tc, w.Code)
		}
	}
}
