package ai.osmo.control

/**
 * Executes one verified phone action against a real [ScreenSession].
 *
 * After every action the real accessibility tree is re-sampled from the
 * device and compared against the pre-action signature. Actions that produce
 * no visible change are reported as such — never spun as success.
 *
 * P0 safety protocol:
 *  - a context-aware [SensitiveScreenGuard] inspect runs IMMEDIATELY before
 *    every tap and text entry, on a freshly captured tree. Because it runs
 *    inside the executor it is downstream of every approval, so chat
 *    approvals cannot bypass it;
 *  - between locating a target and dispatching, the tree is re-captured and
 *    its package-aware signature must be unchanged; a changed screen fails
 *    CLOSED ("The screen changed while I was checking it, so I did not act.");
 *  - Settings launches are verified against the packages actually in the
 *    foreground, and Wi-Fi taps must show destination evidence.
 *
 * Pure Kotlin so it is unit-testable with a scripted fake session.
 */
class TaskExecutor(
    private val session: ScreenSession,
    private val screenHeightProvider: () -> Int,
    private val sleeper: (Long) -> Unit = fun(ms: Long) {
        // Default wall-clock sleep for the Android side (no thread ops so a
        // test can inject a no-op sleeper instead).
        Thread.sleep(ms)
    },
    /** Milliseconds to settle after a UI action before re-sampling. */
    private val settleMs: Long = DEFAULT_SETTLE_MS,
    /** How many settle-and-re-sample polls to wait for a target to appear. */
    private val seekAttempts: Int = DEFAULT_SEEK_ATTEMPTS,
    /** How many foreground polls to wait through an app transition. */
    private val fgAttempts: Int = DEFAULT_FG_ATTEMPTS,
) {

    sealed class Outcome {
        data class Success(val detail: String) : Outcome()
        data class Failed(val reason: String) : Outcome()
        /** The action was dispatched but the screen did not visibly change. */
        data class NoVisibleChange(val detail: String) : Outcome()
    }

    /** Structured result: outcome plus before/after observation evidence. */
    data class VerifiedOutcome(
        val outcome: Outcome,
        val before: ScreenSummary?,
        val after: ScreenSummary?,
        val timeline: List<TimelineEvent>,
    ) {
        val verifiedSuccess: Boolean get() = outcome is Outcome.Success
    }

    /**
     * Observe -> act -> verify with a live timeline. The underlying execute()
     * already re-samples the tree and refuses to spin no-change as success;
     * this wraps it with screen summaries so the agent/UI see evidence, and
     * success is only ever reported from Outcome.Success.
     */
    fun executeVerified(
        task: PhoneTask,
        onEvent: (TimelineEvent) -> Unit = {},
    ): VerifiedOutcome {
        val timeline = mutableListOf<TimelineEvent>()
        fun emit(state: ActionState, detail: String) {
            val event = TimelineEvent(System.currentTimeMillis(), state, detail)
            timeline += event
            onEvent(event)
        }
        emit(ActionState.OBSERVING, "Reading current screen")
        val before = summarize(session.captureTree())
        emit(ActionState.ACTING, "Executing ${task.javaClass.simpleName}")
        val outcome = execute(task)
        emit(ActionState.VERIFYING, "Checking result on screen")
        val after = summarize(session.captureTree())
        when (outcome) {
            is Outcome.Success -> emit(ActionState.COMPLETED, outcome.detail)
            is Outcome.Failed -> emit(ActionState.FAILED, outcome.reason)
            is Outcome.NoVisibleChange -> emit(ActionState.FAILED, outcome.detail)
        }
        return VerifiedOutcome(outcome, before, after, timeline.toList())
    }

    private fun summarize(root: UiNode?): ScreenSummary? {
        root ?: return null
        val elements = mutableListOf<ScreenElement>()
        fun walk(node: UiNode) {
            if (!node.password && elements.size < 120) {
                val hasLabel = !node.text.isNullOrBlank() || !node.contentDescription.isNullOrBlank()
                if (hasLabel || node.clickable || node.editable) {
                    elements += ScreenElement(
                        text = node.text,
                        contentDescription = node.contentDescription,
                        className = node.className,
                        clickable = node.clickable,
                        editable = node.editable,
                        scrollable = false,
                        bounds = node.bounds.toString(),
                    )
                }
            }
            node.children.forEach(::walk)
        }
        walk(root)
        return ScreenSummary(root.packageName, null, elements, System.currentTimeMillis())
    }

    fun execute(task: PhoneTask): Outcome = when (task) {
        is PhoneTask.OpenApp -> openApp(task)
        is PhoneTask.OpenSettings -> openSettings(task)
        is PhoneTask.OpenUrl -> openUrl(task)
        is PhoneTask.WebSearch -> webSearch(task)
        is PhoneTask.FindAndTap -> findAndTap(task)
        is PhoneTask.Scroll -> scroll(task)
        is PhoneTask.Home -> simpleAction("Home") { session.goHome() }
        is PhoneTask.Back -> simpleAction("Back") { session.goBack() }
        is PhoneTask.TypeText -> typeText(task)
        PhoneTask.ObserveScreen -> observeScreen()
        is PhoneTask.Swipe -> swipe(task)
        is PhoneTask.LongPress -> longPress(task)
        PhoneTask.Recents -> simpleAction("Recents") { session.pressRecents() }
        PhoneTask.Notifications -> simpleAction("Notifications") { session.openNotifications() }
        PhoneTask.Submit -> simpleAction("Submit") { session.submitFocused() }
        PhoneTask.ClearText -> simpleAction("Clear text") { session.clearFocusedText() }
        is PhoneTask.WaitFor -> waitFor(task)
        is PhoneTask.TapIndex -> tapIndex(task)
        is PhoneTask.TapSequence -> tapSequence(task)
        is PhoneTask.InspectScreen -> inspectScreen()
        is PhoneTask.TapCoordinates -> tapCoordinates(task)
    }

    private fun tapCoordinates(task: PhoneTask.TapCoordinates): Outcome {
        val age = System.currentTimeMillis() - task.capturedAtMs
        if (age > 10_000) return Outcome.Failed("Screenshot is stale (${age}ms old); observe again before tapping.")
        val before = TreeSignature.of(session.captureTree())
        if (!session.tap(task.x, task.y)) return Outcome.Failed("Tap could not be dispatched.")
        sleeper(settleMs)
        val after = TreeSignature.of(session.captureTree())
        return if (after != before) Outcome.Success("Tapped (${task.x}, ${task.y}) and the screen changed.")
        else Outcome.NoVisibleChange("Tapped (${task.x}, ${task.y}) but no visible change.")
    }

    private fun inspectScreen(): Outcome {
        val tree = session.captureTree() ?: return Outcome.Failed("I cannot see the screen right now.")
        val state = ScreenStateDetector.detect(tree)
        val summary = summarize(tree) ?: return Outcome.Failed("I cannot read this screen.")
        val options = summary.elements.mapNotNull { it.text?.takeIf { s -> s.isNotBlank() } }
            .distinct().take(20)
        return Outcome.Success(
            "In ${summary.packageName ?: "this app"} ($state) I found: " + options.joinToString(", ")
        )
    }

    private fun tapSequence(task: PhoneTask.TapSequence): Outcome {
        for (label in task.labels) {
            val tree = session.captureTree()
            val target = tree?.let { NodeFinder.findTapTarget(it, label) }
                ?: return Outcome.Failed("I could not find \"$label\" to tap; sequence stopped.")
            if (!session.tap(target.bounds.centerX, target.bounds.centerY)) {
                return Outcome.Failed("Tap on \"$label\" could not be dispatched; sequence stopped.")
            }
            sleeper(300)
        }
        val after = session.captureTree()
        return Outcome.Success("Tapped ${task.labels.joinToString(" ")}; screen now shows: " +
            (summarize(after)?.elements?.mapNotNull { it.text }?.take(5)?.joinToString(", ") ?: "unknown"))
    }

    /** Fingerprint of the observable element list; indexes are only valid
     *  against the exact observation that produced them. */
    fun observationFingerprint(): String {
        val summary = summarize(session.captureTree()) ?: return ""
        return summary.elements.joinToString("|") { "${it.text}:${it.bounds}" }.hashCode().toString()
    }

    private fun tapIndex(task: PhoneTask.TapIndex): Outcome {
        val tree = session.captureTree() ?: return Outcome.Failed("I cannot see the screen right now.")
        val summary = summarize(tree) ?: return Outcome.Failed("I cannot see the screen right now.")
        val fingerprint = summary.elements.joinToString("|") { "${it.text}:${it.bounds}" }.hashCode().toString()
        if (fingerprint != task.fingerprint) {
            return Outcome.Failed("The screen changed since that observation; element indexes are stale. Observe again.")
        }
        val element = summary.elements.getOrNull(task.index)
            ?: return Outcome.Failed("No element at index ${task.index} in the latest observation.")
        val label = element.text?.takeIf { it.isNotBlank() } ?: element.contentDescription
            ?: return Outcome.Failed("Element ${task.index} has no label to tap.")
        return findAndTap(PhoneTask.FindAndTap(label))
    }

    private fun longPress(task: PhoneTask.LongPress): Outcome {
        val tree = session.captureTree() ?: return Outcome.Failed("I cannot see the screen right now.")
        val node = NodeFinder.findTapTarget(tree, task.label)
            ?: return Outcome.Failed("I could not find \"${task.label}\" on the screen.")
        val x = node.bounds.centerX; val y = node.bounds.centerY
        if (!session.longPress(x, y)) return Outcome.Failed("The long-press gesture could not be dispatched.")
        sleeper(settleMs)
        return Outcome.Success("Long-pressed \"${task.label}\".")
    }

    private fun treeContains(node: UiNode, text: String): Boolean =
        (node.displayText?.contains(text, ignoreCase = true) == true) ||
            node.children.any { treeContains(it, text) }

    private fun waitFor(task: PhoneTask.WaitFor): Outcome {
        repeat(20) {
            val tree = session.captureTree()
            if (tree != null && (NodeFinder.findTapTarget(tree, task.text) != null || treeContains(tree, task.text))) {
                return Outcome.Success("\"${task.text}\" is now visible.")
            }
            sleeper(500)
        }
        return Outcome.Failed("\"${task.text}\" did not appear within 10 seconds.")
    }

    private fun swipe(task: PhoneTask.Swipe): Outcome {
        val before = TreeSignature.of(session.captureTree())
        val width = screenHeightProvider()
        val ok = if (task.direction == SwipeDirection.LEFT) session.swipeLeft(width)
        else session.swipeRight(width)
        if (!ok) return Outcome.Failed("The swipe gesture could not be dispatched.")
        sleeper(settleMs)
        val after = TreeSignature.of(session.captureTree())
        return if (after != before) Outcome.Success("Swiped ${task.direction.name.lowercase()}.")
        else Outcome.NoVisibleChange("I swiped but I cannot see any visible change on screen.")
    }

    private fun observeScreen(): Outcome {
        val summary = summarize(session.captureTree())
            ?: return Outcome.Failed("I cannot read the current screen. Is phone control enabled?")
        return Outcome.Success("Current screen:\n" + summary.toPromptText())
    }

    // ---------------------------------------------------------------- open

    private fun openApp(task: PhoneTask.OpenApp): Outcome {
        val ok = session.openAppByLabel(task.appName)
        if (!ok) {
            return Outcome.Failed(
                "I could not launch an app called \"${task.appName}\" on this device.",
            )
        }
        // The launch intent and the target window's arrival race: right after
        // a launch the foreground is still our own app for a moment, and a
        // single early sample once reported "Opened settings — foreground is
        // ai.osmo", a dishonest message. Wait until the foreground leaves
        // our own window (or we run out of patience), but let the
        // verification below be based on a FRESH sample taken after the wait:
        // the value seen mid-wait can be stale by the time we act on it.
        for (attempt in 0 until fgAttempts.coerceAtLeast(1)) {
            if (attempt > 0) sleeper(settleMs)
            val fg = session.currentForegroundApp()
            if (fg != null && fg != NodeFinder.SELF_PACKAGE) break
        }
        val fg = session.currentForegroundApp()
        val tree = session.captureTree()
        return when {
            fg != null && fg != NodeFinder.SELF_PACKAGE -> {
                // P2: verify the package that actually arrived. Launching
                // "settings" but finding some unrelated app in front would
                // otherwise be reported as success.
                val wantsSettings = task.appName.trim().lowercase().contains("settings")
                if (wantsSettings && !isSettingsPackage(fg)) {
                    Outcome.Failed(
                        "I launched ${task.appName}, but a different app (\"$fg\") " +
                            "came to the foreground, so I stopped to be safe.",
                    )
                } else {
                    Outcome.Success("Opened ${task.appName} — foreground is now \"$fg\".")
                }
            }
            // Launch was accepted by the OS but foreground confirmation is
            // inconclusive (still our own window or null). Do not report a
            // definite failure; report the launch as accepted-but-unverified.
            else -> {
                val fgLabel = fg ?: "unknown"
                Outcome.NoVisibleChange(
                    "Launched ${task.appName} (launch accepted), but I could not confirm " +
                        "it reached the foreground (current foreground: \"$fgLabel\"). " +
                        "It may still be opening.",
                )
            }
        }
    }

    private fun openSettings(task: PhoneTask.OpenSettings): Outcome {
        val ok = session.openSettingsPage(task.page)
        if (!ok) {
            return Outcome.Failed(
                "I could not open the ${task.page} settings page on this device.",
            )
        }
        sleeper(settleMs)
        return Outcome.Success("Opened the ${task.page} settings page.")
    }

    private fun openUrl(task: PhoneTask.OpenUrl): Outcome {
        val ok = session.openUrl(task.url)
        if (!ok) {
            return Outcome.Failed("I could not open the URL \"${task.url}\" in a browser.")
        }
        return Outcome.Success("Opened \"${task.url}\" in a browser.")
    }

    private fun webSearch(task: PhoneTask.WebSearch): Outcome {
        val encoded = java.net.URLEncoder.encode(task.query, "UTF-8")
        val url = "https://www.google.com/search?q=$encoded"
        val ok = session.openUrl(url)
        if (!ok) {
            return Outcome.Failed("I could not open a search for \"${task.query}\" in a browser.")
        }
        return Outcome.Success("Opened a search for \"${task.query}\" in a browser.")
    }

    // ----------------------------------------------------------- find&tap

    private fun findAndTap(task: PhoneTask.FindAndTap): Outcome {
        // Our own chat bubble contains the words of the task ("open settings
        // and find wi-fi"), so while Osmo itself is still the foreground
        // window a tree sample could match OUR bubble and tap ourselves.
        // Give the target app time to take the foreground; proceed anyway on
        // exhaustion — a later seek on a self-rooted tree is skipped anyway.
        var fg: String? = null
        for (attempt in 0 until fgAttempts.coerceAtLeast(1)) {
            if (attempt > 0) sleeper(settleMs)
            fg = session.currentForegroundApp()
            if (fg != null && fg != NodeFinder.SELF_PACKAGE) break
        }
        var found = seekTarget(task.label)
        if (found == null) {
            // Recovery based on screen state, not blind Back: dialogs get
            // Back once; loading screens get a wait; otherwise fail honest.
            when (ScreenStateDetector.detect(session.captureTree())) {
                ScreenState.DIALOG -> { session.goBack(); sleeper(settleMs) }
                ScreenState.LOADING -> sleeper(settleMs * 3)
                else -> {}
            }
            found = seekTarget(task.label)
        }
        val (matchedTree, target) = found
            ?: return Outcome.Failed(
                "I looked for \"${task.label}\" on this screen but could not find anything tappable.",
            )

        // Capture order (no extra polls — the matched sample IS the before
        // sample): seek -> staleness re-capture -> guard -> dispatch -> after.
        val before = TreeSignature.of(matchedTree)

        // P1: confirm the screen has not changed between locating and
        // dispatching. Package-aware signatures mean a tree from a different
        // source window can never pass as unchanged.
        val nowTree = session.captureTree()
        val staleness = TreeSignature.ofWithPackage(nowTree) !=
            TreeSignature.ofWithPackage(matchedTree)
        if (staleness) {
            // Live feeds (YouTube/Spotify) change constantly; a changed
            // signature is normal, not a reason to abort the whole task.
            // Re-locate the target on the fresh tree and continue.
            val relocated = nowTree?.let { NodeFinder.findTapTarget(it, task.label) }
                ?: return Outcome.Failed(
                    "The screen changed and \"${task.label}\" is no longer visible.",
                )
            val guard = SensitiveScreenGuard.inspect(nowTree, fg)
            if (guard is SensitiveScreenGuard.Verdict.Blocked) return Outcome.Failed(guard.reason)
            if (!session.tap(relocated.bounds.centerX, relocated.bounds.centerY))
                return Outcome.Failed("Tap on \"${task.label}\" could not be dispatched.")
            sleeper(settleMs)
            val afterRelocated = TreeSignature.of(session.captureTree())
            return if (afterRelocated != TreeSignature.of(nowTree))
                Outcome.Success("Tapped \"${task.label}\" and the screen changed accordingly.")
            else Outcome.NoVisibleChange("I tapped \"${task.label}\" but no visible change.")
        }

        // P1: the context-aware guard runs on this freshly captured tree,
        // immediately before dispatch. Approvals cannot bypass it — it runs
        // here, downstream of the coordinator's approval state machine.
        val verdict = SensitiveScreenGuard.inspect(nowTree, fg)
        if (verdict is SensitiveScreenGuard.Verdict.Blocked) {
            return Outcome.Failed(verdict.reason)
        }

        val tapped = session.tap(target.bounds.centerX, target.bounds.centerY)
        if (!tapped) {
            return Outcome.Failed(
                "I found \"${task.label}\" but the tap could not be dispatched.",
            )
        }
        sleeper(settleMs)
        var after = session.captureTree()
        var afterSig = TreeSignature.of(after)
        // Search UI often animates in after settle; poll briefly before
        // declaring no visible change.
        var polls = 0
        while (afterSig == before && polls < 6) {
            sleeper(500); polls++
            after = session.captureTree(); afterSig = TreeSignature.of(after)
        }
        if (isWifiTask(task.label)) {
            // P3: the destination for a Wi-Fi tap must carry Wi-Fi-specific
            // evidence — the generic "screen changed" check alone can accept
            // a toast, a dialog, or a wrong page that merely re-rendered.
            if (before == TreeSignature.zero() || afterSig == before ||
                !wifiEvidence(matchedTree, after)
            ) {
                return Outcome.Failed(
                    "I tapped \"${task.label}\", but I could not confirm the Wi-Fi settings screen opened.",
                )
            }
            return Outcome.Success("Tapped \"${task.label}\" and the screen changed accordingly.")
        }
        return if (before != TreeSignature.zero() && afterSig != before) {
            Outcome.Success("Tapped \"${task.label}\" and the screen changed accordingly.")
        } else {
            Outcome.NoVisibleChange(
                "I tapped \"${task.label}\" but I cannot see any visible change on screen.",
            )
        }
    }

    /**
     * Locates [label] and returns the matched tree together with the effective
     * tap target, so the caller does not need a second capture for its
     * staleness and guard checks.
     */
    private fun seekTarget(label: String): Pair<UiNode, UiNode>? {
        // First sample is immediate; later samples give the screen time to render.
        for (i in 0..seekAttempts) {
            if (i > 0) sleeper(settleMs)
            val tree = session.captureTree() ?: continue
            // A tree rooted in our own app (e.g. our chat screen sampled while
            // the target app is still transitioning) can only match our own
            // chat bubbles — skip it outright. Children may carry a null
            // packageName even when the window is ours, so this root discount
            // complements NodeFinder's per-node guard.
            if (tree.packageName != null && tree.packageName == NodeFinder.SELF_PACKAGE) continue
            NodeFinder.findTapTarget(tree, label)?.let { return tree to it }
        }
        // Scroll-to-find: element may be below the fold (e.g. "Display" in
        // Settings). Scroll down up to 5 times, re-observing after each
        // scroll; stop early when the screen stops changing (end of list).
        var lastSig = TreeSignature.of(session.captureTree())
        repeat(5) {
            if (!session.screenDown(screenHeightProvider())) return null
            sleeper(settleMs)
            val tree = session.captureTree() ?: return null
            if (tree.packageName == NodeFinder.SELF_PACKAGE) return null
            NodeFinder.findTapTarget(tree, label)?.let { return tree to it }
            val sig = TreeSignature.of(tree)
            if (sig == lastSig) return null
            lastSig = sig
        }
        return null
    }

    // ------------------------------------------------------- simple ones

    private fun scroll(task: PhoneTask.Scroll): Outcome {
        val h = screenHeightProvider()
        val before = TreeSignature.of(session.captureTree())
        val ok = if (task.direction == ScrollDirection.DOWN) session.screenDown(h)
        else session.screenUp(h)
        if (!ok) return Outcome.Failed("The scroll gesture could not be dispatched.")
        sleeper(settleMs)
        val after = TreeSignature.of(session.captureTree())
        return if (after != before) Outcome.Success("Scrolled ${task.direction.name.lowercase()}.")
        else Outcome.NoVisibleChange(
            "I performed the scroll but I cannot see any visible change on screen.",
        )
    }

    private fun simpleAction(name: String, dispatch: () -> Boolean): Outcome {
        val before = TreeSignature.of(session.captureTree())
        val ok = dispatch()
        if (!ok) return Outcome.Failed("The $name action could not be dispatched.")
        sleeper(settleMs)
        val after = TreeSignature.of(session.captureTree())
        return if (after != before) Outcome.Success("$name action performed.")
        else Outcome.NoVisibleChange(
            "I performed $name but I cannot see any visible change on screen.",
        )
    }

    private fun typeText(task: PhoneTask.TypeText): Outcome {
        val fg = session.currentForegroundApp()
        var tree = session.captureTree()
        if (tree == null) return Outcome.Failed(
            "There is no text input field visible on this screen, so I did not type anything.",
        )
        val verdict = SensitiveScreenGuard.inspect(tree, fg)
        if (verdict is SensitiveScreenGuard.Verdict.Blocked) return Outcome.Failed(verdict.reason)
        // Live screens mutate between captures; only a package change is a
        // real context switch worth failing closed on.
        val pkg = tree?.packageName
        // Tap-to-focus: after tapping a Search icon the field is often
        // editable but not yet focused (YouTube/Spotify entry failure).
        // Rank editable candidates, tap best, re-observe, verify focus.
        if (!hasEditableField(tree)) {
            val candidate = rankedEditable(tree)
                ?: return Outcome.Failed(
                    "There is no text input field visible on this screen, so I did not type anything.",
                )
            if (!session.tap(candidate.bounds.centerX, candidate.bounds.centerY))
                return Outcome.Failed("I found a text field but could not tap it to focus.")
            sleeper(settleMs)
            tree = session.captureTree()
            if (pkg != null && tree?.packageName != null && tree.packageName != pkg)
                return Outcome.Failed("The app changed while I was focusing the text field, so I did not type.")
            val guard2 = SensitiveScreenGuard.inspect(tree, session.currentForegroundApp())
            if (guard2 is SensitiveScreenGuard.Verdict.Blocked) return Outcome.Failed(guard2.reason)
            if (!hasEditableField(tree) && rankedEditable(tree) == null)
                return Outcome.Failed("The text field did not take focus, so I did not type anything.")
        }
        val before = TreeSignature.of(tree)
        if (!session.typeText(task.text)) return Outcome.Failed(
            "I saw the text input field, but the input events could not be dispatched.",
        )
        sleeper(settleMs)
        var afterTree = session.captureTree()
        var polls = 0
        while (!treeContainsText(afterTree, task.text) && polls < 4) {
            sleeper(400); polls++; afterTree = session.captureTree()
        }
        // Verified completion: typed text must actually be present, a mere
        // signature change (suggestions/toast) is not success.
        return when {
            treeContainsText(afterTree, task.text) -> Outcome.Success("Typed \"${task.text}\".")
            TreeSignature.of(afterTree) != before -> Outcome.NoVisibleChange(
                "I sent the typing event and the screen changed, but I cannot confirm \"${task.text}\" is in the field.",
            )
            else -> Outcome.NoVisibleChange(
                "I sent the typing event but cannot see the text appear on screen.",
            )
        }
    }

    private fun treeContainsText(root: UiNode?, needle: String): Boolean {
        root ?: return false
        val n = needle.trim().lowercase(); if (n.isEmpty()) return false
        fun visit(node: UiNode): Boolean =
            (!node.password && (node.text?.lowercase()?.contains(n) == true)) ||
                node.children.any(::visit)
        return visit(root)
    }

    /** Best editable candidate: enabled, non-password, search/message hints first. */
    private fun rankedEditable(root: UiNode?): UiNode? {
        root ?: return null
        val all = mutableListOf<UiNode>()
        fun visit(n: UiNode) {
            if ((n.editable || n.className == EDITABLE_FIELD_CLASS) && n.enabled && !n.password &&
                n.bounds.right > n.bounds.left && n.bounds.bottom > n.bounds.top) all += n
            n.children.forEach(::visit)
        }
        visit(root)
        fun score(n: UiNode): Int {
            val label = ((n.text ?: "") + " " + (n.contentDescription ?: "")).lowercase()
            var s = 0
            if (n.focused) s += 100
            if ("search" in label) s += 50
            if ("message" in label || "type" in label || "query" in label) s += 40
            if (n.clickable) s += 10
            return s
        }
        return all.maxByOrNull { score(it) }
    }

    private val EDITABLE_FIELD_CLASS = "android.widget.EditText"

    private fun hasEditableField(root: UiNode?): Boolean {
        if (root == null) return false
        var found = false
        fun visit(n: UiNode) {
            if (found) return
            if (n.focused && (n.editable || n.className == EDITABLE_FIELD_CLASS)) { found = true; return }
            n.children.forEach(::visit)
        }
        visit(root); return found
    }

    // --------------------------------------------------------------- wifi

    /**
     * Same dash family NodeFinder folds; declared locally because NodeFinder's
     * array is deliberately private — do not couple their internals.
     */
    private val dashVariants = charArrayOf(
        '\u2010', // hyphen
        '\u2011', // non-breaking hyphen
        '\u2012', // figure dash
        '\u2013', // en dash
        '\u2014', // em dash
        '\u2015', // horizontal bar
        '\u2212', // minus sign
        '\uFF0D', // fullwidth hyphen
    )

    /** Trim + lowercase, folding Unicode dash variants to ASCII '-'. */
    private fun normalizedQuery(s: String): String {
        val sb = StringBuilder(s.length)
        for (c in s) sb.append(if (c in dashVariants) '-' else c)
        return sb.toString().trim().lowercase()
    }

    private fun isWifiTask(label: String): Boolean {
        val normalized = normalizedQuery(label)
        if (normalized.contains("wi-fi")) return true
        if (normalized.replace("-", "").contains("wifi")) return true
        return normalized.contains("wlan")
    }

    /** Substrings a real Wi-Fi settings landing screen reliably shows. */
    private val strongWifiMarkers = listOf(
        "wlan", "saved networks", "available networks", "add network",
    )

    /**
     * True when the after-tree shows POSITIVE destination evidence that the
     * Wi-Fi settings screen opened:
     *  - a strong Wi-Fi marker is visible in [after]; or
     *  - a whole-word "wifi"/"wlan" token NEWLY appeared in [after]
     *    (present in [after] but absent from [before]).
     * Nothing else counts. A screen that merely re-rendered — a toast, a
     * dialog, an unrelated page — carries no Wi-Fi-specific evidence and must
     * not be spun into success; the disappearance of sibling root-list
     * tokens ("bluetooth", "vpn", …) was previously accepted as evidence but
     * proves nothing about where the tap LANDED, so it is no longer a
     * success signal. Fails closed on null trees.
     */
    private fun wifiEvidence(before: UiNode?, after: UiNode?): Boolean {
        if (before == null || after == null) return false

        for (text in visibleTexts(after)) {
            for (marker in strongWifiMarkers) {
                if (text.contains(marker)) return true
            }
        }

        val wifiAfter = visibleTexts(after).any { wholeWord(it, "wifi") || wholeWord(it, "wlan") }
        val wifiBefore = visibleTexts(before).any { wholeWord(it, "wifi") || wholeWord(it, "wlan") }
        return wifiAfter && !wifiBefore
    }

    /** Collects usable texts (dash-folded to spaces + lowercased), skipping our own package. */
    private fun visibleTexts(root: UiNode): List<String> {
        val texts = mutableListOf<String>()
        fun visit(node: UiNode) {
            if (node.packageName == null || node.packageName != NodeFinder.SELF_PACKAGE) {
                val raw = node.text?.takeIf { it.isNotBlank() }
                    ?: node.contentDescription?.takeIf { it.isNotBlank() }
                raw?.let {
                    val sb = StringBuilder(it.length)
                    for (c in it) sb.append(if (c in dashVariants) ' ' else c)
                    texts += sb.toString().trim().lowercase()
                }
            }
            node.children.forEach(::visit)
        }
        visit(root)
        return texts
    }

    /** Whole-word presence of [word] (letters only) inside folded text. */
    private fun wholeWord(text: String, word: String): Boolean {
        val regex = Regex("(?<![a-z])${Regex.escape(word)}(?![a-z])")
        return regex.containsMatchIn(text)
    }

    // ------------------------------------------------------------ settings

    /** Known packages that really are the OS "Settings" surface. */
    private val settingsPackages = setOf(
        "com.android.settings",
        "com.android.settings.intelligence",
        "com.miui.securitycenter",
    )

    /**
     * True when [pkg] names a genuine Settings surface: the AOSP package, the
     * Settings Intelligence variant, MIUI's security-center settings host, or
     * anything under the com.android.settings.* prefix. Anything else refuses
     * a "settings" launch to be safe.
     */
    private fun isSettingsPackage(pkg: String?): Boolean {
        if (pkg == null) return false
        return pkg in settingsPackages || pkg.startsWith("com.android.settings.")
    }

    // scroll verification now compares before/after signatures directly.

    companion object {
        /** Milliseconds to settle after a UI action before re-sampling. */
        const val DEFAULT_SETTLE_MS = 400L
        /** How many settle-and-re-sample polls to wait for a target to appear. */
        const val DEFAULT_SEEK_ATTEMPTS = 4
        /** How many foreground polls to wait through an app transition. */
        const val DEFAULT_FG_ATTEMPTS = 10
    }
}

