package ai.osmo.control

/** Screen-state classification from an observation. */
enum class ScreenState { NORMAL, DIALOG, KEYBOARD, LOADING, UNKNOWN }

object ScreenStateDetector {
    fun detect(root: UiNode?): ScreenState {
        root ?: return ScreenState.UNKNOWN
        var dialog = false
        var keyboard = false
        var loading = false
        fun walk(n: UiNode) {
            val cls = n.className ?: ""
            if (cls.contains("Dialog") || cls.contains("AlertDialog")) dialog = true
            if (cls.contains("InputMethod") || (n.packageName?.contains("inputmethod") == true)) keyboard = true
            if (cls.contains("ProgressBar")) loading = true
            n.children.forEach(::walk)
        }
        walk(root)
        return when {
            dialog -> ScreenState.DIALOG
            keyboard -> ScreenState.KEYBOARD
            loading -> ScreenState.LOADING
            else -> ScreenState.NORMAL
        }
    }
}

/** In-execution task memory: completed/remaining steps, never repeats a
 *  consequential step on resume. */
class TaskMemory(val goal: String, val steps: List<String>) {
    private val completed = mutableListOf<String>()
    var failedStep: String? = null
        private set
    fun markCompleted(step: String) { completed += step }
    fun markFailed(step: String) { failedStep = step }
    fun remaining(): List<String> = steps.drop(completed.size)
    fun serialize(): String =
        listOf(goal, steps.joinToString("\u001f"), completed.joinToString("\u001f"), failedStep ?: "")
            .joinToString("\u001e")
    fun summary(): String =
        "Goal: $goal. Done: ${completed.joinToString(", ").ifEmpty { "none" }}. " +
            "Remaining: ${remaining().joinToString(", ").ifEmpty { "none" }}." +
            (failedStep?.let { " Failed at: $it." } ?: "")
}

/** Detects execution loops: same screen fingerprint seen repeatedly with
 *  no progress. */
class LoopDetector(private val threshold: Int = 3) {
    private val seen = mutableMapOf<String, Int>()
    fun record(fingerprint: String): Boolean {
        val count = (seen[fingerprint] ?: 0) + 1
        seen[fingerprint] = count
        return count >= threshold
    }
    fun reset() = seen.clear()
}

object TaskMemoryStore {
    fun restore(serialized: String): TaskMemory? {
        val parts = serialized.split("\u001e")
        if (parts.size < 4) return null
        val memory = TaskMemory(parts[0], parts[1].split("\u001f").filter { it.isNotEmpty() })
        parts[2].split("\u001f").filter { it.isNotEmpty() }.forEach { memory.markCompleted(it) }
        if (parts[3].isNotEmpty()) memory.markFailed(parts[3])
        return memory
    }
}
