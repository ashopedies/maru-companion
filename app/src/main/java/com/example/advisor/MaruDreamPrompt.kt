package com.example.advisor

/**
 * Payload input for a single sleeping Campfire dream.
 *
 * Guarantees enforced by construction and at payload serialization:
 * - [memorySnippet] is withheld whenever [memorySnippetFor] is called with `memorySharingAllowed = false`.
 * - No guildmate names, guild events, or other characters' data are ever carried here.
 * - For loot dreams, ONLY [lootItemName] and [lootDungeonName] are carried — never item stats,
 *   boss names, drop rates, prices, or score deltas.
 */
data class MaruDreamPrompt(
    val characterName: String,
    val characterClass: String,
    val characterSpec: String? = null,
    val characterLevel: Int = 1,
    val memorySnippet: String? = null,
    val lootItemName: String? = null,
    val lootDungeonName: String? = null
) {
    fun memorySnippetFor(memorySharingAllowed: Boolean): String? =
        if (memorySharingAllowed) {
            memorySnippet?.let { sanitizeFragment(it, MAX_MEMORY_SNIPPET_CHARS) }?.takeIf { it.isNotBlank() }
        } else {
            null
        }

    val safeCharacterName: String
        get() = sanitizeFragment(characterName, 48).ifBlank { "the player" }

    val safeCharacterClass: String
        get() = sanitizeFragment(characterClass, 32)

    val safeCharacterSpec: String?
        get() = characterSpec
            ?.let { sanitizeFragment(it, 32) }
            ?.takeIf { it.isNotBlank() && !it.equals("Unknown", ignoreCase = true) }

    val safeLootItemName: String?
        get() = lootItemName?.let { sanitizeFragment(it, 80) }?.takeIf { it.isNotBlank() }

    val safeLootDungeonName: String?
        get() = lootDungeonName?.let { sanitizeFragment(it, 80) }?.takeIf { it.isNotBlank() }

    val hasLootHint: Boolean
        get() = safeLootItemName != null && safeLootDungeonName != null

    companion object {
        const val MAX_MEMORY_SNIPPET_CHARS = 220

        fun sanitizeFragment(raw: String, maxChars: Int): String =
            raw.replace("<", "‹")
                .replace(">", "›")
                .replace(Regex("[\\u0000-\\u001F]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(maxChars)
    }
}

/**
 * Small honest local lines shown when Gemini is unavailable, fails, or the local daily limit is hit.
 * Never pretends to be an AI dream or fabricates game facts.
 */
object MaruDreamFallbackLines {
    private val lines = listOf(
        "He's twitching. No idea why.",
        "One ear flicked. Whatever it is, he's keeping it to himself.",
        "A muffled snort, then nothing. Hard to say.",
        "He kicked once in his sleep. Could be anything."
    )

    fun pick(seed: Long = 0L): String {
        val index = ((seed % lines.size) + lines.size).toInt() % lines.size
        return lines[index]
    }
}
