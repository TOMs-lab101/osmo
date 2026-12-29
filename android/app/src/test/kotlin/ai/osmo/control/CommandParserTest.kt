package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserTest {

    private fun task(raw: String): PhoneTask? = CommandParser.parse(raw)?.singleOrNull()

    // ---------------------------------------------------------- single form

    @Test
    fun `open parses with original casing preserved`() {
        assertEquals(PhoneTask.OpenApp("Settings"), task("Open Settings"))
    }

    @Test
    fun `open without an app name does not parse`() {
        assertNull(task("open"))
        assertNull(task("open   "))
    }

    @Test
    fun `find parses to FindAndTap`() {
        assertEquals(PhoneTask.FindAndTap("wi-fi"), task("find wi-fi"))
    }

    @Test
    fun `find with trailing and-tap strips the grammar words`() {
        assertEquals(PhoneTask.FindAndTap("wi-fi"), task("find wi-fi and tap"))
        assertEquals(PhoneTask.FindAndTap("network settings"), task("find network settings and tap"))
    }

    @Test
    fun `find with label containing and-tap inside does not strip it`() {
        // The strip only fires when the lowercase text literally ends with "and tap".
        assertEquals(PhoneTask.FindAndTap("and tap preview"), task("find and tap preview"))
    }

    @Test
    fun `find without a label does not parse`() {
        assertNull(task("find"))
    }

    @Test
    fun `tap parses to FindAndTap`() {
        assertEquals(PhoneTask.FindAndTap("Display"), task("tap Display"))
    }

    @Test
    fun `scroll parses both directions`() {
        assertEquals(PhoneTask.Scroll(ScrollDirection.DOWN), task("scroll down"))
        assertEquals(PhoneTask.Scroll(ScrollDirection.UP), task("scroll up"))
    }

    @Test
    fun `scroll with an unknown direction does not parse`() {
        assertNull(task("scroll left"))
        assertNull(task("scroll"))
    }

    @Test
    fun `home variants parse`() {
        assertEquals(PhoneTask.Home, task("go home"))
        assertEquals(PhoneTask.Home, task("home"))
    }

    @Test
    fun `back variants parse`() {
        assertEquals(PhoneTask.Back, task("go back"))
        assertEquals(PhoneTask.Back, task("back"))
    }

    @Test
    fun `type parses to TypeText keeping the payload`() {
        assertEquals(PhoneTask.TypeText("dinner and wine"), task("type dinner and wine"))
    }

    @Test
    fun `type without a payload does not parse`() {
        assertNull(task("type"))
    }

    @Test
    fun `free text does not parse`() {
        assertNull(task("please take a look at my photos"))
        assertNull(task(""))
        assertNull(task("    "))
    }

    // ------------------------------------------------------- compound form

    @Test
    fun `compound of home and back splits into two tasks`() {
        // parseSingle("home and back") fails, so the compound split is tried.
        assertEquals(
            listOf(PhoneTask.Home, PhoneTask.Back),
            CommandParser.parse("home and back"),
        )
    }

    @Test
    fun `compound is case-insensitive on the and connector`() {
        assertEquals(
            listOf(PhoneTask.Home, PhoneTask.Back),
            CommandParser.parse("Home AND back"),
        )
    }

    @Test
    fun `compound failing chunk falls back to single greedy parse`() {
        // "dinner" does not parse, so the compound split is NOT used. The
        // fallback tries the whole text as one command, and the greedy
        // "open " prefix swallows everything after it — honest behavior for
        // a free-text-like input.
        assertEquals(
            listOf(PhoneTask.OpenApp("settings and dinner")),
            CommandParser.parse("open settings and dinner"),
        )
    }

    @Test
    fun `compound split wins over the greedy single prefix`() {
        // Both chunks parse on their own, so the compound split fires — even
        // though parseSingle("scroll up and back") would match greedily.
        assertEquals(
            listOf(
                PhoneTask.Scroll(ScrollDirection.UP),
                PhoneTask.Back,
            ),
            CommandParser.parse("scroll up and back"),
        )
    }

    @Test
    fun `open wi-fi command stays available for the settings e2e`() {
        val tasks = CommandParser.parse("open settings and find wi-fi")
        assertTrue(tasks != null)
        assertEquals(listOf(PhoneTask.OpenApp("settings"), PhoneTask.FindAndTap("wi-fi")), tasks)
    }

    @Test
    fun `open wifi routes to OpenSettings not an app launch`() {
        assertEquals(PhoneTask.OpenSettings("wifi"), task("open wifi"))
        assertEquals(PhoneTask.OpenSettings("wifi"), task("open wi-fi"))
        assertEquals(PhoneTask.OpenSettings("wifi"), task("open wlan"))
    }

    @Test
    fun `search parses to WebSearch`() {
        assertEquals(PhoneTask.WebSearch("apple"), task("search apple"))
        assertEquals(PhoneTask.WebSearch("apple pie"), task("search apple pie"))
    }

    @Test
    fun `open chrome and search apple decomposes into separate steps`() {
        assertEquals(
            listOf(PhoneTask.OpenApp("chrome"), PhoneTask.WebSearch("apple")),
            CommandParser.parse("open chrome and search apple"),
        )
    }

    @Test
    fun `all search phrasings normalize to the bare query`() {
        assertEquals(PhoneTask.WebSearch("Apple"), task("Search Apple"))
        assertEquals(PhoneTask.WebSearch("Apple"), task("Search for Apple"))
        assertEquals(PhoneTask.WebSearch("Apple"), task("Search the web for Apple"))
    }

    @Test
    fun `open browser and search for apple decomposes`() {
        assertEquals(
            listOf(PhoneTask.OpenApp("browser"), PhoneTask.WebSearch("Apple")),
            CommandParser.parse("open browser and search for Apple"),
        )
    }

    @Test
    fun `search for apple produces query apple`() {
        assertEquals(PhoneTask.WebSearch("apple"), task("search for apple"))
    }
}

