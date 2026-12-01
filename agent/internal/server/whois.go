package server

import (
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"net"
	"net/http"
	"net/url"
	"strings"
	"time"
)

// WhoIs resuelve el nombre del nodo Tailscale dueño de una dirección remota.
type WhoIs interface {
	Node(ctx context.Context, remoteAddr string) (string, error)
}

// DefaultTailscaleSocket es el socket del LocalAPI.
const DefaultTailscaleSocket = "/var/run/tailscale/tailscaled.sock"

// TailscaleWhoIs consulta el LocalAPI por socket unix.
type TailscaleWhoIs struct {
	Socket string
	client *http.Client
}

// NewTailscaleWhoIs crea el cliente del LocalAPI.
func NewTailscaleWhoIs(socket string) *TailscaleWhoIs {
	return &TailscaleWhoIs{Socket: socket, client: &http.Client{
		Timeout: 3 * time.Second,
		Transport: &http.Transport{
			DialContext: func(ctx context.Context, _, _ string) (net.Conn, error) {
				var d net.Dialer
				return d.DialContext(ctx, "unix", socket)
			},
		},
	}}
}

// Node devuelve la primera etiqueta del nombre del nodo (p. ej. "my-phone").
func (t *TailscaleWhoIs) Node(ctx context.Context, remoteAddr string) (string, error) {
	req, err := http.NewRequestWithContext(ctx, http.MethodGet,
		"http://local-tailscaled.sock/localapi/v0/whois?addr="+url.QueryEscape(remoteAddr), nil)
	if err != nil {
		return "", err
	}
	resp, err := t.client.Do(req)
	if err != nil {
		return "", err
	}
	defer resp.Body.Close()
	if resp.StatusCode != http.StatusOK {
		return "", fmt.Errorf("whois: status %d", resp.StatusCode)
	}
	var out struct {
		Node struct {
			Name         string `json:"Name"`
			ComputedName string `json:"ComputedName"`
		} `json:"Node"`
	}
	if err := json.NewDecoder(http.MaxBytesReader(nil, resp.Body, 1<<20)).Decode(&out); err != nil {
		return "", err
	}
	name := strings.TrimSuffix(out.Node.Name, ".")
	if i := strings.IndexByte(name, '.'); i >= 0 {
		name = name[:i]
	}
	if name == "" {
		name = out.Node.ComputedName
	}
	if name == "" {
		return "", errors.New("whois: node has no name")
	}
	return name, nil
}
