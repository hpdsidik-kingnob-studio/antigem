package ai.antigem.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlinx.coroutines.runBlocking

class SettingsRecordsHostGuardTest {
    @Test
    fun rejectsQueuedActionWhenHostAlreadyChanged() = runBlocking {
        var invoked = false
        val result = executeForCurrentHost<String>(
            isCurrent = { false },
            request = { invoked = true; Result.success("wrong host") }
        )

        assertFalse(invoked)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun rejectsResultWhenHostChangesDuringRequest() = runBlocking {
        var current = true
        val result = executeForCurrentHost<String>(
            isCurrent = { current },
            request = {
                current = false
                Result.success("response from previous host")
            }
        )

        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull() is IllegalStateException)
    }

    @Test
    fun returnsResponseWhenHostRemainsStable() = runBlocking {
        val result = executeForCurrentHost<String>(
            isCurrent = { true },
            request = { Result.success("selected host") }
        )

        assertEquals("selected host", result.getOrNull())
    }

    @Test
    fun preservesRequestFailureWhenHostRemainsStable() = runBlocking {
        val failure = IllegalArgumentException("bridge offline")
        val result = executeForCurrentHost<String>(
            isCurrent = { true },
            request = { Result.failure(failure) }
        )

        assertEquals(failure, result.exceptionOrNull())
    }
}
