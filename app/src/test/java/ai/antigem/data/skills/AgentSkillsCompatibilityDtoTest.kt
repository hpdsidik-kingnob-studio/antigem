package ai.antigem.data.skills

import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentSkillsCompatibilityDtoTest {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        coerceInputValues = true
    }

    @Test
    fun compatibilityResponseDecodesRuntimeAndLoaderEvidence() {
        val response = json.decodeFromString<AgentCompatibilityResponse>(
            """{"success":true,"agents":[{"id":"codex","status":"ready","runtime_available":true,"runtime_version":"1.2.3","skill_format":"SKILL.md","skill_root":"/home/test/.agents/skills","loader_status":"documented","reason":"CLI ditemukan"}]}"""
        )

        assertTrue(response.success)
        assertEquals(1, response.agents.size)
        assertEquals("codex", response.agents.single().id)
        assertEquals("ready", response.agents.single().status)
        assertTrue(response.agents.single().runtimeAvailable)
        assertEquals("1.2.3", response.agents.single().runtimeVersion)
        assertEquals("/home/test/.agents/skills", response.agents.single().skillRoot)
        assertEquals("documented", response.agents.single().loaderStatus)
    }

    @Test
    fun batchInstallDecodesPerSkillPathsAndPartialFailures() {
        val response = json.decodeFromString<AgentSkillsBatchInstallResponse>(
            """{"success":true,"results":[{"source":"owner/repo","paths":["skills/a"],"success":true,"installed":["a"],"replaced":[]},{"source":"owner/repo","paths":["skills/b"],"success":false,"installed":[],"replaced":[],"error":"collision"}]}"""
        )

        assertTrue(response.success)
        assertEquals(2, response.results.size)
        assertEquals(listOf("skills/a"), response.results[0].paths)
        assertEquals(listOf("a"), response.results[0].installed)
        assertTrue(response.results[0].success)
        assertEquals(listOf("skills/b"), response.results[1].paths)
        assertFalse(response.results[1].success)
        assertEquals("collision", response.results[1].error)
    }

    @Test
    fun olderBatchInstallResponseDefaultsMissingPathsToEmpty() {
        val response = json.decodeFromString<AgentSkillsBatchInstallItem>(
            """{"source":"owner/repo","success":true,"installed":["a"],"replaced":[]}"""
        )

        assertTrue(response.success)
        assertEquals(emptyList<String>(), response.paths)
    }
}
