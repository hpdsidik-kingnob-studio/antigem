package plugins

import (
	"os/exec"
	"strings"
)

// RuntimeResolver returns the resolved executable path, a status (ready, setup_needed or unavailable),
// and an evidence-based explanation. Provider authentication is intentionally out of scope.
type RuntimeResolver func() (path string, status string, reason string)

// SetRuntimeResolvers lets the bridge use each agent manager's own binary-resolution logic.
func (a *AgentSkills) SetRuntimeResolvers(resolvers map[string]RuntimeResolver) {
	a.runtimeResolvers = resolvers
}

type agentRuntimeCheck struct {
	ID              string `json:"id"`
	Status          string `json:"status"`
	RuntimeAvailable bool   `json:"runtime_available"`
	Executable      string `json:"executable,omitempty"`
	SkillFormat     string `json:"skill_format"`
	SkillRoot       string `json:"skill_root"`
	LoaderStatus    string `json:"loader_status"`
	Reason          string `json:"reason"`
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

// compatibility is evaluated by the bridge, so the result belongs to the selected execution host.
func (a *AgentSkills) compatibility() []agentRuntimeCheck {
	agyCommand := ""
	if a.agyBin != nil {
		agyCommand = a.agyBin()
	}
	candidates := []struct{ id, command string }{
		{id: "claude", command: "claude"},
		{id: "codex", command: "codex"},
		{id: "agy", command: agyCommand},
		{id: "opencode", command: "opencode"},
		{id: "dsh", command: "dsh"},
	}
	out := make([]agentRuntimeCheck, 0, len(candidates))
	for _, item := range candidates {
		check := agentRuntimeCheck{ID: item.id, SkillFormat: "SKILL.md"}
		if root, err := a.skillsDir(item.id); err == nil {
			check.SkillRoot = root
		}
		if resolver := a.runtimeResolvers[item.id]; resolver != nil {
			path, status, reason := resolver()
			check.Status, check.Reason = status, reason
			check.RuntimeAvailable = status == "ready"
			if check.RuntimeAvailable {
				check.LoaderStatus = "documented"
			} else {
				check.LoaderStatus = "unavailable"
			}
			if path != "" {
				check.Executable = path
			}
			if check.RuntimeAvailable {
				check.Reason = strings.TrimSpace(check.Reason + " Loader SKILL.md didokumentasikan pada root " + check.SkillRoot + "; autentikasi dan aktivasi skill spesifik belum diuji.")
			}
		} else {
			path, found := findAgentExecutable(item.command)
			check.RuntimeAvailable = found
			if found {
				check.Status = "ready"
				check.LoaderStatus = "documented"
				check.Executable = path
				check.Reason = "CLI ditemukan pada PATH host aktif dan loader SKILL.md didokumentasikan pada root di bawah; aktivasi skill tertentu dan autentikasi provider belum diuji."
			} else {
				check.Status = "setup_needed"
				check.LoaderStatus = "unavailable"
				check.Reason = "CLI tidak ditemukan pada PATH host aktif. Pasang atau konfigurasi runtime agent ini pada host tersebut."
			}
		}
		out = append(out, check)
	}
	return out
}
