package store

import (
	"crypto/rand"
	"crypto/subtle"
	"errors"
	"fmt"
	"math/big"
	"sync"
	"time"
)

// Errores de emparejamiento.
var (
	ErrNoCode  = errors.New("no active code")
	ErrExpired = errors.New("code expired")
	ErrBadCode = errors.New("incorrect code")
	ErrLocked  = errors.New("pairing locked")
)

const (
	// CodeTTL es la validez del código.
	CodeTTL = 120 * time.Second
	// MaxFails es el número de fallos que bloquea el emparejamiento.
	MaxFails = 5
)

// Pairing gestiona el código de 6 dígitos de un solo uso.
type Pairing struct {
	mu      sync.Mutex
	code    string
	expires time.Time
	fails   int
	Now     func() time.Time
}

// NewPairing crea un gestor sin código activo.
func NewPairing() *Pairing { return &Pairing{Now: time.Now} }

// New genera un código nuevo (invalida el anterior y reinicia los fallos).
func (p *Pairing) New() (string, time.Duration, error) {
	n, err := rand.Int(rand.Reader, big.NewInt(1_000_000))
	if err != nil {
		return "", 0, err
	}
	p.mu.Lock()
	defer p.mu.Unlock()
	p.code = fmt.Sprintf("%06d", n.Int64())
	p.expires = p.Now().Add(CodeTTL)
	p.fails = 0
	return p.code, CodeTTL, nil
}

// Redeem consume el código si es correcto.
func (p *Pairing) Redeem(code string) error {
	p.mu.Lock()
	defer p.mu.Unlock()
	if p.fails >= MaxFails {
		return ErrLocked
	}
	if p.code == "" {
		return ErrNoCode
	}
	if !p.Now().Before(p.expires) {
		p.code = ""
		return ErrExpired
	}
	if subtle.ConstantTimeCompare([]byte(p.code), []byte(code)) != 1 {
		p.fails++
		if p.fails >= MaxFails {
			p.code = ""
		}
		return ErrBadCode
	}
	p.code = "" // un solo uso
	return nil
}
