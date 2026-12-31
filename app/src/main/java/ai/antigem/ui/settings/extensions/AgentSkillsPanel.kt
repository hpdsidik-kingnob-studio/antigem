package ai.antigem.ui.settings

import ai.antigem.ui.settings.components.SettingsDialogText
import ai.antigem.ui.components.RefreshIconButton
import ai.antigem.ui.settings.components.SettingsActions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.data.skills.AgentSkillDto
import ai.antigem.data.skills.AgentSkillsClient
import ai.antigem.data.skills.AgentSkillsBatchInspectResponse
import ai.antigem.data.skills.AgentCompatibilityResponse
import ai.antigem.data.skills.RepoSkillsInspectResponse
import ai.antigem.domain.model.AgentKind
import ai.antigem.theme.QuotaAmber
import ai.antigem.ui.claude.ClaudeCard
import ai.antigem.ui.components.AppToastHelper
import ai.antigem.ui.components.ChatToastType
import ai.antigem.ui.settings.components.settingsToggle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import kotlinx.coroutines.launch
import kotlinx.coroutines.ensureActive
import ai.antigem.i18n.L
import ai.antigem.ui.settings.search.searchableSetting
import ai.antigem.ui.settings.components.SettingsRule
import androidx.compose.material3.FilterChip
import androidx.compose.runtime.saveable.rememberSaveable

private fun toast(msg: String, ok: Boolean = true) =
    AppToastHelper.showToast(msg, if (ok) ChatToastType.SUCCESS else ChatToastType.ERROR)

/** Human-readable names used by the compatibility matrix. */
private fun agentName(agent: AgentKind): String = when (agent) {
    AgentKind.CLAUDE -> "Claude Code"
    AgentKind.CODEX -> "Codex"
    AgentKind.AGY -> "Antigravity"
    AgentKind.OPENCODE -> "OpenCode"
    AgentKind.DSH -> "DeepSeek Harness"
    else -> agent.name
}

private fun agentName(id: String): String = when (id) {
    "claude" -> "Claude Code"
    "codex" -> "Codex"
    "agy" -> "Antigravity"
    "opencode" -> "OpenCode"
    "dsh" -> "DeepSeek Harness"
    else -> id
}

/** Canonicalize common GitHub source spellings before duplicate inspection requests. */
private fun normalizeSkillSourceInput(raw: String): String {
    val value = raw.trim().substringBefore('#').substringBefore('?').trimEnd('/')
    val bare = value.removePrefix("https://github.com/").removePrefix("http://github.com/")
    val normalized = if (bare.matches(Regex("[^/\\s]+/[^/\\s]+(?:/(?:tree|blob)/.+)?"))) {
        "https://github.com/$bare"
    } else value
    return normalized.removeSuffix(".git")
}

@Composable
private fun PanelTitle(text: String) {
    Text(text, fontWeight = FontWeight.Bold, fontSize = 14.sp)
}

@Composable
private fun PanelHint(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 11.5.sp, lineHeight = 15.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f), modifier = modifier)
}

/** What the plugin formats a repository holds mean for [agent], when it has no skills to add. */
private fun pluginHint(agent: AgentKind, kinds: List<String>): String? {
    if (kinds.isEmpty()) return null
    return when (agent) {
        AgentKind.CLAUDE -> if ("claude-marketplace" in kinds) L.settings.agentSkills.thisRepositoryIsAClaudeCode else null
        AgentKind.CODEX -> if ("codex-plugin" in kinds || "claude-marketplace" in kinds) L.settings.agentSkills.thisRepositoryIsAPluginMarketplace else null
        AgentKind.AGY -> if ("agy-plugin" in kinds || "claude-plugin" in kinds || "claude-marketplace" in kinds) L.settings.agentSkills.thisRepositoryIsAPluginInstall else null
        AgentKind.OPENCODE, AgentKind.LOCAL, AgentKind.DSH -> null
    }
}

/**
 * The skills of one agent's own skills folder: add skills from a GitHub repository (pick which ones), update the
 * ones that came from GitHub, remove any. The same for every agent; only the folder differs (the bridge knows it).
 * Not scrollable itself: put it in a scrolling column.
 */
@Composable
fun AgentSkillsPanel(agent: AgentKind, onEditing: (Boolean, Boolean) -> Unit = { _, _ -> }) {
    SettingsRecords { endpoint ->
        androidx.compose.runtime.key(agent) { AgentSkillsContent(endpoint, agent, onEditing) }
    }
}

