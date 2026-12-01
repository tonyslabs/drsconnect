package server

import (
	"context"
	"encoding/json"
	"net/http"
	"sync"
	"time"

	"github.com/coder/websocket"
)

const (
	maxFrame       = 64 << 10
	maxMovePerSec  = 120
	maxInvalidPerM = 20
	maxNotifKeys   = 256
)

type envelope struct {
	V    int             `json:"v"`
	ID   string          `json:"id"`
	Type string          `json:"type"`
	Body json.RawMessage `json:"body"`
}

type session struct {
	device string
	conn   *websocket.Conn
	cancel context.CancelFunc

	mu       sync.Mutex
	held     map[string]bool
	invalid  []time.Time
	moveWin  time.Time
	moveCnt  int
	notif    map[string]bool
	battery  int
	charging bool
	hello    bool
}

// allowMove implementa el tope de 120 pointer.move/s (ventana fija de 1 s).
func (se *session) allowMove(now time.Time) bool {
	se.mu.Lock()
	defer se.mu.Unlock()
	if now.Sub(se.moveWin) >= time.Second {
		se.moveWin, se.moveCnt = now, 0
	}
	se.moveCnt++
	return se.moveCnt <= maxMovePerSec
}

// recordInvalid cuenta un inválido; true si se superan 20 en un minuto.
func (se *session) recordInvalid(now time.Time) bool {
	se.mu.Lock()
	defer se.mu.Unlock()
	keep := se.invalid[:0]
	for _, t := range se.invalid {
		if now.Sub(t) < time.Minute {
			keep = append(keep, t)
		}
	}
	se.invalid = append(keep, now)
	return len(se.invalid) > maxInvalidPerM
}

func (s *Server) closeDevice(name string) {
	s.mu.Lock()
	var victims []*session
	for se := range s.sessions {
		if se.device == name {
			victims = append(victims, se)
		}
	}
	s.mu.Unlock()
	for _, se := range victims {
		_ = se.conn.Close(websocket.StatusPolicyViolation, "revoked")
		se.cancel()
	}
}

func (s *Server) deviceState(name string) (bool, int) {
	s.mu.Lock()
	defer s.mu.Unlock()
	for se := range s.sessions {
		if se.device == name {
			se.mu.Lock()
			b := se.battery
			se.mu.Unlock()
			return true, b
		}
	}
	return false, 0
}

func (s *Server) handleWS(w http.ResponseWriter, r *http.Request) {
	conn, err := websocket.Accept(w, r, nil)
	if err != nil {
		return
	}
	conn.SetReadLimit(maxFrame)
	ctx, cancel := context.WithCancel(r.Context())
	defer cancel()
	se := &session{device: deviceOf(r), conn: conn, cancel: cancel,
		held: map[string]bool{}, notif: map[string]bool{}}
	s.mu.Lock()
	s.sessions[se] = struct{}{}
	s.mu.Unlock()
	s.log.Info("session opened", "device", se.device)
	defer func() {
		s.mu.Lock()
		delete(s.sessions, se)
		s.mu.Unlock()
		s.releaseAll(se)
		_ = conn.CloseNow()
		s.log.Info("session closed", "device", se.device)
	}()

	go func() { // ping/pong
		t := time.NewTicker(s.opts.PingEvery)
		defer t.Stop()
		for {
			select {
			case <-ctx.Done():
				return
			case <-t.C:
				pctx, c := context.WithTimeout(ctx, s.opts.PongTimeout)
				err := conn.Ping(pctx)
				c()
				if err != nil {
					_ = conn.Close(websocket.StatusGoingAway, "ping timeout")
					cancel()
					return
				}
			}
		}
	}()

	for {
		typ, data, err := conn.Read(ctx)
		if err != nil {
			return
		}
		if typ != websocket.MessageText {
			if s.bad(ctx, se, "", "invalid", "expected text") {
				return
			}
			continue
		}
		if s.dispatch(ctx, se, data) {
			return
		}
	}
}

// releaseAll suelta los botones apretados al cerrar el socket.
func (s *Server) releaseAll(se *session) {
	se.mu.Lock()
	var btns []string
	for b := range se.held {
		btns = append(btns, b)
	}
	se.held = map[string]bool{}
	se.mu.Unlock()
	for _, b := range btns {
		_ = s.actions.Up(b)
	}
}

func (s *Server) send(ctx context.Context, se *session, typ string, body any) error {
	id, err := randomID()
	if err != nil {
		return err
	}
	data, err := json.Marshal(map[string]any{"v": 1, "id": id, "type": typ, "body": body})
	if err != nil {
		return err
	}
	wctx, c := context.WithTimeout(ctx, 5*time.Second)
	defer c()
	return se.conn.Write(wctx, websocket.MessageText, data)
}

func (s *Server) push(ctx context.Context, device, typ string, body any) bool {
	s.mu.Lock()
	var sessions []*session
	for se := range s.sessions {
		if se.device == device {
			sessions = append(sessions, se)
		}
	}
	s.mu.Unlock()
	delivered := false
	for _, se := range sessions {
		if s.send(ctx, se, typ, body) == nil {
			delivered = true
		}
	}
	return delivered
}

// bad cuenta un mensaje inválido, responde error y devuelve true si hay que cerrar.
func (s *Server) bad(ctx context.Context, se *session, id, code, msg string) bool {
	s.send(ctx, se, "error", map[string]string{"in_reply_to": id, "code": code, "message": msg})
	if se.recordInvalid(time.Now()) {
		_ = se.conn.Close(websocket.StatusPolicyViolation, "too many invalid messages")
		return true
	}
	return false
}

