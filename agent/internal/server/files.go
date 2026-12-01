package server

import (
	"crypto/sha256"
	"crypto/subtle"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"time"
)

// MaxUploadDefault es el tope de 2 GiB del contrato.
const MaxUploadDefault = 2 << 30

func sha256hex(s string) string {
	h := sha256.Sum256([]byte(s))
	return hex.EncodeToString(h[:])
}

// SanitizeName aplica el saneado del contrato. ok=false si el nombre se rechaza.
func SanitizeName(raw string) (string, bool) {
	if raw == "" || strings.ContainsRune(raw, 0) || hasControl(raw) {
		return "", false
	}
	raw = strings.ReplaceAll(raw, "\\", "/")
	name := filepath.Base(raw)
	if name == "" || name == "." || name == ".." || name == "/" {
		return "", false
	}
	if len(name) > 200 {
		return "", false
	}
	return name, true
}

func (s *Server) handlePutFile(w http.ResponseWriter, r *http.Request) {
	name, ok := SanitizeName(r.PathValue("name"))
	if !ok {
		http.Error(w, "invalid name", http.StatusBadRequest)
		return
	}
	want := strings.ToLower(r.URL.Query().Get("sha256"))
	if r.URL.Query().Has("sha256") {
		if b, err := hex.DecodeString(want); err != nil || len(b) != 32 {
			http.Error(w, "invalid sha256", http.StatusBadRequest)
			return
		}
	}
	if r.ContentLength > s.opts.MaxUpload {
		http.Error(w, "too large", http.StatusRequestEntityTooLarge)
		return
	}
	select {
	case s.uploads <- struct{}{}:
		defer func() { <-s.uploads }()
	default:
		http.Error(w, "too many simultaneous uploads", http.StatusTooManyRequests)
		return
	}
	dir := s.opts.DownloadDir
	if err := os.MkdirAll(dir, 0o700); err != nil {
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	tmp, err := os.CreateTemp(dir, ".drsconnect-*.part")
	if err != nil {
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	tmpName := tmp.Name()
	defer os.Remove(tmpName) // no-op tras el enlace/rename correcto

	h := sha256.New()
	body := http.MaxBytesReader(w, r.Body, s.opts.MaxUpload)
	n, err := io.Copy(io.MultiWriter(tmp, h), body)
	if cerr := tmp.Close(); err == nil {
		err = cerr
	}
	if err != nil {
		var mbe *http.MaxBytesError
		if errors.As(err, &mbe) {
			http.Error(w, "too large", http.StatusRequestEntityTooLarge)
		} else {
			http.Error(w, "read error", http.StatusBadRequest)
		}
		return
	}
	if want != "" {
		got := h.Sum(nil)
		wantB, _ := hex.DecodeString(want)
		if subtle.ConstantTimeCompare(got, wantB) != 1 {
			http.Error(w, "sha256 mismatch", http.StatusUnprocessableEntity)
			return
		}
	}
	final, err := linkUnique(dir, name, tmpName)
	if err != nil {
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	s.log.Info("file received", "device", deviceOf(r), "size", n)
	_ = s.actions.FileReceived(filepath.Base(final), n)
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(http.StatusCreated)
	_ = json.NewEncoder(w).Encode(map[string]any{"path": final, "size": n})
}

// linkUnique mueve tmp a dir/name sin pisar nada existente (sufijo " (n)").
func linkUnique(dir, name, tmp string) (string, error) {
	ext := filepath.Ext(name)
	base := strings.TrimSuffix(name, ext)
	if base == "" {
		base, ext = name, ""
	}
	for i := 0; i < 10000; i++ {
		cand := name
		if i > 0 {
			cand = fmt.Sprintf("%s (%d)%s", base, i, ext)
		}
		final := filepath.Join(dir, cand)
		err := os.Link(tmp, final) // falla si ya existe
		if err == nil {
			return final, os.Remove(tmp)
		}
		if !errors.Is(err, os.ErrExist) {
			return "", err
		}
	}
	return "", errors.New("too many collisions")
}

type fileInfo struct {
	Name     string    `json:"name"`
	Size     int64     `json:"size"`
	Modified time.Time `json:"modified"`
}

func (s *Server) handleListFiles(w http.ResponseWriter, r *http.Request) {
	entries, err := os.ReadDir(s.opts.DownloadDir)
	out := []fileInfo{}
	if err == nil {
		for _, e := range entries {
			if !e.Type().IsRegular() || strings.HasSuffix(e.Name(), ".part") {
				continue
			}
			if fi, err := e.Info(); err == nil {
				out = append(out, fileInfo{e.Name(), fi.Size(), fi.ModTime().UTC()})
			}
		}
	}
	sort.Slice(out, func(i, j int) bool { return out[i].Modified.After(out[j].Modified) })
	if len(out) > 50 {
		out = out[:50]
	}
	w.Header().Set("Content-Type", "application/json")
	_ = json.NewEncoder(w).Encode(map[string]any{"files": out})
}
