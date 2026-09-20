package com.minimalist.launcher.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PinAuthenticationTest {
    @Test
    fun requestDoesNotExecuteBeforeAuthentication() {
        val authentication = PinAuthentication()
        var executions = 0
        authentication.request("Remove lock") { executions++ }
        assertEquals(0, executions)
    }

    @Test
    fun acceptedRequestIsConsumedBeforeActionAndExecutesOnlyOnce() {
        val authentication = PinAuthentication()
        var executions = 0
        authentication.request("Change PIN") {
            assertNull(authentication.pending)
            executions++
        }
        val request = requireNotNull(authentication.pending)
        authentication.complete(request)
        authentication.complete(request)
        assertEquals(1, executions)
        assertNull(authentication.pending)
    }

    @Test
    fun cancelledRequestCannotExecute() {
        val authentication = PinAuthentication()
        var executions = 0
        authentication.request("Remove PIN") { executions++ }
        val request = requireNotNull(authentication.pending)
        authentication.cancel()
        authentication.complete(request)
        assertEquals(0, executions)
        assertNull(authentication.pending)
    }

    @Test
    fun oldRequestCannotExecuteOrConsumeItsReplacement() {
        val authentication = PinAuthentication()
        var oldExecutions = 0
        var newExecutions = 0
        authentication.request("Launch app") { oldExecutions++ }
        val oldRequest = requireNotNull(authentication.pending)
        authentication.request("Remove lock") { newExecutions++ }
        val newRequest = requireNotNull(authentication.pending)
        authentication.complete(oldRequest)
        assertEquals(newRequest, authentication.pending)
        authentication.complete(newRequest)
        assertEquals(0, oldExecutions)
        assertEquals(1, newExecutions)
    }
}
