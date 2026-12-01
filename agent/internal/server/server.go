// Package server implementa el agente drsconnect: HTTP + WebSocket con doble autenticación.
package server

import (
	"context"
	"encoding/json"
	"errors"
	"log/slog"
	"net/http"
	"os"
	"regexp"
	"strings"
	"sync"
	"time"

	"github.com/tonyslabs/drsconnect/agent/internal/store"
)

// Version del agente (sobrescribible con -ldflags).
var Version = "0.1.0"

// Options configura el servidor.
type Options struct {
	Host         string
	Addr         string // dirección anunciada por `drsconnectd pair`
	AllowedNodes []string
	DownloadDir  string
	MaxUpload    int64
	PingEvery    time.Duration
	PongTimeout  time.Duration
}

// Server es el agente.
type Server struct {
	opts    Options
	store   *store.Store
	pairing *store.Pairing
	whois   WhoIs
	actions Actions
	log     *slog.Logger
	start   time.Time
	uploads chan struct{}
	outbox  *outbox

	mu       sync.Mutex
	sessions map[*session]struct{}
}

// New construye el servidor con sus dependencias inyectables.
func New(opts Options, st *store.Store, pr *store.Pairing, w WhoIs, r Runner, log *slog.Logger) *Server {
	if opts.MaxUpload <= 0 {
		opts.MaxUpload = MaxUploadDefault
	}
	if opts.PingEvery <= 0 {
		opts.PingEvery = 20 * time.Second
	}
	if opts.PongTimeout <= 0 {
		opts.PongTimeout = 60 * time.Second
	}
	if log == nil {
		log = slog.New(slog.NewTextHandler(os.Stderr, nil))
	}
	return &Server{opts: opts, store: st, pairing: pr, whois: w, actions: Actions{R: r}, log: log,
		start: time.Now(), outbox: newOutbox(time.Now), uploads: make(chan struct{}, 4), sessions: map[*session]struct{}{}}
}

type ctxKey int

const deviceKey ctxKey = 0

func deviceOf(r *http.Request) string {
	d, _ := r.Context().Value(deviceKey).(string)
	return d
}

// Handler devuelve el mux público.
func (s *Server) Handler() http.Handler {
	mux := http.NewServeMux()
	mux.HandleFunc("POST /v1/pair", s.layer1(s.handlePair))
	mux.HandleFunc("GET /v1/status", s.layer1(s.layer2(s.handleStatus)))
	mux.HandleFunc("GET /v1/ws", s.layer1(s.layer2(s.handleWS)))
	mux.HandleFunc("PUT /v1/files/{name}", s.layer1(s.layer2(s.handlePutFile)))
	mux.HandleFunc("GET /v1/outbox/{id}", s.layer1(s.layer2(s.handleOutbox)))
	mux.HandleFunc("GET /v1/files", s.layer1(s.layer2(s.handleListFiles)))
	return s.logRequests(mux)
}

// layer1: WhoIs con la dirección remota real de la conexión; falla cerrado.
func (s *Server) layer1(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		ctx, cancel := context.WithTimeout(r.Context(), 4*time.Second)
		defer cancel()
		node, err := s.whois.Node(ctx, r.RemoteAddr)
		if err != nil || !s.nodeAllowed(node) {
			s.log.Warn("node rejected", "path", r.URL.Path)
			http.Error(w, "forbidden", http.StatusForbidden)
			return
		}
		next(w, r)
	}
}

func (s *Server) nodeAllowed(node string) bool {
	for _, a := range s.opts.AllowedNodes {
		if node != "" && strings.EqualFold(a, node) {
			return true
		}
	}
	return false
}

// layer2: token Bearer contra los hashes guardados.
func (s *Server) layer2(next http.HandlerFunc) http.HandlerFunc {
	return func(w http.ResponseWriter, r *http.Request) {
		h := r.Header.Get("Authorization")
		tok, ok := strings.CutPrefix(h, "Bearer ")
		if !ok || tok == "" {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		dev, ok := s.store.Authenticate(tok)
		if !ok {
			http.Error(w, "unauthorized", http.StatusUnauthorized)
			return
		}
		next(w, r.WithContext(context.WithValue(r.Context(), deviceKey, dev)))
	}
}

func writeJSON(w http.ResponseWriter, code int, v any) {
	w.Header().Set("Content-Type", "application/json")
	w.WriteHeader(code)
	_ = json.NewEncoder(w).Encode(v)
}

func (s *Server) handleStatus(w http.ResponseWriter, r *http.Request) {
	writeJSON(w, 200, map[string]any{"v": 1, "host": s.opts.Host,
		"uptime_s": int(time.Since(s.start).Seconds()), "version": Version})
}

var deviceName = regexp.MustCompile(`^[A-Za-z0-9][A-Za-z0-9 ._-]{0,31}$`)

func (s *Server) handlePair(w http.ResponseWriter, r *http.Request) {
	var req struct {
		Code string `json:"code"`
		Name string `json:"name"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(w, r.Body, 1<<10)).Decode(&req); err != nil {
		http.Error(w, "invalid request", http.StatusBadRequest)
		return
	}
	if err := s.pairing.Redeem(req.Code); err != nil {
		code := http.StatusUnauthorized
		if errors.Is(err, store.ErrLocked) {
			code = http.StatusTooManyRequests
		}
		s.log.Warn("pairing rejected", "reason", err.Error())
		http.Error(w, "unauthorized", code)
		return
	}
	if !deviceName.MatchString(req.Name) {
		http.Error(w, "invalid device name", http.StatusBadRequest)
		return
	}
	token, err := s.store.Add(req.Name)
	if err != nil {
		http.Error(w, "internal error", http.StatusInternalServerError)
		return
	}
	s.closeDevice(req.Name) // un re-emparejamiento invalida sesiones previas
	s.log.Info("device paired", "device", req.Name)
	writeJSON(w, 200, map[string]string{"token": token})
}

// RevokeDevice borra el token y cierra las sesiones activas.
func (s *Server) RevokeDevice(name string) (bool, error) {
	ok, err := s.store.Revoke(name)
	s.closeDevice(name)
	return ok, err
}
