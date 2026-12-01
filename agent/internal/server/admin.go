package server

import (
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"io"
	"net/http"
	"path/filepath"
)

// AdminHandler atiende los subcomandos de la CLI por socket unix (permisos 0600).
func (s *Server) AdminHandler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("POST /pair", func(w http.ResponseWriter, r *http.Request) {
		code, ttl, err := s.pairing.New()
		if err != nil {
			http.Error(w, "error", 500)
			return
		}
		writeJSON(w, 200, map[string]any{"code": code, "addr": s.opts.Addr, "expires_in": int(ttl.Seconds())})
	})
	mux.HandleFunc("POST /revoke", func(w http.ResponseWriter, r *http.Request) {
		var req struct {
			Name string `json:"name"`
		}
		if json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<10)).Decode(&req) != nil {
			http.Error(w, "invalid request", 400)
			return
		}
		ok, err := s.RevokeDevice(req.Name)
		if err != nil {
			http.Error(w, "error", 500)
			return
		}
		writeJSON(w, 200, map[string]bool{"revoked": ok})
	})
	mux.HandleFunc("GET /devices", func(w http.ResponseWriter, r *http.Request) {
		type row struct {
			Name    string `json:"name"`
			Created string `json:"created"`
			Online  bool   `json:"online"`
			Battery int    `json:"battery"`
		}
		out := []row{}
		for _, d := range s.store.List() {
			online, bat := s.deviceState(d.Name)
			out = append(out, row{d.Name, d.Created.Format("2006-01-02 15:04"), online, bat})
		}
		writeJSON(w, 200, map[string]any{"devices": out})
	})
	mux.HandleFunc("POST /ring", s.adminRing)
	mux.HandleFunc("POST /send", s.adminSend)
	return mux
}

func (s *Server) selectDevice(name string) (string, bool) {
	devices := s.store.List()
	if name == "" {
		if len(devices) != 1 {
			return "", false
		}
		return devices[0].Name, true
	}
	for _, d := range devices {
		if d.Name == name {
			return name, true
		}
	}
	return "", false
}

func (s *Server) adminRing(w http.ResponseWriter, r *http.Request) {
	var req struct {
		On     *bool  `json:"on"`
		Device string `json:"device"`
	}
	if json.NewDecoder(http.MaxBytesReader(w, r.Body, 4096)).Decode(&req) != nil || req.On == nil {
		http.Error(w, "invalid request", 400)
		return
	}
	device, ok := s.selectDevice(req.Device)
	if !ok {
		http.Error(w, "invalid device", 400)
		return
	}
	delivered := s.push(r.Context(), device, "ring", map[string]bool{"on": *req.On})
	if !delivered {
		writeJSON(w, 409, map[string]any{"code": "offline", "name": device, "delivered": false})
		return
	}
	writeJSON(w, 200, map[string]any{"name": device, "delivered": true})
}

func (s *Server) adminSend(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Path   string `json:"path"`
		Device string `json:"device"`
	}
	if json.NewDecoder(http.MaxBytesReader(w, r.Body, 16<<10)).Decode(&req) != nil {
		http.Error(w, "invalid request", 400)
		return
	}
	device, ok := s.selectDevice(req.Device)
	if !ok {
		http.Error(w, "invalid device", 400)
		return
	}
	f, fi, err := openRegular(req.Path)
	if err != nil {
		http.Error(w, "invalid file", 400)
		return
	}
	defer f.Close()
	name, ok := SanitizeName(filepath.Base(req.Path))
	if !ok {
		http.Error(w, "invalid name", 400)
		return
	}
	h := sha256.New()
	n, err := io.Copy(h, io.LimitReader(f, MaxUploadDefault+1))
	if err != nil || n != fi.Size() || n > MaxUploadDefault {
		http.Error(w, "invalid file", 400)
		return
	}
	id, err := s.outbox.add(req.Path)
	if err != nil {
		http.Error(w, "internal error", 500)
		return
	}
	offer := map[string]any{"id": id, "name": name, "size": n, "sha256": hex.EncodeToString(h.Sum(nil))}
	delivered := s.push(r.Context(), device, "file.offer", offer)
	code := 200
	if !delivered {
		code = 409
	}
	response := map[string]any{"id": id, "name": name, "delivered": delivered}
	if !delivered {
		response["code"] = "offline"
	}
	writeJSON(w, code, response)
}
