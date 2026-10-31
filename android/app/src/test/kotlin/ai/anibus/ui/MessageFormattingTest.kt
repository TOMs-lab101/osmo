package ai.anibus.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class MessageFormattingTest {
    @Test fun `plain text is preserved`() {
        assertEquals(listOf(MessageSegment.Text("hello\nworld")), messageSegments("hello\nworld"))
    }

    @Test fun `fenced code is separated and language label is trimmed`() {
        assertEquals(
            listOf(
                MessageSegment.Text("Before\n"),
                MessageSegment.Code("kotlin", "val answer = 42\n"),
                MessageSegment.Text("After"),
            ),
            messageSegments("Before\n``` kotlin \nval answer = 42\n```After"),
        )
    }

    @Test fun `unclosed fence remains visible as text`() {
        assertEquals(listOf(MessageSegment.Text("```json\n{\"ok\": true}")), messageSegments("```json\n{\"ok\": true}"))
    }

    @Test fun `multiple code fences preserve intervening text`() {
        assertEquals(
            listOf(
                MessageSegment.Code("", "one\n"),
                MessageSegment.Text("and"),
                MessageSegment.Code("", "two\n"),
            ),
            messageSegments("```\none\n```and```\ntwo\n```"),
        )
    }
}
