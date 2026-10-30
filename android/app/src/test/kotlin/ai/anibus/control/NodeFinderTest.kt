package ai.anibus.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ai.anibus.control.TestTrees.node
import ai.anibus.control.TestTrees.row

class NodeFinderTest {

    @Test
    fun `finds a clickable match by text`() {
        val root = node(children = listOf(row("Display")))
        val target = NodeFinder.findTapTarget(root, "display")
        // The row itself (clickable ancestor) is the tap target.
        assertEquals(true, target?.clickable)
        assertEquals("Display", target?.children?.singleOrNull()?.text)
    }

    @Test
    fun `match itself is returned when it is already clickable`() {
        val target = node(text = "Wi-Fi", clickable = true)
        val root = node(children = listOf(target))
        assertEquals(target, NodeFinder.findTapTarget(root, "wi-fi"))
    }

    @Test
    fun `matching is case-insensitive and substring based`() {
        val root = node(children = listOf(row("Network & Internet")))
        assertNull(NodeFinder.findTapTarget(root, "bluetooth"))
        assertEquals(true, NodeFinder.findTapTarget(root, "network")?.clickable)
        // Substring inside a longer label matches too.
        assertEquals(true, NodeFinder.findTapTarget(root, "INTERNET")?.clickable)
    }

    @Test
    fun `content description is used as a fallback label`() {
        val row = node(
            clickable = true,
            children = listOf(node(contentDescription = "Battery")),
        )
        val root = node(children = listOf(row))
        assertEquals(true, NodeFinder.findTapTarget(root, "battery")?.clickable)
    }

    @Test
    fun `no match returns null`() {
        val root = node(children = listOf(row("Display")))
        assertNull(NodeFinder.findTapTarget(root, "bluetooth"))
    }

    @Test
    fun `a match without any clickable ancestor returns null`() {
        val sadLeaf = node(text = "Wi-Fi", clickable = false)
        val root = node(clickable = false, children = listOf(sadLeaf))
        assertNull(NodeFinder.findTapTarget(root, "wi-fi"))
    }

    @Test
    fun `blank query returns null`() {
        val root = node(children = listOf(row("Display")))
        assertNull(NodeFinder.findTapTarget(root, "   "))
    }

    @Test
    fun `containsAll checks yes-or-no visibility`() {
        val root = node(children = listOf(row("Wi-Fi"), row("Bluetooth")))
        org.junit.Assert.assertTrue(NodeFinder.containsAll(root, listOf("wi-fi", "bluetooth")))
        org.junit.Assert.assertFalse(NodeFinder.containsAll(root, listOf("wi-fi", "vpn")))
    }

    @Test
    fun `unicode dash variants match a plain hyphen query`() {
        // Real Settings label uses U+2011 non-breaking hyphen.
        val deviceSide = node(children = listOf(row("Wi\u2011Fi")))
        assertEquals(true, NodeFinder.findTapTarget(deviceSide, "wi-fi")?.clickable)
        // And the reverse: a query carrying a dash variant matches ASCII text.
        val asciiSide = node(children = listOf(row("Wi-Fi")))
        assertEquals(true, NodeFinder.findTapTarget(asciiSide, "wi\u2011fi")?.clickable)
    }

    @Test
    fun `nodes in our own package never match`() {
        // A captured tree of our own chat screen: every node carries our
        // package name, and the text of our own message contains the query.
        val leaf = node(
            text = "open settings and find wi-fi",
            packageName = NodeFinder.SELF_PACKAGE,
        )
        val root = node(packageName = NodeFinder.SELF_PACKAGE, children = listOf(leaf))
        assertNull(NodeFinder.findTapTarget(root, "wi-fi"))
        org.junit.Assert.assertFalse(NodeFinder.contains(root, "wi-fi"))
    }

    @Test
    fun `other packages match normally`() {
        val root = node(
            packageName = "com.android.settings",
            children = listOf(row("Wi\u2011Fi")),
        )
        val target = NodeFinder.findTapTarget(root, "wi-fi")
        assertEquals(true, target?.clickable)
    }
}
