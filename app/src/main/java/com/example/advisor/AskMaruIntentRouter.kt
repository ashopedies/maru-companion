package com.example.advisor

import java.util.Locale

/**
 * Deterministic, zero-API-call intent router for Ask Maru.
 * Classifies player questions and optional contextual shortcuts into compact context profiles
 * so requests stay lean, fast, and relevant on free-tier Gemini limits.
 */
object AskMaruIntentRouter {

    private val gearKeywords = listOf(
        "upgrade", "gear", "slot", "weapon", "trinket", "ring", "helm", "chest", "legs",
        "boots", "gloves", "bracer", "belt", "cloak", "shoulders", "neck", "shield",
        "enchant", "ilvl", "item level", "stat", "sim", "poise", "dps", "hps", "equip",
        "bis", "swap", "replace", "staff", "wand", "dagger", "sword", "axe", "mace"
    )

    private val craftingKeywords = listOf(
        "craft", "recipe", "profession", "alchemy", "blacksmith", "enchanting",
        "engineering", "leatherwork", "tailor", "cooking", "transmute", "reagent",
        "material", "mat ", "mats", "margin", "cost", "outlay", "profit", "skill",
        "brew", "flask", "elixir", "potion", "smelt", "bars"
    )

    private val farmingKeywords = listOf(
        "farm", "drop", "grind", "spot", "zone", "mob", "creature", "gather",
        "herb", "mine", "mining", "herbalism", "skinning", "fish", "fishing",
        "dungeon farm", "kill", "source", "where to get", "where does"
    )

    private val goldMarketKeywords = listOf(
        "gold", "market", "ah", "auction", "buy", "sell", "flip", "snipe", "spike",
        "watch", "radar", "price", "value", "trend", "avg", "average", "history",
        "cheap", "expensive", "liquid", "bank", "bag", "stock", "sellable"
    )

    private val memoryKeywords = listOf(
        "memory", "memories", "journey", "sketchbook", "keepsake", "chronicle",
        "milestone", "story", "guild", "guildmate", "history", "progress",
        "since we met", "first met", "lately", "recent change", "what happened",
        "recap", "remember"
    )

    private val casualKeywords = listOf(
        "hello", "hi ", "hey", "good morning", "good evening", "thanks", "thank you",
        "who are you", "how are you", "cheers", "good night"
    )

    fun classify(
        question: String,
        focusContext: AskMaruFocusContext? = null
    ): AskMaruIntent {
        val hint = focusContext?.intentHint
        val normalized = " ${question.trim().lowercase(Locale.ROOT)} "

        val gearScore = countMatches(normalized, gearKeywords)
        val craftScore = countMatches(normalized, craftingKeywords)
        val farmScore = countMatches(normalized, farmingKeywords)
        val marketScore = countMatches(normalized, goldMarketKeywords)
        val memoryScore = countMatches(normalized, memoryKeywords)

        val actionDomains = listOf(
            gearScore > 0,
            craftScore > 0,
            farmScore > 0,
            marketScore > 0
        ).count { it }

        if (actionDomains >= 2 && (normalized.contains(" vs ") || normalized.contains(" or ") || normalized.contains("first") || normalized.contains("both") || normalized.contains("priority") || actionDomains >= 3)) {
            return AskMaruIntent.COMBINED
        }

        if (memoryScore > 0 && actionDomains == 0) {
            return AskMaruIntent.PERSONAL_MEMORY
        }

        if (gearScore == 0 && craftScore == 0 && farmScore == 0 && marketScore == 0 && memoryScore == 0) {
            if (hint != null) return hint
            val isCasual = casualKeywords.any { normalized.contains(it) } || normalized.trim().length <= 14
            return if (isCasual) AskMaruIntent.CASUAL else AskMaruIntent.COMBINED
        }

        // If user came from a contextual shortcut and also matched that domain, honor hint cleanly.
        if (hint != null && hint != AskMaruIntent.CASUAL && when (hint) {
                AskMaruIntent.GEAR -> gearScore > 0
                AskMaruIntent.CRAFTING -> craftScore > 0
                AskMaruIntent.FARMING -> farmScore > 0
                AskMaruIntent.GOLD_MARKET -> marketScore > 0
                AskMaruIntent.PERSONAL_MEMORY -> memoryScore > 0
                AskMaruIntent.COMBINED -> true
                AskMaruIntent.CASUAL -> false
            }
        ) {
            return hint
        }

        val ranked = listOf(
            AskMaruIntent.GEAR to gearScore,
            AskMaruIntent.CRAFTING to craftScore,
            AskMaruIntent.FARMING to farmScore,
            AskMaruIntent.GOLD_MARKET to marketScore,
            AskMaruIntent.PERSONAL_MEMORY to memoryScore
        ).sortedByDescending { it.second }

        return ranked.firstOrNull()?.takeIf { it.second > 0 }?.first ?: (hint ?: AskMaruIntent.COMBINED)
    }

    private fun countMatches(normalizedWithSpaces: String, keywords: List<String>): Int {
        var hits = 0
        for (kw in keywords) {
            if (normalizedWithSpaces.contains(kw)) hits++
        }
        return hits
    }
}
