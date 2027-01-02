package ai.osmo.control

/** Structured execution log: observation, decision, action, verification. */
data class ExecutionLogEntry(
    val atMs: Long,
    val phase: String,
    val detail: String,
)

class ExecutionLog(private val maxEntries: Int = 200) {
    private val entries = mutableListOf<ExecutionLogEntry>()
    @Synchronized fun record(phase: String, detail: String) {
        entries += ExecutionLogEntry(System.currentTimeMillis(), phase, detail)
        while (entries.size > maxEntries) entries.removeAt(0)
    }
    @Synchronized fun snapshot(): List<ExecutionLogEntry> = entries.toList()
    @Synchronized fun render(): String =
        entries.joinToString("\n") { "[${it.phase}] ${it.detail}" }
}

/** Bounded retry: fresh observation before each attempt, hard limit,
 *  never retries consequential actions. */
object RetryPolicy {
    const val MAX_ATTEMPTS = 3
    fun shouldRetry(attempt: Int, consequential: Boolean): Boolean =
        !consequential && attempt < MAX_ATTEMPTS
}
