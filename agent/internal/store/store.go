// Package store guarda los dispositivos paireds (solo sha256 del token) y el emparejamiento.
package store

import (
	"crypto/rand"
	"crypto/sha256"
	"crypto/subtle"
	"encoding/base64"
	"encoding/hex"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"sync"
	"time"
)

// Device es un dispositivo paired.
type Device struct {
	Name        string    `json:"name"`
	TokenSHA256 string    `json:"token_sha256"`
	Created     time.Time `json:"created"`
}

type file struct {
	Devices []Device `json:"devices"`
}

// Store persiste devices.json (0600) de forma atómica.
type Store struct {
	mu      sync.Mutex
	path    string
	devices []Device
}

// Open carga el archivo (vacío si no existe).
func Open(path string) (*Store, error) {
	s := &Store{path: path}
	data, err := os.ReadFile(path)
	if errors.Is(err, os.ErrNotExist) {
		return s, nil
	}
	if err != nil {
		return nil, err
	}
	var f file
	if err := json.Unmarshal(data, &f); err != nil {
		return nil, err
	}
	s.devices = f.Devices
	return s, nil
}

func (s *Store) saveLocked() error {
	data, err := json.MarshalIndent(file{Devices: s.devices}, "", "  ")
	if err != nil {
		return err
	}
	if err := os.MkdirAll(filepath.Dir(s.path), 0o700); err != nil {
		return err
	}
	tmp, err := os.CreateTemp(filepath.Dir(s.path), ".devices-*.tmp") // 0600
	if err != nil {
		return err
	}
	defer os.Remove(tmp.Name())
	if _, err := tmp.Write(data); err != nil {
		tmp.Close()
		return err
	}
	if err := tmp.Close(); err != nil {
		return err
	}
	if err := os.Chmod(tmp.Name(), 0o600); err != nil {
		return err
	}
	return os.Rename(tmp.Name(), s.path)
}

func hashToken(token string) [32]byte { return sha256.Sum256([]byte(token)) }

// Add crea un token nuevo para name (reemplaza al dispositivo del mismo nombre).
func (s *Store) Add(name string) (string, error) {
	raw := make([]byte, 32)
	if _, err := rand.Read(raw); err != nil {
		return "", err
	}
	token := base64.RawURLEncoding.EncodeToString(raw) // 43 chars
	h := hashToken(token)
	s.mu.Lock()
	defer s.mu.Unlock()
	d := Device{Name: name, TokenSHA256: hex.EncodeToString(h[:]), Created: time.Now().UTC()}
	replaced := false
	for i := range s.devices {
		if s.devices[i].Name == name {
			s.devices[i] = d
			replaced = true
		}
	}
	if !replaced {
		s.devices = append(s.devices, d)
	}
	if err := s.saveLocked(); err != nil {
		return "", err
	}
	return token, nil
}

// Authenticate compara en tiempo constante contra todos los hashes.
func (s *Store) Authenticate(token string) (string, bool) {
	h := hashToken(token)
	s.mu.Lock()
	defer s.mu.Unlock()
	name, found := "", 0
	for _, d := range s.devices {
		stored, err := hex.DecodeString(d.TokenSHA256)
		if err != nil || len(stored) != len(h) {
			continue
		}
		if subtle.ConstantTimeCompare(stored, h[:]) == 1 {
			name = d.Name
			found = 1
		}
	}
	return name, found == 1
}

// Revoke borra el dispositivo; informa si existía.
func (s *Store) Revoke(name string) (bool, error) {
	s.mu.Lock()
	defer s.mu.Unlock()
	for i := range s.devices {
		if s.devices[i].Name == name {
			s.devices = append(s.devices[:i], s.devices[i+1:]...)
			return true, s.saveLocked()
		}
	}
	return false, nil
}

// List devuelve una copia de los dispositivos.
func (s *Store) List() []Device {
	s.mu.Lock()
	defer s.mu.Unlock()
	return append([]Device(nil), s.devices...)
}
