package plugins

import (
	"os"
	"path/filepath"
	"runtime"
	"testing"
)

func TestAgentCompatibilityReportsOnlyHostExecutables(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("test uses POSIX executable permissions")
	}
	binDir := t.TempDir()
	for _, name := range []string{"claude", "codex", "agy", "opencode", "dsh"} {
		path := filepath.Join(binDir, name)
		if err := os.WriteFile(path, []byte("#!/bin/sh\nexit 0\n"), 0o755); err != nil {
			t.Fatal(err)
		}
	}
	t.Setenv("PATH", binDir)
	a := &AgentSkills{agyBin: func() string { return "agy" }}
	checks := a.compatibility()
	if len(checks) != 5 {
		t.Fatalf("got %d agent checks, want 5", len(checks))
	}
	for _, check := range checks {
		if check.Status != "ready" || !check.ExecutableFound || check.SkillFormat != "SKILL.md" {
			t.Errorf("%s: unexpected compatibility result: %+v", check.ID, check)
		}
		if check.Reason == "" {
			t.Errorf("%s: missing evidence explanation", check.ID)
		}
	}
}

func TestAgentCompatibilityMarksMissingCLIsSetupNeeded(t *testing.T) {
	t.Setenv("PATH", t.TempDir())
	a := &AgentSkills{agyBin: func() string { return "agy" }}
	for _, check := range a.compatibility() {
		if check.Status != "setup_needed" || check.ExecutableFound {
			t.Errorf("%s: unexpected missing-runtime result: %+v", check.ID, check)
		}
	}
}
