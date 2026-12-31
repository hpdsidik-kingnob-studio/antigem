package plugins

import (
	"os/exec"
	"strings"
)

// agentRuntimeCheck reports only what the bridge can prove on the selected execution host.
// It deliberately does not infer provider authentication from an installed CLI.
type agentRuntimeCheck struct {
	ID               string `json:"id"`
	Status           string `json:"status"`
	ExecutableFound  bool   `json:"executable_found"`
	Executable       string `json:"executable,omitempty"`
	SkillFormat      string `json:"skill_format"`
	Reason           string `json:"reason"`
}

func findAgentExecutable(candidate string) (string, bool) {
	candidate = strings.TrimSpace(candidate)
	if candidate == "" {
		return "", false
	}
	path, err := exec.LookPath(candidate)
	if err != nil {
		return "", false
	}
	return path, true
}

// compatibility is evaluated by the bridge, so the result belongs to the selected host,
// not the Android/desktop surface displaying Settings.
func (a *AgentSkills) compatibility() []agentRuntimeCheck {
	agyCommand := ""
	if a.agyBin != nil {
		agyCommand = a.agyBin()
	}
	candidates := []struct {
		id, command string
	}{
		{id: "claude", command: "claude"},
		{id: "codex", command: "codex"},
		{id: "agy", command: agyCommand},
		{id: "opencode", command: "opencode"},
		{id: "dsh", command: "dsh"},
	}
	out := make([]agentRuntimeCheck, 0, len(candidates))
	for _, item := range candidates {
		path, found := findAgentExecutable(item.command)
		check := agentRuntimeCheck{
			ID:          item.id,
			ExecutableFound: found,
			SkillFormat: "SKILL.md",
		}
		if found {
			check.Status = "ready"
			check.Executable = path
			check.Reason = "CLI ditemukan pada PATH host aktif; autentikasi provider belum diperiksa."
		} else {
			check.Status = "setup_needed"
			check.Reason = "CLI tidak ditemukan pada PATH host aktif. Pasang atau konfigurasi runtime agent ini pada host tersebut."
		}
		out = append(out, check)
	}
	return out
}
