package ai.osmo.control

/**
 * Strict grammar parser: typed text is matched ONLY if it forms a known
 * command. Anything else does not parse, and the caller must answer honestly
 * rather than pretend a feature exists.
 *
 * Compound commands like "open settings and find wi-fi" are split on the word
 * "and" — but ONLY when every resulting chunk independently parses as a real
 * command. Otherwise the whole text is tried as one single command, so free
 * text such as "type dinner and wine" does not get mangled.
 *
 * Single-command grammar (case-insensitive, trimmed):
 *  - "open <app>"               -> OpenApp(app)
 *  - "find <label>"             -> FindAndTap(label)
 *  - "find <label> and tap"     -> FindAndTap(label)
 *  - "tap <label>"              -> FindAndTap(label)
 *  - "scroll up" / "scroll down"-> Scroll(UP / DOWN)
 *  - "go home" / "home"         -> Home
 *  - "back" / "go back"         -> Back
 *  - "type <text>"              -> TypeText(text)
 */
object CommandParser {

    /** Parses [raw]; returns null when it is not an understood command (set). */
    fun parse(raw: String): List<PhoneTask>? {
        val text = raw.trim()
        if (text.isEmpty()) return null

        // Compound commands are tried FIRST, so multi-verb commands such as
        // "open settings and find wi-fi" are not swallowed by the greedy
        // "open " prefix. Every chunk must parse on its own; when any chunk
        // fails, the whole text falls back to one single command — so free
        // text such as "type dinner and wine" is not mangled.
        // General intent extraction: "<verb> <query> (in|on) <app>" and
        // "open <app> and (search|look for|find) <query>" — query is only
        // the object, never the whole sentence.
        Regex("^(?:search|find|look for|play)\\s+(?:for\\s+)?(.+?)\\s+(?:in|on)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { m ->
                val query = m.groupValues[1].trim().removeSuffix(" videos").trim()
                val app = m.groupValues[2].trim()
                if (query.isNotEmpty() && app.isNotEmpty()) {
                    return if (app.equals("google", true)) listOf(PhoneTask.WebSearch(query))
                    else listOf(PhoneTask.OpenApp(app), PhoneTask.FindAndTap("Search"),
                        PhoneTask.TypeText(query), PhoneTask.Submit)
                }
            }
        Regex("^open\\s+(.+?)\\s+and\\s+(search|look for|find)\\s+(?:for\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { m ->
                val app = m.groupValues[1].trim()
                val verb = m.groupValues[2].trim()
                val query = m.groupValues[3].trim()
                if (app.isNotEmpty() && query.isNotEmpty()) {
                    // "open settings and find wi-fi" taps the wi-fi row;
                    // "open YouTube and search x" uses in-app search.
                    if (verb.equals("find", true))
                        return listOf(PhoneTask.OpenApp(app), PhoneTask.FindAndTap(query))
                    if (app.equals("google", true)) return listOf(PhoneTask.WebSearch(query))
                    if (app.equals("chrome", true) || app.equals("browser", true))
                        return listOf(PhoneTask.OpenApp(app), PhoneTask.WebSearch(query))
                    return listOf(PhoneTask.OpenApp(app), PhoneTask.FindAndTap("Search"),
                        PhoneTask.TypeText(query), PhoneTask.Submit)
                }
            }

        // "open YouTube search tom" / "open Google and search Apple":
        // app + query are separate, never an app named "YouTube search tom".
        Regex("^open\\s+(.+?)\\s+(?:and\\s+)?search\\s+(?:for\\s+)?(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { match ->
                val app = match.groupValues[1].trim()
                val query = normalizeSearchQuery(match.groupValues[2].trim())
                if (app.isNotEmpty() && query.isNotEmpty()) {
                    return if (app.equals("google", true) || app.equals("chrome", true)) {
                        listOf(PhoneTask.WebSearch(query))
                    } else {
                        // In-app search: open app, tap its Search control,
                        // type query, submit — real UI interaction, never
                        // a web-search URL substitute.
                        listOf(
                            PhoneTask.OpenApp(app),
                            PhoneTask.FindAndTap("Search"),
                            PhoneTask.TypeText(query),
                            PhoneTask.Submit,
                        )
                    }
                }
            }
        // "search YouTube for Tom"
        Regex("^search\\s+(\\S+)\\s+for\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { match ->
                val where = match.groupValues[1].trim()
                val query = match.groupValues[2].trim()
                if (where.equals("google", true)) return listOf(PhoneTask.WebSearch(query))
                return listOf(
                    PhoneTask.OpenApp(where),
                    PhoneTask.FindAndTap("Search"),
                    PhoneTask.TypeText(query),
                    PhoneTask.Submit,
                )
            }

        // "open <app> <section> and <action>" / "open <app> <section>":
        // section is a tab inside the app, not part of the app name.
        Regex("^open\\s+(\\S+)\\s+(shorts|status|chats|calls|home|search|library|profile)\\b(.*)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { m ->
                val app = m.groupValues[1].trim()
                val section = m.groupValues[2].trim()
                val rest = m.groupValues[3].trim().removePrefix("and").trim()
                val tasks = mutableListOf<PhoneTask>(PhoneTask.OpenApp(app), PhoneTask.FindAndTap(section))
                if (rest.startsWith("scroll", true)) tasks += PhoneTask.Scroll(ScrollDirection.DOWN)
                return tasks
            }

        // "open <app> and draft/write message to <recipient> saying <text>" (no send)
        Regex("^open\\s+(\\S+)\\s+and\\s+(?:draft|write)(?: a)? message to\\s+(.+?)\\s+(?:saying|that)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { m ->
                return listOf(PhoneTask.OpenApp(m.groupValues[1]),
                    PhoneTask.FindAndTap(m.groupValues[2].trim()),
                    PhoneTask.TypeText(m.groupValues[3].trim()))
            }
        // "open <app> and (send|message) <recipient> <message> [message]"
        Regex("^open\\s+(\\S+)\\s+and\\s+(?:send|message|text)\\s+(\\S+)\\s+(.+?)(?:\\s+message)?$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { m ->
                return listOf(
                    PhoneTask.OpenApp(m.groupValues[1]),
                    PhoneTask.FindAndTap(m.groupValues[2]),
                    PhoneTask.TypeText(m.groupValues[3].trim()),
                )
            }
        // "open <app> and <anything else>": app is first token only,
        // remainder goes to LLM loop via null fallback handled by caller
        // when it cannot parse; never treat whole sentence as app name.
        Regex("^open\\s+(\\S+)\\s+and\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(text)?.let { m ->
                val restText = m.groupValues[2].trim()
                if (Regex("^(take|capture|click)( a| the)? (photo|picture|pic)$", RegexOption.IGNORE_CASE).matches(restText))
                    return listOf(PhoneTask.OpenApp(m.groupValues[1]), PhoneTask.FindAndTap("Shutter"))
                val rest = parse(restText)
                if (rest != null) return listOf(PhoneTask.OpenApp(m.groupValues[1])) + rest
                // Never silently drop the remainder and report the whole
                // task done: unparsed compound goes to the LLM loop.
                return null
            }

        val chunks = text.split(Regex("\\s+and\\s+", RegexOption.IGNORE_CASE))
            .map { it.trim() }
            .filter { it.isNotEmpty() }
        if (chunks.size > 1) {
            val parsed = chunks.map { parseSingle(it) }
            if (parsed.all { it != null }) return parsed.filterNotNull()
        }

        parseSingle(text)?.let { return listOf(it) }
        return null
    }

