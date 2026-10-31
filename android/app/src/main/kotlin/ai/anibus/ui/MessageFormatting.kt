package ai.anibus.ui

import androidx.compose.ui.text.withStyle

/** Presentation-only segments for safely displaying fenced code alongside message text. */
sealed interface MessageSegment {
    data class Text(val text: String) : MessageSegment
    data class Code(val language: String, val code: String) : MessageSegment
}

private val fencedCodePattern = Regex("```([^\\r\\n`]*)\\r?\\n([\\s\\S]*?)```")

/** Unclosed fences remain ordinary text instead of silently hiding user content. */
internal fun messageSegments(text: String): List<MessageSegment> {
    val result = mutableListOf<MessageSegment>()
    var cursor = 0
    for (match in fencedCodePattern.findAll(text)) {
        if (match.range.first > cursor) {
            result += MessageSegment.Text(text.substring(cursor, match.range.first))
        }
        result += MessageSegment.Code(
            language = match.groupValues[1].trim(),
            code = match.groupValues[2],
        )
        cursor = match.range.last + 1
    }
    if (cursor < text.length || result.isEmpty()) result += MessageSegment.Text(text.substring(cursor))
    return result
}

/** Lightweight inline-code styling; all other markdown remains readable as literal text. */
internal fun inlineCodeAnnotatedString(text: String) = androidx.compose.ui.text.buildAnnotatedString {
    var cursor = 0
    while (cursor < text.length) {
        val opening = text.indexOf('`', cursor)
        if (opening < 0) {
            append(text.substring(cursor))
            break
        }
        append(text.substring(cursor, opening))
        val closing = text.indexOf('`', opening + 1)
        if (closing < 0) {
            append(text.substring(opening))
            break
        }
        withStyle(
            androidx.compose.ui.text.SpanStyle(
                color = androidx.compose.ui.graphics.Color(0xFF9BE9DE),
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                background = androidx.compose.ui.graphics.Color(0xFF202C32),
            ),
        ) {
            append(text.substring(opening + 1, closing))
        }
        cursor = closing + 1
    }
}
