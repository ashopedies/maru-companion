package com.example.advisor

/**
 * The only definition of what may be stored or sent as a Gemini API key.
 *
 * Keys travel in an HTTP header, and OkHttp reports an illegal header value by quoting it in the
 * exception text. Anything outside the header-safe token alphabet is therefore refused before it is
 * stored and again before a request is built, so no exception can ever carry a key.
 */
object GeminiApiKeyFormat {
    private const val MIN_LENGTH = 10
    private const val MAX_LENGTH = 512

    /** Trimmed key when usable, or null when it is blank, too short or long, or has unsafe characters. */
    fun normalizeOrNull(raw: String): String? {
        val cleaned = raw.trim()
        if (cleaned.length !in MIN_LENGTH..MAX_LENGTH) return null
        return cleaned.takeIf { key -> key.all(::isAllowed) }
    }

    /** Player-facing reason a key can't be saved. Never repeats any part of the input. */
    fun rejectionMessage(raw: String): String? = when {
        raw.isBlank() -> "Enter a Gemini API key before saving."
        normalizeOrNull(raw) == null ->
            "That doesn't look like a valid Gemini API key. Copy it again from Google AI Studio, with no spaces or extra characters."
        else -> null
    }

    private fun isAllowed(c: Char): Boolean =
        c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c in "-_.~+/="
}