    private fun parseSingle(text: String): PhoneTask? {
        if (text.isEmpty()) return null
        val t = text.lowercase()

        // Bare "open wifi/wi-fi/wlan" -> OPEN_SETTINGS (not an app launch).
        if (t == "open wifi" || t == "open wi-fi" || t == "open wlan" || t == "open wi fi") {
            return PhoneTask.OpenSettings("wifi")
        }

        // "open <url>" -> OPEN_URL
        if (t.startsWith("open http://") || t.startsWith("open https://")) {
            val url = text.substring(5).trim()
            return if (url.isEmpty()) null else PhoneTask.OpenUrl(url)
        }

        // Exact system commands first: "open notifications" is not an app.
        when {
            t == "recents" || t == "recent apps" || t == "show recents" -> return PhoneTask.Recents
            t == "notifications" || t == "open notifications" -> return PhoneTask.Notifications
            t == "submit" || t == "press enter" || t == "search" -> return PhoneTask.Submit
            t == "clear text" || t == "clear the field" -> return PhoneTask.ClearText
        }

        // "open <app>"
        if (t.startsWith("open ")) {
            val app = text.substring(5).trim()
            return if (app.isEmpty()) null else PhoneTask.OpenApp(app)
        }

        // "search <query>" -> WEB_SEARCH (normalize leading "for"/"the web for")
        if (t.startsWith("search ")) {
            val query = normalizeSearchQuery(text.substring(7))
            return if (query.isEmpty()) null else PhoneTask.WebSearch(query)
        }

        // "scroll up" / "scroll down"
        when {
            t.startsWith("scroll down") -> return PhoneTask.Scroll(ScrollDirection.DOWN)
            t.startsWith("scroll up") -> return PhoneTask.Scroll(ScrollDirection.UP)
            t == "swipe left" -> return PhoneTask.Swipe(SwipeDirection.LEFT)
            t == "swipe right" -> return PhoneTask.Swipe(SwipeDirection.RIGHT)
            t == "recents" || t == "recent apps" || t == "show recents" -> return PhoneTask.Recents
            t == "notifications" || t == "open notifications" -> return PhoneTask.Notifications
            t == "submit" || t == "press enter" || t == "search" -> return PhoneTask.Submit
            t == "clear text" || t == "clear the field" -> return PhoneTask.ClearText
            t == "what is on my screen?" || t == "what is on my screen" ||
                t == "look at the screen" -> return PhoneTask.ObserveScreen
        }

        // "find <label> and tap" — trailing "and tap" is grammar, not label.
        if (t.startsWith("find ")) {
            val remainder = text.substring(5).trim()
            val label = if (t.endsWith("and tap") && remainder.length >= 7) {
                remainder.substring(0, remainder.length - 7).trim()
            } else {
                remainder
            }
            return if (label.isNotEmpty()) PhoneTask.FindAndTap(label) else null
        }

        if (t.startsWith("long press ")) {
            val label = text.substring(11).trim()
            return if (label.isEmpty()) null else PhoneTask.LongPress(label)
        }
        if (t.startsWith("wait for ")) {
            val label = text.substring(9).trim()
            return if (label.isEmpty()) null else PhoneTask.WaitFor(label)
        }

        // "tap <label>"
        if (t.startsWith("tap ")) {
            val label = text.substring(4).trim()
            return if (label.isEmpty()) null else PhoneTask.FindAndTap(label)
        }

        // "go home" / "home"
        if (t == "go home" || t == "home") return PhoneTask.Home

        // "go back" / "back"
        if (t == "go back" || t == "back") return PhoneTask.Back

        // "type <text>"
        if (t.startsWith("type ")) {
            val payload = text.substring(5).trim()
            return if (payload.isEmpty()) null else PhoneTask.TypeText(payload)
        }

        return null
    }
}

