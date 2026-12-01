package main

import (
	"encoding/json"
	"fmt"
	"net"
	"net/http"
	"os"
	"os/exec"
	"path/filepath"
	"strings"
	"testing"

	"github.com/tonyslabs/drsconnect/agent/internal/server"
	"github.com/tonyslabs/drsconnect/agent/internal/store"
)

// El proceso hijo ejercita main, incluidos los códigos de salida, sin cambiar el proceso de test.
func TestCLIHelper(t *testing.T) {
	if os.Getenv("DRSCONNECT_TEST_CLI") != "1" {
		return
	}
	for i, arg := range os.Args {
		if arg == "--" {
			os.Args = append([]string{"drsconnectd"}, os.Args[i+1:]...)
			main()
			return
		}
	}
	os.Exit(99)
}

func cli(t *testing.T, dir string, args ...string) (string, int) {
	t.Helper()
	a := append([]string{"-test.run=^TestCLIHelper$", "--"}, args...)
	cmd := exec.Command(os.Args[0], a...)
	cmd.Env = append(os.Environ(), "DRSCONNECT_TEST_CLI=1", "DRSCONNECT_CONFIG_DIR="+dir)
	out, err := cmd.CombinedOutput()
	if err == nil {
		return string(out), 0
	}
	if e, ok := err.(*exec.ExitError); ok {
		return string(out), e.ExitCode()
	}
	t.Fatal(err)
	return "", -1
}

func TestCLIVersionAndInvalidArgs(t *testing.T) {
	dir := t.TempDir()
	for _, tc := range []struct {
		args     []string
		code     int
		contains string
	}{
		{[]string{"version"}, 0, "drsconnectd " + server.Version},
		{nil, 2, "usage:"}, {[]string{"invalid"}, 2, "usage:"},
		{[]string{"ring", "mal"}, 1, "usage: drsconnectd ring"},
		{[]string{"send"}, 1, "usage: drsconnectd send"},
		{[]string{"revoke"}, 1, "usage: drsconnectd revoke <name>"},
		{[]string{"revoke", "a", "b"}, 1, "usage: drsconnectd revoke <name>"},
	} {
		out, code := cli(t, dir, tc.args...)
		if code != tc.code || !strings.Contains(out, tc.contains) {
			t.Errorf("%v: código %d, salida %q", tc.args, code, out)
		}
	}
}

func TestCLIOfflineStore(t *testing.T) {
	dir := t.TempDir()
	st, err := store.Open(filepath.Join(dir, "devices.json"))
	if err != nil {
		t.Fatal(err)
	}
	token, err := st.Add("S21")
	if err != nil {
		t.Fatal(err)
	}
	out, code := cli(t, dir, "devices")
	if code != 0 || !strings.Contains(out, "S21") {
		t.Fatalf("devices: %d %q", code, out)
	}
	out, code = cli(t, dir, "revoke", "S21")
	if code != 0 || !strings.Contains(out, "revoked") {
		t.Fatalf("revoke: %d %q", code, out)
	}
	st, err = store.Open(filepath.Join(dir, "devices.json"))
	if err != nil {
		t.Fatal(err)
	}
	if _, ok := st.Authenticate(token); ok {
		t.Fatal("token sigue válido")
	}
	out, code = cli(t, dir, "revoke", "S21")
	if code != 1 || !strings.Contains(out, "not found") {
		t.Fatalf("revoke ausente: %d %q", code, out)
	}
	out, code = cli(t, dir, "pair")
	if code != 1 || !strings.Contains(out, errNotRunning.Error()) {
		t.Fatalf("pair offline: %d %q", code, out)
	}
}

