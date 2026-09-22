package com.minimalist.launcher.focus

/** Small Android-free adapter so partial platform failures can be exercised in local tests. */
internal class FocusDndRules(private val backend: Backend) {
    interface Backend {
        fun hasAccess(): Boolean
        fun ownedRules(): List<String>
        fun create(): String?
        fun setActive(id: String, active: Boolean)
        fun remove(id: String): Boolean
    }

    fun enable(): Boolean {
        if (!backend.hasAccess()) return false
        // Do not re-enable a rule the user disabled or snoozed during this session.
        if (backend.ownedRules().isNotEmpty()) return true
        val id = backend.create() ?: error("Android did not create the focus DND rule")
        try {
            backend.setActive(id, true)
        } catch (failure: Exception) {
            // Creation and activation are separate system calls; roll back partial creation.
            try { release() } catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
            throw failure
        } catch (failure: Error) {
            try { release() } catch (cleanup: Exception) { failure.addSuppressed(cleanup) }
            throw failure
        }
        return true
    }

    fun release() {
        // Android owns revocation. The next visible sync retries after access is restored.
        if (!backend.hasAccess()) return
        var failure: Exception? = null
        for (id in backend.ownedRules()) {
            // First deactivate: even if removal fails, the rule should no longer silence the phone.
            val deactivateFailure = try {
                backend.setActive(id, false)
                null
            } catch (e: Exception) { e } catch (e: Error) { Exception("setActive failed", e) }
            try {
                check(backend.remove(id)) { "Android did not remove focus DND rule $id" }
            } catch (e: Exception) {
                deactivateFailure?.let { e.addSuppressed(it) }
                if (failure == null) failure = e else failure.addSuppressed(e)
            } catch (e: Error) {
                val wrapped = Exception("Android did not remove focus DND rule $id", e)
                deactivateFailure?.let { wrapped.addSuppressed(it) }
                if (failure == null) failure = wrapped else failure.addSuppressed(wrapped)
            }
        }
        failure?.let { throw it }
    }
}