// dispatch procesa un frame; true si el socket debe cerrarse.
func (s *Server) dispatch(ctx context.Context, se *session, data []byte) bool {
	var env envelope
	if err := json.Unmarshal(data, &env); err != nil || env.V != 1 || env.Type == "" {
		return s.bad(ctx, se, env.ID, "invalid", "malformed message")
	}
	start := time.Now()
	res, err := s.handleMessage(ctx, se, env)
	switch res {
	case resDrop:
		return false
	case resUnknown:
		return s.bad(ctx, se, env.ID, "unknown_type", "unknown type")
	}
	if err != nil {
		if res == resInvalid {
			return s.bad(ctx, se, env.ID, "invalid", "invalid value")
		}
		s.log.Warn("message failed", "device", se.device, "type", env.Type, "dur", time.Since(start))
		return false
	}
	if env.Type != "pointer.move" {
		s.log.Info("message", "device", se.device, "type", env.Type, "result", "ok", "dur", time.Since(start))
	}
	return false
}

type result int

const (
	resOK result = iota
	resInvalid
	resUnknown
	resDrop
	resFail
)

func decode(raw json.RawMessage, v any) error {
	if len(raw) == 0 {
		return ErrInvalid
	}
	return json.Unmarshal(raw, v)
}

func (s *Server) handleMessage(ctx context.Context, se *session, env envelope) (result, error) {
	a := s.actions
	fail := func(err error) (result, error) {
		if err == nil {
			return resOK, nil
		}
		return resInvalidOrFail(err), err
	}
	switch env.Type {
	case "hello":
		var b struct {
			Name     string `json:"name"`
			Battery  int    `json:"battery"`
			Charging bool   `json:"charging"`
			App      string `json:"app"`
		}
		if decode(env.Body, &b) != nil || b.Battery < 0 || b.Battery > 100 {
			return resInvalid, ErrInvalid
		}
		se.mu.Lock()
		se.battery, se.charging, se.hello = b.Battery, b.Charging, true
		se.mu.Unlock()
		s.send(ctx, se, "hello.ack", map[string]string{"host": s.opts.Host, "version": Version})
	case "battery":
		var b struct {
			Battery  int  `json:"battery"`
			Charging bool `json:"charging"`
		}
		if decode(env.Body, &b) != nil || b.Battery < 0 || b.Battery > 100 {
			return resInvalid, ErrInvalid
		}
		se.mu.Lock()
		se.battery, se.charging = b.Battery, b.Charging
		se.mu.Unlock()
	case "notification.posted":
		var b struct{ Key, App, Title, Text string }
		if decode(env.Body, &b) != nil || b.Key == "" || len(b.Key) > 512 {
			return resInvalid, ErrInvalid
		}
		se.mu.Lock()
		if len(se.notif) < maxNotifKeys {
			se.notif[b.Key] = true
		}
		se.mu.Unlock()
		return fail(a.Notify(b.Key, b.App, b.Title, b.Text))
	case "notification.removed":
		var b struct{ Key string }
		if decode(env.Body, &b) != nil || b.Key == "" {
			return resInvalid, ErrInvalid
		}
		se.mu.Lock()
		known := se.notif[b.Key]
		delete(se.notif, b.Key)
		se.mu.Unlock()
		if !known {
			return resOK, nil
		}
		return fail(a.CloseNotify(b.Key))
	case "clipboard.push":
		var b struct{ Text string }
		if decode(env.Body, &b) != nil {
			return resInvalid, ErrInvalid
		}
		return fail(a.Clipboard(b.Text))
	case "pointer.move":
		var b struct{ DX, DY int }
		if err := decode(env.Body, &b); err != nil || b.DX < -maxMove || b.DX > maxMove || b.DY < -maxMove || b.DY > maxMove {
			return resInvalid, ErrInvalid
		}
		if !se.allowMove(time.Now()) {
			return resDrop, nil
		}
		return fail(a.Move(b.DX, b.DY))
	case "pointer.click":
		var b struct {
			Button string
			Count  *int
		}
		if decode(env.Body, &b) != nil {
			return resInvalid, ErrInvalid
		}
		c := 1
		if b.Count != nil {
			c = *b.Count
		}
		return fail(a.Click(b.Button, c))
	case "pointer.down", "pointer.up":
		var b struct{ Button string }
		if decode(env.Body, &b) != nil {
			return resInvalid, ErrInvalid
		}
		if env.Type == "pointer.down" {
			err := a.Down(b.Button)
			if err == nil {
				se.mu.Lock()
				se.held[b.Button] = true
				se.mu.Unlock()
			}
			return fail(err)
		}
		err := a.Up(b.Button)
		if err == nil {
			se.mu.Lock()
			delete(se.held, b.Button)
			se.mu.Unlock()
		}
		return fail(err)
	case "pointer.scroll":
		var b struct{ DX, DY int }
		if decode(env.Body, &b) != nil {
			return resInvalid, ErrInvalid
		}
		return fail(a.Scroll(b.DX, b.DY))
	case "key.press":
		var b struct{ Key string }
		if decode(env.Body, &b) != nil {
			return resInvalid, ErrInvalid
		}
		return fail(a.Key(b.Key))
	case "text.type":
		var b struct{ Text string }
		if decode(env.Body, &b) != nil {
			return resInvalid, ErrInvalid
		}
		return fail(a.Type(b.Text))
	default:
		return resUnknown, nil
	}
	return resOK, nil
}

func resInvalidOrFail(err error) result {
	if isInvalid(err) {
		return resInvalid
	}
	return resFail
}