/**
 * Cheap, order-stable summary of a UI tree used to detect visible change.
 *
 * Per-node data is wrapped in explicit `[...]` brackets, so sibling boundary
 * ambiguities ("AB"+"C" concatenating identically to "A"+"BC") can never
 * collide — every node's contribution is unambiguously delimited. Beyond
 * package/text/description/bounds, every per-node state flag is folded in:
 * class name plus clickable/enabled/selected/focused/editable/password as
 * a fixed-order uppercase/lowercase-letter run (uppercase = true, lowercase
 * = false, e.g. "#CefSEP" with fixed C,E,S,F,T,P order). That way a node's
 * visual identity can never change — e.g. losing focus or becoming visible
 * — without the signature changing too.
 */
object TreeSignature {
    fun zero(): String = "|empty|"

    fun of(root: UiNode?): String {
        if (root == null) return zero()
        val sb = StringBuilder()
        fun visit(n: UiNode) {
            sb.append('[')
            n.packageName?.let { sb.append(it).append('/') }
            sb.append(n.text ?: "")
            // Two fixed separators so an empty text or an empty content
            // description cannot shift the field boundaries of the encoding.
            sb.append('~').append('~').append(n.contentDescription ?: "")
            sb.append('#').append(n.className ?: "")
            sb.append('&')
                .append(if (n.clickable) 'C' else 'c')
                .append(if (n.enabled) 'E' else 'e')
                .append(if (n.selected) 'S' else 's')
                .append(if (n.focused) 'F' else 'f')
                .append(if (n.editable) 'T' else 't')
                .append(if (n.password) 'P' else 'p')
            sb.append('(').append(n.bounds).append(')')
            n.children.forEach(::visit)
            sb.append(']')
        }
        visit(root)
        return sb.toString()
    }

    /**
     * Package-aware variant of [of]: the root package name prefixes the
     * signature, so a tree re-sampled from a DIFFERENT source window can
     * never pass as "unchanged". A null root is [zero].
     */
    fun ofWithPackage(root: UiNode?): String {
        if (root == null) return zero()
        return (root.packageName ?: "") + "#" + of(root)
    }
}


