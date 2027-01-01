package ai.antigem.data.skills

import org.junit.Assert.assertEquals
import org.junit.Test

class GitHubSkillSourceTest {
    @Test
    fun canonicalizesEquivalentRepositorySpellings() {
        val inputs = listOf(
            "owner/repo",
            " owner/repo/ ",
            "http://github.com/owner/repo",
            "https://github.com/owner/repo/",
            "https://www.github.com/owner/repo.git"
        )
        inputs.forEach { assertEquals("https://github.com/owner/repo", normalizeSkillSourceInput(it)) }
    }

    @Test
    fun removesQueryAndFragmentWithoutChangingSelectedTreePath() {
        assertEquals(
            "https://github.com/owner/repo/tree/main/skills/pdf",
            normalizeSkillSourceInput("https://github.com/owner/repo/tree/main/skills/pdf?tab=readme#usage")
        )
    }

    @Test
    fun preservesNonGitHubAndMalformedInputsForBridgeValidation() {
        assertEquals("https://gitlab.com/owner/repo", normalizeSkillSourceInput("https://gitlab.com/owner/repo"))
        assertEquals("not a repository", normalizeSkillSourceInput("not a repository"))
        assertEquals("", normalizeSkillSourceInput("  "))
    }

    @Test
    fun normalizesBareTreeAndBlobPaths() {
        assertEquals(
            "https://github.com/owner/repo/tree/main/skills",
            normalizeSkillSourceInput("owner/repo/tree/main/skills")
        )
        assertEquals(
            "https://github.com/owner/repo/blob/main/README.md",
            normalizeSkillSourceInput("https://github.com/owner/repo/blob/main/README.md")
        )
    }
}
