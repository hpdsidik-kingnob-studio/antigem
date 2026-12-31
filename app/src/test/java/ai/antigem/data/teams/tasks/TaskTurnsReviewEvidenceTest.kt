package ai.antigem.data.teams.tasks

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskTurnsReviewEvidenceTest {
    @Test fun passWithoutNewInspectionCallsIsRejected() {
        assertTrue(TaskTurns.passVerdictWithoutInspection("PASS", 0))
        assertTrue(TaskTurns.passVerdictWithoutInspection("**PASS**", 0))
        assertTrue(TaskTurns.passVerdictWithoutInspection("PASS", -1))
    }

    @Test fun passWithNewInspectionCallsIsAllowedForVerdictHandling() {
        assertFalse(TaskTurns.passVerdictWithoutInspection("PASS", 1))
        assertFalse(TaskTurns.passVerdictWithoutInspection("ISSUES: missing test", 0))
    }
}
