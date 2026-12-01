package store

import (
	"os"
	"path/filepath"
	"strings"
	"testing"
	"time"
)

func TestStoreTokenHashedAndAuth(t *testing.T) {
	p := filepath.Join(t.TempDir(), "devices.json")
	s, err := Open(p)
	if err != nil {
		t.Fatal(err)
	}
	tok, err := s.Add("S21")
	if err != nil {
		t.Fatal(err)
	}
	if len(tok) != 43 {
		t.Fatalf("token de %d chars", len(tok))
	}
	if n, ok := s.Authenticate(tok); !ok || n != "S21" {
		t.Fatal("token bueno rechazado")
	}
	if _, ok := s.Authenticate(tok + "x"); ok {
		t.Fatal("token malo aceptado")
	}
	if _, ok := s.Authenticate(""); ok {
		t.Fatal("token vacío aceptado")
	}
	raw, _ := os.ReadFile(p)
	if strings.Contains(string(raw), tok) {
		t.Fatal("el token en claro está en disco")
	}
	if fi, _ := os.Stat(p); fi.Mode().Perm() != 0o600 {
		t.Fatalf("permisos %v", fi.Mode().Perm())
	}
	s2, _ := Open(p) // persiste
	if _, ok := s2.Authenticate(tok); !ok {
		t.Fatal("no persistió")
	}
	if ok, _ := s.Revoke("S21"); !ok {
		t.Fatal("revoke")
	}
	if _, ok := s.Authenticate(tok); ok {
		t.Fatal("token revocado sigue valiendo")
	}
}

func clockPairing() (*Pairing, *time.Time) {
	now := time.Unix(1000, 0)
	p := NewPairing()
	p.Now = func() time.Time { return now }
	return p, &now
}

func TestPairingGoodReuseExpired(t *testing.T) {
	p, now := clockPairing()
	if err := p.Redeem("123456"); err != ErrNoCode {
		t.Fatalf("sin código: %v", err)
	}
	code, _, _ := p.New()
	if len(code) != 6 {
		t.Fatalf("código %q", code)
	}
	if err := p.Redeem(code); err != nil {
		t.Fatal(err)
	}
	if err := p.Redeem(code); err == nil { // un solo uso
		t.Fatal("reuso aceptado")
	}
	code, _, _ = p.New()
	*now = now.Add(CodeTTL + time.Second)
	if err := p.Redeem(code); err != ErrExpired {
		t.Fatalf("expirado: %v", err)
	}
}

func TestPairingBadAndLock(t *testing.T) {
	p, _ := clockPairing()
	code, _, _ := p.New()
	wrong := "000000"
	if code == wrong {
		wrong = "000001"
	}
	if err := p.Redeem(wrong); err != ErrBadCode {
		t.Fatal(err)
	}
	for i := 0; i < MaxFails-1; i++ {
		_ = p.Redeem(wrong)
	}
	if err := p.Redeem(code); err != ErrLocked { // bloqueado aunque sea el correcto
		t.Fatalf("esperaba bloqueo: %v", err)
	}
	code, _, _ = p.New() // nuevo código desbloquea
	if err := p.Redeem(code); err != nil {
		t.Fatal(err)
	}
}
