package ai.osmo.provider

import org.junit.Assert.assertEquals
import org.junit.Test

class VisionContentTest {
    @Test
    fun `image content carries base64 and mime type`() {
        val image = MessageContent.Image(base64Data = "aGVsbG8=", mimeType = "image/jpeg")
        assertEquals("image/jpeg", image.mimeType)
        assertEquals("aGVsbG8=", image.base64Data)
    }
}
