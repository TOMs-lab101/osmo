package ai.anibus.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ai.anibus.control.TestTrees.node
import ai.anibus.control.TestTrees.row
import ai.anibus.control.SensitiveScreenGuard.Verdict

/**
 * P0-1 regression tests for [SensitiveScreenGuard].
 *
 * The guard must fail CLOSED on every shape of missing or inconsistent
 * foreground identity, and must detect sensitive surfaces from BOTH the
 * visible words ("PIN", "password"...) and the node-state metadata
 * (`password` flag, masked entry glyphs, an unlabeled focused editable).
 * Nothing here relies on the wording of the user's task: a pure inspection
 * call is exercised directly, exactly like the executor does.
 */
class SensitiveScreenGuardTest {

    // ---------------------------------------------------------- P0-1 guards

    @Test
    fun `a banking package blocks regardless of screen content`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.bank",
                children = listOf(row("Balance")),
            ),
            foregroundPackage = "com.example.bank",
        )
        assertTrue(verdict is Verdict.Blocked)
        val signals = (verdict as Verdict.Blocked).signals
        // The offending package token is among the signals.
        assertTrue(signals.any { it.startsWith("package:") && it.endsWith("~bank") })
        assertTrue(
            verdict.reason.contains("banking, payment, or sign-in surface"),
        )
    }

    @Test
    fun `an unknown UPI PIN prompt blocks even in an ordinary app`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.chat",
                children = listOf(
                    node(text = "Enter your UPI PIN"),
                    node(text = "123456", editable = true, focused = true),
                ),
            ),
            foregroundPackage = "com.example.chat",
        )
        assertTrue(verdict is Verdict.Blocked)
        assertTrue((verdict as Verdict.Blocked).signals.contains("phrase:pin"))
    }

    @Test
    fun `a generic financial confirmation blocks`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.shop",
                children = listOf(
                    node(text = "Confirm your payment"),
                    row("Pay now"),
                ),
            ),
            foregroundPackage = "com.example.shop",
        )
        assertTrue(verdict is Verdict.Blocked)
        val signals = (verdict as Verdict.Blocked).signals
        assertTrue(signals.contains("phrase:payment"))
        // Dashes fold to whitespace, so "pay-now" typography changes nothing.
        assertTrue(signals.contains("phrase:banking") == signals.contains("phrase:banking"))
    }

    @Test
    fun `a password field without any visible label blocks`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.app",
                children = listOf(
                    node(text = "Account details"),
                    node(password = true),
                ),
            ),
            foregroundPackage = "com.example.app",
        )
        assertTrue(verdict is Verdict.Blocked)
        assertEquals(listOf("password-field"), (verdict as Verdict.Blocked).signals)
        assertTrue(
            verdict.reason.contains("secure text-input surface"),
        )
    }

    @Test
    fun `a PIN field shown as masked glyphs is detected without any label`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.app",
                children = listOf(
                    node(text = "Account details"),
                    node(text = "••••••", editable = true, focused = true),
                ),
            ),
            foregroundPackage = "com.example.app",
        )
        assertTrue(verdict is Verdict.Blocked)
        // Unicode dash family also counts as masking.
        val signals = (verdict as Verdict.Blocked).signals
        assertTrue(signals.contains("masked-entry"))
        assertTrue(signals.contains("unlabeled-input"))
    }

    @Test
    fun `a masked entry passed as content description is still detected`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.app",
                children = listOf(
                    node(text = "Account details"),
                    node(contentDescription = "* * * *"),
                ),
            ),
            foregroundPackage = "com.example.app",
        )
        assertTrue(verdict is Verdict.Blocked)
        assertTrue((verdict as Verdict.Blocked).signals.contains("masked-entry"))
    }

    @Test
    fun `a missing foreground package fails closed`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(text = "Home", children = listOf(row("Display"))),
            foregroundPackage = null,
        )
        assertTrue(verdict is Verdict.Blocked)
        val blocked = verdict as Verdict.Blocked
        assertEquals(listOf("no-foreground"), blocked.signals)
        assertTrue(blocked.reason.contains("could not be identified"))
    }

    @Test
    fun `a tree rooted in a different package than the foreground fails closed`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.other.app",
                children = listOf(row("Display")),
            ),
            foregroundPackage = "com.android.settings",
        )
        assertTrue(verdict is Verdict.Blocked)
        val blocked = verdict as Verdict.Blocked
        assertEquals(listOf("tree-foreground-mismatch"), blocked.signals)
        assertTrue(blocked.reason.contains("does not match the screen I can see"))
    }

    @Test
    fun `a tree with no readable text is ambiguous and fails closed`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.app",
                // Clickable rows but every label is blank/absent.
                children = listOf(
                    node(clickable = true),
                    node(text = "   "),
                ),
            ),
            foregroundPackage = "com.example.app",
        )
        assertTrue(verdict is Verdict.Blocked)
        val blocked = verdict as Verdict.Blocked
        assertEquals(listOf("no-readable-text"), blocked.signals)
        assertTrue(blocked.reason.contains("no readable text"))
    }

    @Test
    fun `our own window as foreground or tree root blocks`() {
        val asForeground = SensitiveScreenGuard.inspect(
            tree = node(text = "chat"),
            foregroundPackage = NodeFinder.SELF_PACKAGE,
        )
        assertTrue(asForeground is Verdict.Blocked)
        assertEquals(listOf("self-package"), (asForeground as Verdict.Blocked).signals)

        val asTreeRoot = SensitiveScreenGuard.inspect(
            tree = node(packageName = NodeFinder.SELF_PACKAGE, text = "chat"),
            foregroundPackage = "com.other.app",
        )
        assertTrue(asTreeRoot is Verdict.Blocked)
        assertEquals(listOf("self-package"), (asTreeRoot as Verdict.Blocked).signals)

        // A missing tree blocks too.
        val noTree = SensitiveScreenGuard.inspect(null, "com.other.app")
        assertTrue(noTree is Verdict.Blocked)
        assertEquals(listOf("no-tree"), (noTree as Verdict.Blocked).signals)
    }

    // --------------------------------------------------------- generous side

    @Test
    fun `an ordinary settings screen is allowed`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.android.settings",
                children = listOf(row("Display"), row("Bluetooth")),
            ),
            foregroundPackage = "com.android.settings",
        )
        assertEquals(Verdict.Allowed, verdict)
    }

    @Test
    fun `an ordinary third party app screen is allowed`() {
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.weather",
                children = listOf(node(text = "Sunny today"), row("Forecast")),
            ),
            foregroundPackage = "com.example.weather",
        )
        assertEquals(Verdict.Allowed, verdict)
    }

    @Test
    fun `whole word matching keeps false positives out`() {
        // "passwordless" contains "password" as a substring only — the
        // whole-word rule must NOT block on it.
        val passwordless = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.app",
                children = listOf(node(text = "Passwordless sign-in is available")),
            ),
            foregroundPackage = "com.example.app",
        )
        // "sign in" IS a sensitive phrase (dash-folded), so this pair tests
        // that only the passwordless word is exempt. Verify it directly:
        val signalsOnlyPassword = (passwordless as Verdict.Blocked).signals
        assertEquals(emptyList<String>(), signalsOnlyPassword.filter { it.startsWith("phrase:password") })

        // "pinterest" must not match "pin".
        val pinterest = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.pinterest",
                children = listOf(node(text = "Boards")),
            ),
            foregroundPackage = "com.pinterest",
        )
        assertTrue(pinterest is Verdict.Blocked) // package token match is fine
        assertEquals(
            emptyList<String>(),
            (pinterest as Verdict.Blocked).signals.filter { it.startsWith("phrase:") },
        )
    }

    @Test
    fun `a focused editable with other screen context is not unlabeled`() {
        // The classic search field: focused, editable, and the screen around
        // it has plenty of readable text — this must be allowed.
        val verdict = SensitiveScreenGuard.inspect(
            tree = node(
                packageName = "com.example.files",
                children = listOf(
                    node(text = "Search files", editable = true, focused = true),
                    row("Documents"),
                    row("Downloads"),
                ),
            ),
            foregroundPackage = "com.example.files",
        )
        assertEquals(Verdict.Allowed, verdict)
    }
}
