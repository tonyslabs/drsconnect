package config

import (
	"os"
	"path/filepath"
	"testing"
)

func TestLoadCreatesDefaults(t *testing.T) {
	p := filepath.Join(t.TempDir(), "sub", "config.toml")
	c, err := Load(p)
	if err != nil {
		t.Fatal(err)
	}
	if len(c.AllowedNodes) != 0 || c.Listen != "" {
		t.Fatalf("%+v", c)
	}
	h, _ := os.UserHomeDir()
	if c.DownloadDir != filepath.Join(h, "Downloads/drsconnect") {
		t.Fatal(c.DownloadDir)
	}
	if _, err := os.Stat(p); err != nil {
		t.Fatal("no creó el archivo")
	}
}

func TestValidateListen(t *testing.T) {
	for _, bad := range []string{"0.0.0.0:7474", ":7474", "[::]:7474", "localhost:1", "x"} {
		if ValidateListen(bad) == nil {
			t.Errorf("%q aceptado", bad)
		}
	}
	if err := ValidateListen("192.0.2.10:7474"); err != nil {
		t.Fatal(err)
	}
}
