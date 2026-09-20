package com.minimalist.launcher.focus

import org.junit.Assert.*
import org.junit.Test

class FocusDndRulesTest {
    private class Backend : FocusDndRules.Backend {
        var access = true
        val rules = linkedMapOf<String, Boolean>()
        val failRemove = mutableSetOf<String>()
        var failActivate = false
        var failDeactivate = false
        var nullCreate = false
        var activations = 0
        override fun hasAccess() = access
        override fun ownedRules() = rules.keys.toList()
        override fun create(): String? {
            if (nullCreate) return null
            rules["new"] = false
            return "new"
        }
        override fun setActive(id: String, active: Boolean) {
            if (active) activations++
            check(!(active && failActivate) && !(!active && failDeactivate))
            rules[id] = active
        }
        override fun remove(id: String): Boolean {
            if (id in failRemove) return false
            rules.remove(id)
            return true
        }
    }

    @Test fun failedActivationRollsBackCreatedRule() {
        val backend = Backend().apply { failActivate = true }
        assertTrue(runCatching { FocusDndRules(backend).enable() }.isFailure)
        assertTrue(backend.rules.isEmpty())
    }

    @Test fun nullCreationIsReportedWithoutActivation() {
        val backend = Backend().apply { nullCreate = true }
        assertTrue(runCatching { FocusDndRules(backend).enable() }.isFailure)
        assertEquals(0, backend.activations)
    }

    @Test fun failedRemovalDeactivatesAndStillCleansOtherRulesThenRetries() {
        val backend = Backend().apply {
            rules["first"] = true
            rules["second"] = true
            failRemove.add("first")
        }
        val dnd = FocusDndRules(backend)
        assertTrue(runCatching { dnd.release() }.isFailure)
        assertEquals(mapOf("first" to false), backend.rules)
        backend.failRemove.clear()
        dnd.release()
        assertTrue(backend.rules.isEmpty())
    }

    @Test fun failedDeactivationStillAttemptsRemoval() {
        val backend = Backend().apply { rules["old"] = true; failDeactivate = true }
        FocusDndRules(backend).release()
        assertTrue(backend.rules.isEmpty())
    }

    @Test fun revokedAccessDefersCleanupUntilRestored() {
        val backend = Backend().apply { rules["old"] = true; access = false }
        val dnd = FocusDndRules(backend)
        assertFalse(dnd.enable())
        dnd.release()
        assertEquals(true, backend.rules["old"])
        backend.access = true
        dnd.release()
        assertTrue(backend.rules.isEmpty())
    }

    @Test fun existingRuleIsNotReactivatedOverUserChoice() {
        val backend = Backend().apply { rules["existing"] = false }
        assertTrue(FocusDndRules(backend).enable())
        assertEquals(0, backend.activations)
        assertEquals(mapOf("existing" to false), backend.rules)
    }
}
