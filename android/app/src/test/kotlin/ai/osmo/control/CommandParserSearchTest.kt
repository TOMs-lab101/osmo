package ai.osmo.control

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandParserSearchTest {
    @Test
    fun `open youtube search tom is app plus query`() {
        val tasks = CommandParser.parse("Open YouTube search tom")!!
        assertEquals(PhoneTask.OpenApp("YouTube"), tasks[0])
        assertEquals(PhoneTask.FindAndTap("Search"), tasks[1])
        assertEquals(PhoneTask.TypeText("tom"), tasks[2])
        assertEquals(PhoneTask.Submit, tasks[3])
    }

    @Test
    fun `search youtube for tom`() {
        val tasks = CommandParser.parse("Search YouTube for Tom")!!
        assertEquals(PhoneTask.OpenApp("YouTube"), tasks[0])
    }

    @Test
    fun `open google and search apple is one web search`() {
        assertEquals(listOf(PhoneTask.WebSearch("Apple")), CommandParser.parse("Open Google and search Apple"))
    }

    @Test
    fun `plain commands still parse`() {
        assertEquals(listOf(PhoneTask.OpenApp("Calculator")), CommandParser.parse("Open Calculator"))
        assertEquals(listOf(PhoneTask.Back), CommandParser.parse("Go back"))
        assertEquals(listOf(PhoneTask.Scroll(ScrollDirection.DOWN)), CommandParser.parse("Scroll down"))
    }
}
