package server

import (
	"crypto/rand"
	"encoding/hex"
	"io"
	"mime"
	"net/http"
	"os"
	"path/filepath"
	"strconv"
	"strings"
	"sync"
	"time"
)

type outboxEntry struct {
	path    string
	expires time.Time
}
type outbox struct {
	mu      sync.Mutex
	entries map[string]outboxEntry
	now     func() time.Time
}

func newOutbox(now func() time.Time) *outbox {
	return &outbox{entries: make(map[string]outboxEntry), now: now}
}
func randomID() (string, error) {
	var b [6]byte
	if _, err := rand.Read(b[:]); err != nil {
		return "", err
	}
	return hex.EncodeToString(b[:]), nil
}
func (o *outbox) add(path string) (string, error) {
	o.mu.Lock()
	defer o.mu.Unlock()
	now := o.now()
	for id, e := range o.entries {
		if !now.Before(e.expires) {
			delete(o.entries, id)
		}
	}
	for {
		id, err := randomID()
		if err != nil {
			return "", err
		}
		if _, exists := o.entries[id]; !exists {
			o.entries[id] = outboxEntry{path, now.Add(time.Hour)}
			return id, nil
		}
	}
}
func (o *outbox) get(id string) (string, bool) {
	o.mu.Lock()
	defer o.mu.Unlock()
	e, ok := o.entries[id]
	if ok && !o.now().Before(e.expires) {
		delete(o.entries, id)
		ok = false
	}
	return e.path, ok
}
func openRegular(path string) (*os.File, os.FileInfo, error) {
	if !filepath.IsAbs(path) || strings.ContainsRune(path, 0) {
		return nil, nil, ErrInvalid
	}
	fi, err := os.Stat(path)
	if err != nil {
		return nil, nil, err
	}
	if !fi.Mode().IsRegular() || fi.Size() > MaxUploadDefault {
		return nil, nil, ErrInvalid
	}
	f, err := os.Open(path)
	if err != nil {
		return nil, nil, err
	}
	fi, err = f.Stat()
	if err != nil || !fi.Mode().IsRegular() || fi.Size() > MaxUploadDefault {
		f.Close()
		return nil, nil, ErrInvalid
	}
	return f, fi, nil
}
func (s *Server) handleOutbox(w http.ResponseWriter, r *http.Request) {
	path, ok := s.outbox.get(r.PathValue("id"))
	if !ok {
		http.NotFound(w, r)
		return
	}
	f, fi, err := openRegular(path)
	if err != nil {
		http.NotFound(w, r)
		return
	}
	defer f.Close()
	name, ok := SanitizeName(filepath.Base(path))
	if !ok {
		http.NotFound(w, r)
		return
	}
	w.Header().Set("Content-Disposition", mime.FormatMediaType("attachment", map[string]string{"filename": name}))
	w.Header().Set("Content-Length", strconv.FormatInt(fi.Size(), 10))
	w.Header().Set("Content-Type", "application/octet-stream")
	_, _ = io.CopyN(w, f, fi.Size())
}
