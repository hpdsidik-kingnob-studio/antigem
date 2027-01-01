package ai.antigem.data.teams.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import ai.antigem.domain.model.ChatMessage
import ai.antigem.domain.model.MessageRole
import ai.antigem.domain.model.ToolCall
import ai.antigem.domain.model.ToolType
import org.junit.Test

class TaskTurnsReviewEvidenceTest {
    @Test fun passWithoutNewInspectionCallsIsRejected() {
        assertTrue(TaskTurns.passVerdictWithoutInspection("PASS", 0))
        assertTrue(TaskTurns.passVerdictWithoutInspection("**PASS**", 0))
        assertTrue(TaskEngine.isPassVerdict(" PASS "))
        assertFalse(TaskEngine.isPassVerdict("PASS, but I did not inspect everything"))
        assertFalse(TaskEngine.isPassVerdict("PASSABLE"))
        assertFalse(TaskEngine.isPassVerdict("PASS\nThere are caveats"))
        assertTrue(TaskTurns.passVerdictWithoutInspection("PASS", -1))
    }

    @Test fun requiredVerificationNeedsSuccessfulBashEvidence() {
        assertTrue(TaskTurns.requiresVerificationCommand("Unit tests pass and build succeeds"))
        assertTrue(TaskTurns.requiresVerificationCommand("Run lint before completion"))
        assertFalse(TaskTurns.requiresVerificationCommand("Implement a new build screen"))
        assertFalse(TaskTurns.requiresVerificationCommand(null))

        val failed = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew test", status = "FAILED", exitCode = 1, output = "failed")
        ))
        val success = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew test", status = "SUCCESS", exitCode = 0, output = "BUILD SUCCESSFUL")
        ))
        assertFalse(TaskTurns.hasSuccessfulVerificationCommand(listOf(failed), "tests pass"))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass", listOf(failed)))
        assertFalse(TaskTurns.missingRequiredVerification("tests pass", listOf(success)))
        val emptyOutput = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew test", status = "SUCCESS", exitCode = 0, output = "")
        ))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass", listOf(emptyOutput)))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass", listOf(success), setOf(success.toolCalls.single().id)))
        assertFalse(TaskTurns.missingRequiredVerification("write documentation", listOf(failed)))

        val unrelated = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "echo hello", status = "SUCCESS", exitCode = 0, output = "hello")
        ))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass", listOf(unrelated)))
        val printedWord = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "echo test", status = "SUCCESS", exitCode = 0, output = "test")
        ))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass", listOf(printedWord)))
        val gradleTestTask = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew testDebugUnitTest", status = "SUCCESS", exitCode = 0, output = "BUILD SUCCESSFUL")
        ))
        assertFalse(TaskTurns.missingRequiredVerification("tests pass", listOf(gradleTestTask)))
        val qualifiedGradleTestTask = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew :app:testDebugUnitTest", status = "SUCCESS", exitCode = 0, output = "BUILD SUCCESSFUL")
        ))
        assertFalse(TaskTurns.missingRequiredVerification("tests pass", listOf(qualifiedGradleTestTask)))
        val misleadingTaskName = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew cleanTestData", status = "SUCCESS", exitCode = 0, output = "BUILD SUCCESSFUL")
        ))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass", listOf(misleadingTaskName)))
        assertTrue(TaskTurns.missingRequiredVerification("tests pass and build succeeds", listOf(success)))
        val build = ChatMessage(conversationId = "task", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.BASH, command = "./gradlew assembleDebug", status = "SUCCESS", exitCode = 0, output = "BUILD SUCCESSFUL")
        ))
        assertFalse(TaskTurns.missingRequiredVerification("tests pass and build succeeds", listOf(success, build)))
    }

    @Test fun passWithNewInspectionCallsIsAllowedForVerdictHandling() {
        assertFalse(TaskTurns.passVerdictWithoutInspection("PASS", 1))
        assertFalse(TaskTurns.passVerdictWithoutInspection("PASS, but incomplete", 0))
        assertFalse(TaskTurns.passVerdictWithoutInspection("ISSUES: missing test", 0))
    }
    @Test fun onlySuccessfulContentBearingWorkspaceReadsCountAsInspection() {
        val calls = listOf(
            ToolCall(toolType = ToolType.VIEW_FILE, command = "view_file", status = "SUCCESS", output = "source code"),
            ToolCall(toolType = ToolType.LIST_DIR, command = "list_dir", status = "SUCCESS", output = "src/"),
            ToolCall(toolType = ToolType.BASH, command = "bash", status = "SUCCESS", output = "cat source.kt"),
            ToolCall(toolType = ToolType.VIEW_FILE, command = "view_file", status = "FAILED", output = "permission denied"),
            ToolCall(toolType = ToolType.GREP_SEARCH, command = "grep", status = "SUCCESS", output = ""),
            ToolCall(toolType = ToolType.MCP, command = "mcp", status = "SUCCESS", output = "opaque result")
        )
        val assistant = ChatMessage(conversationId = "review", role = MessageRole.ASSISTANT, content = "", toolCalls = calls)
        assertEquals(2, TaskTurns.inspectionToolCallCount(listOf(assistant)))
    }

    @Test fun reviewEvidenceUsesNewToolIdsRatherThanHistoryCounts() {
        val oldRead = ToolCall(id = "old-read", toolType = ToolType.VIEW_FILE, command = "view", status = "SUCCESS", output = "old file")
        val newRead = ToolCall(id = "new-read", toolType = ToolType.GREP_SEARCH, command = "grep", status = "SUCCESS", output = "match")
        val before = listOf(ChatMessage(conversationId = "review", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(oldRead)))
        val after = listOf(ChatMessage(conversationId = "review", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(oldRead, newRead)))
        assertEquals(setOf("old-read"), TaskTurns.inspectionToolCallIds(before))
        assertEquals(setOf("old-read", "new-read"), TaskTurns.inspectionToolCallIds(after))
        assertEquals(1, TaskTurns.inspectionToolCallIds(after).minus(TaskTurns.inspectionToolCallIds(before)).size)
    }

    @Test fun userMessagesAndOldNonReadToolCallsDoNotCountAsInspection() {
        val write = ToolCall(toolType = ToolType.EDIT_FILE, command = "edit", status = "SUCCESS", output = "changed")
        val user = ChatMessage(conversationId = "review", role = MessageRole.USER, content = "", toolCalls = listOf(
            ToolCall(toolType = ToolType.VIEW_FILE, command = "view", status = "SUCCESS", output = "text")
        ))
        val assistant = ChatMessage(conversationId = "review", role = MessageRole.ASSISTANT, content = "", toolCalls = listOf(write))
        assertEquals(0, TaskTurns.inspectionToolCallCount(listOf(user, assistant)))
    }
}