@Composable
private fun AgentSkillsContent(
    endpoint: ai.antigem.data.files.storage.StorageEndpoint, agent: AgentKind,
    onEditing: (Boolean, Boolean) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    var details by remember { mutableStateOf<AgentSkillDto?>(null) }
    var filter by rememberSaveable { mutableStateOf(0) }
    var replace by remember { mutableStateOf<(() -> Unit)?>(null) }
    val scope = rememberCoroutineScope()
    var skills by remember { mutableStateOf<List<AgentSkillDto>?>(null) }
    var dir by remember { mutableStateOf("") }
    var loadError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val busy = remember { mutableStateMapOf<String, String>() } // skill id → update | remove
    var confirmRemove by remember { mutableStateOf<AgentSkillDto?>(null) }

    var source by remember { mutableStateOf("") }
    var batchText by rememberSaveable { mutableStateOf("") }
    var batchFound by remember { mutableStateOf<AgentSkillsBatchInspectResponse?>(null) }
    var compatibility by remember { mutableStateOf<AgentCompatibilityResponse?>(null) }
    var batchInspecting by remember { mutableStateOf(false) }
    var batchError by remember { mutableStateOf<String?>(null) }
    val batchPicked = remember { mutableStateMapOf<String, Boolean>() }
    var inspecting by remember { mutableStateOf(false) }
    var found by remember { mutableStateOf<RepoSkillsInspectResponse?>(null) }
    var findError by remember { mutableStateOf<String?>(null) }
    // a repository AntiGem can't add by itself: (source, why) for the "Set up with AI" dialog
    var aiSetup by remember { mutableStateOf<Pair<String, String?>?>(null) }
    val picked = remember { mutableStateMapOf<String, Boolean>() } // repository path → add it
    var installing by remember { mutableStateOf(false) }

    if (agent != AgentKind.AGY) {
        ai.antigem.ui.settings.agents.AgentEditGuard((source.isNotBlank() || batchText.isNotBlank()) && !installing && !batchInspecting) {
            source = ""
            batchText = ""
            batchFound = null
            batchPicked.clear()
            found = null
            picked.clear()
        }
    }
    androidx.compose.runtime.SideEffect { onEditing(source.isNotBlank() || batchText.isNotBlank(), installing || batchInspecting) }

    suspend fun reload() {
        loading = true
        compatibility = null // do not show a previous host's status while the selected endpoint changes
        try {
            val result = endpoint.forCurrentHost { AgentSkillsClient.list(agent) }
            kotlinx.coroutines.currentCoroutineContext().ensureActive()
            result.onSuccess { skills = it.skills; dir = it.dir; loadError = null }
                .onFailure { loadError = it.message ?: L.settings.agentSkills.couldNotListTheSkills }
            endpoint.forCurrentHost { AgentSkillsClient.compatibility() }
                .onSuccess { compatibility = it }
        } finally {
            loading = false
        }
    }
    var listed by remember { mutableStateOf(false) }
    if (LocalSettingsReady.current) LaunchedEffect(endpoint) {
        if (!listed) {
            reload()
            listed = true
        }
    }

    // turn a skill off (the agent stops loading it) or on again, the agent's own way (the bridge knows it)
    fun toggle(s: AgentSkillDto, on: Boolean) {
        busy[s.id] = "toggle"
        scope.launch {
            endpoint.forCurrentHost { AgentSkillsClient.setEnabled(agent, s.id, on) }
                .onSuccess {
                    toast(if (on) L.settings.agentSkills.nameTurnedOnStartANew(s.name) else L.settings.agentSkills.nameTurnedOffNewChatsWont(s.name))
                    reload()
                }
                .onFailure { toast(it.message ?: L.settings.agentSkills.couldNotChangeName(s.name), ok = false) }
            busy.remove(s.id)
        }
    }

    fun find() {
        val text = source.trim()
        if (text.isBlank() || inspecting) return
        inspecting = true
        found = null
        findError = null
        scope.launch {
            endpoint.forCurrentHost { AgentSkillsClient.inspect(agent, text) }
                .onSuccess { res ->
                    found = res
                    picked.clear()
                    res.skills.forEach { picked[it.path] = it.compatible }
                    // no skills, and no plugin this agent's Plugins page can take: an AI agent can set it up
                    if (res.skills.isEmpty() && pluginHint(agent, res.pluginKinds) == null) aiSetup = text to L.settings.agentSkills.itHasNoSkillsNoFolder
                }
                .onFailure {
                    val why = it.message ?: L.settings.agentSkills.couldNotReadTheRepository
                    findError = why
                    // a typo in the link is fixed by hand; anything else (private repository, GitHub limits…) an agent may manage
                    if (!why.startsWith("Use owner/repo") && !why.startsWith("Invalid")) aiSetup = text to why
                }
            inspecting = false
        }
    }

    // Give each vendor a distinct search identity even though the importer is shared.
    val importTag = when (agent) {
        AgentKind.CLAUDE -> Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.agentSkills.addSkillsFromGithub, keywords = "repository import", page = "SKILLS")
        AgentKind.CODEX -> Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.settings.agentSkills.addSkillsFromGithub, keywords = "repository import", page = "SKILLS")
        AgentKind.OPENCODE -> Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.agentSkills.addSkillsFromGithub, keywords = "repository import", page = "SKILLS")
        AgentKind.DSH -> Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.settings.agentSkills.addSkillsFromGithub, keywords = "repository import", page = "SKILLS")
        else -> Modifier
    }
    val filterTag = when (agent) {
        AgentKind.CLAUDE -> Modifier.searchableSetting(SettingsSection.CLAUDE_PAGE, L.settings.extensions.filter, keywords = "enabled disabled skills", page = "SKILLS")
        AgentKind.CODEX -> Modifier.searchableSetting(SettingsSection.CODEX_PAGE, L.settings.extensions.filter, keywords = "enabled disabled skills", page = "SKILLS")
        AgentKind.OPENCODE -> Modifier.searchableSetting(SettingsSection.OPENCODE_PAGE, L.settings.extensions.filter, keywords = "enabled disabled skills", page = "SKILLS")
        AgentKind.DSH -> Modifier.searchableSetting(SettingsSection.DSH_PAGE, L.settings.extensions.filter, keywords = "enabled disabled skills", page = "SKILLS")
        else -> Modifier
    }
    ClaudeCard {
        ToolTarget(agent, project = null)
        Row(verticalAlignment = Alignment.CenterVertically) {
            PanelTitle("Kompatibilitas agent di host aktif")
            Spacer(Modifier.weight(1f))
            RefreshIconButton(loading) { scope.launch { reload() } }
        }
        PanelHint("Pemeriksaan memisahkan runtime dari dukungan loader yang terdokumentasi dan menampilkan root skill pada host terpilih. Ini tidak menguji login/provider atau membuktikan skill tertentu berhasil aktif.")
        compatibility?.agents?.forEach { check ->
            val agentName = when (check.id) {
                "claude" -> "Claude Code"
                "codex" -> "Codex"
                "agy" -> "Antigravity"
                "opencode" -> "OpenCode"
                "dsh" -> "DeepSeek Harness"
                else -> check.id
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.Top) {
                Text(agentName, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                Text(
                    when (check.status) { "ready" -> "Ready"; "setup_needed" -> "Setup needed"; else -> "Unavailable" },
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = when (check.status) { "ready" -> accent; "setup_needed" -> QuotaAmber; else -> MaterialTheme.colorScheme.error }
                )
            }
            PanelHint(check.reason)
            check.runtimeVersion?.takeIf { it.isNotBlank() }?.let { PanelHint("Versi runtime: $it") }
            if (check.skillRoot.isNotBlank()) {
                Text("Root skill: ${check.skillRoot}", fontSize = 10.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (compatibility == null) PanelHint("Memeriksa runtime pada host aktif…")
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
    }
    ClaudeCard {
        ToolTarget(agent, project = null)
        PanelTitle("Import banyak repository GitHub")
        PanelHint("Tempel beberapa URL atau owner/repo, satu sumber per baris. Skill dari semua sumber akan digabung untuk dipilih.")
        OutlinedTextField(
            value = batchText,
            onValueChange = { batchText = it; batchFound = null; batchError = null; batchPicked.clear() },
            modifier = Modifier.fillMaxWidth(),
            enabled = !batchInspecting && !installing,
            minLines = 3,
            maxLines = 6,
            placeholder = { Text("owner/repo\nhttps://github.com/owner/repo/tree/main/skills") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
        )
        SettingsActions {
            Button(
                onClick = {
                    val sources = batchText.lineSequence().map(::normalizeSkillSourceInput).filter { it.isNotEmpty() }.distinct()
                    if (sources.isEmpty() || batchInspecting) return@Button
                    batchInspecting = true
                    batchFound = null
                    batchError = null
                    scope.launch {
                        endpoint.forCurrentHost { AgentSkillsClient.inspectBatch(agent, sources.toList()) }
                            .onSuccess { result ->
                                batchFound = result
                                batchPicked.clear()
                                result.results.filter { it.success }.forEach { item ->
                                    item.skills.forEach { skill -> batchPicked[item.source + "\n" + skill.path] = skill.compatible }
                                }
                            }
                            .onFailure { batchError = it.message ?: L.settings.agentSkills.couldNotReadTheRepository }
                        batchInspecting = false
                    }
                },
                enabled = batchText.isNotBlank() && !batchInspecting && !installing,
                colors = ButtonDefaults.buttonColors(containerColor = accent)
            ) {
                if (batchInspecting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                else Text("Periksa semua sumber")
            }
        }
        batchError?.let { Text(it, color = MaterialTheme.colorScheme.error, fontSize = 12.sp) }
        batchFound?.let { result ->
            val available = result.results.filter { it.success && it.skills.isNotEmpty() }
            val selectedCount = batchPicked.values.count { it }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("${available.sumOf { it.skills.size }} skill ditemukan · $selectedCount dipilih", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    val select = selectedCount < available.sumOf { it.skills.size }
                    available.forEach { item -> item.skills.forEach { skill -> batchPicked[item.source + "\n" + skill.path] = select } }
                }, enabled = !installing) { Text(if (selectedCount < available.sumOf { it.skills.size }) L.common.selectAll else L.settings.agentSkills.selectNone) }
            }
            result.results.forEach { item ->
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
                Text(item.source, fontSize = 11.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.SemiBold)
                if (!item.success) {
                    Text(item.error ?: "Gagal memeriksa sumber ini", color = MaterialTheme.colorScheme.error, fontSize = 11.sp)
                } else if (item.skills.isEmpty()) {
                    PanelHint("Tidak ada SKILL.md yang ditemukan.")
                    pluginHint(agent, item.pluginKinds)?.let { PanelHint(it) }
                } else {
                    item.skills.forEach { skill ->
                        val key = item.source + "\n" + skill.path
                        Row(
                            Modifier.fillMaxWidth().settingsToggle(batchPicked[key] == true, { batchPicked[key] = it }, role = Role.Checkbox, enabled = !installing),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(batchPicked[key] == true, onCheckedChange = null, enabled = !installing)
                            Column(Modifier.weight(1f).padding(start = 8.dp, top = 3.dp, bottom = 3.dp)) {
                                Text(skill.name, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                if (skill.description.isNotBlank()) PanelHint(skill.description)
                                Text(
                                    if (skill.compatible) "Kompatibel dengan ${agentName(agent)}"
                                    else "Belum kompatibel dengan ${agentName(agent)}",
                                    color = if (skill.compatible) accent else QuotaAmber,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                if (skill.compatibleAgents.isNotEmpty()) Text("Bisa dipakai: ${skill.compatibleAgents.joinToString { agentName(it) }}", fontSize = 10.5.sp, color = accent)
                                if (skill.incompatibleAgents.isNotEmpty()) Text("Belum cocok: ${skill.incompatibleAgents.joinToString { agentName(it) }}", fontSize = 10.5.sp, color = QuotaAmber)
                                skill.compatibilityReason?.takeIf { it.isNotBlank() }?.let { PanelHint(if (skill.compatible) "Catatan: $it" else it) }
                                Text(skill.path.ifBlank { L.settings.agentSkills.theWholeRepository }, fontSize = 10.sp, fontFamily = FontFamily.Monospace)
                                if (skill.exists && !skill.sameSource) Text("Nama skill bentrok: perlu konfirmasi penggantian", color = QuotaAmber, fontSize = 10.5.sp)
                                else if (skill.sameSource) PanelHint(L.settings.agentSkills.alreadyAddedAddingItAgainUpdates)
                            }
                        }
                    }
                }
            }
            // One install item per skill means a replacement approval can never spill over
            // onto a different, non-colliding skill from the same repository.
            val selectedItems = available.flatMap { item ->
                item.skills.filter { batchPicked[item.source + "\n" + it.path] == true }.map { skill ->
                    Triple(item.source, listOf(skill.path), skill.exists && !skill.sameSource)
                }
            }
            val hasCollision = available.any { item -> item.skills.any { batchPicked[item.source + "\n" + it.path] == true && it.exists && !it.sameSource } }
            SettingsActions {
                Button(
                    onClick = {
                        val apply: () -> Unit = {
                            installing = true
                            scope.launch {
                                endpoint.forCurrentHost { AgentSkillsClient.installBatch(agent, selectedItems) }
                                    .onSuccess { response ->
                                        val ok = response.results.filter { it.success }
                                        val failed = response.results.filterNot { it.success }
                                        toast("Sumber berhasil: ${ok.size}; gagal: ${failed.size}. Skill terpasang: ${ok.sumOf { it.installed.size }}.")
                                        if (failed.isNotEmpty()) batchError = failed.joinToString("\n") { "${it.source} (${it.paths.joinToString()}): ${it.error ?: "gagal"}" }
                                        batchFound = null
                                        batchText = ""
                                        batchPicked.clear()
                                        reload()
                                    }
                                    .onFailure { batchError = it.message ?: L.settings.agentSkills.couldNotAddTheSkills }
                                installing = false
                            }
                        }
                        if (hasCollision) replace = apply else apply()
                    },
                    enabled = selectedItems.isNotEmpty() && !installing,
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) { Text(if (installing) L.settings.agentSkills.adding else "Pasang $selectedCount skill") }
                TextButton(onClick = { batchFound = null; batchPicked.clear() }, enabled = !installing) { Text(L.common.cancel) }
            }
        }
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
    }
    ClaudeCard(importTag) {
        ToolTarget(agent, project = null)
        PanelTitle(L.settings.agentSkills.addSkillsFromGithub)
        PanelHint(L.settings.agentSkills.aGithubRepositoryOwnerRepoOr)
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                source, { source = it; findError = null; found = null; picked.clear() }, singleLine = true,
                placeholder = { Text(L.settings.agentSkills.ownerRepoOrGithubComLink) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { find() }),
                modifier = Modifier.weight(1f), enabled = !installing && !inspecting
            )
            Spacer(Modifier.width(8.dp))
            Button(
                onClick = { find() }, enabled = source.isNotBlank() && !inspecting && !installing,
                colors = ButtonDefaults.buttonColors(containerColor = accent)
            ) {
                if (inspecting) CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary) else Text(L.settings.agentSkills.find)
            }
        }
        if (inspecting) PanelHint(L.settings.agentSkills.lookingForSkillsInTheRepository, Modifier.padding(top = 6.dp))
        findError?.let {
            Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 6.dp))
            SetupWithAiLink(accent) { aiSetup = source.trim() to it }
        }

        found?.let { res ->
            Spacer(Modifier.height(10.dp))
            if (res.skills.isEmpty()) {
                Text(L.settings.agentSkills.noSkillsFoundInRepoValue(res.repo, (if (res.subpath.isNotBlank()) "/${res.subpath}" else "")),
                    fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f))
                pluginHint(agent, res.pluginKinds)?.let { PanelHint(it, Modifier.padding(top = 4.dp)) }
                SetupWithAiLink(accent) { aiSetup = source.trim() to L.settings.agentSkills.itHasNoSkillsNoFolder }
            } else {
                val count = picked.values.count { it }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(L.settings.agentSkills.skillsInRepo(res.skills.size, res.repo), fontWeight = FontWeight.SemiBold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                    if (res.skills.size > 1) TextButton(onClick = {
                        val all = count < res.skills.size
                        res.skills.forEach { picked[it.path] = all }
                    }, enabled = !installing) { Text(if (count < res.skills.size) L.common.selectAll else L.settings.agentSkills.selectNone, fontSize = 12.sp) }
                }
                res.skills.forEach { s ->
                    HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f))
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().settingsToggle(picked[s.path] == true, { picked[s.path] = it }, role = Role.Checkbox, enabled = !installing)) {
                        Checkbox(
                            checked = picked[s.path] == true, onCheckedChange = null, enabled = !installing,
                            colors = CheckboxDefaults.colors(checkedColor = accent)
                        )
                        Column(Modifier.weight(1f).padding(start = 10.dp, top = 4.dp, bottom = 4.dp)) {
                            Text(s.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                            if (s.description.isNotBlank()) Text(s.description, fontSize = 11.5.sp, maxLines = 3, overflow = TextOverflow.Ellipsis,
                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                            Text(
                                if (s.compatible) "Kompatibel dengan ${agentName(agent)}" else "Belum kompatibel dengan ${agentName(agent)}",
                                color = if (s.compatible) accent else QuotaAmber, fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold
                            )
                            if (s.compatibleAgents.isNotEmpty()) Text("Bisa dipakai: ${s.compatibleAgents.joinToString { agentName(it) }}", fontSize = 10.5.sp, color = accent)
                            if (s.incompatibleAgents.isNotEmpty()) Text("Belum cocok: ${s.incompatibleAgents.joinToString { agentName(it) }}", fontSize = 10.5.sp, color = QuotaAmber)
                            s.compatibilityReason?.takeIf { it.isNotBlank() }?.let { PanelHint(if (s.compatible) "Catatan: $it" else it) }
                            Text(s.path.ifBlank { L.settings.agentSkills.theWholeRepository } + if (s.id != s.path.substringAfterLast('/')) "  →  ${s.id}" else "",
                                fontSize = 10.5.sp, fontFamily = FontFamily.Monospace, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f))
                            when {
                                s.sameSource -> Text(L.settings.agentSkills.alreadyAddedAddingItAgainUpdates, fontSize = 11.sp, color = accent)
                                s.exists -> Text(L.settings.agentSkills.aDifferentSkillNamedIdIs(s.id), fontSize = 11.sp, color = QuotaAmber)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SettingsActions {
                    Button(
                        onClick = {
                            val selectedSkills = res.skills.filter { picked[it.path] == true }
                            val selectedSource = source.trim()
                            val collision = selectedSkills.any { it.exists && !it.sameSource }
                            val selectedItems = selectedSkills.map { skill ->
                                Triple(selectedSource, listOf(skill.path), skill.exists && !skill.sameSource)
                            }
                            val apply: () -> Unit = {
                                installing = true
                                scope.launch {
                                    endpoint.forCurrentHost { AgentSkillsClient.installBatch(agent, selectedItems) }
                                        .onSuccess { response ->
                                            val ok = response.results.filter { it.success }
                                            val failed = response.results.filterNot { it.success }
                                            val installedCount = ok.sumOf { it.installed.size }
                                            val replacedCount = ok.sumOf { it.replaced.size }
                                            toast(buildString {
                                                append(L.settings.agentSkills.addedSkills(installedCount))
                                                if (replacedCount > 0) append(L.settings.agentSkills.countReplaced(replacedCount))
                                                append(L.settings.agentSkills.startANewChatToUseThem)
                                            }, ok = failed.isEmpty())
                                            if (failed.isNotEmpty()) {
                                                toast(failed.joinToString("; ") { "${it.paths.joinToString()}: ${it.error ?: "Gagal memasang skill"}" }, ok = false)
                                            }
                                            found = null
                                            source = ""
                                            reload()
                                        }
                                        .onFailure { e ->
                                            toast(e.message ?: L.settings.agentSkills.couldNotAddTheSkills, ok = false)
                                            aiSetup = source.trim() to (e.message ?: L.settings.agentSkills.addingTheSkillsFailed)
                                        }
                                    installing = false
                                }
                            }
                            if (collision) replace = apply else apply()
                        },
                        enabled = count > 0 && !installing, colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        if (installing) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text(L.settings.agentSkills.adding)
                        } else Text(if (count == 1) L.settings.agentSkills.add1Skill else L.settings.agentSkills.addCountSkills(count))
                    }
                    TextButton(onClick = { found = null }, enabled = !installing) { Text(L.common.cancel) }
                }
            }
        }
    }

    replace?.let { install ->
        AlertDialog(onDismissRequest = { replace = null },
            title = { Text(L.settings.extensions.replace) },
            text = { SettingsDialogText(L.settings.extensions.replaceWarning) },
            confirmButton = { TextButton({ replace = null; install() }) { Text(L.settings.extensions.replace) } },
            dismissButton = { TextButton({ replace = null }) { Text(L.common.cancel) } })
    }
    ClaudeCard(filterTag) {
        Text(L.settings.extensions.filter, style = MaterialTheme.typography.titleMedium)
        SettingsActions(Modifier.fillMaxWidth(), Arrangement.spacedBy(6.dp)) {
            listOf(L.settings.skillsAndPlugins.all, L.common.on, L.common.off).forEachIndexed { i, title ->
                FilterChip(selected = filter == i, onClick = { filter = i }, label = { Text(title) })
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                PanelTitle(L.settings.agentSkills.yourSkillsValue((skills?.let { " (${it.size})" } ?: "")))
                if (dir.isNotBlank()) Text(dir, fontSize = 10.5.sp, fontFamily = FontFamily.Monospace,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            RefreshIconButton(loading) { scope.launch { reload() } }
        }
        loadError?.let { Text(it, fontSize = 12.sp, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(top = 4.dp)) }
        val list = skills?.filter { filter == 0 || it.enabled == (filter == 1) }
        when {
            list == null && loadError == null -> PanelHint(L.common.loading, Modifier.padding(top = 6.dp))
            list != null && list.isEmpty() -> PanelHint(if (filter == 0) L.settings.agentSkills.noSkillsHereYetAddSome else L.settings.skillsAndPlugins.noSkillsDiscovered, Modifier.padding(top = 6.dp))
        }
        list.orEmpty().forEach { s ->
            SettingsRule(0.dp)
            val op = busy[s.id]
            // TalkBack: name, description and the box are one item; Update / Remove stay their own
            Row(Modifier.fillMaxWidth().settingsToggle(s.enabled, { toggle(s, it) }, role = Role.Checkbox, enabled = op == null), verticalAlignment = Alignment.CenterVertically) {
                Checkbox(
                    checked = s.enabled, onCheckedChange = null, enabled = op == null,
                    colors = CheckboxDefaults.colors(checkedColor = accent)
                )
                Column(Modifier.weight(1f).padding(start = 10.dp, top = 6.dp, bottom = 6.dp).alpha(if (s.enabled) 1f else 0.72f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(s.name, fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                        if (!s.enabled) {
                            Spacer(Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)) {
                                Text(L.common.off, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        }
                        if (s.kind == "plugin") {
                            Spacer(Modifier.width(6.dp))
                            Surface(shape = RoundedCornerShape(6.dp), color = accent.copy(alpha = 0.15f)) {
                                Text(L.settings.agentSkills.plugin, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, color = accent, modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp))
                            }
                        }
                    }
                    if (s.description.isNotBlank()) Text(s.description, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis,
                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f))
                    Text(
                        s.source?.let { src -> "github.com/${src.repo}" + (if (src.path.isNotBlank()) " · ${src.path}" else "") + (if (src.ref.isNotBlank()) " @${src.ref}" else "") }
                            ?: L.settings.agentSkills.addedByHand,
                        fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            SettingsActions(Modifier.fillMaxWidth(), Arrangement.End) {
                TextButton({ details = s }, Modifier.semantics { contentDescription = L.common.details + " · " + s.name }) { Text(L.common.details) }
                if (op != null) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                    Spacer(Modifier.width(6.dp))
                    Text(when (op) { "update" -> L.common.updating; "remove" -> L.common.removing; else -> L.common.working }, fontSize = 11.5.sp, color = accent)
                } else {
                    if (s.source != null) IconButton(onClick = {
                        busy[s.id] = "update"
                        scope.launch {
                            endpoint.forCurrentHost { AgentSkillsClient.update(agent, s.id) }
                                .onSuccess { toast(L.settings.agentSkills.nameUpdatedStartANewChat(s.name)); reload() }
                                .onFailure { toast(it.message ?: L.settings.agentSkills.couldNotUpdateName(s.name), ok = false) }
                            busy.remove(s.id)
                        }
                    }) { Icon(Icons.Outlined.Refresh, L.settings.agentSkills.updateFromGithub + " · " + s.name, tint = accent) }
                    IconButton(onClick = { confirmRemove = s }) { Icon(Icons.Outlined.Delete, L.settings.agentSkills.removeName(s.name), tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f)) }
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        if (!list.isNullOrEmpty()) PanelHint(L.settings.agentSkills.untickASkillToTurnIt, Modifier.padding(bottom = 4.dp))
        PanelHint(L.settings.agentSkills.theAgentReadsItsSkillsWhen)
    }

    details?.let { skill ->
        SkillMarkdown(skill.path, skill.name, skill.description) { details = null }
    }
    aiSetup?.let { (src, why) -> SetupWithAiDialog(src, agent, why, RepoSetupKind.SKILLS) { aiSetup = null } }

    confirmRemove?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmRemove = null },
            title = { Text(L.settings.agentSkills.removeName(s.name)) },
            text = { SettingsDialogText(if (s.source == null) L.settings.agentSkills.thisDeletesTheFolderPathIt(s.path) else L.settings.agentSkills.thisDeletesTheFolderPath(s.path)) },
            confirmButton = {
                TextButton(onClick = {
                    confirmRemove = null
                    busy[s.id] = "remove"
                    scope.launch {
                        endpoint.forCurrentHost { AgentSkillsClient.remove(agent, s.id) }
                            .onSuccess { toast(L.settings.extensions.removed(s.name)); reload() }
                            .onFailure { toast(it.message ?: L.settings.agentSkills.couldNotRemoveName(s.name), ok = false) }
                        busy.remove(s.id)
                    }
                }) { Text(L.common.remove, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { confirmRemove = null }) { Text(L.common.cancel) } }
        )
    }
}

/** [AgentSkillsPanel] in a full-height dialog, for screens whose own list can't hold it (Antigravity's Skills tab). */
@Composable
fun AgentSkillsDialog(agent: AgentKind, title: String, onDismiss: () -> Unit) {
    var dirty by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    val dismiss = toolDismiss(dirty, working, onDismiss)
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surface,
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.88f)
        ) {
            Column(Modifier.padding(top = 12.dp)) {
                Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = dismiss, enabled = !working) { Text(L.common.done) }
                }
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    AgentSkillsPanel(agent) { edited, busy -> dirty = edited; working = busy }
                }
            }
        }
    }
}

