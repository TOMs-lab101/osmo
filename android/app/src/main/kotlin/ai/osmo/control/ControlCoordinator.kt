package ai.osmo.control

/**
 * Coordinates user typed commands into executed phone tasks, with a strict
 * approval state machine:
 *
 *  - Every task classified [ActionPolicy.PolicyVerdict.NEEDS_APPROVAL] waits
 *    for a typed approval in chat ("approve" / "approve all") before it runs.
 *    No natural-language token or phrase grants a step on its own: chat text
 *    is never treated as consent.
 *  - "approve" grants only the paused step; anything else that needs
 *    approval later in the run re-asks. "approve all" unblocks the rest.
 *  - [ActionPolicy.PolicyVerdict.FORBIDDEN] tasks are refused, always.
 *  - Actions run through a real [ScreenSession]; the accessibility tree is
 *    re-sampled after each action and no-visible-change is reported honestly.
 */
class ControlCoordinator(
    private val session: ScreenSession,
    private val screenHeightProvider: () -> Int,
    private val sleeper: (Long) -> Unit = { ms -> if (ms > 0) try { Thread.sleep(ms) } catch (_: InterruptedException) { Thread.currentThread().interrupt() } },
    /** Injectable clock so approval TTL behavior is testable on the JVM.
     *  Default is a monotonic millisecond clock: wall-clock changes (user
     *  changing the system time) must not extend an approval's lifetime. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    /**
     * Approvals expire. A very old "approve" must not silently resurrect a
     * run the user asked for ages ago while the world moved on.
     */
    private val approvalTtlMs: Long = DEFAULT_APPROVAL_TTL_MS,
    settleMs: Long = TaskExecutor.DEFAULT_SETTLE_MS,
    seekAttempts: Int = TaskExecutor.DEFAULT_SEEK_ATTEMPTS,
    fgAttempts: Int = TaskExecutor.DEFAULT_FG_ATTEMPTS,
) : AutoCloseable {

    private val executor = TaskExecutor(
        session = session,
        screenHeightProvider = screenHeightProvider,
        sleeper = sleeper,
        settleMs = settleMs,
        seekAttempts = seekAttempts,
        fgAttempts = fgAttempts,
    )

    private var pending: PendingRun? = null
    private var nextApprovalId = 0L

    /** Real pending approval for UI cards. id is single-use: a decision
     *  carrying a stale id must never consume a newer request. */
    data class PendingApproval(val id: Long, val description: String,
        val remainingSteps: Int, val expiresInMs: Long)
    @Synchronized
    fun pendingApprovalInfo(): PendingApproval? = pending?.let {
        PendingApproval(it.id, describe(it.task), it.remaining.size,
            (it.expiresAtMs - clock()).coerceAtLeast(0L))
    }

    /** Description of the step waiting for approval, for the Approvals UI. */
    @Synchronized
    fun pendingApprovalDescription(): String? = pending?.let { describe(it.task) }

    /** What the coordinator wants appended to the conversation. */
    data class Turn(
        /** False when this text was NOT a phone command; caller answers with the honest no-provider notice. */
        val isPhoneCommand: Boolean,
        /** AGENT-role messages to append, in order. Empty for non-commands. */
        val agentMessages: List<String>,
    )

    /** Serialized so a concurrent "approve" cannot double-consume one
     *  pending run: consumption is checked-then-cleared atomically. */
    @Synchronized
    fun handleUserText(raw: String): Turn {
        val text = raw.trim()

        pending?.let { run ->
            when (text.lowercase()) {
                "approve" -> return approveRemaining(grantAll = false)
                "approve all" -> return approveRemaining(grantAll = true)
                "deny", "cancel" -> return denyTurn()
            }
            // A pending step is NEVER silently dropped by an unrelated or
            // clarifying message: it stays pending until it is approved,
            // denied, explicitly cancelled, or expired. The new text is not
            // processed as a command while an approval is outstanding, so a
            // new command cannot accidentally overwrite the pending action.
            return Turn(
                isPhoneCommand = true,
                agentMessages = listOf(
                    "I am still waiting for your decision on \"${describe(run.task)}\". " +
                        "Reply \"approve\" for this step, \"approve all\" to allow the rest of this run, or \"deny\".",
                ),
            )
        }

        val tasks = CommandParser.parse(text)
            ?: return Turn(isPhoneCommand = false, agentMessages = emptyList())

        return Turn(isPhoneCommand = true, agentMessages = runTasks(tasks, grantAll = false))
    }

    // -------------------------------------------------------- approval flow

    @Synchronized
    private fun approveRemaining(grantAll: Boolean): Turn {
        val run = pending
            ?: return Turn(
                isPhoneCommand = true,
                agentMessages = listOf("There is no pending step to approve."),
            )
        pending = null
        // Single-use: whatever happens below, the pending run is consumed.
        val rejection = approvalStillValid(run)
        if (rejection != null) {
            return Turn(isPhoneCommand = true, agentMessages = listOf(rejection))
        }
        // The approved step itself runs unconditionally. The rest of the
        // queued sequence then goes back through the normal classifier:
        // with grantAll=false, further NEEDS_APPROVAL steps re-ask.
        val messages = mutableListOf<String>()
        messages += runTask(run.task)?.let(::outcomeText)
            ?: "An internal error stopped me before I could run the step you approved."
        if (run.remaining.isNotEmpty()) {
            messages += runTasks(run.remaining, grantAll = grantAll)
        }
        return Turn(isPhoneCommand = true, agentMessages = messages)
    }

    /**
     * Returns null when the approval still holds, or a user-facing rejection
     * message when it does not. The caller must treat a rejection as final:
     * it consumes the pending run (the caller clears [pending] before this).
     *
     * Checks, in order:
     *  1. TTL — an approval older than [approvalTtlMs] is refused.
     *  2. Foreground binding — the app on top must still be the one that was
     *     on top when the approval was asked for.
     *  3. Screen binding — the accessibility tree fingerprint must still be
     *     the one captured at pause time.
     *
     * Chat re-render tolerance: when the approval was asked with our own chat
     * window in the foreground, re-renders of that chat are expected while the
     * user reads and replies, so an unchanged self-rooted tree is accepted
     * even though its fingerprint may differ. The tolerance is strict about
     * the foreground: the app on top must still be our own app (a re-render
     * cannot change which window is up), so any other package in the
     * foreground refuses the approval. Third-party screens get no such
     * tolerance: both package and fingerprint must match exactly.
     */
    private fun approvalStillValid(run: PendingRun): String? {
        if (clock() >= run.expiresAtMs) {
            return "Too much time passed while I was waiting to run " +
                "\"${describe(run.task)}\", so I dropped the approval. " +
                PLEASE_RESEND
        }
        val fg = session.currentForegroundApp()
        val tree = session.captureTree()
        val chatReRender = run.boundForeground == NodeFinder.SELF_PACKAGE &&
            fg == NodeFinder.SELF_PACKAGE &&
            tree?.packageName == NodeFinder.SELF_PACKAGE
        if (!chatReRender) {
            if (fg != run.boundForeground) {
                return "The app on top of the screen changed while I was waiting " +
                    "to run \"${describe(run.task)}\", so I dropped the approval. " +
                    PLEASE_RESEND
            }
            if (TreeSignature.ofWithPackage(tree) != run.boundFingerprint) {
                return "The screen changed while I was waiting to run " +
                    "\"${describe(run.task)}\", so I dropped the approval. " +
                    PLEASE_RESEND
            }
        }
        return null
    }

    private fun denyTurn(): Turn {
        val run = pending
        pending = null
        val detail = run?.let { "the step \"${describe(it.task)}\"" } ?: "the pending step"
        return Turn(true, listOf("Okay, I cancelled $detail and will not act on it."))
    }

    /** True while a step is paused in the approval queue, waiting for a typed reply. */
    fun hasPending(): Boolean = pending != null

    /**
     * Runs a single task through the same approval-aware runner used by typed
     * chat: destructive tasks are refused, approval-requiring tasks park in the
     * pending state, immediately permitted tasks execute. This is the entry point
     * the P0 tool execution gateway uses for model-requested actions so the AI
     * loop and the typed-command path share one approval state machine.
     */
    fun executeTask(task: PhoneTask): Turn = Turn(isPhoneCommand = true, agentMessages = runTasks(listOf(task), grantAll = false))

    // ---------------------------------------------------------------- runner

    /**
     * The single core runner. Executes [tasks] in order unless it hits a step
     * that needs approval, in which case it pauses, queues the rest into
     * [pending], and stops. [grantAll] is granted only by an explicit typed
     * "approve all" — never by anything in the user's command text.
     */
    val executionLog = ExecutionLog()
    @Volatile var cancelled: Boolean = false
        private set
    fun cancel() { cancelled = true; executionLog.record("cancel", "task cancelled by user") }

    @Volatile var previousApp: String? = null
        private set
    @Volatile private var lastForeground: String? = null

    /** Track foreground transitions so "return to previous app" is exact. */
    fun noteForeground(pkg: String?) {
        if (pkg == null || pkg == lastForeground) return
        if (lastForeground != null) previousApp = lastForeground
        lastForeground = pkg
    }

    @Volatile var taskMemory: TaskMemory? = null
        private set

    private fun runTasks(tasks: List<PhoneTask>, grantAll: Boolean): List<String> {
        val messages = mutableListOf<String>()
        val memory = TaskMemory(tasks.joinToString(" then ") { describe(it) }, tasks.map { describe(it) })
        taskMemory = memory
        cancelled = false
        for ((index, task) in tasks.withIndex()) {
            if (cancelled) { messages += "Stopped. Remaining steps were not run."; return messages }
            val verdict = ActionPolicy.verdict(task)
            when {
                verdict == ActionPolicy.PolicyVerdict.FORBIDDEN -> messages += refusedMessage(task)
                verdict == ActionPolicy.PolicyVerdict.GRANTED -> {
                    val message = executedMessage(task)
                    messages += message
                    // Multi-step: fresh observation happens inside each
                    // verified execution; a failed step stops the sequence
                    // instead of blindly continuing on a wrong screen.
                    executionLog.record("action", describe(task))
                    executionLog.record("verify", lastVerified?.outcome?.javaClass?.simpleName ?: "unknown")
                    if (lastVerified?.outcome is TaskExecutor.Outcome.Failed) memory.markFailed(describe(task))
                    else memory.markCompleted(describe(task))
                    if (lastVerified?.outcome is TaskExecutor.Outcome.Failed && index < tasks.size - 1) {
                        messages += "Stopped here because that step failed; remaining steps were not run."
                        return messages
                    }
                }
                else -> {
                    if (grantAll) {
                        messages += executedMessage(task)
                    } else {
                        // Pause with evidence: bind this approval to the
                        // app on top right now and to the current screen
                        // fingerprint, with an expiry stamp. A later
                        // "approve" only counts if this evidence still
                        // holds (see approvalStillValid).
                        pending = PendingRun(
                            id = ++nextApprovalId,
                            task = task,
                            remaining = tasks.drop(index + 1),
                            boundForeground = session.currentForegroundApp(),
                            boundFingerprint =
                                TreeSignature.ofWithPackage(session.captureTree()),
                            expiresAtMs = clock() + approvalTtlMs,
                        )
                        messages += askMessage(task)
                        (session as? OsmoAccessibilityService)?.playApprovalSound()
                        if (tasks.size > index + 1) {
                            messages += "I will do nothing further until you reply to this approval."
                        }
                        return messages
                    }
                }
            }
        }
        return messages
    }

    /** Last verified execution evidence, for UI/agent inspection. */
    @Volatile
    var lastVerified: TaskExecutor.VerifiedOutcome? = null
        private set

    private fun runTask(task: PhoneTask): TaskExecutor.Outcome? =
        try {
            // Every phone action goes through observe-act-verify; success
            // is only ever the verified outcome, with evidence retained.
            val verified = executor.executeVerified(task)
            lastVerified = verified
            verified.outcome
        } catch (t: Throwable) {
            null
        }

    private fun executedMessage(task: PhoneTask): String {
        val outcome = runTask(task)
            ?: return "An internal error stopped me before I could run \"${describe(task)}\"."
        return outcomeText(outcome)
    }

    private fun askMessage(task: PhoneTask): String =
        "To do \"${describe(task)}\" I need your approval. " +
            "Reply \"approve\" for this step, \"approve all\" to allow the rest of this run, or \"deny\"."

    private fun refusedMessage(task: PhoneTask): String =
        "I can't do \"${describe(task)}\" — I refuse destructive or privacy-sensitive actions."

    private fun describe(task: PhoneTask): String = when (task) {
        is PhoneTask.OpenApp -> "open ${task.appName}"
        is PhoneTask.OpenSettings -> "open ${task.page} settings"
        is PhoneTask.OpenUrl -> "open ${task.url}"
        is PhoneTask.WebSearch -> "search for \"${task.query}\""
        is PhoneTask.FindAndTap -> "find and tap \"${task.label}\""
        is PhoneTask.Scroll -> "scroll ${task.direction.name.lowercase()}"
        PhoneTask.Home -> "go home"
        PhoneTask.Back -> "go back"
        is PhoneTask.TypeText -> "type \"${task.text}\""
        PhoneTask.ObserveScreen -> "look at the screen"
        is PhoneTask.Swipe -> "swipe ${task.direction.name.lowercase()}"
        is PhoneTask.LongPress -> "long-press \"${task.label}\""
        PhoneTask.Recents -> "open recent apps"
        PhoneTask.Notifications -> "open notifications"
        PhoneTask.Submit -> "submit the focused field"
        PhoneTask.ClearText -> "clear the focused field"
        is PhoneTask.WaitFor -> "wait for \"${task.text}\""
        is PhoneTask.TapIndex -> "tap element ${task.index}"
        is PhoneTask.TapSequence -> "tap ${task.labels.joinToString(" ")}"
        is PhoneTask.InspectScreen -> "inspect the screen"
        is PhoneTask.TapCoordinates -> "tap (${task.x}, ${task.y})"
    }

    private fun outcomeText(outcome: TaskExecutor.Outcome): String {
        val base = when (outcome) {
            is TaskExecutor.Outcome.Success -> outcome.detail
            is TaskExecutor.Outcome.NoVisibleChange -> outcome.detail
            is TaskExecutor.Outcome.Failed -> outcome.reason
        }
        val evidence = lastVerified?.let { verified ->
            val beforeApp = verified.before?.packageName ?: "unknown"
            val afterApp = verified.after?.packageName ?: "unknown"
            val visible = verified.after?.elements
                ?.mapNotNull { it.text?.takeIf { text -> text.isNotBlank() } }
                ?.take(5)?.joinToString(", ")
            " [verified: $beforeApp -> $afterApp" +
                (if (visible.isNullOrBlank()) "]" else "; now visible: $visible]")
        } ?: ""
        return base + evidence
    }

    override fun close() {
        pending = null
    }

    private data class PendingRun(
        val id: Long,
        val task: PhoneTask,
        val remaining: List<PhoneTask>,
        /** Foreground package at pause time. */
        val boundForeground: String?,
        /** Accessibility tree fingerprint at pause time. */
        val boundFingerprint: String,
        /** Time after which a typed approval no longer counts. */
        val expiresAtMs: Long,
    )

    companion object {
        const val DEFAULT_APPROVAL_TTL_MS = 120_000L
        private const val PLEASE_RESEND = "Please send it again."
    }
}


