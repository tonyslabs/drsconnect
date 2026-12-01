// Package config carga ~/.config/drsconnect/config.toml (valores por defecto del contrato).
package config

import (
	"errors"
	"fmt"
	"net"
	"os"
	"path/filepath"
	"strings"

	toml "github.com/pelletier/go-toml/v2"
)

// Config es la configuración del agente.
type Config struct {
	Listen       string   `toml:"listen"`
	AllowedNodes []string `toml:"allowed_nodes"`
	DownloadDir  string   `toml:"download_dir"`
}

const defaultFile = `# drsconnect agent
listen = ""               # empty = tailscale0 IP : 7474
# Example: allowed_nodes = ["my-phone"]
allowed_nodes = []
download_dir = "~/Downloads/drsconnect"
`

// Default devuelve los valores por defecto del contrato.
func Default() Config {
	return Config{AllowedNodes: []string{}, DownloadDir: "~/Downloads/drsconnect"}
}

// Dir devuelve el directorio de estado (~/.config/drsconnect, o $DRSCONNECT_CONFIG_DIR).
func Dir() (string, error) {
	if d := os.Getenv("DRSCONNECT_CONFIG_DIR"); d != "" {
		return d, nil
	}
	h, err := os.UserHomeDir()
	if err != nil {
		return "", err
	}
	return filepath.Join(h, ".config", "drsconnect"), nil
}

// ExpandHome sustituye un "~" inicial por el home.
func ExpandHome(p string) (string, error) {
	if p == "~" || strings.HasPrefix(p, "~/") {
		h, err := os.UserHomeDir()
		if err != nil {
			return "", err
		}
		return filepath.Join(h, strings.TrimPrefix(p, "~")), nil
	}
	return p, nil
}

// Load lee la config en path; si no existe la crea con los valores por defecto.
func Load(path string) (Config, error) {
	cfg := Default()
	data, err := os.ReadFile(path)
	if errors.Is(err, os.ErrNotExist) {
		if err := os.MkdirAll(filepath.Dir(path), 0o700); err != nil {
			return cfg, err
		}
		if err := os.WriteFile(path, []byte(defaultFile), 0o600); err != nil {
			return cfg, err
		}
		data = []byte(defaultFile)
	} else if err != nil {
		return cfg, err
	}
	if err := toml.Unmarshal(data, &cfg); err != nil {
		return cfg, fmt.Errorf("invalid config.toml: %w", err)
	}
	if cfg.DownloadDir == "" {
		cfg.DownloadDir = Default().DownloadDir
	}
	if cfg.DownloadDir, err = ExpandHome(cfg.DownloadDir); err != nil {
		return cfg, err
	}
	return cfg, nil
}

// ValidateListen exige host:puerto con una IP concreta (nunca sin especificar).
func ValidateListen(addr string) error {
	host, port, err := net.SplitHostPort(addr)
	if err != nil {
		return fmt.Errorf("invalid listen address %q: %w", addr, err)
	}
	ip := net.ParseIP(host)
	if ip == nil || ip.IsUnspecified() {
		return fmt.Errorf("listen address %q rejected: use a specific IP address, never 0.0.0.0/::", addr)
	}
	if port == "" {
		return errors.New("listen port is missing")
	}
	return nil
}

// TailscaleListen devuelve "<ip de tailscale0>:7474" o un error claro.
func TailscaleListen() (string, error) {
	ifc, err := net.InterfaceByName("tailscale0")
	if err != nil {
		return "", fmt.Errorf("tailscale0 interface not found (is Tailscale running?): %w", err)
	}
	addrs, err := ifc.Addrs()
	if err != nil {
		return "", err
	}
	for _, a := range addrs {
		if ipn, ok := a.(*net.IPNet); ok {
			if v4 := ipn.IP.To4(); v4 != nil {
				return net.JoinHostPort(v4.String(), "7474"), nil
			}
		}
	}
	return "", errors.New("tailscale0 has no IPv4 address; refusing to listen elsewhere")
}