/**
 * Install an Antigravity plugin from GitHub with agy's own installer (`agy plugin install`): the bridge downloads
 * the repository, agy reads its Antigravity or Claude Code plugin manifest (or Claude Code marketplace) and copies it
 * into ~/.gemini/config/plugins.
 */
@Composable
fun AgyGitHubPluginDialog(accent: Color, onInstalled: () -> Unit, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var source by remember { mutableStateOf("") }
    var installing by remember { mutableStateOf(false) }
    var output by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var aiSetup by remember { mutableStateOf<Pair<String, String?>?>(null) }
    fun install() {
        if (source.isBlank() || installing) return
        installing = true
        output = null
        scope.launch {
            AgentSkillsClient.installAgyPlugin(source.trim())
                .onSuccess {
                    failed = false
                    output = it.ifBlank { L.settings.agentSkills.installed }
                    toast(L.settings.agentSkills.pluginInstalledStartANewChat)
                    onInstalled()
                }
                .onFailure {
                    failed = true
                    output = it.message ?: L.settings.agentSkills.agyCouldNotInstallIt
                    val why = if (output!!.contains("could not detect plugin structure")) L.settings.agentSkills.agyFoundNoPluginInIt else output!!.lines().first()
                    if (!why.startsWith("Use owner/repo") && !why.startsWith("Invalid")) aiSetup = source.trim() to why
                }
            installing = false
        }
    }
    val dismiss = toolDismiss(source.isNotBlank() && (output == null || failed), installing, onDismiss)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(L.settings.agentSkills.installAPluginFromGithub) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                PanelHint(L.settings.extensions.githubPlugin)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    source, { source = it }, singleLine = true, enabled = !installing,
                    placeholder = { Text(L.settings.agentSkills.ownerRepoOrGithubComLink) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { install() }),
                    modifier = Modifier.fillMaxWidth()
                )
                if (installing) Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = accent)
                    Spacer(Modifier.width(8.dp))
                    PanelHint(L.settings.agentSkills.downloadingAndInstalling)
                }
                if (failed) SetupWithAiLink(accent) { aiSetup = source.trim() to output?.lines()?.firstOrNull() }
                output?.let {
                    Spacer(Modifier.height(10.dp))
                    Surface(shape = RoundedCornerShape(8.dp), color = (if (failed) MaterialTheme.colorScheme.error else accent).copy(alpha = 0.08f)) {
                        Text(it, fontSize = 11.sp, fontFamily = FontFamily.Monospace, lineHeight = 14.sp,
                            color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                            modifier = Modifier.padding(8.dp).fillMaxWidth())
                    }
                }
            }
        },
        confirmButton = {
            if (output != null && !failed) TextButton(onClick = onDismiss) { Text(L.common.done) }
            else Button(onClick = { install() }, enabled = source.isNotBlank() && !installing, colors = ButtonDefaults.buttonColors(containerColor = accent)) { Text(L.common.install) }
        },
        dismissButton = { if (output == null || failed) TextButton(onClick = dismiss, enabled = !installing) { Text(L.common.cancel) } }
    )
    aiSetup?.let { (src, why) -> SetupWithAiDialog(src, AgentKind.AGY, why, RepoSetupKind.PLUGINS) { aiSetup = null } }
}


@Composable
internal fun SkillMarkdown(folder: String, name: String, description: String, close: () -> Unit) {
    val file = folder.removePrefix("file://").trimEnd('/').let {
        if (it.endsWith(".md", ignoreCase = true)) it else "$it/SKILL.md"
    }
    var content by remember(file) { mutableStateOf<String?>(null) }
    LaunchedEffect(file) {
        content = if (folder.isBlank()) "" else ai.antigem.data.daemon.IdeApiClient.readFile(file).orEmpty()
    }
    AlertDialog(onDismissRequest = close, title = { Text(name) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(file, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            if (description.isNotBlank()) Text(description)
            val markdown = content
            when {
                markdown == null -> Text(L.common.loading)
                markdown.isBlank() -> Text(L.settings.skillsAndPlugins.noMarkdownContentFoundInSkill)
                else -> ai.antigem.ui.components.MarkdownContent(content = markdown)
            }
        }
    }, confirmButton = { TextButton(close) { Text(L.common.close) } })
}
