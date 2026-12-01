// drsconnectd is the drsconnect agent.
package main

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"flag"
	"fmt"
	"io"
	"log/slog"
	"net"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"syscall"
	"time"

	"github.com/tonyslabs/drsconnect/agent/internal/config"
	"github.com/tonyslabs/drsconnect/agent/internal/server"
	"github.com/tonyslabs/drsconnect/agent/internal/store"
)

func main() {
	if len(os.Args) < 2 {
		usage()
		os.Exit(2)
	}
	var err error
	switch os.Args[1] {
	case "run":
		err = cmdRun(os.Args[2:])
	case "allow":
		err = cmdAllow(os.Args[2:])
	case "pair":
		err = cmdPair()
	case "devices":
		err = cmdDevices()
	case "revoke":
		if len(os.Args) != 3 {
			err = errors.New("usage: drsconnectd revoke <name>")
		} else {
			err = cmdRevoke(os.Args[2])
		}
	case "ring":
		err = cmdRing(os.Args[2:])
	case "send":
		err = cmdSend(os.Args[2:])
	case "version":
		fmt.Println("drsconnectd", server.Version)
	default:
		usage()
		os.Exit(2)
	}
	if err != nil {
		fmt.Fprintln(os.Stderr, "error:", err)
		os.Exit(1)
	}
}

func usage() {
	fmt.Fprintln(os.Stderr, "usage: drsconnectd run [--listen ip:port] | allow <hostname> | allow --list | allow --remove <hostname> | pair | devices | revoke <name> | ring [on|off] | send <file> | version")
}

func adminSocket(dir string) string { return filepath.Join(dir, "admin.sock") }

func adminClient(dir string) *http.Client {
	return &http.Client{Timeout: 10 * time.Minute, Transport: &http.Transport{
		DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
			var d net.Dialer
			return d.DialContext(ctx, "unix", adminSocket(dir))
		}}}
}

// admin llama al servidor en marcha; errNotRunning si no responde.
var errNotRunning = errors.New("the agent is not running (drsconnectd run)")

func admin(method, path string, body any, out any) error {
	dir, err := config.Dir()
	if err != nil {
		return err
	}
	var rd io.Reader
	if body != nil {
		b, _ := json.Marshal(body)
		rd = bytes.NewReader(b)
	}
	req, _ := http.NewRequest(method, "http://drsconnectd"+path, rd)
	resp, err := adminClient(dir).Do(req)
	if err != nil {
		return errNotRunning
	}
	defer resp.Body.Close()
	if resp.StatusCode == http.StatusConflict {
		var result struct {
			Code string `json:"code"`
		}
		if json.NewDecoder(resp.Body).Decode(&result) == nil && result.Code == "offline" {
			return errors.New("the phone is offline")
		}
	}
	if resp.StatusCode != 200 {
		return fmt.Errorf("the agent responded with %d", resp.StatusCode)
	}
	return json.NewDecoder(resp.Body).Decode(out)
}

func cmdRing(args []string) error {
	if len(args) > 1 || (len(args) == 1 && args[0] != "on" && args[0] != "off") {
		return errors.New("usage: drsconnectd ring [on|off]")
	}
	on := len(args) == 0 || args[0] == "on"
	var out struct {
		Delivered bool `json:"delivered"`
	}
	if err := admin("POST", "/ring", map[string]bool{"on": on}, &out); err != nil {
		return err
	}
	if on {
		fmt.Println("Ring enabled")
	} else {
		fmt.Println("Ring disabled")
	}
	return nil
}

func cmdSend(args []string) error {
	if len(args) != 1 {
		return errors.New("usage: drsconnectd send <file>")
	}
	path, err := filepath.Abs(args[0])
	if err != nil {
		return errors.New("invalid path")
	}
	var out struct {
		Name      string `json:"name"`
		Delivered bool   `json:"delivered"`
	}
	if err = admin("POST", "/send", map[string]string{"path": path}, &out); err != nil {
		return err
	}
	fmt.Printf("File offered: %s\n", out.Name)
	return nil
}

func cmdPair() error {
	var out struct {
		Code      string `json:"code"`
		Addr      string `json:"addr"`
		ExpiresIn int    `json:"expires_in"`
	}
	if err := admin("POST", "/pair", nil, &out); err != nil {
		return err
	}
	fmt.Printf("Code: %s  (valid for %d s, single use)\nAgent: %s\n", out.Code, out.ExpiresIn, out.Addr)
	return nil
}

func cmdDevices() error {
	var out struct {
		Devices []struct {
			Name    string `json:"name"`
			Created string `json:"created"`
			Online  bool   `json:"online"`
			Battery int    `json:"battery"`
		} `json:"devices"`
	}
	if err := admin("GET", "/devices", nil, &out); err == nil {
		if len(out.Devices) == 0 {
			fmt.Println("no devices")
		}
		for _, d := range out.Devices {
			st := "offline"
			if d.Online {
				st = fmt.Sprintf("online, battery %d%%", d.Battery)
			}
			fmt.Printf("%-20s paired %s  %s\n", d.Name, d.Created, st)
		}
		return nil
	}
	st, err := openStore()
	if err != nil {
		return err
	}
	for _, d := range st.List() {
		fmt.Printf("%-20s paired %s\n", d.Name, d.Created.Format("2006-01-02 15:04"))
	}
	return nil
}

