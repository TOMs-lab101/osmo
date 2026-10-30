package ai.anibus.provider

/**
 * Secure storage for provider credentials (API keys and OAuth refresh
 * tokens). The interface itself is pure JVM so the conversation layer and
 * provider adapters stay unit-testable with [InMemoryCredentialStore]; the
 * production implementation is [SecretKeystoreStore] on Android Keystore.
 *
 * Secrets are passed as [CharArray] (not String) so callers can zeroize
 * them after use; nothing here logs or echoes secret material.
 */
interface CredentialStore {

    /** Replaces any existing credential for [providerId]. */
    fun save(providerId: String, secret: CharArray)

    /** Returns a copy or null when nothing is stored. Callers must zeroize. */
    fun load(providerId: String): CharArray?

    fun delete(providerId: String)

    /** True when a credential exists. Does NOT imply it is valid at the provider. */
    fun has(providerId: String): Boolean
}

/** In-memory implementation for JVM tests (never wired into production). */
class InMemoryCredentialStore : CredentialStore {

    private val secrets = LinkedHashMap<String, CharArray>()

    override fun save(providerId: String, secret: CharArray) {
        secrets[providerId]?.fill('\u0000')
        secrets[providerId] = secret.copyOf()
    }

    override fun load(providerId: String): CharArray? {
        storedOrNull(providerId)?.let { secret ->
            // Hand out a copy so the in-test / in-app caller can zeroize
            // without corrupting the slot.
            return secret.copyOf()
        }
        return null
    }

    override fun delete(providerId: String) {
        secrets.remove(providerId)?.fill('\u0000')
    }

    override fun has(providerId: String): Boolean = providerId in secrets

    private fun storedOrNull(providerId: String): CharArray? = secrets[providerId]
}