func TestCLIAdminSocket(t *testing.T) {
	dir := t.TempDir()
	ln, err := net.Listen("unix", adminSocket(dir))
	if err != nil {
		t.Fatal(err)
	}
	mux := http.NewServeMux()
	mux.HandleFunc("/pair", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "method", 405)
			return
		}
		fmt.Fprint(w, `{"code":"123456","addr":"host:7474","expires_in":60}`)
	})
	mux.HandleFunc("/devices", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet {
			http.Error(w, "method", 405)
			return
		}
		fmt.Fprint(w, `{"devices":[{"name":"S21","created":"today","online":true,"battery":84}]}`)
	})
	ringValues := make(chan bool, 2)
	mux.HandleFunc("/ring", func(w http.ResponseWriter, r *http.Request) {
		var b struct {
			On *bool `json:"on"`
		}
		if json.NewDecoder(r.Body).Decode(&b) != nil || b.On == nil {
			t.Error("ring inválido")
		}
		if b.On != nil {
			ringValues <- *b.On
		}
		fmt.Fprint(w, `{"delivered":true}`)
	})
	mux.HandleFunc("/send", func(w http.ResponseWriter, r *http.Request) {
		var b struct {
			Path string `json:"path"`
		}
		if json.NewDecoder(r.Body).Decode(&b) != nil || !filepath.IsAbs(b.Path) {
			t.Error("invalid path")
		}
		fmt.Fprint(w, `{"name":"foto.txt","delivered":true}`)
	})
	mux.HandleFunc("/revoke", func(w http.ResponseWriter, r *http.Request) {
		var body map[string]string
		if r.Method != http.MethodPost || json.NewDecoder(r.Body).Decode(&body) != nil || body["name"] != "S21" {
			http.Error(w, "bad request", 400)
			return
		}
		fmt.Fprint(w, `{"revoked":true}`)
	})
	srv := &http.Server{Handler: mux}
	go srv.Serve(ln)
	t.Cleanup(func() { srv.Close() })
	for _, tc := range []struct {
		args []string
		want []string
	}{
		{[]string{"ring"}, []string{"enabled"}},
		{[]string{"ring", "off"}, []string{"disabled"}},
		{[]string{"send", "foto.txt"}, []string{"foto.txt"}},
		{[]string{"pair"}, []string{"123456", "host:7474", "60"}},
		{[]string{"devices"}, []string{"S21", "online", "84%"}},
		{[]string{"revoke", "S21"}, []string{"S21", "revoked"}},
	} {
		out, code := cli(t, dir, tc.args...)
		if code != 0 {
			t.Fatalf("%v: %d %q", tc.args, code, out)
		}
		for _, want := range tc.want {
			if !strings.Contains(out, want) {
				t.Errorf("%v: falta %q en %q", tc.args, want, out)
			}
		}
	}
	if !<-ringValues || <-ringValues {
		t.Error("ring debe enviar on=true y luego on=false")
	}

}

func TestCLIAllow(t *testing.T) {
	dir := t.TempDir()
	out, code := cli(t, dir, "allow", "my-phone")
	if code != 0 || !strings.Contains(out, "systemctl --user restart drsconnectd") {
		t.Fatalf("add: %d %q", code, out)
	}
	path := filepath.Join(dir, "config.toml")
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	if !strings.Contains(string(data), "my-phone") {
		t.Fatal(string(data))
	}
	out, code = cli(t, dir, "allow", "my-phone")
	if code != 0 {
		t.Fatal(out)
	}
	out, code = cli(t, dir, "allow", "my-laptop")
	if code != 0 {
		t.Fatal(out)
	}
	out, code = cli(t, dir, "allow", "--list")
	if code != 0 || strings.Count(out, "my-phone") != 1 || !strings.Contains(out, "my-laptop") {
		t.Fatalf("list: %d %q", code, out)
	}
	out, code = cli(t, dir, "allow", "--remove", "my-phone")
	if code != 0 {
		t.Fatal(out)
	}
	out, code = cli(t, dir, "allow", "--list")
	if code != 0 || strings.Contains(out, "my-phone") || !strings.Contains(out, "my-laptop") {
		t.Fatalf("remove: %d %q", code, out)
	}
	for _, invalid := range []string{"-phone", "phone-", "Phone", "phone.example", "phone_name", strings.Repeat("a", 64)} {
		out, code = cli(t, dir, "allow", invalid)
		if code == 0 {
			t.Errorf("accepted %q: %s", invalid, out)
		}
	}
}

func TestRunRejectsEmptyAllowedNodes(t *testing.T) {
	out, code := cli(t, t.TempDir(), "run")
	if code == 0 || !strings.Contains(out, "drsconnectd allow <phone-tailscale-name>") {
		t.Fatalf("run: %d %q", code, out)
	}
}

func TestCLIAllowPreservesOtherConfig(t *testing.T) {
	dir := t.TempDir()
	path := filepath.Join(dir, "config.toml")
	original := "listen = \"192.0.2.1:7474\"\ndownload_dir = \"/tmp/downloads\"\ncustom_key = \"keep\"\nallowed_nodes = [\"old-phone\"]\n"
	if err := os.WriteFile(path, []byte(original), 0600); err != nil {
		t.Fatal(err)
	}
	out, code := cli(t, dir, "allow", "my-phone")
	if code != 0 {
		t.Fatal(out)
	}
	data, err := os.ReadFile(path)
	if err != nil {
		t.Fatal(err)
	}
	for _, want := range []string{"192.0.2.1:7474", "/tmp/downloads", "custom_key", "keep", "old-phone", "my-phone"} {
		if !strings.Contains(string(data), want) {
			t.Errorf("missing %q in %s", want, data)
		}
	}
}