func cmdRevoke(name string) error {
	var out struct {
		Revoked bool `json:"revoked"`
	}
	err := admin("POST", "/revoke", map[string]string{"name": name}, &out)
	if errors.Is(err, errNotRunning) { // sin sesiones activas: basta editar el archivo
		st, e := openStore()
		if e != nil {
			return e
		}
		out.Revoked, err = st.Revoke(name)
	}
	if err != nil {
		return err
	}
	if !out.Revoked {
		return fmt.Errorf("device not found: %q", name)
	}
	fmt.Printf("device %q revoked\n", name)
	return nil
}

func openStore() (*store.Store, error) {
	dir, err := config.Dir()
	if err != nil {
		return nil, err
	}
	return store.Open(filepath.Join(dir, "devices.json"))
}

func cmdRun(args []string) error {
	fs := flag.NewFlagSet("run", flag.ExitOnError)
	listen := fs.String("listen", "", "ip:port (default: tailscale0 IP:7474)")
	_ = fs.Parse(args)

	dir, err := config.Dir()
	if err != nil {
		return err
	}
	cfg, err := config.Load(filepath.Join(dir, "config.toml"))
	if err != nil {
		return err
	}
	if len(cfg.AllowedNodes) == 0 {
		return errors.New("allowed_nodes is empty; run drsconnectd allow <phone-tailscale-name>")
	}
	addr := *listen
	if addr == "" {
		addr = cfg.Listen
	}
	if addr == "" {
		if addr, err = config.TailscaleListen(); err != nil {
			return err
		}
	}
	if err := config.ValidateListen(addr); err != nil {
		return err
	}
	st, err := openStore()
	if err != nil {
		return err
	}
	host, _ := os.Hostname()
	log := slog.New(slog.NewTextHandler(os.Stderr, nil))
	srv := server.New(server.Options{Host: host, Addr: addr, AllowedNodes: cfg.AllowedNodes,
		DownloadDir: cfg.DownloadDir}, st, store.NewPairing(),
		server.NewTailscaleWhoIs(server.DefaultTailscaleSocket), server.ExecRunner{}, log)

	ln, err := net.Listen("tcp", addr)
	if err != nil {
		return err
	}
	adm, err := listenAdmin(dir)
	if err != nil {
		return err
	}
	pub := &http.Server{Handler: srv.Handler(), ReadHeaderTimeout: 10 * time.Second, IdleTimeout: 120 * time.Second}
	adminSrv := &http.Server{Handler: srv.AdminHandler(), ReadHeaderTimeout: 5 * time.Second}

	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	errc := make(chan error, 2)
	go func() { errc <- pub.Serve(ln) }()
	go func() { errc <- adminSrv.Serve(adm) }()
	log.Info("drsconnectd listening", "addr", addr, "version", server.Version)
	select {
	case <-ctx.Done():
	case err = <-errc:
	}
	sctx, cancel := context.WithTimeout(context.Background(), 5*time.Second)
	defer cancel()
	_ = pub.Shutdown(sctx)
	_ = adminSrv.Shutdown(sctx)
	_ = os.Remove(adminSocket(dir))
	if errors.Is(err, http.ErrServerClosed) {
		err = nil
	}
	return err
}

func listenAdmin(dir string) (net.Listener, error) {
	if err := os.MkdirAll(dir, 0o700); err != nil {
		return nil, err
	}
	sock := adminSocket(dir)
	if c, err := net.DialTimeout("unix", sock, time.Second); err == nil {
		c.Close()
		return nil, errors.New("drsconnectd is already running")
	}
	_ = os.Remove(sock)
	old := syscall.Umask(0o177)
	ln, err := net.Listen("unix", sock)
	syscall.Umask(old)
	if err != nil {
		return nil, err
	}
	return ln, os.Chmod(sock, 0o600)
}

func cmdAllow(args []string) error {
	dir, err := config.Dir()
	if err != nil {
		return err
	}
	path := filepath.Join(dir, "config.toml")
	if len(args) == 1 && args[0] == "--list" {
		cfg, err := config.Load(path)
		if err != nil {
			return err
		}
		for _, node := range cfg.AllowedNodes {
			fmt.Println(node)
		}
		return nil
	}
	remove := len(args) == 2 && args[0] == "--remove"
	if !(len(args) == 1 && args[0] != "--list" || remove) {
		return errors.New("usage: drsconnectd allow <hostname> | allow --list | allow --remove <hostname>")
	}
	name := args[len(args)-1]
	changed, err := config.UpdateAllowedNodes(path, name, remove)
	if err != nil {
		return err
	}
	if changed {
		fmt.Printf("Allowed nodes updated. Restart the service: systemctl --user restart drsconnectd\n")
	} else {
		fmt.Println("Allowed nodes unchanged.")
	}
	return nil
}
