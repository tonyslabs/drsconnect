package server

import (
	"context"
	"os/exec"
	"strings"
)

// Runner ejecuta procesos externos. Nunca hay shell: nombre fijo + argumentos validados.
type Runner interface {
	Run(ctx context.Context, name string, args []string, stdin string) error
}

// ExecRunner es el Runner real basado en exec.Command.
type ExecRunner struct{}

// Run ejecuta name con args (sin shell). stdout/stderr van a /dev/null.
func (ExecRunner) Run(ctx context.Context, name string, args []string, stdin string) error {
	cmd := exec.CommandContext(ctx, name, args...)
	cmd.Stdin = strings.NewReader(stdin)
	return cmd.Run()
}
