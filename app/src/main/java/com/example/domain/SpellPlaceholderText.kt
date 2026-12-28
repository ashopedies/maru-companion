package com.example.domain

/**
 * Item effect text sometimes arrives with the game's own spell variables still in it, such as `$s1`,
 * `$/1000;s1` or `${$m1/10}`. The number behind them isn't in the local data, so it is shown as
 * unknown (`?`) and never guessed.
 */
internal object SpellPlaceholderText {

    private const val UNKNOWN = "?"

    /** `$?s123|a45[one text][another text]`: which text applies isn't known. */
    private val conditional = Regex("""\$\?[^\[\]\r\n]*(?:\[[^\[\]\r\n]*])+""")

    /** `$lsec:secs;` picks a singular or plural word, `$ghis:her;` picks by gender. */
    private val plural = Regex("""\$[lL]([^:;\r\n]*):([^:;\r\n]*);""")
    private val gender = Regex("""\$[gG]([^:;\r\n]*):([^:;\r\n]*);""")

    private val innermostExpression = Regex("""\$?\{[^{}\r\n]*\}(?:\.\d+)?""")

    /** `$@spelldesc123` stands for a whole description, not for a number. */
    private val description = Regex("""\$@\w+\.?""")
    private val duration = Regex("""\$\d*[dD]\d?\b""")
    private val value = Regex("""\$(?:[*/]-?\d+(?:\.\d+)?;)?\d*[a-zA-Z]\d*|\$<[^>\r\n]*>""")

    fun clean(raw: String): String {
        if ('$' !in raw) return raw
        var text = raw.replace(conditional, UNKNOWN)
            .replace(plural) { it.groupValues[2] }
            .replace(gender) { "${it.groupValues[1]}/${it.groupValues[2]}" }
        // Expressions can be nested, so work outwards from the innermost braces.
        while ("\${" in text) {
            val next = text.replace(innermostExpression, UNKNOWN)
            if (next == text) break
            text = next
        }
        return text
            .replace(description, "Effect details unavailable.")
            .replace(duration, "an unknown time")
            .replace(value, UNKNOWN)
    }
}
