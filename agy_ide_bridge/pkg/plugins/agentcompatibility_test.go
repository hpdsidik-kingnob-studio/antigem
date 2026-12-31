package plugins

import (
	"os"
	"path/filepath"
	"runtime"
	"testing"
)

func TestProbeRuntimeVersion(t *testing.T) {
	if runtime.GOOS == "windows" {
		t.Skip("test uses a POSIX executable")
	}
	bin := filepath.Join(t.TempDir(), "agent")
	if err := os.WriteFile(bin, []byte("#!/bin/sh\nprintf 'agent 1.2.3\\n'\n"), 0o755); err != nil {
		t.Fatal(err)
	}
	if got := probeRuntimeVersion(bin); got != "agent 1.2.3" {
		t.Fatalf("version = %q, want %q", got, "agent 1.2.3")
	}
}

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
	a := &AgentSkills{home: t.TempDir(), agyBin: func() string { return "agy" }}
	checks := a.compatibility()
	if len(checks) != 5 {
		t.Fatalf("got %d agent checks, want 5", len(checks))
	}
	for _, check := range checks {
		if check.Status != "ready" || !check.RuntimeAvailable || check.SkillFormat != "SKILL.md" || check.LoaderStatus != "documented" || check.SkillRoot == "" {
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
		if check.Status != "setup_needed" || check.RuntimeAvailable || check.LoaderStatus != "unavailable" {
			t.Errorf("%s: unexpected missing-runtime result: %+v", check.ID, check)
		}
	}
}

func TestAgentCompatibilityHonorsManagerDisabledState(t *testing.T) {
	a := &AgentSkills{}
	a.SetRuntimeResolvers(map[string]RuntimeResolver{
		"claude": func() (string, string, string) {
			return "", "unavailable", "Claude Code dinonaktifkan."
		},
	})
	checks := a.compatibility()
	for _, check := range checks {
		if check.ID == "claude" {
			if check.Status != "unavailable" || check.RuntimeAvailable {
				t.Fatalf("disabled agent should be unavailable: %+v", check)
			}
			return
		}
	}
	t.Fatal("Claude Code compatibility result missing")
}
